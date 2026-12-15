package app.leafreader.data

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import androidx.core.os.BundleCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal data class LocalPdfResult(val pages: Int, val bitmap: Bitmap?)

private const val REQUEST = 1
private const val RESPONSE = 2
private const val OK = 0
private const val INVALID = 1
private const val LOCKED = 2
internal const val LOCAL_MAX_PDF_PAGES = 10_000
private const val MAX_DIMENSION = 2400
private data class PdfReply(val status:Int, val pages:Int, val width:Int, val height:Int)

/**
 * Platform PDF parser runs with an isolated UID and no permissions. It receives only a read-only
 * descriptor for the selected document and a writable temporary output descriptor.
 */
class LocalPdfRendererService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what != REQUEST) return@Handler false
        val data = message.data
        val input = BundleCompat.getParcelable(data, "input", ParcelFileDescriptor::class.java)
        val output = BundleCompat.getParcelable(data, "output", ParcelFileDescriptor::class.java)
        val page = message.arg1
        val reply = message.replyTo
        executor.execute {
            var status = INVALID
            var pages = 0
            var width = 0
            var height = 0
            try {
                if (input != null) {
                    // Duplicate: PdfRenderer owns its descriptor on successful construction.
                    val owned = ParcelFileDescriptor.dup(input.fileDescriptor)
                    @Suppress("TooGenericExceptionCaught")
                    val renderer = try { PdfRenderer(owned) }
                    catch (e: Exception) { owned.close(); throw e }
                    renderer.use {
                        pages = it.pageCount
                        require(pages in 1..LOCAL_MAX_PDF_PAGES)
                        if (page >= 0) {
                            require(page < pages && output != null)
                            it.openPage(page).use { pdfPage ->
                                require(pdfPage.width > 0 && pdfPage.height > 0)
                                val scale = MAX_DIMENSION.toFloat() / maxOf(pdfPage.width, pdfPage.height)
                                val w = (pdfPage.width * scale).roundToInt().coerceIn(1, MAX_DIMENSION)
                                val h = (pdfPage.height * scale).roundToInt().coerceIn(1, MAX_DIMENSION)
                                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                try {
                                    image.eraseColor(Color.WHITE)
                                    val matrix = Matrix().apply { setScale(scale, scale) }
                                    pdfPage.render(image, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(output.fileDescriptor)).use { out ->
                                        val pixels = java.nio.ByteBuffer.allocate(image.byteCount)
                                        image.copyPixelsToBuffer(pixels)
                                        out.write(pixels.array())
                                    }
                                    width = w
                                    height = h
                                } finally { image.recycle() }
                            }
                        }
                        status = OK
                    }
                }
            } catch (_: SecurityException) { status = LOCKED }
              catch (_: Exception) { status = INVALID }
            finally {
                runCatching { input?.close() }
                runCatching { output?.close() }
                runCatching {
                    reply?.send(Message.obtain(null, RESPONSE, status, pages).apply {
                        this.data = Bundle().apply { putInt("width", width); putInt("height", height) }
                    })
                }
            }
        }
        true
    })
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onDestroy() { executor.shutdown(); super.onDestroy() }
}

internal class IsolatedLocalPdfRenderer(private val context: Context) {
    // The caller runs on Dispatchers.IO. Do not send file paths or share storage with the service.
    suspend fun request(file: File, page: Int = -1): LocalPdfResult {
        val scratch = if (page >= 0) File.createTempFile("pdf-page-", ".tmp", context.cacheDir) else null
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { input ->
                val output = scratch?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_WRITE) }
                output.use {
                    val response = exchange(input, output, page)
                    if (response.status == LOCKED) throw localFileProblem("暂不支持有密码保护的 PDF")
                    if (response.status != OK || response.pages !in 1..LOCAL_MAX_PDF_PAGES)
                        throw localFileProblem("PDF 已损坏、页数过多或无法读取")
                    return LocalPdfResult(response.pages, scratch?.let { decodeScratch(it, response.width, response.height) })
                }
            }
        } finally { scratch?.delete() }
    }

    private fun decodeScratch(scratch: File, width: Int, height: Int): Bitmap {
        if (width !in 1..MAX_DIMENSION || height !in 1..MAX_DIMENSION)
            throw localFileProblem("PDF 页面尺寸无效")
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            RandomAccessFile(scratch, "r").use { raw ->
                val size = image.byteCount.toLong()
                if (raw.length() != size) throw localFileProblem("PDF 页面数据不完整")
                image.copyPixelsFromBuffer(raw.channel.map(FileChannel.MapMode.READ_ONLY, 0, size))
            }
            return image
        } catch (e:Exception) {
            image.recycle()
            throw e
        }
    }

    private suspend fun exchange(input: ParcelFileDescriptor, output: ParcelFileDescriptor?, page: Int): PdfReply {
        val result = CompletableDeferred<PdfReply>()
        val receiver = Messenger(Handler(Looper.getMainLooper()) { msg ->
            if (msg.what == RESPONSE) result.complete(PdfReply(msg.arg1, msg.arg2, msg.data.getInt("width"), msg.data.getInt("height")))
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                if (!result.isActive) return
                try {
                    Messenger(service).send(Message.obtain(null, REQUEST, page, 0).apply {
                        replyTo = receiver
                        this.data = Bundle().apply {
                            putParcelable("input", input)
                            putParcelable("output", output)
                        }
                    })
                } catch (_: Exception) { fail() }
            }
            override fun onServiceDisconnected(name: ComponentName) = fail()
            override fun onBindingDied(name: ComponentName) = fail()
            override fun onNullBinding(name: ComponentName) = fail()
            private fun fail() { result.completeExceptionally(IOException("PDF 渲染服务未能启动或已退出")) }
        }
        if (!context.bindService(Intent(context, LocalPdfRendererService::class.java), connection, Context.BIND_AUTO_CREATE))
            throw localFileProblem("PDF 渲染服务无法启动")
        try { return withTimeout(30_000) { result.await() } }
        catch (_: TimeoutCancellationException) { throw localFileProblem("PDF 处理超时") }
        finally {
            result.cancel()
            context.unbindService(connection)
        }
    }
}
