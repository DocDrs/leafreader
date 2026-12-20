// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated;
import android.app.Service;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.system.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/** Bound only, not exported, isolated UID. Programs are fixed self fixtures, never imported source code. */
public final class IsolatedEngineService extends Service {
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService work=Executors.newSingleThreadExecutor();
 private final AtomicBoolean busy=new AtomicBoolean();
 private final Map<String,Pending>callbacks=new ConcurrentHashMap<>();
 private final ResourceChunks.Session resources=new ResourceChunks.Session();
 private final Runnable resourceWatchdog=()->{if(resources.pending())recycle();};
 private Messenger mailbox,peer;private String owner,nonce;private int sequence;private volatile String running;private boolean isolated;
 private static final class Pending {final CountDownLatch ready=new CountDownLatch(1);volatile JSONObject value;final CallbackResources resources=new CallbackResources();}
 @Override public void onCreate(){super.onCreate();isolated=IsolationIdentity.self(this)&&IsolationIdentity.declared(this);mailbox=new Messenger(new Handler(Looper.getMainLooper(),this::message));if(!isolated)stopSelf();}
 @Override public IBinder onBind(Intent i){return isolated?mailbox.getBinder():null;}
 private boolean message(Message m){
  // sendingUid is set by Messenger/Binder, never accepted from JSON.
  if(!isolated||m.sendingUid!=getApplicationInfo().uid)return true;
  JSONObject failureFrame=null;
  try{Bundle data=m.getData();if(m.obj!=null||data.hasFileDescriptors()||data.size()!=1||!data.containsKey("wire"))throw new JSONException("BUNDLE");JSONObject j=Protocol.parse(data.getString("wire"));failureFrame=Protocol.envelope(j);
   if(m.what==Protocol.HELLO){Protocol.fields(j,"v","nonce","owner","program");Protocol.identity(j);if(owner!=null||!Set.of("self-fixture-v1","self-fixture-delayed-hello-v1").contains(j.getString("program"))||m.replyTo==null)throw new JSONException("HELLO");owner=j.getString("owner");nonce=j.getString("nonce");peer=m.replyTo;Runnable ack=()->{try{send(Protocol.RESPONSE,Protocol.envelope(j).put("ok",true).put("kind","hello").put("uid",android.os.Process.myUid()).put("pid",android.os.Process.myPid()).put("isolated",true));}catch(Exception ignored){}};if(j.getString("program").equals("self-fixture-delayed-hello-v1"))main.postDelayed(ack,500);else ack.run();return true;}
   if(peer==null||!Objects.equals(owner,j.optString("owner"))||!Objects.equals(nonce,j.optString("nonce")))throw new JSONException("SESSION");Protocol.identity(j);
   if(m.what==Protocol.CALLBACK_REPLY){if(j.has("resourceOp")){if(!Objects.equals(running,j.optString("request"))||j.optInt("sequence")!=sequence)return true;Pending p=callbacks.get(j.optString("callback"));if(p!=null){JSONObject ack=p.resources.accept(j);send(Protocol.CALLBACK_ACK,ack);if(p.resources.value()!=null){p.value=p.resources.value();p.ready.countDown();}}return true;}Protocol.fields(j,"v","nonce","owner","request","sequence","callback","ok","value","values");if(!Objects.equals(running,j.optString("request"))||j.optInt("sequence")!=sequence)return true;Pending p=callbacks.get(j.optString("callback"));if(p!=null){p.value=j;p.ready.countDown();}return true;}
   if(m.what==Protocol.CLOSE){recycle();return true;}
   if(m.what==ResourceChunks.ABORT){Protocol.fields(j,"v","nonce","owner","request","sequence");resources.clear();recycle();return true;}
   if(m.what==ResourceChunks.BEGIN||m.what==ResourceChunks.CHUNK||m.what==ResourceChunks.SEAL||m.what==ResourceChunks.PULL){
    if(m.what==ResourceChunks.BEGIN&&(busy.get()||Protocol.integer(j,"sequence",1,128)!=sequence+1))throw new JSONException("RESOURCE_ORDER");
    send(ResourceChunks.REPLY,resources.accept(m.what,j));if(m.what==ResourceChunks.BEGIN){main.removeCallbacks(resourceWatchdog);main.postDelayed(resourceWatchdog,20000);}return true;
   }
   if(m.what==Protocol.PROBE){Protocol.fields(j,"v","nonce","owner");send(Protocol.RESPONSE,Protocol.envelope(j).put("ok",true).put("kind","probe").put("probe",probe()));return true;}
   if(m.what!=Protocol.RUN)throw new JSONException("MESSAGE");JSONObject logical=resources.hydrate(j);main.removeCallbacks(resourceWatchdog);Protocol.frame(logical);if(logical.getInt("sequence")!=sequence+1||!busy.compareAndSet(false,true))throw new JSONException("ORDER_OR_BUSY");sequence++;running=logical.getString("request");final String job=running;
   // Main looper watchdog remains independent from the worker's JS/native call stack.
   Runnable watchdog=()->{if(Objects.equals(running,job)){try{send(Protocol.RESPONSE,Protocol.envelope(logical).put("ok",false).put("error","WATCHDOG"));}catch(Exception ignored){}recycle();}};main.postDelayed(watchdog,logical.getString("stage").equals("WEBBOOK_FLOW")?45000:2500);
   work.execute(()->{boolean failed=false;try{if(logical.getString("stage").equals("CRASH_PROBE")){recycle();Thread.sleep(10000);}if(logical.getString("stage").equals("STALL_PROBE"))Thread.sleep(10000);JSONObject out=Kernel.execute(logical,(method,args)->callback(logical,method,args));JSONObject outgoing=resources.dehydrate(out);complete(job,watchdog);send(Protocol.RESPONSE,outgoing);if(resources.pending()){main.removeCallbacks(resourceWatchdog);main.postDelayed(resourceWatchdog,20000);}}catch(Throwable e){failed=true;try{send(Protocol.RESPONSE,Protocol.envelope(logical).put("ok",false).put("error",Protocol.safeError(e)));}catch(Exception ignored){}}finally{complete(job,watchdog);if(failed)recycle();}});
  }catch(Exception e){try{if(peer!=null)send(Protocol.RESPONSE,(failureFrame==null?new JSONObject().put("v",1).put("nonce",nonce).put("owner",owner).put("request","").put("sequence",sequence):failureFrame).put("ok",false).put("error","PROTOCOL"));}catch(Exception ignored){}recycle();}return true;
 }
 private void complete(String job,Runnable watchdog){if(Objects.equals(running,job)){main.removeCallbacks(watchdog);for(Pending p:callbacks.values())p.ready.countDown();callbacks.clear();running=null;busy.set(false);}}
 private JSONObject callback(JSONObject frame,String method,JSONObject args)throws Exception {
  if(!Objects.equals(frame.getString("request"),running)||callbacks.size()>=16)throw new SecurityException("CALLBACK_LIMIT");if(!Set.of("selector.strings","fixture.read","engine.read").contains(method))throw new SecurityException("METHOD");String id=UUID.randomUUID().toString().replace("-","");Pending p=new Pending();callbacks.put(id,p);try{JSONObject safeArgs=new JSONObject(args.toString());if(method.equals("selector.strings")){if(!safeArgs.getString("document").equals(frame.getJSONObject("input").getString("response")))throw new SecurityException("DOCUMENT");safeArgs.remove("document");safeArgs.put("documentRef","current");}JSONObject q=Protocol.envelope(frame).put("callback",id).put("method",method).put("args",safeArgs);send(Protocol.CALLBACK,q);if(!p.ready.await(method.equals("engine.read")?20000:1500,TimeUnit.MILLISECONDS)||p.value==null||!p.value.optBoolean("ok"))throw new SecurityException("CALLBACK_TIMEOUT_OR_DENIED");return p.value;}finally{callbacks.remove(id);}
 }
 private JSONObject probe()throws Exception {
  boolean readable=false,socket=false;File marker=new File(getApplicationInfo().dataDir,"files/isolation-probe-self.txt");try(FileInputStream f=new FileInputStream(marker)){readable=f.read()>=0;}catch(IOException|SecurityException denied){}
  try{java.io.FileDescriptor fd=Os.socket(OsConstants.AF_INET,OsConstants.SOCK_STREAM,0);socket=true;Os.close(fd);}catch(Exception denied){}
  return new JSONObject().put("uid",android.os.Process.myUid()).put("appUid",getApplicationInfo().uid).put("pid",android.os.Process.myPid()).put("isolated",IsolationIdentity.self(this)).put("privateProbeReadable",readable).put("internetGranted",checkSelfPermission(android.Manifest.permission.INTERNET)==PackageManager.PERMISSION_GRANTED).put("inetSocketCreated",socket).put("heapMax",Runtime.getRuntime().maxMemory());
 }
 private void send(int what,JSONObject j)throws RemoteException,JSONException{String wire=j.toString();if(wire.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>Protocol.MAX_WIRE)throw new JSONException("REPLY_LIMIT");Message m=Message.obtain(null,what);Bundle b=new Bundle();b.putString("wire",wire);m.setData(b);peer.send(m);}
 private void recycle(){resources.clear();main.removeCallbacks(resourceWatchdog);main.post(()->{for(Pending p:callbacks.values())p.ready.countDown();callbacks.clear();stopSelf();if(IsolationIdentity.self(this))android.os.Process.killProcess(android.os.Process.myPid());});}
 @Override public boolean onUnbind(Intent i){recycle();return false;}
 @Override public void onDestroy(){resources.clear();main.removeCallbacks(resourceWatchdog);work.shutdownNow();super.onDestroy();}
}
