package app.leafreader
import android.app.Application
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.leafreader.data.*
import app.leafreader.offline.*
import app.leafreader.webbook.isolated.*
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Compile-only this round. Run only on a dedicated synthetic-data emulator/test device. */
@RunWith(AndroidJUnit4::class)
class WebBookAppDeviceTest {
 @get:Rule val compose=createAndroidComposeRule<MainActivity>()
 private var lease:AutoCloseable?=null
 private lateinit var vm:ReaderViewModel
 private var offline=false
 private val network=object:ConnectionState{override val online get()=!offline;override val wifi get()=!offline}
 private val codes=ApprovedWebBookPrograms.code
 private val rules=JSONObject().put("_engine","official-webbook-experiment-v1").put("bookSourceName","设备自写固定程序-"+java.util.UUID.randomUUID().toString()).put("bookSourceUrl","https://self-fixture.invalid/").put("searchUrl","/search?q={{key}}").put("jsLib",ApprovedWebBookPrograms.library)
  .put("ruleSearch",JSONObject().put("bookList","@js:"+codes.getValue("search")).put("name","name").put("bookUrl","url"))
  .put("ruleBookInfo",JSONObject().put("init","@js:"+codes.getValue("details")).put("tocUrl","toc"))
  .put("ruleToc",JSONObject().put("chapterList","@js:"+codes.getValue("toc")).put("chapterName","title").put("chapterUrl","url"))
  .put("ruleContent",JSONObject().put("content","@js:"+codes.getValue("content-lib")).put("nextContentUrl","@js:"+codes.getValue("next")))
 private val definition get()=LegadoDefinition(ApprovedWebBookPlugin.canonical(rules),true)
 private var requests=0
 private val wire=WireTransport{u,_,_,_,_->check(!offline);requests++;val b=when(u.path){"/search"->"{\"items\":[{\"name\":\"设备自写书\",\"url\":\"/book\"}]}";"/book"->"<a class=toc href='/toc'>目录</a><span class=tag>甲</span>";"/toc"->"{\"chapters\":[{\"title\":\"第一章\",\"url\":\"/chapter\"}]}";"/chapter"->JSONObject().put("body",java.util.Base64.getEncoder().encodeToString("自写设备正文，仅供受控隔离测试。".repeat(300).toByteArray())).put("part",1).put("next","").toString();else->error("NOT_OWN_FIXTURE")};WireResponse(200,b.toByteArray(),"text/html; charset=utf-8")}
 private fun resetVm(){val app=compose.activity.application;compose.activity.viewModelStore.clear();vm=ViewModelProvider(compose.activity,object:ViewModelProvider.Factory{@Suppress("UNCHECKED_CAST")override fun<T:ViewModel>create(c:Class<T>):T=ReaderViewModel(app,sessionVault=EmptyDeviceVault(),linkBookHubShelf=false,automaticSourceDownloads=AutomaticSourceDownloads(app,network,false))as T})[ReaderViewModel::class.java];compose.activity.setContent{MaterialTheme{ReaderApp(vm)}}}
 private fun await(p:()->Boolean)=compose.waitUntil(30000){compose.waitForIdle();p()}
 @After fun finish(){compose.runOnUiThread{compose.activity.viewModelStore.clear()};lease?.close()}
 @Test fun realBinderCompiledProgramsRunThroughAppImportAndOfflineResume(){
  val app=compose.activity.application
  lease=LegadoRuntimeRegistry.install(ApprovedWebBookPlugin(listOf(WebBookGrant(definition,null,codes.values.map(::digest).toSet(),setOf(digest(ApprovedWebBookPrograms.library)),engineFactory={raw,requests->AndroidWebBookRuntime(app,raw,requests)})),network,{wire}))
  compose.runOnUiThread{resetVm()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("settings-legado").performScrollTo().performClick();compose.onNodeWithTag("import-legado").performClick();compose.onNodeWithTag("legado-json").performTextInput(rules.toString());compose.onNodeWithTag("legado-rights").performScrollTo().performClick();compose.onNodeWithTag("legado-import-confirm").performClick();await{vm.ui.value.catalogId==definition.id};compose.onNodeWithTag("find-search-input").performTextInput("自写");compose.onNodeWithTag("find-search-input").performImeAction();await{!vm.ui.value.findLoading&&vm.ui.value.books.size==1};val book=vm.ui.value.books.single();compose.onNodeWithTag("add-shelf-${book.id}").performClick();compose.onNodeWithTag("tab-shelf").performClick();compose.onNodeWithTag("shelf-book-${book.id}").performClick();await{!vm.ui.value.loading&&(vm.ui.value.chapter!=null||vm.ui.value.error!=null)};assertNull(vm.ui.value.error);assertTrue(vm.ui.value.chapter!!.text.contains("自写设备正文"));compose.runOnUiThread{vm.position(137);vm.backToShelf()};val calls=requests;offline=true;compose.runOnUiThread{resetVm()};await{!vm.ui.value.shelfLoading};compose.onNodeWithTag("shelf-book-${book.id}").performClick();await{!vm.ui.value.loading&&vm.ui.value.chapter!=null};assertEquals(137,vm.ui.value.offset);assertEquals(calls,requests)
 }
}

private class EmptyDeviceVault:SessionVault {override fun load():SessionLoad=SessionLoad.Empty;override fun save(session:SavedSession)=false;override fun clear(){}}
