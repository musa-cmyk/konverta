package com.musacmyk.konverta.convert

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Rebuilds readable lines and paragraphs from glyph positions, for PDFs where reading glyphs in drawing order
 * gives scrambled text. Made for PDFs from Chrome/Skia (also "Save as PDF" in Android, and many web and AI
 * tools): they wrap each shaped cluster in an ActualText span holding the real letters (so ligatures like لا and
 * stacked harakat come out right) and wrap right-to-left runs in a ReversedChars block written in visual order.
 *
 * Pure Kotlin (no Android, no PDFBox) so it can be tested on a PC.
 */
object LineBuilder {

    /**
     * One drawn glyph. [y] grows downwards (top of page = 0). [span] / [actual]: the ActualText span the glyph is in
     * (-1 / null if none). [block]: the ReversedChars block it is in (-1 if none).
     */
    class Glyph(
        val text: String,
        val x0: Float,
        val x1: Float,
        val y: Float,
        val size: Float,
        val span: Int,
        val actual: String?,
        val block: Int,
    )

    class Line(val text: String, val rtl: Boolean, val x0: Float, val x1: Float, val y: Float, val size: Float)

    private class Piece(
        var text: String,
        val glyphs: MutableList<Glyph>,
        val block: Int,
        val actual: Boolean,
    ) {
        var x0 = 0f
        var x1 = 0f
        var y = 0f
        var size = 1f
        var solid = false
    }

    private class Unit(val text: String, val x0: Float, val x1: Float, val y: Float, val size: Float, val actual: Boolean)

    private val MIRROR = mapOf(
        '(' to ')', ')' to '(', '[' to ']', ']' to '[', '{' to '}', '}' to '{',
        '<' to '>', '>' to '<', '«' to '»', '»' to '«',
    )

    // --------------------------------------------------------------------------------------- glyphs → lines

    fun lines(glyphs: List<Glyph>): List<Line> = toLines(units(pieces(glyphs)))

    /** Glyphs → logical pieces: one per ActualText span, or one per loose glyph; stream order kept. */
    private fun pieces(glyphs: List<Glyph>): List<Piece> {
        val out = ArrayList<Piece>()
        val bySpan = HashMap<Int, Piece>()
        for (g in glyphs) {
            if (g.span >= 0) {
                val p = bySpan.getOrPut(g.span) {
                    Piece(g.actual ?: "", ArrayList(), g.block, true).also { out.add(it) }
                }
                p.glyphs.add(g)
            } else {
                val t = g.text.replace("\u0000", "")
                if (t.isNotEmpty()) out.add(Piece(t, mutableListOf(g), g.block, false))
            }
        }
        for (p in out) {
            p.x0 = p.glyphs.minOf { it.x0 }
            p.x1 = p.glyphs.maxOf { it.x1 }
            val wide = p.glyphs.maxByOrNull { it.x1 - it.x0 }!!
            p.y = wide.y
            p.size = wide.size
            p.solid = wide.x1 - wide.x0 >= 0.5f
        }
        return out
    }

    /** ReversedChars blocks become units whose text is the block read backwards (= logical order). */
    private fun units(ps: List<Piece>): List<Unit> {
        val out = ArrayList<Unit>()
        var i = 0
        while (i < ps.size) {
            val p = ps[i]
            if (p.block < 0) {
                out.add(Unit(p.text, p.x0, p.x1, p.y, p.size, p.actual))
                i++
                continue
            }
            var j = i
            while (j < ps.size && ps[j].block == p.block) j++
            val block = ps.subList(i, j)
            // Pieces holding only marks (zero-width harakat) take the baseline of the nearest solid piece.
            val solidIdx = block.indices.filter { block[it].solid }
            for (k in block.indices) {
                val q = block[k]
                if (!q.solid && solidIdx.isNotEmpty()) {
                    val ref = block[solidIdx.minByOrNull { abs(it - k) }!!]
                    q.y = ref.y
                    q.size = ref.size
                }
            }
            // A block normally sits on one line; split it if it does not.
            val groups = ArrayList<MutableList<Piece>>()
            for (q in block) {
                val g = groups.firstOrNull { abs(it[0].y - q.y) < 0.45f * max(it[0].size, q.size) }
                if (g != null) g.add(q) else groups.add(mutableListOf(q))
            }
            for (g in groups) {
                val solid = g.filter { it.solid }.ifEmpty { g }
                out.add(
                    Unit(
                        text = g.asReversed().joinToString("") { it.text },
                        x0 = g.minOf { it.x0 },
                        x1 = g.maxOf { it.x1 },
                        y = solid[0].y,
                        size = solid.maxOf { it.size },
                        actual = true,
                    )
                )
            }
            i = j
        }
        return out
    }

    private class Group(val y: Float, val size: Float, val items: MutableList<Unit>)

    private fun toLines(units: List<Unit>): List<Line> {
        val groups = ArrayList<Group>()
        for (u in units.sortedBy { it.y }) {
            val g = groups.firstOrNull { abs(it.y - u.y) < 0.45f * max(it.size, u.size) }
            if (g != null) g.items.add(u) else groups.add(Group(u.y, u.size, mutableListOf(u)))
        }
        val res = ArrayList<Line>()
        for (g in groups.sortedBy { it.y }) {
            val r = g.items.filter { kind(it.text) == 'R' }.sumOf { it.text.length }
            val l = g.items.filter { kind(it.text) == 'L' }.sumOf { it.text.length }
            val rtl = r > 0 && r >= l
            val vis = g.items.sortedBy { (it.x0 + it.x1) / 2f }
            val toks = ArrayList<Unit>()
            for ((k, b) in vis.withIndex()) {
                if (k > 0) {
                    val a = vis[k - 1]
                    val gap = b.x0 - a.x1
                    val size = max(a.size, b.size)
                    if (gap > 2.5f * size) toks.add(Unit("\t", 0f, 0f, 0f, 0f, true))
                    else if (gap > 0.22f * size && a.text.isNotBlank() && b.text.isNotBlank()) toks.add(Unit(" ", 0f, 0f, 0f, 0f, true))
                }
                toks.add(b)
            }
            val ordered = fixRuns(if (rtl) toks.asReversed() else toks, rtl)
            val text = ordered.joinToString("") { it.text }
                .split('\t').joinToString("\t") { part -> part.trim().replace(Regex("\\s+"), " ") }
                .trim()
            if (text.isNotEmpty()) {
                res.add(Line(text, rtl, vis.first().x0, vis.maxOf { it.x1 }, g.y, g.size))
            }
        }
        return res
    }

    /** First letter with a direction: 'R' right-to-left, 'L' left-to-right, 'N' a digit, 'O' none. */
    internal fun kind(text: String): Char {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.getDirectionality(cp)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return 'R'
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return 'L'
                Character.DIRECTIONALITY_EUROPEAN_NUMBER, Character.DIRECTIONALITY_ARABIC_NUMBER -> return 'N'
            }
            i += Character.charCount(cp)
        }
        return 'O'
    }

    /** [seq] is in reading order for the line's direction; runs of the other direction are turned back around. */
    private fun fixRuns(seq: List<Unit>, rtl: Boolean): List<Unit> {
        val other = if (rtl) 'L' else 'R'
        val kinds = seq.map { val k = kind(it.text); if (rtl && k == 'N') 'L' else k }
        val res = ArrayList<Unit>(seq.size)
        var i = 0
        while (i < seq.size) {
            if (kinds[i] == other) {
                var j = i
                var last = i
                while (j < seq.size && (kinds[j] == other || kinds[j] == 'O' || kinds[j] == 'N')) {
                    if (kinds[j] == other || kinds[j] == 'N') last = j
                    j++
                }
                for (k in last downTo i) res.add(seq[k])
                i = last + 1
            } else {
                val u = seq[i]
                // Loose brackets in right-to-left text are drawn mirrored; give back the logical one.
                if (rtl && !u.actual && kinds[i] == 'O') {
                    res.add(Unit(u.text.map { MIRROR[it] ?: it }.joinToString(""), u.x0, u.x1, u.y, u.size, u.actual))
                } else res.add(u)
                i++
            }
        }
        return res
    }

    // --------------------------------------------------------------------------------------- lines → paragraphs

    private val LIST_START = Regex("^([0-9٠-٩۰-۹]+[.)\\-]|[أبجدهوزحطيabcdefghABCDEFGH][.)]|[-•●▪◦*])\\s")

    /**
     * Joins lines that were only wrapped by the page width: a line that runs to the far margin, followed by a line
     * that does not start a new list item and is close below it, continues the same paragraph.
     */
    fun paragraphs(lines: List<Line>): List<String> {
        if (lines.isEmpty()) return emptyList()
        val left = lines.minOf { it.x0 }
        val right = lines.maxOf { it.x1 }
        val width = max(1f, right - left)
        val out = ArrayList<String>()
        var cur = StringBuilder(lines[0].text)
        for (k in 1 until lines.size) {
            val prev = lines[k - 1]
            val line = lines[k]
            val fullWidth = if (prev.rtl) prev.x0 - left < 0.12f * width else right - prev.x1 < 0.12f * width
            val close = line.y - prev.y < 1.9f * max(prev.size, line.size)
            val continues = fullWidth && close && prev.rtl == line.rtl && !prev.text.contains('\t') &&
                !line.text.contains('\t') && !LIST_START.containsMatchIn(line.text)
            if (continues) {
                cur.append(' ').append(line.text)
            } else {
                out.add(cur.toString())
                cur = StringBuilder(line.text)
            }
        }
        out.add(cur.toString())
        return out
    }

    @Suppress("unused")
    private fun clamp(v: Float, lo: Float, hi: Float) = min(hi, max(lo, v))
}
