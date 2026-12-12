package com.filmscan.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Which saved scans are old enough to delete automatically. Plain Java, tested on the desktop.
 *
 * A scan's age is counted from when it was last saved (re-saving an edited scan renews it).
 * Never deleted: the scan open for editing, scans with no recorded time, and scans dated in the
 * future (a wrong phone clock must never cause a deletion).
 */
final class AutoDelete {
    static final long DAY = 24L * 60 * 60 * 1000;
    /** The choices offered in Settings, in days; 0 means never. */
    static final int[] CHOICES = {0, 30, 90, 180, 365};

    private AutoDelete() { }

    static List<Integer> expired(long[] times, String[] ids, long now, int days, String keepId) {
        List<Integer> out = new ArrayList<Integer>();
        if (days <= 0 || times == null) return out;
        long cutoff = now - days * DAY;
        for (int i = 0; i < times.length; i++) {
            long t = times[i];
            if (t <= 0 || t > now) continue;                                  // unknown or future: keep
            if (keepId != null && ids != null && keepId.equals(ids[i])) continue;   // being edited: keep
            if (t < cutoff) out.add(i);
        }
        return out;
    }

    static String label(int days) {
        if (days <= 0) return "Never";
        if (days == 365) return "After 1 year";
        return "After " + days + " days";
    }
}
