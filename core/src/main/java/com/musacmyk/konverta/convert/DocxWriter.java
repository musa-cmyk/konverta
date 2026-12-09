package com.musacmyk.konverta.convert;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a simple Word document (.docx): paragraphs, headings, page breaks and JPEG pictures on A4 pages.
 * Plain Java so it can be tested on a PC; Word, Google Docs, WPS and LibreOffice open the result.
 */
public final class DocxWriter implements Closeable {
    private static final long EMU_PER_INCH = 914400L;
    private static final double MAX_W_IN = 6.27; // A4 width minus 2.54 cm margins
    private static final double MAX_H_IN = 9.4;

    private final ZipOutputStream zip;
    private final StringBuilder body = new StringBuilder();
    private final StringBuilder rels = new StringBuilder();
    private int images;
    private boolean finished;

    public DocxWriter(OutputStream out) {
        this.zip = new ZipOutputStream(out);
    }

    /** One paragraph. Line breaks inside become soft breaks, tabs stay tabs. */
    public void paragraph(String text) {
        paragraph(text, false);
    }

    public void heading(String text) {
        paragraph(text, true);
    }

    private void paragraph(String text, boolean heading) {
        String clean = clean(text == null ? "" : text);
        boolean rtl = isRtl(clean);
        body.append("<w:p>");
        if (heading || rtl) {
            body.append("<w:pPr>");
            if (heading) body.append("<w:pStyle w:val=\"Heading1\"/>");
            // Right-to-left paragraph (Arabic, Hebrew, Persian, Urdu): right-aligned, numbers and punctuation in place.
            if (rtl) body.append("<w:bidi/>");
            body.append("</w:pPr>");
        }
        body.append("<w:r>");
        if (rtl) body.append("<w:rPr><w:rtl/></w:rPr>");
        int start = 0;
        for (int i = 0; i <= clean.length(); i++) {
            char c = i < clean.length() ? clean.charAt(i) : '\n';
            if (c == '\n' || c == '\t' || i == clean.length()) {
                if (i > start) {
                    body.append("<w:t xml:space=\"preserve\">").append(escape(clean.substring(start, i))).append("</w:t>");
                }
                if (i < clean.length()) body.append(c == '\t' ? "<w:tab/>" : "<w:br/>");
                start = i + 1;
            }
        }
        body.append("</w:r></w:p>");
    }

    public void pageBreak() {
        body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
    }

    /** A JPEG picture in its own paragraph, scaled to fit the page. */
    public void jpeg(byte[] data, int widthPx, int heightPx) throws IOException {
        if (widthPx <= 0 || heightPx <= 0) return;
        images++;
        String name = "image" + images + ".jpeg";
        String rid = "rIdImg" + images;
        zip.putNextEntry(new ZipEntry("word/media/" + name));
        zip.write(data);
        zip.closeEntry();
        rels.append("<Relationship Id=\"").append(rid)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/")
                .append(name).append("\"/>");

        double wIn = widthPx / 96.0;
        double hIn = heightPx / 96.0;
        double scale = Math.min(1.0, Math.min(MAX_W_IN / wIn, MAX_H_IN / hIn));
        // Pictures smaller than the page grow to the page width (scans look right), but never beyond it.
        if (wIn * scale < MAX_W_IN * 0.6) scale = Math.min(MAX_W_IN / wIn, MAX_H_IN / hIn);
        long cx = Math.round(wIn * scale * EMU_PER_INCH);
        long cy = Math.round(hIn * scale * EMU_PER_INCH);

        body.append("<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing>")
                .append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                .append("<wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/>")
                .append("<wp:docPr id=\"").append(images).append("\" name=\"Gambar ").append(images).append("\"/>")
                .append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                .append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"").append(images).append("\" name=\"").append(name).append("\"/>")
                .append("<pic:cNvPicPr/></pic:nvPicPr>")
                .append("<pic:blipFill><a:blip r:embed=\"").append(rid).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/></a:xfrm>")
                .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
                .append("</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>");
    }

    public void finish() throws IOException {
        if (finished) return;
        finished = true;
        put("[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>"
                        + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                        + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                        + "</Types>");
        put("_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                        + "</Relationships>");
        put("word/_rels/document.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                        + rels
                        + "</Relationships>");
        put("word/styles.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                        + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Calibri\" w:cs=\"Arial\"/>"
                        + "<w:sz w:val=\"22\"/><w:szCs w:val=\"24\"/><w:lang w:val=\"id-ID\" w:bidi=\"ar-SA\"/></w:rPr></w:rPrDefault>"
                        + "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                        + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
                        + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/>"
                        + "<w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/><w:outlineLvl w:val=\"0\"/></w:pPr>"
                        + "<w:rPr><w:b/><w:sz w:val=\"32\"/><w:szCs w:val=\"32\"/></w:rPr></w:style>"
                        + "</w:styles>");
        put("word/document.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
                        + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
                        + " xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\""
                        + " xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
                        + " xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                        + "<w:body>" + body
                        + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>"
                        + "<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr>"
                        + "</w:body></w:document>");
        zip.finish();
        zip.flush();
    }

    @Override
    public void close() throws IOException {
        finish();
    }

    private void put(String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /** True when the first letter that has a direction is right-to-left (Unicode bidi "first strong" rule). */
    static boolean isRtl(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            i += Character.charCount(cp);
        }
        return false;
    }

    /** Drops characters XML 1.0 does not allow (PDF text often carries stray control codes). */
    static String clean(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') continue;
            if (c == '\t' || c == '\n' || (c >= 0x20 && c != 0xFFFE && c != 0xFFFF)) {
                if (Character.isHighSurrogate(c)) {
                    if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                        sb.append(c).append(s.charAt(++i));
                    }
                    continue;
                }
                if (Character.isLowSurrogate(c)) continue;
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
