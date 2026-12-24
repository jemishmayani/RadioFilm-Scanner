package com.filmscan.core;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the structure of a HEIC photo (ISO/IEC 23008-12), for phones whose Android cannot open one:
 * where the picture's compressed pieces are, how they are laid out, and which way up the photo is.
 *
 * A HEIC photo is one or more HEVC still frames in a box file. Phone cameras store a grid of small
 * tiles (512 x 512 on an iPhone) that any HEVC video decoder can handle one after the other. This class
 * only takes the file apart; the pieces are decoded by the phone (see app/HeicPhoto).
 * Every size in the file is checked, because photos come from anywhere.
 */
public final class Heif {
    /** The file is a valid photo of a kind that is not supported here; the message says what kind. */
    public static final class Unsupported extends IOException {
        public Unsupported(String m) { super(m); }
    }

    private static final int MAX_META = 32 << 20, MAX_TILE = 64 << 20, MAX_TILES = 4096;
    /** Largest photo accepted, in pixels, and largest side (the limit of a JPEG file). */
    private static final long MAX_PIXELS = 220_000_000L;
    private static final int MAX_SIDE = 65500;

    /** One compressed picture, to be decoded by an HEVC decoder. */
    public static final class Tile {
        public int width, height;
        /** Decoder set-up data: parameter sets, each with a 00 00 00 01 start code. */
        public byte[] config;
        int lengthSize;
        int itemId;
    }

    /** Size of the picture as stored: before the crop below and before the photo is turned upright. */
    public int width, height;
    /** The part of the stored picture that is the photo. Left and top are always even. */
    public int cropX, cropY, cropW, cropH;
    /** Which way up the photo is, as an EXIF orientation (1 to 8). */
    public int orientation = 1;
    public int cols = 1, rows = 1, tileW, tileH;
    /** Row by row, from the top left. */
    public final List<Tile> tiles = new ArrayList<Tile>();
    /** How brightness and colour are coded: 1 = BT.709, 5 or 6 = BT.601, 9 = BT.2020, 2 = not given. */
    public int matrix = 2;
    public boolean fullRange;
    /** Colour profile stored with the photo, or null. */
    public byte[] icc;
    /** Focal length in 35 mm terms from the photo's EXIF, or 0. */
    public int focal35;

    private final RandomAccessFile f;
    private final long fileLen;

    // ------------------------------------------------------------------ recognising

    /** True if the file starts like a HEIC/HEIF photo, whatever its name or stated type is. */
    public static boolean isHeif(File file) {
        try {
            RandomAccessFile r = new RandomAccessFile(file, "r");
            try {
                byte[] b = new byte[(int) Math.min(256, r.length())];
                r.readFully(b);
                return isHeif(b);
            } finally {
                r.close();
            }
        } catch (IOException e) {
            return false;
        }
    }

    static boolean isHeif(byte[] b) {
        if (b.length < 16 || !"ftyp".equals(type(b, 4))) return false;
        if (type(b, 8).startsWith("avi")) return false;   // AVIF: the same kind of box file with another coding inside
        long size = u32(b, 0);
        int end = (int) Math.min(b.length, Math.max(16, size));
        for (int i = 8; i + 4 <= end; i += 4) {
            if (i == 12) continue;   // minor version, not a brand
            String t = type(b, i);
            if ("heic".equals(t) || "heix".equals(t) || "heim".equals(t) || "heis".equals(t) || "mif1".equals(t)
                    || "hevc".equals(t) || "msf1".equals(t)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ opening

    private static final class Item {
        String type = "";
        int method;
        List<long[]> extents = new ArrayList<long[]>();   // offset, length
        List<Integer> props = new ArrayList<Integer>();    // indexes into the property list
        int[] from = new int[0];                           // pictures this one is made of
    }

    private static final class Box {
        String type;
        int start, end;   // payload
    }

    private byte[] meta;
    private final List<Box> properties = new ArrayList<Box>();
    private final Map<Integer, Item> items = new HashMap<Integer, Item>();
    private int idatStart = -1, idatEnd = -1;

    /** Reads the photo's structure. The file must stay open while tiles are read. */
    public Heif(RandomAccessFile file) throws IOException {
        f = file;
        fileLen = file.length();
        try {
            parse();
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("Damaged HEIC file");
        } catch (NegativeArraySizeException e) {
            throw new IOException("Damaged HEIC file");
        }
        meta = null;
    }

    private void parse() throws IOException {
        long pos = 0;
        byte[] h = new byte[16];
        while (pos + 8 <= fileLen && meta == null) {
            readAt(pos, h, 0, (int) Math.min(16, fileLen - pos));
            long size = u32(h, 0);
            int head = 8;
            if (size == 1) { size = u64(h, 8); head = 16; }
            else if (size == 0) size = fileLen - pos;
            if (size < head || size > fileLen - pos) throw new IOException("Damaged HEIC file");
            if ("meta".equals(type(h, 4))) {
                if (size - head > MAX_META) throw new IOException("Damaged HEIC file");
                meta = new byte[(int) size - head];
                readAt(pos + head, meta, 0, meta.length);
            }
            pos += size;
        }
        if (meta == null) throw new Unsupported("no still photo in the file");

        int primary = -1;
        for (Box b : boxes(4, meta.length)) {
            if ("pitm".equals(b.type)) {
                primary = meta[b.start] == 0 ? u16(meta, b.start + 4) : id32(b.start + 4);
            } else if ("iinf".equals(b.type)) {
                readItemTypes(b);
            } else if ("iloc".equals(b.type)) {
                readLocations(b);
            } else if ("iref".equals(b.type)) {
                readReferences(b);
            } else if ("iprp".equals(b.type)) {
                for (Box c : boxes(b.start, b.end)) {
                    if ("ipco".equals(c.type)) properties.addAll(boxes(c.start, c.end));
                    else if ("ipma".equals(c.type)) readAssociations(c);
                }
            } else if ("idat".equals(b.type)) {
                idatStart = b.start; idatEnd = b.end;
            }
        }
        Item main = items.get(primary);
        if (main == null) throw new IOException("Damaged HEIC file");
        readPicture(main, primary);
        readExif(primary);
    }

    private List<Box> boxes(int start, int end) throws IOException {
        List<Box> l = new ArrayList<Box>();
        int p = start;
        while (p + 8 <= end) {
            long size = u32(meta, p);
            int head = 8;
            if (size == 1) { size = u64(meta, p + 8); head = 16; }
            else if (size == 0) size = end - p;
            if (size < head || size > end - p) throw new IOException("Damaged HEIC file");
            Box b = new Box();
            b.type = type(meta, p + 4);
            b.start = p + head;
            b.end = p + (int) size;
            l.add(b);
            p = b.end;
        }
        return l;
    }

    private Item item(int id) {
        Item i = items.get(id);
        if (i == null) items.put(id, i = new Item());
        return i;
    }

    private void readItemTypes(Box b) throws IOException {
        int skip = meta[b.start] == 0 ? 6 : 8;
        for (Box e : boxes(b.start + skip, b.end)) {
            if (!"infe".equals(e.type)) continue;
            int v = meta[e.start];
            if (v < 2) continue;   // older kinds of entry have no item type
            int id = v == 2 ? u16(meta, e.start + 4) : id32(e.start + 4);
            item(id).type = type(meta, e.start + (v == 2 ? 8 : 10));
        }
    }

    private void readLocations(Box b) throws IOException {
        int v = meta[b.start], p = b.start + 4;
        if (v < 0 || v > 2) throw new Unsupported("newer kind of HEIC file");
        int offSize = (meta[p] >> 4) & 15, lenSize = meta[p] & 15, baseSize = (meta[p + 1] >> 4) & 15;
        int idxSize = v == 0 ? 0 : meta[p + 1] & 15;
        p += 2;
        int count = v < 2 ? u16(meta, p) : id32(p);
        p += v < 2 ? 2 : 4;
        for (int i = 0; i < count; i++) {
            Item it = item(v < 2 ? u16(meta, p) : id32(p));
            p += v < 2 ? 2 : 4;
            if (v > 0) { it.method = u16(meta, p) & 15; p += 2; }
            p += 2;   // which file the data is in; checked by the offsets
            long base = num(p, baseSize);
            p += baseSize;
            int n = u16(meta, p);
            p += 2;
            it.extents.clear();
            for (int j = 0; j < n; j++) {
                p += idxSize;
                long off = num(p, offSize);
                p += offSize;
                long len = num(p, lenSize);
                p += lenSize;
                it.extents.add(new long[]{base + off, len});
                if (p > b.end) throw new IOException("Damaged HEIC file");
            }
        }
    }

    private final Map<Integer, List<Integer>> describes = new HashMap<Integer, List<Integer>>();

    private void readReferences(Box b) throws IOException {
        int v = meta[b.start], w = v == 0 ? 2 : 4;
        for (Box r : boxes(b.start + 4, b.end)) {
            int p = r.start;
            int from = w == 2 ? u16(meta, p) : id32(p);
            p += w;
            int n = u16(meta, p);
            p += 2;
            if (p + (long) n * w > r.end) throw new IOException("Damaged HEIC file");
            int[] to = new int[n];
            for (int i = 0; i < n; i++, p += w) to[i] = w == 2 ? u16(meta, p) : id32(p);
            if ("dimg".equals(r.type)) item(from).from = to;
            else if ("cdsc".equals(r.type)) {
                List<Integer> l = new ArrayList<Integer>();
                for (int t : to) l.add(t);
                describes.put(from, l);
            }
        }
    }

    private void readAssociations(Box b) throws IOException {
        int v = meta[b.start];
        boolean wide = (meta[b.start + 3] & 1) != 0;
        int p = b.start + 4;
        int count = id32(p);
        p += 4;
        for (int i = 0; i < count; i++) {
            Item it = item(v < 1 ? u16(meta, p) : id32(p));
            p += v < 1 ? 2 : 4;
            int n = meta[p++] & 255;
            for (int j = 0; j < n; j++) {
                int k = wide ? u16(meta, p) & 0x7fff : meta[p] & 0x7f;
                p += wide ? 2 : 1;
                if (k > 0) it.props.add(k - 1);
            }
            if (p > b.end) throw new IOException("Damaged HEIC file");
        }
    }

    // ------------------------------------------------------------------ the picture

    private void readPicture(Item it, int id) throws IOException {
        List<Item> outer = new ArrayList<Item>();
        for (int hops = 0; "iden".equals(it.type) && it.from.length == 1; hops++) {   // "the same as that picture, but turned"
            if (hops == 4) throw new IOException("Damaged HEIC file");
            outer.add(0, it);
            id = it.from[0];
            it = items.get(id);
            if (it == null) throw new IOException("Damaged HEIC file");
        }
        Tile first;
        if ("grid".equals(it.type)) {
            byte[] g = data(it, 64);
            if (g.length < 8) throw new IOException("Damaged HEIC file");
            rows = (g[2] & 255) + 1;
            cols = (g[3] & 255) + 1;
            boolean big = (g[1] & 1) != 0;
            width = big ? toInt(u32(g, 4)) : u16(g, 4);
            height = big ? toInt(u32(g, 8)) : u16(g, 6);
            if (rows * cols > MAX_TILES || it.from.length != rows * cols) throw new IOException("Damaged HEIC file");
            for (int t : it.from) tiles.add(tile(t));
            first = tiles.get(0);
            tileW = first.width; tileH = first.height;
            for (Tile t : tiles) if (t.width != tileW || t.height != tileH) throw new Unsupported("tiles of different sizes");
            if ((long) tileW * cols < width || (long) tileH * rows < height) throw new IOException("Damaged HEIC file");
            // colour is stored at half size, so an odd tile could not be placed exactly
            if ((cols > 1 && (tileW & 1) != 0) || (rows > 1 && (tileH & 1) != 0)) throw new Unsupported("tiles of an odd size");
        } else {
            first = tile(id);
            tiles.add(first);
            width = tileW = first.width;
            height = tileH = first.height;
        }
        if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS)
            throw new Unsupported("photo size " + width + " x " + height);
        cropW = width; cropH = height;

        readColour(it, items.get(first.itemId));
        applyTransforms(it);
        for (Item o : outer) applyTransforms(o);
    }

    private Tile tile(int id) throws IOException {
        Item it = items.get(id);
        if (it == null) throw new IOException("Damaged HEIC file");
        if (!"hvc1".equals(it.type)) throw new Unsupported("coded as " + it.type.trim());
        Tile t = new Tile();
        t.itemId = id;
        for (int k : it.props) {
            Box p = property(k);
            if ("ispe".equals(p.type)) {
                t.width = toInt(u32(meta, p.start + 4));
                t.height = toInt(u32(meta, p.start + 8));
            } else if ("hvcC".equals(p.type)) {
                readConfig(t, p);
            }
        }
        if (t.config == null || t.width < 1 || t.height < 1) throw new IOException("Damaged HEIC file");
        return t;
    }

    private void readConfig(Tile t, Box p) throws IOException {
        int s = p.start;
        int chroma = meta[s + 16] & 3, depth = 8 + Math.max(meta[s + 17] & 7, meta[s + 18] & 7);
        if (depth != 8) throw new Unsupported(depth + "-bit colour");
        if (chroma != 1) throw new Unsupported("unusual colour detail");
        t.lengthSize = (meta[s + 21] & 3) + 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int arrays = meta[s + 22] & 255, q = s + 23;
        for (int i = 0; i < arrays; i++) {
            int kind = meta[q] & 63, n = u16(meta, q + 1);
            q += 3;
            for (int j = 0; j < n; j++) {
                int len = u16(meta, q);
                q += 2;
                if (len > p.end - q) throw new IOException("Damaged HEIC file");
                if (kind >= 32 && kind <= 34) {   // VPS, SPS, PPS
                    out.write(0); out.write(0); out.write(0); out.write(1);
                    out.write(meta, q, len);
                }
                if (kind == 33 && sps == null) sps = HevcSps.parse(Arrays.copyOfRange(meta, q, q + len));
                q += len;
            }
        }
        t.config = out.toByteArray();
        if (t.config.length == 0) throw new Unsupported("no decoder set-up data");
    }

    private HevcSps sps;

    private void readColour(Item main, Item tile) throws IOException {
        // the file's own statement counts most; then what the video data says; else the video default
        if (sps != null && sps.hasColour) { matrix = sps.matrix; fullRange = sps.fullRange; }
        for (Item it : new Item[]{tile, main}) {
            if (it == null) continue;
            for (int k : it.props) {
                Box p = property(k);
                if (!"colr".equals(p.type)) continue;
                String kind = type(meta, p.start);
                if ("nclx".equals(kind)) {
                    matrix = u16(meta, p.start + 8);
                    fullRange = (meta[p.start + 10] & 0x80) != 0;
                } else if ("prof".equals(kind) || "rICC".equals(kind)) {
                    icc = Arrays.copyOfRange(meta, p.start + 4, p.end);
                }
            }
        }
        if (matrix == 0) throw new Unsupported("RGB coding");
    }

    /** Crop, turn and mirror, in the order the file lists them. */
    private void applyTransforms(Item it) throws IOException {
        for (int k : it.props) {
            Box p = property(k);
            if ("irot".equals(p.type)) {
                for (int n = meta[p.start] & 3; n > 0; n--) orientation = TURN_LEFT[orientation];
            } else if ("imir".equals(p.type)) {
                orientation = (meta[p.start] & 1) == 0 ? FLIP_DOWN[orientation] : FLIP_ACROSS[orientation];
            } else if ("clap".equals(p.type) && orientation == 1) {
                crop(p);
            }
        }
    }

    // What a further quarter turn to the left, or a flip, makes of each EXIF orientation (index 1 to 8).
    static final int[] TURN_LEFT = {0, 8, 5, 6, 7, 4, 1, 2, 3};
    static final int[] FLIP_ACROSS = {0, 2, 1, 4, 3, 6, 5, 8, 7};
    static final int[] FLIP_DOWN = {0, 4, 3, 2, 1, 8, 7, 6, 5};

    private void crop(Box p) {
        double[] v = new double[4];   // width, height, and the centre's offset from the picture's centre
        for (int i = 0; i < 4; i++) {
            long n = i < 2 ? u32(meta, p.start + 8 * i) : (int) u32(meta, p.start + 8 * i);
            long d = u32(meta, p.start + 8 * i + 4);
            if (d == 0) return;
            v[i] = n / (double) d;
        }
        int w = (int) Math.round(v[0]), h = (int) Math.round(v[1]);
        int x = (int) Math.round(cropX + v[2] + (cropW - v[0]) / 2) & ~1;
        int y = (int) Math.round(cropY + v[3] + (cropH - v[1]) / 2) & ~1;
        if (w < 1 || h < 1 || x < cropX || y < cropY || x + (long) w > cropX + cropW || y + (long) h > cropY + cropH) return;
        cropX = x; cropY = y; cropW = w; cropH = h;
    }

    private Box property(int k) throws IOException {
        if (k >= properties.size()) throw new IOException("Damaged HEIC file");
        return properties.get(k);
    }

    // ------------------------------------------------------------------ data

    /** The compressed picture of a tile, with start codes, as an HEVC decoder takes it. */
    public byte[] read(int index) throws IOException {
        Tile t = tiles.get(index);
        byte[] d = data(items.get(t.itemId), MAX_TILE);
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length + 64);
        int p = 0;
        while (p + t.lengthSize <= d.length) {
            long n = 0;
            for (int i = 0; i < t.lengthSize; i++) n = n << 8 | (d[p++] & 255);
            if (n > d.length - p) throw new IOException("Damaged HEIC file");
            if (n == 0) continue;
            out.write(0); out.write(0); out.write(0); out.write(1);
            out.write(d, p, (int) n);
            p += (int) n;
        }
        if (out.size() == 0) throw new IOException("Damaged HEIC file");
        return out.toByteArray();
    }

    /** Upper limit of what read() returns for any tile, for the decoder's input buffer. */
    public int largestTile() {
        long max = 0;
        for (Tile t : tiles) {
            long n = 0;
            for (long[] e : items.get(t.itemId).extents) n += e[1];
            max = Math.max(max, n);
        }
        return (int) Math.min(MAX_TILE, max * 2 + 4096);
    }

    private byte[] idat;

    private byte[] data(Item it, int max) throws IOException {
        if (it.method > 1) throw new Unsupported("data stored in an unusual way");
        if (it.method == 1 && idat == null) {
            if (idatStart < 0) throw new IOException("Damaged HEIC file");
            idat = Arrays.copyOfRange(meta, idatStart, idatEnd);
        }
        long limit = it.method == 1 ? idat.length : fileLen, total = 0;
        for (long[] e : it.extents) {
            long len = e[1] == 0 && it.extents.size() == 1 ? limit - e[0] : e[1];   // 0 = to the end
            if (e[0] < 0 || len < 0 || e[0] > limit || len > limit - e[0]) throw new IOException("Damaged HEIC file");
            total += len;
            if (total > max) throw new IOException("Damaged HEIC file");
        }
        byte[] b = new byte[(int) total];
        int p = 0;
        for (long[] e : it.extents) {
            int len = (int) (e[1] == 0 && it.extents.size() == 1 ? limit - e[0] : e[1]);
            if (it.method == 1) System.arraycopy(idat, (int) e[0], b, p, len);
            else readAt(e[0], b, p, len);
            p += len;
        }
        return b;
    }

    private void readExif(int primary) {
        for (Map.Entry<Integer, Item> e : items.entrySet()) {
            if (!"Exif".equals(e.getValue().type)) continue;
            List<Integer> of = describes.get(e.getKey());
            if (of != null && !of.contains(primary)) continue;
            try {
                byte[] d = data(e.getValue(), 4 << 20);
                long skip = u32(d, 0);
                if (skip > d.length - 12) continue;
                int f35 = ExifLite.focal35(d, 4 + (int) skip);
                if (f35 > 0) focal35 = f35;
            } catch (IOException ignored) {   // the photo opens without it
            } catch (IndexOutOfBoundsException ignored) { }
        }
    }

    private void readAt(long pos, byte[] b, int off, int len) throws IOException {
        if (pos < 0 || len < 0 || pos + len > fileLen) throw new EOFException("Damaged HEIC file");
        f.seek(pos);
        f.readFully(b, off, len);
    }

    // ------------------------------------------------------------------ numbers

    private int id32(int p) throws IOException { return toInt(u32(meta, p)); }

    private static int toInt(long v) throws IOException {
        if (v < 0 || v > Integer.MAX_VALUE) throw new IOException("Damaged HEIC file");
        return (int) v;
    }

    private long num(int p, int size) throws IOException {
        if (size == 0) return 0;
        if (size == 4) return u32(meta, p);
        if (size == 8) return u64(meta, p);
        throw new IOException("Damaged HEIC file");
    }

    static int u16(byte[] b, int p) { return (b[p] & 255) << 8 | (b[p + 1] & 255); }

    static long u32(byte[] b, int p) { return (long) u16(b, p) << 16 | u16(b, p + 2); }

    private static long u64(byte[] b, int p) throws IOException {
        long v = u32(b, p) << 32 | u32(b, p + 4);
        if (v < 0) throw new IOException("Damaged HEIC file");
        return v;
    }

    private static String type(byte[] b, int p) {
        char[] c = new char[4];
        for (int i = 0; i < 4; i++) c[i] = (char) (b[p + i] & 255);
        return new String(c);
    }
}
