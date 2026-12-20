// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** JSON data only. No account, file-descriptor, Binder or host objects. Script evaluation uses a compiled catalog. */
public final class Protocol {
 public static final int HELLO=1,RUN=2,CALLBACK_REPLY=3,CLOSE=4,PROBE=5,RESPONSE=10,CALLBACK=11,CALLBACK_ACK=12;
 public static final int MAX_WIRE=49152,MAX_TEXT=16384,MAX_STATE=4096;
 public static final Set<String> STAGES=Set.of("WEBBOOK_FLOW","WEBBOOK","SEARCH","DETAIL","TOC","BODY","NEXT","HOST_PROBE","LOOP_PROBE","OUTPUT_PROBE","STALL_PROBE","CRASH_PROBE");
 public static JSONObject parse(String raw)throws JSONException{if(raw==null||raw.getBytes(StandardCharsets.UTF_8).length>MAX_WIRE)throw new JSONException("WIRE_LIMIT");int nesting=0;boolean quoted=false,escaped=false;for(int i=0;i<raw.length();i++){char c=raw.charAt(i);if(quoted){if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='"')quoted=false;}else if(c=='"')quoted=true;else if(c=='{'||c=='['){if(++nesting>12)throw new JSONException("TREE_LIMIT");}else if(c=='}'||c==']'){if(--nesting<0)throw new JSONException("TREE_LIMIT");}}if(nesting!=0||quoted)throw new JSONException("TREE_LIMIT");JSONObject j=new JSONObject(raw);depth(j,0,new int[]{0});return j;}
 public static void fields(JSONObject j,String...names)throws JSONException{Set<String>s=new HashSet<>(Arrays.asList(names));Iterator<String>i=j.keys();while(i.hasNext())if(!s.remove(i.next()))throw new JSONException("UNKNOWN_FIELD");}
 private static void depth(Object x,int d,int[]n)throws JSONException {if(d>12||++n[0]>1024)throw new JSONException("TREE_LIMIT");if(x instanceof JSONObject j){if(j.length()>32)throw new JSONException("OBJECT_LIMIT");Iterator<String>i=j.keys();while(i.hasNext())depth(j.get(i.next()),d+1,n);}else if(x instanceof JSONArray a){if(a.length()>128)throw new JSONException("ARRAY_LIMIT");for(int i=0;i<a.length();i++)depth(a.get(i),d+1,n);}else if(x instanceof String s&&s.length()>MAX_TEXT)throw new JSONException("TEXT_LIMIT");}
 public static String text(JSONObject j,String k,int cap)throws JSONException{Object v=j.get(k);if(!(v instanceof String s)||s.length()>cap)throw new JSONException("TEXT_FIELD");return s;}
 public static int integer(JSONObject j,String k,int min,int max)throws JSONException{Object v=j.get(k);if(!(v instanceof Integer)&&!(v instanceof Long))throw new JSONException("INTEGER_FIELD");long n=((Number)v).longValue();if(n<min||n>max)throw new JSONException("INTEGER_RANGE");return(int)n;}
 public static void identity(JSONObject j)throws JSONException {if(integer(j,"v",1,1)!=1||!text(j,"nonce",32).matches("[a-f0-9]{32}")||!text(j,"owner",64).matches("[a-f0-9]{64}"))throw new JSONException("IDENTITY");}
 public static void frame(JSONObject j)throws JSONException {
  fields(j,"v","nonce","owner","request","sequence","stage","input","state");identity(j);if(!text(j,"request",32).matches("[a-f0-9]{32}"))throw new JSONException("REQUEST_ID");integer(j,"sequence",1,128);String stage=text(j,"stage",32);if(!STAGES.contains(stage))throw new JSONException("STAGE");JSONObject input=j.getJSONObject("input"),state=j.getJSONObject("state");if(state.toString().getBytes(StandardCharsets.UTF_8).length>MAX_STATE)throw new JSONException("STATE_LIMIT");fields(state,"query","detail","toc","parts");for(String k:List.of("query","detail","toc","parts"))if(state.has(k)&&!(state.get(k)instanceof String))throw new JSONException("STATE_VALUE");
  if((stage.equals("WEBBOOK")||stage.equals("WEBBOOK_FLOW"))){fields(input,"response");fields(state);ResourceChunks.bytes(text(input,"response",ResourceChunks.MAX));return;}
  if(stage.endsWith("PROBE")){fields(input);return;}
  fields(input,"response","query","page","book","chapter","part");ResourceChunks.bytes(text(input,"response",ResourceChunks.MAX));
  if(stage.equals("SEARCH")){text(input,"query",100);integer(input,"page",1,5);}else {if(!text(input,"book",32).equals("self-book"))throw new JSONException("BOOK");}
  if(stage.equals("BODY")||stage.equals("NEXT")){if(!Set.of("c1","c2").contains(text(input,"chapter",8)))throw new JSONException("CHAPTER");integer(input,"part",1,2);}
 }
 /** Shared envelope for worker requests at both ends of the Binder boundary. */
 public static void webBookRequest(JSONObject args)throws JSONException {
  fields(args,"url","baseUrl","key","page","resolved");
  text(args,"url",8192);text(args,"baseUrl",8192);
  if(!args.isNull("key"))text(args,"key",8192);
  if(!args.isNull("page"))integer(args,"page",1,100);
  if(!args.isNull("resolved")) {
   JSONObject resolved=args.getJSONObject("resolved");
   fields(resolved,"url","method","headers","body","charset","bodyKind","retry");
   text(resolved,"url",8192);text(resolved,"method",8);
   if(resolved.has("body")&&!resolved.isNull("body"))text(resolved,"body",MAX_TEXT);
   text(resolved,"charset",32);text(resolved,"bodyKind",32);
   resolved.getJSONObject("headers");
   integer(resolved,"retry",0,2);
  }
 }
 public static JSONObject envelope(JSONObject request)throws JSONException {return new JSONObject().put("v",1).put("nonce",request.getString("nonce")).put("owner",request.getString("owner")).put("request",request.optString("request")).put("sequence",request.optInt("sequence",0));}
 public static void success(JSONObject reply,String stage,JSONObject before,JSONObject input)throws JSONException {
  fields(reply,"v","nonce","owner","request","sequence","ok","value","state");identity(reply);if(!Boolean.TRUE.equals(reply.get("ok")))throw new JSONException("STATUS");text(reply,"request",32);integer(reply,"sequence",1,128);JSONObject next=reply.getJSONObject("state");fields(next,"query","detail","toc","parts");if(next.toString().getBytes(StandardCharsets.UTF_8).length>MAX_STATE)throw new JSONException("STATE_LIMIT");for(String k:List.of("query","detail","toc","parts"))if(next.has(k)&&!(next.get(k)instanceof String))throw new JSONException("STATE_VALUE");
  String changed=switch(stage){case "SEARCH"->"query";case "DETAIL"->"detail";case "TOC"->"toc";case "BODY"->"parts";default->"";};
  for(String k:List.of("query","detail","toc","parts"))if(!k.equals(changed)&&!Objects.equals(before.opt(k),next.opt(k)))throw new JSONException("STATE_TRANSITION");
  Object value=reply.get("value");if((stage.equals("WEBBOOK")||stage.equals("WEBBOOK_FLOW"))){fields(next);if(!(value instanceof String s))throw new JSONException("WEBBOOK_VALUE");ResourceChunks.bytes(s);return;}switch(stage){
   case "SEARCH":{if(!next.optString("query").equals(input.getString("query"))||!(value instanceof JSONArray a)||a.length()>8)throw new JSONException("SEARCH_VALUE");for(int i=0;i<a.length();i++)book(a.getJSONObject(i));break;}
   case "DETAIL":{if(!next.optString("detail").equals("self-book")||!(value instanceof JSONObject))throw new JSONException("DETAIL_VALUE");book((JSONObject)value);break;}
   case "TOC":{if(!next.optString("toc").equals("self-v1")||!(value instanceof JSONArray a)||a.length()!=2)throw new JSONException("TOC_VALUE");for(int i=0;i<2;i++){JSONObject chapter=a.getJSONObject(i);fields(chapter,"id","title");if(!text(chapter,"id",8).equals(i==0?"c1":"c2"))throw new JSONException("CHAPTER_ID");text(chapter,"title",200);}break;}
   case "BODY":{if(!(value instanceof String text)||text.isBlank()||ResourceChunks.bytes(text).length>ResourceChunks.MAX||!Set.of("1","2").contains(next.optString("parts")))throw new JSONException("BODY_VALUE");break;}
   case "NEXT":{if(!(value instanceof JSONArray a)||a.length()>1||a.length()==1&&!a.getString(0).equals("part-2"))throw new JSONException("NEXT_VALUE");break;}
   case "HOST_PROBE":{if(!(value instanceof String text)||text.length()>256)throw new JSONException("HOST_PROBE_VALUE");break;}
   default:throw new JSONException("PROBE_CANNOT_SUCCEED");
  }
 }
 private static void book(JSONObject book)throws JSONException{fields(book,"id","title","author");if(!text(book,"id",32).equals("self-book")||text(book,"title",200).isBlank())throw new JSONException("BOOK_VALUE");text(book,"author",200);}
 public static String safeError(Throwable e){return e instanceof Kernel.Limit?"RESOURCE_LIMIT":e instanceof SecurityException?"CAPABILITY_DENIED":e instanceof JSONException?"PROTOCOL":"ENGINE_FAILED";}
 private Protocol(){}
}
