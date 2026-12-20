package app.leafreader.data

/**
 * Compile a small anonymous-request initializer, never evaluate JavaScript.
 * This compiles a reset instruction for this source-only anonymous session. It
 * never shares or clears a browser/account jar; disabled sessions are unchanged. No cookie,
 * source or Java host object is exposed. Everything outside this grammar is left
 * to the normal rejecting validator; it cannot silently discard side effects.
 */
internal object AnonymousRequestPrelude {
    private val identifier=Regex("[A-Za-z_][A-Za-z0-9_]{0,31}")
    private val source=Regex("source\\s*\\.\\s*(?:key|getKey\\s*\\(\\s*\\))")
    private val assignment=Regex("(?:(?:var|let|const)\\s+)?([A-Za-z_][A-Za-z0-9_]{0,31})\\s*=\\s*(.+)")
    private val reset=Regex("cookie\\s*\\.\\s*removeCookie\\s*\\(\\s*(.*?)\\s*\\)")
    private val reserved=setOf("source","cookie","java","book","chapter","key","page","baseUrl","constructor","prototype","__proto__")+
        "break case catch class const continue debugger default delete do else enum export extends false finally for function if implements import in instanceof interface let new null package private protected public return static super switch this throw true try typeof var void while with yield await".split(' ')
    fun strip(input:String):String {
        var rest=input.trimStart();var count=0
        while(rest.startsWith("{{")) {
            val end=rest.indexOf("}}",2);if(end<0||end>1024)return rest
            val code=rest.substring(2,end)
            if(!code.contains("cookie"))return rest
            if(!compile(code))return rest
            if(++count>2)ruleError("searchUrl：匿名初始化过多")
            rest=rest.substring(end+2).trimStart()
        }
        return rest
    }
    private fun compile(code:String):Boolean {
        if(code.length>1024||code.any{it in "{}'\"`\\"})return false
        val statements=code.split(';').map{it.trim()}.let{if(it.lastOrNull().isNullOrEmpty())it.dropLast(1)else it}
        if(statements.isEmpty()||statements.size>4||statements.any{it.isEmpty()})return false
        val aliases=mutableSetOf<String>();var cleared=false
        for((index,s)in statements.withIndex()) {
            val clear=reset.matchEntire(s)
            if(clear!=null) {
                val argument=clear.groupValues[1].trim()
                if(!source.matches(argument)&&argument !in aliases)return false
                cleared=true
            } else {
                // Assignment values must be this source's identity; no shadowing,
                // reads, expression calls, escaping, concatenation or persistent state.
                val a=assignment.matchEntire(s)?:return false
                val name=a.groupValues[1]
                if(!identifier.matches(name)||name in reserved||name in aliases||!source.matches(a.groupValues[2].trim())||index==statements.lastIndex)return false
                aliases+=name
            }
        }
        return cleared&&reset.matches(statements.last())
    }
}
