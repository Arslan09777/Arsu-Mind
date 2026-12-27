package app.arsumind.android

import app.arsumind.android.core.security.KeystoreVault
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.data.CredentialEntity
import app.arsumind.android.data.ProviderEntity
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.feature.keys.ApiKeyOperations
import app.arsumind.android.feature.keys.ApiKeysViewModel
import app.arsumind.android.feature.keys.KeyTestBadge
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.AuthTestResult
import app.arsumind.android.providers.OpenAiCompatibleAdapter
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiKeyRegressionTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeOps : ApiKeyOperations {
        var testHandler: suspend (ProviderType, String, String) -> AuthTestResult = { _, _, _ ->
            AuthTestResult(CredentialStatus.KEY_ACCEPTED, note = "OK")
        }
        var testSavedHandler: suspend (String) -> AuthTestResult = { _ ->
            AuthTestResult(CredentialStatus.KEY_ACCEPTED, note = "OK")
        }
        var saveCount = 0
        var deleteCount = 0
        var testInMemoryCount = 0
        var testSavedCount = 0
        var duplicateNextSave = false
        val savedByCredId = mutableMapOf<String, CredentialEntity>()

        override suspend fun testInMemory(
            type: ProviderType,
            baseUrl: String,
            rawApiKey: String,
            existingProviderId: String?
        ): AuthTestResult {
            testInMemoryCount++
            return testHandler(type, baseUrl, rawApiKey)
        }

        override suspend fun save(
            type: ProviderType,
            displayName: String,
            baseUrl: String,
            apiKey: String,
            alias: String,
            consent: ConsentScope,
            existingProviderId: String?,
            existingCredentialId: String?,
            testedResult: AuthTestResult?
        ): ArsuRepository.SaveKeyResult {
            if (duplicateNextSave) return ArsuRepository.SaveKeyResult.DuplicateKey
            saveCount++
            val pId = existingProviderId ?: type.id
            val cId = existingCredentialId ?: "cred_$saveCount"
            val p = ProviderEntity(pId, displayName, baseUrl, type.id, true, consent.allowInAuto, consent.allowText, consent.allowContext, consent.allowImages)
            val c = CredentialEntity(
                id = cId,
                providerId = pId,
                alias = alias.ifBlank { "$displayName key" },
                maskedLastFour = if (apiKey.isNotBlank()) "•••• ${apiKey.takeLast(4)}" else "•••• prev",
                vaultRef = "vref_$cId",
                quotaGroup = "${pId}_default",
                enabled = true,
                status = testedResult?.status?.name ?: CredentialStatus.UNVERIFIED.name,
                boundHost = baseUrl.removePrefix("https://").substringBefore("/"),
                keyFingerprint = if (apiKey.isNotBlank()) KeystoreVault.computeKeyFingerprint(pId, baseUrl, apiKey) else ""
            )
            savedByCredId[cId] = c
            return ArsuRepository.SaveKeyResult.Saved(p, c)
        }

        override suspend fun testSaved(credentialId: String): AuthTestResult {
            testSavedCount++
            return testSavedHandler(credentialId)
        }
        override suspend fun setCredentialEnabled(credentialId: String, enabled: Boolean) {}
        override suspend fun deleteCredentialKeepChats(credentialId: String) {
            deleteCount++
            savedByCredId.remove(credentialId)
        }
    }

    @Test
    fun enterKeyAndPressTest_neverClearsOrSavesOrDeletes() = runTest(testDispatcher) {
        val ops = FakeOps()
        val vm = ApiKeysViewModel(ops)

        vm.updateSetupDraft { it.copy(apiKeyInput = "sk-or-v1-testkey1234") }
        vm.testSetupConnection()
        advanceUntilIdle()

        val draft = vm.uiState.value.activeSetupDraft
        assertEquals("sk-or-v1-testkey1234", draft.apiKeyInput)
        assertEquals(KeyTestBadge.VALID, draft.testBadge)
        assertEquals(0, ops.saveCount)
        assertEquals(0, ops.deleteCount)
    }

    @Test
    fun invalidNetworkServerAndRateLimitErrors_preserveEnteredKey() = runTest(testDispatcher) {
        val ops = FakeOps()
        val vm = ApiKeysViewModel(ops)

        val cases = listOf(
            CredentialStatus.REJECTED to KeyTestBadge.INVALID,
            CredentialStatus.NETWORK_ERROR to KeyTestBadge.NETWORK_ERROR,
            CredentialStatus.SERVER_ERROR to KeyTestBadge.SERVER_ERROR,
            CredentialStatus.RATE_LIMITED to KeyTestBadge.RATE_LIMITED
        )
        for ((status, expectedBadge) in cases) {
            ops.testHandler = { _, _, _ ->
                AuthTestResult(status, note = "Detail: $status")
            }
            vm.updateSetupDraft { it.copy(apiKeyInput = "sk-or-v1-keepme9999") }
            vm.testSetupConnection()
            advanceUntilIdle()
            val draft = vm.uiState.value.activeSetupDraft
            assertEquals("Key must survive $status", "sk-or-v1-keepme9999", draft.apiKeyInput)
            assertEquals(expectedBadge, draft.testBadge)
            assertEquals(0, ops.saveCount)
            assertEquals(0, ops.deleteCount)
        }
    }

    @Test
    fun switchProvidersAndReturn_preservesPerProviderDrafts() = runTest(testDispatcher) {
        val ops = FakeOps()
        val vm = ApiKeysViewModel(ops)

        vm.updateSetupDraft { it.copy(apiKeyInput = "sk-or-v1-openrouter-key") }
        vm.selectSetupProvider(ProviderType.GROQ)
        assertEquals("", vm.uiState.value.activeSetupDraft.apiKeyInput)
        vm.updateSetupDraft { it.copy(apiKeyInput = "gsk_groq_secret_key") }

        // Return to OpenRouter -> original key still intact!
        vm.selectSetupProvider(ProviderType.OPENROUTER)
        assertEquals("sk-or-v1-openrouter-key", vm.uiState.value.activeSetupDraft.apiKeyInput)
        // Return to Groq -> Groq key also intact!
        vm.selectSetupProvider(ProviderType.GROQ)
        assertEquals("gsk_groq_secret_key", vm.uiState.value.activeSetupDraft.apiKeyInput)
    }

    @Test
    fun delayedNetworkResponseAfterEditingKey_isDiscardedAndCannotOverwriteNewerInput() = runTest(testDispatcher) {
        val deferred = CompletableDeferred<AuthTestResult>()
        val ops = FakeOps().apply {
            testHandler = { _, _, _ -> deferred.await() }
        }
        val vm = ApiKeysViewModel(ops)

        vm.updateSetupDraft { it.copy(apiKeyInput = "sk-old-key-1111") }
        vm.testSetupConnection()
        // Advance just enough to enter suspend waiting on deferred
        testScheduler.runCurrent()
        assertEquals(KeyTestBadge.TESTING, vm.uiState.value.activeSetupDraft.testBadge)

        // User edits key while first request is still in flight!
        vm.updateSetupDraft { it.copy(apiKeyInput = "sk-new-key-2222") }
        assertEquals(KeyTestBadge.NOT_TESTED, vm.uiState.value.activeSetupDraft.testBadge)

        // Old request finally finishes with REJECTED -> MUST be ignored!
        deferred.complete(AuthTestResult(CredentialStatus.REJECTED, note = "Old key rejected"))
        advanceUntilIdle()

        val draft = vm.uiState.value.activeSetupDraft
        assertEquals("sk-new-key-2222", draft.apiKeyInput)
        assertEquals(KeyTestBadge.NOT_TESTED, draft.testBadge)
        assertEquals("", draft.testMessage)
    }

    @Test
    fun preventMultipleSimultaneousTestRequests() = runTest(testDispatcher) {
        val deferred = CompletableDeferred<AuthTestResult>()
        val ops = FakeOps().apply {
            testHandler = { _, _, _ -> deferred.await() }
        }
        val vm = ApiKeysViewModel(ops)
        vm.updateSetupDraft { it.copy(apiKeyInput = "sk-or-v1-once") }

        vm.testSetupConnection()
        vm.testSetupConnection()
        vm.testSetupConnection()
        testScheduler.runCurrent()

        assertEquals(1, ops.testInMemoryCount)
        deferred.complete(AuthTestResult(CredentialStatus.KEY_ACCEPTED, note = "OK"))
        advanceUntilIdle()
        assertEquals(KeyTestBadge.VALID, vm.uiState.value.activeSetupDraft.testBadge)
    }

    @Test
    fun replaceExistingKey_cancelOrFailedTest_preservesSavedCredential() = runTest(testDispatcher) {
        val ops = FakeOps().apply {
            testHandler = { _, _, _ -> AuthTestResult(CredentialStatus.REJECTED, note = "Bad replacement") }
        }
        val vm = ApiKeysViewModel(ops)
        val existingProv = ProviderEntity("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openrouter", true, true, true, true, false)
        val existingCred = CredentialEntity("c1", "openrouter", "Primary", "•••• 1234", "vref_c1", "openrouter_default", true, CredentialStatus.KEY_ACCEPTED.name, 100L, "Valid", "openrouter.ai", "fp1")
        ops.savedByCredId["c1"] = existingCred

        vm.openEditEditor(existingProv, existingCred)
        vm.updateEditorDraft { it.copy(apiKeyInput = "sk-bad-replacement") }
        vm.testEditorConnection()
        advanceUntilIdle()

        assertEquals("sk-bad-replacement", vm.uiState.value.editorDraft.apiKeyInput)
        assertEquals(KeyTestBadge.INVALID, vm.uiState.value.editorDraft.testBadge)
        // Saved credential untouched!
        assertEquals(CredentialStatus.KEY_ACCEPTED.name, ops.savedByCredId["c1"]?.status)
        assertEquals(0, ops.saveCount)
        assertEquals(0, ops.deleteCount)

        // Cancel editing -> saved credential still untouched!
        vm.dismissEditor()
        assertFalse(vm.uiState.value.isEditorOpen)
        assertEquals("•••• 1234", ops.savedByCredId["c1"]?.maskedLastFour)
    }

    @Test
    fun duplicateKeySave_showsErrorAndKeepsDraft() = runTest(testDispatcher) {
        val ops = FakeOps().apply { duplicateNextSave = true }
        val vm = ApiKeysViewModel(ops)
        vm.openAddEditor(ProviderType.OPENROUTER)
        vm.updateEditorDraft { it.copy(apiKeyInput = "sk-dup-key-5555") }
        vm.saveEditorKey()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isEditorOpen)
        assertEquals("sk-dup-key-5555", vm.uiState.value.editorDraft.apiKeyInput)
        assertTrue(vm.uiState.value.editorSaveError?.contains("already saved") == true)
    }

    @Test
    fun testMultipleSavedKeysIndependently() = runTest(testDispatcher) {
        val ops = FakeOps().apply {
            testSavedHandler = { id ->
                if (id == "c1") AuthTestResult(CredentialStatus.KEY_ACCEPTED, note = "Valid")
                else AuthTestResult(CredentialStatus.RATE_LIMITED, note = "429")
            }
        }
        val vm = ApiKeysViewModel(ops)
        vm.testSavedCredential("c1")
        vm.testSavedCredential("c2")
        advanceUntilIdle()

        assertEquals(KeyTestBadge.VALID, vm.uiState.value.cardTestFeedback["c1"]?.first)
        assertEquals(KeyTestBadge.RATE_LIMITED, vm.uiState.value.cardTestFeedback["c2"]?.first)
    }

    @Test
    fun openRouterLiveSchema_detectsFreeExtraChargesDynamicAndInputModality() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {
                      "id": "prime-intellect/intellect-4:free",
                      "name": "Intellect 4 Free",
                      "context_length": 1048576,
                      "pricing": {"prompt": "0", "completion": "0"},
                      "architecture": {"modality": "text->text"}
                    },
                    {
                      "id": "google/lyria-4",
                      "name": "Lyria 4",
                      "context_length": 1048576,
                      "pricing": {"prompt": "0", "completion": "0", "request": "0.1"},
                      "architecture": {"modality": "text+audio->text+audio"}
                    },
                    {
                      "id": "openrouter/auto",
                      "name": "Auto Router",
                      "context_length": 200000,
                      "pricing": {"prompt": "-1", "completion": "-1"},
                      "architecture": {"modality": "text->text"}
                    },
                    {
                      "id": "vendor/image-gen-only",
                      "name": "Image Out Only",
                      "context_length": 16000,
                      "pricing": {"prompt": "0", "completion": "0"},
                      "architecture": {"modality": "text->text+image"}
                    },
                    {
                      "id": "vendor/vision-free:free",
                      "name": "Vision In Free",
                      "context_length": 128000,
                      "pricing": {"prompt": "0", "completion": "0"},
                      "architecture": {"modality": "text+image->text"}
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"is_free_tier":true,"limit_remaining":1.5}}"""
            )
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val res = adapter.testAuth(cfg, "sk-or-v1-mock")
            assertEquals(CredentialStatus.KEY_ACCEPTED, res.status)
            assertTrue(res.note.contains("free tier"))

            val byId = res.models.associateBy { it.modelId }
            assertEquals(CostStatus.VERIFIED_FREE, byId["prime-intellect/intellect-4:free"]?.costEvidence?.status)
            assertEquals(CostStatus.PAID, byId["google/lyria-4"]?.costEvidence?.status)
            assertTrue(byId["google/lyria-4"]?.costEvidence?.hasPaidExtrasRisk == true)
            assertEquals(CostStatus.UNKNOWN, byId["openrouter/auto"]?.costEvidence?.status)
            assertFalse("text->text+image must NOT be flagged vision input", byId["vendor/image-gen-only"]!!.capabilities.supportsVision)
            assertTrue("text+image->text MUST be flagged vision input", byId["vendor/vision-free:free"]!!.capabilities.supportsVision)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openRouterAuthKey429And500_reportedDistinctly() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[{"id":"m:free","pricing":{"prompt":"0","completion":"0"}}]}"""))
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "45").setBody("""{"error":{"message":"Too many requests"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[{"id":"m:free","pricing":{"prompt":"0","completion":"0"}}]}"""))
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"message":"Service down"}}"""))
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val r429 = adapter.testAuth(cfg, "sk-test")
            assertEquals(CredentialStatus.RATE_LIMITED, r429.status)
            assertEquals(45L, r429.error?.retryAfterSeconds)

            val r503 = adapter.testAuth(cfg, "sk-test")
            assertEquals(CredentialStatus.SERVER_ERROR, r503.status)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openRouterStream_neverSendsFallbackArraysAndNeverEmitsFinishAfterFailure() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\ndata: {\"error\":{\"message\":\"upstream crash\"}}\n\n")
        )
        server.start()
        try {
            val adapter = OpenAiCompatibleAdapter(OkHttpClient(), allowTestHttp = true)
            val cfg = AdapterConfig("openrouter", ProviderType.OPENROUTER, server.url("/api/v1").toString().trimEnd('/'))
            val events = adapter.streamChat(
                StreamChatRequest(
                    turnId = "t1",
                    attemptId = "a1",
                    config = cfg,
                    apiKey = "sk-or-v1-test",
                    modelId = "prime-intellect/intellect-4:free",
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Hi"))
                )
            ).toList()

            val recorded = server.takeRequest()
            val body = recorded.body.readUtf8()
            assertEquals("Bearer sk-or-v1-test", recorded.getHeader("Authorization"))
            assertEquals("ARSU Mind", recorded.getHeader("X-Title"))
            assertFalse("Must never send fallback models array", body.contains("\"models\""))
            assertFalse("Must never send OpenRouter fallback route", body.contains("\"route\""))

            assertTrue(events.any { it is StreamEvent.Delta && it.text == "Hello" })
            assertTrue(events.any { it is StreamEvent.Failure && it.error.kind == ApiErrorKind.SERVER_5XX })
            assertFalse("Must NOT emit Finish after Failure!", events.any { it is StreamEvent.Finish })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun saveUntestedKey_autoSyncsModelsAndKeepsSavedCredential() = runTest(testDispatcher) {
        val ops = FakeOps()
        val vm = ApiKeysViewModel(ops)

        vm.openAddEditor(ProviderType.OPENROUTER)
        vm.updateEditorDraft { it.copy(apiKeyInput = "sk-or-v1-directsave1234") }
        vm.saveEditorKey()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isEditorOpen)
        assertEquals(1, ops.saveCount)
        assertEquals(1, ops.testSavedCount)
        assertEquals(0, ops.deleteCount)
        assertEquals(ApiKeysViewModel.TOAST_KEY_SAVED, vm.uiState.value.toastMessage)
        assertEquals(KeyTestBadge.VALID, vm.uiState.value.cardTestFeedback["cred_1"]?.first)
    }

    @Test
    fun saveAlreadyTestedRejectedOrMetadataOnly_doesNotRedundantlySync() = runTest(testDispatcher) {
        val ops = FakeOps().apply {
            testHandler = { _, _, _ -> AuthTestResult(CredentialStatus.REJECTED, note = "401") }
        }
        val vm = ApiKeysViewModel(ops)

        // Rejected key saved explicitly -> do NOT spam a second testSaved call
        vm.openAddEditor(ProviderType.OPENROUTER)
        vm.updateEditorDraft { it.copy(apiKeyInput = "sk-or-v1-badkey") }
        vm.testEditorConnection()
        advanceUntilIdle()
        vm.saveEditorKey()
        advanceUntilIdle()
        assertEquals(1, ops.saveCount)
        assertEquals(0, ops.testSavedCount)

        // Editing alias only (blank key input) -> do NOT trigger network test
        val existingProv = ProviderEntity("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openrouter", true, true, true, true, false)
        val existingCred = CredentialEntity("c1", "openrouter", "Old", "•••• 1234", "vref_c1", "openrouter_default", true, CredentialStatus.KEY_ACCEPTED.name, 100L, "Valid", "openrouter.ai", "fp1")
        vm.openEditEditor(existingProv, existingCred)
        vm.updateEditorDraft { it.copy(alias = "Renamed Key") }
        vm.saveEditorKey()
        advanceUntilIdle()
        assertEquals(2, ops.saveCount)
        assertEquals(0, ops.testSavedCount)
    }

    @Test
    fun daosNeverUseOnConflictReplace_preventingCascadeDeletes() {
        val daosFile = listOf(
            java.io.File("src/main/java/app/arsumind/android/data/Daos.kt"),
            java.io.File("app/src/main/java/app/arsumind/android/data/Daos.kt")
        ).firstOrNull { it.exists() }
        assertTrue("Daos.kt must be readable from unit test working directory", daosFile != null)
        val source = daosFile!!.readText()
        assertFalse(
            "Daos.kt must NEVER use OnConflictStrategy.REPLACE because SQLite REPLACE runs DELETE+INSERT and triggers ON DELETE CASCADE!",
            source.contains("OnConflictStrategy.REPLACE")
        )
        assertTrue("Daos.kt must use Room @Upsert (ON CONFLICT DO UPDATE)", source.contains("@Upsert"))
    }

    @Test
    fun fingerprintIsDeterministicAndDoesNotLeakPlaintext() {
        val secret = "sk-or-v1-supersecret999"
        val fp1 = KeystoreVault.computeKeyFingerprint("openrouter", "openrouter.ai", secret)
        val fp2 = KeystoreVault.computeKeyFingerprint("openrouter", "openrouter.ai", "  $secret  ")
        val fpOther = KeystoreVault.computeKeyFingerprint("groq", "api.groq.com", secret)
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fpOther)
        assertFalse(fp1.contains("supersecret"))
        assertNull(vmDummyCheck())
    }

    private fun vmDummyCheck(): String? = null
}
