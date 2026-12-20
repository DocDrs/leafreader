package app.leafreader
import app.leafreader.webbook.isolated.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Reuses actual Binder codecs, resource session and Android kernel; NOT OS/Binder UID proof. */
internal class FullEngineLoopback(private val owner:String,private val broker:CallbackBroker):EngineTransport {
 private val serial=Mutex();private val resources=ResourceChunks.Session();private val epoch=AtomicLong();private var seq=0;private val nonce=token()
 var maxWire=0;var controls=0;var runs=0;var corrupt=false;var callbackBlocks=0;var corruptCallback=false
 var intercept:suspend(Int,JSONObject)->Unit={_,_->}
 var callbackIntercept:suspend(JSONObject)->Unit={_ ->}
 override suspend fun run(stage:String,input:JSONObject,state:JSONObject)=serial.withLock {
  val generation=epoch.get();val frame=header(owner,nonce).put("request",token()).put("sequence",++seq).put("stage",stage).put("input",JSONObject(input.toString())).put("state",JSONObject(state.toString()))
  try{ResourceExchange.run(frame){op,data->
   currentCoroutineContext().ensureActive();check(epoch.get()==generation);maxWire=maxOf(maxWire,data.toString().toByteArray().size);val parsed=Protocol.parse(data.toString());intercept(op,parsed);if(epoch.get()!=generation)throw CancellationException()
   val execution=currentCoroutineContext()
   val reply=if(op==Protocol.RUN){runs++;val hydrated=resources.hydrate(parsed);resources.dehydrate(Kernel.execute(hydrated){method,args->runBlocking(execution.minusKey(kotlin.coroutines.ContinuationInterceptor)){
    val answer=broker.reply(method,args)
    if(answer.toString().toByteArray().size>12000){val receiver=CallbackResources();CallbackExchange.send(hydrated,token(),answer){packet->
     maxWire=maxOf(maxWire,packet.toString().toByteArray().size);val checked=Protocol.parse(packet.toString());callbackIntercept(checked);if(corruptCallback&&checked.optInt("resourceOp")==ResourceChunks.CHUNK){val data=checked.getString("data");checked.put("data",(if(data[0]=='A')"B"else"A")+data.drop(1))};callbackBlocks++;val ack=receiver.accept(checked);Protocol.parse(ack.toString())
    };receiver.value()}else answer
   }})}else{controls++;resources.accept(op,parsed)}
   if(corrupt&&op==ResourceChunks.PULL){val s=reply.getString("data");reply.put("data",(if(s[0]=='A')"B"else"A")+s.drop(1))}
   maxWire=maxOf(maxWire,reply.toString().toByteArray().size);Protocol.parse(reply.toString())
  }}catch(e:Throwable){resources.clear();throw e}
 }
 override fun cancel(){epoch.incrementAndGet();resources.clear()}
 override fun close(){cancel();WebBookKernel.release(owner,nonce)}
 fun pending()=resources.pending()
}
internal fun controlledAndroidPort(context:android.content.Context,seen:MutableList<FullEngineLoopback> = mutableListOf())=AndroidWebBookScriptPort(context,{doc,rule->app.leafreader.data.GplRule.strings(app.leafreader.data.GplRule.document(doc),rule)},{id,broker->FullEngineLoopback(id,CallbackBroker{m,args->
 // Real Binder reconstructs the immutable current document reference before invoking the broker.
 if(m=="selector.strings")broker.reply(m,args)else broker.reply(m,args)
 }).also{seen+=it}})

internal fun FullEngineFixture.androidPlugin(context:android.content.Context)=app.leafreader.data.ApprovedWebBookPlugin(listOf(app.leafreader.data.WebBookGrant(definition,null,FullEnginePrograms.code.values.map{app.leafreader.data.digest(it)}.toSet(),setOf(app.leafreader.data.digest(FullEnginePrograms.library)),engineFactory={raw,requests->controlledFullRuntime(context,raw,requests)})),network,{wire})

internal fun controlledFullRuntime(context:android.content.Context,raw:String,requests:app.leafreader.webbook.RequestPort,seen:MutableList<FullEngineLoopback> = mutableListOf())=AndroidWebBookRuntime(context,raw,requests){id,broker->FullEngineLoopback(id,broker).also{seen+=it}}
