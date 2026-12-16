package com.musacmyk.konverta.convert

/** Shared rules for OCR (Tesseract) on the phone and the desktop. Pure Kotlin. */
object OcrText {
    /** Arabic script, or Latin script (Indonesian + English in one model run). */
    const val ARABIC = "ara"
    const val LATIN = "ind+eng"
    val LANGUAGES = listOf("ara", "eng", "ind")

    /** Page rendering resolution for OCR; Tesseract reads printed text best around 300 dpi. */
    const val DPI = 300f

    /**
     * Tesseract's page mode 6 ("one uniform block of text") reads book and worksheet pages best, keeping question
     * numbers on the same line as their question.
     */
    const val PAGE_MODE = 6

    /** Picks the model that read the first page with more confidence (0–100), Arabic on a tie. */
    fun pick(arabicConfidence: Int, latinConfidence: Int): String =
        if (latinConfidence > arabicConfidence + 5) LATIN else ARABIC

    /**
     * Cleans what Tesseract returns: drops the invisible direction marks it puts around numbers, trims every line,
     * removes lines without any letter or digit (dust and borders), and squeezes repeated blank lines.
     */
    fun clean(text: String): String {
        val lines = text.replace("\r\n", "\n")
            .replace(Regex("[‎‏‪-‮⁦-⁩]"), "")
            .split('\n')
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .map { if (it.any { c -> Character.isLetterOrDigit(c) }) it else "" }
        val out = StringBuilder()
        var blank = 0
        for (l in lines) {
            if (l.isEmpty()) {
                blank++
                continue
            }
            if (out.isNotEmpty()) out.append(if (blank > 0) "\n\n" else "\n")
            out.append(l)
            blank = 0
        }
        return out.toString()
    }

    /** Lines for a Word document: one paragraph per line, as the page had them. */
    fun lines(clean: String): List<String> = clean.split('\n')

    /** At least this many letters before an OCR page counts as text rather than a picture. */
    fun hasText(clean: String): Boolean = clean.count { Character.isLetter(it) } >= 15
}
