package app.arsumind.android

import app.arsumind.android.core.network.SseEvent
import app.arsumind.android.core.network.SseParser
import app.arsumind.android.core.security.BackupCrypto
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.providers.AdapterConfig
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
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

class SecurityAndStreamingTest {

    @Test
    fun test17_backupCryptoRoundtripAndWrongPasswordFails() {
        val original = """{"chats":[{"id":"c1","title":"Homepage audit"}]}""".toByteArray(StandardCharsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(original, "StrongPass#2026", iterations = 15_000)
        val decrypted = BackupCrypto.decrypt(encrypted, "StrongPass#2026")
        assertEquals(String(original, StandardCharsets.UTF_8), String(decrypted, StandardCharsets.UTF_8))

        val wrong = runCatching { BackupCrypto.decrypt(encrypted, "WrongPass#2026") }
        assertTrue(wrong.isFailure)

        // Tamper one ciphertext byte -> GCM auth must fail!
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        assertTrue(runCatching { BackupCrypto.decrypt(tampered, "StrongPass#2026") }.isFailure)
    }

    @Test
    fun test13_hostValidatorBlocksHttpPrivateHostsAndHeaderSmuggling() {
        assertTrue(HostValidator.validateHttpsBaseUrl("http://api.example.com/v1") is HostValidationResult.Invalid)
        assertTrue(HostValidator.validateHttpsBaseUrl("https://127.0.0.1/v1") is HostValidationResult.Invalid)
        assertTrue(HostValidator.validateHttpsBaseUrl("https://169.254.169.254/latest") is HostValidationResult.Invalid)
        assertTrue(HostValidator.validateHttpsBaseUrl("https://192.168.1.10/v1") is HostValidationResult.Invalid)
        assertTrue(HostValidator.validateHttpsBaseUrl("https://localhost/v1") is HostValidationResult.Invalid)
        assertTrue(HostValidator.validateHttpsBaseUrl("https://api.example.com/v1") is HostValidationResult.Valid)

        assertFalse(HostValidator.isSameOrigin("api.example.com", "https://evil.example.net/steal"))
        assertTrue(HostValidator.isSameOrigin("api.example.com", "https://api.example.com/v2/chat"))

        val clean = HostValidator.sanitizeCustomHeaders(
            mapOf(
                "Host" to "evil.com",
                "Authorization" to "Bearer steal",
                "X-Custom-Tenant" to "abc\r\nInjected: 1"
            )
        )
        assertFalse(clean.containsKey("Host"))
        assertFalse(clean.containsKey("Authorization"))
        assertEquals("abcInjected: 1", clean["X-Custom-Tenant"])
    }

    @Test
    fun test26_logRedactorRemovesKeysAndTokens() {
        val raw = "Authorization: Bearer sk-1234567890abcdef https://x.com?api_key=AIzaSySecretKeyValue1234567890 gsk_abcdefghijklmno"
        val safe = LogRedactor.redact(raw)
        assertFalse(safe.contains("sk-1234567890abcdef"))
        assertFalse(safe.contains("AIzaSySecretKeyValue1234567890"))
        assertFalse(safe.contains("gsk_abcdefghijklmno"))
        assertEquals("•••• wxyz", LogRedactor.maskKey("sk-test-key-wxyz"))
    }

    @Test
    fun test23_sseParserHandlesSplitUtf8AndMultilineEvents() {
        val payload = "data: Namaste 🚀\r\ndata: line 2\r\n\r\n: keepalive\n\ndata: [DONE]\n\n"
        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        // Feed 1 byte at a time to force split multi-byte UTF-8 emoji sequences!
        val oneByteStream = object : InputStream() {
            var pos = 0
            override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= bytes.size) return -1
                b[off] = bytes[pos++]
                return 1
            }
        }
        val events = mutableListOf<SseEvent>()
        SseParser.parseStream(oneByteStream, onEvent = { events.add(it); true })
        assertEquals(2, events.size)
        assertEquals("Namaste 🚀\nline 2", events[0].data)
        assertEquals("[DONE]", events[1].data)
    }

    @Test
    fun test04_openRouterPublicListWith401AuthKeyNeverMarksValid() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[{"id":"meta-llama/llama-3:free","name":"Llama 3 Free","context_length":8192,"pricing":{"prompt":"0","completion":"0"}}]}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid key"}}"""))
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient.Builder().followRedirects(false).build(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val res = adapter.testAuth(cfg, "bad-key")
            assertEquals(CredentialStatus.REJECTED, res.status)
            assertEquals(1, res.models.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun test13_redirectBlockedNeverForwardsCredentials() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "https://attacker.example/steal"))
        server.start()
        try {
            val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val adapter = OpenAiCompatibleAdapter(client, allowTestHttp = true)
            val cfg = AdapterConfig("custom", ProviderType.CUSTOM, server.url("/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t1",
                    attemptId = "a1",
                    config = cfg,
                    apiKey = "secret-key",
                    modelId = "m1",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "hi"))
                )
            ).toList()
            val failure = events.filterIsInstance<StreamEvent.Failure>().firstOrNull()
            assertEquals(ApiErrorKind.REDIRECT_BLOCKED, failure?.error?.kind)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
