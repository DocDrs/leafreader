package app.leafreader
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class UpgradePreservationDeviceTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 @Test fun frozenShelfPositionSourceSettingsAndOfflineCopySurvive() {
  val app=compose.activity.application
  check(app.packageName=="app.leafreader" && app is DeclarativeWebBookPreviewApplication)
  check(app.packageManager.getPackageInfo(app.packageName,0).longVersionCode==1200L)
  val expected=JSONObject(app.filesDir.resolve("upgrade-expected.json").readText())
  val store=ReadingStore(app,GutenbergSource.SOURCE)
  val book=store.peekShelf().single()
  assertEquals("pg:1",book.id)
  val pos=requireNotNull(store.position(book.id))
  assertEquals(137,pos.offset)
  assertEquals(expected.getString("chapter"),pos.chapterId)
  val settings=ReadingStore(app,"layout-global-v1").settings()
  assertEquals(24f,settings.fontSp,.001f);assertEquals(1.8f,settings.lineSpacing,.001f);assertEquals(3,settings.palette)
  val vm=compose.runOnIdle{ViewModelProvider(compose.activity)[ReaderViewModel::class.java]}
  val legado=LegadoSources(app).all().single()
  assertEquals(expected.getString("source"),legado.id)
  assertTrue(vm.publicSources().any{it.id==legado.id && it is LegadoSource})
  val expectedFiles=expected.getJSONObject("artifacts")
  val actual=UpgradeFileHashes.snapshot(app.noBackupFilesDir.resolve(GutenbergSource.SOURCE))
  assertTrue(expectedFiles.length()>0)
  expectedFiles.keys().forEach{assertEquals(it,expectedFiles.getString(it),actual[it])}
  val offline=object:ConnectionState{override val online=false;override val wifi=false}
  val source=GutenbergSource(app,WireTransport{_,_,_,_,_->error("unexpected network")},offline,false)
  try {runBlocking{
   assertTrue(source.status(book.id).complete)
   assertEquals(expected.getString("body"),digest(source.chapter(book.id,pos.chapterId).text))
  }} finally {source.close()}
  val shelf=compose.onNodeWithText(book.title)
  compose.waitUntil(20_000){compose.onAllNodesWithText(book.title).fetchSemanticsNodes().isNotEmpty()}
  shelf.performClick()
  compose.waitUntil(30_000){vm.ui.value.chapter!=null||vm.ui.value.error!=null}
  assertNull(vm.ui.value.error)
  assertEquals(pos.chapterId,vm.ui.value.chapter?.id)
  assertEquals(expected.getString("body"),digest(requireNotNull(vm.ui.value.chapter).text))
  compose.onNodeWithTag("native-reader").assertIsDisplayed()
  android.util.Log.i("LeafUpgrade","UPGRADE_DATA_PASS chapterOffset=137 offlineFiles="+expectedFiles.length())
 }
}
internal object UpgradeFileHashes {
 fun snapshot(parent:java.io.File):Map<String,String> =
  parent.walkTopDown().filter{it.isFile}.associate{file->
   file.relativeTo(parent).invariantSeparatorsPath to java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}
  }
}