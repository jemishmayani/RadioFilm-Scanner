package com.filmscan.core;

import java.io.IOException;
import java.io.OutputStream;

/** The two EXIF values the app uses, read from and written to raw EXIF data. */
public final class ExifLite {
    private ExifLite() { }

    private static final int ORIENTATION = 0x0112, EXIF_IFD = 0x8769, FOCAL_35MM = 0xA405;

    /** Focal length in 35 mm terms from the TIFF data starting at {@code base}, or 0. */
    static int focal35(byte[] b, int base) {
        boolean le = b[base] == 'I';
        if (!le && b[base] != 'M') return 0;
        long ifd = find(b, base, le, num(b, base + 4, 4, le), EXIF_IFD, 4);
        return ifd <= 0 ? 0 : (int) Math.max(0, find(b, base, le, ifd, FOCAL_35MM, 3));
    }

    private static long find(byte[] b, int base, boolean le, long dir, int tag, int type) {
        if (dir > b.length) return -1;
        int p = base + (int) dir, n = (int) num(b, p, 2, le);
        for (int i = 0; i < n; i++) {
            int e = p + 2 + 12 * i;
            if (num(b, e, 2, le) == tag && num(b, e + 2, 2, le) == type) return num(b, e + 8, type == 3 ? 2 : 4, le);
        }
        return -1;
    }

    private static long num(byte[] b, int p, int n, boolean le) {
        long v = 0;
        for (int i = 0; i < n; i++) v |= (long) (b[p + (le ? i : n - 1 - i)] & 255) << (8 * i);
        return v;
    }

    /** Writes a JPEG file's EXIF block with an orientation and, if above 0, a focal length in 35 mm terms. */
    static void writeApp1(OutputStream o, int orientation, int focal35) throws IOException {
        byte[] t = new byte[focal35 > 0 ? 8 + 30 + 18 : 8 + 18];
        t[0] = t[1] = 'M'; t[3] = 42; t[7] = 8;
        int p = 8;
        t[p + 1] = (byte) (focal35 > 0 ? 2 : 1);
        entry(t, p + 2, ORIENTATION, 3, orientation << 16);
        if (focal35 > 0) {
            entry(t, p + 14, EXIF_IFD, 4, 38);
            t[39] = 1;
            entry(t, 40, FOCAL_35MM, 3, focal35 << 16);
        }
        segment(o, 0xE1, new byte[]{'E', 'x', 'i', 'f', 0, 0}, t, 0, t.length);
    }

    private static void entry(byte[] t, int p, int tag, int type, int value) {
        t[p] = (byte) (tag >> 8); t[p + 1] = (byte) tag;
        t[p + 3] = (byte) type;
        t[p + 7] = 1;
        for (int i = 0; i < 4; i++) t[p + 8 + i] = (byte) (value >> (24 - 8 * i));
    }

    /** Writes a colour profile into a JPEG file, split into the blocks the format allows. */
    static void writeIcc(OutputStream o, byte[] icc) throws IOException {
        final int max = 65000;
        int n = (icc.length + max - 1) / max;
        if (n > 255) return;
        for (int i = 0; i < n; i++) {
            byte[] h = {'I', 'C', 'C', '_', 'P', 'R', 'O', 'F', 'I', 'L', 'E', 0, (byte) (i + 1), (byte) n};
            segment(o, 0xE2, h, icc, i * max, Math.min(max, icc.length - i * max));
        }
    }

    private static void segment(OutputStream o, int marker, byte[] head, byte[] b, int off, int len) throws IOException {
        int size = 2 + head.length + len;
        o.write(0xFF); o.write(marker); o.write(size >> 8); o.write(size);
        o.write(head);
        o.write(b, off, len);
    }

    /** Passes a JPEG file through to {@code to}, adding the photo's orientation, focal length and colour profile. */
    public static OutputStream tagging(final OutputStream to, final int orientation, final int focal35, final byte[] icc) {
        return new OutputStream() {
            private int seen;

            @Override public void write(int v) throws IOException {
                to.write(v);
                if (++seen == 2) added();
            }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                while (seen < 2 && len > 0) { write(b[off++]); len--; }
                if (len > 0) to.write(b, off, len);
            }

            private void added() throws IOException {
                writeApp1(to, orientation, focal35);
                if (icc != null) writeIcc(to, icc);
            }

            @Override public void flush() throws IOException { to.flush(); }

            @Override public void close() throws IOException { to.close(); }
        };
    }
}
