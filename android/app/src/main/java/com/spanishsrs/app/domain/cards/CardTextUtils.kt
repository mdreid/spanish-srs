package com.spanishsrs.app.domain.cards

import java.util.Locale

object CardTextUtils {
    private val whitespaceRegex = Regex("\\s+")
    private val leadingArticleRegex = Regex("^(?:el|la|los|las)\\s+", RegexOption.IGNORE_CASE)

    fun normalizeWhitespace(input: String): String =
        input.trim().replace(whitespaceRegex, " ")

    fun normalizedKey(direction: String, spanishText: String): String {
        val clean = normalizeWhitespace(spanishText).lowercase(Locale.ROOT)
        return "$direction:$clean"
    }

    fun inferCardType(spanishText: String): String {
        val clean = normalizeWhitespace(spanishText)
        if (clean.isEmpty()) return "word"
        val effective = leadingArticleRegex.replace(clean, "").trim()
        val tokenCount = if (effective.isEmpty()) 0 else effective.split(' ').size
        return when {
            tokenCount <= 1 -> "word"
            tokenCount <= 4 -> "phrase"
            else -> "sentence"
        }
    }

    fun normalizeCardType(raw: String?, spanishText: String): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (cleaned) {
            "word", "phrase", "sentence" -> cleaned
            else -> inferCardType(spanishText)
        }
    }
}
