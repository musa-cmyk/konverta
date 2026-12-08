package com.musacmyk.konverta.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.musacmyk.konverta.model.Action
import com.musacmyk.konverta.model.InputFile
import com.musacmyk.konverta.model.Kinds
import com.musacmyk.konverta.model.ResultItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
        return InputFile(uri, fileName, mime, size, Kinds.of(mime, ext))
    }

    suspend fun run(
        context: Context,
        action: Action,
        files: List<InputFile>,
        progress: (fraction: Float, label: String) -> Unit,
    ): Outcome {
        val results = mutableListOf<ResultItem>()
        val errors = mutableListOf<String>()
        val work = File(context.cacheDir, "work").apply { mkdirs() }
        try {
            if (action.combines) {
                val name = if (files.size == 1) Names.base(files[0].name) + ".pdf" else "Gabungan ${files.size} gambar.pdf"
                try {
                    results += OutputStore.save(context, name, "application/pdf") { out ->
                        ImageConvert.imagesToPdf(context, files.map { it.uri }, out) { p -> progress(p, "Menyusun PDF") }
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
                    results += convertOne(context, action, file, work) { p ->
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

    private fun message(e: Throwable): String = when (e) {
        is OutOfMemoryError -> "Memori HP tidak cukup untuk file sebesar ini"
        else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }

    private suspend fun convertOne(
        context: Context,
        action: Action,
        file: InputFile,
        work: File,
        onProgress: (Float) -> Unit,
    ): List<ResultItem> {
        val base = Names.base(file.name)
        return when (action) {
            Action.MP3, Action.MP3_SMALL -> {
                val kbps = if (action == Action.MP3) 192 else 128
                val suffix = if (action == Action.MP3_SMALL) "_128k" else ""
                listOf(OutputStore.save(context, "$base$suffix.mp3", "audio/mpeg") { out ->
                    MediaConvert.toMp3(context, file.uri, kbps, out, onProgress)
                })
            }

            Action.M4A -> listOf(viaTransformer(context, file, work, "$base.m4a", "audio/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, audioOnly = true, onProgress = onProgress)
            })

            Action.MP4 -> listOf(viaTransformer(context, file, work, "$base.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, onProgress = onProgress)
            })

            Action.MP4_720 -> listOf(viaTransformer(context, file, work, "${base}_720p.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, shortSide = 720, onProgress = onProgress)
            })

            Action.COMPRESS -> listOf(viaTransformer(context, file, work, "${base}_kecil.mp4", "video/mp4", onProgress) { f ->
                MediaConvert.transform(context, file.uri, f, shortSide = 720, videoBitrate = 1_500_000, onProgress = onProgress)
            })

            Action.GIF -> listOf(OutputStore.save(context, "$base.gif", "image/gif") { out ->
                MediaConvert.toGif(context, file.uri, out, onProgress)
            })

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

            Action.IMAGES_PDF -> error("handled in run()")
        }
    }

    private suspend fun viaTransformer(
        context: Context,
        file: InputFile,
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
