package com.filmscan.app;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Copies photos picked in the gallery or shared in from other apps into a scan's workspace. */
final class PhotoImport {
    private PhotoImport() { }

    /** Largest file accepted (a 200 MP photo is about 60 MB). */
    static final long MAX_BYTES = 150L << 20;

    static String extension(String mime) {
        if (mime == null) return ".jpg";
        if (mime.contains("png")) return ".png";
        if (mime.contains("webp")) return ".webp";
        if (mime.contains("heic") || mime.contains("heif")) return ".heic";
        return ".jpg";
    }

    /**
     * True for a file:// address inside this app's own storage. Another app could otherwise "share" one
     * of our private files (another scan, the settings) into a new scan and get it shown or exported.
     */
    static boolean isOwnFile(Context c, Uri u) {
        if (!"file".equals(u.getScheme()) || u.getPath() == null) return false;
        try {
            String p = new File(u.getPath()).getCanonicalPath();
            String own = new File(c.getApplicationInfo().dataDir).getCanonicalPath();
            return p.equals(own) || p.startsWith(own + File.separator)
                    || p.startsWith(c.getFilesDir().getParentFile().getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * Copies the photo to {@code to}. Returns false if it cannot be opened; on any error, or when it is
     * larger than MAX_BYTES, nothing is left behind and an exception says why.
     */
    static boolean copy(ContentResolver cr, Uri from, File to) throws IOException {
        InputStream in = cr.openInputStream(from);
        if (in == null) return false;
        boolean copied = false;
        try {
            OutputStream out = new FileOutputStream(to);
            try {
                byte[] buf = new byte[1 << 16];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IOException("Image is too large");
                    out.write(buf, 0, n);
                }
                copied = true;
            } finally {
                out.close();
            }
        } finally {
            in.close();
            if (!copied) to.delete();
        }
        return true;
    }
}
