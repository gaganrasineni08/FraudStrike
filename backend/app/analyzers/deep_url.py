"""Deep URL check: offline analysis + network evidence -> one AnalyzerResult."""

from __future__ import annotations

from app.analyzers.network import NetworkInspector, NetworkReport
from app.analyzers.url import SHORTENERS, analyze_url
from app.models import AnalyzerResult, Severity, Signal, VerificationLevel
from app.registry import Registry, get_registry, registered_domain
from urllib.parse import urlsplit


def _sig(code: str, sev: Severity, msg: str) -> Signal:
    return Signal(code=code, severity=sev, message=msg, source="network")


def network_signals(report: NetworkReport, official: bool) -> list[Signal]:
    out: list[Signal] = []
    if report.blocked:
        out.append(_sig("net.private_address", Severity.HIGH,
                        "The link points to a private or unreachable network address."))
        return out

    start_domain = registered_domain(urlsplit(report.start_url).hostname or "")
    redirects = max(0, len(report.hops) - 1)
    if report.domain and report.domain != start_domain:
        if start_domain in SHORTENERS:
            out.append(_sig("net.shortener_resolved", Severity.INFO,
                            f"The shortened link actually leads to {report.domain}."))
        elif not official:
            out.append(_sig("net.cross_site_redirect", Severity.MEDIUM,
                            f"The link secretly redirects from {start_domain} to a different site, "
                            f"{report.domain}."))
    if redirects >= 3 and not official:
        out.append(_sig("net.many_redirects", Severity.LOW,
                        f"The link bounces through {redirects} redirects before reaching the page."))

    if not official:
        age = report.domain_age_days
        if age is not None and age < 30:
            out.append(_sig("net.new_domain", Severity.HIGH,
                            f"The website {report.domain} was registered only {age} day(s) ago. "
                            "Scam sites are usually brand new."))
        elif age is not None and age < 180:
            out.append(_sig("net.young_domain", Severity.MEDIUM,
                            f"The website {report.domain} is less than 6 months old ({age} days)."))

        if report.cert_error:
            out.append(_sig("net.bad_certificate", Severity.HIGH,
                            f"The site's security certificate is not valid ({report.cert_error})."))
        elif report.cert and report.cert["issued_days_ago"] <= 7:
            out.append(_sig("net.fresh_certificate", Severity.LOW,
                            "The site's certificate was issued in the last week. Note: a padlock only "
                            "means the connection is encrypted, not that the site is genuine."))

        asks = report.page_asks
        if asks:
            out.append(_sig("net.page_asks_credentials", Severity.HIGH,
                            f"The page asks for your {', '.join(asks)} on a site that is not an "
                            "official, verified domain."))

    if report.errors and not official:
        out.append(_sig("net.incomplete", Severity.LOW,
                        "Some checks could not finish (" + "; ".join(report.errors) +
                        "), so this result is incomplete."))
    return out


def analyze_url_deep(url: str, inspector: NetworkInspector,
                     registry: Registry | None = None) -> AnalyzerResult:
    registry = registry or get_registry()
    result = analyze_url(url, registry)
    report = inspector.inspect(result.extracted_urls[0] if result.extracted_urls else url)

    # Judge the page the user will actually land on.
    if report.final_url and registered_domain(urlsplit(report.final_url).hostname or "") != \
            result.passport.observed.get("registered_domain"):
        final = analyze_url(report.final_url, registry)
        start_claim = result.passport.claimed_entity
        result.signals.extend(s for s in final.signals if s.code not in {x.code for x in result.signals})
        result.passport = final.passport
        result.passport.observed["started_at"] = result.extracted_urls[0]
        if final.passport.level == VerificationLevel.VERIFIED:
            # The user lands on a verified official site: suspicion about the wrapper link is moot.
            moot = {"url.shortener", "url.brand_in_path", "url.brand_in_unofficial_domain",
                    "url.lookalike_domain", "url.lure_words"}
            result.signals = [s for s in result.signals if s.code not in moot or s in final.signals]
        else:
            # An official link that bounces to an unofficial site is not "official" any more.
            result.signals = [s for s in result.signals if s.code != "url.official_domain"]
            if start_claim:
                result.passport.claimed_entity = start_claim
                result.passport.level = VerificationLevel.MISMATCH
        result.extracted_urls.append(report.final_url)

    official = result.passport.level == VerificationLevel.VERIFIED
    if report.domain_age_days is not None:
        result.passport.observed["domain_age_days"] = str(report.domain_age_days)
    if report.registrar:
        result.passport.observed["registrar"] = report.registrar
    if report.cert:
        result.passport.observed["certificate_issuer"] = report.cert["issuer"]
        result.passport.observed["certificate_subject"] = report.cert["subject"]
    result.signals.extend(network_signals(report, official))
    result.requested = sorted(set(result.requested) | set(report.page_asks))
    return result
