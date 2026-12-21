package com.filmscan.core;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password protection for scan backups, using only the crypto built into Android 7 and later.
 *
 * File: "RFSVAULT", version byte, 16-byte salt, iterations (int), 8-byte nonce prefix, then the data in
 * chunks of up to 1 MiB, each sealed with AES-256-GCM. A chunk's nonce is the prefix plus its number,
 * and its associated data says whether it is the last one, so chunks cannot be reordered, dropped or
 * cut off without the file failing to open. The key comes from the password with PBKDF2-HMAC-SHA256
 * (written out here because Android 7 lacks the built-in SHA-256 variant). Chunking keeps memory small:
 * a whole backup never has to fit in memory, which a single GCM stream would need on Android.
 */
public final class Vault {
    private Vault() { }

    static final byte[] MAGIC = {'R', 'F', 'S', 'V', 'A', 'U', 'L', 'T'};
    static final int VERSION = 1;
    public static final int ITERATIONS = 120_000;
    static final int CHUNK = 1 << 20;
    private static final int TAG_BITS = 128;

    /** Thrown when the password is wrong or the file was changed or cut short. */
    public static final class BadPasswordException extends IOException {
        BadPasswordException(String m) { super(m); }
    }

    /** True if the stream (positioned at the start, supporting mark) holds a protected backup. */
    public static boolean isVault(InputStream in) throws IOException {
        in.mark(MAGIC.length);
        byte[] b = new byte[MAGIC.length];
        int n = 0;
        while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
        in.reset();
        if (n < b.length) return false;
        for (int i = 0; i < b.length; i++) if (b[i] != MAGIC[i]) return false;
        return true;
    }

    public static OutputStream encrypt(OutputStream out, char[] password) throws IOException {
        return encrypt(out, password, ITERATIONS);
    }

    static OutputStream encrypt(OutputStream out, char[] password, int iterations) throws IOException {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[16], prefix = new byte[8];
        rnd.nextBytes(salt);
        rnd.nextBytes(prefix);
        byte[] key = pbkdf2(password, salt, iterations, 32);
        out.write(MAGIC);
        out.write(VERSION);
        out.write(salt);
        writeInt(out, iterations);
        out.write(prefix);
        return new SealingStream(out, key, prefix);
    }

    public static InputStream decrypt(InputStream in, char[] password) throws IOException {
        DataInputStream d = new DataInputStream(in);
        byte[] m = new byte[MAGIC.length];
        d.readFully(m);
        for (int i = 0; i < m.length; i++) if (m[i] != MAGIC[i]) throw new IOException("Not a protected backup");
        int ver = d.readUnsignedByte();
        if (ver != VERSION) throw new IOException("This backup was made by a newer version of the app. Please update first.");
        byte[] salt = new byte[16], prefix = new byte[8];
        d.readFully(salt);
        int iterations = d.readInt();
        if (iterations < 1000 || iterations > 10_000_000) throw new IOException("Damaged backup");
        d.readFully(prefix);
        return new OpeningStream(d, pbkdf2(password, salt, iterations, 32), prefix);
    }

    // ------------------------------------------------------------------ chunks

    private static Cipher cipher(int mode, byte[] key, byte[] prefix, long index, boolean last) throws IOException {
        try {
            byte[] nonce = new byte[12];
            System.arraycopy(prefix, 0, nonce, 0, 8);
            if (index > 0xFFFFFFFFL) throw new IOException("Backup too large");
            nonce[8] = (byte) (index >>> 24); nonce[9] = (byte) (index >>> 16); nonce[10] = (byte) (index >>> 8); nonce[11] = (byte) index;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            c.updateAAD(new byte[]{(byte) (last ? 1 : 0)});
            return c;
        } catch (GeneralSecurityException e) {
            throw new IOException("Encryption is not available: " + e.getMessage());
        }
    }

    private static final class SealingStream extends FilterOutputStream {
        private final byte[] key, prefix;
        private final byte[] buf = new byte[CHUNK];
        private int len;
        private long index;
        private boolean closed;

        SealingStream(OutputStream out, byte[] key, byte[] prefix) { super(out); this.key = key; this.prefix = prefix; }

        @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

        @Override
        public void write(byte[] b, int off, int n) throws IOException {
            while (n > 0) {
                if (len == CHUNK) seal(false);   // a full chunk is written only once more data follows
                int k = Math.min(n, CHUNK - len);
                System.arraycopy(b, off, buf, len, k);
                len += k; off += k; n -= k;
            }
        }

        private void seal(boolean last) throws IOException {
            byte[] sealed;
            try {
                sealed = cipher(Cipher.ENCRYPT_MODE, key, prefix, index++, last).doFinal(buf, 0, len);
            } catch (GeneralSecurityException e) {
                throw new IOException(e.getMessage());
            }
            writeInt(out, sealed.length);
            out.write(sealed);
            len = 0;
        }

        @Override public void flush() throws IOException { out.flush(); }

        @Override
        public void close() throws IOException {
            if (closed) return;
            closed = true;
            seal(true);
            out.close();
        }
    }

    private static final class OpeningStream extends InputStream {
        private final DataInputStream in;
        private final byte[] key, prefix;
        private byte[] plain = new byte[0];
        private int pos;
        private long index;
        private boolean done;

        OpeningStream(DataInputStream in, byte[] key, byte[] prefix) { this.in = in; this.key = key; this.prefix = prefix; }

        private boolean fill() throws IOException {
            while (pos >= plain.length) {
                if (done) return false;
                int n;
                try { n = in.readInt(); } catch (EOFException e) { throw new BadPasswordException("The backup file is incomplete."); }
                if (n < 16 || n > CHUNK + 16) throw new BadPasswordException("The backup file is damaged.");
                byte[] sealed = new byte[n];
                try { in.readFully(sealed); } catch (EOFException e) { throw new BadPasswordException("The backup file is incomplete."); }
                // is it the last chunk? only the matching flag opens it
                byte[] p = open(sealed, false);
                if (p == null) { p = open(sealed, true); if (p != null) done = true; }
                if (p == null) throw new BadPasswordException(index == 0 ? "Wrong password." : "The backup file is damaged.");
                index++;
                plain = p;
                pos = 0;
            }
            return true;
        }

        private byte[] open(byte[] sealed, boolean last) throws IOException {
            try {
                return cipher(Cipher.DECRYPT_MODE, key, prefix, index, last).doFinal(sealed);
            } catch (GeneralSecurityException e) {
                return null;
            }
        }

        @Override public int read() throws IOException { return fill() ? plain[pos++] & 0xFF : -1; }

        @Override
        public int read(byte[] b, int off, int n) throws IOException {
            if (n == 0) return 0;
            if (!fill()) return -1;
            int k = Math.min(n, plain.length - pos);
            System.arraycopy(plain, pos, b, off, k);
            pos += k;
            return k;
        }

        @Override public void close() throws IOException { in.close(); }
    }

    // ------------------------------------------------------------------ key from password

    /** PBKDF2 with HMAC-SHA256 (RFC 8018). */
    static byte[] pbkdf2(char[] password, byte[] salt, int iterations, int length) throws IOException {
        try {
            byte[] pw = new String(password).getBytes("UTF-8");
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pw.length == 0 ? new byte[1] : pw, "HmacSHA256"));
            if (pw.length == 0) throw new IOException("Empty password");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int block = 1; out.size() < length; block++) {
                mac.update(salt);
                mac.update(new byte[]{(byte) (block >>> 24), (byte) (block >>> 16), (byte) (block >>> 8), (byte) block});
                byte[] u = mac.doFinal(), t = u.clone();
                for (int i = 1; i < iterations; i++) {
                    u = mac.doFinal(u);
                    for (int k = 0; k < t.length; k++) t[k] ^= u[k];
                }
                out.write(t);
            }
            byte[] r = new byte[length];
            System.arraycopy(out.toByteArray(), 0, r, 0, length);
            return r;
        } catch (GeneralSecurityException e) {
            throw new IOException("Encryption is not available: " + e.getMessage());
        }
    }

    private static void writeInt(OutputStream o, int v) throws IOException {
        o.write(v >>> 24); o.write(v >>> 16); o.write(v >>> 8); o.write(v);
    }
}
