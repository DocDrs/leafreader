package app.leafreader
import app.leafreader.data.*
import okhttp3.mockwebserver.*
import okhttp3.tls.*
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
/** Self-authored HTTPS service, ephemeral TLS key generated in RAM; no external endpoint. */
internal class AnonymousSessionFixture:AutoCloseable {
 val server=MockWebServer()
 private val certificate=HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
 private val serverTls=HandshakeCertificates.Builder().heldCertificate(certificate).build()
 private val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
 val calls=CopyOnWriteArrayList<Pair<String,String>>()
 val text="自写匿名会话正文，用于验证搜索、目录、分章和本地续读。".repeat(110)
 init{server.useHttps(serverTls.sslSocketFactory(),false);server.start();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
  val path=r.requestUrl!!.encodedPath;val cookie=r.getHeader("Cookie").orEmpty();calls+=r.path.orEmpty()to cookie
  check(r.getHeader("Authorization")==null)
  fun answer(body:String)=MockResponse().setHeader("Content-Type","text/html; charset=utf-8").setBody(body)
  fun fail()=MockResponse().setResponseCode(401).setHeader("Set-Cookie","untrusted=never; Path=/; Secure")
  if(path=="/echo")return answer(cookie)
  if(path=="/search") {if(cookie.isNotBlank())return fail();val slot=r.requestUrl!!.queryParameter("slot")!!;return answer("<article class=item><b class=name>自写会话书 $slot</b><a href='/book'>书</a></article>").setHeader("Set-Cookie","sid=$slot; Path=/; Secure; HttpOnly")}
  val slot=Regex("(?:^|; )sid=([AB])(?:;|$)").find(cookie)?.groupValues?.get(1)?:return fail()
  if(path=="/book")return answer("<h1>自写会话书 $slot</h1><a class=toc href='/toc'>目录</a>").setHeader("Set-Cookie","step=$slot; Path=/; Secure")
  if(!cookie.contains("step=$slot"))return fail()
  if(path=="/toc")return answer("<a class=chapter href='/chapter/1'>第一章</a><a class=chapter href='/chapter/2'>第二章</a>").setHeader("Set-Cookie","part=$slot; Path=/chapter; Secure")
  if(!cookie.contains("part=$slot"))return fail()
  if(path=="/chapter/1")return if(r.requestUrl!!.queryParameter("p")=="2"){if(!cookie.contains("page=$slot"))fail()else answer("<div id=body>自写会话后页 $slot。</div><a class=next href='/chapter/2'>下一章</a>")}else answer("<div id=body>$text</div><a class=next href='?p=2'>后页</a>").setHeader("Set-Cookie","page=$slot; Path=/chapter; Secure")
  if(path=="/chapter/2")return answer("<div id=body>自写第二章 $slot。</div>")
  return MockResponse().setResponseCode(404)
 }}}
 val base get()=server.url("/").toString()
 fun http(d:LegadoDefinition)=LegadoHttp(CatalogOrigin(d.origin),true,d.anonymousSession==true,d.id,clientTls.sslSocketFactory()to clientTls.trustManager)
 fun directHttp(enabled:Boolean=true)=LegadoHttp(CatalogOrigin(base),true,enabled,fixtureTls=clientTls.sslSocketFactory()to clientTls.trustManager)
 fun rules(slot:String)=JSONObject().put("bookSourceName","匿名自写源 $slot").put("bookSourceUrl",base+"#source-$slot").put("enabledCookieJar",true).put("searchUrl","{{cookie.removeCookie(source.getKey())}}search?slot=$slot&q={{key}}")
  .put("ruleSearch",JSONObject().put("bookList",".item").put("name",".name@text").put("bookUrl","a@href"))
  .put("ruleBookInfo",JSONObject().put("name","h1@text").put("tocUrl",".toc@href"))
  .put("ruleToc",JSONObject().put("chapterList",".chapter").put("chapterName","@text").put("chapterUrl","@href"))
  .put("ruleContent",JSONObject().put("content","#body@html").put("nextContentUrl",".next@href"))
 override fun close(){server.shutdown()}
}
