package app.leafreader
import app.leafreader.webbook.*
import app.leafreader.fullscript.ScriptBindings
import app.leafreader.fullscript.rhino.RhinoScriptEngine
import app.leafreader.fulllegado.data.entities.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class ReadOnlyMetadataTest {
 private fun context()=RuntimeContext("https://self-fixture.invalid/",object:RequestPort{override fun read(f:RequestFrame):Reply=error("NO_HTTP")},object:ScriptPort{override fun evaluate(f:ScriptFrame):ScriptReply=error("NO_EVALUATOR")})
 @Test fun originalFourScalarBindingsResolveWithoutVmOrHostAndAreReadOnly()=runBlocking {
  val b=Book().also{it.name="自写书名";it.author="自写作者"};val c=BookChapter().also{it.title="第一章"};val s=ScriptBindings().also{it["book"]=b;it["chapter"]=c;it["title"]=c.title}
  RuntimeContext.run(context()){for((code,want)in mapOf("book.name" to b.name,"book.author" to b.author,"chapter.title" to c.title,"title" to c.title))assertEquals(want,RhinoScriptEngine.compile(code).eval(s,EmptyCoroutineContext))};assertEquals("自写书名",b.name);assertEquals("第一章",c.title)
 }
 @Test fun unknownExpressionsAndMissingPropertyHostsNeverFallThroughToEvaluation()=runBlocking {
  RuntimeContext.run(context()){
   for(code in listOf("book.name.toUpperCase()","book['name']","book.name='changed'","chapter.url","java.get('title')","title;"))assertTrue(runCatching{RhinoScriptEngine.compile(code).eval(ScriptBindings(),EmptyCoroutineContext)}.isFailure)
   assertTrue(runCatching{RhinoScriptEngine.compile("chapter.title").eval(ScriptBindings(),EmptyCoroutineContext)}.isFailure)
   assertNull(RhinoScriptEngine.compile("title").eval(ScriptBindings(),EmptyCoroutineContext))
   assertTrue(runCatching{RhinoScriptEngine.compile("book.name").eval(ScriptBindings().also{it["book"]=Book().also{b->b.name="长".repeat(601)}},EmptyCoroutineContext)}.isFailure)
  }
 }
 @Test fun originalContentCleanupCanReadCurrentChapterTitleWithoutAnyScriptGrant()=runBlocking {
  val raw="""{"bookSourceUrl":"https://self-fixture.invalid/","bookSourceName":"自写元数据","searchUrl":"/search","ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},"ruleBookInfo":{"tocUrl":"a.toc@href"},"ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},"ruleContent":{"content":"#body@text","replaceRegex":"##{{chapter.title}}"}}"""
  val engine=WebBookEngine(raw,object:RequestPort{override fun read(f:RequestFrame):Reply {
   val p=java.net.URI(f.url).path
   val body=when(p){"/search"->"<div class=row><a href='/book'>自写书</a></div>";"/book"->"<a class=toc href='/toc'>目录</a>";"/toc"->"<a class=chapter href='/c1'>第一章</a>";"/c1"->"<div id=body>第一章 自写正文。</div>";else->error("NOT_OWN_ROUTE")}
   return Reply("https://self-fixture.invalid"+p,body)
  }})
  val book=engine.search("self",1).single();engine.details(book);val chapter=engine.chapters(book).single();val body=engine.content(book,chapter,null);assertTrue(body.contains("自写正文"));assertFalse(body.contains("第一章"))
 }

}
