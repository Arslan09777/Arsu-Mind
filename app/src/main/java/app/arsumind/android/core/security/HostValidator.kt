package app.arsumind.android.core.security

import java.net.InetAddress
import java.net.URI
import java.util.Locale

data class ValidatedEndpoint(
    val normalizedBaseUrl: String,
    val host: String
)

sealed interface HostValidationResult {
    data class Valid(val endpoint: ValidatedEndpoint) : HostValidationResult
    data class Invalid(val reason: String) : HostValidationResult
}

/**
 * Validates provider base URLs, custom HTTPS endpoints, redirects, and custom headers.
 * Prevents SSRF to private/link-local addresses, cleartext HTTP, cross-host redirects,
 * and header smuggling.
 */
object HostValidator {
    private val FORBIDDEN_HEADER_NAMES = setOf(
        "host",
        "content-length",
        "transfer-encoding",
        "connection",
        "proxy-authorization",
        "proxy-connection",
        "te",
        "trailer",
        "upgrade",
        "authorization",
        "x-goog-api-key"
    )

    fun validateHttpsBaseUrl(rawUrl: String): HostValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return HostValidationResult.Invalid("Empty base URL")
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return HostValidationResult.Invalid("Malformed URL")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return HostValidationResult.Invalid("Missing URL scheme")
        if (scheme != "https") {
            return HostValidationResult.Invalid("Only HTTPS endpoints are allowed")
        }
        if (uri.userInfo != null) {
            return HostValidationResult.Invalid("Embedded credentials in URL are not allowed")
        }
        if (uri.query != null || uri.fragment != null) {
            return HostValidationResult.Invalid("Base URL must not contain query parameters or fragments")
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return HostValidationResult.Invalid("Missing host")
        if (isBlockedHost(host)) {
            return HostValidationResult.Invalid("Private, loopback, or metadata hosts are blocked")
        }
        return HostValidationResult.Valid(
            ValidatedEndpoint(normalizedBaseUrl = trimmed, host = host)
        )
    }

    fun isSameOrigin(expectedHost: String, candidateUrl: String): Boolean {
        val uri = runCatching { URI(candidateUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return scheme == "https" && host == expectedHost.lowercase(Locale.ROOT)
    }

    fun extractHostOrFallback(url: String): String =
        runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull() ?: url

    fun sanitizeCustomHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { key ->
            val lower = key.trim().lowercase(Locale.ROOT)
            lower.isNotEmpty() && lower !in FORBIDDEN_HEADER_NAMES
        }.mapValues { (_, v) -> v.replace(Regex("[\\r\\n]"), "").trim() }

    fun isBlockedHost(host: String): Boolean {
        val lower = host.lowercase(Locale.ROOT).trim('[', ']')
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            return true
        }
        // Check literal IPv4 / IPv6 addresses without performing DNS on arbitrary names.
        if (lower.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$""")) || lower.contains(':')) {
            return runCatching {
                isBlockedAddress(InetAddress.getByName(lower))
            }.getOrDefault(true)
        }
        return false
    }

    fun isBlockedAddress(addr: InetAddress): Boolean {
        return addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress ||
            isCarrierGradeNat(addr) ||
            isIpv6UniqueLocal(addr)
    }

    private fun isIpv6UniqueLocal(addr: InetAddress): Boolean {
        val b = addr.address
        if (b.size != 16) return false
        val first = b[0].toInt() and 0xFF
        return first == 0xFC || first == 0xFD
    }

    private fun isCarrierGradeNat(addr: InetAddress): Boolean {
        val b = addr.address
        if (b.size != 4) return false
        val first = b[0].toInt() and 0xFF
        val second = b[1].toInt() and 0xFF
        return first == 100 && second in 64..127
    }
}
