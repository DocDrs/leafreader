package app.leafreader
import android.app.Application
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.isolated.AndroidWebBookRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeclarativePaginationDeviceTest {
 @Test fun pagedTocAndBodyStopAtNextChapter() = runBlocking<Unit> {
  val raw="""{"bookSourceName":"Owned pagination control","bookSourceUrl":"https://catalog.example.invalid/#pagination-fixture",
    "searchUrl":"/search?q={{key}}",
    "ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
    "ruleBookInfo":{"name":"h1@text","tocUrl":"a.toc@href"},
    "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href","nextTocUrl":"a.next@href"},
    "ruleContent":{"content":"#body@text","nextContentUrl":"a.next@href"}}"""
  val d=LegadoRules.review(raw,true).accepted.single()
  assertTrue(DeclarativeWebBookPreview.eligible(d))
  val steps=mutableListOf<String>()
  val wire=WireTransport { uri,method,headers,body,_ ->
   assertEquals("https",uri.scheme);assertEquals("catalog.example.invalid",uri.host)
   assertEquals("GET",method);assertNull(uri.rawFragment);assertNull(body)
   assertTrue(headers.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
   if(uri.rawPath=="/search") assertEquals("q=Owned",uri.rawQuery)
   steps.add(uri.rawPath)
   val html=when(uri.rawPath){
    "/search" -> "<div class=row><a href='/book'>Owned reference story</a></div>"
    "/book" -> "<h1>Owned reference story</h1><a class=toc href='/toc'>Contents</a>"
    "/toc" -> "<a class=chapter href='/chapter-1'>First chapter</a><a class=next href='/toc-2'>Next page</a>"
    "/toc-2" -> "<a class=chapter href='/chapter-2'>Second chapter</a>"
    "/chapter-1" -> "<div id=body>Pagination sample starts here.</div><a class=next href='/chapter-1-page-2'>Continue</a>"
    "/chapter-1-page-2" -> "<div id=body>Pagination sample ends here.</div><a class=next href='/chapter-2'>Next chapter</a>"
    "/chapter-2" -> "<div id=body>This is only in the second chapter.</div>"
    else -> error("Unexpected fixture path")
   }
   WireResponse(200,html.toByteArray(),"text/html; charset=utf-8",uri.toString())
  }
  val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
  val conn=object:ConnectionState {override val online=true;override val wifi=true}
  val provider=OfficialWebBookSource(app,d,conn,wire,anonymousGetOnly=true,engineFactory={ rules,requests ->
   AndroidWebBookRuntime(app,rules,requests,officialRequests=false,allowCompiledPrograms=false)
  })
  try{
   val book=provider.browse("Owned",null).items.single()
   assertEquals(book.id,provider.details(book).id)
   val entries=provider.chapters(book.id)
   assertEquals(listOf("First chapter","Second chapter"),entries.map{it.title})
   val body=provider.chapter(book.id,entries.first().id).text
   assertTrue(body.contains("Pagination sample starts here.") && body.contains("Pagination sample ends here."))
   assertFalse(body.contains("This is only in the second chapter."))
   assertEquals(listOf("/search","/book","/toc","/toc-2","/chapter-1","/chapter-1-page-2"),steps)
   assertEquals(body,provider.chapter(book.id,entries.first().id).text)
   assertEquals(6,steps.size)
   Log.i("LeafPagination","PAGINATION_GUARD toc=2 body=2 nextChapterNotFetched=true cached=true")
  }catch(e:Exception){
   Log.e("LeafPagination","PAGINATION_FAILURE steps=$steps",e);throw e
  }finally{provider.close()}
 }
}