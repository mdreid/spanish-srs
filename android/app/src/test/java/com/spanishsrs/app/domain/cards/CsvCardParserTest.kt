package com.spanishsrs.app.domain.cards

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.StringReader

class CsvCardParserTest {

    @Test
    fun parsesStandardHeaderAndInfersBlankCardType() {
        val csv = """
            spanish,english,card_type
            el chido,cool,word
            qué onda,what's up,
            no me digas que ya te vas,don't tell me you're already leaving,
        """.trimIndent()

        val result = CsvCardParser.parse(StringReader(csv))
        assertEquals(0, result.invalidRowCount)
        assertEquals(3, result.rows.size)
        assertEquals(CsvCardParser.ParsedRow("el chido", "cool", "word"), result.rows[0])
        assertEquals(CsvCardParser.ParsedRow("qué onda", "what's up", "phrase"), result.rows[1])
        assertEquals(
            CsvCardParser.ParsedRow(
                "no me digas que ya te vas",
                "don't tell me you're already leaving",
                "sentence"
            ),
            result.rows[2]
        )
    }

    @Test
    fun handlesQuotedFieldsWithCommasAndEscapedQuotes() {
        val csv = "\uFEFFspanish,english,card_type\r\n" +
            "\"hola, amigo\",\"hello, \"\"my\"\" friend\",phrase\r\n" +
            "\"  la   casa  \",\"the house, home\",\r\n"

        val result = CsvCardParser.parse(StringReader(csv))
        assertEquals(0, result.invalidRowCount)
        assertEquals(2, result.rows.size)
        assertEquals("hola, amigo", result.rows[0].spanish)
        assertEquals("hello, \"my\" friend", result.rows[0].english)
        assertEquals("phrase", result.rows[0].cardType)
        assertEquals("la casa", result.rows[1].spanish)
        assertEquals("the house, home", result.rows[1].english)
        assertEquals("word", result.rows[1].cardType)
    }

    @Test
    fun skipsBlankLinesAndCountsInvalidRows() {
        val csv = """
            spanish,english,card_type

            solo_spanish_only
            ,missing_spanish,word
            órale,alright / come on,word
        """.trimIndent()

        val result = CsvCardParser.parse(StringReader(csv))
        assertEquals(2, result.invalidRowCount)
        assertEquals(1, result.rows.size)
        assertEquals("órale", result.rows[0].spanish)
    }

    @Test
    fun normalizesKeyCaseAndWhitespace() {
        assertEquals(
            "es_to_en:el esfuerzo",
            CardTextUtils.normalizedKey("es_to_en", "  El   Esfuerzo ")
        )
    }
}
