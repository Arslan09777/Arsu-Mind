package app.arsumind.android

import app.arsumind.android.core.storage.CacheManager
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ModelTestLogEntry
import app.arsumind.android.domain.ModelTestProgress
import app.arsumind.android.domain.TestingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTestingSystemTest {

    @Test
    fun testingModes_haveSafeOutputTokenLimits() {
        assertEquals(TestingMode.QUICK, TestingMode.entries.first())
        assertTrue(TestingMode.QUICK.maxOutputTokens in 64..160)
        assertTrue(TestingMode.STANDARD.maxOutputTokens in 128..256)
        assertTrue(TestingMode.FULL_CAPABILITY.maxOutputTokens in 192..320)
    }

    @Test
    fun modelTestLogEntry_andProgressDefaults_areConsistent() {
        val progress = ModelTestProgress()
        assertEquals(false, progress.isRunning)
        assertEquals(false, progress.isPaused)
        assertEquals(TestingMode.QUICK, progress.mode)
        assertEquals(0, progress.testedCount)

        val log = ModelTestLogEntry(
            providerId = "openrouter",
            providerName = "OpenRouter",
            modelId = "openrouter/free",
            status = ModelHealthStatus.WORKING,
            latencyMs = 420L,
            mode = TestingMode.QUICK,
            note = ""
        )
        assertEquals(ModelHealthStatus.WORKING, log.status)
        assertEquals(420L, log.latencyMs)
    }

    @Test
    fun cacheManager_formatsSizesAccurately() {
        assertEquals("512 B", CacheManager.formatBytes(512))
        assertEquals("2.0 KB", CacheManager.formatBytes(2048))
        assertEquals("1.5 MB", CacheManager.formatBytes(1_572_864))
    }
}
