package com.musacmyk.konverta.desktop.engine

import com.musacmyk.konverta.convert.DocxWriter
import com.musacmyk.konverta.convert.LineBuilder
import com.musacmyk.konverta.convert.OcrText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.pdfbox.contentstream.operator.markedcontent.BeginMarkedContentSequence
import org.apache.pdfbox.contentstream.operator.markedcontent.BeginMarkedContentSequenceWithProperties
import org.apache.pdfbox.contentstream.operator.markedcontent.EndMarkedContentSequence
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSString
import org.apache.pdfbox.io.MemoryUsageSetting
import org.apache.pdfbox.multipdf.PDFMergerUtility
import org.apache.pdfbox.multipdf.Splitter
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** PDF work on the desktop with Apache PDFBox (the same library the phone uses, desktop edition). */
object DesktopPdf {

    private fun open(file: File): PDDocument {
        val doc = try {
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
        } catch (e: InvalidPasswordException) {
            throw IOException("PDF ini dikunci kata sandi")
        }
        if (doc.isEncrypted) doc.setAllSecurityToBeRemoved(true)
        return doc
    }

    // ------------------------------------------------------------------ reading text (same rules as the phone)

    private const val PARAGRAPH = " "

    private fun stripper(): PDFTextStripper = PDFTextStripper().apply {
        sortByPosition = true
        lineSeparator = "\n"
        paragraphEnd = PARAGRAPH
    }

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

    /** Letters versus symbols from fonts without a character map; a page of symbols is kept as a picture. */
    fun readable(text: String): Boolean {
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

    /** Glyphs with positions and their ActualText / ReversedChars marks, for [LineBuilder]. */
    private class GlyphCollector : PDFTextStripper() {
        val glyphs = ArrayList<LineBuilder.Glyph>()
        var marked = false
            private set
        private val stack = ArrayList<Triple<Int, Int, String?>>()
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
            startPage = page
            endPage = page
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
            glyphs.add(
                LineBuilder.Glyph(
                    text.unicode ?: "",
                    text.xDirAdj,
                    text.xDirAdj + text.widthDirAdj,
                    text.yDirAdj,
                    if (scale > 0f) scale else max(1f, text.fontSizeInPt),
                    span?.second ?: -1,
                    span?.third,
                    block?.second ?: -1,
                )
            )
        }

        companion object {
            const val OTHER = 0
            const val SPAN = 1
            const val REV = 2
        }
    }

    private fun pageParagraphs(doc: PDDocument, page: Int, collector: GlyphCollector, strip: PDFTextStripper): Pair<List<String>, String> {
        val glyphs = collector.collect(doc, page)
        if (collector.marked) {
            val paras = LineBuilder.paragraphs(LineBuilder.lines(glyphs))
            return paras to paras.joinToString("\n")
        }
        strip.startPage = page
        strip.endPage = page
        val text = strip.getText(doc)
        return paragraphs(text) to text
    }

    // ------------------------------------------------------------------ PDF → DOCX / TXT

    suspend fun toDocx(file: File, out: OutputStream, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
        open(file).use { doc ->
            val pages = doc.numberOfPages
            val strip = stripper()
            val collector = GlyphCollector()
            val renderer = PDFRenderer(doc)
            val ocr = DesktopOcr.Reader()
            val writer = DocxWriter(out)
            for (p in 1..pages) {
                ensureActive()
                val (paras, text) = pageParagraphs(doc, p, collector, strip)
                if (paras.sumOf { it.length } >= 20 && readable(text)) {
                    paras.forEach { writer.paragraph(it) }
                    if (p < pages) writer.pageBreak()
                    onProgress(p.toFloat() / pages)
                    continue
                }
                // A scanned page: read it with OCR; keep it as a picture only if OCR finds no words.
                val read = ocr.read(ocrImage(renderer, doc, p - 1))
                if (OcrText.hasText(read)) {
                    OcrText.lines(read).filter { it.isNotBlank() }.forEach { writer.paragraph(it) }
                } else {
                    val page = doc.getPage(p - 1)
                    val box = page.cropBox
                    val img = renderer.renderImageWithDPI(p - 1, 150f, ImageType.RGB)
                    val buf = ByteArrayOutputStream()
                    ImageIO.write(img, "jpg", buf)
                    writer.jpeg(buf.toByteArray(), (box.width * 96f / 72f).roundToInt(), (box.height * 96f / 72f).roundToInt())
                    if (readable(text)) paras.forEach { writer.paragraph(it) }
                }
                if (p < pages) writer.pageBreak()
                onProgress(p.toFloat() / pages)
            }
            writer.finish()
        }
    }

    suspend fun toText(file: File, out: OutputStream, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
        open(file).use { doc ->
            val pages = doc.numberOfPages
            val strip = stripper()
            val collector = GlyphCollector()
            val renderer = PDFRenderer(doc)
            val ocr = DesktopOcr.Reader()
            val sb = StringBuilder()
            for (p in 1..pages) {
                ensureActive()
                val (paras, text) = pageParagraphs(doc, p, collector, strip)
                if (text.isNotBlank() && readable(text) && paras.sumOf { it.length } >= 20) {
                    paras.forEach { sb.append(it).append("\n\n") }
                } else {
                    // Scanned page (or unreadable fonts): OCR it.
                    val read = ocr.read(ocrImage(renderer, doc, p - 1))
                    if (OcrText.hasText(read)) sb.append(read).append("\n\n")
                    else if (readable(text)) paras.forEach { sb.append(it).append("\n\n") }
                }
                onProgress(p.toFloat() / pages)
            }
            if (sb.isBlank()) throw IOException("Tidak ada teks yang terbaca di PDF ini, juga dengan OCR.")
            out.write(sb.toString().trimEnd().plus("\n").toByteArray(Charsets.UTF_8))
        }
    }

    /** A page at OCR resolution (300 dpi, longest side at most 3500 px), in grey. */
    private fun ocrImage(renderer: PDFRenderer, doc: PDDocument, index: Int): BufferedImage {
        val box = doc.getPage(index).cropBox
        var dpi = OcrText.DPI
        val longest = max(box.width, box.height) / 72f * dpi
        if (longest > 3500f) dpi *= 3500f / longest
        return renderer.renderImageWithDPI(index, dpi, ImageType.GRAY)
    }

    // ------------------------------------------------------------------ pages → pictures

    /** Every page at about 150 dpi (longest side at most 2480 px), handed to [save] with its 1-based number. */
    suspend fun pages(file: File, onProgress: (Float) -> Unit, save: suspend (page: Int, img: BufferedImage) -> Unit) =
        withContext(Dispatchers.Default) {
            open(file).use { doc ->
                val renderer = PDFRenderer(doc)
                val n = doc.numberOfPages
                for (i in 0 until n) {
                    ensureActive()
                    val box = doc.getPage(i).cropBox
                    var dpi = 150f
                    val longest = max(box.width, box.height) / 72f * dpi
                    if (longest > 2480f) dpi *= 2480f / longest
                    save(i + 1, renderer.renderImageWithDPI(i, dpi, ImageType.RGB))
                    onProgress((i + 1f) / n)
                }
            }
        }

    // ------------------------------------------------------------------ merge, split, compress

    suspend fun merge(files: List<File>, out: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val merger = PDFMergerUtility()
        files.forEach { merger.addSource(it) }
        merger.destinationFileName = out.absolutePath
        onProgress(0.1f)
        try {
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        } catch (e: InvalidPasswordException) {
            throw IOException("Salah satu PDF dikunci kata sandi")
        }
        onProgress(1f)
    }

    suspend fun split(file: File, onProgress: (Float) -> Unit, save: suspend (page: Int, doc: PDDocument) -> Unit) =
        withContext(Dispatchers.IO) {
            open(file).use { doc ->
                val parts = Splitter().split(doc)
                parts.forEachIndexed { i, part ->
                    ensureActive()
                    part.use { save(i + 1, it) }
                    onProgress((i + 1f) / parts.size)
                }
            }
        }

    /** Pictures above 1600 px are scaled down and saved as JPEG quality 60 when that is smaller. Text stays text. */
    suspend fun compress(file: File, out: File, onProgress: (Float) -> Unit): Int = withContext(Dispatchers.Default) {
        var replaced = 0
        open(file).use { doc ->
            val pages = doc.numberOfPages
            doc.pages.forEachIndexed { i, page ->
                ensureActive()
                val res = page.resources
                if (res != null) {
                    for (name in res.xObjectNames.toList()) {
                        val xo = runCatching { res.getXObject(name) }.getOrNull()
                        if (xo !is PDImageXObject) continue
                        if (xo.softMask != null || xo.mask != null) continue
                        if (xo.width * xo.height < 200_000) continue
                        val before = xo.cosObject.length
                        val img = runCatching { xo.image }.getOrNull() ?: continue
                        val flat = flatten(img, 1600)
                        val smaller = JPEGFactory.createFromImage(doc, flat, 0.6f)
                        if (smaller.cosObject.length < before) {
                            res.put(name, smaller)
                            replaced++
                        }
                    }
                }
                onProgress((i + 1f) / pages * 0.9f)
            }
            doc.save(out)
            onProgress(1f)
        }
        replaced
    }

    /** RGB copy on white, scaled so the longest side is at most [maxSide]. */
    fun flatten(src: BufferedImage, maxSide: Int): BufferedImage {
        val longest = max(src.width, src.height)
        val f = if (longest > maxSide) maxSide.toFloat() / longest else 1f
        val w = max(1, (src.width * f).roundToInt())
        val h = max(1, (src.height * f).roundToInt())
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)
        g.drawImage(src, 0, 0, w, h, null)
        g.dispose()
        return out
    }
}
