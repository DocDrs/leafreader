package app.leafreader

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.leafreader.data.*
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Only self-authored UI fixtures; no user reference image, books or credentials. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h760dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeRedesignUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm:ReaderViewModel
    private class Source(val count:Int,val missingMetadata:Boolean=false):BookSource {
        override val id="home-redesign-fixture"
        var calls=0;var fail=false;var pending:CompletableDeferred<Unit>?=null
        val titles=listOf("远行手记","风吹过书页","河岸的灯","雨后漫步","山间来信","漫长的下午","星光与归途","城市一角")
        val colors=listOf(0xFF49665F,0xFF7C6556,0xFF4B586D,0xFF7D6B43)
        override suspend fun books():List<Book>{calls++;pending?.await();if(fail)throw SourceProblem(FailureKind.NETWORK,"测试网络暂不可用，原书架保留");return (0 until count).map{Book("home-$it",if(missingMetadata)"很长的测试书名用于检查小屏幕里的两行显示和省略" else titles[it%titles.size],if(missingMetadata)"" else "自写测试作者",if(missingMetadata)"" else "沿着街道慢慢走，记录日常里值得留住的片刻。","",3,if(missingMetadata)0 else colors[it%colors.size])}}
        override suspend fun chapters(bookId:String)=listOf(ChapterRef("one","第一章"))
        override suspend fun chapter(bookId:String,chapterId:String)=Chapter(chapterId,"第一章",listOf("这段文字只用于验证本机界面与续读。".repeat(100)))
    }
    private fun setup(source:Source,catalogs:List<IndependentBookSource> = emptyList()) {
        compose.runOnUiThread {
            compose.activity.viewModelStore.clear()
            vm=androidx.lifecycle.ViewModelProvider(compose.activity,object:androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun<T:androidx.lifecycle.ViewModel>create(modelClass:Class<T>):T=ReaderViewModel(compose.activity.application,source,sessionVault=MemorySessionVault(),linkBookHubShelf=false,independentSources=catalogs) as T
            })[ReaderViewModel::class.java]
            compose.activity.setContent{MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xFFA94435),background=Color(0xFFF7F3EB),surface=Color(0xFFF7F3EB),onBackground=Color(0xFF2F302A),onSurface=Color(0xFF2F302A),surfaceContainer=Color(0xFFF0EAE0))){ReaderApp(vm)}}
        }
        await{!vm.ui.value.shelfLoading}
    }
    private fun await(test:()->Boolean)=compose.waitUntil(15000){compose.waitForIdle();test()}
    private fun pull()=compose.onNodeWithTag("shelf-refresh").performTouchInput { swipeDown(startY=height*.12f,endY=height*.88f,durationMillis=600) }
    private fun snapshot(name:String) {compose.runOnIdle{
        val v=compose.activity.window.decorView;val bitmap=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(bitmap))
        File("build/home012-previews").apply{mkdirs()}.resolve("$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
    }}
    @Test fun shortListPullCoalescesAndFailureKeepsShelfAndExactProgress() {
        val source=Source(1);setup(source);val book=vm.ui.value.shelfBooks.single()
        compose.runOnIdle{vm.store.save(book.id,"one",23);source.pending=CompletableDeferred()}
        val saved=vm.store.position(book.id)
        pull();await{source.calls==2 && vm.ui.value.shelfLoading}
        pull();compose.runOnIdle{assertEquals(2,source.calls);source.fail=true;source.pending!!.complete(Unit)}
        await{!vm.ui.value.shelfLoading}
        compose.onNodeWithTag("shelf-book-${book.id}").assertIsDisplayed()
        compose.runOnIdle{assertEquals(saved,vm.store.position(book.id));assertNotNull(vm.ui.value.shelfError);assertEquals(1,vm.ui.value.shelfBooks.size)}
        compose.onNodeWithText("刷新").assertDoesNotExist();compose.onNodeWithText("下载设置").assertDoesNotExist()
    }
    @Test fun emptyShelfSupportsPullAndAccessibleRefreshWithoutInventingBooks() {
        val source=Source(0);setup(source)
        compose.onNodeWithTag("paper-empty-art").assertIsDisplayed()
        compose.onNodeWithTag("shelf-layout").assertDoesNotExist()
        val find=compose.onNodeWithTag("empty-shelf-find").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val import=compose.onNodeWithTag("empty-shelf-import").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(find.center.y,import.center.y,1f)
        snapshot("13-empty-shelf")
        pull();await{source.calls==2 && !vm.ui.value.shelfLoading}
        val actions=compose.onNodeWithTag("shelf-refresh").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle{assertTrue(actions.single{it.label=="刷新书架"}.action())}
        await{source.calls==3 && !vm.ui.value.shelfLoading};compose.runOnIdle{assertTrue(vm.ui.value.shelfBooks.isEmpty())}
    }
    @Test fun threeTabsKeepScrollAndSettingsOwnsSourceEntry() {
        val source=Source(8);setup(source);snapshot("01-shelf")
        compose.onNodeWithTag("shelf-list").performScrollToIndex(6)
        compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("settings-source").assertIsDisplayed();snapshot("02-settings")
        compose.activityRule.scenario.onActivity{it.onBackPressedDispatcher.onBackPressed()}
        compose.onNodeWithTag("tab-shelf").assertIsSelected()
        compose.onNodeWithTag("shelf-book-home-5").assertIsDisplayed()
        compose.onNodeWithTag("tab-find").performClick();compose.onNodeWithText("来源").assertDoesNotExist()
        compose.onNodeWithTag("find-login").performClick();compose.onNodeWithTag("tab-settings").assertIsSelected()
        compose.onNodeWithTag("settings-source").performClick();compose.onNodeWithTag("source-address-editor").assertIsDisplayed();compose.onNodeWithContentDescription("关闭").performClick()
        compose.activityRule.scenario.recreate();compose.onNodeWithTag("tab-settings").assertIsSelected()
        compose.onNodeWithTag("tab-shelf").performClick()
        compose.onNodeWithTag("shelf-list").performScrollToIndex(0)
        val book=vm.ui.value.shelfBooks.first{it.id=="home-0"}
        compose.onNodeWithTag("shelf-details-${book.key}").performTouchInput{click()}
        compose.onNodeWithTag("book-details").assertIsDisplayed();snapshot("04-details")
        compose.onNodeWithTag("detail-summary").assertTextEquals(book.description)
        compose.onNodeWithText(book.author).assertIsDisplayed()
        compose.onNodeWithTag("detail-directory").assertExists()
        compose.onNodeWithTag("shelf-book-actions").assertDoesNotExist()
        compose.onNodeWithTag("remove-book-${book.id}").assertDoesNotExist()
        compose.runOnIdle{assertNull(vm.ui.value.book);assertNull(vm.positionOf(book))}
        compose.onNodeWithTag("detail-back").performClick()
        compose.onNodeWithTag("shelf-book-home-0").performTouchInput{longClick()}
        compose.runOnIdle{assertEquals(setOf(book.key),vm.ui.value.shelfSelection);assertNull(vm.ui.value.book)}
        compose.onNodeWithTag("shelf-details-${book.key}").assertDoesNotExist()
        val page=compose.onNodeWithTag("shelf-management-screen").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root=compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root,page)
        val footer=compose.onNodeWithTag("paper-batch-bar").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(footer.center.y>page.height*.85f)
        compose.onNodeWithTag("shelf-book-home-0").assertIsDisplayed().assertIsOn()
        compose.onNodeWithTag("tab-shelf").assertDoesNotExist()
        compose.onNodeWithTag("shelf-refresh").assertDoesNotExist()
        snapshot("05-management")
        compose.onNodeWithTag("shelf-manage-exit").performClick()
        compose.onNodeWithTag("shelf-book-home-0").performClick();await{!vm.ui.value.loading && vm.ui.value.chapter!=null}
        compose.onNodeWithTag("tab-settings").assertDoesNotExist();compose.runOnIdle{vm.position(23);vm.backToShelf()}
        compose.onNodeWithTag("shelf-book-home-0").performClick();await{!vm.ui.value.loading && vm.ui.value.chapter!=null};compose.runOnIdle{assertEquals(23,vm.ui.value.offset)}
    }
    @Test @Config(qualifiers="w320dp-h480dp-xhdpi")
    fun smallScreenMissingMetadataAndLongTitleKeepMenuAndSettingsAccessible() {
        setup(Source(1,true));compose.onNodeWithText("作者未提供").assertIsDisplayed();compose.onNodeWithText("尚未开始阅读").assertIsDisplayed();snapshot("03-small-shelf")
        compose.onNodeWithTag("shelf-book-home-0").performSemanticsAction(SemanticsActions.OnLongClick){it()}
        compose.onNodeWithTag("shelf-manage-exit").assertIsDisplayed().performClick()
        val book=vm.ui.value.shelfBooks.single()
        compose.onNodeWithTag("shelf-details-${book.key}").performClick()
        compose.onNodeWithTag("detail-summary").performScrollTo().assertTextEquals("书源未提供简介")
        compose.onNodeWithTag("detail-back").performScrollTo().performClick()
        compose.onNodeWithTag("tab-settings").performClick();compose.onNodeWithTag("automatic-wifi").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings-source").performScrollTo().performClick();compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithTag("tab-settings").assertIsSelected()
    }
    @Test fun paperGridKeepsDetailsAndExactLongPressWithoutOpeningReader(){
        setup(Source(8))
        val book=vm.ui.value.shelfBooks.first{it.id=="home-0"}
        compose.onNodeWithTag("shelf-layout").performClick()
        compose.onNodeWithContentDescription("列表视图").assertExists()
        compose.onNodeWithTag("shelf-details-${book.key}").assertDoesNotExist()
        compose.onNodeWithTag("grid-book-details-${book.key}").performClick()
        compose.onNodeWithTag("detail-summary").assertTextEquals(book.description)
        compose.onNodeWithTag("detail-back").performClick()
        snapshot("06-grid")
        compose.onNodeWithTag("shelf-book-home-0").performSemanticsAction(SemanticsActions.OnLongClick){it()}
        compose.onNodeWithTag("paper-batch-bar").assertIsDisplayed()
        compose.onNodeWithTag("tab-shelf").assertDoesNotExist()
        compose.runOnIdle{assertEquals(setOf(book.key),vm.ui.value.shelfSelection);assertNull(vm.ui.value.book);assertNull(vm.positionOf(book))}
        compose.onNodeWithTag("shelf-manage-exit").performClick()
        compose.onNodeWithContentDescription("列表视图").assertExists()
    }

    private fun nativeReader(view:android.view.View=compose.activity.window.decorView):app.leafreader.reader.NativeReaderView? {
        if(view is app.leafreader.reader.NativeReaderView)return view
        if(view is android.view.ViewGroup) for(i in 0 until view.childCount) nativeReader(view.getChildAt(i))?.let{return it}
        return null
    }
    @Test fun exactDisplayedProgressReachesBothShelfLayoutsAndOpeningDirectoryDoesNotWriteBookmark() {
        setup(Source(2))
        val book=vm.ui.value.shelfBooks.first()
        val bar="shelf-progress-${book.key}"
        compose.onNodeWithTag(bar,useUnmergedTree=true).assertDoesNotExist()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await{nativeReader()?.pageCount?.let{it>1}==true && vm.shelfProgressOf(book)?.percent!=null}
        var expected=""
        compose.runOnIdle {
            val reader=nativeReader()!!
            val before=vm.shelfProgressOf(book)!!.percent!!
            reader.turn(1)
            assertTrue(vm.shelfProgressOf(book)!!.percent!!>before)
            expected=reader.displayedProgress.compactBookLabel
            reader.performClick()
        }
        compose.onNodeWithTag("reader-menu-progress-track").assertIsDisplayed()
        snapshot("07-reader-tools")
        val anchor=vm.positionOf(book)
        compose.onNodeWithText("目录").performClick()
        compose.onNodeWithTag("directory-screen").assertIsDisplayed()
        compose.onNodeWithTag("native-reader").assertDoesNotExist()
        await{compose.onAllNodesWithText("第一章").fetchSemanticsNodes().isNotEmpty()}
        snapshot("08-full-directory")
        compose.onNodeWithTag("directory-back").performClick()
        assertEquals(anchor,vm.positionOf(book))
        compose.runOnIdle{vm.backToShelf()}
        compose.onNodeWithTag(bar,useUnmergedTree=true).assertIsDisplayed()
        val label=compose.onNodeWithTag("shelf-progress-label-${book.key}",useUnmergedTree=true)
            .assertTextEquals("$expected · 第一章").fetchSemanticsNode().boundsInRoot
        val track=compose.onNodeWithTag(bar,useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
        assertTrue(track.right<label.left)
        assertEquals(label.center.y,track.center.y,1f)
        val density=compose.activity.resources.displayMetrics.density
        assertTrue(track.width<=80*density+1)
        snapshot("09-shelf-progress")
        compose.onNodeWithTag("shelf-layout").performClick()
        compose.onNodeWithTag(bar,useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithTag("shelf-progress-label-${book.key}",useUnmergedTree=true).assertDoesNotExist()
        compose.onNodeWithText(expected,useUnmergedTree=true).assertDoesNotExist()
        compose.onNodeWithText("第一章",useUnmergedTree=true).assertDoesNotExist()
        snapshot("10-grid-progress")
        assertEquals(vm.shelfProgressOf(book),ReadingStore(compose.activity,book.sourceId).shelfProgress(book.id))
    }
    @Test fun sourceBarStaysAboveSearchAndActuallySwitchesCatalog() {
        fun catalog(sourceId:String, title:String, result:String)=object:IndependentBookSource {
            override val id=sourceId
            override val independentOffline=true
            override val label=title
            override suspend fun books()=listOf(Book("shared-id",result,"测试作者","测试简介","",1,0))
            override suspend fun chapters(bookId:String)=listOf(ChapterRef("one","第一章"))
            override suspend fun chapter(bookId:String,chapterId:String)=Chapter(chapterId,"第一章",listOf("测试正文"))
            override suspend fun thumbnail(book:String):Bitmap?=null
            override suspend fun status(book:String)=app.leafreader.offline.OfflineStatus()
            override suspend fun clear(book:String)=Unit
            override suspend fun download(book:String,allowMetered:Boolean)=Unit
        }
        setup(Source(1),listOf(catalog("fixture-one","公版目录","公版测试书"),catalog("fixture-two","备用目录","备用测试书")))
        compose.onNodeWithTag("tab-find").performClick()
        compose.onNodeWithTag("find-source-selector").assertIsDisplayed()
        compose.onNodeWithTag("source-bookhub").assertIsSelected()
        compose.onNodeWithTag("source-fixture-one").performClick().assertIsSelected()
        compose.onNodeWithTag("find-search-input").performTextInput("测试");compose.onNodeWithTag("find-search-input").performImeAction()
        await{vm.ui.value.books.singleOrNull()?.title=="公版测试书"}
        compose.onAllNodesWithText("公版目录").assertCountEquals(1)
        snapshot("11-multi-source")
        compose.onNodeWithTag("source-fixture-two").performClick().assertIsSelected()
        compose.onNodeWithTag("find-search-input").performTextInput("测试");compose.onNodeWithTag("find-search-input").performImeAction()
        await{vm.ui.value.books.singleOrNull()?.title=="备用测试书"}
        compose.onNodeWithText("公版测试书").assertDoesNotExist()
    }
    @Test @Config(qualifiers="w320dp-h480dp-xhdpi")
    fun compactShelfHeaderIsOneRowAndSelectAllUsesDesignSmallType() {
        setup(Source(2))
        val names=listOf("shelf-title","shelf-book-count","shelf-layout","shelf-import-local")
        val bounds=names.map{compose.onNodeWithTag(it,useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot}
        bounds.forEach { assertEquals(bounds[1].center.y,it.center.y,1f) }
        assertTrue(bounds.zipWithNext().all{(left,right)->left.right<=right.left})
        compose.onNodeWithTag("shelf-book-home-0").performTouchInput{longClick()}
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("全选当前列表",useUnmergedTree=true).performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        val style=layouts.single().layoutInput.style
        assertEquals(androidx.compose.ui.unit.TextUnitType.Sp,style.fontSize.type)
        assertEquals(13f,style.fontSize.value,0f)
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold,style.fontWeight)
        snapshot("12-batch-spec-small")
    }

}
