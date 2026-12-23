package com.fraudstrike.app.data

import java.net.URLDecoder

/** Pure helpers (no Android APIs) so they are unit-tested on the JVM. */
object Classify {
    private val urlLike = Regex(
        """^(https?://\S+|(www\.)?[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,}(/\S*)?)$""",
        RegexOption.IGNORE_CASE,
    )

    /** Turn shared / selected / scanned text into the right kind of check. */
    fun fromText(raw: String): CheckRequest? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("upi:", ignoreCase = true)) return CheckRequest.Upi(text)
        if (!text.contains(Regex("\\s")) && urlLike.matches(text)) return CheckRequest.Link(text)
        return CheckRequest.Message(sender = "", body = text)
    }

    data class UpiDetails(val vpa: String?, val name: String?, val amount: String?, val note: String?)

    fun parseUpi(uri: String): UpiDetails {
        val query = uri.substringAfter('?', "")
        val params = query.split('&').filter { '=' in it }.associate {
            val (k, v) = it.split('=', limit = 2)
            k.lowercase() to runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
        }
        return UpiDetails(params["pa"], params["pn"], params["am"], params["tn"])
    }

    fun buildUpi(vpa: String, name: String, amount: String): String {
        fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20")
        val parts = mutableListOf("pa=${enc(vpa)}")
        if (name.isNotBlank()) parts += "pn=${enc(name)}"
        if (amount.isNotBlank()) parts += "am=${enc(amount)}"
        return "upi://pay?" + parts.joinToString("&")
    }

    /**
     * Tidy a typed server address: "192.168.1.5:8077" -> "http://192.168.1.5:8077".
     * Returns null when it cannot be an address.
     */
    fun normalizeServer(raw: String): String? {
        val typed = raw.trim().substringBefore('?').substringBefore('#')
        if (typed.isEmpty() || typed.any(Char::isWhitespace)) return null
        val full = if ("://" in typed) typed else "http://$typed"
        val uri = runCatching { java.net.URI(full) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrEmpty() || uri.port > 65535) return null
        return full.trimEnd('/')
    }

    /** Short, non-sensitive label for history. Never stores message text. */
    fun label(req: CheckRequest, verdict: Verdict): String = when (req) {
        is CheckRequest.Link -> hostOf(req.url) ?: req.url.take(40)
        is CheckRequest.Upi -> parseUpi(req.uri).let { it.name ?: it.vpa ?: "UPI payment" }
        is CheckRequest.Message -> when {
            req.sender.isNotBlank() -> "From ${req.sender.trim()}"
            verdict.passport.claimedEntity != null -> "Message claiming ${verdict.passport.claimedEntity}"
            else -> "Pasted message"
        }
    }

    /** A warning to share with others. Names the link or UPI ID, never the message itself. */
    fun warning(req: CheckRequest?, verdict: Verdict): String {
        val what = when (req) {
            is CheckRequest.Link -> "This link looks like a scam: ${hostOf(req.url)?.replace(".", "[.]") ?: "unknown site"}"
            is CheckRequest.Upi -> "This UPI payment looks like a scam: ${parseUpi(req.uri).vpa ?: "unknown UPI ID"}"
            else -> "A scam message is going around"
        }
        val claim = verdict.passport.claimedEntity?.let { ", pretending to be $it" }.orEmpty()
        return "⚠️ $what$claim. Don't tap, pay or share any code. Lost money? Call 1930 right away. (Checked with FraudStrike)"
    }

    fun hostOf(url: String): String? = runCatching {
        val withScheme = if ("://" in url) url else "http://$url"
        java.net.URI(withScheme).host?.removePrefix("www.")
    }.getOrNull()
}
