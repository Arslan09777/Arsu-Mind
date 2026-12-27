package app.arsumind.android

import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.GeminiAdapter
import app.arsumind.android.providers.OpenAiCompatibleAdapter
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamReasoningTest {

    @Test
    fun openAi_reasoningContentThenContent_emitsFinalAnswerAndOmitsTemperatureForR1() = runTest {
        val server = MockWebServer()
        val sse = buildString {
            append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Thinking...\"}}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(sse)
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("nvidia", ProviderType.NVIDIA_NIM, server.url("/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t1",
                    attemptId = "a1",
                    config = cfg,
                    apiKey = "test-key",
                    modelId = "deepseek-ai/deepseek-r1",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Reply OK"))
                )
            ).toList()

            val text = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("OK", text)
            assertTrue(events.any { it is StreamEvent.Finish })
            assertEquals(1, server.requestCount)

            val recordedBody = server.takeRequest().body.readUtf8()
            assertFalse("Fixed-temperature reasoning models must omit temperature", recordedBody.contains("\"temperature\""))
            assertTrue(recordedBody.contains("\"stream\":true"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAi_emptySseStream_fallsBackToNonStreamingRequest() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: [DONE]\n\n")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"Fallback reply"}}]}""")
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t2",
                    attemptId = "a2",
                    config = cfg,
                    apiKey = "test-key",
                    modelId = "meta-llama/llama-3.3-70b-instruct:free",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Hi"))
                )
            ).toList()

            val text = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Fallback reply", text)
            assertTrue(events.any { it is StreamEvent.Finish })
            assertEquals(2, server.requestCount)
            server.takeRequest()
            val secondReq = server.takeRequest().body.readUtf8()
            assertTrue("Fallback must set stream=false", secondReq.contains("\"stream\":false"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAi_incompleteSseBeforeContent_fallsBackToNonStreamingRequest() = runTest {
        val server = MockWebServer()
        // Stream drops without data: [DONE] and with only reasoning chunk
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"reasoning\":\"hmm\"}}]}\n\n")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"Recovered answer"}}]}""")
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("nvidia", ProviderType.NVIDIA_NIM, server.url("/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t3",
                    attemptId = "a3",
                    config = cfg,
                    apiKey = "test-key",
                    modelId = "nvidia/nemotron-test",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Hi"))
                )
            ).toList()

            val text = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Recovered answer", text)
            assertTrue(events.any { it is StreamEvent.Finish })
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun gemini_thoughtPartsFilteredAndEmptyStreamFallsBackToGenerateContent() = runTest {
        val server = MockWebServer()
        // SSE contains only thought=true part
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"internal thought\",\"thought\":true}]}}]}\n\n")
        )
        // Non-streaming fallback returns real answer
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"candidates":[{"content":{"parts":[{"text":"internal thought","thought":true},{"text":"Gemini final"}]}}]}""")
        )
        server.start()
        try {
            val adapter = GeminiAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("gemini", ProviderType.GEMINI, server.url("/v1beta").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t4",
                    attemptId = "a4",
                    config = cfg,
                    apiKey = "test-key",
                    modelId = "gemini-2.5-flash",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Hi"))
                )
            ).toList()

            val text = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Gemini final", text)
            assertTrue(events.any { it is StreamEvent.Finish })
            assertEquals(2, server.requestCount)
            val r1 = server.takeRequest().path.orEmpty()
            val r2 = server.takeRequest().path.orEmpty()
            assertTrue(r1.contains(":streamGenerateContent"))
            assertTrue(r2.contains(":generateContent"))
        } finally {
            server.shutdown()
        }
    }
}
