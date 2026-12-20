package app.leafreader.webbook.isolated
import app.leafreader.webbook.*
import io.legado.app.model.analyzeRule.PinnedSelectors
import kotlinx.coroutines.runBlocking
import org.json.*

/** Runs the pinned dispatcher AND selectors inside the isolated worker. No Android Context or transport client. */
object FullWebBookWorker {
 @JvmStatic fun execute(frame:JSONObject,callback:Kernel.Callback):JSONObject=runBlocking {
  val p=WebBookKernel.parse(frame.getJSONObject("input").getString("response"));Protocol.fields(p,"definition","operation","sourceState","key","page","book","chapter","next","officialRequests","allowCompiledPrograms")
  val raw=p.getString("definition");require(raw.toByteArray().size<=65536&&codeHash(raw)==frame.getString("owner"))
  val states=p.getJSONObject("sourceState").let{j->textState(j.keys().asSequence().associateWith{j.getString(it)})}
  val direct=object:ScriptPort {
   override fun evaluate(f:ScriptFrame):ScriptReply {
    // Match an immutable compiled program, never evaluate source-supplied code.
    require(ApprovedWebBookPrograms.code.values.any{it==f.code});require(f.library.isNullOrEmpty()||f.library in ApprovedWebBookPrograms.libraries)
    val input=JSONObject().put("program",codeHash(f.code)).put("library",f.library?.let(::codeHash).orEmpty()).put("resultJson",f.resultJson).put("document",f.document).put("name",f.name).put("title",f.title).put("sourceState",JSONObject(f.sourceState)).put("bookState",JSONObject(f.bookState)).put("chapterState",JSONObject(f.chapterState)).put("localState",JSONObject(f.localState)).put("sourceId",f.sourceId).put("requestId",f.requestId).put("key",f.key?:JSONObject.NULL).put("page",f.page?:JSONObject.NULL).put("requestContext",f.requestContext).put("baseUrl",f.baseUrl).put("activeScope",f.activeScope).put("sharedBook",f.sharedBook).put("scopeKey",f.scopeKey).put("author",f.author).put("bookUrl",f.bookUrl).put("chapterUrl",f.chapterUrl).put("chapterIndex",f.chapterIndex).put("documentIsData",f.documentIsData)
    val sub=Protocol.envelope(frame).put("stage","WEBBOOK").put("input",JSONObject().put("response",input.toString())).put("state",JSONObject())
    val reply=WebBookKernel.execute(sub){method,args->when(method){
     "selector.strings"->{val data=WebBookKernel.parse(args.getString("document"));val strings=PinnedSelectors.strings(data.getString("document"),args.getString("rule"));require(strings.size<=128&&strings.sumOf{it.length}<=8192);JSONObject().put("ok",true).put("values",JSONArray(strings))}
     "fixture.read"->{require(args.getString("key")=="aux-body");JSONObject().put("ok",true).put("value","{\"suffix\":\"自写附录。\"}")}
     else->error("HOST_DISABLED")
    }}
    val j=WebBookKernel.parse(reply.getString("value"));fun map(k:String)=j.getJSONObject(k).let{m->textState(m.keys().asSequence().associateWith{m.getString(it)})}
    return ScriptReply(j.getString("valueJson"),map("sourceState"),map("bookState"),map("chapterState"),map("localState"),j.getString("sourceId"),j.getString("requestId"),j.getString("codeSha256"),j.getString("librarySha256"))
   }
  }
  val allowCompiled = p.optBoolean("allowCompiledPrograms",false)
  try {
  val engine=WebBookEngine(raw,object:RequestPort {override fun read(f:RequestFrame):Reply {
   val args=JSONObject().put("url",f.url).put("baseUrl",f.baseUrl).put("key",f.key?:JSONObject.NULL).put("page",f.page?:JSONObject.NULL).put("resolved",f.resolved?.let{JSONObject(runtimeJson.toJson(it))}?:JSONObject.NULL)
   val response=callback.call("engine.read",args);check(response.getBoolean("ok"));val r=WebBookKernel.parse(response.getString("value"));Protocol.fields(r,"url","body","status","redirected");return Reply(r.getString("url"),r.getString("body"),r.getInt("status"),r.getBoolean("redirected"))
  }},direct.takeIf { allowCompiled },if(allowCompiled) ApprovedWebBookPrograms.code.values.map(::codeHash).toSet() else emptySet(),if(allowCompiled) ApprovedWebBookPrograms.libraries.map(::codeHash).toSet() else emptySet(),p.optBoolean("officialRequests",false))
  engine.restoreSourceState(states)
  val out=JSONObject().put("operation",p.getString("operation"))
  when(p.getString("operation")){
   "search"->{val rows=engine.search(p.getString("key"),p.getInt("page"));require(rows.size<=200);out.put("books",JSONArray(rows.map{engine.encodeBook(it)}))}
   "details"->{val b=engine.decodeBook(p.getString("book"));engine.details(b);out.put("book",engine.encodeBook(b))}
   "toc"->{val b=engine.decodeBook(p.getString("book"));val rows=engine.chapters(b);out.put("book",engine.encodeBook(b)).put("chapters",JSONArray(rows.map{engine.encodeChapter(it)}))}
   "content"->{val b=engine.decodeBook(p.getString("book"));val c=engine.decodeChapter(p.getString("chapter"));val body=engine.content(b,c,p.optString("next").takeIf{it.isNotEmpty()});out.put("book",engine.encodeBook(b)).put("chapter",engine.encodeChapter(c)).put("body",body)}
   else->error("FLOW_OPERATION")
  }
  out.put("sourceState",JSONObject(engine.sourceState()));ResourceChunks.bytes(out.toString());Protocol.envelope(frame).put("ok",true).put("value",out.toString()).put("state",JSONObject())
  }catch(e:Throwable){WebBookKernel.release(frame.getString("owner"),frame.getString("nonce"));throw e}
 }
}
