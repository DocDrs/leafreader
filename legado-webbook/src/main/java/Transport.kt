package app.leafreader.fulllegado.model.analyzeRule
import app.leafreader.fulllegado.data.entities.*
import app.leafreader.fulllegado.help.http.StrResponse
import app.leafreader.webbook.RuntimeContext
import kotlin.coroutines.CoroutineContext
/** Restricted parent transport, not upstream Cronet/WebView/account request dispatch. */
class AnalyzeUrl(val mUrl:String,private val source:BaseSource?=null,private val ruleData:RuleDataInterface?=null,private val coroutineContext:CoroutineContext?=null,val baseUrl:String?=null,webJs:String?=null,val key:String?=null,val page:Int?=null,private val infoMap:Map<String,String>?=null,private val chapter:BookChapter?=null){
 companion object{val paramPattern=java.util.regex.Pattern.compile("\\s*,\\s*(?=\\{)")}
 private val official by lazy{preflight(mUrl);OfficialAnalyzeUrl(mUrl,key,page,baseUrl=baseUrl?:RuntimeContext.active().origin,source=source,ruleData=ruleData,chapter=chapter,coroutineContext=coroutineContext?:kotlin.coroutines.EmptyCoroutineContext,infoMap=infoMap?.toMutableMap())}
 val url get()=if(RuntimeContext.active().officialRequests)official.url else mUrl
 val ruleUrl get()=if(RuntimeContext.active().officialRequests)official.ruleUrl else mUrl
 fun getStrResponse():StrResponse {
 if(RuntimeContext.active().officialRequests){preflight(mUrl);val d=official.describe();val r=RuntimeContext.active().read(d.url,baseUrl?:RuntimeContext.active().origin,key,page,d);return StrResponse(r.url,official.response(r).orEmpty(),r.status,r.redirected)}
 val r=RuntimeContext.active().read(paramPattern.matcher(mUrl).replaceFirst(","),baseUrl?:RuntimeContext.active().origin,key,page);return StrResponse(r.url,r.body,r.status,r.redirected)}
 suspend fun getStrResponseAwait(jsStr:String?=null,sourceRegex:String?=null):StrResponse{require(jsStr.isNullOrEmpty()&&sourceRegex.isNullOrEmpty()){"WEBVIEW_DISABLED"};return getStrResponse()}
 fun evalJS(code:String,result:Any?):Any?=error("LOGIN_CHECK_DISABLED")
 private fun preflight(raw:String){val parts=paramPattern.split(raw,2);if(parts.size==2){val j=com.google.gson.JsonParser.parseString(parts[1]).asJsonObject;require(j.keySet().all{it in setOf("method","body","charset","headers","retry","js","bodyJs")}){"REQUEST_OPTION_DISABLED"};if(j.has("method"))require(j["method"].asString.uppercase() in setOf("GET","POST")){"REQUEST_METHOD_DISABLED"}}}
 fun getErrStrResponse(t:Throwable):StrResponse=throw t
}
