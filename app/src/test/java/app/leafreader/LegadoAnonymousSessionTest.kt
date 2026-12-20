package app.leafreader
import app.leafreader.data.*
import app.leafreader.offline.*
import androidx.test.core.app.ApplicationProvider
import android.app.Application
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import org.json.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoAnonymousSessionTest {
 private val app:Application=ApplicationProvider.getApplicationContext()
 @Test fun twoSourcesAtTheExactSameOriginKeepSeparateCookiesSameBookIdAndProgressThenColdOffline()=runBlocking {
  AnonymousSessionFixture().use{f->
   val a=LegadoRules.parse(f.rules("A").toString(),true).single();val b=LegadoRules.parse(f.rules("B").toString(),true).single();assertNotEquals(a.id,b.id);assertTrue(a.anonymousSession==true)
   val httpA=f.http(a);val httpB=f.http(b);val sa=LegadoSource(app,a,AlwaysOnline,httpA);val sb=LegadoSource(app,b,AlwaysOnline,httpB)
   val ba=sa.browse("中文 + 测试").items.single();val bb=sb.browse("中文 + 测试").items.single();assertEquals(ba.id,bb.id);assertEquals("自写会话书 A",sa.details(ba).title);assertEquals("自写会话书 B",sb.details(bb).title)
   val ca=sa.chapters(ba.id);val cb=sb.chapters(bb.id);assertTrue(sa.chapter(ba.id,ca[0].id).text.contains("自写会话后页 A"));assertTrue(sb.chapter(bb.id,cb[0].id).text.contains("自写会话后页 B"));ReadingStore(app,a.id).save(ba.id,ca[0].id,137);assertNull(ReadingStore(app,b.id).position(bb.id))
   sa.download(ba.id);sb.download(bb.id);assertTrue(sa.status(ba.id).complete);assertTrue(sb.status(bb.id).complete);assertTrue(LegadoSources(app).save(listOf(a,b)));val count=f.calls.size
   sa.close();sb.close();val cold=LegadoSource(app,LegadoSources(app).all().first{it.id==a.id},object:ConnectionState{override val online=false;override val wifi=false},WireTransport{_,_,_,_,_->error("Offline HTTP forbidden")})
   assertEquals(ca,cold.chapters(ba.id));assertTrue(cold.chapter(ba.id,ca[0].id).text.contains("自写会话后页 A"));assertEquals(137,ReadingStore(app,a.id).position(ba.id)!!.offset);assertTrue(cold.status(ba.id).complete);assertEquals(count,f.calls.size)
   val fresh=f.http(a);val response=fresh.execute(java.net.URI(f.base+"book"),"GET",emptyMap(),null,4096);assertEquals(401,response.status);assertTrue(f.calls.last().second.isEmpty())
   assertTrue(f.calls.filter{it.first.startsWith("/search")}.all{it.second.isBlank()});assertTrue(f.calls.first().first.contains("%2B"))
  }
 }
 @Test fun resetInstructionReallyClearsOnlyItsOwnSessionBeforeASecondSearch()=runBlocking {
  AnonymousSessionFixture().use{f->val d=LegadoRules.parse(f.rules("A").toString(),true).single();val s=LegadoSource(app,d,AlwaysOnline,f.http(d));s.browse("first");s.browse("second");assertEquals(2,f.calls.size);assertTrue(f.calls.all{it.second.isEmpty()})}
 }
 @Test fun authChallengeErrorsOversizedBodiesAndCrossOriginRedirectsCannotSeedTheJar()=runBlocking {
  AnonymousSessionFixture().use{f->
   // Replace the fixture dispatcher with a short response queue.
   f.server.dispatcher=okhttp3.mockwebserver.QueueDispatcher();val h=f.directHttp();val u=java.net.URI(f.base+"test")
   for(code in listOf(401,403,500)){
    f.server.enqueue(MockResponse().setResponseCode(code).setHeader("Set-Cookie","poison=bad; Path=/; Secure"));assertEquals(code,h.execute(u,"GET",emptyMap(),null,4096).status);f.server.enqueue(MockResponse().setBody("okay"));h.execute(u,"GET",emptyMap(),null,4096);f.server.takeRequest();assertNull(f.server.takeRequest().getHeader("Cookie"))
   }
   f.server.enqueue(MockResponse().setHeader("cf-mitigated","challenge").setHeader("Set-Cookie","poison=bad; Path=/; Secure"));assertEquals("LG_CHALLENGE",(runCatching{h.execute(u,"GET",emptyMap(),null,4096)}.exceptionOrNull()as SourceProblem).diagnostic);f.server.takeRequest()
   f.server.enqueue(MockResponse().setBody("x".repeat(5000)).setHeader("Set-Cookie","poison=bad; Path=/; Secure"));assertTrue(runCatching{h.execute(u,"GET",emptyMap(),null,100)}.isFailure);f.server.takeRequest()
   f.server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","https://outside.invalid/").setHeader("Set-Cookie","poison=bad; Path=/; Secure"));assertTrue(runCatching{h.execute(u,"GET",emptyMap(),null,4096)}.isFailure);f.server.takeRequest()
   f.server.enqueue(MockResponse().setBody("okay"));h.execute(u,"GET",emptyMap(),null,4096);assertNull(f.server.takeRequest().getHeader("Cookie"))
   val count=f.server.requestCount
   for(k in listOf("Cookie","COOKIE","Authorization","Proxy-Authorization","Set-Cookie","Cookie2"))assertTrue(runCatching{h.execute(u,"GET",mapOf(k to "synthetic"),null,4096)}.isFailure)
   assertEquals(count,f.server.requestCount)
  }
 }
 @Test fun validatedSameOriginRedirectCanSetCookieButDisabledJarAndUntrustedTlsCannot()=runBlocking {
  AnonymousSessionFixture().use{f->f.server.dispatcher=okhttp3.mockwebserver.QueueDispatcher();val h=f.directHttp();val u=java.net.URI(f.base+"start");f.server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","/end").setHeader("Set-Cookie","sid=own; Path=/; Secure"));f.server.enqueue(MockResponse().setBody("body"));assertEquals(200,h.execute(u,"GET",emptyMap(),null,4096).status);assertNull(f.server.takeRequest().getHeader("Cookie"));assertEquals("sid=own",f.server.takeRequest().getHeader("Cookie"))
   val off=f.directHttp(false);repeat(2){f.server.enqueue(MockResponse().setBody("body").setHeader("Set-Cookie","sid=not-kept; Path=/; Secure"));off.execute(u,"GET",emptyMap(),null,4096);assertNull(f.server.takeRequest().getHeader("Cookie"))}
   val untrusted=LegadoHttp(CatalogOrigin(f.base),true,true);assertTrue(runCatching{untrusted.execute(u,"GET",emptyMap(),null,4096)}.exceptionOrNull()is javax.net.ssl.SSLException)
  }
 }
 @Test fun clearingAndClosingDuringADelayedResponseCannotResurrectCookie()=runBlocking {
  AnonymousSessionFixture().use{f->f.server.dispatcher=okhttp3.mockwebserver.QueueDispatcher();val u=java.net.URI(f.base+"held");val h=f.directHttp()
   f.server.enqueue(MockResponse().setBody("held").setBodyDelay(300,TimeUnit.MILLISECONDS).setHeader("Set-Cookie","sid=late; Path=/; Secure"));val old=async(Dispatchers.IO){runCatching{h.execute(u,"GET",emptyMap(),null,4096)}};withContext(Dispatchers.IO){assertNotNull(f.server.takeRequest(5,TimeUnit.SECONDS))};h.resetAnonymousSession();assertTrue(old.await().isFailure)
   f.server.enqueue(MockResponse().setBody("new"));h.execute(u,"GET",emptyMap(),null,4096);assertNull(f.server.takeRequest().getHeader("Cookie"));h.closeAnonymousSession();assertTrue(runCatching{h.execute(u,"GET",emptyMap(),null,4096)}.isFailure)
   assertTrue(runCatching{val shared=f.http(LegadoRules.parse(f.rules("A").toString(),true).single());LegadoSource(app,LegadoRules.parse(f.rules("B").toString(),true).single(),AlwaysOnline,shared)}.isFailure)
  }
 }
 @Test fun reimportPolicyChangeClosesPreviousProviderWithoutChangingProgressOrCacheIdentity()=runBlocking {
  AnonymousSessionFixture().use{f->val yes=LegadoRules.parse(f.rules("A").toString(),true).single();val old=LegadoSource(app,yes,AlwaysOnline,f.http(yes));val book=old.browse("self").items.single();val refs=old.chapters(book.id);ReadingStore(app,yes.id).save(book.id,refs[0].id,137)
   val runtime=AutomaticSourceDownloads(app,AlwaysOnline,false);runtime.register(old);val no=yes.copy(anonymousSession=false);assertTrue(runCatching{LegadoSource(app,no,AlwaysOnline,f.http(yes))}.isFailure);val replacement=LegadoSource(app,no,AlwaysOnline,f.http(no));assertSame(replacement,runtime.register(replacement));assertTrue(runCatching{old.chapter(book.id,refs[0].id)}.isFailure);assertEquals(137,ReadingStore(app,yes.id).position(book.id)!!.offset)
   assertEquals(refs,replacement.chapters(book.id));val registry=LegadoSources(app);registry.save(listOf(yes));assertTrue(registry.effective(listOf(LegadoRules.parse(yes.json,true).single())).single().anonymousSession==true)
  }
 }
 @Test fun metadataMigrationPreservesCanonicalIdentityProgressAndExplicitFalse(){
  AnonymousSessionFixture().use{f->val raw=f.rules("A");val yes=LegadoRules.parse(raw.toString(),true).single();val no=LegadoRules.parse(JSONObject(raw.toString()).put("enabledCookieJar",false).toString(),true).single();val unknown=LegadoRules.parse(yes.json,true).single();assertEquals(yes.id,no.id);assertEquals(yes.json,no.json);assertNull(unknown.anonymousSession)
   val registry=LegadoSources(app);registry.save(listOf(unknown));assertNull(registry.all().single().anonymousSession);ReadingStore(app,yes.id).save("same-book","same-chapter",137);registry.save(listOf(yes));assertTrue(registry.all().single().anonymousSession==true);registry.save(listOf(no));assertTrue(registry.all().single().anonymousSession==false);registry.save(listOf(unknown));assertTrue(registry.all().single().anonymousSession==false);assertEquals(137,ReadingStore(app,yes.id).position("same-book")!!.offset)
   val conflict=LegadoRules.review(JSONArray().put(raw).put(JSONObject(raw.toString()).put("enabledCookieJar",false)).toString(),true);assertEquals(1,conflict.accepted.size);assertTrue(conflict.accepted.single().anonymousSession==false);assertTrue(conflict.warnings.isNotEmpty());assertTrue(LegadoRules.review(JSONObject(raw.toString()).put("enabledCookieJar","true").toString(),true).accepted.isEmpty())
  }
 }
}
