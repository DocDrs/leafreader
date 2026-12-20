package app.leafreader.data

import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** One transport/source instance, memory only. Not a browser or account cookie store. */
internal class AnonymousHttpSession(origin:String,private val clock:()->Long={System.currentTimeMillis()},private val elapsed:()->Long={android.os.SystemClock.elapsedRealtime()}) {
    private val origin=origin.toHttpUrl()
    private data class Item(val cookie:Cookie,val until:Long)
    private val cookies=linkedMapOf<String,Item>()
    private var epoch=0L
    private var until=elapsed()+SESSION_TTL
    private var closed=false
    data class Lease internal constructor(internal val epoch:Long)
    companion object { const val SESSION_TTL=2*60*60*1000L;const val COOKIE_TTL=60*60*1000L;const val MAX_COOKIES=32;const val MAX_BYTES=16384 }
    private fun same(url:HttpUrl)=url.isHttps&&origin.isHttps&&url.scheme==origin.scheme&&url.host==origin.host&&url.port==origin.port
    private fun key(c:Cookie)=c.name+"\n"+c.domain+"\n"+c.path
    private fun prune(){val now=clock();cookies.entries.removeAll{it.value.until<=elapsed()||it.value.cookie.expiresAt<=now}}
    @Synchronized fun lease():Lease {check(!closed){"Anonymous session closed"};if(elapsed()>=until){epoch++;cookies.clear();until=elapsed()+SESSION_TTL};return Lease(epoch)}
    @Synchronized fun valid(lease:Lease)=!closed&&lease.epoch==epoch&&elapsed()<until
    @Synchronized fun header(url:HttpUrl,lease:Lease):String? {
        if(!same(url)||!valid(lease))return null
        prune()
        return cookies.values.map{it.cookie}.filter{it.matches(url)}.sortedByDescending{it.path.length}.joinToString("; "){it.name+"="+it.value}.takeIf{it.isNotEmpty()}
    }
    @Synchronized fun receive(url:HttpUrl,headers:Headers,lease:Lease) {
        if(!same(url)||!valid(lease))return
        prune();val now=clock()
        // OkHttp validates cookie syntax, host/domain and expiry. Deliberately do
        // not accept parent-domain cookies, prefixes with weaker constraints, or
        // cookies obtained through a browser/account/authentication response.
        val bounded=Headers.Builder().apply{headers.values("Set-Cookie").take(128).filter{it.toByteArray(Charsets.UTF_8).size<=4096}.forEach{add("Set-Cookie",it)}}.build()
        for(c in Cookie.parseAll(url,bounded)) {
            if(c.domain!=origin.host||c.toString().toByteArray(Charsets.UTF_8).size>4096)continue
            if(c.name.startsWith("__Secure-")&&!c.secure)continue
            if(c.name.startsWith("__Host-")&&(!c.secure||!c.hostOnly||c.path!="/"))continue
            val k=key(c)
            if(c.expiresAt<=now){cookies.remove(k);continue}
            cookies.remove(k);cookies[k]=Item(c,minOf(until,elapsed()+COOKIE_TTL))
            while(cookies.size>MAX_COOKIES||cookies.values.sumOf{it.cookie.toString().toByteArray(Charsets.UTF_8).size}>MAX_BYTES)cookies.remove(cookies.keys.first())
        }
    }
    @Synchronized fun reset(){if(closed)return;epoch++;cookies.clear();until=elapsed()+SESSION_TTL}
    @Synchronized fun invalidate(lease:Lease){if(lease.epoch==epoch)reset()}
    @Synchronized fun close(){closed=true;epoch++;cookies.clear()}
}

internal interface AnonymousSessionControl { fun resetAnonymousSession();fun closeAnonymousSession() }
