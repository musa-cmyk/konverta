package com.musacmyk.konverta.desktop.engine

import com.musacmyk.konverta.convert.DocScanner
import com.musacmyk.konverta.convert.PagePlan
import com.musacmyk.konverta.convert.ScanJob
import com.musacmyk.konverta.convert.ScanOptions
import com.musacmyk.konverta.convert.DocxText
import com.musacmyk.konverta.convert.DocxWriter
import com.musacmyk.konverta.convert.OcrText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale

enum class Kind { VIDEO, AUDIO, IMAGE, PDF, TEXT, DOCX, OTHER }

class InputFile(val file: File, val kind: Kind, val durationMs: Long) {
    val name: String get() = file.name
    val size: Long get() = file.length()
}

/** The donut's slices on the desktop: the same as on the phone, except HEIC output (Windows has no encoder). */
enum class Action(
    val label: String,
    val sub: String,
    val kinds: Set<Kind>,
    val combines: Boolean = false,
    val minFiles: Int = 1,
    val clippable: Boolean = false,
) {
    MP3("MP3", "192 kbps", setOf(Kind.VIDEO, Kind.AUDIO), clippable = true),
    MP3_HQ("MP3", "320 kbps", setOf(Kind.VIDEO, Kind.AUDIO), clippable = true),
    MP3_SMALL("MP3", "128 kbps", setOf(Kind.VIDEO, Kind.AUDIO), clippable = true),
    M4A("M4A", "AAC", setOf(Kind.VIDEO, Kind.AUDIO), clippable = true),
    MP4("MP4", "H.264", setOf(Kind.VIDEO), clippable = true),
    MP4_720("MP4", "720p", setOf(Kind.VIDEO), clippable = true),
    COMPRESS("Kompres", "video", setOf(Kind.VIDEO), clippable = true),
    WHATSAPP("WhatsApp", "≤ 15 MB", setOf(Kind.VIDEO), clippable = true),
    MUTE("Bisu", "tanpa suara", setOf(Kind.VIDEO), clippable = true),
    GIF("GIF", "480 px", setOf(Kind.VIDEO), clippable = true),

    JPG("JPG", "foto", setOf(Kind.IMAGE)),
    PNG("PNG", "", setOf(Kind.IMAGE)),
    WEBP("WEBP", "", setOf(Kind.IMAGE)),
    SHRINK("Kecilkan", "1920 px", setOf(Kind.IMAGE)),
    IMAGES_PDF("PDF", "gabung", setOf(Kind.IMAGE), combines = true),
    /** Opens the "Atur scan" screen; saving happens from there. */
    SCAN("Scan", "dokumen", setOf(Kind.IMAGE), combines = true),
    IMAGE_OCR_TXT("Teks", "OCR", setOf(Kind.IMAGE)),
    IMAGE_OCR_DOCX("DOCX", "OCR", setOf(Kind.IMAGE)),

    PDF_DOCX("DOCX", "Word", setOf(Kind.PDF)),
    PDF_TXT("TXT", "teks", setOf(Kind.PDF)),
    PDF_PNG("PNG", "per hal.", setOf(Kind.PDF)),
    PDF_JPG("JPG", "per hal.", setOf(Kind.PDF)),
    PDF_MERGE("Gabung", "PDF", setOf(Kind.PDF), combines = true, minFiles = 2),
    PDF_SPLIT("Pisah", "per hal.", setOf(Kind.PDF)),
    PDF_COMPRESS("Kompres", "PDF", setOf(Kind.PDF)),

    TEXT_PDF("PDF", "", setOf(Kind.TEXT)),
    TEXT_DOCX("DOCX", "Word", setOf(Kind.TEXT)),
    DOCX_PDF("PDF", "teks", setOf(Kind.DOCX)),
    DOCX_TXT("TXT", "", setOf(Kind.DOCX)),
    ;

    companion object {
        fun forFiles(files: List<InputFile>): List<Action> {
            if (files.isEmpty()) return emptyList()
            val kinds = files.map { it.kind }.toSet()
            if (Kind.OTHER in kinds) return emptyList()
            return entries.filter { it.kinds.containsAll(kinds) && files.size >= it.minFiles }
        }
    }
}

data class Outcome(val results: List<File>, val errors: List<String>)

object DesktopConverters {
    private val videoExt = setOf("mp4", "m4v", "mov", "mkv", "webm", "3gp", "3g2", "avi", "ts", "mts", "m2ts", "mpg", "mpeg", "wmv", "flv", "vob")
    private val audioExt = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "wma", "aiff", "aif", "ac3", "mka")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif", "tif", "tiff")
    private val textExt = setOf("txt", "md", "markdown", "csv", "log", "json", "xml", "srt")

    const val GIF_FPS = 10
    const val GIF_MAX_SECONDS = 15
    const val GIF_MAX_CLIP_SECONDS = 30
    private const val WHATSAPP_BYTES = 15L * 1024 * 1024

    fun kindOf(file: File): Kind = when (file.extension.lowercase(Locale.ROOT)) {
        "docx" -> Kind.DOCX
        "pdf" -> Kind.PDF
        in videoExt -> Kind.VIDEO
        in audioExt -> Kind.AUDIO
        in imageExt -> Kind.IMAGE
        in textExt -> Kind.TEXT
        else -> Kind.OTHER
    }

    fun describe(file: File): InputFile {
        val kind = kindOf(file)
        val duration = if (kind == Kind.VIDEO || kind == Kind.AUDIO) runCatching { Ffmpeg.probe(file).durationMs }.getOrDefault(0L) else 0L
        return InputFile(file, kind, duration)
    }

    fun base(name: String): String = name.substringBeforeLast('.', name).ifBlank { "hasil" }

    /** Next to the original, like Filee; "name (1).ext" when taken; the user's Downloads\Konverta if read-only. */
    fun target(source: File, name: String): File {
        val dir = source.absoluteFile.parentFile?.takeIf { it.canWrite() }
            ?: File(System.getProperty("user.home"), "Downloads${File.separator}Konverta").apply { mkdirs() }
        var f = File(dir, name)
        var i = 1
        val b = base(name)
        val ext = name.substringAfterLast('.', "")
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$b ($i)" else "$b ($i).$ext")
            i++
        }
        return f
    }

    suspend fun run(action: Action, files: List<InputFile>, clip: Clip?, progress: (Float, String) -> Unit): Outcome {
        val results = ArrayList<File>()
        val errors = ArrayList<String>()
        val work = File(System.getProperty("java.io.tmpdir"), "konverta-${System.nanoTime()}").apply { mkdirs() }
        try {
            if (action.combines) {
                val first = files.first().file
                val name = when {
                    action == Action.PDF_MERGE -> "Gabungan ${files.size} PDF.pdf"
                    files.size == 1 -> base(first.name) + ".pdf"
                    else -> "Gabungan ${files.size} gambar.pdf"
                }
                val out = target(first, name)
                try {
                    when (action) {
                        Action.PDF_MERGE -> DesktopPdf.merge(files.map { it.file }, out) { progress(it, "Menggabungkan PDF") }
                        else -> DesktopImages.toPdf(files.map { it.file }, out, work) { progress(it, "Menyusun PDF") }
                    }
                    results += out
                } catch (e: CancellationException) {
                    out.delete(); throw e
                } catch (e: Throwable) {
                    out.delete(); errors += message(e)
                }
                return Outcome(results, errors)
            }
            files.forEachIndexed { index, f ->
                val label = if (files.size > 1) "${index + 1}/${files.size} · ${f.name}" else f.name
                progress(index.toFloat() / files.size, label)
                val made = ArrayList<File>()
                try {
                    val c = if (action.clippable && files.size == 1) clip else null
                    convertOne(action, f, c, work, made) { p -> progress((index + p.coerceIn(0f, 1f)) / files.size, label) }
                    results += made
                } catch (e: CancellationException) {
                    made.forEach { it.delete() }
                    throw e
                } catch (e: Throwable) {
                    made.forEach { it.delete() }
                    errors += "${f.name}: ${message(e)}"
                }
            }
            return Outcome(results, errors)
        } finally {
            withContext(Dispatchers.IO + NonCancellable) { work.deleteRecursively() }
        }
    }

    /** Saves the pages set up on the "Atur scan" screen: one PDF, or one JPG per page. */
    suspend fun scan(
        files: List<InputFile>,
        plans: List<PagePlan>,
        options: ScanOptions,
        asPdf: Boolean,
        progress: (Float, String) -> Unit,
    ): Outcome = withContext(Dispatchers.Default) {
        val results = ArrayList<File>()
        val errors = ArrayList<String>()
        val load: suspend (Int) -> DocScanner.Picture = { i ->
            ensureActive()
            DesktopImages.picture(files[i].file, ScanJob.SOURCE_SIDE)
        }
        val first = files.first().file
        if (asPdf) {
            val out = target(first, if (files.size == 1) base(first.name) + " (scan).pdf" else "Scan ${files.size} halaman.pdf")
            try {
                val reader = DesktopOcr.Reader()
                out.outputStream().buffered().use { stream ->
                    ScanJob.toPdf(plans, options, stream, load, DesktopImages::jpegBytes, DesktopImages::readability,
                        { reader.words(DesktopImages.image(it)) }) { p ->
                        progress(p, "Menyimpan halaman ${(p * files.size).toInt().coerceIn(0, files.size - 1) + 1} dari ${files.size}")
                    }
                }
                results += out
            } catch (e: CancellationException) {
                out.delete(); throw e
            } catch (e: Throwable) {
                out.delete(); errors += message(e)
            }
        } else {
            files.forEachIndexed { i, f ->
                progress(i.toFloat() / files.size, f.name)
                val out = target(f.file, base(f.name) + " (scan).jpg")
                try {
                    val page = ScanJob.render(load(i), plans[i], options, DesktopImages::readability)
                    out.writeBytes(DesktopImages.jpegBytes(page, options.quality.jpeg))
                    results += out
                } catch (e: CancellationException) {
                    out.delete(); throw e
                } catch (e: Throwable) {
                    out.delete(); errors += "${f.name}: ${message(e)}"
                }
            }
        }
        Outcome(results, errors)
    }

    private fun message(e: Throwable): String = when (e) {
        is OutOfMemoryError -> "Memori tidak cukup untuk file sebesar ini"
        else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }

    /** Every file it creates goes into [made] first, so a failure or cancel can remove half-written output. */
    private suspend fun convertOne(action: Action, f: InputFile, clip: Clip?, work: File, made: MutableList<File>, onProgress: (Float) -> Unit) {
        val src = f.file
        val b = base(f.name) + if (clip != null) "_potong" else ""
        fun out(name: String) = target(src, name).also { made += it }
        val full = f.durationMs
        val input = Ffmpeg.input(src, clip)
        val len = Ffmpeg.outLength(full, clip)
        when (action) {
            Action.MP3 -> Ffmpeg.run(Ffmpeg.mp3(input, out("$b.mp3"), 192), len, onProgress)
            Action.MP3_HQ -> Ffmpeg.run(Ffmpeg.mp3(input, out("${b}_320k.mp3"), 320), len, onProgress)
            Action.MP3_SMALL -> Ffmpeg.run(Ffmpeg.mp3(input, out("${b}_128k.mp3"), 128), len, onProgress)
            Action.M4A -> Ffmpeg.run(Ffmpeg.m4a(input, out("$b.m4a")), len, onProgress)
            Action.MP4 -> Ffmpeg.run(Ffmpeg.mp4(input, out("$b.mp4")), len, onProgress)
            Action.MP4_720 -> Ffmpeg.run(Ffmpeg.mp4ShortSide(input, out("${b}_720p.mp4"), 720), len, onProgress)
            Action.COMPRESS -> Ffmpeg.run(Ffmpeg.compress(input, out("${b}_kecil.mp4"), 720, 1_500_000), len, onProgress)
            Action.WHATSAPP -> {
                val seconds = len.coerceAtLeast(1000L) / 1000.0
                val videoBps = ((WHATSAPP_BYTES * 8 * 0.94 / seconds) - 128_000).toInt().coerceIn(250_000, 4_000_000)
                val side = if (videoBps < 900_000) 480 else 720
                Ffmpeg.run(Ffmpeg.compress(input, out("${b}_wa.mp4"), side, videoBps), len, onProgress)
            }
            Action.MUTE -> Ffmpeg.run(Ffmpeg.mute(input, out("${b}_bisu.mp4"), reencode = clip != null), len, onProgress)
            Action.GIF -> {
                val cap = (if (clip != null) GIF_MAX_CLIP_SECONDS else GIF_MAX_SECONDS) * 1000L
                Ffmpeg.run(Ffmpeg.gif(input, out("$b.gif"), GIF_FPS, 480, cap), Ffmpeg.outLength(full, clip, cap), onProgress)
            }

            Action.JPG, Action.PNG, Action.WEBP, Action.SHRINK -> {
                val img = DesktopImages.read(src, work)
                onProgress(0.5f)
                withContext(Dispatchers.IO) {
                    when (action) {
                        Action.JPG -> DesktopImages.writeJpg(img, out("$b.jpg"), 92)
                        Action.PNG -> DesktopImages.writePng(img, out("$b.png"))
                        Action.WEBP -> DesktopImages.writeWebp(img, out("$b.webp"), work)
                        else -> DesktopImages.writeJpg(img, out("${b}_kecil.jpg"), 82, maxSide = 1920)
                    }
                }
                onProgress(1f)
            }

            Action.IMAGE_OCR_TXT, Action.IMAGE_OCR_DOCX -> {
                val img = DesktopImages.read(src, work)
                onProgress(0.2f)
                val text = withContext(Dispatchers.Default) { DesktopOcr.Reader().read(img) }
                if (!OcrText.hasText(text)) throw IOException("Tidak ada tulisan yang terbaca di gambar ini")
                withContext(Dispatchers.IO) {
                    if (action == Action.IMAGE_OCR_TXT) {
                        out("$b.txt").writeText(text + "\n", Charsets.UTF_8)
                    } else {
                        out("$b.docx").outputStream().buffered().use { o ->
                            val w = DocxWriter(o)
                            OcrText.lines(text).filter { it.isNotBlank() }.forEach { w.paragraph(it) }
                            w.finish()
                        }
                    }
                }
                onProgress(1f)
            }

            Action.PDF_DOCX -> {
                val o = out("$b.docx")
                o.outputStream().buffered().use { DesktopPdf.toDocx(src, it, onProgress) }
            }
            Action.PDF_TXT -> {
                val o = out("$b.txt")
                o.outputStream().buffered().use { DesktopPdf.toText(src, it, onProgress) }
            }
            Action.PDF_PNG, Action.PDF_JPG -> DesktopPdf.pages(src, onProgress) { page, img ->
                withContext(Dispatchers.IO) {
                    if (action == Action.PDF_PNG) DesktopImages.writePng(img, out("${b}_hal-$page.png"))
                    else DesktopImages.writeJpg(img, out("${b}_hal-$page.jpg"), 90)
                }
            }
            Action.PDF_SPLIT -> DesktopPdf.split(src, onProgress) { page, doc -> doc.save(out("${b}_hal-$page.pdf")) }
            Action.PDF_COMPRESS -> DesktopPdf.compress(src, out("${b}_kecil.pdf"), onProgress)

            Action.TEXT_PDF -> DesktopText.toPdf(readText(src), out("$b.pdf"), onProgress)
            Action.TEXT_DOCX -> withContext(Dispatchers.IO) {
                val text = readText(src)
                out("$b.docx").outputStream().buffered().use { o ->
                    val w = DocxWriter(o)
                    text.replace("\r\n", "\n").split(Regex("\n{2,}")).forEach { w.paragraph(it.trimEnd()) }
                    w.finish()
                }
                onProgress(1f)
            }
            Action.DOCX_PDF -> DesktopText.toPdf(docxText(src), out("$b.pdf"), onProgress)
            Action.DOCX_TXT -> withContext(Dispatchers.IO) {
                out("$b.txt").writeText(docxText(src), Charsets.UTF_8)
                onProgress(1f)
            }

            Action.IMAGES_PDF, Action.PDF_MERGE, Action.SCAN -> error("handled in run()")
        }
    }

    private suspend fun docxText(src: File): String = withContext(Dispatchers.IO) { src.inputStream().buffered().use { DocxText.extract(it) } }

    private suspend fun readText(src: File): String = withContext(Dispatchers.IO) {
        val bytes = src.readBytes()
        when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    @Suppress("unused")
    private fun fail(msg: String): Nothing = throw IOException(msg)
}
