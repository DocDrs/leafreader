package app.leafreader.fulllegado.data.entities
import app.leafreader.fulllegado.model.analyzeRule.RuleDataInterface
import app.leafreader.fulllegado.data.entities.rule.*
open class BaseBook(variable:String?=null):RuleDataInterface {
 override val variableMap=hashMapOf<String,String>();override fun putBigVariable(key:String,value:String?){if(value!=null)error("LARGE_STATE_DISABLED")};override fun getBigVariable(key:String):String?=null
 init {readState(variable,variableMap)}
 var name="";var author="";var bookUrl="";var origin="";var originName="";var originOrder=0;var type=0;var kind:String?=null;var wordCount="";var latestChapterTitle="";var coverUrl:String?=null;var intro=""
}
class Book(variable:String?=null):BaseBook(variable){var infoHtml:String?=null;var tocUrl="";var tocHtml:String?=null;var downloadUrls:List<String>?=null;var durChapterTitle="";var durChapterIndex=0;var totalChapterNum=0;var latestCheckCount=0;var latestCheckTime=0L;var latestChapterTime=0L;var lastCheckTime=0L;var durChapterTime=0L;var lastCheckCount=0;fun getReverseToc()=false;fun getUseReplaceRule()=false;fun toReplaceBook()=this;fun toSearchBook()=SearchBook().also{it.name=name;it.author=author;it.bookUrl=bookUrl;it.variableMap.putAll(variableMap)}}
class SearchBook(variable:String?=null):BaseBook(variable){
 // URL identity from pinned SearchBook; no Room/Parcelable or Android model hosts are imported.
 override fun equals(other: Any?) = other is SearchBook && other.bookUrl == bookUrl
 override fun hashCode() = bookUrl.hashCode()
 var infoHtml:String?=null;fun toBook()=Book().also{it.name=name;it.author=author;it.bookUrl=bookUrl;it.origin=origin;it.infoHtml=infoHtml;it.intro=intro;it.coverUrl=coverUrl;it.kind=kind;it.variableMap.putAll(variableMap)}}
class RssArticle:BaseBook()
open class BaseSource {internal var anonymousHeaders:Map<String,String> = emptyMap();private val vars=hashMapOf<String,String>();fun stateSnapshot()=vars.toMap();fun replaceState(m:Map<String,String>){app.leafreader.webbook.textState(m);vars.clear();vars.putAll(m)};open fun getKey()="https://self-fixture.invalid/";fun getTag()=getKey();fun put(k:String,v:String){replaceState(vars+mapOf(k to v))};fun get(k:String)=vars[k].orEmpty();fun getHeaderMap(b:Boolean)=anonymousHeaders.toMap()}
class BookSource(val bookSourceUrl:String="https://self-fixture.invalid/",val bookSourceName:String="自写固定核心源"):BaseSource(){var bookUrlPattern:String?=null;var customOrder=0;var search=BookListRule();var info=BookInfoRule();var toc=TocRule();var content=ContentRule();var searchUrl:String?=null;var loginCheckJs:String?=null;var jsLib:String?=null;var ruleToc:TocRule?=null;fun isJsSource()=false;override fun getKey()=bookSourceUrl;fun getSearchRule()=search;fun getExploreRule()=search;fun getBookInfoRule()=info;fun getTocRule()=toc;fun getContentRule()=content}
class BookChapter(var bookUrl:String="",var baseUrl:String=""):RuleDataInterface {
 override val variableMap=hashMapOf<String,String>();override fun putBigVariable(key:String,value:String?){if(value!=null)error("LARGE_STATE_DISABLED")};override fun getBigVariable(key:String):String?=null
 fun getAbsoluteURL()=app.leafreader.fulllegado.utils.NetworkUtils.getAbsoluteURL(baseUrl,url)
 var index=0;var title="";var url="";var isVolume=false;var isVip=false;var isPay=false;var tag:String?=null;var wordCount:String?=null;var variable:String?
  get()=if(variableMap.isEmpty())null else com.google.gson.Gson().toJson(variableMap)
  set(value){variableMap.clear();readState(value,variableMap)}
 var imgUrl:String?=null;var titleMD5:String?=null
 fun getDisplayTitle(a:Any?,b:Boolean,replaceBook:Book)=title;fun putLyric(v:String?){error("NON_TEXT_DISABLED")};fun putDanmaku(v:String?){error("NON_TEXT_DISABLED")}
}

/** Self-fixture persistence adapter, not Room/large-variable storage. */
private fun readState(raw:String?,out:MutableMap<String,String>){if(raw==null)return;require(raw.length<=32768);val m=com.google.gson.Gson().fromJson(raw,Map::class.java);require(m.size<=32);for((k,v)in m){require(k is String&&v is String&&v.length<=4096);out[k]=v}}

class BookSourcePart{fun getBookSource():BookSource?=null}
