// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated;
import org.json.*;
import org.htmlunit.corejs.javascript.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Android kernel has no Context, Service, storage, account, network or host wrappers. */
public final class Kernel {
 public interface Callback{JSONObject call(String method,JSONObject args)throws Exception;}
 public static final class Limit extends Error { public Limit(){super("LIMIT");} }
 private static final Map<String,String> PROGRAMS=Map.of(
 "SEARCH","state.query=key;var a=JSON.parse(result).books;var o=[];for(var i=0;i<a.length;i++){if(a[i].visible)o.push({id:a[i].id,title:a[i].title,author:a[i].author});}if(o.length&&java.getString('$.books[0].title')!==o[0].title)throw 'SELECTOR';o;",
 "DETAIL","var d=JSON.parse(result);state.detail=d.id;({id:d.id,title:d.title,author:d.author});",
 "TOC","if(state.detail!=='self-book')throw 'ORDER';var a=JSON.parse(result).chapters;state.toc='self-v1';a;",
 "BODY","if(state.toc!=='self-v1')throw 'ORDER';var d=JSON.parse(result);state.parts=String(d.parts);var t=d.encoding==='plain'?d.body:java.base64Decode(d.body);if(d.extra)t+='\\n'+JSON.parse(java.ajax('/aux')).body;t;",
 "NEXT","if(state.toc!=='self-v1')throw 'ORDER';var d=JSON.parse(result);var a=[];for(var i=2;i<=d.parts;i++)a.push('part-'+i);a;",
 "HOST_PROBE","[typeof Packages,typeof java.lang,typeof java.getClass,typeof require,typeof fetch,typeof load,typeof readFile,typeof process,typeof source,typeof book,typeof chapter,typeof cookie,typeof android].join(',');",
 "LOOP_PROBE","while(true){}",
 "OUTPUT_PROBE","'x'.repeat(700000);"
 );
 private static final class Factory extends ContextFactory {long steps,until;protected Context makeContext(){Context c=super.makeContext();c.setLanguageVersion(Context.VERSION_ES6);c.setOptimizationLevel(-1);c.setMaximumInterpreterStackDepth(64);c.setInstructionObserverThreshold(500);c.setClassShutter(n->false);c.setWrapFactory(new WrapFactory(){@Override public Scriptable wrapAsJavaObject(Context c,VarScope s,Object o,org.htmlunit.corejs.javascript.lc.type.TypeInfo t){throw new SecurityException("NO_HOST_OBJECT");}@Override public Scriptable wrapNewObject(Context c,VarScope s,Object o){throw new SecurityException("NO_HOST_OBJECT");}@Override public Scriptable wrapJavaClass(Context c,VarScope s,Class<?>t){throw new SecurityException("NO_HOST_OBJECT");}});return c;}protected boolean hasFeature(Context c,int feature){if(feature==Context.FEATURE_LEGADO_DYNAMIC_DEFAULT_THIS||feature==Context.FEATURE_LEGADO_DYNAMIC_EVAL_REALM)return true;return super.hasFeature(c,feature);}protected void observeInstructionCount(Context c,int n){steps+=n;if(steps>200000||System.nanoTime()>until)throw new Limit();}}
 interface FunctionCall {Object call(Object[]args)throws Exception;}
 static BaseFunction function(VarScope s,FunctionCall f){BaseFunction b=new BaseFunction(){@Override public Object call(Context c,VarScope v,Scriptable self,Object[]a){try{return f.call(a);}catch(Limit e){throw e;}catch(Exception e){throw new SecurityException("CALLBACK_DENIED");}}};b.setParentScope(s);b.setPrototype(ScriptableObject.getFunctionPrototype(s));b.sealObject();return b;}
 static String arg(Object[]a){return arg(a,512);}
 static String arg(Object[]a,int cap){if(a.length!=1||!(a[0]instanceof CharSequence)||a[0].toString().length()>cap)throw new SecurityException("ARGUMENT");return a[0].toString();}
 static NativeObject object(VarScope scope){NativeObject o=new NativeObject();o.setParentScope(scope);o.setPrototype(null);return o;}
 static Object plain(Object v,int d,int[]budget)throws JSONException{if(d>12||++budget[0]>1024)throw new Limit();if(v==null||v==Undefined.instance||v==Scriptable.NOT_FOUND)return JSONObject.NULL;if(v instanceof CharSequence){String s=v.toString();budget[1]+=s.length();if(budget[1]>ResourceChunks.MAX)throw new Limit();return s;}if(v instanceof Number n){if(!Double.isFinite(n.doubleValue()))throw new Limit();return n;}if(v instanceof Boolean)return v;if(v instanceof NativeArray a){if(a.getLength()>128)throw new Limit();JSONArray out=new JSONArray();for(int i=0;i<a.getLength();i++)out.put(plain(a.get(i,a),d+1,budget));return out;}if(v instanceof NativeObject o){JSONObject out=new JSONObject();if(o.getIds().length>32)throw new Limit();for(Object key:o.getIds())out.put(key.toString(),plain(o.get(key.toString(),o),d+1,budget));return out;}throw new SecurityException("HOST_VALUE");}
 public static JSONObject execute(JSONObject frame,Callback callback)throws Exception{
  Protocol.frame(frame);if(frame.getString("stage").equals("WEBBOOK_FLOW"))return FullWebBookWorker.execute(frame,callback);if(frame.getString("stage").equals("WEBBOOK"))return WebBookKernel.execute(frame,callback);String stage=frame.getString("stage"),code=PROGRAMS.get(stage);if(code==null)throw new SecurityException("NOT_APPROVED_PROGRAM");Factory factory=new Factory();factory.until=System.nanoTime()+1_000_000_000L;Context c=factory.enterContext();try{
   TopLevel scope=c.initSafeStandardObjects(null,true);JSONObject input=frame.getJSONObject("input");scope.put("result",scope,input.optString("response"));scope.put("key",scope,input.optString("query"));scope.put("page",scope,input.optInt("page",1));NativeObject state=object(scope);JSONObject old=frame.getJSONObject("state");Iterator<String>keys=old.keys();while(keys.hasNext()){String k=keys.next();state.defineProperty(k,old.getString(k),0);}scope.defineProperty("state",state,5);
   NativeObject bridge=object(scope);int[]calls={0};
   bridge.defineProperty("base64Decode",function(scope,a->{String s=arg(a,ResourceChunks.MAX);byte[]bytes=android.util.Base64.decode(s,android.util.Base64.DEFAULT);if(bytes.length>ResourceChunks.MAX)throw new Limit();return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();}),5);
   bridge.defineProperty("ajax",function(scope,a->{if(++calls[0]>8||!arg(a).equals("/aux"))throw new SecurityException("NO_URL_REQUESTS");return callback.call("fixture.read",new JSONObject().put("key","aux-body")).getString("value");}),5);
   bridge.defineProperty("getString",function(scope,a->{if(++calls[0]>16)throw new Limit();JSONObject reply=callback.call("selector.strings",new JSONObject().put("rule",arg(a)).put("document",input.optString("response")));return reply.getJSONArray("values").optString(0);}),5);bridge.sealObject();scope.defineProperty("java",bridge,5);
   Object raw=c.evaluateString(scope,code,"approved-self-fixture",1,null);if(System.nanoTime()>factory.until)throw new Limit();Object value=plain(raw,0,new int[]{0,0});JSONObject next=(JSONObject)plain(state,0,new int[]{0,0});Protocol.fields(next,"query","detail","toc","parts");if(next.toString().getBytes(StandardCharsets.UTF_8).length>Protocol.MAX_STATE)throw new Limit();JSONObject response=Protocol.envelope(frame).put("ok",true).put("value",value).put("state",next);Protocol.success(response,stage,old,input);return response;
  }finally{Context.exit();}
 }
 public static Object plainData(Object value)throws JSONException{return plain(value,0,new int[]{0,0});}
 static ContextFactory factoryForExecution(){Factory f=new Factory();f.until=System.nanoTime()+1_000_000_000L;return f;}
 static ContextFactory factoryForTests(){return new Factory();}
 private Kernel(){}
}
