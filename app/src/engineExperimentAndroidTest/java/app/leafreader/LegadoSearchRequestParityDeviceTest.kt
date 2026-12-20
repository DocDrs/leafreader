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
import java.net.URLDecoder

@RunWith(AndroidJUnit4::class)
class LegadoSearchRequestParityDeviceTest {
 @Test fun sameBookAcrossRequestModes() = runBlocking<Unit> {
  val cases=listOf("欧·亨利","A+B","A%2BB","A&view=other#fragment")
  val encoded=listOf("%E6%AC%A7%C2%B7%E4%BA%A8%E5%88%A9","A%2BB","A%252BB","A%26view%3Dother%23fragment")
  for((i,term) in cases.withIndex()) {
   val guarded=fixture(term,i,false)
   assertEquals("q=${encoded[i]}&view=text",guarded[0])
   assertEquals(term,guarded[1])
   if(i<3){
    val vendored=fixture(term,i,true)
    assertEquals(guarded.drop(2),vendored.drop(2))
    if(i==0)assertEquals(guarded[1],vendored[1])
    Log.i("LeafQueryParity","PARITY_CASE=$i guarded=${guarded[0]} vendored=${vendored[0]} sameKeyword=${guarded[1]==vendored[1]} sameContent=true")
   }else Log.i("LeafQueryParity","PARITY_GUARD intact=true")
  }
 }
 private suspend fun fixture(term:String,i:Int,official:Boolean):List<String> {
  val raw="""{"bookSourceName":"Owned reference control","bookSourceUrl":"https://catalog.example.invalid/#fixture-$i-$official",
    "searchUrl":"/search?q={{key}}&view=text",
    "ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
    "ruleBookInfo":{"name":"h1@text","tocUrl":"a.toc@href"},
    "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},
    "ruleContent":{"content":"#body@text"}}"""
  val d=LegadoRules.review(raw,true).accepted.single()
  val steps=mutableListOf<String>()
  var query=""
  var keyword=""
  val wire=WireTransport { uri,method,headers,body,_ ->
   assertEquals("https",uri.scheme);assertEquals("catalog.example.invalid",uri.host)
   assertEquals("GET",method);assertNull(uri.rawFragment);assertNull(body)
   assertTrue(headers.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
   steps.add(uri.rawPath)
   val html=when(uri.rawPath){
    "/search" -> {
     query=uri.rawQuery;val parts=query.split('&');assertEquals(2,parts.size);assertEquals("view=text",parts[1])
     keyword=URLDecoder.decode(parts[0].substringAfter("q="),"UTF-8")
     "<div class=row><a href='/book'>Owned reference story</a></div>"
    }
    "/book" -> "<h1>Owned reference story</h1><a class=toc href='/toc'>Table of contents</a>"
    "/toc" -> "<a class=chapter href='/chapter-1'>First chapter</a>"
    "/chapter-1" -> "<div id=body>Owned reference paragraph used for the same-chapter test.</div>"
    else -> error("Unexpected fixture path")
   }
   WireResponse(200,html.toByteArray(),"text/html; charset=utf-8",uri.toString())
  }
  val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
  val conn=object:ConnectionState {override val online=true;override val wifi=true}
  val provider=OfficialWebBookSource(app,d,conn,wire,anonymousGetOnly=!official,engineFactory={ rules,requests ->
   AndroidWebBookRuntime(app,rules,requests,officialRequests=official,allowCompiledPrograms=false)
  })
  var stage="search"
  try{
   val book=provider.browse(term,null).items.single()
   stage="details";assertEquals(book.id,provider.details(book).id)
   stage="toc";val entry=provider.chapters(book.id).single()
   stage="body";val body=provider.chapter(book.id,entry.id).text
   assertEquals("Owned reference story",book.title);assertEquals("First chapter",entry.title)
   assertTrue(body.contains("Owned reference paragraph"))
   assertEquals(listOf("/search","/book","/toc","/chapter-1"),steps)
   return listOf(query,keyword,book.title,entry.title,body)
  }catch(e:Exception){
   Log.e("LeafQueryParity","PARITY_FAILURE case=$i official=$official stage=$stage wireStages=$steps cause=${e.javaClass.simpleName}",e)
   throw e
  }finally{provider.close()}
 }
}
