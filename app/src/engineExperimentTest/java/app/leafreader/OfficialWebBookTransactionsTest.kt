package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import app.leafreader.webbook.isolated.ResourceChunks
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class OfficialWebBookTransactionsTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 private fun source(f:FullEngineFixture,wire:WireTransport=f.wire)=OfficialWebBookSource(app,f.definition,f.network,wire,controlledAndroidPort(app),FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)),engineFactory={raw,requests->controlledFullRuntime(app,raw,requests)})
 @Test fun anotherInstanceClearFencesDelayedDownloadAndColdRestartDoesNotResurrectFiles()=runBlocking {
  val f=FullEngineFixture();val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();var hold=true
  val delayed=WireTransport{u,m,h,b,n->if(u.path=="/c2"&&hold){entered.complete(Unit);withContext(NonCancellable){release.await()}};f.wire.execute(u,m,h,b,n)}
  val a=source(f,delayed);val book=a.browse("自写",null).items.single();val refs=a.chapters(book.id);a.chapter(book.id,refs[0].id);ReadingStore(app,a.id).save(book.id,refs[0].id,137)
  val other=FullEngineFixture().also{it.rules.put("bookSourceName","另一身份")};val otherSource=source(other);val ob=otherSource.browse("自写",null).items.single();otherSource.download(ob.id);assertEquals(book.id,ob.id)
  val job=async(Dispatchers.IO){runCatching{a.download(book.id)}.exceptionOrNull()};withTimeout(10000){entered.await()};val b=source(f);val clear=async(Dispatchers.IO){b.clear(book.id)}
  withTimeout(5000){while(app.getSharedPreferences("webbook-cache-${a.id}",0).getLong("epoch:${book.id}",0)==0L)delay(10)}
  release.complete(Unit);assertTrue(job.await() is CancellationException);clear.await();a.close();b.close()
  val cold=source(f);assertEquals(0,cold.status(book.id).saved);assertFalse(cold.status(book.id).complete);assertEquals(137,ReadingStore(app,cold.id).position(book.id)!!.offset);assertTrue(otherSource.status(ob.id).complete)
  hold=false;cold.download(book.id);assertTrue(cold.status(book.id).complete);val count=f.requests.size;f.offline=true;assertTrue(cold.chapter(book.id,refs[0].id).text.contains(f.text));assertEquals(count,f.requests.size);cold.close();otherSource.close()
 }
 @Test fun automaticQueueReconstructsRegisteredEngineAndCancellationPreservesPartialReadableChapter()=runBlocking {
  val f=FullEngineFixture();val plugin=ApprovedWebBookPlugin(listOf(WebBookGrant(f.definition,null,FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)),engineFactory={raw,requests->controlledFullRuntime(app,raw,requests)})),f.network,{f.wire});val lease=LegadoRuntimeRegistry.install(plugin)
  try{LegadoSources(app).save(listOf(f.definition));val source=source(f);val book=source.browse("自写",null).items.single();ReadingStore(app,source.id).addToShelf(book);GlobalDownloadPreferences(app).set(true)
   val queue=AutomaticSourceDownloads(app,f.network,false);assertTrue(queue.enqueue(source,book));val persisted=queue.request(source.id,book.id)!!
   val rebuilt=AutomaticSourceDownloads(app,f.network,false);assertTrue(rebuilt.provider(source.id) is OfficialWebBookSource);assertFalse(rebuilt.execute(persisted));assertTrue(rebuilt.provider(source.id)!!.status(book.id).complete);assertEquals("COMPLETE",rebuilt.request(source.id,book.id)!!.state)
   val size=GlobalOfflineUsage.bytes(GlobalOfflineUsage.roots(app));assertTrue(size>0);val refs=source.chapters(book.id);val calls=f.requests.size;f.offline=true;assertTrue(source.chapter(book.id,refs[0].id).text.contains(f.text));assertEquals(calls,f.requests.size)
  }finally{lease.close()}
 }
 @Test fun policyChangeStopsAtRequestBoundaryWithoutPublishingCompleteAndExplicitRetryResumes()=runBlocking {
  val f=FullEngineFixture();var permitted=true;val wire=WireTransport{u,m,h,b,n->val r=f.wire.execute(u,m,h,b,n);if(u.path=="/c2")permitted=false;r};val s=source(f,wire);val book=s.browse("自写",null).items.single();val refs=s.chapters(book.id);s.chapter(book.id,refs[0].id)
  assertTrue(runCatching{withContext(DownloadIntentGuard{permitted}){s.download(book.id,true)}}.exceptionOrNull() is DownloadStopped);assertFalse(s.status(book.id).complete);assertEquals("可离线读",s.chapterStatus(book.id,refs[0].id));assertEquals("未缓存",s.chapterStatus(book.id,refs[1].id));ReadingStore(app,s.id).save(book.id,refs[0].id,137)
  val retry=source(f);retry.download(book.id);assertTrue(retry.status(book.id).complete);assertEquals(137,ReadingStore(app,s.id).position(book.id)!!.offset);s.close();retry.close()
 }
 @Test fun chapterPostOptionsAndQueryOnlySecondPagePreserveNativeIdsAndOfflineText()=runBlocking {
  val f=FullEngineFixture();val opts=JSONObject().put("method","POST").put("body","chapter=1").toString();val methods=mutableListOf<String>()
  val wire=WireTransport{u,m,h,b,_->methods+=m;val body=when(u.path){"/toc"->JSONObject().put("chapters",JSONArray().put(JSONObject().put("title","第一章").put("url","/c1, $opts")).put(JSONObject().put("title","第二章").put("url","/c2"))).toString();"/c1"->{assertEquals("POST",m);assertEquals("chapter=1",b!!.toString(Charsets.UTF_8));val text=if(u.rawQuery=="part=2")"自写后页。"else f.text;JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(text.toByteArray())).put("part",if(u.rawQuery=="part=2")2 else 1).put("next",if(u.rawQuery=="part=2")"/c2"else"?part=2,$opts").toString()};else->f.reply(u.path,u.rawQuery)};WireResponse(200,body.toByteArray(),"text/html; charset=utf-8")}
  val s=source(f,wire);val b=s.browse("中文 +",null).items.single();val refs=s.chapters(b.id);val text=s.chapter(b.id,refs.first().id).text;assertTrue(text.contains("自写后页。"));assertEquals(2,methods.count{it=="POST"});s.download(b.id);f.offline=true;val cold=source(f);assertEquals(refs,cold.chapters(b.id));assertEquals(text,cold.chapter(b.id,refs.first().id).text);assertTrue(cold.status(b.id).complete);s.close();cold.close()
 }

 @Test fun androidKernelChainUsesRealControlledHttpsAnonymousCookiesWithoutCrossSourceSession()=runBlocking {
  val f=FullEngineFixture();val server=okhttp3.mockwebserver.MockWebServer();val cert=okhttp3.tls.HeldCertificate.Builder().addSubjectAlternativeName("localhost").build();val tls=okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(cert).build();val trust=okhttp3.tls.HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build();server.useHttps(tls.sslSocketFactory(),false);server.start();val seen=java.util.concurrent.CopyOnWriteArrayList<String>()
  server.dispatcher=object:okhttp3.mockwebserver.Dispatcher(){override fun dispatch(r:okhttp3.mockwebserver.RecordedRequest):okhttp3.mockwebserver.MockResponse {
   assertNull(r.getHeader("Authorization"));val path=r.requestUrl!!.encodedPath;val cookie=r.getHeader("Cookie").orEmpty();seen+=cookie
   fun ok()=okhttp3.mockwebserver.MockResponse().setBody(f.reply(path,r.requestUrl!!.encodedQuery)).setHeader("Content-Type","text/html; charset=utf-8")
   if(path=="/search"){assertEquals("",cookie);return ok().setHeader("Set-Cookie","sid="+r.requestUrl!!.queryParameter("slot")+"; Secure; Path=/; HttpOnly")}
   if(!cookie.contains("sid=A")&&!cookie.contains("sid=B"))return okhttp3.mockwebserver.MockResponse().setResponseCode(401)
   return ok()
  }}
  val all=mutableListOf<IndependentBookSource>()
  try {
   for(slot in listOf("A","B")){val raw=JSONObject(f.rules.toString()).put("bookSourceName","自写 TLS $slot").put("bookSourceUrl",server.url("/").toString()+"#"+slot).put("searchUrl","/search?slot=$slot&q={{key}}&page={{page}}")
    val d=LegadoDefinition(ApprovedWebBookPlugin.canonical(raw),true,anonymousSession=true);val wire=LegadoHttp(CatalogOrigin(d.origin),true,true,d.id,trust.sslSocketFactory()to trust.trustManager);val source=OfficialWebBookSource(app,d,f.network,wire,controlledAndroidPort(app),FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)),engineFactory={raw,requests->controlledFullRuntime(app,raw,requests)});all+=source;val b=source.browse("中文 +",null).items.single();source.download(b.id);assertTrue(source.status(b.id).complete);val refs=source.chapters(b.id);assertTrue(source.chapter(b.id,refs[0].id).text.contains("自写第二页"))
   }
   assertTrue(seen.any{it.contains("sid=A")});assertTrue(seen.any{it.contains("sid=B")});assertFalse(seen.any{it.contains("sid=A")&&it.contains("sid=B")})
  }finally{all.forEach{it.close()};server.shutdown()}
 }

 @Test fun androidKernelFullDispatchMatchesIndependentOfficialGolden()=runBlocking {
  val f=FullEngineFixture();val s=source(f);try{val b=s.browse("中文 +",null).items.single();val refs=s.chapters(b.id);val body=s.chapter(b.id,refs[0].id);val expected=fullReference();assertEquals(expected.getString("bookName"),b.title);assertEquals(expected.getString("body"),body.text);val savedToc=JSONObject(java.io.File(app.noBackupFilesDir,"legado-webbook-experiment-v1/${s.id}/${b.id.substringAfter(':')}/toc.json").readText()).getString("data");assertEquals("2",JSONObject(JSONArray(savedToc).getJSONObject(0).getString("model")).getJSONObject("variableMap").getString("part"));assertEquals((0 until expected.getJSONArray("toc").length()).map{expected.getJSONArray("toc").getJSONObject(it).getString("title")},refs.map{it.title});assertFalse(f.requests.any{java.net.URI(it).path=="/c2"})}finally{s.close()}
 }
 @Test fun cancelledPersistedQueueCannotPublishCompleteAfterClearAndManualRequeueWorks()=runBlocking {
  val f=FullEngineFixture();val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();var hold=true;val delayed=WireTransport{u,m,h,b,n->if(u.path=="/c2"&&hold){entered.complete(Unit);withContext(NonCancellable){release.await()}};f.wire.execute(u,m,h,b,n)}
  val s=source(f,delayed);val book=s.browse("自写",null).items.single();ReadingStore(app,s.id).addToShelf(book);GlobalDownloadPreferences(app).set(true);val queue=AutomaticSourceDownloads(app,f.network,false);assertTrue(queue.enqueue(s,book));val request=queue.request(s.id,book.id)!!;val work=async(Dispatchers.IO){runCatching{queue.execute(request)}};withTimeout(15000){entered.await()};queue.cancel(s.id,book.id);val clear=async(Dispatchers.IO){source(f).clear(book.id)};withTimeout(5000){while(app.getSharedPreferences("webbook-cache-${s.id}",0).getLong("epoch:${book.id}",0)==0L)delay(10)};release.complete(Unit);assertTrue(runCatching{work.await()}.isFailure);clear.await();assertEquals("CANCELLED",queue.request(s.id,book.id)!!.state);assertFalse(source(f).status(book.id).complete);hold=false;val fresh=source(f);assertTrue(queue.enqueue(fresh,book));assertFalse(queue.execute(queue.request(fresh.id,book.id)!!));assertEquals("COMPLETE",queue.request(s.id,book.id)!!.state);assertTrue(fresh.status(book.id).complete);s.close();fresh.close()
 }

 @Test fun wholeEngineLargeNetworkCallbackIsChunkedAndOfflineBodySurvives(){runBlocking {
  val f=FullEngineFixture();val text="自".repeat(100000);val seen=mutableListOf<FullEngineLoopback>();val wire=WireTransport{u,m,h,b,n->if(u.path=="/c2")WireResponse(200,JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(text.toByteArray())).put("part",1).put("next","").toString().toByteArray(),"application/json")else f.wire.execute(u,m,h,b,n)}
  val source=OfficialWebBookSource(app,f.definition,f.network,wire,null,emptySet(),emptySet(),engineFactory={raw,requests->controlledFullRuntime(app,raw,requests,seen)});val book=source.browse("自写",null).items.single();val refs=source.chapters(book.id);source.chapter(book.id,refs[0].id);ReadingStore(app,source.id).save(book.id,refs[0].id,137)
  seen.single().corruptCallback=true;assertTrue(runCatching{source.chapter(book.id,refs[1].id)}.isFailure);assertEquals(1,source.status(book.id).saved);assertEquals(137,ReadingStore(app,source.id).position(book.id)!!.offset);assertTrue(source.chapter(book.id,refs[0].id).text.contains(f.text));seen.single().corruptCallback=false
  val body=source.chapter(book.id,refs[1].id);assertTrue(body.text.startsWith(text));assertTrue(seen.single().callbackBlocks>50);assertTrue(seen.single().maxWire<=49152);val runs=seen.single().runs;val calls=f.requests.size;f.offline=true;val cold=this@OfficialWebBookTransactionsTest.source(f);assertEquals(body,cold.chapter(book.id,refs[1].id));assertEquals(runs,seen.single().runs);assertEquals(calls,f.requests.size);source.close();cold.close()
 }}
 @Test fun persistedCleanupIntentIsReplayedBeforeColdSourceCanReadItsOldCopy()=runBlocking {
  val f=FullEngineFixture();val s=source(f);val book=s.browse("自写",null).items.single();s.download(book.id);assertTrue(s.status(book.id).complete);ReadingStore(app,s.id).save(book.id,s.chapters(book.id)[0].id,137)
  val prefs=app.getSharedPreferences("webbook-cache-${s.id}",0);prefs.edit().putLong("epoch:${book.id}",1).putBoolean("clearing:${book.id}",true).commit();s.close();val cold=source(f);assertEquals(0,cold.status(book.id).saved);assertFalse(prefs.getBoolean("clearing:${book.id}",false));assertEquals(137,ReadingStore(app,s.id).position(book.id)!!.offset);cold.download(book.id);assertTrue(cold.status(book.id).complete);cold.close()
 }

 @Test fun callbackTimeoutIsNetworkFailureAndKeepsCachedPageAndPosition()=runBlocking {
  val f=FullEngineFixture();val wire=WireTransport{u,m,h,b,n->if(u.path=="/c2")withTimeout(1){delay(100)};f.wire.execute(u,m,h,b,n)};val s=source(f,wire);val book=s.browse("自写",null).items.single();val refs=s.chapters(book.id);val good=s.chapter(book.id,refs[0].id);ReadingStore(app,s.id).save(book.id,refs[0].id,137);val error=runCatching{s.chapter(book.id,refs[1].id)}.exceptionOrNull();assertTrue(error is SourceProblem&&error.kind==FailureKind.NETWORK&&error.diagnostic=="LW_TIMEOUT");assertEquals(good,s.chapter(book.id,refs[0].id));assertEquals(137,ReadingStore(app,s.id).position(book.id)!!.offset);s.close()
 }
 @Test fun cancellationWhileLargeCallbackIsTransferredCannotPublishStateAndExplicitRetryRecovers()=runBlocking {
  val f=FullEngineFixture();val text="x".repeat(180000);val seen=mutableListOf<FullEngineLoopback>();val wire=WireTransport{u,m,h,b,n->if(u.path=="/c2")WireResponse(200,JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(text.toByteArray())).put("part",1).put("next","").toString().toByteArray(),"application/json")else f.wire.execute(u,m,h,b,n)}
  val s=OfficialWebBookSource(app,f.definition,f.network,wire,null,emptySet(),emptySet(),engineFactory={raw,requests->controlledFullRuntime(app,raw,requests,seen)});val book=s.browse("自写",null).items.single();val refs=s.chapters(book.id);val previous=s.chapter(book.id,refs[0].id);ReadingStore(app,s.id).save(book.id,refs[0].id,137);val entered=CompletableDeferred<Unit>();seen.single().callbackIntercept={j->if(j.optInt("resourceOp")==ResourceChunks.CHUNK){entered.complete(Unit);awaitCancellation()}}
  val pending=launch(Dispatchers.IO){s.chapter(book.id,refs[1].id)};withTimeout(10000){entered.await()};withTimeout(10000){pending.cancelAndJoin()};assertEquals(previous,s.chapter(book.id,refs[0].id));assertEquals(1,s.status(book.id).saved);assertEquals(137,ReadingStore(app,s.id).position(book.id)!!.offset);seen.single().callbackIntercept={_ ->};assertTrue(s.chapter(book.id,refs[1].id).text.startsWith(text));s.close()
 }
}
