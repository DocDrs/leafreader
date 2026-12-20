package app.leafreader.data

/** Four read-only metadata substitutions; not a script expression parser or host getter. */
internal object GplCleanup {
    private val token=Regex("\\{\\{([^{}]*)}}")
    private val names=setOf("title","chapter.title","book.name","book.author")
    private fun expand(raw:String,book:String,author:String,title:String):String {
        if(raw.length>4096||token.findAll(raw).count()>16)ruleError("清理模板过长")
        val s=token.replace(raw){m->when(m.groupValues[1].trim()){
            "title","chapter.title"->title
            "book.name"->book
            "book.author"->author
            else->ruleError("清理模板仅支持书名、作者和章名")
        }}
        if(s.length>4096||s.contains("{{")||s.contains("}}"))ruleError("清理模板无效或扩展过大")
        PureExpression.validText(s);return s
    }
    fun validate(raw:String,field:String,inline:Boolean=false) {
        if(token.findAll(raw).any{it.groupValues[1].trim() !in names})ruleError("$field：清理模板仅支持书名、作者和章名")
        SafeClean.validate(expand(raw,"验证书名","验证作者","验证章名"),field,inline)
    }
    fun apply(text:String,raw:String,book:String,author:String,title:String,inline:Boolean=false)=SafeClean.apply(text,expand(raw,book,author,title),inline)
}
