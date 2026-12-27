package app.arsumind.android

import app.arsumind.android.core.export.DocumentExporter
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.domain.SmartAutoRouter
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.GeminiAdapter
import app.arsumind.android.providers.OpenAiCompatibleAdapter
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiTurnAndExportTest {

    @Test
    fun openAiPayload_dropsBlankTurnsAndMergesConsecutiveSameRole() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n")
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            adapter.streamChat(
                StreamChatRequest(
                    turnId = "t1",
                    attemptId = "a1",
                    config = cfg,
                    apiKey = "sk-test",
                    modelId = "openrouter/free",
                    messages = listOf(
                        ChatTurnMessage(MessageRole.SYSTEM, "Reply in Hinglish"),
                        ChatTurnMessage(MessageRole.USER, "hello"),
                        ChatTurnMessage(MessageRole.ASSISTANT, "   "), // blank failed turn must be dropped!
                        ChatTurnMessage(MessageRole.USER, "which model you are")
                    )
                )
            ).toList()

            val body = server.takeRequest().body.readUtf8()
            val msgs = Json.parseToJsonElement(body).jsonObject["messages"]!!.jsonArray
            assertEquals(2, msgs.size)
            assertEquals("system", msgs[0].jsonObject["role"]!!.jsonPrimitive.content)
            assertEquals("user", msgs[1].jsonObject["role"]!!.jsonPrimitive.content)
            assertTrue(msgs[1].jsonObject["content"]!!.jsonPrimitive.content.contains("hello"))
            assertTrue(msgs[1].jsonObject["content"]!!.jsonPrimitive.content.contains("which model you are"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun geminiPayload_dropsLeadingModelAndMergesConsecutiveUserTurns() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"}]}}]}\n\n")
        )
        server.start()
        try {
            val adapter = GeminiAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("gemini", ProviderType.GEMINI, server.url("/v1beta").toString().trimEnd('/'))
            adapter.streamChat(
                StreamChatRequest(
                    turnId = "t2",
                    attemptId = "a2",
                    config = cfg,
                    apiKey = "AIzaMock",
                    modelId = "gemini-2.0-flash",
                    messages = listOf(
                        ChatTurnMessage(MessageRole.SYSTEM, "Be concise"),
                        ChatTurnMessage(MessageRole.ASSISTANT, "orphan model turn"),
                        ChatTurnMessage(MessageRole.USER, "first"),
                        ChatTurnMessage(MessageRole.ASSISTANT, ""),
                        ChatTurnMessage(MessageRole.USER, "second")
                    )
                )
            ).toList()

            val body = server.takeRequest().body.readUtf8()
            val contents = Json.parseToJsonElement(body).jsonObject["contents"]!!.jsonArray
            assertEquals(1, contents.size)
            assertEquals("user", contents[0].jsonObject["role"]!!.jsonPrimitive.content)
            val text = contents[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
            assertTrue(text.contains("first") && text.contains("second"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun documentExporter_extractsMarkdownTableAndFormatsExcelCsvWithBom() {
        val md = """
            Here is your sales report:

            | Product | Qty | Price |
            | --- | --- | --- |
            | **Soap, Herbal** | 10 | ₹120 |
            | Shampoo "Pro" | 5 | ₹250 |

            Thanks!
        """.trimIndent()

        assertTrue(DocumentExporter.hasMarkdownTable(md))
        val tables = DocumentExporter.extractMarkdownTables(md)
        assertEquals(1, tables.size)
        assertEquals(3, tables[0].size)

        val csv = DocumentExporter.toExcelCsv(md)
        assertTrue("Must start with UTF-8 BOM for Excel Hindi/₹ support", csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("Product,Qty,Price"))
        assertTrue(csv.contains("\"Soap, Herbal\",10,₹120"))
        assertTrue(csv.contains("\"Shampoo \"\"Pro\"\"\",5,₹250"))

        assertFalse(DocumentExporter.hasMarkdownTable("Just a normal paragraph with no table."))
        val fallbackCsv = DocumentExporter.toExcelCsv("Line one\nLine two")
        assertTrue(fallbackCsv.contains("Line,Content"))
        assertTrue(fallbackCsv.contains("1,Line one"))
    }

    @Test
    fun documentExporter_wrapsLongLinesAndUnbrokenWords() {
        val wrapped = DocumentExporter.wrapTextLines("a".repeat(50) + " short words here", 20)
        assertTrue(wrapped.size >= 3)
        assertTrue(wrapped.all { it.length <= 20 })
    }

    @Test
    fun smartAutoRouter_keepsStickyModelOnTies() {
        val now = 1_750_000_000_000L
        fun freeCand(id: String) = RouteCandidate(
            providerId = "openrouter",
            providerType = ProviderType.OPENROUTER,
            providerName = "OpenRouter",
            baseUrl = ProviderType.OPENROUTER.defaultBaseUrl,
            credentialId = "cred1",
            credentialAlias = "Key",
            vaultRef = "v1",
            quotaGroup = "openrouter_default",
            modelId = id,
            modelDisplayName = id,
            capabilities = ModelCapabilities(),
            contextLimit = 32_000,
            costEvidence = CostEvidence("ev_$id", "openrouter", id, "openrouter", "r", "s", now - 1000, now + Constants.MAX_EVIDENCE_AGE_MS, CostStatus.VERIFIED_FREE, true),
            consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true),
            providerEnabled = true,
            credentialEnabled = true,
            healthStatus = app.arsumind.android.domain.ModelHealthStatus.WORKING
        )
        val cA = freeCand("alpha/model:free")
        val cB = freeCand("zeta/model:free")
        val ranked = SmartAutoRouter.rank(
            candidates = listOf(cA, cB),
            prompt = "follow up question",
            hasImages = false,
            estimatedPromptTokens = 200,
            currentRouteKey = SmartAutoRouter.routeKey(cB),
            gateContext = GateRequestContext(true, true, true, false, nowMillis = now)
        )
        assertEquals("zeta/model:free", ranked.first().candidate.modelId)
    }
}
