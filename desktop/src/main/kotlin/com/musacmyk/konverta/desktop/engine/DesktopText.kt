package com.musacmyk.konverta.desktop.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import java.awt.Color
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.PathIterator
import java.io.File
import java.text.AttributedString
import kotlin.math.min

/**
 * Text → A4 PDF. Lines are laid out by Java's text engine (it joins Arabic letters, places harakat, orders
 * right-to-left text and shapes Indic and Thai scripts) and drawn into the PDF as vector outlines, so every script
 * looks right with any font set the computer has.
 */
object DesktopText {
    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val MARGIN = 50f
    private const val SIZE = 11f
    private const val GAP = 6f

    private class Placed(val layout: TextLayout, val rtl: Boolean)

    private val installed: Set<String> by lazy {
        java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
    }

    /**
     * A font family that really draws [text]'s script. Java's "SansSerif" draws nothing for Arabic on Windows,
     * so each script gets a Windows font known to cover it (first one installed wins).
     */
    fun familyFor(text: String): String {
        val script = text.codePoints().toArray().asSequence()
            .map { Character.UnicodeScript.of(it) }
            .firstOrNull { it != Character.UnicodeScript.COMMON && it != Character.UnicodeScript.INHERITED && it != Character.UnicodeScript.LATIN }
        val wanted = when (script) {
            Character.UnicodeScript.ARABIC, Character.UnicodeScript.HEBREW, Character.UnicodeScript.SYRIAC ->
                listOf("Tahoma", "Segoe UI", "Times New Roman")
            Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.BENGALI, Character.UnicodeScript.TAMIL,
            Character.UnicodeScript.TELUGU, Character.UnicodeScript.GUJARATI, Character.UnicodeScript.GURMUKHI,
            Character.UnicodeScript.KANNADA, Character.UnicodeScript.MALAYALAM -> listOf("Nirmala UI", "Mangal")
            Character.UnicodeScript.THAI -> listOf("Leelawadee UI", "Tahoma")
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA ->
                listOf("Yu Gothic UI", "Microsoft YaHei", "MS Gothic")
            Character.UnicodeScript.HANGUL -> listOf("Malgun Gothic")
            Character.UnicodeScript.JAVANESE -> listOf("Javanese Text")
            null -> listOf("Segoe UI", "Arial")
            else -> listOf("Segoe UI", "Tahoma")
        }
        val pick = wanted.firstOrNull { it in installed && Font(it, Font.PLAIN, 12).canDisplayUpTo(text) == -1 }
            ?: wanted.firstOrNull { it in installed }
        return pick ?: "SansSerif"
    }

    suspend fun toPdf(text: String, out: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
        val frc = FontRenderContext(null, true, true)
        val width = PAGE_W - 2 * MARGIN
        val paragraphs = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

        // Lay out every line first, then split them over pages.
        val pages = ArrayList<MutableList<Pair<Placed?, Float>>>() // (line or null for a blank, its height)
        var page = ArrayList<Pair<Placed?, Float>>()
        var used = 0f
        fun add(item: Placed?, height: Float) {
            if (used + height > PAGE_H - 2 * MARGIN && page.isNotEmpty()) {
                pages.add(page)
                page = ArrayList()
                used = 0f
            }
            page.add(item to height)
            used += height
        }
        for ((k, para) in paragraphs.withIndex()) {
            ensureActive()
            if (para.isBlank()) {
                add(null, SIZE * 0.8f)
                continue
            }
            val font = Font(familyFor(para), Font.PLAIN, 1).deriveFont(SIZE)
            val str = AttributedString(para.replace('\t', ' ')).apply {
                addAttribute(TextAttribute.FONT, font)
            }
            val measurer = LineBreakMeasurer(str.iterator, frc)
            while (measurer.position < para.length) {
                val layout = measurer.nextLayout(width)
                add(Placed(layout, !layout.isLeftToRight), layout.ascent + layout.descent + layout.leading + 2f)
            }
            add(null, GAP)
            onProgress(0.6f * (k + 1) / paragraphs.size)
        }
        if (page.isNotEmpty() || pages.isEmpty()) pages.add(page)

        PDDocument().use { doc ->
            for ((i, lines) in pages.withIndex()) {
                ensureActive()
                val pdPage = PDPage(PDRectangle.A4)
                doc.addPage(pdPage)
                PDPageContentStream(doc, pdPage).use { cs ->
                    cs.setNonStrokingColor(Color.BLACK)
                    var y = MARGIN
                    for ((item, height) in lines) {
                        if (item != null) {
                            // Outlines, not font text: right for every script whatever fonts the PC has.
                            drawShape(cs, outline(item, y, width))
                        }
                        y += height
                    }
                }
                onProgress(0.6f + 0.4f * (i + 1) / pages.size)
            }
            doc.save(out)
        }
        onProgress(min(1f, 1f))
    }

    /** The line's glyph outlines at its place on the page (top-left origin, like Java2D). */
    private fun outline(item: Placed, top: Float, width: Float): Shape {
        val l = item.layout
        val x = if (item.rtl) MARGIN + width - l.advance else MARGIN
        return l.getOutline(AffineTransform.getTranslateInstance(x.toDouble(), (top + l.ascent).toDouble()))
    }

    /** Java2D path → PDF path, flipping y (PDF's origin is bottom-left). */
    private fun drawShape(cs: PDPageContentStream, shape: Shape) {
        val it = shape.getPathIterator(null)
        val c = FloatArray(6)
        var lastX = 0f
        var lastY = 0f
        var any = false
        while (!it.isDone) {
            when (it.currentSegment(c)) {
                PathIterator.SEG_MOVETO -> { cs.moveTo(c[0], PAGE_H - c[1]); lastX = c[0]; lastY = c[1]; any = true }
                PathIterator.SEG_LINETO -> { cs.lineTo(c[0], PAGE_H - c[1]); lastX = c[0]; lastY = c[1] }
                PathIterator.SEG_QUADTO -> {
                    // quadratic → cubic
                    val c1x = lastX + 2f / 3f * (c[0] - lastX)
                    val c1y = lastY + 2f / 3f * (c[1] - lastY)
                    val c2x = c[2] + 2f / 3f * (c[0] - c[2])
                    val c2y = c[3] + 2f / 3f * (c[1] - c[3])
                    cs.curveTo(c1x, PAGE_H - c1y, c2x, PAGE_H - c2y, c[2], PAGE_H - c[3])
                    lastX = c[2]; lastY = c[3]
                }
                PathIterator.SEG_CUBICTO -> {
                    cs.curveTo(c[0], PAGE_H - c[1], c[2], PAGE_H - c[3], c[4], PAGE_H - c[5])
                    lastX = c[4]; lastY = c[5]
                }
                PathIterator.SEG_CLOSE -> cs.closePath()
            }
            it.next()
        }
        if (!any) return
        if (it.windingRule == PathIterator.WIND_EVEN_ODD) cs.fillEvenOdd() else cs.fill()
    }
}
