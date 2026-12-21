package com.filmscan.core;

/**
 * Anonymising regions: black box, blur or pixelate. Sizes are relative to the whole image, so the
 * on-screen preview and the full-resolution export look the same.
 */
public final class Redact {
    private Redact() {}

    public static final int BOX = 0, BLUR = 1, PIXELATE = 2;

    /** Region type; older saves have only 4 numbers and are black boxes. */
    public static int type(float[] r) {
        if (r.length < 5) return BOX;
        int t = Math.round(r[4]);
        return t == BLUR || t == PIXELATE ? t : BOX;
    }

    public static int blurRadius(int imgW, int imgH) {
        return Math.max(3, Math.round(Math.max(imgW, imgH) * 0.008f));
    }

    /**
     * Blur strength for one area: at least the whole-image strength, and at least a quarter of the area's
     * short side, so large print (a hospital name across the top of a film) is not left readable.
     * Both scale with the image, so the preview and the export still match.
     */
    public static int blurRadius(int imgW, int imgH, int areaW, int areaH) {
        return Math.max(blurRadius(imgW, imgH), Math.round(Math.min(areaW, areaH) * 0.25f));
    }

    /** Pixel block size for one area: at least a third of its short side (at most three blocks across a line of text). */
    public static int blockSize(int imgW, int imgH, int areaW, int areaH) {
        return Math.max(blockSize(imgW, imgH), Math.round(Math.min(areaW, areaH) / 3f));
    }

    public static int blockSize(int imgW, int imgH) {
        return Math.max(4, Math.round(Math.max(imgW, imgH) * 0.014f));
    }

    /** Three passes of a box blur of radius r (close to a Gaussian), in place, on ARGB pixels. */
    public static void blur(int[] px, int w, int h, int r) {
        if (r < 1 || w < 1 || h < 1) return;
        int[] tmp = new int[Math.max(w, h)];
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < h; y++) boxLine(px, y * w, 1, w, r, tmp);
            for (int x = 0; x < w; x++) boxLine(px, x, w, h, r, tmp);
        }
    }

    /** Sliding-window average along one row or column (edges clamped). */
    private static void boxLine(int[] px, int start, int stride, int n, int r, int[] out) {
        long sa = 0, sr = 0, sg = 0, sb = 0;
        int win = 2 * r + 1;
        for (int k = -r; k <= r; k++) {
            int p = px[start + clamp(k, n) * stride];
            sa += (p >>> 24); sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
        }
        for (int i = 0; i < n; i++) {
            out[i] = (int) (sa / win) << 24 | (int) (sr / win) << 16 | (int) (sg / win) << 8 | (int) (sb / win);
            int add = px[start + clamp(i + r + 1, n) * stride], sub = px[start + clamp(i - r, n) * stride];
            sa += (add >>> 24) - (sub >>> 24);
            sr += ((add >> 16) & 255) - ((sub >> 16) & 255);
            sg += ((add >> 8) & 255) - ((sub >> 8) & 255);
            sb += (add & 255) - (sub & 255);
        }
        for (int i = 0; i < n; i++) px[start + i * stride] = out[i];
    }

    private static int clamp(int v, int n) { return v < 0 ? 0 : (v >= n ? n - 1 : v); }

    /** Average colour of each cell of a cols x rows grid laid over a w x h image. */
    public static int[] blockAverages(int[] px, int w, int h, int cols, int rows) {
        int[] out = new int[cols * rows];
        for (int by = 0; by < rows; by++) {
            int y0 = by * h / rows, y1 = Math.max(y0 + 1, (by + 1) * h / rows);
            for (int bx = 0; bx < cols; bx++) {
                int x0 = bx * w / cols, x1 = Math.max(x0 + 1, (bx + 1) * w / cols);
                long r = 0, g = 0, b = 0, n = 0;
                for (int y = y0; y < Math.min(y1, h); y++) {
                    for (int x = x0; x < Math.min(x1, w); x++) {
                        int p = px[y * w + x];
                        r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
                    }
                }
                if (n == 0) n = 1;
                out[by * cols + bx] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ keeping areas on the content

    /**
     * Moves an anonymised area when the crop changes, so it stays over the same part of the photo.
     * Areas are stored as l,t,r,b on the finished page (0..1). The page's corners map to the crop quad
     * in the upright photo (0..1 coordinates, TL TR BR BL), after {@code rot} quarter turns. The area's
     * four corners are carried through the old crop into the photo and back through the new crop; the
     * result is the box around them (never smaller than the transformed area), clipped to the page.
     * Returns null if the area is now entirely outside the page. Extra values (the type) are kept.
     */
    public static float[] remap(float[] box, float[] oldQuad, float[] newQuad, int rot) {
        double[] hOld = squareToQuad(oldQuad, rot), hNew = squareToQuad(newQuad, rot);
        if (hOld == null || hNew == null) return box.clone();
        double[] inv = invert(hNew);
        if (inv == null) return box.clone();
        double l = Math.min(box[0], box[2]), r = Math.max(box[0], box[2]);
        double t = Math.min(box[1], box[3]), b = Math.max(box[1], box[3]);
        double[][] pts = {{l, t}, {r, t}, {r, b}, {l, b}, {(l + r) / 2, t}, {r, (t + b) / 2}, {(l + r) / 2, b}, {l, (t + b) / 2}};
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (double[] p : pts) {
            double[] src = apply(hOld, p[0], p[1]);
            if (src == null) return box.clone();
            double[] q = apply(inv, src[0], src[1]);
            if (q == null) return box.clone();
            x0 = Math.min(x0, q[0]); x1 = Math.max(x1, q[0]);
            y0 = Math.min(y0, q[1]); y1 = Math.max(y1, q[1]);
        }
        x0 = Math.max(0, x0); y0 = Math.max(0, y0); x1 = Math.min(1, x1); y1 = Math.min(1, y1);
        if (x1 - x0 < 1e-4 || y1 - y0 < 1e-4) return null;
        float[] out = box.clone();
        out[0] = (float) x0; out[1] = (float) y0; out[2] = (float) x1; out[3] = (float) y1;
        return out;
    }

    /** Homography (3x3, row-major) taking the unit square's corners to the quad's, page corner k to quad corner (k - rot). */
    static double[] squareToQuad(float[] q, int rot) {
        double[] sx = {0, 1, 1, 0}, sy = {0, 0, 1, 1};
        double[][] a = new double[8][9];
        for (int k = 0; k < 4; k++) {
            int j = (k - rot) & 3;
            double x = sx[k], y = sy[k], u = q[2 * j], v = q[2 * j + 1];
            a[2 * k] = new double[]{x, y, 1, 0, 0, 0, -u * x, -u * y, u};
            a[2 * k + 1] = new double[]{0, 0, 0, x, y, 1, -v * x, -v * y, v};
        }
        for (int c = 0; c < 8; c++) {   // Gaussian elimination with partial pivoting
            int piv = c;
            for (int r = c + 1; r < 8; r++) if (Math.abs(a[r][c]) > Math.abs(a[piv][c])) piv = r;
            if (Math.abs(a[piv][c]) < 1e-12) return null;
            double[] tmp = a[c]; a[c] = a[piv]; a[piv] = tmp;
            for (int r = 0; r < 8; r++) {
                if (r == c) continue;
                double f = a[r][c] / a[c][c];
                for (int k = c; k < 9; k++) a[r][k] -= f * a[c][k];
            }
        }
        double[] h = new double[9];
        for (int i = 0; i < 8; i++) h[i] = a[i][8] / a[i][i];
        h[8] = 1;
        return h;
    }

    static double[] apply(double[] h, double x, double y) {
        double w = h[6] * x + h[7] * y + h[8];
        if (Math.abs(w) < 1e-12) return null;
        return new double[]{(h[0] * x + h[1] * y + h[2]) / w, (h[3] * x + h[4] * y + h[5]) / w};
    }

    static double[] invert(double[] m) {
        double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
        double A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
        double det = a * A + b * B + c * C;
        if (Math.abs(det) < 1e-15) return null;
        return new double[]{A / det, -(b * i - c * h) / det, (b * f - c * e) / det,
                B / det, (a * i - c * g) / det, -(a * f - c * d) / det,
                C / det, -(a * h - b * g) / det, (a * e - b * d) / det};
    }
}
