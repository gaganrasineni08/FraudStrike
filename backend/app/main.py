"""PreGuard API. Run: uvicorn app.main:app --reload (from backend/)."""

from fastapi import FastAPI

from app.models import SmsCheck, UpiCheck, UrlCheck, Verdict
from app.pipeline import Pipeline

app = FastAPI(title="PreGuard", version="0.1.0",
              description="Pre-action fraud checks for links, messages and UPI payments.")
pipeline = Pipeline()


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


@app.post("/check/url", response_model=Verdict)
def check_url(req: UrlCheck) -> Verdict:
    return pipeline.check_url(req)


@app.post("/check/sms", response_model=Verdict)
def check_sms(req: SmsCheck) -> Verdict:
    return pipeline.check_sms(req)


@app.post("/check/upi", response_model=Verdict)
def check_upi(req: UpiCheck) -> Verdict:
    return pipeline.check_upi(req)
