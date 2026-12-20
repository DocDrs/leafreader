package app.leafreader.data

import com.google.re2j.Pattern
import io.legado.app.model.analyzeRule.PinnedSelectors
import org.jsoup.Jsoup
import io.legado.app.model.analyzeRule.HtmlNode
import io.legado.app.model.analyzeRule.JsonNode
import org.json.*

/** Audited declarative entry to pinned GPL selectors. No script or original host objects. */
internal object GplRule {
    const val ENGINE="gpl-declarative-v1"
    private val attrs=setOf("text","ownText","textNodes","html","all","href","src","content","title","value","alt","data-src","data-href","data-original","data-url","data-lazy-src")
    private val regexAttr=Regex("\\[([A-Za-z_:][A-Za-z0-9_:-]*)\\s*~=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^]]*))]")
    private data class AttributeRule(val selector:String,val attr:String,val tests:List<Pair<String,Pattern>>)
    private fun fail(field:String,s:String):Nothing=ruleError("$field：$s")
    private fun attributeRule(raw:String,field:String):AttributeRule? {
        if(!raw.contains("~="))return null
        val at=raw.lastIndexOf('@');val selector=if(at<0)raw else raw.substring(0,at);val attr=if(at<0)"text"else raw.substring(at+1)
        if(attr !in attrs||selector.contains('@')||selector.contains("&&")||selector.contains("||")||selector.contains("%%"))fail(field,"正则属性仅支持单个元素步骤")
        val matches=regexAttr.findAll(selector).toList();if(matches.isEmpty()||matches.size>4)fail(field,"正则属性语法不支持")
        val tests=matches.map{m->val re=m.groupValues.drop(2).firstOrNull{it.isNotEmpty()}.orEmpty();if(re.length !in 1..256)fail(field,"正则属性过长");m.groupValues[1] to try{Pattern.compile(re)}catch(_:Exception){fail(field,"属性正则不受 RE2 支持")}}
        val ordinary=regexAttr.replace(selector){"[${it.groupValues[1]}]"};if(ordinary.contains("~="))fail(field,"属性正则未完整解析")
        // Filtering must apply to the selected element, never an ancestor in a combinator chain.
        var depth=0;var quote:Char?=null;var escaped=false
        for(c in ordinary){if(escaped){escaped=false;continue};if(c=='\\'){escaped=true;continue};if(quote!=null){if(c==quote)quote=null;continue};if(c=='\''||c=='\"'){quote=c;continue};if(c=='[')depth++;if(c==']')depth--;if(depth==0&&(c.isWhitespace()||c in ">+~,():"))fail(field,"正则属性不支持跨元素组合")}
        return AttributeRule(ordinary,attr,tests)
    }
    private fun split(raw:String)=raw.split("##",limit=2)
    fun validate(raw:String,field:String,list:Boolean=false) {
        if(raw.isBlank()||raw.length>4096)fail(field,"空或过长规则")
        if(templateActive(raw)){if(list)fail(field,"列表不支持标量模板");templateParts(raw,field);return}
        val program=ValueRule.program(raw,field,true)
        if(program!=null){if(program.prefix.isNotEmpty())validate(program.prefix,field,list);return}
        if(Regex("(?i)@js|<\\s*/?js|@webjs|javascript:|\\bjava\\.|\\{\\{|@get|@put").containsMatchIn(raw.substringBefore("##")))fail(field,"不支持 JS 或宿主能力（仅声明式规则）")
        val parts=split(raw);if(parts.size>1){if(list)fail(field,"列表不支持文字清理");GplCleanup.validate(parts[1],field,true)}
        val rule=parts[0].trim().removePrefix("@@")
        if(rule.startsWith('$')||rule.startsWith("@json:",true)){BasicRule.validate(parts[0],field,list);return}
        if(DeclarativePath.isXpath(rule)){
            // JsoupXpath's pinned html() is a DOM serialization function, not a W3C/host extension.
            // Validate the bounded element path separately; only the GPL parser evaluates html().
            if(rule.endsWith("/html()")){
                if(list||rule.length>512)fail(field,"XPath html() 仅支持有界标量提取")
                BasicRule.validate(rule.removeSuffix("/html()"),field,true)
            }else BasicRule.validate(parts[0],field,list)
            return
        }
        if(Regex("(?i):matches|:has\\(|:contains\\w*\\(").containsMatchIn(rule))fail(field,"不支持回溯正则或递归伪类")
        if(rule.count{it=='@'}>20||rule.count{it=='['}>20||rule.count{it=='('}>12||rule.windowed(2).count{it in setOf("&&","||","%%")}>12)fail(field,"选择器组合过多")
        val ar=attributeRule(rule,field)
        if(list&&ar!=null&&rule.contains('@'))fail(field,"列表需元素，不能提取属性")
        // Reject Java-regex attribute operations unless rewritten to RE2 filtering above.
        if(rule.contains("~=")&&ar==null)fail(field,"不支持此属性正则")
        if(list&&rule.substringAfterLast('@') in attrs)fail(field,"列表需元素选择器")
        try{if(ar!=null)Jsoup.parse("").select(ar.selector)else if(list)PinnedSelectors.elements("",rule)else PinnedSelectors.strings("",rule)}catch(e:SourceProblem){throw e}catch(e:IndexOutOfBoundsException){
            // Upstream numeric ranges can access an index on an empty validation DOM.
            // Validate syntax without those numeric suffixes only; runtime uses the unchanged rule.
            val syntax=rule.replace(Regex("\\[!?[-0-9:, ]+]"),"")
            if(ar!=null||syntax==rule)fail(field,"原版选择器语法或索引不支持")
            try{if(list)PinnedSelectors.elements("",syntax)else PinnedSelectors.strings("",syntax)}catch(_:Exception){fail(field,"原版选择器语法或索引不支持")}
        }catch(_:Exception){fail(field,"原版选择器语法或索引不支持")}
    }
    fun document(body:String):Any=if(body.trimStart().let{it.startsWith('{')||it.startsWith('[')})BasicRule.document(body)else PinnedSelectors.sourceContext(body)
    fun legacyDocument(body:String):Any=if(body.trimStart().let{it.startsWith('{')||it.startsWith('[')})BasicRule.document(body)else BasicRule.Html(Jsoup.parse(PinnedSelectors.sourceMarkup(body)),body)
    private fun context(c:Any):Any=when(c){is HtmlNode->c;is BasicRule.Html->c.element.outerHtml();else->c.toString()}
    private fun wrap(v:Any):Any=when(v){is JsonNode->BasicRule.document(v.text);else->v}
    private fun problem(e:Exception):Nothing {if(e is SourceProblem)throw e;throw SourceProblem(FailureKind.PROTOCOL,"来源规则与响应不匹配",diagnostic="LG_GPL_RESPONSE")}
    fun nodes(c:Any,raw:String,required:Boolean=false,baseUrl:String="",sourceUrl:String=""):List<Any> {
        validate(raw,"规则",true)
        ValueRule.program(raw,"规则",true)?.let { p->
            val input=if(p.prefix.isBlank())data(c)else nodes(c,p.prefix,required,baseUrl,sourceUrl).map{if(it is HtmlNode)data(it)else it}
            return ValueRule.nodes(p.plan.evaluate(input,baseUrl,document=c,sourceUrl=sourceUrl)).map{if(it is BasicRule.Html)document(it.element.outerHtml())else it}
        }
        if(raw.startsWith('$')||raw.startsWith("@json:",true))return BasicRule.nodes(c,raw,required,baseUrl,sourceUrl)
        if(c is JSONObject&&raw.matches(Regex("[A-Za-z_][A-Za-z0-9_-]*")))return BasicRule.nodes(c,"$."+raw,required,baseUrl,sourceUrl)
        attributeRule(raw,"规则")?.let{ar->return try{PinnedSelectors.matchingElements(context(c),ar.selector,ar.tests.map{it.first},ar.tests.map{it.second.pattern()})}catch(e:Exception){problem(e)}}
        return try{PinnedSelectors.elements(context(c),raw).map(::wrap)}catch(e:Exception){problem(e)}
    }
    private fun templateActive(raw:String)=raw.substringBefore("##").contains("{{")
    private fun templateParts(raw:String,field:String):Pair<List<ValueRule.Part>,String?> {
        val p=split(raw)
        if(Regex("(?i)@js|<js|@webjs|javascript:|@get|@put").containsMatchIn(p[0]))fail(field,"模板不支持额外程序或状态指令")
        val parts=ValueRule.parts(p[0],field,core=true)
        if(p.size>1)GplCleanup.validate(p[1],field,true)
        return parts to p.getOrNull(1)
    }
    private fun templateValue(c:Any,raw:String,book:String,author:String,title:String,baseUrl:String,sourceUrl:String):String {
        val(parts,cleanup)=templateParts(raw,"模板");val out=StringBuilder()
        for(part in parts){val text=when{part.literal!=null->part.literal;part.path!=null->value(c,part.path,book,author,title,baseUrl,sourceUrl);else->ValueRule.text(part.plan!!.evaluate(data(c),baseUrl,document=c,sourceUrl=sourceUrl))}
            if(out.length+text.length>1024*1024)throw SourceProblem(FailureKind.UNSUPPORTED,"模板结果过大",diagnostic="LG_EXPR_LIMIT");out.append(text)
        }
        return if(cleanup==null)out.toString()else GplCleanup.apply(out.toString(),cleanup,book,author,title,true)
    }
    private fun data(c:Any):Any=when(c){is HtmlNode->PinnedSelectors.markup(c);is JsonNode->c.text;is JSONObject,is JSONArray->c.toString();is BasicRule.Html->c.element.outerHtml();else->c}
    fun strings(c:Any,raw:String):List<String> {
        validate(raw,"静态选择指令");val p=split(raw);val ar=attributeRule(p[0],"静态选择指令")
        val values=try{if(ar!=null)PinnedSelectors.matchingAttribute(context(c),ar.selector,ar.attr,ar.tests.map{it.first},ar.tests.map{it.second.pattern()})else PinnedSelectors.strings(context(c),p[0])}catch(e:Exception){problem(e)}
        return if(p.size>1)values.map{GplCleanup.apply(it,p[1],"","","",true)}else values
    }
    fun value(c:Any,raw:String,book:String="",author:String="",title:String="",baseUrl:String="",sourceUrl:String=""):String {
        if(raw.isBlank())return "";validate(raw,"规则")
        if(templateActive(raw))return templateValue(c,raw,book,author,title,baseUrl,sourceUrl)
        ValueRule.program(raw,"规则",true)?.let { p->
            val input=if(p.prefix.isBlank())data(c)else value(c,p.prefix,book,author,title,baseUrl,sourceUrl)
            return ValueRule.text(p.plan.evaluate(input,baseUrl,document=c,sourceUrl=sourceUrl))
        }
        val p=split(raw);val ar=attributeRule(p[0],"规则")
        val values=try{if(ar!=null)PinnedSelectors.matchingAttribute(context(c),ar.selector,ar.attr,ar.tests.map{it.first},ar.tests.map{it.second.pattern()})else if(c is JSONObject&&p[0].matches(Regex("[A-Za-z_][A-Za-z0-9_-]*")))listOf(BasicRule.value(c,p[0]))else PinnedSelectors.strings(context(c),p[0])}catch(e:Exception){problem(e)}
        if(values.size>2000||values.sumOf{it.length}>1024*1024)throw SourceProblem(FailureKind.UNSUPPORTED,"选择结果过大",diagnostic="LG_SIZE")
        val text=values.filter{it.isNotBlank()}.joinToString("\n");if(text.length>1024*1024)throw SourceProblem(FailureKind.UNSUPPORTED,"选择结果过大",diagnostic="LG_SIZE");PureExpression.validText(text);return if(p.size>1)GplCleanup.apply(text,p[1],book,author,title,true)else text
    }
    fun content(c:Any,raw:String,book:String="",author:String="",title:String="",baseUrl:String="",sourceUrl:String=""):String {
        // AnalyzeRule performs inline replacement before BookContent formats the HTML.
        val value=value(c,raw,book,author,title,baseUrl,sourceUrl)
        return if(Regex("</?[A-Za-z][^>]*>").containsMatchIn(value))EpubTextDocument(value).slice().text else value
    }
}
