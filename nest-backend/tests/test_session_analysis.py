import json

import pytest
from sqlalchemy.pool import StaticPool
from sqlmodel import Session, SQLModel, create_engine, select

from models import Conversation, ConversationMessage, EmotionRecord, SessionAnalysisRequest, SessionCandidate, SessionInsight
from services.session_analysis import (
    SessionAnalysisInvalid,
    SessionAnalysisService,
    conversation_aggregates,
    feed_from_insights,
)


class FixedAnalysis(SessionAnalysisService):
    def __init__(self, response, noticed=None):
        self.response = response
        self.noticed = noticed

    def _request(self, transcript, emotion_summary, context):
        return self.response

    def _request_nest_noticed(self, calculated):
        return self.noticed


def database():
    engine = create_engine(
        "sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool
    )
    SQLModel.metadata.create_all(engine)
    return engine


def seed(session):
    session.add(Conversation(id="voice-1"))
    session.commit()
    user = ConversationMessage(conversation_id="voice-1", role="USER", content="I slept five hours and need to finish my slides.")
    session.add(user)
    session.commit()
    session.refresh(user)
    session.add(EmotionRecord(
        conversation_id="voice-1", message_id=user.id, primary_emotion="nervousness",
        scores_json=json.dumps({"nervousness": 0.8, "fear": 0.4}),
    ))
    session.commit()


VALID = json.dumps({
    "session_summary": "The user discussed limited sleep and presentation preparation.",
    "topics": ["sleep", "presentation"],
    "observations": ["User reports approximately five hours of sleep."],
    "goals": [],
    "stressors": ["Tomorrow's presentation"],
    "positive_events": [],
    "commitments": [],
    "task_candidates": ["Finish presentation slides"],
    "event_candidates": ["Presentation tomorrow"],
    "memory_candidates": [],
})


def test_validated_session_analysis_is_persisted_with_classifier_signals():
    engine = database()
    with Session(engine) as session:
        seed(session)
        result = FixedAnalysis(VALID).analyze_and_persist(session, "voice-1")
        stored = session.get(SessionInsight, "voice-1")
    assert result.topics == ["sleep", "presentation"]
    assert stored is not None
    assert json.loads(stored.emotion_json)["nervousness"] == 0.8


def test_conversation_emotion_summary_averages_user_turn_classifier_scores():
    engine = database()
    with Session(engine) as session:
        seed(session)
        for index, score in enumerate((0.6, 0.7), start=2):
            message = ConversationMessage(
                conversation_id="voice-1", role="USER", content=f"User turn {index}"
            )
            session.add(message); session.commit(); session.refresh(message)
            session.add(EmotionRecord(
                conversation_id="voice-1", message_id=message.id,
                primary_emotion="nervousness",
                scores_json=json.dumps({"nervousness": score}),
            ))
            session.commit()
        assistant = ConversationMessage(conversation_id="voice-1", role="ASSISTANT", content="Reply")
        session.add(assistant); session.commit(); session.refresh(assistant)
        session.add(EmotionRecord(
            conversation_id="voice-1", message_id=assistant.id,
            primary_emotion="nervousness", scores_json=json.dumps({"nervousness": 1.0})
        ))
        session.commit()
        FixedAnalysis(VALID).analyze_and_persist(session, "voice-1")
        aggregate = conversation_aggregates(session)
    assert len(aggregate.conversations) == 1
    assert aggregate.conversations[0].emotion_scores["nervousness"] == pytest.approx(0.7)
    assert aggregate.conversations[0].primary_emotion == "nervousness"


def test_malformed_qwen_output_cannot_delete_or_replace_conversation():
    engine = database()
    with Session(engine) as session:
        seed(session)
        with pytest.raises(SessionAnalysisInvalid):
            FixedAnalysis('{"topics": ["sleep"]}').analyze_and_persist(session, "voice-1")
        assert session.get(Conversation, "voice-1") is not None
        assert len(session.exec(select(ConversationMessage)).all()) == 1
        assert session.get(SessionInsight, "voice-1") is None


def test_topic_counts_and_percentages_are_deterministic():
    engine = database()
    with Session(engine) as session:
        seed(session)
        FixedAnalysis(VALID).analyze_and_persist(session, "voice-1")
        session.add(Conversation(id="voice-2"))
        session.add(ConversationMessage(conversation_id="voice-2", role="USER", content="Presentation"))
        session.commit()
        second = json.loads(VALID)
        second["topics"] = ["presentation"]
        FixedAnalysis(json.dumps(second)).analyze_and_persist(session, "voice-2")
        aggregate = conversation_aggregates(session)
    assert aggregate.conversation_count == 2
    assert [(item.label, item.count) for item in aggregate.top_topics] == [("presentation", 2), ("sleep", 1)]
    assert aggregate.top_topics[0].percentage == pytest.approx(66.7)
    assert aggregate.top_topics[1].percentage == pytest.approx(33.3)


def test_nest_noticed_uses_only_calculated_multi_conversation_input():
    engine = database()
    with Session(engine) as session:
        seed(session)
        FixedAnalysis(VALID).analyze_and_persist(session, "voice-1")
        session.add(Conversation(id="voice-2"))
        session.add(ConversationMessage(conversation_id="voice-2", role="USER", content="Sleep again"))
        session.commit()
        service = FixedAnalysis(VALID, noticed="Sleep appears to have come up repeatedly in recent conversations.")
        service.analyze_and_persist(session, "voice-2")
        aggregate = conversation_aggregates(session)
    assert aggregate.nest_noticed == "Sleep appears to have come up repeatedly in recent conversations."


def test_feed_uses_real_candidate_and_has_offline_safe_empty_fallback():
    engine = database()
    with Session(engine) as session:
        assert feed_from_insights(session).suggestion is None
        seed(session)
        FixedAnalysis(VALID).analyze_and_persist(session, "voice-1")
        suggestion = feed_from_insights(session).suggestion
    assert "Finish presentation slides" in suggestion


def test_analysis_upserts_by_conversation_id_and_deduplicates_existing_candidates():
    engine = database()
    with Session(engine) as session:
        seed(session)
        context = SessionAnalysisRequest(
            existing_tasks=["Complete presentation slides"],
            existing_events=["Presentation tomorrow"],
        )
        service = FixedAnalysis(VALID)
        first = service.analyze_and_persist(session, "voice-1", context)
        second = service.analyze_and_persist(session, "voice-1", context)
        rows = session.exec(select(SessionInsight)).all()
    assert first.task_candidates == []
    assert first.event_candidates == []
    assert second.conversation_id == "voice-1"
    assert len(rows) == 1


def test_candidate_sync_is_stable_and_preserves_reviewed_state():
    engine = database()
    with Session(engine) as session:
        seed(session)
        service = FixedAnalysis(VALID)
        service.analyze_and_persist(session, "voice-1")
        first = session.exec(select(SessionCandidate)).all()
        task = next(item for item in first if item.candidate_type == "TASK")
        task.state = "APPROVED"
        session.add(task); session.commit()
        service.analyze_and_persist(session, "voice-1")
        second = session.exec(select(SessionCandidate)).all()
    assert len(second) == len(first)
    assert next(item for item in second if item.id == task.id).state == "APPROVED"


def test_temporary_state_is_not_promoted_to_memory_candidate():
    raw = json.loads(VALID)
    raw["memory_candidates"] = ["I'm tired today", "User prefers studying at night"]
    result = FixedAnalysis(json.dumps(raw))._validate(json.dumps(raw))
    assert result.memory_candidates == ["User prefers studying at night"]


def test_goal_stressor_and_positive_counts_are_per_conversation_and_deterministic():
    engine = database()
    with Session(engine) as session:
        seed(session)
        raw = json.loads(VALID)
        raw["goals"] = ["Finish degree"]
        raw["positive_events"] = ["Completed draft"]
        FixedAnalysis(json.dumps(raw)).analyze_and_persist(session, "voice-1")
        aggregate = conversation_aggregates(session)
    assert aggregate.goals_mentioned[0].count == 1
    assert aggregate.recurring_stressors[0].count == 1
    assert aggregate.positive_event_counts[0].count == 1
