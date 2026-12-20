package com.musacmyk.konverta.convert

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns a photo of a page into a "scan": finds the paper, straightens it (perspective correction) and cleans it up.
 * Pure Kotlin on ARGB int arrays, so the phone and the Windows app give the same result.
 */
object DocScanner {

    enum class Mode { BW, COLOR, GRAY }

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

    /** The whole pipeline: detect, straighten, enhance. Falls back to the full picture when no page is found. */
    fun scan(src: Picture, mode: Mode, maxSide: Int = 2480): Picture {
        val quad = findPage(src) ?: full(src)
        val flat = warp(src, quad, maxSide)
        return enhance(flat, mode)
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
        val scale = min(1.0, 480.0 / max(src.width, src.height))
        val w = max(8, (src.width * scale).roundToInt())
        val h = max(8, (src.height * scale).roundToInt())
        val gray = IntArray(w * h)
        for (y in 0 until h) {
            val sy = min(src.height - 1, (y / scale).toInt())
            for (x in 0 until w) {
                val sx = min(src.width - 1, (x / scale).toInt())
                gray[y * w + x] = luma(src.argb[sy * src.width + sx])
            }
        }
        val blurred = boxBlur(gray, w, h, max(2, w / 120))
        val t = otsu(blurred)
        val mask = BooleanArray(w * h) { blurred[it] > t }
        // A thin border so paper touching the frame edge does not merge with a bright edge band.
        val region = largestRegion(mask, w, h) ?: return null
        val area = region.size.toDouble() / (w * h)
        if (area < 0.15) return null

        var tl = -1; var tr = -1; var br = -1; var bl = -1
        var tlV = Int.MAX_VALUE; var trV = Int.MIN_VALUE; var brV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
        for (i in region) {
            val x = i % w; val y = i / w
            if (x + y < tlV) { tlV = x + y; tl = i }
            if (x + y > brV) { brV = x + y; br = i }
            if (x - y > trV) { trV = x - y; tr = i }
            if (x - y < blV) { blV = x - y; bl = i }
        }
        val idx = intArrayOf(tl, tr, br, bl)
        val q = Quad(
            DoubleArray(4) { (idx[it] % w + 0.5) / scale },
            DoubleArray(4) { (idx[it] / w + 0.5) / scale },
        )
        val quadShare = q.area() / (src.width.toDouble() * src.height)
        // The paper must fill most of the region we found (a rectangle-ish blob), and not simply be the frame.
        val fill = region.size / (q.area() * scale * scale)
        if (quadShare < 0.15 || quadShare > 0.985 || fill < 0.80 || !convex(q)) return null
        return inset(q, 0.008)
    }

    /** Pulls each corner a little toward the centre so no sliver of the table is left at the edges. */
    private fun inset(q: Quad, f: Double): Quad {
        val cx = q.x.average(); val cy = q.y.average()
        return Quad(DoubleArray(4) { q.x[it] + (cx - q.x[it]) * f * 2 }, DoubleArray(4) { q.y[it] + (cy - q.y[it]) * f * 2 })
    }

    private fun convex(q: Quad): Boolean {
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
                        // Stretch so paper is pure white and ink gets darker.
                        val s = (norm - 60.0) * 255.0 / (235.0 - 60.0)
                        return s.roundToInt().coerceIn(0, 255)
                    }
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
