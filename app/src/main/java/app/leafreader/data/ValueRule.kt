package app.leafreader.data

import org.json.JSONObject
import org.json.JSONArray

/** Recognized value transforms and scalar templates; never delegates to a JavaScript runtime. */
internal object ValueRule {
    data class Program(val prefix:String,val plan:PureExpression.Plan)
    data class Part(val literal:String?=null,val path:String?=null,val plan:PureExpression.Plan?=null,val expression:String?=null)
    private val programs=object:LinkedHashMap<String,Program>(32,.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Program>?)=size>64}
    fun dynamic(rule:String)=Regex("(?i)@js:|<js>|\\{\\{").containsMatchIn(rule)
    fun program(rule:String,field:String,core:Boolean=false):Program? {
        val marker=Regex("(?i)@js:|<js>").find(rule)?:return null
        val cacheKey=(if(core)"core:"else"legacy:")+rule
        synchronized(programs){programs[cacheKey]?.let{return it}}
        val prefix=rule.substring(0,marker.range.first).trim();var script=rule.substring(marker.range.last+1).trim()
        if(marker.value.equals("<js>",true)){if(!script.endsWith("</js>",true))ruleError("$field：仅支持末尾白名单变换");script=script.dropLast(5).trim()}
        val parsed=Program(prefix,PureExpression.compile(script,field,coreSelectors=core));synchronized(programs){programs[cacheKey]=parsed};return parsed
    }
    fun parts(rule:String,field:String,allowed:Set<String> = setOf("result","baseUrl"),allowPaths:Boolean=true,core:Boolean=false):List<Part> {
        val parts=ArrayList<Part>();var at=0
        while(true){val start=rule.indexOf("{{",at);if(start<0){if(at<rule.length)parts+=Part(literal=rule.substring(at));break};if(start>at)parts+=Part(literal=rule.substring(at,start));var i=start+2;var quote:Char?=null;var escaped=false;var end=-1
            while(i<rule.length-1){val c=rule[i];if(escaped)escaped=false else if(c=='\\'&&quote!=null)escaped=true else if(quote!=null){if(c==quote)quote=null}else if(c=='\''||c=='"')quote=c else if(rule.startsWith("}}",i)){end=i;break};i++}
            if(end<0)ruleError("$field：模板未闭合");val inner=rule.substring(start+2,end).trim();if(inner.startsWith('$')||inner.startsWith("@css:",true)||inner.startsWith("@xpath:",true)){
                if(!allowPaths)ruleError("$field：请求模板不支持数据路径");if(dynamic(inner))ruleError("$field：模板不能递归");if(core)GplRule.validate(inner,field)else BasicRule.validate(inner,field);parts+=Part(path=inner)
            }else parts+=Part(plan=PureExpression.compile(inner,field,allowed,coreSelectors=core),expression=inner)
            at=end+2;if(parts.size>64)ruleError("$field：模板过多")
        };return parts
    }
    private data class Template(val parts:List<Part>,val cleanup:String?)
    private fun template(rule:String,field:String):Template {
        if(Regex("(?i)@js|<\\s*/?\\s*js|javascript:|@get|@put").containsMatchIn(rule))ruleError("$field：不支持的 JS、变量或控制指令")
        val parsed=parts(rule,field).toMutableList();var cleanup:String?=null
        for(i in parsed.indices){val literal=parsed[i].literal?:continue;val at=literal.indexOf("##");if(at<0)continue
            if(i!=parsed.lastIndex)ruleError("$field：清理不能包含动态模板")
            cleanup=literal.substring(at+2);SafeClean.validate(cleanup,field,true);parsed[i]=Part(literal=literal.substring(0,at));break
        }
        return Template(parsed,cleanup)
    }
    fun validate(rule:String,field:String,list:Boolean) {
        if(rule.length>4096)ruleError("$field：规则过长")
        val p=program(rule,field)
        if(p!=null){if(p.prefix.isNotEmpty())BasicRule.validate(p.prefix,field,list);return}
        if(list)ruleError("$field：列表不支持标量模板");template(rule,field)
    }
    private fun input(context:Any):Any=BasicRule.original(context)?:context
    fun evaluate(context:Any,rule:String,baseUrl:String,list:Boolean=false,content:Boolean=false,sourceUrl:String=""):Any? {
        val p=program(rule,"规则")
        if(p!=null){val initial=if(p.prefix.isBlank())input(context)else if(list)BasicRule.nodes(context,p.prefix,true,baseUrl,sourceUrl).map{if(it is BasicRule.Html)it.element.outerHtml()else it}else if(content)BasicRule.content(context,p.prefix,baseUrl,sourceUrl)else BasicRule.value(context,p.prefix,baseUrl,sourceUrl)
            return p.plan.evaluate(initial,baseUrl,document=context,sourceUrl=sourceUrl)
        }
        val template=template(rule,"规则");val out=StringBuilder();for(part in template.parts){val value=when{part.literal!=null->part.literal;part.path!=null->BasicRule.value(context,part.path,baseUrl);else->PureExpression.str(part.plan!!.evaluate(input(context),baseUrl,document=context,sourceUrl=sourceUrl))};if(out.length+value.length>1024*1024)throw SourceProblem(FailureKind.UNSUPPORTED,"模板结果过大",diagnostic="LG_EXPR_LIMIT");out.append(value)};return if(template.cleanup!=null)SafeClean.apply(out.toString(),template.cleanup,true)else out.toString()
    }
    fun nodes(value:Any?,allowScalar:Boolean=false):List<Any> {
        val external=PureExpression.external(value)
        val items=when(external){is JSONArray->(0 until external.length()).map{external.get(it)};is JSONObject->if(allowScalar)listOf(external)else throw SourceProblem(FailureKind.PROTOCOL,"列表变换没有返回数组",diagnostic="LG_EXPR_VALUE");is String->if(allowScalar)listOf(external)else throw SourceProblem(FailureKind.PROTOCOL,"列表变换没有返回数组",diagnostic="LG_EXPR_VALUE");else->throw SourceProblem(FailureKind.PROTOCOL,"列表变换没有返回数组",diagnostic="LG_EXPR_VALUE")}
        if(items.size>2000)throw SourceProblem(FailureKind.UNSUPPORTED,"变换列表过大",diagnostic="LG_EXPR_LIMIT")
        return items.map{when(it){is String->BasicRule.document(it);JSONObject.NULL->throw SourceProblem(FailureKind.PROTOCOL,"变换列表包含空项",diagnostic="LG_EXPR_VALUE");else->it}}
    }
    fun text(value:Any?):String {
        val output=when(value){null->"";is List<*>->PureExpression.str(value);is Map<*,*>,is JSONObject,is JSONArray->throw SourceProblem(FailureKind.PROTOCOL,"文字变换返回了对象",diagnostic="LG_EXPR_VALUE");else->PureExpression.str(value)}
        return PureExpression.validText(output)
    }
}
