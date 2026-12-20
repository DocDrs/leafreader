package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.webbook.*
import app.leafreader.webbook.isolated.*
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class StructuredEngineTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 @Test fun objectsListsNestedMappingsAndClosuresReachNativeBookTocPageAndOfflineColdPosition()=runBlocking {
  val golden=JSONObject(javaClass.classLoader!!.getResourceAsStream("official-structured-reference.json")!!.bufferedReader().use{it.readText()}).getJSONArray("books")
  val a=StructuredEngineFixture();val b=StructuredEngineFixture("B");val sa=a.source(app);val sb=b.source(app)
  try {
   val books=sa.browse("中文 +",null).items;assertEquals(listOf("对象甲","对象乙"),books.map{it.title});assertTrue(books.all{it.author=="自写作者"});val other=sb.browse("中文 +",null).items
   coroutineScope{(books.map{sa to it}+other.map{sb to it}).map{(source,book)->async(Dispatchers.IO){val toc=source.chapters(book.id);assertEquals(listOf("第一章","第二章"),toc.map{it.title});val chapter=source.chapter(book.id,toc[0].id);if(source===sa){val expected=golden.getJSONObject(books.indexOf(book));assertEquals(expected.getString("title"),book.title);assertEquals(expected.getString("author"),book.author);assertEquals((0 until expected.getJSONArray("toc").length()).map{expected.getJSONArray("toc").getJSONObject(it).getString("title")},toc.map{it.title});assertEquals(expected.getString("body"),chapter.text)};assertTrue(chapter.text.contains(a.text));assertTrue(chapter.text.contains(if(source===sa)"后页。A"else"后页。B"));ReadingStore(app,source.id).save(book.id,toc[0].id,137)}}.awaitAll()}
   assertFalse(a.requests.any{it.endsWith("/c/a/2")||it.endsWith("/c/b/2")});assertEquals(2,sa.status(books[0].id).total);sa.download(books[0].id);assertTrue(sa.status(books[0].id).complete)
   val refs=sa.chapters(books[0].id);val body=sa.chapter(books[0].id,refs[0].id);val calls=a.requests.size;sa.close();a.offline=true;val cold=a.source(app);assertEquals(refs,cold.chapters(books[0].id));assertEquals(body,cold.chapter(books[0].id,refs[0].id));assertEquals(137,ReadingStore(app,cold.id).position(books[0].id)!!.offset);assertEquals(calls,a.requests.size);cold.close()
  } finally{sa.close();sb.close()}
 }
 @Test fun liveClosuresAreBookAndSourceScopedTransientVarsPrivateAndCapturedHostBindingsExpire()=runBlocking {
  val port=controlledAndroidPort(app);val owner=digest("closure-live");val code=ApprovedWebBookPrograms.code;var state=emptyMap<String,String>()
  fun frame(k:String,book:String="a",source:String=owner)=ScriptFrame(code.getValue(k),ApprovedWebBookPrograms.closureLibrary,"null","","https://self-fixture.invalid/",book,"",emptyMap(),state,emptyMap(),emptyMap(),source,java.util.UUID.randomUUID().toString(),activeScope="book",sharedBook=true,scopeKey=digest(book))
  fun run(k:String,book:String="a",source:String=owner):Any {val r=port.evaluate(frame(k,book,source));state=r.bookState;return JSONTokener(r.valueJson).nextValue()}
  assertEquals(1,run("closure-hit"));assertEquals(2,run("closure-hit"));assertEquals(1,run("closure-hit","b"));assertEquals(3,run("closure-hit"));assertEquals(1,run("closure-hit","a",digest("other-live")))
  assertEquals("captured",run("closure-capture"));assertTrue(runCatching{run("closure-stale")}.isFailure);assertEquals(0,run("closure-count"))
  assertEquals(1,run("closure-hit"));assertTrue(runCatching{run("closure-fail")}.isFailure);assertEquals(0,run("closure-count"));port.close()
 }
 @Test fun dataObjectsNeverExportFunctionsAccessorsCyclesAndLargeListsRemainBounded()=runBlocking {
  val port=controlledAndroidPort(app);fun frame(k:String,result:String="null")=ScriptFrame(ApprovedWebBookPrograms.code.getValue(k),null,result,"","https://self-fixture.invalid/","","",emptyMap(),emptyMap(),emptyMap(),emptyMap(),digest("data-failure"),java.util.UUID.randomUUID().toString())
  for(k in listOf("data-getter","data-function","data-cycle","data-array-getter","data-array-extra","data-prototype"))assertTrue(runCatching{port.evaluate(frame(k))}.isFailure)
  val data=JSONArray();repeat(300){data.put(JSONObject().put("id",it).put("values",JSONArray().put(it).put("中")))}
  assertEquals(data.toString(),port.evaluate(frame("data-identity",data.toString())).valueJson);assertTrue(runCatching{port.evaluate(frame("data-identity","[".repeat(18)+"0"+"]".repeat(18)))}.isFailure);port.close()
 }
}
