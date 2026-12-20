package app.leafreader.data

import org.json.JSONObject

/** Book/chapter data only. No source globals, credentials, I/O, callbacks or script engine. */
internal object DeclarativeState {
    private val marker=Regex("(?i)@put:|@get:")
    private val key=Regex("[A-Za-z_][A-Za-z0-9_-]{0,39}")
    private data class Plan(val puts:Map<String,String>,val rule:String,val literal:Boolean)
    fun active(rule:String)=marker.containsMatchIn(rule)
    private fun name(s:String):String {if(!key.matches(s)||s in setOf("constructor","prototype","__proto__"))ruleError("变量名不支持");return s}
    class Variables(saved:JSONObject?=null,var bookName:String="",var chapterTitle:String?=null,private val fallback:JSONObject=JSONObject(),var bookAuthor:String="") {
        private val data=copy(saved)
        fun forkChapter(title:String,saved:JSONObject?=null)=Variables(saved,bookName,title,snapshot(),bookAuthor)
        fun get(key:String):String=when {key=="bookName"->bookName;key=="title"&&chapterTitle!=null->chapterTitle.orEmpty();else->data.optString(key).takeIf{it.isNotEmpty()}?:fallback.optString(key)}
        fun put(key:String,value:String){name(key);PureExpression.validText(value);if(value.length>4096)ruleError("变量值超过 4096 字符");val next=copy(data).put(key,value);copy(next);data.put(key,value)}
        fun snapshot()=copy(data)
    }
    fun copy(saved:JSONObject?):JSONObject {
        val j=saved?:JSONObject();if(j.length()>32||j.toString().toByteArray().size>32768)ruleError("变量最多 32 项 / 32 KiB")
        val out=JSONObject();for(k in j.keys().asSequence().toList().sorted()){name(k);val v=j.opt(k);if(v !is String||v.length>4096)ruleError("变量只支持有界文字");PureExpression.validText(v);out.put(k,v)};return out
    }
    /** Flat map parser: quoted string values; legacy unquoted keys and single quotes are data. */
    private class MapReader(private val text:String,var at:Int) {
        private fun spaces(){while(at<text.length&&text[at].isWhitespace())at++}
        private fun take(c:Char){spaces();if(text.getOrNull(at++)!=c)ruleError("put 需要扁平文字映射")}
        private fun string():String {spaces();val quote=text.getOrNull(at++)?:ruleError("put 字符串未闭合");if(quote!='\''&&quote!='"')ruleError("put 值必须是带引号的文字规则");val b=StringBuilder()
            while(at<text.length){val c=text[at++];if(c==quote)return b.toString();if(c<' ')ruleError("put 字符串无效");if(c!='\\')b.append(c)else{val e=text.getOrNull(at++)?:ruleError("put 转义无效");b.append(when(e){'\\','/','\'','"'->e;'n'->'\n';'r'->'\r';'t'->'\t';'b'->'\b';'f'->'\u000c';'u'->{val hex=text.substring(at,(at+4).coerceAtMost(text.length));if(hex.length!=4)ruleError("put 转义无效");at+=4;(hex.toIntOrNull(16)?:ruleError("put 转义无效")).toChar()};else->ruleError("put 转义无效")})};if(b.length>4096)ruleError("put 规则过长")};ruleError("put 字符串未闭合")
        }
        fun read():Map<String,String>{take('{');val out=linkedMapOf<String,String>();spaces();if(text.getOrNull(at)=='}'){at++;return out}
            while(true){spaces();val k=if(text.getOrNull(at)in listOf('\'','"'))string()else{val begin=at;while(at<text.length&&(text[at].isLetterOrDigit()||text[at]in "_-"))at++;text.substring(begin,at)};name(k);take(':');if(out.containsKey(k))ruleError("put 变量重复");out[k]=string();if(out.size>32)ruleError("put 变量过多");spaces();when(text.getOrNull(at++)){'}'->return out;','->Unit;else->ruleError("put 需要扁平文字映射")}}
        }
    }
    private fun plan(raw:String,list:Boolean,field:String,core:Boolean=false,allowPutOnly:Boolean=false):Plan {
        if(raw.length>4096)ruleError("$field：规则过长")
        val puts=linkedMapOf<String,String>();val body=StringBuilder();var at=0
        while(true){val m=Regex("(?i)@put:").find(raw,at)?:break;body.append(raw,at,m.range.first);val reader=MapReader(raw,m.range.last+1);for((k,v)in reader.read()){if(puts.containsKey(k))ruleError("$field：put 变量重复");if(v.any{it=='{'||it=='}'})ruleError("$field：put 值不支持嵌套花括号");if(active(v))ruleError("$field：put 值不支持递归变量");if(core)GplRule.validate(v,field)else BasicRule.validate(v,field);puts[k]=v};if(puts.size>32)ruleError("$field：put 变量过多");at=reader.at}
        body.append(raw,at,raw.length);val rule=body.toString().trim();if(rule.isEmpty()){if(core&&allowPutOnly&&puts.isNotEmpty())return Plan(puts,"",false);ruleError("$field：put 后需要返回内容的规则")}
        if(Regex("(?i)@js|<\\s*/?js|\\{\\{|@webjs").containsMatchIn(rule))ruleError("$field：变量组合不执行脚本或模板")
        val gets=Regex("(?i)@get:\\{([^}]+)}");val rest=gets.replace(rule){name(it.groupValues[1]);""}
        if(gets.findAll(rule).count()>32)ruleError("$field：get 变量过多");val literal=gets.containsMatchIn(rule);if(marker.containsMatchIn(rest))ruleError("$field：变量指令无效")
        if(literal){if(list)ruleError("$field：列表不支持变量文字");val clean=rest.split("##",limit=2);if(clean.size==2)SafeClean.validate(clean[1],field,true)}else if(core)GplRule.validate(rule,field,list)else BasicRule.validate(rule,field,list)
        return Plan(puts,rule,literal)
    }
    fun validate(rule:String,field:String,list:Boolean=false,core:Boolean=false,allowPutOnly:Boolean=false){if(!active(rule)){if(core)GplRule.validate(rule,field,list)else BasicRule.validate(rule,field,list);return};try{plan(rule,list,field,core,allowPutOnly)}catch(e:SourceProblem){val reason=e.message.orEmpty().removePrefix("不兼容规则：");ruleError(if(reason.startsWith(field))reason else "$field：$reason")}}
    class Page(var context:Any,val variables:Variables,val baseUrl:String,val sourceUrl:String,private val core:Boolean=false) {
        private fun prepare(rule:String,list:Boolean,allowPutOnly:Boolean=false):Pair<String,Boolean>{if(!active(rule))return rule to false;val p=plan(rule,list,"变量规则",core,allowPutOnly);for((k,v)in p.puts)variables.put(k,if(core)GplRule.value(context,v,variables.bookName,variables.bookAuthor,variables.chapterTitle.orEmpty(),baseUrl,sourceUrl)else BasicRule.value(context,v,baseUrl,sourceUrl));return p.rule to p.literal}
        fun value(rule:String):String{val(r,literal)=prepare(rule,false);if(!literal)return if(core)GplRule.value(context,r,variables.bookName,variables.bookAuthor,variables.chapterTitle.orEmpty(),baseUrl,sourceUrl)else BasicRule.value(context,r,baseUrl,sourceUrl);val parts=r.split("##",limit=2);val value=Regex("(?i)@get:\\{([^}]+)}").replace(parts[0]){variables.get(it.groupValues[1])};if(value.length>65536)ruleError("变量结果过长");PureExpression.validText(value);return if(parts.size==2)SafeClean.apply(value,parts[1],true)else value}
        fun nodes(rule:String,required:Boolean=false,allowPutOnly:Boolean=false):List<Any>{val(r,_)=prepare(rule,true,allowPutOnly)
            if(core&&allowPutOnly&&r.isEmpty())return listOf(GplRule.document(""))
            return if(core)GplRule.nodes(context,r,required,baseUrl,sourceUrl)else BasicRule.nodes(context,r,required,baseUrl,sourceUrl)}
        fun content(rule:String):String {if(!active(rule))return if(core)GplRule.content(context,rule,variables.bookName,variables.bookAuthor,variables.chapterTitle.orEmpty(),baseUrl,sourceUrl)else BasicRule.content(context,rule,baseUrl,sourceUrl);val(r,literal)=prepare(rule,false);return if(literal){val parts=r.split("##",limit=2);val value=Regex("(?i)@get:\\{([^}]+)}").replace(parts[0]){variables.get(it.groupValues[1])};if(value.length>65536)ruleError("变量结果过长");PureExpression.validText(value);val text=if(Regex("</?[A-Za-z][^>]*>").containsMatchIn(value))EpubTextDocument(value).slice().text else value;if(parts.size==2)SafeClean.apply(text,parts[1],true)else text}else if(core)GplRule.content(context,r,variables.bookName,variables.bookAuthor,variables.chapterTitle.orEmpty(),baseUrl,sourceUrl)else BasicRule.content(context,r,baseUrl,sourceUrl)}
    }
}
