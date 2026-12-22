package com.musacmyk.konverta.desktop.engine

import com.musacmyk.konverta.convert.DocScanner
import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.awt.geom.AffineTransform
import java.awt.image.AffineTransformOp
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.FileImageOutputStream
import kotlin.math.max
import kotlin.math.min

object DesktopImages {

    /**
     * Any picture: Java and TwelveMonkeys read JPG, PNG, BMP, GIF, WEBP; FFmpeg covers the rest (HEIC, AVIF, …).
     * Turned the right way up from the camera's EXIF orientation.
     */
    suspend fun read(file: File, work: File): BufferedImage = withContext(Dispatchers.IO) {
        val direct = runCatching { ImageIO.read(file) }.getOrNull()
        val img = direct ?: run {
            val png = File(work, "dec-${System.nanoTime()}.png")
            try {
                Ffmpeg.run(Ffmpeg.toPng(file, png), 0) {}
                ImageIO.read(png) ?: throw IOException("Gambar ini tidak bisa dibaca")
            } finally {
                png.delete()
            }
        }
        rotate(img, orientation(file))
    }

    private fun orientation(file: File): Int = runCatching {
        val dir = ImageMetadataReader.readMetadata(file).getFirstDirectoryOfType(ExifIFD0Directory::class.java)
        if (dir != null && dir.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) dir.getInt(ExifIFD0Directory.TAG_ORIENTATION) else 1
    }.getOrDefault(1)

    private fun rotate(img: BufferedImage, orientation: Int): BufferedImage {
        val w = img.width.toDouble()
        val h = img.height.toDouble()
        val t = AffineTransform()
        when (orientation) {
            2 -> { t.scale(-1.0, 1.0); t.translate(-w, 0.0) }
            3 -> { t.translate(w, h); t.rotate(Math.PI) }
            4 -> { t.scale(1.0, -1.0); t.translate(0.0, -h) }
            6 -> { t.translate(h, 0.0); t.rotate(Math.PI / 2) }
            8 -> { t.translate(0.0, w); t.rotate(-Math.PI / 2) }
            else -> return img
        }
        val swap = orientation >= 5
        val out = BufferedImage(if (swap) img.height else img.width, if (swap) img.width else img.height,
            if (img.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        AffineTransformOp(t, AffineTransformOp.TYPE_BICUBIC).filter(img, out)
        return out
    }

    fun writeJpg(img: BufferedImage, out: File, quality: Int, maxSide: Int = Int.MAX_VALUE) {
        val flat = DesktopPdf.flatten(img, maxSide)
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        try {
            FileImageOutputStream(out).use { stream ->
                writer.output = stream
                val param = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality / 100f
                }
                writer.write(null, IIOImage(flat, null, null), param)
            }
        } finally {
            writer.dispose()
        }
    }

    fun writePng(img: BufferedImage, out: File) {
        if (!ImageIO.write(img, "png", out)) throw IOException("Gagal menyimpan PNG")
    }

    suspend fun writeWebp(img: BufferedImage, out: File, work: File) {
        val png = File(work, "enc-${System.nanoTime()}.png")
        try {
            writePng(img, png)
            Ffmpeg.run(Ffmpeg.toWebp(png, out), 0) {}
        } finally {
            png.delete()
        }
    }

    /** All pictures, in the order chosen, into one A4 PDF: one per page, fitted with a small margin. */
    /** Photo of a page → straightened, cleaned "scan" (see DocScanner). */
    fun scan(img: BufferedImage, mode: DocScanner.Mode): BufferedImage {
        val src = DesktopPdf.flatten(img, 3200)
        val p = DocScanner.Picture(src.width, src.height, src.getRGB(0, 0, src.width, src.height, null, 0, src.width))
        val readability = { q: DocScanner.Picture ->
            val b = BufferedImage(q.width, q.height, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, q.width, q.height, q.argb, 0, q.width) }
            DesktopOcr.readability(b)
        }
        val r = DocScanner.scan(p, mode, readability = readability)
        val type = if (mode == DocScanner.Mode.COLOR) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_BYTE_GRAY
        return BufferedImage(r.width, r.height, type).also { it.setRGB(0, 0, r.width, r.height, r.argb, 0, r.width) }
    }

    /** One scanned page per photo, each page sized to its sheet (A4 width), no margins. */
    suspend fun scanToPdf(files: List<File>, out: File, work: File, mode: DocScanner.Mode, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            PDDocument().use { doc ->
                files.forEachIndexed { i, f ->
                    ensureActive()
                    val img = scan(read(f, work), mode)
                    val landscape = img.width > img.height
                    val pw = if (landscape) PDRectangle.A4.height else PDRectangle.A4.width
                    val box = PDRectangle(pw, pw * img.height / img.width)
                    val page = PDPage(box)
                    doc.addPage(page)
                    // Black-and-white pages compress far better losslessly; colour pages as JPEG.
                    val x = if (mode == DocScanner.Mode.COLOR) JPEGFactory.createFromImage(doc, img, 0.85f)
                    else org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, img)
                    PDPageContentStream(doc, page).use { cs -> cs.drawImage(x, 0f, 0f, box.width, box.height) }
                    onProgress((i + 1f) / max(1, files.size))
                }
                doc.save(out)
            }
        }

    suspend fun toPdf(files: List<File>, out: File, work: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        PDDocument().use { doc ->
            files.forEachIndexed { i, f ->
                ensureActive()
                val img = DesktopPdf.flatten(read(f, work), 2000)
                val landscape = img.width > img.height
                val box = if (landscape) PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width) else PDRectangle.A4
                val page = PDPage(box)
                doc.addPage(page)
                val x = JPEGFactory.createFromImage(doc, img, 0.9f)
                val margin = 24f
                val s = min((box.width - 2 * margin) / img.width, (box.height - 2 * margin) / img.height)
                val w = img.width * s
                val h = img.height * s
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(x, (box.width - w) / 2, (box.height - h) / 2, w, h)
                }
                onProgress((i + 1f) / max(1, files.size))
            }
            doc.save(out)
        }
    }
}
