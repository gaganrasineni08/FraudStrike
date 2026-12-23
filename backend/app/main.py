"""FraudStrike API. Run: uvicorn app.main:app --reload (from backend/)."""

import os
from pathlib import Path

from fastapi import FastAPI

from app.engine.graph import ThreatGraph
from app.models import SmsCheck, UpiCheck, UrlCheck, Verdict
from app.pipeline import Pipeline

GRAPH_PATH = os.getenv("FRAUDSTRIKE_DB", str(Path(__file__).resolve().parents[1] / "var" / "graph.sqlite3"))

app = FastAPI(title="FraudStrike", version="0.2.0",
              description="Pre-action fraud checks for links, messages and UPI payments.")
pipeline = Pipeline(graph=ThreatGraph(GRAPH_PATH))


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


@app.get("/graph/stats")
def graph_stats() -> dict:
    return pipeline.graph.stats()


@app.post("/check/url", response_model=Verdict)
def check_url(req: UrlCheck) -> Verdict:
    return pipeline.check_url(req)


@app.post("/check/sms", response_model=Verdict)
def check_sms(req: SmsCheck) -> Verdict:
    return pipeline.check_sms(req)


@app.post("/check/upi", response_model=Verdict)
def check_upi(req: UpiCheck) -> Verdict:
    return pipeline.check_upi(req)
