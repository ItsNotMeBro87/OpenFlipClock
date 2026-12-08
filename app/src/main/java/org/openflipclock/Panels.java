package org.openflipclock;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Builds the rows of each in-app sheet. Every sheet lives inside the clock screen (no separate pages). */
final class Panels {
    static final int K_GLOBAL = 0, K_CLOCK = 1, K_APPEARANCE = 2, K_PF = 3, K_SW = 4;
    static final String[] DATE_FMT = {"yyyy/MM/dd", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "d MMM yyyy", "EEE, d MMM"};

    interface Actions {
        void openWallhaven();
        void openSource(boolean pexels);
        void pickImage();
        void rebuild();
        void reset();
        void about();
        void screensaver();
    }

    static String title(int kind) {
        switch (kind) {
            case K_CLOCK: return "Flip clock";
            case K_APPEARANCE: return "Appearance";
            case K_PF: return "Pomodoro / Flowmodoro";
            case K_SW: return "Stopwatch / Timer";
            default: return "Settings";
        }
    }

    static void build(Context c, int kind, LinearLayout col, Actions a) {
        switch (kind) {
            case K_CLOCK: clock(c, col, a); break;
            case K_APPEARANCE: appearance(c, col, a); break;
            case K_PF: pf(c, col, a); break;
            case K_SW: sw(c, col, a); break;
            default: global(c, col, a);
        }
    }

    private static UI.IntCb rec(final Actions a) {
        return new UI.IntCb() { public void run(int v) { a.rebuild(); } };
    }

    private static Runnable recR(final Actions a) {
        return new Runnable() { public void run() { a.rebuild(); } };
    }

    // ------------------------------------------------------------------ appearance rows
    private static void appearance(final Context c, LinearLayout col, final Actions a) {
        final int look = Prefs.i(c, "look", 0);
        col.addView(UI.choiceRow(c, "Background", new String[]{"Dark", "Light", "Custom color", "Wallhaven", "Local image", "Pexels", "Bing daily", "Library"},
            "look", 0, new UI.IntCb() {
                public void run(int v) {
                    if (v == Prefs.A_WALLHAVEN && !new File(c.getFilesDir(), "bg_wh.jpg").exists()) a.openWallhaven();
                    if (v == Prefs.A_LOCAL && !new File(c.getFilesDir(), "bg_local.jpg").exists()) a.pickImage();
                    if ((v == Prefs.A_PEXELS || v == Prefs.A_BING) && !new File(c.getFilesDir(), Prefs.bgFile(v)).exists()) a.openSource(v == Prefs.A_PEXELS);
                    a.rebuild();
                }
            }));
        if (look == Prefs.A_CUSTOM) col.addView(UI.colorRow(c, "Background color", "col_bg"));
        if (look == Prefs.A_WALLHAVEN)
            col.addView(UI.button(c, "Browse Wallhaven…", new View.OnClickListener() { public void onClick(View v) { a.openWallhaven(); } }));
        if (look == Prefs.A_PEXELS)
            col.addView(UI.button(c, "Browse Pexels…", new View.OnClickListener() { public void onClick(View v) { a.openSource(true); } }));
        if (look == Prefs.A_BING)
            col.addView(UI.button(c, "Browse Bing daily…", new View.OnClickListener() { public void onClick(View v) { a.openSource(false); } }));
        if (look == Prefs.A_LOCAL)
            col.addView(UI.button(c, "Choose local image…", new View.OnClickListener() { public void onClick(View v) { a.pickImage(); } }));
        if (look >= Prefs.A_WALLHAVEN)
            col.addView(UI.choiceRow(c, "Wallpaper position", new String[]{"Scaled and Cropped", "Scaled", "Scaled, Keep Proportions", "Centered", "Tiled"}, "pos", 0, null));
        col.addView(UI.colorRow(c, "Clock (number) color", "col_digit"));
        col.addView(UI.colorRow(c, "Flipboard color", "col_tile"));
        if (look >= Prefs.A_CUSTOM) col.addView(UI.sliderRow(c, "Flipboard transparency", "trans", 75, 0, "%"));
        if (look >= Prefs.A_WALLHAVEN) col.addView(UI.sliderRow(c, "Flipboard background blur", "blur", 24, 8, ""));
    }

    // ------------------------------------------------------------------ flip clock
    private static void clock(Context c, LinearLayout col, Actions a) {
        boolean sys24 = android.text.format.DateFormat.is24HourFormat(c);
        col.addView(UI.label(c, "Time", true));
        col.addView(UI.choiceRow(c, "Time format", new String[]{"12-hour (AM/PM)", "24-hour"}, "hfmt", sys24 ? 1 : 0, null));
        col.addView(UI.check(c, "Show seconds", "sec", true));
        col.addView(UI.label(c, "Date", true));
        col.addView(UI.check(c, "Show day (e.g. Friday)", "day", true));
        col.addView(UI.check(c, "Show date", "date", true, recR(a)));
        if (Prefs.b(c, "date", true)) {
            String[] labels = new String[DATE_FMT.length];
            for (int i = 0; i < labels.length; i++) labels[i] = new SimpleDateFormat(DATE_FMT[i], Locale.getDefault()).format(new Date());
            final Context cc = c;
            col.addView(UI.choiceRow(c, "Date format", labels, "datefmt_i", 0, new UI.IntCb() {
                public void run(int v) { Prefs.put(cc, "datefmt", DATE_FMT[v]); UI.changed(); }
            }));
        }
        col.addView(UI.label(c, "Size", true));
        col.addView(UI.sliderRow(c, "Flip clock size (pinch the clock to change it too)", "size_clock", 130, 100, "%"));
        col.addView(UI.check(c, "Show battery percentage", "bat", false));
    }

    // ------------------------------------------------------------------ Pomodoro / Flowmodoro
    private static void pf(Context c, LinearLayout col, Actions a) {
        col.addView(UI.label(c, "Layout", true));
        col.addView(UI.sliderRow(c, "Size (pinch to change it too)", "size_timer", 130, 100, "%"));
        col.addView(UI.choiceRow(c, "Buttons position (landscape)", new String[]{"Bottom", "Left side", "Right side"}, "tm_btnpos", 0, null));
        col.addView(UI.label(c, "Pomodoro", true));
        col.addView(UI.check(c, "Auto-start focus after a break", "tm_auto", false));
        col.addView(UI.check(c, "Long break after every 4 rounds", "tm_longon", true, recR(a)));
        if (Prefs.b(c, "tm_longon", true)) col.addView(UI.sliderRow(c, "Long break length", "tm_longmin", 45, 15, " min"));
        col.addView(UI.label(c, "Flowmodoro", true));
        col.addView(UI.choiceRow(c, "Break length", new String[]{"1/3 of flow time", "1/5 of flow time", "1/8 of flow time"}, "tm_ratio", 1, null));
    }

    // ------------------------------------------------------------------ Stopwatch / Timer
    private static void sw(Context c, LinearLayout col, Actions a) {
        col.addView(UI.label(c, "Layout", true));
        col.addView(UI.sliderRow(c, "Size (pinch to change it too)", "size_sw", 130, 100, "%"));
        col.addView(UI.choiceRow(c, "Buttons position (landscape)", new String[]{"Bottom", "Left side", "Right side"}, "tm_btnpos", 0, null));
        col.addView(UI.label(c, "Timer", true));
        col.addView(UI.check(c, "Beep when the timer finishes (app open)", "tm_tbeep", true));
        TextView t = UI.label(c, "Tip: on the Timer, slide up or down on the minute or second tile to set the time.", false);
        t.setTextSize(13);
        if (UI.dark) t.setTextColor(UI.cSub);
        col.addView(t);
    }

    // ------------------------------------------------------------------ global
    private static void global(final Context c, LinearLayout col, final Actions a) {
        col.addView(UI.label(c, "Appearance", true));
        appearance(c, col, a);

        col.addView(UI.label(c, "Display", true));
        col.addView(UI.choiceRow(c, "Orientation", new String[]{"Automatic", "Landscape", "Portrait"}, "orient", 0, null));
        col.addView(UI.check(c, "Keep screen on", "keepon", true));
        col.addView(UI.check(c, "Fullscreen", "fullscreen", true));
        col.addView(UI.check(c, "Pixel shift (protects AMOLED from burn-in)", "shift", true));
        col.addView(UI.sliderRow(c, "Display corner radius", "disp_radius", 60, 0, " dp"));
        col.addView(UI.sliderRow(c, "Screen brightness (also: hold and drag on the clock)", "bright", 100, 100, "%"));
        col.addView(UI.check(c, "Night dimming schedule", "dim_on", false, recR(a)));
        if (Prefs.b(c, "dim_on", false)) {
            col.addView(UI.timeRow(c, "Dim from", "dim_from", 1320));
            col.addView(UI.timeRow(c, "Dim until", "dim_to", 360));
            col.addView(UI.sliderRow(c, "Dimmed brightness", "dim_level", 50, 10, "%"));
        }
        col.addView(UI.button(c, "Set up screensaver…", new View.OnClickListener() { public void onClick(View v) { a.screensaver(); } }));

        col.addView(UI.label(c, "Alarms", true));
        col.addView(UI.check(c, "Vibrate when alarm rings", "al_vib", false));
        col.addView(UI.choiceRow(c, "Snooze length", new String[]{"5 minutes", "10 minutes", "15 minutes"}, "al_snz", 1, null));

        col.addView(UI.label(c, "General", true));
        col.addView(UI.check(c, "Reduce animations", "reduce_anim", false));
        col.addView(UI.button(c, "About OpenFlipClock", new View.OnClickListener() { public void onClick(View v) { a.about(); } }));
        col.addView(UI.button(c, "Reset to default", new View.OnClickListener() {
            public void onClick(View v) {
                UI.dlg(c, true).setTitle("Reset all settings?")
                    .setMessage("Colors, appearance, timers and display options go back to defaults. Alarms, wallpaper library and API keys are kept.")
                    .setPositiveButton("Reset", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { a.reset(); } })
                    .setNegativeButton("Cancel", null).show();
            }
        }));
        col.addView(UI.button(c, "Clear API keys (Wallhaven, Pexels)", new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.put(c, "wh_key", "");
                Prefs.put(c, "px_key", "");
                android.widget.Toast.makeText(c, "API keys cleared", android.widget.Toast.LENGTH_SHORT).show();
            }
        }));
        TextView ver = UI.label(c, "OpenFlipClock " + UI.VERSION, false);
        ver.setTextColor(UI.cSub);
        ver.setPadding(UI.dp(c, 6), UI.dp(c, 20), 0, 0);
        col.addView(ver);
    }
}
