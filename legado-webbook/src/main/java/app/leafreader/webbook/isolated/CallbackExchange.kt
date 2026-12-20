package app.leafreader.webbook.isolated
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Stop-and-wait callback resources. Never more than one 8 KiB block awaiting acknowledgement. */
object CallbackExchange {
 suspend fun send(base:JSONObject,id:String,value:JSONObject,exchange:suspend(JSONObject)->JSONObject) {
  val bytes=ResourceChunks.bytes(value.toString());val resource=ResourceChunks.descriptor(token(),bytes)
  suspend fun step(op:Int,j:JSONObject,index:Int){currentCoroutineContext().ensureActive();val r=exchange(j.put("callback",id).put("resourceOp",op));ResourceChunks.same(base,r);Protocol.fields(r,"v","owner","nonce","request","sequence","kind","callback","operation","index");require(r.getString("kind")=="callbackAck"&&r.getString("callback")==id&&r.getInt("operation")==op&&r.getInt("index")==index)}
  step(ResourceChunks.BEGIN,Protocol.envelope(base).put("resource",resource),0)
  for(i in 0 until ResourceChunks.count(bytes.size))step(ResourceChunks.CHUNK,Protocol.envelope(base).put("resource",resource.getString("id")).put("index",i).put("data",ResourceChunks.block(bytes,i)),i+1)
  step(ResourceChunks.SEAL,Protocol.envelope(base).put("resource",resource.getString("id")),ResourceChunks.count(bytes.size))
 }
}
