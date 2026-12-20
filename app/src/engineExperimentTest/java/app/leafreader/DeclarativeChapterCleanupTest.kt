package app.leafreader
import app.leafreader.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class)
class DeclarativeChapterCleanupTest {
 @Test fun joinedOriginalTextAndUnchangedIdentity() {
  val first="\u524D\u6587"
  val second="\u5F8C\u6587"
  val marker1="\u7E8C\u9801\u6A19\u8A18\u7532"
  val marker2="\u7E8C\u9801\u6A19\u8A18\u4E59"
  val rule="##$marker1\\n$marker2\\n"
  val raw="""{"bookSourceName":"Cleanup fixture","bookSourceUrl":"https://catalog.example.invalid/",
        "searchUrl":"/search?q={{key}}","ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
        "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},
        "ruleContent":{"content":"#body@text"}}"""
  val withRule=JSONObject(raw)
  withRule.getJSONObject("ruleContent").put("replaceRegex",rule)
  val d=LegadoRules.review(withRule.toString(),true).accepted.single()
  assertTrue(DeclarativeWebBookPreview.eligible(d))
  val exec=d.config
  assertEquals(rule,DeclarativeChapterCleanup.takeFrom(exec))
  assertFalse(exec.getJSONObject("ruleContent").has("replaceRegex"))
  assertEquals(rule,d.config.getJSONObject("ruleContent").getString("replaceRegex"))
  assertEquals(d.id,LegadoRules.review(d.json,true).accepted.single().id)
  assertEquals("$first\n$second",DeclarativeChapterCleanup.apply(" $first \n $marker1\n$marker2 \n $second ",rule))
  assertEquals("raw  text",DeclarativeChapterCleanup.apply("raw  text",null))
 }
 @Test fun rejectsOutsideBoundedDeletionSubset() {
  for(rule in listOf("plain","##(?=x)","##x##y","##x###","##@js:1","##")) {
   assertFalse(rule,DeclarativeChapterCleanup.supported(rule))
  }
 }
}