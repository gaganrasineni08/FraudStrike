import pytest

from app.analyzers.sms import analyze_sms, mask_otp
from app.analyzers.upi import analyze_upi, parse_upi_uri
from app.analyzers.url import analyze_url
from app.models import VerificationLevel
from app.registry import normalise_sender


def codes(result):
    return {s.code for s in result.signals}


# ---------------- URL ----------------

def test_official_domain_is_verified():
    r = analyze_url("https://netbanking.hdfcbank.com/login")
    assert r.passport.level == VerificationLevel.VERIFIED
    assert "url.official_domain" in codes(r)


def test_brand_in_unofficial_domain():
    r = analyze_url("sbi-kyc-update.in/verify")
    assert r.passport.claimed_entity == "State Bank of India"
    assert r.passport.level == VerificationLevel.MISMATCH
    assert "url.brand_in_unofficial_domain" in codes(r)
    assert "url.lure_words" in codes(r)


def test_typo_lookalike_domain():
    r = analyze_url("https://hdfcbnak.com/netbanking")
    assert "url.lookalike_domain" in codes(r)


def test_homoglyph_lookalike_domain():
    r = analyze_url("https://icic1bank.com")
    assert "url.lookalike_domain" in codes(r)


def test_short_brand_does_not_flag_unrelated_word():
    r = analyze_url("https://taxis.com")
    assert "url.lookalike_domain" not in codes(r)


def test_ip_shortener_and_at_trick():
    assert "url.ip_host" in codes(analyze_url("http://192.168.10.5/pay"))
    assert "url.shortener" in codes(analyze_url("https://bit.ly/3xyz"))
    assert "url.userinfo_trick" in codes(analyze_url("https://hdfcbank.com@evil.xyz/login"))


# ---------------- SMS ----------------

def test_sender_header_normalisation():
    assert normalise_sender("VM-HDFCBK-S") == "HDFCBK"
    assert normalise_sender("AX-SBIINB") == "SBIINB"
    assert normalise_sender("HDFCBK") == "HDFCBK"


def test_genuine_otp_sms_is_verified_and_not_a_request():
    r = analyze_sms("AX-HDFCBK", "123456 is your OTP for txn of Rs 500 at Amazon. Do not share OTP with anyone. -HDFC Bank")
    assert r.passport.level == VerificationLevel.VERIFIED
    assert "sms.asks_for_otp" not in codes(r)
    assert "sms.otp_message" in codes(r)


def test_kyc_scam_from_phone_number():
    body = "Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"
    r = analyze_sms("+919876543210", body)
    assert r.passport.level == VerificationLevel.MISMATCH
    assert {"sms.brand_from_phone_number", "sms.urgency", "sms.kyc", "sms.contains_link"} <= codes(r)
    assert any("sbi-kyc-update.in" in u for u in r.extracted_urls)


def test_otp_request_is_critical():
    r = analyze_sms("VK-AMZDEL", "Your refund is ready. Please share the OTP you receive with our agent.")
    assert "sms.asks_for_otp" in codes(r)


def test_otp_masking():
    assert "123456" not in mask_otp("Your OTP is 123456. Do not share.")


@pytest.mark.parametrize("body", [
    "Your appointment is confirmed for 5 pm. See you at the first floor desk.",
    "Courtesy reminder: your library books are due on Monday",
    "Sorry, I won't make it to dinner",
    "Sorry, I won’t make it to dinner",
])
def test_everyday_words_are_not_scam_cues(body):
    assert not {"sms.authority", "sms.reward"} & codes(analyze_sms("", body))


@pytest.mark.parametrize("body, code", [
    ("An FIR is registered against you.", "sms.authority"),
    ("Appear in court tomorrow", "sms.authority"),
    ("You have WON Rs 5 lakh!", "sms.reward"),
])
def test_short_cue_words_are_still_found(body, code):
    assert code in codes(analyze_sms("", body))


# ---------------- UPI ----------------

def test_parse_upi_uri():
    f = parse_upi_uri("upi://pay?pa=shop@okaxis&pn=Ravi%20Stores&am=250&tn=Groceries")
    assert f == {"pa": "shop@okaxis", "pn": "Ravi Stores", "am": "250", "tn": "Groceries"}


def test_collect_request_with_refund_lure():
    r = analyze_upi(payee_vpa="refunddesk@ybl", is_collect_request=True, note="Refund of Rs 2000")
    assert "upi.collect_request_receive_lure" in codes(r)


def test_brand_paid_to_personal_number_vpa():
    r = analyze_upi(uri="upi://pay?pa=9876543210@ybl&pn=HDFC%20Bank%20KYC&am=10")
    assert "upi.brand_to_personal_vpa" in codes(r)


def test_qr_merchant_name_mismatch():
    r = analyze_upi(uri="upi://pay?pa=rahulk22@okaxis&pn=Rahul%20Kumar", claimed_merchant="Sharma General Store")
    assert "upi.payee_name_mismatch" in codes(r)


def test_note_cues_match_whole_words_only():
    assert "upi.fee_lure" not in codes(analyze_upi(payee_vpa="shop@okaxis", note="Refined oil 1L"))
    assert "upi.fee_lure" in codes(analyze_upi(payee_vpa="shop@okaxis", note="Traffic fine"))
    soup = analyze_upi(payee_vpa="shop@okaxis", is_collect_request=True, note="Wonton soup")
    assert "upi.collect_request" in codes(soup)
    prize = analyze_upi(payee_vpa="shop@okaxis", is_collect_request=True, note="You won Rs 5000")
    assert "upi.collect_request_receive_lure" in codes(prize)
