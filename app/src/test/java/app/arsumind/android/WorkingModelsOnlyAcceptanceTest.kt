package app.arsumind.android

import app.arsumind.android.data.CostEvidenceEntity
import app.arsumind.android.data.ModelEntity
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.ModelAccessPolicy
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ModelCapabilityCategory
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ModelSelectorFilter
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.domain.SmartAutoRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkingModelsOnlyAcceptanceTest {
    @Test fun multipleKeysKeepAlternatesAndShareTheFirstBatchAcrossProviders() {
        val first = buildCandidate(1, ProviderType.GROQ, health = ModelHealthStatus.NOT_TESTED)
        val second = first.copy(credentialId = "backup")
        val more = buildCandidate(2, ProviderType.GROQ, health = ModelHealthStatus.NOT_TESTED)
        val third = buildCandidate(3, ProviderType.GEMINI, health = ModelHealthStatus.NOT_TESTED)
        val all = listOf(first, first, second, more, third, more.copy(isHidden = true))
        val result = app.arsumind.android.domain.ModelHealthTester.testBatches(all, false, 2)
        assertEquals(listOf(listOf(first, second), listOf(third)), result)
        assertEquals(3, app.arsumind.android.domain.ModelHealthTester.testBatches(all, false, null).size)
    }


    private val now = 1_750_000_000_000L

    private fun buildCandidate(
        idx: Int,
        providerType: ProviderType,
        providerId: String = providerType.id,
        health: ModelHealthStatus,
        costStatus: CostStatus = CostStatus.VERIFIED_FREE,
        hasCostEvidence: Boolean = true,
        isHidden: Boolean = false,
        isRetired: Boolean = false,
        isChat: Boolean = true,
        isFavorite: Boolean = false,
        isPinned: Boolean = false,
        userApprovedLimitedFree: Boolean = true,
        supportsVision: Boolean = false,
        supportsCoding: Boolean = false,
        supportsReasoning: Boolean = false
    ): RouteCandidate {
        val modelId = "vendor/model-$idx"
        val cats = buildSet {
            if (isChat) add(ModelCapabilityCategory.CHAT) else add(ModelCapabilityCategory.EMBEDDINGS)
            if (supportsVision) add(ModelCapabilityCategory.VISION)
            if (supportsCoding) add(ModelCapabilityCategory.CODING)
            if (supportsReasoning) add(ModelCapabilityCategory.REASONING)
        }
        return RouteCandidate(
            providerId = providerId,
            providerType = providerType,
            providerName = providerType.displayName,
            baseUrl = providerType.defaultBaseUrl,
            credentialId = "cred_$providerId",
            credentialAlias = "$providerId key",
            vaultRef = "v_$providerId",
            quotaGroup = "${providerId}_default",
            modelId = modelId,
            modelDisplayName = "Model $idx",
            capabilities = ModelCapabilities(
                supportsText = isChat,
                supportsVision = supportsVision,
                supportsStreaming = true,
                supportsReasoning = supportsReasoning,
                supportsCoding = supportsCoding,
                isEmbeddingOnly = !isChat,
                categories = cats
            ),
            contextLimit = 64_000,
            costEvidence = if (hasCostEvidence) CostEvidence(
                id = "ev_${providerId}_$idx",
                providerId = providerId,
                modelId = modelId,
                accountScope = providerId,
                route = providerType.defaultBaseUrl,
                source = "test",
                checkedAtMillis = now - 1_000L,
                expiresAtMillis = now + Constants.MAX_EVIDENCE_AGE_MS,
                status = costStatus,
                hardStopVerified = costStatus == CostStatus.VERIFIED_FREE
            ) else null,
            consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true, allowImages = true),
            providerEnabled = true,
            credentialEnabled = true,
            isFavorite = isFavorite,
            isRetired = isRetired,
            healthStatus = health,
            isHidden = isHidden,
            inMyModels = health == ModelHealthStatus.WORKING,
            modelAllowInAuto = true,
            isPinned = isPinned,
            userApprovedLimitedFree = userApprovedLimitedFree
        )
    }

    @Test
    fun catalogueOf500_with15Working_showsExactlyThose15_andSmartAutoUsesOnlyThem() {
        val workingIndices = (0 until 15).toSet()
        val providers = listOf(
            ProviderType.OPENROUTER,
            ProviderType.NVIDIA_NIM,
            ProviderType.GROQ,
            ProviderType.GEMINI,
            ProviderType.CUSTOM
        )

        val catalogue = (0 until 500).map { i ->
            val pType = providers[i % providers.size]
            when {
                i in workingIndices -> buildCandidate(
                    idx = i,
                    providerType = pType,
                    providerId = if (pType == ProviderType.CUSTOM) "custom_main" else pType.id,
                    health = ModelHealthStatus.WORKING,
                    costStatus = if (pType == ProviderType.CUSTOM) CostStatus.UNKNOWN else CostStatus.VERIFIED_FREE,
                    hasCostEvidence = pType != ProviderType.CUSTOM,
                    supportsVision = i % 3 == 0,
                    supportsCoding = i % 2 == 0
                )
                i < 100 -> buildCandidate(i, pType, health = ModelHealthStatus.NOT_TESTED, isFavorite = true, isPinned = true)
                i < 200 -> buildCandidate(i, pType, health = ModelHealthStatus.FAILED)
                i < 260 -> buildCandidate(i, pType, health = ModelHealthStatus.DEPRECATED)
                i < 310 -> buildCandidate(i, pType, health = ModelHealthStatus.RATE_LIMITED)
                i < 360 -> buildCandidate(i, pType, health = ModelHealthStatus.TEMP_UNAVAILABLE)
                i < 410 -> buildCandidate(i, pType, health = ModelHealthStatus.WORKING, isChat = false) // embedding-only
                i < 450 -> buildCandidate(i, pType, health = ModelHealthStatus.WORKING, isHidden = true) // user removed
                i < 480 -> buildCandidate(i, pType, health = ModelHealthStatus.WORKING, costStatus = CostStatus.PAID) // paid built-in
                else -> buildCandidate(i, pType, health = ModelHealthStatus.WORKING, isRetired = true)
            }
        }

        val visible = ModelSelectorFilter.filterWorkingModels(
            candidates = catalogue,
            filter = "all",
            searchQuery = "",
            policy = ModelAccessPolicy()
        )
        assertEquals("Selector must display EXACTLY 15 working models out of 500", 15, visible.size)
        val expectedIds = workingIndices.map { "vendor/model-$it" }.toSet()
        assertEquals(expectedIds, visible.map { it.modelId }.toSet())

        // Smart Auto must select ONLY from those 15 models
        val ranked = SmartAutoRouter.rank(
            candidates = catalogue,
            prompt = "Write Kotlin code to parse JSON",
            hasImages = false,
            estimatedPromptTokens = 500,
            gateContext = GateRequestContext(
                strictFreeEnabled = true,
                isAutoMode = true,
                includesContextHistory = false,
                hasAttachments = false,
                nowMillis = now
            )
        )
        assertEquals(15, ranked.size)
        assertTrue(ranked.all { it.candidate.modelId in expectedIds })
        assertTrue(ranked.all { it.candidate.healthStatus == ModelHealthStatus.WORKING })

        // Custom filter must surface only the working Custom API models (not blocked by missing pricing)
        val customOnly = ModelSelectorFilter.filterWorkingModels(catalogue, filter = "custom")
        assertEquals(3, customOnly.size)
        assertTrue(customOnly.all { it.providerType == ProviderType.CUSTOM })
    }

    @Test
    fun dynamicWorkingCount_noFixedCap_5_15_30() {
        for (targetCount in listOf(5, 15, 30)) {
            val all = (0 until 100).map { i ->
                buildCandidate(
                    idx = i,
                    providerType = ProviderType.OPENROUTER,
                    health = if (i < targetCount) ModelHealthStatus.WORKING else ModelHealthStatus.FAILED
                )
            }
            val visible = ModelSelectorFilter.filterWorkingModels(all)
            assertEquals(targetCount, visible.size)
        }
    }

    @Test
    fun temporaryFailureRecovery_andHiddenPersistence() {
        val tempDown = buildCandidate(1, ProviderType.GROQ, health = ModelHealthStatus.RATE_LIMITED)
        assertTrue(ModelSelectorFilter.filterWorkingModels(listOf(tempDown)).isEmpty())

        // After recovery retest succeeds -> reappears immediately
        val recovered = tempDown.copy(healthStatus = ModelHealthStatus.WORKING)
        assertEquals(1, ModelSelectorFilter.filterWorkingModels(listOf(recovered)).size)

        // Manually hidden/removed model stays hidden even when WORKING
        val removed = recovered.copy(isHidden = true)
        assertFalse(ModelSelectorFilter.isWorkingEligible(removed))
        assertTrue(ModelSelectorFilter.filterWorkingModels(listOf(removed)).isEmpty())
    }

    @Test
    fun providerTestStats_reportsExactMeasuredCounts() {
        val models = listOf(
            ModelEntity("or", "m1", "M1", true, false, true, 32000, "e1", healthStatus = "WORKING", lastTestedMillis = 100L),
            ModelEntity("or", "m2", "M2", true, false, true, 32000, "e2", healthStatus = "WORKING", lastTestedMillis = 200L),
            ModelEntity("or", "m3", "M3", true, false, true, 32000, "e3", healthStatus = "FAILED", lastTestedMillis = 300L),
            ModelEntity("or", "m4", "M4", true, false, true, 32000, "e4", healthStatus = "RATE_LIMITED", lastTestedMillis = 400L),
            ModelEntity("or", "m5", "M5", true, false, true, 32000, "e5", healthStatus = "TEMP_UNAVAILABLE", lastTestedMillis = 500L),
            ModelEntity("or", "m6", "M6", true, false, true, 32000, "e6", healthStatus = "NOT_TESTED"),
            ModelEntity("or", "m7", "M7", false, false, false, 8192, "e7", healthStatus = "NOT_TESTED", capabilitiesCsv = "EMBEDDINGS"),
            ModelEntity("or", "m8", "M8", true, false, true, 32000, "e8", healthStatus = "NOT_TESTED")
        )
        val evMap = mapOf(
            "e1" to CostEvidenceEntity("e1", "or", "m1", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e2" to CostEvidenceEntity("e2", "or", "m2", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e3" to CostEvidenceEntity("e3", "or", "m3", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e4" to CostEvidenceEntity("e4", "or", "m4", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e5" to CostEvidenceEntity("e5", "or", "m5", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e6" to CostEvidenceEntity("e6", "or", "m6", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e7" to CostEvidenceEntity("e7", "or", "m7", "or", "r", "s", 0, 10, "VERIFIED_FREE", true, false, ""),
            "e8" to CostEvidenceEntity("e8", "or", "m8", "or", "r", "s", 0, 10, "PAID", false, false, "")
        )
        val stats = ModelSelectorFilter.computeProviderTestStats("or", "OpenRouter", models, evMap)
        assertEquals(8, stats.totalDiscovered)
        assertEquals(6, stats.eligibleModels) // excludes embedding m7 & paid m8
        assertEquals(5, stats.testedCount)
        assertEquals(2, stats.workingCount)
        assertEquals(1, stats.failedCount)
        assertEquals(1, stats.rateLimitedCount)
        assertEquals(1, stats.tempUnavailableCount)
        assertEquals(1, stats.remainingTests) // only m6
        assertEquals(500L, stats.lastTestedMillis)
    }

    @Test
    fun pickerSkipsCoolingKeysAndPreservesConsent() {
        val model = buildCandidate(7, ProviderType.GROQ, health = ModelHealthStatus.WORKING)
        val cooling = model.copy(cooldownUntilMillis = now + 5000L)
        val next = model.copy(credentialId = "backup", consent = model.consent.copy(allowText = false))
        val routes = ModelSelectorFilter.pickerRoutes(listOf(cooling, next), ModelAccessPolicy(), true, false, now)
        assertEquals(listOf(next), routes)
        assertFalse(routes.single().consent.allowText)
        assertTrue(ModelSelectorFilter.pickerRoutes(listOf(model), ModelAccessPolicy(), true, true, now).isEmpty())
    }

    @Test
    fun pickerFiltersHiddenPaidUntestedAndShowsVision() {
        val good = buildCandidate(1, ProviderType.GEMINI, health = ModelHealthStatus.WORKING, supportsVision = true)
        val models = listOf(good.copy(isHidden = true), good.copy(healthStatus = ModelHealthStatus.NOT_TESTED),
            good.copy(costEvidence = good.costEvidence!!.copy(status = CostStatus.PAID)), good)
        assertEquals(listOf(good), ModelSelectorFilter.pickerRoutes(models, ModelAccessPolicy(), true, true, now))
    }
}
