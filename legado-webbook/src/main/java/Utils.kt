package app.leafreader.fulllegado.utils
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.*
import java.net.URL
val GSON=Gson();val GSONStrict=Gson();val isMainThread=false
inline fun <reified T> Gson.fromJsonObject(s:String):Result<T> = runCatching{fromJson(s,object:TypeToken<T>(){}.type)}
inline fun <reified T> Gson.fromJsonArray(s:String):Result<List<T>> = runCatching{fromJson(s,object:TypeToken<List<T>>(){}.type)}
fun <K,V> MutableMap<K,V>.getOrPutLimit(key:K,max:Int,defaultValue:()->V):V {if(size>=max&&!containsKey(key))remove(keys.first());return getOrPut(key,defaultValue)}
fun String.isJson()=trimStart().let{it.startsWith('{')||it.startsWith('[')}
fun String.isDataUrl()=startsWith("data:",true)
fun String.splitNotBlank(delimiter:String)=split(delimiter).filter{it.isNotBlank()}.toTypedArray()
val Throwable.stackTraceStr:String get()="REFERENCE_FAILURE"
fun String.isTrue()=isNotBlank()&&this!="0"&&this!="false"&&this!="null"
object NetworkUtils {
 fun encodedQuery(s:String)=PinnedRequestEncoding.encodedQuery(s)
 fun encodedForm(s:String)=PinnedRequestEncoding.encodedForm(s)
 fun getBaseUrl(s:String?):String?=s?.let{runCatching{URL(it).let{u->u.protocol+"://"+u.authority}}.getOrNull()}
 fun getSubDomain(s:String)=runCatching{URL(s).host}.getOrDefault(s)
 fun getSubDomainOrNull(s:String)=runCatching{URL(s).host}.getOrNull()

 fun getAbsoluteURL(base:URL?,s:String):String {
  if(s.isBlank())return ""
  val parts=s.trim().split(Regex("\\s*,\\s*(?=\\{)"),limit=2);val target=parts[0]
  val resolved=if(target.startsWith("?"))base.toString().substringBefore('?')+target else URL(base,target).toString()
  return resolved+if(parts.size==2)","+parts[1] else ""
 }
 fun getAbsoluteURL(base:String?,s:String)=getAbsoluteURL(base?.substringBefore(",{")?.let{URL(it)},s)
}
object StringUtils {fun wordCountFormat(s:String)=s}
object DebugLog {fun e(s:String,t:Throwable){}}
fun <T,R> Flow<T>.mapAsync(n:Int,block:suspend(T)->R):Flow<R> = map{block(it)}

fun Throwable.printOnDebug() {}
