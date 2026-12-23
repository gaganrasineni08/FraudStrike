package com.fraudstrike.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Mirrors backend/app/models.py. Unknown fields are ignored so the server can grow. */

@Serializable
enum class Decision {
    @SerialName("allow") ALLOW,
    @SerialName("caution") CAUTION,
    @SerialName("verify") VERIFY,
    @SerialName("block") BLOCK,
}

@Serializable
data class Signal(
    val code: String,
    val severity: String,
    val message: String,
    val source: String,
)

@Serializable
data class Evidence(
    val check: String,
    val value: String,
    val status: String, // match | mismatch | unknown
    val detail: String,
)

@Serializable
data class TrustPassport(
    @SerialName("claimed_entity") val claimedEntity: String? = null,
    val observed: Map<String, String> = emptyMap(),
    val level: String = "unverified", // verified | partially_verified | unverified | mismatch
    val evidence: List<Evidence> = emptyList(),
)

@Serializable
data class Explanation(
    val who: String,
    val where: String,
    val what: String,
    val why: List<String>,
    val should: String,
)

@Serializable
data class Verdict(
    val decision: Decision,
    val score: Int,
    val signals: List<Signal> = emptyList(),
    val passport: TrustPassport = TrustPassport(),
    val explanation: Explanation,
    @SerialName("chain_id") val chainId: String? = null,
)

@Serializable
data class DeviceContextBody(
    @SerialName("on_call") val onCall: Boolean = false,
    @SerialName("screen_sharing") val screenSharing: Boolean = false,
    @SerialName("remote_access_app_open") val remoteAccessAppOpen: Boolean = false,
)

@Serializable
data class UrlCheckBody(
    val url: String,
    val deep: Boolean,
    @SerialName("session_id") val sessionId: String,
    val context: DeviceContextBody,
)

@Serializable
data class SmsCheckBody(
    val sender: String,
    val body: String,
    val deep: Boolean,
    @SerialName("session_id") val sessionId: String,
    val context: DeviceContextBody,
)

@Serializable
data class UpiCheckBody(
    val uri: String,
    @SerialName("session_id") val sessionId: String,
    val context: DeviceContextBody,
)

val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** What the user asked FraudStrike to check. */
sealed interface CheckRequest {
    data class Message(val sender: String, val body: String) : CheckRequest
    data class Link(val url: String) : CheckRequest
    /** [fromIntent]: another app/QR sent this payment to FraudStrike, so we can hand it on afterwards. */
    data class Upi(val uri: String, val fromIntent: Boolean = false) : CheckRequest
}
