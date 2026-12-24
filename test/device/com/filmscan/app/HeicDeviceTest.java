package com.filmscan.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import java.io.File;
import java.io.IOException;

/**
 * Runs on a phone or emulator, without installing anything (see test/device/run.sh): turns the test photos
 * into JPEGs with the phone's own decoder and compares the 12 colour patches, upright, with what was drawn.
 */
public final class HeicDeviceTest {
    static final int[][] PATCHES = {{230, 60, 50}, {60, 180, 75}, {50, 90, 220}, {240, 220, 60},
            {20, 20, 20}, {90, 90, 90}, {170, 170, 170}, {245, 245, 245},
            {200, 100, 200}, {80, 200, 210}, {150, 90, 40}, {128, 128, 128}};
    static int fails;

    static void check(boolean ok, String m) {
        System.out.println((ok ? "PASS " : "FAIL ") + m);
        if (!ok) fails++;
    }

    /** Largest difference from the drawn colours at 5 places in every patch. */
    static int worst(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), worst = 0;
        for (int i = 0; i < 12; i++) for (int k = 0; k < 5; k++) {
            float x = (i % 4 + 0.5f + (k == 1 || k == 3 ? -0.25f : k > 0 ? 0.25f : 0)) / 4, y = (i / 4 + 0.5f + (k == 1 || k == 2 ? -0.25f : k > 0 ? 0.25f : 0)) / 3;
            int c = b.getPixel((int) (x * w), (int) (y * h));
            worst = Math.max(worst, Math.abs(Color.red(c) - PATCHES[i][0]));
            worst = Math.max(worst, Math.abs(Color.green(c) - PATCHES[i][1]));
            worst = Math.max(worst, Math.abs(Color.blue(c) - PATCHES[i][2]));
        }
        return worst;
    }

    public static void main(String[] a) {
        File dir = new File(a[0]);
        System.out.println("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MODEL);
        File[] files = dir.listFiles();
        java.util.Arrays.sort(files);
        int n = 0;
        for (File f : files) {
            if (!f.getName().endsWith(".heic")) continue;
            n++;
            File j = new File(dir, f.getName() + ".jpg");
            try {
                System.out.println("     " + f.getName() + ": Android itself " + (Imaging.rawSize(f.getPath())[0] > 0 ? "can" : "cannot") + " open it");
                long t = System.nanoTime();
                HeicPhoto.toJpeg(f, j);
                t = (System.nanoTime() - t) / 1000000;
                if (f.getName().startsWith("ten-bit")) { check(false, f.getName() + " should be refused"); continue; }
                Page p = new Page();
                p.file = j.getPath();
                boolean ok = Imaging.probe(p);
                Bitmap b = ok ? Imaging.decodeOriented(p.file, p.exif, 2048) : null;
                String size = p.rawW + " x " + p.rawH + ", orientation " + p.exif + ", focal " + p.focal + ", " + j.length() / 1024 + " KB, " + t + " ms";
                if (f.getName().startsWith("real-")) { check(b != null, f.getName() + ": " + size); continue; }
                int d = b == null ? 999 : worst(b);
                check(d <= 10, f.getName() + ": colours within " + d + " of 255 (" + size + ")");
                if (f.getName().startsWith("phone-12mp")) check(p.rawW == 4032 && p.rawH == 3024 && p.exif == 6 && p.focal > 0.7f && p.focal < 0.8f, "12 MP photo keeps its size, turning and focal length");
            } catch (IOException e) {
                check(f.getName().startsWith("ten-bit") && !j.exists(), f.getName() + " refused: " + e.getMessage());
            } catch (Throwable t) {
                t.printStackTrace(System.out);
                check(false, f.getName() + ": " + t);
            }
        }
        check(n > 0, n + " photos tried");
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
