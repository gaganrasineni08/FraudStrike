"""Threat Relationship Graph (persistent, SQLite).

Long-term memory across sessions, complementing the short-term chain tracker:
every checked object leaves its *indicators* (domains, sender, UPI ID, phone
numbers in the text) as nodes, linked by edges when they appear together.
A new check that touches an indicator from an earlier blocked scam - or one
connected to it - gets a signal.

Privacy: only indicators are stored, never message text. Phone numbers and UPI
IDs can identify people, so they are stored as salted SHA-256 hashes.
Poisoning guard: official registry domains/sender IDs are never stored as bad,
and only verdicts with score >= BAD_SCORE mark a node as bad.
"""

from __future__ import annotations

import hashlib
import os
import sqlite3
import threading
import time
from dataclasses import dataclass

from app.analyzers.url import SHORTENERS
from app.models import Severity, Signal
from app.registry import Registry, get_registry

BAD_SCORE = 70
HASHED_TYPES = {"phone", "vpa"}
SCHEMA = """
CREATE TABLE IF NOT EXISTS nodes (
    id TEXT PRIMARY KEY, type TEXT NOT NULL, label TEXT NOT NULL,
    first_seen REAL, last_seen REAL, times_seen INTEGER DEFAULT 0,
    max_score INTEGER DEFAULT 0, bad_count INTEGER DEFAULT 0
);
CREATE TABLE IF NOT EXISTS edges (
    a TEXT NOT NULL, b TEXT NOT NULL, first_seen REAL, times_seen INTEGER DEFAULT 0,
    PRIMARY KEY (a, b)
);
CREATE INDEX IF NOT EXISTS edges_b ON edges(b);
"""


@dataclass(frozen=True)
class Indicator:
    type: str   # domain | sender | vpa | phone
    value: str

    def node_id(self, salt: str) -> str:
        if self.type in HASHED_TYPES:
            return f"{self.type}:" + hashlib.sha256((salt + self.value.lower()).encode()).hexdigest()[:24]
        return f"{self.type}:{self.value.lower()}"

    def label(self) -> str:
        if self.type == "phone":
            return f"phone …{self.value[-4:]}"
        if self.type == "vpa":
            user, _, handle = self.value.partition("@")
            return f"UPI {user[:2]}…@{handle}"
        return self.value.lower()


class ThreatGraph:
    def __init__(self, path: str = ":memory:", salt: str | None = None, registry: Registry | None = None):
        if path != ":memory:":
            os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.executescript(SCHEMA)
        self.salt = salt or os.getenv("PREGUARD_GRAPH_SALT", "preguard-dev-salt")
        self.registry = registry or get_registry()
        self._lock = threading.Lock()

    def _trusted(self, ind: Indicator) -> bool:
        """Indicators that must never be marked bad (official, or shared by everyone)."""
        if ind.type == "domain":
            return self.registry.by_domain(ind.value) is not None or ind.value.lower() in SHORTENERS
        if ind.type == "sender":
            return self.registry.by_sms_header(ind.value) is not None
        return False

    # ---------- read: before the verdict ----------

    def lookup(self, indicators: list[Indicator]) -> list[Signal]:
        signals: list[Signal] = []
        ids = {i.node_id(self.salt): i for i in indicators if not self._trusted(i)}
        if not ids:
            return signals
        with self._lock:
            q = ",".join("?" * len(ids))
            direct = self.db.execute(
                f"SELECT id, label, bad_count FROM nodes WHERE id IN ({q}) AND bad_count > 0",
                list(ids)).fetchall()
            hit_ids = {row[0] for row in direct}
            for node_id, label, bad in direct:
                signals.append(Signal(
                    code="graph.known_bad_indicator",
                    severity=Severity.CRITICAL if bad >= 2 else Severity.HIGH, source="graph",
                    message=f"{_cap(label)} was part of {bad} earlier scam(s) PreGuard blocked."))
            rest = [i for i in ids if i not in hit_ids]
            if rest:
                q = ",".join("?" * len(rest))
                linked = self.db.execute(
                    f"""SELECT DISTINCT n.label FROM edges e
                        JOIN nodes n ON n.id = CASE WHEN e.a IN ({q}) THEN e.b ELSE e.a END
                        WHERE (e.a IN ({q}) OR e.b IN ({q})) AND n.bad_count > 0 LIMIT 3""",
                    rest * 3).fetchall()
                if linked:
                    names = ", ".join(r[0] for r in linked)
                    signals.append(Signal(
                        code="graph.linked_to_known_bad", severity=Severity.MEDIUM, source="graph",
                        message=f"This has appeared together with indicators from earlier scams ({names})."))
        return signals

    # ---------- write: after the verdict ----------

    def record(self, indicators: list[Indicator], score: int) -> None:
        now = time.time()
        bad = score >= BAD_SCORE
        nodes = []
        for ind in dict.fromkeys(indicators):
            nodes.append((ind.node_id(self.salt), ind.type, ind.label(),
                          int(bad and not self._trusted(ind))))
        with self._lock, self.db:
            for node_id, typ, label, is_bad in nodes:
                self.db.execute(
                    """INSERT INTO nodes (id, type, label, first_seen, last_seen, times_seen, max_score, bad_count)
                       VALUES (?, ?, ?, ?, ?, 1, ?, ?)
                       ON CONFLICT(id) DO UPDATE SET last_seen = excluded.last_seen,
                         times_seen = times_seen + 1, max_score = MAX(max_score, excluded.max_score),
                         bad_count = bad_count + excluded.bad_count""",
                    (node_id, typ, label, now, now, score, is_bad))
            ids = sorted(n[0] for n in nodes)
            for i, a in enumerate(ids):
                for b in ids[i + 1:]:
                    self.db.execute(
                        """INSERT INTO edges (a, b, first_seen, times_seen) VALUES (?, ?, ?, 1)
                           ON CONFLICT(a, b) DO UPDATE SET times_seen = times_seen + 1""", (a, b, now))

    def stats(self) -> dict:
        with self._lock:
            n, bad = self.db.execute("SELECT COUNT(*), SUM(bad_count > 0) FROM nodes").fetchone()
            e = self.db.execute("SELECT COUNT(*) FROM edges").fetchone()[0]
        return {"nodes": n, "bad_nodes": bad or 0, "edges": e}


def _cap(s: str) -> str:
    return s[:1].upper() + s[1:]
