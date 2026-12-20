package app.leafreader
import app.leafreader.webbook.*
import app.leafreader.fulllegado.model.analyzeRule.AnalyzeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class RuleDataBridgeTest {
 @Test fun pureObjectListRoundTripKeepsNativeKindsForOriginalJsonPathAndMappings(){
  val raw=linkedMapOf<String,Any?>("meta" to linkedMapOf("title" to "中文"),"items" to java.util.ArrayList(listOf(linkedMapOf("x" to 1),null,2)))
  val decoded=RuleDataCodec.decode(RuleDataCodec.encode(raw))!!
  assertEquals("app.leafreader.webbook.RuleDataCodec\$RuleObject",decoded.javaClass.name)
  val rule=AnalyzeRule().setContent(decoded)
  assertEquals("中文",rule.getString("$.meta.title"));assertEquals("[object Object]",decoded.toString())
  assertEquals(RuleDataCodec.encode(raw),RuleDataCodec.encode(decoded))
  val rows=RuleDataCodec.decode("[{\"name\":\"甲\"},{\"name\":\"乙\"}]")!!
  assertEquals("app.leafreader.webbook.RuleDataCodec\$RuleArray",rows.javaClass.name)
  assertEquals(2,(rows as List<*>).size)
 }
 @Test fun existing512KiBRawDocumentBudgetIsSeparateFromEscapedJsonEnvelope(){val text="{\"pad\":\""+" ".repeat(524278)+"\"}";assertEquals(524288,text.toByteArray().size);assertEquals(text,RuleDataCodec.decode(RuleDataCodec.encode(text)))}
 @Test fun cyclicHostFunctionPrototypeAndOversizeDataNeverReachGeneralSerializer(){
  val cycle=java.util.ArrayList<Any>();cycle.add(cycle)
  for(value in listOf(Any(),java.io.File("not-read"),Double.NaN,cycle,linkedMapOf("__proto__" to "x"),java.util.ArrayList((0..1024).toList()))){assertTrue(runCatching{RuleDataCodec.encode(value)}.isFailure)}
  assertTrue(runCatching{RuleDataCodec.decode("{\"x\":1} garbage")}.isFailure)
  assertTrue(runCatching{RuleDataCodec.decode("[".repeat(18)+"0"+"]".repeat(18))}.isFailure)
  assertTrue(runCatching{RuleDataCodec.encode("中".repeat(200000))}.isFailure)
 }
}
