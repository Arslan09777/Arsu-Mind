package app.arsumind.android.core.network

import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.RateLimitSnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Headers
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object ErrorNormalizer {
    private val json = Json { ignoreUnknownKeys = true }

    fun fromHttpStatus(
        code: Int,
        bodySnippet: String?,
        headers: Headers?
    ): NormalizedApiError {
        val retryAfter = headers?.get("Retry-After")?.trim()?.toLongOrNull()
        val parsedMsg = extractSafeMessage(bodySnippet)
        return when (code) {
            in 300..399 -> NormalizedApiError(
                kind = ApiErrorKind.REDIRECT_BLOCKED,
                httpCode = code,
                safeMessage = "Redirect blocked to protect API credentials."
            )
            401 -> NormalizedApiError(
                kind = ApiErrorKind.UNAUTHORIZED_401,
                httpCode = code,
                safeMessage = parsedMsg ?: "API key rejected by provider."
            )
            403 -> NormalizedApiError(
                kind = ApiErrorKind.FORBIDDEN_403,
                httpCode = code,
                safeMessage = parsedMsg ?: "Access denied. Check key permissions, region, or account tier."
            )
            429 -> NormalizedApiError(
                kind = ApiErrorKind.RATE_LIMITED_429,
                httpCode = code,
                retryAfterSeconds = retryAfter ?: parseRateResetSeconds(headers),
                safeMessage = parsedMsg ?: "Rate limit reached. Respecting provider cooldown."
            )
            400, 422 -> NormalizedApiError(
                kind = ApiErrorKind.INVALID_INPUT_400,
                httpCode = code,
                safeMessage = parsedMsg ?: "Invalid request input or unsupported model parameter."
            )
            404, 410 -> NormalizedApiError(
                kind = ApiErrorKind.INVALID_INPUT_400,
                httpCode = code,
                safeMessage = parsedMsg ?: if (code == 410) {
                    "Model retired or removed by provider (HTTP 410). Refresh models."
                } else {
                    "Model or endpoint not found (HTTP 404). Refresh models."
                }
            )
            413 -> NormalizedApiError(
                kind = ApiErrorKind.PAYLOAD_TOO_LARGE_413,
                httpCode = code,
                safeMessage = parsedMsg ?: "Payload or image size exceeds provider limit."
            )
            in 500..599 -> NormalizedApiError(
                kind = ApiErrorKind.SERVER_5XX,
                httpCode = code,
                safeMessage = parsedMsg ?: "Provider server error ($code).",
                isRetryablePreOutput = true
            )
            else -> NormalizedApiError(
                kind = ApiErrorKind.UNKNOWN,
                httpCode = code,
                safeMessage = parsedMsg ?: "Unexpected HTTP error ($code)."
            )
        }
    }

    fun fromException(e: Throwable, cancelledByUser: Boolean = false): NormalizedApiError {
        if (cancelledByUser) {
            return NormalizedApiError(
                kind = ApiErrorKind.CANCELLED,
                safeMessage = "Cancelled by user."
            )
        }
        val className = e.javaClass.name
        if (className == "android.os.NetworkOnMainThreadException") {
            return NormalizedApiError(
                kind = ApiErrorKind.INTERNAL_ERROR,
                safeMessage = "Internal app error: network operation attempted on main thread."
            )
        }
        return when (e) {
            is UnknownHostException -> NormalizedApiError(
                kind = ApiErrorKind.OFFLINE,
                safeMessage = "No internet connection or DNS lookup failed."
            )
            is SocketTimeoutException, is InterruptedIOException -> NormalizedApiError(
                kind = ApiErrorKind.TIMEOUT,
                safeMessage = "Connection timed out.",
                isRetryablePreOutput = true
            )
            is javax.net.ssl.SSLException -> NormalizedApiError(
                kind = ApiErrorKind.UNKNOWN,
                safeMessage = "Secure TLS connection failed: ${LogRedactor.redact(e.message ?: "TLS error")}"
            )
            is IOException -> {
                val msg = LogRedactor.redact(e.message ?: "Network error")
                if (msg.contains("Blocked destination host", ignoreCase = true)) {
                    NormalizedApiError(
                        kind = ApiErrorKind.POLICY_BLOCKED,
                        safeMessage = msg
                    )
                } else {
                    NormalizedApiError(
                        kind = ApiErrorKind.OFFLINE,
                        safeMessage = msg
                    )
                }
            }
            is IllegalStateException,
            is IllegalArgumentException,
            is NullPointerException,
            is ClassCastException,
            is IndexOutOfBoundsException -> NormalizedApiError(
                kind = ApiErrorKind.INTERNAL_ERROR,
                safeMessage = "Internal app error: ${LogRedactor.redact(e.message ?: e.javaClass.simpleName)}"
            )
            else -> NormalizedApiError(
                kind = ApiErrorKind.UNKNOWN,
                safeMessage = LogRedactor.redact(e.message ?: e.javaClass.simpleName)
            )
        }
    }

    fun parseRateLimitHeaders(quotaGroup: String, headers: Headers): RateLimitSnapshot? {
        val remReq = headers["x-ratelimit-remaining-requests"]?.toIntOrNull()
        val remTok = headers["x-ratelimit-remaining-tokens"]?.toIntOrNull()
        val retryAfter = headers["Retry-After"]?.trim()?.toLongOrNull()
        val resetSec = parseRateResetSeconds(headers)
        if (remReq == null && remTok == null && retryAfter == null && resetSec == null) {
            return null
        }
        return RateLimitSnapshot(
            quotaGroup = quotaGroup,
            remainingRequests = remReq,
            remainingTokens = remTok,
            resetAtMillis = resetSec?.let { System.currentTimeMillis() + it * 1000L },
            retryAfterSeconds = retryAfter ?: resetSec
        )
    }

    private fun parseRateResetSeconds(headers: Headers?): Long? {
        if (headers == null) return null
        val raw = headers["x-ratelimit-reset-requests"] ?: headers["x-ratelimit-reset-tokens"] ?: return null
        // Handles formats like "12s", "1m30s", "500ms", or plain integer seconds
        raw.toLongOrNull()?.let { return it }
        var total = 0L
        Regex("""(\d+(?:\.\d+)?)(ms|s|m|h)""").findAll(raw).forEach { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: 0.0
            total += when (m.groupValues[2]) {
                "h" -> (v * 3600).toLong()
                "m" -> (v * 60).toLong()
                "s" -> v.toLong()
                "ms" -> kotlin.math.ceil(v / 1000.0).toLong()
                else -> 0L
            }
        }
        return total.takeIf { it > 0L }
    }

    private fun extractSafeMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val msg = runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val errObj = obj["error"]
            when (errObj) {
                is JsonObject -> errObj["message"]?.jsonPrimitive?.contentOrNull
                else -> errObj?.jsonPrimitive?.contentOrNull
                    ?: obj["message"]?.jsonPrimitive?.contentOrNull
                    ?: obj["detail"]?.jsonPrimitive?.contentOrNull
                    ?: obj["title"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull() ?: return null
        return LogRedactor.redact(msg).take(240).ifBlank { null }
    }
}
