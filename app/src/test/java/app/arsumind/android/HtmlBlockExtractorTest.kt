package app.arsumind.android

import app.arsumind.android.core.export.HtmlBlockExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlBlockExtractorTest {

    @Test
    fun detectsFencedHtmlBlock_andExtractsTitleAndOuterNote() {
        val msg = """
            Here is your invoice design:

            ```html
            <!DOCTYPE html>
            <html>
              <head><title>Opus Apparel Invoice</title></head>
              <body><h1>Invoice #101</h1><p>Total: ₹55,000</p></body>
            </html>
            ```

            Open or share the generated PDF.
        """.trimIndent()

        val detected = HtmlBlockExtractor.detect(msg)
        assertNotNull(detected)
        assertEquals("Opus Apparel Invoice", detected!!.title)
        assertTrue(detected.html.startsWith("<!DOCTYPE html>"))
        assertTrue(detected.html.endsWith("</html>"))

        val outside = HtmlBlockExtractor.textOutsideHtml(msg)
        assertTrue(outside.contains("Here is your invoice design"))
        assertTrue(!outside.contains("<!DOCTYPE html>"))
    }

    @Test
    fun detectsRawHtmlDocument_andFallsBackToH1Title() {
        val raw = "<html><body><h1>Solar System Report</h1><p>Eight planets orbit the Sun.</p></body></html>"
        val detected = HtmlBlockExtractor.detect(raw)
        assertNotNull(detected)
        assertEquals("Solar System Report", detected!!.title)
    }

    @Test
    fun detectsHtmFenceAndTruncatedHtml_autoClosingTags() {
        val truncatedFromScreenshot = """
            Main seedha PDF file bana kar nahi de sakta, lekin HTML copy kar lein.

            ```htm
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="UTF-8">
            <title>Healthy Morning Routines</title>
            <style>
            body { color: black; background: white; }
            h1 { color: red; }
            </style>
            </head>
            <body>
            <h1>Healthy Morning Routines</h1>
            <h2>Introduction</h2>
        """.trimIndent()

        val detected = HtmlBlockExtractor.detect(truncatedFromScreenshot)
        assertNotNull("Must detect ```htm even when truncated without </html> or closing fence", detected)
        assertEquals("Healthy Morning Routines", detected!!.title)
        assertTrue(detected.wasTruncated)
        assertTrue(detected.html.lowercase().contains("</body>"))
        assertTrue(detected.html.lowercase().contains("</html>"))

        val outside = HtmlBlockExtractor.textOutsideHtml(truncatedFromScreenshot)
        assertTrue(outside.contains("Main seedha PDF"))
        assertTrue(!outside.contains("<!DOCTYPE html>"))
    }

    @Test
    fun ignoresNormalMarkdownAndCodeSnippets() {
        assertNull(HtmlBlockExtractor.detect("Hello! How can I help you today?"))
        assertNull(HtmlBlockExtractor.detect("Use `<div>hello</div>` inside your layout."))
        assertNull(HtmlBlockExtractor.detect("```kotlin\nfun main() = println(\"hi\")\n```"))
    }
}
