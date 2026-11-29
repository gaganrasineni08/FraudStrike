"""Cross-domain chain correlation (the core research idea, RQ1).

Keeps a short-lived, in-memory history of events per session (one device) and
links a new event to earlier ones: a URL that came from a suspicious SMS, a
payment that follows a suspicious link. Only indicators are kept (domains,
claimed entity, score) - never message text.
"""

from __future__ import annotations

import time
import uuid
from dataclasses import dataclass, field

from app.models import Severity, Signal
from app.registry import registered_domain
from urllib.parse import urlsplit

WINDOW_SECONDS = 30 * 60
SUSPICIOUS_SCORE = 25


@dataclass
class Event:
    kind: str
    at: float
    score: int
    claimed_entity: str | None
    domains: set[str]
    chain_id: str


@dataclass
class Session:
    events: list[Event] = field(default_factory=list)


def _domain_of(url: str) -> str | None:
    try:
        host = urlsplit(url if "://" in url else "http://" + url).hostname
    except ValueError:
        return None
    return registered_domain(host) if host else None


class ChainTracker:
    def __init__(self, enabled: bool = True, clock=time.time):
        self.enabled = enabled
        self._sessions: dict[str, Session] = {}
        self._clock = clock

    def _recent(self, session_id: str) -> list[Event]:
        now = self._clock()
        s = self._sessions.setdefault(session_id, Session())
        s.events = [e for e in s.events if now - e.at <= WINDOW_SECONDS]
        return s.events

    def correlate(self, session_id: str | None, kind: str, urls: list[str],
                  claimed_entity: str | None) -> tuple[list[Signal], str | None]:
        """Signals from earlier related events, plus the chain id this event joins."""
        if not self.enabled or not session_id:
            return [], None
        domains = {d for d in (_domain_of(u) for u in urls) if d}
        signals: list[Signal] = []
        linked: Event | None = None

        for prev in reversed(self._recent(session_id)):
            if prev.score < SUSPICIOUS_SCORE:
                continue
            mins = max(1, round((self._clock() - prev.at) / 60))
            # A link is tied to an earlier MESSAGE that carried it, never to an earlier check
            # of a link (e.g. the quick and deep check of the same page).
            if kind == "url" and prev.kind != "url" and domains & prev.domains:
                linked = prev
                signals.append(Signal(
                    code="chain.link_from_suspicious_message", severity=Severity.HIGH, source="chain",
                    message=f"This link came from a suspicious {prev.kind.upper()} you received {mins} min ago."))
                break
            if kind == "upi":
                linked = prev
                same_brand = claimed_entity and claimed_entity == prev.claimed_entity
                signals.append(Signal(
                    code="chain.payment_after_suspicious_event",
                    severity=Severity.CRITICAL if same_brand else Severity.HIGH, source="chain",
                    message=f"This payment comes {mins} min after a suspicious {prev.kind.upper()}"
                            + (f" that also claimed to be {claimed_entity}." if same_brand else ".")
                            + " Scams often lead from a message to a link to a payment."))
                break

        return signals, (linked.chain_id if linked else None)

    def record(self, session_id: str | None, kind: str, score: int, urls: list[str],
               claimed_entity: str | None, chain_id: str | None) -> str | None:
        if not self.enabled or not session_id:
            return None
        chain_id = chain_id or uuid.uuid4().hex[:12]
        domains = {d for d in (_domain_of(u) for u in urls) if d}
        self._recent(session_id).append(
            Event(kind, self._clock(), score, claimed_entity, domains, chain_id))
        return chain_id
