package app.arsumind.android.core.tools

/**
 * Pure-Kotlin offline local knowledge index (lightweight RAG search) over user's saved chats,
 * notes, and generated file metadata. Zero cloud calls and zero external dependencies.
 */
data class KnowledgeEntry(
    val id: String,
    val title: String,
    val sourceType: String, // "file", "chat", "note"
    val content: String
)

data class KnowledgeHit(
    val entry: KnowledgeEntry,
    val score: Double
)

object LocalKnowledgeIndex {

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "have", "has",
        "ka", "ki", "ke", "ko", "me", "mein", "hai", "aur", "se", "par", "banao", "karo"
    )

    fun tokenize(text: String): List<String> = text.lowercase()
        .split(Regex("[^a-z0-9\\u0900-\\u097f]+"))
        .filter { it.length >= 2 && it !in stopWords }

    fun search(query: String, entries: List<KnowledgeEntry>, limit: Int = 5): List<KnowledgeHit> {
        val qTokens = tokenize(query).toSet()
        if (qTokens.isEmpty() || entries.isEmpty()) return emptyList()

        return entries.mapNotNull { entry ->
            val titleTokens = tokenize(entry.title)
            val bodyTokens = tokenize(entry.content)
            var score = 0.0
            qTokens.forEach { qt ->
                val titleHits = titleTokens.count { it == qt || it.startsWith(qt) }
                val bodyHits = bodyTokens.count { it == qt || it.startsWith(qt) }
                score += titleHits * 3.0 + bodyHits * 1.0
            }
            if (score > 0.0) KnowledgeHit(entry, score) else null
        }.sortedByDescending { it.score }.take(limit)
    }

    fun formatContextSnippet(hits: List<KnowledgeHit>, maxChars: Int = 1800): String {
        if (hits.isEmpty()) return ""
        val out = StringBuilder("Relevant saved local items:\n")
        for (h in hits) {
            val block = "- [${h.entry.sourceType}] ${h.entry.title}: ${h.entry.content.take(260)}\n"
            if (out.length + block.length > maxChars) break
            out.append(block)
        }
        return out.toString().trim()
    }
}
