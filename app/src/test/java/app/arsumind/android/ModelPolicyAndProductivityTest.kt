package app.arsumind.android

import app.arsumind.android.core.export.DocxGenerator
import app.arsumind.android.core.export.PptxGenerator
import app.arsumind.android.core.export.XlsxCell
import app.arsumind.android.core.export.XlsxGenerator
import app.arsumind.android.core.tools.ArsuToolId
import app.arsumind.android.core.tools.FinanceCalculator
import app.arsumind.android.core.tools.ToolRouter
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostPolicyGate
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.DenyReason
import app.arsumind.android.domain.GateDecision
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.ModelAccessPolicy
import app.arsumind.android.domain.ModelCapabilityCategory
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.domain.SmartAutoRouter
import app.arsumind.android.providers.AnthropicAdapter
import app.arsumind.android.providers.GeminiAdapter
import app.arsumind.android.providers.OpenAiCompatibleAdapter
import app.arsumind.android.providers.ProviderRegistry
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.util.zip.ZipFile

class ModelPolicyAndProductivityTest {

    private val now = 1_750_000_000_000L

    @Test
    fun nvidiaNemotronVl_capabilitiesAndLimitedFreeAccessPolicy() {
        val adapter = OpenAiCompatibleAdapter(OkHttpClient())
        val modelId = "nvidia/nemotron-3.5-super-vl-120b-a12b"
        val caps = adapter.getCapabilities(ProviderType.NVIDIA_NIM, modelId)
        assertTrue("Nemotron VL must support chat", caps.isChatCompatible)
        assertTrue("Nemotron VL must detect vision", caps.supportsVision)
        assertTrue("Nemotron must detect reasoning", caps.supportsReasoning)
        assertTrue("Nemotron must detect tool calling", caps.supportsToolCalling)

        val candidate = RouteCandidate(
            providerId = "nvidia_nim",
            providerType = ProviderType.NVIDIA_NIM,
            providerName = "NVIDIA NIM",
            baseUrl = ProviderType.NVIDIA_NIM.defaultBaseUrl,
            credentialId = "c_nv",
            credentialAlias = "NV Key",
            vaultRef = "v_nv",
            quotaGroup = "nvidia_default",
            modelId = modelId,
            modelDisplayName = modelId,
            capabilities = caps,
            contextLimit = 128_000,
            costEvidence = CostEvidence(
                "ev_nv", "nvidia_nim", modelId, "nvidia_nim",
                ProviderType.NVIDIA_NIM.defaultBaseUrl, "adapter_policy_default",
                now - 1000L, now + Constants.MAX_EVIDENCE_AGE_MS,
                status = CostStatus.LIMITED_FREE, hardStopVerified = false
            ),
            consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true, allowImages = true),
            providerEnabled = true,
            credentialEnabled = true,
            healthStatus = ModelHealthStatus.WORKING,
            userApprovedLimitedFree = false
        )

        // Default Strict Free without approval: clear user-friendly Review Access denial
        val dDefault = CostPolicyGate.evaluate(
            candidate,
            GateRequestContext(strictFreeEnabled = true, isAutoMode = false, includesContextHistory = true, hasAttachments = false, nowMillis = now)
        )
        assertTrue(dDefault is GateDecision.Deny)
        assertEquals(DenyReason.LIMITED_FREE_WITHOUT_HARD_STOP, (dDefault as GateDecision.Deny).reason)
        assertTrue(dDefault.detail.contains("Review access"))

        // After user taps Enable Limited Free Access -> UNLOCKED even with Strict Free ON!
        val approved = candidate.copy(userApprovedLimitedFree = true)
        val dApproved = CostPolicyGate.evaluate(
            approved,
            GateRequestContext(strictFreeEnabled = true, isAutoMode = true, includesContextHistory = true, hasAttachments = true, nowMillis = now)
        )
        assertTrue("User-approved NVIDIA NIM model must be allowed", dApproved is GateDecision.Allow)

        // Disabled via ModelAccessPolicy.includeNvidiaNimModels = false -> blocked
        val dPolicyOff = CostPolicyGate.evaluate(
            approved,
            GateRequestContext(
                strictFreeEnabled = true,
                isAutoMode = true,
                includesContextHistory = true,
                hasAttachments = false,
                policy = ModelAccessPolicy(includeNvidiaNimModels = false),
                nowMillis = now
            )
        )
        assertTrue(dPolicyOff is GateDecision.Deny)
    }

    @Test
    fun specializedNonChatModels_excludedFromChatSelector() {
        val adapter = OpenAiCompatibleAdapter(OkHttpClient())
        val nonChatIds = listOf(
            "nvidia/nv-embedqa-e5-v5",
            "nvidia/llama-3.2-nv-rerankqa-1b-v2",
            "openai/whisper-large-v3",
            "black-forest-labs/flux.1-dev",
            "meta/llama-guard-3-8b"
        )
        for (id in nonChatIds) {
            val caps = adapter.getCapabilities(ProviderType.NVIDIA_NIM, id)
            assertFalse("$id must NOT be chat-compatible", caps.isChatCompatible)
            assertTrue(caps.isEmbeddingOnly)
            assertTrue(caps.categories.none { it.isChatCompatible })
        }
    }

    @Test
    fun providerRegistry_routesAllOfficialProvidersCorrectly() {
        val registry = ProviderRegistry(OkHttpClient())
        assertTrue(registry.adapterFor(ProviderType.GEMINI) is GeminiAdapter)
        assertTrue(registry.adapterFor(ProviderType.ANTHROPIC) is AnthropicAdapter)
        assertTrue(registry.adapterFor(ProviderType.NVIDIA_NIM) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.CEREBRAS) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.MISTRAL) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.HUGGINGFACE) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.GITHUB_MODELS) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.TOGETHER) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.OPENAI) is OpenAiCompatibleAdapter)
        assertTrue(registry.adapterFor(ProviderType.OLLAMA) is OpenAiCompatibleAdapter)
        assertEquals(14, ProviderType.realProviders.size)
    }

    @Test
    fun xlsxGenerator_billTableTotal23000_formulasGstAndSanitization() {
        val rows = listOf(
            listOf("Product", "Quantity", "Price"),
            listOf("Shirt", "10", "500"),
            listOf("Jeans", "15", "800"),
            listOf("T-Shirt", "20", "300")
        )
        val wb = XlsxGenerator.buildFromTableRows("Inventory", rows, addTotalRow = true, addGstPercent = 18.0)
        val out = File.createTempFile("arsu_test_bill_", ".xlsx")
        try {
            XlsxGenerator.writeWorkbook(wb, out)
            assertTrue(out.exists() && out.length() > 500L)

            ZipFile(out).use { zip ->
                assertTrue(zip.getEntry("[Content_Types].xml") != null)
                assertTrue(zip.getEntry("xl/workbook.xml") != null)
                assertTrue(zip.getEntry("xl/styles.xml") != null)
                val sheetXml = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
                assertTrue("Must contain live SUM formula", sheetXml.contains("SUM(D2:D4)"))
                assertTrue("Grand total must be 23000", sheetXml.contains("<v>23000</v>"))
                assertTrue("Must contain GST formula", sheetXml.contains("SUM(E2:E4)"))
                assertTrue("18% GST of 23000 must be 4140", sheetXml.contains("<v>4140</v>"))
            }

            // Round-trip reader check
            val readBack = XlsxGenerator.readFirstSheetRows(out)
            assertEquals(5, readBack.size)
            assertEquals("Shirt", readBack[1][0])

            // Formula-injection sanitization & leading-zero preservation
            assertEquals("'=CMD()", XlsxGenerator.sanitizeTextCell("=CMD()"))
            assertEquals("'+123", XlsxGenerator.sanitizeTextCell("+123"))
            assertTrue(XlsxGenerator.parseSmartCell("09876543210") is XlsxCell.Text)
        } finally {
            out.delete()
        }
    }

    @Test
    fun docxAndPptxGenerators_produceValidOpenXmlZips() {
        val docx = File.createTempFile("arsu_test_", ".docx")
        val pptx = File.createTempFile("arsu_test_", ".pptx")
        try {
            DocxGenerator.writeDocument(
                "Business Proposal",
                "# Summary\nProfessional report\n\n| Item | Price |\n| --- | --- |\n| Shirt | ₹500 |",
                docx
            )
            ZipFile(docx).use { z ->
                assertTrue(z.getEntry("word/document.xml") != null)
                assertTrue(z.getEntry("word/styles.xml") != null)
                val xml = z.getInputStream(z.getEntry("word/document.xml")).bufferedReader().readText()
                assertTrue(xml.contains("Business Proposal"))
                assertTrue(xml.contains("<w:tbl>"))
            }

            val slides = PptxGenerator.buildSlidesFromMarkdown("Pitch Deck", "# Slide 1\n- Point A\n# Slide 2\n- Point B")
            assertEquals(2, slides.size)
            PptxGenerator.writePresentation(slides, pptx)
            ZipFile(pptx).use { z ->
                assertTrue(z.getEntry("ppt/presentation.xml") != null)
                assertTrue(z.getEntry("ppt/slides/slide1.xml") != null)
                assertTrue(z.getEntry("ppt/slides/slide2.xml") != null)
            }
        } finally {
            docx.delete()
            pptx.delete()
        }
    }

    @Test
    fun financeCalculator_exactDecimalGstProfitAndStats() {
        assertEquals(BigDecimal("23000.00"), FinanceCalculator.lineTotal(BigDecimal(10), BigDecimal(500)) + FinanceCalculator.lineTotal(BigDecimal(15), BigDecimal(800)) + FinanceCalculator.lineTotal(BigDecimal(20), BigDecimal(300)))
        val gst = FinanceCalculator.calculateGst(BigDecimal("23000"), BigDecimal("18"))
        assertEquals(BigDecimal("4140.00"), gst.gstAmount)
        assertEquals(BigDecimal("2070.00"), gst.cgst)
        assertEquals(BigDecimal("2070.00"), gst.sgst)
        assertEquals(BigDecimal("27140.00"), gst.grandTotal)

        val (profit, margin) = FinanceCalculator.profitAndMargin(BigDecimal("500"), BigDecimal("800"))
        assertEquals(BigDecimal("300.00"), profit)
        assertEquals(BigDecimal("37.50"), margin)

        val stats = FinanceCalculator.analyzeColumn(listOf("100", "₹200", "200", "", "300"))
        assertEquals(4, stats.count)
        assertEquals(1, stats.duplicateCount)
        assertEquals(1, stats.missingCount)
        assertEquals(BigDecimal("800.00"), stats.sum)
    }

    @Test
    fun toolRouter_understandsEnglishAndHinglishInstructions() {
        assertEquals(ArsuToolId.IMAGE_TO_EXCEL, ToolRouter.detectSuggestedTool("Is photo ko Excel bana do.", hasImages = true))
        assertEquals(ArsuToolId.CALCULATOR, ToolRouter.detectSuggestedTool("Is bill ka total calculate karo.", hasImages = false))
        assertEquals(ArsuToolId.EXCEL_GENERATOR, ToolRouter.detectSuggestedTool("Create an inventory spreadsheet.", hasImages = false))
        assertEquals(ArsuToolId.DOCX_GENERATOR, ToolRouter.detectSuggestedTool("Is document ko Word file bana do.", hasImages = false))
        assertEquals(ArsuToolId.PDF_GENERATOR, ToolRouter.detectSuggestedTool("In sab photos ki ek PDF bana do.", hasImages = true))
        assertEquals(ArsuToolId.INVOICE_GENERATOR, ToolRouter.detectSuggestedTool("Create a professional invoice.", hasImages = false))
    }

    @Test
    fun smartAutoRouter_respectsHiddenAndSelectedModelsOnly() {
        fun mk(id: String, hidden: Boolean, inMy: Boolean) = RouteCandidate(
            providerId = "openrouter",
            providerType = ProviderType.OPENROUTER,
            providerName = "OpenRouter",
            baseUrl = ProviderType.OPENROUTER.defaultBaseUrl,
            credentialId = "c1",
            credentialAlias = "OR",
            vaultRef = "v1",
            quotaGroup = "or_default",
            modelId = id,
            modelDisplayName = id,
            capabilities = ModelCapabilityCategory.CHAT.let {
                app.arsumind.android.domain.ModelCapabilities(categories = setOf(it))
            },
            contextLimit = 32_000,
            costEvidence = CostEvidence("ev_$id", "openrouter", id, "openrouter", "r", "s", now - 1000, now + Constants.MAX_EVIDENCE_AGE_MS, CostStatus.VERIFIED_FREE, true),
            consent = ConsentScope(true, true, true),
            providerEnabled = true,
            credentialEnabled = true,
            isHidden = hidden,
            inMyModels = inMy,
            healthStatus = ModelHealthStatus.WORKING
        )

        val hiddenModel = mk("hidden/m:free", hidden = true, inMy = true)
        val outsideMy = mk("other/m:free", hidden = false, inMy = false)
        val selected = mk("selected/m:free", hidden = false, inMy = true)

        val ranked = SmartAutoRouter.rank(
            candidates = listOf(hiddenModel, outsideMy, selected),
            prompt = "hi",
            hasImages = false,
            estimatedPromptTokens = 50,
            gateContext = GateRequestContext(
                strictFreeEnabled = true,
                isAutoMode = true,
                includesContextHistory = false,
                hasAttachments = false,
                policy = ModelAccessPolicy(selectedModelsOnlyRouting = true, showWorkingModelsOnly = true),
                nowMillis = now
            )
        )
        assertEquals(1, ranked.size)
        assertEquals("selected/m:free", ranked.first().candidate.modelId)
    }
}
