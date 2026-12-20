package app.leafreader.data

import org.json.JSONObject
import java.net.URI
import java.nio.charset.Charset

/** Anonymous static HTTP options with a bounded scalar template compiler; no JavaScript runtime. */
internal data class LegadoRequest(val uri:URI,val method:String="GET",val headers:Map<String,String> = emptyMap(),val body:ByteArray?=null,val retries:Int=0,val resetAnonymousSession:Boolean=false) {
 companion object {
  fun pageable(input:String):Boolean {
   val template=Regex("\\s*,\\s*(?=\\{)").replaceFirst(RequestScript.normalize(input),",")
   val at=template.indexOf(",{");val target=if(at<0)template else template.substring(0,at)
   val body=if(at<0)""else JSONObject(template.substring(at+1)).optString("body")
   return RequestTemplate.compile(target).usesPage||RequestTemplate.compile(body).usesPage
  }
  fun plan(input:String,scope:CatalogOrigin,key:String,page:Int,resolveOrigin:Boolean=true,sourceIdentity:String=scope.root.toString(),requireKey:Boolean=true,baseUrl:String=scope.root.toString()):LegadoRequest {
   val template=Regex("\\s*,\\s*(?=\\{)").replaceFirst(RequestScript.normalize(input),",")
   if(template.length>8192)ruleError("searchUrl：请求配置过长")
   val at=template.indexOf(",{");val target=if(at<0)template else template.substring(0,at);val opts=if(at<0)JSONObject()else try{JSONObject(template.substring(at+1))}catch(_:Exception){ruleError("searchUrl：请求配置 JSON 无效")}
   for(k in opts.keys())if(k !in setOf("method","body","charset","headers","retry"))ruleError("searchUrl：请求选项不支持")
   val rawRetry=opts.opt("retry");val retry=when(rawRetry){null,JSONObject.NULL->0;is Number->rawRetry.toInt().takeIf{it in 0..2&&it.toDouble()==rawRetry.toDouble()}?:ruleError("searchUrl.retry：仅支持 0–2 次");is String->rawRetry.toIntOrNull()?.takeIf{it in 0..2}?:ruleError("searchUrl.retry：仅支持 0–2 次");else->ruleError("searchUrl.retry：需有限整数")}
   val charset=when(opts.optString("charset","utf-8").lowercase()){ "utf-8","utf8"->Charsets.UTF_8;"gbk","gb2312"->Charset.forName("GBK");else->ruleError("searchUrl：请求字符集不支持")}
   fun expand(v:String)=RequestTemplate.compile(v).render(key,page,baseUrl,charset,sourceIdentity)
   if(requireKey&&!RequestTemplate.compile(target).usesKey&&!RequestTemplate.compile(opts.optString("body")).usesKey)ruleError("searchUrl：缺少 key 模板")
   val method=opts.optString("method","GET").uppercase();if(method !in setOf("GET","POST"))ruleError("searchUrl：仅支持静态 GET/POST")
   val headers=headers(opts.opt("headers"),"searchUrl.headers",sourceIdentity)
   val rawBody=opts.opt("body");if(rawBody!=null&&rawBody !is String)ruleError("searchUrl.body：仅支持表单文字")
   val body=if(rawBody is String){if(method!="POST"||rawBody.length>8192||rawBody.trimStart().startsWith("{")||rawBody.trimStart().startsWith("["))ruleError("searchUrl.body：仅 POST 表单且长度有界");val b=expand(rawBody);if(b.length>16384)ruleError("searchUrl.body：扩展后的表单过大");checkParameters(b,charset);b.toByteArray(charset)}else null
   if(method=="POST"&&body==null)ruleError("searchUrl.body：POST 缺少表单")
   val expanded=expand(target);val uri=try{if(!resolveOrigin){URI(expanded).also{if(it.rawUserInfo!=null||it.rawFragment!=null||it.isAbsolute&&it.scheme !in setOf("http","https"))ruleError("searchUrl：地址语法或凭据不支持")}}else{val u=if(expanded.startsWith('?'))baseUrl.substringBefore('?')+expanded else expanded;scope.resolve(u,baseUrl)}}catch(_:java.net.URISyntaxException){ruleError("searchUrl：地址语法无效")}catch(_:SourceProblem){ruleError("searchUrl：仅支持同源地址")};checkParameters(uri.rawQuery.orEmpty(),charset)
   if(body!=null&&headers.entries.any{it.key.equals("Content-Type",true)&&!it.value.startsWith("application/x-www-form-urlencoded",true)})ruleError("searchUrl.headers：POST 仅支持表单")
   return LegadoRequest(uri,method,if(body!=null)headers+mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=${charset.name()}")else headers,body,retry,AnonymousRequestPrelude.strip(input)!=input.trimStart())
  }
  private fun checkParameters(s:String,charset:Charset){
   for(part in s.split('&')){val name=runCatching{java.net.URLDecoder.decode(part.substringBefore('='),charset.name()).lowercase()}.getOrElse{ruleError("searchUrl：参数编码无效")};if(name in setOf("token","access_token","apikey","api_key","secret","password","passwd","cookie","username","account","authorization","auth"))ruleError("searchUrl：不导入凭据参数")}
  }
  fun headers(raw:Any?,field:String,sourceIdentity:String?=null,sourceFallback:Boolean=false):Map<String,String> = try{
   app.leafreader.legadocore.value.AnonymousHeaders.parse(raw,sourceIdentity,sourceFallback)
  }catch(_:app.leafreader.legadocore.value.ExpressionFailure){ruleError("$field：不导入凭据、跨源、动态或不支持的请求头")}
 }
}
