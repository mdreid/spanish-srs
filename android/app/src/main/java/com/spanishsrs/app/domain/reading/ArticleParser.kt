package com.spanishsrs.app.domain.reading

import java.util.Locale

/**
 * Pure-Kotlin RSS 2.0 + article HTML paragraph extractor for Mexican Spanish news feeds.
 */
object ArticleParser {

    data class RssItem(
        val title: String,
        val link: String,
        val description: String,
        val contentEncoded: String
    )

    private val itemBlockRegex = Regex("<item\\b[^>]*>(.*?)</item>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val cdataRegex = Regex("^<!\\[CDATA\\[(.*)]]>$", setOf(RegexOption.DOT_MATCHES_ALL))
    private val scriptStyleRegex = Regex("<(script|style|noscript|nav|footer|header|aside|svg|form)\\b[^>]*>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val articleTagRegex = Regex("<article\\b[^>]*>(.*?)</article>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val paragraphRegex = Regex("<p\\b[^>]*>(.*?)</p>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val anyTagRegex = Regex("<[^>]+>")
    private val whitespaceRegex = Regex("\\s+")
    private val wordEdgePunctuationRegex = Regex("^[\\p{Punct}¡¿«»“”‘’—–…]+|[\\p{Punct}¡¿«»“”‘’—–…]+$")

    fun parseRss(xml: String): List<RssItem> {
        val items = mutableListOf<RssItem>()
        for (match in itemBlockRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val title = decodeEntities(stripTags(extractTag(block, "title"))).trim()
            val link = decodeEntities(extractTag(block, "link")).trim()
            val description = decodeEntities(stripTags(extractTag(block, "description"))).trim()
            val encoded = extractTag(block, "content:encoded")
            if (title.isNotEmpty() && link.startsWith("http")) {
                items.add(
                    RssItem(
                        title = title,
                        link = link,
                        description = description,
                        contentEncoded = encoded
                    )
                )
            }
        }
        return items
    }

    fun extractParagraphsFromHtml(html: String): List<String> {
        if (html.isBlank()) return emptyList()
        val withoutNoise = scriptStyleRegex.replace(html, " ")
        val scope = articleTagRegex.find(withoutNoise)?.groupValues?.get(1) ?: withoutNoise
        val rawParagraphs = paragraphRegex.findAll(scope)
            .map { decodeEntities(stripTags(it.groupValues[1])) }
            .map { whitespaceRegex.replace(it, " ").trim() }
            .filter { it.length >= 35 }
            .filterNot { line ->
                val lower = line.lowercase(Locale.ROOT)
                lower.startsWith("lee también") ||
                    lower.startsWith("te puede interesar") ||
                    lower.startsWith("suscríbete") ||
                    lower.startsWith("derechos de autor") ||
                    lower.contains("cookies") && line.length < 120
            }
            .distinct()
            .toList()
        return rawParagraphs
    }

    fun cleanTappedWord(raw: String): String {
        return wordEdgePunctuationRegex.replace(raw.trim(), "").trim()
    }

    fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(whitespaceRegex).size
    }

    private fun extractTag(block: String, tagName: String): String {
        val escaped = Regex.escape(tagName)
        val regex = Regex("<$escaped\\b[^>]*>(.*?)</$escaped>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val raw = regex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
        return cdataRegex.find(raw)?.groupValues?.get(1)?.trim() ?: raw
    }

    private fun stripTags(input: String): String {
        return whitespaceRegex.replace(anyTagRegex.replace(input, " "), " ").trim()
    }

    internal fun decodeEntities(input: String): String {
        var s = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&iquest;", "¿")
            .replace("&iexcl;", "¡")
            .replace("&aacute;", "á")
            .replace("&eacute;", "é")
            .replace("&iacute;", "í")
            .replace("&oacute;", "ó")
            .replace("&uacute;", "ú")
            .replace("&ntilde;", "ñ")
            .replace("&uuml;", "ü")
            .replace("&Aacute;", "Á")
            .replace("&Eacute;", "É")
            .replace("&Iacute;", "Í")
            .replace("&Oacute;", "Ó")
            .replace("&Uacute;", "Ú")
            .replace("&Ntilde;", "Ñ")

        // Numeric HTML entities (decimal & hex)
        s = Regex("&#(\\d+);").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        s = Regex("&#x([0-9a-fA-F]+);").replace(s) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return s
    }
}
