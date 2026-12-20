package app.leafreader.webbook.isolated;

import org.json.*;
import app.leafreader.webbook.RuleDataCodec;
import app.leafreader.webbook.shared.BoundedSharedScopes;
import java.util.concurrent.atomic.AtomicBoolean;
import org.htmlunit.corejs.javascript.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Exact compiled self-authored programs only. Imported source code never enters evaluateString. */
public final class WebBookKernel {
 public static JSONObject parse(String raw)throws Exception {
  ResourceChunks.bytes(raw);int depth=0;boolean quoted=false,escape=false;
  for(int i=0;i<raw.length();i++){char c=raw.charAt(i);if(quoted){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quoted=false;}else if(c=='"')quoted=true;else if(c=='['||c=='{'){if(++depth>24)throw new SecurityException("JSON_DEPTH");}else if(c==']'||c=='}'){if(--depth<0)throw new JSONException("JSON_STRUCTURE");}}
  if(quoted||depth!=0)throw new JSONException("JSON_STRUCTURE");return new JSONObject(raw);
 }
 private static Map<String,String> state(JSONObject j)throws Exception {
  if(j.length()>32||j.toString().getBytes(StandardCharsets.UTF_8).length>32768)throw new Kernel.Limit();Map<String,String> m=new LinkedHashMap<>();for(Iterator<String> i=j.keys();i.hasNext();){String k=i.next();put(m,k,Protocol.text(j,k,4096));}return m;
 }
 private static String put(Map<String,String> m,String k,String v)throws Exception {
  if(!k.matches("[A-Za-z_][A-Za-z0-9_-]{0,39}")||Set.of("constructor","prototype","__proto__").contains(k))throw new SecurityException("STATE_KEY");Map<String,String> test=new LinkedHashMap<>(m);test.put(k,v);if(test.size()>32||v.length()>4096||new JSONObject(test).toString().getBytes(StandardCharsets.UTF_8).length>32768)throw new Kernel.Limit();m.put(k,v);return v;
 }
 public static synchronized JSONObject execute(JSONObject frame,Kernel.Callback callback)throws Exception {
  JSONObject p=parse(frame.getJSONObject("input").getString("response"));Protocol.fields(p,"program","library","resultJson","document","name","title","sourceState","bookState","chapterState","localState","sourceId","requestId","key","page","requestContext","baseUrl","activeScope","sharedBook","scopeKey","author","bookUrl","chapterUrl","chapterIndex","documentIsData");
  String source=Protocol.text(p,"sourceId",64);if(!source.equals(frame.getString("owner")))throw new SecurityException("SOURCE_ID");String req=Protocol.text(p,"requestId",36);if(!req.matches("[a-f0-9-]{36}"))throw new JSONException("SCRIPT_REQUEST");
  String code=null;for(String candidate:ApprovedWebBookPrograms.INSTANCE.getCode().values())if(ResourceChunks.hash(candidate.getBytes(StandardCharsets.UTF_8)).equals(p.getString("program")))code=candidate;
  if(code==null)throw new SecurityException("NOT_APPROVED_PROGRAM");String lib=p.getString("library");String knownLib="";for(String candidate:ApprovedWebBookPrograms.INSTANCE.getLibraries())if(ResourceChunks.hash(candidate.getBytes(StandardCharsets.UTF_8)).equals(lib))knownLib=candidate;
  if(!lib.isEmpty()&&knownLib.isEmpty())throw new SecurityException("NOT_APPROVED_LIBRARY");
  String document=Protocol.text(p,"document",524288);if(document.getBytes(StandardCharsets.UTF_8).length>524288)throw new Kernel.Limit();String encodedResult=Protocol.text(p,"resultJson",1048576);
  Map<String,String> src=state(p.getJSONObject("sourceState")),book=state(p.getJSONObject("bookState")),chapter=state(p.getJSONObject("chapterState")),local=state(p.getJSONObject("localState"));String name=Protocol.text(p,"name",600),title=Protocol.text(p,"title",600);String activeKind=p.optString("activeScope",!title.isEmpty()?"chapter":!name.isEmpty()?"book":"local");if(!Set.of("chapter","book","local").contains(activeKind))throw new SecurityException("STATE_SCOPE");Map<String,String> active=activeKind.equals("chapter")?chapter:activeKind.equals("book")?book:local;
  ContextFactory factory=Kernel.factoryForExecution();Context c=factory.enterContext();BoundedSharedScopes.Lease lease=null;boolean success=false;AtomicBoolean activeBindings=new AtomicBoolean(true);try{
   Map<String,String> sharedState=p.optBoolean("sharedBook",!name.isEmpty())?book:local;
   lease=BoundedSharedScopes.open(c,knownLib,sharedState.get("__lr_shared"),source+":"+frame.getString("nonce"),p.optString("scopeKey"));
   app.leafreader.webbook.shared.ScriptBindings scope=lease.getScope();
   scope.defineProperty("src",p.optBoolean("documentIsData")?RuleDataCodec.intoScope(c,scope,document):document,5);
   scope.defineProperty("baseUrl",p.has("baseUrl")?Protocol.text(p,"baseUrl",8192):"",5);scope.defineProperty("key",p.isNull("key")?null:Protocol.text(p,"key",200),5);scope.defineProperty("page",p.isNull("page")?null:Protocol.integer(p,"page",1,100),5);scope.defineProperty("result",RuleDataCodec.intoScope(c,scope,encodedResult),5);NativeObject bridge=Kernel.object(scope),sourceApi=Kernel.object(scope),bk=Kernel.object(scope),ch=Kernel.object(scope);int[]calls={0};
   bridge.defineProperty("get",binding(scope,activeBindings,a->{if(++calls[0]>64)throw new Kernel.Limit();String key=Kernel.arg(a,40);if(key.equals("bookName")&&!name.isEmpty())return name;if(key.equals("title")&&!title.isEmpty())return title;for(Map<String,String> m:p.optBoolean("requestContext")?List.of(active,book,local):List.of(active,book,local,src)){String v=m.get(key);if(v!=null&&!v.isEmpty())return v;}return "";}),5);
   bridge.defineProperty("put",binding(scope,activeBindings,a->{if(++calls[0]>64||a.length!=2||!(a[0] instanceof CharSequence)||!(a[1] instanceof CharSequence))throw new SecurityException("STATE_ARGUMENT");return put(active,a[0].toString(),a[1].toString());}),5);
   bridge.defineProperty("base64Decode",binding(scope,activeBindings,a->{if(++calls[0]>64)throw new Kernel.Limit();byte[]b=Base64.getDecoder().decode(Kernel.arg(a,524288));if(b.length>524288)throw new Kernel.Limit();return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString();}),5);
   for(String method:List.of("getString","getStringList"))bridge.defineProperty(method,binding(scope,activeBindings,a->{if(++calls[0]>64)throw new Kernel.Limit();JSONObject answer=callback.call("selector.strings",new JSONObject().put("document",frame.getJSONObject("input").getString("response")).put("rule",Kernel.arg(a)));JSONArray vals=answer.getJSONArray("values");if(method.equals("getString"))return vals.optString(0);Object[]array=new Object[vals.length()];for(int i=0;i<array.length;i++)array[i]=vals.getString(i);return c.newArray(scope,array);}),5);
   bridge.defineProperty("ajax",binding(scope,activeBindings,a->{if(++calls[0]>64||!Kernel.arg(a).equals("/aux"))throw new SecurityException("NO_URL_REQUESTS");return callback.call("fixture.read",new JSONObject().put("key","aux-body")).getString("value");}),5);
   bridge.defineProperty("importScript",binding(scope,activeBindings,a->{if(++calls[0]>64||!Kernel.arg(a).equals("self:codec"))throw new SecurityException("IMPORT_DISABLED");return ApprovedWebBookPrograms.INSTANCE.getImportLibrary();}),5);
   sourceApi.defineProperty("get",binding(scope,activeBindings,a->{if(++calls[0]>64)throw new Kernel.Limit();return src.getOrDefault(Kernel.arg(a,40),"");}),5);
   sourceApi.defineProperty("put",binding(scope,activeBindings,a->{if(++calls[0]>64||a.length!=2||!(a[0]instanceof CharSequence)||!(a[1]instanceof CharSequence))throw new SecurityException("STATE_ARGUMENT");return put(src,a[0].toString(),a[1].toString());}),5);
   bk.defineProperty("name",name,5);bk.defineProperty("author",p.has("author")?Protocol.text(p,"author",600):"",5);bk.defineProperty("bookUrl",p.has("bookUrl")?Protocol.text(p,"bookUrl",8192):"",5);ch.defineProperty("title",title,5);ch.defineProperty("url",p.has("chapterUrl")?Protocol.text(p,"chapterUrl",8192):"",5);ch.defineProperty("index",p.has("chapterIndex")?Protocol.integer(p,"chapterIndex",0,999):0,5);for(NativeObject o:List.of(bridge,sourceApi,bk,ch))o.sealObject();scope.defineProperty("java",bridge,5);scope.defineProperty("source",sourceApi,5);scope.defineProperty("book",bk,5);scope.defineProperty("chapter",ch,5);
   String valueJson=RuleDataCodec.encode(c.evaluateString(scope,code,"compiled-approved-program",1,null));if(valueJson.getBytes(StandardCharsets.UTF_8).length>1048576)throw new Kernel.Limit();
   String globals=app.leafreader.webbook.shared.BoundedSharedScopes.snapshot(scope);if(!globals.equals("{}"))put(sharedState,"__lr_shared",globals);
   JSONObject resultPayload=new JSONObject().put("valueJson",valueJson).put("sourceState",new JSONObject(src)).put("bookState",new JSONObject(book)).put("chapterState",new JSONObject(chapter)).put("localState",new JSONObject(local)).put("sourceId",source).put("requestId",req).put("codeSha256",p.getString("program")).put("librarySha256",lib);
   String payload=resultPayload.toString();ResourceChunks.bytes(payload);success=true;return Protocol.envelope(frame).put("ok",true).put("value",payload).put("state",new JSONObject());
  }finally{activeBindings.set(false);if(lease!=null)BoundedSharedScopes.finish(lease,success);Context.exit();}
 }
 private static BaseFunction binding(VarScope scope,AtomicBoolean active,Kernel.FunctionCall call){return Kernel.function(scope,a->{if(!active.get())throw new SecurityException("STALE_BINDING");return call.call(a);});}
 public static synchronized void release(String owner,String nonce){BoundedSharedScopes.clear(owner+":"+nonce);}
 private WebBookKernel(){}
}
