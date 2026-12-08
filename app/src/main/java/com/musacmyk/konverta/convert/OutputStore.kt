package com.musacmyk.konverta.convert

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.musacmyk.konverta.model.ResultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** Saves results to Download/Konverta, next to everything else the user downloads. */
object OutputStore {
    const val FOLDER = "Konverta"

    suspend fun save(
        context: Context,
        displayName: String,
        mime: String,
        write: suspend (OutputStream) -> Unit,
    ): ResultItem = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveMediaStore(context, displayName, mime, write)
        else saveLegacy(context, displayName, mime, write)
    }

    suspend fun saveFile(context: Context, displayName: String, mime: String, source: File): ResultItem =
        save(context, displayName, mime) { out -> source.inputStream().use { it.copyTo(out, 64 * 1024) } }

    private suspend fun saveMediaStore(
        context: Context,
        displayName: String,
        mime: String,
        write: suspend (OutputStream) -> Unit,
    ): ResultItem {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Tidak bisa membuat file di folder Download")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Tidak bisa menulis file")
            BufferedOutputStream(stream, 64 * 1024).use { write(it) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        val finalName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: displayName
        return ResultItem(finalName, uri, mime)
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(
        context: Context,
        displayName: String,
        mime: String,
        write: suspend (OutputStream) -> Unit,
    ): ResultItem {
        val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        val dir = if (publicDir.exists() || publicDir.mkdirs()) publicDir
        else File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER).apply { mkdirs() }
        val file = uniqueFile(dir, displayName)
        try {
            BufferedOutputStream(FileOutputStream(file), 64 * 1024).use { write(it) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        return ResultItem(file.name, uri, mime)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = Names.base(name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return f
    }
}

object Names {
    fun base(name: String): String {
        val dot = name.lastIndexOf('.')
        val b = if (dot > 0) name.substring(0, dot) else name
        return b.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "hasil" }
    }

    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase()
}
