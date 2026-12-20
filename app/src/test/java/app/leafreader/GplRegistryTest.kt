package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class GplRegistryTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 private fun source(f:GplRegistryFixture,d:LegadoDefinition=LegadoRules.parse(f.rules.toString(),true).single())=LegadoSource(app,d,object:ConnectionState{override val online get()=!f.offline;override val wifi get()=!f.offline},f.wire)
 @Test fun realRegistryRoundtripUsesPinnedCoreAcrossDetailReversedTocBodyPagesAndOfflineAnchor()=runBlocking {
  val f=GplRegistryFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();assertTrue(d.usesGplCore);assertTrue(LegadoSources(app).save(listOf(d)));val saved=LegadoSources(app).all().single();assertEquals(d.id,saved.id);assertEquals(d.json,saved.json)
  val s=source(f,saved);val b=s.browse("中文 + 测试",null).items.single();val refs=s.chapters(b.id);assertEquals(listOf("第一卷","第一章","第二章"),refs.map{it.title});val initial=s.initialReading(b.id,refs);assertEquals(refs[1].id,initial.chapter.id);assertTrue(initial.chapter.text.contains(f.text));assertTrue(initial.chapter.text.contains("自写后页正文"));assertFalse(initial.chapter.text.contains("广告"));assertFalse(f.calls.any{it.contains("c2")||it.contains(".leafreader-volume")})
  val store=ReadingStore(app,s.id);store.save(b.id,refs[1].id,137);s.download(b.id);assertTrue(s.status(b.id).complete);val count=f.calls.size;f.offline=true;val cold=source(f,LegadoSources(app).all().single());assertEquals(refs,cold.chapters(b.id));assertEquals(initial.chapter.text,cold.chapter(b.id,refs[1].id).text);assertEquals(137,ReadingStore(app,s.id).position(b.id)!!.offset);assertEquals(count,f.calls.size)
 }
 @Test fun singlePageMissingChapterUrlFallsBackToTheTocAndCachesWithStableIds()=runBlocking {
  val f=GplRegistryFixture();val j=JSONObject(f.rules.toString());j.put("ruleBookInfo",JSONObject());j.put("ruleToc",JSONObject().put("chapterList","h1").put("chapterName","text"));j.put("ruleContent",JSONObject().put("content","#body@html"));var calls=0
  val wire=WireTransport{u,_,_,_,_->calls++;WireResponse(200,(if(u.path.endsWith("search"))"<div class=item><b class=name>一页书</b><a href='book'>读</a></div>"else"<h1>单章</h1><div id=body>自写单页内容。</div>").toByteArray(),"text/html")}
  val d=LegadoRules.parse(j.toString(),true).single();val s=LegadoSource(app,d,object:ConnectionState{override val online=true;override val wifi=true},wire);val b=s.browse("自写",null).items.single();val refs=s.chapters(b.id);assertEquals(1,refs.size);val c=s.chapter(b.id,refs[0].id);assertTrue(c.text.contains("自写单页内容"));val n=calls;assertEquals(refs,s.chapters(b.id));assertEquals(c,s.chapter(b.id,c.id));assertEquals(n,calls)
 }
 @Test fun coreStillRejectsScriptsUnsafeAttributesAndWebviewUrlOptionsAndMixedImportKeepsValidSource(){
  val f=GplRegistryFixture();val script=JSONObject(f.rules.toString()).apply{getJSONObject("ruleContent").put("content","@js:java.ajax('/private')")};val browser=JSONObject(f.rules.toString()).apply{getJSONObject("ruleToc").put("chapterUrl","a@href##$##,{'webView':true}")};val report=LegadoRules.review(JSONArray().put(f.rules).put(script).put(browser).toString(),true);assertEquals(1,report.accepted.size);assertEquals(2,report.rejected.size);assertTrue(report.rejected.any{it.reason.contains("WebView")});assertTrue(f.calls.isEmpty())
  assertTrue(runCatching{GplRule.validate("div[x~=(a+)+] a@text","field")}.isFailure);assertTrue(runCatching{GplRule.validate("div:matches((a+)+)@text","field")}.isFailure);assertTrue(runCatching{GplRule.validate("div:not([x~=a])@text","field")}.isFailure)
 }
 @Test fun pinnedSourceHtmlSelfClosingAnchorsKeepBothCssAndXpathContentNonEmpty(){
  val html="<div id=body>前<a/>自写正文甲<br>自写正文乙<a />尾</div>";val standardBefore=org.jsoup.Jsoup.parse(html).outerHtml();val doc=GplRule.document(html);assertEquals(standardBefore,org.jsoup.Jsoup.parse(html).outerHtml());val css=GplRule.content(doc,"#body@html");val xpath=GplRule.content(doc,"//div[@id='body']");assertTrue(css.contains("自写正文甲")&&css.contains("自写正文乙"));assertTrue(xpath.contains("自写正文甲")&&xpath.contains("自写正文乙"));assertEquals(css,xpath)
 }
 @Test fun metadataCleanupIsReadOnlyBoundedAndUsesRawBookAuthorAndChapterStrings(){
  val vars=DeclarativeState.Variables(bookName="自写书名",chapterTitle="第二章",bookAuthor="自写作者")
  val page=DeclarativeState.Page(GplRule.document("<div id=body>自写书名 自写作者 第二章 正文保留。</div>"),vars,"https://gpl-fixture.invalid/","https://gpl-fixture.invalid/",true)
  val text=page.content("#body@html##{{book.name}}|{{book.author}}|{{title}}")
  assertTrue(text.contains("正文保留"));assertFalse(text.contains("自写书名"));assertFalse(text.contains("自写作者"));assertFalse(text.contains("第二章"))
  assertEquals("正文",GplRule.content(GplRule.document("<div id=body><b>广告</b><p>正文</p></div>"),"#body@html##<b>.*?</b>##").trim());
  assertEquals("正文",GplCleanup.apply("第二章正文","{{chapter.title}}##","书","作者","第二章"))
  assertTrue(runCatching{GplCleanup.validate("{{book.getClass()}}##","field")}.isFailure)
  assertTrue(runCatching{GplCleanup.apply("正文","{{title}}##","","","x".repeat(5000))}.isFailure)
 }
 @Test fun coreJsonContextKeepsImplicitKeysAndArrayListsThroughTheSameRegistry()=runBlocking {
  val raw=JSONObject().put("bookSourceName","自写JSON核心源").put("bookSourceUrl","https://gpl-fixture.invalid/").put("searchUrl","search?q={{key}}")
   .put("ruleSearch",JSONObject().put("bookList","items").put("name","title").put("bookUrl","url"))
   .put("ruleBookInfo",JSONObject()).put("ruleToc",JSONObject().put("chapterList","chapters").put("chapterName","name"))
   .put("ruleContent",JSONObject().put("content","text"))
  val d=LegadoRules.parse(raw.toString(),true).single();assertTrue(d.usesGplCore);assertTrue(LegadoSources(app).save(listOf(d)))
  var offline=false;var calls=0;val wire=WireTransport{u,_,_,_,_->check(!offline);calls++;WireResponse(200,(if(u.path.endsWith("search"))"{\"items\":[{\"title\":\"JSON书\",\"url\":\"book\"}]}"else"{\"chapters\":[{\"name\":\"唯一章\"}],\"text\":\"自写JSON正文。\"}").toByteArray(),"application/json")}
  val n=object:ConnectionState{override val online get()=!offline;override val wifi get()=!offline};val source=LegadoSource(app,d,n,wire);val book=source.browse("自写",null).items.single();val ref=source.chapters(book.id).single();val chapter=source.chapter(book.id,ref.id);assertEquals("自写JSON正文。",chapter.text);val count=calls;offline=true;val cold=LegadoSource(app,LegadoSources(app).all().single(),n,wire);assertEquals(chapter,cold.chapter(book.id,ref.id));assertEquals(count,calls)
 }
 @Test fun allVolumeDirectoryCannotPretendToBeACompleteBook()=runBlocking {
  val f=GplRegistryFixture();val d=LegadoRules.parse(f.rules.toString(),true).single();val wire=WireTransport{u,m,h,b,n->if(u.rawQuery?.startsWith("toc=")==true)WireResponse(200,"<ul class=chapters><li><span class=volume>目录卷</span></li></ul>".toByteArray(),"text/html")else f.wire.execute(u,m,h,b,n)}
  val s=LegadoSource(app,d,AlwaysOnline,wire);val book=s.browse("自写",null).items.single();val refs=s.chapters(book.id);assertEquals(1,refs.size);assertFalse(s.status(book.id).complete)
  assertEquals("LG_TOC_EMPTY",(runCatching{s.initialReading(book.id,refs)}.exceptionOrNull()as SourceProblem).diagnostic)
  assertEquals("LG_TOC_EMPTY",(runCatching{s.download(book.id)}.exceptionOrNull()as SourceProblem).diagnostic)
 }
 @Test fun oldPlanUsesSourceHtmlCompatibilityWithoutChangingItsIdentity()=runBlocking {
  val f=GplRegistryFixture();val raw=JSONObject(f.rules.toString()).apply{put("ruleBookInfo",JSONObject());put("ruleToc",JSONObject().put("chapterList","a.chapter").put("chapterName","text").put("chapterUrl","href"));getJSONObject("ruleContent").remove("nextContentUrl")}
  val d=LegadoRules.parse(raw.toString(),true).single();assertFalse(d.usesGplCore);val wire=WireTransport{u,_,_,_,_->WireResponse(200,(when {u.path.endsWith("search")->"<div class=item><b class=name>自写旧计划</b><a href='book'>读</a></div>";u.path.endsWith("book")->"<a class=chapter href='c1'>第一章</a>";else->"<div id=body>前<a/>自写甲<br>自写乙<a/>尾</div>"}).toByteArray(),"text/html")}
  val s=LegadoSource(app,d,AlwaysOnline,wire);val b=s.browse("自写",null).items.single();val c=s.chapter(b.id,s.chapters(b.id).single().id);assertTrue(c.text.contains("自写甲")&&c.text.contains("自写乙"));assertEquals(d.id,LegadoRules.parse(d.json,true).single().id)
 }
 @Test fun bodyFailureAndCorruptedVolumeFlagDoNotRewriteOldProgress()=runBlocking {
  val f=GplRegistryFixture();val s=source(f);val b=s.browse("自写",null).items.single();val refs=s.chapters(b.id);val store=ReadingStore(app,s.id);store.save(b.id,refs[1].id,93);f.failBody=true;assertEquals("LG_HTTP_500",runCatching{s.chapter(b.id,refs[1].id)}.exceptionOrNull().let{(it as SourceProblem).diagnostic});assertEquals(93,store.position(b.id)!!.offset);f.failBody=false;assertTrue(s.chapter(b.id,refs[1].id).text.contains(f.text));val file=File(app.noBackupFilesDir,"legado-text-v1/${s.id}/${b.id.substringAfter(':')}/toc.json");val j=JSONObject(file.readText());j.getJSONArray("chapters").getJSONObject(1).put("volume",true);file.writeText(j.toString());assertEquals("LG_CACHE",(runCatching{s.chapters(b.id)}.exceptionOrNull()as SourceProblem).diagnostic);assertEquals(93,store.position(b.id)!!.offset)
 }
}
