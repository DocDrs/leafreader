package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.webbook.*
import app.leafreader.fulllegado.model.analyzeRule.AnalyzeUrl
import app.leafreader.webbook.isolated.*
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class OfficialRequestContextTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 private fun source(f:OfficialRequestContextFixture)=OfficialWebBookSource(app,f.definition,f.network,f.wire,engineFactory={raw,requests->f.runtime(app,raw,requests)})
 @Test fun actualRegisteredSourceKeepsSharedLibraryAcrossStagesAndForksBooksAndSourcesThenReadsOffline()=runBlocking {
  val a=OfficialRequestContextFixture();val b=OfficialRequestContextFixture("B");val sa=source(a);val sb=source(b)
  val books=sa.browse("中文 +",null).items;val fullBytes=javaClass.classLoader!!.getResourceAsStream("full-request-context-reference.json")!!.use{it.readBytes()};assertEquals("d31f1cd173c7558f1cff9d99189f002976968192c459031dd6cd514532afe90d",digest(fullBytes.toString(Charsets.UTF_8)));val official=JSONObject(fullBytes.toString(Charsets.UTF_8)).getJSONObject("wholeStages");assertEquals(official.getInt("bookCount"),books.size);assertEquals(official.getString("bookName"),books.first().title);val other=sb.browse("中文 +",null).items.first()
  for(book in books){val refs=sa.chapters(book.id);val body=sa.chapter(book.id,refs[0].id);assertEquals(official.getString("body"),body.text);assertEquals((0 until official.getJSONArray("toc").length()).map{official.getJSONArray("toc").getJSONObject(it).getString("title")},refs.map{it.title});assertTrue(body.text.contains("内联库:"+a.text));assertTrue(body.text.contains("第二页。A"));assertFalse(a.requests.any{it.getString("url").endsWith("/c2")});ReadingStore(app,sa.id).save(book.id,refs[0].id,137)}
  assertTrue(sb.chapter(other.id,sb.chapters(other.id)[0].id).text.contains("第二页。B"));assertNotEquals(sa.id,sb.id)
  val count=a.requests.size;a.offline=true;sa.close();val cold=source(a);for(book in books){val refs=cold.chapters(book.id);assertTrue(cold.chapter(book.id,refs[0].id).text.contains(a.text));assertEquals(137,ReadingStore(app,cold.id).position(book.id)!!.offset)};assertEquals(count,a.requests.size);cold.close();sb.close()
 }
 @Test fun requestDescriptorsRunAcrossRealControlledTlsAndAnonymousCookieSession()=runBlocking {
  val f=OfficialRequestContextFixture();val server=okhttp3.mockwebserver.MockWebServer();val cert=okhttp3.tls.HeldCertificate.Builder().addSubjectAlternativeName("localhost").build();val tls=okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(cert).build();val trust=okhttp3.tls.HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build();server.useHttps(tls.sslSocketFactory(),false);server.start();val cookies=mutableListOf<String>()
  f.rules.put("bookSourceUrl",server.url("/").toString()+"#A")
  server.dispatcher=object:okhttp3.mockwebserver.Dispatcher(){override fun dispatch(r:okhttp3.mockwebserver.RecordedRequest):okhttp3.mockwebserver.MockResponse {
   assertNull(r.getHeader("Authorization"));val cookie=r.getHeader("Cookie").orEmpty();cookies+=cookie
   if(r.requestUrl!!.encodedPath!="/search"&&!cookie.contains("sid=own"))return okhttp3.mockwebserver.MockResponse().setResponseCode(401)
   val answer=runBlocking{f.wire.execute(java.net.URI(r.requestUrl.toString()),r.method!!,emptyMap(),if(r.bodySize>0)r.body.readByteArray()else null,524288)}
   val response=okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(answer.bytes)).setHeader("Content-Type","text/html; charset=utf-8")
   if(r.requestUrl!!.encodedPath=="/search")response.setHeader("Set-Cookie","sid=own; Secure; Path=/; HttpOnly")
   return response
  }}
  val d=LegadoDefinition(ApprovedWebBookPlugin.canonical(f.rules),true,anonymousSession=true);val wire=LegadoHttp(CatalogOrigin(d.origin),true,true,d.id,trust.sslSocketFactory()to trust.trustManager)
  val source=OfficialWebBookSource(app,d,f.network,wire,engineFactory={raw,requests->f.runtime(app,raw,requests)})
  try{val book=source.browse("中文 +",null).items.first();val refs=source.chapters(book.id);assertTrue(source.chapter(book.id,refs.first().id).text.contains("第二页。A"));assertEquals("",cookies.first());assertTrue(cookies.drop(1).all{it=="sid=own"});assertTrue(f.requests.any{it.getString("method")=="POST"})}finally{source.close();server.shutdown()}
 }
 @Test fun sourceHeadersFeedOriginalJsonPostParsingAndCredentialHeadersAreRejected()=runBlocking {
  val f=OfficialRequestContextFixture();f.rules.put("header",JSONObject().put("Content-Type","application/json")).put("searchUrl","/search,"+JSONObject().put("method","POST").put("body",JSONObject().put("q","{{key}}")))
  var calls=0;val wire=WireTransport{u,m,h,b,_->calls++;assertEquals("/search",u.path);assertEquals("POST",m);assertEquals("application/json",h["Content-Type"]);assertEquals("中文 +",JSONObject(b!!.toString(Charsets.UTF_8)).getString("q"));WireResponse(200,"{\"items\":[{\"name\":\"自写甲\",\"url\":\"/book/a\"}]}".toByteArray(),"application/json")}
  val source=OfficialWebBookSource(app,f.definition,f.network,wire,engineFactory={raw,requests->f.runtime(app,raw,requests)});assertEquals(1,source.browse("中文 +",null).items.size);assertEquals(1,calls);source.close()
  f.rules.put("header",JSONObject().put("Cookie","not-accepted"));val denied=runCatching{WebBookEngine(f.definition.json,object:RequestPort{override fun read(frame:RequestFrame):Reply=error("NO_HTTP")},officialRequests=true)}.exceptionOrNull();assertEquals("AUTH_OR_DYNAMIC_HEADER_DISABLED",denied?.message)
  val empty=OfficialRequestContextFixture("empty").also{it.rules.put("header","")};val noHeader=source(empty);assertEquals(2,noHeader.browse("中文 +",null).items.size);noHeader.close()
 }
 @Test fun pinnedUrlEncodingExportsGetJsonAndGbkFormWithoutSecondTemplatePass()=runBlocking {
  val frames=mutableListOf<RequestFrame>();val port=object:RequestPort{override fun read(frame:RequestFrame):Reply{frames+=frame;frame.resolved!!.authorize(CatalogOrigin("https://self-fixture.invalid/"),frame.baseUrl);return Reply(frame.resolved!!.url,"{}")} }
  val scripts=controlledAndroidPort(app);val ctx=RuntimeContext("https://self-fixture.invalid/",port,scripts,ApprovedWebBookPrograms.code.values.map(::digest).toSet(),emptySet(),officialRequests=true)
  RuntimeContext.run(ctx){
   AnalyzeUrl("../search?q={{encodeURIComponent(key)}}&page=<first,last>",baseUrl="https://self-fixture.invalid/dir/item",key="中文 +",page=2).getStrResponse()
   AnalyzeUrl("/post,"+JSONObject().put("method","POST").put("headers",JSONObject().put("Content-Type","application/json")).put("body",JSONObject().put("q","{{encodeURIComponent(key)}}")),baseUrl="https://self-fixture.invalid/",key="中文 +").getStrResponse()
   AnalyzeUrl("/form,"+JSONObject().put("method","POST").put("charset","gbk").put("body","q=中文 +"),baseUrl="https://self-fixture.invalid/").getStrResponse()
  }
  assertEquals("https://self-fixture.invalid/search?q=%E4%B8%AD%E6%96%87%20%2B&page=last",frames[0].resolved!!.url)
  assertEquals("%E4%B8%AD%E6%96%87%20%2B",JSONObject(frames[1].resolved!!.body!!).getString("q"))
  assertEquals("q=%D6%D0%CE%C4+%2B",frames[2].resolved!!.body)
  val expected=reference().getJSONArray("requestRecords");frames.forEachIndexed{i,frame->val d=frame.resolved!!;val e=expected.getJSONObject(i);assertEquals(e.getString("url"),d.url);assertEquals(e.getString("method"),d.method);assertEquals(e.optString("body"),d.body.orEmpty());assertEquals(e.getString("charset"),d.charset)};scripts.close()
 }
 @Test fun parentRejectsCredentialAndHostOptionsBeforeDispatchAndDoesNotReinterpretResolvedTemplates()=runBlocking {
  var calls=0;val port=object:RequestPort{override fun read(frame:RequestFrame):Reply{frame.resolved!!.authorize(CatalogOrigin("https://self-fixture.invalid/"),frame.baseUrl);calls++;return Reply(frame.resolved!!.url,"{}")} }
  val ctx=RuntimeContext("https://self-fixture.invalid/",port,officialRequests=true)
  for(raw in listOf("/x,{\"method\":\"DELETE\"}","/x,{\"webView\":true}","https://other.invalid/x","/x?token=bad","/x,{\"method\":\"POST\",\"headers\":{\"Content-Type\":\"application/json\"},\"body\":{\"nested\":{\"password\":\"no\"}}}"))assertTrue(runCatching{RuntimeContext.run(ctx){AnalyzeUrl(raw,baseUrl="https://self-fixture.invalid/").getStrResponse()}}.isFailure)
  assertEquals(0,calls)
  assertTrue(runCatching{ResolvedRequest("https://self-fixture.invalid/x","POST",mapOf("Content-Type" to "application/x-www-form-urlencoded"),"{\"password\":\"no\"}","UTF-8","form",0).authorize(CatalogOrigin("https://self-fixture.invalid/"),"https://self-fixture.invalid/")}.isFailure)
  val d=ResolvedRequest("https://self-fixture.invalid/x?q=%7B%7Bkey%7D%7D","GET",emptyMap(),null,"UTF-8","none",0);assertEquals("q=%7B%7Bkey%7D%7D",d.authorize(CatalogOrigin("https://self-fixture.invalid/"),"https://self-fixture.invalid/").uri.rawQuery)
 }
 private fun reference():JSONObject {val b=javaClass.classLoader!!.getResourceAsStream("official-request-context-reference.json")!!.use{it.readBytes()};assertEquals("e15987b9ed354866046500a11aae33b50367baa0b45355dc42baedefe55a1819",digest(b.toString(Charsets.UTF_8)));return JSONObject(b.toString(Charsets.UTF_8))}
 @Test fun originalBindingGoldenMatchesCurrentRealmAndEmptyBookNameDoesNotSelectSearchState()=runBlocking {
  val port=controlledAndroidPort(app);val programs=ApprovedWebBookPrograms.code;var state=mapOf("requestMarker" to "current-binding");val stages=mutableListOf<String>()
  fun frame(id:String)=ScriptFrame(programs.getValue(id),ApprovedWebBookPrograms.sharedLibrary,JSONObject.quote("{}"),"{}","https://self-fixture.invalid/","","",emptyMap(),state,emptyMap(),emptyMap(),digest("empty-book-state"),java.util.UUID.randomUUID().toString(),activeScope="book",sharedBook=true)
  for(id in listOf("reference-search","reference-read","reference-content")){val reply=port.evaluate(frame(id));stages+=JSONTokener(reply.valueJson).nextValue().toString();state=reply.bookState;assertTrue(reply.localState.isEmpty())}
  state=emptyMap();stages+=JSONTokener(port.evaluate(frame("reference-other")).valueJson).nextValue().toString()
  val expected=reference().getJSONArray("bindingStages");assertEquals((0 until expected.length()).map{expected.getString(it)},stages);port.close()
 }
 @Test fun libraryStateIsPlainBoundedAndRemoteImportDeniedWithoutCommittingState()=runBlocking {
  val port=controlledAndroidPort(app);val f=OfficialRequestContextFixture()
  fun frame(case:String,book:Map<String,String> =emptyMap())=ScriptFrame(f.programs.getValue(case),f.library,JSONObject.quote("{}"),"{}","https://self-fixture.invalid/","自写甲","",emptyMap(),book,emptyMap(),emptyMap(),digest("scope-probe"),java.util.UUID.randomUUID().toString())
  val previous=mapOf("__lr_shared" to "{\"phase\":\"details\",\"privateBook\":\"自写甲\"}")
  assertEquals("details|自写甲|undefined|undefined|undefined",JSONTokener(port.evaluate(frame("shared-probe",previous)).valueJson).nextValue())
  assertEquals("||undefined|undefined|undefined",JSONTokener(port.evaluate(frame("shared-probe")).valueJson).nextValue())
  assertTrue(runCatching{port.evaluate(frame("shared-import-deny",previous))}.isFailure);assertEquals("details|自写甲|undefined|undefined|undefined",JSONTokener(port.evaluate(frame("shared-probe",previous)).valueJson).nextValue());port.close()
 }
}
