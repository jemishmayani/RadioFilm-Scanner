package com.filmscan.core;
import java.io.*; import java.nio.ByteBuffer; import java.nio.file.Files; import java.util.*;

/** Reading HEIC photos: structure, turning, tiles, colour, and damaged files. The photos come from test/heic/make_photos.py. */
public class HeifTest {
  static int fails = 0;
  static void check(boolean ok, String m) { System.out.println((ok ? "PASS " : "FAIL ") + m); if (!ok) fails++; }

  static Heif open(String name) throws IOException {
    RandomAccessFile r = new RandomAccessFile("test/heic/" + name, "r");
    return new Heif(r);
  }

  static int count(byte[] b, int kind) {   // units of this kind in data with start codes
    int n = 0;
    for (int i = 0; i + 4 < b.length; i++) if (b[i] == 0 && b[i + 1] == 0 && b[i + 2] == 0 && b[i + 3] == 1 && (b[i + 4] >> 1 & 63) == kind) n++;
    return n;
  }

  static void layout(String name, int w, int h, int cols, int rows, int tile, int orientation) throws IOException {
    Heif f = open(name);
    check(f.width == w && f.height == h && f.cropW == w && f.cropH == h, name + ": stored " + f.width + " x " + f.height);
    check(f.cols == cols && f.rows == rows && f.tiles.size() == cols * rows && (tile == 0 || f.tileW == tile && f.tileH == tile),
        name + ": " + f.tiles.size() + " piece(s), " + f.cols + " x " + f.rows + " of " + f.tileW + " x " + f.tileH);
    check(f.orientation == orientation, name + ": orientation " + f.orientation + " (expected " + orientation + ")");
    boolean ok = true;
    for (int i = 0; i < f.tiles.size(); i++) {
      byte[] c = f.tiles.get(i).config, d = f.read(i);
      ok &= count(c, 32) == 1 && count(c, 33) == 1 && count(c, 34) == 1 && count(d, 19) + count(d, 20) >= 1 && d.length <= f.largestTile();
    }
    check(ok, name + ": every piece has its set-up data and a complete picture");
  }

  static void colour(String name, int matrix, boolean full) throws IOException {
    Heif f = open(name);
    check(f.matrix == matrix && f.fullRange == full, name + ": colour coding " + f.matrix + (f.fullRange ? ", full range" : ", video range"));
  }

  static String refused(byte[] d) throws IOException {
    File t = File.createTempFile("heif", ".heic");
    try {
      Files.write(t.toPath(), d);
      try (RandomAccessFile r = new RandomAccessFile(t, "r")) {
        Heif h = new Heif(r);
        for (int i = 0; i < h.tiles.size(); i++) h.read(i);
        return null;
      } catch (IOException e) { return String.valueOf(e.getMessage()); }
    } finally { t.delete(); }
  }

  // ---- expected colours, from the definition of each coding

  static double[] encode(double[] rgb, double kr, double kb, boolean full) {
    double y = kr * rgb[0] + (1 - kr - kb) * rgb[1] + kb * rgb[2], u = (rgb[2] - y) / (2 * (1 - kb)), v = (rgb[0] - y) / (2 * (1 - kr));
    return full ? new double[]{y, u + 128, v + 128} : new double[]{y * 219 / 255 + 16, u * 224 / 255 + 128, v * 224 / 255 + 128};
  }

  static byte store(double v) { return (byte) Math.max(0, Math.min(255, Math.round(v))); }

  static void conversion(int matrix, double kr, double kb, boolean full) {
    int worst = 0;
    for (int r = 0; r <= 255; r += 51) for (int g = 0; g <= 255; g += 51) for (int b = 0; b <= 255; b += 51) {
      double[] in = encode(new double[]{r, g, b}, kr, kb, full), want = encode(new double[]{r, g, b}, 0.299, 0.114, true);
      byte[] y = new byte[4], u = {store(in[1])}, v = {store(in[2])};
      Arrays.fill(y, store(in[0]));
      YuvPhoto p = new YuvPhoto(0, 0, 2, 2, matrix, full);
      p.put(0, 0, 2, 2, ByteBuffer.wrap(y), 2, 1, ByteBuffer.wrap(u), ByteBuffer.wrap(v), 1, 1);
      worst = Math.max(worst, (int) Math.abs((p.nv21[0] & 255) - want[0]));
      worst = Math.max(worst, (int) Math.abs((p.nv21[5] & 255) - want[1]));
      worst = Math.max(worst, (int) Math.abs((p.nv21[4] & 255) - want[2]));
    }
    check(worst <= 2, "colours coded as " + matrix + (full ? " full" : " video") + " range come out within " + worst + " of 255");
  }

  static void tilesIntoPlace(int x0, int y0, int w, int h, int yStep, int uvStep) {
    // a 96 x 64 picture whose value depends on the place, cut into 32 x 32 tiles with padded rows
    YuvPhoto p = new YuvPhoto(x0, y0, w, h, 6, true);
    for (int ty = 0; ty < 64; ty += 32) for (int tx = 0; tx < 96; tx += 32) {
      int yr = 32 * yStep + 7, cr = 16 * uvStep + 5, lead = 3;
      ByteBuffer y = ByteBuffer.allocateDirect(lead + 31 * yr + 31 * yStep + 1), u = ByteBuffer.allocateDirect(lead + 15 * cr + 15 * uvStep + 1), v = ByteBuffer.allocateDirect(u.capacity());
      for (int j = 0; j < 32; j++) for (int i = 0; i < 32; i++) y.put(lead + j * yr + i * yStep, (byte) ((tx + i) * 3 + (ty + j) * 5));
      for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
        u.put(lead + j * cr + i * uvStep, (byte) ((tx / 2 + i) * 7 + (ty / 2 + j)));
        v.put(lead + j * cr + i * uvStep, (byte) ((tx / 2 + i) + (ty / 2 + j) * 11));
      }
      y.position(lead); u.position(lead); v.position(lead);   // buffers ending with the last pixel, as Android gives them
      p.put(tx, ty, 32, 32, y, yr, yStep, u, v, cr, uvStep);
    }
    p.fillEdges();
    boolean ok = true;
    int s = p.stride();
    for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
      int X = x0 + i, Y = y0 + j, c = s * p.rows() + j / 2 * s + i / 2 * 2;
      ok &= p.nv21[j * s + i] == (byte) (X * 3 + Y * 5) && p.nv21[c + 1] == (byte) (X / 2 * 7 + Y / 2) && p.nv21[c] == (byte) (X / 2 + Y / 2 * 11);
    }
    check(ok, "tiles land in the right place (part " + w + " x " + h + " at " + x0 + ", " + y0 + "; pixel steps " + yStep + " and " + uvStep + ")");
  }

  static int u16(byte[] b, int p) { return (b[p] & 255) << 8 | b[p + 1] & 255; }

  public static void main(String[] a) throws Exception {
    // turned: 1 to 3 quarter turns to the left show the photo upright = EXIF 8, 3, 6
    layout("phone-12mp.heic", 4032, 3024, 8, 6, 512, 6);
    layout("tiles.heic", 320, 200, 3, 2, 128, 1);
    layout("tiles-turned-1.heic", 200, 320, 2, 3, 128, 8);
    layout("tiles-turned-2.heic", 320, 200, 3, 2, 128, 3);
    layout("tiles-turned-3.heic", 200, 320, 2, 3, 128, 6);
    layout("mirrored-across.heic", 320, 200, 3, 2, 128, 2);
    layout("turned-and-mirrored.heic", 200, 320, 2, 3, 128, 5);
    layout("one-picture.heic", 320, 240, 1, 1, 0, 1);
    check(open("phone-12mp.heic").focal35 == 26 && open("tiles.heic").focal35 == 28 && open("one-picture.heic").focal35 == 0, "focal length is read from the photo's details");

    colour("tiles.heic", 6, true);                      // said only in the video data, as iPhones do
    colour("one-picture.heic", 6, true);                // said in the file
    colour("one-picture-video-range.heic", 2, false);   // not said at all
    colour("hd-colour.heic", 1, false);
    conversion(6, 0.299, 0.114, true); conversion(2, 0.299, 0.114, false);
    conversion(1, 0.2126, 0.0722, true); conversion(1, 0.2126, 0.0722, false); conversion(9, 0.2627, 0.0593, true);

    tilesIntoPlace(0, 0, 96, 64, 1, 1); tilesIntoPlace(0, 0, 90, 50, 1, 2); tilesIntoPlace(0, 0, 77, 41, 1, 2); tilesIntoPlace(10, 6, 60, 47, 2, 2);

    // turning tables: four quarter turns, or the same flip twice, change nothing
    boolean ok = true;
    for (int o = 1; o <= 8; o++) {
      int t = o; for (int i = 0; i < 4; i++) t = Heif.TURN_LEFT[t];
      ok &= t == o && Heif.FLIP_ACROSS[Heif.FLIP_ACROSS[o]] == o && Heif.FLIP_DOWN[Heif.FLIP_DOWN[o]] == o
          && Heif.FLIP_DOWN[o] == Heif.FLIP_ACROSS[Heif.TURN_LEFT[Heif.TURN_LEFT[o]]];
    }
    check(ok, "turns and flips agree with each other");

    // what is added to the JPEG
    byte[] icc = new byte[70000]; new Random(3).nextBytes(icc);
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    OutputStream o = ExifLite.tagging(bo, 6, 26, icc);
    o.write(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9}); o.close();
    byte[] j = bo.toByteArray();
    check(u16(j, 0) == 0xFFD8 && u16(j, 2) == 0xFFE1 && u16(j, j.length - 2) == 0xFFD9, "details go right after the start of the JPEG");
    check(ExifLite.focal35(j, 12) == 26 && u16(j, 12 + 10) == 0x0112 && u16(j, 12 + 18) == 6, "orientation and focal length are written");
    ByteArrayOutputStream back = new ByteArrayOutputStream(); int p = 2;
    while (u16(j, p) != 0xFFD9) { int n = u16(j, p + 2); if (u16(j, p) == 0xFFE2) back.write(j, p + 18, n - 16); p += 2 + n; }
    check(Arrays.equals(back.toByteArray(), icc), "a large colour profile survives being split");

    // files that are not for this
    check(!Heif.isHeif("\u00ff\u00d8\u00ff\u00e0 a JPEG file, really".getBytes("ISO-8859-1")) && !Heif.isHeif(new byte[3])
        && !Heif.isHeif("\0\0\0\u0018ftypavif\0\0\0\0mif1avif".getBytes("ISO-8859-1")) && Heif.isHeif("\0\0\0\u0018ftypmif1\0\0\0\0mif1heic".getBytes("ISO-8859-1"))
        && !Heif.isHeif("\0\0\0\u0018ftypisom\0\0\0\0mp42isom".getBytes("ISO-8859-1")), "HEIC files are told from JPEG, AVIF and video by their contents");
    try { open("ten-bit.heic"); check(false, "10-bit photo is refused"); } catch (Heif.Unsupported e) { check(e.getMessage().contains("10-bit"), "10-bit photo is refused, with the reason"); }

    // damaged files: always a plain error, never a crash, a hang or a huge allocation
    byte[] good = Files.readAllBytes(new File("test/heic/tiles.heic").toPath());
    int opened = 0, refused = 0; String odd = null;
    long t0 = System.nanoTime();
    Random r = new Random(7);
    for (int i = 0; i < 6000; i++) {
      byte[] d;
      if (i < good.length) d = Arrays.copyOf(good, i);
      else { d = good.clone(); for (int k = 1 + r.nextInt(4); k > 0; k--) d[r.nextInt(1300)] = (byte) (r.nextBoolean() ? r.nextInt(256) : r.nextBoolean() ? 0xFF : 0); }
      try { if (refused(d) == null) opened++; else refused++; } catch (Throwable t) { odd = t + " in round " + i; break; }
    }
    check(odd == null && refused > good.length - 1, "6000 damaged files: " + refused + " refused, " + opened + " still readable" + (odd == null ? "" : "; " + odd));
    check((System.nanoTime() - t0) / 1e9 < 60, "damaged files are dealt with quickly");
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED"); if (fails > 0) System.exit(1);
  }
}
