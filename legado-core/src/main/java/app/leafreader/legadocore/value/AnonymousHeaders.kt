package app.leafreader.legadocore.value

import org.json.JSONObject
import java.net.URI

/** Anonymous header data only. No script, login, stored cookie or device-UA resolver. */
object AnonymousHeaders {
 const val DEFAULT_UA="LeafReader anonymous rules"
 private val scalar=setOf("user-agent","accept","accept-language","content-type")
 private val credential=setOf("token","access_token","apikey","api_key","secret","password","passwd","cookie","username","account","authorization","auth")
 private fun bad():Nothing=throw ExpressionFailure("LG_RULE_UNSUPPORTED","不支持的匿名请求头")
 fun parse(raw:Any?,sourceIdentity:String?=null,sourceFallback:Boolean=false):Map<String,String> {
  if(raw==null||raw==JSONObject.NULL||raw=="")return emptyMap()
  if(raw is String){if(raw.length>8192)bad();if(raw.isBlank())return emptyMap()}
  val text=if(raw is String)raw.trim()else null
  if(text!=null&&(text.length>8192||Regex("(?i)@js|<js|@get|@put|\\{\\{|[\\r\\n]").containsMatchIn(text.replace("\n","").replace("\r",""))))bad()
  val j=when(raw){is JSONObject->raw;is String->runCatching{JSONObject(raw)}.getOrNull();else->null}
  if(j!=null)return validate(j,sourceIdentity)
  // Match upstream's *ignored invalid header* fallback, never reinterpret a UA string as a supplied UA.
  if(sourceFallback&&text!=null&&!text.contains('\n')&&!text.contains('\r')){
   if(Regex("(?i)^(?:User-Agent\\s*:\\s*)?Mozilla/[ -~]{1,1000}$").matches(text)&&!Regex("(?i)cookie|authorization|password|token|secret").containsMatchIn(text))return emptyMap()
   // A malformed root property-list is only classified for safety. It is NOT repaired/used as headers.
   if(text.startsWith('"')&&!text.startsWith("{")){
    val candidate=runCatching{JSONObject("{$text}")}.getOrNull()?:bad()
    validate(candidate,sourceIdentity);return emptyMap()
   }
  }
  bad()
 }
 private fun validate(j:JSONObject,sourceIdentity:String?):Map<String,String> {
  val result=linkedMapOf<String,String>()
  for(k in j.keys()){
   val v=j.opt(k);val name=k.lowercase()
   if(name !in scalar&&name !in setOf("origin","referer")||v !is String||v.length>1024||Regex("(?i)@js|@get|@put|\\{\\{|<js|[\\r\\n]").containsMatchIn(v))bad()
   if(name in setOf("origin","referer")){
    val source=runCatching{URI(requireNotNull(sourceIdentity).substringBefore('#'))}.getOrNull()?:bad()
    val target=runCatching{URI(v)}.getOrNull()?:bad()
    fun port(u:URI)=if(u.port<0)443 else u.port
    if(!source.scheme.equals("https",true)||source.host==null||!target.scheme.equals("https",true)||target.host==null||!target.host.equals(source.host,true)||port(target)!=port(source)||target.rawUserInfo!=null||target.rawFragment!=null)bad()
    if(name=="origin"&&(!target.rawQuery.isNullOrEmpty()||target.rawPath !in listOf("","/")))bad()
    for(field in target.rawQuery.orEmpty().split('&')){
     val key=runCatching{java.net.URLDecoder.decode(field.substringBefore('='),"UTF-8").lowercase()}.getOrElse{bad()}
     if(key in credential)bad()
    }
   }
   result[k]=v
  }
  return result
 }
}
