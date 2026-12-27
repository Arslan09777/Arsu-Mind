package app.arsumind.android.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
}

fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    if (raw.isEmpty()) return emptyList()
    val lines = raw.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0
    val paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraph.joinToString("\n")))
            paragraph.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        // Table detection: line with '|' followed by separator line with '---'
        if (line.contains('|') && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$"))) {
            flushParagraph()
            val headers = splitTableRow(line)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MarkdownBlock.Table(headers, rows))
            continue
        }

        if (trimmed.startsWith("### ")) {
            flushParagraph()
            blocks.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("## ")) {
            flushParagraph()
            blocks.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("# ")) {
            flushParagraph()
            blocks.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            flushParagraph()
            blocks.add(MarkdownBlock.BulletItem(trimmed.drop(2)))
            i++
            continue
        }
        if (line.isBlank()) {
            flushParagraph()
            i++
            continue
        }
        paragraph.add(line)
        i++
    }
    flushParagraph()
    return blocks
}

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

@Suppress("DEPRECATION")
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onLinkClick: (String) -> Unit = {},
    onCopied: () -> Unit = {}
) {
    val colors = ArsuTheme.colors
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val annotated = remember(block.text, colors) { parseInlineMarkdown(block.text, colors) }
                    Text(
                        text = annotated,
                        style = when (block.level) {
                            1 -> ArsuType.screenTitle
                            2 -> ArsuType.messageBody.copy(fontWeight = FontWeight.SemiBold)
                            else -> ArsuType.messageBody.copy(fontWeight = FontWeight.Medium)
                        },
                        color = colors.primaryText
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, colors) { parseInlineMarkdown(block.text, colors) }
                    ClickableText(
                        text = annotated,
                        style = ArsuType.messageBody.copy(color = colors.primaryText),
                        onClick = { offset ->
                            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                                .firstOrNull()?.let { onLinkClick(it.item) }
                        }
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    val annotated = remember(block.text, colors) { parseInlineMarkdown(block.text, colors) }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("•  ", style = ArsuType.messageBody, color = colors.cyanFocus)
                        ClickableText(
                            text = annotated,
                            style = ArsuType.messageBody.copy(color = colors.primaryText),
                            modifier = Modifier.weight(1f),
                            onClick = { offset ->
                                annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                                    .firstOrNull()?.let { onLinkClick(it.item) }
                            }
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.codeBackground)
                            .border(1.dp, colors.divider, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface.copy(alpha = 0.55f))
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = block.language.ifBlank { "code" },
                                style = ArsuType.metadata,
                                color = colors.secondaryText
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(block.code))
                                    onCopied()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = ArsuTheme.strings.copy,
                                    tint = colors.secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = block.code,
                            style = ArsuType.code,
                            color = colors.primaryText,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }

                is MarkdownBlock.Table -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Row(
                            modifier = Modifier
                                .background(colors.raisedSheet)
                                .padding(vertical = 8.dp, horizontal = 8.dp)
                        ) {
                            block.headers.forEach { h ->
                                Text(
                                    text = h,
                                    style = ArsuType.metadata.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.primaryText,
                                    modifier = Modifier.width(120.dp).padding(horizontal = 4.dp)
                                )
                            }
                        }
                        block.rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier
                                    .background(if (idx % 2 == 0) colors.surface else colors.codeBackground)
                                    .padding(vertical = 6.dp, horizontal = 8.dp)
                            ) {
                                block.headers.indices.forEach { c ->
                                    Text(
                                        text = row.getOrNull(c).orEmpty(),
                                        style = ArsuType.metadata,
                                        color = colors.secondaryText,
                                        modifier = Modifier.width(120.dp).padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

private val INLINE_TOKEN_REGEX = Regex(
    """(\*\*[^*]+\*\*)|(`[^`]+`)|(\[[^\]]+]\(https?://[^)\s]+\))|(\*[^*\s][^*]*\*)|(https?://[^\s)]+)"""
)

fun parseInlineMarkdown(text: String, colors: ArsuColors): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("`") && token.endsWith("`") -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = colors.codeBackground,
                        color = colors.cyanFocus
                    )
                ) {
                    append(" ${token.substring(1, token.length - 1)} ")
                }
            }
            token.startsWith("[") && token.contains("](") -> {
                val close = token.indexOf("](")
                val label = token.substring(1, close)
                val url = token.substring(close + 2, token.length - 1)
                pushStringAnnotation(tag = "URL", annotation = url)
                withStyle(SpanStyle(color = colors.cyanFocus, textDecoration = TextDecoration.Underline)) {
                    append(label)
                }
                pop()
            }
            token.startsWith("*") && token.endsWith("*") -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(token.substring(1, token.length - 1))
                }
            }
            token.startsWith("http://") || token.startsWith("https://") -> {
                pushStringAnnotation(tag = "URL", annotation = token)
                withStyle(SpanStyle(color = colors.cyanFocus, textDecoration = TextDecoration.Underline)) {
                    append(token)
                }
                pop()
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
