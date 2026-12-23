"""Shared data models for FraudStrike's analyzers, engine and API."""

from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, Field


class Decision(str, Enum):
    ALLOW = "allow"
    CAUTION = "caution"
    VERIFY = "verify"
    BLOCK = "block"


class Severity(str, Enum):
    INFO = "info"
    LOW = "low"
    MEDIUM = "medium"
    HIGH = "high"
    CRITICAL = "critical"


SEVERITY_WEIGHT = {
    Severity.INFO: 0,
    Severity.LOW: 10,
    Severity.MEDIUM: 25,
    Severity.HIGH: 45,
    Severity.CRITICAL: 80,
}


class Signal(BaseModel):
    """One piece of evidence found by an analyzer."""

    code: str = Field(description="Stable machine id, e.g. 'url.lookalike_domain'")
    severity: Severity
    message: str = Field(description="Plain-language explanation shown to the user")
    source: str = Field(description="Analyzer that produced it: url | sms | upi | chain | context")


class VerificationLevel(str, Enum):
    VERIFIED = "verified"
    PARTIAL = "partially_verified"
    UNVERIFIED = "unverified"
    MISMATCH = "mismatch"


class EvidenceStatus(str, Enum):
    MATCH = "match"
    MISMATCH = "mismatch"
    UNKNOWN = "unknown"


class Evidence(BaseModel):
    """One identity check: does this piece of technical evidence fit the claimed organisation?"""

    check: str = Field(description="sender_id | link_domain | website_domain | certificate | upi_id")
    value: str
    status: EvidenceStatus
    detail: str


class TrustPassport(BaseModel):
    """Claimed identity vs. observed evidence for one object."""

    claimed_entity: str | None = None
    observed: dict[str, str] = Field(default_factory=dict)
    level: VerificationLevel = VerificationLevel.UNVERIFIED
    evidence: list[Evidence] = Field(default_factory=list)


class AnalyzerResult(BaseModel):
    kind: str
    signals: list[Signal] = Field(default_factory=list)
    passport: TrustPassport = Field(default_factory=TrustPassport)
    extracted_urls: list[str] = Field(default_factory=list)
    requested: list[str] = Field(default_factory=list, description="What it asks for: otp, pin, card, payment...")


class Explanation(BaseModel):
    who: str
    where: str
    what: str
    why: list[str]
    should: str


class Verdict(BaseModel):
    decision: Decision
    score: int = Field(ge=0, le=100)
    signals: list[Signal]
    passport: TrustPassport
    explanation: Explanation
    chain_id: str | None = None


# ---------- API request bodies ----------

class DeviceContext(BaseModel):
    on_call: bool = False
    screen_sharing: bool = False
    remote_access_app_open: bool = False


class UrlCheck(BaseModel):
    url: str
    deep: bool = Field(False, description="Also follow redirects, check domain age and certificate (network)")
    session_id: str | None = None
    context: DeviceContext = Field(default_factory=DeviceContext)


class SmsCheck(BaseModel):
    sender: str = Field("", description="Sender ID or number; empty for pasted text of unknown origin")
    body: str
    deep: bool = Field(False, description="Also run network checks on links in the message")
    session_id: str | None = None
    context: DeviceContext = Field(default_factory=DeviceContext)


class UpiCheck(BaseModel):
    """A UPI intent / QR payload (upi://pay?...) or a collect request."""

    uri: str | None = None
    payee_vpa: str | None = None
    payee_name: str | None = None
    claimed_merchant: str | None = None
    is_collect_request: bool = False
    note: str | None = None
    session_id: str | None = None
    context: DeviceContext = Field(default_factory=DeviceContext)
