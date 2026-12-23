"""Deep URL checks with a fully mocked network (no real requests)."""

import os
from datetime import datetime, timedelta, timezone

import httpx
import pytest

from app.analyzers.deep_url import analyze_url_deep
from app.analyzers.network import NetworkInspector, parse_rdap
from app.models import Decision, SmsCheck, UrlCheck, VerificationLevel
from app.pipeline import Pipeline

NOW = datetime(2026, 11, 29, tzinfo=timezone.utc)
PUBLIC_IP = "93.184.216.34"


def rdap_aged(days_by_domain: dict[str, int]):
    def rdap(domain):
        if domain not in days_by_domain:
            return None
        created = (NOW - timedelta(days=days_by_domain[domain])).strftime("%Y-%m-%dT%H:%M:%SZ")
        return {"events": [{"eventAction": "registration", "eventDate": created}],
                "entities": [{"roles": ["registrar"], "vcardArray": ["vcard", [["fn", {}, "text", "Cheap Names Ltd"]]]}]}
    return rdap


def good_cert(host):
    return {"notBefore": "Jan  1 00:00:00 2026 GMT", "notAfter": "Dec 31 00:00:00 2026 GMT",
            "issuer": ((("organizationName", "Let's Encrypt"),),), "subject": ((("commonName", host),),),
            "subjectAltName": (("DNS", host),)}


def make_inspector(routes: dict[str, httpx.Response], ages=None, resolver=None, cert=good_cert):
    def handler(request: httpx.Request):
        key = str(request.url)
        if key not in routes:
            raise httpx.ConnectTimeout("timeout", request=request)
        return routes[key]
    return NetworkInspector(
        transport=httpx.MockTransport(handler),
        rdap=rdap_aged(ages or {}),
        cert=cert,
        resolver=resolver or (lambda host: [PUBLIC_IP]),
        now=lambda: NOW,
    )


def redirect(to):
    return httpx.Response(302, headers={"location": to})


def page(html, status=200):
    return httpx.Response(status, headers={"content-type": "text/html"}, text=html)


PHISH_FORM = "<html><form><input name=u><input type='password' name=p></form>Enter card number and CVV</html>"


def codes(result):
    return {s.code for s in result.signals}


def test_parse_rdap():
    age, registrar = parse_rdap(rdap_aged({"x.com": 3})("x.com"), NOW)
    assert age == 3 and registrar == "Cheap Names Ltd"


def test_shortener_to_new_phishing_page():
    insp = make_inspector({
        "https://bit.ly/abc": redirect("https://track.example-click.com/r?id=1"),
        "https://track.example-click.com/r?id=1": redirect("https://hdfc-netbank-secure.top/login"),
        "https://hdfc-netbank-secure.top/login": page(PHISH_FORM),
    }, ages={"hdfc-netbank-secure.top": 2})
    r = analyze_url_deep("https://bit.ly/abc", insp)

    assert {"net.new_domain", "net.page_asks_credentials", "url.brand_in_unofficial_domain"} <= codes(r)
    assert r.passport.claimed_entity == "HDFC Bank"
    assert r.passport.level == VerificationLevel.MISMATCH
    assert r.passport.observed["domain_age_days"] == "2"
    assert {"password", "card"} <= set(r.requested)


def test_shortener_to_official_site_is_allowed():
    insp = make_inspector({
        "https://bit.ly/sbi": redirect("https://www.onlinesbi.sbi/"),
        "https://www.onlinesbi.sbi/": page("<html>Welcome <input type=password></html>"),
    })
    v = Pipeline(inspector=insp).check_url(UrlCheck(url="https://bit.ly/sbi", deep=True))
    assert v.passport.level == VerificationLevel.VERIFIED
    assert v.decision == Decision.ALLOW


def test_official_domain_open_redirect_to_phish_is_not_official():
    insp = make_inspector({
        "https://www.hdfcbank.com/redirect?u=x": redirect("https://login-verify.xyz/"),
        "https://login-verify.xyz/": page(PHISH_FORM),
    }, ages={"login-verify.xyz": 1})
    r = analyze_url_deep("https://www.hdfcbank.com/redirect?u=x", insp)
    assert "url.official_domain" not in codes(r)
    assert r.passport.level == VerificationLevel.MISMATCH
    assert "net.page_asks_credentials" in codes(r)


def test_meta_refresh_is_followed():
    insp = make_inspector({
        "https://a-site.com/": page('<meta http-equiv="refresh" content="0;url=https://b-site.com/x">'),
        "https://b-site.com/x": page("<html>hi</html>"),
    }, ages={"b-site.com": 4000})
    r = analyze_url_deep("https://a-site.com/", insp)
    assert "net.cross_site_redirect" in codes(r)


def test_private_address_is_refused():
    insp = make_inspector({}, resolver=lambda host: ["127.0.0.1"])
    r = analyze_url_deep("http://internal.example/admin", insp)
    assert "net.private_address" in codes(r)


def test_bad_certificate():
    import ssl

    def bad_cert(host):
        err = ssl.SSLCertVerificationError("bad")
        err.verify_message = "self-signed certificate"
        raise err

    insp = make_inspector({"https://pay-now-portal.com/": page("<html>pay</html>")},
                          ages={"pay-now-portal.com": 900}, cert=bad_cert)
    r = analyze_url_deep("https://pay-now-portal.com/", insp)
    assert "net.bad_certificate" in codes(r)


def test_timeout_gives_caution_not_allow():
    insp = make_inspector({}, ages={})  # every request times out, no RDAP data
    v = Pipeline(inspector=insp).check_url(UrlCheck(url="https://some-unknown-shop.com/", deep=True))
    assert "net.incomplete" in {s.code for s in v.signals}
    assert v.decision == Decision.CAUTION


def test_sms_deep_check_uses_final_page():
    insp = make_inspector({
        "http://bit.ly/kyc9": redirect("https://kyc-update-portal.top/sbi"),
        "https://kyc-update-portal.top/sbi": page(PHISH_FORM),
    }, ages={"kyc-update-portal.top": 1})
    v = Pipeline(inspector=insp).check_sms(SmsCheck(
        sender="VK-NOTICE", body="Your account is suspended. Complete KYC at bit.ly/kyc9", deep=True))
    assert v.decision == Decision.BLOCK
    assert "net.new_domain" in {s.code for s in v.signals}


@pytest.mark.skipif(not os.getenv("FRAUDSTRIKE_LIVE"), reason="set FRAUDSTRIKE_LIVE=1 to hit the real network")
def test_live_official_site():
    v = Pipeline().check_url(UrlCheck(url="https://www.hdfcbank.com", deep=True))
    assert v.decision == Decision.ALLOW


def test_bank_in_domains_are_separate_sites():
    from app.registry import registered_domain
    assert registered_domain("www.hdfc.bank.in") == "hdfc.bank.in"
    assert registered_domain("onlinesbi.sbi.bank.in") == "sbi.bank.in"


def test_unresolvable_host_is_incomplete_not_private():
    def no_dns(host):
        raise OSError("nodename nor servname provided")
    insp = make_inspector({}, resolver=no_dns)
    r = analyze_url_deep("https://does-not-exist-shop.com/", insp)
    assert "net.private_address" not in codes(r)
    assert "net.incomplete" in codes(r)
