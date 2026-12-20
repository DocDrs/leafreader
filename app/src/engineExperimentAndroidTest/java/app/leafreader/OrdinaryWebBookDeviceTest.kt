package app.leafreader

import android.app.Application
import android.os.Process
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.leafreader.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrdinaryWebBookDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app: Application get() = ui.activity.application
    private fun requirePreview() {
        check(app.packageName == "app.leafreader.uipreview")
        check(app is DeclarativeWebBookPreviewApplication)
    }
    private fun exists(tag:String) = ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test fun ordinarySourceManagerImport() {
        requirePreview()
        assertTrue(LegadoSources(app).all().isEmpty())
        val raw = InstrumentationRegistry.getInstrumentation().context.assets.open("legado-july223.json").bufferedReader().use { it.readText() }
        val expected = LegadoRules.review(raw, true).accepted.single()
        assertTrue("Eligible original rule", DeclarativeWebBookPreview.eligible(expected))
        assertFalse(DeclarativeWebBookPreview.eligible(expected.copy(anonymousSession = true)))
        assertFalse(DeclarativeWebBookPreview.eligible(expected.copy(json = expected.config.put("jsLib","1+1").toString())))
        ui.onNodeWithTag("tab-settings").performClick()
        ui.onNodeWithTag("settings-legado").performScrollTo().performClick()
        ui.onNodeWithTag("source-manager-legado").assertIsDisplayed()
        ui.onNodeWithTag("import-legado").performClick()
        ui.onNodeWithTag("legado-json").performTextInput(raw)
        ui.onNodeWithTag("legado-rights").performScrollTo().performClick()
        ui.onNodeWithTag("legado-import-confirm").performClick()
        ui.waitUntil(30_000) { exists("find-search-input") || exists("legado-import-summary") || exists("legado-import-error") }
        assertEquals(expected.id, LegadoSources(app).all().single().id)
        app.filesDir.resolve("webbook-acceptance-pid").writeText(Process.myPid().toString())
        Log.i(TAG, "ORDINARY_IMPORT_PASS pid=${Process.myPid()}")
    }

    @Test fun coldStartSearchTocAndBody() {
        requirePreview()
        val prior = app.filesDir.resolve("webbook-acceptance-pid").readText().toInt()
        assertNotEquals(prior, Process.myPid())
        val source = LegadoSources(app).all().single()
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[ReaderViewModel::class.java] }
        assertTrue(vm.publicSources().any { it.id == source.id && it is OfficialWebBookSource })
        ui.onNodeWithTag("tab-find").performClick()
        ui.onNodeWithTag("source-${source.id}").performClick()
        ui.onNodeWithTag("find-search-input").performTextInput("Henry")
        ui.onNodeWithTag("find-search-input").performImeAction()
        val bookId = "lg:" + digest(source.origin.trimEnd('/') + "/book/c62b7df09779e3e9")
        ui.waitUntil(90_000) { exists("find-book-$bookId") || vm.ui.value.findError != null }
        assertNull(vm.ui.value.findError)
        val selected = vm.ui.value.books.single { it.id == bookId }
        ui.onNodeWithTag("find-book-$bookId").performClick()
        ui.onNodeWithTag("detail-directory").performScrollTo().performClick()
        ui.waitUntil(90_000) { ui.onAllNodesWithText("The Gift of the Magi", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("The Gift of the Magi", substring = true).performClick()
        ui.waitUntil(90_000) { vm.ui.value.chapter != null || vm.ui.value.error != null }
        assertNull(vm.ui.value.error)
        val actual = requireNotNull(vm.ui.value.chapter)
        assertTrue(actual.text.contains("One dollar and eighty-seven cents", ignoreCase = true))
        assertTrue(actual.text.contains("While the mistress of the home", ignoreCase = true))
        assertTrue(actual.text.length >= 8000)
        ui.onNodeWithTag("native-reader").assertIsDisplayed()
        val catalog = kotlinx.coroutines.runBlocking { vm.chapterList(selected, refresh = false) }
        assertEquals(23, catalog.size)
        assertEquals(catalog[2].id, actual.id)
        Log.i(TAG, "ORDINARY_COLD_PASS pid=${Process.myPid()} chapters=${catalog.size} characters=${actual.text.length}")
    }
    companion object { const val TAG = "OrdinaryWebBook" }
}
