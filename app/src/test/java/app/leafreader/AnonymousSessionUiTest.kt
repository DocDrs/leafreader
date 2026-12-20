package app.leafreader
import android.view.*
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.*
import app.leafreader.data.*
import app.leafreader.offline.*
import app.leafreader.reader.NativeReaderView
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34],qualifiers="w360dp-h760dp-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnonymousSessionUiTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 private lateinit var f:AnonymousSessionFixture;private lateinit var vm:ReaderViewModel;private lateinit var source:LegadoSource;private var online=true
 private val network=object:ConnectionState{override val online get()=this@AnonymousSessionUiTest.online;override val wifi get()=online}
 private fun replace(){compose.activity.viewModelStore.clear();val app=compose.activity.application;val vault=MemorySessionVault();vm=ViewModelProvider(compose.activity,object:ViewModelProvider.Factory{@Suppress("UNCHECKED_CAST")override fun<T:ViewModel>create(c:Class<T>):T=ReaderViewModel(app,sessionVault=vault,offlineRuntime=OfflineDownloads(app,network,vault,false),automaticSourceDownloads=AutomaticSourceDownloads(app,network,false),legadoFactory={d->LegadoSource(app,d,network,f.http(d)).also{source=it}})as T})[ReaderViewModel::class.java];compose.activity.setContent{MaterialTheme{ReaderApp(vm)}}}
 private fun await(p:()->Boolean)=compose.waitUntil(45000){if(!compose.mainClock.autoAdvance)compose.mainClock.advanceTimeByFrame();compose.waitForIdle();p()}
 private fun reader(v:View):NativeReaderView?{if(v is NativeReaderView)return v;if(v is ViewGroup)for(i in 0 until v.childCount)reader(v.getChildAt(i))?.let{return it};return null}
 @After fun done(){compose.runOnUiThread{compose.activity.viewModelStore.clear()};if(::f.isInitialized)f.close()}
 @Test fun realSettingsImportAnonymousTlsStagesNativePagingAndOfflineSamePosition(){
  f=AnonymousSessionFixture();compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("settings-legado").performScrollTo().performClick();compose.onNodeWithTag("import-legado").performClick();compose.mainClock.autoAdvance=false;compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-json").performTextInput(f.rules("A").toString());compose.mainClock.advanceTimeBy(250);compose.onNodeWithTag("legado-rights").performScrollTo().performClick();compose.mainClock.advanceTimeByFrame();compose.onNodeWithTag("legado-import-confirm").performClick();await{vm.ui.value.catalogLabel=="匿名自写源 A"};compose.mainClock.autoAdvance=true
  assertTrue(LegadoSources(compose.activity).all().single().anonymousSession==true);assertTrue(f.calls.isEmpty());compose.onNodeWithTag("find-search-input").performTextInput("中文 + 测试");compose.onNodeWithTag("find-search-input").performImeAction();await{!vm.ui.value.findLoading&&vm.ui.value.books.size==1};val book=vm.ui.value.books.single();compose.onNodeWithTag("add-shelf-${book.id}").performClick();compose.onNodeWithTag("tab-shelf").performClick();compose.onNodeWithTag("shelf-book-${book.id}").performClick();await{!vm.ui.value.loading&&(vm.ui.value.chapter!=null||vm.ui.value.error!=null)};assertNull(vm.ui.value.error);assertTrue(vm.ui.value.chapter!!.text.contains("自写会话后页 A"));assertTrue(f.calls.any{it.first=="/book"&&it.second.contains("sid=A")});assertTrue(f.calls.any{it.first=="/toc"&&it.second.contains("step=A")});assertTrue(f.calls.any{it.first=="/chapter/1?p=2"&&it.second.contains("page=A")})
  compose.runOnIdle{reader(compose.activity.window.decorView)!!.turn(1)};await{vm.ui.value.offset>0};val saved=vm.positionOf(book)!!;runBlocking{source.download(book.id)};assertTrue(runBlocking{source.status(book.id)}.complete);compose.runOnIdle{vm.backToShelf()};val calls=f.calls.size;online=false;compose.runOnUiThread{replace()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("shelf-book-${book.id}").performClick();await{!vm.ui.value.loading&&(vm.ui.value.chapter!=null||vm.ui.value.error!=null)};assertNull(vm.ui.value.error);assertEquals(saved.chapterId,vm.ui.value.chapter!!.id);assertEquals(saved.offset,vm.ui.value.offset);assertEquals(calls,f.calls.size)
 }
}
