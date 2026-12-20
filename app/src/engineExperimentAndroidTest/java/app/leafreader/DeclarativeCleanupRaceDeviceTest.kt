package app.leafreader

import android.app.Application
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.isolated.AndroidWebBookRuntime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeclarativeCleanupRaceDeviceTest {
 private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
 private val fixture = app.getSharedPreferences("cleanup-race-fixture",0)
 private class Gate {
  val waiting=CompletableDeferred<Unit>()
  val release=CompletableDeferred<Unit>()
  val delivered=CompletableDeferred<Unit>()
 }
 private data class Entry(val source:OfficialWebBookSource,val book:Book,val stored:ReadingStore,val first:String,val second:String)
 private fun source(key:String,online:Boolean,gate:Gate=Gate()):OfficialWebBookSource {
  val raw=JSONObject("""{"bookSourceName":"Race $key","bookSourceUrl":"https://race.example.invalid/#$key",
   "searchUrl":"/search?q={{key}}","ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
   "ruleBookInfo":{"name":"h1@text","tocUrl":"a.toc@href"},
   "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href"},
   "ruleContent":{"content":"#body@html","nextContentUrl":"a.next@href","replaceRegex":"##DROP1\\nDROP2\\n"}}""")
  val d=LegadoRules.review(raw.toString(),true).accepted.single()
  assertTrue(DeclarativeWebBookPreview.eligible(d))
  val transport=WireTransport { uri,method,_,body,_ ->
   check(online){"No requests permitted after process restart"}
   assertEquals("race.example.invalid",uri.host)
   assertEquals("GET",method);assertNull(body)
   val html=when(uri.rawPath){
    "/search" -> "<div class=row><a href='/book'>Shared Title</a></div>"
    "/book" -> "<h1>Shared Title</h1><a class=toc href='/toc'>Contents</a>"
    "/toc" -> "<a class=chapter href='/first'>First</a><a class=chapter href='/second'>Second</a>"
    "/first" -> "<div id=body>$key first chapter</div>"
    "/second" -> "<div id=body>$key second<br>DROP1</div><a class=next href='/second-page-2'>More</a>"
    "/second-page-2" -> withContext(NonCancellable) {
     gate.waiting.complete(Unit)
     withTimeout(12000){gate.release.await()}
     gate.delivered.complete(Unit)
     "<div id=body>DROP2<br>$key final page</div>"
    }
    else -> error("Unexpected fixture request: ${uri.rawPath}")
   }
   WireResponse(200,html.toByteArray(),"text/html; charset=utf-8",uri.toString())
  }
  return OfficialWebBookSource(app,d,object:ConnectionState{override val online=online; override val wifi=online},transport,
   anonymousGetOnly=true,boundedChapterCleanup=true,engineFactory={rules,requests->
    AndroidWebBookRuntime(app,rules,requests,officialRequests=false,allowCompiledPrograms=false)
   })
 }
 private suspend fun seed(source:OfficialWebBookSource):Entry {
  val book=source.browse("Shared",null).items.single()
  val chapters=source.chapters(book.id)
  val store=ReadingStore(app,source.id)
  assertTrue(store.addToShelf(book))
  return Entry(source,book,store,chapters[0].id,chapters[1].id)
 }
 private suspend fun vm(vararg sources:OfficialWebBookSource) = withContext(Dispatchers.Main) {
  ReaderViewModel(app,independentSources=sources.toList(),linkBookHubShelf=false)
 }
 private suspend fun read(vm:ReaderViewModel,book:Book,chapter:String?=null) {
  withContext(Dispatchers.Main){vm.open(book,chapter)}
  val s=withTimeout(10000){vm.ui.first { !it.loading && it.book?.key==book.key }}
  assertNull(s.error);assertNotNull(s.chapter)
 }
 private suspend fun savePosition(vm:ReaderViewModel,e:Entry,offset:Int) {
  withContext(Dispatchers.Main){vm.position(offset)}
  e.stored.preserveRecovery(e.book.id)
  assertEquals(offset,e.stored.position(e.book.id)?.offset)
  assertEquals(offset,e.stored.preservedPosition(e.book.id)?.offset)
 }
 @Test fun raceOnBothActions()=runBlocking<Unit> {
  val b=seed(source("control",true))
  val g1=Gate();val g2=Gate();val g3=Gate().apply{release.complete(Unit)}
  val clear=seed(source("clear",true,g1));val remove=seed(source("remove",true,g2));val keep=seed(source("keep",true,g3))
  assertEquals(1,listOf(b,clear,remove,keep).map {it.book.id}.toSet().size)
  assertEquals(4,listOf(b,clear,remove,keep).map {it.book.key}.toSet().size)
  val vm=vm(b.source,clear.source,remove.source,keep.source)
  read(vm,b.book,b.first);savePosition(vm,b,5)
  read(vm,keep.book,keep.second);savePosition(vm,keep,4)
  val chapter=vm.ui.value.chapter!!.text
  assertTrue(chapter.contains("keep final page"));assertFalse(chapter.contains("DROP"))
  for((action,e,g) in listOf(Triple("clear",clear,g1),Triple("remove",remove,g2))){
   read(vm,e.book,e.first);savePosition(vm,e,3)
   try {
    withContext(Dispatchers.Main){vm.jump(e.second)}
    withTimeout(10000){g.waiting.await()}
    withContext(Dispatchers.Main) {
     if(action=="clear")vm.clearDownload(e.book) else vm.removeFromShelf(setOf(e.book.key),vm.ui.value.connectionRevision)
     assertNull(vm.ui.value.book)
    }
    assertNull(e.stored.position(e.book.id));assertNull(e.stored.preservedPosition(e.book.id))
    g.release.complete(Unit)
    withTimeout(10000){g.delivered.await()}
    withTimeout(12000){vm.ui.first { e.book.key !in it.clearingBooks }}
    assertFalse(e.stored.cleanupPending(e.book.id))
    assertEquals(0,e.source.status(e.book.id).saved)
   } finally {g.release.complete(Unit)}
  }
  val edit=fixture.edit()
  listOf("control" to b,"clear" to clear,"remove" to remove,"keep" to keep).forEach{(key,e)->
   edit.putString("$key.id",e.book.id).putString("$key.first",e.first).putString("$key.second",e.second)
  }
  assertTrue(edit.putInt("seedPid",android.os.Process.myPid()).commit())
  Log.i("LeafCleanupRace","RACE_LATE_RESPONSE_PASS actions=clear,remove")
 }
 @Test fun verifyColdOffline()=runBlocking<Unit> {
  val seedPid=fixture.getInt("seedPid",0)
  assertTrue(seedPid!=0 && seedPid!=android.os.Process.myPid())
  val sources=listOf("control","clear","remove","keep").associateWith{source(it,false)}
  val vm=vm(*sources.values.toTypedArray())
  val shelf=vm.ui.value.shelfBooks
  for((key,s) in sources) {
   val id=fixture.getString("$key.id",null)!!
   val store=ReadingStore(app,s.id)
   val row=shelf.singleOrNull{it.sourceId==s.id && it.id==id}
   if(key=="remove")assertNull(row) else assertNotNull(row)
   assertFalse(store.cleanupPending(id))
   if(key=="clear" || key=="remove") {
    assertNull(store.position(id));assertNull(store.preservedPosition(id))
    assertEquals(0,s.status(id).saved)
   }else{
    val chapterId=fixture.getString("$key.${if(key=="keep")"second"else"first"}",null)!!
    val offset=if(key=="keep")4 else 5
    assertEquals(chapterId,store.position(id)?.chapterId);assertEquals(offset,store.preservedPosition(id)?.offset)
    assertEquals(1,s.status(id).saved)
    read(vm,row!!)
    assertEquals(chapterId,vm.ui.value.chapter?.id);assertEquals(offset,vm.ui.value.offset)
    val body=vm.ui.value.chapter!!.text
    assertTrue(body.contains(if(key=="keep")"keep final page" else "control first chapter"));assertFalse(body.contains("DROP"))
   }
  }
  Log.i("LeafCleanupRace","RACE_COLD_PASS clearRowKept=true removeRowAbsent=true bothAnchorsCleared=true controlIntact=true ordinaryResume=true")
 }
}
