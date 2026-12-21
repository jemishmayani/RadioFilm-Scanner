package com.filmscan.core;

/**
 * Standard film and paper sizes a crop can be set to. When the photo has no lens information (for
 * example an image forwarded through a messaging app, which strips it) or was already cropped, the
 * shape worked out from the corners can be a little off; choosing the film's real size fixes it.
 */
public final class FilmSizes {
    private FilmSizes() { }

    public static final int AUTO = 0;

    public static final String[] NAMES = {
            "Automatic (from the photo)",
            "14 × 17 in", "35 × 43 cm", "14 × 14 in", "11 × 14 in", "10 × 12 in",
            "24 × 30 cm", "8 × 10 in", "18 × 24 cm", "A4 paper", "US Letter paper",
    };

    /** Long side / short side for each entry; 0 = automatic. */
    static final double[] RATIOS = {
            0,
            17 / 14.0, 43 / 35.0, 1, 14 / 11.0, 12 / 10.0,
            30 / 24.0, 10 / 8.0, 24 / 18.0, Math.sqrt(2), 11 / 8.5,
    };

    public static int count() { return NAMES.length; }

    /** Long/short ratio for a size, or 0 for automatic (also for unknown values from newer versions). */
    public static double ratio(int size) {
        return size > 0 && size < RATIOS.length ? RATIOS[size] : 0;
    }

    public static String name(int size) {
        return size > 0 && size < NAMES.length ? NAMES[size] : NAMES[0];
    }
}
