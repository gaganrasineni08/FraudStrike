"""Glue: analyzers -> provenance -> chain + graph correlation -> risk engine -> record."""

from __future__ import annotations

import re
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlsplit

from app.analyzers.deep_url import analyze_url_deep
from app.analyzers.network import NetworkInspector
from app.analyzers.sms import PHONE_RE, analyze_sms
from app.analyzers.upi import analyze_upi
from app.analyzers.url import SHORTENERS, analyze_url
from app.engine.chain import ChainTracker
from app.engine.graph import Indicator, ThreatGraph
from app.engine.provenance import build_passport
from app.engine.risk import assess
from app.models import AnalyzerResult, SmsCheck, UpiCheck, UrlCheck, Verdict
from app.registry import is_phone_number, normalise_sender, registered_domain

MAX_LINKS_PER_MESSAGE = 3


def _host(url: str) -> str | None:
    try:
        return urlsplit(url if "://" in url else "http://" + url).hostname
    except ValueError:
        return None


def domain_indicators(urls: list[str]) -> list[Indicator]:
    out = []
    for u in urls:
        h = _host(u)
        if h:
            d = registered_domain(h)
            if d not in SHORTENERS:
                out.append(Indicator("domain", d))
    return out


class Pipeline:
    def __init__(self, correlation: bool = True, inspector: NetworkInspector | None = None,
                 graph: ThreatGraph | None = None):
        self.correlation = correlation
        self.chains = ChainTracker(enabled=correlation)
        self.graph = graph if graph is not None else ThreatGraph(":memory:")
        self._inspector = inspector

    @property
    def inspector(self) -> NetworkInspector:
        if self._inspector is None:  # created lazily so offline use never opens a client
            self._inspector = NetworkInspector()
        return self._inspector

    def _run(self, result: AnalyzerResult, indicators: list[Indicator], session_id, ctx) -> Verdict:
        extra, chain_id = self.chains.correlate(
            session_id, result.kind, result.extracted_urls, result.passport.claimed_entity)
        if self.correlation:
            extra += self.graph.lookup(indicators)
        verdict = assess(result, ctx, extra=extra, chain_id=chain_id)
        verdict.chain_id = self.chains.record(
            session_id, result.kind, verdict.score, result.extracted_urls,
            result.passport.claimed_entity, chain_id)
        self.graph.record(indicators, verdict.score)
        return verdict

    # ---------------- URL ----------------

    def check_url(self, req: UrlCheck) -> Verdict:
        result = analyze_url_deep(req.url, self.inspector) if req.deep else analyze_url(req.url)
        obs = result.passport.observed
        passport, signals = build_passport(
            result.passport.claimed_entity, obs,
            website_host=obs.get("host"),
            cert_subject=obs.get("certificate_subject") if req.deep else None)
        result.passport = passport
        result.signals += signals
        return self._run(result, domain_indicators(result.extracted_urls), req.session_id, req.context)

    # ---------------- SMS ----------------

    def check_sms(self, req: SmsCheck) -> Verdict:
        result = analyze_sms(req.sender, req.body)
        links = result.extracted_urls[:MAX_LINKS_PER_MESSAGE]
        if req.deep and links:
            with ThreadPoolExecutor(max_workers=len(links)) as pool:
                url_results = list(pool.map(lambda u: analyze_url_deep(u, self.inspector), links))
        else:
            url_results = [analyze_url(u) for u in links]

        # Within-message correlation: the message is judged together with where its links lead.
        seen = {s.code for s in result.signals}
        for ur in url_results:
            for s in ur.signals:
                if s.code not in {"url.no_https", "url.official_domain"} and s.code not in seen:
                    result.signals.append(s)
                    seen.add(s.code)
            result.extracted_urls = list(dict.fromkeys(result.extracted_urls + ur.extracted_urls))
            result.requested = sorted(set(result.requested) | set(ur.requested))

        link_hosts = [ur.passport.observed["host"] for ur in url_results if ur.passport.observed.get("host")]
        passport, signals = build_passport(
            result.passport.claimed_entity, result.passport.observed,
            sender=req.sender, link_hosts=link_hosts)
        result.passport = passport
        # The provenance signal about the sender replaces the analyzer's own sender signal.
        result.signals += [s for s in signals if s.code not in seen]

        indicators = domain_indicators(result.extracted_urls)
        if is_phone_number(req.sender):
            indicators.append(Indicator("phone", re.sub(r"\D", "", req.sender)[-10:]))
        elif req.sender.strip():
            indicators.append(Indicator("sender", normalise_sender(req.sender)))
        indicators += [Indicator("phone", re.sub(r"\D", "", p)[-10:]) for p in PHONE_RE.findall(req.body)]
        return self._run(result, indicators, req.session_id, req.context)

    # ---------------- UPI ----------------

    def check_upi(self, req: UpiCheck) -> Verdict:
        result = analyze_upi(uri=req.uri, payee_vpa=req.payee_vpa, payee_name=req.payee_name,
                             claimed_merchant=req.claimed_merchant,
                             is_collect_request=req.is_collect_request, note=req.note)
        vpa = result.passport.observed.get("payee_vpa")
        if result.passport.claimed_entity and vpa:
            passport, _ = build_passport(result.passport.claimed_entity, result.passport.observed, vpa=vpa)
            if passport.evidence:
                result.passport = passport
        indicators = [Indicator("vpa", vpa)] if vpa else []
        return self._run(result, indicators, req.session_id, req.context)
