package app.leafreader
import android.app.Application
import android.view.*
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.*
import app.leafreader.data.*
import app.leafreader.offline.*
import app.leafreader.reader.NativeReaderView
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual settings/import and ReaderApp entry. All responses are in-memory, self authored. */
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34],qualifiers="w360dp-h760dp-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfficialWebBookUiTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 private val f=FullEngineFixture();private var lease:AutoCloseable?=null;private lateinit var vm:ReaderViewModel
 private val network=object:ConnectionState{override val online get()=!f.offline;override val wifi get()=!f.offline}
 private fun replace(){if(lease==null)lease=LegadoRuntimeRegistry.install(f.androidPlugin(compose.activity.application));compose.activity.viewModelStore.clear();val app=compose.activity.application;val vault=MemorySessionVault();vm=ViewModelProvider(compose.activity,object:ViewModelProvider.Factory{@Suppress("UNCHECKED_CAST")override fun<T:ViewModel>create(c:Class<T>):T=ReaderViewModel(app,sessionVault=vault,offlineRuntime=OfflineDownloads(app,network,vault,false),automaticSourceDownloads=AutomaticSourceDownloads(app,network,false))as T})[ReaderViewModel::class.java];compose.activity.setContent{MaterialTheme{ReaderApp(vm)}}}
 private fun await(p:()->Boolean)=compose.waitUntil(30000){if(!compose.mainClock.autoAdvance)compose.mainClock.advanceTimeByFrame();compose.waitForIdle();p()}
 private fun reader(v:View):NativeReaderView?{if(v is NativeReaderView)return v;if(v is ViewGroup)for(i in 0 until v.childCount)reader(v.getChildAt(i))?.let{return it};return null}
 @After fun done(){compose.runOnUiThread{compose.activity.viewModelStore.clear()};lease?.close()}
 @Test fun settingsImportGplRulesFindAddNativePageAndOfflineReopenTheRegisteredPlan(){
  compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("settings-legado").performScrollTo().performClick();compose.onNodeWithTag("import-legado").performClick();compose.mainClock.autoAdvance=false;compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-json").performTextInput(f.rules.toString());compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-rights").performScrollTo().performClick();compose.mainClock.advanceTimeByFrame();compose.onNodeWithTag("legado-import-confirm").performClick();await{vm.ui.value.catalogLabel=="自写完整引擎源"};compose.mainClock.autoAdvance=true;assertTrue(f.requests.isEmpty());assertEquals(1,LegadoSources(compose.activity).all().size);assertEquals(f.definition.id,LegadoSources(compose.activity).all().single().id)
  compose.onNodeWithTag("find-search-input").performTextInput("中文 + 测试");compose.onNodeWithTag("find-search-input").performImeAction();await{!vm.ui.value.findLoading&&vm.ui.value.books.size==1};val b=vm.ui.value.books.first();compose.onNodeWithTag("add-shelf-${b.id}").performClick();compose.onNodeWithTag("tab-shelf").performClick();compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&(vm.ui.value.chapter!=null||vm.ui.value.error!=null)};assertNull(vm.ui.value.error);assertTrue(vm.ui.value.chapter!!.text.contains(f.text));assertTrue(vm.ui.value.chapter!!.text.contains("自写第二页"));compose.runOnIdle{reader(compose.activity.window.decorView)!!.turn(1)};await{vm.ui.value.offset>0};val saved=vm.positionOf(b)!!;compose.runOnIdle{vm.backToShelf()};val calls=f.requests.size;f.offline=true;compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&vm.ui.value.chapter!=null};assertNull(vm.ui.value.error);assertEquals(saved.offset,vm.ui.value.offset);assertEquals(saved.chapterId,vm.ui.value.chapter!!.id);assertEquals(calls,f.requests.size)
 }

 @Test fun nextChapterFailureReturnsReadablePageThenClearAndRemovalUseExistingAppTransactions(){
  lease=LegadoRuntimeRegistry.install(f.androidPlugin(compose.activity.application));LegadoSources(compose.activity).save(listOf(f.definition));compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.runOnIdle{vm.selectCatalog(f.definition.id)};compose.onNodeWithTag("tab-find").performClick()
  compose.onNodeWithTag("find-search-input").performTextInput("自写");compose.onNodeWithTag("find-search-input").performImeAction();await{!vm.ui.value.findLoading&&vm.ui.value.books.size==1};val b=vm.ui.value.books.single();compose.onNodeWithTag("add-shelf-${b.id}").performClick();compose.onNodeWithTag("tab-shelf").performClick();compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&vm.ui.value.chapter!=null};compose.runOnIdle{reader(compose.activity.window.decorView)!!.turn(1)};await{vm.ui.value.offset>0};val old=vm.positionOf(b)!!
  f.failPath="/c2";compose.runOnIdle{vm.boundary(1)};await{vm.ui.value.error!=null};assertEquals(old,vm.positionOf(b));compose.onNodeWithTag("return-readable-page").performClick();await{vm.ui.value.error==null};assertEquals(old.chapterId,vm.ui.value.chapter!!.id);assertEquals(old.offset,vm.ui.value.offset);assertTrue(vm.allowPageTurn())
  f.failStatus=401;compose.runOnIdle{vm.boundary(1)};await{vm.ui.value.error!=null};assertFalse(vm.ui.value.canReturnPage);compose.onNodeWithTag("return-readable-page").assertDoesNotExist();assertEquals(old,vm.positionOf(b))
  f.failPath=null;compose.runOnIdle{vm.retry()};await{!vm.ui.value.loading&&vm.ui.value.chapter?.id!=old.chapterId};assertNull(vm.ui.value.error);compose.runOnIdle{vm.backToShelf();vm.download(b,true)};await{!vm.downloadBusy(b)};assertTrue(kotlinx.coroutines.runBlocking{vm.inspectDownload(b).complete})
  compose.onNodeWithTag("shelf-book-${b.id}").performTouchInput{longClick()};compose.onNodeWithTag("clear-download-${b.id}").performClick();compose.onNodeWithText("清除缓存与进度").performClick();await{!vm.cleanupPending(b)&&b.key !in vm.ui.value.clearingBooks};assertNull(vm.positionOf(b));assertTrue(vm.isOnShelf(b));assertEquals(0,kotlinx.coroutines.runBlocking{vm.inspectDownload(b).saved})
  compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&vm.ui.value.chapter!=null};assertEquals(old.chapterId,vm.ui.value.chapter!!.id);compose.runOnIdle{vm.backToShelf()};compose.onNodeWithTag("shelf-book-${b.id}").performTouchInput{longClick()};compose.onNodeWithTag("remove-book-${b.id}").performClick();compose.onNodeWithText("移除").performClick();await{!vm.isOnShelf(b)&&!vm.cleanupPending(b)};assertNull(vm.positionOf(b));assertEquals(0,kotlinx.coroutines.runBlocking{vm.inspectDownload(b).saved});compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};assertFalse(vm.isOnShelf(b));assertNull(vm.positionOf(b))
 }
}
