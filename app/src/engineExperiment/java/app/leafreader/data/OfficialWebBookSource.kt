package app.leafreader.data

import android.app.Application
import app.leafreader.offline.*
import app.leafreader.webbook.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.json.*
import java.io.File
import kotlin.coroutines.coroutineContext
import app.leafreader.fulllegado.data.entities.Book as EngineBook

// Android's ICU regex rejects unescaped closing braces even where the host JVM accepts them.
private val officialPageTemplate=Regex("""<[^<>]*,[^<>]*>|\{\{[^}]*\bpage\b[^}]*\}\}""",RegexOption.IGNORE_CASE)
internal fun officialPageable(raw:String)=officialPageTemplate.containsMatchIn(raw)

/** Opt-in fixed WebBook adapter. Shares persisted invalidation, IO locks and queue policy with existing sources. */
class OfficialWebBookSource(app:Application,val definition:LegadoDefinition,
 private val connection:ConnectionState,private val wire:WireTransport,
 private val scripts:ScriptPort?=null,codeHashes:Set<String> = emptySet(),libraryHashes:Set<String> = emptySet(),private val anonymousGetOnly:Boolean=false,boundedChapterCleanup:Boolean=false,engineFactory:((String,RequestPort)->WebBookRuntime)?=null):IndependentBookSource {
 override val id=definition.id
 override val label=definition.name
 override val anonymousSessionPolicy=definition.anonymousSession==true
 override val independentOffline=definition.retainedRights
 override val supportsAutomaticDownload=definition.retainedRights
 override val canBrowse=false
 private val root=File(app.noBackupFilesDir,"legado-webbook-experiment-v1/$id").apply{mkdirs()}
 private val scope=LegadoOrigin.scope(definition.config.getString("bookSourceUrl"))
 private val io=IndependentSourceIo.forRoot(root)
 private val transactions=WebBookCacheTransactions(root)
 private val prefs=app.getSharedPreferences("webbook-cache-$id",0)
 @Volatile private var closed=false
 private var checkpoint:Long?=null
 private var activeBook:String?=null
 private val requestPort=object:RequestPort {
  override fun read(frame:RequestFrame):Reply=runBlocking(RuntimeContext.active().execution.minusKey(kotlin.coroutines.ContinuationInterceptor)) {
   ensureLive();checkDownloadPolicy()
   if(!connection.online)throw SourceProblem(FailureKind.NETWORK,"本章尚未缓存，请联网后再试",diagnostic="LW_OFFLINE")
   io.requests.withLock {
    ensureLive();checkDownloadPolicy()
    if(System.currentTimeMillis()<prefs.getLong("retry-after",0))throw SourceProblem(FailureKind.NETWORK,"来源暂不可用，请稍后重试",diagnostic="LW_BACKOFF")
    val gap=500-(System.currentTimeMillis()-io.lastRequest.get());if(gap>0)delay(gap);io.lastRequest.set(System.currentTimeMillis())
    val p=frame.resolved?.authorize(scope,frame.baseUrl)?:LegadoRequest.plan(frame.url,scope,frame.key.orEmpty(),frame.page?:1,sourceIdentity=definition.config.getString("bookSourceUrl"),baseUrl=frame.baseUrl,requireKey=frame.key!=null)
    if(anonymousGetOnly) require(
        frame.resolved == null && p.method == "GET" && p.body == null && p.headers.isEmpty() &&
            p.retries == 0 && !p.resetAnonymousSession
    ) { "DECLARATIVE_GET_ONLY" }
    if(p.resetAnonymousSession)(wire as?AnonymousSessionControl)?.resetAnonymousSession()
    val headers=if(frame.resolved!=null)p.headers else LegadoRequest.headers(definition.config.opt("header"),"header",definition.config.getString("bookSourceUrl"),true)+p.headers
    var retries=0
    suspend fun attempt():WireResponse {while(true){ensureLive();checkDownloadPolicy();try{return wire.execute(p.uri,p.method,headers,p.body,524288)}catch(e:java.io.IOException){if(e is SourceProblem||e is CatalogBackoff||e is javax.net.ssl.SSLException||e is java.net.ProtocolException||retries++>=p.retries)throw e;delay(500L*retries);ensureLive();checkDownloadPolicy()}}}
    val r=attempt()
    ensureLive();checkDownloadPolicy()
    if(r.status in setOf(401,403))throw SourceProblem(FailureKind.AUTH,"来源授权失效",diagnostic="LW_AUTH")
    if(r.status in setOf(429,503)){check(prefs.edit().putLong("retry-after",System.currentTimeMillis()+21600000).commit());throw SourceProblem(FailureKind.NETWORK,"来源暂不可用，请稍后重试",diagnostic="LW_BACKOFF")}
    if(r.status!=200)throw SourceProblem(FailureKind.NETWORK,"来源请求失败，请重试",diagnostic="LW_HTTP_${r.status}")
    check(r.bytes.size<=524288)
    val charset=when(Regex("(?i)charset=([^;\\s]+)").find(r.contentType.orEmpty())?.groupValues?.get(1)?.trim('"','\'')?.lowercase()){null,"utf-8","utf8"->Charsets.UTF_8;"gbk","gb2312"->java.nio.charset.Charset.forName("GBK");else->throw SourceProblem(FailureKind.UNSUPPORTED,"来源字符集不支持",diagnostic="LW_ENCODING")}
    val text=try{charset.newDecoder().decode(java.nio.ByteBuffer.wrap(r.bytes)).toString().removePrefix("\uFEFF")}catch(_:java.nio.charset.CharacterCodingException){throw SourceProblem(FailureKind.PROTOCOL,"来源响应编码无效",diagnostic="LW_ENCODING")}
    Reply(scope.resolve(r.finalUrl?:p.uri.toString()).toString(),text,r.status,r.finalUrl!=null&&r.finalUrl!=p.uri.toString())
   }
  }
 }
 private val runtimeConfig=definition.config
 private val chapterCleanup=if(boundedChapterCleanup)DeclarativeChapterCleanup.takeFrom(runtimeConfig)else null
 private val runtimeJson=if(chapterCleanup==null)definition.json else runtimeConfig.toString()
 private val engine:WebBookRuntime=engineFactory?.invoke(runtimeJson,requestPort)?:WebBookEngine(runtimeJson,requestPort,scripts,codeHashes,libraryHashes)
 init{(wire as?LegadoHttp)?.bindSource(definition.id,definition.anonymousSession==true)}
 private fun directory(book:String):File {require(book.matches(Regex("lg:[a-f0-9]{64}")));return File(root,book.substringAfter(':')).apply{mkdirs()}}
 private fun epoch(book:String)=prefs.getLong("epoch:$book",0)
 private fun ensureLive(){check(!closed);activeBook?.let{if(checkpoint!=epoch(it))throw CancellationException("Copy invalidated")}}
 private fun envelope(text:String)=JSONObject().put("sha256",digest(text)).put("data",text).toString()
 private fun read(f:File):String {check(f.length()<=2*1024*1024);val j=JSONObject(f.readText());val text=j.getString("data");check(digest(text)==j.getString("sha256")){"CACHE_HASH"};return text}
 private suspend fun publish(writes:Map<File,String>){val caller=coroutineContext;synchronized(io){transactions.publish(writes,activeBook,checkpoint){caller.ensureActive();if(caller[DownloadIntentGuard]?.allowed?.invoke()==false||caller[DownloadPolicy]?.allowed?.invoke()==false)throw DownloadStopped();ensureLive()}}}
 private suspend fun atomic(f:File,text:String)=publish(linkedMapOf(f to text))
 private fun statePayload()=JSONObject(engine.sourceState()).toString()
 private fun purgePending(book:String){
  val dir=directory(book);val metadata=runCatching{model(book)}.getOrNull();dir.listFiles()?.filter{it.name!="book.json"}?.forEach{check(it.deleteRecursively())}
  if(metadata!=null){metadata.infoHtml=null;metadata.tocHtml=null;metadata.tocUrl="";val tmp=File(dir,"book.json.tmp");java.io.FileOutputStream(tmp).use{it.write(envelope(engine.encodeBook(metadata)).toByteArray());it.fd.sync()};check(tmp.renameTo(File(dir,"book.json")))}else File(dir,"book.json").takeIf{it.exists()}?.let{check(it.delete())}
  check(prefs.edit().remove("clearing:$book").commit())
 }
 private fun recover(){synchronized(io){
  transactions.recover{book,version->book==null||version==epoch(book)&&!prefs.getBoolean("clearing:$book",false)}
  prefs.all.filter{it.key.startsWith("clearing:")&&it.value==true}.keys.map{it.removePrefix("clearing:")}.forEach(::purgePending)
 }}
 private suspend fun<T>operation(stage:String,book:String?=null,run:suspend()->T):T=withContext(Dispatchers.IO){io.catalog.withLock {
  check(!closed);recover();activeBook=book;checkpoint=book?.let(::epoch)
  try {
   ensureLive();coroutineContext.ensureActive();val state=File(root,"source-state.json")
   engine.restoreSourceState(if(state.isFile)JSONObject(state.readText()).let{j->j.keys().asSequence().associateWith{j.getString(it)}}else emptyMap())
   run().also{coroutineContext.ensureActive();ensureLive()}
  }catch(e:CancellationException){throw e}catch(e:SourceProblem){throw e}catch(e:DownloadStopped){throw e}
  catch(_:java.net.SocketTimeoutException){throw SourceProblem(FailureKind.NETWORK,"来源响应超时，请重试",diagnostic="LW_TIMEOUT")}
  catch(_:java.io.IOException){throw SourceProblem(FailureKind.NETWORK,"来源连接失败，请重试",diagnostic="LW_NETWORK")}
  catch(_:CatalogBackoff){throw SourceProblem(FailureKind.NETWORK,"来源暂不可用，请稍后重试",diagnostic="LW_BACKOFF")}
  catch(_:Exception){throw SourceProblem(FailureKind.PROTOCOL,"完整引擎暂未取得可读内容，请重试",diagnostic="LW_$stage")}
  finally{activeBook=null;checkpoint=null}
 }}
 private fun model(book:String)=engine.decodeBook(read(File(directory(book),"book.json")))
 private fun requestIdentity(raw:String):String {
  val normalized=Regex("\\s*,\\s*(?=\\{)").replaceFirst(raw,",")
  val p=if(engine.officialRequests)LegadoRequest(scope.resolve(normalized.substringBefore(",{")))else LegadoRequest.plan(normalized,scope,"",1,requireKey=false)
  val at=normalized.indexOf(",{");return p.uri.toString()+if(at>=0)normalized.substring(at)else ""
 }
 private fun book(b:EngineBook)=Book("lg:"+digest(scope.resolve(b.bookUrl).toString()),b.name,b.author.ifBlank{"作者未注明"},b.intro,label,0,0xFF78664F,"TXT",id)
 override suspend fun books()=emptyList<Book>()
 override suspend fun browse(query:String,cursor:String?):BookPage=operation("SEARCH") {
  if(query.isBlank())return@operation BookPage(emptyList());val at=cursor?.let{JSONObject(it).also{j->require(j.getString("query")==digest(query))}.getInt("page")}?:1
  require(at in 1..100);val rows=engine.search(query,at);val writes=linkedMapOf<File,String>()
  val result=rows.map{b->val item=book(b);val old=runCatching{model(item.id)}.getOrNull();if(old!=null){old.name=b.name;old.author=b.author;old.intro=b.intro;old.coverUrl=b.coverUrl?:old.coverUrl;writes[File(directory(item.id),"book.json")]=envelope(engine.encodeBook(old))}else writes[File(directory(item.id),"book.json")]=envelope(engine.encodeBook(b));item}
  writes[File(root,"source-state.json")]=statePayload();publish(writes);val next=if(rows.isNotEmpty()&&at<100&&(if(engine.officialRequests)officialPageable(definition.config.getString("searchUrl"))else LegadoRequest.pageable(definition.config.getString("searchUrl"))))JSONObject().put("query",digest(query)).put("page",at+1).toString()else null
  BookPage(result,next,next!=null)
 }

 private suspend fun detailsLocked(book:String):EngineBook {val b=model(book);if(b.tocUrl.isBlank()){engine.details(b);scope.resolve(b.tocUrl);publish(linkedMapOf(File(directory(book),"book.json") to envelope(engine.encodeBook(b)),File(root,"source-state.json") to statePayload()))};return b}
 override suspend fun details(book:Book):Book=operation("DETAIL",book.id){this@OfficialWebBookSource.book(detailsLocked(book.id))}
 private suspend fun tocLocked(book:String):JSONArray {
  val f=File(directory(book),"toc.json");if(f.isFile)return JSONArray(read(f));val b=detailsLocked(book);val cs=engine.chapters(b)
  val entries=cs.map{c->JSONObject().put("title",c.title).put("url",requestIdentity(c.getAbsoluteURL())).put("model",engine.encodeChapter(c))}
  val version=digest(entries.joinToString("|"){JSONObject().put("title",it.getString("title")).put("url",it.getString("url")).toString()});val a=JSONArray();entries.forEach{it.put("id","lgc:${version.take(16)}:${digest(it.getString("url")).take(32)}");a.put(it)}
  require(a.length() in 1..1000&&entries.map{it.getString("id")}.distinct().size==entries.size)
  publish(linkedMapOf(File(directory(book),"book.json") to envelope(engine.encodeBook(b)),f to envelope(a.toString()),File(root,"source-state.json") to statePayload()));OfflineEvents.changed();return a
 }
 override suspend fun chapters(bookId:String):List<ChapterRef> =operation("TOC",bookId){val a=tocLocked(bookId);(0 until a.length()).map{val j=a.getJSONObject(it);ChapterRef(j.getString("id"),j.getString("title"))}}
 private suspend fun chapterLocked(book:String,chapter:String):Chapter {
  val a=tocLocked(book);val i=(0 until a.length()).firstOrNull{a.getJSONObject(it).getString("id")==chapter}?:throw SourceProblem(FailureKind.VERSION,"原章节已失效，请打开目录",diagnostic="LW_CHAPTER_VERSION")
  val f=File(directory(book),"chapter-${digest(chapter)}.json");val ref=a.getJSONObject(i)
  if(f.isFile)return Chapter(chapter,ref.getString("title"),listOf(read(f)),headingOnly=true)
  val b=model(book);val c=engine.decodeChapter(ref.getString("model"));val next=if(i+1<a.length())a.getJSONObject(i+1).getString("url")else null
  val body=DeclarativeChapterCleanup.apply(engine.content(b,c,next),chapterCleanup);PureExpression.validText(body);require(body.isNotBlank());coroutineContext.ensureActive();checkDownloadPolicy();ensureLive()
  ref.put("model",engine.encodeChapter(c));publish(linkedMapOf(File(directory(book),"book.json") to envelope(engine.encodeBook(b)),File(directory(book),"toc.json") to envelope(a.toString()),File(root,"source-state.json") to statePayload(),f to envelope(body)));OfflineEvents.changed()
  return Chapter(chapter,c.title,listOf(body),headingOnly=true)
 }
 override suspend fun chapter(bookId:String,chapterId:String):Chapter=operation("CONTENT",bookId){chapterLocked(bookId,chapterId)}
 override suspend fun thumbnail(bookId:String):android.graphics.Bitmap?=null
 private fun statusLocked(book:String):OfflineStatus {
  val f=File(directory(book),"toc.json");if(!f.isFile)return OfflineStatus();val a=JSONArray(read(f));val count=(0 until a.length()).count{j->val c=File(directory(book),"chapter-${digest(a.getJSONObject(j).getString("id"))}.json");c.isFile&&runCatching{read(c)}.isSuccess}
  val marker=File(directory(book),"complete");val valid=marker.isFile&&(marker.readText()=="v1"||marker.readText()==digest(a.toString()))
  return OfflineStatus(count,a.length(),count==a.length()&&valid)
 }
 override suspend fun status(bookId:String):OfflineStatus=operation("STATUS",bookId){statusLocked(bookId)}
 override suspend fun chapterStatus(book:String,chapter:String)=operation("STATUS",book){val f=File(directory(book),"chapter-${digest(chapter)}.json");if(f.isFile&&runCatching{read(f)}.isSuccess)"可离线读"else"未缓存"}
 override suspend fun download(bookId:String,allowMetered:Boolean)=operation("DOWNLOAD",bookId){
  if(!allowMetered&&(!connection.wifi||!connection.online))throw SourceProblem(FailureKind.NETWORK,"等待 Wi-Fi",diagnostic="LW_WIFI")
  val a=tocLocked(bookId);for(i in 0 until a.length()){coroutineContext.ensureActive();checkDownloadPolicy();ensureLive();if(!allowMetered&&!connection.wifi)throw DownloadStopped();chapterLocked(bookId,a.getJSONObject(i).getString("id"))}
  checkDownloadPolicy();ensureLive();val final=JSONArray(read(File(directory(bookId),"toc.json")));atomic(File(directory(bookId),"complete"),digest(final.toString()));check(statusLocked(bookId).complete);OfflineEvents.changed()
 }
 override suspend fun clear(bookId:String) {
  require(bookId.matches(Regex("lg:[a-f0-9]{64}")))
  // Persist invalidation and cleanup intent before awaiting active IO; replayed after a process restart.
  synchronized(io){check(prefs.edit().putLong("epoch:$bookId",epoch(bookId)+1).putBoolean("clearing:$bookId",true).commit())}
  withContext(Dispatchers.IO){io.catalog.withLock{recover();OfflineEvents.changed()}}
 }
 override fun close(){closed=true;(engine as?AutoCloseable)?.close();(scripts as?AutoCloseable)?.close();(wire as?AnonymousSessionControl)?.closeAnonymousSession()}
}
