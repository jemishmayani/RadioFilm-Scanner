package com.filmscan.core;

/**
 * Reads how colours are coded from an HEVC sequence parameter set (ITU-T H.265, 7.3.2.2 and annex E).
 * iPhone photos say this only here. Everything before it has to be read to find it.
 */
final class HevcSps {
    boolean hasColour, fullRange;
    int matrix = 2;

    private final byte[] b;
    private int pos;   // in bits

    private HevcSps(byte[] b) { this.b = b; }

    /** nal: the parameter set with its 2-byte header. Returns null if it cannot be read. */
    static HevcSps parse(byte[] nal) {
        byte[] r = new byte[nal.length];
        int n = 0, zeros = 0;
        for (int i = 2; i < nal.length; i++) {   // drop the bytes that keep start codes out of the data
            if (zeros >= 2 && nal[i] == 3) { zeros = 0; continue; }
            zeros = nal[i] == 0 ? zeros + 1 : 0;
            r[n++] = nal[i];
        }
        HevcSps s = new HevcSps(java.util.Arrays.copyOf(r, n));
        try {
            s.read();
            return s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void read() {
        skip(4);
        int sub = u(3);
        skip(1);
        skip(96);   // profile and level
        boolean[] prof = new boolean[8], lev = new boolean[8];
        for (int i = 0; i < sub; i++) { prof[i] = flag(); lev[i] = flag(); }
        if (sub > 0) for (int i = sub; i < 8; i++) skip(2);
        for (int i = 0; i < sub; i++) { if (prof[i]) skip(88); if (lev[i]) skip(8); }
        ue();
        if (ue() == 3) skip(1);
        ue(); ue();
        if (flag()) for (int i = 0; i < 4; i++) ue();
        ue(); ue();
        int pocBits = ue() + 4;
        for (int i = flag() ? 0 : sub; i <= sub; i++) { ue(); ue(); ue(); }
        for (int i = 0; i < 6; i++) ue();
        if (flag() && flag()) scalingLists();
        skip(2);
        if (flag()) { skip(8); ue(); ue(); skip(1); }
        int sets = ue();
        check(sets <= 64);
        int[] size = new int[sets];
        for (int i = 0; i < sets; i++) size[i] = refSet(i, size);
        if (flag()) for (int i = ue(); i > 0; i--) skip(pocBits + 1);
        skip(2);
        if (!flag()) return;   // no colour information
        if (flag() && u(8) == 255) skip(32);
        if (flag()) skip(1);
        if (!flag()) return;
        skip(3);
        hasColour = true;
        fullRange = flag();
        if (flag()) { skip(16); matrix = u(8); }
    }

    private void scalingLists() {
        for (int s = 0; s < 4; s++) {
            for (int m = 0; m < 6; m += s == 3 ? 3 : 1) {
                if (!flag()) { ue(); continue; }
                if (s > 1) ue();
                for (int i = Math.min(64, 1 << (4 + 2 * s)); i > 0; i--) ue();
            }
        }
    }

    private int refSet(int i, int[] size) {
        if (i > 0 && flag()) {
            skip(1);
            ue();
            int n = 0;
            for (int j = 0; j <= size[i - 1]; j++) if (flag() || flag()) n++;
            return n;
        }
        int a = ue(), c = ue();
        check(a <= 16 && c <= 16);
        for (int j = 0; j < a + c; j++) { ue(); skip(1); }
        return a + c;
    }

    private void skip(int n) { pos += n; check(pos <= b.length * 8); }

    private boolean flag() { return u(1) == 1; }

    private int u(int n) {
        int v = 0;
        for (; n > 0; n--, pos++) v = v << 1 | (b[pos >> 3] >> (7 - (pos & 7)) & 1);
        return v;
    }

    /** Variable-length number (signed ones have the same length, and their value is not needed). */
    private int ue() {
        int z = 0;
        while (!flag()) { z++; check(z < 31); }
        return (1 << z) - 1 + u(z);
    }

    private static void check(boolean ok) { if (!ok) throw new IllegalStateException(); }
}
