package app.arsumind.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.arsumind.android.core.export.AutoHtmlPdfRenderer
import app.arsumind.android.core.export.HtmlBlockExtractor
import app.arsumind.android.core.export.PdfVisualVerifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real on-device / emulator instrumentation test verifying that truncated ```htm replies
 * render cleanly through Android's real Chromium WebView into a valid, non-blank PDF file.
 */
@RunWith(AndroidJUnit4::class)
class AutoPdfInstrumentedTest {

    @Test
    fun truncatedHtmReply_rendersToRealNonBlankPdf() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reply = """
            Main seedha PDF file bana kar nahi de sakta, lekin HTML copy kar lein.

            ```htm
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="UTF-8">
            <title>Healthy Morning Routines</title>
            <style>
            body { font-family: Arial, sans-serif; color: black; background: white; margin: 24px; line-height: 1.5; }
            h1 { color: red; text-align: center; font-size: 26px; }
            h2 { color: red; font-size: 18px; }
            </style>
            </head>
            <body>
            <h1>Healthy Morning Routines</h1>
            <h2>Introduction</h2>
            <p>Wake up early, hydrate, stretch, and plan your day.</p>
        """.trimIndent()

        val detected = HtmlBlockExtractor.detect(reply)
        assertNotNull("HtmlBlockExtractor must detect truncated ```htm block", detected)
        assertEquals("Healthy Morning Routines", detected!!.title)

        val result = AutoHtmlPdfRenderer.convertAndSave(
            context = context,
            db = null,
            title = detected.title,
            html = detected.html
        )
        assertTrue("AutoHtmlPdfRenderer failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        val out = result.getOrThrow()
        val file = File(out.entity.filePath)
        try {
            assertTrue("Generated PDF file must exist", file.exists())
            assertTrue("Generated PDF must be non-empty", file.length() > 1_000L)

            val verified = PdfVisualVerifier.verify(file)
            assertTrue("PDF verification failed: ${verified.issue}", verified.isValid)
            assertTrue("PDF must have at least 1 page", verified.pageCount >= 1)
            assertTrue("PDF first page must have visible content", verified.hasVisibleContent)
        } finally {
            file.delete()
        }
    }
}
