package app.leafreader
import app.leafreader.data.*
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import org.junit.Assert.*
class AnonymousHttpSessionTest {
 private var now=System.currentTimeMillis();private var elapsed=0L
 private val url="https://books.example.org/search/index".toHttpUrl()
 private fun jar()=AnonymousHttpSession("https://books.example.org/",{now},{elapsed})
 private fun headers(vararg cookies:String)=Headers.Builder().apply{cookies.forEach{add("Set-Cookie",it)}}.build()
 @Test fun matureParserMatchesDomainPathSecureExpiryAndDeletion(){
  val j=jar();val l=j.lease();j.receive(url,headers("sid=own; Path=/; Secure; HttpOnly","section=one; Path=/chapter; Secure","expired=x; Max-Age=0","foreign=x; Domain=other.example.org","parent=x; Domain=example.org","__Secure-bad=x","__Host-bad=x; Secure; Domain=books.example.org; Path=/","__Host-good=own; Secure; Path=/"),l)
  val normal=j.header(url,l).orEmpty();assertTrue(normal.contains("sid=own"));assertTrue(normal.contains("__Host-good=own"));assertFalse(normal.contains("section="));for(x in listOf("expired=","foreign=","parent=","__Secure-bad=","__Host-bad="))assertFalse(x,normal.contains(x))
  assertTrue(j.header("https://books.example.org/chapter/1".toHttpUrl(),l)!!.contains("section=one"));assertNull(j.header("http://books.example.org/chapter/1".toHttpUrl(),l));assertNull(j.header("https://books.example.org:444/chapter/1".toHttpUrl(),l));assertNull(j.header("https://sub.books.example.org/chapter/1".toHttpUrl(),l))
  j.receive(url,headers("sid=; Max-Age=0; Path=/; Secure"),l);assertFalse(j.header(url,l).orEmpty().contains("sid="))
 }
 @Test fun cookieAndAbsoluteSessionLifetimesUseMonotonicClock(){
  val j=jar();val l=j.lease();j.receive(url,headers("short=x; Max-Age=1; Path=/; Secure","long=x; Max-Age=999999; Path=/; Secure"),l);now+=2000;assertFalse(j.header(url,l).orEmpty().contains("short="));assertTrue(j.header(url,l).orEmpty().contains("long="));now-=86400000;elapsed=AnonymousHttpSession.COOKIE_TTL+1;assertNull(j.header(url,l))
  elapsed=AnonymousHttpSession.SESSION_TTL-100;j.receive(url,headers("late=x; Path=/; Secure"),l);elapsed+=101;assertFalse(j.valid(l));val fresh=j.lease();assertNull(j.header(url,fresh));j.receive(url,headers("stale=x; Path=/; Secure"),l);assertNull(j.header(url,fresh))
 }
 @Test fun resetCloseAndIndependentInstancesFenceLateResponses(){
  val a=jar();val b=jar();val old=a.lease();a.receive(url,headers("sid=A; Path=/; Secure"),old);assertNull(b.header(url,b.lease()));a.reset();val current=a.lease();a.receive(url,headers("sid=late; Path=/; Secure"),old);assertNull(a.header(url,current));a.receive(url,headers("sid=new; Path=/; Secure"),current);assertEquals("sid=new",a.header(url,current));a.close();assertNull(a.header(url,current));assertTrue(runCatching{a.lease()}.isFailure)
 }
 @Test fun capacityAndBadPathAreBoundedWithoutReturningSecretsInErrors(){
  val j=jar();val l=j.lease();j.receive(url,headers(*(0..200).map{"k$it=${"x".repeat(600)}; Path=/; Secure"}.toTypedArray()),l);val value=j.header(url,l).orEmpty();assertTrue(value.split("; ").size<=AnonymousHttpSession.MAX_COOKIES);assertTrue(value.toByteArray().size<=AnonymousHttpSession.MAX_BYTES);j.reset();val n=j.lease();j.receive(url,headers("huge=${"x".repeat(5000)}; Path=/","path=x; Path=relative"),n);assertFalse(j.header(url,n).orEmpty().contains("huge="));assertNull(j.header("https://books.example.org/elsewhere".toHttpUrl(),n))
 }
}
