// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import app.leafreader.webbook.isolated.*
import org.json.JSONObject

/** Stop-and-wait transport. At most one resource block in flight per client. */
object ResourceExchange {
 suspend fun run(frame:JSONObject,send:suspend(Int,JSONObject)->JSONObject):JSONObject {
  Protocol.frame(frame)
  val wire=JSONObject(frame.toString());val input=wire.getJSONObject("input")
  if(input.has("response")) {
   val bytes=ResourceChunks.bytes(input.getString("response"));val id=token();val descriptor=ResourceChunks.descriptor(id,bytes)
   suspend fun control(op:Int,j:JSONObject,index:Int){currentCoroutineContext().ensureActive();val r=send(op,j);ResourceChunks.same(frame,r);Protocol.fields(r,"v","owner","nonce","request","sequence","kind","operation","resource","index");check(r.getString("kind")=="resourceAck"&&Protocol.integer(r,"operation",20,24)==op&&r.getString("resource")==id&&Protocol.integer(r,"index",0,256)==index)}
   control(ResourceChunks.BEGIN,ResourceChunks.control(frame).put("resource",descriptor),0)
   for(index in 0 until ResourceChunks.count(bytes.size))control(ResourceChunks.CHUNK,ResourceChunks.control(frame).put("resource",id).put("index",index).put("data",ResourceChunks.block(bytes,index)),index+1)
   control(ResourceChunks.SEAL,ResourceChunks.control(frame).put("resource",id),ResourceChunks.count(bytes.size))
   input.remove("response");input.put("responseResource",id)
  }
  currentCoroutineContext().ensureActive();var reply=send(Protocol.RUN,wire);ResourceChunks.same(frame,reply)
  if(reply.has("valueResource")) {
   Protocol.fields(reply,"v","owner","nonce","request","sequence","ok","valueResource","state");check(reply.getBoolean("ok"));val descriptor=reply.getJSONObject("valueResource");ResourceChunks.descriptor(descriptor);val receiver=ResourceChunks.Receiver(descriptor)
   for(index in 0 until ResourceChunks.count(descriptor.getInt("bytes"))) {
    currentCoroutineContext().ensureActive();val r=send(ResourceChunks.PULL,ResourceChunks.control(frame).put("resource",descriptor.getString("id")).put("index",index));ResourceChunks.same(frame,r);Protocol.fields(r,"v","owner","nonce","request","sequence","kind","resource","index","data");check(r.getString("kind")=="resourceData")
    val chunk=JSONObject(r.toString());chunk.remove("kind");receiver.put(chunk)
   }
   reply=JSONObject(reply.toString());reply.remove("valueResource");reply.put("value",ResourceChunks.utf8(receiver.finish()))
  }
  Protocol.success(reply,frame.getString("stage"),frame.getJSONObject("state"),frame.getJSONObject("input"));return reply
 }
}
