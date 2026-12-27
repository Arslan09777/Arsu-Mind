package app.arsumind.android.core.tools

import app.arsumind.android.domain.ModelAccessPolicy
import app.arsumind.android.domain.ModelSelectorFilter
import app.arsumind.android.domain.RouteCandidate

enum class SpecialistRole(val labelEn: String, val labelHl: String) {
    PLANNER("Planner", "Planner"),
    VISION("Vision Reader", "Photo Reader"),
    CODER_DESIGNER("Coder & Designer", "Design & Code"),
    CRITIC_VERIFIER("Quality Checker", "Quality Check")
}

data class SwarmAssignment(
    val planner: RouteCandidate?,
    val vision: RouteCandidate?,
    val coderDesigner: RouteCandidate?,
    val critic: RouteCandidate?
) {
    fun modelFor(role: SpecialistRole): RouteCandidate? = when (role) {
        SpecialistRole.PLANNER -> planner
        SpecialistRole.VISION -> vision
        SpecialistRole.CODER_DESIGNER -> coderDesigner
        SpecialistRole.CRITIC_VERIFIER -> critic
    }

    fun activeCount(): Int = listOfNotNull(planner, vision, coderDesigner, critic).distinctBy { "${it.providerId}:${it.modelId}" }.size
}

/**
 * Multi-model specialist swarm assigner.
 * Strictly respects Working Models Only + Strict Free Mode — never picks untested, failed,
 * hidden, or paid models for any specialist role.
 */
object SpecialistOrchestrator {

    fun assign(
        candidates: List<RouteCandidate>,
        policy: ModelAccessPolicy = ModelAccessPolicy()
    ): SwarmAssignment {
        val working = ModelSelectorFilter.filterWorkingModels(candidates, "all", "", policy)
        if (working.isEmpty()) return SwarmAssignment(null, null, null, null)

        val planner = working.maxByOrNull { c ->
            (if (c.capabilities.supportsReasoning) 30 else 0) +
                (if (c.capabilities.supportsToolCalling) 20 else 0) +
                (if (c.isPinned) 15 else 0) +
                (c.contextLimit / 16_000).coerceAtMost(20)
        }

        val vision = working
            .filter { it.capabilities.supportsVision }
            .maxByOrNull { c ->
                (if (c.isFavorite) 15 else 0) +
                    (if (c.isPinned) 10 else 0) +
                    speedBonus(c.avgFirstTokenMs)
            }

        val coderDesigner = working.maxByOrNull { c ->
            (if (c.capabilities.supportsCoding) 30 else 0) +
                (if (c.capabilities.supportsStructuredOutput) 25 else 0) +
                speedBonus(c.avgFirstTokenMs)
        }

        // Prefer a distinct second working model as critic/verifier when available for independent checks.
        val critic = working
            .filter { it.providerId != planner?.providerId || it.modelId != planner?.modelId }
            .maxByOrNull { c ->
                (if (c.capabilities.supportsReasoning) 20 else 0) + speedBonus(c.avgFirstTokenMs)
            } ?: planner

        return SwarmAssignment(
            planner = planner,
            vision = vision,
            coderDesigner = coderDesigner,
            critic = critic
        )
    }

    private fun speedBonus(avgFirstTokenMs: Double?): Int = when {
        avgFirstTokenMs == null -> 5
        avgFirstTokenMs <= 900.0 -> 15
        avgFirstTokenMs <= 2000.0 -> 10
        else -> 3
    }
}
