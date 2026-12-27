package app.arsumind.android.core.export

/**
 * Pure-Kotlin detector and extractor for full HTML documents dumped inside AI chat messages.
 * Handles:
 * - Fenced ```html or ```htm blocks (with or without closing ``` fence)
 * - Raw <!DOCTYPE html> or <html> documents (with or without closing </html> when truncated)
 * Allows ChatScreen to hide giant raw HTML walls and automatically convert them into real .pdf files.
 */
data class DetectedHtmlDocument(
    val title: String,
    val html: String,
    val wasTruncated: Boolean = false
)

object HtmlBlockExtractor {

    private val fencedHtmlRegex = Regex("(?is)```(?:html|htm)\\s*(.*?)(?:```|$)")
    private val rawHtmlDocRegex = Regex("(?is)(<!doctype\\s+html[^>]*>.*?</html>|<html\\b[^>]*>.*?</html>)")
    private val rawHtmlStartRegex = Regex("(?is)(<!doctype\\s+html|<html\\b)")
    private val titleTagRegex = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val h1TagRegex = Regex("(?is)<h1[^>]*>(.*?)</h1>")
    private val stripTagsRegex = Regex("<[^>]+>")

    fun detect(messageContent: String): DetectedHtmlDocument? {
        if (messageContent.length < 40) return null
        val lower = messageContent.lowercase()
        if (!lower.contains("<html") && !lower.contains("<!doctype html")) return null

        val fencedMatch = fencedHtmlRegex.find(messageContent)
        val fencedBody = fencedMatch?.groupValues?.get(1)?.trim()
        val rawClosed = rawHtmlDocRegex.find(messageContent)?.value?.trim()

        var wasTruncated = false
        val rawCandidate: String = when {
            fencedBody != null && (fencedBody.contains("<html", true) || fencedBody.contains("<!doctype html", true)) -> {
                if (!fencedMatch.value.trimEnd().endsWith("```")) wasTruncated = true
                fencedBody
            }
            rawClosed != null -> rawClosed
            else -> {
                val start = rawHtmlStartRegex.find(messageContent)?.range?.first ?: return null
                wasTruncated = true
                messageContent.substring(start).trim().removeSuffix("```").trim()
            }
        }

        if (rawCandidate.length < 40) return null

        val completedHtml = ensureClosingTags(rawCandidate).also {
            if (it != rawCandidate) wasTruncated = true
        }

        val rawTitle = titleTagRegex.find(completedHtml)?.groupValues?.get(1)
            ?: h1TagRegex.find(completedHtml)?.groupValues?.get(1)
            ?: "ARSU_Document"
        val cleanTitle = rawTitle
            .replace(stripTagsRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "ARSU_Document" }
            .take(60)

        return DetectedHtmlDocument(title = cleanTitle, html = completedHtml, wasTruncated = wasTruncated)
    }

    /** Auto-closes truncated HTML generated when an LLM hits max_tokens before emitting </body></html>. */
    private fun ensureClosingTags(html: String): String {
        val lower = html.lowercase()
        var out = html
        if (lower.contains("<style") && !lower.contains("</style>")) out += "\n</style>"
        if (lower.contains("<head") && !lower.contains("</head>")) out += "\n</head>"
        if (!lower.contains("<body")) out += "\n<body>"
        if (!out.lowercase().contains("</body>")) out += "\n</body>"
        if (!out.lowercase().contains("</html>")) out += "\n</html>"
        return out
    }

    /** Returns any brief human-readable text outside the HTML block so short explanations stay visible. */
    fun textOutsideHtml(messageContent: String): String {
        val cleaned = messageContent
            .replace(fencedHtmlRegex, "")
            .replace(rawHtmlDocRegex, "")
        val start = rawHtmlStartRegex.find(cleaned)?.range?.first
        val withoutTruncated = if (start != null) cleaned.substring(0, start) else cleaned
        return withoutTruncated
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
