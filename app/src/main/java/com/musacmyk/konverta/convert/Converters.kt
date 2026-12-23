package com.musacmyk.konverta.convert

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.musacmyk.konverta.model.Action
import com.musacmyk.konverta.model.InputFile
import com.musacmyk.konverta.model.Kind
import com.musacmyk.konverta.model.Kinds
import com.musacmyk.konverta.model.ResultItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class Outcome(val results: List<ResultItem>, val errors: List<String>)

object Converters {

    fun describe(context: Context, uri: Uri): InputFile {
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) name = c.getString(0)
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
        }
        val fileName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        val ext = Names.ext(fileName)
        val fromResolver = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val fromExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        val mime = when {
            fromResolver != null && fromResolver != "application/octet-stream" -> fromResolver
            fromExt != null -> fromExt
            else -> fromResolver ?: "application/octet-stream"
        }
        val kind = Kinds.of(mime, ext)
        val duration = if (kind == Kind.VIDEO || kind == Kind.AUDIO) {
            runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally {
                    r.release()
                }
            }.getOrDefault(0L)
        } else 0L
        return InputFile(uri, fileName, mime, size, kind, duration)
    }

    suspend fun run(
        context: Context,
        action: Action,
        files: List<InputFile>,
        clip: Clip?,
        progress: (fraction: Float, label: String) -> Unit,
    ): Outcome {
        val results = mutableListOf<ResultItem>()
        val errors = mutableListOf<String>()
        val work = File(context.cacheDir, "work").apply { mkdirs() }
        try {
            if (action.combines) {
                val name = when {
                    action == Action.PDF_MERGE -> "Gabungan ${files.size} PDF.pdf"
                    files.size == 1 -> Names.base(files[0].name) + ".pdf"
                    else -> "Gabungan ${files.size} gambar.pdf"
                }
                try {
                    results += OutputStore.save(context, name, "application/pdf") { out ->
                        when (action) {
                            Action.PDF_MERGE -> PdfTools.merge(context, files.map { it.uri }, out) { p -> progress(p, "Menggabungkan PDF") }
                            else -> ImageConvert.imagesToPdf(context, files.map { it.uri }, out) { p -> progress(p, "Menyusun PDF") }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    errors += message(e)
                }
                return Outcome(results, errors)
            }
            files.forEachIndexed { index, file ->
                val label = if (files.size > 1) "${index + 1}/${files.size} · ${file.name}" else file.name
                progress(index.toFloat() / files.size, label)
                try {
                    val fileClip = if (action.clippable && files.size == 1) clip else null
                    results += convertOne(context, action, file, work, fileClip) { p ->
                        progress((index + p.coerceIn(0f, 1f)) / files.size, label)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    errors += "${file.name}: ${message(e)}"
                }
            }
            return Outcome(results, errors)
        } finally {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { work.deleteRecursively() }
        }
    }

    /** Saves the pages set up on the "Atur scan" screen: one PDF, or one JPG per page. */
    suspend fun scan(
        context: Context,
        files: List<InputFile>,
        plans: List<PagePlan>,
        options: ScanOptions,
        asPdf: Boolean,
        progress: (fraction: Float, label: String) -> Unit,
    ): Outcome = withContext(Dispatchers.Default) {
        val results = mutableListOf<ResultItem>()
        val errors = mutableListOf<String>()
        val readability = { p: DocScanner.Picture -> ImageConvert.readability(context, p) }
        val load: suspend (Int) -> DocScanner.Picture = { i ->
            ensureActive()
            ImageConvert.picture(context, files[i].uri, ScanJob.SOURCE_SIDE)
        }
        if (asPdf) {
            val name = if (files.size == 1) Names.base(files[0].name) + " (scan).pdf" else "Scan ${files.size} halaman.pdf"
            try {
                Ocr.Reader(context).use { reader ->
                    results += OutputStore.save(context, name, "application/pdf") { out ->
                        ScanJob.toPdf(plans, options, out, load, ImageConvert::jpegBytes, readability, { page ->
                            val b = ImageConvert.bitmap(page)
                            try { reader.words(b) } finally { b.recycle() }
                        }) { p -> progress(p, "Menyimpan halaman ${(p * files.size).toInt().coerceIn(0, files.size - 1) + 1} dari ${files.size}") }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errors += message(e)
            }
        } else {
            files.forEachIndexed { i, f ->
                progress(i.toFloat() / files.size, f.name)
                try {
                    val page = ScanJob.render(load(i), plans[i], options, readability)
                    results += OutputStore.save(context, Names.base(f.name) + " (scan).jpg", "image/jpeg") {
                        it.write(ImageConvert.jpegBytes(page, options.quality.jpeg))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    errors += "${f.name}: ${message(e)}"
                }
            }
        }
        Outcome(results, errors)
    }

    private fun message(e: Throwable): String = when (e) {
        is OutOfMemoryError -> "Memori HP tidak cukup untuk file sebesar ini"
        else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }

    private suspend fun convertOne(
        context: Context,
        action: Action,
        file: InputFile,
        work: File,
        clip: Clip?,
        onProgress: (Float) -> Unit,
    ): List<ResultItem> {
        val base = Names.base(file.name) + if (clip != null) "_potong" else ""
        return when (action) {
            Action.MP3, Action.MP3_HQ, Action.MP3_SMALL -> {
                val kbps = when (action) {
                    Action.MP3_HQ -> 320
                    Action.MP3_SMALL -> 128
                    else -> 192
                }
                val suffix = when (action) {
                    Action.MP3_HQ -> "_320k"
                    Action.MP3_SMALL -> "_128k"
                    else -> ""
                }
                listOf(OutputStore.save(context, "$base$suffix.mp3", "audio/mpeg") { out ->
                    MediaConvert.toMp3(context, file.uri, kbps, out, clip, onProgress)
                })
            }

            Action.M4A -> listOf(viaTransformer(context, work, "$base.m4a", "audio/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, audioOnly = true, clip = clip, onProgress = onProgress)
            })

            Action.MP4 -> listOf(viaTransformer(context, work, "$base.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, clip = clip, onProgress = onProgress)
            })

            Action.MP4_720 -> listOf(viaTransformer(context, work, "${base}_720p.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, shortSide = 720, clip = clip, onProgress = onProgress)
            })

            Action.COMPRESS -> listOf(viaTransformer(context, work, "${base}_kecil.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, shortSide = 720, videoBitrate = 1_500_000, clip = clip, onProgress = onProgress)
            })

            Action.WHATSAPP -> {
                // Aim the whole file at ~15 MB: total bits over the (clipped) length, minus ~128 kbps of sound.
                val fullMs = file.durationMs.takeIf { it > 0 }
                    ?: withContext(Dispatchers.IO) { MediaConvert.videoInfo(context, file.uri).durationMs }
                val lengthMs = if (clip != null) ((clip.endMs ?: fullMs) - clip.startMs) else fullMs
                val seconds = (lengthMs.coerceAtLeast(1000L)) / 1000.0
                val videoBps = ((WHATSAPP_BYTES * 8 * 0.94 / seconds) - 128_000).toInt().coerceIn(250_000, 4_000_000)
                val side = if (videoBps < 900_000) 480 else 720
                listOf(viaTransformer(context, work, "${base}_wa.mp4", "video/mp4", onProgress) { f ->
                    MediaConvert.transform(context, file.uri, f, shortSide = side, videoBitrate = videoBps, clip = clip, onProgress = onProgress)
                })
            }

            Action.MUTE -> listOf(viaTransformer(context, work, "${base}_bisu.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, removeAudio = true, clip = clip, onProgress = onProgress)
            })

            Action.GIF -> listOf(OutputStore.save(context, "$base.gif", "image/gif") { out ->
                MediaConvert.toGif(context, file.uri, out, clip, onProgress)
            })

            Action.IMAGE_OCR_TXT, Action.IMAGE_OCR_DOCX -> {
                val text = withContext(Dispatchers.Default) {
                    val bmp = ImageConvert.decode(context, file.uri, 3500)
                    try {
                        Ocr.Reader(context).use { it.read(bmp) }
                    } finally {
                        bmp.recycle()
                    }
                }
                onProgress(0.9f)
                if (!OcrText.hasText(text)) throw java.io.IOException("Tidak ada tulisan yang terbaca di gambar ini")
                if (action == Action.IMAGE_OCR_TXT) {
                    listOf(OutputStore.save(context, "$base.txt", "text/plain") { it.write((text + "\n").toByteArray(Charsets.UTF_8)) })
                } else {
                    listOf(OutputStore.save(context, "$base.docx", Kinds.DOCX_MIME) { out ->
                        val w = DocxWriter(out)
                        OcrText.lines(text).filter { it.isNotBlank() }.forEach { w.paragraph(it) }
                        w.finish()
                    })
                }.also { onProgress(1f) }
            }

            Action.PDF_DOCX -> listOf(OutputStore.save(context, "$base.docx", Kinds.DOCX_MIME) { out ->
                PdfTools.toDocx(context, file.uri, out, onProgress)
            })

            Action.PDF_TXT -> listOf(OutputStore.save(context, "$base.txt", "text/plain") { out ->
                PdfTools.toText(context, file.uri, out, onProgress)
            })

            Action.PDF_SPLIT -> {
                val items = mutableListOf<ResultItem>()
                PdfTools.split(context, file.uri, onProgress) { page, doc ->
                    items += OutputStore.save(context, "${base}_hal-$page.pdf", "application/pdf") { doc.save(it) }
                }
                items
            }

            Action.PDF_COMPRESS -> listOf(OutputStore.save(context, "${base}_kecil.pdf", "application/pdf") { out ->
                PdfTools.compress(context, file.uri, out, onProgress)
            })

            Action.TEXT_DOCX -> {
                val text = withContext(Dispatchers.IO) { PdfConvert.readText(context, file.uri) }
                listOf(OutputStore.save(context, "$base.docx", Kinds.DOCX_MIME) { out ->
                    withContext(Dispatchers.Default) {
                        val w = DocxWriter(out)
                        text.replace("\r\n", "\n").split(Regex("\n{2,}")).forEach { w.paragraph(it.trimEnd()) }
                        w.finish()
                    }
                    onProgress(1f)
                })
            }

            Action.JPG, Action.PNG, Action.WEBP, Action.SHRINK -> {
                val bmp = withContext(Dispatchers.IO) {
                    ImageConvert.decode(context, file.uri, if (action == Action.SHRINK) 1920 else 8192)
                }
                onProgress(0.5f)
                try {
                    val item = when (action) {
                        Action.JPG -> OutputStore.save(context, "$base.jpg", "image/jpeg") { ImageConvert.writeJpg(bmp, it) }
                        Action.PNG -> OutputStore.save(context, "$base.png", "image/png") { ImageConvert.writePng(bmp, it) }
                        Action.WEBP -> OutputStore.save(context, "$base.webp", "image/webp") { ImageConvert.writeWebp(bmp, it) }
                        else -> OutputStore.save(context, "${base}_kecil.jpg", "image/jpeg") { ImageConvert.writeJpg(bmp, it, 82) }
                    }
                    onProgress(1f)
                    listOf(item)
                } finally {
                    bmp.recycle()
                }
            }

            Action.HEIC -> {
                val temp = File(work, "${System.nanoTime()}.heic")
                withContext(Dispatchers.IO) {
                    val bmp = ImageConvert.decode(context, file.uri)
                    try {
                        ImageConvert.writeHeic(bmp, temp)
                    } finally {
                        bmp.recycle()
                    }
                }
                onProgress(0.8f)
                listOf(OutputStore.saveFile(context, "$base.heic", "image/heic", temp)).also { temp.delete() }
            }

            Action.PDF_PNG, Action.PDF_JPG -> {
                val items = mutableListOf<ResultItem>()
                PdfConvert.pages(context, file.uri, onProgress) { page, bmp ->
                    items += if (action == Action.PDF_PNG) {
                        OutputStore.save(context, "${base}_hal-$page.png", "image/png") { ImageConvert.writePng(bmp, it) }
                    } else {
                        OutputStore.save(context, "${base}_hal-$page.jpg", "image/jpeg") { ImageConvert.writeJpg(bmp, it, 90) }
                    }
                }
                items
            }

            Action.TEXT_PDF -> {
                val text = withContext(Dispatchers.IO) { PdfConvert.readText(context, file.uri) }
                listOf(OutputStore.save(context, "$base.pdf", "application/pdf") { out ->
                    PdfConvert.textToPdf(text, out, onProgress)
                })
            }

            Action.DOCX_PDF, Action.DOCX_TXT -> {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(file.uri)?.use { DocxText.extract(it) }
                        ?: throw java.io.IOException("File tidak bisa dibaca")
                }
                if (action == Action.DOCX_TXT) {
                    listOf(OutputStore.save(context, "$base.txt", "text/plain") { it.write(text.toByteArray(Charsets.UTF_8)) })
                        .also { onProgress(1f) }
                } else {
                    listOf(OutputStore.save(context, "$base.pdf", "application/pdf") { out ->
                        PdfConvert.textToPdf(text, out, onProgress)
                    })
                }
            }

            Action.IMAGES_PDF, Action.PDF_MERGE, Action.SCAN -> error("handled in run()")
        }
    }

    private const val WHATSAPP_BYTES = 15L * 1024 * 1024

    private suspend fun viaTransformer(
        context: Context,
        work: File,
        outName: String,
        mime: String,
        onProgress: (Float) -> Unit,
        produce: suspend (File) -> Unit,
    ): ResultItem {
        val ext = outName.substringAfterLast('.')
        val temp = File(work, "${System.nanoTime()}.$ext")
        try {
            produce(temp)
            if (!temp.exists() || temp.length() == 0L) throw java.io.IOException("Hasil konversi kosong")
            onProgress(1f)
            return OutputStore.saveFile(context, outName, mime, temp)
        } finally {
            temp.delete()
        }
    }
}
