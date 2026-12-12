package com.filmscan.app;
import java.util.*;
public final class AutoDeleteTest {
    static int fails;
    static void check(boolean ok, String w) { System.out.println((ok ? "  ok   " : "  FAIL ") + w); if (!ok) fails++; }
    public static void main(String[] a) {
        long D = AutoDelete.DAY, now = 1_800_000_000_000L;
        long[] t = {now - 10 * D, now - 31 * D, now - 89 * D, now - 91 * D, now - 400 * D, 0, now + 5 * D, now - 30 * D + 1000, now - 200 * D};
        String[] ids = {"a", "b", "c", "d", "e", "f", "g", "h", "editing"};
        check(AutoDelete.expired(t, ids, now, 0, null).isEmpty(), "Never: nothing deleted");
        check(AutoDelete.expired(t, ids, now, 30, "editing").equals(Arrays.asList(1, 2, 3, 4)), "30 days: only scans older than 30 days (b c d e)");
        check(AutoDelete.expired(t, ids, now, 90, "editing").equals(Arrays.asList(3, 4)), "90 days: d e");
        check(AutoDelete.expired(t, ids, now, 90, null).equals(Arrays.asList(3, 4, 8)), "without an open scan, the 200-day one goes too");
        check(!AutoDelete.expired(t, ids, now, 30, "editing").contains(8), "the scan open for editing is never deleted");
        check(!AutoDelete.expired(t, ids, now, 30, null).contains(5), "a scan with no recorded time is kept");
        check(!AutoDelete.expired(t, ids, now, 30, null).contains(6), "a scan dated in the future (wrong clock) is kept");
        check(!AutoDelete.expired(t, ids, now, 30, null).contains(7), "a scan just under 30 days old is kept");
        check(AutoDelete.expired(t, ids, now, 365, null).equals(Arrays.asList(4)), "1 year: only the 400-day one");
        check(AutoDelete.expired(new long[0], new String[0], now, 30, null).isEmpty(), "no scans: nothing to do");
        check(AutoDelete.label(0).equals("Never") && AutoDelete.label(90).equals("After 90 days") && AutoDelete.label(365).equals("After 1 year"), "labels");
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED"); System.exit(fails == 0 ? 0 : 1);
    }
}
