package com.musacmyk.konverta.convert

import java.io.OutputStream
import kotlin.math.abs

/** Page corners as fractions (0–1) of the photo, so they fit the small preview and the full-size photo alike. */
data class Corners(val x: List<Double>, val y: List<Double>) {
    fun toQuad(width: Int, height: Int) =
        DocScanner.Quad(DoubleArray(4) { x[it] * (width - 1) }, DoubleArray(4) { y[it] * (height - 1) })

    /** Moves one corner; null when that would cross two sides. */
    fun move(index: Int, nx: Double, ny: Double): Corners? {
        val c = Corners(
            x.toMutableList().also { it[index] = nx.coerceIn(0.0, 1.0) },
            y.toMutableList().also { it[index] = ny.coerceIn(0.0, 1.0) },
        )
        return c.takeIf { DocScanner.isConvex(it.toQuad(1001, 1001)) }
    }

    /** Largest distance any corner is away from the same corner of [other]. */
    fun distance(other: Corners): Double = (0 until 4).maxOf { maxOf(abs(x[it] - other.x[it]), abs(y[it] - other.y[it])) }

    fun area(): Double = toQuad(1001, 1001).area() / 1_000_000.0

    companion object {
        val FULL = Corners(listOf(0.0, 1.0, 1.0, 0.0), listOf(0.0, 0.0, 1.0, 1.0))

        fun of(q: DocScanner.Quad, width: Int, height: Int) = Corners(
            q.x.map { (it / (width - 1)).coerceIn(0.0, 1.0) }, q.y.map { (it / (height - 1)).coerceIn(0.0, 1.0) },
        )
    }
}

/** What the user set for one photo; [corners] or [turns] null = decide automatically while saving. */
data class PagePlan(val corners: Corners? = null, val turns: Int? = null, val byHand: Boolean = false)

data class ScanOptions(
    val mode: DocScanner.Mode = DocScanner.Mode.COLOR,
    val paper: Paper = Paper.ORIGINAL,
    val quality: ScanQuality = ScanQuality.MEDIUM,
    val searchable: Boolean = true,
)

/** Renders planned pages at full size and writes them out. The app supplies photo reading, JPG encoding and OCR. */
object ScanJob {
    /** Longest side photos are read at. */
    const val SOURCE_SIDE = 3400

    fun render(src: DocScanner.Picture, plan: PagePlan, options: ScanOptions, readability: ((DocScanner.Picture) -> Int)?): DocScanner.Picture {
        val quad = plan.corners?.toQuad(src.width, src.height) ?: DocScanner.findPage(src) ?: DocScanner.full(src)
        val turns = plan.turns ?: DocScanner.turnsFor(src, quad, readability)
        return DocScanner.render(src, quad, turns, options.mode, options.quality.maxSide, tidyEdges = !plan.byHand)
    }

    suspend fun toPdf(
        plans: List<PagePlan>,
        options: ScanOptions,
        out: OutputStream,
        load: suspend (index: Int) -> DocScanner.Picture,
        jpeg: (DocScanner.Picture, quality: Int) -> ByteArray,
        readability: ((DocScanner.Picture) -> Int)?,
        words: ((DocScanner.Picture) -> List<OcrWord>)?,
        progress: (Float) -> Unit,
    ) {
        val pdf = ScanPdfWriter(out)
        plans.forEachIndexed { i, plan ->
            val page = render(load(i), plan, options, readability)
            progress((i + 0.5f) / plans.size)
            // A page whose text cannot be read is still a good scan.
            val text = if (options.searchable && words != null) runCatching { words(page) }.getOrDefault(emptyList()) else emptyList()
            val useful = text.filter { it.confidence >= 30 && it.text.isNotBlank() && it.right > it.left && it.bottom > it.top }
            if (options.mode == DocScanner.Mode.BW) pdf.addBlackWhite(page, useful, options.paper)
            else pdf.addJpeg(page.width, page.height, jpeg(page, options.quality.jpeg), useful, options.paper)
            progress((i + 1f) / plans.size)
        }
        pdf.close()
    }
}

/**
 * Decides when the camera takes a picture by itself: the page must be found and lie still for a moment, and after a
 * shot the view has to change (page turned or phone moved) before the next one.
 */
class AutoShutter(private val stillMs: Long = 900, private val tolerance: Double = 0.02, private val minArea: Double = 0.2) {
    private var anchor: Corners? = null
    private var since = 0L
    private var armed = true
    private var misses = 0

    /** 0–1: how close the automatic shot is, for the outline's colour. */
    var readiness = 0f
        private set

    /** Feed every analysed frame; true exactly when a picture should be taken. */
    fun onFrame(corners: Corners?, now: Long): Boolean {
        if (corners == null || corners.area() < minArea) {
            // A single dropped frame is noise; a few in a row mean the page is gone.
            if (++misses >= 3) { anchor = null; armed = true; readiness = 0f }
            return false
        }
        misses = 0
        val a = anchor
        if (a == null || corners.distance(a) > tolerance) {
            if (a != null && corners.distance(a) > 0.10) armed = true
            if (armed || a == null) anchor = corners
            since = now
            readiness = 0f
            return false
        }
        if (!armed) return false
        readiness = ((now - since).toFloat() / stillMs).coerceIn(0f, 1f)
        if (now - since < stillMs) return false
        armed = false
        readiness = 0f
        return true
    }

    /** After a picture taken with the button: wait for the next page too. */
    fun onManualShot() {
        armed = false
        readiness = 0f
    }
}
