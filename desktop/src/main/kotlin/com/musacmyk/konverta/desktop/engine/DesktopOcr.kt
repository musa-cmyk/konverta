package com.musacmyk.konverta.desktop.engine

import com.musacmyk.konverta.convert.OcrText
import com.musacmyk.konverta.convert.OcrWord
import net.sourceforge.tess4j.ITessAPI
import net.sourceforge.tess4j.Tesseract
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException

/**
 * Offline OCR with Tesseract (Tess4J; models in resources/common/tessdata: Arabic, Indonesian, English).
 * One [Reader] per document: it picks the language on the first page and keeps it.
 */
object DesktopOcr {
    init {
        // Tesseract hands back UTF-8; without this JNA decodes it as the Windows code page and Arabic becomes "???".
        System.setProperty("jna.encoding", "UTF-8")
    }

    /** Folder that holds tessdata/: next to the installed app, or the project folder when run from Gradle. */
    private val dataDir: File by lazy {
        val candidates = listOfNotNull(
            System.getProperty("compose.application.resources.dir"),
            System.getenv("KONVERTA_TESSDATA_DIR"),
            "resources/common",
            "desktop/resources/common",
        ).map { File(it) }
        candidates.firstOrNull { File(it, "tessdata/ara.traineddata").isFile }
            ?: throw IOException("Data OCR tidak ditemukan. Pasang ulang Konverta.")
    }

    private fun engine(language: String) = Tesseract().apply {
        setDatapath(File(dataDir, "tessdata").absolutePath)
        setLanguage(language)
        setOcrEngineMode(ITessAPI.TessOcrEngineMode.OEM_LSTM_ONLY)
        setPageSegMode(OcrText.PAGE_MODE)
    }

    private fun confidence(t: Tesseract, img: BufferedImage): Int {
        val words = t.getWords(img, ITessAPI.TessPageIteratorLevel.RIL_WORD)
        if (words.isEmpty()) return 0
        return words.map { it.confidence }.average().toInt()
    }

    /** How readable Latin text in [img] is (Tesseract confidence 0–100); used to turn scans upright. 0 on any error. */
    fun readability(img: BufferedImage): Int = runCatching { confidence(engine(OcrText.LATIN), img) }.getOrDefault(0)

    class Reader {
        private var engine: Tesseract? = null

        /** Text of one page or photo, cleaned. The first call decides Arabic or Latin script. */
        fun read(img: BufferedImage): String {
            val e = engine ?: run {
                val ara = engine(OcrText.ARABIC)
                val lat = engine(OcrText.LATIN)
                val pick = OcrText.pick(confidence(ara, img), confidence(lat, img))
                (if (pick == OcrText.ARABIC) ara else lat).also { engine = it }
            }
            return OcrText.clean(e.doOCR(img) ?: "")
        }

        /** Words with their places, for the hidden text layer of a scan. */
        fun words(img: BufferedImage): List<OcrWord> {
            if (engine == null) read(img)
            return engine!!.getWords(img, ITessAPI.TessPageIteratorLevel.RIL_WORD).map {
                val r = it.boundingBox
                OcrWord(it.text.trim(), r.x, r.y, r.x + r.width, r.y + r.height, it.confidence.toInt())
            }.filter { it.text.isNotEmpty() }
        }
    }
}
