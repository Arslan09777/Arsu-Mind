package app.arsumind.android

import app.arsumind.android.core.network.ErrorNormalizer
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatAttachmentInput
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RetryPolicy
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.GeminiAdapter
import app.arsumind.android.providers.OpenAiCompatibleAdapter
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class NetworkThreadingRegressionTest {

    private fun mainThreadGuardClient(mainThreadRef: AtomicReference<Thread?>, hitMainThread: AtomicBoolean): OkHttpClient {
        val guard = Interceptor { chain ->
            val current = Thread.currentThread()
            if (current === mainThreadRef.get()) {
                hitMainThread.set(true)
                throw IllegalStateException("NetworkOnMainThreadException simulated on ${current.name}")
            }
            chain.proceed(chain.request())
        }
        return OkHttpClient.Builder().addInterceptor(guard).build()
    }

    @Test
    fun openAiStreamChat_collectedOnMainThread_neverTouchesMainThreadForNetworkOrAttachments() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "fake-android-main") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val mainThreadRef = AtomicReference<Thread?>()
        val hitMainThread = AtomicBoolean(false)
        val attachmentLoadedOnMain = AtomicBoolean(false)

        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"from OpenRouter!\"}}]}\n\n" +
                        "data: [DONE]\n\n"
                )
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(
                client = mainThreadGuardClient(mainThreadRef, hitMainThread),
                allowTestHttp = true
            )
            val cfg = AdapterConfig(
                providerId = "openrouter",
                providerType = ProviderType.OPENROUTER,
                baseUrl = server.url("/api/v1").toString().trimEnd('/')
            )
            val events = withContext(mainDispatcher) {
                mainThreadRef.set(Thread.currentThread())
                adapter.streamChat(
                    StreamChatRequest(
                        turnId = "t1",
                        attemptId = "a1",
                        config = cfg,
                        apiKey = "sk-or-v1-test",
                        modelId = "openrouter/free",
                        messages = listOf(
                            ChatTurnMessage(
                                MessageRole.USER,
                                "hello",
                                attachments = listOf(
                                    ChatAttachmentInput("att1", "tmp_att1.enc", "image/jpeg", 4L)
                                )
                            )
                        ),
                        loadAttachmentBytes = {
                            if (Thread.currentThread() === mainThreadRef.get()) {
                                attachmentLoadedOnMain.set(true)
                            }
                            byteArrayOf(1, 2, 3, 4)
                        }
                    )
                ).toList()
            }

            assertFalse("OkHttp MUST NOT run on the collector's main thread!", hitMainThread.get())
            assertFalse("Attachment loading MUST NOT run on the collector's main thread!", attachmentLoadedOnMain.get())
            assertTrue("Expected Start event", events.any { it is StreamEvent.Start })
            val combined = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Hello from OpenRouter!", combined)
            assertTrue("Expected Finish event", events.any { it is StreamEvent.Finish })
            assertFalse("Unexpected Failure event: $events", events.any { it is StreamEvent.Failure })
        } finally {
            server.shutdown()
            mainDispatcher.close()
            mainExecutor.shutdownNow()
        }
    }

    @Test
    fun geminiStreamChat_collectedOnMainThread_neverTouchesMainThread() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "fake-android-main") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val mainThreadRef = AtomicReference<Thread?>()
        val hitMainThread = AtomicBoolean(false)

        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Hi from Gemini\"}]}}]}\n\n"
                )
        )
        server.start()
        try {
            val adapter = GeminiAdapter(
                client = mainThreadGuardClient(mainThreadRef, hitMainThread),
                allowTestHttp = true
            )
            val cfg = AdapterConfig(
                providerId = "gemini",
                providerType = ProviderType.GEMINI,
                baseUrl = server.url("/v1beta").toString().trimEnd('/')
            )
            val events = withContext(mainDispatcher) {
                mainThreadRef.set(Thread.currentThread())
                adapter.streamChat(
                    StreamChatRequest(
                        turnId = "t2",
                        attemptId = "a2",
                        config = cfg,
                        apiKey = "AIzaMock",
                        modelId = "gemini-2.0-flash",
                        messages = listOf(ChatTurnMessage(MessageRole.USER, "hello"))
                    )
                ).toList()
            }

            assertFalse("Gemini OkHttp MUST NOT run on main thread!", hitMainThread.get())
            val combined = events.filterIsInstance<StreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Hi from Gemini", combined)
            assertTrue(events.any { it is StreamEvent.Finish })
        } finally {
            server.shutdown()
            mainDispatcher.close()
            mainExecutor.shutdownNow()
        }
    }

    @Test
    fun rapidStreaming_dropsZeroDeltas() = runBlocking {
        val server = MockWebServer()
        val body = buildString {
            repeat(150) { i ->
                append("data: {\"choices\":[{\"delta\":{\"content\":\"[$i]\"}}]}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body)
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t3",
                    attemptId = "a3",
                    config = cfg,
                    apiKey = "sk-test",
                    modelId = "openrouter/free",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "count"))
                )
            ).toList()
            val deltas = events.filterIsInstance<StreamEvent.Delta>()
            assertEquals("Must receive all 150 streamed deltas without dropping any", 150, deltas.size)
            assertEquals("[0]", deltas.first().text)
            assertEquals("[149]", deltas.last().text)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun stopCancellation_cancelsActiveCallImmediately() = runBlocking {
        val started = CountDownLatch(1)
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE)
        )
        server.start()
        try {
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    started.countDown()
                    chain.proceed(chain.request())
                }
                .build()
            val adapter = OpenAiCompatibleAdapter(client, allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val job = launch(Dispatchers.Default) {
                adapter.streamChat(
                    StreamChatRequest(
                        turnId = "t4",
                        attemptId = "a4",
                        config = cfg,
                        apiKey = "sk-test",
                        modelId = "openrouter/free",
                        messages = listOf(ChatTurnMessage(MessageRole.USER, "hi"))
                    )
                ).toList()
            }
            assertTrue("Request must start on background thread", started.await(3, TimeUnit.SECONDS))
            withTimeout(2_000L) {
                adapter.cancel("a4")
                job.cancel()
                job.join()
            }
            assertTrue(job.isCancelled)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun errorClassification_distinguishesInternalFromNetworkAndPolicy() {
        val internal = ErrorNormalizer.fromException(IllegalStateException("bad state"))
        assertEquals(ApiErrorKind.INTERNAL_ERROR, internal.kind)
        assertFalse(
            RetryPolicy.shouldFallback(
                error = internal,
                isAutoMode = true,
                stoppedByUser = false,
                hasEmittedOutput = false,
                attemptCount = 1
            )
        )

        assertEquals(ApiErrorKind.OFFLINE, ErrorNormalizer.fromException(UnknownHostException("no dns")).kind)
        assertEquals(ApiErrorKind.TIMEOUT, ErrorNormalizer.fromException(SocketTimeoutException("timeout")).kind)
        assertEquals(ApiErrorKind.UNAUTHORIZED_401, ErrorNormalizer.fromHttpStatus(401, null, null).kind)
        assertEquals(ApiErrorKind.RATE_LIMITED_429, ErrorNormalizer.fromHttpStatus(429, null, null).kind)
        assertEquals(ApiErrorKind.SERVER_5XX, ErrorNormalizer.fromHttpStatus(503, null, null).kind)
        assertFalse(
            RetryPolicy.shouldFallback(
                NormalizedApiError(ApiErrorKind.UNAUTHORIZED_401, 401, null, "bad key"),
                isAutoMode = true, stoppedByUser = false, hasEmittedOutput = false, attemptCount = 1
            )
        )
    }

    @Test
    fun adaptersAndSource_enforceIoDispatcherAndForbidPermitAllOrGlobalScope() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val openAi = File(root, "app/arsumind/android/providers/OpenAiCompatibleAdapter.kt").readText()
        val gemini = File(root, "app/arsumind/android/providers/GeminiAdapter.kt").readText()

        assertTrue(openAi.contains(".flowOn(Dispatchers.IO)"))
        assertTrue(openAi.contains("launch(Dispatchers.IO)"))
        assertTrue(gemini.contains(".flowOn(Dispatchers.IO)"))
        assertTrue(gemini.contains("launch(Dispatchers.IO)"))

        val allKt = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        for (f in allKt) {
            val txt = f.readText()
            assertFalse("${f.name} must never call permitAll()", txt.contains("permitAll("))
            assertFalse("${f.name} must never use GlobalScope", txt.contains("GlobalScope"))
        }
    }
}
