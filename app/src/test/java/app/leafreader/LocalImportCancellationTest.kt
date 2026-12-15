package app.leafreader

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.ImportedBooksSource
import app.leafreader.data.ReadingStore
import java.io.File
import java.util.ArrayDeque
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalImportCancellationTest {
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        val pending get() = queue.size
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }

    @Test fun cancellationAfterValidationBeforeCallerResumeRemovesStagingCopy() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val source = ImportedBooksSource(app)
        val store = ReadingStore(app, source.id)
        val main = QueuedDispatcher()
        val io = QueuedDispatcher()
        val scope = CoroutineScope(main)
        val resolver = shadowOf(app.contentResolver)
        fun fixture(name: String): Pair<Uri, File> {
            val uri = Uri.parse("content://cancel-import/$name.epub")
            val file = File(app.cacheDir, "$name.epub")
            val entries = mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="book.opf"/></rootfiles></container>""",
                "book.opf" to """<package><metadata><title>$name</title></metadata><manifest><item id="body" href="body.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="body"/></spine></package>""",
                "body.xhtml" to "<html><body><h1>$name</h1><p>Readable body</p></body></html>",
            )
            ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (path, body) ->
                zip.putNextEntry(ZipEntry(path)); zip.write(body.toByteArray()); zip.closeEntry()
            } }
            resolver.registerInputStreamSupplier(uri) { file.inputStream() }
            return uri to file
        }
        fun staging() = app.cacheDir.listFiles()!!.filter { it.name.startsWith("local-import-") && it.name.endsWith(".tmp") }
        val (existingUri, existingOriginal) = fixture("existing")
        val (newUri, newOriginal) = fixture("new")
        var existing: ImportedBooksSource.Prepared? = null
        val success = scope.launch {
            val prepared = source.prepare(existingUri, io)
            existing = prepared
            assertEquals(ImportedBooksSource.ImportResult.INSTALLED, source.commit(prepared, false, store::addToShelf))
        }
        main.drain(); io.drain(); main.drain()
        assertTrue(success.isCompleted && !success.isCancelled)
        val book = existing!!.book
        store.save(book.id, "existing-chapter", 17)
        val saved = store.position(book.id)
        val originalBytes = newOriginal.readBytes()
        val previousBytes = existingOriginal.readBytes()
        assertTrue(staging().isEmpty())

        var delivered = false
        val cancelled = scope.launch {
            val prepared = source.prepare(newUri, io)
            delivered = true
            source.commit(prepared, false, store::addToShelf)
        }
        main.drain()
        assertEquals(1, io.pending)
        io.drain()
        assertEquals(1, main.pending) // Validation succeeded, but the caller has not resumed.
        assertArrayEquals(originalBytes, staging().single().readBytes())
        cancelled.cancel()
        main.drain(); io.drain(); main.drain()
        assertTrue(cancelled.isCompleted && cancelled.isCancelled)
        assertFalse(delivered)
        assertEquals(listOf(book.id), store.localShelf().map { it.id })
        assertEquals(listOf(book.id), File(app.filesDir, source.id).list()!!.toList())
        assertEquals(saved, store.position(book.id))
        assertArrayEquals(previousBytes, File(app.filesDir, source.id).resolve(book.id).readBytes())
        assertArrayEquals(previousBytes, existingOriginal.readBytes())
        assertArrayEquals(originalBytes, newOriginal.readBytes())
        assertTrue("Cancelled handoff left a temporary book", staging().isEmpty())
    }
}
