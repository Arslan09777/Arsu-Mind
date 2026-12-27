package app.arsumind.android.domain

import kotlin.math.ceil

data class BudgetedContext(
    val messagesToSend: List<ChatTurnMessage>,
    val omittedMessageCount: Int,
    val estimatedInputTokens: Int,
    val extractiveSummaryIncluded: Boolean = false
)

/**
 * Computes request context budget without ever mutating or truncating stored chat history.
 * Priority: system instructions + current user turn -> most recent history -> extractive summary note.
 */
object ContextBudgeter {
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        // Conservative approximation: ~3.5 chars per token for mixed English/Hinglish/code
        return ceil(text.length / 3.5).toInt().coerceAtLeast(1)
    }

    fun fit(
        systemPrompt: String,
        historyTurns: List<ChatTurnMessage>,
        currentUserTurn: ChatTurnMessage,
        modelContextLimit: Int,
        outputReserve: Int = 1024,
        safetyMargin: Int = 512,
        includeHistory: Boolean = true
    ): BudgetedContext {
        val safeLimit = modelContextLimit.coerceAtLeast(4096)
        val available = (safeLimit - outputReserve - safetyMargin).coerceAtLeast(1024)

        val sysMsg = ChatTurnMessage(MessageRole.SYSTEM, systemPrompt)
        val sysTokens = estimateTokens(systemPrompt) + 8
        val currentAttachmentTokens = currentUserTurn.attachments.sumOf { it.estimatedTokens }
        val currentTokens = estimateTokens(currentUserTurn.content) + currentAttachmentTokens + 8

        var used = sysTokens + currentTokens
        if (!includeHistory || historyTurns.isEmpty()) {
            return BudgetedContext(
                messagesToSend = listOf(sysMsg, currentUserTurn),
                omittedMessageCount = if (!includeHistory) historyTurns.size else 0,
                estimatedInputTokens = used
            )
        }

        val keptReversed = mutableListOf<ChatTurnMessage>()
        var omitted = 0

        for (i in historyTurns.indices.reversed()) {
            val turn = historyTurns[i]
            // Never automatically re-send historical raw image bytes without explicit re-check; keep textual note.
            val sanitizedTurn = if (turn.attachments.isNotEmpty()) {
                turn.copy(
                    content = "${turn.content}\n[Earlier image attachment omitted from automatic context]",
                    attachments = emptyList()
                )
            } else {
                turn
            }
            val cost = estimateTokens(sanitizedTurn.content) + 8
            if (used + cost <= available) {
                keptReversed.add(sanitizedTurn)
                used += cost
            } else {
                omitted = i + 1
                break
            }
        }

        val finalMessages = mutableListOf<ChatTurnMessage>()
        finalMessages.add(sysMsg)
        var includedSummary = false
        if (omitted > 0 && available - used > 120) {
            val snippet = historyTurns.take(omitted)
                .filter { it.role == MessageRole.USER }
                .take(3)
                .joinToString("; ") { it.content.replace('\n', ' ').take(60) }
            if (snippet.isNotBlank()) {
                val summaryMsg = ChatTurnMessage(
                    MessageRole.SYSTEM,
                    "Brief local context note (earlier topics omitted for length): $snippet"
                )
                val sumTokens = estimateTokens(summaryMsg.content) + 8
                if (used + sumTokens <= available) {
                    finalMessages.add(summaryMsg)
                    used += sumTokens
                    includedSummary = true
                }
            }
        }
        finalMessages.addAll(keptReversed.asReversed())
        finalMessages.add(currentUserTurn)

        return BudgetedContext(
            messagesToSend = finalMessages,
            omittedMessageCount = omitted,
            estimatedInputTokens = used,
            extractiveSummaryIncluded = includedSummary
        )
    }
}
