package com.musacmyk.konverta.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.musacmyk.konverta.convert.Corners
import com.musacmyk.konverta.convert.DocScanner
import com.musacmyk.konverta.convert.PagePlan
import com.musacmyk.konverta.convert.Paper
import com.musacmyk.konverta.convert.ScanOptions
import com.musacmyk.konverta.convert.ScanQuality
import com.musacmyk.standar.KeyValueStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One photo on the "Atur scan" screen. [source] is the app's own handle to the file. */
class ScanPage<T>(val source: T) {
    var corners by mutableStateOf<Corners?>(null)
    var autoCorners: Corners? = null
    var turns by mutableStateOf<Int?>(null)
    var byHand by mutableStateOf(false)
    /** False when no sheet of paper was recognised, so the corners need a look. */
    var found by mutableStateOf(true)

    fun plan() = PagePlan(corners, turns, byHand)
}

/**
 * State behind the screen. Only the page being looked at is kept in memory as a picture; pages that were never
 * opened are detected automatically while saving.
 */
class ScanModel<T>(
    sources: List<T>,
    private val store: KeyValueStore,
    private val load: suspend (T, maxSide: Int) -> DocScanner.Picture,
    private val readability: (DocScanner.Picture) -> Int,
    private val toBitmap: (DocScanner.Picture) -> ImageBitmap,
) {
    val pages = mutableStateListOf<ScanPage<T>>().apply { addAll(sources.map { ScanPage(it) }) }
    var index by mutableStateOf(0)
    val page: ScanPage<T>? get() = pages.getOrNull(index)

    var options by mutableStateOf(
        ScanOptions(
            mode = saved("scan.filter", DocScanner.Mode.COLOR),
            paper = saved("scan.paper", Paper.ORIGINAL),
            quality = saved("scan.quality", ScanQuality.MEDIUM),
            searchable = store.getString("scan.searchable") != "0",
        ),
    )
        private set

    private var photo: DocScanner.Picture? = null
    private var photoOf: ScanPage<T>? = null
    var photoBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var results by mutableStateOf<Map<DocScanner.Mode, ImageBitmap>>(emptyMap())
        private set
    var result by mutableStateOf<ImageBitmap?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private inline fun <reified E : Enum<E>> saved(key: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == store.getString(key) } ?: default

    fun change(new: ScanOptions) {
        options = new
        store.putString("scan.filter", new.mode.name)
        store.putString("scan.paper", new.paper.name)
        store.putString("scan.quality", new.quality.name)
        store.putString("scan.searchable", if (new.searchable) "1" else "0")
    }

    /** Reads the current photo and finds its corners; returns whether the paper was recognised. */
    suspend fun open(): Boolean {
        val p = page ?: return true
        if (photoOf !== p) {
            photo = null; photoOf = null; photoBitmap = null; result = null; results = emptyMap(); error = null
            try {
                val pic = load(p.source, PREVIEW_SIDE)
                val bmp = withContext(Dispatchers.Default) {
                    if (p.corners == null) {
                        val quad = DocScanner.findPage(pic)
                        val c = if (quad == null) Corners.FULL else Corners.of(quad, pic.width, pic.height)
                        val turns = DocScanner.turnsFor(pic, c.toQuad(pic.width, pic.height), readability)
                        p.found = quad != null
                        p.autoCorners = c
                        p.corners = c
                        p.turns = turns
                    }
                    toBitmap(pic)
                }
                photo = pic
                photoOf = p
                photoBitmap = bmp
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = if (e is OutOfMemoryError) "Memori tidak cukup untuk foto ini" else e.message ?: "Foto ini tidak bisa dibaca"
            }
        }
        return p.found || p.byHand
    }

    /** The large result in the chosen filter. */
    suspend fun renderResult() {
        val (p, pic, c) = current() ?: return
        result = withContext(Dispatchers.Default) {
            toBitmap(DocScanner.render(pic, c.toQuad(pic.width, pic.height), p.turns ?: 0, options.mode, PREVIEW_SIDE, !p.byHand))
        }
    }

    /** Small versions in every filter, shown side by side. */
    suspend fun renderFilters() {
        val (p, pic, c) = current() ?: return
        results = withContext(Dispatchers.Default) {
            val q = c.toQuad(pic.width, pic.height)
            DocScanner.Mode.entries.associateWith { toBitmap(DocScanner.render(pic, q, p.turns ?: 0, it, 420, !p.byHand)) }
        }
    }

    private fun current(): Triple<ScanPage<T>, DocScanner.Picture, Corners>? {
        val p = page ?: return null
        val pic = photo.takeIf { photoOf === p } ?: return null
        return Triple(p, pic, p.corners ?: return null)
    }

    fun moveCorner(i: Int, x: Double, y: Double) {
        val p = page ?: return
        p.corners?.move(i, x, y)?.let { p.corners = it; p.byHand = true }
    }

    fun autoCorners() {
        val p = page ?: return
        p.corners = p.autoCorners; p.byHand = false
    }

    fun wholePhoto() {
        val p = page ?: return
        p.corners = Corners.FULL; p.byHand = true
    }

    fun rotate(clockwise: Boolean) {
        val p = page ?: return
        p.turns = ((p.turns ?: 0) + if (clockwise) 1 else 3) % 4
    }

    /** Moves the current page one place earlier or later in the document. */
    fun shift(by: Int) {
        val to = index + by
        if (to !in pages.indices) return
        pages.add(to, pages.removeAt(index))
        index = to
    }

    /** Adds photos at the end and shows the first new one. */
    fun addPages(sources: List<T>) {
        if (sources.isEmpty()) return
        val first = pages.size
        pages.addAll(sources.map { ScanPage(it) })
        index = first
    }

    fun removePage() {
        if (pages.size <= 1) return
        pages.removeAt(index)
        index = index.coerceAtMost(pages.size - 1)
    }

    companion object {
        const val PREVIEW_SIDE = 1300
    }
}
