package app.arsumind.android

import app.arsumind.android.core.tools.ChatAgent
import app.arsumind.android.domain.AdaptiveQueuePolicy
import app.arsumind.android.domain.ModelHealthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveTestingAndAgentTest {

    @Test
    fun adaptiveBackoff_respectsExponentialStepsJitterAndRetryAfter() {
        assertEquals(5_000L, AdaptiveQueuePolicy.computeBackoffMs(1, null, 0.0))
        assertEquals(15_000L, AdaptiveQueuePolicy.computeBackoffMs(2, null, 0.0))
        assertEquals(30_000L, AdaptiveQueuePolicy.computeBackoffMs(3, null, 0.0))
        assertEquals(60_000L, AdaptiveQueuePolicy.computeBackoffMs(4, null, 0.0))
        assertEquals(60_000L, AdaptiveQueuePolicy.computeBackoffMs(9, null, 0.0))

        // Provider Retry-After always takes priority
        assertEquals(42_000L, AdaptiveQueuePolicy.computeBackoffMs(1, retryAfterSeconds = 42L, jitterFraction = 0.0))

        // Jitter bounded within [base, base * 1.25]
        val withJitter = AdaptiveQueuePolicy.computeBackoffMs(1, null, jitterFraction = 0.2)
        assertEquals(6_000L, withJitter)
    }

    @Test
    fun adaptivePace_doublesOn429AndRecoversOnSuccess() {
        val base = AdaptiveQueuePolicy.BASE_PACE_MS
        val after429 = AdaptiveQueuePolicy.nextAdaptivePaceMs(base, hadRateLimit = true)
        assertEquals(base * 2, after429)
        val afterSecond429 = AdaptiveQueuePolicy.nextAdaptivePaceMs(after429, hadRateLimit = true)
        assertEquals(base * 4, afterSecond429)
        val afterOk = AdaptiveQueuePolicy.nextAdaptivePaceMs(afterSecond429, hadRateLimit = false)
        assertEquals(afterSecond429 - 100L, afterOk)
    }

    @Test
    fun preserveWorkingStatus_onlyForTransientErrors() {
        assertTrue(AdaptiveQueuePolicy.shouldPreserveWorkingStatus(ModelHealthStatus.WORKING, ModelHealthStatus.RATE_LIMITED))
        assertTrue(AdaptiveQueuePolicy.shouldPreserveWorkingStatus(ModelHealthStatus.WORKING, ModelHealthStatus.TEMP_UNAVAILABLE))
        assertFalse(AdaptiveQueuePolicy.shouldPreserveWorkingStatus(ModelHealthStatus.WORKING, ModelHealthStatus.FAILED))
        assertFalse(AdaptiveQueuePolicy.shouldPreserveWorkingStatus(ModelHealthStatus.WORKING, ModelHealthStatus.INVALID_CREDENTIALS))
        assertFalse(AdaptiveQueuePolicy.shouldPreserveWorkingStatus(ModelHealthStatus.NOT_TESTED, ModelHealthStatus.RATE_LIMITED))
    }

    @Test
    fun naturalLanguageLocalCalculations_exactDecimalGstAndDiscount() {
        val gstEn = ChatAgent.localCalculation("Calculate 18% GST on 50000")
        assertNotNull(gstEn)
        assertTrue("Expected 9000.00 GST in $gstEn", gstEn!!.contains("9000.00"))
        assertTrue("Expected 59000.00 total in $gstEn", gstEn.contains("59000.00"))

        val gstHl = ChatAgent.localCalculation("50,000 par 18% GST")
        assertNotNull(gstHl)
        assertTrue(gstHl!!.contains("59000.00"))

        val discount = ChatAgent.localCalculation("10% discount on 2500")
        assertNotNull(discount)
        assertTrue(discount!!.contains("2250.00"))
    }

    @Test
    fun nahiOnlyPdf_correctsFormatInsteadOfCancellingTask() {
        val plan = ChatAgent.resolve(
            input = "Nahi only PDF",
            users = listOf("Ek PDF banao with sample bills."),
            last = "Do you also need Excel?",
            image = false
        )
        assertNotNull(plan)
        assertEquals(listOf(ChatAgent.Format.PDF), plan!!.formats)
        assertEquals("invoice", plan.kind)
    }

    @Test
    fun dynamicSubjectPrompts_neverUseHardcodedTemplate() {
        val solar = ChatAgent.plan("Make a PDF explaining the solar system.", emptyList(), image = false)
        assertNotNull(solar)
        assertEquals(listOf(ChatAgent.Format.PDF), solar!!.formats)
        assertFalse("Solar system PDF must NOT be marked generic template", solar.generic)

        val clothing = ChatAgent.plan("Make a professional invoice for a clothing shop.", emptyList(), image = false)
        assertNotNull(clothing)
        assertEquals("invoice", clothing!!.kind)
        assertFalse("Clothing shop invoice must NOT be marked generic template", clothing.generic)

        val employees = ChatAgent.plan("Create an Excel sheet for 50 employees.", emptyList(), image = false)
        assertNotNull(employees)
        assertEquals(listOf(ChatAgent.Format.XLSX), employees!!.formats)
        assertFalse("50 employees sheet must NOT be marked generic template", employees.generic)

        val garment = ChatAgent.plan("Make an inventory sheet for a garment business.", emptyList(), image = false)
        assertNotNull(garment)
        assertEquals(listOf(ChatAgent.Format.XLSX), garment!!.formats)
        assertFalse(garment.generic)

        val dual = ChatAgent.plan("Create a PDF and Excel file together.", emptyList(), image = false)
        assertNotNull(dual)
        assertTrue(dual!!.formats.containsAll(listOf(ChatAgent.Format.PDF, ChatAgent.Format.XLSX)))
    }
}
