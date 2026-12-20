package app.leafreader.data

import app.leafreader.offline.checkDownloadPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import java.net.*
import java.util.concurrent.TimeUnit
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/** Exact-origin anonymous transport; isolated volatile response cookies, never an account jar. */
internal class LegadoHttp(private val scope:CatalogOrigin,private val allowLoopbackFixture:Boolean=false,
 private val anonymousSessionEnabled:Boolean=false,private var sourceIdentity:String?=null,
 fixtureTls:Pair<SSLSocketFactory,X509TrustManager>?=null):WireTransport,AnonymousSessionControl {
 private val session=if(anonymousSessionEnabled)AnonymousHttpSession(scope.root.toString())else null
 @Volatile private var closed=false
 init{require(fixtureTls==null||allowLoopbackFixture&&scope.root.host in setOf("localhost","127.0.0.1"))}
 @Synchronized fun bindSource(identity:String,sessionAllowed:Boolean){if(session!=null){require(sessionAllowed){"Anonymous session was not enabled for this source"};require(sourceIdentity==null||sourceIdentity==identity){"Transport belongs to a different source"};sourceIdentity=identity}}
 override fun resetAnonymousSession(){session?.reset()}
 override fun closeAnonymousSession(){closed=true;session?.close()}
 private fun active(lease:AnonymousHttpSession.Lease?){if(closed||lease!=null&&session?.valid(lease)!=true)throw SourceProblem(FailureKind.NETWORK,"匿名会话已变更，请重试",diagnostic="LG_SESSION_CHANGED")}

 companion object {
  fun publicAddress(a:InetAddress):Boolean {
   if(a.isAnyLocalAddress||a.isLoopbackAddress||a.isLinkLocalAddress||a.isSiteLocalAddress||a.isMulticastAddress)return false
   val b=a.address.map{it.toInt()and 255}
   if(b.size==4){val x=b[0];val y=b[1];return x !in listOf(0,10,127)&&x<224&&!(x==100&&y in 64..127)&&!(x==169&&y==254)&&!(x==172&&y in 16..31)&&!(x==192&&y in listOf(0,168))&&!(x==198&&y in listOf(18,19,51))&&!(x==203&&y==0&&b[2]==113)}
   return b.size==16&&b[0]in 0x20..0x3f&&!(b[0]==0x20&&b[1]==2)&&!(b[0]==0x20&&b[1]==1&&(b[2]<2||(b[2]==0x0d&&b[3]==0xb8)))
  }
 }
 private fun target(u:URI){scope.resolve(u.toString());if(u.scheme!="https"&&!(allowLoopbackFixture&&u.host in setOf("localhost","127.0.0.1")))blocked();if(u.host.lowercase()in setOf("localhost","localhost.localdomain")&&!allowLoopbackFixture)blocked()}
 private fun blocked():Nothing=throw SourceProblem(FailureKind.UNSUPPORTED,"书源目标不是允许的公网 HTTPS 地址",diagnostic="LG_TARGET")
 private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES).callTimeout(30,TimeUnit.SECONDS).connectTimeout(15,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS).dns(object:Dns{override fun lookup(host:String):List<InetAddress>{
   val addresses=InetAddress.getAllByName(host).toList()
   if(addresses.isEmpty()||addresses.any{!publicAddress(it)&&!(allowLoopbackFixture&&host in setOf("localhost","127.0.0.1")&&it.isLoopbackAddress)})blocked()
   return addresses
 }}).apply{if(fixtureTls!=null)sslSocketFactory(fixtureTls.first,fixtureTls.second)}.build()
 override suspend fun execute(uri:URI,method:String,headers:Map<String,String>,body:ByteArray?,maxBytes:Int):WireResponse=withContext(Dispatchers.IO){
  if(method !in setOf("GET","POST")||headers.keys.any{it.lowercase()in setOf("cookie","cookie2","authorization","proxy-authorization","set-cookie")})blocked()
  active(null);target(uri);val lease=session?.lease()
  var at=uri;val deadline=System.nanoTime()+30_000_000_000L
  repeat(4){n->active(lease);target(at);checkDownloadPolicy();val b=Request.Builder().url(at.toString()).header("User-Agent",app.leafreader.legadocore.value.AnonymousHeaders.DEFAULT_UA);headers.forEach{(k,v)->b.header(k,v)}
   if(lease!=null)session?.header(b.build().url,lease)?.let{b.header("Cookie",it)}
   if(method=="POST")b.post((body?:byteArrayOf()).toRequestBody((headers.entries.firstOrNull{it.key.equals("Content-Type",true)}?.value?:"application/x-www-form-urlencoded; charset=UTF-8").toMediaType()))else {if(body!=null)blocked();b.get()}
   val remaining=deadline-System.nanoTime();if(remaining<=0)throw java.net.SocketTimeoutException("Source timeout")
   val call=client.newCall(b.build());call.timeout().timeout(remaining,TimeUnit.NANOSECONDS)
   call.execute().use{r->
    active(lease)
    if(r.header("cf-mitigated").equals("challenge",true)||r.header("WWW-Authenticate")!=null||r.header("Proxy-Authenticate")!=null){if(lease!=null)session?.invalidate(lease);throw SourceProblem(FailureKind.AUTH,"来源要求验证；本版不处理挑战或登录",diagnostic="LG_CHALLENGE")}
    if(r.code in setOf(401,403)){if(lease!=null)session?.invalidate(lease);return@withContext WireResponse(r.code,byteArrayOf(),r.header("Content-Type"))}
    if(r.code in setOf(301,302,303,307,308)){if(n==3||method!="GET")throw SourceProblem(FailureKind.PROTOCOL,"请求重定向不支持",diagnostic="LG_REDIRECT");val next=scope.resolve(r.header("Location")?:"",at.toString());target(next);if(lease!=null)session?.receive(r.request.url,r.headers,lease);at=next;return@repeat}
    if(r.code in setOf(429,503))throw CatalogBackoff(21600_000)
    if(r.code!=200)return@withContext WireResponse(r.code,byteArrayOf(),r.header("Content-Type"))
    val out=java.io.ByteArrayOutputStream();r.body?.byteStream()?.use{input->val buffer=ByteArray(8192);while(true){checkDownloadPolicy();val count=input.read(buffer);if(count<0)break;if(out.size()+count>maxBytes)throw SourceProblem(FailureKind.UNSUPPORTED,"来源响应过大",diagnostic="LG_SIZE");out.write(buffer,0,count)}}
    checkDownloadPolicy();active(lease);if(lease!=null)session?.receive(r.request.url,r.headers,lease);return@withContext WireResponse(200,out.toByteArray(),r.header("Content-Type"),r.request.url.toString())
   }
  };error("unreachable")
 }
}
