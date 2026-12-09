package com.musacmyk.konverta.convert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Pulls the plain text (paragraphs, tabs, line breaks) out of a .docx. Formatting and pictures are dropped. */
public final class DocxText {
    private DocxText() {}

    public static String extract(InputStream docx) throws IOException {
        String xml = null;
        try (ZipInputStream zip = new ZipInputStream(docx)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(e.getName())) {
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = zip.read(b)) > 0) buf.write(b, 0, n);
                    xml = new String(buf.toByteArray(), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        if (xml == null) throw new IOException("Bukan file DOCX yang valid (word/document.xml tidak ada)");
        return fromXml(xml);
    }

    static String fromXml(String xml) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int len = xml.length();
        boolean inText = false;
        while (i < len) {
            char ch = xml.charAt(i);
            if (ch == '<') {
                int end = xml.indexOf('>', i);
                if (end < 0) break;
                String tag = xml.substring(i + 1, end);
                String name = tagName(tag);
                boolean closing = tag.startsWith("/");
                boolean selfClosing = tag.endsWith("/");
                if (name.equals("w:t")) {
                    inText = !closing && !selfClosing;
                } else if (name.equals("w:tab") && !closing) {
                    sb.append('\t');
                } else if ((name.equals("w:br") || name.equals("w:cr")) && !closing) {
                    sb.append('\n');
                } else if (name.equals("w:p") && (closing || selfClosing)) {
                    sb.append('\n');
                }
                i = end + 1;
            } else {
                int next = xml.indexOf('<', i);
                if (next < 0) next = len;
                if (inText) sb.append(unescape(xml.substring(i, next)));
                i = next;
            }
        }
        return sb.toString().replaceAll("\n{3,}", "\n\n").trim() + "\n";
    }

    private static String tagName(String tag) {
        int s = tag.startsWith("/") ? 1 : 0;
        int e = s;
        while (e < tag.length()) {
            char c = tag.charAt(e);
            if (c == ' ' || c == '/' || c == '\t' || c == '\n' || c == '\r') break;
            e++;
        }
        return tag.substring(s, e);
    }

    private static String unescape(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i);
                if (semi > i) {
                    String ent = s.substring(i + 1, semi);
                    String rep = null;
                    switch (ent) {
                        case "amp": rep = "&"; break;
                        case "lt": rep = "<"; break;
                        case "gt": rep = ">"; break;
                        case "quot": rep = "\""; break;
                        case "apos": rep = "'"; break;
                        default:
                            try {
                                int cp = ent.startsWith("#x") ? Integer.parseInt(ent.substring(2), 16)
                                        : ent.startsWith("#") ? Integer.parseInt(ent.substring(1)) : -1;
                                if (cp >= 0) rep = new String(Character.toChars(cp));
                            } catch (RuntimeException ignored) {
                            }
                    }
                    if (rep != null) {
                        sb.append(rep);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }
}
