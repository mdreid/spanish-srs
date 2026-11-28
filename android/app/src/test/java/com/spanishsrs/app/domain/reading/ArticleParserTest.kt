package com.spanishsrs.app.domain.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleParserTest {

    @Test
    fun parsesRssWithCdataAndEntities() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
              <channel>
                <item>
                  <title><![CDATA[La gastronom&iacute;a de Oaxaca conquista el mundo]]></title>
                  <link>https://example.mx/oaxaca</link>
                  <description><![CDATA[Un recorrido por los mercados tradicionales de la ciudad.]]></description>
                  <content:encoded><![CDATA[<p>En los mercados de Oaxaca, el aroma del mole y las tlayudas llena las calles desde muy temprano.</p>]]></content:encoded>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = ArticleParser.parseRss(xml)
        assertEquals(1, items.size)
        assertEquals("La gastronomía de Oaxaca conquista el mundo", items[0].title)
        assertEquals("https://example.mx/oaxaca", items[0].link)
        val paragraphs = ArticleParser.extractParagraphsFromHtml(items[0].contentEncoded)
        assertEquals(1, paragraphs.size)
        assertTrue(paragraphs[0].contains("tlayudas"))
    }

    @Test
    fun extractsCleanParagraphsFromArticleTagAndDropsScripts() {
        val html = """
            <html>
              <body>
                <nav><p>Menú de navegación principal muy largo para ignorar</p></nav>
                <article>
                  <script>var x = "<p>fake script paragraph that should never appear</p>";</script>
                  <p>Corto.</p>
                  <p>La Ciudad de M&#233;xico inaugura una nueva ruta de ciclov&iacute;a en Reforma este fin de semana.</p>
                  <p>Lee también: otra nota que debemos filtrar del lector.</p>
                </article>
              </body>
            </html>
        """.trimIndent()

        val paragraphs = ArticleParser.extractParagraphsFromHtml(html)
        assertEquals(1, paragraphs.size)
        assertEquals(
            "La Ciudad de México inaugura una nueva ruta de ciclovía en Reforma este fin de semana.",
            paragraphs[0]
        )
    }

    @Test
    fun cleansPunctuationFromTappedWords() {
        assertEquals("madrugada", ArticleParser.cleanTappedWord("¿madrugada,"))
        assertEquals("órale", ArticleParser.cleanTappedWord("¡órale!"))
        assertEquals("México", ArticleParser.cleanTappedWord("«México»."))
    }
}
