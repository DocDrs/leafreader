package app.leafreader
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import kotlinx.coroutines.CancellationException
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class WebBookCacheTransactionsTest {
 private val root get()=File(ApplicationProvider.getApplicationContext<Application>().noBackupFilesDir,"self-journal").apply{mkdirs()}
 @Before fun fresh(){root.deleteRecursively();root.mkdirs()}
 private val hash="a".repeat(64)
 private fun journal(root:File,rows:List<Pair<String,String>>,already:Set<Int> = emptySet()) {
  val dir=File(root,".stage-transaction-v1").apply{mkdirs()};val a=JSONArray()
  rows.forEachIndexed{i,(target,text)->a.put(JSONObject().put("target",target).put("part","$i").put("sha256",digest(text)));if(i in already)File(root,target).apply{parentFile!!.mkdirs();writeText(text)}else File(dir,"$i").writeText(text)}
  File(root,".stage-commit-v1.json").writeText(JSONObject().put("book","lg:$hash").put("epoch",1).put("files",a).toString())
 }
 @Test fun cancellationBeforeCommitLeavesEveryOldFileUntouched(){val r=root;val a=File(r,"$hash/book.json").apply{parentFile!!.mkdirs();writeText("old-book")};val b=File(r,"source-state.json").apply{writeText("old-source")};var calls=0;assertTrue(runCatching{WebBookCacheTransactions(r).publish(linkedMapOf(a to "new-book",b to "new-source"),"lg:$hash",1){if(++calls==2)throw CancellationException()}}.exceptionOrNull() is CancellationException);assertEquals("old-book",a.readText());assertEquals("old-source",b.readText());assertFalse(File(r,".stage-commit-v1.json").exists())}
 @Test fun restartReplaysCommittedPartialRenamesBeforeAnyCacheReader(){val r=root;journal(r,listOf("$hash/book.json" to "new-book","$hash/toc.json" to "new-toc","source-state.json" to "new-source"),setOf(0));WebBookCacheTransactions(r).recover{book,epoch->book=="lg:$hash"&&epoch==1L};assertEquals("new-book",File(r,"$hash/book.json").readText());assertEquals("new-toc",File(r,"$hash/toc.json").readText());assertEquals("new-source",File(r,"source-state.json").readText());assertFalse(File(r,".stage-commit-v1.json").exists())}
 @Test fun clearEpochDiscardsUnpublishedCommittedWork(){val r=root;val original=File(r,"$hash/book.json").apply{parentFile!!.mkdirs();writeText("kept")};journal(r,listOf("$hash/book.json" to "must-not-return"));WebBookCacheTransactions(r).recover{_,_->false};assertEquals("kept",original.readText());assertFalse(File(r,".stage-commit-v1.json").exists());assertFalse(File(r,".stage-transaction-v1").exists())}
 @Test fun invalidTargetAndCorruptPartAreRefusedWithoutWritingOtherFiles(){val r=root;val sentinel=File(r.parentFile,"own-nonsecret-sentinel").apply{writeText("unchanged")};journal(r,listOf("../own-nonsecret-sentinel" to "wrong"));assertTrue(runCatching{WebBookCacheTransactions(r).recover{_,_->true}}.isFailure);assertEquals("unchanged",sentinel.readText());File(r,".stage-commit-v1.json").delete();File(r,".stage-transaction-v1").deleteRecursively();journal(r,listOf("$hash/book.json" to "expected"));File(r,".stage-transaction-v1/0").writeText("corrupt");assertTrue(runCatching{WebBookCacheTransactions(r).recover{_,_->true}}.isFailure);assertFalse(File(r,"$hash/book.json").exists())}
}
