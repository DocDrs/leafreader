package app.leafreader

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import kotlinx.coroutines.*
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoCompatibilityTest {
 private val app:Application=ApplicationProvider.getApplicationContext()
 private fun rules():JSONObject=JSONObject().put("bookSourceName","自写兼容规则").put("bookSourceUrl","https://fixture.invalid/").put("searchUrl","search?q={{key}}")
  .put("ruleSearch",JSONObject().put("bookList","class.books@tag.a").put("name","text").put("bookUrl","href"))
  .put("ruleBookInfo",JSONObject().put("name","tag.h1@text").put("tocUrl","class.toc@href"))
  .put("ruleToc",JSONObject().put("chapterList","class.chapters@tag.a").put("chapterName","text").put("chapterUrl","href").put("nextTocUrl","class.more@href"))
  .put("ruleContent",JSONObject().put("content","id.body@html").put("nextContentUrl","class.next@href").put("replaceRegex","广告\\s*[0-9]+##"))
 private class Wire:WireTransport {
  val calls=mutableListOf<String>();var secondStatus=200;var tocNext="toc/2";var contentNext="c/1b"
  override suspend fun execute(u:java.net.URI,m:String,h:Map<String,String>,b:ByteArray?,cap:Int):WireResponse {
   assertEquals("fixture.invalid",u.host);assertEquals("GET",m);assertNull(b);assertTrue(h.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
   calls+=u.toString()
   val body=when(u.path){
    "/search"->{assertEquals("中文 + 测试",java.net.URLDecoder.decode(u.rawQuery.substringAfter('='),"UTF-8"));"<div class='books'><a href='book'>自写分页书</a></div>"}
    "/book"->"<h1>自写分页书</h1><a class='toc' href='toc/1'>目录</a>"
    "/toc/1"->"<div class='chapters'><a href='../c/1'>第一章</a></div><a class='more' href='${if(tocNext.startsWith("https:"))tocNext else "../$tocNext"}'>更多</a>"
    "/toc/2"->"<div class='chapters'><a href='../c/2'>第二章</a></div>"
    "/c/1"->"<div id='body'><p>第一部分。广告 123</p><script>neverRun()</script></div><a class='next' href='../$contentNext'>下一页</a>"
    "/c/1b"->{if(secondStatus!=200)return WireResponse(secondStatus,byteArrayOf());"<div id='body'><p>第二部分。</p></div>"}
    "/c/2"->"<div id='body'><p>第二章正文。</p></div>"
    else->return WireResponse(404,byteArrayOf())
   };return WireResponse(200,body.toByteArray())
  }
 }
 @Test fun multiPageSearchDetailsDirectoryContentAndColdOfflineUseNoCredentials()=runBlocking {
  val d=LegadoRules.parse(rules().toString(),true).single();val wire=Wire();val source=LegadoSource(app,d,AlwaysOnline,wire)
  val b=source.browse("中文 + 测试").items.single();assertEquals(b.id,source.details(b).id);val refs=source.chapters(b.id);assertEquals(listOf("第一章","第二章"),refs.map{it.title})
  val c=source.chapter(b.id,refs[0].id);assertTrue(c.text.contains("第一部分")&&c.text.contains("第二部分"));assertFalse(c.text.contains("广告")||c.text.contains("neverRun"));assertEquals("可离线读",source.chapterStatus(b.id,c.id))
  ReadingStore(app,d.id).save(b.id,c.id,7);source.download(b.id);assertTrue(source.status(b.id).complete)
  val count=wire.calls.size;val offline=object:ConnectionState{override val online=false;override val wifi=false}
  val cold=LegadoSource(app,d,offline,WireTransport{_,_,_,_,_->error("No offline HTTP")});assertEquals(refs,cold.chapters(b.id));assertEquals(c,cold.chapter(b.id,c.id));assertEquals(7,ReadingStore(app,d.id).position(b.id)!!.offset);assertEquals(count,wire.calls.size)
 }
 @Test fun failedFinalPageCannotPublishPartialChapterOrCorruptOldProgress()=runBlocking {
  val d=LegadoRules.parse(rules().toString(),true).single();val w=Wire();val s=LegadoSource(app,d,AlwaysOnline,w);val b=s.browse("中文 + 测试").items.single();val refs=s.chapters(b.id)
  ReadingStore(app,d.id).save(b.id,refs[1].id,17);w.secondStatus=401
  val e=runCatching{s.chapter(b.id,refs[0].id)}.exceptionOrNull()as SourceProblem;assertEquals("LG_AUTH",e.diagnostic);assertEquals(0,s.status(b.id).saved);assertEquals(17,ReadingStore(app,d.id).position(b.id)!!.offset)
  w.secondStatus=200;assertTrue(s.chapter(b.id,refs[0].id).text.contains("第二部分"))
 }
 @Test fun crossOriginAndCyclicPaginationAbortWithoutSavingIncompleteTocOrChapter()=runBlocking {
  for(next in listOf("toc/1","https://other.invalid/page")){
   val d=LegadoRules.parse(rules().put("bookSourceName",next.hashCode().toString()).toString(),true).single();val w=Wire().apply{tocNext=next};val s=LegadoSource(app,d,AlwaysOnline,w);val b=s.browse("中文 + 测试").items.single();assertTrue(runCatching{s.chapters(b.id)}.exceptionOrNull()is SourceProblem);assertEquals(0,s.status(b.id).saved);assertFalse(w.calls.any{java.net.URI(it).host=="other.invalid"})
  }
  val d=LegadoRules.parse(rules().toString(),true).single();val w=Wire().apply{contentNext="c/2"};val s=LegadoSource(app,d,AlwaysOnline,w);val b=s.browse("中文 + 测试").items.single();val ref=s.chapters(b.id)[0];val first=s.chapter(b.id,ref.id);assertTrue(first.text.contains("第一部分"));assertFalse(first.text.contains("第二部分"));assertEquals(1,s.status(b.id).saved);assertFalse(w.calls.any{java.net.URI(it).path=="/c/2"})
 }
 @Test fun legacySelectorsIndicesFallbackTextNodesAndSafeCleaningAreExplicit() {
  val doc=BasicRule.document("<div class='box'><p>甲<b>中</b>乙</p><p>第二</p><p>第三</p></div>")
  assertEquals("第二",BasicRule.value(doc,"class.box@tag.p.1@text"));assertEquals("第三",BasicRule.value(doc,"class.box@tag.p.-1@text"));assertEquals("甲中乙\n第三",BasicRule.value(doc,"class.box@tag.p!1@text"));assertEquals("第三\n第二\n甲中乙",BasicRule.value(doc,"class.box@tag.p[-1:0]@text"))
  assertEquals("甲中乙\n第三",BasicRule.value(doc,"class.box@tag.p.0:2@text"));assertEquals("甲中乙\n第二\n第三",BasicRule.value(doc,"class.box@tag.p[0:2]@text"))
  assertEquals("甲\n乙",BasicRule.value(doc,"class.box@tag.p.0@textNodes"));assertEquals("第二",BasicRule.value(doc,".absent@text||class.box@tag.p.1@text"));assertEquals("简体",BasicRule.value(BasicRule.document("<p>繁體</p>"),"p@text##繁體##简体"))
  assertEquals("aaaa",SafeClean.apply("aaaa","(aa)##$1"));assertEquals("",SafeClean.apply("a".repeat(100000),"(a+)+##"))
  for(r in listOf("(?<=a)b##","(a)\\1##","a##@js:run()"))assertTrue(runCatching{SafeClean.validate(r,"field")}.isFailure)
 }
 @Test fun dormantExploreAndPresentationMetadataAreDiscardedWithoutChangingOldId() {
  val base=rules();val old=LegadoRules.parse(base.toString(),true).single()
  val extra=JSONObject(base.toString()).put("ruleExplore",JSONObject().put("bookList","@js:neverRun()")).put("exploreUrl","@js:neverRun()").put("enabledCookieJar",true).put("jsLib","neverRun()")
  extra.getJSONObject("ruleSearch").put("kind","@js:unused()").put("checkKeyWord","测试")
  val new=LegadoRules.parse(extra.toString(),true).single();assertEquals(old.id,new.id);assertEquals(old.json,new.json);assertFalse(new.json.contains("neverRun"))
  val credential=JSONObject(base.toString()).put("header","{\"Cookie\":\"not-a-real-secret\"}");val bad=LegadoRules.review(credential.toString(),true);assertTrue(bad.accepted.isEmpty());assertTrue(bad.rejected.single().reason.contains("header"));assertFalse(bad.rejected.single().reason.contains("not-a-real-secret"))
 }
 @Test fun damagedLargeCollectionRecoversWholeRowsAndReportsIndependentFailures() {
  val rows=(1..160).map{rules().put("bookSourceName","源$it")};val broken="["+rows[0].toString()+",{\"bookSourceName\":\"破损\",\"broken\":\"\n,"+rows.drop(1).joinToString(",")+"]"
  val report=LegadoRules.review(broken,true);assertEquals(160,report.accepted.size);assertTrue(report.recovered);assertTrue(report.rejected.isNotEmpty());assertEquals(0,report.duplicates)
  val bad=rules().put("bookSourceName","不执行脚本");bad.getJSONObject("ruleSearch").put("bookList","@js:neverRun()");bad.getJSONObject("ruleContent").put("content","@js:neverRun()")
  val mixed=LegadoRules.review(JSONArray().put(rows[0]).put(bad).put(rows[0]).toString(),true);assertEquals(1,mixed.accepted.size);assertEquals(1,mixed.duplicates);assertTrue(mixed.rejected.single().reason.contains("ruleSearch.bookList")&&mixed.rejected.single().reason.contains("ruleContent.content"))
  assertTrue(LegadoSources(app).save(report.accepted));assertEquals(160,LegadoSources(app).all().size)
 }
 @Test fun exactV1CanonicalDefinitionStillHasSameIdentityAndCanReadPersistedCopies() {
  // This canonical v1 plan is kept verbatim, not regenerated from renamed fields.
  val json="""{"bookSourceName":"旧版","bookSourceUrl":"https://fixture.invalid/","ruleBookInfo":{},"ruleContent":{"content":"#body@html"},"ruleSearch":{"bookList":".book","bookUrl":"a@href","name":"a@text"},"ruleToc":{"chapterList":".chapter","chapterName":"@text","chapterUrl":"@href"},"searchUrl":"/search?q={{key}}"}"""
  fun v1(j:JSONObject):String=j.keys().asSequence().toList().sorted().joinToString(",","{","}"){k->JSONObject.quote(k)+":"+when(val v=j.get(k)){is JSONObject->v1(v);else->JSONObject.quote(v.toString())}}
  val old=LegadoDefinition(v1(JSONObject(json)),true);val next=LegadoRules.parse(old.json,true).single();assertEquals(old.id,next.id);assertEquals(old.json,next.json)
  ReadingStore(app,old.id).save("lg:"+"1".repeat(64),"old-chapter",99);assertTrue(LegadoSources(app).save(listOf(next)));assertEquals(99,ReadingStore(app,LegadoSources(app).all().single().id).position("lg:"+"1".repeat(64))!!.offset)
 }
 @Test fun repeatedAncestorExtractionAndSelectorFanOutStopBeforeUnboundedOutput() {
  val large=BasicRule.document("<div class='outer'>"+"<div>".repeat(40)+"字".repeat(40000)+"</div>".repeat(40)+"</div>")
  assertEquals("LG_SIZE",(runCatching{BasicRule.value(large,"tag.div@text")}.exceptionOrNull()as SourceProblem).diagnostic)
  val many=BasicRule.document("<main>"+"<div class='box'><a>自写</a></div>".repeat(2100)+"</main>")
  assertEquals("LG_SIZE",(runCatching{BasicRule.nodes(many,"class.box@tag.a")}.exceptionOrNull()as SourceProblem).diagnostic)
 }

 @Test fun queryOnlyContentPaginationRetainsTheCurrentResourcePath()=runBlocking {
  val d=LegadoRules.parse(rules().toString(),true).single();val fallback=Wire();val seen=mutableListOf<String>()
  val s=LegadoSource(app,d,AlwaysOnline,WireTransport{u,m,h,b,cap->seen+=u.toString();if(u.path=="/c/1")WireResponse(200,(if(u.rawQuery==null)"<div id='body'>第一页。</div><a class='next' href='?part=2'>下页</a>"else if(u.rawQuery=="part=2")"<div id='body'>查询分页第二页。</div>"else error("Unexpected query")).toByteArray())else fallback.execute(u,m,h,b,cap)})
  val book=s.browse("中文 + 测试").items.single();val c=s.chapter(book.id,s.chapters(book.id)[0].id);assertTrue(c.text.contains("第一页")&&c.text.contains("查询分页第二页"));assertTrue(seen.contains("https://fixture.invalid/c/1?part=2"));assertFalse(seen.any{it.contains("/c/?")})
 }

}
