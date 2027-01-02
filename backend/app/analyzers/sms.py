"""SMS / message analyzer: sender identity vs. claimed brand, scam cues, OTP handling.

Message text is analysed in memory only and never stored or sent anywhere.
"""

from __future__ import annotations

import re

from app.analyzers.text import has_cue
from app.models import AnalyzerResult, Severity, Signal, TrustPassport, VerificationLevel
from app.registry import Registry, get_registry, is_phone_number, normalise_sender

URL_RE = re.compile(
    r"(?:https?://|www\.)\S+|\b[a-z0-9][a-z0-9-]*(?:\.[a-z0-9-]+)*\.(?:com|in|net|org|co|io|xyz|top|"
    r"click|info|link|ly|gl|me|site|online|app|live|shop|buzz|icu|sbi|bank)\b(?:/\S*)?",
    re.IGNORECASE,
)
PHONE_RE = re.compile(r"(?:\+91[\s-]?)?\b[6-9]\d{9}\b")
OTP_CODE_RE = re.compile(r"\b\d{4,8}\b")

CUES: dict[str, tuple[Severity, str, list[str]]] = {
    "urgency": (Severity.MEDIUM, "It pressures you to act immediately.",
                ["immediately", "urgent", "today", "within 24", "expire", "expires", "expired",
                 "last chance", "suspended", "blocked", "will be closed", "deactivated"]),
    "kyc": (Severity.MEDIUM, "It asks you to update KYC / PAN / Aadhaar through a message, which banks do not do.",
            ["kyc", "pan card", "pan update", "aadhaar update", "re-kyc", "ekyc"]),
    "reward": (Severity.MEDIUM, "It offers a prize, refund or cashback you did not expect.",
               ["won", "winner", "lottery", "cashback", "reward points", "refund", "prize", "gift"]),
    "delivery": (Severity.LOW, "It claims a parcel or delivery problem, a common scam opener.",
                 ["parcel", "delivery failed", "address incomplete", "redelivery", "customs"]),
    "authority": (Severity.MEDIUM, "It threatens legal or police action, a common intimidation tactic.",
                  ["police", "arrest", "cbi", "customs officer", "legal action", "court", "fir"]),
    "remote_access": (Severity.HIGH, "It asks you to install a screen-sharing or remote-access app.",
                      ["anydesk", "teamviewer", "quicksupport", "rustdesk", "screen share", "apk"]),
}

OTP_ASK = ["share otp", "share the otp", "tell the otp", "send otp", "send the otp", "otp to",
           "provide otp", "share your otp", "share code", "forward this code"]
PIN_ASK = ["upi pin", "atm pin", "enter pin", "enter your pin", "mpin", "cvv", "card number"]


NEGATIONS = ("not ", "never ", "don't ", "dont ", "do not ", "nobody ", "no one ")


def asks_for(low: str, phrases: list[str]) -> bool:
    """True if a phrase appears without a negation just before it ('do not share OTP' is safe)."""
    for p in phrases:
        for m in re.finditer(re.escape(p), low):
            before = low[max(0, m.start() - 12):m.start()]
            if not any(n in before for n in NEGATIONS):
                return True
    return False


def _sig(code: str, sev: Severity, msg: str) -> Signal:
    return Signal(code=code, severity=sev, message=msg, source="sms")


def is_otp_message(body: str) -> bool:
    low = body.lower()
    return bool(OTP_CODE_RE.search(body)) and any(
        k in low for k in ("otp", "one time password", "verification code", "do not share"))


def mask_otp(body: str) -> str:
    """Replace codes in OTP messages so they are never logged or displayed in reports."""
    return OTP_CODE_RE.sub("••••", body) if is_otp_message(body) else body


def analyze_sms(sender: str, body: str, registry: Registry | None = None) -> AnalyzerResult:
    registry = registry or get_registry()
    low = body.lower()
    signals: list[Signal] = []
    requested: list[str] = []

    header_owner = registry.by_sms_header(sender)
    claimed = registry.mentioned_in(body)
    passport = TrustPassport(observed={"sender": normalise_sender(sender) or sender})

    # --- Sender identity vs. claimed brand ----------------------------------
    if claimed:
        passport.claimed_entity = claimed.name
        if header_owner is claimed:
            passport.level = VerificationLevel.VERIFIED
            signals.append(_sig("sms.registered_sender", Severity.INFO,
                                f"Sent from a registered {claimed.name} sender ID."))
        elif not sender.strip():
            passport.level = VerificationLevel.UNVERIFIED  # pasted text: sender not known
        elif is_phone_number(sender):
            passport.level = VerificationLevel.MISMATCH
            signals.append(_sig("sms.brand_from_phone_number", Severity.HIGH,
                                f"It claims to be {claimed.name} but was sent from an ordinary mobile "
                                "number. Banks and government services use registered sender IDs."))
        else:
            passport.level = VerificationLevel.MISMATCH
            signals.append(_sig("sms.sender_mismatch", Severity.HIGH,
                                f"It claims to be {claimed.name}, but the sender ID '{sender}' is not "
                                f"one of {claimed.name}'s registered IDs."))
    elif header_owner:
        passport.claimed_entity = header_owner.name
        passport.level = VerificationLevel.VERIFIED

    # --- OTP / credential requests ------------------------------------------
    if is_otp_message(body):
        requested.append("otp")
        signals.append(_sig("sms.otp_message", Severity.INFO,
                            "This message contains a one-time code. Never share it with anyone, "
                            "including callers who claim to be from your bank."))
    if asks_for(low, OTP_ASK):
        requested.append("otp")
        signals.append(_sig("sms.asks_for_otp", Severity.CRITICAL,
                            "It asks you to share an OTP. No genuine bank or service ever asks for this."))
    if asks_for(low, PIN_ASK):
        requested.append("pin")
        signals.append(_sig("sms.asks_for_pin", Severity.CRITICAL,
                            "It asks for your PIN, CVV or card number. Never share these."))

    # --- Social-engineering cues --------------------------------------------
    for code, (sev, msg, keys) in CUES.items():
        if has_cue(low, keys):
            signals.append(_sig(f"sms.{code}", sev, msg))

    # --- Embedded links and numbers -----------------------------------------
    urls = [u.rstrip(".,;:!?)") for u in URL_RE.findall(body)]
    phones = PHONE_RE.findall(body)
    if urls:
        signals.append(_sig("sms.contains_link", Severity.LOW,
                            "It contains a link. Links in messages are the most common way scams start."))
    if phones and claimed:
        signals.append(_sig("sms.callback_number", Severity.MEDIUM,
                            f"It asks you to call a mobile number for {claimed.name}. Use only the "
                            "number on the official website or your card."))

    return AnalyzerResult(kind="sms", signals=signals, passport=passport,
                          extracted_urls=urls, requested=sorted(set(requested)))
