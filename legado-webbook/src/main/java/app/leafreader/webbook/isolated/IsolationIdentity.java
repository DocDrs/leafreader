// Adapted from the first-party isolation lab; exact input hashes in isolation-provenance.json.
package app.leafreader.webbook.isolated;
import android.content.Context;
import android.content.ComponentName;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Process;
/** API 26 fallback uses the manifest isolation contract and actual different UID; no hidden API. */
public final class IsolationIdentity {
 public static boolean self(Context c){if(Process.myUid()==c.getApplicationInfo().uid)return false;return Build.VERSION.SDK_INT<28||Process.isIsolated();}
 public static boolean peer(int uid,int ownUid){if(uid<0||uid==ownUid)return false;return Build.VERSION.SDK_INT<34||Process.isIsolatedUid(uid);}
 public static boolean declared(Context c){try{ServiceInfo i=c.getPackageManager().getServiceInfo(new ComponentName(c,IsolatedEngineService.class),0);return !i.exported&&(i.flags&ServiceInfo.FLAG_ISOLATED_PROCESS)!=0&&i.packageName.equals(c.getPackageName());}catch(Exception e){return false;}}
 private IsolationIdentity(){}
}
