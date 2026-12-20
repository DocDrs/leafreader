package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import app.leafreader.webbook.*
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class OfficialWebBookIntegrationTest {
 private val app get()=ApplicationProvider.getApplicationContext<Application>()
 @Test fun actualDefaultRegistryUsesOfficialDispatchStateLibraryPaginationAndColdOfflineCache()=runBlocking {
  val f=FullEngineFixture();val plugin=f.plugin();val lease=LegadoRuntimeRegistry.install(plugin)
  try {
   val report=LegadoRuntimeRegistry.review(f.rules.toString(),true);assertEquals(1,report.accepted.size);val d=report.accepted.single();assertEquals(f.definition.id,d.id);assertTrue(LegadoSources(app).save(listOf(d)))
   val source=LegadoRuntimeRegistry.create(app,LegadoSources(app).all().single());assertTrue(source is OfficialWebBookSource)
   val book=source.browse("中文 + 测试",null).items.single();assertEquals("自写完整引擎书",book.title);assertTrue(f.requests.first().contains("%2B"));val refs=source.chapters(book.id);assertEquals(listOf("第一章","第二章"),refs.map{it.title})
   val body=source.chapter(book.id,refs[0].id);assertTrue(body.text.contains(f.text));assertTrue(body.text.contains("自写规则库。"));assertTrue(body.text.contains("自写附录。"));assertTrue(body.text.contains("自写第二页。"));
   val expected=fullReference();assertEquals(expected.getString("bookName"),book.title);assertEquals(expected.getString("body"),body.text);assertEquals((0 until expected.getJSONArray("toc").length()).map{expected.getJSONArray("toc").getJSONObject(it).getString("title")},refs.map{it.title});
   val stateFile=java.io.File(app.noBackupFilesDir,"legado-webbook-experiment-v1/${d.id}/source-state.json");val state=JSONObject(stateFile.readText());assertEquals(expected.getJSONObject("sourceState").getString("catalog"),state.getString("catalog"));assertFalse(f.requests.any{it.endsWith("/c2")});assertTrue(f.requests.any{it.endsWith("/c1?part=2")})
   ReadingStore(app,d.id).save(book.id,body.id,137);source.download(book.id);assertTrue(source.status(book.id).complete)
   val before=f.requests.size;val scripts=f.script.calls;f.offline=true;val cold=LegadoRuntimeRegistry.create(app,LegadoSources(app).all().single());assertEquals(refs,cold.chapters(book.id));assertEquals(body,cold.chapter(book.id,body.id));assertEquals(137,ReadingStore(app,d.id).position(book.id)!!.offset);assertEquals(before,f.requests.size);assertEquals(scripts,f.script.calls)
  }finally{lease.close()}
 }
 @Test fun unknownCodeAndWrongScriptReplyAreRejectedWithoutPublishingOrChangingOldPosition()=runBlocking {
  val f=FullEngineFixture();var invoked=0;val d=f.definition;val source=OfficialWebBookSource(app,d,f.network,f.wire,object:ScriptPort{override fun evaluate(frame:ScriptFrame):ScriptReply{invoked++;error("MUST_NOT_RUN")}},emptySet(),setOf(digest(FullEnginePrograms.library)))
  ReadingStore(app,d.id).save("previous","previous-chapter",137);assertTrue(runCatching{source.browse("自写",null)}.isFailure);assertEquals(0,invoked);assertEquals(137,ReadingStore(app,d.id).position("previous")!!.offset)
  val wrong=OfficialWebBookSource(app,d,f.network,f.wire,object:ScriptPort{override fun evaluate(frame:ScriptFrame):ScriptReply{invoked++;return ScriptReply("[]",emptyMap(),emptyMap(),emptyMap(),emptyMap(),"wrong-source",frame.requestId,digest(frame.code),digest(frame.library.orEmpty()))}},FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)))
  assertTrue(runCatching{wrong.browse("自写",null)}.isFailure);assertEquals(1,invoked);assertEquals(137,ReadingStore(app,d.id).position("previous")!!.offset)
  assertTrue(LegadoRules.review(f.rules.toString(),true).accepted.isEmpty());assertTrue(LegadoRuntimeRegistry.review(f.rules.toString(),true).accepted.isEmpty())
  val altered=JSONObject(f.rules.toString()).put("loginUrl","https://forbidden.invalid/");val lease=LegadoRuntimeRegistry.install(f.plugin());try{assertTrue(LegadoRuntimeRegistry.review(altered.toString(),true).accepted.isEmpty())}finally{lease.close()}
 }
 @Test fun oversizedNestingCannotCommitWorkerStateOrEraseOldProgress()=runBlocking {
  val f=FullEngineFixture();val d=f.definition;ReadingStore(app,d.id).save("prior","chapter",137)
  val port=object:ScriptPort{override fun evaluate(frame:ScriptFrame)=ScriptReply("[".repeat(30)+"0"+"]".repeat(30),mapOf("catalog" to "must-not-commit"),emptyMap(),emptyMap(),mapOf("searchTag" to "must-not-commit"),frame.sourceId,frame.requestId,digest(frame.code),digest(frame.library.orEmpty()))}
  val source=OfficialWebBookSource(app,d,f.network,f.wire,port,FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)))
  assertTrue(runCatching{source.browse("自写",null)}.isFailure);assertFalse(java.io.File(app.noBackupFilesDir,"legado-webbook-experiment-v1/${d.id}/source-state.json").exists());assertEquals(137,ReadingStore(app,d.id).position("prior")!!.offset)
 }
 @Test fun realAnonymousHttpsSessionWorksAcrossOfficialFourStagesAndRemainsSourceSeparated()=runBlocking {
  val f=AnonymousSessionFixture()
  try {
   val definitions=listOf("A","B").map{slot->val j=f.rules(slot).put("_engine","official-webbook-experiment-v1");LegadoDefinition(ApprovedWebBookPlugin.canonical(j),true,anonymousSession=true)}
   val plugin=ApprovedWebBookPlugin(definitions.map{WebBookGrant(it,null,emptySet())},AlwaysOnline,{f.http(it)});val lease=LegadoRuntimeRegistry.install(plugin)
   try {
    for(d in definitions){val s=LegadoRuntimeRegistry.create(app,d);val b=s.browse("自写",null).items.single();val refs=s.chapters(b.id);val body=s.chapter(b.id,refs[0].id);assertTrue(body.text.contains(f.text));assertTrue(body.text.contains("自写会话后页"));s.download(b.id);assertTrue(s.status(b.id).complete)}
    assertTrue(f.calls.any{it.second.contains("sid=A")});assertTrue(f.calls.any{it.second.contains("sid=B")});assertFalse(f.calls.any{it.second.contains("sid=A")&&it.second.contains("sid=B")})
   }finally{lease.close()}
  }finally{f.close()}
 }
}
