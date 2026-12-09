package com.musacmyk.konverta.desktop.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Part of a video or audio file to keep ("Potong"). [endMs] null = to the end. */
data class Clip(val startMs: Long, val endMs: Long?)

/**
 * FFmpeg, shipped next to the app (resources/windows/ffmpeg.exe in the installer), or the one on PATH.
 * Every media conversion on the desktop is one FFmpeg run.
 */
object Ffmpeg {
    val executable: String by lazy { locate() }

    private fun locate(): String {
        val exe = if (System.getProperty("os.name").lowercase(Locale.ROOT).contains("win")) "ffmpeg.exe" else "ffmpeg"
        val dirs = listOfNotNull(
            System.getProperty("compose.application.resources.dir"),
            System.getenv("KONVERTA_FFMPEG_DIR"),
        )
        for (d in dirs) {
            val f = File(d, exe)
            if (f.isFile) return f.absolutePath
        }
        return exe
    }

    class Probe(val durationMs: Long, val hasVideo: Boolean, val hasAudio: Boolean, val width: Int, val height: Int)

    /** Reads what `ffmpeg -i` prints about a file (no ffprobe needed). */
    fun probe(file: File): Probe {
        val p = ProcessBuilder(executable, "-hide_banner", "-nostdin", "-i", file.absolutePath)
            .redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().readText()
        p.waitFor()
        val dur = Regex("Duration: (\\d+):(\\d+):(\\d+(?:\\.\\d+)?)").find(text)?.destructured?.let { (h, m, s) ->
            ((h.toLong() * 3600 + m.toLong() * 60) * 1000 + (s.toDouble() * 1000).toLong())
        } ?: 0L
        val videoLine = text.lines().firstOrNull { it.contains("Video:") && !it.contains("attached pic") }
        val size = videoLine?.let { Regex("(\\d{2,5})x(\\d{2,5})").find(it) }?.destructured
        var w = size?.component1()?.toInt() ?: 0
        var h = size?.component2()?.toInt() ?: 0
        val rot = Regex("rotation of (-?\\d+(?:\\.\\d+)?) degrees").find(text)?.groupValues?.get(1)?.toDouble()?.toInt() ?: 0
        if (rot % 180 != 0) {
            val t = w; w = h; h = t
        }
        return Probe(dur, videoLine != null, text.lines().any { it.contains("Audio:") }, w, h)
    }

    /**
     * Runs FFmpeg with [args] (input and output included), reporting progress against [totalMs].
     * Cancelling the coroutine stops FFmpeg and deletes nothing itself; callers write to a temporary file.
     */
    suspend fun run(args: List<String>, totalMs: Long, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val cmd = listOf(executable, "-hide_banner", "-nostdin", "-y", "-loglevel", "error", "-progress", "pipe:1", "-nostats") + args
        val p = try {
            ProcessBuilder(cmd).start()
        } catch (e: IOException) {
            throw IOException("FFmpeg tidak ditemukan. Pasang ulang Konverta.", e)
        }
        val errors = StringBuilder()
        val errThread = Thread {
            p.errorStream.bufferedReader().forEachLine { synchronized(errors) { if (errors.length < 8000) errors.appendLine(it) } }
        }.apply { isDaemon = true; start() }
        try {
            p.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    ensureActive()
                    if (line.startsWith("out_time_us=") && totalMs > 0) {
                        val us = line.substringAfter('=').toLongOrNull() ?: continue
                        onProgress((us / 1000f / totalMs).coerceIn(0f, 0.99f))
                    }
                }
            }
            val code = p.waitFor()
            errThread.join(2000)
            ensureActive()
            if (code != 0) {
                val msg = synchronized(errors) { errors.toString() }.lines().filter { it.isNotBlank() }.takeLast(3).joinToString(" · ")
                throw IOException(msg.ifBlank { "FFmpeg gagal (kode $code)" })
            }
            onProgress(1f)
        } finally {
            if (p.isAlive) {
                p.destroy()
                if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
            }
        }
    }

    // ------------------------------------------------------------------ argument builders (pure, testable)

    private fun sec(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / 1000.0)

    /** Input with the "Potong" range: fast seek before -i, length after it. */
    fun input(file: File, clip: Clip?): List<String> {
        val a = ArrayList<String>()
        if (clip != null && clip.startMs > 0) a += listOf("-ss", sec(clip.startMs))
        a += listOf("-i", file.absolutePath)
        if (clip?.endMs != null) a += listOf("-t", sec(max(100L, clip.endMs - clip.startMs)))
        return a
    }

    /** Length of what will be written, for progress. */
    fun outLength(fullMs: Long, clip: Clip?, capMs: Long? = null): Long {
        var len = if (clip == null) fullMs else ((clip.endMs ?: fullMs) - clip.startMs)
        if (capMs != null) len = min(len, capMs)
        return max(1L, len)
    }

    /** Scale so the shorter side is at most [side] px, keeping orientation and even sizes. */
    fun shortSide(side: Int) =
        "scale='if(gt(iw,ih),-2,min($side,iw))':'if(gt(iw,ih),min($side,ih),-2)'"

    private val h264 = listOf("-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p")
    private val aac = listOf("-c:a", "aac", "-b:a", "160k")
    private val faststart = listOf("-movflags", "+faststart")

    fun mp3(input: List<String>, out: File, kbps: Int) =
        input + listOf("-map", "0:a:0", "-vn", "-c:a", "libmp3lame", "-b:a", "${kbps}k", out.absolutePath)

    fun m4a(input: List<String>, out: File) =
        input + listOf("-map", "0:a:0", "-vn", "-c:a", "aac", "-b:a", "192k") + faststart + out.absolutePath

    fun mp4(input: List<String>, out: File) =
        input + listOf("-map", "0:v:0", "-map", "0:a:0?") + h264 + listOf("-crf", "23") + aac + faststart + out.absolutePath

    fun mp4ShortSide(input: List<String>, out: File, side: Int) =
        input + listOf("-map", "0:v:0", "-map", "0:a:0?", "-vf", shortSide(side)) + h264 + listOf("-crf", "23") + aac + faststart + out.absolutePath

    fun compress(input: List<String>, out: File, side: Int, videoBps: Int) =
        input + listOf("-map", "0:v:0", "-map", "0:a:0?", "-vf", shortSide(side)) + h264 +
            listOf("-b:v", "$videoBps", "-maxrate", "${videoBps * 6 / 5}", "-bufsize", "${videoBps * 2}") +
            listOf("-c:a", "aac", "-b:a", "128k") + faststart + out.absolutePath

    /** Video without sound. Without a clip the picture is copied as is (fast, no quality loss). */
    fun mute(input: List<String>, out: File, reencode: Boolean) =
        input + listOf("-map", "0:v:0", "-an") + (if (reencode) h264 + listOf("-crf", "23") else listOf("-c:v", "copy")) +
            faststart + out.absolutePath

    /** GIF with a palette made for the clip (much better colours than a fixed palette). */
    fun gif(input: List<String>, out: File, fps: Int, maxWidth: Int, capMs: Long?) =
        input + (if (capMs != null) listOf("-t", sec(capMs)) else emptyList()) + listOf(
            "-vf",
            "fps=$fps,scale='min($maxWidth,iw)':-2:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4",
            "-loop", "0", out.absolutePath,
        )

    /** Any picture FFmpeg can read (HEIC, AVIF, WEBP, …) → PNG, for formats Java cannot open. */
    fun toPng(input: File, out: File) = listOf("-i", input.absolutePath, "-frames:v", "1", out.absolutePath)

    fun toWebp(input: File, out: File, quality: Int = 90) =
        listOf("-i", input.absolutePath, "-frames:v", "1", "-c:v", "libwebp", "-quality", "$quality", out.absolutePath)
}
