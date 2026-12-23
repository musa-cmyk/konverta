package com.musacmyk.konverta.convert

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * Offline OCR with Tesseract (models in assets/tessdata: Arabic, Indonesian, English).
 * One [Reader] per document: it picks the language on the first page and keeps it.
 */
object Ocr {

    /** Copies the models out of the APK once; Tesseract needs real files. */
    @Synchronized
    private fun dataDir(context: Context): File {
        val root = File(context.filesDir, "ocr")
        val tess = File(root, "tessdata").apply { mkdirs() }
        for (lang in OcrText.LANGUAGES) {
            val target = File(tess, "$lang.traineddata")
            val size = context.assets.openFd("tessdata/$lang.traineddata").use { it.length }
            if (target.length() != size) {
                val tmp = File(tess, "$lang.part")
                context.assets.open("tessdata/$lang.traineddata").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
            }
        }
        return root
    }

    private class Engine(dir: File, val language: String) : Closeable {
        private val api = TessBaseAPI()

        init {
            if (!api.init(dir.absolutePath, language, TessBaseAPI.OEM_LSTM_ONLY)) {
                api.recycle()
                throw IOException("OCR tidak bisa dimulai ($language)")
            }
            api.setPageSegMode(OcrText.PAGE_MODE)
        }

        fun read(bmp: Bitmap): Pair<String, Int> {
            api.setImage(bmp)
            val text = api.utF8Text ?: ""
            val conf = api.meanConfidence()
            api.clear()
            return text to conf
        }

        fun words(bmp: Bitmap): List<OcrWord> {
            api.setImage(bmp)
            api.utF8Text // runs the recognition
            val out = ArrayList<OcrWord>()
            val it = api.resultIterator
            if (it != null) {
                val word = TessBaseAPI.PageIteratorLevel.RIL_WORD
                it.begin()
                do {
                    val text = it.getUTF8Text(word)?.trim().orEmpty()
                    val r = it.getBoundingRect(word)
                    if (text.isNotEmpty()) out += OcrWord(text, r.left, r.top, r.right, r.bottom, it.confidence(word).toInt())
                } while (it.next(word))
                it.delete()
            }
            api.clear()
            return out
        }

        override fun close() = api.recycle()
    }

    /** How readable Latin text in [bmp] is (Tesseract confidence 0–100); used to turn scans upright. 0 on any error. */
    fun readability(context: Context, bmp: Bitmap): Int = runCatching {
        Engine(dataDir(context), OcrText.LATIN).use { it.read(bmp).second }
    }.getOrDefault(0)

    class Reader(private val context: Context) : Closeable {
        private var engine: Engine? = null

        /** Text of one page or photo, cleaned. The first call decides Arabic or Latin script. */
        fun read(bmp: Bitmap): String {
            val dir = dataDir(context)
            val e = engine ?: run {
                val ara = Engine(dir, OcrText.ARABIC)
                val (araText, araConf) = ara.read(bmp)
                val lat = Engine(dir, OcrText.LATIN)
                val (latText, latConf) = lat.read(bmp)
                val pick = OcrText.pick(araConf, latConf)
                if (pick == OcrText.ARABIC) {
                    lat.close(); engine = ara
                    return OcrText.clean(araText)
                } else {
                    ara.close(); engine = lat
                    return OcrText.clean(latText)
                }
            }
            return OcrText.clean(e.read(bmp).first)
        }

        /** Words with their places, for the hidden text layer of a scan. */
        fun words(bmp: Bitmap): List<OcrWord> {
            if (engine == null) read(bmp)
            return engine!!.words(bmp)
        }

        override fun close() {
            engine?.close()
            engine = null
        }
    }
}
