package app.leafreader.data

import org.json.*
import org.jsoup.helper.W3CDom
import org.jsoup.nodes.Element
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

/** Bounded, non-executable paths: no eval, extension functions, external XML or dynamic variables. */
internal object DeclarativePath {
    private sealed interface Step
    private data class Key(val value:String):Step
    private data class Descendant(val value:String):Step
    private data class Index(val values:List<Int>):Step
    private data class Slice(val start:Int?,val end:Int?,val step:Int):Step
    private data object All:Step
    private fun steps(path:String,field:String):List<Step> {
        if(!path.startsWith('$')||path.length>1024)ruleError("$field：JSON 路径不支持")
        val out=mutableListOf<Step>();var i=1
        while(i<path.length){when(path[i]){
            '.'->{i++;val recursive=i<path.length&&path[i]=='.';if(recursive)i++;val start=i;while(i<path.length&&(path[i].isLetterOrDigit()||path[i]in "_-"))i++;if(i==start)ruleError("$field：JSON 路径不支持递归或函数");out+=if(recursive)Descendant(path.substring(start,i))else Key(path.substring(start,i))}
            '['->{val end=path.indexOf(']',i+1);if(end<0)ruleError("$field：JSON 索引未闭合");val p=path.substring(i+1,end).trim();out+=when{
                p=="*"->All
                p.matches(Regex("['\"][A-Za-z_][A-Za-z0-9_.-]*['\"]"))&&p.first()==p.last()->Key(p.substring(1,p.length-1))
                p.matches(Regex("-?[0-9]{1,4}(?:\\s*,\\s*-?[0-9]{1,4})*"))->Index(p.split(',').map{it.trim().toInt()})
                p.matches(Regex("-?[0-9]{0,4}:-?[0-9]{0,4}(?::[0-9]{1,4})?"))->{val ns=p.split(':');val step=ns.getOrNull(2)?.toIntOrNull()?:1;if(step !in 1..2000)ruleError("$field：JSON 步长无效");Slice(ns[0].toIntOrNull(),ns[1].toIntOrNull(),step)}
                else->ruleError("$field：JSON 过滤、脚本或索引不支持")
            };i=end+1}
            else->ruleError("$field：JSON 路径不支持")
        };if(out.size>20)ruleError("$field：JSON 层数过多")};return out
    }
    fun validateJson(path:String,field:String){steps(path,field)}
    fun json(context:Any,path:String,required:Boolean):List<Any> {
        var nodes=listOf(context);var visited=0
        fun descendants(n:Any?,key:String,depth:Int=0):List<Any?> {if(++visited>20000||depth>40)throw SourceProblem(FailureKind.UNSUPPORTED,"JSON 递归资源上限",diagnostic="LG_EXPR_LIMIT");val found=mutableListOf<Any?>();when(n){is JSONObject->{if(n.has(key))found+=n.opt(key);for(k in n.keys())found.addAll(descendants(n.opt(k),key,depth+1))};is JSONArray->for(i in 0 until n.length())found.addAll(descendants(n.opt(i),key,depth+1))};if(found.size>2000)throw SourceProblem(FailureKind.UNSUPPORTED,"JSON 递归条目过多",diagnostic="LG_SIZE");return found}
        for(s in steps(path,"JSON path")){
            val next=mutableListOf<Any>()
            for(n in nodes){val values:List<Any?> = when(s){
                is Descendant->descendants(n,s.value)
                is Key->{if(required&&(n !is JSONObject||!n.has(s.value)))throw SourceProblem(FailureKind.PROTOCOL,"来源规则未找到列表字段",diagnostic="LG_FIELDS");listOf((n as?JSONObject)?.opt(s.value))}
                All->when(n){is JSONArray->(0 until n.length()).map{n.opt(it)};is JSONObject->n.keys().asSequence().map{n.opt(it)}.toList();else->emptyList()}
                is Index->{val a=n as?JSONArray; if(a==null)emptyList()else s.values.map{a.opt(if(it<0)a.length()+it else it)}}
                is Slice->{val a=n as?JSONArray;if(a==null)emptyList()else{val size=a.length();val at:(Int)->Int={v->if(v<0)size+v else v};val from=at(s.start?:0).coerceIn(0,size);val to=at(s.end?:size).coerceIn(0,size);(from until to step s.step).map{a.opt(it)}}}
            };for(v in values)if(v!=null&&v!=JSONObject.NULL){next+=v;if(next.size>2000)throw SourceProblem(FailureKind.PROTOCOL,"来源条目数量超限",diagnostic="LG_SIZE")}}
            nodes=next
        };return if(required)nodes.flatMap{if(it is JSONArray)(0 until it.length()).mapNotNull{i->it.opt(i)?.takeIf{v->v!=JSONObject.NULL}}else listOf(it)}.also{if(it.size>2000)throw SourceProblem(FailureKind.PROTOCOL,"来源条目数量超限",diagnostic="LG_SIZE")}else nodes
    }
    private fun xpath(rule:String,field:String):String {
        val p=rule.replaceFirst(Regex("(?i)^@xpath:"),"")
        if(p.length>512||p.count{it=='['}>4||p.count{it=='('}>6||p.windowed(2).count{it=="//"}>4||p.contains("::")||p.contains('$')||p.contains('|'))ruleError("$field：XPath 超出有界子集")
        val functions=Regex("([A-Za-z_][A-Za-z0-9_.:-]*)\\s*\\(").findAll(p).map{it.groupValues[1]}.toList()
        if(functions.any{it !in setOf("text","contains","starts-with","normalize-space","string","not","position","last")})ruleError("$field：XPath 扩展函数不支持")
        try{XPathFactory.newInstance().newXPath().compile(p)}catch(_:Exception){ruleError("$field：XPath 语法不支持")};return p
    }
    fun isXpath(rule:String)=rule.startsWith('/')||rule.startsWith(".//")||rule.startsWith("./")||rule.startsWith("@xpath:",true)
    fun validateXpath(rule:String,field:String,list:Boolean){val p=xpath(rule,field);if(list&&(p.endsWith("text()")||Regex("/@[A-Za-z_-]+$").containsMatchIn(p)))ruleError("$field：XPath 列表需返回元素")}
    fun html(element:Element,rule:String):List<Any> {
        val converter=W3CDom().namespaceAware(false);val doc=converter.fromJsoup(element);val context=converter.contextNode(doc)
        val nodes=try{XPathFactory.newInstance().newXPath().evaluate(xpath(rule,"XPath"),context,XPathConstants.NODESET)as org.w3c.dom.NodeList}catch(e:SourceProblem){throw e}catch(_:Exception){throw SourceProblem(FailureKind.PROTOCOL,"XPath 未能得到节点",diagnostic="LG_FIELDS")}
        if(nodes.length>2000)throw SourceProblem(FailureKind.PROTOCOL,"来源条目数量超限",diagnostic="LG_SIZE")
        return (0 until nodes.length).mapNotNull{n->val node=nodes.item(n);when(node.nodeType){org.w3c.dom.Node.ELEMENT_NODE->(node.getUserData(W3CDom.SourceProperty)as?Element)?.let(BasicRule::Html);org.w3c.dom.Node.ATTRIBUTE_NODE,org.w3c.dom.Node.TEXT_NODE->node.nodeValue;else->null}}
    }
}
