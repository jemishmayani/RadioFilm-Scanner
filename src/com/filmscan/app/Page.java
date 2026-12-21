package com.filmscan.app;

import com.filmscan.core.Filters;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;

/** One scanned page: the original capture plus every non-destructive edit. */
public final class Page {
    public String id;
    public String file;          // original image, never modified
    public int rawW, rawH;       // stored pixel size (before EXIF rotation)
    public int exif = 1;         // EXIF orientation
    public float focal;          // lens focal length in units of the photo's long side; 0 = unknown
    public float[] quad;         // normalized TL,TR,BR,BL in upright image; null = not set yet
    public boolean detected;     // edges were found automatically
    public int rot;              // extra quarter turns clockwise
    public int filter = Filters.ORIGINAL;
    public int bright, contrast, sharp;
    public int gridR = 1, gridC = 1;
    public int shape;            // standard film size for the crop (FilmSizes); 0 = automatic
    public ArrayList<float[]> redact = new ArrayList<float[]>(); // normalized l,t,r,b in final output
    public int version;

    public boolean swapsAxes() { return exif >= 5 && exif <= 8; }

    public int dispW() { return swapsAxes() ? rawH : rawW; }

    public int dispH() { return swapsAxes() ? rawW : rawH; }

    public boolean hasGrid() { return gridR > 1 || gridC > 1; }

    public Page copy() {
        Page p = new Page();
        p.id = id; p.file = file; p.rawW = rawW; p.rawH = rawH; p.exif = exif; p.focal = focal;
        p.quad = quad == null ? null : quad.clone();
        p.detected = detected; p.rot = rot; p.filter = filter;
        p.bright = bright; p.contrast = contrast; p.sharp = sharp;
        p.gridR = gridR; p.gridC = gridC; p.shape = shape;
        for (float[] r : redact) p.redact.add(r.clone());
        p.version = version;
        return p;
    }

    /** Turns the page a quarter turn clockwise, keeping anonymised areas and the split grid on the same content. */
    public void turn() {
        rot = (rot + 1) & 3;
        // (x,y) -> (1-y, x)
        for (float[] r : redact) {
            float l = r[0], t = r[1], rr = r[2], b = r[3];
            r[0] = 1 - b; r[1] = l; r[2] = 1 - t; r[3] = rr;
        }
        int gr = gridR;
        gridR = gridC;
        gridC = gr;
    }

    /**
     * Sets a new crop and carries the anonymised areas through it, so they stay over the same part of the
     * photo. Returns how many areas the new crop leaves out entirely (those are removed).
     */
    public int recrop(float[] newQuad) {
        int dropped = 0;
        if (!redact.isEmpty()) {
            float[] oldQ = quad == null ? com.filmscan.core.Geom.fullQuad(1, 1) : quad;
            ArrayList<float[]> moved = new ArrayList<float[]>();
            for (float[] r : redact) {
                float[] m = com.filmscan.core.Redact.remap(r, oldQ, newQuad, rot);
                if (m != null) moved.add(m); else dropped++;
            }
            redact.clear();
            redact.addAll(moved);
        }
        quad = newQuad;
        return dropped;
    }

    /** Key for caches of rendered output; changes whenever an edit changes the result. */
    public String renderKey() { return id + ":" + version; }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id); o.put("file", file); o.put("rawW", rawW); o.put("rawH", rawH); o.put("exif", exif);
        if (focal > 0) o.put("focal", (double) focal);
        if (quad != null) o.put("quad", arr(quad));
        o.put("detected", detected); o.put("rot", rot); o.put("filter", filter);
        o.put("bright", bright); o.put("contrast", contrast); o.put("sharp", sharp);
        o.put("gridR", gridR); o.put("gridC", gridC); o.put("version", version);
        if (shape != 0) o.put("shape", shape);
        JSONArray rs = new JSONArray();
        for (float[] r : redact) rs.put(arr(r));
        o.put("redact", rs);
        return o;
    }

    public static Page fromJson(JSONObject o) throws JSONException {
        Page p = new Page();
        p.id = o.getString("id"); p.file = o.getString("file");
        p.rawW = o.getInt("rawW"); p.rawH = o.getInt("rawH"); p.exif = o.optInt("exif", 1);
        p.focal = (float) o.optDouble("focal", 0);
        if (!(p.focal > 0)) p.focal = 0;
        if (o.has("quad")) p.quad = floats(o.getJSONArray("quad"));
        p.detected = o.optBoolean("detected"); p.rot = o.optInt("rot"); p.filter = o.optInt("filter", Filters.ORIGINAL);
        p.bright = o.optInt("bright"); p.contrast = o.optInt("contrast"); p.sharp = o.optInt("sharp");
        p.gridR = Math.max(1, o.optInt("gridR", 1)); p.gridC = Math.max(1, o.optInt("gridC", 1));
        p.version = o.optInt("version");
        p.shape = o.optInt("shape", 0);
        JSONArray rs = o.optJSONArray("redact");
        if (rs != null) for (int i = 0; i < rs.length(); i++) p.redact.add(floats(rs.getJSONArray(i)));
        return p;
    }

    private static JSONArray arr(float[] v) throws JSONException {
        JSONArray a = new JSONArray();
        for (float f : v) a.put((double) f);
        return a;
    }

    private static float[] floats(JSONArray a) throws JSONException {
        float[] v = new float[a.length()];
        for (int i = 0; i < v.length; i++) v[i] = (float) a.getDouble(i);
        return v;
    }
}
