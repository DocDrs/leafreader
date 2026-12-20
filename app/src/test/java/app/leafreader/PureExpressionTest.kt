package app.leafreader
import app.leafreader.data.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class PureExpressionTest {
 @Test fun stringAndArrayTransformsCompileToValuesWithoutAnEngine() {
  assertEquals("甲\n乙",PureExpression.compile("result.trim().split('|').map(x => x.trim()).filter(x => x.length > 0).join('\\n')").evaluate(" 甲 | |乙 "))
  assertEquals("新的章1",PureExpression.compile("result.replace(/舊/g,'新').replace(/第(\\d+)章/, '的章$1')").evaluate("舊第1章"))
  assertEquals("bc",PureExpression.compile("result.slice(-3,-1)").evaluate("abcd"))
  assertEquals("bcd",PureExpression.compile("result.substring(4,1)").evaluate("abcd"))
  assertEquals("a-b",PureExpression.compile("var pieces = result.split(','); pieces.reverse().join('-')").evaluate("b,a"))
  assertEquals("b-a",PureExpression.compile("var a=result.split(',')\na.reverse().join('-')").evaluate("a,b"))
  assertEquals("A",PureExpression.compile("result\n[0].toUpperCase()").evaluate("abc"))
  assertEquals("ok",PureExpression.compile("// ignored comment\n result /* ignored */.trim()").evaluate(" ok "))
  assertEquals("safe",PureExpression.compile("result = result.trim(); result.length > 0 ? result : 'empty'").evaluate(" safe "))
 }
 @Test fun jsonArraysAndUrlTemplatesPreserveDataAndUseTheCurrentResponseUrl() {
  val raw="""{"data":[{"n":"第一章","id":1},{"n":"第二章","id":2}]}"""
  val nodes=BasicRule.nodes(BasicRule.document(raw),"@js:JSON.parse(result).data.map(x => ({name:x.n,url:'/read/'+x.id}))",true)
  assertEquals(2,nodes.size);assertEquals("第一章",BasicRule.value(nodes[0],"name"));assertEquals("/read/1",BasicRule.value(nodes[0],"url"))
  val detail=BasicRule.nodes(BasicRule.document("""{"book":{"title":"自写详情"}}"""),"@js:JSON.parse(result).book").single();assertEquals("自写详情",BasicRule.value(detail,"title"))
  assertEquals("/read/2",BasicRule.value(org.json.JSONObject("{id:2}"),"/book/{{$.id}}##book##read"))
  for(rule in listOf("{{$.id}}@get:{secret}","<js >unknown()</js>{{$.id}}"))assertTrue(runCatching{BasicRule.validate(rule,"field")}.isFailure)
  assertEquals("/book/2",BasicRule.value(org.json.JSONObject("{id:2}"),"/book/{{$.id}}"))
  assertEquals("https://fixture.invalid/toc",BasicRule.value(BasicRule.document("<p>任意</p>"),"{{baseUrl.replace('/book','/toc')}}","https://fixture.invalid/book"))
  assertEquals("第一章\n第二章",BasicRule.value(BasicRule.document(raw),"$..n"))
 }
 @Test fun legacySelectorNamesAreFixedDataInstructionsAndNeverHostObjects() {
  val doc=BasicRule.document("<p class='part'>甲</p><p class='part'>乙</p>")
  assertEquals("甲|乙",BasicRule.value(doc,"@js:java.getStringList('.part@text').join('|')"))
  assertEquals("https://fixture.invalid/",BasicRule.value(doc,"{{source.getKey()}}",sourceUrl="https://fixture.invalid/"))
  assertTrue(runCatching{PureExpression.compile("java.getString(result)")}.isFailure)
  assertTrue(runCatching{PureExpression.compile("java.getString('@js:result')")}.isFailure)
 }
 @Test fun requestKeyTransformsStayOneEncodedComponentAndRetainOldPageClamping() {
  val scope=CatalogOrigin("https://fixture.invalid/")
  val p=LegadoRequest.plan("/search?q={{key.trim()}}&page={{page-9}}",scope," 中 + 文 ",1)
  assertEquals("q=%E4%B8%AD%20%2B%20%E6%96%87&page=0",p.uri.rawQuery)
  val encoded=LegadoRequest.plan("/search?q={{encodeURIComponent(key)}}",scope,"中+文",1)
  assertEquals("q=%E4%B8%AD%2B%E6%96%87",encoded.uri.rawQuery)
  val legacy=LegadoRequest.plan("/s?q={{java.encodeURI(key)}}",scope,"中文 + 测试",1);assertTrue(legacy.uri.rawQuery.contains("%2B"))
  assertTrue(LegadoRequest.pageable("/s?q={{key}},{\"method\":\"POST\",\"body\":\"p={{page+1}}\"}"))
  assertTrue(runCatching{PureExpression.compile("decodeURIComponent(result)").evaluate("%FF")}.isFailure)
 }
 @Test fun jsonParsingIsStrictAndArrayMutationsStayInsideCopiedValues() {
  val p=PureExpression.compile("JSON.parse(result)")
  for(raw in listOf("{a:1}","{\"a\":1,}","/*comment*/{}","[1,]"))assertTrue(raw,runCatching{p.evaluate(raw)}.isFailure)
  assertEquals(1L,p.evaluate("1"));assertEquals(true,p.evaluate("true"));assertEquals("x",p.evaluate("\"x\""))
  val original=mutableListOf("a","b");assertEquals("b,a",PureExpression.compile("result.reverse().join(',')").evaluate(original));assertEquals(listOf("a","b"),original)
  assertTrue(runCatching{ValueRule.text("\uDE00")}.isFailure)
  assertEquals("b,a|b,a",PureExpression.compile("var a=result.split(','); var b=a.reverse(); a.join(',')+'|'+b.join(',')").evaluate("a,b"))
 }
 @Test fun unknownProgramsAndCapabilitiesStayRejected() {
  for(code in listOf("java.ajax('x')","fetch('x')","result.constructor('return 1')()","while(true){}","new Date()","eval(result)","result.map(x => java.getString(x))","source.getLoginHeader()","result = result; key", "result.replace(/(a)\\1/g,'b')","const x=1; x=2; x","var _document = result; java.getString('.x')","java['ajax'](result)"))assertTrue(code,runCatching{PureExpression.compile(code)}.isFailure)
  assertTrue(runCatching{BasicRule.document("<div>".repeat(200)+"x"+"</div>".repeat(200))}.isFailure)
  assertTrue(runCatching{PureExpression.compile("result['constructor']").evaluate(mapOf("constructor" to "private"))}.isFailure)
  assertTrue(runCatching{PureExpression.compile("result.split('').map(x => result).join('')").evaluate("x".repeat(2000))}.isFailure)
 }
 @Test fun compiledSubsetMatchesTrustedNodeEcmaReferenceCases() {
  val raw=javaClass.getResourceAsStream("/pure-expression-reference.json")!!.bufferedReader().use{it.readText()};val cases=org.json.JSONArray(raw)
  for(i in 0 until cases.length()){val row=cases.getJSONObject(i);val actual=PureExpression.compile(row.getString("code")).evaluate(row.getString("input"));assertEquals("reference case $i",row.getString("expected"),actual)}
 }

}
