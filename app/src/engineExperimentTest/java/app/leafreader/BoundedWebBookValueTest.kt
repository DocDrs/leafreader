package app.leafreader
import app.leafreader.webbook.*
import app.leafreader.fullscript.ScriptBindings
import app.leafreader.fullscript.rhino.RhinoScriptEngine
import app.leafreader.fulllegado.data.entities.BookSource
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class BoundedWebBookValueTest {
 private val context=RuntimeContext("https://self-fixture.invalid/",object:RequestPort{override fun read(f:RequestFrame):Reply=error("NO_HTTP")},object:ScriptPort{override fun evaluate(f:ScriptFrame):ScriptReply=error("NO_VM")})
 private suspend fun value(code:String,input:Any?=null):Any?=RuntimeContext.run(context){RhinoScriptEngine.compile(code).eval(ScriptBindings().also{it["result"]=input},EmptyCoroutineContext)}
 @Test fun pureTransformAndHtmlSliceUseSharedIrWithoutVmOrCallbacks()=runBlocking {
  assertEquals("书甲",value("result.replace(/舊/g,'书')","舊甲"))
  assertEquals("<a>第一章</a>",value("String(result).match(/<cut>([\\s\\S]*?)<end>/)[1];","外<cut><a>第一章</a><end>外"))
  assertEquals("https://self-fixture.invalid/cover.jpg",value("'https://self-fixture.invalid/cover.jpg'"))
  val host=org.jsoup.Jsoup.parse("<p>自写</p>").body()
  assertEquals("independent",value("'independent'",host))
  assertTrue(runCatching{value("result",host)}.isFailure)
 }
 @Test fun plainListsAndObjectsReturnViaExistingBoundedDataCodec()=runBlocking {
  val out=value("JSON.parse(result).items.map(x => ({name:x.title,url:x.url}))","""{"items":[{"title":"自写章","url":"/c1"}]}""")
  val row=org.json.JSONArray(RuleDataCodec.encode(out)).getJSONObject(0)
  assertEquals("自写章",row.getString("name"));assertEquals("/c1",row.getString("url"));assertEquals(2,row.length())
 }
 @Test fun failedOrOversizedValuesNeverFallThroughToVmAndCannotAcquireHostCapabilities()=runBlocking {
  for(code in listOf("java.ajax('/secret')","java.getString('a')","source.put('x','y')","book.name='x'","result.constructor('return this')()","while(true){}","fetch('/x')","JSON.parse(result)"))assertTrue(runCatching{value(code,"not-json")}.isFailure)
  assertTrue(runCatching{value("result.match(/missing/)[1]","none")}.isFailure)
  assertTrue(runCatching{value("result+result","字".repeat(300000))}.isFailure)
  assertEquals("可读页",value("result","可读页"))
 }
 @Test fun localAssignmentsAreFreshAcrossInvocationsAndCannotWriteBookOrSource()=runBlocking {
  assertEquals("甲!",value("var local=result.trim(); local+'!'"," 甲 "))
  assertTrue(runCatching{value("local","乙")}.isFailure)
  assertEquals("乙!",value("var local=result.trim(); local+'!'","乙"))
 }
 @Test fun sourceLibrariesDoNotSilentlyUsePureShortcut()=runBlocking {
  RuntimeContext.run(context){
   val scope=ScriptBindings().also{it["source"]=BookSource("https://self-fixture.invalid/","自写").also{s->s.jsLib="const hidden='not granted';"}}
   assertTrue(runCatching{RhinoScriptEngine.compile("'literal'").eval(scope,EmptyCoroutineContext)}.isFailure)
  }
 }
}
