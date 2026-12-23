"""UPI analyzer: QR / intent payloads and collect requests.

Checks whether the payment destination is consistent with who the payment
claims to be for, and catches the "enter PIN to receive money" scam.
"""

from __future__ import annotations

import re
from urllib.parse import parse_qs, unquote, urlsplit

from app.models import AnalyzerResult, Severity, Signal, TrustPassport, VerificationLevel
from app.registry import Registry, get_registry

RECEIVE_LURES = ["refund", "receive", "cashback", "prize", "reward", "won", "lottery",
                 "credited", "return", "reversal", "payment received", "get money"]
VPA_RE = re.compile(r"^[a-z0-9._-]{2,256}@[a-z][a-z0-9]{1,63}$", re.IGNORECASE)


def _sig(code: str, sev: Severity, msg: str) -> Signal:
    return Signal(code=code, severity=sev, message=msg, source="upi")


def parse_upi_uri(uri: str) -> dict[str, str]:
    """upi://pay?pa=x@ybl&pn=Name&am=10&tn=note -> {'pa': ..., 'pn': ..., ...}"""
    parts = urlsplit(uri.strip())
    if parts.scheme.lower() != "upi":
        return {}
    return {k.lower(): unquote(v[0]) for k, v in parse_qs(parts.query).items() if v}


def _words(text: str) -> set[str]:
    return set(re.findall(r"[a-z]+", text.lower()))


def analyze_upi(
    *,
    uri: str | None = None,
    payee_vpa: str | None = None,
    payee_name: str | None = None,
    claimed_merchant: str | None = None,
    is_collect_request: bool = False,
    note: str | None = None,
    registry: Registry | None = None,
) -> AnalyzerResult:
    registry = registry or get_registry()
    signals: list[Signal] = []
    fields = parse_upi_uri(uri) if uri else {}
    vpa = (payee_vpa or fields.get("pa") or "").lower()
    name = payee_name or fields.get("pn") or ""
    note = note or fields.get("tn") or ""
    amount = fields.get("am")

    passport = TrustPassport(observed={k: v for k, v in
                                       {"payee_vpa": vpa, "payee_name": name, "amount": amount or ""}.items() if v})

    if uri and not fields:
        signals.append(_sig("upi.not_upi", Severity.MEDIUM, "This QR code is not a UPI payment code."))
    if vpa and not VPA_RE.match(vpa):
        signals.append(_sig("upi.malformed_vpa", Severity.HIGH, f"'{vpa}' is not a valid UPI ID."))

    # --- Collect request: PIN means SENDING money -----------------------------
    if is_collect_request:
        lure = any(w in note.lower() for w in RECEIVE_LURES)
        signals.append(_sig(
            "upi.collect_request_receive_lure" if lure else "upi.collect_request",
            Severity.CRITICAL if lure else Severity.MEDIUM,
            ("This request says you will receive money, but entering your UPI PIN will SEND money "
             "from your account. You never need a PIN to receive money.") if lure else
            "This is a request to take money from your account. Approve only if you started this payment."))

    # --- Claimed identity vs. payee -----------------------------------------
    claim_text = " ".join(filter(None, [claimed_merchant, name]))
    claimed = registry.mentioned_in(claim_text) if claim_text else None
    vpa_user = vpa.split("@")[0] if vpa else ""

    if claimed:
        passport.claimed_entity = claimed.name
        if vpa and vpa in {v.lower() for v in claimed.official_vpas}:
            passport.level = VerificationLevel.VERIFIED
            signals.append(_sig("upi.official_vpa", Severity.INFO,
                                f"{vpa} is a verified UPI ID of {claimed.name}."))
        elif vpa_user.isdigit() and len(vpa_user) >= 10:
            passport.level = VerificationLevel.MISMATCH
            signals.append(_sig("upi.brand_to_personal_vpa", Severity.HIGH,
                                f"The payment claims to be for {claimed.name} but goes to a personal "
                                f"mobile-number UPI ID ({vpa})."))
        else:
            passport.level = VerificationLevel.UNVERIFIED
            signals.append(_sig("upi.unverified_brand_vpa", Severity.MEDIUM,
                                f"FraudStrike cannot confirm that {vpa or 'this UPI ID'} belongs to "
                                f"{claimed.name}. Pay only through {claimed.name}'s official app or website."))
    elif claimed_merchant and name:
        passport.claimed_entity = claimed_merchant
        if not (_words(claimed_merchant) & _words(name)):
            passport.level = VerificationLevel.MISMATCH
            signals.append(_sig("upi.payee_name_mismatch", Severity.HIGH,
                                f"The shop says '{claimed_merchant}', but the money goes to '{name}'. "
                                "Check with the merchant before paying; the QR may have been replaced."))
        else:
            passport.level = VerificationLevel.PARTIAL

    if note and any(w in note.lower() for w in ("kyc", "verification fee", "unblock", "penalty", "fine")):
        signals.append(_sig("upi.fee_lure", Severity.HIGH,
                            "The payment note mentions a KYC, unblocking or penalty fee, a common scam."))

    requested = ["payment"] + (["pin"] if is_collect_request else [])
    return AnalyzerResult(kind="upi", signals=signals, passport=passport, requested=requested)
