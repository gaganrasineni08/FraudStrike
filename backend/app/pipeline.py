"""Glue: analyzer -> chain correlation -> risk engine -> chain record."""

from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor

from app.analyzers.deep_url import analyze_url_deep
from app.analyzers.network import NetworkInspector
from app.analyzers.sms import analyze_sms
from app.analyzers.upi import analyze_upi
from app.analyzers.url import analyze_url
from app.engine.chain import ChainTracker
from app.engine.risk import assess
from app.models import AnalyzerResult, SmsCheck, UpiCheck, UrlCheck, Verdict

MAX_LINKS_PER_MESSAGE = 3


class Pipeline:
    def __init__(self, correlation: bool = True, inspector: NetworkInspector | None = None):
        self.chains = ChainTracker(enabled=correlation)
        self._inspector = inspector

    @property
    def inspector(self) -> NetworkInspector:
        if self._inspector is None:  # created lazily so offline use never opens a client
            self._inspector = NetworkInspector()
        return self._inspector

    def _run(self, result: AnalyzerResult, session_id, ctx) -> Verdict:
        extra, chain_id = self.chains.correlate(
            session_id, result.kind, result.extracted_urls, result.passport.claimed_entity)
        verdict = assess(result, ctx, extra=extra, chain_id=chain_id)
        verdict.chain_id = self.chains.record(
            session_id, result.kind, verdict.score, result.extracted_urls,
            result.passport.claimed_entity, chain_id)
        return verdict

    def check_url(self, req: UrlCheck) -> Verdict:
        result = analyze_url_deep(req.url, self.inspector) if req.deep else analyze_url(req.url)
        return self._run(result, req.session_id, req.context)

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
                if s.code != "url.no_https" and s.code not in seen:
                    result.signals.append(s)
                    seen.add(s.code)
            result.extracted_urls = list(dict.fromkeys(result.extracted_urls + ur.extracted_urls))
            result.requested = sorted(set(result.requested) | set(ur.requested))
        return self._run(result, req.session_id, req.context)

    def check_upi(self, req: UpiCheck) -> Verdict:
        result = analyze_upi(uri=req.uri, payee_vpa=req.payee_vpa, payee_name=req.payee_name,
                             claimed_merchant=req.claimed_merchant,
                             is_collect_request=req.is_collect_request, note=req.note)
        return self._run(result, req.session_id, req.context)
