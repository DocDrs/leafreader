package app.leafreader

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import app.leafreader.data.ImportedBooksSource
import app.leafreader.offline.OfflineUsageFormatting
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h760dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalBookImportUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm:ReaderViewModel
    private val files=mutableMapOf<String,File>()
    private var selection: Uri?=null
    private val opened=AtomicInteger()
    private val registry = object : ActivityResultRegistry() {
        override fun <I,O> onLaunch(requestCode:Int,contract:ActivityResultContract<I,O>,input:I,options:ActivityOptionsCompat?) {
            assertEquals(listOf("application/epub+zip","application/pdf"),(input as Array<*>).toList())
            dispatchResult(requestCode,selection)
        }
    }
    private fun replace() {
        vm=ReaderViewModel(compose.activity.application,sessionVault=MemorySessionVault())
        val owner=object : ActivityResultRegistryOwner { override val activityResultRegistry=registry }
        compose.activity.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            MaterialTheme { ReaderApp(vm) }
        } }
    }
    private fun prepare() {
        val resolver=shadowOf(compose.activity.contentResolver)
        for (name in listOf("import-test.epub","import-test-other.epub","invalid.epub","author-nav.epub","author-ncx.epub","mixed-layout.epub","fixed-layout.epub","reflow-layout.epub")) {
            files[name]=File(compose.activity.cacheDir,name).apply {
                if(name=="invalid.epub") writeText("not an epub")
                else if(name in setOf("author-nav.epub","author-ncx.epub")) writeNavFixture(this, ncx = name=="author-ncx.epub")
                else if(name.endsWith("-layout.epub")) writeFixture(
                    this, "BRAVO", globalFixed = name=="fixed-layout.epub",
                    secondLayout = when (name) {
                        "mixed-layout.epub" -> "rendition:layout-pre-paginated"
                        "reflow-layout.epub" -> "rendition:layout-reflowable"
                        else -> ""
                    }
                )
                else writeFixture(this,if(name=="import-test.epub")"BRAVO"else "CHARLIE")
            }
            resolver.registerInputStreamSupplier(Uri.parse("content://local-import-fixtures/$name")) {
                opened.incrementAndGet()
                files.getValue(name).inputStream()
            }
        }
        compose.runOnUiThread{replace()}
    }
    private fun writeFixture(file:File, secondMarker:String, globalFixed:Boolean=false, secondLayout:String="") {
        val layout = if (globalFixed) """<meta property="rendition:layout">pre-paginated</meta>""" else ""
        val fixed = globalFixed || secondLayout == "rendition:layout-pre-paginated"
        // Like the W3C mixed-layout fixture, the second page's shapes exist only as CSS.
        val fixedPage = """<head><meta name="viewport" content="width=600,height=800"/><style>.shape{position:absolute;width:180px;height:90px;background:orange}.two{top:60px;left:90px;background:blue}</style></head>"""
        val shapes = """<div class="shape"></div><div class="shape two"></div>"""
        val entries=mapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="book.opf"/></rootfiles></container>""",
            "book.opf" to """<package><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Local Test Book</dc:title><dc:creator>Synthetic</dc:creator>$layout</metadata><manifest><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="one"/><itemref idref="two" properties="$secondLayout"/></spine></package>""",
            "one.xhtml" to "<html><body><h1>First</h1><p>ALPHA.</p></body></html>",
            "two.xhtml" to "<html>${if (fixed) fixedPage else ""}<body><h1>Second</h1><p>$secondMarker.</p>${if (fixed) shapes else ""}</body></html>"
        )
        ZipOutputStream(file.outputStream()).use { stream ->
            for((name,value) in entries) {
                stream.putNextEntry(ZipEntry(name));stream.write(value.toByteArray());stream.closeEntry()
            }
        }
    }
    private fun writeNavFixture(file: File, ncx: Boolean) {
        val entries = linkedMapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""",
            "OPS/book.opf" to """<package><metadata><title>Author Nav</title></metadata><manifest><item id="nav" href="nav/index.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="chapter" href="text/body.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="chapter"/></spine></package>""",
            "OPS/nav/index.xhtml" to """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="landmarks"><a href="../text/body.xhtml#two">Not the TOC</a></nav><nav epub:type="toc"><ol><li><a href="../text/body.xhtml#one">Opening entry</a><ol><li><a href="../text/body.xhtml#two">Nested entry</a></li></ol></li><li><a href="../text/body.xhtml#missing">Missing</a></li><li><a href="https://example.invalid/book">External</a></li></ol></nav></body></html>""",
            "OPS/text/body.xhtml" to """<html><body><h1 id="one">First section</h1><p>ALPHA 𠮷</p>${"<p>Earlier page. ".plus("Some reading material. ".repeat(6)).plus("</p>").repeat(36)}<h2 id="two">Second section</h2><p>CHARLIE.</p></body></html>"""
        )
        if (ncx) {
            entries.remove("OPS/nav/index.xhtml")
            entries["OPS/book.opf"] = """<package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Author NCX</dc:title><dc:identifier id="uid">urn:fixture:ncx</dc:identifier><dc:language>en</dc:language></metadata><manifest><item id="toc" href="nav/actual.ncx" media-type="application/x-dtbncx+xml"/><item id="chapter" href="text/body.xhtml" media-type="application/xhtml+xml"/></manifest><spine toc="toc"><itemref idref="chapter"/></spine></package>"""
            entries["OPS/nav/actual.ncx"] = """
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head><meta name="dtb:uid" content="urn:fixture:ncx"/></head><docTitle><text>Author NCX</text></docTitle><navMap>
                <navPoint id="opening" playOrder="1"><navLabel><text>Opening entry</text></navLabel><content src="../text/body.xhtml#one"/>
                    <navPoint id="nested" playOrder="2"><navLabel><text>Nested entry</text></navLabel><content src="../text/body.xhtml#two"/></navPoint>
                </navPoint>
                <navPoint id="blank" playOrder="3"><navLabel><text> </text></navLabel><content src="../text/body.xhtml"/></navPoint>
                <navPoint id="missing-file" playOrder="4"><navLabel><text>Missing file</text></navLabel><content src="../text/gone.xhtml"/></navPoint>
                <navPoint id="missing" playOrder="5"><navLabel><text>Missing</text></navLabel><content src="../text/body.xhtml#missing"/></navPoint>
                <navPoint id="external" playOrder="6"><navLabel><text>External</text></navLabel><content src="https://example.invalid/book"/></navPoint>
                </navMap></ncx>
            """.trimIndent()
        }
        ZipOutputStream(file.outputStream()).use { stream ->
            for ((name, value) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(value.toByteArray())
                stream.closeEntry()
            }
        }
    }

    @Test fun fixedAndMixedLayoutsAreRejectedWithoutTouchingExistingReflowableBook() {
        prepare()
        select("reflow-layout.epub", 1)
        val book = vm.ui.value.shelfBooks.single()
        val installed = File(compose.activity.filesDir, ImportedBooksSource.ID).resolve(book.id)
        val expected = installed.readBytes()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.text?.contains("ALPHA") == true }
        compose.runOnIdle { vm.boundary(1) }
        await { vm.ui.value.chapter?.text?.contains("BRAVO") == true }
        compose.runOnIdle { vm.position(2); vm.backToShelf() }
        val saved = vm.positionOf(book)!!
        for (name in listOf("fixed-layout.epub", "mixed-layout.epub")) {
            val before = opened.get()
            selection=Uri.parse("content://local-import-fixtures/$name")
            compose.onNodeWithTag("shelf-import-local").performClick()
            await { opened.get() == before+1 && !vm.ui.value.localImportBusy }
            assertEquals(name, listOf(book.key), vm.ui.value.shelfBooks.map { it.key })
            compose.onNodeWithText("固定版式 EPUB 暂不支持", substring = true).assertExists()
            assertArrayEquals(expected, installed.readBytes())
            assertEquals(saved, vm.positionOf(book))
            assertEquals(listOf(book.id), installed.parentFile!!.list()?.toList())
            assertTrue(files.getValue(name).isFile)
            compose.runOnUiThread { replace() }
        }
        val providerReads = opened.get()
        files.remove("reflow-layout.epub")
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.id == saved.chapterId && vm.ui.value.offset == saved.offset }
        assertTrue(vm.ui.value.chapter!!.text.contains("BRAVO"))
        assertEquals(providerReads, opened.get())
    }

    @Test fun optionalAccentHighlightsExistingResumeRowOnlyOutsideShelfManagement() {
        compose.activity.getSharedPreferences("visual-effects-v1", 0).edit().putString("home-accent", "prism").commit()
        prepare()
        select("import-test.epub", 1)
        val book = vm.ui.value.shelfBooks.single()
        compose.onNodeWithTag("shelf-resume-emphasis").assertDoesNotExist()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.text?.contains("ALPHA") == true }
        compose.runOnIdle { vm.boundary(1) }
        await { vm.ui.value.chapter?.text?.contains("BRAVO") == true }
        compose.runOnIdle { vm.position(2); vm.backToShelf() }
        val saved = vm.positionOf(book)!!
        compose.onNodeWithTag("shelf-resume-emphasis", useUnmergedTree = true).assertTextEquals("从上次位置继续阅读")
        compose.onAllNodesWithTag("shelf-book-${book.id}").assertCountEquals(1)
        compose.onNodeWithTag("shelf-manage").performClick()
        compose.onNodeWithTag("shelf-resume-emphasis", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("shelf-manage-exit").performClick()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.id == saved.chapterId && vm.ui.value.offset == saved.offset }
    }

    @Test fun authoredDirectoryJumpsWithinOneSpineAndKeepsOfflinePosition() =
        exerciseAuthoredDirectory("author-nav.epub")

    @Test fun authoredNcxJumpsWithinOneSpineAndKeepsOfflinePosition() =
        exerciseAuthoredDirectory("author-ncx.epub")

    private fun exerciseAuthoredDirectory(name: String) {
        prepare()
        select(name, 1)
        val book = vm.ui.value.shelfBooks.single()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.text?.contains("CHARLIE") == true }
        compose.onNodeWithTag("directory-list").assertDoesNotExist()
        val chapter = vm.ui.value.chapter!!
        val offset = chapter.text.indexOf("Second section")
        assertTrue(offset > 1000)
        assertEquals(offset - 1, chapter.text.codePointCount(0, offset))
        assertEquals(1, vm.ui.value.chapters.size)
        assertEquals(0, vm.ui.value.offset)
        compose.onNodeWithTag("native-reader").performTouchInput { click(center) }
        compose.onNodeWithText("目录").performClick()
        await { compose.onAllNodesWithText("Nested entry").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Opening entry").assertExists()
        compose.onNodeWithTag("directory-cache-state").assertTextEquals("本地文件")
        compose.onNodeWithText("可离线读").assertDoesNotExist()
        compose.onNodeWithText("Not the TOC").assertDoesNotExist()
        compose.onNodeWithText("Missing").assertDoesNotExist()
        if (name == "author-ncx.epub") {
            val authored = kotlinx.coroutines.runBlocking { vm.directoryEntries(book) }
            assertEquals(listOf("Opening entry", "Nested entry", "First section"), authored.map { it.title })
            assertEquals(0, authored.last().offset)
            assertEquals(chapter.id, authored.last().chapterId)
        }
        compose.onNodeWithText("External").assertDoesNotExist()
        compose.onNodeWithText("Nested entry").performClick()
        await { vm.ui.value.chapter?.id == chapter.id && vm.ui.value.offset == offset }
        assertEquals(chapter.id, vm.positionOf(book)?.chapterId)
        assertEquals(offset, vm.positionOf(book)?.offset)

        val reads = opened.get()
        files.remove(name)
        compose.runOnUiThread { replace() }
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.id == chapter.id && vm.ui.value.offset == offset }
        assertTrue(vm.ui.value.chapter!!.text.substring(vm.ui.value.offset).contains("CHARLIE"))
        assertEquals(reads, opened.get())

        // The warm archive still contains its TOC, but the stale rows must not be offered.
        val installed = File(compose.activity.filesDir, ImportedBooksSource.ID).resolve(book.id)
        assertTrue(installed.delete())
        compose.onNodeWithTag("native-reader").performTouchInput { click(center) }
        compose.onNodeWithText("目录").performClick()
        await { compose.onAllNodesWithText("本地副本已不存在，请重新导入原文件").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Nested entry").assertDoesNotExist()
        compose.onNodeWithText("可离线读").assertDoesNotExist()
        assertEquals(offset, vm.positionOf(book)?.offset)
    }

    private fun select(name:String?, count:Int) {
        val before=opened.get()
        selection=name?.let{Uri.parse("content://local-import-fixtures/$it")}
        compose.onNodeWithTag("shelf-import-local").performClick()
        if(name!=null) {
            try {
                compose.waitUntil("file read and shelf commit for $name",20_000) {
                    compose.waitForIdle()
                    opened.get()==before+1 && !vm.ui.value.localImportBusy && vm.ui.value.shelfBooks.size==count
                }
            } catch(e:ComposeTimeoutException) {
                val imported=vm.ui.value
                throw AssertionError("Opened ${opened.get()-before} times, busy=${imported.localImportBusy}, size=${imported.shelfBooks.size}, feedback=${imported.localImportFeedback}",e)
            }
        }
    }
    private fun await(test:()->Boolean)=compose.waitUntil(20_000){compose.waitForIdle();test()}
    @Test fun reimportRepairsExistingSameLengthCorruptionAndMissingCopyWithoutLosingPosition() {
        val name = "import-test.epub"
        prepare()
        select(name, 1)
        val book = vm.ui.value.shelfBooks.single()
        val installed = File(compose.activity.filesDir, ImportedBooksSource.ID).resolve(book.id)
        val original = files.getValue(name)
        val expected = original.readBytes()
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.text?.contains("ALPHA") == true }
        compose.runOnIdle { vm.boundary(1) }
        await { vm.ui.value.chapter?.text?.contains("BRAVO") == true }
        compose.runOnIdle { vm.position(2) }
        val saved = vm.positionOf(book)!!
        assertEquals(2, saved.offset)
        compose.runOnIdle { vm.backToShelf() }

        // A healthy duplicate should not replace an already-correct file.
        assertTrue(installed.setLastModified(978307200000L))
        val mtime = installed.lastModified()
        select(name, 1)
        assertEquals(mtime, installed.lastModified())

        for (corrupt in listOf(false, true)) {
            if (corrupt) installed.writeBytes(ByteArray(expected.size))
            else assertTrue(installed.delete())

            compose.runOnUiThread { replace() }
            compose.onNodeWithTag("shelf-book-${book.id}").performTouchInput { longClick() }
            val label = if (corrupt) "本地文件" else "本地副本缺失 · 请重新导入"
            await { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("本地文件 · 可离线读").assertDoesNotExist()
            compose.onNodeWithText("关闭").performClick()
            compose.onNodeWithTag("shelf-book-${book.id}").performClick()
            await { vm.ui.value.error != null && !vm.ui.value.loading }
            assertEquals(saved.chapterId, vm.positionOf(book)?.chapterId)
            assertEquals(saved.offset, vm.positionOf(book)?.offset)
            compose.runOnIdle { vm.backToShelf() }

            select(if (corrupt) "invalid.epub" else name, 1)
            if (corrupt) {
                assertArrayEquals(ByteArray(expected.size), installed.readBytes())
                select(name, 1)
            }
            assertArrayEquals(expected, installed.readBytes())
            assertEquals(listOf(book.key), vm.ui.value.shelfBooks.map { it.key })
            assertEquals(saved.chapterId, vm.positionOf(book)?.chapterId)
            assertEquals(saved.offset, vm.positionOf(book)?.offset)
            compose.onNodeWithTag("shelf-book-${book.id}").performTouchInput { longClick() }
            compose.onNodeWithText("本地文件").assertExists()
            compose.onNodeWithText("本地副本缺失 · 请重新导入").assertDoesNotExist()
            compose.onNodeWithText("关闭").performClick()

            val providerReads = opened.get()
            files.remove(name)
            compose.runOnUiThread { replace() }
            compose.onNodeWithTag("shelf-book-${book.id}").performClick()
            await { vm.ui.value.chapter?.text?.contains("BRAVO") == true }
            assertEquals(saved.chapterId, vm.positionOf(book)?.chapterId)
            assertEquals(saved.offset, vm.ui.value.offset)
            assertEquals(providerReads, opened.get())
            assertTrue(original.isFile)
            compose.runOnIdle { vm.backToShelf() }
            files[name] = original
        }
    }

    @Test fun settingsSeparatesImportedCopiesFromDownloadsAndIgnoresTemporaryFiles() {
        prepare()
        val app = compose.activity.application
        val mib = 1024L * 1024
        fun sized(file: File, length: Long): File = file.apply {
            parentFile!!.mkdirs()
            java.io.RandomAccessFile(this, "rw").use { it.setLength(length) }
        }
        sized(File(app.noBackupFilesDir, "offline-v1/owned-cache"), 5*mib)
        sized(File(app.cacheDir, "temp-raster"), 4*mib)
        val originalPdf = sized(File(app.cacheDir, "simulated-picker-original/book.pdf"), 96*mib)
        // Seed an owned PDF copy for byte accounting without invoking native PDF rendering.
        val pdfId = "pdf-" + "a".repeat(64)
        val imports = File(app.filesDir, ImportedBooksSource.ID)
        val ownedPdf = sized(File(imports, pdfId), 96*mib)
        sized(File(imports, "unrecognized.tmp"), 11*mib)
        sized(File(imports, "pdf-" + "b".repeat(64) + "/not-a-book"), 19*mib)
        val name = "import-test.epub"
        select(name, 1)
        val book = vm.ui.value.shelfBooks.single()
        val originalEpub = files.getValue(name)
        val epubSize = originalEpub.length()
        select(name, 1) // Identical imports must not double the subtotal.
        compose.onNodeWithTag("shelf-book-${book.id}").performClick()
        await { vm.ui.value.chapter?.text?.contains("ALPHA") == true }
        compose.runOnIdle { vm.boundary(1) }
        await { vm.ui.value.chapter?.text?.contains("BRAVO") == true }
        compose.runOnIdle { vm.position(2); vm.backToShelf() }
        val saved = vm.positionOf(book)!!
        compose.onNodeWithTag("tab-settings").performClick()
        await { compose.onAllNodesWithTag("offline-total-bytes").fetchSemanticsNodes().isNotEmpty() }
        val downloads = compose.onNodeWithTag("offline-total-bytes")
        val local = compose.onNodeWithTag("offline-local-import-bytes")
        val format = OfflineUsageFormatting::bytes
        downloads.assertTextEquals("下载与缓存：" + format(5*mib))
        local.assertTextEquals("本地导入：" + format(96*mib + epubSize))
        ImportedBooksSource(app).clear(pdfId)
        compose.onNodeWithTag("offline-refresh-usage").performClick()
        await { compose.onAllNodesWithText("本地导入：" + format(epubSize)).fetchSemanticsNodes().isNotEmpty() }
        downloads.assertTextEquals("下载与缓存：" + format(5*mib))
        assertFalse(ownedPdf.exists())
        assertEquals(96*mib, originalPdf.length())
        assertEquals(epubSize, originalEpub.length())
        assertEquals(saved, vm.positionOf(book))
    }

    @Test fun pickerOfflineReadColdResumeDedupAndRemoveOnlyAppCopy() {
        prepare()
        select(null,0)
        assertTrue(vm.ui.value.shelfBooks.isEmpty())
        select("import-test.epub",1)
        val first=vm.ui.value.shelfBooks.single()
        assertEquals("EPUB",first.format)
        assertTrue(vm.isImportedBook(first))
        assertFalse(vm.downloadsAvailable(first))
        select("import-test.epub",1)
        assertEquals(listOf(first.key),vm.ui.value.shelfBooks.map{it.key})
        select("import-test-other.epub",2)
        val other=vm.ui.value.shelfBooks.single{it.key!=first.key}
        assertEquals(first.title,other.title)
        select("invalid.epub",2)
        assertEquals(setOf(first.key,other.key),vm.ui.value.shelfBooks.map{it.key}.toSet())
        compose.onNodeWithTag("shelf-book-${first.id}").performClick()
        await{vm.ui.value.chapter?.text?.contains("ALPHA")==true}
        compose.runOnIdle{vm.boundary(1)}
        await{vm.ui.value.chapter?.text?.contains("BRAVO")==true}
        val saved=vm.positionOf(first)
        assertNotNull(saved)
        compose.runOnIdle{vm.backToShelf()}
        val original=files.remove("import-test.epub")!!
        assertTrue(original.isFile) // Remove provider access, without deleting the original.
        compose.runOnUiThread{replace()}
        compose.onNodeWithTag("shelf-book-${first.id}").performClick()
        await{vm.ui.value.chapter?.text?.contains("BRAVO")==true}
        assertEquals(saved!!.chapterId,vm.positionOf(first)!!.chapterId)
        assertEquals(saved.offset,vm.positionOf(first)!!.offset)
        assertEquals(saved.graphicId,vm.positionOf(first)!!.graphicId)
        compose.runOnIdle{vm.backToShelf();vm.removeFromShelf(setOf(first.key),vm.ui.value.connectionRevision)}
        await{!vm.isOnShelf(first) && !vm.cleanupPending(first)}
        assertNull(vm.positionOf(first))
        assertFalse(File(compose.activity.filesDir,ImportedBooksSource.ID).resolve(first.id).exists())
        assertTrue(original.isFile)
        assertTrue(files.getValue("import-test-other.epub").isFile)
        compose.onNodeWithTag("shelf-book-${other.id}").performClick()
        await{vm.ui.value.chapter?.text?.contains("ALPHA")==true}
        compose.runOnIdle{vm.boundary(1)}
        await{vm.ui.value.chapter?.text?.contains("CHARLIE")==true}
    }
}
