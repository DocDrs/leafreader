package app.leafreader

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class GplPureStagesTest {
 @Test fun pinnedSelectorsComposeWithBoundedArrayJsonStringStagesAndOfflineProgress()=runBlocking {
  val app=ApplicationProvider.getApplicationContext<Application>();val f=GplRegistryFixture();pure(f)
  val d=LegadoRules.parse(f.rules.toString(),true).single();assertTrue(d.usesGplCore)
  val net=object:ConnectionState{override val online get()=!f.offline;override val wifi get()=!f.offline}
  val source=LegadoSource(app,d,net,f.wire);val book=source.browse("中文 + 测试").items.single();assertEquals("自写核心书",book.title)
  val refs=source.chapters(book.id);val body=source.chapter(book.id,refs[1].id);assertTrue(body.text.contains(f.text));assertTrue(body.text.contains("自写后页正文"));assertFalse(body.text.contains("广告"))
  ReadingStore(app,d.id).save(book.id,body.id,137);source.download(book.id);assertTrue(source.status(book.id).complete)
  val requests=f.calls.size;f.offline=true;val cold=LegadoSource(app,LegadoRules.parse(d.json,true).single(),net,f.wire)
  assertEquals(d.id,cold.id);assertEquals(body,cold.chapter(book.id,body.id));assertEquals(137,ReadingStore(app,d.id).position(book.id)!!.offset);assertEquals(requests,f.calls.size)
 }
 @Test fun compilerEmitsAuditableIrWithoutEvaluatingInputOrExposingHosts(){
  val code="var a=JSON.parse(result); a.filter(x => x.visible).map(x => x.name.trim()).join('、')"
  val plan=PureExpression.compile(code);val audit=plan.audit();assertEquals(setOf("result"),audit.dependencies)
  assertEquals(1,audit.instructions["call:filter"]);assertEquals(1,audit.instructions["call:map"]);assertTrue(audit.nodes>10&&audit.maxDepth>2)
  assertEquals("甲、乙",plan.evaluate("""[{"name":" 甲 ","visible":true},{"name":"乙","visible":true},{"name":"丙","visible":false}]"""))
  val document=GplRule.document("<div class=x><b>甲</b></div><div class=x><b>乙</b></div>")
  assertEquals("甲、乙",GplRule.value(document,"@js:java.getStringList('.x@b@text').map(x => x.trim()).join('、')"))
  for(codeBad in listOf("java.ajax('/secret')","source.put('x','y')","result.constructor('return this')()","result['__proto__']","new Function(result)","while(true){}","java.getString(result)"))assertTrue(codeBad,runCatching{PureExpression.compile(codeBad,coreSelectors=true)}.isFailure)
 }
 @Test fun scalarTemplatesComposePinnedPathsAndBoundedComputations(){
  val doc=GplRule.document("<b data-x=one>自写</b>");assertEquals("https://fixture.invalid/one?q=%E4%B8%AD",GplRule.value(doc,"{{baseUrl}}{{@css:b@data-x}}?q={{encodeURIComponent('中')}}",baseUrl="https://fixture.invalid/"))
  assertTrue(runCatching{GplRule.validate("@js:java.ajax('/secret')+'{{result}}'","field")}.isFailure)
  assertTrue(runCatching{GplRule.validate("{{java.ajax('/secret')}}","field")}.isFailure);assertTrue(runCatching{GplRule.validate("{{result.constructor}}","field")}.isFailure)
 }
 @Test fun unsafeStagesRejectWholeDefinitionAndKeepEarlierPlansUntouched(){
  val f=GplRegistryFixture();val original=LegadoRules.parse(f.rules.toString(),true).single();pure(f)
  f.rules.getJSONObject("ruleContent").put("content","#body@html@js:java.ajax('/not-permitted')")
  assertTrue(LegadoRules.review(f.rules.toString(),true).accepted.isEmpty());assertEquals(original.id,LegadoRules.parse(original.json,true).single().id);assertTrue(f.calls.isEmpty())
 }
 companion object {
  internal fun pure(f:GplRegistryFixture){
   f.rules.getJSONObject("ruleSearch").put("bookList",".item@js:result.filter(x => x.indexOf('class=') >= 0).slice(0)").put("name",".name@text@js:JSON.parse(JSON.stringify(result)).trim()").put("bookUrl","{{@css:a@href}}")
   f.rules.getJSONObject("ruleToc").put("chapterList","-.chapters li@js:result.slice(0)")
   f.rules.getJSONObject("ruleContent").put("content","@js:java.getString('#body@html').replace('广告','')").put("nextContentUrl",".next@href@js:result.trim()")
  }
 }
}
