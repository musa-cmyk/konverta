package com.musacmyk.konverta.convert;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Minimal animated GIF writer: one local 256-colour palette per frame (median cut), LZW compressed,
 * looping forever. Plain Java so it can be unit-tested on a PC.
 */
public final class GifEncoder implements Closeable {
    private final OutputStream out;
    private final int width;
    private final int height;
    private final int delayCs;
    private boolean headerWritten;
    private boolean finished;

    // LZW dictionary keyed by (pixel << 12) + prefix, with a generation stamp so a reset is O(1).
    private final int[] dictCode = new int[1 << 20];
    private final int[] dictGen = new int[1 << 20];
    private int gen = 1;

    /** @param delayCs frame delay in hundredths of a second (10 = 10 fps). */
    public GifEncoder(OutputStream out, int width, int height, int delayCs) {
        this.out = out;
        this.width = width;
        this.height = height;
        this.delayCs = Math.max(2, delayCs);
    }

    /** @param argb width*height pixels in ARGB_8888 order (as Bitmap.getPixels returns). */
    public void addFrame(int[] argb) throws IOException {
        if (argb.length < width * height) throw new IllegalArgumentException("frame too small");
        if (!headerWritten) writeHeader();

        int[] palette = new int[256];
        byte[] indexed = new byte[width * height];
        quantize(argb, palette, indexed);

        // Graphic control extension: no disposal, delay, no transparency.
        out.write(0x21);
        out.write(0xF9);
        out.write(4);
        out.write(0x04);
        writeShort(delayCs);
        out.write(0);
        out.write(0);

        // Image descriptor with a 256-entry local colour table.
        out.write(0x2C);
        writeShort(0);
        writeShort(0);
        writeShort(width);
        writeShort(height);
        out.write(0x87);
        for (int c : palette) {
            out.write((c >> 16) & 0xFF);
            out.write((c >> 8) & 0xFF);
            out.write(c & 0xFF);
        }
        out.write(8); // LZW minimum code size
        new Lzw(indexed).encode();
        out.write(0); // block terminator
    }

    public void finish() throws IOException {
        if (finished) return;
        if (!headerWritten) writeHeader();
        out.write(0x3B);
        out.flush();
        finished = true;
    }

    @Override
    public void close() throws IOException {
        finish();
    }

    private void writeHeader() throws IOException {
        out.write(new byte[]{'G', 'I', 'F', '8', '9', 'a'});
        writeShort(width);
        writeShort(height);
        out.write(0); // no global colour table
        out.write(0);
        out.write(0);
        // NETSCAPE2.0 application extension: loop forever.
        out.write(0x21);
        out.write(0xFF);
        out.write(11);
        out.write(new byte[]{'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0'});
        out.write(3);
        out.write(1);
        writeShort(0);
        out.write(0);
        headerWritten = true;
    }

    private void writeShort(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    // ---------------------------------------------------------------- colour quantization (median cut)

    private static final class Box {
        final int[] colors; // 15-bit keys
        final int from;
        final int to; // exclusive
        Box(int[] colors, int from, int to) {
            this.colors = colors;
            this.from = from;
            this.to = to;
        }
    }

    private static int r5(int k) { return (k >> 10) & 31; }
    private static int g5(int k) { return (k >> 5) & 31; }
    private static int b5(int k) { return k & 31; }

    private void quantize(int[] argb, int[] palette, byte[] indexed) {
        int n = width * height;
        int[] hist = new int[32768];
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            hist[((c >> 9) & 0x7C00) | ((c >> 6) & 0x3E0) | ((c >> 3) & 0x1F)]++;
        }
        int distinct = 0;
        for (int h : hist) if (h > 0) distinct++;
        int[] keys = new int[distinct];
        int j = 0;
        for (int k = 0; k < 32768; k++) if (hist[k] > 0) keys[j++] = k;

        List<Box> boxes = new ArrayList<>();
        boxes.add(new Box(keys, 0, keys.length));
        while (boxes.size() < 256) {
            int best = -1;
            long bestScore = 0;
            int bestAxis = 0;
            for (int b = 0; b < boxes.size(); b++) {
                Box box = boxes.get(b);
                if (box.to - box.from < 2) continue;
                int minR = 31, maxR = 0, minG = 31, maxG = 0, minB = 31, maxB = 0;
                long count = 0;
                for (int i = box.from; i < box.to; i++) {
                    int k = box.colors[i];
                    minR = Math.min(minR, r5(k)); maxR = Math.max(maxR, r5(k));
                    minG = Math.min(minG, g5(k)); maxG = Math.max(maxG, g5(k));
                    minB = Math.min(minB, b5(k)); maxB = Math.max(maxB, b5(k));
                    count += hist[k];
                }
                int rr = maxR - minR, gr = maxG - minG, br = maxB - minB;
                int range = Math.max(rr, Math.max(gr, br));
                if (range == 0) continue;
                long score = (long) range * range * (long) Math.sqrt(count + 1.0);
                if (score > bestScore) {
                    bestScore = score;
                    best = b;
                    bestAxis = (gr >= rr && gr >= br) ? 1 : (rr >= br ? 0 : 2);
                }
            }
            if (best < 0) break;
            Box box = boxes.remove(best);
            final int axis = bestAxis;
            Integer[] sub = new Integer[box.to - box.from];
            for (int i = 0; i < sub.length; i++) sub[i] = box.colors[box.from + i];
            Arrays.sort(sub, Comparator.comparingInt(k -> axis == 0 ? r5(k) : axis == 1 ? g5(k) : b5(k)));
            for (int i = 0; i < sub.length; i++) box.colors[box.from + i] = sub[i];
            long total = 0;
            for (int i = box.from; i < box.to; i++) total += hist[box.colors[i]];
            long acc = 0;
            int split = box.from + 1;
            for (int i = box.from; i < box.to - 1; i++) {
                acc += hist[box.colors[i]];
                if (acc * 2 >= total) {
                    split = i + 1;
                    break;
                }
                split = i + 2;
            }
            if (split >= box.to) split = box.to - 1;
            boxes.add(new Box(box.colors, box.from, split));
            boxes.add(new Box(box.colors, split, box.to));
        }

        int used = boxes.size();
        int[] pr = new int[used], pg = new int[used], pb = new int[used];
        for (int b = 0; b < used; b++) {
            Box box = boxes.get(b);
            long sr = 0, sg = 0, sb = 0, cnt = 0;
            for (int i = box.from; i < box.to; i++) {
                int k = box.colors[i];
                long h = hist[k];
                sr += (r5(k) * 8L + 4) * h;
                sg += (g5(k) * 8L + 4) * h;
                sb += (b5(k) * 8L + 4) * h;
                cnt += h;
            }
            if (cnt == 0) cnt = 1;
            pr[b] = (int) Math.min(255, sr / cnt);
            pg[b] = (int) Math.min(255, sg / cnt);
            pb[b] = (int) Math.min(255, sb / cnt);
            palette[b] = (pr[b] << 16) | (pg[b] << 8) | pb[b];
        }

        short[] map = new short[32768];
        Arrays.fill(map, (short) -1);
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            int k = ((c >> 9) & 0x7C00) | ((c >> 6) & 0x3E0) | ((c >> 3) & 0x1F);
            short m = map[k];
            if (m < 0) {
                int r = r5(k) * 8 + 4, g = g5(k) * 8 + 4, b = b5(k) * 8 + 4;
                int bestIdx = 0, bestDist = Integer.MAX_VALUE;
                for (int p = 0; p < used; p++) {
                    int dr = r - pr[p], dg = g - pg[p], db = b - pb[p];
                    int d = 2 * dr * dr + 4 * dg * dg + 3 * db * db;
                    if (d < bestDist) {
                        bestDist = d;
                        bestIdx = p;
                    }
                }
                m = (short) bestIdx;
                map[k] = m;
            }
            indexed[i] = (byte) m;
        }
    }

    // ---------------------------------------------------------------- LZW (same sequencing as the classic GIF encoders)

    private final class Lzw {
        private static final int CLEAR = 256;
        private static final int EOI = 257;
        private static final int MAX_CODES = 4096;
        private final byte[] pixels;
        private int nBits;
        private int maxCode;
        private int freeEnt;
        private boolean clearFlag;
        private int curAccum;
        private int curBits;
        private final byte[] block = new byte[255];
        private int blockLen;

        Lzw(byte[] pixels) {
            this.pixels = pixels;
        }

        void encode() throws IOException {
            nBits = 9;
            maxCode = (1 << nBits) - 1;
            freeEnt = CLEAR + 2;
            clearFlag = false;
            gen++;
            output(CLEAR);
            int ent = pixels[0] & 0xFF;
            for (int i = 1; i < pixels.length; i++) {
                int c = pixels[i] & 0xFF;
                int key = (c << 12) + ent;
                if (dictGen[key] == gen) {
                    ent = dictCode[key];
                    continue;
                }
                output(ent);
                ent = c;
                if (freeEnt < MAX_CODES) {
                    dictGen[key] = gen;
                    dictCode[key] = freeEnt++;
                } else {
                    gen++;
                    freeEnt = CLEAR + 2;
                    clearFlag = true;
                    output(CLEAR);
                }
            }
            output(ent);
            output(EOI);
        }

        private void output(int code) throws IOException {
            curAccum |= code << curBits;
            curBits += nBits;
            while (curBits >= 8) {
                addByte(curAccum & 0xFF);
                curAccum >>>= 8;
                curBits -= 8;
            }
            if (freeEnt > maxCode || clearFlag) {
                if (clearFlag) {
                    nBits = 9;
                    maxCode = (1 << nBits) - 1;
                    clearFlag = false;
                } else {
                    nBits++;
                    maxCode = nBits == 12 ? MAX_CODES : (1 << nBits) - 1;
                }
            }
            if (code == EOI) {
                while (curBits > 0) {
                    addByte(curAccum & 0xFF);
                    curAccum >>>= 8;
                    curBits -= 8;
                }
                curBits = 0;
                curAccum = 0;
                flushBlock();
            }
        }

        private void addByte(int b) throws IOException {
            block[blockLen++] = (byte) b;
            if (blockLen == 255) flushBlock();
        }

        private void flushBlock() throws IOException {
            if (blockLen > 0) {
                out.write(blockLen);
                out.write(block, 0, blockLen);
                blockLen = 0;
            }
        }
    }
}
