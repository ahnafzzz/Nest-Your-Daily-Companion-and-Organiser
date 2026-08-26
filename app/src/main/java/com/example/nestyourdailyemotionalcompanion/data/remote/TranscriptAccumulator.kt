package com.example.nestyourdailyemotionalcompanion.data.remote

/**
 * Collects either cumulative transcript snapshots ("I", "I have", ...) or
 * incremental transcript deltas ("I", " have", ...) into one utterance.
 * The owner drains it only when Gemini reports turnComplete.
 */
class TranscriptAccumulator {
    private var text: String = ""

    @Synchronized
    fun append(update: String): String {
        val next = update.trim()
        if (next.isEmpty()) return text
        if (text.isEmpty()) {
            text = next
            return text
        }
        if (next.startsWith(text, ignoreCase = false)) {
            text = next
            return text
        }
        if (text.startsWith(next, ignoreCase = false)) return text

        val overlap = (minOf(text.length, next.length) downTo 1)
            .firstOrNull { size -> text.endsWith(next.take(size)) }
            ?: 0
        val suffix = next.drop(overlap)
        if (suffix.isNotEmpty()) {
            text += if (overlap == 0 && !text.last().isWhitespace() && !suffix.first().isWhitespace()) {
                " $suffix"
            } else {
                suffix
            }
        }
        return text
    }

    @Synchronized
    fun drain(): String = text.also { text = "" }

    @Synchronized
    fun peek(): String = text
}
