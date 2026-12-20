package app.leafreader.fullscript.rhino
import app.leafreader.fullscript.*
import app.leafreader.fulllegado.data.entities.*
import app.leafreader.fulllegado.model.analyzeRule.RuleDataInterface
import app.leafreader.webbook.*
import kotlin.coroutines.CoroutineContext
object RhinoScriptEngine {
 fun newStandardTopLevel()=org.htmlunit.corejs.javascript.TopLevel()
 fun compile(code:String):CompiledScript=object:CompiledScript(){override fun eval(scope:ScriptBindings,c:CoroutineContext):Any? {
  val ctx=RuntimeContext.active()
  val source=scope["source"]as?BookSource;val book=scope["book"]as?BaseBook;val chapter=scope["chapter"]as?BookChapter;val local=scope["boundedRuleData"]as?RuleDataInterface
  check(source?.jsLib.isNullOrBlank()||codeHash(source!!.jsLib!!)in ctx.approvedLibraryHashes){"UNREVIEWED_LIBRARY_DISABLED"}
  // Pinned AnalyzeRule binds these four scalar reads explicitly (lines 902-907).
  // Resolve a closed property-read set as typed data; never evaluate imported code for metadata.
  val metadata=when(code.trim()){
   "title"->scope["title"]?.also{require(it is String)}
   "chapter.title"->requireNotNull(chapter){"METADATA_CHAPTER_REQUIRED"}.title
   "book.name"->requireNotNull(book){"METADATA_BOOK_REQUIRED"}.name
   "book.author"->requireNotNull(book){"METADATA_BOOK_REQUIRED"}.author
   else->null
  }
  if(code.trim()in setOf("title","chapter.title","book.name","book.author")){require(metadata==null||metadata is String&&metadata.length<=600){"METADATA_LIMIT"};return metadata}
  // Parse into the same bounded value IR as the native declarative path. Never run this text as JS.
  // A library changes lexical semantics, so no library-bearing expression may take this shortcut.
  if(source?.jsLib.isNullOrBlank() && codeHash(code) !in ctx.approvedCodeHashes){
   val plan=try{app.leafreader.legadocore.value.BoundedExpression.compile(code,allowed=setOf("result","baseUrl","key","page"))}catch(_:app.leafreader.legadocore.value.ExpressionFailure){null}
   if(plan!=null){
    val encoded=RuleDataCodec.encode(if("result" in plan.dependencies)scope["result"]else null)
    val input=org.json.JSONTokener(encoded).nextValue()
    val value=plan.evaluate(input,scope["baseUrl"]?.toString().orEmpty(),scope["key"]as?String?:"",scope["page"]as?Int?:1)
    return RuleDataCodec.decode(RuleDataCodec.encode(app.leafreader.legadocore.value.BoundedExpression.external(value)))
   }
  }
  check(codeHash(code)in ctx.approvedCodeHashes){"UNREVIEWED_SCRIPT_DISABLED"};val port=ctx.scripts?:error("SCRIPT_PORT_DISABLED")
  val raw=scope["result"];val encoded=RuleDataCodec.encode(raw)
  val content=scope["src"];val document=if(content==null)""else if(content is CharSequence)content.toString()else RuleDataCodec.encode(content)
  val requestId=java.util.UUID.randomUUID().toString()
  val frame=ScriptFrame(code,source?.jsLib,encoded,document,scope["baseUrl"]?.toString().orEmpty(),book?.name.orEmpty(),chapter?.title.orEmpty(),textState(source?.stateSnapshot().orEmpty()),textState(book?.variableMap.orEmpty()),textState(chapter?.variableMap.orEmpty()),textState(if(local===book||local===chapter)emptyMap()else local?.variableMap.orEmpty()),ctx.sourceId,requestId,scope["key"] as?String,scope["page"] as?Int,scope["requestContext"]==true,if(chapter!=null)"chapter"else if(book!=null)"book"else"local",book!=null,book?.let{if(it.bookUrl.isBlank())codeHash("transient:"+System.identityHashCode(it))else codeHash(it.bookUrl)}?:"search",book?.author.orEmpty(),book?.bookUrl.orEmpty(),chapter?.url.orEmpty(),chapter?.index?:0,content!=null&&content !is CharSequence)
  val reply=if(port is ContextualScriptPort)port.evaluate(frame,ctx.executionContext)else port.evaluate(frame)
  check(reply.sourceId==ctx.sourceId&&reply.requestId==requestId&&reply.codeSha256==codeHash(code)&&reply.librarySha256==(source?.jsLib?.let(::codeHash)?:"")){"SCRIPT_REPLY_IDENTITY"}
  val s=textState(reply.sourceState);val b=textState(reply.bookState);val ch=textState(reply.chapterState);val l=textState(reply.localState);check(reply.valueJson.toByteArray().size<=1048576)
  val decoded=RuleDataCodec.decode(reply.valueJson)
  source?.replaceState(s);book?.variableMap?.apply{clear();putAll(b)};chapter?.variableMap?.apply{clear();putAll(ch)};if(local!==book&&local!==chapter)local?.variableMap?.apply{clear();putAll(l)}
  return decoded
 }}
 fun eval(code:String,bindings:ScriptBindings):Any?=error("UNSCOPED_SCRIPT_DISABLED")
 fun eval(code:String,bindings:ScriptBindings,c:CoroutineContext):Any?=compile(code).eval(bindings,c)
 fun getRuntimeScope(bindings:ScriptBindings)=bindings
}
fun<T> runScriptWithContext(c:CoroutineContext,block:()->T):T=block()
