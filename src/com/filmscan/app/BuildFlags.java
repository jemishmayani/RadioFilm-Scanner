package com.filmscan.app;

/**
 * Values that differ between the GitHub and the Google Play builds. build.sh --play compiles a copy of
 * this file with the donation link removed (Play does not allow links to outside payments) and checks
 * that the finished app no longer contains it.
 */
final class BuildFlags {
    private BuildFlags() { }

    /** Donation page shown in About > Support; null hides it. */
    static final String DONATE_URL = "https://buymeacoffee.com/jemishmayani";
    /** The line shown under it. */
    static final String DONATE_LABEL = "Support development: buymeacoffee.com/jemishmayani";
}
