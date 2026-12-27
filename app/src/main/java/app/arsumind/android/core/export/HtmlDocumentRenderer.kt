package app.arsumind.android.core.export

import java.text.Normalizer

/**
 * Pure-Kotlin dynamic HTML + CSS document renderer for pixel-perfect WebView → PDF export.
 * Supports:
 * - Full user/AI-controlled colors, themes, typography, margins, A4/Letter, portrait/landscape.
 * - Optional cover page, repeating headers/footers, page numbers, and diagonal watermarks.
 * - Structured Markdown tables, callout boxes, checklists, and inline SVG bar charts.
 * - Strict XSS/safety sanitization when accepting raw HTML fragments (strips <script>, <iframe>,
 *   event handlers, and javascript: URLs).
 */
object HtmlDocumentRenderer {

    private val scriptTag = Regex("(?is)<(script|iframe|object|embed|form|input|button|meta|link|base)[^>]*>.*?</\\1>|<(script|iframe|object|embed|form|input|button|meta|link|base)[^>]*/?>")
    private val eventAttr = Regex("(?i)\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)")
    private val jsUrl = Regex("(?i)(href|src)\\s*=\\s*([\"'])\\s*javascript:[^\"']*\\2")

    fun sanitizeHtml(raw: String): String = raw
        .replace(scriptTag, "")
        .replace(eventAttr, "")
        .replace(jsUrl, "$1=$2#$2")

    fun render(spec: DocumentDesignSpec, bodyContent: String, isRawHtml: Boolean = false): String {
        val primary = DocumentDesignSpec.safeHex(spec.primaryColorHex, DocThemePreset.MODERN.primaryHex)
        val accent = DocumentDesignSpec.safeHex(spec.accentColorHex, DocThemePreset.MODERN.accentHex)
        val bg = DocumentDesignSpec.safeHex(spec.backgroundColorHex, DocThemePreset.MODERN.bgHex)
        val text = DocumentDesignSpec.safeHex(spec.textColorHex, DocThemePreset.MODERN.textHex)
        val card = DocumentDesignSpec.safeHex(spec.cardColorHex, DocThemePreset.MODERN.cardHex)
        val fontSize = spec.fontSizePt.coerceIn(8, 22)
        val margin = spec.marginMm.coerceIn(6, 35)
        val safeTitle = escapeHtml(spec.title.ifBlank { "Document" })
        val safeSub = escapeHtml(spec.subtitle)
        val safeAuthor = escapeHtml(spec.author)
        val safeHeader = escapeHtml(spec.headerText)
        val safeFooter = escapeHtml(spec.footerText)
        val safeWatermark = escapeHtml(spec.watermarkText)

        val renderedBody = if (isRawHtml) {
            sanitizeHtml(bodyContent)
        } else {
            markdownBlocksToHtml(bodyContent)
        }

        val coverHtml = if (spec.showCoverPage) {
            """
            <section class="cover-page">
              <div class="cover-bar"></div>
              <div class="cover-content">
                <div class="cover-badge">ARSU STUDIO</div>
                <h1 class="cover-title">$safeTitle</h1>
                ${if (safeSub.isNotBlank()) "<p class=\"cover-sub\">$safeSub</p>" else ""}
                ${if (safeAuthor.isNotBlank()) "<p class=\"cover-meta\">Prepared by: $safeAuthor</p>" else ""}
              </div>
            </section>
            """.trimIndent()
        } else ""

        val watermarkHtml = if (safeWatermark.isNotBlank()) {
            "<div class=\"watermark\">$safeWatermark</div>"
        } else ""

        val headerHtml = if (safeHeader.isNotBlank()) "<div class=\"doc-header\">$safeHeader</div>" else ""
        val footerHtml = if (safeFooter.isNotBlank() || spec.showPageNumbers) {
            val left = if (safeFooter.isNotBlank()) "<span>$safeFooter</span>" else "<span></span>"
            val right = if (spec.showPageNumbers) "<span class=\"page-num\"></span>" else ""
            "<div class=\"doc-footer\">$left$right</div>"
        } else ""

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$safeTitle</title>
              <style>
                @page {
                  size: ${spec.pageSize.cssSize} ${spec.orientation.css};
                  margin: ${margin}mm;
                }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 0;
                  background: $bg;
                  color: $text;
                  font-family: ${spec.fontFamily.cssStack};
                  font-size: ${fontSize}pt;
                  line-height: 1.55;
                }
                .watermark {
                  position: fixed;
                  top: 42%;
                  left: 10%;
                  right: 10%;
                  text-align: center;
                  font-size: 48pt;
                  font-weight: 800;
                  color: $primary;
                  opacity: 0.08;
                  transform: rotate(-28deg);
                  pointer-events: none;
                  z-index: 0;
                }
                .cover-page {
                  page-break-after: always;
                  min-height: 85vh;
                  display: flex;
                  align-items: center;
                  background: linear-gradient(135deg, $card 0%, $bg 100%);
                  border: 1px solid rgba(128,128,128,0.18);
                  border-radius: 14px;
                  overflow: hidden;
                  margin-bottom: 18px;
                }
                .cover-bar {
                  width: 14px;
                  align-self: stretch;
                  background: linear-gradient(180deg, $primary, $accent);
                }
                .cover-content { padding: 36px; }
                .cover-badge {
                  display: inline-block;
                  background: $primary;
                  color: #FFFFFF;
                  padding: 4px 12px;
                  border-radius: 999px;
                  font-size: 8.5pt;
                  font-weight: 700;
                  letter-spacing: 0.08em;
                  margin-bottom: 18px;
                }
                .cover-title {
                  font-size: 28pt;
                  line-height: 1.15;
                  margin: 0 0 12px 0;
                  color: $primary;
                }
                .cover-sub { font-size: 13pt; opacity: 0.85; margin: 0 0 24px 0; }
                .cover-meta { font-size: 10pt; opacity: 0.7; }
                .doc-header {
                  font-size: 8.5pt;
                  color: $primary;
                  border-bottom: 1.5px solid $primary;
                  padding-bottom: 5px;
                  margin-bottom: 16px;
                  font-weight: 600;
                }
                .hero {
                  background: $card;
                  border-left: 5px solid $primary;
                  border-radius: 10px;
                  padding: 16px 18px;
                  margin-bottom: 18px;
                }
                .hero h1 {
                  margin: 0 0 4px 0;
                  font-size: 20pt;
                  color: $primary;
                }
                .hero p { margin: 2px 0 0 0; opacity: 0.82; font-size: 10pt; }
                h1, h2, h3 { color: $primary; page-break-after: avoid; }
                h2 {
                  font-size: 13.5pt;
                  margin: 18px 0 8px 0;
                  padding-bottom: 4px;
                  border-bottom: 1px solid $accent;
                }
                h3 { font-size: 11.5pt; margin: 12px 0 6px 0; }
                p { margin: 0 0 10px 0; }
                ul { margin: 0 0 12px 0; padding-left: 20px; }
                li { margin-bottom: 4px; }
                table {
                  width: 100%;
                  border-collapse: collapse;
                  margin: 12px 0 16px 0;
                  font-size: ${(fontSize - 1).coerceAtLeast(8)}pt;
                }
                th {
                  background: $primary;
                  color: #FFFFFF;
                  text-align: left;
                  padding: 8px 10px;
                  font-weight: 700;
                  border: 1px solid $primary;
                }
                td {
                  padding: 7px 10px;
                  border: 1px solid rgba(128,128,128,0.28);
                  vertical-align: top;
                  word-break: break-word;
                }
                tr:nth-child(even) td { background: $card; }
                blockquote, .callout {
                  background: $card;
                  border-left: 4px solid $accent;
                  border-radius: 6px;
                  padding: 10px 14px;
                  margin: 10px 0;
                }
                .chart-box {
                  background: $card;
                  border-radius: 10px;
                  padding: 12px 14px;
                  margin: 14px 0;
                  page-break-inside: avoid;
                }
                .doc-footer {
                  margin-top: 24px;
                  padding-top: 8px;
                  border-top: 1px solid rgba(128,128,128,0.25);
                  display: flex;
                  justify-content: space-between;
                  font-size: 8.5pt;
                  opacity: 0.72;
                }
                .page-num::after { content: counter(page); }
              </style>
            </head>
            <body>
              $watermarkHtml
              $coverHtml
              $headerHtml
              <div class="hero">
                <h1>$safeTitle</h1>
                ${if (safeSub.isNotBlank()) "<p>$safeSub</p>" else ""}
                ${if (safeAuthor.isNotBlank()) "<p>$safeAuthor</p>" else ""}
              </div>
              <main>$renderedBody</main>
              $footerHtml
            </body>
            </html>
        """.trimIndent()
    }

    /** Generates a clean inline SVG horizontal bar chart from label/value pairs (zero JS needed). */
    fun buildSvgBarChart(title: String, items: List<Pair<String, Double>>, primaryHex: String): String {
        if (items.isEmpty()) return ""
        val safePrimary = DocumentDesignSpec.safeHex(primaryHex, "#6C4DFF")
        val maxVal = items.maxOf { it.second }.coerceAtLeast(1.0)
        val rowHeight = 28
        val svgHeight = items.size * rowHeight + 12
        val bars = items.mapIndexed { idx, (label, value) ->
            val y = idx * rowHeight + 8
            val barW = ((value / maxVal) * 260.0).toInt().coerceAtLeast(4)
            """
            <text x="0" y="${y + 14}" font-size="11" fill="currentColor">${escapeHtml(label.take(18))}</text>
            <rect x="135" y="${y + 2}" width="$barW" height="16" rx="4" fill="$safePrimary" />
            <text x="${142 + barW}" y="${y + 14}" font-size="11" fill="currentColor">${formatCompact(value)}</text>
            """.trimIndent()
        }.joinToString("\n")
        return """
            <div class="chart-box">
              <div style="font-weight:700;margin-bottom:6px;">${escapeHtml(title)}</div>
              <svg width="100%" viewBox="0 0 470 $svgHeight" xmlns="http://www.w3.org/2000/svg">$bars</svg>
            </div>
        """.trimIndent()
    }

    private fun markdownBlocksToHtml(markdown: String): String {
        val blocks = DocumentLayout.parse(markdown)
        if (blocks.isEmpty()) {
            return markdown.lines()
                .filter { it.isNotBlank() }
                .joinToString("\n") { "<p>${escapeHtml(it.trim())}</p>" }
        }
        return blocks.joinToString("\n") { block ->
            when (block) {
                is DocumentLayout.Paragraph -> {
                    val v = escapeHtml(block.value)
                    when {
                        block.heading -> "<h2>$v</h2>"
                        block.value.startsWith(">") -> "<div class=\"callout\">${escapeHtml(block.value.removePrefix(">").trim())}</div>"
                        else -> "<p>$v</p>"
                    }
                }
                is DocumentLayout.Table -> {
                    val head = block.rows.firstOrNull().orEmpty()
                    val body = block.rows.drop(1)
                    val ths = head.joinToString("") { "<th>${escapeHtml(it)}</th>" }
                    val trs = body.joinToString("\n") { row ->
                        "<tr>" + row.joinToString("") { "<td>${escapeHtml(it)}</td>" } + "</tr>"
                    }
                    "<table><thead><tr>$ths</tr></thead><tbody>$trs</tbody></table>"
                }
            }
        }
    }

    fun escapeHtml(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFC)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun formatCompact(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format("%.2f", v)
}
