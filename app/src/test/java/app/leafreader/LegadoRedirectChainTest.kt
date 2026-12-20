package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.AlwaysOnline
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoRedirectChainTest {
 private val app:Application=ApplicationProvider.getApplicationContext()
 @Test fun redirectedSingleDetailReusesHtmlTocRelativeFinalBaseAndStopsBeforeNextChapterThenCleansJoinedText()=runBlocking {
  val base="https://redirect-fixture.invalid/";val final=base+"library/book/one";val calls=mutableListOf<String>()
  val rules=JSONObject().put("bookSourceName","自写串接源").put("bookSourceUrl",base).put("bookUrlPattern","https://redirect-fixture\\.invalid/library/book/[a-z]+")
   .put("searchUrl","search?q={{key}}").put("ruleSearch",JSONObject().put("bookList",".unused").put("name","b@text").put("bookUrl","a@href"))
   .put("ruleBookInfo",JSONObject().put("name","h1@text").put("author",".author@text"))
   .put("ruleToc",JSONObject().put("chapterList",".toc a").put("chapterName","@text").put("chapterUrl","@href"))
   .put("ruleContent",JSONObject().put("content","#body@html").put("nextContentUrl",".next@href").put("replaceRegex","跨页\\s*广告##"))
  val wire=WireTransport{u,_,headers,_,_->assertTrue(headers.keys.none{it.equals("Authorization",true)||it.equals("Cookie",true)});calls+=u.path+(u.rawQuery?.let{"?$it"}?:"");when(u.path){
   "/search"->WireResponse(200,"<h1>串接自写书</h1><span class='author'>自写作者</span><div class='toc'><a href='../chapter/1'>第一章</a><a href='../chapter/2'>第二章</a></div>".toByteArray(),"text/html",final)
   "/library/chapter/1"->WireResponse(200,(if(u.rawQuery=="p=2")"<div id='body'><p>广告乙</p><script>neverExecute()</script></div><a class='next' href='2'>下一章</a>"else"<div id='body'><p>甲跨页</p></div><a class='next' href='?p=2'>后页</a>").toByteArray(),"text/html",u.toString())
   else->error("No second detail/TOC or next chapter request is permitted")
  }}
  val d=LegadoRules.parse(rules.toString(),true).single();val s=LegadoSource(app,d,AlwaysOnline,wire);val b=s.browse("自写 + 内容").items.single();assertEquals("串接自写书",b.title);assertEquals("自写作者",b.author);assertEquals(1,calls.size);assertEquals(b,s.details(b));assertEquals(1,calls.size)
  val refs=s.chapters(b.id);assertEquals(listOf("第一章","第二章"),refs.map{it.title});assertEquals(1,calls.size);val chapter=s.chapter(b.id,refs[0].id);assertTrue(chapter.text.contains("甲乙"));assertFalse(chapter.text.contains("跨页"));assertFalse(chapter.text.contains("广告"));assertFalse(chapter.text.contains("neverExecute"));assertEquals(listOf("/search?q=%E8%87%AA%E5%86%99%20%2B%20%E5%86%85%E5%AE%B9","/library/chapter/1","/library/chapter/1?p=2"),calls)
  assertEquals(1,s.status(b.id).saved);assertEquals(refs,s.chapters(b.id))
 }
 @Test fun finalResponseLocationCannotRelaxOriginOrCredentialRules()=runBlocking {
  for(final in listOf("https://other.invalid/book","https://user:password@scope.invalid/book")){
   val f=DeclarativeStateFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();val s=LegadoSource(app,d,AlwaysOnline,WireTransport{_,_,_,_,_->WireResponse(200,"{}".toByteArray(),"application/json",final)});assertTrue(runCatching{s.browse("自写")}.isFailure)
  }
 }
 @Test fun realLoopbackTransportReportsTheValidatedFinalLocationWithoutCredentials()=runBlocking {
  val server=okhttp3.mockwebserver.MockWebServer();server.start();try{server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(302).setHeader("Location","/library/book/one"));server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("<h1>自写书</h1>"));val scope=CatalogOrigin(server.url("/").toString());val http=LegadoHttp(scope,true);val reply=http.execute(scope.resolve("search?q=self"),"GET",emptyMap(),null,524288);assertEquals(server.url("/library/book/one").toString(),reply.finalUrl);assertEquals(200,reply.status);repeat(2){val request=server.takeRequest();assertNull(request.getHeader("Authorization"));assertTrue(request.getHeader("Cookie").isNullOrEmpty())}}finally{server.shutdown()}
 }

}
