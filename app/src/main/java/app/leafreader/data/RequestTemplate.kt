package app.leafreader.data

import java.net.URLEncoder
import java.nio.charset.Charset

/** Scalar-only URL/form interpolation. A transformed key stays one encoded component. */
internal class RequestTemplate private constructor(private val parts:List<ValueRule.Part>) {
    val usesKey=parts.any{it.plan?.dependencies?.contains("key")==true}
    val usesPage=parts.any{it.plan?.dependencies?.contains("page")==true}
    fun render(key:String,page:Int,baseUrl:String,charset:Charset,sourceUrl:String=baseUrl):String {
        val out=StringBuilder()
        for(part in parts){val p=part.plan;val raw=if(part.literal!=null)part.literal else {
            val value=p!!.evaluate(baseUrl=baseUrl,key=key,page=page,sourceUrl=sourceUrl)
            if(value !is String&&value !is Number&&value !is Boolean)ruleError("searchUrl：模板需返回标量")
            val scalar=if(part.expression?.matches(Regex("page(?:\\s*[+-]\\s*[0-9]{1,2})?"))==true&&value is Number)value.toLong().coerceIn(0,10000)else value
            val s=PureExpression.validText(PureExpression.str(scalar))
            if("key" in p.dependencies&&!p.encodedOutput)URLEncoder.encode(s,charset.name()).replace("+","%20")else s
        };if(out.length+raw.length>16384)ruleError("searchUrl：扩展模板过长");out.append(raw)}
        return out.toString()
    }
    companion object {
        fun compile(value:String):RequestTemplate {
            if(value.length>8192||Regex("(?i)@js|<\\s*/?\\s*js|javascript:|@get|@put").containsMatchIn(value))ruleError("searchUrl：仅支持无副作用模板")
            return RequestTemplate(ValueRule.parts(value,"searchUrl",setOf("key","page","baseUrl"),allowPaths=false))
        }
    }
}
