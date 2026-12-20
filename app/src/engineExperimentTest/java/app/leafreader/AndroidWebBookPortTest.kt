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
class AndroidWebBookPortTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 private fun frame(case:String="search",doc:String="{\"items\":[{\"name\":\"自写\",\"url\":\"/book\"}]}")=ScriptFrame(FullEnginePrograms.code.getValue(case),FullEnginePrograms.library,JSONObject.quote(doc),doc,"https://self-fixture.invalid/",if(case=="content-lib")"自写"else"",if(case=="content-lib")"第一章"else"",if(case=="content-lib")mapOf("catalog" to "self")else emptyMap(),if(case=="content-lib")mapOf("tocSeen" to "yes")else emptyMap(),emptyMap(),emptyMap(),digest("self-android-port"),java.util.UUID.randomUUID().toString())
 @Test fun actualAndroidKernelAndReusedResourceCodecEvaluateCompiledProgramsOnly(){val seen=mutableListOf<FullEngineLoopback>();val p=controlledAndroidPort(app,seen);try{val f=frame();val r=p.evaluate(f);assertEquals("自写",JSONArray(r.valueJson).getJSONObject(0).getString("name"));assertEquals("from-search",r.localState["searchTag"]);assertEquals("self",r.sourceState["catalog"]);assertEquals(f.sourceId,r.sourceId);assertTrue(seen.single().controls>0);assertTrue(seen.single().maxWire<=Protocol.MAX_WIRE);assertTrue(runCatching{p.evaluate(f.copy(code="1+1"))}.isFailure);assertEquals(1,seen.single().runs)}finally{p.close()}}
 @Test fun full512KiBDocumentTravelsAsSmallMessagesAndLargeBodyReturnsIntact(){val body="自".repeat(100000);val j=JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(body.toByteArray())).put("part",1).put("next","").put("pad","");j.put("pad"," ".repeat(524288-j.toString().toByteArray().size));val doc=j.toString();assertEquals(524288,doc.toByteArray().size);val seen=mutableListOf<FullEngineLoopback>();val p=controlledAndroidPort(app,seen);try{val r=p.evaluate(frame("content-lib",doc));assertEquals(body+"自写规则库。自写附录。",JSONTokener(r.valueJson).nextValue());assertTrue(seen.single().maxWire<=49152);assertTrue(seen.single().controls>100);assertFalse(seen.single().pending());assertTrue(runCatching{p.evaluate(frame("content-lib",doc+" "))}.isFailure)}finally{p.close()}}
 @Test fun corruptReplyFailsWithoutMutatingCallerState(){val seen=mutableListOf<FullEngineLoopback>();val p=controlledAndroidPort(app,seen);try{p.evaluate(frame());seen.single().corrupt=true;val f=frame("content-lib",JSONObject().put("body",java.util.Base64.getEncoder().encodeToString("x".repeat(30000).toByteArray())).put("part",1).put("next","").toString());assertTrue(runCatching{p.evaluate(f)}.isFailure);assertEquals(mapOf("catalog" to "self"),f.sourceState);assertFalse(seen.single().pending())}finally{p.close()}}
 @Test fun cancellationDuringUploadDiscardsFragmentsAndLaterExplicitCallWorks()=runBlocking {
  val seen=mutableListOf<FullEngineLoopback>();val p=controlledAndroidPort(app,seen);try{p.evaluate(frame());val entered=CompletableDeferred<Unit>();seen.single().intercept={op,_->if(op==ResourceChunks.CHUNK){entered.complete(Unit);awaitCancellation()}}
   val job=launch(Dispatchers.Default){p.evaluate(frame(),coroutineContext)};withTimeout(5000){entered.await()};job.cancelAndJoin();assertFalse(seen.single().pending());seen.single().intercept={_,_->};assertEquals("self",p.evaluate(frame()).sourceState["catalog"])
  }finally{p.close()}
 }

 @Test fun longLivedClientRotatesBeforeWireSequenceLimitAndRetainsExplicitState(){val seen=mutableListOf<FullEngineLoopback>();val p=controlledAndroidPort(app,seen);try{var state=emptyMap<String,String>();repeat(130){val r=p.evaluate(frame().copy(sourceState=state));state=r.sourceState};assertEquals("self",state["catalog"]);assertEquals(listOf(120,10),seen.map{it.runs});assertTrue(seen.all{it.maxWire<=49152})}finally{p.close()}}
 @Test fun deeplyNestedControlPacketIsRejectedBeforeJsonParserRecurses(){val raw="{\"x\":".repeat(1000)+"0"+"}".repeat(1000);assertTrue(runCatching{Protocol.parse(raw)}.exceptionOrNull() is org.json.JSONException)}
}
