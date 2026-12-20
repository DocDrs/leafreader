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
class DeclarativeStateUiTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 private val f=DeclarativeStateFixture();private lateinit var vm:ReaderViewModel
 private val network=object:ConnectionState{override val online get()=!f.offline;override val wifi get()=!f.offline}
 private fun replace(){compose.activity.viewModelStore.clear();val app=compose.activity.application;val vault=MemorySessionVault();vm=ViewModelProvider(compose.activity,object:ViewModelProvider.Factory{@Suppress("UNCHECKED_CAST")override fun<T:ViewModel>create(c:Class<T>):T=ReaderViewModel(app,sessionVault=vault,offlineRuntime=OfflineDownloads(app,network,vault,false),automaticSourceDownloads=AutomaticSourceDownloads(app,network,false),legadoFactory={d->LegadoSource(app,d,network,f.wire)})as T})[ReaderViewModel::class.java];compose.activity.setContent{MaterialTheme{ReaderApp(vm)}}}
 private fun await(p:()->Boolean)=compose.waitUntil(30000){if(!compose.mainClock.autoAdvance)compose.mainClock.advanceTimeByFrame();compose.waitForIdle();p()}
 private fun reader(v:View):NativeReaderView?{if(v is NativeReaderView)return v;if(v is ViewGroup)for(i in 0 until v.childCount)reader(v.getChildAt(i))?.let{return it};return null}
 @After fun done(){compose.runOnUiThread{compose.activity.viewModelStore.clear()}}
 @Test fun settingsPasteToStatefulSearchAddNativePagingAndOfflineResume(){
  compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("settings-legado").performScrollTo().performClick();compose.onNodeWithTag("import-legado").performClick();compose.mainClock.autoAdvance=false;compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-json").performTextInput(f.rules.toString());compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-rights").performScrollTo().performClick();compose.mainClock.advanceTimeByFrame();compose.onNodeWithTag("legado-import-confirm").performClick();await{vm.ui.value.catalogLabel=="自写状态源"};compose.mainClock.autoAdvance=true;assertTrue(f.calls.isEmpty());assertEquals(1,LegadoSources(compose.activity).all().size)
  compose.onNodeWithTag("find-search-input").performTextInput("中文 + 测试");compose.onNodeWithTag("find-search-input").performImeAction();await{!vm.ui.value.findLoading&&vm.ui.value.books.size==2};val b=vm.ui.value.books.first();compose.onNodeWithTag("add-shelf-${b.id}").performClick();compose.onNodeWithTag("tab-shelf").performClick();compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&(vm.ui.value.chapter!=null||vm.ui.value.error!=null)};assertNull(vm.ui.value.error);assertTrue(vm.ui.value.chapter!!.text.startsWith("一: "));assertTrue(vm.ui.value.chapter!!.text.contains("自写第二分页"));compose.runOnIdle{reader(compose.activity.window.decorView)!!.turn(1)};await{vm.ui.value.offset>0};val saved=vm.positionOf(b)!!;compose.runOnIdle{vm.backToShelf()};val calls=f.calls.size;f.offline=true;compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("shelf-book-${b.id}").performClick();await{!vm.ui.value.loading&&vm.ui.value.chapter!=null};assertNull(vm.ui.value.error);assertEquals(saved.offset,vm.ui.value.offset);assertEquals(saved.chapterId,vm.ui.value.chapter!!.id);assertEquals(calls,f.calls.size)
 }
}
