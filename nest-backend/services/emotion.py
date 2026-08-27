import logging
import threading
from dataclasses import dataclass

logger = logging.getLogger(__name__)

MODEL_ID = "alex-shvets/roberta-large-emopillars-contextless-goemotions"


@dataclass(frozen=True)
class EmotionSignal:
    primary: str
    scores: dict[str, float]

    def prompt_summary(self) -> str:
        labels = ", ".join(self.scores.keys())
        return f"the message may express {labels}" if labels else self.primary


class EmotionService:
    def __init__(self):
        self._pipeline = None
        self._labels: list[str] = []
        self._load_attempted = False
        self._load_lock = threading.Lock()

    def _load(self):
        if self._load_attempted:
            return self._pipeline
        with self._load_lock:
            if self._load_attempted:
                return self._pipeline
            self._load_attempted = True
            try:
                from transformers import AutoModelForSequenceClassification, AutoTokenizer, pipeline
                from transformers.utils import cached_file

                tokenizer = AutoTokenizer.from_pretrained(MODEL_ID, local_files_only=True)
                model = AutoModelForSequenceClassification.from_pretrained(
                    MODEL_ID,
                    local_files_only=True,
                )
                labels_path = cached_file(MODEL_ID, "labels.txt", local_files_only=True)
                with open(labels_path, encoding="utf-8") as labels_file:
                    self._labels = [label.strip() for label in labels_file if label.strip()]
                self._pipeline = pipeline(
                    "text-classification",
                    model=model,
                    tokenizer=tokenizer,
                    device=-1,
                    top_k=None,
                )
            except Exception as exc:
                logger.warning("Emotion model unavailable: %s", type(exc).__name__)
                self._pipeline = None
        return self._pipeline

    def preload(self) -> bool:
        """Load cached weights before serving requests; failure remains non-fatal."""
        return self._load() is not None

    def is_available(self) -> bool:
        return self._pipeline is not None

    def classify(self, text: str) -> EmotionSignal | None:
        if len(text.split()) < 2:
            return None
        classifier = self._load()
        if classifier is None:
            return None
        try:
            raw = classifier(text, truncation=True, max_length=512)
            predictions = raw[0] if raw and isinstance(raw[0], list) else raw
            ranked = sorted(predictions, key=lambda item: item["score"], reverse=True)
            useful = [item for item in ranked if float(item["score"]) >= 0.10][:5]
            if not useful and ranked:
                useful = ranked[:1]
            if not useful:
                return None
            scores = {}
            for item in useful:
                raw_label = str(item["label"])
                label_index = int(raw_label) if raw_label.isdigit() else -1
                label = (
                    self._labels[label_index]
                    if 0 <= label_index < len(self._labels)
                    else raw_label.lower()
                )
                scores[label] = round(float(item["score"]), 4)
            return EmotionSignal(primary=next(iter(scores)), scores=scores)
        except Exception as exc:
            logger.warning("Emotion inference failed: %s", type(exc).__name__)
            return None
