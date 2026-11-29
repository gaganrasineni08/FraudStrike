from fastapi.testclient import TestClient

from app.main import app
from app.models import Decision, DeviceContext, SmsCheck, UpiCheck, UrlCheck
from app.pipeline import Pipeline

client = TestClient(app)

SCAM_SMS = "Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"


def test_health():
    assert client.get("/health").json() == {"status": "ok"}


def test_official_url_allowed():
    v = client.post("/check/url", json={"url": "https://www.onlinesbi.sbi"}).json()
    assert v["decision"] == "allow"


def test_scam_sms_blocked_with_explanation():
    v = client.post("/check/sms", json={"sender": "+919876543210", "body": SCAM_SMS}).json()
    assert v["decision"] == "block"
    exp = v["explanation"]
    assert "State Bank of India" in exp["who"]
    assert "NOT match" in exp["where"]
    assert exp["why"] and exp["should"].startswith("Do not continue")


def test_genuine_otp_sms_allowed():
    v = client.post("/check/sms", json={
        "sender": "AX-HDFCBK",
        "body": "123456 is your OTP for txn of Rs 500. Do not share OTP with anyone. -HDFC Bank"}).json()
    assert v["decision"] == "allow"


def test_screen_sharing_during_payment_blocks():
    v = client.post("/check/upi", json={
        "uri": "upi://pay?pa=shop@okaxis&pn=Ravi%20Stores&am=250",
        "context": {"screen_sharing": True}}).json()
    assert v["decision"] == "block"


def test_unknown_merchant_payment_is_not_blocked():
    v = client.post("/check/upi", json={"uri": "upi://pay?pa=ravistores@okaxis&pn=Ravi%20Stores&am=250"}).json()
    assert v["decision"] == "allow"


def test_chain_correlation_raises_risk():
    """RQ1 in miniature: the same link is riskier when it came from a scam SMS."""
    url = "https://secure-netbanking-portal.top/login"

    alone = Pipeline(correlation=True).check_url(UrlCheck(url=url, session_id="s1"))

    p = Pipeline(correlation=True)
    p.check_sms(SmsCheck(sender="+919876543210",
                         body=f"SBI alert: your account is suspended. Verify immediately {url}",
                         session_id="s2"))
    chained = p.check_url(UrlCheck(url=url, session_id="s2"))

    assert "chain.link_from_suspicious_message" in {s.code for s in chained.signals}
    assert chained.score > alone.score
    assert chained.chain_id is not None


def test_payment_after_scam_sms_is_flagged_and_correlation_can_be_disabled():
    def run(correlation: bool):
        p = Pipeline(correlation=correlation)
        p.check_sms(SmsCheck(sender="+919876543210", body=SCAM_SMS, session_id="s"))
        return p.check_upi(UpiCheck(uri="upi://pay?pa=kycdesk@ybl&pn=SBI%20KYC&am=10", session_id="s"))

    with_chain, without_chain = run(True), run(False)
    assert with_chain.decision == Decision.BLOCK
    assert "chain.payment_after_suspicious_event" in {s.code for s in with_chain.signals}
    assert with_chain.score > without_chain.score


def test_rechecking_the_same_link_is_not_self_correlated():
    """The extension checks a page twice (quick, then deep): that must not look like a chain."""
    p = Pipeline()
    url = "http://sbi-kyc-update.in/login"
    p.check_url(UrlCheck(url=url, session_id="tab"))
    again = p.check_url(UrlCheck(url=url, session_id="tab"))
    assert "chain.link_from_suspicious_message" not in {s.code for s in again.signals}


def test_impersonating_domain_is_at_least_verify():
    v = Pipeline().check_url(UrlCheck(url="http://sbi-kyc-update.in/login"))
    assert v.decision in (Decision.VERIFY, Decision.BLOCK)


def test_article_that_mentions_a_bank_is_not_escalated():
    v = Pipeline().check_url(UrlCheck(url="https://news-site.com/business/sbi-raises-fd-rates"))
    assert v.decision in (Decision.ALLOW, Decision.CAUTION)
