package app.leafreader.legadocore.value

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import com.google.re2j.Pattern

/** A compiled value language, not JavaScript. No reflection, host objects, I/O or executable callbacks. */
object BoundedExpression {
    private const val LIMIT=1024*1024
    private val forbidden=setOf("__proto__","prototype","constructor","java","javax","Packages","android","window","document","globalThis","this","eval","Function","require","fetch","XMLHttpRequest","cookie","source","book","chapter","cache","_document","_sourceUrl","while","for","do","new","function","async","await","try","catch","return","import","export")
    private val unsafeProperty=setOf("__proto__","prototype","constructor","_document","_sourceUrl")
    private fun fail(reason:String="不支持的语法或能力"):Nothing=throw ExpressionFailure("LG_RULE_UNSUPPORTED","表达式：$reason")
    private fun valueError():Nothing=throw ExpressionFailure("LG_EXPR_VALUE","表达式未得到受支持的值")
    private fun limit():Nothing=throw ExpressionFailure("LG_EXPR_LIMIT","表达式资源上限")
    class Budget { var left=20000; fun step(n:Int=1){left-=n;if(left<0)limit()} }
    private fun size(v:Any?):Any? {when(v){is String->if(v.length>LIMIT)limit();is List<*>->if(v.size>2000)limit();is Map<*,*>->if(v.size>2000)limit()};return v}
    private data class Rx(val pattern:Pattern,val global:Boolean)
    private data class Token(val kind:String,val text:String="",val literal:Any?=null)
    internal interface Node {fun run(env:Map<String,Any?>,budget:Budget):Any?;fun urlEncoded():Boolean=false}
    private class Literal(val value:Any?):Node {override fun run(env:Map<String,Any?>,budget:Budget):Any?{budget.step();return value}}
    private class Variable(val name:String):Node {override fun run(env:Map<String,Any?>,budget:Budget):Any?{budget.step();return env[name]}}
    private class Property(val root:Node,val key:Node):Node {
        override fun run(env:Map<String,Any?>,budget:Budget):Any? {budget.step();val v=root.run(env,budget);val k=key.run(env,budget);return when(v){
            is Map<*,*>->{val s=str(k);if(s in unsafeProperty)fail();v[s]}
            is List<*>->if(k=="length")v.size.toLong()else v.getOrNull(integer(k))
            is String->if(k=="length")v.length.toLong()else v.getOrNull(integer(k))?.toString()
            else->valueError()
        }}
    }
    private class Selector(val rule:String,val multiple:Boolean,val core:Boolean,val backend:SelectorBackend):Node {
        override fun run(env:Map<String,Any?>,budget:Budget):Any? {
            val doc=env["_document"]?:valueError();val cost=backend.cost(doc);budget.step(1+cost);val base=env["baseUrl"] as?String?:""
            return backend.select(doc,rule,base,multiple,core)
        }
    }
    private class SourceIdentity:Node {override fun run(env:Map<String,Any?>,budget:Budget):Any?{budget.step();return (env["_sourceUrl"]as?String)?.takeIf{it.isNotEmpty()}?:valueError()}}
    private class ArrayNode(val items:List<Node>):Node {override fun run(env:Map<String,Any?>,budget:Budget)=items.map{it.run(env,budget)}}
    private class ObjectNode(val items:List<Pair<String,Node>>):Node {override fun run(env:Map<String,Any?>,budget:Budget)=items.associate{it.first to it.second.run(env,budget)}}
    private class Binary(val op:String,val a:Node,val b:Node):Node {
        override fun run(env:Map<String,Any?>,budget:Budget):Any? {budget.step();val x=a.run(env,budget)
            if(op=="||")return if(truth(x))x else b.run(env,budget)
            if(op=="&&")return if(!truth(x))x else b.run(env,budget)
            val y=b.run(env,budget);budget.step(((x as?String)?.length?:0)/128+((y as?String)?.length?:0)/128)
            return size(when(op){"+"->if(x is String||y is String)str(x)+str(y)else numeric(x)+numeric(y);"-"->numeric(x)-numeric(y);"*"->numeric(x)*numeric(y);"==","==="->equal(x,y,op=="==");"!=","!=="->!equal(x,y,op=="!=");"<"->compare(x,y)<0;">"->compare(x,y)>0;"<="->compare(x,y)<=0;">="->compare(x,y)>=0;else->fail()}).also{if(it is Long&&it !in -1_000_000_000L..1_000_000_000L)limit()}
        }
    }
    private class Assign(val name:String,val value:Node):Node {
        override fun run(env:Map<String,Any?>,budget:Budget):Any? {budget.step();val v=value.run(env,budget);@Suppress("UNCHECKED_CAST") val local=env as?MutableMap<String,Any?>?:valueError();local[name]=v;return v}
    }
    private class Conditional(val test:Node,val yes:Node,val no:Node):Node {override fun run(env:Map<String,Any?>,budget:Budget):Any? {budget.step();return(if(truth(test.run(env,budget)))yes else no).run(env,budget)}}
    private class Unary(val op:String,val node:Node):Node {override fun run(env:Map<String,Any?>,budget:Budget):Any?{budget.step();val v=node.run(env,budget);return when(op){"!"->!truth(v);"-"->-numeric(v);else->numeric(v)}}}
    private data class Lambda(val names:List<String>,val body:Node)
    private class Call(val receiver:Node?,val method:String,val arguments:List<Node>,val lambda:Lambda?):Node {
        override fun urlEncoded()=receiver==null&&method in setOf("encodeURIComponent","legacyEncode")
        override fun run(env:Map<String,Any?>,budget:Budget):Any? {
            budget.step();val r=receiver?.run(env,budget);val args=arguments.map{it.run(env,budget)}
            return size(if(lambda!=null){val list=r as?List<*>?:valueError();val result=ArrayList<Any?>();for((i,v)in list.withIndex()){budget.step();val vars=env+mapOf(lambda.names[0] to v)+(lambda.names.getOrNull(1)?.let{mapOf(it to i.toLong())}?:emptyMap());val item=lambda.body.run(vars,budget);if(method=="map")result+=item else if(truth(item))result+=v};result}else apply(r,method,args,budget))
        }
    }
    private fun numeric(v:Any?):Long {val n=when(v){null->0L;is Boolean->if(v)1L else 0L;is Number->v.toDouble().let{if(!it.isFinite()||it!=v.toLong().toDouble())valueError();v.toLong()};is String->v.trim().let{if(it.isEmpty())0L else it.toLongOrNull()?:valueError()};else->valueError()};if(n !in -1_000_000_000L..1_000_000_000L)limit();return n}
    private fun integer(v:Any?)=numeric(v).toInt()
    private fun equal(a:Any?,b:Any?,loose:Boolean):Boolean {
        if(a is Number&&b is Number)return a.toDouble()==b.toDouble()
        if(loose&&(a is Number&&b is String||a is String&&b is Number))return runCatching{numeric(a)==numeric(b)}.getOrDefault(false)
        return a==b
    }
    private fun compare(a:Any?,b:Any?):Int=if(a is String&&b is String)a.compareTo(b)else numeric(a).compareTo(numeric(b))
    private fun truth(v:Any?)=when(v){null->false;is Boolean->v;is String->v.isNotEmpty();is Number->v.toDouble()!=0.0&&!v.toDouble().isNaN();else->true}
    fun str(v:Any?):String=when(v){null->"null";is String->v;is Number->numberText(v);is Boolean->v.toString();is List<*>->join(v,",");is Map<*,*>->"[object Object]";else->valueError()}
    private fun native(v:Any?,budget:Budget,depth:Int=0):Any? {budget.step();if(depth>40)limit();return when(v){null,JSONObject.NULL->null;is JSONObject->v.keys().asSequence().associateWith{native(v.opt(it),budget,depth+1)};is JSONArray->(0 until v.length()).map{native(v.opt(it),budget,depth+1)};is List<*>->v.map{native(it,budget,depth+1)};is Map<*,*>->v.entries.associate{it.key.toString() to native(it.value,budget,depth+1)};else->v}.also(::size)}
    fun external(v:Any?):Any?=when(v){is Map<*,*>->JSONObject().apply{v.forEach{(k,x)->put(k.toString(),external(x)?:JSONObject.NULL)}};is List<*>->JSONArray().apply{v.forEach{put(external(it)?:JSONObject.NULL)}};is String->validText(v);else->v}
    fun validText(text:String):String {
        var i=0
        while(i<text.length){val c=text[i++];if(c.isHighSurrogate()){if(i>=text.length||!text[i].isLowSurrogate())invalidText();i++}else if(c.isLowSurrogate())invalidText()}
        return text
    }
    private fun invalidText():Nothing=throw ExpressionFailure("LG_EXPR_TEXT","文字变换产生了无效 Unicode")
    private fun numberText(n:Number):String {
        if(n is Byte||n is Short||n is Int||n is Long)return n.toString()
        val d=n.toDouble();if(!d.isFinite())valueError();if(d==0.0)return "0"
        val dec=java.math.BigDecimal.valueOf(d).stripTrailingZeros()
        return if(kotlin.math.abs(d)>=0.000001&&kotlin.math.abs(d)<1e21)dec.toPlainString()else dec.toString().replace("E+","e+").replace("E-","e-").replace("E","e+")
    }
    private fun join(values:List<*>,separator:String):String {val out=StringBuilder();for((i,v)in values.withIndex()){val s=if(v==null)""else str(v);if(out.length+s.length+(if(i>0)separator.length else 0)>LIMIT)limit();if(i>0)out.append(separator);out.append(s)};return out.toString()}
    private fun quote(text:String):String {
        val out=StringBuilder();out.append(34.toChar());var i=0
        fun escape(marker:Char){out.append(92.toChar()).append(marker)}
        fun unicode(c:Char){escape('u');out.append(c.code.toString(16).padStart(4,'0'))}
        while(i<text.length){val c=text[i++];when(c.code){
            34->escape(34.toChar());92->escape(92.toChar());8->escape('b');12->escape('f');10->escape('n');13->escape('r');9->escape('t')
            else->when{c<' '->unicode(c);c.isHighSurrogate()->if(i<text.length&&text[i].isLowSurrogate())out.append(c).append(text[i++])else unicode(c);c.isLowSurrogate()->unicode(c);else->out.append(c)}
        };if(out.length>LIMIT)limit()}
        return out.append(34.toChar()).toString()
    }
    private fun json(v:Any?):String {
        val out=StringBuilder();val budget=Budget()
        fun add(s:String){if(out.length+s.length>LIMIT)limit();out.append(s)}
        fun render(x:Any?,depth:Int){budget.step();if(depth>40)limit();when(x){is Map<*,*>->{add("{");for((i,e)in x.entries.withIndex()){if(i>0)add(",");add(quote(e.key.toString()));add(":");render(e.value,depth+1)};add("}")};is List<*>->{add("[");for((i,item)in x.withIndex()){if(i>0)add(",");render(item,depth+1)};add("]")};is String->add(quote(x));null->add("null");is Number->add(numberText(x));is Boolean->add(x.toString());else->valueError()}}
        render(v,0);return out.toString()
    }
    private fun replacement(template:String,whole:String,group:(Int)->String?,count:Int):String {
        val out=StringBuilder();var i=0
        while(i<template.length){if(template[i]=='$'&&i+1<template.length){val c=template[i+1];when{c=='$'->{out.append('$');i+=2;continue};c=='&'->{out.append(whole);i+=2;continue};c=='`'||c=='\''->fail();c in '1'..'9'->{var n=c.digitToInt();var used=2;if(i+2<template.length&&template[i+2].isDigit()&&n*10+template[i+2].digitToInt()<=count){n=n*10+template[i+2].digitToInt();used++};if(n<=count){out.append(group(n).orEmpty());i+=used;continue}}}};out.append(template[i++]);if(out.length>LIMIT)limit()};return out.toString()
    }
    private fun replace(s:String,pattern:Any?,template:String,all:Boolean,budget:Budget):String {
        val out=StringBuilder();var at=0
        if(pattern is Rx){val m=pattern.pattern.matcher(s);while(m.find()){budget.step();out.append(s,at,m.start()).append(replacement(template,m.group(),{m.group(it)},m.groupCount()));at=m.end();if(out.length>LIMIT)limit();if(!all&&!pattern.global)break}}
        else {val needle=pattern as?String?:valueError();var next=s.indexOf(needle);while(next>=0){budget.step();out.append(s,at,next).append(replacement(template,needle,{null},0));at=next+needle.length;if(!all)break;if(needle.isEmpty()){if(at>=s.length)break;out.append(s[at]);at++};next=s.indexOf(needle,at);if(out.length>LIMIT)limit()}}
        out.append(s,at,s.length);return out.toString()
    }
    private fun split(s:String,pattern:Any?,max:Int,budget:Budget):List<String> {
        if(max==0)return emptyList();val out=ArrayList<String>();var at=0
        fun add(x:String){budget.step();out+=x;if(out.size>2000)limit()}
        if(pattern is Rx){val m=pattern.pattern.matcher(s);if(m.groupCount()!=0)valueError();while(m.find()){if(m.start()==m.end())valueError();add(s.substring(at,m.start()));at=m.end();if(out.size>=max)return out}}
        else {val sep=pattern as?String?:return listOf(s);if(sep.isEmpty()){if(s.length>2000)limit();return s.take(max).map{it.toString()}};var i=s.indexOf(sep);while(i>=0){add(s.substring(at,i));at=i+sep.length;if(out.size>=max)return out;i=s.indexOf(sep,at)}}
        if(out.size<max)add(s.substring(at));return out
    }
    private fun apply(r:Any?,m:String,a:List<Any?>,b:Budget):Any? {
        b.step(1+(if(r is String)r.length/128 else if(r is List<*>)r.size/16 else 0)+a.sumOf{if(it is String)it.length/128 else 0})
        fun arg(i:Int)=a.getOrNull(i)
        fun string()=r as?String?:valueError()
        fun list()=r as?List<*>?:valueError()
        return when(m){
            "String"->str(arg(0));"Number"->numeric(arg(0));"parseInt"->Regex("^[+-]?[0-9]+").find(str(arg(0)).trimStart())?.value?.toLongOrNull()?:valueError()
            "JSON.parse"->StrictValueJson.parse(str(arg(0)),b)
            "JSON.stringify"->json(arg(0))
            "legacyBase64Decode"->base64(str(arg(0)),arg(1)?.let(::str),false)
            "legacyBase64Encode"->base64(str(arg(0)),null,true)
            "encodeURIComponent"->{val text=str(arg(0));try{Charsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(text))}catch(_:java.nio.charset.CharacterCodingException){valueError()};URLEncoder.encode(text,"UTF-8").replace("+","%20").replace("%21","!").replace("%27","'").replace("%28","(").replace("%29",")").replace("%7E","~")}
            "decodeURIComponent"->decode(str(arg(0)))
            "legacyEncode"->{val cs=when(arg(1)?.let(::str)?.lowercase()?:"utf-8"){"utf-8","utf8"->"UTF-8";"gbk","gb2312"->"GBK";else->valueError()};URLEncoder.encode(str(arg(0)),cs)}
            "trim"->string().trim{it.isWhitespace()||it=='\u00a0'||it=='\uFEFF'}
            "toLowerCase"->string().lowercase(Locale.ROOT);"toUpperCase"->string().uppercase(Locale.ROOT)
            "toString"->if(r==null)valueError()else str(r)
            "replace","replaceAll"->{val p=arg(0);if(m=="replaceAll"&&p is Rx&&!p.global)valueError();replace(string(),p,str(arg(1)),m=="replaceAll",b)}
            "split"->if(a.isEmpty())listOf(string())else split(string(),if(arg(0)is Rx)arg(0)else str(arg(0)),if(a.size>1)integer(arg(1)).let{if(it<0)2001 else it}else 2001,b)
            "join"->join(list(),if(a.isEmpty())","else str(arg(0)))
            "reverse"->{val values=list();if(values.size>1){@Suppress("UNCHECKED_CAST") val mutable=values as?MutableList<Any?>?:valueError();mutable.reverse()};values}
            "concat"->if(r is String)r+join(a.map{str(it)},"")else list()+a.flatMap{if(it is List<*>)it else listOf(it)}
            "slice","substring","substr"->{val n=if(r is String)r.length else list().size;val start=arg(0)?.let(::integer)?:0;fun relative(x:Int)=if(x<0)(n+x).coerceAtLeast(0)else x.coerceAtMost(n)
                var from=if(m=="substring")start.coerceIn(0,n)else relative(start);var to=when(m){"substring"->if(a.size>1)integer(arg(1)).coerceIn(0,n)else n;"substr"->(from+(if(a.size>1)integer(arg(1))else n).coerceAtLeast(0)).coerceAtMost(n);else->if(a.size>1)relative(integer(arg(1)))else n}
                if(m=="substring"&&from>to){val t=from;from=to;to=t};if(to<from)to=from;if(r is String)r.substring(from,to)else list().subList(from,to).toList()}
            "match"->{val rx=arg(0)as?Rx?:valueError();val match=rx.pattern.matcher(string());if(rx.global){val result=ArrayList<String>();while(match.find()){b.step();result+=match.group();if(result.size>2000)limit()};result.takeIf{it.isNotEmpty()}}else if(match.find()){var total=0;(0..match.groupCount()).map{val text=match.group(it);total+=text?.length?:0;if(total>LIMIT)limit();text}}else null}
            "indexOf","lastIndexOf"->(if(m=="indexOf")string().indexOf(str(arg(0)),arg(1)?.let(::integer)?:0)else string().lastIndexOf(str(arg(0)),if(a.size>1)integer(arg(1)).coerceIn(0,string().length)else string().length)).toLong()
            "charAt"->string().getOrNull(arg(0)?.let(::integer)?:0)?.toString().orEmpty()
            else->fail()
        }
    }
    private fun base64(text:String,encoding:String?,encode:Boolean):String {
        if(text.length>LIMIT)limit()
        try{
            if(encode){val bytes=validText(text).toByteArray(Charsets.UTF_8);if(bytes.size>LIMIT)limit();return java.util.Base64.getEncoder().encodeToString(bytes).also{size(it)}}
            val clean=text.filterNot{it in " \r\n\t\u000c"};val decoder=if(clean.any{it=='-'||it=='_'})java.util.Base64.getUrlDecoder()else java.util.Base64.getDecoder();val bytes=decoder.decode(clean);if(bytes.size>LIMIT)limit()
            val charset=when(encoding?.lowercase()?:"utf-8"){"utf-8","utf8"->Charsets.UTF_8;"gbk","gb2312"->java.nio.charset.Charset.forName("GBK");else->valueError()}
            return charset.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString().also{size(it)}
        }catch(e:ExpressionFailure){throw e}catch(_:Exception){throw ExpressionFailure("LG_EXPR_BASE64","Base64 文字数据或编码无效")}
    }
    private fun decode(s:String):String {
        val out=StringBuilder();var i=0
        while(i<s.length){if(s[i]!='%'){out.append(s[i++]);continue};val bytes=java.io.ByteArrayOutputStream();while(i<s.length&&s[i]=='%'){if(i+2>=s.length)valueError();val n=s.substring(i+1,i+3).toIntOrNull(16)?:valueError();bytes.write(n);i+=3};try{out.append(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())))}catch(_:java.nio.charset.CharacterCodingException){valueError()}}
        return out.toString()
    }
    data class Audit(val statements:Int,val nodes:Int,val maxDepth:Int,val dependencies:Set<String>,val instructions:Map<String,Int>)
    private fun inspect(statements:List<Pair<String?,Node>>,dependencies:Set<String>):Audit {
        val ops=sortedMapOf<String,Int>();var nodes=0;var maxDepth=0
        fun visit(n:Node,depth:Int){
            if(++nodes>4096||depth>64)limit();maxDepth=maxOf(maxDepth,depth)
            val op=when(n){is Call->"call:"+n.method;is Selector->if(n.core)"select:pinned"else"select:legacy";else->n.javaClass.simpleName}
            ops[op]=(ops[op]?:0)+1
            val children=when(n){
                is Property->listOf(n.root,n.key);is ArrayNode->n.items;is ObjectNode->n.items.map{it.second}
                is Binary->listOf(n.a,n.b);is Assign->listOf(n.value);is Conditional->listOf(n.test,n.yes,n.no);is Unary->listOf(n.node)
                is Call->listOfNotNull(n.receiver)+n.arguments+listOfNotNull(n.lambda?.body);else->emptyList()
            };children.forEach{visit(it,depth+1)}
        }
        statements.forEach{visit(it.second,1)};return Audit(statements.size,nodes,maxDepth,dependencies.toSet(),ops)
    }
    class Plan internal constructor(private val statements:List<Pair<String?,Node>>,val dependencies:Set<String>,val encodedOutput:Boolean) {
        fun audit():Audit=inspect(statements,dependencies)
        fun evaluate(result:Any?=null,baseUrl:String="",key:String="",page:Int=1,document:Any?=null,sourceUrl:String=""):Any? {
            val budget=Budget();val env=mutableMapOf<String,Any?>("result" to native(result,budget),"baseUrl" to baseUrl,"key" to key,"page" to page.toLong(),"_document" to document,"_sourceUrl" to sourceUrl);var last:Any?=null
            for((name,node)in statements){last=size(node.run(env,budget));if(name!=null)env[name]=last};if(last !is String)json(last);return size(last)
        }
    }
    fun compile(code:String,field:String="规则",allowed:Set<String> = setOf("result","baseUrl"),coreSelectors:Boolean=false,selectorBackend:SelectorBackend?=null):Plan=try{Parser(code,allowed,coreSelectors,selectorBackend).parse()}catch(e:ExpressionFailure){throw ExpressionFailure("LG_RULE_UNSUPPORTED","$field：JS 白名单表达式不支持（${e.message.orEmpty().removePrefix("不兼容规则：").take(160)}）")}catch(_:Exception){throw ExpressionFailure("LG_RULE_UNSUPPORTED","$field：JS 白名单表达式语法或正则不支持")}
    private class Parser(private val source:String,private val roots:Set<String>,private val coreSelectors:Boolean,private val backend:SelectorBackend?) {
        private var pos=0;private var token=Token("");private var count=0;private var depth=0;private var lineBefore=false
        private val immutable=mutableSetOf<String>();private val variables=roots.toMutableSet();private val used=mutableSetOf<String>()
        init{if(source.length>4096)fail();next()}
        private fun next(){
            var newline=false
            while(true){
                while(pos<source.length&&source[pos].isWhitespace()){if(source[pos] in "\n\r\u2028\u2029")newline=true;pos++}
                if(source.startsWith("//",pos)){pos+=2;while(pos<source.length&&source[pos] !in "\n\r\u2028\u2029")pos++;continue}
                if(source.startsWith("/*",pos)){val end=source.indexOf("*/",pos+2);if(end<0)fail("注释未闭合");if(source.substring(pos,end).any{it in "\n\r\u2028\u2029"})newline=true;pos=end+2;continue}
                break
            }
            lineBefore=newline
            if(++count>1024)fail();if(pos>=source.length){token=Token("end");return};val c=source[pos++]
            if(c=='\''||c=='"'){val s=StringBuilder();var closed=false;while(pos<source.length){val x=source[pos++];if(x==c){closed=true;break};if(x=='\\'){if(pos>=source.length)fail();val e=source[pos++];s.append(when(e){'n'->'\n';'r'->'\r';'t'->'\t';'b'->'\b';'f'->'\u000c';'v'->'\u000b';'0'->'\u0000';'u','x'->{val n=if(e=='u')4 else 2;if(pos+n>source.length)fail();val v=source.substring(pos,pos+n).toIntOrNull(16)?:fail();pos+=n;v.toChar()};'\n','\r'->fail();else->e})}else{if(x=='\n'||x=='\r')fail();s.append(x)}};if(!closed)fail();token=Token("literal",literal=s.toString());return}
            if(c.isDigit()){val begin=pos-1;while(pos<source.length&&source[pos].isDigit())pos++;val n=source.substring(begin,pos).toLongOrNull()?:fail();if(n>1_000_000)fail();token=Token("literal",literal=n);return}
            if(c.isLetter()||c=='_'||c=='$'){val begin=pos-1;while(pos<source.length&&(source[pos].isLetterOrDigit()||source[pos]in "_$"))pos++;val s=source.substring(begin,pos);token=Token("id",s);return}
            if(c=='/'){val p=StringBuilder();var escaped=false;var bracket=false;var closed=false;while(pos<source.length){val x=source[pos++];if(x=='\n'||x=='\r')fail();if(!escaped&&x=='/'&&!bracket){closed=true;break};p.append(x);if(!escaped&&x=='[')bracket=true;if(!escaped&&x==']')bracket=false;escaped=if(!escaped&&x=='\\')true else false};if(!closed||p.isEmpty()||p.length>1024)fail();val begin=pos;while(pos<source.length&&source[pos].isLetter())pos++;val flags=source.substring(begin,pos);if(flags.any{it !in "gims"}||flags.toSet().size!=flags.length)fail();var bits=0;if('i' in flags)bits=bits or Pattern.CASE_INSENSITIVE;if('m' in flags)bits=bits or Pattern.MULTILINE;if('s' in flags)bits=bits or Pattern.DOTALL;val compiled=Pattern.compile(p.toString(),bits);if(compiled.matcher("").groupCount()>32)fail();token=Token("literal",literal=Rx(compiled,'g' in flags));return}
            val rest=source.substring(pos-1);val op=listOf("===","!==","=>","==","!=","<=",">=","&&","||").firstOrNull{rest.startsWith(it)};if(op!=null){pos+=op.length-1;token=Token(op);return};if(c !in ".[](){},;:+-*!?=<>" )fail();token=Token(c.toString())
        }
        private fun take(kind:String):Boolean{if(token.kind!=kind)return false;next();return true}
        private fun need(kind:String){if(!take(kind))fail()}
        private fun name():String {if(token.kind!="id"||token.text in unsafeProperty)fail();return token.text.also{next()}}
        fun parse():Plan {val statements=mutableListOf<Pair<String?,Node>>();var lastDeclaration=false;while(token.kind!="end"){
            if(statements.size>=16)fail();lastDeclaration=false
            if(token.kind=="id"&&token.text=="if"){statements+=null to ifStatement()}
            else if(token.kind=="id"&&token.text in setOf("var","let","const")){val declaration=token.text;next();lastDeclaration=true;val n=name();if(n in variables||n in forbidden||n in setOf("JSON","String","Number","parseInt","encodeURIComponent","decodeURIComponent"))fail();need("=");val node=expression();variables+=n;if(declaration=="const")immutable+=n;statements+=n to node}
            else {val savedPos=pos;val savedToken=token;val savedLine=lineBefore;if(token.kind=="id"&&token.text in variables){val n=token.text;next();if(take("=")){if(n !in variables||n in immutable||n in setOf("baseUrl","key","page"))fail();statements+=n to expression()}else{pos=savedPos;token=savedToken;lineBefore=savedLine;statements+=null to expression()}}else statements+=null to expression()}
            if(token.kind!="end"&&token.kind!=";"&&!(lineBefore&&token.kind=="id"))fail("语句需要明确分隔");while(take(";")){} }
            if(statements.isEmpty()||lastDeclaration)fail();return Plan(statements,used.toSet(),statements.last().second.urlEncoded())
        }
        private fun ifStatement():Node {
            if(++depth>32)fail();if(token.kind!="id"||token.text!="if")fail();next();need("(");val condition=expression();need(")")
            val yes=branch();val no=if(token.kind=="id"&&token.text=="else"){next();if(token.kind=="id"&&token.text=="if")ifStatement()else branch()}else Literal(null)
            depth--;return Conditional(condition,yes,no)
        }
        private fun branch():Node {
            need("{");val savedPos=pos;val savedToken=token;val savedLine=lineBefore
            val node=if(token.kind=="id"&&token.text in variables){val n=token.text;next();if(take("=")){if(n in immutable||n in setOf("baseUrl","key","page"))fail();Assign(n,expression())}else{pos=savedPos;token=savedToken;lineBefore=savedLine;expression()}}else expression()
            take(";");need("}");return node
        }
        private fun expression():Node {if(++depth>32)fail();val node=conditional();depth--;return node}
        private fun conditional():Node {var n=binary(0);if(take("?")){val yes=expression();need(":");n=Conditional(n,yes,expression())};return n}
        private val levels=listOf(setOf("||"),setOf("&&"),setOf("==","===","!=","!=="),setOf("<",">","<=",">="),setOf("+","-"),setOf("*"))
        private fun binary(level:Int):Node {if(level==levels.size)return unary();var n=binary(level+1);while(token.kind in levels[level]){val op=token.kind;next();n=Binary(op,n,binary(level+1))};return n}
        private fun unary():Node {if(token.kind in setOf("!","+","-")){val op=token.kind;next();if(++depth>32)fail();val n=Unary(op,unary());depth--;return n};return postfix()}
        private fun postfix():Node {var n=primary();while(true){when{
            take(".")->{val k=name();n=if(token.kind=="(")method(n,k)else Property(n,Literal(k))}
            take("[")->{val key=expression();need("]");if(key is Literal&&key.value is String&&key.value in unsafeProperty)fail();n=Property(n,key)}
            else->return n
        }}}
        private fun primary():Node {if(token.kind=="literal")return Literal(token.literal).also{next()};if(take("(")){val n=expression();need(")");return n};if(take("[")){val items=mutableListOf<Node>();if(!take("]")){do{items+=expression();if(items.size>128)fail()}while(take(","));need("]")};return ArrayNode(items)}
            if(take("{")){val items=mutableListOf<Pair<String,Node>>();if(!take("}")){do{val k=if(token.kind=="literal"&&token.literal is String)(token.literal as String).also{next()}else name();if(k in unsafeProperty||items.any{it.first==k})fail();need(":");items+=k to expression();if(items.size>64)fail()}while(take(","));need("}")};return ObjectNode(items)}
            // Legacy spellings are parsed directly into fixed data instructions. No java/source object exists.
            if(token.kind=="id"&&token.text in setOf("java","source")){
                val root=token.text;next();need(".");val method=name()
                if(root=="source"){if(method!="getKey")fail();need("(");need(")");used+="sourceUrl";return SourceIdentity()}
                if(method in setOf("getString","getStringList")){need("(");if(token.kind!="literal"||token.literal !is String)fail();val selector=token.literal as String;next();need(")");val target=backend?:fail("选择器回调未开放");target.validate(selector,coreSelectors);used+="document";return Selector(selector,method=="getStringList",coreSelectors,target)}
                if(method=="encodeURI"){val a=args();if(a.size !in 1..2)fail();return Call(null,"legacyEncode",a,null)}
                if(method=="base64Decode"||method=="base64Encode"){val a=args();if(a.size !in (if(method=="base64Decode")1..2 else 1..1))fail();return Call(null,if(method=="base64Decode")"legacyBase64Decode"else"legacyBase64Encode",a,null)}
                fail()
            }
            val id=name();if(id=="true"||id=="false"||id=="null")return Literal(when(id){"true"->true;"false"->false;else->null})
            if(id=="JSON"){need(".");val m=name();if(m !in setOf("parse","stringify"))fail();return function("JSON.$m")}
            if(id in setOf("String","Number","parseInt","encodeURIComponent","decodeURIComponent"))return function(id)
            if(id !in variables)fail("未知变量或宿主能力");if(id in roots)used+=id;return Variable(id)
        }
        private fun function(name:String):Node {val args=args();if(args.size!=1)fail();return Call(null,name,args,null)}
        private fun args():List<Node>{need("(");val args=mutableListOf<Node>();if(!take(")")){do{args+=expression();if(args.size>8)fail()}while(take(","));need(")")};return args}
        private fun method(root:Node,m:String):Node {
            if(m in setOf("map","filter")){need("(");val names=mutableListOf<String>();if(take("(")){names+=name();if(take(","))names+=name();need(")")}else names+=name();if(names.distinct().size!=names.size||names.any{it in variables||it in forbidden})fail();need("=>");variables+=names;val body=expression();variables.removeAll(names.toSet());need(")");return Call(root,m,emptyList(),Lambda(names,body))}
            val counts=mapOf("trim" to 0..0,"toLowerCase" to 0..0,"toUpperCase" to 0..0,"toString" to 0..0,"replace" to 2..2,"replaceAll" to 2..2,"split" to 0..2,"join" to 0..1,"reverse" to 0..0,"concat" to 1..8,"slice" to 0..2,"substring" to 0..2,"substr" to 1..2,"match" to 1..1,"indexOf" to 1..2,"lastIndexOf" to 1..2,"charAt" to 0..1)
            val allowed=counts[m]?:fail();val args=args();if(args.size !in allowed)fail();return Call(root,m,args,null)
        }
    }
}
