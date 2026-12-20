package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.AlwaysOnline
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class DeclarativeStateTest {
 private val app:Application=ApplicationProvider.getApplicationContext()
 @Test fun scopedSearchDetailInitTocBodyPaginationAndOfflineKeepExactIdentityAndProgress()=runBlocking {
  val f=DeclarativeStateFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();val source=LegadoSource(app,d,AlwaysOnline,f.wire);val books=source.browse("中文 + 测试").items;assertEquals(2,books.size);assertEquals(listOf("甲资料","乙资料"),books.map{it.author});assertTrue(f.calls.first().contains("%2B"))
  val a=source.details(books[0]);val b=source.details(books[1]);assertEquals("甲资料",a.description);assertEquals("乙资料",b.description)
  val refs=source.chapters(a.id);assertEquals(listOf("第一章","第二章"),refs.map{it.title});assertTrue(f.calls.contains("/catalog/books/one?contents=1"));assertTrue(f.calls.contains("/catalog/books/one?contents=2"))
  val c=source.chapter(a.id,refs[0].id);assertTrue(c.text.startsWith("一: "));assertTrue(c.text.contains("自写第二分页"));assertEquals("二: 自写第二章",source.chapter(a.id,refs[1].id).text);assertTrue(f.calls.contains("/catalog/chapter/1?page=2"));source.download(a.id);assertTrue(source.status(a.id).complete)
  ReadingStore(app,d.id).save(a.id,c.id,87);val before=f.calls.size;f.offline=true;val cold=LegadoSource(app,LegadoRules.parse(d.json,true).single(),object:app.leafreader.offline.ConnectionState{override val online=false;override val wifi=false},f.wire);assertEquals(c,cold.chapter(a.id,c.id));assertEquals(87,ReadingStore(app,d.id).position(a.id)!!.offset);assertEquals(refs,cold.chapters(a.id));assertEquals(before,f.calls.size);assertEquals(d.id,LegadoRules.parse(d.json,true).single().id)
 }
 @Test fun failedTocDoesNotCommitPartialVariablesOrDirectoryAndRetryIsClean()=runBlocking {
  val f=DeclarativeStateFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();val s=LegadoSource(app,d,AlwaysOnline,f.wire);val b=s.browse("自写").items.first();s.details(b);val root=File(app.noBackupFilesDir,"legado-text-v1/${d.id}/${b.id.substringAfter(':')}");val before=File(root,"metadata.json").readBytes();f.failSecondToc=true;assertEquals("LG_HTTP_500",(runCatching{s.chapters(b.id)}.exceptionOrNull()as SourceProblem).diagnostic);assertFalse(File(root,"toc.json").exists());assertArrayEquals(before,File(root,"metadata.json").readBytes());f.failSecondToc=false;assertEquals(2,s.chapters(b.id).size)
 }
 @Test fun variablesAreBoundedDataNotCodeOrAnImplicitGlobal(){
  val vars=DeclarativeState.Variables();val p=DeclarativeState.Page(BasicRule.document("{\"route\":\"../toc\",\"name\":\"自写\"}"),vars,"https://self.invalid/book","https://self.invalid/")
  assertEquals("自写",p.value("@put:{route:'$.route'}$.name"));assertEquals("../toc",p.value("@get:{route}"));assertEquals("literal ../toc",p.value("literal @get:{route}"));assertEquals("",p.value("@get:{missing}"));assertEquals("",DeclarativeState.Variables().get("route"))
  val child=vars.forkChapter("第一章");child.put("route","");assertEquals("../toc",child.get("route"));assertEquals("第一章",child.get("title"));child.put("route","child");assertEquals("../toc",vars.get("route"))
  for(rule in listOf("@put:{x:java.ajax('x')}$.name","@put:{x:'@get:{route}'}$.name","@put:{x:'$.route',x:'$.name'}$.name","@get:{x}@js:result","@put:{constructor:'$.name'}$.name","@put:{x:'$.name'}"))assertTrue(runCatching{DeclarativeState.validate(rule,"self")}.isFailure)
  assertTrue(runCatching{vars.put("x","x".repeat(4097))}.isFailure);assertTrue(runCatching{vars.put("x","\uD800")}.isFailure);assertFalse(vars.snapshot().has("x"))
 }
 @Test fun jsonFallbackStillRejectsMalformedResponseAndLegacyNoFallbackMissingField(){
  val doc=BasicRule.document("{\"items\":[{\"name\":\"自写\"}]}");assertEquals(1,BasicRule.nodes(doc,"$.absent||$.items[*]",true).size);assertTrue(runCatching{BasicRule.nodes(doc,"$.absent",true)}.isFailure);assertTrue(runCatching{BasicRule.document("{broken")}.isFailure);assertEquals("LG_RESPONSE",(runCatching{BasicRule.nodes(BasicRule.document("<p>非 JSON 响应</p>"),"$.absent||$.items[*]",true)}.exceptionOrNull()as SourceProblem).diagnostic)
  assertEquals("甲\n乙",BasicRule.value(BasicRule.document("<b>甲</b><i>乙</i>"),"b@text&&i@text"));assertEquals("乙",BasicRule.value(BasicRule.document("<i>乙</i>"),"b@text||i@text"))
 }
 @Test fun corruptedChapterStateIsNotTrustedAndOldTocVersionKeysStayUnchanged()=runBlocking {
  val f=DeclarativeStateFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();val s=LegadoSource(app,d,AlwaysOnline,f.wire);val b=s.browse("自写").items.first();val refs=s.chapters(b.id);val path=File(app.noBackupFilesDir,"legado-text-v1/${d.id}/${b.id.substringAfter(':')}/toc.json");val j=JSONObject(path.readText());val rows=j.getJSONArray("chapters");val expected=digest((0 until rows.length()).joinToString("|"){val r=rows.getJSONObject(it);JSONObject().put("title",r.getString("title")).put("url",r.getString("url")).toString()});assertEquals(expected,j.getString("version"));rows.getJSONObject(0).getJSONObject("ruleVariables").put("hint","bad");path.writeText(j.toString());val count=f.calls.size;assertEquals("LG_CACHE",(runCatching{s.chapter(b.id,refs[0].id)}.exceptionOrNull()as SourceProblem).diagnostic);assertEquals(count,f.calls.size)
 }
 @Test fun chapterVariableExpansionCannotPublishAnOversizedTocAndSmallerRetryWorks()=runBlocking {
  val f=DeclarativeStateFixture();val r=JSONObject(f.rules.toString()).put("bookSourceName","自写容量夹具");r.getJSONObject("ruleToc").put("chapterName","@put:{"+(0..7).joinToString(","){"v$it:'$.blob'"}+"}$.title").put("chapterUrl","$.url").put("nextTocUrl","");var total=40
  val wire=WireTransport{u,m,h,b,cap->if(u.rawQuery?.startsWith("contents=")==true){val a=JSONArray();repeat(total){a.put(JSONObject().put("title","第${it}章").put("url","../chapter/$it").put("blob","x".repeat(3900)))};WireResponse(200,JSONObject().put("chapters",a).toString().toByteArray(),"application/json")}else f.wire.execute(u,m,h,b,cap)}
  val d=LegadoRules.parse(r.toString(),true).single();val source=LegadoSource(app,d,AlwaysOnline,wire);val book=source.browse("自写").items.first();assertEquals("LG_SIZE",(runCatching{source.chapters(book.id)}.exceptionOrNull()as SourceProblem).diagnostic);val path=File(app.noBackupFilesDir,"legado-text-v1/${d.id}/${book.id.substringAfter(':')}/toc.json");assertFalse(path.exists());total=10;assertEquals(10,source.chapters(book.id).size);assertTrue(path.length()<1024*1024);assertEquals(10,source.chapters(book.id).size)
 }

}
