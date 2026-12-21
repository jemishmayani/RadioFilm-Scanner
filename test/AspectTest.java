import com.filmscan.core.*; import java.util.*;

/**
 * The flattened page must keep the film's true shape. Photos of a rectangle are simulated with a pinhole
 * camera at random tilts, and the ratio Geom.outputSize gives is compared with the true one.
 */
public class AspectTest {
  static int fails = 0;
  static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) fails++; }

  /** Projects a rw x rh rectangle, tilted by ax, ay (degrees) and turned by az, at distance dist, with focal f. */
  static float[] shoot(double W, double H, double f, double rw, double rh, double ax, double ay, double az, double dist) {
    ax = Math.toRadians(ax); ay = Math.toRadians(ay); az = Math.toRadians(az);
    double[][] c = {{-rw/2,-rh/2,0},{rw/2,-rh/2,0},{rw/2,rh/2,0},{-rw/2,rh/2,0}}; float[] q = new float[8];
    for (int i = 0; i < 4; i++) { double x=c[i][0], y=c[i][1], z=c[i][2];
      double y1=y*Math.cos(ax)-z*Math.sin(ax), z1=y*Math.sin(ax)+z*Math.cos(ax); y=y1; z=z1;
      double x1=x*Math.cos(ay)+z*Math.sin(ay); z1=-x*Math.sin(ay)+z*Math.cos(ay); x=x1; z=z1;
      x1=x*Math.cos(az)-y*Math.sin(az); y1=x*Math.sin(az)+y*Math.cos(az); x=x1; y=y1; z+=dist;
      q[2*i]=(float)(W/2+f*x/z); q[2*i+1]=(float)(H/2+f*y/z);
      if (q[2*i]<0||q[2*i]>W||q[2*i+1]<0||q[2*i+1]>H) return null; }
    return q;
  }

  static double ratio(float[] q, double W, double H, double focal) { double[] s = Geom.outputSize(q, W, H, focal); return s[0] / s[1]; }

  public static void main(String[] a) {
    Random r = new Random(2);
    double W = 3000, H = 4000, L = 4000;

    // 1. Known focal length: the true ratio comes back, whatever the tilt.
    double worstKnown = 0, worstDefault = 0, worstSide = 0; int n = 0;
    for (int t = 0; t < 2000; t++) {
      double f35 = 22 + r.nextDouble() * 10;                         // phone main cameras: 22-32 mm
      double focal = Geom.focalFrom35mm(f35, W, H), f = focal * L;
      double rw = 1, rh = 0.6 + r.nextDouble() * 1.2;
      float[] q = shoot(W, H, f, rw, rh, (r.nextDouble()-0.5)*50, (r.nextDouble()-0.5)*50, (r.nextDouble()-0.5)*30, 1.6 + r.nextDouble() * 1.5);
      if (q == null) continue; n++;
      double tr = rw / rh;
      double side = ((Geom.dist(q,0,1)+Geom.dist(q,3,2))/2)/((Geom.dist(q,0,3)+Geom.dist(q,1,2))/2);
      worstKnown = Math.max(worstKnown, Math.abs(ratio(q, W, H, focal) / tr - 1));
      worstDefault = Math.max(worstDefault, Math.abs(ratio(q, W, H, 0) / tr - 1));
      worstSide = Math.max(worstSide, Math.abs(side / tr - 1));
    }
    System.out.printf("n=%d worst ratio error: known lens %.2f%%, typical lens assumed %.1f%%, raw side lengths %.1f%%%n",
        n, worstKnown * 100, worstDefault * 100, worstSide * 100);
    check(n > 500, "enough simulated photos");
    check(worstKnown < 0.005, "known lens: ratio within 0.5%");
    check(worstDefault < 0.06, "unknown 22-32 mm lens: ratio within 6% (side lengths alone are far worse)");
    check(worstDefault < worstSide / 2, "assumed lens beats raw side lengths");

    // 2. A pixel or two of error in the corners must not change the shape noticeably. (The old method solved
    //    for the focal length from the quad too; on the report crops below, 2 px of jitter swung it from 0.4 to 1.1.)
    float[] base = shoot(W, H, 0.75 * L, 14, 17, 12, 4, 2, 22);   // film fills most of the frame
    double tr = 14.0 / 17, lo = 9, hi = 0;
    for (int t = 0; t < 500; t++) {
      float[] q = base.clone();
      for (int i = 0; i < 8; i++) q[i] += (float) (r.nextGaussian() * 2 * W / 922);   // 2 screen pixels on the crop screen
      double e = ratio(q, W, H, 0.75); lo = Math.min(lo, e); hi = Math.max(hi, e);
    }
    System.out.printf("14x17 film, slight tilt, corners off by ~2 px: ratio %.3f..%.3f (true %.3f)%n", lo, hi, tr);
    check(lo > tr * 0.97 && hi < tr * 1.03, "corner jitter changes the ratio by under 3%");

    // 3. Straight-on photo: the ratio is just the side ratio.
    float[] flat = {500, 600, 2500, 600, 2500, 3029, 500, 3029};
    check(Math.abs(ratio(flat, W, H, 0) - 2000.0 / 2429) < 1e-6, "straight-on photo keeps its side ratio");
    double[] fs = Geom.outputSize(flat, W, H, 0);
    check(Math.abs(fs[0] - 2000) < 1e-6 && Math.abs(fs[1] - 2429) < 1e-6, "straight-on photo keeps its pixel size");

    // 4. Whole photo: the output is the photo's own shape.
    float[] whole = Geom.fullQuad((float) W, (float) H);
    check(Math.abs(ratio(whole, W, H, 0) - 0.75) < 1e-9 && Math.abs(ratio(whole, W, H, 1.2) - 0.75) < 1e-9, "whole photo keeps its shape");

    // 5. The two crops from the bug report (corners read off the screen recordings, photo 922 x 1229 on
    //    screen). The app made them 0.621 and 0.687 wide-to-tall; the films are about 0.71 and 0.85.
    float[] film1 = {200.0f, 303.0f, 665.0f, 290.0f, 743.5f, 994.5f, 167.5f, 1013.0f};
    float[] film2 = {131.0f, 343.5f, 880.5f, 356.0f, 811.5f, 1163.5f, 137.5f, 1154.5f};
    double rr = ratio(film1, 922, 1229, 0), ra = ratio(film2, 922, 1229, 0);
    System.out.printf("report crops: film 1 %.3f (was 0.621), film 2 %.3f (was 0.687)%n", rr, ra);
    check(rr > 0.69 && rr < 0.73, "film 1 no longer stretched tall");
    check(ra > 0.83 && ra < 0.88, "film 2 no longer stretched tall");
    for (double f35 = 20; f35 <= 35; f35 += 5) {
      double x = ratio(film1, 922, 1229, Geom.focalFrom35mm(f35, 922, 1229));
      check(Math.abs(x / rr - 1) < 0.03, String.format("film 1 with a %.0f mm lens: %.3f", f35, x));
    }

    // 6. Turning the page a quarter turn changes nothing about its shape.
    float[] rot = new float[8];   // the same photo turned: (x, y) -> (H - y, x), corners re-ordered TL first
    for (int i = 0; i < 4; i++) { int j = (i + 3) & 3; rot[2*i] = (float) (H - base[2*j+1]); rot[2*i+1] = base[2*j]; }
    double r0 = ratio(base, W, H, 0.75), r1 = ratio(rot, H, W, 0.75);
    check(Math.abs(r0 * r1 - 1) < 1e-4, "a turned photo gives the reciprocal ratio");

    // 7. Lens conversions.
    check(Math.abs(Geom.focalFrom35mm(26, 3000, 4000) - 26 / 43.2666 * 1.25) < 1e-3, "35 mm equivalent to focal length");
    check(Geom.focalFrom35mm(0, 3000, 4000) == 0, "missing 35 mm value is unknown");
    // 1/2.55" sensor 6.17 x 4.55 mm, 4032 x 3024, 4.38 mm lens: about 26 mm equivalent
    double fs1 = Geom.focalFromSensor(4.38, 6.17, 4.55, 4032, 3024, 4032, 3024, 4032, 3024);
    check(Math.abs(fs1 - 4.38 / 6.17) < 0.01, String.format("sensor and lens to focal length (%.3f)", fs1));
    double fs2 = Geom.focalFromSensor(4.38, 6.17, 4.55, 4032, 3024, 4032, 3024, 3024, 4032);
    check(Math.abs(fs1 - fs2) < 1e-9, "portrait photo, same focal length");
    double fs3 = Geom.focalFromSensor(4.38, 6.17, 4.55, 4032, 3024, 4032, 3024, 1920, 1080);   // 16:9 crop, scaled down
    check(Math.abs(fs3 - fs1) < 0.01, "16:9 photo from the same sensor, same focal length");
    check(Geom.focalFromSensor(0, 6.17, 4.55, 4032, 3024, 4032, 3024, 4032, 3024) == 0, "missing lens is unknown");

    // a chosen film size sets the shape; the photo decides which side is long, and the long side keeps its length
    float[] tall = {1000, 500, 2000, 520, 2050, 1900, 980, 1880};     // a portrait film seen at an angle
    double[] f14 = Geom.outputSize(tall, 4000, 3000, 0.75, FilmSizes.ratio(1));
    check(Math.abs(f14[1] / f14[0] - 17 / 14.0) < 1e-6, String.format("14 x 17 in film comes out 14:17 (%.0f x %.0f)", f14[0], f14[1]));
    double[] auto = Geom.outputSize(tall, 4000, 3000, 0.75, 0);
    check(Math.abs(Math.max(f14[0], f14[1]) - Math.max(auto[0], auto[1])) < 1e-6, "long side keeps its length");
    float[] wide = {500, 1000, 1880, 980, 1900, 2050, 520, 2000};
    double[] fw = Geom.outputSize(wide, 4000, 3000, 0.75, FilmSizes.ratio(1));
    check(fw[0] > fw[1] && Math.abs(fw[0] / fw[1] - 17 / 14.0) < 1e-6, "landscape film stays landscape");
    check(FilmSizes.ratio(0) == 0 && FilmSizes.ratio(99) == 0 && FilmSizes.ratio(-1) == 0, "automatic and unknown sizes work it out");
    boolean allSet = true; for (int i = 1; i < FilmSizes.count(); i++) allSet &= FilmSizes.ratio(i) >= 1;
    check(allSet, "every size has a ratio");
    double[] sq = Geom.outputSize(tall, 4000, 3000, 0.75, FilmSizes.ratio(3));
    check(Math.abs(sq[0] - sq[1]) < 1e-6, "14 x 14 in comes out square");

    if (fails > 0) { System.out.println(fails + " FAILED"); System.exit(1); }
    System.out.println("all aspect tests passed");
  }
}
