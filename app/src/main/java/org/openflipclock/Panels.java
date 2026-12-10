package org.openflipclock;

import android.content.Context;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    static final int K_GLOBAL = 0, K_CLOCK = 1, K_APPEARANCE = 2, K_PF = 3, K_SW = 4, K_LAPS = 5, K_ALARMS = 6, K_CAL = 7;
    static final String[] DATE_FMT = {"yyyy/MM/dd", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "d MMM yyyy", "EEE, d MMM"};

    interface PageBuilder { void build(LinearLayout col); }

    interface Actions {
        void openWallhaven();
        void openSource(boolean pexels);
        void pickImage();
        void rebuild();
        void reset();
        void editAlarm(Alarms.Alarm al, boolean isNew);
        void screensaver();
        void push(String title, PageBuilder b);
        void pushView(String title, View v);
        void pop();
        void switchSheet(int kind);
    }

    static String title(int kind) {
        switch (kind) {
            case K_CLOCK: return "Flip clock";
            case K_APPEARANCE: return "Appearance";
            case K_PF: return "Pomodoro / Flowmodoro";
            case K_SW: return "Stopwatch / Timer";
            case K_LAPS: return "Laps";
            case K_ALARMS: return "Alarms";
            case K_CAL: return "Calendar";
            default: return "Settings";
        }
    }

    static void build(Context c, int kind, LinearLayout col, Actions a) {
        switch (kind) {
            case K_CLOCK: clock(c, col, a); break;
            case K_APPEARANCE: quick(c, col, a); break;
            case K_PF: pf(c, col, a); break;
            case K_SW: sw(c, col, a); break;
            case K_LAPS: laps(c, col, a); break;
            case K_ALARMS: alarms(c, col, a); break;
            case K_CAL: cal(c, col, a); break;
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
        if (look == Prefs.A_CUSTOM) col.addView(UI.colorRow(c, "Background color", "col_bg", a));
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
        col.addView(UI.colorRow(c, "Clock (number) color", "col_digit", a));
        col.addView(UI.colorRow(c, "Flipboard color", "col_tile", a));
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

    // ------------------------------------------------------------------ stopwatch laps
    private static void laps(Context c, LinearLayout col, final Actions a) {
        final Context cc = c;
        String l = Prefs.s(c, "sw_laps", "");
        if (l.isEmpty()) {
            TextView t = new TextView(c);
            t.setText("No laps yet. Press the flag button while the stopwatch is running.");
            t.setTextColor(UI.cSub);
            t.setPadding(UI.dp(c, 6), UI.dp(c, 12), 0, 0);
            col.addView(t);
            return;
        }
        try {
            String[] p = l.split(",");
            for (int i = p.length - 1; i >= 0; i--) {   // newest first
                long tot = Long.parseLong(p[i]), prev = i > 0 ? Long.parseLong(p[i - 1]) : 0;
                col.addView(UI.row(c, "Lap " + (i + 1) + "     +" + Timers.fmt(tot - prev), "Total " + Timers.fmt(tot)));
            }
        } catch (Exception ignored) { }
        col.addView(UI.button(c, "Clear laps", new View.OnClickListener() {
            public void onClick(View v) { Prefs.put(cc, "sw_laps", ""); a.rebuild(); }
        }));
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

        col.addView(UI.label(c, "Style", true));
        col.addView(UI.choiceRow(c, "Page transition", new String[]{"Slide", "Fade", "Zoom", "Flip", "Swivel (door)", "Rotate", "Cube"}, "trans_style", 0, null));
        col.addView(UI.choiceRow(c, "Clock font", Fonts.NAMES, "font_family", 0, null));
        col.addView(UI.choiceRow(c, "Font weight (thin to thick)", Fonts.WEIGHTS, "font_weight", 4, null));
        col.addView(UI.sliderRow(c, "Font size", "font_size", 130, 100, "%"));

        col.addView(UI.label(c, "General", true));
        col.addView(UI.check(c, "Reduce animations", "reduce_anim", false));
        col.addView(UI.button(c, "About OpenFlipClock", new View.OnClickListener() {
            public void onClick(View v) {
                a.push("About", new PageBuilder() { public void build(LinearLayout col) { about(c, col); } });
            }
        }));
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

    // ------------------------------------------------------------------ quick appearance sheet
    private static final class Dot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int fill; private final boolean sel, rainbow; private final int accent;
        Dot(Context c, int fill, boolean sel, boolean rainbow) { super(c); this.fill = fill; this.sel = sel; this.rainbow = rainbow; accent = UI.cAccent; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density, ring = Math.min(w, h) / 2f - 2 * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawCircle(w / 2f, h / 2f, ring - 5 * d, p);
            if (rainbow) {   // small rainbow arc marks the "custom colour" swatch
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4 * d);
                p.setShader(new android.graphics.SweepGradient(w / 2f, h / 2f, new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000}, null));
                c.drawCircle(w / 2f, h / 2f, ring - 11 * d, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setColor(sel ? accent : 0x55FFFFFF);
            c.drawCircle(w / 2f, h / 2f, ring, p);
        }
    }

    private static View swatch(final Context c, int fill, boolean rainbow, String label, boolean sel, View.OnClickListener l) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(new Dot(c, fill, sel, rainbow), new LinearLayout.LayoutParams(UI.dp(c, 60), UI.dp(c, 60)));
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(12);
        t.setTextColor(sel ? UI.cText : UI.cSub);
        t.setPadding(0, UI.dp(c, 2), 0, 0);
        v.addView(t);
        v.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = UI.dp(c, 18);
        v.setLayoutParams(lp);
        return v;
    }

    /** Small thumbnails are decoded off the UI thread and cached. */
    private static final class Thumbs {
        static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
        };
        static final ExecutorService ex = Executors.newSingleThreadExecutor();

        static void load(final java.io.File f, final ImageView iv) {
            final String k = f.getPath();
            iv.setTag(k);
            Bitmap b = cache.get(k);
            if (b != null) { iv.setImageBitmap(b); return; }
            iv.setImageDrawable(null);
            ex.execute(new Runnable() {
                public void run() {
                    final Bitmap x = BitmapFactory.decodeFile(k);
                    if (x == null) return;
                    cache.put(k, x);
                    iv.post(new Runnable() { public void run() { if (k.equals(iv.getTag())) iv.setImageBitmap(x); } });
                }
            });
        }
    }

    private static View cell(final Context c, final Library.Entry e, final Actions a) {
        FrameLayout f = new FrameLayout(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UI.dp(c, 92), UI.dp(c, 128));
        lp.rightMargin = UI.dp(c, 8);
        f.setLayoutParams(lp);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(0x22FFFFFF);
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), UI.dp(c, 16)); }
        });
        Thumbs.load(Library.thumb(c, e.id), iv);
        iv.setOnClickListener(new View.OnClickListener() {   // tap = use this wallpaper now
            public void onClick(View v) {
                try { Library.apply(c, e.id); UI.changed(); a.rebuild(); }
                catch (Exception ex) { android.widget.Toast.makeText(c, "Could not load this wallpaper", android.widget.Toast.LENGTH_SHORT).show(); }
            }
        });
        iv.setOnLongClickListener(new View.OnLongClickListener() {   // long press = delete from the library
            public boolean onLongClick(View v) {
                UI.dlg(c, true).setTitle("Remove wallpaper?").setMessage("It will be deleted from your library.")
                    .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { Library.remove(c, e.id); a.rebuild(); }
                    }).setNegativeButton("Cancel", null).show();
                return true;
            }
        });
        f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView star = new TextView(c);
        star.setText(e.star ? "★" : "☆");
        star.setTextSize(17);
        star.setGravity(Gravity.CENTER);
        star.setTextColor(e.star ? 0xFFFFD54F : 0xFFFFFFFF);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x99000000);
        star.setBackground(g);
        star.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Library.setStar(c, e.id, !e.star); a.rebuild(); }
        });
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(UI.dp(c, 32), UI.dp(c, 32), Gravity.TOP | Gravity.END);
        sp.setMargins(0, UI.dp(c, 4), UI.dp(c, 4), 0);
        f.addView(star, sp);
        return f;
    }

    private static View strip(Context c, List<Library.Entry> l, Actions a, String empty) {
        if (l.isEmpty()) {
            TextView t = new TextView(c);
            t.setText(empty);
            t.setTextSize(13);
            t.setTextColor(UI.cSub);
            t.setPadding(UI.dp(c, 6), 0, 0, UI.dp(c, 6));
            return t;
        }
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        for (Library.Entry e : l) row.addView(cell(c, e, a));
        hs.addView(row);
        return hs;
    }

    private static void quick(final Context c, LinearLayout col, final Actions a) {
        final int look = Prefs.i(c, "look", 0);
        col.addView(UI.label(c, "Background", true));
        LinearLayout sw = new LinearLayout(c);
        sw.setPadding(UI.dp(c, 6), 0, 0, UI.dp(c, 4));
        int custom = Prefs.i(c, "col_bg", 0);
        sw.addView(swatch(c, 0xFF000000, false, "Dark", look == Prefs.A_DARK, setLook(c, a, Prefs.A_DARK)));
        sw.addView(swatch(c, 0xFFE6E6E6, false, "Light", look == Prefs.A_LIGHT, setLook(c, a, Prefs.A_LIGHT)));
        sw.addView(swatch(c, custom != 0 ? custom : 0xFF1E2430, true, "Custom", look == Prefs.A_CUSTOM, setLook(c, a, Prefs.A_CUSTOM)));
        col.addView(sw);
        if (look == Prefs.A_CUSTOM) col.addView(UI.colorRow(c, "Background color", "col_bg", a));

        List<Library.Entry> all = Library.load(c), fav = new ArrayList<Library.Entry>(), rec = new ArrayList<Library.Entry>();
        Collections.sort(all, new Comparator<Library.Entry>() { public int compare(Library.Entry x, Library.Entry y) { return Long.compare(y.ts, x.ts); } });
        for (Library.Entry e : all) (e.star ? fav : rec).add(e);
        col.addView(UI.label(c, "Favorites", true));
        col.addView(strip(c, fav, a, "Tap the star on a recent wallpaper to keep it here. Favorites are never deleted automatically."));
        col.addView(UI.label(c, "Recent (last " + Library.MAX_RECENT + ")", true));
        col.addView(strip(c, rec, a, "Wallpapers you pick from Wallhaven, Pexels, Bing daily or your phone show up here."));
        TextView st = new TextView(c);
        st.setText(String.format("Library uses %.1f MB. Tap a picture to use it, long-press to remove it.", Library.bytes(c) / 1048576f));
        st.setTextSize(12);
        st.setTextColor(UI.cSub);
        st.setPadding(UI.dp(c, 6), UI.dp(c, 12), 0, UI.dp(c, 8));
        col.addView(st);
        col.addView(UI.button(c, "Wallpaper sources and more…", new View.OnClickListener() {
            public void onClick(View v) { a.switchSheet(K_GLOBAL); }
        }));
    }

    private static View.OnClickListener setLook(final Context c, final Actions a, final int look) {
        return new View.OnClickListener() {
            public void onClick(View v) { Prefs.put(c, "look", look); UI.changed(); a.rebuild(); }
        };
    }

    // ------------------------------------------------------------------ alarms
    static String daysText(int days) {
        if (days == 0) return "Once";
        if (days == 127) return "Every day";
        String[] n = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if (((days >> i) & 1) == 1) sb.append(sb.length() > 0 ? ", " : "").append(n[i]);
        return sb.toString();
    }

    private static View alarmCard(final Context c, final Alarms.Alarm al, boolean h24, final Actions a) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UI.dp(c, 18), UI.dp(c, 12), UI.dp(c, 12), UI.dp(c, 12));
        UI.card(c, row);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, al.h);
        cal.set(java.util.Calendar.MINUTE, al.m);
        TextView t = new TextView(c);
        t.setText(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm a", Locale.getDefault()).format(cal.getTime()));
        t.setTextSize(30);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(al.on ? UI.cText : UI.cSub);
        TextView info = new TextView(c);
        info.setText(daysText(al.days) + (al.label.isEmpty() ? "" : "  ·  " + al.label));
        info.setTextSize(13);
        info.setTextColor(UI.cSub);
        left.addView(t);
        left.addView(info);
        left.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { a.editAlarm(al, false); } });
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.CheckBox on = new android.widget.CheckBox(c);
        on.setChecked(al.on);
        on.setButtonTintList(android.content.res.ColorStateList.valueOf(UI.cAccent));
        on.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean isOn) {
                al.on = isOn;
                Alarms.put(c, al);
                Alarms.schedule(c, al);
                UI.changed();
                a.rebuild();
            }
        });
        row.addView(on);
        return row;
    }

    private static void alarms(final Context c, LinearLayout col, final Actions a) {
        final List<Alarms.Alarm> list = Alarms.load(c);
        col.addView(UI.button(c, "+  Add alarm", new View.OnClickListener() {
            public void onClick(View v) {
                if (list.size() >= Alarms.MAX) { android.widget.Toast.makeText(c, "Maximum " + Alarms.MAX + " alarms", android.widget.Toast.LENGTH_SHORT).show(); return; }
                Alarms.Alarm n = new Alarms.Alarm();
                n.id = Alarms.newId(list);
                a.editAlarm(n, true);
            }
        }));
        boolean h24 = Prefs.i(c, "hfmt", android.text.format.DateFormat.is24HourFormat(c) ? 1 : 0) == 1;
        for (Alarms.Alarm al : list) col.addView(alarmCard(c, al, h24, a));
        if (list.isEmpty()) {
            TextView t = new TextView(c);
            t.setText("No alarms yet. Add one, then slide up or down on the flip tiles to set the time.");
            t.setTextColor(UI.cSub);
            t.setPadding(UI.dp(c, 6), UI.dp(c, 8), 0, UI.dp(c, 8));
            col.addView(t);
        }
        col.addView(UI.label(c, "Alarm settings", true));
        col.addView(UI.check(c, "Vibrate when alarm rings", "al_vib", false));
        col.addView(UI.choiceRow(c, "Snooze length", new String[]{"5 minutes", "10 minutes", "15 minutes"}, "al_snz", 1, null));
        TextView tip = new TextView(c);
        tip.setText("Tip: on some phones, allow autostart and set battery usage for OpenFlipClock to \"No restrictions\" so alarms always ring.");
        tip.setTextSize(12);
        tip.setTextColor(UI.cSub);
        tip.setPadding(UI.dp(c, 6), UI.dp(c, 12), 0, 0);
        col.addView(tip);
    }

    // ------------------------------------------------------------------ about
    private static void about(Context c, LinearLayout col) {
        TextView n = new TextView(c);
        n.setText("OpenFlipClock");
        n.setTextSize(28);
        n.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        n.setTextColor(UI.cText);
        n.setPadding(UI.dp(c, 6), UI.dp(c, 8), 0, 0);
        col.addView(n);
        col.addView(aboutLine(c, UI.VERSION, 15, UI.cSub));
        col.addView(aboutLine(c, "A lightweight, open-source flip clock for Android 5.0 and above, with Pomodoro, Flowmodoro, stopwatch, timer, alarms, adaptive colors and wallpapers from Wallhaven, Pexels, Bing or your own pictures.", 15, UI.cText));
        col.addView(UI.label(c, "Author", true));
        col.addView(aboutLine(c, "itsnotmebro87 and Claude", 16, UI.cText));
        col.addView(UI.label(c, "License", true));
        col.addView(aboutLine(c, "GNU General Public License v3.0 (GPLv3)", 16, UI.cText));
        col.addView(UI.label(c, "Wallpaper sources", true));
        col.addView(aboutLine(c, "Wallhaven (wallhaven.cc), Pexels (pexels.com) and the Bing daily image. Pictures remain the property of their authors.", 15, UI.cText));
        col.addView(UI.label(c, "GitHub", true));
        TextView link = aboutLine(c, "https://github.com/ItsNotMeBro87/OpenFlipClock", 16, UI.cText);
        link.setLinkTextColor(UI.cAccent);
        android.text.util.Linkify.addLinks(link, android.text.util.Linkify.WEB_URLS);
        col.addView(link);
    }

    private static TextView aboutLine(Context c, String s, int size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(UI.dp(c, 6), UI.dp(c, 6), 0, 0);
        return t;
    }

    // ------------------------------------------------------------------ calendar settings
    private static void cal(final Context c, LinearLayout col, final Actions a) {
        final Runnable done = new Runnable() {
            public void run() {
                if (!Cal.lastError.isEmpty()) android.widget.Toast.makeText(c, "Could not update: " + Cal.lastError, android.widget.Toast.LENGTH_LONG).show();
                UI.changed();
                a.rebuild();
            }
        };
        col.addView(UI.label(c, "Display", true));
        col.addView(UI.choiceRow(c, "Week starts on", new String[]{"Sunday", "Monday"}, "cal_week", 0, null));
        col.addView(UI.label(c, "Calendars (ICS)", true));
        List<Cal.Src> l = Cal.load(c);
        if (l.isEmpty()) {
            TextView t = new TextView(c);
            t.setText("No calendars yet. Add your country's public holidays, or any ICS / iCal link.");
            t.setTextColor(UI.cSub);
            t.setPadding(UI.dp(c, 6), UI.dp(c, 4), 0, UI.dp(c, 10));
            col.addView(t);
        }
        for (Cal.Src s : l) col.addView(calCard(c, s, done));
        col.addView(UI.button(c, "+  Add a country's holidays…", new View.OnClickListener() { public void onClick(View v) { countryDialog(c, done); } }));
        col.addView(UI.button(c, "+  Add calendar by ICS link…", new View.OnClickListener() { public void onClick(View v) { linkDialog(c, null, done); } }));
        col.addView(UI.button(c, "Refresh all now", new View.OnClickListener() {
            public void onClick(View v) {
                android.widget.Toast.makeText(c, "Refreshing…", android.widget.Toast.LENGTH_SHORT).show();
                Cal.refreshAsync(c.getApplicationContext(), true, done);
            }
        }));
        TextView tip = new TextView(c);
        tip.setText("Use the feed link of a calendar, for example https://www.officeholidays.com/ics/indonesia. A \"subscribe\" page link from officeholidays.com is converted automatically, and webcal:// links work too. Feeds are downloaded only when you add or refresh them, or once a week when you open the calendar.");
        tip.setTextSize(12);
        tip.setTextColor(UI.cSub);
        tip.setPadding(UI.dp(c, 6), UI.dp(c, 12), 0, 0);
        col.addView(tip);
    }

    private static View calCard(final Context c, final Cal.Src s, final Runnable done) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UI.dp(c, 18), UI.dp(c, 12), UI.dp(c, 12), UI.dp(c, 12));
        UI.card(c, row);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView n = new TextView(c);
        n.setText("●  " + s.name);
        n.setTextSize(16);
        n.setTextColor(s.on ? UI.cText : UI.cSub);
        SpannableString sp = new SpannableString(n.getText());
        sp.setSpan(new ForegroundColorSpan(s.color), 0, 1, 0);
        n.setText(sp);
        TextView st = new TextView(c);
        st.setText(s.fetched == 0 ? "Not downloaded yet" : "Updated " + android.text.format.DateUtils.getRelativeTimeSpanString(s.fetched, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS));
        st.setTextSize(12);
        st.setTextColor(UI.cSub);
        left.addView(n);
        left.addView(st);
        left.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                UI.dlg(c, true).setTitle(s.name)
                    .setItems(new String[]{"Refresh", "Rename / change link", "Delete"}, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            if (which == 0) { android.widget.Toast.makeText(c, "Refreshing…", android.widget.Toast.LENGTH_SHORT).show(); Cal.refreshAsync(c.getApplicationContext(), true, done); }
                            else if (which == 1) linkDialog(c, s, done);
                            else { Cal.remove(c, s.id); done.run(); }
                        }
                    }).show();
            }
        });
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.CheckBox on = new android.widget.CheckBox(c);
        on.setChecked(s.on);
        on.setButtonTintList(android.content.res.ColorStateList.valueOf(UI.cAccent));
        on.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean isOn) { s.on = isOn; Cal.update(c, s); done.run(); }
        });
        row.addView(on);
        return row;
    }

    private static void countryDialog(final Context c, final Runnable done) {
        String[] names = new String[Cal.COUNTRIES.length];
        for (int i = 0; i < names.length; i++) names[i] = Cal.COUNTRIES[i][0];
        UI.dlg(c, true).setTitle("Public holidays for…").setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int i) {
                Cal.add(c, Cal.COUNTRIES[i][0] + " holidays", "https://www.officeholidays.com/ics/" + Cal.COUNTRIES[i][1]);
                android.widget.Toast.makeText(c, "Downloading…", android.widget.Toast.LENGTH_SHORT).show();
                Cal.refreshAsync(c.getApplicationContext(), true, done);
                done.run();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private static void linkDialog(final Context c, final Cal.Src edit, final Runnable done) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = UI.dp(c, 16);
        l.setPadding(pad, pad, pad, pad);
        final android.widget.EditText name = new android.widget.EditText(c);
        name.setHint("Name");
        name.setSingleLine(true);
        final android.widget.EditText url = new android.widget.EditText(c);
        url.setHint("https://… or webcal://… (ICS link)");
        url.setSingleLine(true);
        if (edit != null) { name.setText(edit.name); url.setText(edit.url); }
        l.addView(name);
        l.addView(url);
        UI.dlg(c, true).setTitle(edit == null ? "Add calendar" : "Edit calendar").setView(UI.scroll(c, l))
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String u = url.getText().toString().trim(), n = name.getText().toString().trim();
                    if (u.isEmpty()) return;
                    if (n.isEmpty()) n = "Calendar";
                    if (edit == null) Cal.add(c, n, u);
                    else { edit.name = n; edit.url = Cal.normalizeUrl(u); edit.fetched = 0; Cal.update(c, edit); }
                    Cal.refreshAsync(c.getApplicationContext(), true, done);
                    done.run();
                }
            }).setNegativeButton("Cancel", null).show();
    }
}
