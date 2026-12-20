package app.leafreader.data
import app.leafreader.webbook.ResolvedRequest
import org.json.*
import java.nio.charset.Charset

/** Official parser exports data only; parent independently authorizes every already-encoded request. */
internal fun ResolvedRequest.authorize(scope:CatalogOrigin,base:String):LegadoRequest {
 require(url.length<=16384&&method in setOf("GET","POST")&&retry in 0..2&&headers.size<=8)
 val charset=when(charset.lowercase()){ "utf-8","utf8"->Charsets.UTF_8;"gbk","gb2312"->Charset.forName("GBK");else->error("REQUEST_CHARSET")}
 // A fragment is client-side metadata, never an HTTP target or an authority override.
 val target=scope.resolve(url.substringBefore('#'),base.substringBefore('#'));require(target.rawFragment==null)
 val safeHeaders=LegadoRequest.headers(JSONObject(headers),"request.headers",scope.root.toString())
 val forbidden=setOf("token","access_token","apikey","api_key","secret","password","passwd","cookie","username","account","authorization","auth")
 fun fields(s:String){s.split('&').forEach{val key=java.net.URLDecoder.decode(it.substringBefore('='),charset.name()).lowercase();require(key !in forbidden){"REQUEST_CREDENTIAL_FIELD"}}}
 fields(target.rawQuery.orEmpty())
 fun json(v:Any?,depth:Int){require(depth<=8);when(v){is JSONObject-> {require(v.length()<=64);v.keys().forEach{require(it.lowercase() !in forbidden);json(v.get(it),depth+1)}};is JSONArray->{require(v.length()<=128);for(i in 0 until v.length())json(v.get(i),depth+1)};null,JSONObject.NULL,is String,is Number,is Boolean->Unit;else->error("REQUEST_JSON")}}
 val payload=body?.also{require(method=="POST"&&it.toByteArray(charset).size<=16384);when(bodyKind){"form"->{require(it.trimStart().firstOrNull() !in setOf('{','[','<')){"REQUEST_FORM_TYPE"};fields(it)};"raw"->{require(it.trimStart().startsWith('{')||it.trimStart().startsWith('['));json(JSONTokener(it).nextValue(),0)};else->error("REQUEST_BODY_KIND")}}?.toByteArray(charset)
 require(method!="GET"||payload==null)
 val content=safeHeaders.entries.firstOrNull{it.key.equals("Content-Type",true)}?.value
 if(payload!=null){require(if(bodyKind=="form")content==null||content.startsWith("application/x-www-form-urlencoded",true) else content?.startsWith("application/json",true)==true)}
 return LegadoRequest(target,method,if(payload!=null&&bodyKind=="form")safeHeaders+mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=${charset.name()}")else safeHeaders,payload,retry)
}
