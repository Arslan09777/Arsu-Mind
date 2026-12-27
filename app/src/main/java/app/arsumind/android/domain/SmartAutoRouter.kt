package app.arsumind.android.domain

data class RankedRoute(
    val candidate: RouteCandidate,
    val score: Int,
    val reason: String
)

/**
 * Local rule-based Smart Auto router scoring eligible free models out of 100:
 *   Task fit (40) + Recent success (25) + Speed (15) + Context headroom (10) + Preference (10).
 * Unknown metrics receive a neutral baseline. Ties favor the current model.
 */
object SmartAutoRouter {
    fun rank(
        candidates: List<RouteCandidate>,
        prompt: String,
        hasImages: Boolean,
        estimatedPromptTokens: Int,
        currentRouteKey: String? = null,
        excludedRouteKeys: Set<String> = emptySet(),
        gateContext: GateRequestContext
    ): List<RankedRoute> {
        val isCoding = looksLikeCoding(prompt)
        val isLong = estimatedPromptTokens > 6_000

        val eligible = candidates.filter { c ->
            val routeKey = routeKey(c)
            if (routeKey in excludedRouteKeys) return@filter false
            // Auto mode ALWAYS runs under Strict Free rules even if global switch was temporarily turned off.
            val autoCtx = gateContext.copy(strictFreeEnabled = true, isAutoMode = true)
            CostPolicyGate.evaluate(c, autoCtx) is GateDecision.Allow
        }

        val scored = eligible.map { c ->
            val taskFit = scoreTaskFit(c, hasImages, isCoding, isLong)
            val reliability = scoreReliability(c.recentSuccessRate)
            val speed = scoreSpeed(c.avgFirstTokenMs)
            val headroom = scoreContextHeadroom(c.contextLimit, estimatedPromptTokens)
            val preference = if (c.isFavorite) 10 else 5
            val total = (taskFit + reliability + speed + headroom + preference).coerceIn(0, 100)

            val reason = buildString {
                when {
                    hasImages -> append("Vision")
                    isCoding -> append("Coding fit")
                    isLong -> append("Long context")
                    else -> append("Free chat")
                }
                if (c.avgFirstTokenMs != null && c.avgFirstTokenMs < 1500.0) {
                    append(" · fast")
                }
                if (c.isFavorite) append(" · favorite")
            }

            RankedRoute(candidate = c, score = total, reason = reason)
        }

        return scored.sortedWith(
            compareByDescending<RankedRoute> { it.score }
                .thenByDescending { routeKey(it.candidate) == currentRouteKey }
                .thenBy { it.candidate.providerName }
                .thenBy { it.candidate.modelDisplayName }
        )
    }

    fun routeKey(c: RouteCandidate): String = "${c.providerId}:${c.credentialId}:${c.modelId}"

    private fun scoreTaskFit(
        c: RouteCandidate,
        hasImages: Boolean,
        isCoding: Boolean,
        isLong: Boolean
    ): Int {
        var score = 26
        val nameLower = "${c.modelId} ${c.modelDisplayName}".lowercase()
        if (hasImages) {
            score = if (c.capabilities.supportsVision) 40 else 0
        } else if (isCoding) {
            if (nameLower.contains("coder") || nameLower.contains("code") ||
                nameLower.contains("qwen") || nameLower.contains("deepseek") ||
                nameLower.contains("gemini")
            ) {
                score = 38
            } else {
                score = 28
            }
        } else if (isLong) {
            score = when {
                c.contextLimit >= 128_000 -> 40
                c.contextLimit >= 32_000 -> 34
                else -> 20
            }
        }
        return score
    }

    private fun scoreReliability(successRate: Double?): Int {
        if (successRate == null) return 15 // neutral baseline
        return (successRate.coerceIn(0.0, 1.0) * 25.0).toInt()
    }

    private fun scoreSpeed(avgFirstTokenMs: Double?): Int {
        if (avgFirstTokenMs == null) return 8 // neutral baseline
        return when {
            avgFirstTokenMs <= 800 -> 15
            avgFirstTokenMs <= 1500 -> 12
            avgFirstTokenMs <= 3000 -> 9
            avgFirstTokenMs <= 6000 -> 5
            else -> 2
        }
    }

    private fun scoreContextHeadroom(limit: Int, needed: Int): Int {
        if (limit <= 0) return 5
        val ratio = limit.toDouble() / needed.coerceAtLeast(1)
        return when {
            ratio >= 8.0 -> 10
            ratio >= 4.0 -> 8
            ratio >= 2.0 -> 6
            ratio >= 1.2 -> 3
            else -> 0
        }
    }

    private fun looksLikeCoding(prompt: String): Boolean {
        val lower = prompt.lowercase()
        val keywords = listOf("code", "kotlin", "python", "javascript", "typescript", "bug", "error", "stacktrace", "sql", "function", "class ", "```", "regex", "gradle", "api", "json")
        return keywords.any { lower.contains(it) }
    }
}
