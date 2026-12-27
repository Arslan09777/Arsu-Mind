package app.arsumind.android.core.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

enum class SearchProvider(
    val id: String,
    val label: String,
    val requiresKey: Boolean
) {
    AUTO("auto", "Auto (Best Available)", false),
    DUCKDUCKGO("duckduckgo", "DuckDuckGo (No Key)", false),
    TAVILY("tavily", "Tavily Search", true),
    BRAVE("brave", "Brave Search", true),
    SERPER("serper", "Serper (Google)", true);

    companion object {
        fun fromId(id: String?): SearchProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO
    }
}

enum class WebSearchMode(val id: String) {
    OFF("off"),
    AUTO("auto"),
    ON("on");

    fun next(): WebSearchMode = when (this) {
        AUTO -> ON
        ON -> OFF
        OFF -> AUTO
    }

    companion object {
        fun fromId(id: String?): WebSearchMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO
    }
}

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String
)

data class WebSearchResponse(
    val query: String,
    val providerUsed: String,
    val results: List<WebSearchResult>,
    val error: String? = null
)

/**
 * Lightweight, Android-native web search and webpage reader tool.
 * Supports Tavily, Brave Search, Serper (Google), and zero-key DuckDuckGo HTML fallback.
 * All network operations run strictly on Dispatchers.IO with tight timeouts.
 */
class WebSearchEngine(
    baseClient: OkHttpClient = OkHttpClient(),
    private val baseUrls: SearchBaseUrls = SearchBaseUrls()
) {
    data class SearchBaseUrls(
        val tavily: String = "https://api.tavily.com/search",
        val brave: String = "https://api.search.brave.com/res/v1/web/search",
        val serper: String = "https://google.serper.dev/search",
        val duckDuckGoHtml: String = "https://html.duckduckgo.com/html/"
    )

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun search(
        query: String,
        preferredProvider: SearchProvider = SearchProvider.AUTO,
        tavilyKey: String? = null,
        braveKey: String? = null,
        serperKey: String? = null,
        maxResults: Int = 5
    ): WebSearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().take(300)
        if (cleanQuery.isBlank()) {
            return@withContext WebSearchResponse(cleanQuery, "none", emptyList(), "Empty search query.")
        }
        val limit = maxResults.coerceIn(1, 8)

        val order: List<SearchProvider> = when (preferredProvider) {
            SearchProvider.AUTO -> buildList {
                if (!tavilyKey.isNullOrBlank()) add(SearchProvider.TAVILY)
                if (!serperKey.isNullOrBlank()) add(SearchProvider.SERPER)
                if (!braveKey.isNullOrBlank()) add(SearchProvider.BRAVE)
                add(SearchProvider.DUCKDUCKGO)
            }
            else -> buildList {
                add(preferredProvider)
                if (preferredProvider != SearchProvider.DUCKDUCKGO) add(SearchProvider.DUCKDUCKGO)
            }
        }

        var lastError: String? = null
        for (provider in order) {
            val res = when (provider) {
                SearchProvider.TAVILY -> {
                    val key = tavilyKey?.trim().orEmpty()
                    if (key.isBlank()) null else runCatching { searchTavily(cleanQuery, key, limit) }
                        .onFailure { lastError = "Tavily: ${it.message ?: it.javaClass.simpleName}" }
                        .getOrNull()
                }
                SearchProvider.SERPER -> {
                    val key = serperKey?.trim().orEmpty()
                    if (key.isBlank()) null else runCatching { searchSerper(cleanQuery, key, limit) }
                        .onFailure { lastError = "Serper: ${it.message ?: it.javaClass.simpleName}" }
                        .getOrNull()
                }
                SearchProvider.BRAVE -> {
                    val key = braveKey?.trim().orEmpty()
                    if (key.isBlank()) null else runCatching { searchBrave(cleanQuery, key, limit) }
                        .onFailure { lastError = "Brave: ${it.message ?: it.javaClass.simpleName}" }
                        .getOrNull()
                }
                SearchProvider.DUCKDUCKGO -> runCatching { searchDuckDuckGo(cleanQuery, limit) }
                    .onFailure { lastError = "DuckDuckGo: ${it.message ?: it.javaClass.simpleName}" }
                    .getOrNull()
                SearchProvider.AUTO -> null
            }
            if (res != null && res.results.isNotEmpty()) {
                return@withContext res
            }
        }

        WebSearchResponse(
            query = cleanQuery,
            providerUsed = preferredProvider.id,
            results = emptyList(),
            error = lastError ?: "No web search results found."
        )
    }

    suspend fun readPageExcerpt(url: String, maxChars: Int = 1800): String? = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) ARSUMind/1.6")
                .header("Accept", "text/html,text/plain;q=0.9,*/*;q=0.5")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val ctype = resp.header("Content-Type").orEmpty().lowercase()
                if (ctype.isNotBlank() && !ctype.contains("text") && !ctype.contains("html") && !ctype.contains("xml")) {
                    return@use null
                }
                val raw = resp.body?.string()?.take(200_000).orEmpty()
                if (raw.isBlank()) return@use null
                htmlToReadableText(raw, maxChars)
            }
        }.getOrNull()
    }

    private fun searchTavily(query: String, apiKey: String, limit: Int): WebSearchResponse {
        val bodyJson = """{"query":${jsonString(query)},"max_results":$limit,"search_depth":"basic"}"""
        val req = Request.Builder()
            .url(baseUrls.tavily)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMedia))
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(raw).jsonObject
            val items = root["results"]?.jsonArray.orEmpty().mapNotNull { el ->
                val o = el.jsonObject
                val url = o["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (url.isBlank()) return@mapNotNull null
                val title = o["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { hostOf(url) }
                val snippet = o["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(360)
                WebSearchResult(title, url, snippet, "Tavily")
            }.take(limit)
            WebSearchResponse(query, "Tavily", items)
        }
    }

    private fun searchSerper(query: String, apiKey: String, limit: Int): WebSearchResponse {
        val bodyJson = """{"q":${jsonString(query)},"num":$limit}"""
        val req = Request.Builder()
            .url(baseUrls.serper)
            .header("X-API-KEY", apiKey)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMedia))
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(raw).jsonObject
            val items = root["organic"]?.jsonArray.orEmpty().mapNotNull { el ->
                val o = el.jsonObject
                val url = o["link"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (url.isBlank()) return@mapNotNull null
                val title = o["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { hostOf(url) }
                val snippet = o["snippet"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(360)
                WebSearchResult(title, url, snippet, "Serper")
            }.take(limit)
            WebSearchResponse(query, "Serper", items)
        }
    }

    private fun searchBrave(query: String, apiKey: String, limit: Int): WebSearchResponse {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val sep = if (baseUrls.brave.contains("?")) "&" else "?"
        val req = Request.Builder()
            .url("${baseUrls.brave}${sep}q=$encoded&count=$limit")
            .header("X-Subscription-Token", apiKey)
            .header("Accept", "application/json")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(raw).jsonObject
            val items = root["web"]?.jsonObject?.get("results")?.jsonArray.orEmpty().mapNotNull { el ->
                val o = el.jsonObject
                val url = o["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (url.isBlank()) return@mapNotNull null
                val title = o["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { hostOf(url) }
                val snippet = o["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(360)
                WebSearchResult(title, url, snippet, "Brave")
            }.take(limit)
            WebSearchResponse(query, "Brave", items)
        }
    }

    private fun searchDuckDuckGo(query: String, limit: Int): WebSearchResponse {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val sep = if (baseUrls.duckDuckGoHtml.contains("?")) "&" else "?"
        val req = Request.Builder()
            .url("${baseUrls.duckDuckGoHtml}${sep}q=$encoded")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) ARSUMind/1.6")
            .header("Accept", "text/html")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            val html = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val items = parseDuckDuckGoHtml(html, limit)
            WebSearchResponse(query, "DuckDuckGo", items)
        }
    }

    companion object {
        private val DDG_LINK_RE = Pattern.compile(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val DDG_SNIPPET_RE = Pattern.compile(
            """class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</(?:a|div|span)>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val STRIP_BLOCK_RE = Pattern.compile(
            """<(script|style|noscript|svg|header|footer|nav)\b[^>]*>.*?</\1>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val TAG_RE = Pattern.compile("<[^>]+>")
        private val WS_RE = Pattern.compile("\\s+")

        private val AUTO_SEARCH_KEYWORDS = listOf(
            "latest", "today", "yesterday", "tomorrow", "current", "currently",
            "news", "price", "rate", "gold rate", "silver rate", "weather",
            "stock", "share price", "nifty", "sensex", "score", "match",
            "who won", "update", "release date", "search", "google", "lookup",
            "find online", "internet", "web search", "2025", "2026", "2027",
            "aaj", "taaza", "khabar", "bhaav", "bhav", "mausam", "kitna hai",
            "kya chal raha", "abhi ka", "live score", "current version"
        )

        fun shouldAutoSearch(prompt: String): Boolean {
            val clean = prompt.trim()
            if (clean.length < 4) return false
            val lower = clean.lowercase()
            if (lower.contains("http://") || lower.contains("https://")) return true
            if (lower.startsWith("/search ") || lower.startsWith("search:")) return true
            return AUTO_SEARCH_KEYWORDS.any { lower.contains(it) }
        }

        fun extractQuery(prompt: String): String {
            val clean = prompt.trim()
            return when {
                clean.lowercase().startsWith("/search ") -> clean.substring(8).trim()
                clean.lowercase().startsWith("search:") -> clean.substring(7).trim()
                else -> clean.take(240)
            }
        }

        fun extractUrls(text: String, maxUrls: Int = 2): List<String> {
            val matcher = Pattern.compile("""https?://[^\s)\]>"]+""").matcher(text)
            val urls = mutableListOf<String>()
            while (matcher.find() && urls.size < maxUrls) {
                val u = matcher.group().trimEnd('.', ',', ';')
                if (u !in urls) urls.add(u)
            }
            return urls
        }

        fun parseDuckDuckGoHtml(html: String, limit: Int): List<WebSearchResult> {
            val links = mutableListOf<Pair<String, String>>()
            val lm = DDG_LINK_RE.matcher(html)
            while (lm.find() && links.size < limit) {
                val rawHref = decodeHtmlEntities(lm.group(1).orEmpty())
                val resolvedUrl = resolveDdgRedirect(rawHref)
                val title = stripTags(lm.group(2).orEmpty()).trim()
                if (resolvedUrl.startsWith("http") && title.isNotBlank()) {
                    links.add(resolvedUrl to title)
                }
            }
            val snippets = mutableListOf<String>()
            val sm = DDG_SNIPPET_RE.matcher(html)
            while (sm.find() && snippets.size < limit) {
                snippets.add(stripTags(sm.group(1).orEmpty()).trim().take(360))
            }
            return links.mapIndexed { idx, (url, title) ->
                WebSearchResult(
                    title = title,
                    url = url,
                    snippet = snippets.getOrNull(idx).orEmpty(),
                    source = "DuckDuckGo"
                )
            }
        }

        private fun resolveDdgRedirect(href: String): String {
            val idx = href.indexOf("uddg=")
            if (idx >= 0) {
                val encoded = href.substring(idx + 5).substringBefore('&')
                return runCatching { java.net.URLDecoder.decode(encoded, StandardCharsets.UTF_8.name()) }
                    .getOrDefault(href)
            }
            return if (href.startsWith("//")) "https:$href" else href
        }

        fun htmlToReadableText(html: String, maxChars: Int = 1800): String {
            val withoutBlocks = STRIP_BLOCK_RE.matcher(html).replaceAll(" ")
            val plain = stripTags(withoutBlocks)
            return plain.take(maxChars).trim()
        }

        fun stripTags(s: String): String {
            val noTags = TAG_RE.matcher(s).replaceAll(" ")
            val decoded = decodeHtmlEntities(noTags)
            return WS_RE.matcher(decoded).replaceAll(" ").trim()
        }

        private fun decodeHtmlEntities(s: String): String = s
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&nbsp;", " ")

        fun hostOf(url: String): String = runCatching {
            java.net.URI(url).host?.removePrefix("www.") ?: url.take(32)
        }.getOrDefault(url.take(32))

        fun buildSearchContextBlock(
            response: WebSearchResponse,
            pageExcerpts: Map<String, String> = emptyMap()
        ): String {
            if (response.results.isEmpty()) return ""
            return buildString {
                appendLine("[Live Web Search Context — Provider: ${response.providerUsed}]")
                appendLine("Query: ${response.query}")
                appendLine("Use these sources to give an accurate, up-to-date answer. Cite relevant sources with [1], [2], etc. Never fabricate URLs.")
                appendLine()
                response.results.forEachIndexed { i, r ->
                    appendLine("[${i + 1}] ${r.title}")
                    appendLine("URL: ${r.url}")
                    if (r.snippet.isNotBlank()) appendLine("Snippet: ${r.snippet}")
                    pageExcerpts[r.url]?.takeIf { it.isNotBlank() }?.let { excerpt ->
                        appendLine("Page excerpt: $excerpt")
                    }
                    appendLine()
                }
            }.trim()
        }

        private fun jsonString(s: String): String = buildString {
            append('"')
            s.forEach { ch ->
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
    }
}
