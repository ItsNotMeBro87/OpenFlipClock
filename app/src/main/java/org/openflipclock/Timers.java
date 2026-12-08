package org.openflipclock;

import android.content.Context;

/** Pomodoro + Flowmodoro logic. State lives in prefs as timestamps, so nothing runs in the background. */
final class Timers {
    static final int[][] PRE = {{25, 5}, {50, 10}, {90, 20}};
    static final int[] DEN = {3, 5, 8};

    static int focusMin(Context c) { int p = Prefs.i(c, "tm_preset", 0); return p < 3 ? PRE[p][0] : Prefs.i(c, "tm_focus", 25); }
    static int breakMin(Context c) { int p = Prefs.i(c, "tm_preset", 0); return p < 3 ? PRE[p][1] : Prefs.i(c, "tm_break", 5); }

    // ---------------- today's focus total ----------------
    static int dayNum() {
        long n = System.currentTimeMillis();
        return (int) ((n + java.util.TimeZone.getDefault().getOffset(n)) / 86400000L);
    }
    static long todayMs(Context c) { return Prefs.i(c, "tm_day", -1) == dayNum() ? Prefs.l(c, "tm_today", 0) : 0; }
    static void addToday(Context c, long ms) {
        if (ms <= 0) return;
        long t = todayMs(c) + ms;
        Prefs.put(c, "tm_day", dayNum());
        Prefs.put(c, "tm_today", t);
    }

    static boolean pLong(Context c) { return Prefs.b(c, "tm_plong", false); }

    // ---------------- Pomodoro: state 0 idle, 1 focus, 2 break ----------------
    static int pState(Context c) { return Prefs.i(c, "tm_pstate", 0); }
    static boolean pPaused(Context c) { return Prefs.b(c, "tm_ppaused", false); }

    static long pRemaining(Context c, long now) {
        if (pState(c) == 0) return focusMin(c) * 60000L;
        if (pPaused(c)) return Prefs.l(c, "tm_prem", 0);
        return Prefs.l(c, "tm_pend", 0) - now;
    }

    static void pStartPause(Context c, long now) {
        if (pState(c) == 0) {
            Prefs.put(c, "tm_pstate", 1);
            Prefs.put(c, "tm_pend", now + focusMin(c) * 60000L);
            Prefs.put(c, "tm_ppaused", false);
        } else if (pPaused(c)) {
            Prefs.put(c, "tm_pend", now + Prefs.l(c, "tm_prem", 0));
            Prefs.put(c, "tm_ppaused", false);
        } else {
            Prefs.put(c, "tm_prem", Prefs.l(c, "tm_pend", now) - now);
            Prefs.put(c, "tm_ppaused", true);
        }
    }

    static void pSkip(Context c, long now) {
        int s = pState(c);
        if (s == 1) {
            addToday(c, focusMin(c) * 60000L - Math.max(0, pRemaining(c, now)));
            Prefs.put(c, "tm_pstate", 2);
            Prefs.put(c, "tm_plong", false);
            Prefs.put(c, "tm_pend", now + breakMin(c) * 60000L);
            Prefs.put(c, "tm_ppaused", false);
        } else if (s == 2) {
            Prefs.put(c, "tm_pstate", 0);
            Prefs.put(c, "tm_ppaused", false);
        }
    }

    static void pStop(Context c, long now) {
        if (pState(c) == 1) addToday(c, focusMin(c) * 60000L - Math.max(0, pRemaining(c, now)));
        Prefs.put(c, "tm_pstate", 0);
        Prefs.put(c, "tm_ppaused", false);
        Prefs.put(c, "tm_round", 0);
    }

    /** Moves focus -> break -> idle when a phase has run out. Returns true if something changed. */
    static boolean pAdvance(Context c, long now) {
        int s = pState(c);
        if (s == 0 || pPaused(c)) return false;
        long end = Prefs.l(c, "tm_pend", 0);
        if (now < end) return false;
        if (s == 1) {
            addToday(c, focusMin(c) * 60000L);
            int r = Prefs.i(c, "tm_round", 0) + 1;
            Prefs.put(c, "tm_round", r);
            boolean lng = Prefs.b(c, "tm_longon", true) && r % 4 == 0;
            Prefs.put(c, "tm_plong", lng);
            long be = end + (lng ? Prefs.i(c, "tm_longmin", 15) : breakMin(c)) * 60000L;
            if (now < be) { Prefs.put(c, "tm_pstate", 2); Prefs.put(c, "tm_pend", be); }
            else Prefs.put(c, "tm_pstate", 0);
        } else {
            Prefs.put(c, "tm_pstate", 0);
            if (Prefs.b(c, "tm_auto", false)) pStartPause(c, now);
        }
        return true;
    }

    // ---------------- Flowmodoro: state 0 idle, 1 flow, 2 break ----------------
    static int fState(Context c) { return Prefs.i(c, "tm_fstate", 0); }
    static long fElapsed(Context c, long now) { return now - Prefs.l(c, "tm_fstart", now); }
    static long fBreakRem(Context c, long now) { return Prefs.l(c, "tm_fend", now) - now; }

    /** Break length = flow time / ratio (1/3, 1/5 or 1/8), at least 1 minute. */
    static void fStartBreak(Context c, long now) {
        if (fState(c) == 1) {
            long flow = fElapsed(c, now);
            addToday(c, flow);
            Prefs.put(c, "tm_ftotal", Prefs.l(c, "tm_ftotal", 0) + flow);
            long bm = Math.max(60000L, flow / DEN[Math.min(2, Prefs.i(c, "tm_ratio", 1))]);
            Prefs.put(c, "tm_fend", now + bm);
            Prefs.put(c, "tm_fstate", 2);
        } else {
            Prefs.put(c, "tm_fstart", now);
            Prefs.put(c, "tm_fstate", 1);
        }
    }

    /** Ends the session and returns total flow time in ms. */
    static long fEnd(Context c, long now) {
        long running = fState(c) == 1 ? fElapsed(c, now) : 0;
        addToday(c, running);
        long total = Prefs.l(c, "tm_ftotal", 0) + running;
        Prefs.put(c, "tm_fstate", 0);
        Prefs.put(c, "tm_ftotal", 0L);
        return total;
    }

    // ---------------- Stopwatch: state 0 idle, 1 running, 2 paused ----------------
    private static String two(long v) { return v < 10 ? "0" + v : "" + v; }
    static String fmt(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? (s / 3600) + ":" + two(s % 3600 / 60) + ":" + two(s % 60) : two(s / 60) + ":" + two(s % 60);
    }
    static int swState(Context c) { return Prefs.i(c, "sw_state", 0); }
    static long swElapsed(Context c, long now) {
        long acc = Prefs.l(c, "sw_acc", 0);
        return swState(c) == 1 ? acc + (now - Prefs.l(c, "sw_start", now)) : acc;
    }
    static void swStartPause(Context c, long now) {
        if (swState(c) == 1) { Prefs.put(c, "sw_acc", swElapsed(c, now)); Prefs.put(c, "sw_state", 2); }
        else { Prefs.put(c, "sw_start", now); Prefs.put(c, "sw_state", 1); }
    }
    static void swLap(Context c, long now) {
        if (swState(c) == 0) return;
        String l = Prefs.s(c, "sw_laps", "");
        Prefs.put(c, "sw_laps", l + (l.isEmpty() ? "" : ",") + swElapsed(c, now));
    }
    static void swReset(Context c) {
        Prefs.put(c, "sw_state", 0);
        Prefs.put(c, "sw_acc", 0L);
        Prefs.put(c, "sw_laps", "");
    }
    static String lapLine(Context c) {
        String l = Prefs.s(c, "sw_laps", "");
        if (l.isEmpty()) return "";
        try {
            String[] p = l.split(",");
            int n = p.length;
            long last = Long.parseLong(p[n - 1]), prev = n > 1 ? Long.parseLong(p[n - 2]) : 0;
            return "Lap " + n + "  " + fmt(last) + "  (+" + fmt(last - prev) + ")";
        } catch (Exception e) { return ""; }
    }

    // ---------------- Timer: state 0 idle, 1 running, 2 paused, 3 done ----------------
    static int tmState(Context c) { return Prefs.i(c, "tm_tstate", 0); }
    static long tmSetSec(Context c) { return Prefs.l(c, "tm_tset", 300); }
    static long tmRemaining(Context c, long now) {
        int s = tmState(c);
        if (s == 1) return Prefs.l(c, "tm_tend", now) - now;
        if (s == 2) return Prefs.l(c, "tm_trem", 0);
        if (s == 3) return 0;
        return tmSetSec(c) * 1000L;
    }
    static void tmStartPause(Context c, long now) {
        int s = tmState(c);
        if (s == 1) { Prefs.put(c, "tm_trem", Prefs.l(c, "tm_tend", now) - now); Prefs.put(c, "tm_tstate", 2); }
        else if (s == 2) { Prefs.put(c, "tm_tend", now + Prefs.l(c, "tm_trem", 0)); Prefs.put(c, "tm_tstate", 1); }
        else { Prefs.put(c, "tm_tend", now + tmSetSec(c) * 1000L); Prefs.put(c, "tm_tstate", 1); }
    }
    static void tmReset(Context c) { Prefs.put(c, "tm_tstate", 0); }
    static boolean tmAdvance(Context c, long now) {
        if (tmState(c) == 1 && now >= Prefs.l(c, "tm_tend", 0)) { Prefs.put(c, "tm_tstate", 3); return true; }
        return false;
    }
    /** Slide on the tiles: minutes +-1, seconds +-5. */
    static void tmAdjust(Context c, boolean minutes, int dir) {
        long set = tmSetSec(c), m = set / 60, s = set % 60;
        if (minutes) m = Math.max(0, Math.min(99, m + dir)); else s = Math.max(0, Math.min(55, (s / 5) * 5 + dir * 5));
        Prefs.put(c, "tm_tset", Math.max(5L, m * 60 + s));
    }
}
