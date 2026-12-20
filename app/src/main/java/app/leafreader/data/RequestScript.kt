package app.leafreader.data

/** Recognizes a literal request builder, never runs a general request script. */
internal object RequestScript {
    fun normalize(value:String):String {
        val trimmed=AnonymousRequestPrelude.strip(value).trim()
        if(!trimmed.startsWith("@js:",true))return trimmed
        var code=trimmed.substring(4).trim();if(code.endsWith(';'))code=code.dropLast(1).trimEnd()
        if(code.length>8192)bad()
        if(code.startsWith('`'))return template(code)
        if(code.firstOrNull()in listOf('\'', '"')){
            val plan=PureExpression.compile(code,"searchUrl",emptySet());if(plan.dependencies.isNotEmpty())bad()
            return (plan.evaluate()as?String)?.takeIf{it.length<=8192}?:bad()
        }
        bad()
    }
    private fun template(code:String):String {
        val out=StringBuilder();var i=1;var closed=false
        while(i<code.length){val c=code[i++]
            if(c=='`'){if(i!=code.length)bad();closed=true;break}
            if(c=='\\'){
                if(i>=code.length)bad();val escaped=code[i++];out.append(when(escaped){'n'->'\n';'r'->'\r';'t'->'\t';'\\'->'\\';'`'->'`';'$'->'$';'"'->'"';'\''->'\'';else->bad()});continue
            }
            if(c=='$'&&i<code.length&&code[i]=='{'){
                i++;val begin=i;var quote:Char?=null;var escaped=false;var braces=0;var end=-1
                while(i<code.length){val ch=code[i]
                    if(escaped)escaped=false else if(quote!=null){if(ch=='\\')escaped=true else if(ch==quote)quote=null}
                    else when(ch){'\'','"'->quote=ch;'`'->bad();'{'->braces++;'}'->{if(braces==0){end=i;break}else braces--}}
                    i++
                }
                if(end<0)bad();val expression=code.substring(begin,end).trim();PureExpression.compile(expression,"searchUrl",setOf("key","page","baseUrl"));out.append("{{").append(expression).append("}}");i=end+1
            }else out.append(c)
            if(out.length>8192)bad()
        }
        if(!closed)bad();return out.toString()
    }
    private fun bad():Nothing=ruleError("searchUrl：仅支持字面请求模板，不执行请求脚本")
}
