import com.filmscan.core.Redact;
/** Anonymising maths: blur really smooths, pixelate averages blocks, old saves stay black boxes. */
public class RedactTest {
  static int fails = 0;
  static float[] turn(float[] r) { return new float[]{1 - r[3], r[0], 1 - r[1], r[2]}; }   // same as Page.turn
  static boolean near(float[] a, float[] b) { if (a == null || b == null || a.length != b.length) return false; for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 1e-3) return false; return true; }
  static void check(boolean ok, String m) { System.out.println((ok ? "PASS " : "FAIL ") + m); if (!ok) fails++; }
  static double contrast(int[] px) { // mean absolute difference between neighbours (text-like detail)
    double s = 0; for (int i = 1; i < px.length; i++) s += Math.abs(((px[i] >> 8) & 255) - ((px[i - 1] >> 8) & 255)); return s / px.length; }
  public static void main(String[] a) {
    check(Redact.type(new float[]{0, 0, 1, 1}) == Redact.BOX, "4-number regions from older saves are black boxes");
    check(Redact.type(new float[]{0, 0, 1, 1, 1}) == Redact.BLUR && Redact.type(new float[]{0, 0, 1, 1, 2}) == Redact.PIXELATE, "blur/pixelate types read back");
    check(Redact.type(new float[]{0, 0, 1, 1, 7}) == Redact.BOX, "unknown type falls back to the safe black box");
    int w = 200, h = 60; int[] px = new int[w * h];
    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { boolean ink = ((x / 3) % 2 == 0) && y > 15 && y < 45; int v = ink ? 20 : 235; px[y * w + x] = 0xFF000000 | v << 16 | v << 8 | v; }
    double before = contrast(px);
    int[] b = px.clone(); Redact.blur(b, w, h, 4);
    double after = contrast(b);
    check(after < before * 0.1, String.format("blur removes fine detail (%.1f -> %.2f)", before, after));
    long sumA = 0, sumB = 0; for (int i = 0; i < px.length; i++) { sumA += px[i] & 255; sumB += b[i] & 255; }
    check(Math.abs(sumA - sumB) / (double) px.length < 3, "blur keeps overall brightness");
    int[] avg = Redact.blockAverages(px, w, h, 10, 3);
    check(avg.length == 30, "pixelate grid size");
    boolean uniformOk = true;
    int[] flat = new int[40 * 40]; java.util.Arrays.fill(flat, 0xFF336699);
    for (int c : Redact.blockAverages(flat, 40, 40, 4, 4)) if (c != 0xFF336699) uniformOk = false;
    check(uniformOk, "pixelate of a flat colour keeps the colour");
    check(Redact.blurRadius(1800, 1200) == Math.round(1800 * 0.008f) && Redact.blurRadius(6000, 4000) > Redact.blurRadius(1800, 1200), "blur strength scales with image size (preview matches export)");
    check(Redact.blockSize(100, 100) >= 4, "pixel blocks never tiny");
    check(Redact.blurRadius(4000, 3000, 2000, 200) >= 50, "a wide band of large print gets a strong blur");
    check(Redact.blockSize(4000, 3000, 2000, 150) >= 50, "pixel blocks at least a third of the area's height");
    check(Redact.blurRadius(4000, 3000, 20, 20) == Redact.blurRadius(4000, 3000), "small areas keep the whole-image strength");
    // areas follow the crop
    float[] full = {0, 0, 1, 0, 1, 1, 0, 1};
    float[] box = {0.6f, 0.2f, 0.8f, 0.3f, Redact.BLUR};
    check(near(Redact.remap(box, full, full, 0), box), "same crop: area unchanged");
    float[] right = {0.5f, 0, 1, 0, 1, 1, 0.5f, 1};   // crop to the right half
    check(near(Redact.remap(box, full, right, 0), new float[]{0.2f, 0.2f, 0.6f, 0.3f, Redact.BLUR}), "crop to the right half: area moves and widens with the content");
    float[] left = {0, 0, 0.5f, 0, 0.5f, 1, 0, 1};
    check(Redact.remap(box, full, left, 0) == null, "content cropped away: area dropped");
    float[] back = Redact.remap(Redact.remap(box, full, right, 0), right, full, 0);
    check(near(back, box), "crop and uncrop: area returns");
    // turned a quarter: page x runs down the photo
    float[] turned = Redact.remap(new float[]{0.1f, 0.1f, 0.2f, 0.2f}, full, full, 1);
    check(near(turned, new float[]{0.1f, 0.1f, 0.2f, 0.2f}), "turned page, same crop: unchanged");
    float[] top = {0, 0, 1, 0, 1, 0.5f, 0, 0.5f};     // keep the top half of the photo; page is turned
    float[] tb = Redact.remap(new float[]{0.7f, 0.1f, 0.9f, 0.2f}, full, top, 1);   // near the photo's top edge when turned
    check(tb != null && near(tb, new float[]{0.4f, 0.1f, 0.8f, 0.2f}), "turned page: area follows the photo, not the screen " + (tb == null ? "null" : java.util.Arrays.toString(tb)));
    // turning (as Page.turn does) and cropping commute
    float[] b0 = {0.15f, 0.1f, 0.35f, 0.3f};
    float[] persp0 = {0.1f, 0.05f, 0.9f, 0.1f, 0.95f, 0.95f, 0.05f, 0.9f};
    float[] a1 = turn(Redact.remap(b0, full, persp0, 0)), a2 = Redact.remap(turn(b0), full, persp0, 1);
    check(near(a1, a2), "turn then crop equals crop then turn");
    // a perspective crop keeps a small area covering at least the same content
    float[] persp = {0.1f, 0.05f, 0.9f, 0.1f, 0.95f, 0.95f, 0.05f, 0.9f};
    float[] pb = Redact.remap(new float[]{0.45f, 0.45f, 0.55f, 0.55f}, full, persp, 0);
    check(pb != null && pb[0] < 0.5f && pb[2] > 0.5f && pb[1] < 0.5f && pb[3] > 0.5f, "perspective crop: area still around the same spot");
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
