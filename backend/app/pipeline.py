"""Glue: analyzer -> chain correlation -> risk engine -> chain record."""

from __future__ import annotations

from app.analyzers.sms import analyze_sms
from app.analyzers.upi import analyze_upi
from app.analyzers.url import analyze_url
from app.engine.chain import ChainTracker
from app.engine.risk import assess
from app.models import AnalyzerResult, SmsCheck, UpiCheck, UrlCheck, Verdict


class Pipeline:
    def __init__(self, correlation: bool = True):
        self.chains = ChainTracker(enabled=correlation)

    def _run(self, result: AnalyzerResult, session_id, ctx) -> Verdict:
        extra, chain_id = self.chains.correlate(
            session_id, result.kind, result.extracted_urls, result.passport.claimed_entity)
        verdict = assess(result, ctx, extra=extra, chain_id=chain_id)
        verdict.chain_id = self.chains.record(
            session_id, result.kind, verdict.score, result.extracted_urls,
            result.passport.claimed_entity, chain_id)
        return verdict

    def check_url(self, req: UrlCheck) -> Verdict:
        return self._run(analyze_url(req.url), req.session_id, req.context)

    def check_sms(self, req: SmsCheck) -> Verdict:
        result = analyze_sms(req.sender, req.body)
        # Analyse every link inside the message too (within-message correlation).
        for url in result.extracted_urls[:5]:
            url_result = analyze_url(url)
            result.signals.extend(s for s in url_result.signals if s.code != "url.no_https")
            result.extracted_urls = list(dict.fromkeys(result.extracted_urls + url_result.extracted_urls))
        return self._run(result, req.session_id, req.context)

    def check_upi(self, req: UpiCheck) -> Verdict:
        result = analyze_upi(uri=req.uri, payee_vpa=req.payee_vpa, payee_name=req.payee_name,
                             claimed_merchant=req.claimed_merchant,
                             is_collect_request=req.is_collect_request, note=req.note)
        return self._run(result, req.session_id, req.context)
