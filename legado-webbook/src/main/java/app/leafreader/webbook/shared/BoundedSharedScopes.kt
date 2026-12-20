package app.leafreader.webbook.shared
import app.leafreader.webbook.isolated.Kernel
import org.htmlunit.corejs.javascript.*
import org.json.JSONObject
import java.security.MessageDigest

/** Pinned chainTo/globalThis semantics, with source+connection+book isolation and bounded live library LRU. */
object BoundedSharedScopes {
 private data class Entry(val namespace:String,val parent:ScriptBindings,val handle:SharedGlobalStateHandle,var touched:Long)
 class Lease internal constructor(val scope:ScriptBindings,internal val key:String,internal val retained:Boolean)
 private val entries=LinkedHashMap<String,Entry>(16,0.75f,true)
 private fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
 private fun discard(key:String){entries.remove(key);ScriptBindings.discardBoundedState(key)}
 @JvmStatic @Synchronized fun clear(namespace:String){entries.filterValues{it.namespace==namespace}.keys.toList().forEach(::discard)}
 @JvmStatic @Synchronized fun sizeForTests()=entries.size
 @JvmStatic @Synchronized fun open(context:Context,library:String,prior:String?,namespace:String,bookKey:String):Lease {
  val now=System.nanoTime();entries.filterValues{now-it.touched>600_000_000_000L}.keys.toList().forEach(::discard)
  val retained=bookKey.isNotEmpty();require(bookKey.isEmpty()||bookKey=="search"||bookKey.matches(Regex("[a-f0-9]{64}"))){"SCOPE_KEY"}
  val key=if(retained)hash(namespace+":"+bookKey+":"+library)else hash(java.util.UUID.randomUUID().toString())
  val entry=entries[key]?:run{
   if(retained&&entries.size>=16)discard(entries.keys.first())
   val parent=ScriptBindings()
   if(library.isNotBlank()){
    require(!library.trimStart().startsWith('{')){"LIBRARY_MAP_NOT_APPROVED"}
    context.evaluateString(parent,library,"approved-inline-library",1,null)
   }
   parent.globalThis.preventExtensions()
   Entry(namespace,parent,ScriptBindings.getSharedGlobalStateHandle(key),now).also{if(retained)entries[key]=it}
  }
  entry.touched=now
  try{
   val result=ScriptBindings();result.chainTo(entry.parent,entry.handle)
   val global=result.get("globalThis",result) as Scriptable
   // Keep object identity for closure aliases, restore only committed explicit JSON properties.
   for(id in global.ids)global.delete(id.toString())
   val json=prior?.takeIf{it.isNotEmpty()}?.let{require(it.toByteArray().size<=4096);JSONObject(it)}?:JSONObject();require(json.length()<=32)
   for(k in json.keys()){require(k.matches(Regex("[A-Za-z_][A-Za-z0-9_-]{0,39}"))&&k !in setOf("global","globalThis","constructor","prototype","__proto__"));ScriptableObject.putProperty(global,k,plain(context,result,json.get(k),0))}
   return Lease(result,key,retained)
  }catch(e:Throwable){discard(key);throw e}
 }
 @JvmStatic @Synchronized fun finish(lease:Lease,success:Boolean){if(!success||!lease.retained)discard(lease.key)}
 private fun plain(c:Context,s:VarScope,v:Any?,d:Int):Any? {require(d<=8);return when(v){null,JSONObject.NULL->null;is String,is Number,is Boolean->v;is JSONObject->{require(v.length()<=32);val n=c.newObject(s);for(k in v.keys()){require(k !in setOf("constructor","prototype","__proto__"));ScriptableObject.putProperty(n,k,plain(c,s,v.get(k),d+1))};n};is org.json.JSONArray->{require(v.length()<=128);c.newArray(s,Array(v.length()){plain(c,s,v.get(it),d+1)})};else->error("SHARED_VALUE")}}
 @JvmStatic fun snapshot(scope:ScriptBindings):String {
  val global=scope.get("globalThis",scope)as Scriptable;val result=JSONObject()
  for(id in global.ids){val k=id.toString();require(k.matches(Regex("[A-Za-z_][A-Za-z0-9_-]{0,39}"))&&k !in setOf("global","globalThis","constructor","prototype","__proto__"));result.put(k,Kernel.plainData(ScriptableObject.getProperty(global,k)))}
  return result.toString().also{require(result.length()<=32&&it.toByteArray().size<=4096)}
 }
}
