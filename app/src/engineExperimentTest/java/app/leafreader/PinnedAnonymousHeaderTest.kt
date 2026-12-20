package app.leafreader
import app.leafreader.webbook.*
import app.leafreader.legadocore.value.AnonymousHeaders
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class PinnedAnonymousHeaderTest {
 @Test fun originalParserPreservesLenientValuesAndSuppliesConfiguredPublicDefault(){
  assertEquals(mapOf("User-Agent" to AnonymousHeaders.DEFAULT_UA),PinnedAnonymousSourceHeaders("Mozilla/5.0 (own)",AnonymousHeaders.DEFAULT_UA).getHeaderMap(false))
  assertEquals(AnonymousHeaders.DEFAULT_UA,PinnedAnonymousSourceHeaders("  \n",AnonymousHeaders.DEFAULT_UA).getHeaderMap(false)["User-Agent"])
  assertTrue(AnonymousHeaders.parse("  \n","https://self-fixture.invalid/",true).isEmpty())
  val h=PinnedAnonymousSourceHeaders("{'user-agent':'own','Referer':'https://self-fixture.invalid/'}",AnonymousHeaders.DEFAULT_UA).getHeaderMap(false)
  assertEquals(2,h.size);assertEquals("own",h["user-agent"]);assertFalse(h.containsKey("User-Agent"))
  assertTrue(runCatching{PinnedAnonymousSourceHeaders(null,AnonymousHeaders.DEFAULT_UA).getHeaderMap(true)}.isFailure)
 }
 @Test fun wholeSourceGateRejectsScriptOrCredentialsBeforeOriginalFallback(){
  fun source(header:String)="""{"bookSourceName":"自写","bookSourceUrl":"https://self-fixture.invalid/","searchUrl":"/search","header":${org.json.JSONObject.quote(header)},"ruleSearch":{},"ruleToc":{},"ruleContent":{}}"""
  for(h in listOf("@js: JSON.stringify({})","{Cookie:'not-real'}","{Referer:'https://other.invalid/'}"))assertTrue(runCatching{WebBookEngine(source(h),object:RequestPort{override fun read(f:RequestFrame):Reply=error("NO_HTTP")},officialRequests=true)}.isFailure)
 }
}
