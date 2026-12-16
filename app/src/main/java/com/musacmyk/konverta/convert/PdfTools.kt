package com.musacmyk.konverta.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.markedcontent.BeginMarkedContentSequence
import com.tom_roush.pdfbox.contentstream.operator.markedcontent.BeginMarkedContentSequenceWithProperties
import com.tom_roush.pdfbox.contentstream.operator.markedcontent.EndMarkedContentSequence
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** PDF work that needs a real PDF library (Apache PDFBox, Android port): text, merge, split, compress. */
object PdfTools {
    @Volatile
    private var ready = false

    private fun init(context: Context) {
        if (!ready) {
            synchronized(this) {
                if (!ready) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    ready = true
                }
            }
        }
    }

    private fun open(context: Context, uri: Uri): PDDocument {
        init(context)
        val input: InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("PDF tidak bisa dibuka")
        val doc = try {
            input.use { PDDocument.load(it, MemoryUsageSetting.setupTempFileOnly()) }
        } catch (e: InvalidPasswordException) {
            throw IOException("PDF ini dikunci kata sandi")
        }
        // PDFs locked only against editing can still be read; drop that lock so text and pages come out.
        if (doc.isEncrypted) doc.setAllSecurityToBeRemoved(true)
        return doc
    }

    /**
     * Collects every glyph with its position and the marked content around it (ActualText spans, ReversedChars
     * blocks), for [LineBuilder]. It writes no text of its own.
     */
    private class GlyphCollector : PDFTextStripper() {
        val glyphs = ArrayList<LineBuilder.Glyph>()
        var marked = false
            private set
        private val stack = ArrayList<Triple<Int, Int, String?>>() // kind, id, actual text
        private var nextId = 0

        init {
            addOperator(BeginMarkedContentSequenceWithProperties())
            addOperator(BeginMarkedContentSequence())
            addOperator(EndMarkedContentSequence())
        }

        fun collect(doc: PDDocument, page: Int): List<LineBuilder.Glyph> {
            glyphs.clear()
            stack.clear()
            marked = false
            setStartPage(page)
            setEndPage(page)
            getText(doc)
            return glyphs
        }

        override fun beginMarkedContentSequence(tag: COSName?, properties: COSDictionary?) {
            nextId++
            val actual = (properties?.getDictionaryObject(COSName.ACTUAL_TEXT) as? COSString)?.string
            when {
                tag?.name == "ReversedChars" -> { stack.add(Triple(REV, nextId, null)); marked = true }
                actual != null -> { stack.add(Triple(SPAN, nextId, actual)); marked = true }
                else -> stack.add(Triple(OTHER, nextId, null))
            }
        }

        override fun endMarkedContentSequence() {
            if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
        }

        override fun processTextPosition(text: TextPosition) {
            val span = stack.lastOrNull { it.first == SPAN }
            val block = stack.lastOrNull { it.first == REV }
            val scale = max(abs(text.xScale), abs(text.yScale))
            val size = if (scale > 0f) scale else max(1f, text.fontSizeInPt)
            glyphs.add(
                LineBuilder.Glyph(
                    text = text.unicode ?: "",
                    x0 = text.xDirAdj,
                    x1 = text.xDirAdj + text.widthDirAdj,
                    y = text.yDirAdj,
                    size = size,
                    span = span?.second ?: -1,
                    actual = span?.third,
                    block = block?.second ?: -1,
                )
            )
        }

        companion object {
            const val OTHER = 0
            const val SPAN = 1
            const val REV = 2
        }
    }

    /**
     * Paragraphs of one page. PDFs that carry ActualText (Chrome, Android "Save as PDF", many web/AI tools) are
     * rebuilt from glyph positions, which keeps Arabic ligatures, harakat and word order intact; others use
     * PDFBox's own reading order.
     */
    private fun pageParagraphs(doc: PDDocument, page: Int, collector: GlyphCollector, strip: PDFTextStripper): Pair<List<String>, String> {
        val glyphs = collector.collect(doc, page)
        if (collector.marked) {
            val paras = LineBuilder.paragraphs(LineBuilder.lines(glyphs))
            return paras to paras.joinToString("\n")
        }
        strip.setStartPage(page)
        strip.setEndPage(page)
        val text = strip.getText(doc)
        return paragraphs(text) to text
    }

    private fun stripper(): PDFTextStripper = PDFTextStripper().apply {
        setSortByPosition(true)
        setLineSeparator("\n")
        setParagraphEnd(PARAGRAPH)
    }

    private const val PARAGRAPH = " "

    /** Lines that were only broken by the page width are joined back into one paragraph. */
    private fun paragraphs(pageText: String): List<String> =
        pageText.split(PARAGRAPH)
            .map { p ->
                p.trim()
                    .replace(Regex("(\\p{L})-\\n(\\p{Ll})"), "$1$2")
                    .replace(Regex("[ \\t]*\\n[ \\t]*"), " ")
                    .replace(Regex(" {2,}"), " ")
                    .trim()
            }
            .filter { it.isNotEmpty() }

    /**
     * PDFs whose fonts carry no character map give back symbols instead of letters (any script, often Arabic
     * from old typesetting tools). Such text is useless, so the page is better kept as a picture.
     */
    internal fun readable(text: String): Boolean {
        var letters = 0
        var junk = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when {
                cp == 0xFFFD || cp in 0xE000..0xF8FF || cp in 0xF0000..0x10FFFF -> junk++
                cp < 0x20 && cp != '\n'.code && cp != '\t'.code -> junk++
                Character.isLetterOrDigit(cp) -> letters++
            }
            i += Character.charCount(cp)
        }
        return letters >= 10 && junk * 5 < letters
    }

    // ------------------------------------------------------------------ PDF → DOCX

    /**
     * Text pages become editable paragraphs; pages without text (scans, photos) go in as pictures so nothing
     * is lost. Tables, columns and fonts are not kept: this is for getting the words back out.
     */
    suspend fun toDocx(context: Context, uri: Uri, out: OutputStream, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.Default) {
            val doc = open(context, uri)
            var renderer: PdfRenderer? = null
            var fd: ParcelFileDescriptor? = null
            val ocr = Ocr.Reader(context)
            try {
                val pages = doc.numberOfPages
                val strip = stripper()
                val collector = GlyphCollector()
                val writer = DocxWriter(out)
                for (p in 1..pages) {
                    ensureActive()
                    val (paras, text) = pageParagraphs(doc, p, collector, strip)
                    if (paras.sumOf { it.length } >= 20 && readable(text)) {
                        paras.forEach { writer.paragraph(it) }
                    } else {
                        if (renderer == null) {
                            fd = context.contentResolver.openFileDescriptor(uri, "r")
                                ?: throw IOException("PDF tidak bisa dibuka")
                            renderer = PdfRenderer(fd!!)
                        }
                        // A scanned page: read it with OCR; keep it as a picture only if OCR finds no words.
                        val read = ocrPage(renderer!!, p - 1, ocr)
                        if (OcrText.hasText(read)) {
                            OcrText.lines(read).filter { it.isNotBlank() }.forEach { writer.paragraph(it) }
                        } else {
                            val jpeg = renderPageJpeg(renderer!!, p - 1)
                            writer.jpeg(jpeg.first, jpeg.second, jpeg.third)
                            if (readable(text)) paras.forEach { writer.paragraph(it) }
                        }
                    }
                    if (p < pages) writer.pageBreak()
                    onProgress(p.toFloat() / pages)
                }
                writer.finish()
            } finally {
                ocr.close()
                runCatching { renderer?.close() }
                runCatching { fd?.close() }
                doc.close()
            }
        }

    /** Renders a page at OCR resolution (300 dpi, longest side at most 3500 px) and reads it. */
    private fun ocrPage(renderer: PdfRenderer, index: Int, ocr: Ocr.Reader): String {
        val bmp = renderer.openPage(index).use { page ->
            var scale = OcrText.DPI / 72f
            val longest = max(page.width, page.height) * scale
            if (longest > 3500f) scale *= 3500f / longest
            val w = max(1, (page.width * scale).roundToInt())
            val h = max(1, (page.height * scale).roundToInt())
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            b.eraseColor(Color.WHITE)
            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            b
        }
        return try {
            ocr.read(bmp)
        } finally {
            bmp.recycle()
        }
    }

    private fun renderPageJpeg(renderer: PdfRenderer, index: Int): Triple<ByteArray, Int, Int> {
        renderer.openPage(index).use { page ->
            var scale = 150f / 72f
            val longest = max(page.width, page.height) * scale
            if (longest > 1800f) scale *= 1800f / longest
            val w = max(1, (page.width * scale).roundToInt())
            val h = max(1, (page.height * scale).roundToInt())
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val buf = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, buf)
            bmp.recycle()
            // Word lays pictures out at 96 dpi; tell it the page size in those units.
            return Triple(buf.toByteArray(), (page.width * 96f / 72f).roundToInt(), (page.height * 96f / 72f).roundToInt())
        }
    }

    // ------------------------------------------------------------------ PDF → TXT

    suspend fun toText(context: Context, uri: Uri, out: OutputStream, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.Default) {
            val doc = open(context, uri)
            var renderer: PdfRenderer? = null
            var fd: ParcelFileDescriptor? = null
            val ocr = Ocr.Reader(context)
            try {
                val pages = doc.numberOfPages
                val strip = stripper()
                val collector = GlyphCollector()
                val sb = StringBuilder()
                for (p in 1..pages) {
                    ensureActive()
                    val (paras, text) = pageParagraphs(doc, p, collector, strip)
                    if (text.isNotBlank() && readable(text) && paras.sumOf { it.length } >= 20) {
                        paras.forEach { sb.append(it).append("\n\n") }
                    } else {
                        // Scanned page (or unreadable fonts): OCR it.
                        if (renderer == null) {
                            fd = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("PDF tidak bisa dibuka")
                            renderer = PdfRenderer(fd!!)
                        }
                        val read = ocrPage(renderer!!, p - 1, ocr)
                        if (OcrText.hasText(read)) sb.append(read).append("\n\n")
                        else if (readable(text)) paras.forEach { sb.append(it).append("\n\n") }
                    }
                    if (p < pages) sb.append("\n")
                    onProgress(p.toFloat() / pages)
                }
                if (sb.isBlank()) throw IOException("Tidak ada teks yang terbaca di PDF ini, juga dengan OCR.")
                out.write(sb.toString().trimEnd().plus("\n").toByteArray(Charsets.UTF_8))
            } finally {
                ocr.close()
                runCatching { renderer?.close() }
                runCatching { fd?.close() }
                doc.close()
            }
        }

    // ------------------------------------------------------------------ merge, split

    /** All PDFs, in the order chosen, into one. */
    suspend fun merge(context: Context, uris: List<Uri>, out: OutputStream, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            init(context)
            val streams = uris.map {
                context.contentResolver.openInputStream(it) ?: throw IOException("PDF tidak bisa dibuka")
            }
            try {
                onProgress(0.1f)
                val merger = PDFMergerUtility()
                streams.forEach { merger.addSource(it) }
                merger.setDestinationStream(out)
                try {
                    merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                } catch (e: InvalidPasswordException) {
                    throw IOException("Salah satu PDF dikunci kata sandi")
                }
                onProgress(1f)
            } finally {
                streams.forEach { runCatching { it.close() } }
            }
        }

    /** Every page as its own PDF, handed to [save] with its 1-based page number. */
    suspend fun split(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit,
        save: suspend (page: Int, doc: PDDocument) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val doc = open(context, uri)
        try {
            val parts = Splitter().split(doc)
            parts.forEachIndexed { i, part ->
                ensureActive()
                try {
                    save(i + 1, part)
                } finally {
                    part.close()
                }
                onProgress((i + 1f) / parts.size)
            }
        } finally {
            doc.close()
        }
    }

    // ------------------------------------------------------------------ compress

    /**
     * Shrinks the pictures inside the PDF (most PDF weight is scanned or photographed pages): each picture larger
     * than 1600 px is scaled down and saved as JPEG quality 60, but only when that is actually smaller.
     * Text stays text. Returns how many pictures were replaced.
     */
    suspend fun compress(context: Context, uri: Uri, out: OutputStream, onProgress: (Float) -> Unit): Int =
        withContext(Dispatchers.Default) {
            val doc = open(context, uri)
            var replaced = 0
            try {
                val pages = doc.numberOfPages
                doc.pages.forEachIndexed { i, page ->
                    ensureActive()
                    val res = page.resources
                    if (res != null) {
                        for (name in res.xObjectNames.toList()) {
                            val xo = runCatching { res.getXObject(name) }.getOrNull()
                            if (xo !is PDImageXObject) continue
                            if (xo.softMask != null || xo.mask != null) continue // keep transparency intact
                            if (xo.width * xo.height < 200_000) continue
                            val before = xo.cosObject.length
                            val bmp = runCatching { xo.image }.getOrNull() ?: continue
                            try {
                                val longest = max(bmp.width, bmp.height)
                                val scaled = if (longest > 1600) {
                                    val f = 1600f / longest
                                    Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * f).roundToInt()), max(1, (bmp.height * f).roundToInt()), true)
                                } else bmp
                                val flat = if (scaled.hasAlpha()) {
                                    val b = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
                                    android.graphics.Canvas(b).apply { drawColor(Color.WHITE); drawBitmap(scaled, 0f, 0f, null) }
                                    b
                                } else scaled
                                val smaller = JPEGFactory.createFromImage(doc, flat, 0.6f)
                                if (smaller.cosObject.length < before) {
                                    res.put(name, smaller)
                                    replaced++
                                }
                                if (flat !== scaled) flat.recycle()
                                if (scaled !== bmp) scaled.recycle()
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                    onProgress((i + 1f) / pages * 0.9f)
                }
                doc.save(out)
                onProgress(1f)
            } finally {
                doc.close()
            }
            replaced
        }
}
