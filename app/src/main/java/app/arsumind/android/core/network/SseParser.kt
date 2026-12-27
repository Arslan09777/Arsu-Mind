package app.arsumind.android.core.network

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class SseEvent(
    val event: String? = null,
    val data: String
)

/**
 * UTF-8 boundary-safe Server-Sent Events parser.
 * Handles:
 *  - Multi-byte UTF-8 characters split across arbitrary TCP chunk boundaries
 *  - CRLF (\r\n), LF (\n), and CR (\r) line endings
 *  - Multi-line `data:` fields concatenated with '\n'
 *  - Comment lines (`: keep-alive`) ignored safely
 *  - Incomplete EOF events reported explicitly via callback
 */
object SseParser {
    fun parseStream(
        input: InputStream,
        onEvent: (SseEvent) -> Boolean,
        onIncompleteEof: () -> Unit = {}
    ) {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)

        val byteBuf = ByteArray(4096)
        var pendingBytes = ByteArray(0)
        val lineBuilder = StringBuilder()
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()
        var lastWasCr = false
        var sawTerminator = false

        fun flushEvent(): Boolean {
            if (dataLines.isEmpty()) {
                currentEvent = null
                return true
            }
            val evt = SseEvent(event = currentEvent, data = dataLines.joinToString("\n"))
            currentEvent = null
            dataLines.clear()
            return onEvent(evt)
        }

        fun processLine(line: String): Boolean {
            if (line.isEmpty()) {
                return flushEvent()
            }
            if (line.startsWith(":")) {
                return true
            }
            val colonIdx = line.indexOf(':')
            val field = if (colonIdx >= 0) line.substring(0, colonIdx) else line
            var value = if (colonIdx >= 0) line.substring(colonIdx + 1) else ""
            if (value.startsWith(" ")) value = value.substring(1)
            when (field) {
                "event" -> currentEvent = value
                "data" -> dataLines.add(value)
                // Ignore id/retry fields safely
            }
            return true
        }

        fun consumeChars(chars: CharSequence): Boolean {
            for (i in 0 until chars.length) {
                val ch = chars[i]
                if (lastWasCr) {
                    lastWasCr = false
                    if (ch == '\n') continue
                }
                when (ch) {
                    '\r' -> {
                        lastWasCr = true
                        val keepGoing = processLine(lineBuilder.toString())
                        lineBuilder.setLength(0)
                        sawTerminator = true
                        if (!keepGoing) return false
                    }
                    '\n' -> {
                        val keepGoing = processLine(lineBuilder.toString())
                        lineBuilder.setLength(0)
                        sawTerminator = true
                        if (!keepGoing) return false
                    }
                    else -> {
                        lineBuilder.append(ch)
                        sawTerminator = false
                    }
                }
            }
            return true
        }

        val charBuf = CharBuffer.allocate(8192)
        while (true) {
            val read = input.read(byteBuf)
            if (read == -1) break
            if (read == 0) continue

            val combined = if (pendingBytes.isEmpty()) {
                ByteBuffer.wrap(byteBuf, 0, read)
            } else {
                val merged = ByteArray(pendingBytes.size + read)
                System.arraycopy(pendingBytes, 0, merged, 0, pendingBytes.size)
                System.arraycopy(byteBuf, 0, merged, pendingBytes.size, read)
                pendingBytes = ByteArray(0)
                ByteBuffer.wrap(merged)
            }

            while (combined.hasRemaining()) {
                charBuf.clear()
                val result = decoder.decode(combined, charBuf, false)
                charBuf.flip()
                if (charBuf.hasRemaining()) {
                    if (!consumeChars(charBuf)) return
                }
                if (result.isUnderflow) {
                    if (combined.hasRemaining()) {
                        pendingBytes = ByteArray(combined.remaining()).also { combined.get(it) }
                    }
                    break
                }
            }
        }

        // Flush remaining decoder state at EOF.
        val tail = ByteBuffer.wrap(pendingBytes)
        charBuf.clear()
        decoder.decode(tail, charBuf, true)
        decoder.flush(charBuf)
        charBuf.flip()
        if (charBuf.hasRemaining()) {
            if (!consumeChars(charBuf)) return
        }

        // Check for incomplete trailing line/event at EOF.
        if (lineBuilder.isNotEmpty()) {
            processLine(lineBuilder.toString())
            lineBuilder.setLength(0)
            onIncompleteEof()
        } else if (dataLines.isNotEmpty()) {
            flushEvent()
            if (!sawTerminator) onIncompleteEof()
        }
    }
}
