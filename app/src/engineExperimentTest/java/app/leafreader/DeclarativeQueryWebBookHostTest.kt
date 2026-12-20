package app.leafreader

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.isolated.AndroidWebBookRuntime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** A synthetic transport plus the real pinned WebBook dispatcher/selector through its host loopback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class DeclarativeQueryWebBookHostTest {
    @Test fun normalizerRoutingAndPinnedSearchDetailsTocBodyWithEncodedSearch() = runBlocking<Unit> {
        val raw = """{"bookSourceName":"自写离线搜索","bookSourceUrl":"https://catalog.example.invalid/",
            "searchUrl":"/search?q={{key}}&type=book",
            "ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
            "ruleBookInfo":{"name":"h1@text","tocUrl":"a.toc@href"},
            "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},
            "ruleContent":{"content":"#body@text"}}"""
        val definition=LegadoRules.review(raw,true).accepted.single()
        assertEquals(false,definition.usesGplCore)
        val config=JSONObject(definition.json)
        val lane=DeclarativeSearchTemplate.mode(config.getString("searchUrl"),config.getString("bookSourceUrl"))
        assertEquals(DeclarativeSearchMode.QUERY,lane)

        val keyword="栖 页&符号=#100%+"
        val trace=mutableListOf<String>()
        val wire=WireTransport { uri, method, headers, body, _ ->
            assertEquals("catalog.example.invalid",uri.host)
            assertEquals("https",uri.scheme)
            assertEquals("GET",method)
            assertNull(uri.rawFragment)
            assertNull(body)
            assertTrue(headers.isEmpty())
            trace.add(uri.rawPath)
            val html=when(uri.rawPath) {
                "/search" -> {
                    val values=uri.rawQuery.split('&').associate { pair ->
                        pair.substringBefore('=') to URLDecoder.decode(pair.substringAfter('='),StandardCharsets.UTF_8.name())
                    }
                    assertEquals(2,uri.rawQuery.split('&').size)
                    assertEquals(mapOf("q" to keyword,"type" to "book"),values)
                    "<div class=row><a href='/book'>自写测试书</a></div>"
                }
                "/book" -> "<h1>自写测试书</h1><a class=toc href='/toc'>目录</a>"
                "/toc" -> "<a class=chapter href='/chapter-1'>第一章</a>"
                "/chapter-1" -> "<div id=body>这是授权的离线搜索和正文测试。</div>"
                else -> error("Not a local synthetic fixture path")
            }
            WireResponse(200,html.toByteArray(),"text/html; charset=utf-8",uri.toString())
        }
        val app=ApplicationProvider.getApplicationContext<Application>()
        val network=object:ConnectionState {
            override val online=true
            override val wifi=true
        }
        val provider=OfficialWebBookSource(app,definition,network,wire,anonymousGetOnly=true,engineFactory={ rules, requests ->
            AndroidWebBookRuntime(app,rules,requests,officialRequests=false,allowCompiledPrograms=false) { owner, broker -> FullEngineLoopback(owner,broker) }
        })
        try {
            val book=provider.browse(keyword,null).items.single()
            assertEquals("自写测试书",book.title)
            val details=provider.details(book)
            assertEquals(book.id,details.id)
            val entry=provider.chapters(book.id).single()
            assertEquals("第一章",entry.title)
            assertTrue(provider.chapter(book.id,entry.id).text.contains("这是授权的离线搜索和正文测试。"))
            assertEquals(listOf("/search","/book","/toc","/chapter-1"),trace.toList())
        } finally {
            provider.close()
        }
    }
}
