package com.musacmyk.konverta.convert

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns a photo of a page into a "scan": finds the paper, straightens it (perspective correction) and cleans it up.
 * Pure Kotlin on ARGB int arrays, so the phone and the Windows app give the same result.
 */
object DocScanner {

    /** ORIGINAL only straightens; the others also clean the paper. */
    enum class Mode { ORIGINAL, COLOR, BW, GRAY }

    /** Corner points in the source picture: top-left, top-right, bottom-right, bottom-left. */
    data class Quad(val x: DoubleArray, val y: DoubleArray) {
        fun area(): Double {
            var s = 0.0
            for (i in 0 until 4) {
                val j = (i + 1) % 4
                s += x[i] * y[j] - x[j] * y[i]
            }
            return abs(s) / 2
        }
    }

    class Picture(val width: Int, val height: Int, val argb: IntArray)

    /**
     * The whole pipeline: detect, straighten, enhance, clean the borders, turn text upright.
     * Falls back to the full picture when no page is found.
     * [readability] (optional, e.g. OCR confidence 0–100) picks between turning left or right when the text runs
     * vertically; without it the page is turned counter-clockwise, the usual case for a phone held sideways.
     */
    fun scan(src: Picture, mode: Mode, maxSide: Int = 2480, readability: ((Picture) -> Int)? = null): Picture {
        val quad = findPage(src) ?: full(src)
        return render(src, quad, turnsFor(src, quad, readability), mode, maxSide, tidyEdges = true)
    }

    /** Straightens [quad], applies [mode] and turns the page [turns] quarters clockwise. */
    fun render(src: Picture, quad: Quad, turns: Int, mode: Mode, maxSide: Int, tidyEdges: Boolean): Picture {
        val flat = warp(src, quad, maxSide)
        val clean = when {
            mode == Mode.ORIGINAL -> flat
            // Corners placed by hand are trusted: a line at the edge may be the frame of a table.
            tidyEdges -> cleanBorders(enhance(flat, mode))
            else -> enhance(flat, mode)
        }
        return turn(clean, turns)
    }

    // ------------------------------------------------------------------------------------------ orientation

    fun turn(p: Picture, turns: Int): Picture = when (((turns % 4) + 4) % 4) {
        1 -> rotate(p, clockwise = true)
        2 -> rotate(rotate(p, clockwise = true), clockwise = true)
        3 -> rotate(p, clockwise = false)
        else -> p
    }

    /** Quarter turns clockwise (0, 1 or 3) that put the text of the page inside [quad] upright. */
    fun turnsFor(src: Picture, quad: Quad, readability: ((Picture) -> Int)? = null): Int {
        val p = cleanBorders(enhance(warp(src, quad, 1400), Mode.BW))
        if (!textRunsVertically(p)) return 0
        if (readability == null) return 3
        val a = runCatching { readability(rotate(p, clockwise = false)) }.getOrDefault(0)
        val b = runCatching { readability(rotate(p, clockwise = true)) }.getOrDefault(0)
        return if (b > a + 5) 1 else 3
    }

    /**
     * Lines of text give the row profile (ink per row) a strong rhythm of ink and gaps; when that rhythm is much
     * stronger across the columns, the text is sideways.
     */
    fun textRunsVertically(p: Picture): Boolean {
        val q = shrink(p, 900)
        val w = q.width; val h = q.height
        val rows = DoubleArray(h); val cols = DoubleArray(w)
        var ink = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (luma(q.argb[y * w + x]) < 128) { rows[y]++; cols[x]++; ink++ }
        }
        if (ink < w * h * 0.002) return false
        fun rhythm(v: DoubleArray): Double {
            // Variation between neighbouring lines (smoothed a little), relative to the average.
            val sm = DoubleArray(v.size) { i -> (v[max(0, i - 1)] + v[i] + v[min(v.size - 1, i + 1)]) / 3 }
            val mean = sm.average()
            if (mean <= 0) return 0.0
            var d = 0.0
            for (i in sm.indices) d += (sm[i] - mean) * (sm[i] - mean)
            return d / sm.size / (mean * mean)
        }
        // Between lines of text there are empty rows; a column is seldom empty because every line crosses it.
        fun gaps(v: DoubleArray): Double {
            val first = v.indexOfFirst { it > 0 }; val last = v.indexOfLast { it > 0 }
            if (first < 0 || last <= first) return 0.0
            val peak = v.max()
            var empty = 0
            for (i in first..last) if (v[i] <= peak * 0.03) empty++
            return empty.toDouble() / (last - first + 1)
        }
        val r = rhythm(rows); val c = rhythm(cols)
        val gr = gaps(rows); val gc = gaps(cols)
        // Empty columns between lines must clearly outnumber empty rows, and either the rhythm agrees or there
        // are no empty rows at all (lines of different length make the rhythm unreliable).
        return gc > gr + 0.10 && (c > r * 1.5 || gr < 0.03)
    }

    fun rotate(p: Picture, clockwise: Boolean): Picture {
        val w = p.width; val h = p.height
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val (nx, ny) = if (clockwise) (h - 1 - y) to x else y to (w - 1 - x)
            out[ny * h + nx] = p.argb[y * w + x]
        }
        return Picture(h, w, out)
    }

    private fun shrink(p: Picture, maxSide: Int): Picture {
        val f = maxSide.toDouble() / max(p.width, p.height)
        if (f >= 1) return p
        val w = max(1, (p.width * f).roundToInt()); val h = max(1, (p.height * f).roundToInt())
        return Picture(w, h, IntArray(w * h) { i ->
            p.argb[min(p.height - 1, ((i / w) / f).toInt()) * p.width + min(p.width - 1, ((i % w) / f).toInt())]
        })
    }

    // ------------------------------------------------------------------------------------------ borders

    /**
     * Removes dark marks that touch the edge of the picture and stay near it: a corner of the table, the edge of
     * another sheet, a finger. Text in the page itself does not touch the edge, so it is kept.
     */
    fun cleanBorders(p: Picture): Picture {
        val k = max(1, max(p.width, p.height) / 1000)
        val w = (p.width + k - 1) / k; val h = (p.height + k - 1) / k
        val dark = BooleanArray(w * h)
        for (y in 0 until p.height) for (x in 0 until p.width) {
            if (luma(p.argb[y * p.width + x]) < 170) dark[(y / k) * w + x / k] = true
        }
        val band = 0.12
        val remove = BooleanArray(w * h)
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val members = IntArray(w * h)
        for (start in 0 until w * h) {
            if (!dark[start] || seen[start]) continue
            var sp = 0; var n = 0
            stack[sp++] = start; seen[start] = true
            var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
            var touches = false
            while (sp > 0) {
                val i = stack[--sp]
                members[n++] = i
                val x = i % w; val y = i / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) touches = true
                x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
                for (j in intArrayOf(i - 1, i + 1, i - w, i + w)) {
                    if (j < 0 || j >= w * h) continue
                    if ((j == i - 1 && x == 0) || (j == i + 1 && x == w - 1)) continue
                    if (dark[j] && !seen[j]) { seen[j] = true; stack[sp++] = j }
                }
            }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            val drop = if (touches) {
                // Stays within the outer band on the side(s) it touches, or is a thin line along an edge.
                x1 < w * band || x0 > w * (1 - band) || y1 < h * band || y0 > h * (1 - band) ||
                    bw <= max(3, w / 60) || bh <= max(3, h / 60)
            } else {
                // The edge of another sheet: a long thin line in the margin, running along the page edge.
                val vertical = bw <= max(3, w / 80) && bh > h * 0.15 && (x1 < w * 0.08 || x0 > w * 0.92)
                val horizontal = bh <= max(3, h / 80) && bw > w * 0.15 && (y1 < h * 0.08 || y0 > h * 0.92)
                // Dust and specks right at the edge.
                val speck = n <= 40 && (x1 < w * 0.04 || x0 > w * 0.96 || y1 < h * 0.04 || y0 > h * 0.96)
                vertical || horizontal || speck
            }
            if (drop) for (m in 0 until n) remove[members[m]] = true
        }
        val out = p.argb.copyOf()
        for (y in 0 until p.height) for (x in 0 until p.width) {
            if (remove[(y / k) * w + x / k]) out[y * p.width + x] = -1
        }
        return Picture(p.width, p.height, out)
    }

    fun full(p: Picture) = Quad(
        doubleArrayOf(0.0, p.width - 1.0, p.width - 1.0, 0.0),
        doubleArrayOf(0.0, 0.0, p.height - 1.0, p.height - 1.0),
    )

    // ------------------------------------------------------------------------------------------ detection

    /**
     * Finds the sheet of paper: works on a small copy, separates the bright paper from the background (Otsu),
     * keeps the biggest bright region and takes its four extreme corners. Null when the result does not look
     * like a page (too small, almost the whole frame, or not a convex quadrilateral).
     */
    fun findPage(src: Picture): Quad? {
        return findPage(src.width, src.height) { x, y -> luma(src.argb[y * src.width + x]) }
    }

    /** The same on any source of brightness values (0–255), such as a camera preview frame. */
    fun findPage(width: Int, height: Int, brightness: (x: Int, y: Int) -> Int): Quad? {
        val scale = min(1.0, 480.0 / max(width, height))
        val w = max(8, (width * scale).roundToInt())
        val h = max(8, (height * scale).roundToInt())
        val gray = IntArray(w * h)
        for (y in 0 until h) {
            val sy = min(height - 1, (y / scale).toInt())
            for (x in 0 until w) {
                val sx = min(width - 1, (x / scale).toInt())
                gray[y * w + x] = brightness(sx, sy)
            }
        }
        // A sheet differs from the desk by a sharp step on all four sides, a shadow only by a soft one. So: collect
        // possible outlines in several ways, keep the one whose sides really lie on such a step, then pull it tight.
        // Steps are compared as ratios (logarithms), which stay the same in the shade.
        val soft = boxBlur(gray, w, h, 1)
        val log = FloatArray(w * h) { LOG[soft[it]] }
        var best: Quad? = null
        var bestScore = 0.0
        for (c in outlines(gray, w, h)) {
            var q = c
            var score = support(log, w, h, q)
            for (reach in intArrayOf(max(w, h) / 24, max(w, h) / 60)) {
                val tight = tighten(log, w, h, q, reach) ?: continue
                val s = support(log, w, h, tight)
                if (s >= score) { q = tight; score = s }
            }
            val share = q.area() / (w.toDouble() * h)
            if (share < 0.15 || share > 0.985 || !isConvex(q)) continue
            // Of equally clear outlines the larger one: the smaller is a part of the page.
            val total = score * (0.8 + 0.2 * share)
            if (score >= 0.55 && total > bestScore) { best = q; bestScore = total }
        }
        val q = best ?: return null
        return inset(Quad(DoubleArray(4) { (q.x[it] + 0.5) / scale }, DoubleArray(4) { (q.y[it] + 0.5) / scale }), 0.008)
    }

    /** Candidate outlines, found on a half-size copy: bright areas at several levels, and areas enclosed by sharp steps. */
    private fun outlines(gray: IntArray, w: Int, h: Int): List<Quad> {
        val sw = w / 2; val sh = h / 2
        val small = IntArray(sw * sh) { i ->
            val o = (i / sw) * 2 * w + (i % sw) * 2
            (gray[o] + gray[o + 1] + gray[o + w] + gray[o + w + 1]) / 4
        }
        val blurred = boxBlur(small, sw, sh, 1)
        val out = ArrayList<Quad>()
        fun add(mask: BooleanArray) {
            val region = largestRegion(mask, sw, sh) ?: return
            if (region.size < 0.12 * sw * sh) return
            val q = corners(region, sw)
            val doubled = Quad(DoubleArray(4) { q.x[it] * 2 + 0.5 }, DoubleArray(4) { q.y[it] * 2 + 0.5 })
            if (isConvex(doubled) && region.size > 0.6 * q.area()) out += doubled
        }
        val t = otsu(blurred)
        for (f in doubleArrayOf(1.0, 0.85, 0.7, 0.58, 0.47, 1.15)) { val level = (t * f).toInt(); add(BooleanArray(sw * sh) { blurred[it] > level }) }
        // Relative brightness: each pixel against its wide surroundings, so a shaded corner still counts as paper.
        val around = boxBlur(blurred, sw, sh, max(sw, sh) / 5)
        for (f in intArrayOf(92, 80)) add(BooleanArray(sw * sh) { blurred[it] * 100 > around[it] * f })
        // Sharp steps as walls: the page is the largest area they enclose.
        val step = FloatArray(sw * sh)
        for (y in 1 until sh - 1) for (x in 1 until sw - 1) {
            val i = y * sw + x
            step[i] = hypot(LOG[blurred[i + 1]] - LOG[blurred[i - 1]], LOG[blurred[i + sw]] - LOG[blurred[i - sw]])
        }
        for (wall in floatArrayOf(0.10f, 0.16f, 0.25f)) add(BooleanArray(sw * sh) { step[it] < wall })
        return out
    }

    /** The outermost points of an area in the four diagonal directions. */
    private fun corners(region: IntArray, w: Int): Quad {
        var tl = 0; var tr = 0; var br = 0; var bl = 0
        var tlV = Int.MAX_VALUE; var trV = Int.MIN_VALUE; var brV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
        for (i in region) {
            val x = i % w; val y = i / w
            if (x + y < tlV) { tlV = x + y; tl = i }
            if (x + y > brV) { brV = x + y; br = i }
            if (x - y > trV) { trV = x - y; tr = i }
            if (x - y < blV) { blV = x - y; bl = i }
        }
        val idx = intArrayOf(tl, tr, br, bl)
        return Quad(DoubleArray(4) { (idx[it] % w).toDouble() }, DoubleArray(4) { (idx[it] / w).toDouble() })
    }

    /** How much brighter it is just inside than just outside, [off] pixels further out than the point given. */
    private fun rise(log: FloatArray, w: Int, h: Int, x: Double, y: Double, nx: Double, ny: Double, off: Int): Float {
        var inner = 0f; var outer = 0f
        for (d in 1..3) {
            val ix = (x + nx * (off - d)).roundToInt(); val iy = (y + ny * (off - d)).roundToInt()
            val ox = (x + nx * (off + d)).roundToInt(); val oy = (y + ny * (off + d)).roundToInt()
            if (ix !in 0 until w || iy !in 0 until h || ox !in 0 until w || oy !in 0 until h) return 0f
            inner += log[iy * w + ix]; outer += log[oy * w + ox]
        }
        return (inner - outer) / 3
    }

    private const val SAMPLES = 40

    /** 0–1: the share of each side that lies on a clear bright-to-dark step; the weakest side counts double. */
    private fun support(log: FloatArray, w: Int, h: Int, q: Quad): Double {
        var sum = 0.0; var least = 1.0
        for (s in 0 until 4) {
            val e = (s + 1) % 4
            val dx = q.x[e] - q.x[s]; val dy = q.y[e] - q.y[s]
            val len = max(1.0, hypot(dx, dy))
            val nx = dy / len; val ny = -dx / len // outward, the corners run clockwise
            var hits = 0.0
            for (k in 1..SAMPLES) {
                val f = k / (SAMPLES + 1.0)
                var r = 0f
                for (off in -2..2) r = max(r, rise(log, w, h, q.x[s] + dx * f, q.y[s] + dy * f, nx, ny, off))
                hits += min(1.0, r / 0.16)
            }
            val side = hits / SAMPLES
            sum += side; least = min(least, side)
        }
        return (sum + least) / 5
    }

    /** Moves every side onto the strongest step within [reach] pixels, ignoring points that do not fit a straight line. */
    private fun tighten(log: FloatArray, w: Int, h: Int, q: Quad, reach: Int): Quad? {
        val a = DoubleArray(4); val b = DoubleArray(4); val c = DoubleArray(4) // a·x + b·y = c
        for (s in 0 until 4) {
            val e = (s + 1) % 4
            val dx = q.x[e] - q.x[s]; val dy = q.y[e] - q.y[s]
            val len = hypot(dx, dy)
            if (len < 20) return null
            val nx = dy / len; val ny = -dx / len
            val at = ArrayList<DoubleArray>() // position along the side, offset, strength
            for (k in 1..SAMPLES) {
                val f = k / (SAMPLES + 1.0)
                val x = q.x[s] + dx * f; val y = q.y[s] + dy * f
                var top = 0.07f; var where = 0; var found = false
                for (off in -reach..reach) {
                    val r = rise(log, w, h, x, y, nx, ny, off)
                    if (r > top) { top = r; where = off; found = true }
                }
                if (found) at += doubleArrayOf(f, where.toDouble(), top.toDouble())
            }
            if (at.size < SAMPLES / 3) { a[s] = nx; b[s] = ny; c[s] = nx * q.x[s] + ny * q.y[s]; continue }
            // The straight line through two of the points that most of the others agree with.
            var m = 0.0; var n = 0.0; var most = -1.0
            for (i in at.indices) for (j in i + 5 until at.size step 3) {
                val slope = (at[j][1] - at[i][1]) / (at[j][0] - at[i][0])
                val start = at[i][1] - slope * at[i][0]
                var votes = 0.0
                for (p in at) if (abs(p[1] - start - slope * p[0]) < 1.6) votes += min(p[2], 0.3)
                if (votes > most) { most = votes; m = slope; n = start }
            }
            if (most < 0) return null
            // Least squares over the points that agree.
            var sw = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
            for (p in at) if (abs(p[1] - n - m * p[0]) < 1.6) { sw++; sx += p[0]; sy += p[1]; sxx += p[0] * p[0]; sxy += p[0] * p[1] }
            val det = sw * sxx - sx * sx
            if (sw >= 4 && abs(det) > 1e-6) { m = (sw * sxy - sx * sy) / det; n = (sy - m * sx) / sw }
            val x1 = q.x[s] + nx * n; val y1 = q.y[s] + ny * n
            val x2 = q.x[e] + nx * (n + m); val y2 = q.y[e] + ny * (n + m)
            a[s] = y2 - y1; b[s] = x1 - x2; c[s] = a[s] * x1 + b[s] * y1
        }
        val x = DoubleArray(4); val y = DoubleArray(4)
        for (k in 0 until 4) {
            val s = (k + 3) % 4 // corner k is where the side before it meets side k
            val det = a[s] * b[k] - a[k] * b[s]
            if (abs(det) < 1e-9) return null
            x[k] = (c[s] * b[k] - c[k] * b[s]) / det
            y[k] = (a[s] * c[k] - a[k] * c[s]) / det
            if (x[k] < -0.03 * w || x[k] > 1.03 * w || y[k] < -0.03 * h || y[k] > 1.03 * h) return null
            x[k] = x[k].coerceIn(0.0, w - 1.0); y[k] = y[k].coerceIn(0.0, h - 1.0)
        }
        return Quad(x, y).takeIf { isConvex(it) }
    }

    private val LOG = FloatArray(256) { ln(it + 6f) }

    /** Pulls each corner a little toward the centre so no sliver of the table is left at the edges. */
    private fun inset(q: Quad, f: Double): Quad {
        val cx = q.x.average(); val cy = q.y.average()
        return Quad(DoubleArray(4) { q.x[it] + (cx - q.x[it]) * f * 2 }, DoubleArray(4) { q.y[it] + (cy - q.y[it]) * f * 2 })
    }

    /** True for a proper four-sided shape: no crossed sides and no inward corner. */
    fun isConvex(q: Quad): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val a = i; val b = (i + 1) % 4; val c = (i + 2) % 4
            val cross = (q.x[b] - q.x[a]) * (q.y[c] - q.y[b]) - (q.y[b] - q.y[a]) * (q.x[c] - q.x[b])
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    private fun largestRegion(mask: BooleanArray, w: Int, h: Int): IntArray? {
        val label = IntArray(w * h)
        var best: IntArray? = null
        val stack = IntArray(w * h)
        val buf = IntArray(w * h)
        var next = 1
        for (start in 0 until w * h) {
            if (!mask[start] || label[start] != 0) continue
            var sp = 0; var n = 0
            stack[sp++] = start; label[start] = next
            while (sp > 0) {
                val p = stack[--sp]
                buf[n++] = p
                val x = p % w; val y = p / w
                if (x > 0 && mask[p - 1] && label[p - 1] == 0) { label[p - 1] = next; stack[sp++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && label[p + 1] == 0) { label[p + 1] = next; stack[sp++] = p + 1 }
                if (y > 0 && mask[p - w] && label[p - w] == 0) { label[p - w] = next; stack[sp++] = p - w }
                if (y < h - 1 && mask[p + w] && label[p + w] == 0) { label[p + w] = next; stack[sp++] = p + w }
            }
            if (best == null || n > best.size) best = buf.copyOf(n)
            next++
        }
        return best
    }

    private fun otsu(gray: IntArray): Int {
        val hist = IntArray(256)
        for (g in gray) hist[g]++
        val total = gray.size.toDouble()
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = 0.0; var t = 127
        for (i in 0 until 256) {
            wB += hist[i]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }

    // ------------------------------------------------------------------------------------------ straightening

    /** Maps the quad onto an upright rectangle whose size follows the quad's sides (longest side ≤ [maxSide]). */
    fun warp(src: Picture, q: Quad, maxSide: Int = 2480): Picture {
        val top = hypot(q.x[1] - q.x[0], q.y[1] - q.y[0])
        val bottom = hypot(q.x[2] - q.x[3], q.y[2] - q.y[3])
        val left = hypot(q.x[3] - q.x[0], q.y[3] - q.y[0])
        val right = hypot(q.x[2] - q.x[1], q.y[2] - q.y[1])
        var ow = max(top, bottom)
        var oh = max(left, right)
        val f = min(1.0, maxSide / max(ow, oh))
        ow *= f; oh *= f
        val w = max(1, ow.roundToInt()); val h = max(1, oh.roundToInt())
        // Homography from the output rectangle to the source quad.
        val m = homography(
            doubleArrayOf(0.0, w - 1.0, w - 1.0, 0.0), doubleArrayOf(0.0, 0.0, h - 1.0, h - 1.0),
            q.x, q.y,
        )
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val d = m[6] * x + m[7] * y + 1.0
                val sx = (m[0] * x + m[1] * y + m[2]) / d
                val sy = (m[3] * x + m[4] * y + m[5]) / d
                out[y * w + x] = sample(src, sx, sy)
            }
        }
        return Picture(w, h, out)
    }

    private fun sample(p: Picture, x: Double, y: Double): Int {
        val x0 = x.toInt().coerceIn(0, p.width - 1); val y0 = y.toInt().coerceIn(0, p.height - 1)
        val x1 = min(p.width - 1, x0 + 1); val y1 = min(p.height - 1, y0 + 1)
        val fx = (x - x0).coerceIn(0.0, 1.0); val fy = (y - y0).coerceIn(0.0, 1.0)
        val a = p.argb[y0 * p.width + x0]; val b = p.argb[y0 * p.width + x1]
        val c = p.argb[y1 * p.width + x0]; val d = p.argb[y1 * p.width + x1]
        fun ch(s: Int): Int {
            val va = (a shr s) and 255; val vb = (b shr s) and 255; val vc = (c shr s) and 255; val vd = (d shr s) and 255
            val top = va + (vb - va) * fx; val bot = vc + (vd - vc) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Solves the 8 unknowns of a projective map that sends (sx,sy)[i] to (dx,dy)[i]. */
    private fun homography(sx: DoubleArray, sy: DoubleArray, dx: DoubleArray, dy: DoubleArray): DoubleArray {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            a[2 * i] = doubleArrayOf(sx[i], sy[i], 1.0, 0.0, 0.0, 0.0, -sx[i] * dx[i], -sy[i] * dx[i], dx[i])
            a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, sx[i], sy[i], 1.0, -sx[i] * dy[i], -sy[i] * dy[i], dy[i])
        }
        for (col in 0 until 8) {
            var piv = col
            for (r in col + 1 until 8) if (abs(a[r][col]) > abs(a[piv][col])) piv = r
            val tmp = a[col]; a[col] = a[piv]; a[piv] = tmp
            val div = a[col][col]
            for (k in col until 9) a[col][k] /= div
            for (r in 0 until 8) if (r != col) {
                val f = a[r][col]
                if (f != 0.0) for (k in col until 9) a[r][k] -= f * a[col][k]
            }
        }
        return DoubleArray(8) { a[it][8] }
    }

    // ------------------------------------------------------------------------------------------ clean-up

    /**
     * BW: black text on white (local threshold, like a photocopy). COLOR: shadows and the paper's tint removed,
     * ink colours kept. GRAY: the same in shades of grey.
     */
    fun enhance(p: Picture, mode: Mode): Picture {
        val w = p.width; val h = p.height; val n = w * h
        val gray = IntArray(n) { luma(p.argb[it]) }
        // Estimate the paper's brightness everywhere: on a quarter-size copy, remove the text (max filter), then
        // blur widely. Shadows and tinted paper end up in [bg]; dividing by it flattens them.
        val k = 4
        val sw = max(1, w / k); val sh = max(1, h / k)
        val small = IntArray(sw * sh) { i -> gray[min(h - 1, (i / sw) * k) * w + min(w - 1, (i % sw) * k)] }
        val radius = max(3, max(sw, sh) / 40)
        val bgSmall = boxBlur(maxFilter(small, sw, sh, max(2, radius / 2)), sw, sh, radius)
        val bg = IntArray(n) { i -> bgSmall[min(sh - 1, (i / w) / k) * sw + min(sw - 1, (i % w) / k)] }
        val out = IntArray(n)
        when (mode) {
            Mode.ORIGINAL -> return p
            Mode.BW -> {
                for (i in 0 until n) {
                    val b = max(1, bg[i])
                    val norm = gray[i] * 255 / b
                    out[i] = if (norm < 200) 0xFF000000.toInt() else -1
                }
            }
            Mode.GRAY, Mode.COLOR -> {
                for (i in 0 until n) {
                    val b = max(1, bg[i]).toDouble()
                    val c = p.argb[i]
                    fun fix(v: Int): Int {
                        val norm = v * 255.0 / b // 255 = paper
                        // Paper (and light shadows on it) to pure white; ink darker with a gentle curve.
                        if (norm >= 218) return 255
                        val t = ((norm - 70.0) / (218.0 - 70.0)).coerceIn(0.0, 1.0)
                        return (255 * t * t).roundToInt().coerceIn(0, 255)
                    }
                    // Light, faintly tinted areas (paper, shadows, stains) become plain white.
                    if (gray[i] * 255.0 / b >= 196) { out[i] = -1; continue }
                    out[i] = if (mode == Mode.GRAY) {
                        val g = fix(gray[i]); (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                    } else {
                        (0xFF shl 24) or (fix((c shr 16) and 255) shl 16) or (fix((c shr 8) and 255) shl 8) or fix(c and 255)
                    }
                }
            }
        }
        return Picture(w, h, out)
    }

    // ------------------------------------------------------------------------------------------ helpers

    private fun luma(c: Int): Int = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000

    /** Mean over a (2r+1)² square, via an integral image. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += src[y * w + x]
                integral[(y + 1) * (w + 1) + x + 1] = integral[y * (w + 1) + x + 1] + row
            }
        }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
                val s = integral[y1 * (w + 1) + x1] - integral[y0 * (w + 1) + x1] - integral[y1 * (w + 1) + x0] + integral[y0 * (w + 1) + x0]
                out[y * w + x] = (s / ((y1 - y0) * (x1 - x0))).toInt()
            }
        }
        return out
    }

    /** Brightest value in a (2r+1)² square (separable), which removes thin dark strokes such as text. */
    private fun maxFilter(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val tmp = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            for (k in max(0, x - r)..min(w - 1, x + r)) m = max(m, src[y * w + k])
            tmp[y * w + x] = m
        }
        val out = IntArray(w * h)
        for (x in 0 until w) for (y in 0 until h) {
            var m = 0
            for (k in max(0, y - r)..min(h - 1, y + r)) m = max(m, tmp[k * w + x])
            out[y * w + x] = m
        }
        return out
    }

}
