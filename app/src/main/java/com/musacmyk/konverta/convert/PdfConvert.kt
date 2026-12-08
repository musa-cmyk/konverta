package com.musacmyk.konverta.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PdfConvert {

    /**
     * Renders every page of a PDF to a picture (about 150 dpi, longest side at most 2480 px) and hands each one
     * to [save] with its 1-based page number.
     */
    suspend fun pages(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit,
        save: suspend (page: Int, bitmap: Bitmap) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("PDF tidak bisa dibuka")
        val renderer = try {
            PdfRenderer(fd)
        } catch (e: SecurityException) {
            fd.close()
            throw IOException("PDF ini dikunci kata sandi")
        } catch (e: Exception) {
            fd.close()
            throw IOException("PDF ini rusak atau tidak didukung")
        }
        try {
            val count = renderer.pageCount
            for (i in 0 until count) {
                ensureActive()
                val bmp = renderer.openPage(i).use { page ->
                    var scale = 150f / 72f
                    val longest = max(page.width, page.height) * scale
                    if (longest > 2480f) scale *= 2480f / longest
                    val w = max(1, (page.width * scale).roundToInt())
                    val h = max(1, (page.height * scale).roundToInt())
                    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    b.eraseColor(Color.WHITE)
                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    b
                }
                try {
                    save(i + 1, bmp)
                } finally {
                    bmp.recycle()
                }
                onProgress((i + 1f) / count)
            }
        } finally {
            renderer.close()
            fd.close()
        }
    }

    /** Plain text onto A4 pages (11 pt, 50 pt margins), split between whole lines. */
    suspend fun textToPdf(text: String, out: OutputStream, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
        val pageW = 595
        val pageH = 842
        val margin = 50
        val contentW = pageW - 2 * margin
        val contentH = pageH - 2 * margin
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f
        }
        val body = text.replace("\r\n", "\n").replace('\r', '\n').ifEmpty { " " }
        val layout = StaticLayout.Builder.obtain(body, 0, body.length, paint, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1f)
            .setIncludePad(false)
            .build()
        val doc = PdfDocument()
        try {
            var line = 0
            var pageNo = 1
            while (line < layout.lineCount) {
                ensureActive()
                val first = line
                val top = layout.getLineTop(first)
                while (line < layout.lineCount && layout.getLineBottom(line) - top <= contentH) line++
                if (line == first) line++ // a single line taller than the page: put it on its own page
                val bottom = layout.getLineBottom(line - 1)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                c.save()
                c.translate(margin.toFloat(), (margin - top).toFloat())
                c.clipRect(0, top, contentW, bottom)
                layout.draw(c)
                c.restore()
                doc.finishPage(page)
                pageNo++
                onProgress(min(1f, line.toFloat() / layout.lineCount))
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    fun readText(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("File tidak bisa dibaca")
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        return String(bytes, start, bytes.size - start, Charsets.UTF_8)
    }
}
