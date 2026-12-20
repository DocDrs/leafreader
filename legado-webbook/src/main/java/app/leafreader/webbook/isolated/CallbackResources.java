package app.leafreader.webbook.isolated;
import org.json.*;
/** Reuses checked resource blocks for a single nested callback reply, independent of stage input/output. */
public final class CallbackResources {
 private ResourceChunks.Receiver receiver;private JSONObject descriptor,base;private String callback;private JSONObject value;
 public JSONObject accept(JSONObject j)throws Exception {
  Protocol.fields(j,"v","owner","nonce","request","sequence","callback","resourceOp","resource","index","data");Protocol.identity(j);String cb=Protocol.text(j,"callback",32);if(!cb.matches("[a-f0-9]{32}"))throw new JSONException("CALLBACK_ID");int op=Protocol.integer(j,"resourceOp",20,22);int index=0;
  if(op==ResourceChunks.BEGIN){if(receiver!=null||value!=null)throw new JSONException("CALLBACK_BUSY");descriptor=j.getJSONObject("resource");receiver=new ResourceChunks.Receiver(descriptor);base=Protocol.envelope(j);callback=cb;}
  else {if(receiver==null||!cb.equals(callback))throw new JSONException("CALLBACK_ORDER");ResourceChunks.same(base,j);if(op==ResourceChunks.CHUNK){JSONObject chunk=new JSONObject(j.toString());chunk.remove("callback");chunk.remove("resourceOp");receiver.put(chunk);index=receiver.next();}else{if(!j.getString("resource").equals(descriptor.getString("id")))throw new JSONException("CALLBACK_RESOURCE");byte[]data=receiver.finish();value=WebBookKernel.parse(ResourceChunks.utf8(data));index=ResourceChunks.count(data.length);receiver=null;}}
  return Protocol.envelope(j).put("kind","callbackAck").put("callback",cb).put("operation",op).put("index",index);
 }
 public JSONObject value(){return value;}
}
