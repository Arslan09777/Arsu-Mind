package app.arsumind.android.core.export

/**
 * Pure-Kotlin detector and extractor for full HTML documents dumped inside AI chat messages.
 * Allows ChatScreen to hide giant raw HTML walls and automatically convert them into real .pdf files.
 */
data class DetectedHtmlDocument(
    val title: String,
    val html: String
)

object HtmlBlockExtractor {

    private val fencedHtmlRegex = Regex("(?is)```html\\s*(.*?)```")
    private val rawHtmlDocRegex = Regex("(?is)(<!doctype\\s+html[^>]*>.*?</html>|<html\\b[^>]*>.*?</html>)")
    private val titleTagRegex = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val h1TagRegex = Regex("(?is)<h1[^>]*>(.*?)</h1>")
    private val stripTagsRegex = Regex("<[^>]+>")

    fun detect(messageContent: String): DetectedHtmlDocument? {
        if (messageContent.length < 40) return null
        val lower = messageContent.lowercase()
        if (!lower.contains("<html") && !lower.contains("<!doctype html")) return null

        val fenced = fencedHtmlRegex.find(messageContent)?.groupValues?.get(1)?.trim()
        val candidate = when {
            fenced != null && (fenced.contains("<html", true) || fenced.contains("<!doctype html", true)) -> fenced
            else -> rawHtmlDocRegex.find(messageContent)?.groupValues?.get(1)?.trim()
        } ?: return null

        if (candidate.length < 40) return null

        val rawTitle = titleTagRegex.find(candidate)?.groupValues?.get(1)
            ?: h1TagRegex.find(candidate)?.groupValues?.get(1)
            ?: "ARSU_Document"
        val cleanTitle = rawTitle
            .replace(stripTagsRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "ARSU_Document" }
            .take(60)

        return DetectedHtmlDocument(title = cleanTitle, html = candidate)
    }

    /** Returns any brief human-readable text outside the HTML block so short explanations stay visible. */
    fun textOutsideHtml(messageContent: String): String {
        return messageContent
            .replace(fencedHtmlRegex, "")
            .replace(rawHtmlDocRegex, "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
