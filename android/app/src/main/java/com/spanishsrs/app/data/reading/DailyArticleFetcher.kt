package com.spanishsrs.app.data.reading

import com.spanishsrs.app.data.db.DailyArticleEntity
import com.spanishsrs.app.domain.reading.ArticleParser
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Fetches a fresh daily Mexican Spanish article from curated free RSS feeds
 * (BBC Mundo, El País México, La Jornada, Chilango) and extracts readable body text.
 */
class DailyArticleFetcher {

    data class FeedSource(
        val name: String,
        val rssUrl: String
    )

    fun fetchFreshArticle(
        studyDate: String,
        excludedUrls: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): DailyArticleEntity {
        val shuffledFeeds = SOURCES.shuffled()
        var lastError: Throwable? = null

        for (source in shuffledFeeds) {
            try {
                val rssXml = downloadText(source.rssUrl)
                val candidates = ArticleParser.parseRss(rssXml)
                    .filterNot { it.link in excludedUrls }
                    .take(10)
                    .shuffled()

                for (item in candidates) {
                    val encodedParagraphs = ArticleParser.extractParagraphsFromHtml(item.contentEncoded)
                    val paragraphs = if (encodedParagraphs.size >= 3) {
                        encodedParagraphs
                    } else {
                        val pageHtml = runCatching { downloadText(item.link) }.getOrDefault("")
                        val scraped = ArticleParser.extractParagraphsFromHtml(pageHtml)
                        when {
                            scraped.size >= 3 -> scraped
                            encodedParagraphs.isNotEmpty() -> encodedParagraphs
                            scraped.isNotEmpty() -> scraped
                            item.description.isNotBlank() -> listOf(item.description)
                            else -> emptyList()
                        }
                    }

                    if (paragraphs.isEmpty()) continue
                    val bodyText = paragraphs.joinToString("\n\n")
                    val wordCount = ArticleParser.countWords(bodyText)
                    if (wordCount < 25 && item.description.isBlank()) continue

                    val summary = item.description.ifBlank {
                        paragraphs.first().take(180)
                    }
                    return DailyArticleEntity(
                        studyDate = studyDate,
                        title = item.title,
                        sourceName = source.name,
                        url = item.link,
                        summary = summary,
                        bodyText = bodyText,
                        wordCount = wordCount,
                        fetchedAt = nowMs,
                        readAt = 0L
                    )
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }

        throw IllegalStateException(
            lastError?.message ?: "Could not fetch a Mexican Spanish article. Check your internet connection.",
            lastError
        )
    }

    private fun downloadText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SpanishSRS)")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/html;q=0.9, */*;q=0.8")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code from $urlString")
            }
            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use {
                it.readText()
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        val SOURCES = listOf(
            FeedSource("BBC Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml"),
            FeedSource(
                "El País México",
                "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/mexico/portada"
            ),
            FeedSource("La Jornada", "https://www.jornada.com.mx/rss/edicion.xml"),
            FeedSource("Chilango", "https://www.chilango.com/feed/")
        )
    }
}
