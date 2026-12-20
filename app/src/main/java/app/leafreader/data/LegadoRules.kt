package app.leafreader.data

import org.json.*

internal fun ruleError(field:String):Nothing=throw SourceProblem(FailureKind.UNSUPPORTED,"不兼容规则：$field",diagnostic="LG_RULE_UNSUPPORTED")

/** Self-written non-executable subset. Persist only the validated execution plan. */
data class LegadoDefinition(val json:String,val retainedRights:Boolean,val warnings:List<String> = emptyList(),val anonymousSession:Boolean?=null) {
    val config:JSONObject get()=JSONObject(json)
    val name:String get()=config.getString("bookSourceName")
    val origin:String get()=LegadoOrigin.scope(config.getString("bookSourceUrl")).root.toString()
    // Keep canonical v1 identity, including existing rules, books, queues and progress.
    val usesGplCore:Boolean get()=config.optString("_engine")==GplRule.ENGINE
    val id:String get()="legado-v1-"+digest(json).take(32)
}
data class LegadoRejectedSource(val name:String,val reason:String,val number:Int=0)
data class LegadoImportResult(val accepted:List<LegadoDefinition>,val rejected:List<LegadoRejectedSource>,val reviewed:Int=accepted.size+rejected.size,val recovered:Boolean=false,val duplicates:Int=0,val warnings:List<LegadoRejectedSource> = emptyList())
internal object LegadoRules {
    const val MAX_IMPORT=20*1024*1024
    private val groups=linkedMapOf(
        "ruleSearch" to setOf("bookList","name","author","bookUrl","coverUrl","intro","nextUrl"),
        "ruleBookInfo" to setOf("name","author","coverUrl","intro","tocUrl","init"),
        "ruleToc" to setOf("chapterList","chapterName","chapterUrl","nextTocUrl"),
        "ruleContent" to setOf("content","nextContentUrl","replaceRegex"))
    private val inert=setOf("bookSourceGroup","bookSourceComment","bookUrlPattern","customOrder","lastUpdateTime","weight","respondTime","enabled","enabledExplore","enabledReview","enabledCookieJar","bookSourceType","exploreUrl","ruleExplore","ruleReview","jsLib","variableComment")
    private val ignored=mapOf("ruleSearch" to setOf("kind","wordCount","lastChapter","checkKeyWord"),"ruleBookInfo" to setOf("kind","wordCount","lastChapter","canReName"),"ruleToc" to setOf("updateTime"),"ruleContent" to setOf("title","imageStyle"))
    private val emptyOnly=setOf("loginUrl","loginUi","loginCheckJs","cookie","cookies","account","username","password","token","authorization","concurrentRate","ruleLogin","coverDecodeJs","bookSourceLoginUrl")
    private fun empty(v:Any?)=v==null||v==JSONObject.NULL||v==false||v==""||v is JSONObject&&v.length()==0||v is JSONArray&&v.length()==0
    private fun safeField(value:String)=value.takeIf{it.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,40}"))}?:"未知字段"
    fun parse(input:String,rights:Boolean):List<LegadoDefinition> {
        val result=review(input,rights)
        result.rejected.firstOrNull()?.let{throw SourceProblem(FailureKind.UNSUPPORTED,it.reason,diagnostic="LG_RULE_UNSUPPORTED")}
        return result.accepted
    }
    fun review(input:String,rights:Boolean):LegadoImportResult {
        if(!rights)ruleError("请先确认来源内容可下载并离线保留")
        val scan=LegadoCollection.scan(input);val accepted=mutableListOf<LegadoDefinition>();val rejected=mutableListOf<LegadoRejectedSource>()
        for(row in scan.rows) {
            val name=(row.json?.opt("bookSourceName")as?String)?.filterNot{it.isISOControl()}?.take(80)?.takeIf{it.isNotBlank()}?:"来源 ${row.number}"
            if(row.damaged||row.json==null){rejected+=LegadoRejectedSource(name,"JSON 损坏或编码无效；未修复此条",row.number);continue}
            try{accepted+=if(row.json.optString("_engine")==GplRule.ENGINE)validate(row.json,true)else try{validate(row.json)}catch(old:SourceProblem){try{validate(row.json,true)}catch(failure:SourceProblem){throw failure}}}catch(e:SourceProblem){rejected+=LegadoRejectedSource(name,e.message?:"不兼容规则",row.number)}catch(_:Exception){rejected+=LegadoRejectedSource(name,"不兼容规则：来源格式",row.number)}
        }
        val unique=accepted.groupBy{it.id}.values.map{copies->val first=copies.first();val choices=copies.map{it.anonymousSession}.distinct();if(choices.size<=1)first else first.copy(anonymousSession=if(false in choices)false else null,warnings=first.warnings+"重复定义的匿名会话设置不同，按关闭处理")};return LegadoImportResult(unique,rejected,scan.rows.size,scan.recovered,accepted.size-unique.size,unique.filter{it.warnings.isNotEmpty()}.map{LegadoRejectedSource(it.name,it.warnings.joinToString("；"))})
    }
    internal fun checkDepth(raw:String) {
        var depth=0;var quoted=false;var escaped=false
        for(c in raw){if(quoted){if(c<' ')ruleError("JSON 字符串损坏");if(escaped)escaped=false else if(c=='\\')escaped=true else if(c=='"')quoted=false}else when(c){'"'->quoted=true;'[','{'->{if(++depth>40)ruleError("JSON 嵌套过深")};']','}'->{if(--depth<0)ruleError("JSON 结构")}}}
        if(quoted||depth!=0)ruleError("JSON 结构")
    }
    private fun validate(root:JSONObject,core:Boolean=false):LegadoDefinition {
        val errors=mutableListOf<String>();val warnings=mutableListOf<String>()
        fun check(block:()->Unit){try{block()}catch(e:SourceProblem){errors+=e.message.orEmpty().removePrefix("不兼容规则：")}}
        for(k in root.keys().asSequence().toList().sorted())check {
            when {
                k in groups||k in setOf("bookSourceName","bookSourceUrl","searchUrl")->Unit
                k=="_engine"->{if(!core||root.optString(k)!=GplRule.ENGINE)ruleError("_engine：引擎标识不支持")}
                k=="header"->{LegadoRequest.headers(root.opt(k),"header",root.optString("bookSourceUrl"),true)}
                k=="enabledCookieJar"->{if(root.opt(k)!=JSONObject.NULL&&root.opt(k) !is Boolean)ruleError("enabledCookieJar：需要布尔值")}
                k in emptyOnly->{if(!empty(root.opt(k)))ruleError(k+"：不支持登录、脚本或额外请求配置")}
                k in inert->{if(k=="bookSourceType"&&root.optInt(k,0)!=0)ruleError(k+"：仅文字书源")}
                !empty(root.opt(k))->ruleError(safeField(k)+"：不支持的字段")
            }
        }
        for(k in listOf("bookSourceName","bookSourceUrl","searchUrl"))if(root.opt(k) !is String)errors+=k+"：缺少文字字段"
        val name=root.optString("bookSourceName").trim();if(name.length !in 1..80)errors+="bookSourceName：长度需为 1–80"
        val scope=runCatching{LegadoOrigin.scope(root.optString("bookSourceUrl"))}.getOrNull()
        if(scope==null||scope.root.rawQuery!=null)errors+="bookSourceUrl：需要无凭据的 HTTPS 地址"
        val search=root.optString("searchUrl");check{LegadoRequest.plan(search,scope?:CatalogOrigin("https://unresolved.invalid/"),"sample",1,resolveOrigin=scope!=null,sourceIdentity=root.optString("bookSourceUrl"))}
        val clean=JSONObject().put("bookSourceName",name).put("bookSourceUrl",if(scope==null)""else LegadoOrigin.identity(root.optString("bookSourceUrl"),scope)).put("searchUrl",search)
        if(core)clean.put("_engine",GplRule.ENGINE)
        val pattern=root.opt("bookUrlPattern")
        if(pattern is String&&pattern.isNotBlank())try{if(pattern.length>512)ruleError("bookUrlPattern：过长");com.google.re2j.Pattern.compile(pattern);clean.put("bookUrlPattern",pattern)}catch(_:Exception){warnings+="略过 bookUrlPattern（不支持的有界匹配）"}
        val staticHeaders=runCatching{LegadoRequest.headers(root.opt("header"),"header",root.optString("bookSourceUrl"),true)}.getOrDefault(emptyMap())
        if(staticHeaders.isNotEmpty())clean.put("header",JSONObject(staticHeaders))
        for((group,baseKeys)in groups){val keys=if(core&&group=="ruleToc")baseKeys+"isVolume"else baseKeys;val rules=root.optJSONObject(group)?:JSONObject();val out=JSONObject()
            if(root.has(group)&&root.opt(group)!=JSONObject.NULL&&root.opt(group)!is JSONObject)errors+="$group：需要规则对象"
            for(k in rules.keys().asSequence().toList().sorted())if(k !in keys&&k !in ignored[group].orEmpty()&&!empty(rules.opt(k)))errors+="$group.${safeField(k)}：不支持此运行规则"
            for(k in keys.sorted()){val v=rules.opt(k);if(v!=null&&v!=JSONObject.NULL&&v !is String){errors+="$group.$k：需要文字规则";continue}
                val r=if(v==null||v==JSONObject.NULL)""else(v as String).trim();if(r.isNotEmpty()){
                    val optional=(group in setOf("ruleSearch","ruleBookInfo")&&k in setOf("author","coverUrl","intro"))||(group=="ruleBookInfo"&&k=="name")
                    try{if(k=="replaceRegex"){if(core)GplCleanup.validate(r,"$group.$k")else SafeClean.validate(r,"$group.$k")}else {
                        if(core&&k in setOf("bookUrl","chapterUrl","tocUrl","nextUrl","nextTocUrl","nextContentUrl")&&r.contains("##")&&r.substringAfter("##").contains('{')&&Regex("(?i)webview|method|headers|body").containsMatchIn(r.substringAfter("##")))ruleError("$group.$k：不支持章节请求选项或 WebView")
                        val target=if(core&&group=="ruleToc"&&k=="chapterList")r.removePrefix("-").removePrefix("+")else r
                        DeclarativeState.validate(target,"$group.$k",k in setOf("bookList","chapterList","init"),core,core&&group=="ruleBookInfo"&&k=="init")
                    };out.put(k,r)}
                    catch(e:SourceProblem){if(optional)warnings+="略过 $group.$k（不支持此展示规则）"else errors+=e.message.orEmpty().removePrefix("不兼容规则：")}
                }
            };clean.put(group,out)
        }
        for((g,k)in listOf("ruleSearch" to "bookList","ruleSearch" to "name","ruleSearch" to "bookUrl","ruleToc" to "chapterList","ruleToc" to "chapterName","ruleToc" to "chapterUrl","ruleContent" to "content"))if(!(core&&g=="ruleToc"&&k=="chapterUrl")&&root.optJSONObject(g)?.optString(k).isNullOrBlank())errors+="$g.$k：缺少必需规则"
        if(errors.isNotEmpty())ruleError(errors.distinct().joinToString("；"))
        return LegadoDefinition(canonical(clean),true,warnings,root.opt("enabledCookieJar")as?Boolean)
    }
    private fun canonical(j:JSONObject):String=j.keys().asSequence().toList().sorted().joinToString(",","{","}"){k->JSONObject.quote(k)+":"+when(val v=j.get(k)){is JSONObject->canonical(v);else->JSONObject.quote(v.toString())}}
}
