package app.leafreader.data

import org.json.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** A declarative DOM evaluator only. All user regex uses RE2/J, never JVM backtracking. */
internal object SafeClean {
    private data class Change(val pattern:com.google.re2j.Pattern,val replacement:String)
    private fun changes(rule:String,field:String,inline:Boolean=false):List<Change> {
        if(rule.length>4096)ruleError("$field：清理规则过长")
        if(Regex("(?i)@js|<\\s*/?js|\\{\\{|@get|@put").containsMatchIn(rule))ruleError("$field：不执行 JS 或动态替换")
        val p=rule.split("##").toMutableList();if(!inline&&p.firstOrNull()=="")p.removeAt(0)
        if(p.size>3||p.size==3&&p[2].isNotEmpty())ruleError("$field：仅支持 正则##替换；不支持提取模式")
        val regex=p.firstOrNull().orEmpty();val replacement=p.getOrElse(1){""}
        if(regex.isEmpty()||regex.length>1024||replacement.length>512)ruleError("$field：清理正则为空或过长")
        val compiled=try{com.google.re2j.Pattern.compile(regex)}catch(_:Exception){ruleError("$field：正则不受 RE2 支持（无回溯、后向引用或环视）")}
        // Validate replacement references before importing, including the no-match case.
        var i=0
        while(i<replacement.length){when(replacement[i]){'\\'->{if(++i>=replacement.length)ruleError("$field：替换转义无效")};'$'->{i++;val begin=i;while(i<replacement.length&&replacement[i].isDigit())i++;val n=replacement.substring(begin,i).toIntOrNull()?:ruleError("$field：替换只支持数字捕获组");if(n>compiled.matcher("").groupCount())ruleError("$field：替换捕获组不存在");i--;}};i++}
        return listOf(Change(compiled,replacement))
    }
    fun validate(rule:String,field:String,inline:Boolean=false){changes(rule,field,inline)}
    fun apply(text:String,rule:String,inline:Boolean=false):String {
        if(rule.isBlank())return text
        var s=text
        for(c in changes(rule,"正文清理",inline)){val m=c.pattern.matcher(s);val out=StringBuffer();while(m.find()){m.appendReplacement(out,c.replacement);if(out.length>1024*1024)throw SourceProblem(FailureKind.PROTOCOL,"规则结果过大",diagnostic="LG_SIZE")};m.appendTail(out);if(out.length>1024*1024)throw SourceProblem(FailureKind.PROTOCOL,"规则结果过大",diagnostic="LG_SIZE");s=out.toString()};return s
    }
}
internal object BasicRule {
    private fun normalized(r:String)=r.replaceFirst(Regex("(?i)^@json:"),"")
    data class Html(val element:Element,val original:String?=null)
    private val rawDocuments=java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any,String>())
    fun original(context:Any):String?=if(context is Html)context.original?:context.element.outerHtml()else rawDocuments[context]
    private val attrs=setOf("text","textNodes","ownText","html","all","href","src","content","title","data-src","data-href","data-original","data-url","data-lazy-src","value","alt")
    private fun tokens(s:String,delimiter:String):List<String> {
        val parts=mutableListOf<String>();var start=0;var bracket=0;var paren=0;var quote:Char?=null;var escaped=false;var i=0
        while(i<s.length){val c=s[i];if(escaped)escaped=false else if(c=='\\')escaped=true else if(quote!=null){if(c==quote)quote=null}else when(c){'\'','"'->quote=c;'['->bracket++;']'->bracket--; '('->paren++;')'->paren--}
            if(quote==null&&bracket==0&&paren==0&&s.startsWith(delimiter,i)){parts+=s.substring(start,i);i+=delimiter.length;start=i;continue};i++}
        parts+=s.substring(start);return parts
    }
    private fun cleanPart(r:String)=r.substringBefore("##").trim()
    private fun chains(r:String)=tokens(r.replaceFirst(Regex("(?i)^@css:"),""),"@").map{it.trim()}.filter{it.isNotEmpty()}
    private fun attr(r:String)=chains(r).lastOrNull()?.takeIf{it in attrs}?:"text"
    private fun chainSelectors(r:String):List<String>{val p=chains(r).toMutableList();if(p.lastOrNull()in attrs)p.removeAt(p.lastIndex);return p}
    fun validate(rawRule:String,field:String,list:Boolean=false) {
        val rule=normalized(rawRule)
        if(ValueRule.dynamic(rule)){ValueRule.validate(rule,field,list);return}
        if(rule.length>4096||Regex("(?i)@js|<\\s*/?\\s*js|javascript:|\\bjava\\.|\\{\\{|@get|@put").containsMatchIn(rule))ruleError("$field：不执行 JS 或动态表达式")
        val segments=rule.split("##",limit=2);if(segments.size==2){if(list)ruleError("$field：列表不支持文字清理");SafeClean.validate(segments[1],field,true)}
        val base=segments[0].trim();val branches=tokens(base,"||");if(branches.size>8)ruleError("$field：组合规则过多")
        for(branch in branches)for(piece in tokens(branch,"&&")){
            if(piece.isBlank())ruleError("$field：空规则")
            if(piece.startsWith('$')){DeclarativePath.validateJson(piece,field);continue}
            if(DeclarativePath.isXpath(piece)){DeclarativePath.validateXpath(piece,field,list);continue}
            if(piece.contains("~=")||Regex("(?i):matches|:has\\(|%%").containsMatchIn(piece))ruleError("$field：不支持 XPath、回溯正则选择器或交错合并")
            val steps=chainSelectors(piece);if(steps.size>20)ruleError("$field：选择层数过多")
            if(list&&(steps.isEmpty()||chains(piece).lastOrNull()in attrs))ruleError("$field：列表需元素选择器，末尾不能提取文字或属性")
            try{steps.forEach{select(listOf(Jsoup.parse("<div></div>")),it)}}catch(_:Exception){ruleError("$field：选择器或索引不支持")}
        }
    }
    private fun pathTokens(path:String,field:String):List<String> {
        if(!path.startsWith("$."))ruleError(field+"：仅支持简单 JSON 路径")
        val tail=path.substring(2);val token=Regex("[A-Za-z_][A-Za-z0-9_-]*(?:\\[(?:[0-9]{1,4}|\\*)])?")
        val parts=tail.split('.');if(parts.size>20||parts.any{!token.matches(it)})ruleError(field+"：JSON 路径不支持");return parts
    }
    fun document(body:String):Any=if(body.trimStart().let{it.startsWith('{')||it.startsWith('[')}) {
        try{LegadoRules.checkDepth(body);val t=JSONTokener(body);val v=t.nextValue();if(t.nextClean().code!=0)throw IllegalArgumentException();rawDocuments[v]=body;v}catch(_:Exception){throw SourceProblem(FailureKind.PROTOCOL,"来源 JSON 响应无效",diagnostic="LG_JSON")}
    }else {val d=Jsoup.parse(body);if(d.getAllElements().size>20000)throw SourceProblem(FailureKind.PROTOCOL,"来源页面结构过大",diagnostic="LG_SIZE");d.traverse(object:org.jsoup.select.NodeVisitor{override fun head(node:org.jsoup.nodes.Node,depth:Int){if(depth>128)throw SourceProblem(FailureKind.UNSUPPORTED,"来源页面嵌套过深",diagnostic="LG_SIZE")}});Html(d,body)}
    private fun bounded(nodes:List<Any>):List<Any>{if(nodes.size>2000)throw SourceProblem(FailureKind.PROTOCOL,"来源条目数量超限",diagnostic="LG_SIZE");return nodes}
    fun nodes(context:Any,rawRule:String,requiredPath:Boolean=false,baseUrl:String="",sourceUrl:String=""):List<Any> {
        val rule=normalized(rawRule)
        if(ValueRule.dynamic(rule))return ValueRule.nodes(ValueRule.evaluate(context,rule,baseUrl,list=true,sourceUrl=sourceUrl),allowScalar=!requiredPath)
        val alternatives=tokens(cleanPart(rule),"||")
        for(branch in alternatives){
            val combined=tokens(branch,"&&").flatMap{singleNodes(context,it.trim(),requiredPath&&alternatives.size==1)}
            if(combined.isNotEmpty())return bounded(combined)
        };return emptyList()
    }
    private fun singleNodes(context:Any,rawRule:String,requiredPath:Boolean):List<Any> {
        val rule=normalized(rawRule)
        if(rule.startsWith('$')){if(context is Html)throw SourceProblem(FailureKind.PROTOCOL,"JSON 规则与响应类型不符",diagnostic="LG_RESPONSE");return DeclarativePath.json(context,rule,requiredPath)}
        if(context is JSONObject&&rule.matches(Regex("[A-Za-z_$][A-Za-z0-9_$]*"))){if(rule in setOf("constructor","prototype","__proto__"))ruleError("JSON 字段不支持");return listOfNotNull(context.opt(rule)?.takeIf{it!=JSONObject.NULL})}
        if(DeclarativePath.isXpath(rule)){val h=context as?Html?:throw SourceProblem(FailureKind.PROTOCOL,"XPath 与响应类型不符",diagnostic="LG_RESPONSE");return DeclarativePath.html(h.element,rule)}
        val html=context as?Html?:throw SourceProblem(FailureKind.PROTOCOL,"来源规则与响应类型不符",diagnostic="LG_RESPONSE")
        var nodes=listOf(html.element)
        for(step in chainSelectors(rule)){nodes=select(nodes,step);bounded(nodes)}
        return nodes.map(::Html)
    }
    private fun select(input:List<Element>,step:String):List<Element> {
        var selector=step;var indices:String?=null;var exclude=false;var legacy=false
        val suffix=Regex("(?:\\[(!?-?[0-9]+(?:(?::|,)-?[0-9]+)*)]|([.!])(-?[0-9]+(?::-?[0-9]+)*))$").find(selector)
        if(suffix!=null){legacy=suffix.groupValues[2].isNotEmpty();indices=suffix.groupValues[1].ifEmpty{suffix.groupValues[3]};exclude=indices.startsWith('!')||suffix.groupValues[2]=="!";indices=indices.removePrefix("!");selector=selector.substring(0,suffix.range.first)
            // Legacy tag.tr.!0 leaves a separator before the exclusion marker.
            if(legacy&&suffix.groupValues[2]=="!"&&selector.endsWith('.')&&listOf("class.","tag.","id.","text.").any{selector.startsWith(it)})selector=selector.dropLast(1)
        }
        val output=mutableListOf<Element>()
        for(el in input){
            val found=when {
                selector.isEmpty()||selector=="children"->el.children().toList()
                selector.startsWith("class.")->el.getElementsByClass(selector.substring(6)).toList()
                selector.startsWith("id.")->el.getAllElements().filter{it.id()==selector.substring(3)}
                selector.startsWith("tag.")->el.getElementsByTag(selector.substring(4)).toList()
                selector.startsWith("text.")->el.getAllElements().filter{it.ownText().contains(selector.substring(5))}
                else->el.select(selector).toList()
            }
            val selected=if(indices==null)found else {
                fun index(n:Int)=if(n<0)found.size+n else n
                val wanted=linkedSetOf<Int>()
                for(item in (if(legacy)indices.split(':')else indices.split(','))){val ns=item.split(':').map{it.toInt()};if(ns.size==1)wanted+=index(ns[0])else {require(ns.size in 2..3);val start=index(ns[0]);val end=index(ns[1]);val stepSize=ns.getOrElse(2){1};require(stepSize in 1..2000);val a=start.coerceIn(-1,found.size);val b=end.coerceIn(-1,found.size);wanted+=(if(b>=a)(a..b step stepSize).toList()else(a downTo b step stepSize).toList())}}
                if(exclude)found.filterIndexed{i,_->i !in wanted}else wanted.mapNotNull{found.getOrNull(it)}
            }
            if(output.size+selected.size>2000)throw SourceProblem(FailureKind.PROTOCOL,"来源条目数量超限",diagnostic="LG_SIZE")
            output+=selected
        };return output
    }
    private fun extracted(n:Any,attribute:String):String=if(n is Html)when(attribute){"text"->n.element.text();"textNodes"->n.element.textNodes().map{it.text().trim()}.filter{it.isNotEmpty()}.joinToString("\n");"ownText"->n.element.ownText();"html"->n.element.html();"all"->n.element.outerHtml();else->n.element.attr(attribute)}else if(n is String||n is Number||n is Boolean)n.toString()else throw SourceProblem(FailureKind.PROTOCOL,"来源字段不是文字",diagnostic="LG_RESPONSE")
    private fun joined(values:Sequence<String>,separator:String):String {
        val out=StringBuilder()
        for(value in values){if(out.length+value.length+separator.length>1024*1024)throw SourceProblem(FailureKind.PROTOCOL,"规则结果过大",diagnostic="LG_SIZE");if(out.isNotEmpty())out.append(separator);out.append(value)}
        return out.toString()
    }
    fun value(context:Any,rawRule:String,baseUrl:String="",sourceUrl:String=""):String {
        val rule=normalized(rawRule)
        if(ValueRule.dynamic(rule))return ValueRule.text(ValueRule.evaluate(context,rule,baseUrl,sourceUrl=sourceUrl))
        if(rule.isBlank())return ""
        val parts=rule.split("##",limit=2)
        for(branch in tokens(parts[0],"||")) {
            val result=joined(tokens(branch,"&&").asSequence().flatMap{p->singleNodes(context,p.trim(),false).asSequence().map{extracted(it,attr(p))}}.filter{it.isNotBlank()},"\n")
            if(result.isNotBlank())return if(parts.size==2)SafeClean.apply(result,parts[1],true)else result
        };return ""
    }
    fun values(context:Any,rule:String):List<String> {var total=0;return nodes(context,rule).map{val value=extracted(it,attr(rule));total+=value.length;if(total>1024*1024)throw SourceProblem(FailureKind.UNSUPPORTED,"选择结果过大",diagnostic="LG_EXPR_LIMIT");value}.filter{it.isNotEmpty()}}
    fun content(context:Any,rawRule:String,baseUrl:String="",sourceUrl:String=""):String {
        val rule=normalized(rawRule)
        if(ValueRule.dynamic(rule)){val text=ValueRule.text(ValueRule.evaluate(context,rule,baseUrl,content=true,sourceUrl=sourceUrl));return if(Regex("</?[A-Za-z][^>]*>").containsMatchIn(text))EpubTextDocument(text).slice().text else text}
        val parts=rule.split("##",limit=2)
        var result=""
        for(branch in tokens(parts[0],"||")){
            result=joined(tokens(branch,"&&").asSequence().flatMap{p->singleNodes(context,p.trim(),false).asSequence().map{n->if(n is Html&&attr(p)in setOf("text","html","all"))EpubTextDocument(n.element.outerHtml()).slice().text else extracted(n,attr(p))}},"\n\n").replace("\r\n","\n").trim()
            if(result.isNotBlank())break
        };return if(parts.size==2)SafeClean.apply(result,parts[1],true)else result
    }
}
