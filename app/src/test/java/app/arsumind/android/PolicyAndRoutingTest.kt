package app.arsumind.android

import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.ContextBudgeter
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostPolicyGate
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.DenyReason
import app.arsumind.android.domain.GateDecision
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RetryPolicy
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.domain.SmartAutoRouter
import app.arsumind.android.domain.ChatTurnMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyAndRoutingTest {
    private val now = 1_750_000_000_000L

    private fun candidate(
        id: String = "openrouter/free",
        provider: ProviderType = ProviderType.OPENROUTER,
        status: CostStatus = CostStatus.VERIFIED_FREE,
        hardStop: Boolean = true,
        extrasRisk: Boolean = false,
        vision: Boolean = false,
        ageMs: Long = 1000L,
        expired: Boolean = false,
        consent: ConsentScope = ConsentScope(allowInAuto = true, allowText = true, allowContext = true, allowImages = true),
        cooldownUntil: Long? = null,
        avgFirstTokenMs: Double? = null,
        contextLimit: Int = 32_000,
        isFavorite: Boolean = false
    ) = RouteCandidate(
        providerId = provider.id,
        providerType = provider,
        providerName = provider.displayName,
        baseUrl = provider.defaultBaseUrl,
        credentialId = "cred_$id",
        credentialAlias = "Key",
        vaultRef = "vref_$id",
        quotaGroup = "${provider.id}_group",
        modelId = id,
        modelDisplayName = id,
        capabilities = ModelCapabilities(supportsText = true, supportsVision = vision),
        contextLimit = contextLimit,
        costEvidence = CostEvidence(
            id = "ev_$id",
            providerId = provider.id,
            modelId = id,
            accountScope = provider.id,
            route = provider.defaultBaseUrl,
            source = "test",
            checkedAtMillis = now - ageMs,
            expiresAtMillis = if (expired) now - 1L else now + Constants.MAX_EVIDENCE_AGE_MS,
            status = status,
            hardStopVerified = hardStop,
            hasPaidExtrasRisk = extrasRisk
        ),
        consent = consent,
        providerEnabled = true,
        credentialEnabled = true,
        isFavorite = isFavorite,
        avgFirstTokenMs = avgFirstTokenMs,
        cooldownUntilMillis = cooldownUntil
    )

    private fun ctx(
        strictFree: Boolean = true,
        isAuto: Boolean = false,
        hasAttachments: Boolean = false,
        hasPaidFallback: Boolean = false,
        paidConfirmedOnce: Boolean = false
    ) = GateRequestContext(
        strictFreeEnabled = strictFree,
        isAutoMode = isAuto,
        includesContextHistory = true,
        hasAttachments = hasAttachments,
        hasPaidFallbackPayload = hasPaidFallback,
        paidConfirmedByUserOnce = paidConfirmedOnce,
        nowMillis = now
    )

    @Test
    fun test05_paidAndUnknownBlockedWhenStrictFreeOn() {
        val paid = candidate(status = CostStatus.PAID)
        val unknown = candidate(status = CostStatus.UNKNOWN)
        assertEquals(DenyReason.PAID_BLOCKED_STRICT_FREE, (CostPolicyGate.evaluate(paid, ctx()) as GateDecision.Deny).reason)
        assertEquals(DenyReason.UNKNOWN_COST_BLOCKED, (CostPolicyGate.evaluate(unknown, ctx()) as GateDecision.Deny).reason)
    }

    @Test
    fun test06_paidExtrasRiskBlocksEvenVerifiedFree() {
        val c = candidate(status = CostStatus.VERIFIED_FREE, extrasRisk = true)
        assertEquals(DenyReason.PAID_EXTRAS_RISK, (CostPolicyGate.evaluate(c, ctx(hasAttachments = false)) as GateDecision.Deny).reason)
    }

    @Test
    fun test07_expiredOrStaleEvidenceBlocked() {
        val exp = candidate(expired = true)
        val stale = candidate(ageMs = Constants.MAX_EVIDENCE_AGE_MS + 10_000L)
        assertEquals(DenyReason.STALE_OR_MISSING_EVIDENCE, (CostPolicyGate.evaluate(exp, ctx()) as GateDecision.Deny).reason)
        assertEquals(DenyReason.STALE_OR_MISSING_EVIDENCE, (CostPolicyGate.evaluate(stale, ctx()) as GateDecision.Deny).reason)
    }

    @Test
    fun test12_missingImageConsentBlocksSend() {
        val c = candidate(vision = true, consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true, allowImages = false))
        assertEquals(DenyReason.MISSING_IMAGE_CONSENT, (CostPolicyGate.evaluate(c, ctx(hasAttachments = true)) as GateDecision.Deny).reason)
    }

    @Test
    fun test25_paidFallbackArrayAlwaysForbidden() {
        val c = candidate(status = CostStatus.VERIFIED_FREE)
        assertEquals(DenyReason.FALLBACK_ARRAY_FORBIDDEN, (CostPolicyGate.evaluate(c, ctx(hasPaidFallback = true)) as GateDecision.Deny).reason)
    }

    @Test
    fun limitedFreeWithoutHardStopBlocked() {
        val c = candidate(status = CostStatus.LIMITED_FREE, hardStop = false)
        assertEquals(DenyReason.LIMITED_FREE_WITHOUT_HARD_STOP, (CostPolicyGate.evaluate(c, ctx()) as GateDecision.Deny).reason)
    }

    @Test
    fun test08_09_10_retryPolicyRespectsManualStopAndOutput() {
        val err429 = NormalizedApiError(ApiErrorKind.RATE_LIMITED_429, 429, 30L, "Rate limited")
        assertFalse(RetryPolicy.shouldFallback(err429, isAutoMode = false, stoppedByUser = false, hasEmittedOutput = false, attemptCount = 1))
        assertFalse(RetryPolicy.shouldFallback(err429, isAutoMode = true, stoppedByUser = true, hasEmittedOutput = false, attemptCount = 1))
        assertFalse(RetryPolicy.shouldFallback(err429, isAutoMode = true, stoppedByUser = false, hasEmittedOutput = true, attemptCount = 1))
        assertFalse(RetryPolicy.shouldFallback(err429, isAutoMode = true, stoppedByUser = false, hasEmittedOutput = false, attemptCount = 3))
        assertTrue(RetryPolicy.shouldFallback(err429, isAutoMode = true, stoppedByUser = false, hasEmittedOutput = false, attemptCount = 1))

        val err401 = NormalizedApiError(ApiErrorKind.UNAUTHORIZED_401, 401, null, "Bad key")
        assertFalse(RetryPolicy.shouldFallback(err401, isAutoMode = true, stoppedByUser = false, hasEmittedOutput = false, attemptCount = 1))
    }

    @Test
    fun autoRouterAlwaysEnforcesStrictFreeAndRanksVision() {
        val paidFast = candidate(id = "paid/gpt", status = CostStatus.PAID, vision = true, avgFirstTokenMs = 200.0).copy(healthStatus = app.arsumind.android.domain.ModelHealthStatus.WORKING)
        val freeText = candidate(id = "free/text", status = CostStatus.VERIFIED_FREE, vision = false, avgFirstTokenMs = 400.0).copy(healthStatus = app.arsumind.android.domain.ModelHealthStatus.WORKING)
        val freeVision = candidate(id = "free/vision", status = CostStatus.VERIFIED_FREE, vision = true, avgFirstTokenMs = 900.0).copy(healthStatus = app.arsumind.android.domain.ModelHealthStatus.WORKING)

        val ranked = SmartAutoRouter.rank(
            candidates = listOf(paidFast, freeText, freeVision),
            prompt = "Audit this website screenshot",
            hasImages = true,
            estimatedPromptTokens = 500,
            gateContext = ctx(strictFree = false, isAuto = true, hasAttachments = true)
        )
        assertEquals(1, ranked.size)
        assertEquals("free/vision", ranked.first().candidate.modelId)
    }

    @Test
    fun test15_contextBudgeterDisclosesOmittedTurns() {
        val history = (1..40).map { ChatTurnMessage(MessageRole.USER, "Long message content #$it " + "x".repeat(400)) }
        val res = ContextBudgeter.fit(
            systemPrompt = "Be helpful",
            historyTurns = history,
            currentUserTurn = ChatTurnMessage(MessageRole.USER, "Latest question"),
            modelContextLimit = 4096,
            outputReserve = 1024,
            safetyMargin = 512,
            includeHistory = true
        )
        assertTrue(res.omittedMessageCount > 0)
        assertEquals("Latest question", res.messagesToSend.last().content)
    }
}
