package app.leafreader.data

import android.content.Context
import android.graphics.Bitmap
import app.leafreader.offline.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

@android.annotation.SuppressLint("ApplySharedPref")
class LegadoSources(context:Context,private val review:(String,Boolean)->LegadoImportResult={s,r->LegadoRuntimeRegistry.review(s,r)}) {
    private val prefs=context.getSharedPreferences("legado-sources-v1",Context.MODE_PRIVATE)
    fun all():List<LegadoDefinition> = runCatching{val a=JSONArray(prefs.getString("items","[]"));(0 until a.length()).flatMap{ i->runCatching{review(a.getJSONObject(i).getString("rules"),a.getJSONObject(i).getBoolean("rights")).let{if(it.rejected.isEmpty())it.accepted.map{d->d.copy(anonymousSession=a.getJSONObject(i).opt("anonymousSession")as?Boolean)}else emptyList()}}.getOrDefault(emptyList())}}.getOrDefault(emptyList())
    fun effective(definitions:List<LegadoDefinition>):List<LegadoDefinition>{val old=all().associateBy{it.id};return definitions.map{d->if(d.anonymousSession==null)d.copy(anonymousSession=old[d.id]?.anonymousSession)else d}}
    fun save(definitions:List<LegadoDefinition>):Boolean {
        val byId=all().associateByTo(linkedMapOf()){it.id};for(d in definitions){val old=byId[d.id];byId[d.id]=if(d.anonymousSession==null&&old!=null)d.copy(anonymousSession=old.anonymousSession)else d};val rows=byId.values.toList();if(rows.size>1000||rows.sumOf{it.json.toByteArray().size}>12*1024*1024)ruleError("最多保存 1000 个来源 / 12 MB 规则；本次未写入")
        return prefs.edit().putString("items",JSONArray().apply{rows.forEach{put(JSONObject().put("rules",it.json).put("rights",it.retainedRights).apply{if(it.anonymousSession!=null)put("anonymousSession",it.anonymousSession)})}}.toString()).commit()
    }
}

/** An accountless, pinned-TOC text source. Never uses the BookHub transport/session. */
@android.annotation.SuppressLint("ApplySharedPref")
class LegadoSource(context:Context,val definition:LegadoDefinition,private val network:ConnectionState=AndroidConnectionState(context),transport:WireTransport?=null):IndependentBookSource {
    private val scope=CatalogOrigin(definition.origin)
    private val wire=transport?:LegadoHttp(scope,anonymousSessionEnabled=definition.anonymousSession==true,sourceIdentity=definition.id)
    init{(wire as? LegadoHttp)?.bindSource(definition.id,definition.anonymousSession==true)}
    override fun close(){(wire as? AnonymousSessionControl)?.closeAnonymousSession()}
    private val config=definition.config
    private val core=definition.usesGplCore
    override val anonymousSessionPolicy:Boolean get()=definition.anonymousSession==true
    override val supportsAutomaticDownload:Boolean get()=definition.retainedRights
    override val id=definition.id
    override val label=definition.name
    override val independentOffline=definition.retainedRights
    override val canBrowse=false
    override val kindLabel="Legado 基础 · 无需登录"
    private val root=File(context.noBackupFilesDir,"legado-text-v1/$id").apply{mkdirs()}
    private val prefs=context.getSharedPreferences("legado-cache-$id",Context.MODE_PRIVATE)
    private val sharedIo=IndependentSourceIo.forRoot(root)
    private val requestLock=sharedIo.requests
    private var lastRequest:Long
        get()=sharedIo.lastRequest.get()
        set(value){sharedIo.lastRequest.set(value)}
    private val locks=sharedIo.books
    private val thumb=object:android.util.LruCache<String,Bitmap>(2*1024*1024){override fun sizeOf(k:String,v:Bitmap)=v.allocationByteCount}
    private val fingerprints=linkedMapOf<String,MutableMap<Int,String>>()
    private fun problem(message:String,kind:FailureKind=FailureKind.PROTOCOL,code:String="LG_PROTOCOL"):Nothing=throw SourceProblem(kind,message,diagnostic=code)
    private fun directory(book:String):File {if(!book.matches(Regex("lg:[a-f0-9]{64}")))problem("书籍标识无效");return File(root,book.substringAfter(':')).apply{mkdirs()}}
    private fun lock(book:String)=locks.getOrPut(book){Mutex()}
    private fun epoch(book:String)=prefs.getLong("epoch:$book",0)
    private fun hash(b:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
    private suspend fun fetch(url:String,cap:Int=512*1024,request:LegadoRequest?=null):WireResponse=requestLock.withLock {
        coroutineContext.ensureActive();if(!network.online)problem("当前离线，这部分尚未缓存",FailureKind.NETWORK,"LG_OFFLINE")
        if(request?.resetAnonymousSession==true)(wire as? AnonymousSessionControl)?.resetAnonymousSession()
        if(System.currentTimeMillis()<prefs.getLong("retry-after",0))problem("来源暂不可用，请稍后重试",FailureKind.NETWORK,"LG_BACKOFF")
        checkDownloadPolicy();val wait=500-(System.currentTimeMillis()-lastRequest);if(wait>0)delay(wait);lastRequest=System.currentTimeMillis()
        suspend fun attempt():WireResponse {
            var retries=0
            while(true){
                coroutineContext.ensureActive();checkDownloadPolicy();if(!network.online)problem("当前离线，这部分尚未缓存",FailureKind.NETWORK,"LG_OFFLINE")
                try{return wire.execute(scope.resolve(url),request?.method?:"GET",LegadoRequest.headers(config.opt("header"),"header",config.getString("bookSourceUrl"),true)+mapOf("Accept" to "text/html,application/json;q=0.9,image/*;q=0.5")+(request?.headers?:emptyMap()),request?.body,cap)}catch(e:java.io.IOException){
                    if(e is SourceProblem||e is CatalogBackoff||e is javax.net.ssl.SSLException||e is java.net.ProtocolException||retries>=(request?.retries?:0))throw e
                    coroutineContext.ensureActive();retries++;delay(500L*retries)
                    val gap=500-(System.currentTimeMillis()-lastRequest);if(gap>0)delay(gap);lastRequest=System.currentTimeMillis()
                }
            }
        }
        val response=try{attempt()}catch(e:CatalogBackoff){prefs.edit().putLong("retry-after",System.currentTimeMillis()+e.waitMillis).commit();problem("来源暂不可用，请稍后重试",FailureKind.NETWORK,"LG_BACKOFF")}catch(e:SourceProblem){throw e}catch(e:java.net.SocketTimeoutException){problem("来源响应超时，请重试",FailureKind.NETWORK,"LG_TIMEOUT")}catch(e:java.io.IOException){problem("来源连接失败，请重试",FailureKind.NETWORK,"LG_NETWORK")}
        checkDownloadPolicy()
        if(response.status in setOf(401,403))problem("来源要求授权；本版不执行登录或凭据规则",FailureKind.AUTH,"LG_AUTH")
        if(response.status in setOf(429,503)){prefs.edit().putLong("retry-after",System.currentTimeMillis()+21600_000).commit();problem("来源暂不可用，请稍后重试",FailureKind.NETWORK,"LG_BACKOFF")}
        if(response.status!=200)problem("来源请求失败，请重试",FailureKind.NETWORK,"LG_HTTP_${response.status}")
        if(response.bytes.size>cap)problem("来源资源大小超限",code="LG_SIZE");response
    }
    private fun text(response:WireResponse):String {
        val declared=Regex("(?i)charset=([^;\\s]+)").find(response.contentType.orEmpty())?.groupValues?.get(1)?.trim('\"','\'')?.lowercase()
        val charset=when(declared){null,"utf-8","utf8"->Charsets.UTF_8;"gbk","gb2312"->java.nio.charset.Charset.forName("GBK");else->problem("来源响应字符集不支持",FailureKind.UNSUPPORTED,"LG_ENCODING")}
        return try{charset.newDecoder().decode(java.nio.ByteBuffer.wrap(response.bytes)).toString().removePrefix("\uFEFF")}catch(_:java.nio.charset.CharacterCodingException){problem("来源响应编码无效",FailureKind.PROTOCOL,"LG_ENCODING")}
    }
    private data class PageResult(val document:Any,val url:String)
    private data class InfoPage(val page:PageResult,val epoch:Long,val until:Long)
    private val infoPages=object:LinkedHashMap<String,InfoPage>(4,.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,InfoPage>?)=size>2}
    private suspend fun page(url:String,request:LegadoRequest?=null):PageResult {val response=fetch(url,request=request);val final=scope.resolve(response.finalUrl?:url,url).toString();return PageResult(if(core)GplRule.document(text(response))else GplRule.legacyDocument(text(response)),final)}
    private fun rules(group:String)=config.getJSONObject(group)
    private fun variableData(j:JSONObject):JSONObject? {if(!j.has("ruleVariables"))return null;val v=j.optJSONObject("ruleVariables")?:problem("本机变量记录无效",code="LG_CACHE");return try{DeclarativeState.copy(v)}catch(_:SourceProblem){problem("本机变量记录无效",code="LG_CACHE")}}
    private fun statePage(doc:Any,variables:DeclarativeState.Variables,url:String)=DeclarativeState.Page(doc,variables,url,config.getString("bookSourceUrl"),core)
    private fun value(page:DeclarativeState.Page,group:String,key:String)=page.value(rules(group).optString(key))
    private fun resolve(raw:String,base:String)=scope.resolve(if(raw.startsWith('?'))base.substringBefore('?')+raw else raw,base).toString()
    private fun bookId(url:String)="lg:"+digest(url)
    private fun localJson(file:File):JSONObject {if(file.length()>1024*1024)problem("本机记录大小超限",code="LG_CACHE");val t=JSONTokener(file.readText());val j=t.nextValue()as?JSONObject?:problem("本机缓存格式无效",code="LG_CACHE");if(t.nextClean().code!=0)problem("本机缓存格式无效",code="LG_CACHE");return j}
    private fun meta(book:String):JSONObject=try{val j=localJson(File(directory(book),"metadata.json"));if(bookId(j.getString("url"))!=book)problem("书目记录不匹配");scope.resolve(j.getString("url"));j}catch(e:SourceProblem){throw e}catch(_:Exception){problem("缺少书目记录，请重新搜索此来源",FailureKind.NETWORK,"LG_METADATA")}
    private fun asBook(book:String,j:JSONObject)=Book(book,j.getString("name"),j.optString("author").ifBlank{"作者未注明"},j.optString("intro"),label,0,0xFF78664F,"TXT",id)
    override suspend fun books():List<Book> = emptyList()
    override suspend fun browse(query:String,cursor:String?):BookPage=withContext(Dispatchers.IO) {
        if(query.isBlank())return@withContext BookPage(emptyList())
        if(query.length>200)problem("关键词过长")
        val q=digest(query);val c=cursor?.let{try{JSONObject(it)}catch(_:Exception){problem("搜索分页无效")}}
        val at=c?.optInt("page",0)?:1;if(at !in 1..100 || c!=null&&c.optString("query")!=q)problem("搜索分页已失效",FailureKind.VERSION)
        val template=config.getString("searchUrl")
        fun searchPlan(n:Int)=LegadoRequest.plan(template,scope,query,n,sourceIdentity=config.getString("bookSourceUrl"))
        fun searchUrl(n:Int)=searchPlan(n).uri.toString()
        val requested=c?.optString("url")?.takeIf{it.isNotBlank()}?.let{scope.resolve(it).toString()}?:searchUrl(at)
        val plan=searchPlan(at);if(plan.method=="POST"&&requested!=plan.uri.toString())problem("POST 搜索分页目标不匹配",code="LG_PAGE_AMBIGUOUS")
        val response=page(requested,plan.copy(uri=scope.resolve(requested)));val url=response.url;val doc=response.document;
        val pattern=config.optString("bookUrlPattern");if(pattern.isNotBlank()&&com.google.re2j.Pattern.compile(pattern).matcher(url).matches()){
            val book=bookId(url);val result=lock(book).withLock{val j=parseDetail(JSONObject().put("url",url).put("name","").put("author","").put("intro",""),response);if(j.getString("name").isBlank())null else{publishDetail(book,j,response,epoch(book));asBook(book,j)}};return@withContext BookPage(listOfNotNull(result))
        }
        val searchVariables=DeclarativeState.Variables();val searchPage=statePage(doc,searchVariables,url);val nodes=searchPage.nodes(rules("ruleSearch").getString("bookList"),true);if(nodes.size>200)problem("单页搜索条目过多",code="LG_SIZE")
        val seenBooks=hashSetOf<String>()
        val books=nodes.mapNotNull{n->
            val variables=DeclarativeState.Variables(searchVariables.snapshot());val row=statePage(n,variables,url)
            val name=value(row,"ruleSearch","name").trim().take(600);if(name.isBlank())return@mapNotNull null;variables.bookName=name
            val author=value(row,"ruleSearch","author").take(600);variables.bookAuthor=author;val intro=org.jsoup.Jsoup.parse(value(row,"ruleSearch","intro")).text().take(4000);val art=value(row,"ruleSearch","coverUrl")
            val href=value(row,"ruleSearch","bookUrl");if(href.isBlank())problem("搜索规则未取到链接",code="LG_FIELDS");val target=resolve(href,url)
            val book=bookId(target);if(!seenBooks.add(book))return@mapNotNull null
            lock(book).withLock {val old=runCatching{meta(book)}.getOrNull();val j=old?:JSONObject().put("url",target)
            if(old?.optBoolean("detail",false)!=true){j.put("name",name).put("author",author).put("intro",intro);if(variables.snapshot().length()>0)j.put("ruleVariables",variables.snapshot());if(art.isNotBlank())runCatching{resolve(art,url)}.getOrNull()?.let{j.put("cover",it)};atomic(File(directory(book),"metadata.json"),j.toString().toByteArray())}
            asBook(book,j)}
        }
        val stamp=digest(books.joinToString("|"){it.id})
        synchronized(fingerprints){if(at==1)fingerprints[q]=mutableMapOf();val seen=fingerprints.getOrPut(q){mutableMapOf()};if(at>1&&books.isNotEmpty()&&stamp in seen.filterKeys{it!=at}.values)problem("来源分页重复，请重新搜索",code="LG_PAGE_LOOP");seen[at]=stamp;while(fingerprints.size>4)fingerprints.remove(fingerprints.keys.first())}
        val advertised=value(searchPage,"ruleSearch","nextUrl")
        val next=if(books.isEmpty()||at>=100)null else if(advertised.isNotBlank())resolve(advertised,url)else if(LegadoRequest.pageable(template))searchUrl(at+1)else null
        BookPage(books, next?.let{JSONObject().put("query",q).put("page",at+1).put("url",it).toString()},next!=null)
    }
    private fun parseDetail(j:JSONObject,original:PageResult):JSONObject {
        val variables=DeclarativeState.Variables(variableData(j),j.getString("name"),bookAuthor=j.optString("author"));val current=statePage(original.document,variables,original.url);val init=rules("ruleBookInfo").optString("init");if(init.isNotBlank())current.context=current.nodes(init,allowPutOnly=core).firstOrNull()?:problem("详情 init 未找到内容",code="LG_FIELDS")
        for(k in listOf("name","author","intro")){val v=value(current,"ruleBookInfo",k).trim();if(v.isNotEmpty())j.put(k,if(k=="intro")org.jsoup.Jsoup.parse(v).text().take(4000)else v.take(600));if(k=="name")variables.bookName=j.getString("name");if(k=="author")variables.bookAuthor=j.optString("author")}
        val cover=value(current,"ruleBookInfo","coverUrl");if(cover.isNotBlank())runCatching{resolve(cover,original.url)}.getOrNull()?.let{j.put("cover",it)}
        val toc=value(current,"ruleBookInfo","tocUrl");j.put("toc",if(toc.isBlank())original.url else resolve(toc,original.url)).put("detail",true);if(variables.snapshot().length()>0)j.put("ruleVariables",variables.snapshot());return j
    }
    private fun publishDetail(book:String,j:JSONObject,original:PageResult,generation:Long) {
        if(generation!=epoch(book))throw CancellationException("Source copy invalidated")
        atomic(File(directory(book),"metadata.json"),j.toString().toByteArray())
        if(j.getString("toc")==original.url)synchronized(infoPages){infoPages[book]=InfoPage(original,generation,System.nanoTime()+300_000_000_000L)}
    }
    private suspend fun detailLocked(book:String):JSONObject {
        val j=meta(book);if(j.optBoolean("detail",false))return j
        val generation=epoch(book);val original=page(j.getString("url"));parseDetail(j,original);coroutineContext.ensureActive();publishDetail(book,j,original,generation);return j
    }
    override suspend fun details(book:Book):Book=withContext(Dispatchers.IO){lock(book.id).withLock {asBook(book.id,detailLocked(book.id))}}
    private suspend fun tocLocked(book:String):JSONObject {
        val f=File(directory(book),"toc.json");if(f.isFile)return readToc(f)
        val generation=epoch(book);val j=detailLocked(book);val variables=DeclarativeState.Variables(variableData(j),j.getString("name"),bookAuthor=j.optString("author"));var url=j.getString("toc")
        // Each generated ASCII chapter id adds 61 bytes; reserve one array separator.
        val visited=mutableSetOf<String>();var pages=0;var tocBytes=0;val entries=mutableListOf<JSONObject>();val rawList=rules("ruleToc").getString("chapterList");val reversed=core&&rawList.startsWith("-");val listRule=if(core)rawList.removePrefix("-").removePrefix("+")else rawList
        while(true) {
            coroutineContext.ensureActive();if(!visited.add(url))problem("目录分页循环，未保存不完整目录",code="LG_PAGE_LOOP")
            if(++pages>20)problem("目录分页超过 20 页限制，未保存不完整目录",FailureKind.UNSUPPORTED,"LG_PAGE_LIMIT")
            val loaded=if(pages==1)synchronized(infoPages){infoPages[book]?.takeIf{it.epoch==generation&&it.until>System.nanoTime()&&it.page.url==url}?.page}?:page(url)else page(url);if(loaded.url!=url&&!visited.add(loaded.url))problem("目录分页循环",code="LG_PAGE_LOOP");url=loaded.url;val current=statePage(loaded.document,variables,url);val nodes=current.nodes(listRule,true);val next=nextPage(current,"ruleToc","nextTocUrl",url)
            if(nodes.isEmpty())problem("目录规则未取到章节",FailureKind.EMPTY,"LG_TOC_EMPTY")
            if(entries.size+nodes.size>1000)problem("目录超过 1000 章限制",FailureKind.UNSUPPORTED,"LG_SIZE")
            entries+=nodes.mapIndexed{index,n->
                val chapterVariables=variables.forkChapter("");val row=statePage(n,chapterVariables,url)
                val title=value(row,"ruleToc","chapterName").trim().take(600);chapterVariables.chapterTitle=title
                val href=value(row,"ruleToc","chapterUrl");val marker=if(core)value(row,"ruleToc","isVolume").trim()else ""
                val volume=core&&marker.isNotEmpty()&&marker !in setOf("0","false","null")
                if(title.isBlank()||!core&&href.isBlank())problem("目录规则未取到章名或链接",code="LG_FIELDS")
                val target=if(volume&&href.isBlank())scope.origin+"/.leafreader-volume/"+digest("$title|${entries.size+index}")else if(core&&href.isBlank())url else resolve(href,url)
                JSONObject().put("title",title).put("url",target).apply{
                    if(core)put("volume",volume)
                    if(chapterVariables.snapshot().length()>0)put("ruleVariables",chapterVariables.snapshot())
                    tocBytes+=toString().toByteArray().size+62;if(tocBytes>1024*1024)problem("目录缓存编码后过大",FailureKind.UNSUPPORTED,"LG_SIZE")
                }
            }
            if(next==null)break;url=next
        }
        if(reversed)entries.reverse()
        if(entries.map{it.getString("url")}.distinct().size!=entries.size)problem("目录重复链接不在基础规则支持范围",FailureKind.UNSUPPORTED,"LG_TOC_DUPLICATE")
        val version=digest(entries.joinToString("|"){JSONObject().put("title",it.getString("title")).put("url",it.getString("url")).toString()});val a=JSONArray();entries.forEach{e->e.put("id","lgc:${version.take(16)}:${digest(e.getString("url")).take(32)}");a.put(e)}
        val result=JSONObject().put("version",version).put("chapters",a);if(variables.snapshot().length()>0)result.put("ruleVariables",variables.snapshot());if(result.has("ruleVariables")||entries.any{it.has("ruleVariables")})result.put("stateSha256",tocStateHash(result))
        coroutineContext.ensureActive();if(generation!=epoch(book))throw CancellationException("TOC invalidated")
        if(core)result.put("coreVersion",1).put("coreSha256",coreHash(result))
        val payload=result.toString().toByteArray();if(payload.size>1024*1024)problem("目录缓存编码后过大",FailureKind.UNSUPPORTED,"LG_SIZE");atomic(f,payload);synchronized(infoPages){infoPages.remove(book)};OfflineEvents.changed();return result
    }
    private fun nextPage(doc:DeclarativeState.Page,group:String,key:String,current:String):String? {
        val raw=value(doc,group,key).trim();if(raw.isBlank())return null
        if(raw.contains('\n'))problem("分页规则返回多个目标",code="LG_PAGE_AMBIGUOUS")
        // URI.resolve on Android/JDK can drop the last path segment for a query-only reference.
        val target=if(raw.startsWith("?"))current.substringBefore('?')+raw else raw
        val next=scope.resolve(target,current).toString()
        if(next==current)problem("分页规则指回当前页",code="LG_PAGE_LOOP")
        return next
    }
    private fun coreHash(toc:JSONObject)=digest(entries(toc).joinToString("|"){r->JSONObject().put("id",r.getString("id")).put("title",r.getString("title")).put("url",r.getString("url")).put("volume",r.getBoolean("volume")).toString()})
    private fun tocStateHash(toc:JSONObject):String=digest(DeclarativeState.copy(variableData(toc)).toString()+"|"+entries(toc).joinToString("|"){DeclarativeState.copy(variableData(it)).toString()})
    private fun readToc(f:File):JSONObject=try{if(f.length()>1024*1024)problem("本机目录过大");val j=localJson(f);val a=j.getJSONArray("chapters");if(a.length() !in 1..1000)problem("本机目录不完整");val rows=(0 until a.length()).map{a.getJSONObject(it)}
        if(core&&(j.optInt("coreVersion")!=1||j.optString("coreSha256")!=coreHash(j)))problem("本机目录属性校验失败",code="LG_CACHE")
        val expected=digest(rows.joinToString("|"){JSONObject().put("title",it.getString("title")).put("url",it.getString("url")).toString()});if(j.getString("version")!=expected)problem("本机目录校验失败")
        if(j.has("ruleVariables")||rows.any{it.has("ruleVariables")})if(j.optString("stateSha256")!=tocStateHash(j))problem("本机目录变量校验失败",code="LG_CACHE")
        for(r in rows)if(r.getString("id")!="lgc:${expected.take(16)}:${digest(r.getString("url")).take(32)}")problem("本机章节标识无效");j
    }catch(e:SourceProblem){throw e}catch(_:Exception){problem("本机目录损坏，请清除本书下载后重新取得",code="LG_CACHE")}
    private fun entries(toc:JSONObject)=(0 until toc.getJSONArray("chapters").length()).map{toc.getJSONArray("chapters").getJSONObject(it)}
    override suspend fun chapters(bookId:String):List<ChapterRef> = withContext(Dispatchers.IO){lock(bookId).withLock {entries(tocLocked(bookId)).map{ChapterRef(it.getString("id"),it.getString("title"))}}}
    override suspend fun initialReading(bookId:String,chapters:List<ChapterRef>):InitialReading {
        if(!core)return super.initialReading(bookId,chapters)
        val first=withContext(Dispatchers.IO){lock(bookId).withLock{entries(tocLocked(bookId)).firstOrNull{!it.getBoolean("volume")}?.getString("id")}}
            ?:problem("目录只有卷标题，未找到正文章节",FailureKind.EMPTY,"LG_TOC_EMPTY")
        return InitialReading(chapter(bookId,first))
    }
    private fun chapterFile(book:String,chapter:String)=File(directory(book),"chapter-${digest(chapter)}.json")
    private fun localChapter(book:String,row:JSONObject):Chapter? {
        if(core&&row.getBoolean("volume"))return Chapter(row.getString("id"),row.getString("title"),listOf(row.getString("title")),headingOnly=true)
        val f=chapterFile(book,row.getString("id"));if(!f.isFile)return null
        try{if(f.length()>1024*1024)problem("本机章节过大");val j=localJson(f);val text=j.getString("text");if(j.getString("id")!=row.getString("id")||j.getString("sha256")!=hash(text.toByteArray())||text.isBlank())problem("本机章节校验失败",code="LG_CACHE");return Chapter(row.getString("id"),row.getString("title"),listOf(text),headingOnly=true)}catch(e:SourceProblem){throw e}catch(_:Exception){problem("本机章节损坏，请清除下载后重试",code="LG_CACHE")}
    }
    override suspend fun chapter(bookId:String,chapterId:String):Chapter=withContext(Dispatchers.IO){lock(bookId).withLock {
        val toc=tocLocked(bookId);val row=entries(toc).firstOrNull{it.getString("id")==chapterId}?:problem("原章节已失效，请主动选择目录；原进度保留",FailureKind.VERSION,"LG_VERSION")
        localChapter(bookId,row)?.let{return@withLock it};val generation=epoch(bookId)
        val metadata=meta(bookId);val variables=DeclarativeState.Variables(variableData(toc)?:variableData(metadata),metadata.getString("name"),bookAuthor=metadata.optString("author")).forkChapter(row.getString("title"),variableData(row))
        var url=row.getString("url");val visited=mutableSetOf<String>();val parts=mutableListOf<String>();var size=0;var pages=0
        while(true) {
            coroutineContext.ensureActive();if(!visited.add(url))problem("正文分页循环，未保存不完整章节",code="LG_PAGE_LOOP")
            if(++pages>12)problem("正文分页超过 12 页限制，未保存不完整章节",FailureKind.UNSUPPORTED,"LG_PAGE_LIMIT")
            val loaded=page(url);if(loaded.url!=url&&!visited.add(loaded.url))problem("正文分页循环",code="LG_PAGE_LOOP");url=loaded.url;val doc=statePage(loaded.document,variables,url);val part=doc.content(rules("ruleContent").getString("content"))
            if(part.isBlank())problem("正文规则未取到文字；本版不显示脚本或图片正文",FailureKind.EMPTY,"LG_CONTENT_EMPTY")
            size+=part.toByteArray().size+2;if(size>512*1024)problem("章节正文大小超限",FailureKind.UNSUPPORTED,"LG_SIZE")
            parts+=part
            val next=nextPage(doc,"ruleContent","nextContentUrl",url)?:break
            val ordered=entries(toc);val at=ordered.indexOfFirst{it.getString("id")==chapterId}
            if((if(core)ordered.drop(at+1).firstOrNull{!it.getBoolean("volume")}else ordered.getOrNull(at+1))?.getString("url")==next)break
            if(ordered.any{it.getString("id")!=chapterId&&it.getString("url")==next})problem("正文分页指向非相邻章节，已停止",code="LG_PAGE_CHAPTER")
            url=next
        }
        val rawBody=parts.joinToString("\n\n");val cleaning=rules("ruleContent").optString("replaceRegex");val body=(if(core)GplCleanup.apply(rawBody,cleaning,variables.bookName,variables.bookAuthor,variables.chapterTitle.orEmpty())else SafeClean.apply(rawBody,cleaning)).trim()
        if(body.isBlank())problem("清理后没有正文，未写入缓存",FailureKind.EMPTY,"LG_CONTENT_EMPTY")
        if(body.toByteArray().size>512*1024)problem("章节正文大小超限",FailureKind.UNSUPPORTED,"LG_SIZE")
        coroutineContext.ensureActive();if(generation!=epoch(bookId))throw CancellationException("Chapter invalidated")
        val payload=JSONObject().put("id",chapterId).put("text",body).put("sha256",hash(body.toByteArray())).toString().toByteArray()
        if(payload.size>1024*1024)problem("章节缓存编码后过大",FailureKind.UNSUPPORTED,"LG_SIZE")
        val dir=directory(bookId);if((dir.listFiles()?.filter{it.name.startsWith("chapter-")}?.sumOf{it.length()}?:0)+payload.size>64L*1024*1024)problem("此书缓存超过 64 MB 限制",FailureKind.UNSUPPORTED,"LG_SIZE")
        atomic(chapterFile(bookId,chapterId),payload);OfflineEvents.changed();Chapter(chapterId,row.getString("title"),listOf(body),headingOnly=true)
    }}
    override suspend fun chapterStatus(book:String,chapter:String):String=withContext(Dispatchers.IO){lock(book).withLock{try{val f=File(directory(book),"toc.json");val row=if(f.isFile)entries(readToc(f)).firstOrNull{it.getString("id")==chapter}else null;if(row!=null&&localChapter(book,row)!=null)"可离线读"else"未缓存"}catch(e:CancellationException){throw e}catch(_:Exception){"缓存损坏"}}}
    override suspend fun status(book:String):OfflineStatus=withContext(Dispatchers.IO){lock(book).withLock {
        val f=File(directory(book),"toc.json");if(!f.isFile)return@withLock OfflineStatus()
        try{val rows=entries(readToc(f)).filter{!core||!it.getBoolean("volume")};val saved=rows.count{runCatching{localChapter(book,it)!=null}.getOrDefault(false)};OfflineStatus(saved,rows.size,rows.isNotEmpty()&&saved==rows.size)}catch(e:CancellationException){throw e}catch(_:Exception){OfflineStatus()}
    }}
    override suspend fun download(book:String,allowMetered:Boolean) {
        if(!allowMetered&&!network.wifi)problem("请连接不计费 Wi-Fi 或明确允许流量",FailureKind.NETWORK,"LG_WIFI")
        val generation=epoch(book)
        withContext(DownloadPolicy{(allowMetered||network.wifi)&&generation==epoch(book)}){
            val refs=chapters(book)
            val readable=if(core)withContext(Dispatchers.IO){lock(book).withLock{entries(tocLocked(book)).filterNot{it.getBoolean("volume")}.map{it.getString("id")}.toSet()}}else refs.map{it.id}.toSet()
            if(readable.isEmpty())problem("目录只有卷标题，未找到正文章节",FailureKind.EMPTY,"LG_TOC_EMPTY")
            for(ref in refs.filter{it.id in readable}){checkDownloadPolicy();chapter(book,ref.id)}
        }
    }
    override suspend fun clear(book:String)=withContext(Dispatchers.IO){synchronized(prefs){check(prefs.edit().putLong("epoch:$book",epoch(book)+1).commit())};synchronized(infoPages){infoPages.remove(book)};lock(book).withLock{thumb.remove(book);directory(book).listFiles()?.filter{it.name!="metadata.json"}?.forEach{check(it.deleteRecursively()){"本机副本未能清除，请重试"}};runCatching{meta(book)}.getOrNull()?.let{j->j.put("detail",false);j.remove("toc");atomic(File(directory(book),"metadata.json"),j.toString().toByteArray())};OfflineEvents.changed()}}
    override suspend fun thumbnail(book:String):Bitmap?=withContext(Dispatchers.IO) {
        thumb.get(book)?.let{return@withContext it}
        try{val generation=epoch(book);val f=File(directory(book),"thumb.jpg");val bytes=if(f.isFile)f.readBytes()else meta(book).optString("cover").takeIf{it.isNotBlank()}?.let{fetch(it,512*1024).bytes}?:return@withContext null
            val decoded=SafeRaster.decode(bytes);val scale=minOf(1f,180f/decoded.width,270f/decoded.height);val small=Bitmap.createScaledBitmap(decoded,(decoded.width*scale).toInt().coerceAtLeast(1),(decoded.height*scale).toInt().coerceAtLeast(1),true);if(small!==decoded)decoded.recycle()
            lock(book).withLock{if(generation!=epoch(book)){small.recycle();return@withContext null};val out=java.io.ByteArrayOutputStream();small.compress(Bitmap.CompressFormat.JPEG,88,out);atomic(f,out.toByteArray());thumb.put(book,small)};small
        }catch(e:CancellationException){throw e}catch(_:Exception){null}
    }
}
