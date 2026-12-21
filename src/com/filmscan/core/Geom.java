package com.filmscan.core;

/** Quad geometry helpers. A quad is float[8]: x0,y0 (TL), x1,y1 (TR), x2,y2 (BR), x3,y3 (BL). */
public final class Geom {
    private Geom() {}

    public static double signedArea(float[] q) {
        double a = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            a += (double) q[2 * i] * q[2 * j + 1] - (double) q[2 * j] * q[2 * i + 1];
        }
        return a / 2.0;
    }

    public static double area(float[] q) { return Math.abs(signedArea(q)); }

    /** True if the quad is convex and ordered clockwise on screen (TL, TR, BR, BL). */
    public static boolean isConvex(float[] q) {
        for (int i = 0; i < 4; i++) {
            float ax = q[2 * i], ay = q[2 * i + 1];
            int j = (i + 1) & 3, k = (i + 2) & 3;
            float bx = q[2 * j], by = q[2 * j + 1];
            float cx = q[2 * k], cy = q[2 * k + 1];
            double cr = (double) (bx - ax) * (cy - by) - (double) (by - ay) * (cx - bx);
            if (cr <= 1e-6) return false;
        }
        return true;
    }

    /** Orders any 4 points as TL, TR, BR, BL (clockwise on screen). */
    public static float[] orderCorners(float[] p) {
        double cx = (p[0] + p[2] + p[4] + p[6]) / 4.0, cy = (p[1] + p[3] + p[5] + p[7]) / 4.0;
        Integer[] idx = {0, 1, 2, 3};
        final double[] ang = new double[4];
        for (int i = 0; i < 4; i++) ang[i] = Math.atan2(p[2 * i + 1] - cy, p[2 * i] - cx);
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) { return Double.compare(ang[a], ang[b]); }
        });
        int start = 0; double best = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            double s = p[2 * idx[i]] + p[2 * idx[i] + 1];
            if (s < best) { best = s; start = i; }
        }
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            int k = idx[(start + i) & 3];
            out[2 * i] = p[2 * k]; out[2 * i + 1] = p[2 * k + 1];
        }
        return out;
    }

    public static double dist(float[] q, int a, int b) {
        double dx = q[2 * a] - q[2 * b], dy = q[2 * a + 1] - q[2 * b + 1];
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Intersection of line (p1,p2) with line (p3,p4). Returns null if (nearly) parallel. */
    public static float[] intersect(double x1, double y1, double x2, double y2,
                                    double x3, double y3, double x4, double y4) {
        double d = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4);
        if (Math.abs(d) < 1e-9) return null;
        double a = x1 * y2 - y1 * x2, b = x3 * y4 - y3 * x4;
        return new float[]{(float) ((a * (x3 - x4) - (x1 - x2) * b) / d),
                (float) ((a * (y3 - y4) - (y1 - y2) * b) / d)};
    }

    public static float[] fullQuad(float w, float h) {
        return new float[]{0, 0, w, 0, w, h, 0, h};
    }

    public static float[] scale(float[] q, float sx, float sy) {
        float[] r = new float[8];
        for (int i = 0; i < 4; i++) { r[2 * i] = q[2 * i] * sx; r[2 * i + 1] = q[2 * i + 1] * sy; }
        return r;
    }

    public static void clamp(float[] q, float w, float h) {
        for (int i = 0; i < 4; i++) {
            q[2 * i] = Math.max(0, Math.min(w, q[2 * i]));
            q[2 * i + 1] = Math.max(0, Math.min(h, q[2 * i + 1]));
        }
    }

    /**
     * Focal length assumed when the photo does not say which lens took it, in units of the image's long
     * side. 0.75 is a 26 mm (35 mm equivalent) lens on a 4:3 photo, typical of a phone's main camera.
     * The estimate depends only weakly on it: across 20 to 35 mm lenses the result changes by a few percent.
     */
    public static final double DEFAULT_FOCAL = 0.75;

    /** Focal length in units of the image's long side, from a 35 mm equivalent focal length (mm). */
    public static double focalFrom35mm(double f35, double imgW, double imgH) {
        if (!(f35 > 0) || !(imgW > 0) || !(imgH > 0)) return 0;
        return f35 / Math.hypot(36, 24) * Math.hypot(imgW, imgH) / Math.max(imgW, imgH);
    }

    /**
     * Focal length, in units of the photo's long side, of a photo taken by a camera with a lens of
     * {@code focalMm} on a sensor of physW x physH mm and pixW x pixH pixels, of which activeW x activeH
     * pixels are used. The photo (imgW x imgH, either orientation) is taken to be the largest centred crop
     * of its shape from the active area. Returns 0 if any value is missing.
     */
    public static double focalFromSensor(double focalMm, double physW, double physH, double pixW, double pixH,
                                         double activeW, double activeH, double imgW, double imgH) {
        if (!(focalMm > 0) || !(physW > 0) || !(physH > 0) || !(pixW > 0) || !(pixH > 0)
                || !(activeW > 0) || !(activeH > 0) || !(imgW > 0) || !(imgH > 0)) return 0;
        double pxPerMm = (pixW / physW + pixH / physH) / 2.0;   // pixels are square, so both agree
        double aLong = Math.max(activeW, activeH), aShort = Math.min(activeW, activeH);
        double iLong = Math.max(imgW, imgH), iShort = Math.min(imgW, imgH);
        double scale = Math.max(iLong / aLong, iShort / aShort);   // photo pixels per sensor pixel
        return focalMm * pxPerMm * scale / iLong;
    }

    /** Output size for a quad, assuming a typical phone lens. */
    public static double[] outputSize(float[] q, double imgW, double imgH) {
        return outputSize(q, imgW, imgH, 0);
    }

    /**
     * Output size for a perspective-corrected quad (q in image pixels, image imgW x imgH). The true
     * width/height ratio of the photographed rectangle is recovered from the quad and the camera's focal
     * length {@code focal} (in units of the image's long side; 0 or less = unknown, a typical phone lens is
     * assumed). The longer measured side keeps its length, so no detail is lost; only the other side is set
     * from the ratio. Falls back to the side lengths when the estimate is unusable.
     *
     * The focal length is not estimated from the quad itself: for the near-straight-on photos a scanner
     * takes, that estimate swings wildly with a pixel or two of corner error, and it stretched or squashed
     * the page by 20% or more.
     */
    public static double[] outputSize(float[] q, double imgW, double imgH, double focal) {
        return outputSize(q, imgW, imgH, focal, 0);
    }

    /**
     * As above, but with a known shape: {@code knownRatio} is the real long side / short side (a standard
     * film size, see FilmSizes; 0 = work it out). Which side is the long one follows the photo, and the
     * longer measured side keeps its length.
     */
    public static double[] outputSize(float[] q, double imgW, double imgH, double focal, double knownRatio) {
        if (knownRatio >= 1) {
            double[] est = outputSize(q, imgW, imgH, focal, 0);
            double w0 = est[0], h0 = est[1];
            double r = w0 >= h0 ? knownRatio : 1 / knownRatio;   // width / height
            double longSide = Math.max(w0, h0);
            return r >= 1 ? new double[]{longSide, longSide / r} : new double[]{longSide * r, longSide};
        }
        double top = dist(q, 0, 1), bottom = dist(q, 3, 2), left = dist(q, 0, 3), right = dist(q, 1, 2);
        double w0 = Math.max(top, bottom), h0 = Math.max(left, right);
        if (h0 < 1 || w0 < 1) return new double[]{Math.max(1, w0), Math.max(1, h0)};
        double sideRatio = ((top + bottom) / 2.0) / ((left + right) / 2.0);
        double fPx = (focal > 0 ? focal : DEFAULT_FOCAL) * Math.max(imgW, imgH);
        double r = aspectRatio(q, imgW / 2.0, imgH / 2.0, fPx);
        if (!(r > 0) || r > sideRatio * 1.5 || r < sideRatio / 1.5) return new double[]{w0, h0};
        if (w0 / h0 > r) return new double[]{w0, w0 / r};
        return new double[]{h0 * r, h0};
    }

    /**
     * Width/height ratio of the real rectangle seen as quad q by a camera with focal length f (pixels) and
     * principal point (cx, cy), or NaN if it cannot be estimated. Zhang &amp; He, "Whiteboard scanning and
     * image enhancement" (2007), with the focal length given rather than solved for.
     */
    public static double aspectRatio(float[] q, double cx, double cy, double f) {
        if (!(f > 0)) return Double.NaN;
        double[] m1 = {q[0] - cx, q[1] - cy, 1};
        double[] m2 = {q[2] - cx, q[3] - cy, 1};
        double[] m4 = {q[4] - cx, q[5] - cy, 1};
        double[] m3 = {q[6] - cx, q[7] - cy, 1};
        double d2 = dot(cross(m2, m4), m3), d3 = dot(cross(m3, m4), m2);
        if (Math.abs(d2) < 1e-9 || Math.abs(d3) < 1e-9) return Double.NaN;
        double k2 = dot(cross(m1, m4), m3) / d2;
        double k3 = dot(cross(m1, m4), m2) / d3;
        if (!(k2 > 0) || !(k3 > 0)) return Double.NaN;   // a corner behind the camera: not a real view
        double[] n2 = {k2 * m2[0] - m1[0], k2 * m2[1] - m1[1], k2 * m2[2] - m1[2]};
        double[] n3 = {k3 * m3[0] - m1[0], k3 * m3[1] - m1[1], k3 * m3[2] - m1[2]};
        double f2 = f * f;
        double a2 = n2[0] * n2[0] + n2[1] * n2[1] + f2 * n2[2] * n2[2];
        double a3 = n3[0] * n3[0] + n3[1] * n3[1] + f2 * n3[2] * n3[2];
        if (a3 < 1e-9 || a2 < 1e-9) return Double.NaN;
        return Math.sqrt(a2 / a3);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
}
