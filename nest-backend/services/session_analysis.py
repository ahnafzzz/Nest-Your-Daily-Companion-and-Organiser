import json
import logging
import os
import re
import hashlib
from collections import Counter, defaultdict
from datetime import datetime, timedelta, timezone
from urllib import error, request

from pydantic import ValidationError
from sqlmodel import Session, select

from models import (
    ConversationInsightsResponse,
    ConversationEmotionSummary,
    ConversationMessage,
    EmotionRecord,
    FeedResponse,
    InsightCount,
    InsightNarrative,
    SessionInsight,
    SessionInsightContent,
    SessionInsightResponse,
    SessionAnalysisRequest,
    SessionCandidate,
    utc_now,
)

logger = logging.getLogger(__name__)

SESSION_ANALYSIS_PROMPT = """
You are Nest Core performing factual post-conversation organization. Return only strict JSON.
Extract only information explicitly supported by the transcript. Never invent scores, percentages,
dates, diagnoses, causal claims, tasks, or durable memories. A task candidate must be a concrete
action the user explicitly said they need, intend, plan, or committed to do. An event candidate requires an event explicitly
mentioned by the user; preserve ambiguity when its date or time is incomplete. A memory candidate must be a durable preference,
identity fact, or long-term goal; temporary feelings do not qualify. Keep topics as short lowercase
labels. Observations must use neutral wording such as "User reports...". If the user explicitly says
"I need to X", include X in task_candidates. If the user explicitly names a scheduled occurrence,
include it in event_candidates without filling missing time details. Arrays may be empty.
""".strip()

SESSION_SCHEMA = {
    "type": "object",
    "additionalProperties": False,
    "required": [
        "session_summary", "topics", "observations", "goals", "stressors",
        "positive_events", "commitments", "task_candidates", "event_candidates", "memory_candidates",
    ],
    "properties": {
        "session_summary": {"type": "string", "minLength": 1},
        **{
            key: {"type": "array", "items": {"type": "string"}, "maxItems": limit}
            for key, limit in {
                "topics": 20, "observations": 30, "goals": 20, "stressors": 20,
                "positive_events": 20, "commitments": 20, "task_candidates": 20,
                "event_candidates": 20,
                "memory_candidates": 20,
            }.items()
        },
    },
}


class SessionAnalysisUnavailable(RuntimeError):
    pass


class SessionAnalysisInvalid(RuntimeError):
    pass


class SessionAnalysisService:
    def __init__(self, endpoint: str | None = None):
        base = os.getenv("QWEN_BASE_URL", "http://127.0.0.1:8080/v1").rstrip("/")
        self.endpoint = endpoint or f"{base}/chat/completions"
        self.model = os.getenv("QWEN_MODEL", "Qwen/Qwen3.5-4B")
        self.timeout = float(os.getenv("QWEN_TIMEOUT", "120"))

    def analyze_and_persist(
        self,
        session: Session,
        conversation_id: str,
        context: SessionAnalysisRequest | None = None,
    ) -> SessionInsightResponse | None:
        messages = session.exec(
            select(ConversationMessage)
            .where(ConversationMessage.conversation_id == conversation_id)
            .order_by(ConversationMessage.timestamp, ConversationMessage.id)
        ).all()
        if not any(item.role == "USER" and item.content.strip() for item in messages):
            return None
        emotions = session.exec(
            select(EmotionRecord)
            .join(ConversationMessage, EmotionRecord.message_id == ConversationMessage.id)
            .where(EmotionRecord.conversation_id == conversation_id)
            .where(ConversationMessage.role == "USER")
        ).all()
        transcript = "\n".join(f"{item.role}: {item.content}" for item in messages)
        emotion_summary = self._emotion_summary(emotions)
        analysis_context = context or SessionAnalysisRequest()
        content = self._request(transcript, emotion_summary, analysis_context)
        insight = self._validate(content, analysis_context)
        stored = session.get(SessionInsight, conversation_id)
        now = utc_now()
        payload = insight.model_dump_json()
        if stored is None:
            stored = SessionInsight(
                conversation_id=conversation_id,
                summary=insight.session_summary,
                analysis_json=payload,
                emotion_json=json.dumps(emotion_summary, separators=(",", ":")),
                created_at=now,
                updated_at=now,
            )
        else:
            stored.summary = insight.session_summary
            stored.analysis_json = payload
            stored.emotion_json = json.dumps(emotion_summary, separators=(",", ":"))
            stored.updated_at = now
        session.add(stored)
        session.commit()
        session.refresh(stored)
        self._sync_candidates(session, conversation_id, insight)
        self._refresh_nest_noticed(session)
        return SessionInsightResponse(
            conversation_id=conversation_id,
            created_at=stored.created_at,
            **insight.model_dump(),
        )

    @classmethod
    def _sync_candidates(cls, session: Session, conversation_id: str, insight: SessionInsightContent) -> None:
        proposed = {
            (candidate_type, content)
            for candidate_type, values in (
                ("TASK", insight.task_candidates),
                ("EVENT", insight.event_candidates),
                ("MEMORY", insight.memory_candidates),
            )
            for content in values
        }
        proposed_ids = set()
        for candidate_type, content in proposed:
            candidate_id = hashlib.sha256(
                f"{conversation_id}|{candidate_type}|{cls._candidate_key(content)}".encode("utf-8")
            ).hexdigest()[:32]
            proposed_ids.add(candidate_id)
            if session.get(SessionCandidate, candidate_id) is None:
                session.add(SessionCandidate(
                    id=candidate_id,
                    conversation_id=conversation_id,
                    candidate_type=candidate_type,
                    content=content,
                ))
        existing = session.exec(
            select(SessionCandidate).where(SessionCandidate.conversation_id == conversation_id)
        ).all()
        for candidate in existing:
            if candidate.state == "PENDING" and candidate.id not in proposed_ids:
                candidate.state = "DISMISSED"
                candidate.updated_at = utc_now()
                session.add(candidate)
        session.commit()

    @classmethod
    def _candidate_key(cls, value: str) -> str:
        return " ".join(sorted(cls._match_tokens(value)))

    def _refresh_nest_noticed(self, session: Session) -> None:
        cutoff = datetime.now(timezone.utc) - timedelta(days=7)
        rows = [
            row for row in session.exec(select(SessionInsight).order_by(SessionInsight.created_at.desc())).all()
            if (row.created_at if row.created_at.tzinfo else row.created_at.replace(tzinfo=timezone.utc)) >= cutoff
        ]
        if len(rows) < 2:
            return
        topic_counts: Counter[str] = Counter()
        emotion_values: defaultdict[str, list[float]] = defaultdict(list)
        for row in rows[:20]:
            try:
                insight = SessionInsightContent.model_validate(json.loads(row.analysis_json))
                emotions = json.loads(row.emotion_json)
            except (ValidationError, json.JSONDecodeError, TypeError):
                continue
            topic_counts.update(set(self._normalize_label(item) for item in insight.topics))
            if isinstance(emotions, dict):
                for label, score in emotions.items():
                    if isinstance(score, (int, float)):
                        emotion_values[str(label)].append(float(score))
        calculated = {
            "conversation_count": len(rows[:20]),
            "top_topics": dict(topic_counts.most_common(5)),
            "mean_classifier_signals": {
                key: round(sum(values) / len(values), 4)
                for key, values in sorted(
                    emotion_values.items(), key=lambda item: -sum(item[1]) / len(item[1])
                )[:5]
            },
        }
        signature = hashlib.sha256(
            json.dumps(calculated, sort_keys=True).encode("utf-8")
        ).hexdigest()
        existing = session.get(InsightNarrative, "conversation_recent")
        if existing is not None and existing.source_signature == signature:
            return
        try:
            observation = self._request_nest_noticed(calculated)
        except SessionAnalysisUnavailable:
            return
        if not observation:
            return
        if existing is None:
            existing = InsightNarrative(
                key="conversation_recent",
                source_signature=signature,
                observation=observation,
            )
        else:
            existing.source_signature = signature
            existing.observation = observation
            existing.updated_at = utc_now()
        session.add(existing)
        session.commit()

    def _request_nest_noticed(self, calculated: dict) -> str | None:
        prompt = (
            "Write one short, neutral observation using only the calculated data provided. "
            "Use language such as appears, seems, or has come up. Never diagnose, imply causation, "
            "or invent a number. Return strict JSON: {\"observation\": string or null}."
        )
        payload = {
            "model": self.model,
            "messages": [
                {"role": "system", "content": prompt},
                {"role": "user", "content": json.dumps(calculated, sort_keys=True)},
            ],
            "temperature": 0.0,
            "max_tokens": 100,
            "chat_template_kwargs": {"enable_thinking": False},
            "response_format": {
                "type": "json_schema",
                "json_schema": {
                    "name": "nest_noticed",
                    "strict": True,
                    "schema": {
                        "type": "object",
                        "additionalProperties": False,
                        "required": ["observation"],
                        "properties": {"observation": {"type": ["string", "null"]}},
                    },
                },
            },
        }
        http_request = request.Request(
            self.endpoint,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with request.urlopen(http_request, timeout=self.timeout) as response:
                raw = json.loads(response.read().decode("utf-8"))["choices"][0]["message"]["content"]
            parsed = json.loads(raw)
            if set(parsed) != {"observation"} or parsed["observation"] is None:
                return None
            observation = " ".join(str(parsed["observation"]).split())[:240]
            forbidden = ("diagnos", "disorder", "causes", "caused by", "proves")
            return None if any(word in observation.casefold() for word in forbidden) else observation
        except (error.URLError, TimeoutError, KeyError, ValueError, json.JSONDecodeError, TypeError) as exc:
            logger.warning("Nest observation unavailable: %s", type(exc).__name__)
            raise SessionAnalysisUnavailable from exc

    @staticmethod
    def _normalize_label(value: str) -> str:
        return " ".join(value.casefold().replace("_", " ").split())

    def _request(
        self,
        transcript: str,
        emotion_summary: dict[str, float],
        context: SessionAnalysisRequest,
    ) -> str:
        payload = {
            "model": self.model,
            "messages": [
                {"role": "system", "content": SESSION_ANALYSIS_PROMPT},
                {"role": "user", "content": (
                    "Analyze this completed conversation. Emotion signals are classifier context, "
                    "not medical measurements.\nEmotion signals: "
                    f"{json.dumps(emotion_summary)}\nConversation metadata: "
                    f"{json.dumps({'type': context.conversation_type, 'title': context.title})}\n"
                    f"Profile goals (context only; never overwrite): {json.dumps(context.profile_goals)}\n"
                    f"Existing tasks: {json.dumps(context.existing_tasks)}\n"
                    f"Existing events: {json.dumps(context.existing_events)}\n"
                    f"Existing memories: {json.dumps(context.existing_memories)}\n"
                    f"Transcript:\n{transcript}"
                )},
            ],
            "temperature": 0.0,
            "max_tokens": 900,
            "chat_template_kwargs": {"enable_thinking": False},
            "response_format": {
                "type": "json_schema",
                "json_schema": {"name": "session_insight", "strict": True, "schema": SESSION_SCHEMA},
            },
        }
        http_request = request.Request(
            self.endpoint,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with request.urlopen(http_request, timeout=self.timeout) as response:
                result = json.loads(response.read().decode("utf-8"))
            return result["choices"][0]["message"]["content"]
        except (error.URLError, TimeoutError, KeyError, ValueError, json.JSONDecodeError) as exc:
            logger.warning("Session analysis unavailable: %s", type(exc).__name__)
            raise SessionAnalysisUnavailable from exc

    def _validate(self, raw: str, context: SessionAnalysisRequest | None = None) -> SessionInsightContent:
        try:
            value = SessionInsightContent.model_validate(json.loads(raw))
        except (json.JSONDecodeError, ValidationError, TypeError) as exc:
            raise SessionAnalysisInvalid from exc
        cleaned = {}
        for key, value_list in value.model_dump().items():
            if key == "session_summary":
                cleaned[key] = " ".join(value_list.split())[:2_000]
                continue
            unique = []
            seen = set()
            for item in value_list:
                item = " ".join(item.split()).strip(" -•")[:500]
                if key in {"task_candidates", "event_candidates", "memory_candidates"}:
                    item = item.replace("_", " ")
                normalized = item.casefold()
                if item and normalized not in seen:
                    seen.add(normalized)
                    unique.append(item)
            cleaned[key] = unique
        if not cleaned["session_summary"]:
            raise SessionAnalysisInvalid
        analysis_context = context or SessionAnalysisRequest()
        cleaned["task_candidates"] = self._remove_existing_duplicates(
            cleaned["task_candidates"], analysis_context.existing_tasks
        )
        cleaned["event_candidates"] = self._remove_existing_duplicates(
            cleaned["event_candidates"], analysis_context.existing_events
        )
        cleaned["memory_candidates"] = [
            item for item in self._remove_existing_duplicates(
                cleaned["memory_candidates"], analysis_context.existing_memories
            ) if not self._temporary_memory(item)
        ]
        return SessionInsightContent(**cleaned)

    @classmethod
    def _remove_existing_duplicates(cls, candidates: list[str], existing: list[str]) -> list[str]:
        accepted: list[str] = []
        known = [cls._match_tokens(item) for item in existing if item.strip()]
        for candidate in candidates:
            tokens = cls._match_tokens(candidate)
            if not tokens or any(cls._obvious_match(tokens, other) for other in [*known, *(cls._match_tokens(x) for x in accepted)]):
                continue
            accepted.append(candidate)
        return accepted

    @staticmethod
    def _match_tokens(value: str) -> set[str]:
        aliases = {
            "finish": "complete", "finished": "complete", "completing": "complete",
            "submit": "submit", "submission": "submit", "the": "", "a": "", "my": "",
        }
        return {
            aliases.get(token, token)
            for token in re.findall(r"[a-z0-9]+", value.casefold())
            if aliases.get(token, token)
        }

    @staticmethod
    def _obvious_match(left: set[str], right: set[str]) -> bool:
        if not left or not right:
            return False
        if left == right:
            return True
        return len(left & right) >= 2 and len(left & right) / len(left | right) >= 0.8

    @staticmethod
    def _temporary_memory(value: str) -> bool:
        lowered = value.casefold()
        temporary_time = any(marker in lowered for marker in ("today", "right now", "currently", "this morning", "tonight"))
        temporary_state = any(state in lowered for state in ("tired", "stressed", "exhausted", "nervous", "sad", "angry"))
        return temporary_time and temporary_state

    @staticmethod
    def _emotion_summary(records: list[EmotionRecord]) -> dict[str, float]:
        totals: dict[str, list[float]] = defaultdict(list)
        for record in records:
            try:
                values = json.loads(record.scores_json)
            except (json.JSONDecodeError, TypeError):
                continue
            for label, score in values.items():
                if isinstance(score, (int, float)):
                    totals[str(label)].append(float(score))
        return {
            label: round(sum(values) / len(values), 4)
            for label, values in sorted(totals.items(), key=lambda item: -sum(item[1]) / len(item[1]))[:8]
        }


def conversation_aggregates(session: Session) -> ConversationInsightsResponse:
    cutoff = datetime.now(timezone.utc) - timedelta(days=7)
    rows = [
        row for row in session.exec(select(SessionInsight).order_by(SessionInsight.created_at.desc())).all()
        if (row.created_at if row.created_at.tzinfo else row.created_at.replace(tzinfo=timezone.utc)) >= cutoff
    ]
    topic_counts: Counter[str] = Counter()
    theme_counts: Counter[str] = Counter()
    goal_counts: Counter[str] = Counter()
    stressor_counts: Counter[str] = Counter()
    positive_counts: Counter[str] = Counter()
    emotion_totals: defaultdict[str, list[float]] = defaultdict(list)
    goals: list[str] = []
    stressors: list[str] = []
    positives: list[str] = []
    conversation_summaries: list[ConversationEmotionSummary] = []
    for row in rows:
        try:
            insight = SessionInsightContent.model_validate(json.loads(row.analysis_json))
            emotions = json.loads(row.emotion_json)
        except (ValidationError, json.JSONDecodeError, TypeError):
            continue
        normalize = SessionAnalysisService._normalize_label
        topic_counts.update(normalize(item) for item in insight.topics)
        theme_counts.update(normalize(item) for item in [*insight.topics, *insight.stressors, *insight.goals])
        goal_counts.update(set(normalize(item) for item in insight.goals))
        stressor_counts.update(set(normalize(item) for item in insight.stressors))
        positive_counts.update(set(normalize(item) for item in insight.positive_events))
        goals.extend(insight.goals)
        stressors.extend(insight.stressors)
        positives.extend(insight.positive_events)
        if isinstance(emotions, dict):
            clean_emotions = {
                str(label): round(float(score), 4)
                for label, score in emotions.items()
                if isinstance(score, (int, float))
            }
            for label, score in emotions.items():
                if isinstance(score, (int, float)):
                    emotion_totals[str(label)].append(float(score))
        else:
            clean_emotions = {}
        primary = max(clean_emotions, key=clean_emotions.get) if clean_emotions else None
        title = " · ".join(insight.topics[:2]).replace("_", " ").title()
        conversation_summaries.append(ConversationEmotionSummary(
            conversation_id=row.conversation_id,
            title=title or row.summary[:60],
            timestamp=row.created_at,
            primary_emotion=primary,
            emotion_scores=clean_emotions,
        ))

    total_topics = sum(topic_counts.values())
    def counts(counter: Counter[str], total: int) -> list[InsightCount]:
        return [InsightCount(label=k, count=v, percentage=round(v * 100 / total, 1) if total else 0.0)
                for k, v in counter.most_common(8)]
    emotion_average = {key: sum(values) / len(values) for key, values in emotion_totals.items()}
    emotion_total = sum(emotion_average.values())
    emotion_items = [
        InsightCount(label=key, count=len(emotion_totals[key]), percentage=round(value * 100 / emotion_total, 1) if emotion_total else 0.0)
        for key, value in sorted(emotion_average.items(), key=lambda item: -item[1])[:8]
    ]
    narrative = session.get(InsightNarrative, "conversation_recent")
    noticed = narrative.observation if len(rows) >= 2 and narrative is not None else None
    return ConversationInsightsResponse(
        conversation_count=len(rows),
        top_topics=counts(topic_counts, total_topics),
        recurring_themes=counts(theme_counts, sum(theme_counts.values())),
        goals_mentioned=counts(goal_counts, sum(goal_counts.values())),
        recurring_stressors=counts(stressor_counts, sum(stressor_counts.values())),
        positive_event_counts=counts(positive_counts, sum(positive_counts.values())),
        emotion_signals=emotion_items,
        recent_goals=list(dict.fromkeys(goals))[:6],
        recent_stressors=list(dict.fromkeys(stressors))[:6],
        positive_events=list(dict.fromkeys(positives))[:6],
        conversations=conversation_summaries,
        nest_noticed=noticed,
    )


def feed_from_insights(session: Session) -> FeedResponse:
    row = session.exec(select(SessionInsight).order_by(SessionInsight.created_at.desc())).first()
    if row is None:
        return FeedResponse()
    try:
        insight = SessionInsightContent.model_validate(json.loads(row.analysis_json))
    except (ValidationError, json.JSONDecodeError, TypeError):
        return FeedResponse()
    readable = lambda value: value.replace("_", " ").strip()
    if insight.task_candidates:
        return FeedResponse(suggestion=f"You mentioned {readable(insight.task_candidates[0]).rstrip('.')}. That may be a useful place to start.")
    if insight.stressors:
        return FeedResponse(suggestion=f"You mentioned {readable(insight.stressors[0]).rstrip('.')}. Give that some space when planning today.")
    if insight.goals:
        return FeedResponse(suggestion=f"Keep your goal in view: {readable(insight.goals[0]).rstrip('.')}.")
    return FeedResponse(suggestion=insight.session_summary)
