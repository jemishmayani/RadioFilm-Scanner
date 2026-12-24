package com.filmscan.app;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.util.Log;
import com.filmscan.core.Heif;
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

    /**
     * Copies a photo into {@code target} and works out its size, turning and crop. On Android 7 to 8.1,
     * which cannot be relied on for HEIC, such a photo is turned into a JPEG on the way in. Returns null if
     * the file is not a photo; throws CannotOpenHeic when it is a HEIC photo that could not be read.
     */
    static Page load(Context c, Session target, Uri from) throws IOException {
        ContentResolver cr = c.getContentResolver();
        if (isOwnFile(c, from)) return null;
        File f = target.newImageFile(extension(cr.getType(from)));
        if (!copy(cr, from, f)) return null;
        Page p = new Page();
        p.id = Session.newId();
        p.file = f.getPath();
        p.filter = com.filmscan.core.Filters.ORIGINAL;
        boolean keep = false;
        try {
            // Android 8.1 opens some HEIC photos and not others, so before 9 the app always does it itself
            boolean own = HeicPhoto.needed(f);
            if (own || !Imaging.probe(p)) {
                if (!Heif.isHeif(f)) return null;
                File jpeg = target.newImageFile(".jpg");
                try {
                    HeicPhoto.toJpeg(f, jpeg);
                    f.delete();
                    f = jpeg;
                    p.file = f.getPath();
                } catch (IOException e) {
                    Log.w("FilmScan", "HEIC import", e);
                }
                if (!Imaging.probe(p)) throw new CannotOpenHeic();
            }
            Imaging.autoCrop(p);
            keep = true;
            return p;
        } finally {
            if (!keep) f.delete();
        }
    }

    /** A HEIC photo of a kind this phone cannot decode. */
    static final class CannotOpenHeic extends IOException { }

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
