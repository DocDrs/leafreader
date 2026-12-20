package app.leafreader
import app.leafreader.data.*
import app.leafreader.legadocore.value.AnonymousHeaders
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class AnonymousHeaderPolicyTest {
 private val root="https://self-fixture.invalid/"
 @Test fun staticLenientJsonAndSameOriginMetadataStayData(){
  val h=LegadoRequest.headers("""{'User-Agent':'own-ua',Referer:'https://self-fixture.invalid/book',Origin:'https://self-fixture.invalid'}""","header",root,true)
  assertEquals("own-ua",h["User-Agent"]);assertEquals(3,h.size)
  assertEquals(h,LegadoRequest.headers(JSONObject(h),"request.headers",root))
 }
 @Test fun onlyRecognizedSafeMalformedSourceHeadersUseOriginalIgnoredHeaderFallback(){
  for(value in listOf("Mozilla/5.0 (self fixture)","User-Agent: Mozilla/5.0 (self fixture)","\"User-Agent\":\"own-ua\",\"Referer\":\"https://self-fixture.invalid/\"")){
   assertTrue(LegadoRequest.headers(value,"header",root,true).isEmpty())
   assertTrue(runCatching{LegadoRequest.headers(value,"request.headers",root,false)}.isFailure)
  }
  assertTrue(runCatching{LegadoRequest.headers("not a header","header",root,true)}.isFailure)
 }
 @Test fun credentialsDynamicHopByHopAppIdentityAndCrossOriginAreRejected(){
  val bad=listOf("""{"Cookie":"not-real"}""","""{"Authorization":"not-real"}""","""{"Keep-Alive":""}""","""{"X-Requested-With":"self-app"}""","""{"Referer":"https://other.invalid/"}""","""{"Origin":"https://self-fixture.invalid/book"}""","""{"Referer":"http://self-fixture.invalid/"}""","""{"Referer":"https://self-fixture.invalid:444/"}""","""{"Referer":"https://user@self-fixture.invalid/"}""","""{"Referer":"https://self-fixture.invalid/#fragment"}""","""{"Referer":"https://self-fixture.invalid/?token=not-real"}""","@js: JSON.stringify({})","Mozilla/5.0\nCookie: not-real","\"Cookie\":\"not-real\"")
  for(value in bad)assertTrue(value.take(15),runCatching{LegadoRequest.headers(value,"header",root,true)}.isFailure)
 }
 @Test fun whitespaceAndUnquotedRequestOptionsUseSameBoundedFormPlan(){
  val scope=CatalogOrigin(root);val p=LegadoRequest.plan("/search, {method:'post',body:'q={{key}}',headers:{Origin:'https://self-fixture.invalid'}}",scope,"中文 + 测试",1)
  assertEquals("POST",p.method);assertEquals("https://self-fixture.invalid/search",p.uri.toString());assertEquals("q=中文 + 测试",java.net.URLDecoder.decode(p.body!!.toString(Charsets.UTF_8),"UTF-8"))
  assertTrue(runCatching{LegadoRequest.plan("/search,{method:'POST',body:'q={{key}}',headers:{Origin:'https://other.invalid'}}",scope,"self",1)}.isFailure)
 }
}
