package app.leafreader

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import io.legado.app.model.analyzeRule.PinnedSelectors
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class GplNativeCompatibilityTest {
 @Test fun pinnedXpathHtmlSerializesOnlySelectedDomAndKeepsSelfClosingAnchorText(){
  val raw="<div id=body>甲<a/>正文<br>乙<a />尾</div><p>不应混入</p>"
  val rule="//div[@id='body']/html()";val doc=GplRule.document(raw)
  GplRule.validate(rule,"content")
  assertEquals(PinnedSelectors.strings(doc,rule).joinToString("\n"),GplRule.value(doc,rule))
  val body=GplRule.content(doc,rule);assertTrue(body.contains("正文")&&body.contains("乙")&&body.contains("尾"));assertFalse(body.contains("不应混入"))
  // No extension was added to the W3C-only legacy evaluator or the element-list grammar.
  assertTrue(runCatching{BasicRule.validate(rule,"content")}.isFailure)
  for(r in listOf("//div/java()","//div/document('file:///not-real')","//div/html()/text()","//div/html()"))assertTrue(runCatching{GplRule.validate(r,"list",true)}.isFailure)
 }
 @Test fun listAttributeRegexReusesPinnedDomWithBoundedRe2RatherThanJavaRegex(){
  val doc=GplRule.document("<a href='/read/9/1'>甲</a><a href='/other'>跳过</a><a href='/read/9/2'>乙</a>")
  val rule="a[href~=/read/\\d+/\\d]";GplRule.validate(rule,"chapterList",true)
  val actual=GplRule.nodes(doc,rule).map{GplRule.value(it,"href")}
  val expected=PinnedSelectors.elements(doc,rule).map{PinnedSelectors.strings(it,"href").single()}
  assertEquals(listOf("/read/9/1","/read/9/2"),actual);assertEquals(expected,actual)
  for(r in listOf("a[href~=(?<=read)]","a[href~=(a)\\1]","div[x~=a] a","a[href~=/read/]@href","a[href~=/read/]@text"))assertTrue(r,runCatching{GplRule.validate(r,"chapterList",true)}.isFailure)
 }
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 private fun definition():LegadoDefinition=LegadoRules.parse(JSONObject().put("bookSourceName","自写空行测试").put("bookSourceUrl","https://self-fixture.invalid/").put("searchUrl","/search?q={{key}}")
  .put("ruleSearch",JSONObject().put("bookList",".item").put("name","a@text").put("bookUrl","a@href"))
  .put("ruleBookInfo",JSONObject()).put("ruleToc",JSONObject().put("chapterList","a.chapter").put("chapterName","text").put("chapterUrl","href"))
  .put("ruleContent",JSONObject().put("content","#body@html")).toString(),true).single()
 private val online=object:ConnectionState{override val online=true;override val wifi=true}
 @Test fun anonymousSearchSkipsNamelessRowsButDoesNotHideMissingLinksOrAuthorizationErrors()=runBlocking {
  val d=definition();var status=200;var body="<div class=item>装饰行</div><div class=item><a href='/book'>有效书</a></div>"
  val source=LegadoSource(app,d,online,WireTransport{_,_,_,_,_->WireResponse(status,body.toByteArray(),"text/html")})
  val store=ReadingStore(app,d.id);store.save("previous","previous-chapter",137)
  assertEquals(listOf("有效书"),source.browse("自写",null).items.map{it.title})
  body="<div class=item>空行</div>";assertTrue(source.browse("自写",null).items.isEmpty())
  body="<div class=item><a>有效书但没链接</a></div>";assertEquals("LG_FIELDS",(runCatching{source.browse("自写",null)}.exceptionOrNull()as SourceProblem).diagnostic)
  status=401;assertEquals("LG_AUTH",(runCatching{source.browse("自写",null)}.exceptionOrNull()as SourceProblem).diagnostic)
  assertEquals(137,store.position("previous")!!.offset);source.close()
 }
 @Test fun emptyAdvertisementAndDuplicateAbsoluteUrlKeepFirstMetadataAndGenuineFailuresStayErrors()=runBlocking {
  val f=JSONObject(javaClass.classLoader!!.getResourceAsStream("phase20-duplicate-search.json")!!.use{it.readBytes().toString(Charsets.UTF_8)})
  val d=LegadoRules.parse(f.getJSONObject("definition").toString(),true).single();var body=f.getString("body");var broken=false
  val source=LegadoSource(app,d,online,WireTransport{_,_,_,_,_->if(broken)throw java.io.IOException("self-authored failure");WireResponse(200,body.toByteArray(),"text/html")})
  val store=ReadingStore(app,d.id);store.save("previous","previous-chapter",137)
  val book=source.browse("自写",null).items.single();assertEquals("自写首本",book.title);assertEquals("首位作者",book.author)
  assertEquals(book,source.browse("自写",null).items.single())
  body="{";assertEquals("LG_JSON",(runCatching{source.browse("自写",null)}.exceptionOrNull()as SourceProblem).diagnostic)
  broken=true;assertEquals("LG_NETWORK",(runCatching{source.browse("自写",null)}.exceptionOrNull()as SourceProblem).diagnostic)
  assertEquals(137,store.position("previous")!!.offset);source.close()
 }
}
