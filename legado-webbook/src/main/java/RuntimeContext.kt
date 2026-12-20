package app.leafreader.webbook

import com.google.gson.Gson
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import java.net.URI

/** All callbacks are parent supplied. No Context/account/cookie/file object enters this DTO boundary. */
data class RequestFrame(val url:String,val baseUrl:String,val key:String?,val page:Int?,val resolved:ResolvedRequest?=null)
data class Reply(val url:String,val body:String,val status:Int=200,val redirected:Boolean=false)
interface RequestPort {fun read(frame:RequestFrame):Reply}
data class ScriptFrame(val code:String,val library:String?,val resultJson:String,val document:String,val baseUrl:String,val name:String,val title:String,val sourceState:Map<String,String>,val bookState:Map<String,String>,val chapterState:Map<String,String>,val localState:Map<String,String>,val sourceId:String,val requestId:String,val key:String?=null,val page:Int?=null,val requestContext:Boolean=false,val activeScope:String=if(title.isNotEmpty())"chapter"else if(name.isNotEmpty())"book"else"local",val sharedBook:Boolean=name.isNotEmpty(),val scopeKey:String="",val author:String="",val bookUrl:String="",val chapterUrl:String="",val chapterIndex:Int=0,val documentIsData:Boolean=false)
data class ScriptReply(val valueJson:String,val sourceState:Map<String,String>,val bookState:Map<String,String>,val chapterState:Map<String,String>,val localState:Map<String,String>,val sourceId:String,val requestId:String,val codeSha256:String,val librarySha256:String="")
interface ScriptPort {fun evaluate(frame:ScriptFrame):ScriptReply}
interface ResettableScriptPort:ScriptPort {fun reset(sourceId:String)}
interface ContextualScriptPort:ScriptPort {fun evaluate(frame:ScriptFrame,context:kotlin.coroutines.CoroutineContext):ScriptReply}
class RuntimeContext(val origin:String,val requests:RequestPort,val scripts:ScriptPort?=null,val approvedCodeHashes:Set<String> = emptySet(),val approvedLibraryHashes:Set<String> = emptySet(),val sourceId:String=codeHash(origin),val officialRequests:Boolean=false) {
 val execution:kotlin.coroutines.CoroutineContext get()=executionContext
 internal var executionContext:kotlin.coroutines.CoroutineContext=kotlin.coroutines.EmptyCoroutineContext
 private var bytes=0;private var calls=0;private val started=System.nanoTime()
 fun read(url:String,base:String,key:String?=null,page:Int?=null,resolved:ResolvedRequest?=null):Reply {
  check(++calls<=48&&System.nanoTime()-started<30_000_000_000L){"ENGINE_LIMIT"}
  val r=requests.read(RequestFrame(url,base,key,page,resolved));check(r.status==200&&r.body.toByteArray().size<=524288){"ENGINE_HTTP_OR_SIZE"}
  bytes+=r.body.toByteArray().size;check(bytes<=2*1024*1024){"ENGINE_TOTAL_SIZE"}
  val a=URI(origin.substringBefore('#'));val b=URI(r.url);check(b.scheme=="https"&&a.host==b.host&&(if(a.port<0)443 else a.port)==(if(b.port<0)443 else b.port)&&b.userInfo==null){"ENGINE_ORIGIN"};return r
 }
 companion object {private val current=ThreadLocal<RuntimeContext>();fun active()=current.get()?:error("ENGINE_DISABLED");suspend fun<T> run(c:RuntimeContext,block:suspend()->T):T=withContext(current.asContextElement(c)){val before=c.executionContext;c.executionContext=kotlinx.coroutines.currentCoroutineContext();try{block()}finally{c.executionContext=before}}}
}
internal val runtimeJson=Gson()
internal fun textState(m:Map<String,String>):Map<String,String>{check(m.size<=32&&runtimeJson.toJson(m).toByteArray().size<=32768);check(m.all{it.key.matches(Regex("[A-Za-z_][A-Za-z0-9_-]{0,39}"))&&it.key !in setOf("constructor","prototype","__proto__")&&it.value.length<=4096});return m.toMap()}
internal fun codeHash(s:String)=java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}

/** Bound data before the general JSON decoder is allowed to recurse. This never evaluates code. */
internal fun decodeScriptData(raw:String):Any? {
 check(raw.toByteArray().size<=524288);var depth=0;var quoted=false;var escape=false
 for(c in raw){if(quoted){if(escape)escape=false else if(c=='\\')escape=true else if(c=='"')quoted=false}else when(c){'"'->quoted=true;'[','{'->{check(++depth<=24){"SCRIPT_JSON_DEPTH"}};']','}'->{check(--depth>=0){"SCRIPT_JSON_STRUCTURE"}}}}
 check(!quoted&&depth==0);return runtimeJson.fromJson(raw,Any::class.java)
}
