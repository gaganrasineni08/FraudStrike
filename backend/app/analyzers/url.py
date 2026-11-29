"""URL analyzer: offline lexical, lookalike and brand-impersonation checks.

Network checks (domain age, redirect chain, certificate, page rendering) come
later in a separate module so this one stays fast and deterministic.
"""

from __future__ import annotations

import ipaddress
import re
from urllib.parse import unquote, urlsplit

from app.models import AnalyzerResult, Severity, Signal, TrustPassport, VerificationLevel
from app.registry import Registry, get_registry, registered_domain, _extract

SHORTENERS = {
    "bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy",
    "shorturl.at", "ow.ly", "tiny.cc", "rebrand.ly", "s.id", "v.gd",
}
RISKY_TLDS = {"xyz", "top", "click", "buzz", "icu", "rest", "cfd", "sbs", "monster", "cyou", "zip", "mov"}
LURE_WORDS = {"login", "signin", "verify", "kyc", "update", "secure", "account", "reward",
              "refund", "bonus", "blocked", "suspend", "pan", "aadhaar", "otp", "claim"}
HOMOGLYPHS = str.maketrans({"0": "o", "1": "l", "3": "e", "5": "s", "@": "a", "$": "s"})


def _src(code: str, sev: Severity, msg: str) -> Signal:
    return Signal(code=code, severity=sev, message=msg, source="url")


def normalise_url(raw: str) -> str:
    raw = raw.strip()
    if not re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*://", raw):
        raw = "http://" + raw
    return raw


def levenshtein(a: str, b: str) -> int:
    if a == b:
        return 0
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def analyze_url(raw_url: str, registry: Registry | None = None) -> AnalyzerResult:
    registry = registry or get_registry()
    url = normalise_url(raw_url)
    parts = urlsplit(url)
    host = (parts.hostname or "").lower()
    signals: list[Signal] = []
    passport = TrustPassport(observed={"host": host})

    if not host:
        signals.append(_src("url.unparseable", Severity.MEDIUM, "The link could not be read properly."))
        return AnalyzerResult(kind="url", signals=signals, passport=passport, extracted_urls=[raw_url])

    reg_domain = registered_domain(host)
    passport.observed["registered_domain"] = reg_domain
    owner = registry.by_domain(host)

    # --- Verified official domain: strong positive evidence -----------------
    if owner:
        passport.claimed_entity = owner.name
        passport.level = VerificationLevel.VERIFIED
        signals.append(_src("url.official_domain", Severity.INFO,
                            f"{reg_domain} is an official domain of {owner.name}."))
        if parts.scheme != "https":
            signals.append(_src("url.no_https", Severity.LOW,
                                "The official site is being opened without HTTPS."))
        return AnalyzerResult(kind="url", signals=signals, passport=passport, extracted_urls=[url])

    # --- Structural red flags ----------------------------------------------
    try:
        ipaddress.ip_address(host)
        signals.append(_src("url.ip_host", Severity.HIGH,
                            "The link points to a raw IP address instead of a named website."))
    except ValueError:
        pass

    if "@" in parts.netloc:
        signals.append(_src("url.userinfo_trick", Severity.HIGH,
                            "The link uses an '@' trick to hide the real destination."))

    if "xn--" in host:
        signals.append(_src("url.punycode", Severity.HIGH,
                            "The address uses look-alike international characters."))

    if reg_domain in SHORTENERS:
        signals.append(_src("url.shortener", Severity.MEDIUM,
                            "This is a shortened link; the real destination is hidden until it is followed."))

    tld = _extract(host).suffix.split(".")[-1]
    if tld in RISKY_TLDS:
        signals.append(_src("url.risky_tld", Severity.LOW,
                            f"The '.{tld}' ending is frequently used by scam sites."))

    if host.count(".") >= 4 or len(host) > 50:
        signals.append(_src("url.long_host", Severity.LOW, "The website address is unusually long or deeply nested."))

    if parts.scheme == "http":
        signals.append(_src("url.no_https", Severity.LOW, "The link does not use HTTPS."))

    # --- Brand impersonation & lookalikes -----------------------------------
    full_text = unquote(f"{host} {parts.path} {parts.query}")
    claimed = registry.mentioned_in(full_text.translate(HOMOGLYPHS))
    lookalike = _find_lookalike(host, registry)

    if lookalike and lookalike is not claimed:
        claimed = claimed or lookalike
    if claimed:
        passport.claimed_entity = claimed.name
        passport.level = VerificationLevel.MISMATCH
        brand_in_host = registry.mentioned_in(host.translate(HOMOGLYPHS)) is claimed
        if lookalike:
            signals.append(_src("url.lookalike_domain", Severity.CRITICAL,
                                f"'{reg_domain}' imitates an official {claimed.name} address "
                                f"({', '.join(claimed.domains[:2])})."))
        elif brand_in_host:
            signals.append(_src("url.brand_in_unofficial_domain", Severity.HIGH,
                                f"The address uses the name '{claimed.name}' but {reg_domain} "
                                f"is not an official {claimed.name} domain."))
        else:
            signals.append(_src("url.brand_in_path", Severity.MEDIUM,
                                f"The link mentions {claimed.name} but goes to {reg_domain}, "
                                "which they do not own."))

    words = set(re.findall(r"[a-z]+", full_text.lower()))
    lures = sorted(words & LURE_WORDS)
    if lures:
        sev = Severity.MEDIUM if claimed else Severity.LOW
        signals.append(_src("url.lure_words", sev,
                            f"The link uses pressure words often seen in scams: {', '.join(lures)}."))

    return AnalyzerResult(kind="url", signals=signals, passport=passport, extracted_urls=[url])


def _find_lookalike(host: str, registry: Registry):
    """Return the entity whose official domain this host imitates (typo or homoglyph)."""
    label = _extract(host).domain.lower()
    swapped = label.translate(HOMOGLYPHS)
    for entity in registry.entities:
        for d in entity.domains:
            official = _extract(d).domain.lower()
            if len(official) < 4 or label == official:
                continue
            if swapped == official:
                return entity  # homoglyph: hdfcbank -> hdfcb4nk style
            if len(official) <= 5:
                continue  # short names (axis, sbi): edit distance gives too many false positives
            dist = levenshtein(label, official)
            if dist <= (1 if len(official) <= 7 else 2):
                return entity
    return None
