package app.leafreader.webbook

import app.leafreader.fulllegado.data.entities.*
import app.leafreader.fulllegado.data.entities.rule.*
import app.leafreader.fulllegado.model.webBook.WebBook
import com.google.gson.JsonParser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Stable, UI-independent adapter to fixed official WebBook await entry points. Experimental opt-in only. */
class WebBookEngine(raw:String,private val requests:RequestPort,private val scripts:ScriptPort?=null,private val codeHashes:Set<String> = emptySet(),private val libraryHashes:Set<String> = emptySet(),override val officialRequests:Boolean=false):WebBookRuntime {
 private val rawDefinition=raw;private val serial=Mutex();private val definition=JsonParser.parseString(raw).asJsonObject
 private val source=BookSource(definition["bookSourceUrl"].asString,definition["bookSourceName"].asString)
 init {
  require(raw.toByteArray().size<=65536)
  val origin=java.net.URI(source.bookSourceUrl.substringBefore('#'));require(origin.scheme=="https"&&origin.host!=null&&origin.userInfo==null&&origin.rawQuery==null){"SOURCE_ORIGIN"}
  for(k in listOf("loginUrl","loginUi","loginCheckJs","cookie","cookies","account","username","password","token","authorization","coverDecodeJs"))require(!definition.has(k)||definition[k].isJsonNull||definition[k].asString.isBlank()){"AUTH_OR_HOST_DISABLED"}
  if(officialRequests){
   val value=definition["header"]?.takeUnless{it.isJsonNull}
   val text=when{value==null->null;value.isJsonObject->value.toString();value.isJsonPrimitive&&value.asJsonPrimitive.isString->value.asString;else->error("SOURCE_HEADER_TYPE")}
   try{app.leafreader.legadocore.value.AnonymousHeaders.parse(text,source.bookSourceUrl,true)}catch(e:app.leafreader.legadocore.value.ExpressionFailure){throw IllegalArgumentException("AUTH_OR_DYNAMIC_HEADER_DISABLED",e)}
   source.anonymousHeaders=PinnedAnonymousSourceHeaders(text,app.leafreader.legadocore.value.AnonymousHeaders.DEFAULT_UA).getHeaderMap(false)
  }
  source.searchUrl=definition["searchUrl"].asString
  source.bookUrlPattern=definition["bookUrlPattern"]?.takeUnless{it.isJsonNull}?.asString
  source.customOrder=definition["customOrder"]?.takeUnless{it.isJsonNull}?.asInt?:0
  require(!definition.has("bookSourceType")||definition["bookSourceType"].asInt==0){"ONLY_TEXT_SOURCE"}
  source.jsLib=definition["jsLib"]?.takeUnless{it.isJsonNull}?.asString?.takeIf{it.isNotBlank()}
  require(source.jsLib==null||codeHash(source.jsLib!!)in libraryHashes){"UNREVIEWED_LIBRARY_DISABLED"}
  source.search=runtimeJson.fromJson(definition["ruleSearch"],BookListRule::class.java)?:BookListRule()
  source.info=runtimeJson.fromJson(definition["ruleBookInfo"],BookInfoRule::class.java)?:BookInfoRule()
  source.toc=runtimeJson.fromJson(definition["ruleToc"],TocRule::class.java)?:TocRule();source.ruleToc=source.toc
  source.content=runtimeJson.fromJson(definition["ruleContent"],ContentRule::class.java)?:ContentRule()
  require(source.content.webJs.isNullOrBlank()&&source.content.sourceRegex.isNullOrBlank()&&source.content.contentBatch.isNullOrBlank()){"UNSUPPORTED_HOST_RULE"}
 }
 private fun context()=RuntimeContext(source.bookSourceUrl,requests,scripts,codeHashes.toSet(),libraryHashes.toSet(),codeHash(rawDefinition),officialRequests)
 private suspend fun<T>transaction(book:Book?=null,chapter:BookChapter?=null,run:suspend()->T):T=serial.withLock {
  val prior=source.stateSnapshot();val b=book?.variableMap?.toMap();val c=chapter?.variableMap?.toMap()
  try{RuntimeContext.run(context()){run().also{textState(source.stateSnapshot());textState(book?.variableMap.orEmpty());textState(chapter?.variableMap.orEmpty())}}}catch(e:Throwable){(scripts as?ResettableScriptPort)?.reset(codeHash(rawDefinition));source.replaceState(prior);if(b!=null)book.variableMap.apply{clear();putAll(b)};if(c!=null)chapter.variableMap.apply{clear();putAll(c)};throw e}
 }
 override suspend fun search(key:String,page:Int):List<Book> = transaction{require(key.length<=200&&page in 1..100);WebBook.searchBookAwait(source,key,page).map{it.toBook().also{b->textState(b.variableMap)}}}
 override suspend fun details(book:Book):Book=transaction(book){WebBook.getBookInfoAwait(source,book)}
 override suspend fun chapters(book:Book):List<BookChapter> =transaction(book){WebBook.getChapterListAwait(source,book,runPerJs=true).getOrThrow().also{require(it.size in 1..1000);it.forEach{c->textState(c.variableMap)}}}
 override suspend fun content(book:Book,chapter:BookChapter,nextChapterUrl:String?):String=transaction(book,chapter){WebBook.getContentAwait(source,book,chapter,nextChapterUrl,false).also{require(it.toByteArray().size<=524288)}}
 override fun encodeBook(book:Book)=runtimeJson.toJson(book)
 override fun decodeBook(raw:String)=runtimeJson.fromJson(raw,Book::class.java)
 override fun encodeChapter(chapter:BookChapter)=runtimeJson.toJson(chapter)
 override fun decodeChapter(raw:String)=runtimeJson.fromJson(raw,BookChapter::class.java)
 override fun sourceState()=source.stateSnapshot()
 override fun restoreSourceState(state:Map<String,String>)=source.replaceState(textState(state))
}
