package app.leafreader

import app.leafreader.data.*
import app.leafreader.offline.AlwaysOnline
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoLocatedCasesTest {
 @Test fun pureBase64AndJsonDoNotRequireEvalOrAnotherRequest() {
  val body="自写正文，只有本机转换。";val payload=org.json.JSONObject().put("body",body).toString();val encoded=java.util.Base64.getEncoder().encodeToString(payload.toByteArray())
  val code="var encoded=result.match(/<payload>([^<]+)<\\/payload>/)[1]; var json=java.base64Decode(encoded); JSON.parse(json).body"
  assertEquals(body,PureExpression.compile(code).evaluate("<payload>$encoded</payload>"))
  val gbk=java.util.Base64.getEncoder().encodeToString(body.toByteArray(charset("GBK")))
  assertEquals(body,PureExpression.compile("java.base64Decode(result,'GBK')").evaluate(gbk))
  assertEquals(encoded,PureExpression.compile("java.base64Encode(result)").evaluate(payload))
  assertTrue(runCatching{PureExpression.compile("java.base64Decode(result)").evaluate("not!base64")}.isFailure)
  for(unsafe in listOf("eval(java.base64Decode(result))","while(true){result}","for(i=0;i<1;i++){result}","if(result!=''){result}else{java.get(baseUrl)}"))assertTrue(runCatching{PureExpression.compile(unsafe)}.isFailure)
 }
 @Test fun independentBodyAndNextRulesUseTheOriginalResponseAndPrivateBranches() {
  val text="自写章节正文。";val encoded=java.util.Base64.getEncoder().encodeToString(text.toByteArray());val doc=BasicRule.document(org.json.JSONObject().put("encoded",encoded).put("next","?part=2").toString())
  val body="$.encoded<js>if(result==''){''}else{java.base64Decode(result)}</js>"
  val next="$.next<js>if(result==''){''}else{result}</js>"
  assertEquals(text,BasicRule.content(doc,body));assertEquals("?part=2",BasicRule.value(doc,next));assertEquals(text,BasicRule.content(doc,body))
  assertEquals("B",PureExpression.compile("if(result=='a'){result='B'}else{result='C'}; result").evaluate("a"))
 }
 @Test fun literalPostTemplateInterpolatesEncodedKeyWithoutARequestScript() {
  val d='$';val template="@js:`/search,{\"method\":\"POST\",\"body\":\"q="+d+"{encodeURIComponent(key)}&p="+d+"{page-1}\"}`"
  val request=LegadoRequest.plan(template,CatalogOrigin("https://fixture.invalid/"),"中文 + 测试",1)
  assertEquals("POST",request.method);val form=java.net.URLDecoder.decode(String(request.body!!),"UTF-8");assertEquals("q=中文 + 测试&p=0",form);assertTrue(LegadoRequest.pageable(template))
  assertTrue(runCatching{LegadoRequest.plan("@js:java.ajax(baseUrl)",CatalogOrigin("https://fixture.invalid/"),"x",1)}.isFailure)
 }
 @Test fun selfClosingAnchorKeepsFollowingDirectTextNodes() {
  val html="<div id='content'>测试前缀<a/>自写甲<br>自写乙<a />自写丙</div>"
  val text=BasicRule.content(BasicRule.document(html),"#content@textNodes")
  assertTrue(text.contains("自写甲"));assertTrue(text.contains("自写乙"));assertTrue(text.contains("自写丙"))
  assertTrue(SafeClean.apply(text,"测试前缀\\s*##").contains("自写甲"))
 }
 @Test fun requestedRetryIsBoundedToTransportErrorsAndNeverRepeatsAuthBackoffOrPolicyFailures()=kotlinx.coroutines.runBlocking {
  val app:android.app.Application=androidx.test.core.app.ApplicationProvider.getApplicationContext();val fixture=LegadoFixtures()
  try{val raw=fixture.rules().put("searchUrl","/search?q={{key}},{\"retry\":1}");val def=LegadoRules.parse(raw.toString(),true).single();var count=0
   val s=LegadoSource(app,def,AlwaysOnline,WireTransport{_,_,_,_,_->if(count++==0)throw java.io.IOException("temporary fixture");WireResponse(200,"<div class='book'><a href='/book'><b class='name'>自写书</b></a></div>".toByteArray())})
   assertEquals("自写书",s.browse("自写").items.single().title);assertEquals(2,count)
   for(failure in listOf(SourceProblem(FailureKind.AUTH,"fixture"),CatalogBackoff(1000),javax.net.ssl.SSLException("fixture"),java.net.ProtocolException("fixture"))){var calls=0;val name=raw.getString("bookSourceName")+failure.javaClass.simpleName;val d=LegadoRules.parse(org.json.JSONObject(raw.toString()).put("bookSourceName",name).toString(),true).single();val source=LegadoSource(app,d,AlwaysOnline,WireTransport{_,_,_,_,_->calls++;throw failure});assertTrue(runCatching{source.browse("自写")}.isFailure);assertEquals(1,calls)}
   assertTrue(runCatching{LegadoRequest.plan("/s?q={{key}},{\"retry\":99}",CatalogOrigin("https://fixture.invalid/"),"q",1)}.isFailure)
  }finally{fixture.server.shutdown()}
 }

}
