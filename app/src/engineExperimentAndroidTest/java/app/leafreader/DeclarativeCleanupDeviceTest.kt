package app.leafreader
import android.app.Application
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.isolated.AndroidWebBookRuntime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeclarativeCleanupDeviceTest {
 @Test fun joinFirstThenCleanOnceAndNeverCacheEmptyChapter() = runBlocking<Unit> {
  val first="\u524D\u6587";val last="\u5F8C\u6587"
  val m1="\u7E8C\u9801\u6A19\u8A18\u7532";val m2="\u7E8C\u9801\u6A19\u8A18\u4E59"
  val raw=JSONObject("""{"bookSourceName":"Owned cleanup control","bookSourceUrl":"https://catalog.example.invalid/#cleanup-fixture",
    "searchUrl":"/search?q={{key}}",
    "ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
    "ruleBookInfo":{"name":"h1@text","tocUrl":"a.toc@href"},
    "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},
    "ruleContent":{"content":"#body@html","nextContentUrl":"a.next@href"}}""")
  raw.getJSONObject("ruleContent").put("replaceRegex","##$m1\\n$m2\\n|AB")
  val d=LegadoRules.review(raw.toString(),true).accepted.single()
  assertTrue(DeclarativeWebBookPreview.eligible(d))
  val steps=mutableListOf<String>()
  val wire=WireTransport { uri,method,headers,body,_ ->
   assertEquals("https",uri.scheme);assertEquals("catalog.example.invalid",uri.host)
   assertEquals("GET",method);assertNull(body)
   assertTrue(headers.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
   steps.add(uri.rawPath)
   val html=when(uri.rawPath){
    "/search" -> "<div class=row><a href='/book'>Owned cleanup story</a></div>"
    "/book" -> "<h1>Owned cleanup story</h1><a class=toc href='/toc'>Contents</a>"
    "/toc" -> "<a class=chapter href='/chapter-1'>First</a><a class=chapter href='/chapter-2'>Second</a><a class=chapter href='/chapter-3'>Third</a>"
    "/chapter-1" -> "<div id=body>$first<br>$m1</div><a class=next href='/chapter-1-page-2'>Continue</a>"
    "/chapter-1-page-2" -> "<div id=body>$m2<br>$last</div><a class=next href='/chapter-2'>Next chapter</a>"
    "/chapter-2" -> "<div id=body>AABB</div>"
    "/chapter-3" -> "<div id=body>AB</div>"
    else -> error("Unexpected fixture path")
   }
   WireResponse(200,html.toByteArray(),"text/html; charset=utf-8",uri.toString())
  }
  val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
  fun source(isOnline:Boolean)=OfficialWebBookSource(app,d,object:ConnectionState{override val online=isOnline;override val wifi=isOnline},wire,
   anonymousGetOnly=true,boundedChapterCleanup=true,engineFactory={rules,requests->
    assertFalse(JSONObject(rules).getJSONObject("ruleContent").has("replaceRegex"))
    AndroidWebBookRuntime(app,rules,requests,officialRequests=false,allowCompiledPrograms=false)
   })
  val online=source(true)
  try{
   val book=online.browse("Owned",null).items.single()
   val entries=online.chapters(book.id)
   assertEquals(3,entries.size)
   fun lines(s:String)=s.lineSequence().map{it.trim()}.filter{it.isNotBlank()}.toList()
   assertEquals(listOf(first,last),lines(online.chapter(book.id,entries[0].id).text))
   assertEquals("AB",online.chapter(book.id,entries[1].id).text.trim())
   val empty=runCatching{online.chapter(book.id,entries[2].id)}.exceptionOrNull() as? SourceProblem
   assertEquals("LW_CONTENT",empty?.diagnostic)
   val calls=steps.toList()
   assertEquals(listOf("/search","/book","/toc","/chapter-1","/chapter-1-page-2","/chapter-2","/chapter-3"),calls)
   online.close()
   val offline=source(false)
   try{
    assertEquals(listOf(first,last),lines(offline.chapter(book.id,entries[0].id).text))
    assertEquals("AB",offline.chapter(book.id,entries[1].id).text.trim())
    assertEquals(calls,steps)
   }finally{offline.close()}
   Log.i("LeafCleanup","CLEANUP_OK joinedFirst=true onceOnOfflineRead=true emptyRejected=true")
  }catch(t:Throwable){Log.e("LeafCleanup","CLEANUP_FAILURE $steps",t);throw t}
  finally{online.close()}
 }
}