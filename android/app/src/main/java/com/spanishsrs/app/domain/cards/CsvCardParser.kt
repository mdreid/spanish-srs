package com.spanishsrs.app.domain.cards

import java.io.BufferedReader
import java.io.Reader
import java.util.Locale

/**
 * RFC-4180 compliant CSV parser for importing cards with schema:
 * spanish,english,card_type (card_type optional; inferred from token count if blank).
 */
object CsvCardParser {

    data class ParsedRow(
        val spanish: String,
        val english: String,
        val cardType: String
    )

    data class ParseResult(
        val rows: List<ParsedRow>,
        val invalidRowCount: Int
    )

    fun parse(reader: Reader): ParseResult {
        val records = readRfc4180Records(reader)
        if (records.isEmpty()) return ParseResult(emptyList(), 0)

        val rows = mutableListOf<ParsedRow>()
        var invalidCount = 0

        var startIdx = 0
        var spanishIdx = 0
        var englishIdx = 1
        var typeIdx = 2

        val firstRecord = records.first().mapIndexed { idx, cell ->
            val stripped = if (idx == 0) cell.removePrefix("\uFEFF") else cell
            stripped.trim().lowercase(Locale.ROOT)
        }
        if (firstRecord.size >= 2 && firstRecord[0] == "spanish" && firstRecord[1] == "english") {
            startIdx = 1
            spanishIdx = 0
            englishIdx = 1
            typeIdx = firstRecord.indexOf("card_type").takeIf { it >= 0 } ?: 2
        }

        for (i in startIdx until records.size) {
            val cols = records[i]
            if (cols.all { it.isBlank() }) continue
            if (cols.size < 2) {
                invalidCount++
                continue
            }
            val rawSpanish = if (i == 0 && spanishIdx == 0) {
                cols[spanishIdx].removePrefix("\uFEFF")
            } else {
                cols[spanishIdx]
            }
            val spanish = CardTextUtils.normalizeWhitespace(rawSpanish)
            val english = CardTextUtils.normalizeWhitespace(cols[englishIdx])
            if (spanish.isEmpty() || english.isEmpty()) {
                invalidCount++
                continue
            }
            val rawType = cols.getOrNull(typeIdx)
            val cardType = CardTextUtils.normalizeCardType(rawType, spanish)
            rows.add(ParsedRow(spanish = spanish, english = english, cardType = cardType))
        }

        return ParseResult(rows = rows, invalidRowCount = invalidCount)
    }

    internal fun readRfc4180Records(reader: Reader): List<List<String>> {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        val text = buffered.readText()
        if (text.isEmpty()) return emptyList()

        val records = mutableListOf<List<String>>()
        var currentRecord = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRecord.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRecord.add(field.toString())
                        field.setLength(0)
                        records.add(currentRecord)
                        currentRecord = mutableListOf()
                        if (i + 1 < len && text[i + 1] == '\n') {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRecord.add(field.toString())
                        field.setLength(0)
                        records.add(currentRecord)
                        currentRecord = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRecord.isNotEmpty()) {
            currentRecord.add(field.toString())
            records.add(currentRecord)
        }
        return records
    }
}
