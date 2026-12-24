package com.musacmyk.konverta.standar

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.musacmyk.konverta.MainActivity
import com.musacmyk.konverta.convert.KONVERTA
import java.io.File
import java.io.IOException

/** Passing Konverta on to a friend: the installed APK itself, or a link that downloads the newest one. */
object Bagikan {
    private const val KEEP_MS = 24 * 60 * 60 * 1000L

    class StorageFull : IOException("penyimpanan penuh")

    private fun dir(context: Context) = File(context.cacheDir, "bagikan")

    private fun installed(context: Context) = File(context.applicationInfo.sourceDir)

    fun apkSize(context: Context): Long = installed(context).length()

    /**
     * Copies the installed APK under a friendly name; the receiving app reads it from there. The bytes stay the same,
     * so the friend's copy has the same signature and can be updated later. Slow: call off the main thread.
     */
    fun prepareApk(context: Context, version: String): File {
        val src = installed(context)
        val out = File(dir(context), "${KONVERTA.name}-$version.apk")
        if (out.length() == src.length()) {
            out.setLastModified(System.currentTimeMillis()) // needed again: another day
            return out
        }
        dir(context).deleteRecursively()
        dir(context).mkdirs()
        val part = File(dir(context), "salin.part")
        try {
            if (dir(context).usableSpace < src.length() + 5_000_000) throw StorageFull()
            src.copyTo(part, overwrite = true)
            if (part.length() != src.length() || !part.renameTo(out)) throw IOException("salinan tidak lengkap")
        } catch (e: IOException) {
            part.delete()
            throw if (dir(context).usableSpace < src.length()) StorageFull() else e
        }
        return out
    }

    fun sendApk(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        open(
            context,
            Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(apk.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            "Kirim aplikasi ${KONVERTA.name}",
        )
    }

    fun sendLink(context: Context) {
        val text = "${KONVERTA.name}, aplikasi gratis untuk mengubah format video, audio, foto, dan PDF, juga scan dokumen (Android 8 ke atas).\n\n" +
            "Ketuk untuk mengunduh:\n${KONVERTA.apkLink}\n\n" +
            "Setelah selesai, buka berkasnya lalu izinkan \"Instal dari sumber ini\"."
        open(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Kirim link ${KONVERTA.name}")
    }

    private fun open(context: Context, send: Intent, title: String) {
        val chooser = Intent.createChooser(send, title)
            // Konverta accepts shared files itself; it makes no sense as a destination here.
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        context.startActivity(chooser)
    }

    /** The copy is as big as the app: dropped a day after it was last needed (checked whenever Konverta starts). */
    fun clean(context: Context) {
        val newest = dir(context).listFiles()?.maxOfOrNull { it.lastModified() } ?: return
        if (System.currentTimeMillis() - newest > KEEP_MS) dir(context).deleteRecursively()
    }
}
