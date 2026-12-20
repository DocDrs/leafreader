package app.leafreader

import app.leafreader.data.*
import org.junit.Assert.*
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class DeclarativeSearchTemplateTest {
    private val origin = "https://catalog.example.invalid/base/"
    private val word = "栖 页&符号=#100%+"
    private val path = "/search/{{key}}"

    @Test fun oldJulyPatternKeepsOfficialRequests() {
        val lane = DeclarativeSearchTemplate.mode(path, origin)
        assertEquals(DeclarativeSearchMode.PATH, lane)
        assertTrue(lane!!.officialRequests)
    }

    @Test fun boundedCompilerTreatsExactSearchTextAsOneValue() {
        val scope = LegadoOrigin.scope(origin)
        for ((template, expectedPath) in listOf(
            "/search?q={{key}}&type=book" to "/search",
            "lookup.aspx?q={{key}}&type=book" to "/base/lookup.aspx",
            "https://catalog.example.invalid:443/search?q={{key}}&type=book" to "/search"
        )) {
            val lane = DeclarativeSearchTemplate.mode(template, origin)
            assertEquals(DeclarativeSearchMode.QUERY, lane)
            assertFalse(lane!!.officialRequests)
            val plan = LegadoRequest.plan(template, scope, word, 1, sourceIdentity = origin)
            assertEquals("GET", plan.method)
            assertEquals(expectedPath, plan.uri.rawPath)
            assertNull(plan.body)
            assertTrue(plan.headers.isEmpty())
            assertNull(plan.uri.rawFragment)
            assertEquals(2, plan.uri.rawQuery.split('&').size)
            val fields=plan.uri.rawQuery.split('&').associate { field ->
                field.substringBefore('=') to URLDecoder.decode(field.substringAfter('='), StandardCharsets.UTF_8.name())
            }
            assertEquals(mapOf("q" to word, "type" to "book"), fields)
            assertEquals("q=%E6%A0%96%20%E9%A1%B5%26%E7%AC%A6%E5%8F%B7%3D%23100%25%2B&type=book",plan.uri.rawQuery)
        }
    }

    @Test fun scopeAndDeclarativeGrammarRemainClosed() {
        for (template in listOf(
            "https://outside.example.invalid/search?q={{key}}",
            "https://catalog.example.invalid:444/search?q={{key}}",
            "https://user@catalog.example.invalid/search?q={{key}}",
            "http://catalog.example.invalid/search?q={{key}}",
            "//catalog.example.invalid/search?q={{key}}",
            "/search?q={{key}}#fragment",
            "/search?q={{key}}&page={{page}}",
            "/search?q={{key}}&type={{key}}",
            "/search?q={{key}}&Q=conflict",
            "/search?q={{key}}&auth=not-allowed",
            "/search?q={{key}}&api-key=not-allowed",
            "/search?q={{key}}&key=not-allowed",
            "/search?q={{java.ajax(key)}}",
            "/search?q={{key}},{\"method\":\"POST\"}",
            "../search?q={{key}}",
            "/se%61rch?q={{key}}",
            "/search?{{key}}=v",
            "/search?q={{key}}&&type=book"
        )) assertNull(template, DeclarativeSearchTemplate.mode(template, origin))
    }
}
