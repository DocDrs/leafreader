package app.leafreader.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

internal fun localFileProblem(message: String): SourceProblem =
    SourceProblem(FailureKind.PROTOCOL, message, diagnostic = "LOCAL_FILE")

internal class ImportedBooksSource(private val context: Context) : BookSource {
    override val id = ID
    override val independentOffline = true
    // App-private permanent storage, not a cache and not a persisted grant to the original URI.
    private val root = File(context.filesDir, ID)
    private val pdf = IsolatedLocalPdfRenderer(context)
    private var archive: Pair<String, PublicEpubArchive>? = null
    private var pdfCount: Pair<String, Int>? = null

    override suspend fun books(): List<Book> = emptyList() // Membership lives in the ordinary shelf store.

    data class Prepared(val book: Book, val staging: File, val installedMatches: Boolean)

    enum class ImportResult { INSTALLED, ALREADY_INTACT, REPAIRED, MEMBERSHIP_FAILED }

    suspend fun prepare(uri: Uri, dispatcher: CoroutineDispatcher = Dispatchers.IO): Prepared {
        var staging: File? = null
        var handedOff = false
        try {
            val prepared = withContext(dispatcher) {
                if (uri.scheme != "content") throw localFileProblem("请通过系统文件选择器选择 EPUB 或 PDF")
                if (!root.isDirectory && !root.mkdirs()) throw localFileProblem("无法保存本地书籍")
                val temp = File.createTempFile("local-import-", ".tmp", context.cacheDir).also { staging = it }
                prepareStaged(uri, temp)
            }
            handedOff = true
            return prepared
        } finally {
            // withContext can discard a returned value if the caller is cancelled before resuming.
            if (!handedOff) staging?.delete()
        }
    }

    private suspend fun prepareStaged(uri: Uri, temp: File): Prepared {
        val resolver = context.contentResolver
        val fallbackTitle = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()?.let { it.substringBeforeLast('.', it) }?.take(200)?.trim()
            ?.ifBlank { null } ?: "本地书籍"
        val hash = MessageDigest.getInstance("SHA-256")
        val type = resolver.openInputStream(uri)?.buffered()?.use { input ->
            input.mark(5)
            val header = ByteArray(5)
            var n = 0
            while (n < header.size) {
                val read = input.read(header, n, header.size - n)
                if (read < 0) break
                n += read
            }
            input.reset()
            val format = when {
                n == 5 && header.toString(Charsets.US_ASCII) == "%PDF-" -> "PDF"
                n >= 4 && header[0] == 80.toByte() && header[1] == 75.toByte() &&
                    header[2] == 3.toByte() && header[3] == 4.toByte() -> "EPUB"
                else -> throw localFileProblem("请选择有效的 EPUB 或 PDF 文件")
            }
            val limit = if (format == "PDF") 256L * MIB else 32L * MIB
            var total = 0L
            FileOutputStream(temp).use { out ->
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(chunk)
                    if (count < 0) break
                    total += count
                    if (total > limit) throw localFileProblem("文件超过 ${limit / MIB} MB 导入上限")
                    hash.update(chunk, 0, count)
                    out.write(chunk, 0, count)
                }
                out.fd.sync()
            }
            format
        } ?: throw localFileProblem("无法读取所选文件")
        val digest = hash.digest()
        val bookId = type.lowercase() + "-" + digest.joinToString("") { "%02x".format(it) }
        val book = if (type == "EPUB") {
            val epub = PublicEpubArchive(temp.readBytes(), rejectFixedSpineItems = true)
            Book(bookId, epub.title.ifBlank { fallbackTitle }, epub.author, "本地 EPUB", "本地文件",
                epub.chapters.size, 0xFF6C7161, type, id)
        } else {
            val first = pdf.request(temp, 0)
            first.bitmap?.recycle()
            Book(bookId, fallbackTitle, "", "本地 PDF", "本地文件", first.pages, 0xFF6C7161, type, id)
        }
        val installedMatches = matchesInstalledCopy(file(bookId), temp.length(), digest)
        coroutineContext.ensureActive()
        return Prepared(book, temp, installedMatches)
    }

    // Called on IO while preparing; equal size alone does not establish integrity.
    private suspend fun matchesInstalledCopy(destination: File, size: Long, digest: ByteArray): Boolean {
        if (!destination.isFile || destination.length() != size) return false
        val hash = MessageDigest.getInstance("SHA-256")
        try {
            destination.inputStream().use { input ->
                val chunk = ByteArray(64 * 1024)
                var remaining = size
                while (remaining > 0) {
                    coroutineContext.ensureActive()
                    val count = input.read(chunk, 0, minOf(remaining, chunk.size.toLong()).toInt())
                    if (count < 0) return false
                    hash.update(chunk, 0, count)
                    remaining -= count
                }
                return input.read() == -1 && MessageDigest.isEqual(hash.digest(), digest)
            }
        } catch (e: FileNotFoundException) {
            // Explicit cleanup can remove the file while the import is being prepared.
            if (!destination.exists()) return false
            throw e
        }
    }

    // Final move and shelf update are serialized with starting explicit removal in the view model.
    @Synchronized
    fun commit(prepared: Prepared, alreadyOnShelf: Boolean, saveMembership: (Book) -> Boolean): ImportResult {
        val destination = file(prepared.book.id)
        val existed = destination.exists()
        var installedNew = false
        var committed = false
        try {
            val result = if (prepared.installedMatches && destination.isFile) {
                ImportResult.ALREADY_INTACT
            } else {
                try {
                    // Never delete an old file before the validated replacement is available.
                    Files.move(prepared.staging.toPath(), destination.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: IOException) {
                    throw localFileProblem("无法保存本地书籍，请重新导入")
                }
                installedNew = !existed
                if (archive?.first == prepared.book.id) archive = null
                if (pdfCount?.first == prepared.book.id) pdfCount = null
                if (alreadyOnShelf) ImportResult.REPAIRED else ImportResult.INSTALLED
            }
            committed = alreadyOnShelf || saveMembership(prepared.book)
            return if (committed) result else ImportResult.MEMBERSHIP_FAILED
        } finally {
            prepared.staging.delete()
            if (installedNew && !committed) destination.delete()
        }
    }

    override suspend fun chapters(bookId: String): List<ChapterRef> = withContext(Dispatchers.IO) {
        if (bookId.startsWith("epub-")) epub(bookId).chapters
        else List(pages(bookId)) { index -> pdfRef(bookId, index) }
    }

    // Presence only; valid bytes and page renderability are separate checks at import/read time.
    suspend fun hasCopy(bookId: String): Boolean = withContext(Dispatchers.IO) { file(bookId).isFile }

    // Called on IO from Settings. Never include the picker original or staging/raster files.
    fun storedCopyBytes(): Long {
        val copies = root.listFiles() ?: run {
            if (root.exists()) throw IOException("本地导入占用暂不可读")
            return 0L
        }
        return copies.asSequence()
            .filter { BOOK_ID.matches(it.name) && Files.isRegularFile(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }
            .sumOf { it.length() } // Concurrent cleanup of a file contributes zero.
    }

    suspend fun directory(bookId: String): List<DirectoryEntry> = withContext(Dispatchers.IO) {
        requireFile(bookId) // A cached archive or page count must not hide a missing copy on refresh.
        if (bookId.startsWith("epub-")) epub(bookId).directoryEntries
        else chapters(bookId).map { DirectoryEntry(it.id, it.title) }
    }

    override suspend fun chapter(bookId: String, chapterId: String): Chapter = withContext(Dispatchers.IO) {
        if (bookId.startsWith("epub-")) return@withContext epub(bookId).chapter(chapterId)
        val index = chapterId.substringAfterLast(':').toIntOrNull()
        if (index == null || index !in 0 until LOCAL_MAX_PDF_PAGES || pdfRef(bookId, index).id != chapterId)
            throw localFileProblem("原 PDF 页码无效，请从目录选择")
        val ref = pdfRef(bookId, index)
        val result = pdf.request(requireFile(bookId), index)
        val bitmap = result.bitmap ?: throw localFileProblem("此 PDF 页面无法显示")
        Chapter(ref.id, ref.title, emptyList(), headingOnly = true,
            graphics = listOf(ChapterGraphic(ref.id, 0, bitmap, ref.title)))
    }

    override suspend fun chapterLengths(bookId: String): List<Int> = withContext(Dispatchers.IO) {
        if (bookId.startsWith("epub-")) epub(bookId).lengths() else List(pages(bookId)) { 1 }
    }

    suspend fun thumbnail(bookId: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!bookId.startsWith("epub-")) return@withContext null
        try { epub(bookId).coverBytes()?.let { SafeRaster.decode(it) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    @Synchronized
    fun clear(bookId: String) {
        if (archive?.first == bookId) archive = null
        if (pdfCount?.first == bookId) pdfCount = null
        val file = file(bookId)
        if (file.exists() && !file.delete()) throw localFileProblem("本地副本未能删除")
    }

    @Synchronized
    private fun epub(bookId: String): PublicEpubArchive {
        archive?.takeIf { it.first == bookId }?.let { return it.second }
        return PublicEpubArchive(requireFile(bookId).readBytes()).also { archive = bookId to it }
    }

    private suspend fun pages(bookId: String): Int {
        synchronized(this) { pdfCount?.takeIf { it.first == bookId }?.let { return it.second } }
        return pdf.request(requireFile(bookId)).pages.also { synchronized(this) { pdfCount = bookId to it } }
    }

    private fun pdfRef(bookId: String, index: Int) = ChapterRef("pdf:$bookId:$index", "第 ${index + 1} 页")
    private fun requireFile(bookId: String): File = file(bookId).takeIf { it.isFile }
        ?: throw localFileProblem("本地副本已不存在，请重新导入原文件")
    private fun file(bookId: String): File {
        if (!BOOK_ID.matches(bookId)) throw localFileProblem("本地书籍标识无效")
        return File(root, bookId)
    }

    companion object {
        const val ID = "imported-books-v1"
        private const val MIB = 1024L * 1024
        private val BOOK_ID = Regex("(?:epub|pdf)-[0-9a-f]{64}")
    }
}
