package app.leafreader

import android.app.Application
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.*
import app.leafreader.offline.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w320dp-h480dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShelfInteractionTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm:ReaderViewModel
    private lateinit var runtime:OfflineDownloads
    private lateinit var wire:OfflineFixtures
    private fun setup() {
        compose.runOnUiThread {
            compose.activity.viewModelStore.clear()
            val app=ApplicationProvider.getApplicationContext<Application>()
            wire=OfflineFixtures();val vault=MemorySessionVault().apply{value=wire.client().snapshot()}
            val transport=WireTransport { uri,method,headers,body,max ->
                if(uri.path.endsWith("/auth/login")) WireResponse(200,BookHubFixtures.envelope(BookHubFixtures.session(JSONObject(String(body!!)).getString("username"))).toByteArray())
                else wire.execute(uri,method,headers,body,max)
            }
            runtime=OfflineDownloads(app,wire.network,vault,false)
            vm=androidx.lifecycle.ViewModelProvider(compose.activity, object:androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun<T:androidx.lifecycle.ViewModel>create(modelClass:Class<T>):T =
                    ReaderViewModel(app,connectionGate=BookHubConnectionGate(LoginOriginVerifier{}, {BookHubClient(it,transport)}),sessionVault=vault,offlineRuntime=runtime,linkBookHubShelf=false) as T
            })[ReaderViewModel::class.java]
            compose.activity.setContent{MaterialTheme{ReaderApp(vm)}}
        }
        compose.waitUntil(15000){compose.waitForIdle();!vm.ui.value.shelfLoading && vm.ui.value.shelfBooks.isNotEmpty()}
    }
    @Test fun compactRowContainsBookMetadataAndLongPressNeverOpensButTapResumes() {
        setup();val book=vm.ui.value.shelfBooks.single()
        val row=compose.onNodeWithTag("shelf-book-${book.id}")
        val text=row.fetchSemanticsNode().config[SemanticsProperties.Text].map{it.text}
        assertEquals(listOf(book.title,book.author,"尚未开始阅读"),text)
        compose.onNodeWithTag("download-status-${book.id}").assertDoesNotExist()
        compose.onNodeWithTag("shelf-directory-${book.id}").assertDoesNotExist()
        row.performTouchInput{longClick()}
        compose.onNodeWithTag("shelf-selected-count").assertTextEquals("已选 1 本")
        compose.onNodeWithTag("book-details").assertDoesNotExist()
        compose.onNodeWithTag("shelf-manage-exit").performClick()
        compose.openShelfDetails(book)
        compose.onNodeWithTag("book-details").assertIsDisplayed()
        compose.onNodeWithTag("detail-summary").assertTextEquals(book.description)
        compose.onNodeWithTag("download-status-${book.id}").performScrollTo().assertIsDisplayed()
        compose.runOnIdle{assertNull(vm.ui.value.book);assertNull(vm.store.position(book.id));assertEquals(0L,vm.store.lastEnteredAt(book.id))}
        compose.onNodeWithTag("detail-back").performScrollTo().performClick();row.performClick()
        compose.waitUntil(15000){compose.waitForIdle();!vm.ui.value.loading && vm.ui.value.book!=null}
        compose.runOnIdle{assertNull(vm.ui.value.error);assertNotNull(vm.ui.value.chapter)}
        compose.onNodeWithTag("directory-list").assertDoesNotExist()
        compose.runOnIdle{assertNull(vm.ui.value.error);val textChapter=vm.ui.value.chapters[1];vm.open(book,textChapter.id)}
        compose.waitUntil(15000){compose.waitForIdle();!vm.ui.value.loading && vm.ui.value.graphicId==null}
        compose.runOnIdle{vm.position(17);vm.backToShelf()}
        row.performClick();compose.waitUntil(15000){compose.waitForIdle();!vm.ui.value.loading && vm.ui.value.chapter!=null}
        compose.runOnIdle{assertEquals(17,vm.ui.value.offset);assertNull(vm.ui.value.error)}
    }
    @Test @Config(qualifiers="w393dp-h851dp-xhdpi")
    fun footerSitsAboveNavigationInsetAtTheBottomOfTheWindow() {
        setup();val book=vm.ui.value.shelfBooks.single()
        compose.openShelfDetails(book)
        compose.waitUntil(10000){compose.onAllNodesWithTag("download-book-${book.id}").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("download-book-${book.id}").performScrollTo().performClick()
        fun composeView(view:android.view.View):android.view.View? {
            if(view.javaClass.name.endsWith("AndroidComposeView"))return view
            if(view is android.view.ViewGroup)for(i in 0 until view.childCount)composeView(view.getChildAt(i))?.let{return it}
            return null
        }
        val bottom=56
        compose.runOnIdle {
            val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!
            val owner=checkNotNull(composeView(dialog.decorView))
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(owner,androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),androidx.core.graphics.Insets.of(0,0,0,bottom))
                .setVisible(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),true).build())
        }
        val sheet=compose.onNodeWithTag("paper-download-sheet",useUnmergedTree=true).fetchSemanticsNode()
        val root=generateSequence(sheet){it.parent}.last().boundsInRoot
        val footer=compose.onNodeWithTag("paper-download-footer").fetchSemanticsNode().boundsInRoot
        assertEquals(root.bottom,sheet.boundsInRoot.bottom,1f)
        assertEquals("Only the navigation inset can sit below the footer",bottom.toFloat(),root.bottom-footer.bottom,1f)
        compose.onNodeWithTag("paper-download-confirm").assertIsDisplayed()
        compose.onNodeWithTag("paper-download-dismiss").assertIsDisplayed().performClick()
        compose.onNodeWithTag("paper-download-sheet").assertDoesNotExist()
    }
    @Test fun accessibleMenuUpdatesAfterCancelAndClosesOnAccountSwitchWithSameBookId() {
        setup();val a=vm.ui.value.shelfBooks.single()
        fun menu(target:Book=a)=compose.openShelfDetails(target)
        menu();compose.waitUntil(10000){compose.onAllNodesWithTag("download-book-${a.id}").fetchSemanticsNodes().isNotEmpty()};compose.onNodeWithTag("download-book-${a.id}").performScrollTo().performClick()
        compose.onNodeWithTag("paper-download-confirm").assertIsDisplayed()
        compose.onNodeWithTag("paper-download-dismiss").assertIsDisplayed()
        val sheet=compose.onNodeWithTag("paper-download-sheet",useUnmergedTree=true).fetchSemanticsNode()
        val footerNode=compose.onNodeWithTag("paper-download-footer",useUnmergedTree=true)
        val footer=footerNode.fetchSemanticsNode().boundsInRoot
        val root=generateSequence(sheet){it.parent}.last().boundsInRoot
        val density=compose.activity.resources.displayMetrics.density
        assertEquals("The sheet must reach the dialog viewport bottom",root.bottom,sheet.boundsInRoot.bottom,1f)
        assertEquals("With no bottom inset the footer must reach the sheet bottom",sheet.boundsInRoot.bottom,footer.bottom,1f)
        val confirm=compose.onNodeWithTag("paper-download-confirm").fetchSemanticsNode().boundsInRoot
        assertTrue("Keep only the small button margin below the action",footer.bottom-confirm.bottom in 0f..(5*density+1))
        compose.onNodeWithTag("paper-download-body").performTouchInput{swipeUp()}
        assertEquals("Scrolling choices must not move the footer",footer,footerNode.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle {
            val b=capturePaperDialog(compose.activity)
            java.io.File("build/paper-spec-previews").apply{mkdirs()}.resolve("download-sheet.png").outputStream().use{b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};b.recycle()
        }
        compose.onNodeWithTag("paper-download-confirm").performClick()
        compose.onNodeWithTag("cancel-download-${a.id}").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(15000){compose.waitForIdle();runtime.request(runtime.key(a.sourceId,a.id))?.state=="CANCELLED"}
        compose.waitUntil(15000){compose.waitForIdle();compose.onAllNodesWithTag("download-book-${a.id}").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("download-status-${a.id}").performScrollTo().assertIsDisplayed()
        compose.runOnIdle{assertNull(vm.ui.value.book);vm.connect("https://offline.fixture.invalid","second-synthetic-account","synthetic-password")}
        compose.waitUntil(15000){compose.waitForIdle();!vm.ui.value.connecting && vm.ui.value.shelfBooks.any{it.sourceId!=a.sourceId}}
        compose.onNodeWithTag("book-details").assertDoesNotExist()
        val b=vm.ui.value.shelfBooks.single{it.sourceId==vm.store.sourceId};assertEquals(a.id,b.id);assertNotEquals(a.sourceId,b.sourceId)
        compose.onNodeWithTag("tab-shelf").performClick()
        menu(b);compose.waitUntil(10000){compose.onAllNodesWithTag("download-book-${b.id}").fetchSemanticsNodes().isNotEmpty()};compose.onNodeWithTag("download-book-${b.id}").performScrollTo().performClick();compose.onNodeWithTag("paper-download-confirm").performClick()
        compose.runOnIdle{assertEquals("CANCELLED",runtime.request(runtime.key(a.sourceId,a.id))!!.state);assertEquals("QUEUED",runtime.request(runtime.key(b.sourceId,b.id))!!.state);assertNull(vm.store.position(b.id))}
        compose.runOnIdle{vm.signOut()};compose.onNodeWithTag("book-details").assertDoesNotExist()
    }
    @Test fun findPageStartsEmptyAndKeepsOnlyUnsubmittedInputAcrossTabs() {
        setup();compose.onNodeWithTag("tab-find").performClick()
        compose.onNodeWithTag("find-unsubmitted").assertIsDisplayed()
        compose.runOnIdle{assertTrue(vm.ui.value.books.isEmpty())}
        compose.onNodeWithTag("find-search-input").performTextInput("未提交关键词")
        compose.onNodeWithTag("tab-settings").performClick()
        compose.onNodeWithTag("settings-source").assertIsDisplayed()
        compose.onNodeWithTag("tab-find").performClick()
        compose.onNodeWithTag("find-search-input").assert(hasText("未提交关键词"))
        compose.onNodeWithTag("find-book-public:1").assertDoesNotExist()
        compose.onNodeWithTag("find-search-clear").performClick()
        compose.onNodeWithTag("find-unsubmitted").assertIsDisplayed()
        compose.runOnIdle{assertTrue(vm.ui.value.books.isEmpty());assertTrue(vm.ui.value.query.isBlank())}
    }
}
