import os

from fastapi import FastAPI
from pydantic import BaseModel, Field

from model_cache import is_cached

MODEL_NAME = "siebert/sentiment-roberta-large-english"

# Once downloaded, skip the Hugging Face Hub checks: they took startup from 3s to 148s.
if is_cached(MODEL_NAME):
    os.environ.setdefault("HF_HUB_OFFLINE", "1")

from transformers import pipeline  # noqa: E402  (must follow the setting above)

app = FastAPI(title="ICRS Sentiment Service", version="1.0.0")
classifier = pipeline("sentiment-analysis", model=MODEL_NAME)


class SentimentRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=4000)


class SentimentResponse(BaseModel):
    label: str
    score: float
    model: str


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/analyze", response_model=SentimentResponse)
def analyze(payload: SentimentRequest) -> SentimentResponse:
    result = classifier(payload.text, truncation=True, max_length=512)[0]
    return SentimentResponse(
        label=str(result.get("label", "")),
        score=float(result.get("score", 0.0)),
        model=MODEL_NAME,
    )
