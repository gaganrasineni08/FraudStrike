"""Risk engine: combine signals + device context into a decision and explanation."""

from __future__ import annotations

from app.models import (
    SEVERITY_WEIGHT, AnalyzerResult, DeviceContext, Decision, Explanation, Severity,
    Signal, TrustPassport, Verdict, VerificationLevel,
)

SENSITIVE = {"payment", "pin", "otp", "card", "password"}
# Strong evidence of impersonating a registered organisation: decision is at least VERIFY.
# (url.brand_in_path is deliberately absent: a news article may simply mention a bank.)
IMPERSONATION = {
    "url.brand_in_unofficial_domain", "url.lookalike_domain", "sms.sender_mismatch",
    "sms.brand_from_phone_number", "provenance.link_not_official", "upi.brand_to_personal_vpa",
}
SEVERITY_ORDER = list(Severity)


def context_signals(ctx: DeviceContext, requested: list[str]) -> list[Signal]:
    if not (SENSITIVE & set(requested)):
        return []
    out: list[Signal] = []
    if ctx.screen_sharing or ctx.remote_access_app_open:
        out.append(Signal(code="context.screen_shared_during_sensitive_action", severity=Severity.CRITICAL,
                          source="context",
                          message="Your screen is being shared or a remote-access app is open while you "
                                  "make a payment or enter a code. Scammers use this to watch and steal."))
    if ctx.on_call:
        out.append(Signal(code="context.on_call_during_sensitive_action", severity=Severity.HIGH,
                          source="context",
                          message="You are on a call while doing this. Callers posing as banks or police "
                                  "often guide victims through payments."))
    return out


def score_signals(signals: list[Signal]) -> int:
    """Strongest signal counts fully, each next one half as much (avoids many weak cues adding up)."""
    weights = sorted((SEVERITY_WEIGHT[s.severity] for s in signals), reverse=True)
    total = sum(w / (2 ** i) for i, w in enumerate(weights))
    return min(100, round(total))


def decide(signals: list[Signal], score: int, requested: list[str], passport: TrustPassport) -> Decision:
    worst = max((SEVERITY_ORDER.index(s.severity) for s in signals), default=0)
    if worst >= SEVERITY_ORDER.index(Severity.CRITICAL) or score >= 70:
        return Decision.BLOCK
    if passport.level == VerificationLevel.VERIFIED and worst < SEVERITY_ORDER.index(Severity.HIGH):
        return Decision.ALLOW if score < 35 else Decision.CAUTION
    if passport.level == VerificationLevel.MISMATCH and any(s.code in IMPERSONATION for s in signals):
        return Decision.VERIFY  # pretending to be a registered organisation is never just "be careful"
    if score >= 35:
        return Decision.VERIFY if SENSITIVE & set(requested) else Decision.CAUTION
    if score >= 15:
        return Decision.CAUTION
    if any(s.code.endswith(".incomplete") for s in signals):
        return Decision.CAUTION  # never silently allow when checks could not finish
    return Decision.ALLOW


SHOULD = {
    Decision.ALLOW: "No problems found. You can continue.",
    Decision.CAUTION: "Be careful. Continue only if you were expecting this.",
    Decision.VERIFY: "Do not continue yet. Contact the organisation through its official app, website "
                     "or the number on your card, and confirm this request first.",
    Decision.BLOCK: "Do not continue. This shows strong signs of a scam. Do not share codes, PINs or "
                    "payments. You can report it to the cybercrime helpline 1930.",
}

LEVEL_TEXT = {
    VerificationLevel.VERIFIED: "matches the organisation's official records",
    VerificationLevel.PARTIAL: "partly matches what it claims",
    VerificationLevel.UNVERIFIED: "could not be verified",
    VerificationLevel.MISMATCH: "does NOT match the organisation it claims to be",
}

WHAT = {
    "url": "Opens a website",
    "sms": "A message",
    "upi": "A UPI payment",
}


def explain(kind: str, passport: TrustPassport, requested: list[str],
            signals: list[Signal], decision: Decision) -> Explanation:
    who = (f"Claims to be {passport.claimed_entity}" if passport.claimed_entity
           else "Does not clearly claim to be any known organisation")
    shown = ("host", "sender", "payee_vpa", "payee_name", "domain_age_days", "registrar", "started_at")
    obs = ", ".join(f"{k.replace('_', ' ')}: {v}" for k, v in passport.observed.items() if k in shown)
    if passport.evidence:
        where = " ".join(e.detail for e in passport.evidence) + f" Overall, it {LEVEL_TEXT[passport.level]}."
        # The evidence already names the host/sender; keep only the extra facts.
        obs = ", ".join(f"{k.replace('_', ' ')}: {v}" for k, v in passport.observed.items()
                        if k in shown and k not in ("host", "sender", "payee_vpa"))
        if obs:
            where = f"{obs}. " + where
    else:
        where = f"{obs}. This {LEVEL_TEXT[passport.level]}." if obs else "Origin unknown."
    what = WHAT.get(kind, kind)
    asks = sorted(set(requested) - {"payment"} if kind == "upi" else set(requested))
    if asks:
        what += " that involves your " + ", ".join(a.upper() if a in ("otp", "pin") else a for a in asks)
    ordered = sorted(signals, key=lambda s: SEVERITY_ORDER.index(s.severity), reverse=True)
    why = [s.message for s in ordered if s.severity != Severity.INFO or decision == Decision.ALLOW]
    if not why:
        why = ["No warning signs were found."]
    return Explanation(who=who, where=where, what=what + ".", why=why[:6], should=SHOULD[decision])


def assess(result: AnalyzerResult, ctx: DeviceContext, extra: list[Signal] | None = None,
           chain_id: str | None = None) -> Verdict:
    signals = list(result.signals) + list(extra or []) + context_signals(ctx, result.requested)
    score = score_signals(signals)
    decision = decide(signals, score, result.requested, result.passport)
    return Verdict(decision=decision, score=score, signals=signals, passport=result.passport,
                   explanation=explain(result.kind, result.passport, result.requested, signals, decision),
                   chain_id=chain_id)
