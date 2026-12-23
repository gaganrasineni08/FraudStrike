package com.fraudstrike.app

import com.fraudstrike.app.data.CheckRequest
import com.fraudstrike.app.data.Classify
import com.fraudstrike.app.data.Decision
import com.fraudstrike.app.data.Verdict
import com.fraudstrike.app.data.json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifyTest {
    @Test fun sharedLinkBecomesLinkCheck() {
        assertEquals(CheckRequest.Link("https://bit.ly/abc"), Classify.fromText("  https://bit.ly/abc \n"))
        assertEquals(CheckRequest.Link("hdfcbnak.com/login"), Classify.fromText("hdfcbnak.com/login"))
    }

    @Test fun textWithALinkIsAMessage() {
        val r = Classify.fromText("Your KYC expires. Update: sbi-kyc-update.in/verify")
        assertTrue(r is CheckRequest.Message)
    }

    @Test fun upiQrBecomesPaymentCheck() {
        assertTrue(Classify.fromText("upi://pay?pa=shop@okaxis&pn=Ravi") is CheckRequest.Upi)
        assertNull(Classify.fromText("   "))
    }

    @Test fun upiRoundTrip() {
        val uri = Classify.buildUpi("ravi@okaxis", "Ravi Stores", "250")
        assertEquals("upi://pay?pa=ravi%40okaxis&pn=Ravi%20Stores&am=250", uri)
        val d = Classify.parseUpi(uri)
        assertEquals("ravi@okaxis", d.vpa); assertEquals("Ravi Stores", d.name); assertEquals("250", d.amount)
    }

    @Test fun decodesServerVerdictAndNeverLabelsWithMessageText() {
        val body = """{"decision":"block","score":95,"signals":[{"code":"sms.sender_mismatch","severity":"high",
            "message":"m","source":"sms","extra":1}],"passport":{"claimed_entity":"State Bank of India",
            "observed":{"sender":"+919876543210"},"level":"mismatch","evidence":[]},
            "explanation":{"who":"w","where":"x","what":"y","why":["m"],"should":"s"},"chain_id":null}"""
        val v = json.decodeFromString<Verdict>(body)
        assertEquals(Decision.BLOCK, v.decision)
        val label = Classify.label(CheckRequest.Message("", "secret OTP 1234 text"), v)
        assertEquals("Message claiming State Bank of India", label)
    }

    @Test fun serverAddressIsTidied() {
        assertEquals("http://192.168.1.5:8077", Classify.normalizeServer(" 192.168.1.5:8077/ "))
        assertEquals("https://guard.example.com", Classify.normalizeServer("https://guard.example.com/?x=1"))
        for (bad in listOf("", "   ", "not an address", "ftp://host", "http://", "http://10.0.2.2:99999")) {
            assertNull(bad, Classify.normalizeServer(bad))
        }
    }
}
