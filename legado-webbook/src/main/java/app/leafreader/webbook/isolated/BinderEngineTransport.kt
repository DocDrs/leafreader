// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated

import android.content.*
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import app.leafreader.webbook.isolated.*
import org.json.JSONObject
import java.util.UUID

interface EngineTransport { suspend fun run(stage:String,input:JSONObject,state:JSONObject):JSONObject; fun cancel();fun close() }
fun token()=UUID.randomUUID().toString().replace("-","")
fun header(owner:String,nonce:String)=JSONObject().put("v",1).put("owner",owner).put("nonce",nonce)
class EngineFailure(val code:String):Exception(code)
fun interface CallbackBroker { suspend fun reply(method:String,args:JSONObject):JSONObject }
interface BindingDriver {fun bind(c:ServiceConnection,name:String):Boolean;fun unbind(c:ServiceConnection)}
class AndroidBindingDriver(private val app:Context):BindingDriver {
 override fun bind(c:ServiceConnection,name:String):Boolean {if(!IsolationIdentity.declared(app))throw EngineFailure("MANIFEST_NOT_ISOLATED");val i=Intent(app,IsolatedEngineService::class.java);return if(Build.VERSION.SDK_INT>=29)app.bindIsolatedService(i,Context.BIND_AUTO_CREATE,name,app.mainExecutor,c)else app.bindService(i,c,Context.BIND_AUTO_CREATE)}
 override fun unbind(c:ServiceConnection){app.unbindService(c)}
}

/** Fixed programs only. API26-28 one-shot ordinary isolated binding; API29+ named instances. */
class BinderEngineTransport(context:Context,private val owner:String,private val broker:CallbackBroker,private val driver:BindingDriver=AndroidBindingDriver(context.applicationContext),private val connectTimeoutMs:Long=5000,private val delayedHelloFixture:Boolean=false):EngineTransport {
 private val app=context.applicationContext;private val main=Handler(Looper.getMainLooper());private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private val lock=Any();private val serial=Mutex()
 private var retired:Pair<IBinder,CompletableDeferred<Unit>>?=null
 private var connection:ServiceConnection?=null;private var remote:Messenger?=null;private var binder:IBinder?=null;private var death=CompletableDeferred<Unit>();private var ready=CompletableDeferred<JSONObject>()
 private var nonce=token();private var seq=0;private var remoteUid=-1;private var closed=false;private var epoch=0L
 private data class Job(val request:String,val sequence:Int,val epoch:Long,val stage:String,val input:JSONObject,val before:JSONObject,val reply:CompletableDeferred<JSONObject>,var control:CompletableDeferred<JSONObject>?=null,val callbackAcks:java.util.concurrent.ConcurrentHashMap<String,CompletableDeferred<JSONObject>> = java.util.concurrent.ConcurrentHashMap())
 private var job:Job?=null;private var probeReply:CompletableDeferred<JSONObject>?=null
 private val inbox=Messenger(Handler(Looper.getMainLooper()){message(it);true})
 private fun wire(what:Int,json:JSONObject){Protocol.parse(json.toString());val m=Message.obtain(null,what);m.replyTo=inbox;m.data=Bundle().apply{putString("wire",json.toString())};(remote?:throw EngineFailure("ENGINE_UNAVAILABLE")).send(m)}
 private fun message(m:Message){try{
  if(m.obj!=null||m.data.hasFileDescriptors()||m.data.size()!=1)return;val j=Protocol.parse(m.data.getString("wire"));Protocol.identity(j);if(j.optString("owner")!=owner||j.optString("nonce")!=nonce)return
  if(j.optString("kind")=="hello"){Protocol.fields(j,"v","nonce","owner","request","sequence","ok","kind","uid","pid","isolated");val uid=j.getInt("uid");if(m.what!=Protocol.RESPONSE||!j.optBoolean("isolated")||uid!=m.sendingUid||!IsolationIdentity.peer(uid,android.os.Process.myUid())||j.getInt("pid")==android.os.Process.myPid())throw EngineFailure("NOT_ISOLATED");remoteUid=uid;ready.complete(j);return}
  if(m.sendingUid!=remoteUid||remoteUid<0)return
  if(j.optString("kind")=="probe"){probeReply?.complete(j.getJSONObject("probe"));return}
  val active=synchronized(lock){job};if(active==null||active.epoch!=epoch||j.optString("request")!=active.request||j.optInt("sequence")!=active.sequence)return
  if(m.what==Protocol.CALLBACK_ACK){active.callbackAcks[j.optString("callback")]?.complete(j);return}
  if(m.what==ResourceChunks.REPLY){active.control?.complete(j);return}
  if(m.what==Protocol.RESPONSE){if(j.optBoolean("ok")){if(!j.has("valueResource"))Protocol.success(j,active.stage,active.before,active.input);active.reply.complete(j)}else {val error=EngineFailure(j.optString("error").takeIf{it in setOf("PROTOCOL","RESOURCE_LIMIT","CAPABILITY_DENIED","ENGINE_FAILED","WATCHDOG")}?:"ENGINE_FAILED");active.control?.completeExceptionally(error);active.reply.completeExceptionally(error)};return}
  if(m.what!=Protocol.CALLBACK)return
  Protocol.fields(j,"v","nonce","owner","request","sequence","callback","method","args");val id=Protocol.text(j,"callback",32);val method=Protocol.text(j,"method",32);val args=j.getJSONObject("args");if(!id.matches(Regex("[a-f0-9]{32}")))throw EngineFailure("CALLBACK_PROTOCOL")
  if(method=="selector.strings"){Protocol.fields(args,"documentRef","rule");if(Protocol.text(args,"documentRef",16)!="current")throw EngineFailure("CALLBACK_DOCUMENT");Protocol.text(args,"rule",512);args.remove("documentRef");args.put("document",active.input.getString("response"))}else if(method=="fixture.read"){Protocol.fields(args,"key");if(args.getString("key")!="aux-body")throw EngineFailure("CALLBACK_KEY")}else if(method=="engine.read"&&active.stage=="WEBBOOK_FLOW"){Protocol.webBookRequest(args)}else throw EngineFailure("CALLBACK_METHOD")
  scope.launch {
   val answer=try{withTimeout(if(method=="engine.read")10000 else 1000){broker.reply(method,args)}}catch(_:Exception){JSONObject().put("ok",false)}
   if(job!==active||active.epoch!=epoch||closed)return@launch
   val base=header(owner,nonce).put("request",active.request).put("sequence",active.sequence)
   try{if(answer.toString().toByteArray().size>12000){CallbackExchange.send(base,id,answer){packet->
    val waiting=CompletableDeferred<JSONObject>();active.callbackAcks[id]=waiting
    try{synchronized(lock){if(job!==active||active.epoch!=epoch||closed)throw EngineFailure("ENGINE_LOST");wire(Protocol.CALLBACK_REPLY,packet)};withTimeout(2000){waiting.await()}}finally{active.callbackAcks.remove(id,waiting)}
   }}else{synchronized(lock){if(job!==active||active.epoch!=epoch||closed)return@launch;val reply=JSONObject(base.toString()).put("callback",id);for(k in answer.keys())reply.put(k,answer.get(k));wire(Protocol.CALLBACK_REPLY,reply)}}}catch(_:Exception){if(job===active)fail("ENGINE_LOST")}
  }
 }catch(_:Exception){fail("PROTOCOL")}}
 private suspend fun ensure():JSONObject {
  val waiting=withContext(Dispatchers.Main.immediate){if(closed)throw EngineFailure("CLOSED");if(connection==null){nonce=token();seq=0;remoteUid=-1;ready=CompletableDeferred();val c=object:ServiceConnection {
   override fun onServiceConnected(n:ComponentName,b:IBinder){if(connection!==this||closed)return;remote=Messenger(b);binder=b;death=CompletableDeferred();val signal=death;try{b.linkToDeath({signal.complete(Unit);main.post{if(connection===this&&binder===b)disconnected()}},0);wire(Protocol.HELLO,header(owner,nonce).put("program",if(delayedHelloFixture)"self-fixture-delayed-hello-v1"else"self-fixture-v1"))}catch(_:Exception){fail("BIND_FAILED")}}
   override fun onServiceDisconnected(n:ComponentName){if(connection===this)disconnected()}
   override fun onBindingDied(n:ComponentName){if(connection===this)fail("BINDING_DIED")}
   override fun onNullBinding(n:ComponentName){if(connection===this)fail("NOT_ISOLATED")}
  };connection=c;if(!driver.bind(c,"leaf_"+nonce))fail("BIND_FAILED")};ready}
  return try{withTimeout(connectTimeoutMs){waiting.await()}}catch(e:TimeoutCancellationException){fail("CONNECT_TIMEOUT");throw EngineFailure("CONNECT_TIMEOUT")}
 }
 private fun disconnected(){synchronized(lock){if(remote==null&&binder==null)return;if(Build.VERSION.SDK_INT<29)binder?.let{retired=it to death};job?.control?.completeExceptionally(EngineFailure("ENGINE_DISCONNECTED"));job?.reply?.completeExceptionally(EngineFailure("ENGINE_DISCONNECTED"));probeReply?.completeExceptionally(EngineFailure("ENGINE_DISCONNECTED"));if(!ready.isCompleted)ready.completeExceptionally(EngineFailure("ENGINE_DISCONNECTED"));epoch++;job=null;nonce=token();seq=0;remote=null;binder=null;remoteUid=-1;ready=CompletableDeferred()}}
 private suspend fun<T> lease(block:suspend()->T):T {if(Build.VERSION.SDK_INT>=29)return modern.withPermit{block()};return legacy.withLock{if(legacyPoisoned)throw EngineFailure("LEGACY_RECYCLE_UNCONFIRMED");try{block()}finally{withContext(NonCancellable){releaseLegacy()}}}}
 private suspend fun releaseLegacy(){
  val old=binder?:retired?.first;val signal=if(binder!=null)death else retired?.second
  if(connection!=null){runCatching{wire(Protocol.CLOSE,header(owner,nonce))};reset()}
  if(old!=null&&old.isBinderAlive&&signal!=null){if(withTimeoutOrNull(3000){signal.await();true}!=true)legacyPoisoned=true}
  retired=null
 }

 override suspend fun run(stage:String,input:JSONObject,state:JSONObject):JSONObject=serial.withLock{lease{
  try{ensure();val active=synchronized(lock){Job(token(),++seq,epoch,stage,JSONObject(input.toString()),JSONObject(state.toString()),CompletableDeferred()).also{job=it}};val request=header(owner,nonce).put("request",active.request).put("sequence",active.sequence).put("stage",stage).put("input",active.input).put("state",active.before);Protocol.frame(request)
   try{withTimeout(if(stage=="WEBBOOK_FLOW")45000 else 15000){ResourceExchange.run(request){op,data->
    currentCoroutineContext().ensureActive()
    if(op==Protocol.RUN){wire(op,data);active.reply.await()}else{
     val waiting=CompletableDeferred<JSONObject>();synchronized(lock){check(job===active&&active.epoch==epoch);active.control=waiting}
     try{wire(op,data);withTimeout(2000){waiting.await()}}finally{synchronized(lock){if(active.control===waiting)active.control=null}}
    }
   }}}catch(e:TimeoutCancellationException){fail("RUN_TIMEOUT");throw EngineFailure("RUN_TIMEOUT")}

  }catch(e:CancellationException){cancel();throw e}catch(e:Exception){if(e !is EngineFailure||e.code!="ENGINE_DISCONNECTED")fail(if(e is EngineFailure)e.code else"ENGINE_FAILED");throw e}finally{synchronized(lock){job=null}}
 }}
 suspend fun probe():JSONObject=serial.withLock{lease{ensure();val p=CompletableDeferred<JSONObject>();probeReply=p;try{wire(Protocol.PROBE,header(owner,nonce));withTimeout(3000){p.await()}}finally{probeReply=null}}}
 suspend fun identity():JSONObject=serial.withLock{lease{ensure()}}
 private fun fail(code:String){synchronized(lock){job?.callbackAcks?.values?.forEach{it.completeExceptionally(EngineFailure(code))};job?.control?.completeExceptionally(EngineFailure(code));job?.reply?.completeExceptionally(EngineFailure(code));probeReply?.completeExceptionally(EngineFailure(code));if(!ready.isCompleted)ready.completeExceptionally(EngineFailure(code))};reset()}
 private fun reset(){val old=synchronized(lock){if(Build.VERSION.SDK_INT<29)binder?.let{retired=it to death};epoch++;job=null;remoteUid=-1;remote=null;binder=null;connection.also{connection=null}};if(old!=null){val release=Runnable{runCatching{driver.unbind(old)}};if(Looper.myLooper()==Looper.getMainLooper())release.run()else main.post(release)}}
 override fun cancel(){synchronized(lock){job?.let{runCatching{wire(ResourceChunks.ABORT,header(owner,nonce).put("request",it.request).put("sequence",it.sequence))}};job?.callbackAcks?.values?.forEach{it.cancel()};job?.control?.cancel();job?.reply?.cancel();probeReply?.cancel();if(!ready.isCompleted)ready.cancel()};reset()}
 override fun close(){closed=true;cancel();scope.cancel()}
 companion object {private val modern=Semaphore(2);private val legacy=Mutex();@Volatile private var legacyPoisoned=false}
}
