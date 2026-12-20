package app.leafreader.webbook

import org.htmlunit.corejs.javascript.*
import org.json.*
import java.util.IdentityHashMap

/** Pure data only. No Java wrapping, property accessors, prototype/function or DOM host crosses the boundary. */
object RuleDataCodec {
 private const val BYTES=524288
 private const val ENCODED=1048576
 @JvmStatic fun encode(value:Any?):String {
  var nodes=0;var textBytes=0;val visiting=IdentityHashMap<Any,Boolean>()
  fun walk(v:Any?,depth:Int):Any {
   require(depth<=16&&++nodes<=8192){"RULE_DATA_LIMIT"}
   if(v==null||v===JSONObject.NULL||v===Undefined.instance||v===Scriptable.NOT_FOUND)return JSONObject.NULL
   if(v is CharSequence)return v.toString().also{textBytes+=it.toByteArray().size;require(textBytes<=BYTES)}
   if(v is Boolean)return v
   if(v is Number)return v.also{require(it.toDouble().isFinite()){"RULE_DATA_NUMBER"}}
   require(visiting.put(v,true)==null){"RULE_DATA_CYCLE"}
   try {
    fun key(k:Any?):String {require(k is String&&k.length<=256&&k !in setOf("constructor","prototype","__proto__")){"RULE_DATA_KEY"};textBytes+=k.toByteArray().size;require(textBytes<=BYTES);return k}
    return when(v){
     is NativeArray->{require(v.prototype==null||v.parentScope!=null&&v.prototype===ScriptableObject.getArrayPrototype(v.parentScope)){"RULE_DATA_PROTOTYPE"};require(v.length<=1024);require(v.ids.all{it.toString().toIntOrNull()?.let{i->i>=0&&i<v.length}==true}){"RULE_DATA_ARRAY_PROPERTY"};JSONArray().also{a->for(i in 0 until v.length.toInt()){val g=v.getGetterOrSetter(null,i,false);val s=v.getGetterOrSetter(null,i,true);require((g==null||g===Undefined.instance)&&(s==null||s===Undefined.instance)){"RULE_DATA_ACCESSOR"};a.put(walk(v.get(i,v),depth+1))}}}
     is NativeObject->{require(v.prototype==null||v.parentScope!=null&&v.prototype===ScriptableObject.getObjectPrototype(v.parentScope)){"RULE_DATA_PROTOTYPE"};require(v.ids.size<=64);JSONObject().also{j->for(id in v.ids){val k=key(id.toString());val getter=v.getGetterOrSetter(k,0,false);val setter=v.getGetterOrSetter(k,0,true);require((getter==null||getter===Undefined.instance)&&(setter==null||setter===Undefined.instance)){"RULE_DATA_ACCESSOR"};j.put(k,walk(v.get(k,v),depth+1))}}}
     is Map<*,*>->{require(v.javaClass.name in setOf("java.util.LinkedHashMap","java.util.HashMap","com.google.gson.internal.LinkedTreeMap","net.minidev.json.JSONObject")){"RULE_DATA_HOST_MAP"};require(v.size<=64);JSONObject().also{j->v.forEach{(k,x)->j.put(key(k),walk(x,depth+1))}}}
     is List<*>->{require(v.javaClass.name in setOf("java.util.ArrayList","java.util.LinkedList","java.util.Arrays\$ArrayList","net.minidev.json.JSONArray")){"RULE_DATA_HOST_LIST"};require(v.size<=1024);JSONArray().also{a->v.forEach{a.put(walk(it,depth+1))}}}
     is JSONObject->{require(v.length()<=64);JSONObject().also{j->for(k in v.keys())j.put(key(k),walk(v.get(k),depth+1))}}
     is JSONArray->{require(v.length()<=1024);JSONArray().also{a->for(i in 0 until v.length())a.put(walk(v.get(i),depth+1))}}
     else->error("RULE_DATA_HOST_VALUE")
    }
   } finally{visiting.remove(v)}
  }
  val plain=walk(value,0);return(if(plain is String)JSONObject.quote(plain)else plain.toString()).also{require(it.toByteArray().size<=ENCODED){"RULE_DATA_BYTES"}}
 }
 private fun parse(raw:String):Any {require(raw.toByteArray().size<=ENCODED);var d=0;var q=false;var e=false;for(c in raw){if(q){if(e)e=false else if(c=='\\')e=true else if(c=='"')q=false}else when(c){'"'->q=true;'[','{'->require(++d<=17);']','}'->require(--d>=0)}};require(!q&&d==0);val token=JSONTokener(raw);val v=token.nextValue();require(token.nextClean()=='\u0000');encode(v);return v}
 @JvmStatic fun decode(raw:String):Any? {
  fun native(v:Any):Any?=when(v){JSONObject.NULL->null;is JSONObject->RuleObject().also{j->for(k in v.keys())j.put(k,j,native(v.get(k)))};is JSONArray->RuleArray(Array(v.length()){native(v.get(it))});else->v}
  return native(parse(raw))
 }
 @JvmStatic fun intoScope(c:Context,scope:VarScope,raw:String):Any? {
  fun native(v:Any):Any?=when(v){JSONObject.NULL->null;is JSONObject->c.newObject(scope).also{j->for(k in v.keys())ScriptableObject.putProperty(j,k,native(v.get(k)))};is JSONArray->c.newArray(scope,Array(v.length()){native(v.get(it))});else->v}
  return native(parse(raw))
 }
 /** Java-side containers preserve pinned NativeObject/NativeArray dispatch without executing JS outside the kernel. */
 class RuleObject:NativeObject(){init{prototype=null;parentScope=null};override fun toString()="[object Object]";override fun getDefaultValue(hint:Class<*>?):Any=toString()}
 class RuleArray(values:Array<Any?>):NativeArray(values){init{prototype=null;parentScope=null};override fun toString()=(0 until length.toInt()).joinToString(","){get(it,this)?.toString().orEmpty()};override fun getDefaultValue(hint:Class<*>?):Any=toString()}
}
