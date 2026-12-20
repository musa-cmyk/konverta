package com.musacmyk.konverta.model

import android.net.Uri

enum class Kind { VIDEO, AUDIO, IMAGE, PDF, TEXT, DOCX, OTHER }

data class InputFile(
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val kind: Kind,
    /** Video/audio length, 0 when unknown or not media. */
    val durationMs: Long = 0L,
)

data class ResultItem(val name: String, val uri: Uri, val mime: String)

/** One slice of the donut. [combines] = all selected files become one output (pictures → one PDF). */
enum class Action(
    val label: String,
    val sub: String,
    val kinds: Set<Kind>,
    val combines: Boolean = false,
    /** Fewest files the slice makes sense for (merging needs two). */
    val minFiles: Int = 1,
    /** Respects the "Potong" range. */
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
    HEIC("HEIC", "", setOf(Kind.IMAGE)),
    SHRINK("Kecilkan", "1920 px", setOf(Kind.IMAGE)),
    IMAGES_PDF("PDF", "gabung", setOf(Kind.IMAGE), combines = true),
    SCAN_PDF("Scan", "PDF H/P", setOf(Kind.IMAGE), combines = true),
    SCAN_COLOR("Scan", "PDF warna", setOf(Kind.IMAGE), combines = true),
    SCAN_JPG("Scan", "JPG", setOf(Kind.IMAGE)),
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
        /** Only the slices that fit every selected file, as Filee's donut does. */
        fun forFiles(files: List<InputFile>): List<Action> {
            if (files.isEmpty()) return emptyList()
            val kinds = files.map { it.kind }.toSet()
            if (Kind.OTHER in kinds) return emptyList()
            return entries.filter { it.kinds.containsAll(kinds) && files.size >= it.minFiles }
        }
    }
}

object Kinds {
    private val videoExt = setOf("mp4", "m4v", "mov", "mkv", "webm", "3gp", "3g2", "avi", "ts", "mpg", "mpeg", "wmv", "flv")
    private val audioExt = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "awb", "mid", "wma", "3ga")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif", "dng")
    private val textExt = setOf("txt", "md", "markdown", "csv", "log", "json", "xml", "srt")

    const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    fun of(mime: String, ext: String): Kind = when {
        ext == "docx" || mime == DOCX_MIME -> Kind.DOCX
        ext == "pdf" || mime == "application/pdf" -> Kind.PDF
        mime.startsWith("video/") || ext in videoExt -> Kind.VIDEO
        mime.startsWith("audio/") || ext in audioExt || mime == "application/ogg" -> Kind.AUDIO
        mime.startsWith("image/") || ext in imageExt -> Kind.IMAGE
        mime.startsWith("text/") || ext in textExt -> Kind.TEXT
        else -> Kind.OTHER
    }
}
