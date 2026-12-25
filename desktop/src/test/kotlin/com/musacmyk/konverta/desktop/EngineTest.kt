package com.musacmyk.konverta.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.musacmyk.konverta.convert.DocScanner
import com.musacmyk.konverta.convert.DocxText
import com.musacmyk.konverta.convert.PagePlan
import com.musacmyk.konverta.convert.Paper
import com.musacmyk.konverta.convert.ScanOptions
import com.musacmyk.konverta.convert.ScanQuality
import com.musacmyk.konverta.desktop.engine.Action
import com.musacmyk.konverta.desktop.engine.Clip
import com.musacmyk.konverta.desktop.engine.DesktopConverters
import com.musacmyk.konverta.desktop.engine.DesktopImages
import com.musacmyk.konverta.desktop.engine.DesktopOcr
import com.musacmyk.konverta.desktop.engine.DesktopPdf
import com.musacmyk.konverta.desktop.engine.DesktopText
import com.musacmyk.konverta.desktop.engine.Ffmpeg
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Runs every desktop engine once on generated files (CI runs this on Windows before packaging). */
class EngineTest {
    private val dir: File = Files.createTempDirectory("konverta-test").toFile()

    private fun pages(f: File) = PDDocument.load(f).use { it.numberOfPages }

    private fun textPdf(name: String, vararg lines: String): File {
        val f = File(dir, name)
        PDDocument().use { doc ->
            for (line in lines) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText(line)
                    cs.endText()
                }
            }
            doc.save(f)
        }
        return f
    }

    @Test
    fun pdfTextDocxMergeSplitCompress() = runBlocking {
        val a = textPdf("a.pdf", "Hello Konverta page one with enough words", "Second page of the test document here")
        val b = textPdf("b.pdf", "Another document for merging test purposes")

        val txt = File(dir, "a.txt")
        txt.outputStream().use { DesktopPdf.toText(a, it) {} }
        assertTrue(txt.readText().contains("Hello Konverta"), txt.readText())

        val docx = File(dir, "a.docx")
        docx.outputStream().use { DesktopPdf.toDocx(a, it) {} }
        assertTrue(docx.inputStream().use { DocxText.extract(it) }.contains("Second page"))

        val merged = File(dir, "m.pdf")
        DesktopPdf.merge(listOf(a, b), merged) {}
        assertEquals(3, pages(merged))

        var parts = 0
        DesktopPdf.split(a, {}) { n, doc -> doc.save(File(dir, "a_$n.pdf")); parts++ }
        assertEquals(2, parts)

        val pics = ArrayList<BufferedImage>()
        DesktopPdf.pages(a, {}) { _, img -> pics += img }
        assertEquals(2, pics.size)
        assertTrue(pics[0].width > 1000)

        val small = File(dir, "a_kecil.pdf")
        DesktopPdf.compress(a, small) {}
        assertEquals(2, pages(small))
    }

    @Test
    fun textToPdfWithArabic() = runBlocking {
        val out = File(dir, "t.pdf")
        DesktopText.toPdf(
            "Judul bahasa Indonesia\n\nالْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ. قَالَ رَسُولُ اللَّهِ ﷺ\n" + "Baris panjang ".repeat(400),
            out,
        ) {}
        assertTrue(out.length() > 2000)
        assertTrue(pages(out) >= 2)
    }

    @Test
    fun imagesAndPdf() = runBlocking {
        val img = BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics(); g.color = Color(83, 74, 183); g.fillRect(0, 0, 1200, 800); g.color = Color.WHITE; g.fillOval(300, 200, 600, 400); g.dispose()
        }
        val png = File(dir, "p.png").also { DesktopImages.writePng(img, it) }
        val back = DesktopImages.read(png, dir)
        assertEquals(1200, back.width)
        val jpg = File(dir, "p.jpg").also { DesktopImages.writeJpg(back, it, 90) }
        assertTrue(jpg.length() > 0)
        val webp = File(dir, "p.webp")
        DesktopImages.writeWebp(back, webp, dir)
        assertEquals(1200, DesktopImages.read(webp, dir).width)
        val pdf = File(dir, "photos.pdf")
        DesktopImages.toPdf(listOf(png, jpg), pdf, dir) {}
        assertEquals(2, pages(pdf))
    }

    /** Draws a line the way DesktopText does (Java text layout → outlines), with the given font family. */
    private fun picture(text: String, family: String): BufferedImage {
        val img = BufferedImage(1800, 300, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.WHITE; g.fillRect(0, 0, 1800, 300)
        g.color = Color.BLACK
        val font = java.awt.Font(family, java.awt.Font.PLAIN, 1).deriveFont(72f)
        val layout = java.awt.font.TextLayout(text, font, java.awt.font.FontRenderContext(null, true, true))
        val x = if (layout.isLeftToRight) 100f else 1700f - layout.advance
        g.fill(layout.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x.toDouble(), 180.0)))
        g.dispose()
        File("build/ocr-$family.png").also { it.parentFile.mkdirs(); javax.imageio.ImageIO.write(img, "png", it) }
        return img
    }

    /** A tilted sheet with text on a dark table, like a phone photo. */
    private fun photoOfPage(): BufferedImage {
        val img = BufferedImage(1800, 1400, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(70, 52, 38); g.fillRect(0, 0, img.width, img.height)
        val sheet = java.awt.Polygon(intArrayOf(560, 1300, 1360, 430), intArrayOf(120, 200, 1300, 1220), 4)
        g.color = Color(232, 236, 238); g.fillPolygon(sheet)
        g.color = Color(30, 30, 30)
        g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 34)
        for (i in 0 until 14) g.drawString("Baris ${i + 1} dokumen scan", 600 - i * 8, 260 + i * 66)
        g.dispose()
        return img
    }

    /** A dark shadow over any corner must not move the corners that are found; a desk without paper has none. */
    @Test
    fun scanFindsPageInShadow() {
        fun shaded(img: BufferedImage, cx: Float, cy: Float) = img.also {
            it.createGraphics().apply {
                paint = java.awt.RadialGradientPaint(cx, cy, 620f, floatArrayOf(0f, 1f), arrayOf(Color(0, 0, 0, 135), Color(0, 0, 0, 0)))
                fillRect(0, 0, it.width, it.height); dispose()
            }
        }
        fun find(img: BufferedImage) =
            DocScanner.findPage(DocScanner.Picture(img.width, img.height, img.getRGB(0, 0, img.width, img.height, null, 0, img.width)))
        val x = listOf(560, 1300, 1360, 430)
        val y = listOf(120, 200, 1300, 1220)
        for (i in 0 until 4) {
            val q = find(shaded(photoOfPage(), x[i].toFloat(), y[i].toFloat()))
            assertTrue(q != null, "page found with corner $i in the shade")
            for (k in 0 until 4) assertTrue(kotlin.math.hypot(q!!.x[k] - x[k], q.y[k] - y[k]) < 35, "shade at $i, corner $k: ${q.x[k]}, ${q.y[k]}")
        }
        val desk = BufferedImage(1200, 1600, BufferedImage.TYPE_INT_RGB)
        desk.createGraphics().apply { color = Color(150, 130, 105); fillRect(0, 0, 1200, 1600); dispose() }
        assertTrue(find(shaded(desk, 300f, 1300f)) == null, "no page on an empty desk")
    }

    @Test
    fun scanPhotoToPdfAndJpg() = runBlocking {
        val photo = File(dir, "foto halaman.jpg")
        DesktopImages.writeJpg(photoOfPage(), photo, 92)
        val img = DesktopImages.read(photo, dir)
        val p = com.musacmyk.konverta.convert.DocScanner.Picture(img.width, img.height, img.getRGB(0, 0, img.width, img.height, null, 0, img.width))
        val quad = com.musacmyk.konverta.convert.DocScanner.findPage(p)
        assertTrue(quad != null, "page corners found")
        // Top-left corner close to (560,120).
        assertTrue(kotlin.math.abs(quad!!.x[0] - 560) < 40 && kotlin.math.abs(quad.y[0] - 120) < 40, "top-left corner")

        val input = DesktopConverters.describe(photo)
        val auto = PagePlan()
        val bw = ScanOptions(DocScanner.Mode.BW, Paper.F4, ScanQuality.HIGH, searchable = true)
        val pdf = DesktopConverters.scan(listOf(input, input), listOf(auto, auto.copy(turns = 1)), bw, true) { _, _ -> }
        assertTrue(pdf.errors.isEmpty(), pdf.errors.joinToString())
        PDDocument.load(pdf.results.single()).use { doc ->
            assertEquals(2, doc.numberOfPages)
            // F4 / folio, turned with the picture.
            assertEquals(609.45f, doc.getPage(0).mediaBox.width, 0.1f)
            assertEquals(935.43f, doc.getPage(1).mediaBox.width, 0.1f)
            val text = org.apache.pdfbox.text.PDFTextStripper().apply { endPage = 1 }.getText(doc)
            assertTrue(text.contains("dokumen scan"), "searchable text: $text")
            javax.imageio.ImageIO.write(org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 60f), "png", File("build/ocr-scan-pdf.png"))
        }
        println("Scan PDF F4 H/P, 2 halaman: ${pdf.results.single().length() / 1024} KB")
        val plain = DesktopConverters.scan(listOf(input), listOf(auto), ScanOptions(DocScanner.Mode.COLOR, searchable = false), true) { _, _ -> }
        PDDocument.load(plain.results.single()).use { assertTrue(org.apache.pdfbox.text.PDFTextStripper().getText(it).isBlank(), "no hidden text when off") }

        val jpg = DesktopConverters.scan(listOf(input), listOf(auto), ScanOptions(DocScanner.Mode.COLOR), false) { _, _ -> }
        assertTrue(jpg.errors.isEmpty(), jpg.errors.joinToString())
        val scanned = javax.imageio.ImageIO.read(jpg.results.single())
        // Straightened: taller than wide, table gone (corners are white paper).
        assertTrue(scanned.height > scanned.width)
        val corner = Color(scanned.getRGB(4, 4))
        assertTrue(corner.red > 200 && corner.green > 200, "corner is paper, not table: $corner")
        javax.imageio.ImageIO.write(scanned, "png", File("build/ocr-scan-result.png"))

        // The same page photographed sideways comes out upright (lines run left to right again).
        val sideways = File(dir, "foto miring.jpg")
        val turned = BufferedImage(1400, 1800, BufferedImage.TYPE_INT_RGB)
        turned.createGraphics().apply {
            translate(1400.0, 0.0); rotate(Math.PI / 2); drawImage(photoOfPage(), 0, 0, null); dispose()
        }
        DesktopImages.writeJpg(turned, sideways, 92)
        val up = DesktopImages.image(DocScanner.scan(DesktopImages.picture(sideways, 3000), DocScanner.Mode.BW, readability = DesktopImages::readability))
        javax.imageio.ImageIO.write(up, "png", File("build/ocr-scan-upright.png"))
        assertTrue(up.height > up.width, "sideways page turned upright: ${up.width}x${up.height}")
        val text = DesktopOcr.Reader().read(up)
        assertTrue(text.contains("dokumen"), "upright text reads: $text")
    }

    /** Films the opening over a stand-in screen; at the end the screen underneath must be fully visible. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun splashDraws() {
        val under = androidx.compose.ui.graphics.Color(0xFFFFB347)
        val out = File("build/splash").apply { deleteRecursively(); mkdirs() }
        var ms by mutableStateOf(0f)
        val scene = androidx.compose.ui.ImageComposeScene(412, 860) {
            com.musacmyk.konverta.desktop.ui.KonvertaTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(under)) {
                    com.musacmyk.konverta.splash.SplashFrame(ms)
                }
            }
        }
        val frames = (com.musacmyk.konverta.splash.SPLASH_MS / 1000 * 30).toInt()
        for (i in 0..frames) {
            ms = com.musacmyk.konverta.splash.SPLASH_MS * i / frames
            val png = scene.render(i * 33_000_000L).encodeToData()!!.bytes
            File(out, "f%03d.png".format(i)).writeBytes(png)
            if (i == 0 || i == frames) {
                val centre = Color(javax.imageio.ImageIO.read(png.inputStream()).getRGB(20, 20))
                assertEquals(i == frames, centre.red > 240 && centre.blue < 120, "covered at the start, open at the end: $centre")
            }
        }
        scene.close()
    }

    /** Draws the "Atur scan" screen without a window: the result view, then the corner view. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun scanScreenDraws() {
        val photo = File(dir, "layar.jpg")
        DesktopImages.writeJpg(photoOfPage(), photo, 92)
        // White on white: no paper edge to find, so the screen has to open on the corners.
        val blank = File(dir, "polos.jpg")
        DesktopImages.writeJpg(BufferedImage(900, 1200, BufferedImage.TYPE_INT_RGB).also { b ->
            b.createGraphics().apply { color = Color.WHITE; fillRect(0, 0, 900, 1200); color = Color.BLACK; fillRect(200, 300, 400, 12); dispose() }
        }, blank, 92)
        val memory = HashMap<String, String?>()
        val store = object : com.musacmyk.standar.KeyValueStore {
            override fun getString(key: String) = memory[key]
            override fun putString(key: String, value: String?) { memory[key] = value }
        }
        for ((name, first) in listOf("hasil" to photo, "sudut" to blank)) {
            val model = com.musacmyk.konverta.scan.ScanModel(
                listOf(first, photo), store,
                load = { f: File, side -> DesktopImages.picture(f, side) },
                readability = DesktopImages::readability,
                toBitmap = { DesktopImages.image(it).toComposeImageBitmap() },
            )
            val scene = androidx.compose.ui.ImageComposeScene(560, 860) {
                com.musacmyk.konverta.desktop.ui.KonvertaTheme { com.musacmyk.konverta.scan.ScanEditor(model, {}, {}, {}) }
            }
            var shot = scene.render(0)
            for (i in 1..80) { Thread.sleep(50); shot = scene.render(i * 50_000_000L) }
            File("build/ocr-ui-$name.png").writeBytes(shot.encodeToData()!!.bytes)
            scene.close()
            assertTrue(model.error == null, "${model.error}")
            assertEquals(first == photo, model.page!!.found)
            assertEquals(first == photo, model.result != null)
        }
    }

    @Test
    fun ocrArabicAndLatin() {
        val latin = com.musacmyk.konverta.desktop.engine.DesktopOcr.Reader().read(picture("Konverta membaca tulisan", "SansSerif"))
        println("OCR latin: $latin")
        assertTrue(latin.contains("Konverta"), latin)
        val arabicLine = "بسم الله الرحمن الرحيم"
        val family = DesktopText.familyFor(arabicLine)
        println("Font for Arabic: $family")
        val arabic = com.musacmyk.konverta.desktop.engine.DesktopOcr.Reader().read(picture(arabicLine, family))
        println("OCR arabic [$family]: $arabic")
        // Proves both: text→PDF draws Arabic with this font, and OCR reads it back as real Arabic letters.
        assertTrue(arabic.contains("الله") || arabic.contains("الرحمن"), "[$family] $arabic")
    }

    @Test
    fun mediaThroughConverters() = runBlocking {
        val video = File(dir, "v.mp4")
        Ffmpeg.run(
            listOf("-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=25:duration=4", "-f", "lavfi", "-i", "sine=frequency=440:duration=4",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", video.absolutePath),
            4000,
        ) {}
        val input = DesktopConverters.describe(video)
        assertTrue(input.durationMs in 3500..4500, "duration ${input.durationMs}")
        for (action in listOf(Action.MP3, Action.M4A, Action.MP4_720, Action.WHATSAPP, Action.MUTE, Action.GIF)) {
            val outcome = DesktopConverters.run(action, listOf(input), if (action == Action.MP3) Clip(1000, 3000) else null) { _, _ -> }
            assertTrue(outcome.errors.isEmpty(), "$action: ${outcome.errors}")
            assertTrue(outcome.results.single().length() > 0, "$action made nothing")
        }
    }
}
