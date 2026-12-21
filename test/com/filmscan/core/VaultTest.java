package com.filmscan.core;
import java.io.*; import java.util.*;
public class VaultTest {
  static int fails = 0;
  static void check(boolean ok, String m) { System.out.println((ok ? "PASS " : "FAIL ") + m); if (!ok) fails++; }
  static byte[] seal(byte[] data, String pw) throws IOException { ByteArrayOutputStream bo = new ByteArrayOutputStream(); OutputStream o = Vault.encrypt(bo, pw.toCharArray(), 2000); o.write(data); o.close(); return bo.toByteArray(); }
  static byte[] open(byte[] sealed, String pw) throws IOException { InputStream in = Vault.decrypt(new ByteArrayInputStream(sealed), pw.toCharArray()); ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[7777]; int n; while ((n = in.read(b)) > 0) bo.write(b, 0, n); return bo.toByteArray(); }
  static boolean fails(byte[] sealed, String pw) { try { open(sealed, pw); return false; } catch (Vault.BadPasswordException e) { return true; } catch (IOException e) { return true; } }
  public static void main(String[] a) throws Exception {
    // RFC 7914 section 11 test vector for PBKDF2-HMAC-SHA256 (P="passwd", S="salt", c=1, 64 bytes): first bytes 55 ac 04 6e
    byte[] k = Vault.pbkdf2("passwd".toCharArray(), "salt".getBytes("UTF-8"), 1, 64);
    check((k[0] & 255) == 0x55 && (k[1] & 255) == 0xac && (k[2] & 255) == 0x04 && (k[3] & 255) == 0x6e, "PBKDF2-HMAC-SHA256 matches the RFC 7914 test vector");
    byte[] k2 = Vault.pbkdf2("Password".toCharArray(), "NaCl".getBytes("UTF-8"), 80000, 64);
    check((k2[0] & 255) == 0x4d && (k2[1] & 255) == 0xdc && (k2[2] & 255) == 0xd8 && (k2[3] & 255) == 0xf6, "PBKDF2 with 80000 iterations matches RFC 7914");
    Random r = new Random(1);
    for (int size : new int[]{0, 1, 1000, Vault.CHUNK - 1, Vault.CHUNK, Vault.CHUNK + 1, 3 * Vault.CHUNK + 12345}) {
      byte[] d = new byte[size]; r.nextBytes(d);
      byte[] s = seal(d, "correct horse");
      check(Arrays.equals(open(s, "correct horse"), d), "round trip " + size + " bytes");
      check(Vault.isVault(new BufferedInputStream(new ByteArrayInputStream(s))), "recognised as protected (" + size + ")");
    }
    byte[] d = new byte[2 * Vault.CHUNK + 500]; r.nextBytes(d);
    byte[] s = seal(d, "pw1");
    check(fails(s, "pw2"), "wrong password is refused");
    byte[] cut = Arrays.copyOf(s, s.length - 600); check(fails(cut, "pw1"), "cut-off file is refused");
    // drop the last chunk entirely: header 37 bytes, chunks are 4 + CHUNK + 16 bytes
    int hdr = 8 + 1 + 16 + 4 + 8; byte[] dropped = Arrays.copyOf(s, hdr + 2 * (4 + Vault.CHUNK + 16));
    check(fails(dropped, "pw1"), "file with its last chunk removed is refused");
    byte[] flipped = s.clone(); flipped[hdr + 100] ^= 1; check(fails(flipped, "pw1"), "changed byte is refused");
    check(!Vault.isVault(new BufferedInputStream(new ByteArrayInputStream("PK\3\4zip".getBytes("ISO-8859-1")))), "a plain zip is not mistaken for a protected backup");
    byte[] s1 = seal(new byte[]{1, 2, 3}, "same"), s2 = seal(new byte[]{1, 2, 3}, "same");
    check(!Arrays.equals(s1, s2), "same data and password give different files (random salt)");
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED"); if (fails > 0) System.exit(1);
  }
}
