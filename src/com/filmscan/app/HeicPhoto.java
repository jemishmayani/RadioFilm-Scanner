package com.filmscan.app;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import com.filmscan.core.ExifLite;
import com.filmscan.core.Heif;
import com.filmscan.core.YuvPhoto;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Opens HEIC photos on Android 7 to 8.1, which cannot do it by itself. The pictures inside a HEIC file
 * are HEVC (H.265) video frames, and every phone since Android 5 has to have a decoder for those, so the
 * app only takes the file apart (core/Heif) and hands the pieces to the phone. No library is added.
 */
final class HeicPhoto {
    private HeicPhoto() { }

    private static final String TAG = "FilmScan", HEVC = "video/hevc";
    private static final int JPEG_QUALITY = 95;
    /** The decoder is given up on when nothing has moved for this long. */
    private static final long STALLED_MS = 15000;

    /** True for a HEIC photo on an Android that does not support them (support came with Android 9). */
    static boolean needed(File photo) {
        return Build.VERSION.SDK_INT < 28 && Heif.isHeif(photo);
    }

    /** Writes the photo as a JPEG with the same size, turning, focal length and colour profile. */
    static void toJpeg(File heic, File jpeg) throws IOException {
        boolean done = false;
        try {
            RandomAccessFile in = new RandomAccessFile(heic, "r");
            YuvPhoto photo;
            Heif h;
            try {
                h = new Heif(in);
                photo = decode(h);
            } finally {
                in.close();
            }
            OutputStream out = new BufferedOutputStream(new FileOutputStream(jpeg), 1 << 16);
            try {
                YuvImage y = new YuvImage(photo.nv21, ImageFormat.NV21, photo.stride(), photo.rows(), null);
                if (!y.compressToJpeg(new Rect(0, 0, photo.stride(), photo.rows()), JPEG_QUALITY,
                        ExifLite.tagging(out, h.orientation, h.focal35, h.icc))) throw new IOException("JPEG not written");
            } finally {
                out.close();
            }
            done = true;
        } catch (OutOfMemoryError e) {
            throw new IOException("Not enough memory for this photo");
        } finally {
            if (!done) jpeg.delete();
        }
    }

    /**
     * For a photo restored from a backup made on a newer phone: if it is a HEIC this Android cannot open,
     * its contents become a JPEG. The file name stays, because the scan's pages refer to it, and Android
     * goes by the contents. A photo that cannot be read is left alone.
     */
    static void makeReadable(File photo) {
        if (!needed(photo)) return;
        File tmp = new File(photo.getPath() + ".tmp");
        try {
            toJpeg(photo, tmp);
            if (!tmp.renameTo(photo)) tmp.delete();
        } catch (IOException e) {
            Log.w(TAG, "HEIC in backup", e);
        }
    }

    private static YuvPhoto decode(Heif h) throws IOException {
        IOException last = null;
        for (String name : decoders(h.tileW, h.tileH)) {
            try {
                YuvPhoto photo = new YuvPhoto(h.cropX, h.cropY, h.cropW, h.cropH, h.matrix, h.fullRange);
                int from = 0;
                while (from < h.tiles.size()) {   // tiles with the same set-up go through the decoder together
                    int to = from + 1;
                    while (to < h.tiles.size() && Arrays.equals(h.tiles.get(to).config, h.tiles.get(from).config)) to++;
                    decode(name, h, from, to, photo);
                    from = to;
                }
                photo.fillEdges();
                Log.i(TAG, "HEIC " + h.width + " x " + h.height + " opened with " + name);
                return photo;
            } catch (IOException e) {
                last = e;
            } catch (RuntimeException e) {   // MediaCodec reports its errors this way
                last = new IOException(e.toString());
            }
            Log.w(TAG, name + ": " + last);
        }
        throw last != null ? last : new IOException("No HEVC decoder for " + h.tileW + " x " + h.tileH);
    }

    /**
     * The phone's HEVC decoders for this picture size. Android's own software decoder comes first: it is
     * the same on every phone and quick enough for one photo. The chip's decoder is needed for photos
     * stored as one large picture, which the software one may refuse.
     */
    private static List<String> decoders(int w, int h) {
        List<String> own = new ArrayList<String>(), chip = new ArrayList<String>();
        for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (i.isEncoder() || !Arrays.asList(i.getSupportedTypes()).contains(HEVC)) continue;
            try {
                MediaCodecInfo.VideoCapabilities v = i.getCapabilitiesForType(HEVC).getVideoCapabilities();
                // sizes are given in whole steps (often 2 or 8 pixels), so an odd-sized photo is checked rounded up
                int a = Math.max(2, v.getWidthAlignment()), b = Math.max(2, v.getHeightAlignment());
                if (!v.isSizeSupported((w + a - 1) / a * a, (h + b - 1) / b * b)) continue;
            } catch (RuntimeException e) {
                continue;
            }
            String n = i.getName();
            (n.startsWith("OMX.google.") || n.startsWith("c2.android.") ? own : chip).add(n);
        }
        own.addAll(chip);
        return own;
    }

    private static void decode(String name, Heif h, int from, int to, YuvPhoto photo) throws IOException {
        MediaFormat f = MediaFormat.createVideoFormat(HEVC, h.tileW, h.tileH);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(h.tiles.get(from).config));
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, h.largestTile());
        MediaCodec c = MediaCodec.createByCodecName(name);
        try {
            c.configure(f, null, null, 0);
            c.start();
            boolean[] got = new boolean[to - from];
            int next = from, left = to - from;
            boolean ended = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long moved = System.nanoTime();
            while (left > 0) {
                boolean busy = false;
                if (!ended) {
                    int i = c.dequeueInputBuffer(0);
                    if (i >= 0) {
                        busy = true;
                        if (next < to) {
                            byte[] d = h.read(next);
                            ByteBuffer b = c.getInputBuffer(i);
                            b.clear();
                            if (d.length > b.remaining()) throw new IOException("Decoder buffer too small");
                            b.put(d);
                            c.queueInputBuffer(i, 0, d.length, time(next - from), 0);
                            next++;
                        } else {
                            c.queueInputBuffer(i, 0, 0, time(to - from), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            ended = true;
                        }
                    }
                }
                int o = c.dequeueOutputBuffer(info, busy ? 0 : 10000);
                if (o >= 0) {
                    busy = true;
                    if (info.size > 0) {
                        int n = tile(info.presentationTimeUs);
                        if (n < 0 || n >= got.length || got[n]) throw new IOException("Decoder mixed up the tiles");
                        place(c.getOutputImage(o), h, from + n, photo);
                        got[n] = true;
                        left--;
                    }
                    c.releaseOutputBuffer(o, false);
                    if (left > 0 && (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0)
                        throw new IOException(left + " tiles were not decoded");
                }
                long now = System.nanoTime();
                if (busy) moved = now;
                else if (now - moved > STALLED_MS * 1000000) throw new IOException("Decoder stopped");
            }
        } finally {
            try { c.stop(); } catch (RuntimeException ignored) { }
            c.release();
        }
    }

    private static long time(int tile) { return (tile + 1) * 40000L; }

    private static int tile(long time) { return time % 40000 == 0 ? (int) (time / 40000) - 1 : -1; }

    private static void place(Image im, Heif h, int index, YuvPhoto photo) throws IOException {
        if (im == null || im.getFormat() != ImageFormat.YUV_420_888) throw new IOException("Decoder output cannot be read");
        try {
            Rect r = im.getCropRect();
            if (r.width() < h.tileW || r.height() < h.tileH)
                throw new IOException("Decoded " + r.width() + " x " + r.height() + " instead of " + h.tileW + " x " + h.tileH);
            Image.Plane[] p = im.getPlanes();
            photo.put(index % h.cols * h.tileW, index / h.cols * h.tileH, h.tileW, h.tileH,
                    from(p[0], r.left, r.top), p[0].getRowStride(), p[0].getPixelStride(),
                    from(p[1], r.left / 2, r.top / 2), from(p[2], r.left / 2, r.top / 2),
                    p[1].getRowStride(), p[1].getPixelStride());
        } finally {
            im.close();
        }
    }

    private static ByteBuffer from(Image.Plane p, int x, int y) {
        ByteBuffer b = p.getBuffer().duplicate();
        b.position(b.position() + y * p.getRowStride() + x * p.getPixelStride());
        return b;
    }
}
