"""Trusted Entity Registry: official domains, SMS sender headers and UPI handles."""

from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from functools import lru_cache
from pathlib import Path

import tldextract

DATA_FILE = Path(__file__).parent / "data" / "trusted_entities.json"

# Use the bundled public-suffix snapshot; never fetch it over the network.
# bank.in / fin.in are India's newer restricted zones for banks and financial
# firms; the bundled snapshot may not list them, which would make every bank
# look like the same site "bank.in".
_extract = tldextract.TLDExtract(suffix_list_urls=(), extra_suffixes=["bank.in", "fin.in"])


def registered_domain(host: str) -> str:
    """'login.sbi.co.in' -> 'sbi.co.in'. Falls back to the host itself."""
    ext = _extract(host.lower().strip("."))
    return ext.registered_domain or ext.domain or host.lower()


@dataclass
class Entity:
    id: str
    name: str
    category: str
    brand_keywords: list[str]
    domains: list[str]
    sms_headers: list[str]
    official_vpas: list[str] = field(default_factory=list)

    def owns_domain(self, host: str) -> bool:
        host = host.lower().strip(".")
        return any(host == d or host.endswith("." + d) for d in self.domains)


class Registry:
    def __init__(self, entities: list[Entity]):
        self.entities = entities

    @classmethod
    def load(cls, path: Path = DATA_FILE) -> "Registry":
        raw = json.loads(path.read_text())
        return cls([Entity(**e) for e in raw["entities"]])

    def by_name(self, name: str | None) -> Entity | None:
        return next((e for e in self.entities if e.name == name), None) if name else None

    def by_domain(self, host: str) -> Entity | None:
        return next((e for e in self.entities if e.owns_domain(host)), None)

    def by_sms_header(self, sender: str) -> Entity | None:
        header = normalise_sender(sender)
        return next((e for e in self.entities if header in {h.upper() for h in e.sms_headers}), None)

    def mentioned_in(self, text: str) -> Entity | None:
        """Which entity does this text claim to be / talk about? Matches whole brand tokens."""
        tokens = set(re.findall(r"[a-z0-9]+", text.lower()))
        joined = re.sub(r"[^a-z0-9]", "", text.lower())
        for e in self.entities:
            for kw in e.brand_keywords:
                if kw in tokens or (len(kw) >= 5 and kw in joined):
                    return e
        return None


def normalise_sender(sender: str) -> str:
    """'VM-HDFCBK-S' / 'AX-HDFCBK' / 'HDFCBK' -> 'HDFCBK'."""
    parts = [p for p in re.split(r"[-\s]", sender.strip().upper()) if p]
    if not parts:
        return ""
    # DLT format is <2-char operator/circle>-<6-char header>[-<suffix>]
    if len(parts) >= 2 and len(parts[0]) == 2:
        return parts[1]
    return parts[0]


def is_phone_number(sender: str) -> bool:
    digits = re.sub(r"[^\d]", "", sender)
    return len(digits) >= 10 and not re.search(r"[A-Za-z]", sender)


@lru_cache(maxsize=1)
def get_registry() -> Registry:
    return Registry.load()
