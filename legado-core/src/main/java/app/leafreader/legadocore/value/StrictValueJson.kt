package app.leafreader.legadocore.value

import android.util.JsonReader
import android.util.JsonToken
import java.io.StringReader

/** JSON.parse input semantics without org.json's permissive unquoted keys/comments. */
internal object StrictValueJson {
    fun parse(text:String,budget:BoundedExpression.Budget):Any? {
        if(text.length>1024*1024||text.startsWith("\uFEFF"))bad()
        checkDepth(text)
        try{JsonReader(StringReader("[$text]")).use{r->
            r.isLenient=false
            fun value(depth:Int):Any? {budget.step();if(depth>40)bad();return when(r.peek()){
                JsonToken.BEGIN_ARRAY->{r.beginArray();val out=ArrayList<Any?>();while(r.hasNext()){if(out.size>=2000)bad();out+=value(depth+1)};r.endArray();out}
                JsonToken.BEGIN_OBJECT->{r.beginObject();val out=linkedMapOf<String,Any?>();while(r.hasNext()){if(out.size>=2000)bad();val name=r.nextName();out[name]=value(depth+1)};r.endObject();out}
                JsonToken.STRING->r.nextString()
                JsonToken.NUMBER->{val number=r.nextString().toDouble();if(!number.isFinite())bad();if(number==number.toLong().toDouble()&&number in -1_000_000_000.0..1_000_000_000.0)number.toLong()else number}
                JsonToken.BOOLEAN->r.nextBoolean()
                JsonToken.NULL->{r.nextNull();null}
                else->bad()
            }}
            r.beginArray();val v=value(0);r.endArray();if(r.peek()!=JsonToken.END_DOCUMENT)bad();return v
        }}catch(e:ExpressionFailure){throw e}catch(_:Exception){bad()}
    }
    private fun checkDepth(raw:String) {
        var depth=0;var quoted=false;var escaped=false
        for(c in raw){if(quoted){if(c<' ')bad();if(escaped)escaped=false else if(c=='\\')escaped=true else if(c=='"')quoted=false}else when(c){'"'->quoted=true;'[','{'->{if(++depth>40)bad()};']','}'->{if(--depth<0)bad()}}}
        if(quoted||depth!=0)bad()
    }
    private fun bad():Nothing=throw ExpressionFailure("LG_EXPR_JSON","表达式需要有效且有界的 JSON")
}
