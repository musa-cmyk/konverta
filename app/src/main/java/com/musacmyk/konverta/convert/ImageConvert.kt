package com.musacmyk.konverta.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import androidx.heifwriter.HeifWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageConvert {

    /** Decodes any picture Android can read (HEIC needs Android 9+), turned the right way up, at most [maxSide] px. */
    fun decode(context: Context, uri: Uri, maxSide: Int = 8192): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxSide) {
                    val f = maxSide.toFloat() / longest
                    decoder.setTargetSize(max(1, (w * f).roundToInt()), max(1, (h * f).roundToInt()))
                }
            }
        }
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) throw IOException("Gambar ini tidak bisa dibaca di Android versi ini")
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IOException("Gambar ini tidak bisa dibaca")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return bmp
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }

    /** JPG has no transparency: put transparent pictures on white instead of black. */
    private fun onWhite(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }

    fun writeJpg(bmp: Bitmap, out: OutputStream, quality: Int = 92) {
        val flat = onWhite(bmp)
        if (!flat.compress(Bitmap.CompressFormat.JPEG, quality, out)) throw IOException("Gagal menyimpan JPG")
        if (flat !== bmp) flat.recycle()
    }

    fun writePng(bmp: Bitmap, out: OutputStream) {
        if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("Gagal menyimpan PNG")
    }

    @Suppress("DEPRECATION")
    fun writeWebp(bmp: Bitmap, out: OutputStream) {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
        else Bitmap.CompressFormat.WEBP
        if (!bmp.compress(format, 90, out)) throw IOException("Gagal menyimpan WEBP")
    }

    /** HEIC needs Android 9+ and a phone with a HEVC encoder; most phones from 2018 on have one. */
    fun writeHeic(bmp: Bitmap, file: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) throw IOException("Simpan HEIC butuh Android 9 atau lebih baru")
        val flat = onWhite(bmp)
        try {
            val writer = HeifWriter.Builder(file.absolutePath, flat.width, flat.height, HeifWriter.INPUT_MODE_BITMAP)
                .setQuality(90)
                .build()
            try {
                writer.start()
                writer.addBitmap(flat)
                writer.stop(30_000)
            } finally {
                writer.close()
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("HP ini tidak bisa menyimpan HEIC (${e.message})", e)
        } finally {
            if (flat !== bmp) flat.recycle()
        }
    }

    /** All pictures, in the order chosen, into one A4 PDF: one picture per page, fitted with a small margin. */
    /** Photo of a page → straightened, cleaned, upright "scan" (see DocScanner). */
    fun scan(context: Context, src: Bitmap, mode: DocScanner.Mode): Bitmap {
        val px = IntArray(src.width * src.height)
        src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
        val readability = { p: DocScanner.Picture ->
            val b = Bitmap.createBitmap(p.argb, p.width, p.height, Bitmap.Config.ARGB_8888)
            try { Ocr.readability(context, b) } finally { b.recycle() }
        }
        val r = DocScanner.scan(DocScanner.Picture(src.width, src.height, px), mode, readability = readability)
        return Bitmap.createBitmap(r.argb, r.width, r.height, Bitmap.Config.ARGB_8888)
    }

    /** One scanned page per photo, each page sized to its sheet (A4 width), no margins. */
    suspend fun scanToPdf(
        context: Context,
        uris: List<Uri>,
        out: OutputStream,
        mode: DocScanner.Mode,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val doc = PdfDocument()
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            uris.forEachIndexed { i, uri ->
                ensureActive()
                val src = decode(context, uri, maxSide = 3200)
                val bmp = try { scan(context, src, mode) } finally { src.recycle() }
                val pageW = if (bmp.width > bmp.height) 842 else 595
                val pageH = max(1, (pageW.toFloat() * bmp.height / bmp.width).roundToInt())
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create())
                page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), paint)
                doc.finishPage(page)
                bmp.recycle()
                onProgress((i + 1f) / uris.size)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    suspend fun imagesToPdf(
        context: Context,
        uris: List<Uri>,
        out: OutputStream,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val doc = PdfDocument()
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            uris.forEachIndexed { i, uri ->
                ensureActive()
                val bmp = decode(context, uri, maxSide = 2000)
                val landscape = bmp.width > bmp.height
                val pageW = if (landscape) 842 else 595
                val pageH = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create())
                val margin = 24f
                val availW = pageW - 2 * margin
                val availH = pageH - 2 * margin
                val s = min(availW / bmp.width, availH / bmp.height)
                val w = bmp.width * s
                val h = bmp.height * s
                val left = (pageW - w) / 2
                val top = (pageH - h) / 2
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), paint)
                doc.finishPage(page)
                bmp.recycle()
                onProgress((i + 1f) / uris.size)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
