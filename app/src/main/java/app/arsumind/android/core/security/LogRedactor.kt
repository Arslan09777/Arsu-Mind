package app.arsumind.android.core.security

/**
 * Scrubs API keys, authorization headers, query-string secrets, and provider tokens
 * from diagnostics and log messages.
 */
object LogRedactor {
    private val SECRET_PATTERNS = listOf(
        Regex("""(?i)(authorization\s*[:=]\s*bearer\s+)[^\s,;"]+"""),
        Regex("""(?i)(x-goog-api-key\s*[:=]\s*)[^\s,;"]+"""),
        Regex("""(?i)(api[-_]?key\s*[:=]\s*)[^\s&",;]+"""),
        Regex("""(?i)([?&](?:key|api_key|token|access_token)=)[^&\s]+"""),
        Regex("""\b(sk-[A-Za-z0-9_\-]{10,})\b"""),
        Regex("""\b(gsk_[A-Za-z0-9_\-]{10,})\b"""),
        Regex("""\b(nvapi-[A-Za-z0-9_\-]{10,})\b"""),
        Regex("""\b(AIza[A-Za-z0-9_\-]{15,})\b"""),
        Regex("""\b(or-v1-[A-Za-z0-9_\-]{10,})\b"""),
        Regex("""(?i)(bearer\s+)[A-Za-z0-9._\-+/=]{12,}""")
    )

    fun redact(input: String): String {
        var out = input
        SECRET_PATTERNS.forEach { pattern ->
            out = pattern.replace(out) { match ->
                if (match.groupValues.size >= 2 && match.groupValues[1].contains(Regex("[:=?]|(?i)bearer"))) {
                    "${match.groupValues[1]}[REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return out
    }

    fun maskKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.length <= 4) {
            "••••"
        } else {
            "•••• ${trimmed.takeLast(4)}"
        }
    }
}
