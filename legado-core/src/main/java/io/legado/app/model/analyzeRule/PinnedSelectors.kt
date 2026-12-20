package io.legado.app.model.analyzeRule

import app.leafreader.legadoshadow.jsoup.Jsoup
import app.leafreader.legadoshadow.jsoup.nodes.Element
import app.leafreader.legadoshadow.jsoup.parser.Parser
import com.google.re2j.Pattern

/** Opaque scoped DOM: it never crosses into the app's EPUB/OPDS jsoup version. */
class HtmlNode internal constructor(internal val element:Element)
class JsonNode(val text:String)

/** GPL-3.0 adapter, 2026-12-02. No JS/runtime, accounts, transport or device bridge. */
object PinnedSelectors {
    fun sourceContext(body:String):HtmlNode {
        require(body.length<=1024*1024)
        val doc=if(body.trimStart().startsWith("<?xml",true))Jsoup.parse(body,Parser.xmlParser())else parseSourceHtml(body)
        require(doc.getAllElements().size<=20000)
        doc.traverse(object:app.leafreader.legadoshadow.jsoup.select.NodeVisitor {
            override fun head(node:app.leafreader.legadoshadow.jsoup.nodes.Node,depth:Int){require(depth<=128)}
        })
        return HtmlNode(doc)
    }
    fun sourceMarkup(body:String)=sourceContext(body).element.outerHtml()
    fun markup(context:HtmlNode):String=context.element.outerHtml()
    private fun unwrap(context:Any):Any=if(context is HtmlNode)context.element else context
    fun elements(context:Any,rule:String):List<Any> {
        require(rule.length<=4096);val c=unwrap(context);val r=rule.removePrefix("@@")
        val result:List<Any> = when {
            r.startsWith("@xpath:",true)||r.startsWith('/')||r.startsWith(".//")||r.startsWith("./")->AnalyzeByXPath(c).getElements(r.replaceFirst(Regex("(?i)^@xpath:"),"")).orEmpty().map{if(it.isElement)HtmlNode(it.asElement())else it.asString()}
            r.startsWith('$')||r.startsWith("@json:",true)->AnalyzeByJSonPath(c).getList(r.replaceFirst(Regex("(?i)^@json:"),"")).orEmpty().filterNotNull().map{JsonNode(net.minidev.json.JSONValue.toJSONString(it))}
            else->AnalyzeByJSoup(c).getElements(r).map(::HtmlNode)
        }
        require(result.size<=2000);return result
    }
    fun strings(context:Any,rule:String):List<String> {
        require(rule.length<=4096);val c=unwrap(context);val r=rule.removePrefix("@@")
        val values=when {
            r.startsWith("@xpath:",true)||r.startsWith('/')||r.startsWith(".//")||r.startsWith("./")->AnalyzeByXPath(c).getStringList(r.replaceFirst(Regex("(?i)^@xpath:"),""))
            r.startsWith('$')||r.startsWith("@json:",true)->AnalyzeByJSonPath(c).getStringList(r.replaceFirst(Regex("(?i)^@json:"),""))
            else->AnalyzeByJSoup(c).getStringList(r)
        }
        require(values.size<=2000&&values.sumOf{it.length}<=1024*1024);return values
    }
    private fun matching(context:Any,selector:String,names:List<String>,patterns:List<String>):List<Element> {
        require(names.size==patterns.size&&names.size<=4)
        val c=(context as?HtmlNode)?.element?:error("HTML_CONTEXT_REQUIRED")
        val tests=names.zip(patterns.map{require(it.length<=256);Pattern.compile(it)})
        val nodes=c.select(selector);require(nodes.size<=2000)
        return nodes.filter{e->tests.all{(a,p)->p.matcher(e.attr(a)).find()}}
    }
    fun matchingElements(context:Any,selector:String,names:List<String>,patterns:List<String>):List<HtmlNode> = matching(context,selector,names,patterns).map(::HtmlNode)
    fun matchingAttribute(context:Any,selector:String,attribute:String,names:List<String>,patterns:List<String>):List<String> {
        val values=matching(context,selector,names,patterns).map{e->when(attribute){
            "text"->e.text();"ownText"->e.ownText();"textNodes"->e.textNodes().joinToString("\n"){it.text()};"html"->e.html();"all"->e.outerHtml();else->e.attr(attribute)
        }}
        require(values.sumOf{it.length}<=1024*1024);return values
    }
}
