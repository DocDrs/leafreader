package app.leafreader
import android.content.*
import android.os.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import app.leafreader.webbook.isolated.*
import app.leafreader.data.digest
import app.leafreader.webbook.ScriptFrame
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** REAL DEVICE TESTS. They are not run or counted as verified by Robolectric. */
@RunWith(AndroidJUnit4::class)
class WebBookIsolationDeviceTest {
 private val app get()=InstrumentationRegistry.getInstrumentation().targetContext
 @Test fun realIsolatedUidCannotReadOwnParentProbeOrCreateInetSocketAndHasNoHostGlobals()=runBlocking {
  val marker=File(app.filesDir,"isolation-probe-self.txt").apply{writeText("non-secret self probe")};val owner=digest("device-probe-"+token());val t=BinderEngineTransport(app,owner,CallbackBroker{_,_->JSONObject().put("ok",false)})
  try{val id=t.identity();assertTrue(id.getBoolean("isolated"));assertNotEquals(android.os.Process.myUid(),id.getInt("uid"));assertTrue(IsolationIdentity.peer(id.getInt("uid"),android.os.Process.myUid()));val p=t.probe();assertFalse(p.getBoolean("privateProbeReadable"));assertFalse(p.getBoolean("internetGranted"));assertFalse(p.getBoolean("inetSocketCreated"));assertNotEquals(p.getInt("appUid"),p.getInt("uid"));val r=t.run("HOST_PROBE",JSONObject(),JSONObject());assertEquals(List(13){"undefined"}.joinToString(","),r.getString("value"))}finally{t.close();marker.delete()}
 }
 @Test fun independentMainLooperWatchdogReclaimsNativeStallAndNextBindingRecovers()=runBlocking {
  val t=BinderEngineTransport(app,digest("watchdog-"+token()),CallbackBroker{_,_->JSONObject().put("ok",false)})
  try{val old=t.identity().getInt("pid");val begin=System.nanoTime();assertTrue(runCatching{withTimeout(8000){t.run("STALL_PROBE",JSONObject(),JSONObject())}}.isFailure);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-begin)<7500);assertNotEquals(old,t.identity().getInt("pid"))}finally{t.close()}
 }
 @Test fun realBinderRejectsFileDescriptorBundleBeforeAnyProgramExecutes()=runBlocking {
  val owner=digest("fd-probe-"+token());val nonce=token();val hello=CompletableDeferred<JSONObject>();val error=CompletableDeferred<JSONObject>();val death=CompletableDeferred<Unit>();var remote:Messenger?=null
  val inbox=Messenger(Handler(Looper.getMainLooper()){m->val j=Protocol.parse(m.data.getString("wire"));if(j.optString("kind")=="hello")hello.complete(j)else if(!j.optBoolean("ok"))error.complete(j);true})
  val c=object:ServiceConnection{override fun onServiceConnected(n:ComponentName,b:IBinder){remote=Messenger(b);b.linkToDeath({death.complete(Unit)},0);val m=Message.obtain(null,Protocol.HELLO);m.replyTo=inbox;m.data=Bundle().apply{putString("wire",header(owner,nonce).put("program","self-fixture-v1").toString())};remote!!.send(m)};override fun onServiceDisconnected(n:ComponentName){}}
  val pipe=ParcelFileDescriptor.createPipe()
  try{withContext(Dispatchers.Main){check(AndroidBindingDriver(app).bind(c,"fd_"+nonce))};assertTrue(withTimeout(5000){hello.await()}.getBoolean("isolated"));val m=Message.obtain(null,Protocol.RUN);m.replyTo=inbox;m.data=Bundle().apply{putString("wire",header(owner,nonce).toString());putParcelable("forbiddenFd",pipe[0])};remote!!.send(m);assertEquals("PROTOCOL",withTimeout(5000){error.await()}.getString("error"));withTimeout(3000){death.await()}}finally{pipe.forEach{it.close()};withContext(Dispatchers.Main){runCatching{app.unbindService(c)}}}
 }
 @Test fun firstHelloTimeoutIsNotAStageTimeoutAndFreshConnectionWorks()=runBlocking {
  val slow=BinderEngineTransport(app,digest("first-timeout-"+token()),CallbackBroker{_,_->JSONObject().put("ok",false)},connectTimeoutMs=100,delayedHelloFixture=true)
  try{val error=runCatching{slow.identity()}.exceptionOrNull();assertTrue(error is EngineFailure&&error.code=="CONNECT_TIMEOUT")}finally{slow.close()}
  val fresh=BinderEngineTransport(app,digest("fresh-after-timeout-"+token()),CallbackBroker{_,_->JSONObject().put("ok",false)});try{assertTrue(fresh.identity().getBoolean("isolated"))}finally{fresh.close()}
 }
 @Test fun actualChildCrashReconnectsWithoutReplayingTheFailedOperation()=runBlocking {
  val t=BinderEngineTransport(app,digest("disconnect-"+token()),CallbackBroker{_,_->JSONObject().put("ok",false)});try{val pid=t.identity().getInt("pid");assertTrue(runCatching{t.run("CRASH_PROBE",JSONObject(),JSONObject())}.isFailure);val after=t.identity();assertNotEquals(pid,after.getInt("pid"));assertTrue(after.getBoolean("isolated"))}finally{t.close()}
 }
 @Test fun injectedBindingDiedEventUnbindsThenUsesAFreshRealBinding()=runBlocking {
  if(Build.VERSION.SDK_INT<29)return@runBlocking // Legacy calls are already unbound after every operation.
  val t=BinderEngineTransport(app,digest("binding-died-"+token()),CallbackBroker{_,_->JSONObject().put("ok",false)});try{val pid=t.identity().getInt("pid");val field=t.javaClass.getDeclaredField("connection").apply{isAccessible=true};val connection=field.get(t)as ServiceConnection;withContext(Dispatchers.Main){connection.onBindingDied(ComponentName(app,IsolatedEngineService::class.java))};assertNotEquals(pid,t.identity().getInt("pid"))}finally{t.close()}
 }


 @Test fun realChunked512KiBDocumentsFromTwoOwnersReturnTheirOwnState()=runBlocking {
  val clients=java.util.concurrent.ConcurrentHashMap<String,BinderEngineTransport>()
  suspend fun run(label:String):String=withContext(Dispatchers.IO){
   val port=AndroidWebBookScriptPort(app,{_,_->error("NO_SELECTOR_IN_THIS_CASE")},{owner,broker->BinderEngineTransport(app,owner,broker).also{clients[owner]=it}})
   try{val body=label.repeat(90000);val j=JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(body.toByteArray())).put("part",1).put("next","").put("pad","");j.put("pad"," ".repeat(524288-j.toString().toByteArray().size));val doc=j.toString();assertEquals(524288,doc.toByteArray().size)
    val f=ScriptFrame(ApprovedWebBookPrograms.code.getValue("content-lib"),ApprovedWebBookPrograms.library,JSONObject.quote(doc),doc,"https://self-fixture.invalid/","自写书","章",mapOf("catalog" to "self"),mapOf("tocSeen" to "yes"),emptyMap(),emptyMap(),digest("device-resource-$label"),java.util.UUID.randomUUID().toString());val result=port.evaluate(f,coroutineContext);assertEquals("self",result.sourceState["catalog"]);assertEquals(body+"自写规则库。自写附录。",JSONTokener(result.valueJson).nextValue());result.valueJson
   }finally{port.close()}
  }
  val values=withTimeout(45000){awaitAll(async{run("甲")},async{run("乙")})};assertNotEquals(values[0],values[1])
 }
 @Test fun realObjectListRoundTripAndConnectionScopedLibraryClosureHaveExplicitLegacyBoundary()=runBlocking {
  val port=AndroidWebBookScriptPort(app,{_,_->error("NO_SELECTORS")})
  fun frame(id:String,result:String="null")=ScriptFrame(ApprovedWebBookPrograms.code.getValue(id),ApprovedWebBookPrograms.closureLibrary,result,"","https://self-fixture.invalid/","自写书","",emptyMap(),emptyMap(),emptyMap(),emptyMap(),digest("device-structured"),java.util.UUID.randomUUID().toString(),activeScope="book",sharedBook=true,scopeKey=digest("own-book"))
  try{
   val data=JSONArray();repeat(300){data.put(JSONObject().put("id",it).put("parts",JSONArray().put("自写")))}
   assertEquals(data.toString(),port.evaluate(frame("data-identity",data.toString()),coroutineContext).valueJson)
   assertEquals(1,JSONTokener(port.evaluate(frame("closure-hit"),coroutineContext).valueJson).nextValue())
   assertEquals(if(Build.VERSION.SDK_INT>=29)2 else 1,JSONTokener(port.evaluate(frame("closure-hit"),coroutineContext).valueJson).nextValue())
  }finally{port.close()}
 }

}
