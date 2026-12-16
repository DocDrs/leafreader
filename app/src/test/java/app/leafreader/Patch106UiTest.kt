package app.leafreader

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.leafreader.data.*
import app.leafreader.offline.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real production Compose layout rendered with native Robolectric graphics and synthetic data, not a device capture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h760dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Patch106UiTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 @After fun restoreFrameworkFontScale(){org.robolectric.RuntimeEnvironment.setFontScale(1f)}
 private lateinit var vm:ReaderViewModel
 private lateinit var w:OfflineFixtures
 private lateinit var runtime:OfflineDownloads
 private lateinit var book:Book
 private var expectedFontScale=1f
 private fun setup(complete:Boolean=true,failed:Boolean=false,largeFont:Boolean=false) {
  expectedFontScale=if(largeFont)1.6f else 1f
  compose.runOnUiThread{org.robolectric.RuntimeEnvironment.setFontScale(expectedFontScale)}
  if(largeFont)compose.activityRule.scenario.recreate()
  val app=compose.activity.application;w=OfflineFixtures();val c=w.client();val owner=BookHubSource.ownerId(c);val vault=MemorySessionVault().apply{value=c.snapshot()};runtime=OfflineDownloads(app,w.network,vault,false)
  book=Book("public:1",if(largeFont)"很长的自写书名：沿着雨后的街道慢慢走，记住每一页的光与风" else "雨后的书页","栖页 · 自写资料","仅用于本机界面验证","",0,0xFF516D66,"EPUB",owner)
  val st=ReadingStore(app,owner);st.addToShelf(book);st.save(book.id,"kept",37)
  val cache=runtime.cache(owner);val m=w.manifest();cache.saveManifest(book.id,m,0)
  w.bytes().filterKeys{complete || it=="a"}.forEach{(id,raw)->cache.put(book.id,w.version,id,raw,0)}
  if(complete)assertTrue(cache.complete(book.id,m,0))
  w.network.online=false
  compose.runOnUiThread{
   vm=ReaderViewModel(app,connectionGate=BookHubConnectionGate(LoginOriginVerifier{},{BookHubClient(it,w)}),sessionVault=vault,offlineRuntime=runtime,linkBookHubShelf=false)
   if(failed){runtime.enqueue(owner,book);runtime.update(runtime.request(runtime.key(owner,book.id))!!,"FAILED","网络暂不可用，已保存内容保留")}
   compose.activity.setContent {
    MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xFFA94435),background=Color(0xFFF7F3EB),surface=Color(0xFFF7F3EB),onBackground=Color(0xFF2F302A),onSurface=Color(0xFF2F302A),surfaceContainer=Color(0xFFF0EAE0))){ReaderApp(vm)}
   }
  }
  compose.waitUntil(10000){!vm.ui.value.shelfLoading}
 }
 private fun open() {
  compose.openShelfDetails(book)
  compose.waitUntil(10000){compose.onAllNodesWithTag("download-status-${book.id}").fetchSemanticsNodes().any{!it.config.toString().contains("缓存状态…")}}
 }
 private fun back()=compose.onNodeWithTag("detail-back").performScrollTo().performClick()
 @Test fun completeBookDetailsKeepsCopyAndExactProgressWithoutRedownload() {
  setup();val position=vm.positionOf(book);val count=w.calls.size;open()
  compose.onNodeWithText(book.title).assertIsDisplayed()
  compose.onNodeWithTag("detail-summary").assertTextEquals(book.description)
  compose.onNodeWithTag("download-status-${book.id}").performScrollTo().assertTextEquals("完整缓存")
  compose.onNodeWithTag("download-book-${book.id}").assertDoesNotExist()
  compose.onNodeWithTag("verify-download-${book.id}").assertDoesNotExist()
  compose.onNodeWithTag("remove-book-${book.id}").assertDoesNotExist()
  assertEquals(count,w.calls.size);assertEquals(position,vm.positionOf(book));assertTrue(runtime.cache(book.sourceId).status(book.id,true).complete)
  back();compose.onNodeWithTag("book-details").assertDoesNotExist();assertNull(vm.ui.value.book)
 }
 @Test @Config(qualifiers="w320dp-h480dp-hdpi") fun smallLargeFontCanRetryAndClearButRemovalUsesBatch() {
  setup(complete=false,failed=true,largeFont=true);open()
  compose.onNodeWithTag("download-status-${book.id}").performScrollTo().assertTextEquals("下载失败")
  val request=runtime.request(runtime.key(book.sourceId,book.id))!!
  // A long title at large text size can place this control below the fold.
  // Scroll against its unmerged bounds, then require the visible, clickable button.
  compose.onNodeWithTag("download-book-${book.id}",useUnmergedTree=true).performScrollTo()
  compose.onNodeWithTag("download-book-${book.id}").assertIsDisplayed().assertTextContains("重试下载",substring=true).performClick()
  compose.onNodeWithTag("download-wifi").performScrollTo().assertIsSelected()
  compose.onNodeWithTag("download-metered").performScrollTo().assertIsDisplayed();compose.onNodeWithText("取消").performClick()
  assertEquals(request.nonce,runtime.request(request.key)!!.nonce)
  compose.onNodeWithTag("clear-download-${book.id}").performScrollTo().performClick();compose.onNodeWithText("取消").performClick();assertTrue(runtime.cache(book.sourceId).status(book.id).saved>0)
  compose.onNodeWithTag("clear-download-${book.id}").performScrollTo().performClick();compose.onNodeWithText("清除缓存与进度").performClick()
  compose.waitUntil(10000){runtime.cache(book.sourceId).status(book.id).saved==0};assertNull(vm.positionOf(book));assertTrue(vm.isOnShelf(book));assertEquals(0,w.calls.size)
  back();compose.startShelfManagement(vm,book.id)
  compose.onNodeWithTag("shelf-batch-remove").performClick();compose.onNodeWithText("取消").performClick();assertTrue(vm.isOnShelf(book));assertNull(vm.positionOf(book))
 }
 @Test fun systemBackAndVisibleBackKeepTheBookAndItsProgress() {
  setup();val position=vm.positionOf(book);open()
  compose.activityRule.scenario.onActivity{it.onBackPressedDispatcher.onBackPressed()}
  compose.onNodeWithTag("book-details").assertDoesNotExist()
  open();back();compose.onNodeWithTag("book-details").assertDoesNotExist()
  assertNull(vm.ui.value.book);assertEquals(position,vm.positionOf(book));assertTrue(vm.isOnShelf(book));assertEquals(0,w.calls.size)
 }
}
