package com.musacmyk.konverta.convert

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.OutputStream
import java.util.Locale
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One word read by OCR and where it stands in the picture (pixels, origin top-left). */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val confidence: Int)

/** Page size of a scan, in PDF points (portrait). F4 is the Indonesian folio, 215 × 330 mm. */
enum class Paper(val label: String, val width: Double, val height: Double) {
    ORIGINAL("Asli", 0.0, 0.0),
    A4("A4", 595.28, 841.89),
    F4("F4 / Folio", 609.45, 935.43),
}

/** How large the pages are stored: longest side in pixels and JPG quality. */
enum class ScanQuality(val label: String, val maxSide: Int, val jpeg: Int) {
    SMALL("Kecil", 1500, 60),
    MEDIUM("Sedang", 2200, 78),
    HIGH("Tinggi", 3000, 90),
}

/**
 * A small PDF writer for scans: one picture per page with, optionally, an invisible layer of OCR text on top so the
 * PDF can be searched and copied from. The text layer follows Tesseract's own approach: a font whose glyphs are all
 * empty, where every character code is simply its Unicode value, so Arabic and Latin both work.
 * Pages are written straight to [out], so a long document does not pile up in memory.
 */
class ScanPdfWriter(private val out: OutputStream) : Closeable {
    private var position = 0L
    private val offsets = HashMap<Int, Long>()
    private var nextId = FIRST_FREE
    private val pages = ArrayList<Int>()
    private var closed = false

    init {
        write("%PDF-1.5\n%\u00e2\u00e3\u00cf\u00d3\n")
    }

    /** A colour or grey page as JPG bytes. */
    fun addJpeg(width: Int, height: Int, jpeg: ByteArray, words: List<OcrWord>, paper: Paper) =
        addPage(width, height, "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode", jpeg, words, paper)

    /** A black-and-white page, one bit per pixel: sharp and very small. */
    fun addBlackWhite(p: DocScanner.Picture, words: List<OcrWord>, paper: Paper) =
        addPage(p.width, p.height, "/ColorSpace /DeviceGray /BitsPerComponent 1 /Filter /FlateDecode", deflate(packBits(p)), words, paper)

    private fun addPage(w: Int, h: Int, imageInfo: String, data: ByteArray, words: List<OcrWord>, paper: Paper) {
        // Page box: the chosen paper turned like the picture, or the picture's own shape at A4 width.
        val landscape = w > h
        val pw: Double
        val ph: Double
        if (paper == Paper.ORIGINAL) {
            pw = if (landscape) Paper.A4.height else Paper.A4.width
            ph = pw * h / w
        } else {
            pw = if (landscape) paper.height else paper.width
            ph = if (landscape) paper.width else paper.height
        }
        val s = min(pw / w, ph / h)
        val x0 = (pw - w * s) / 2
        val y0 = (ph - h * s) / 2

        val image = stream(newId(), "/Type /XObject /Subtype /Image /Width $w /Height $h $imageInfo", data)
        val content = StringBuilder()
        content.append("q ${n(w * s)} 0 0 ${n(h * s)} ${n(x0)} ${n(y0)} cm /Im0 Do Q\n")
        content.append(textLayer(words, s, x0, y0 + h * s))
        val body = stream(newId(), "/Filter /FlateDecode", deflate(content.toString().toByteArray(Charsets.ISO_8859_1)))
        val page = newId()
        obj(page, "<< /Type /Page /Parent $PAGES 0 R /MediaBox [0 0 ${n(pw)} ${n(ph)}] /Contents $body 0 R " +
            "/Resources << /XObject << /Im0 $image 0 R >> /Font << /F0 $FONT 0 R >> >> >>")
        pages += page
    }

    private fun textLayer(words: List<OcrWord>, s: Double, x0: Double, yTop: Double): String {
        if (words.isEmpty()) return ""
        val sb = StringBuilder("BT 3 Tr\n")
        for (line in lines(words).map { spread(it) }) {
            // One size and baseline per line, so selecting text in a viewer gives an even band.
            val top = line.minOf { it.top }
            val bottom = line.maxOf { it.bottom }
            val size = max(1.0, (bottom - top) * s)
            val base = yTop - bottom * s + size * 0.15
            for (word in line) {
                val rtl = word.text.any { isRtl(it) }
                val units = word.text.length // each code is half an em wide
                val stretch = (word.right - word.left) * s / (units * size * 0.5) * 100
                if (stretch <= 0) continue
                // Right-to-left words start at their right edge and run left.
                val x = x0 + (if (rtl) word.right else word.left) * s
                sb.append("/F0 ${n(size)} Tf ${n(stretch)} Tz ${if (rtl) "-1" else "1"} 0 0 1 ${n(x)} ${n(base)} Tm <")
                for (c in word.text) sb.append(String.format(Locale.ROOT, "%04X", c.code))
                sb.append("0020> Tj\n")
            }
        }
        return sb.append("ET\n").toString()
    }

    override fun close() {
        if (closed) return
        closed = true
        obj(CATALOG, "<< /Type /Catalog /Pages $PAGES 0 R >>")
        obj(PAGES, "<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>")
        obj(FONT, "<< /Type /Font /Subtype /Type0 /BaseFont /GlyphLessFont /Encoding /Identity-H " +
            "/DescendantFonts [$CID_FONT 0 R] /ToUnicode $TO_UNICODE 0 R >>")
        obj(CID_FONT, "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /GlyphLessFont /CIDToGIDMap $CID_MAP 0 R " +
            "/CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor $DESCRIPTOR 0 R /DW 500 >>")
        // Every character uses the same empty glyph, number 1.
        stream(CID_MAP, "/Filter /FlateDecode", deflate(ByteArray(2 * 65536) { (it and 1).toByte() }))
        stream(TO_UNICODE, "", TO_UNICODE_MAP.toByteArray(Charsets.ISO_8859_1))
        obj(DESCRIPTOR, "<< /Type /FontDescriptor /FontName /GlyphLessFont /Flags 5 /FontBBox [0 0 500 1000] /Ascent 1000 " +
            "/CapHeight 1000 /Descent -1 /ItalicAngle 0 /StemV 80 /FontFile2 $FONT_FILE 0 R >>")
        val ttf = ScanPdfWriter::class.java.getResourceAsStream("/scan/glyphless.ttf")!!.use { it.readBytes() }
        stream(FONT_FILE, "/Length1 ${ttf.size}", ttf)
        obj(INFO, "<< /Producer (Konverta) /Creator (Konverta) >>")

        val xref = position
        write("xref\n0 $nextId\n0000000000 65535 f \n")
        for (id in 1 until nextId) write(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.getValue(id)))
        write("trailer\n<< /Size $nextId /Root $CATALOG 0 R /Info $INFO 0 R >>\nstartxref\n$xref\n%%EOF\n")
        out.flush()
    }

    private fun newId() = nextId++

    private fun obj(id: Int, body: String) {
        offsets[id] = position
        write("$id 0 obj\n$body\nendobj\n")
    }

    private fun stream(id: Int, dict: String, data: ByteArray): Int {
        offsets[id] = position
        write("$id 0 obj\n<< $dict /Length ${data.size} >>\nstream\n")
        write(data)
        write("\nendstream\nendobj\n")
        return id
    }

    private fun write(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))

    private fun write(b: ByteArray) {
        out.write(b)
        position += b.size
    }

    companion object {
        private const val CATALOG = 1
        private const val PAGES = 2
        private const val FONT = 3
        private const val CID_FONT = 4
        private const val CID_MAP = 5
        private const val TO_UNICODE = 6
        private const val DESCRIPTOR = 7
        private const val FONT_FILE = 8
        private const val INFO = 9
        private const val FIRST_FREE = 10

        private const val TO_UNICODE_MAP = "/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n" +
            "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n" +
            "/CMapName /Adobe-Identify-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n" +
            "1 beginbfrange\n<0000> <FFFF> <0000>\nendbfrange\nendcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n"

        private fun n(v: Double): String = String.format(Locale.ROOT, "%.3f", v)

        private fun isRtl(c: Char) = c in '\u0590'..'\u08FF' || c in '\uFB1D'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

        private fun deflate(data: ByteArray): ByteArray =
            ByteArrayOutputStream().also { bytes -> DeflaterOutputStream(bytes).use { it.write(data) } }.toByteArray()

        /** 1 = white; each row starts on a new byte. */
        internal fun packBits(p: DocScanner.Picture): ByteArray {
            val row = (p.width + 7) / 8
            val out = ByteArray(row * p.height)
            for (y in 0 until p.height) for (x in 0 until p.width) {
                if ((p.argb[y * p.width + x] shr 8) and 255 >= 128) {
                    val i = y * row + x / 8
                    out[i] = (out[i].toInt() or (0x80 shr (x and 7))).toByte()
                }
            }
            return out
        }

        /**
         * OCR sometimes gives overlapping or swapped boxes for the words of a line (mostly in Arabic), which would
         * scramble the text when it is copied. Then the words share the line's width in reading order instead.
         */
        internal fun spread(line: List<OcrWord>): List<OcrWord> {
            if (line.size < 2) return line
            val rtl = line.count { w -> w.text.any { isRtl(it) } } * 2 > line.size
            val height = line.maxOf { it.bottom } - line.minOf { it.top }
            val ordered = line.zipWithNext().all { (a, b) ->
                if (rtl) b.right <= a.left + height / 3 else b.left >= a.right - height / 3
            }
            // Arabic text with Latin words or numbers inside runs both ways; leave those boxes alone.
            val mixed = line.any { w -> w.text.any { isRtl(it) } } && line.any { w -> w.text.none { isRtl(it) } }
            if (ordered || mixed) return line
            val left = line.minOf { it.left }
            val right = line.maxOf { it.right }
            val unit = (right - left).toDouble() / (line.sumOf { it.text.length } + line.size - 1)
            var at = 0
            return line.map { w ->
                val from = at * unit
                val to = (at + w.text.length) * unit
                at += w.text.length + 1
                if (rtl) w.copy(left = (right - to).toInt(), right = (right - from).toInt())
                else w.copy(left = (left + from).toInt(), right = (left + to).toInt())
            }
        }

        /** Words come in reading order; a new line starts when a word no longer overlaps the line's height. */
        internal fun lines(words: List<OcrWord>): List<List<OcrWord>> {
            val out = ArrayList<MutableList<OcrWord>>()
            for (w in words) {
                val last = out.lastOrNull()?.last()
                val same = last != null &&
                    abs((w.top + w.bottom) - (last.top + last.bottom)) / 2 < min(w.bottom - w.top, last.bottom - last.top).coerceAtLeast(6) * 0.7
                if (same) out.last() += w else out += mutableListOf(w)
            }
            return out
        }
    }
}
