import com.filmscan.core.*; import java.io.*; import java.awt.image.*; import javax.imageio.*;
import java.nio.charset.StandardCharsets; import java.util.regex.*;

/** Writes small PDFs with PdfWriter and checks their structure: header, objects, cross-reference table, pages, metadata. */
public class PdfTest {
  static int fails = 0;
  static void check(boolean ok, String m) { System.out.println((ok ? "PASS " : "FAIL ") + m); if (!ok) fails++; }

  static byte[] make(int pages, String title) throws Exception {
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    PdfWriter p = new PdfWriter(bo);
    for (int i = 0; i < pages; i++) {
      BufferedImage im = new BufferedImage(600 + i * 200, 800, BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = im.createGraphics(); g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, 2000, 2000);
      g.setColor(java.awt.Color.BLACK); g.drawString("Page " + (i + 1), 100, 500); g.dispose();
      ByteArrayOutputStream jb = new ByteArrayOutputStream(); ImageIO.write(im, "jpg", jb);
      File tmp = File.createTempFile("pdftest", ".jpg"); tmp.deleteOnExit();
      FileOutputStream fo = new FileOutputStream(tmp); fo.write(jb.toByteArray()); fo.close();
      p.addJpegPage(tmp, im.getWidth(), im.getHeight(), PdfPage.layout(i == 0 ? PdfPage.FIT : PdfPage.A4, 1, im.getWidth(), im.getHeight()));
    }
    p.finish(title);
    return bo.toByteArray();
  }

  public static void main(String[] a) throws Exception {
    byte[] pdf = make(3, null);
    String s = new String(pdf, StandardCharsets.ISO_8859_1);
    check(s.startsWith("%PDF-1.4\n"), "starts with a PDF header");
    check(s.endsWith("%%EOF\n"), "ends with %%EOF");
    Matcher m = Pattern.compile("startxref\n(\\d+)\n%%EOF\n$").matcher(s);
    check(m.find(), "has startxref");
    int xref = Integer.parseInt(m.group(1));
    check(s.startsWith("xref\n", xref), "startxref points at the cross-reference table");
    Matcher h = Pattern.compile("xref\n0 (\\d+)\n").matcher(s); h.find(xref);
    int size = Integer.parseInt(h.group(1));
    int at = h.end() + 20;   // skip the free entry for object 0
    boolean offsetsOk = true;
    for (int i = 1; i < size; i++) {
      int off = Integer.parseInt(s.substring(at, at + 10)); at += 20;
      if (!s.startsWith(i + " 0 obj\n", off)) { offsetsOk = false; System.out.println("  object " + i + " not at " + off); }
    }
    check(offsetsOk, "every cross-reference entry points at its object (" + (size - 1) + " objects)");
    check(s.contains("/Count 3 "), "page tree counts 3 pages");
    int pages = 0; Matcher pm = Pattern.compile("/Type /Page /Parent").matcher(s); while (pm.find()) pages++;
    check(pages == 3, "3 page objects");
    check(!s.contains("/Title"), "no title when none is given (scan names stay out of the file)");
    check(s.contains("/Producer (RadioFilm Scanner)"), "producer is set");
    check(s.contains("/MediaBox [0 0 595."), "A4 page uses the A4 size");

    String t = new String(make(1, "MRI (brain) \\ plain"), StandardCharsets.ISO_8859_1);
    check(t.contains("/Title (MRI \\(brain\\) \\\\ plain)"), "ASCII title is escaped");
    String u = new String(make(1, "Rāmeśh"), StandardCharsets.ISO_8859_1);
    check(u.contains("/Title <FEFF00520101") && !u.contains("R_me"), "non-English title is kept as UTF-16, not underscores");
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
