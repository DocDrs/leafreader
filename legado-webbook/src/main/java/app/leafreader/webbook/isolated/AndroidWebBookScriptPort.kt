package app.leafreader.webbook.isolated

import android.content.Context
import app.leafreader.webbook.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.*

/** Actual Android Binder client. Driver replacement is only for explicit controlled host tests. */
class AndroidWebBookScriptPort(context:Context,private val selectors:(String,String)->List<String>,
 private val factory:((String,CallbackBroker)->EngineTransport)?=null):ContextualScriptPort,ResettableScriptPort,AutoCloseable {
 private val app=context.applicationContext
 private data class Peer(val transport:EngineTransport,var calls:Int=0)
 private val serial=Mutex()
 private val peers=ConcurrentHashMap<String,Peer>()
 @Volatile private var closed=false
 private val broker=CallbackBroker { method,args->
  when(method){
   "selector.strings"->{val p=WebBookKernel.parse(args.getString("document"));val values=selectors(p.getString("document"),args.getString("rule"));require(values.size<=128&&values.sumOf{it.length}<=8192);JSONObject().put("ok",true).put("values",JSONArray(values))}
   "fixture.read"->{require(args.getString("key")=="aux-body");JSONObject().put("ok",true).put("value","{\"suffix\":\"自写附录。\"}")}
   else->error("CALLBACK_DISABLED")
  }
 }
 override fun evaluate(frame:ScriptFrame)=evaluate(frame,EmptyCoroutineContext)
 override fun evaluate(frame:ScriptFrame,context:CoroutineContext):ScriptReply=runBlocking(context.minusKey(ContinuationInterceptor)) {serial.withLock {
  check(!closed);require(frame.sourceId.matches(Regex("[a-f0-9]{64}")))
  require(ApprovedWebBookPrograms.code.values.any{it==frame.code}){"UNREVIEWED_SCRIPT_DISABLED"}
  require(frame.library.isNullOrEmpty()||frame.library in ApprovedWebBookPrograms.libraries){"UNREVIEWED_LIBRARY_DISABLED"}
  require(frame.document.toByteArray().size<=524288&&frame.resultJson.toByteArray().size<=1048576)
  val p=JSONObject().put("program",codeHash(frame.code)).put("library",frame.library?.let(::codeHash).orEmpty()).put("resultJson",frame.resultJson).put("document",frame.document).put("name",frame.name).put("title",frame.title).put("key",frame.key?:JSONObject.NULL).put("page",frame.page?:JSONObject.NULL).put("requestContext",frame.requestContext).put("baseUrl",frame.baseUrl).put("activeScope",frame.activeScope).put("sharedBook",frame.sharedBook).put("scopeKey",frame.scopeKey).put("author",frame.author).put("bookUrl",frame.bookUrl).put("chapterUrl",frame.chapterUrl).put("chapterIndex",frame.chapterIndex).put("documentIsData",frame.documentIsData)
   .put("sourceState",JSONObject(textState(frame.sourceState))).put("bookState",JSONObject(textState(frame.bookState))).put("chapterState",JSONObject(textState(frame.chapterState))).put("localState",JSONObject(textState(frame.localState))).put("sourceId",frame.sourceId).put("requestId",frame.requestId)
  ResourceChunks.bytes(p.toString());check(peers.size<2||peers.containsKey(frame.sourceId)){"PEER_LIMIT"}
  peers[frame.sourceId]?.takeIf{it.calls>=120}?.let{it.transport.close();peers.remove(frame.sourceId)}
  val entry=peers.computeIfAbsent(frame.sourceId){id->Peer(factory?.invoke(id,broker)?:BinderEngineTransport(app,id,broker))};entry.calls++;val peer=entry.transport
  try {
   val result=peer.run("WEBBOOK",JSONObject().put("response",p.toString()),JSONObject());ensureActive();check(!closed)
   val j=WebBookKernel.parse(result.getString("value"));require(j.getString("sourceId")==frame.sourceId&&j.getString("requestId")==frame.requestId&&j.getString("codeSha256")==codeHash(frame.code)&&j.getString("librarySha256")==frame.library?.let(::codeHash).orEmpty());Protocol.fields(j,"valueJson","sourceState","bookState","chapterState","localState","sourceId","requestId","codeSha256","librarySha256")
   fun state(k:String)=j.getJSONObject(k).let{m->textState(m.keys().asSequence().associateWith{m.getString(it)})}
   ScriptReply(j.getString("valueJson"),state("sourceState"),state("bookState"),state("chapterState"),state("localState"),j.getString("sourceId"),j.getString("requestId"),j.getString("codeSha256"),j.getString("librarySha256"))
  }catch(e:CancellationException){peer.cancel();throw e}
 }}
 override fun reset(sourceId:String){peers.remove(sourceId)?.transport?.close()}
 override fun close(){closed=true;peers.values.forEach{it.transport.close()};peers.clear()}
}
