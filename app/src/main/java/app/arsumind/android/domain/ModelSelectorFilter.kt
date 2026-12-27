package app.arsumind.android.domain

import app.arsumind.android.data.CostEvidenceEntity
import app.arsumind.android.data.ModelEntity

data class ProviderTestStats(
    val providerId: String,
    val providerName: String,
    val totalDiscovered: Int,
    val eligibleModels: Int,
    val testedCount: Int,
    val workingCount: Int,
    val failedCount: Int,
    val rateLimitedCount: Int,
    val tempUnavailableCount: Int,
    val remainingTests: Int,
    val lastTestedMillis: Long?
)

/**
 * Single authoritative filter for the "Working Models Only" selector system.
 * Normal chat model pickers and Smart Auto MUST only surface verified WORKING models
 * (plus local/fake demo mode when offline).
 */
object ModelSelectorFilter {

    fun isWorkingEligible(
        candidate: RouteCandidate,
        policy: ModelAccessPolicy = ModelAccessPolicy()
    ): Boolean {
        if (candidate.providerType.isFake) return true
        if (!candidate.providerEnabled || !candidate.credentialEnabled) return false
        if (candidate.isHidden || candidate.isRetired) return false
        if (!candidate.capabilities.isChatCompatible) return false
        if (candidate.healthStatus != ModelHealthStatus.WORKING) return false

        val status = candidate.costEvidence?.status ?: CostStatus.UNKNOWN
        if (status == CostStatus.PAID && !policy.allowPaidModels) return false

        // Custom APIs are user-managed: never block purely for missing pricing metadata.
        if (candidate.providerType.isCustom) return true

        if (status == CostStatus.UNKNOWN && !policy.allowUnknownCostModels) return false
        if (status == CostStatus.LIMITED_FREE && !policy.enableLimitedFreeModels) return false
        if (status == CostStatus.VERIFIED_FREE && !policy.enableFreeModels) return false
        if (candidate.providerType == ProviderType.NVIDIA_NIM && !policy.includeNvidiaNimModels) return false
        return true
    }

    /** Apply the live policy before deduplication, so a cooling key cannot hide a usable one. */
    fun pickerRoutes(
        candidates: List<RouteCandidate>, policy: ModelAccessPolicy, strict: Boolean,
        images: Boolean, now: Long, preferredKey: String? = null
    ): List<RouteCandidate> {
        val context = GateRequestContext(
            strictFreeEnabled = strict, isAutoMode = false, includesContextHistory = false,
            hasAttachments = images, policy = policy, nowMillis = now
        )
        return candidates.asSequence()
            .filter { isWorkingEligible(it, policy) && !it.providerType.isFake }
            .filter { it.costEvidence?.status != CostStatus.PAID }
            .filter { !images || it.capabilities.supportsVision }
            .filter { route ->
                // Preview eligibility after a possible consent prompt. The original route is
                // returned unchanged and the send path must still obtain real consent.
                val preview = route.copy(consent = route.consent.copy(allowText = true, allowImages = true))
                CostPolicyGate.evaluate(preview, context) is GateDecision.Allow
            }
            .sortedByDescending { it.credentialId == preferredKey }
            .distinctBy { it.providerId to it.modelId }
            .toList()
    }

    fun filterWorkingModels(
        candidates: List<RouteCandidate>,
        filter: String = "all",
        searchQuery: String = "",
        policy: ModelAccessPolicy = ModelAccessPolicy()
    ): List<RouteCandidate> {
        val q = searchQuery.trim().lowercase()
        return candidates
            .filter { isWorkingEligible(it, policy) }
            .distinctBy { "${it.providerId}:${it.modelId}" }
            .filter { c ->
                val matchQ = q.isEmpty() ||
                    c.modelDisplayName.lowercase().contains(q) ||
                    c.modelId.lowercase().contains(q) ||
                    c.providerName.lowercase().contains(q)
                val matchFilter = when {
                    filter == "fav" -> c.isFavorite
                    filter == "vision" -> c.capabilities.supportsVision
                    filter == "coding" -> c.capabilities.supportsCoding
                    filter == "reasoning" -> c.capabilities.supportsReasoning
                    filter == "custom" -> c.providerType.isCustom
                    filter.startsWith("provider:") -> c.providerId == filter.removePrefix("provider:")
                    else -> true
                }
                matchQ && matchFilter
            }
            .sortedWith(
                compareByDescending<RouteCandidate> { it.isPinned }
                    .thenByDescending { it.isFavorite }
                    .thenBy { it.providerName }
                    .thenBy { it.modelDisplayName }
            )
    }

    fun computeProviderTestStats(
        providerId: String,
        providerName: String,
        models: List<ModelEntity>,
        evidenceMap: Map<String, CostEvidenceEntity>,
        isCustomProvider: Boolean = false
    ): ProviderTestStats {
        val provModels = models.filter { it.providerId == providerId }
        val total = provModels.size
        var eligible = 0
        var tested = 0
        var working = 0
        var failed = 0
        var rateLimited = 0
        var tempUnavailable = 0
        var lastTested: Long? = null

        provModels.forEach { m ->
            val health = runCatching { ModelHealthStatus.valueOf(m.healthStatus) }.getOrDefault(ModelHealthStatus.NOT_TESTED)
            val evStatus = m.costEvidenceId?.let { evidenceMap[it]?.status }
                ?.let { runCatching { CostStatus.valueOf(it) }.getOrNull() }
                ?: CostStatus.UNKNOWN
            val caps = m.capabilitiesCsv.split(',')
                .mapNotNull { runCatching { ModelCapabilityCategory.valueOf(it.trim()) }.getOrNull() }
            val isChat = m.supportsText && (caps.isEmpty() || caps.any { it.isChatCompatible })
            val isEligible = isChat && !m.isRetired && (isCustomProvider || evStatus != CostStatus.PAID)
            if (isEligible) eligible++

            if (health != ModelHealthStatus.NOT_TESTED && health != ModelHealthStatus.TESTING) {
                tested++
            }
            when (health) {
                ModelHealthStatus.WORKING -> working++
                ModelHealthStatus.RATE_LIMITED -> rateLimited++
                ModelHealthStatus.TEMP_UNAVAILABLE -> tempUnavailable++
                ModelHealthStatus.FAILED,
                ModelHealthStatus.DEPRECATED,
                ModelHealthStatus.ACCESS_DENIED,
                ModelHealthStatus.INVALID_CREDENTIALS -> failed++
                else -> {}
            }
            m.lastTestedMillis?.let { ts ->
                if (lastTested == null || ts > lastTested!!) lastTested = ts
            }
        }

        val remaining = provModels.count { m ->
            val health = runCatching { ModelHealthStatus.valueOf(m.healthStatus) }.getOrDefault(ModelHealthStatus.NOT_TESTED)
            val caps = m.capabilitiesCsv.split(',')
                .mapNotNull { runCatching { ModelCapabilityCategory.valueOf(it.trim()) }.getOrNull() }
            val isChat = m.supportsText && (caps.isEmpty() || caps.any { it.isChatCompatible })
            val evStatus = m.costEvidenceId?.let { evidenceMap[it]?.status }
                ?.let { runCatching { CostStatus.valueOf(it) }.getOrNull() }
                ?: CostStatus.UNKNOWN
            isChat && !m.isRetired && !m.isHidden &&
                (isCustomProvider || evStatus != CostStatus.PAID) &&
                health == ModelHealthStatus.NOT_TESTED
        }

        return ProviderTestStats(
            providerId = providerId,
            providerName = providerName,
            totalDiscovered = total,
            eligibleModels = eligible,
            testedCount = tested,
            workingCount = working,
            failedCount = failed,
            rateLimitedCount = rateLimited,
            tempUnavailableCount = tempUnavailable,
            remainingTests = remaining,
            lastTestedMillis = lastTested
        )
    }
}
