// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated;

import org.json.*;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** One bounded UTF-8 resource per direction/session. No files, descriptors or network. */
public final class ResourceChunks {
 public static final int BEGIN=20,CHUNK=21,SEAL=22,ABORT=23,PULL=24,REPLY=25;
 public static final int BLOCK=8192,MAX=2*1024*1024;
 public static final long TTL_NANOS=20_000_000_000L;
 public static String hash(byte[] b){try{StringBuilder s=new StringBuilder();for(byte x:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
 public static byte[] bytes(String s)throws JSONException{if(s.length()>MAX)throw new JSONException("RESOURCE_LIMIT");byte[]b;try{ByteBuffer encoded=StandardCharsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(s));b=new byte[encoded.remaining()];encoded.get(b);}catch(java.nio.charset.CharacterCodingException e){throw new JSONException("RESOURCE_UTF8");}if(b.length>MAX)throw new JSONException("RESOURCE_LIMIT");return b;}
 public static String utf8(byte[]b)throws Exception{return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();}
 public static int count(int size){return(size+BLOCK-1)/BLOCK;}
 public static JSONObject descriptor(String id,byte[]b)throws JSONException{return new JSONObject().put("id",id).put("bytes",b.length).put("sha256",hash(b));}
 public static void descriptor(JSONObject d)throws JSONException{Protocol.fields(d,"id","bytes","sha256");id(d,"id");Protocol.integer(d,"bytes",0,MAX);if(!Protocol.text(d,"sha256",64).matches("[a-f0-9]{64}"))throw new JSONException("DIGEST");}
 public static String id(JSONObject j,String key)throws JSONException{String id=Protocol.text(j,key,32);if(!id.matches("[a-f0-9]{32}"))throw new JSONException("RESOURCE_ID");return id;}
 public static JSONObject control(JSONObject f)throws JSONException{return Protocol.envelope(f);}
 public static void same(JSONObject a,JSONObject b)throws JSONException{Protocol.identity(b);for(String k:List.of("owner","nonce","request"))if(!a.getString(k).equals(b.getString(k)))throw new JSONException("RESOURCE_IDENTITY");if(Protocol.integer(a,"sequence",1,128)!=Protocol.integer(b,"sequence",1,128))throw new JSONException("RESOURCE_SEQUENCE");}
 public static String block(byte[]b,int index)throws JSONException{int start=index*BLOCK;if(index<0||index>=count(b.length))throw new JSONException("BLOCK_INDEX");return Base64.getEncoder().encodeToString(Arrays.copyOfRange(b,start,Math.min(start+BLOCK,b.length)));}
 public static final class Receiver {
  private final JSONObject descriptor;private final ByteArrayOutputStream data;private int next;private final long until=System.nanoTime()+TTL_NANOS;private boolean sealed;
  public Receiver(JSONObject d)throws JSONException{descriptor(d);descriptor=new JSONObject(d.toString());data=new ByteArrayOutputStream(d.getInt("bytes"));}
  public int next(){return next;}
  public void put(JSONObject j)throws JSONException{
   Protocol.fields(j,"v","owner","nonce","request","sequence","resource","index","data");if(sealed||System.nanoTime()>until)throw new JSONException("RESOURCE_CLOSED");if(!id(j,"resource").equals(descriptor.getString("id"))||Protocol.integer(j,"index",0,255)!=next)throw new JSONException("BLOCK_ORDER");String encoded=Protocol.text(j,"data",((BLOCK+2)/3)*4);byte[]bytes;
   try{bytes=Base64.getDecoder().decode(encoded);}catch(IllegalArgumentException e){throw new JSONException("BLOCK_BASE64");}if(!Base64.getEncoder().encodeToString(bytes).equals(encoded))throw new JSONException("BLOCK_BASE64");int remaining=descriptor.getInt("bytes")-data.size();if(bytes.length!=Math.min(BLOCK,remaining)||remaining<=0)throw new JSONException("BLOCK_LENGTH");data.write(bytes,0,bytes.length);next++;
  }
  public byte[] finish()throws JSONException{if(sealed||System.nanoTime()>until)throw new JSONException("RESOURCE_CLOSED");sealed=true;byte[]b=data.toByteArray();data.reset();if(b.length!=descriptor.getInt("bytes")||!hash(b).equals(descriptor.getString("sha256")))throw new JSONException("RESOURCE_INTEGRITY");return b;}
 }
 /** Service-side store, shared by real Binder service and the explicit wire-loopback test. */
 public static final class Session {
  private Receiver incoming;private JSONObject inputHeader,inputDescriptor,outputHeader,outputDescriptor;private byte[]input,output;private int nextOutput;
  private long until;
  public synchronized boolean pending(){return incoming!=null||input!=null||output!=null;}
  public synchronized void clear(){incoming=null;input=null;output=null;inputHeader=null;inputDescriptor=null;outputHeader=null;outputDescriptor=null;nextOutput=0;until=0;}
  private void live()throws JSONException{if(pending()&&System.nanoTime()>until){clear();throw new JSONException("RESOURCE_TIMEOUT");}}
  public synchronized JSONObject accept(int what,JSONObject j)throws Exception{
   live();Protocol.identity(j);ResourceChunks.id(j,"request");Protocol.integer(j,"sequence",1,128);
   if(what==BEGIN){Protocol.fields(j,"v","owner","nonce","request","sequence","resource");if(pending())throw new JSONException("RESOURCE_BUSY");JSONObject d=j.getJSONObject("resource");incoming=new Receiver(d);inputHeader=control(j);inputDescriptor=new JSONObject(d.toString());until=System.nanoTime()+TTL_NANOS;return ack(j,what,d.getString("id"),0);}
   if(what==CHUNK){if(incoming==null)throw new JSONException("NO_UPLOAD");same(inputHeader,j);incoming.put(j);return ack(j,what,inputDescriptor.getString("id"),incoming.next());}
   if(what==SEAL){Protocol.fields(j,"v","owner","nonce","request","sequence","resource");if(incoming==null)throw new JSONException("NO_UPLOAD");same(inputHeader,j);if(!id(j,"resource").equals(inputDescriptor.getString("id")))throw new JSONException("RESOURCE_ID");input=incoming.finish();incoming=null;return ack(j,what,inputDescriptor.getString("id"),count(input.length));}
   if(what==PULL){Protocol.fields(j,"v","owner","nonce","request","sequence","resource","index");if(output==null)throw new JSONException("NO_OUTPUT");same(outputHeader,j);if(!id(j,"resource").equals(outputDescriptor.getString("id"))||Protocol.integer(j,"index",0,255)!=nextOutput)throw new JSONException("PULL_ORDER");JSONObject reply=control(j).put("kind","resourceData").put("resource",outputDescriptor.getString("id")).put("index",nextOutput).put("data",block(output,nextOutput++));if(nextOutput==count(output.length)){output=null;outputHeader=null;outputDescriptor=null;}return reply;}
   throw new JSONException("RESOURCE_OPERATION");
  }
  public synchronized JSONObject hydrate(JSONObject wire)throws Exception{
   live();JSONObject j=new JSONObject(wire.toString());JSONObject i=j.getJSONObject("input");
   if(i.has("responseResource")){if(i.has("response")||input==null)throw new JSONException("MISSING_RESOURCE");same(inputHeader,j);if(!id(i,"responseResource").equals(inputDescriptor.getString("id")))throw new JSONException("RESOURCE_ID");String text=utf8(input);i.remove("responseResource");i.put("response",text);input=null;inputHeader=null;inputDescriptor=null;}
   else if(pending())throw new JSONException("RESOURCE_PENDING");Protocol.frame(j);return j;
  }
  public synchronized JSONObject dehydrate(JSONObject reply)throws Exception{
   live();if(pending())throw new JSONException("RESOURCE_PENDING");if(!(reply.opt("value")instanceof String s))return reply;if(bytes(s).length<=12288&&reply.toString().getBytes(StandardCharsets.UTF_8).length<=Protocol.MAX_WIRE)return reply;
   output=bytes(s);String id=UUID.randomUUID().toString().replace("-","");outputDescriptor=descriptor(id,output);outputHeader=control(reply);nextOutput=0;until=System.nanoTime()+TTL_NANOS;JSONObject wire=new JSONObject(reply.toString());wire.remove("value");wire.put("valueResource",outputDescriptor);Protocol.parse(wire.toString());return wire;
  }
 }
 public static JSONObject ack(JSONObject j,int op,String id,int index)throws JSONException{return control(j).put("kind","resourceAck").put("operation",op).put("resource",id).put("index",index);}
 private ResourceChunks(){}
}
