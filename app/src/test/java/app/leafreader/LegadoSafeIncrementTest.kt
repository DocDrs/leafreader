package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import okhttp3.mockwebserver.*
import java.net.InetAddress
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoSafeIncrementTest {
 private val app:Application=ApplicationProvider.getApplicationContext()
 @Test fun optionalJsIsNotExecutedOrStoredAndCoreStillReadsOriginalParagraphs()=runBlocking {
  val f=LegadoFixtures();try{val j=f.rules();j.getJSONObject("ruleBookInfo").put("intro","@js:java.ajax('https://not-accessed.invalid')");j.getJSONObject("ruleSearch").put("coverUrl","@js:device.readSecret()")
   val r=LegadoRules.review(j.toString(),true);assertEquals(1,r.accepted.size);assertEquals(1,r.warnings.size);val d=r.accepted.single();assertEquals(2,d.warnings.size);assertFalse(d.json.contains("ajax")||d.json.contains("readSecret"))
   val source=LegadoSource(app,d,AlwaysOnline,LegadoHttp(CatalogOrigin(d.origin),true));val b=source.browse("自写").items.single();val refs=source.chapters(b.id);assertTrue(source.chapter(b.id,refs[0].id).text.contains("段落保持独立"));assertTrue(f.calls.none{it.contains("not-accessed")});assertNotNull(source.thumbnail(b.id))
   j.getJSONObject("ruleContent").put("content","@js:java.ajax('blocked')");assertTrue(LegadoRules.review(j.toString(),true).accepted.isEmpty())
  }finally{f.server.shutdown()}
 }
 @Test fun quotedKeysRootArraysNegativeIndicesAndSlicesReallySelectData() {
  val d=BasicRule.document("""{"data.items":[{"name":"甲"},{"name":"乙"},{"name":"丙"}]}""")
  assertEquals("乙\n丙",BasicRule.value(d,"$['data.items'][1:3].name"));assertEquals("丙",BasicRule.value(d,"$['data.items'][-1].name"));assertEquals(3,BasicRule.nodes(d,"$['data.items']",true).size)
  assertEquals("乙\n甲",BasicRule.value(d,"$['data.items'][1,0].name"));assertEquals(2,BasicRule.nodes(BasicRule.document("[{},{}]"),"$[*]",true).size)
  for(rule in listOf("$[?(@.secret.eval())]","$['x'].__proto__.constructor()"))assertTrue(runCatching{BasicRule.validate(rule,"field")}.isFailure)
 }
 @Test fun xpathListsAttributesAndNativeParagraphsUseOnlyTheProvidedDom() {
  val d=BasicRule.document("<div class='books'><a href='/one'><b>甲</b></a><a href='/two'>乙</a></div><div id='body'><p>段一。</p><p>段二。</p><script>neverRun()</script></div>")
  val n=BasicRule.nodes(d,"//div[@class='books']/a");assertEquals(2,n.size);assertEquals("/one",BasicRule.value(n[0],"./@href"));assertEquals("甲",BasicRule.value(n[0],".//b/text()"));assertTrue(BasicRule.content(d,"//div[@id='body']").contains("段二"));assertFalse(BasicRule.content(d,"//div[@id='body']").contains("neverRun"))
  for(x in listOf("//a[document('file:///etc/passwd')]","//a[java:read()]","//a[count(//*)>0]"))assertTrue(runCatching{BasicRule.validate(x,"field")}.isFailure)
 }
 @Test fun postGbkSearchUsesRealControlledHttpAndColdCacheWorksWithoutAnyTransport()=runBlocking {
  val server=MockWebServer();server.start();val requests=mutableListOf<String>();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {assertNull(r.getHeader("Authorization"));assertTrue(r.getHeader("Cookie").isNullOrEmpty());requests+=r.path.orEmpty()
   val body=when(r.requestUrl!!.encodedPath){"/search"->{assertEquals("POST",r.method);val parsed=java.net.URLDecoder.decode(r.body.readUtf8(),"GBK");assertEquals("q=中文 + 测试&p=2",parsed);"<a class='book' href='/book'>自写请求书</a>"};"/book"->"<a class='chapter' href='/c1'>第一章</a><a class='nexttoc' href='/toc2'>更多</a>";"/toc2"->"<a class='chapter' href='/c2'>第二章</a>";"/c1"->"<div id='body'><p>分页一。</p></div><a class='next' href='?part=2'>下页</a>";"/c2"->"<div id='body'>第二章。</div>";else->error("Unexpected path")}
   val content=if(r.requestUrl!!.queryParameter("part")=="2")"<div id='body'><p>分页二。</p></div>"else body
   return MockResponse().setHeader("Content-Type","text/html; charset=GBK").setBody(okio.Buffer().write(content.toByteArray(charset("GBK"))))
  }}
  try{val raw=JSONObject().put("bookSourceName","自写 POST/GBK/XPath").put("bookSourceUrl",server.url("/").toString()).put("searchUrl","/search,{\"method\":\"POST\",\"charset\":\"GBK\",\"body\":\"q={{key}}&p={{page+1}}\"}")
   .put("ruleSearch",JSONObject().put("bookList","//a[@class='book']").put("name","text").put("bookUrl","href")).put("ruleBookInfo",JSONObject())
   .put("ruleToc",JSONObject().put("chapterList","//a[@class='chapter']").put("chapterName","text").put("chapterUrl","href").put("nextTocUrl",".nexttoc@href"))
   .put("ruleContent",JSONObject().put("content","//div[@id='body']").put("nextContentUrl",".next@href"))
   val def=LegadoRules.parse(raw.toString(),true).single();val s=LegadoSource(app,def,AlwaysOnline,LegadoHttp(CatalogOrigin(def.origin),true));val b=s.browse("中文 + 测试").items.single();val refs=s.chapters(b.id);assertEquals(2,refs.size);val c=s.chapter(b.id,refs[0].id);assertTrue(c.text.contains("分页一")&&c.text.contains("分页二"));ReadingStore(app,def.id).save(b.id,c.id,4);s.download(b.id);assertTrue(s.status(b.id).complete)
   val cold=LegadoSource(app,def,object:ConnectionState{override val online=false;override val wifi=false},WireTransport{_,_,_,_,_->error("Offline HTTP")});assertEquals(c,cold.chapter(b.id,c.id));assertEquals(4,ReadingStore(app,def.id).position(b.id)!!.offset)
  }finally{server.shutdown()}
 }
 @Test fun credentialsScriptsAndLocalTargetsAreNeverSilentlyEnabled()=runBlocking {
  val scope=CatalogOrigin("https://example.invalid/")
  for(t in listOf("/s?q={{java.readFile(key)}}","/s?q={{key}},{\"headers\":{\"Cookie\":\"secret\"}}","/s,{\"method\":\"POST\",\"body\":\"token=secret&q={{key}}\"}"))assertTrue(runCatching{LegadoRequest.plan(t,scope,"test",1)}.isFailure)
  for(ip in listOf("127.0.0.1","10.0.0.1","169.254.169.254","192.168.1.1","100.64.1.1","::1","fc00::1","fe80::1","::ffff:127.0.0.1","2002:7f00:1::"))assertFalse(ip,LegadoHttp.publicAddress(InetAddress.getByName(ip)))
  assertTrue(LegadoHttp.publicAddress(InetAddress.getByName("8.8.8.8")))
  val server=MockWebServer();server.start();try{val u=server.url("/").toUri();val e=runCatching{LegadoHttp(CatalogOrigin(u.toString())).execute(u,"GET",emptyMap(),null,4096)}.exceptionOrNull()as SourceProblem;assertEquals("LG_TARGET",e.diagnostic);assertEquals(0,server.requestCount)}finally{server.shutdown()}
 }
 @Test fun fragmentIdentityPreservesSeparateNamespacesAndOldStoredIds() {
  val f=LegadoFixtures();try{val plain=LegadoRules.parse(f.rules().toString(),true).single();val tagged=LegadoRules.parse(f.rules().put("bookSourceUrl",f.base+"#source-variant").toString(),true).single();assertEquals(plain.origin,tagged.origin);assertNotEquals(plain.id,tagged.id)
   ReadingStore(app,plain.id).save("book","chapter",137);assertTrue(LegadoSources(app).save(listOf(plain,tagged)));assertEquals(setOf(plain.id,tagged.id),LegadoSources(app).all().map{it.id}.toSet());assertEquals(137,ReadingStore(app,plain.id).position("book")!!.offset);assertNull(ReadingStore(app,tagged.id).position("book"))
  }finally{f.server.shutdown()}
 }
 @Test fun legacyDottedExclusionSelectsActualRowsRatherThanAnImpossibleTag() {
  val doc=BasicRule.document("<table><tbody><tr><td>表头</td></tr><tr><td>正文甲</td></tr><tr><td>正文乙</td></tr></tbody></table>")
  for(rule in listOf("tag.tbody.0@tag.tr.!0","tag.tbody.0@tag.tr!0")){
   val rows=BasicRule.nodes(doc,rule,true);assertEquals(2,rows.size);assertEquals("正文甲",BasicRule.value(rows[0],"tag.td.0@text"));assertEquals("正文乙",BasicRule.value(rows[1],"tag.td.0@text"))
  }
  assertEquals("表头\n正文甲",BasicRule.value(doc,"tag.tbody.0@tag.tr.!-1@text"))
 }
 @Test fun allBlockersStillIncludeSearchSyntaxWhenOriginIsInvalid() {
  val f=LegadoFixtures();try{val raw=f.rules().put("bookSourceUrl","not-a-network-origin").put("searchUrl","/search?q={{java.readFile(key)}}");val r=LegadoRules.review(raw.toString(),true);assertTrue(r.accepted.isEmpty());assertTrue(r.rejected.single().reason.contains("bookSourceUrl")&&r.rejected.single().reason.contains("searchUrl"))
   val huge="/search,{\"method\":\"POST\",\"body\":\"q="+"{{key}}".repeat(50)+"\"}";assertTrue(runCatching{LegadoRequest.plan(huge,CatalogOrigin("https://fixture.invalid/"),"中".repeat(200),1)}.isFailure)
  }finally{f.server.shutdown()}
 }

}
