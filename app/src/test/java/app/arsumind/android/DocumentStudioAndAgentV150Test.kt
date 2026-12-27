package app.arsumind.android

import app.arsumind.android.core.export.DocFontFamily
import app.arsumind.android.core.export.DocOrientation
import app.arsumind.android.core.export.DocPageSize
import app.arsumind.android.core.export.DocThemePreset
import app.arsumind.android.core.export.DocumentDesignSpec
import app.arsumind.android.core.export.HtmlDocumentRenderer
import app.arsumind.android.core.tools.KnowledgeEntry
import app.arsumind.android.core.tools.LocalKnowledgeIndex
import app.arsumind.android.core.tools.SpecialistOrchestrator
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RouteCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentStudioAndAgentV150Test {

    @Test
    fun designSpec_presetsAndHexValidation() {
        val base = DocumentDesignSpec(title = "Quarterly Report").withPreset(DocThemePreset.EMERALD)
        assertEquals(DocThemePreset.EMERALD.primaryHex, base.primaryColorHex)
        assertEquals("#047857", DocumentDesignSpec.safeHex("047857", "#000000"))
        assertEquals("#000000", DocumentDesignSpec.safeHex("not-a-color", "#000000"))
    }

    @Test
    fun htmlRenderer_appliesCustomDesignAndSanitizesScripts() {
        val spec = DocumentDesignSpec(
            title = "Sales Deck",
            subtitle = "FY 2026",
            primaryColorHex = "#C2410C",
            accentColorHex = "#F59E0B",
            fontFamily = DocFontFamily.SERIF,
            fontSizePt = 12,
            pageSize = DocPageSize.LETTER,
            orientation = DocOrientation.LANDSCAPE,
            showCoverPage = true,
            headerText = "CONFIDENTIAL",
            footerText = "ARSU Mind",
            watermarkText = "DRAFT"
        )
        val html = HtmlDocumentRenderer.render(
            spec,
            "# Summary\n\n| Item | Total |\n| --- | --- |\n| Shirt | 5000 |\n\n<script>alert(1)</script><a href=\"javascript:evil()\">x</a>",
            isRawHtml = true
        )
        assertTrue(html.contains("#C2410C"))
        assertTrue(html.contains("Letter landscape"))
        assertTrue(html.contains("cover-page"))
        assertTrue(html.contains("CONFIDENTIAL"))
        assertTrue(html.contains("DRAFT"))
        assertFalse("Script tags MUST be stripped", html.contains("<script"))
        assertFalse("javascript: URLs MUST be sanitized", html.contains("javascript:"))
    }

    @Test
    fun htmlRenderer_buildsSvgBarChart() {
        val svg = HtmlDocumentRenderer.buildSvgBarChart(
            "Monthly Sales",
            listOf("Jan" to 100.0, "Feb" to 250.0),
            "#6C4DFF"
        )
        assertTrue(svg.contains("<svg"))
        assertTrue(svg.contains("Monthly Sales"))
        assertTrue(svg.contains("#6C4DFF"))
        assertTrue(svg.contains("250"))
    }

    @Test
    fun specialistOrchestrator_assignsOnlyWorkingModelsAndDistinctCritic() {
        val now = 1_750_000_000_000L
        fun cand(id: String, vision: Boolean, coding: Boolean, reasoning: Boolean, health: ModelHealthStatus) = RouteCandidate(
            providerId = "openrouter",
            providerType = ProviderType.OPENROUTER,
            providerName = "OpenRouter",
            baseUrl = ProviderType.OPENROUTER.defaultBaseUrl,
            credentialId = "cred1",
            credentialAlias = "Key",
            vaultRef = "v1",
            quotaGroup = "or_default",
            modelId = id,
            modelDisplayName = id,
            capabilities = ModelCapabilities(
                supportsText = true,
                supportsVision = vision,
                supportsCoding = coding,
                supportsReasoning = reasoning,
                supportsStructuredOutput = coding
            ),
            contextLimit = 64_000,
            costEvidence = CostEvidence("e_$id", "openrouter", id, "openrouter", "r", "s", now - 1000, now + Constants.MAX_EVIDENCE_AGE_MS, CostStatus.VERIFIED_FREE, true),
            consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true, allowImages = true),
            providerEnabled = true,
            credentialEnabled = true,
            healthStatus = health
        )

        val swarm = SpecialistOrchestrator.assign(
            listOf(
                cand("untested/pro", vision = true, coding = true, reasoning = true, health = ModelHealthStatus.NOT_TESTED),
                cand("work/planner", vision = false, coding = false, reasoning = true, health = ModelHealthStatus.WORKING),
                cand("work/vision", vision = true, coding = false, reasoning = false, health = ModelHealthStatus.WORKING),
                cand("work/coder", vision = false, coding = true, reasoning = false, health = ModelHealthStatus.WORKING)
            )
        )
        assertNotNull(swarm.planner)
        assertEquals("work/planner", swarm.planner!!.modelId)
        assertEquals("work/vision", swarm.vision!!.modelId)
        assertEquals("work/coder", swarm.coderDesigner!!.modelId)
        assertTrue(swarm.critic!!.modelId != swarm.planner!!.modelId)
        assertEquals(3, swarm.activeCount())
    }

    @Test
    fun localKnowledgeIndex_ranksTitleMatchesHigherOffline() {
        val entries = listOf(
            KnowledgeEntry("1", "April Sales Report", "file", "Shirts and jeans revenue totals"),
            KnowledgeEntry("2", "Grocery List", "note", "Milk, bread, and sales coupon")
        )
        val hits = LocalKnowledgeIndex.search("sales report", entries)
        assertEquals("1", hits.first().entry.id)
        val snippet = LocalKnowledgeIndex.formatContextSnippet(hits)
        assertTrue(snippet.contains("April Sales Report"))
    }
}
