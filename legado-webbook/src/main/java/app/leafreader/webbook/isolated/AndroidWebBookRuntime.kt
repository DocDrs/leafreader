package app.leafreader.webbook.isolated
import android.content.Context
import app.leafreader.webbook.*
import app.leafreader.fulllegado.data.entities.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*
import java.lang.reflect.Modifier
import kotlin.coroutines.ContinuationInterceptor

/** Parent owns only plain models, bounded anonymous requests and cache publication; parsing runs in the service. */
class AndroidWebBookRuntime(context:Context,private val definition:String,private val requests:RequestPort,
 override val officialRequests:Boolean=false,private val allowCompiledPrograms:Boolean=true,private val factory:((String,CallbackBroker)->EngineTransport)?=null):WebBookRuntime,AutoCloseable {
 private val app=context.applicationContext;private val owner=codeHash(definition)
 private val serial=Mutex();private var peer:EngineTransport?=null;private var calls=0
 private var state=emptyMap<String,String>()
 @Volatile private var closed=false
 @Volatile private var active:RuntimeContext?=null
 @Volatile private var requestFailure:Exception?=null
 private val broker=CallbackBroker{method,args->
  val ctx=active?:error("NO_ACTIVE_STAGE");require(method=="engine.read");Protocol.webBookRequest(args)
  try {withContext(ctx.execution.minusKey(ContinuationInterceptor)){RuntimeContext.run(ctx){
   val r=ctx.read(args.getString("url"),args.getString("baseUrl"),if(args.isNull("key"))null else args.getString("key"),if(args.isNull("page"))null else args.getInt("page"),args.optJSONObject("resolved")?.let{runtimeJson.fromJson(it.toString(),ResolvedRequest::class.java)})
   JSONObject().put("ok",true).put("value",JSONObject().put("url",r.url).put("body",r.body).put("status",r.status).put("redirected",r.redirected).toString())
  }}}catch(_:TimeoutCancellationException){requestFailure=java.net.SocketTimeoutException("Bounded source request timeout");JSONObject().put("ok",false)}catch(e:Exception){requestFailure=e;JSONObject().put("ok",false)}
 }
 private suspend fun flow(operation:String,extra:JSONObject):JSONObject=serial.withLock {
  check(!closed);val p=JSONObject(extra.toString()).put("definition",definition).put("operation",operation).put("officialRequests",officialRequests).put("allowCompiledPrograms",allowCompiledPrograms).put("sourceState",JSONObject(textState(state)))
  ResourceChunks.bytes(p.toString());if(calls>=120){peer?.close();peer=null;calls=0}
  val transport=peer?:((factory?.invoke(owner,broker)?:BinderEngineTransport(app,owner,broker)).also{peer=it});calls++
  val ctx=RuntimeContext(JSONObject(definition).getString("bookSourceUrl"),requests,sourceId=owner);active=ctx;requestFailure=null
  try {
   val response=RuntimeContext.run(ctx){transport.run("WEBBOOK_FLOW",JSONObject().put("response",p.toString()),JSONObject())};currentCoroutineContext().ensureActive();requestFailure?.let{throw it};check(!closed)
   val j=WebBookKernel.parse(response.getString("value"));require(j.getString("operation")==operation)
   val permitted=when(operation){"search"->arrayOf("operation","sourceState","books");"details"->arrayOf("operation","sourceState","book");"toc"->arrayOf("operation","sourceState","book","chapters");"content"->arrayOf("operation","sourceState","book","chapter","body");else->error("FLOW_OPERATION")};Protocol.fields(j,*permitted)
   val next=j.getJSONObject("sourceState").let{m->textState(m.keys().asSequence().associateWith{m.getString(it)})};state=next;j
  }catch(e:CancellationException){transport.cancel();throw e}catch(e:Exception){requestFailure?.let{throw it};throw e}finally{active=null;requestFailure=null}
 }
 private fun copy(target:Any,other:Any){
  // Fixed first-party DTO classes only, never a class/object chosen by a rule.
  require(target.javaClass==other.javaClass&&(target.javaClass==Book::class.java||target.javaClass==BookChapter::class.java))
  var type:Class<*>?=target.javaClass
  while(type!=null&&type!=Any::class.java){for(f in type.declaredFields)if(!Modifier.isStatic(f.modifiers)&&!Modifier.isFinal(f.modifiers)){f.isAccessible=true;f.set(target,f.get(other))};type=type.superclass}
  when(target){is Book->{textState((other as Book).variableMap);target.variableMap.clear();target.variableMap.putAll(other.variableMap)};is BookChapter->{textState((other as BookChapter).variableMap);target.variableMap.clear();target.variableMap.putAll(other.variableMap)}}
 }
 override fun decodeBook(raw:String):Book {WebBookKernel.parse(raw);return super.decodeBook(raw).also{textState(it.variableMap)}}
 override fun decodeChapter(raw:String):BookChapter {WebBookKernel.parse(raw);return super.decodeChapter(raw).also{textState(it.variableMap)}}
 override suspend fun search(key:String,page:Int):List<Book> {val a=flow("search",JSONObject().put("key",key).put("page",page)).getJSONArray("books");require(a.length()<=200);return(0 until a.length()).map{decodeBook(a.getString(it))}}
 override suspend fun details(book:Book):Book {val j=flow("details",JSONObject().put("book",encodeBook(book)));copy(book,decodeBook(j.getString("book")));return book}
 override suspend fun chapters(book:Book):List<BookChapter> {val j=flow("toc",JSONObject().put("book",encodeBook(book)));val a=j.getJSONArray("chapters");require(a.length() in 1..1000);val rows=(0 until a.length()).map{decodeChapter(a.getString(it))};copy(book,decodeBook(j.getString("book")));return rows}
 override suspend fun content(book:Book,chapter:BookChapter,nextChapterUrl:String?):String {val j=flow("content",JSONObject().put("book",encodeBook(book)).put("chapter",encodeChapter(chapter)).put("next",nextChapterUrl.orEmpty()));val body=j.getString("body");require(body.toByteArray().size<=524288);copy(book,decodeBook(j.getString("book")));copy(chapter,decodeChapter(j.getString("chapter")));return body}
 override fun sourceState()=textState(state)
 override fun restoreSourceState(state:Map<String,String>){this.state=textState(state)}
 override fun close(){closed=true;peer?.close();peer=null}
}
