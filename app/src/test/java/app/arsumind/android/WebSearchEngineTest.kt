package app.arsumind.android

import app.arsumind.android.core.tools.SearchProvider
import app.arsumind.android.core.tools.WebSearchEngine
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchEngineTest {

    @Test
    fun shouldAutoSearch_detectsLiveAndHinglishQueries() {
        assertTrue(WebSearchEngine.shouldAutoSearch("Aaj gold rate kitna hai?"))
        assertTrue(WebSearchEngine.shouldAutoSearch("Latest Android 15 news"))
        assertTrue(WebSearchEngine.shouldAutoSearch("https://example.com/article"))
        assertTrue(WebSearchEngine.shouldAutoSearch("/search Kotlin coroutines"))
        assertFalse(WebSearchEngine.shouldAutoSearch("Write a poem about rain"))
        assertFalse(WebSearchEngine.shouldAutoSearch("2 + 2 kitna hota hai"))
    }

    @Test
    fun htmlToReadableText_stripsScriptsAndStyles() {
        val html = """
            <html><head><style>body{color:red}</style><script>alert(1)</script></head>
            <body><nav>Menu</nav><main><h1>Hello</h1><p>Gold &amp; Silver prices updated.</p></main></body></html>
        """.trimIndent()
        val text = WebSearchEngine.htmlToReadableText(html, 200)
        assertTrue(text.contains("Hello"))
        assertTrue(text.contains("Gold & Silver prices updated."))
        assertFalse(text.contains("alert(1)"))
        assertFalse(text.contains("color:red"))
        assertFalse(text.contains("Menu"))
    }

    @Test
    fun search_tavilySuccessAndContextBuilder() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"results":[{"title":"Kotlin Docs","url":"https://kotlinlang.org/docs","content":"Official Kotlin guide."}]}""")
        )
        server.start()
        try {
            val engine = WebSearchEngine(
                baseClient = OkHttpClient(),
                baseUrls = WebSearchEngine.SearchBaseUrls(
                    tavily = server.url("/tavily").toString(),
                    brave = server.url("/brave").toString(),
                    serper = server.url("/serper").toString(),
                    duckDuckGoHtml = server.url("/ddg").toString()
                )
            )
            val resp = engine.search("Kotlin docs", SearchProvider.TAVILY, tavilyKey = "tvly-test")
            assertEquals("Tavily", resp.providerUsed)
            assertEquals(1, resp.results.size)
            assertEquals("Kotlin Docs", resp.results[0].title)
            val block = WebSearchEngine.buildSearchContextBlock(resp)
            assertTrue(block.contains("[1] Kotlin Docs"))
            assertTrue(block.contains("https://kotlinlang.org/docs"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun search_tavilyFails_fallsBackToDuckDuckGoHtml() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody(
                    """
                    <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fnews">Example News</a>
                    <div class="result__snippet">Fresh update today.</div>
                    """.trimIndent()
                )
        )
        server.start()
        try {
            val engine = WebSearchEngine(
                baseClient = OkHttpClient(),
                baseUrls = WebSearchEngine.SearchBaseUrls(
                    tavily = server.url("/tavily").toString(),
                    brave = server.url("/brave").toString(),
                    serper = server.url("/serper").toString(),
                    duckDuckGoHtml = server.url("/ddg").toString()
                )
            )
            val resp = engine.search("latest news", SearchProvider.AUTO, tavilyKey = "tvly-test")
            assertEquals("DuckDuckGo", resp.providerUsed)
            assertEquals(1, resp.results.size)
            assertEquals("https://example.com/news", resp.results[0].url)
            assertEquals("Fresh update today.", resp.results[0].snippet)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatAgent_detectsPowerpointPresentationsWithHowInTopic() {
        val prompt = "suno mere liye ek powerpoint presentations banao 8-10 page me about how save earth per"
        val plan = app.arsumind.android.core.tools.ChatAgent.plan(prompt, emptyList(), false)
        assertTrue("Expected PPTX plan for powerpoint presentations prompt", plan != null)
        assertEquals(listOf(app.arsumind.android.core.tools.ChatAgent.Format.PPTX), plan?.formats)

        val resolved = app.arsumind.android.core.tools.ChatAgent.resolve(prompt, emptyList(), null, false)
        assertTrue("Expected resolve() to also return PPTX plan", resolved != null)
        assertEquals(listOf(app.arsumind.android.core.tools.ChatAgent.Format.PPTX), resolved?.formats)
    }

    @Test
    fun chatAgent_decodeHandlesThinkTagsFencedJsonAndMarkdownFallback() {
        val pptPlan = app.arsumind.android.core.tools.ChatAgent.Plan(
            formats = listOf(app.arsumind.android.core.tools.ChatAgent.Format.PPTX),
            kind = "document",
            sample = false,
            reuse = false
        )
        val fencedWithThink = """
            <think>Planning 8 slides on saving Earth...</think>
            Sure, here is the presentation:
            ```json
            {"tool":"document","title":"Save Earth Presentation — A Very Detailed Comprehensive Guide For Everyone Starting Today","body":"## Slide 1: Save Earth\n- Reduce plastic\n- Save water"}
            ```
        """.trimIndent()
        val r1 = app.arsumind.android.core.tools.ChatAgent.decode(pptPlan, fencedWithThink, false)
        assertTrue(r1 is app.arsumind.android.core.tools.ChatAgent.Reply.Ready)
        val d1 = (r1 as app.arsumind.android.core.tools.ChatAgent.Reply.Ready).draft
        assertTrue(d1.title.length <= 80)
        assertTrue(d1.body.contains("Slide 1"))

        val plainMarkdown = """
            # Save Earth
            ## Slide 1: Why It Matters
            - Climate change affects everyone
            - Reduce carbon footprint
            ## Slide 2: Actions
            - Plant trees
            - Save electricity
        """.trimIndent()
        val r2 = app.arsumind.android.core.tools.ChatAgent.decode(pptPlan, plainMarkdown, false)
        assertTrue("Expected Markdown fallback to build PPTX draft instead of failing", r2 is app.arsumind.android.core.tools.ChatAgent.Reply.Ready)
    }
}
