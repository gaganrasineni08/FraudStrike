from app.engine.graph import Indicator, ThreatGraph
from app.engine.provenance import build_passport
from app.models import Decision, EvidenceStatus, SmsCheck, UpiCheck, UrlCheck, VerificationLevel
from app.pipeline import Pipeline


def codes(v):
    return {s.code for s in v.signals}


# ---------------- provenance ----------------

def test_registered_sender_and_official_link_is_verified():
    p, signals = build_passport("HDFC Bank", {}, sender="AX-HDFCBK", link_hosts=["netbanking.hdfcbank.com"])
    assert p.level == VerificationLevel.VERIFIED
    assert [e.status for e in p.evidence] == [EvidenceStatus.MATCH, EvidenceStatus.MATCH]
    assert not signals


def test_spoofed_sender_with_unbranded_bad_link():
    """Sender ID looks right, link has no brand in it - only provenance catches this."""
    p, signals = build_passport("HDFC Bank", {}, sender="AX-HDFCBK", link_hosts=["secure-login-portal.top"])
    assert p.level == VerificationLevel.MISMATCH
    assert {"provenance.link_not_official", "provenance.trusted_sender_bad_link"} <= {s.code for s in signals}


def test_other_banks_sender_is_mismatch():
    p, _ = build_passport("State Bank of India", {}, sender="VM-HDFCBK")
    assert p.level == VerificationLevel.MISMATCH
    assert "HDFC Bank" in p.evidence[0].detail


def test_shortened_link_is_unknown_not_mismatch():
    p, signals = build_passport("HDFC Bank", {}, sender="AX-HDFCBK", link_hosts=["bit.ly"])
    assert p.level == VerificationLevel.PARTIAL
    assert not signals


def test_certificate_naming_the_bank_supports_claim():
    p, _ = build_passport("HDFC Bank", {}, website_host="www.hdfc.bank.in",
                          cert_subject="HDFC Bank Limited, www.hdfc.bank.in")
    assert p.level == VerificationLevel.VERIFIED
    assert {e.check for e in p.evidence} == {"website_domain", "certificate"}


def test_unbranded_link_in_bank_sms_end_to_end():
    v = Pipeline().check_sms(SmsCheck(
        sender="AX-HDFCBK", body="HDFC Bank: your card is blocked. Unblock now at secure-login-portal.top/x"))
    assert v.passport.level == VerificationLevel.MISMATCH
    assert "provenance.trusted_sender_bad_link" in codes(v)
    assert v.decision == Decision.BLOCK
    assert "not an official HDFC Bank domain" in v.explanation.where


# ---------------- threat graph ----------------

SCAM = ("Dear SBI customer, your account will be blocked today. Update KYC now: "
        "sbi-kyc-update.in/verify or call 9123456780")


def test_graph_remembers_bad_domain_across_sessions():
    p = Pipeline()
    p.check_sms(SmsCheck(sender="+919876543210", body=SCAM, session_id="victim-1"))

    # Days later, a different user opens the same domain directly, with no SMS in their session.
    v = p.check_url(UrlCheck(url="https://sbi-kyc-update.in/login", session_id="victim-2"))
    assert "graph.known_bad_indicator" in codes(v)


def test_graph_links_new_domain_via_shared_phone_number():
    p = Pipeline()
    p.check_sms(SmsCheck(sender="+919876543210", body=SCAM))
    # New campaign, new domain, but it reuses the same call-back number.
    v = p.check_sms(SmsCheck(sender="VK-OFFERS",
                             body="Congratulations! Claim your gift at gift-claim-now.in, help: 9123456780"))
    assert "graph.known_bad_indicator" in codes(v)  # the phone number itself was in a blocked scam


def test_graph_never_marks_official_or_shortener_domains_bad():
    g = ThreatGraph()
    g.record([Indicator("domain", "hdfcbank.com"), Indicator("domain", "bit.ly"),
              Indicator("domain", "evil-site.top")], score=95)
    assert g.lookup([Indicator("domain", "hdfcbank.com")]) == []
    assert g.lookup([Indicator("domain", "bit.ly")]) == []
    assert g.lookup([Indicator("domain", "evil-site.top")])


def test_graph_neighbour_signal():
    g = ThreatGraph()
    g.record([Indicator("domain", "evil-site.top"), Indicator("vpa", "kycdesk@ybl")], score=95)
    g.record([Indicator("vpa", "kycdesk@ybl"), Indicator("domain", "fresh-site.top")], score=10)
    # fresh-site.top was never blocked itself, but sits next to the bad UPI ID.
    sigs = g.lookup([Indicator("domain", "fresh-site.top")])
    assert [s.code for s in sigs] == ["graph.linked_to_known_bad"]


def test_graph_hashes_personal_identifiers():
    g = ThreatGraph()
    g.record([Indicator("phone", "9123456780"), Indicator("vpa", "ravi.k@okaxis")], score=95)
    rows = g.db.execute("SELECT id, label FROM nodes").fetchall()
    dump = repr(rows)
    assert "9123456780" not in dump and "ravi.k" not in dump


def test_graph_payment_to_known_scam_vpa_is_flagged():
    p = Pipeline()
    p.check_upi(UpiCheck(payee_vpa="refunddesk@ybl", is_collect_request=True, note="Refund of Rs 2000"))
    v = p.check_upi(UpiCheck(uri="upi://pay?pa=refunddesk@ybl&pn=Support&am=500"))
    assert "graph.known_bad_indicator" in codes(v)


def test_correlation_off_disables_graph_too():
    p = Pipeline(correlation=False)
    p.check_sms(SmsCheck(sender="+919876543210", body=SCAM))
    v = p.check_url(UrlCheck(url="https://sbi-kyc-update.in/login"))
    assert not any(c.startswith("graph.") for c in codes(v))
