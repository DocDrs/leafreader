package app.leafreader.data

import org.json.*

/** Bounded recovery of whole, independently parseable objects. Never repairs rule text. */
internal object LegadoCollection {
    data class Row(val number:Int,val json:JSONObject?,val damaged:Boolean=false)
    data class Scan(val rows:List<Row>,val recovered:Boolean)
    const val MAX_ROWS=5000
    private const val MAX_OBJECT=512*1024
    private val start=Regex("\\{(?=\\s*\"(?:bookSource[A-Za-z]*|bookUrlPattern|customOrder|enabled[A-Za-z]*|exploreUrl|header|jsLib|lastUpdateTime|rule[A-Za-z]*|weight|concurrentRate|respondTime|searchUrl)\"\\s*:)")
    fun scan(input:String):Scan {
        val raw=input.removePrefix("\uFEFF").trim()
        if(raw.toByteArray().size>LegadoRules.MAX_IMPORT)ruleError("JSON 超过 20 MB")
        try {
            LegadoRules.checkDepth(raw)
            val t=JSONTokener(raw);val v=t.nextValue();if(t.nextClean().code!=0)throw IllegalArgumentException()
            val values=when(v){is JSONObject->listOf(v);is JSONArray->{if(v.length()>MAX_ROWS)ruleError("一次最多审核 5000 条");(0 until v.length()).map{v.opt(it)}};else->throw IllegalArgumentException()}
            if(values.isEmpty())ruleError("没有书源")
            return Scan(values.mapIndexed{i,x->val j=x as?JSONObject;Row(i+1,j,j==null||j.toString().contains('\uFFFD'))},false)
        }catch(e:SourceProblem){if(raw.length>LegadoRules.MAX_IMPORT)throw e}catch(_:Exception){/* recover only intact objects below */}
        val rows=mutableListOf<Row>();var consumed=0
        for(m in start.findAll(raw)) {
            if(m.range.first<consumed)continue
            if(rows.size>=MAX_ROWS)ruleError("一次最多审核 5000 条")
            val begin=m.range.first;val end=objectEnd(raw,begin)
            if(end==null){rows+=Row(rows.size+1,null,true);continue}
            val fragment=raw.substring(begin,end)
            val j=runCatching{LegadoRules.checkDepth(fragment);val t=JSONTokener(fragment);val v=t.nextValue()as?JSONObject;if(t.nextClean().code!=0)null else v}.getOrNull()
            if(j!=null&&j.has("bookSourceUrl")){rows+=Row(rows.size+1,j,fragment.contains('\uFFFD'));consumed=end}
            else if(j==null)rows+=Row(rows.size+1,null,true)
        }
        if(rows.isEmpty())return Scan(listOf(Row(1,null,true)),true)
        return Scan(rows,true)
    }
    private fun objectEnd(s:String,start:Int):Int? {
        var depth=0;var quote=false;var escape=false
        for(i in start until minOf(s.length,start+MAX_OBJECT)) {
            val c=s[i]
            if(quote){if(c<' ')return null;if(escape)escape=false else if(c=='\\')escape=true else if(c=='"')quote=false}
            else when(c){'"'->quote=true;'{','['->if(++depth>40)return null;'}',']'->{depth--;if(depth==0)return i+1;if(depth<0)return null}}
        };return null
    }
}
