package app.leafreader
import app.leafreader.data.*
import app.leafreader.webbook.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Source identity stays opaque; only the independently validated HTTP target loses the fragment. */
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class ReviewedOriginCompatibilityTest {
 @Test fun opaqueFragmentLabelsPreserveExactIdentityAndExistingIds(){
  for(raw in listOf("https://public.invalid/#标签|分组#二","https://public.invalid/#plain","https://public.invalid/#标签%23二")){
   val scope=LegadoOrigin.scope(raw);assertEquals("https://public.invalid/",scope.root.toString());assertEquals(raw,LegadoOrigin.identity(raw,scope));assertNotEquals(LegadoOrigin.identity(raw,scope),LegadoOrigin.identity(raw+"二",scope))
  }
  val plain="https://public.invalid";assertEquals("https://public.invalid/",LegadoOrigin.identity(plain,LegadoOrigin.scope(plain)))
 }
 @Test fun credentialsQueryAndFragmentAuthorityTricksRemainRejected(){
  for(raw in listOf("https://user@public.invalid/#标签","https://public.invalid/?token=no#标签","https://public.invalid/#cookie=no","https://public.invalid/#%2563ookie=no","http://public.invalid/#标签"))assertTrue(runCatching{LegadoOrigin.scope(raw)}.isFailure)
  val scope=CatalogOrigin("https://public.invalid/")
  val safe=ResolvedRequest("https://public.invalid/search#标签|章节#二","GET",emptyMap(),null,"UTF-8","none",0).authorize(scope,"https://public.invalid/#源标签")
  assertEquals("https://public.invalid/search",safe.uri.toString())
  for(raw in listOf("https://other.invalid/#https://public.invalid/","https://user@public.invalid/#标签","https://public.invalid/?token=no#标签"))assertTrue(runCatching{ResolvedRequest(raw,"GET",emptyMap(),null,"UTF-8","none",0).authorize(scope,"https://public.invalid/")}.isFailure)
 }
}
