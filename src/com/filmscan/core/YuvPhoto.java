package com.filmscan.core;

import java.nio.ByteBuffer;

/**
 * Puts decoded tiles together into one picture in the form a JPEG file uses (NV21: brightness for every
 * pixel, then Cr and Cb for every 2 x 2 pixels; BT.601, full range). Staying in this form instead of
 * going through RGB needs under half the memory and loses nothing for photos coded the same way.
 */
public final class YuvPhoto {
    public final int width, height;
    public final byte[] nv21;
    private final int cropX, cropY;
    private final int cw;
    // fixed-point (16 bit) conversion to BT.601 full range; null = already in it
    private final int[] m;
    private final int black;

    /** Keeps the part of the picture that starts at cropX, cropY (both even). */
    public YuvPhoto(int cropX, int cropY, int width, int height, int matrix, boolean fullRange) {
        this.cropX = cropX; this.cropY = cropY;
        this.width = width; this.height = height;
        cw = (width + 1) / 2;
        // whole 2 x 2 blocks: the Android JPEG writer wants even sizes
        nv21 = new byte[2 * cw * (2 * ((height + 1) / 2)) * 3 / 2];
        m = conversion(matrix, fullRange);
        black = fullRange ? 0 : 16;
    }

    /** Row length of the brightness plane (the width, rounded up to an even number). */
    public int stride() { return 2 * cw; }

    public int rows() { return nv21.length / 3 * 2 / stride(); }

    static double[] weights(int matrix) {   // Kr, Kb
        if (matrix == 1) return new double[]{0.2126, 0.0722};
        if (matrix == 9 || matrix == 10) return new double[]{0.2627, 0.0593};
        return new double[]{0.299, 0.114};
    }

    static int[] conversion(int matrix, boolean full) {
        double[] s = weights(matrix), d = weights(6);
        if (full && s[0] == d[0]) return null;
        double ys = full ? 1 : 255 / 219.0, cs = full ? 1 : 255 / 224.0;
        double kr = s[0], kb = s[1], kg = 1 - kr - kb, Kr = d[0], Kb = d[1], Kg = 1 - Kr - Kb;
        // R = Y + r*Cr, B = Y + b*Cb, G = Y - gb*Cb - gr*Cr
        double r = 2 * (1 - kr), b = 2 * (1 - kb), gb = kb * b / kg, gr = kr * r / kg;
        double yCb = Kb * b - Kg * gb, yCr = Kr * r - Kg * gr;
        double cbCb = (b - yCb) / (2 * (1 - Kb)), cbCr = -yCr / (2 * (1 - Kb));
        double crCb = -yCb / (2 * (1 - Kr)), crCr = (r - yCr) / (2 * (1 - Kr));
        double[] v = {ys, yCb * cs, yCr * cs, cbCb * cs, cbCr * cs, crCb * cs, crCr * cs};
        int[] q = new int[7];
        for (int i = 0; i < 7; i++) q[i] = (int) Math.round(v[i] * 65536);
        return q;
    }

    /**
     * Copies a decoded tile. x, y: where its top left goes in the whole picture (even numbers).
     * w, h: its size. The buffers start (at their position) with the tile's first pixel.
     */
    public void put(int x, int y, int w, int h, ByteBuffer yb, int yRow, int yStep,
                    ByteBuffer ub, ByteBuffer vb, int uvRow, int uvStep) {
        int dx = x - cropX, dy = y - cropY;
        int x0 = Math.max(0, -dx), x1 = Math.min(w, stride() - dx), y0 = Math.max(0, -dy), y1 = Math.min(h, rows() - dy);
        if (x0 >= x1 || y0 >= y1) return;
        int n = x1 - x0, cn = (x1 + 1) / 2 - x0 / 2;
        byte[] yl = new byte[(n - 1) * yStep + 1];
        byte[] ul = new byte[(cn - 1) * uvStep + 1], vl = new byte[ul.length];
        byte[] cb = new byte[cn], cr = new byte[cn];
        int yBase = yb.position(), uBase = ub.position(), vBase = vb.position();
        int cStart = stride() * rows();
        for (int j = y0; j < y1; j++) {
            if ((j & 1) == 0 || j == y0) {
                get(ub, uBase + (j / 2) * uvRow + (x0 / 2) * uvStep, ul);
                get(vb, vBase + (j / 2) * uvRow + (x0 / 2) * uvStep, vl);
                for (int i = 0; i < cn; i++) { cb[i] = ul[i * uvStep]; cr[i] = vl[i * uvStep]; }
                int o = cStart + (dy + j) / 2 * stride() + (dx + x0) / 2 * 2;
                for (int i = 0; i < cn; i++, o += 2) {
                    if (m == null) { nv21[o] = cr[i]; nv21[o + 1] = cb[i]; continue; }
                    int u = (cb[i] & 255) - 128, v = (cr[i] & 255) - 128;
                    nv21[o] = clamp(128 + (m[5] * u + m[6] * v + 32768 >> 16));
                    nv21[o + 1] = clamp(128 + (m[3] * u + m[4] * v + 32768 >> 16));
                }
            }
            get(yb, yBase + j * yRow + x0 * yStep, yl);
            int o = (dy + j) * stride() + dx + x0;
            if (m == null) {
                if (yStep == 1) System.arraycopy(yl, 0, nv21, o, n);
                else for (int i = 0; i < n; i++) nv21[o + i] = yl[i * yStep];
            } else {
                for (int i = 0; i < n; i++) {
                    int u = (cb[i / 2] & 255) - 128, v = (cr[i / 2] & 255) - 128;
                    nv21[o + i] = clamp(m[0] * ((yl[i * yStep] & 255) - black) + m[1] * u + m[2] * v + 32768 >> 16);
                }
            }
        }
    }

    private static void get(ByteBuffer b, int pos, byte[] to) {
        ByteBuffer d = b.duplicate();
        d.position(pos);
        d.get(to);
    }

    private static byte clamp(int v) { return (byte) (v < 0 ? 0 : (v > 255 ? 255 : v)); }

    /** Repeats the last row and column where the photo's size is odd, so the added pixels blend in. */
    public void fillEdges() {
        int s = stride(), h = rows();
        if (width < s) for (int j = 0; j < height; j++) nv21[j * s + width] = nv21[j * s + width - 1];
        if (height < h) System.arraycopy(nv21, (height - 1) * s, nv21, height * s, s);
    }
}
