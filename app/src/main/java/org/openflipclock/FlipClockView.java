package org.openflipclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.*;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * One view draws everything: the three pages (Stopwatch/Timer | FlipClock | Pomodoro/Flowmodoro), the icon bar,
 * the page dots and the gestures. It only redraws when something changes.
 */
public class FlipClockView extends View {
    public interface Host {
        void openSheet(int kind);
        void pickSound(Alarms.Alarm a);
        void brightness(int percent, boolean commit);
    }

    public static final int M_CLOCK = 0, M_POMO = 1, M_FLOW = 2, M_STOP = 3, M_TIMER = 4, M_ALARM = 5, M_CAL = 6;

    public Host host;
    public long rev = -1;
    public boolean dream;   // screensaver: always the plain clock, no touch

    private static final int FLIP_MS = 420, TRANS_MS = 380, BAR_MS = 240, HOLD_MS = 380;
    private static final int B_PRESET = 1, B_START = 2, B_SKIP = 3, B_STOP = 4, B_FLOW = 5, B_FEND = 6,
            B_SWGO = 7, B_LAP = 8, B_SWRST = 9, B_TGO = 10, B_TRST = 11, B_LAPS = 12, B_ASAVE = 13, B_ALABEL = 14, B_ASOUND = 15, B_ADEL = 16, B_ACANCEL = 17;
    private static final int A_SET_CLOCK = 1, A_ALARM = 2, A_APPEAR = 3, A_GLOBAL = 4, A_SET_PF = 5, A_SET_SW = 6, A_SET_CAL = 7, A_TODAY = 8;
    private static final int IC_GEAR = 1, IC_BELL = 2, IC_IMAGE = 3, IC_SLIDERS = 4, IC_TOMATO = 5, IC_WAVE = 6, IC_WATCH = 7, IC_GLASS = 8, IC_SUN = 9, IC_COG = 10, IC_CALENDAR = 11;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float dp;
    private final int slop;
    private int look, pos, blurR, hfmt, mode, ovBg, ovTile, ovDigit, btnPos;
    private boolean showDate, showDay, showSec, showBat, shift, reduceAnim;
    private float tileAlpha = 1f, cornerR, sizeClock = 1f, sizeTimer = 1f, sizeSw = 1f;
    private SimpleDateFormat fmtDate, fmtDay, fmtSmall;
    private int tileColor = 0xFF212121, digitColor = 0xFFB0B0B0, hudColor = 0xFFFFFFFF, drawDigit = 0xFFB0B0B0, accent = 0xFF80CBC4;
    private Bitmap src, bg, blurBmp;
    private String bellText = "";
    private Alarms.Alarm editAlarm;   // alarm being edited right on the clock tiles (mode M_ALARM)
    private boolean editNew;
    // calendar page (swipe down from the clock)
    private int calY, calM, calSel, calOffset, calDays, calWeek, calSide;
    private boolean calDayFull = true;
    // scrolling event list on the calendar page
    private float calScroll, calScrollMax;
    private final RectF calEvRect = new RectF();
    private boolean calDrag, calScrolling;
    private OverScroller calFling;
    private VelocityTracker calVt;
    private List<Cal.Ev> calEv = new ArrayList<Cal.Ev>();
    private final int[] calCount = new int[32], calColor = new int[32];
    private final RectF calPrev = new RectF(), calNext = new RectF(), calList = new RectF();
    private final RectF[] calCell = new RectF[42];
    private float calCs;
    private final android.text.TextPaint calTp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    // page-transition styles + the glow shown at the end of the pages
    private int transStyle, transForceStyle = -1, glowEdge;
    private boolean transVertical, glowFired;
    private long glowStart;
    private Bitmap snap;   // picture of the page we are leaving, so both pages can move together
    private int transStyleNow;
    private final Paint snapP = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF snapDst = new RectF();
    private final Matrix mtx = new Matrix();
    private final Paint glowP = new Paint();
    private float fontScale = 1f;

    private String t1Now = "", t2Now = "", t1Old = "", t2Old = "", u1 = "", u2 = "", ampm = "", sec = "",
            dateS = "", dayS = "", smallTime = "", minKey = "", stateLabel = "", lineText = "";
    private int stateColor = 0xFFFFFFFF, rounds;
    private boolean overrun, redDigits, overrunBeeped;
    private long flipStart = 0;
    private boolean f1, f2;
    private int batPct = -1;
    private boolean charging, batRegistered;
    private int shiftDx, shiftDy;

    // page transition
    private long transStart = 0;
    private int transDir;
    // icon bar
    private boolean barVisible;
    private long barAnimStart = 0;
    // gestures
    private final ScaleGestureDetector sgd;
    private float downX, downY, lastY, pinchBase, brightF, slideAcc;
    private long downT, brightUntil;
    private boolean moved, holdMode, gestureDead, slideActive;
    private int slideTile, pressedId, brightPct = 100;

    private final Paint digit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tileP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imgP = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint blackP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hr = new RectF(), mr = new RectF(), full = new RectF(), dstR = new RectF(), barBg = new RectF();
    private final Rect srcR = new Rect();
    private final RectF[] btn = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF[] chip = new RectF[7];
    private final RectF[] tgl = {new RectF(), new RectF()};
    private final RectF[] dot = {new RectF(), new RectF(), new RectF()};
    private final RectF[] barR = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final int[] btnId = new int[6], barAct = new int[4];
    private int nBtn, nBar;
    private boolean hasTgl;
    private final Path clipPath = new Path(), cornerPath = new Path();
    private float corner, digitOff, splitGap;

    private final Runnable tickR = new Runnable() { public void run() { tick(); } };
    private final Runnable hideBarR = new Runnable() { public void run() { showBar(false); } };
    private final Runnable invalR = new Runnable() { public void run() { invalidate(); } };
    private final Runnable holdR = new Runnable() {
        public void run() {
            if (moved || gestureDead) return;
            holdMode = true;
            pressedId = 0;
            brightF = Prefs.i(getContext(), "bright", 100);
            brightPct = (int) brightF;
            brightUntil = SystemClock.uptimeMillis() + 1300;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        }
    };
    private final BroadcastReceiver batR = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            int l = i.getIntExtra("level", -1), s = i.getIntExtra("scale", 100);
            if (l >= 0 && s > 0) batPct = l * 100 / s;
            int st = i.getIntExtra("status", -1);
            charging = st == 2 || st == 5;
            invalidate();
        }
    };

    public FlipClockView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        digit.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        digit.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hudP.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnP.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        blackP.setColor(0xFF000000);
        for (int i = 0; i < 7; i++) chip[i] = new RectF();
        for (int i = 0; i < 42; i++) calCell[i] = new RectF();
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                if (mode == M_CAL) return false;
                gestureDead = true;
                handler.removeCallbacks(holdR);
                pinchBase = getScale();
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector d) {
                pinchBase = Math.max(0.5f, Math.min(1.3f, pinchBase * d.getScaleFactor()));
                setScale(pinchBase);
                doLayout(getWidth(), getHeight());
                invalidate();
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                Prefs.put(getContext(), sizeKey(), Math.round(pinchBase * 100));
            }
        });
    }

    // ------------------------------------------------------------ public helpers
    public int getMode() { return mode; }
    public int accent() { return accent; }
    public int tileCol() { return tileColor; }

    private boolean clockish() { return mode == M_CLOCK || mode == M_ALARM; }
    private int curPage() { return clockish() || mode == M_CAL ? 1 : (mode <= M_FLOW ? 2 : 0); }
    private float getScale() { return clockish() ? sizeClock : (mode <= M_FLOW ? sizeTimer : sizeSw); }
    private void setScale(float s) { if (clockish()) sizeClock = s; else if (mode <= M_FLOW) sizeTimer = s; else sizeSw = s; }
    private String sizeKey() { return clockish() ? "size_clock" : (mode <= M_FLOW ? "size_timer" : "size_sw"); }

    // ------------------------------------------------------------ config
    private void readPrefs() {
        Context c = getContext();
        look = Prefs.i(c, "look", 0);
        mode = editAlarm != null ? M_ALARM : (mode == M_CAL && !dream ? M_CAL : Prefs.i(c, "mode", 0));
        hfmt = Prefs.i(c, "hfmt", DateFormat.is24HourFormat(c) ? 1 : 0);
        showDate = Prefs.b(c, "date", true);
        showDay = Prefs.b(c, "day", true);
        showSec = Prefs.b(c, "sec", true);
        showBat = Prefs.b(c, "bat", false);
        shift = Prefs.b(c, "shift", true);
        reduceAnim = Prefs.b(c, "reduce_anim", false);
        pos = Prefs.i(c, "pos", 0);
        tileAlpha = 1f - Prefs.i(c, "trans", 0) / 100f;
        blurR = Prefs.i(c, "blur", 8);
        ovBg = Prefs.i(c, "col_bg", 0);
        ovTile = Prefs.i(c, "col_tile", 0);
        ovDigit = Prefs.i(c, "col_digit", 0);
        btnPos = Prefs.i(c, "tm_btnpos", 0);
        cornerR = Prefs.i(c, "disp_radius", 0) * dp;
        sizeClock = Math.min(1.3f, Math.max(0.5f, Prefs.i(c, "size_clock", 100) / 100f));
        sizeTimer = Math.min(1.3f, Math.max(0.5f, Prefs.i(c, "size_timer", 100) / 100f));
        sizeSw = Math.min(1.3f, Math.max(0.5f, Prefs.i(c, "size_sw", 100) / 100f));
        if (dream) mode = M_CLOCK;
        digit.setTypeface(Fonts.get(c));
        fontScale = Math.max(0.5f, Math.min(1.3f, Prefs.i(c, "font_size", 100) / 100f));
        transStyle = Prefs.i(c, "trans_style", 0);
        calWeek = Prefs.i(c, "cal_week", 0);
        calSide = Prefs.i(c, "cal_side", 0);
        calDayFull = Prefs.i(c, "cal_dayfmt", 0) == 0;
        calTp.setTypeface(hudP.getTypeface());
        try { fmtDate = new SimpleDateFormat(Prefs.s(c, "datefmt", "yyyy/MM/dd"), Locale.getDefault()); }
        catch (IllegalArgumentException e) { fmtDate = new SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()); }
        fmtDay = new SimpleDateFormat("EEEE", Locale.getDefault());
        fmtSmall = new SimpleDateFormat(hfmt == 1 ? "HH:mm" : "h:mm a", Locale.getDefault());
        minKey = "";
    }

    /** Heavy: re-reads settings and rebuilds the background picture. */
    public void reload() {
        readPrefs();
        rev = Prefs.rev(getContext());
        final Context c = getContext().getApplicationContext();
        final int a = look;
        new Thread(new Runnable() {
            public void run() {
                Bitmap s = null;
                if (a >= Prefs.A_WALLHAVEN) {
                    File f = new File(c.getFilesDir(), Prefs.bgFile(a));
                    if (f.exists()) s = Img.decodeFile(f, Img.reqLong(c));
                }
                final Bitmap fs = s;
                post(new Runnable() { public void run() { src = fs; t1Now = ""; rebuild(); tick(); } });
            }
        }).start();
    }

    /** Light: re-reads settings and re-lays out (sizes, corner radius, toggles...) without touching the picture. */
    public void applyPrefs() {
        readPrefs();
        t1Now = "";
        if (mode == M_CAL) calReload();
        doLayout(getWidth(), getHeight());
        tick();
    }

    public void setMode(int m) {
        mode = m;
        if (m != M_ALARM && m != M_CAL) Prefs.put(getContext(), "mode", m);
        minKey = "";
        if (m == M_CAL) enterCalendar();
        t1Now = "";
        overrunBeeped = false;
        barVisible = false;
        barAnimStart = 0;
        doLayout(getWidth(), getHeight());
        tick();
    }

    public void start() {
        if (showBat && !batRegistered) {
            Intent i = getContext().registerReceiver(batR, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            batRegistered = true;
            if (i != null) batR.onReceive(getContext(), i);
        }
        minKey = "";
        tick();
    }

    public void stop() {
        handler.removeCallbacksAndMessages(null);
        barVisible = false;
        barAnimStart = 0;
        transStart = 0;
        if (snap != null) { snap.recycle(); snap = null; }
        if (batRegistered) {
            try { getContext().unregisterReceiver(batR); } catch (Exception ignored) { }
            batRegistered = false;
        }
    }

    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    // ------------------------------------------------------------ page navigation
    public void goPage(int p) {
        p = Math.max(0, Math.min(2, p));
        if (mode == M_CAL) { if (p == 1) leaveCalendar(); return; }
        int cur = curPage();
        if (p == cur) return;
        Context c = getContext();
        int target = p == 1 ? M_CLOCK : (p == 2 ? (Prefs.i(c, "pf_sub", 0) == 0 ? M_POMO : M_FLOW) : (Prefs.i(c, "st_sub", 0) == 0 ? M_STOP : M_TIMER));
        animateMode(target, p > cur ? 1 : -1);
    }

    private void setSub(int i) {
        if (mode == M_CLOCK) return;
        boolean pf = mode <= M_FLOW;
        int target = pf ? (i == 0 ? M_POMO : M_FLOW) : (i == 0 ? M_STOP : M_TIMER);
        if (target == mode) return;
        Prefs.put(getContext(), pf ? "pf_sub" : "st_sub", i);
        animateMode(target, 0);
    }

    private void animateMode(int target, int dir) { animateMode(target, dir, false); }

    private void animateMode(final int target, int dir, boolean vertical) {
        handler.removeCallbacks(hideBarR);
        showBar(false);
        startTransition(new Runnable() { public void run() { setMode(target); } }, dir, vertical, -1);
    }

    /** Runs a change (e.g. next month) with a short transition. style: 0 slide, 1 fade. */
    private void animateRun(Runnable r, int dir, int style) { startTransition(r, dir, false, style); }

    /** Takes a small picture of the page we are leaving, makes the change right away, then moves both pages together. */
    private void startTransition(Runnable change, int dir, boolean vertical, int style) {
        int w = getWidth(), h = getHeight();
        if (reduceAnim || w <= 0 || h <= 0) { change.run(); invalidate(); return; }
        float sc = 0.5f;
        int sw = Math.max(1, (int) (w * sc)), sh = Math.max(1, (int) (h * sc));
        if (snap == null || snap.getWidth() != sw || snap.getHeight() != sh) {
            if (snap != null) snap.recycle();
            snap = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        }
        snap.eraseColor(0);
        Canvas s = new Canvas(snap);
        s.scale(sc, sc);
        drawDigit = redDigits ? 0xFFFF6B6B : digitColor;
        drawContent(s, 1f);
        transDir = dir;
        transVertical = vertical;
        transStyleNow = style >= 0 ? style : (dir == 0 && !vertical ? 1 : transStyle);
        change.run();
        transStart = SystemClock.uptimeMillis();
        invalidate();
    }

    // ------------------------------------------------------------ icon bar
    private void showBar(boolean v) {
        if (v == barVisible) return;
        barVisible = v;
        barAnimStart = reduceAnim ? 0 : SystemClock.uptimeMillis();
        handler.removeCallbacks(hideBarR);
        if (v) handler.postDelayed(hideBarR, 5000);
        invalidate();
    }

    private void touchBar() {
        if (barVisible) { handler.removeCallbacks(hideBarR); handler.postDelayed(hideBarR, 5000); }
    }

    private float barProgress() {
        if (barAnimStart == 0) return barVisible ? 1f : 0f;
        float t = (SystemClock.uptimeMillis() - barAnimStart) / (float) BAR_MS;
        if (t >= 1f) { barAnimStart = 0; return barVisible ? 1f : 0f; }
        postInvalidateOnAnimation();
        if (barVisible) { t -= 1f; return t * t * (2.5f * t + 1.5f) + 1f; }   // ease-out-back: slight bounce
        return 1f - t * t;
    }

    private void barAction(int id) {
        showBar(false);
        if (host == null) return;
        switch (id) {
            case A_SET_CLOCK: host.openSheet(Panels.K_CLOCK); break;
            case A_ALARM: host.openSheet(Panels.K_ALARMS); break;
            case A_APPEAR: host.openSheet(Panels.K_APPEARANCE); break;
            case A_SET_CAL: host.openSheet(Panels.K_CAL); break;
            case A_TODAY: calToday(); break;
            case A_SET_PF: host.openSheet(Panels.K_PF); break;
            case A_SET_SW: host.openSheet(Panels.K_SW); break;
            default: host.openSheet(Panels.K_GLOBAL);
        }
    }

    // ------------------------------------------------------------ layout
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { rebuild(); }

    private void doLayout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        boolean land = w > h, tl = mode != M_CLOCK && mode != M_CAL, alarm = mode == M_ALARM;
        float inset = cornerR * 0.29f;
        cornerPath.reset();
        if (cornerR > 0) {
            cornerPath.moveTo(0, 0);
            cornerPath.lineTo(cornerR, 0);
            cornerPath.arcTo(new RectF(0, 0, 2 * cornerR, 2 * cornerR), 270, -90);
            cornerPath.close();
        }
        for (int i = 0; i < 3; i++) {   // page dots
            float cx = w / 2f + (i - 1) * 16 * dp, cy = 10 * dp + inset * 0.3f;
            dot[i].set(cx - 11 * dp, cy - 11 * dp, cx + 11 * dp, cy + 11 * dp);
        }
        float mg = Math.min(w, h) * (tl ? 0.035f : 0.05f), gap = mg;
        float leftRes = 0, rightRes = 0, topRes = 0, botRes = 0, btnTop = h;   // space taken by toggles / buttons / HUD
        nBtn = 0;
        hasTgl = tl && !alarm;
        if (tl) {
            topRes = (land ? (showBat ? 64 : 56) : (showBat ? 100 : 92)) * dp + inset * 0.5f;
            float ts = 40 * dp;
            if (alarm) {   // no toggle icons while editing an alarm
            } else if (!land) {   // two round toggle icons, top centre
                float y0 = 20 * dp + inset * 0.3f;
                tgl[0].set(w / 2f - ts - 6 * dp, y0, w / 2f - 6 * dp, y0 + ts);
                tgl[1].set(w / 2f + 6 * dp, y0, w / 2f + 6 * dp + ts, y0 + ts);
            } else {       // landscape: toggle icons on the left, exactly at the vertical middle of the screen
                float x0 = 12 * dp + inset * 0.5f, cy = h / 2f;
                tgl[0].set(x0, cy - ts - 6 * dp, x0 + ts, cy - 6 * dp);
                tgl[1].set(x0, cy + 6 * dp, x0 + ts, cy + 6 * dp + ts);
                leftRes = 64 * dp;
            }
            int[] ids;
            if (alarm) ids = editNew ? new int[]{B_ACANCEL, B_ALABEL, B_ASOUND, B_ASAVE} : new int[]{B_ACANCEL, B_ALABEL, B_ASOUND, B_ADEL, B_ASAVE};
            else if (mode == M_POMO) ids = new int[]{B_PRESET, B_START, B_SKIP, B_STOP};
            else if (mode == M_FLOW) ids = new int[]{B_FLOW, B_FEND};
            else if (mode == M_STOP) ids = new int[]{B_SWGO, B_LAP, B_SWRST, B_LAPS};
            else ids = new int[]{B_TGO, B_TRST};
            float bh = 44 * dp, g = 10 * dp, iw = 60 * dp, presetW = 120 * dp;   // every icon button has exactly the same size
            if (alarm && !land) iw = Math.min(iw, (w - 2 * mg - (ids.length - 1) * g) / ids.length);
            if (!land || (btnPos == 0 && !alarm)) {   // buttons in a centred row at the bottom (always in portrait)
                float by = h - 20 * dp - bh - inset * 0.5f, total = (ids.length - 1) * g;
                for (int id : ids) total += id == B_PRESET ? presetW : iw;
                float x = (w - total) / 2f;
                btnTop = by;
                botRes = h - (by - 14 * dp);
                for (int i = 0; i < ids.length; i++) {
                    float bw = ids[i] == B_PRESET ? presetW : iw;
                    btn[i].set(x, by, x + bw, by + bh);
                    btnId[i] = ids[i];
                    x += bw + g;
                }
            } else {                      // landscape: buttons in a column on the left or right, centred in it
                float colW = (alarm ? 84 : 170) * dp, baseLeft = leftRes;
                boolean leftSide = btnPos == 1 && !alarm;
                if (leftSide) leftRes = baseLeft + colW; else rightRes = colW;
                float ccx = leftSide ? baseLeft + colW / 2f : w - colW / 2f - inset * 0.25f;
                float totalH = ids.length * bh + (ids.length - 1) * g;
                float y = Math.max(topRes, (h - totalH) / 2f);
                for (int i = 0; i < ids.length; i++) {
                    float bw = ids[i] == B_PRESET ? presetW : iw;
                    btn[i].set(ccx - bw / 2f, y, ccx + bw / 2f, y + bh);
                    btnId[i] = ids[i];
                    y += bh + g;
                }
            }
            if (alarm && land) {   // landscape: weekday chips in a column on the left, buttons on the right, tiles in the middle
                float cs = Math.min(34 * dp, (h - topRes - mg - 36 * dp) / 7f), tot = 7 * cs + 36 * dp, cx0 = 14 * dp + inset * 0.5f, cy0 = Math.max(topRes, (h - tot) / 2f);
                for (int i = 0; i < 7; i++) chip[i].set(cx0, cy0 + i * (cs + 6 * dp), cx0 + cs, cy0 + i * (cs + 6 * dp) + cs);
                leftRes = Math.max(leftRes, cx0 + cs + 10 * dp);
            } else if (alarm) {   // portrait: weekday chips above the buttons
                float cs = Math.min(36 * dp, (w - 2 * mg - 48 * dp) / 7f), tot = 7 * cs + 48 * dp, cx0 = (w - tot) / 2f, cy0 = btnTop - 14 * dp - cs;
                for (int i = 0; i < 7; i++) chip[i].set(cx0 + i * (cs + 8 * dp), cy0, cx0 + i * (cs + 8 * dp) + cs, cy0 + cs);
                botRes = Math.max(botRes, h - (cy0 - 12 * dp));
            }
            nBtn = ids.length;
        }
        // the tiles are centred on the middle of the screen: reserve the same space on both sides
        float sideRes = Math.max(leftRes, rightRes), vRes = Math.max(topRes, botRes);
        float availW = w - 2 * sideRes, availH = h - 2 * vRes, side, cap, scale = getScale();
        if (!land) {
            side = Math.max(10, Math.min(availW - 2 * mg, (availH - gap - 2 * mg) / 2f));
            cap = Math.min(w - mg, (h - gap - mg) / 2f);     // sizes above 100% may grow up to the screen edge
            side = Math.min(side * scale, cap);
            float x = (w - side) / 2f, y0 = (h - 2 * side - gap) / 2f;
            hr.set(x, y0, x + side, y0 + side);
            mr.set(x, y0 + side + gap, x + side, y0 + 2 * side + gap);
        } else {
            side = Math.max(10, Math.min((availW - gap - 2 * mg) / 2f, availH - 2 * mg));
            cap = Math.min((w - gap - mg) / 2f, h - mg);
            side = Math.min(side * scale, cap);
            float x0 = (w - 2 * side - gap) / 2f, y0 = (h - side) / 2f;
            hr.set(x0, y0, x0 + side, y0 + side);
            mr.set(x0 + side + gap, y0, x0 + 2 * side + gap, y0 + side);
        }
        corner = side * 0.12f;
        splitGap = Math.max(3 * dp, side * 0.012f);
        digit.setTextSize(side * 0.62f * fontScale);
        float tw = digit.measureText("88"), maxW = side * (fontScale > 1f ? 0.94f : 0.86f);
        if (tw > maxW) digit.setTextSize(digit.getTextSize() * maxW / tw);
        Rect b = new Rect();
        digit.getTextBounds("8", 0, 1, b);
        digitOff = -(b.top + b.bottom) / 2f;
        small.setTextSize(side * 0.075f);

        // icon bar (appears on tap)
        int[] ids = alarm ? new int[0] : mode == M_CAL ? new int[]{A_SET_CAL, A_TODAY} : mode == M_CLOCK ? new int[]{A_SET_CLOCK, A_ALARM, A_APPEAR, A_GLOBAL}
                : (mode <= M_FLOW ? new int[]{A_SET_PF} : new int[]{A_SET_SW});
        nBar = ids.length;
        float is = 48 * dp, ig = 8 * dp, pad = 10 * dp, bw = nBar * is + (nBar - 1) * ig + 2 * pad, bh = is + 2 * pad;
        float bx = (w - bw) / 2f, by = h - 24 * dp - bh - inset * 0.5f;
        if (tl && (!land || btnPos == 0)) by = btnTop - 12 * dp - bh;
        barBg.set(bx, by, bx + bw, by + bh);
        for (int i = 0; i < nBar; i++) {
            barAct[i] = ids[i];
            barR[i].set(bx + pad + i * (is + ig), by + pad, bx + pad + i * (is + ig) + is, by + pad + is);
        }
        if (mode == M_CAL) layoutCalendar(w, h, inset);
    }

    // ------------------------------------------------------------ background + colours
    private void drawImage(Canvas c, int w, int h) {
        int sw = src.getWidth(), sh = src.getHeight();
        Matrix m = new Matrix();
        switch (pos) {
            case 1: m.setScale((float) w / sw, (float) h / sh); break;
            case 2: {
                float s = Math.min((float) w / sw, (float) h / sh);
                m.setScale(s, s); m.postTranslate((w - sw * s) / 2f, (h - sh * s) / 2f);
                c.drawColor(0xFF000000);
                break;
            }
            case 3: m.setTranslate((w - sw) / 2f, (h - sh) / 2f); c.drawColor(0xFF000000); break;
            case 4: {
                Paint p = new Paint();
                p.setShader(new BitmapShader(src, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                c.drawRect(0, 0, w, h, p);
                return;
            }
            default: {
                float s = Math.max((float) w / sw, (float) h / sh);
                m.setScale(s, s); m.postTranslate((w - sw * s) / 2f, (h - sh * s) / 2f);
            }
        }
        c.drawBitmap(src, m, imgP);
    }

    private void rebuild() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        doLayout(w, h);
        full.set(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        boolean image = false;
        if (look == Prefs.A_LIGHT) c.drawColor(0xFFE6E6E6);
        else if (look == Prefs.A_CUSTOM) c.drawColor(ovBg != 0 ? ovBg : 0xFF1E2430);
        else if (src != null && look >= Prefs.A_WALLHAVEN) { drawImage(c, w, h); image = true; }
        else c.drawColor(0xFF000000);
        bg = b;

        int avg = ColorUtil.avg(b), tile, dig;
        if (look == Prefs.A_LIGHT) { tile = 0xFFFFFFFF; dig = 0xFF2B2B2B; }
        else if (look == Prefs.A_CUSTOM || image) { tile = ColorUtil.accentTile(b); dig = 0; }
        else { tile = 0xFF212121; dig = 0xFFB0B0B0; }
        if (ovTile != 0) { tile = ovTile; if (!(look == Prefs.A_CUSTOM || image)) dig = 0; }
        if (ovDigit != 0) dig = ovDigit; else if (dig == 0) dig = ColorUtil.digitFor(tile, avg, tileAlpha);
        tileColor = tile; digitColor = dig;
        Prefs.put(getContext(), "theme_tile", tile);
        Prefs.put(getContext(), "theme_digit", dig);
        hudColor = ColorUtil.lum(avg) < 0.45 ? 0xFFFFFFFF : 0xFF1A1A1A;
        float[] t = new float[3];
        Color.colorToHSV(tile, t);
        accent = t[1] > 0.1f ? Color.HSVToColor(new float[]{t[0], 0.45f, 1f}) : 0xFF80CBC4;

        blurBmp = null;
        if (tileAlpha < 0.99f && blurR > 0) {   // computed ONCE, on a ~1/6 size copy
            int sw = Math.max(8, w / 6), sh = Math.max(8, h / 6);
            Bitmap s = Bitmap.createScaledBitmap(b, sw, sh, true);
            int[] px = new int[sw * sh];
            s.getPixels(px, 0, sw, 0, 0, sw, sh);
            int r = Math.max(1, blurR / 2);
            ColorUtil.boxBlur(px, sw, sh, r);
            ColorUtil.boxBlur(px, sw, sh, r);
            Bitmap o = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            o.setPixels(px, 0, sw, 0, 0, sw, sh);
            blurBmp = o;
        }
        invalidate();
    }

    // ------------------------------------------------------------ time / timers
    private static String two(long v) { return v < 10 ? "0" + v : "" + v; }

    private void beep() {
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 90);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 700);
            postDelayed(new Runnable() { public void run() { tg.release(); } }, 1200);
        } catch (Exception ignored) { }
    }

    private void tick() {
        handler.removeCallbacks(tickR);
        if (fmtDate == null) readPrefs();
        Context c = getContext();
        Calendar cal = Calendar.getInstance();
        long now = cal.getTimeInMillis();
        boolean h24 = hfmt == 1;
        int hh = cal.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
        if (!h24 && hh == 0) hh = 12;
        String hs = two(hh), ms = two(cal.get(Calendar.MINUTE)), mk = hs + ms;
        if (!mk.equals(minKey)) {
            minKey = mk;
            dateS = fmtDate.format(cal.getTime());
            dayS = fmtDay.format(cal.getTime());
            smallTime = fmtSmall.format(cal.getTime());
            bellText = Alarms.nextText(c, h24);
            if (shift) {
                int idx = (int) ((now / 180000L) % 9);
                shiftDx = (int) (((idx % 3) - 1) * 6 * dp);
                shiftDy = (int) (((idx / 3) - 1) * 6 * dp);
            } else { shiftDx = shiftDy = 0; }
        }
        ampm = h24 ? "" : (cal.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM");
        sec = showSec ? two(cal.get(Calendar.SECOND)) : "";

        String n1, n2;
        boolean live;
        overrun = false;
        redDigits = false;
        lineText = "";
        if (mode == M_CLOCK) {
            n1 = hs; n2 = ms; u1 = u2 = ""; stateLabel = ""; live = showSec;
        } else if (mode == M_CAL) {
            n1 = ""; n2 = ""; u1 = u2 = ""; stateLabel = ""; live = false;
        } else if (mode == M_ALARM && editAlarm != null) {   // alarm time shown on the flip tiles
            int ah = editAlarm.h;
            n1 = two(h24 ? ah : (ah % 12 == 0 ? 12 : ah % 12));
            n2 = two(editAlarm.m);
            u1 = "HOUR"; u2 = "MIN";
            ampm = h24 ? "" : (ah >= 12 ? "PM" : "AM");
            stateLabel = (editNew ? "NEW ALARM" : "ALARM") + (editAlarm.label.isEmpty() ? "" : "  ·  " + editAlarm.label);
            stateColor = accent;
            lineText = Panels.daysText(editAlarm.days) + "  ·  " + (editAlarm.sound.isEmpty() ? "Default sound" : editAlarm.sound.equals("file") ? "Local file" : "System sound");
            live = false;
        } else {
            long v;
            boolean countdown;
            if (mode == M_POMO) {
                if (Timers.pAdvance(c, now)) { beep(); TimerAlerts.sync(c); }
                int s = Timers.pState(c);
                boolean pz = Timers.pPaused(c);
                v = Timers.pRemaining(c, now);
                countdown = true;
                live = s != 0 && !pz;
                rounds = Prefs.i(c, "tm_round", 0);
                if (s == 0) { stateLabel = "READY"; stateColor = hudColor; }
                else if (s == 1) { stateLabel = pz ? "FOCUS · PAUSED" : "FOCUS"; stateColor = 0xFFFF8A65; }
                else { String bn = Timers.pLong(c) ? "LONG BREAK" : "BREAK"; stateLabel = pz ? bn + " · PAUSED" : bn; stateColor = 0xFF69F0AE; }
                long tm = Timers.todayMs(c) / 60000;
                lineText = (rounds > 0 ? "Round " + rounds + "  ·  " : "") + "Today " + (tm >= 60 ? (tm / 60) + "h " : "") + (tm % 60) + "m";
            } else if (mode == M_FLOW) {
                int s = Timers.fState(c);
                v = s == 0 ? 0 : (s == 1 ? Timers.fElapsed(c, now) : Timers.fBreakRem(c, now));
                countdown = s == 2;
                live = s != 0;
                overrun = s == 2 && v < 0;
                redDigits = overrun;
                if (s == 0) { stateLabel = "READY"; stateColor = hudColor; }
                else if (s == 1) { stateLabel = "FLOW"; stateColor = 0xFF4FC3F7; }
                else if (overrun) { stateLabel = "BREAK OVERRUN"; stateColor = 0xFFFF5252; }
                else { stateLabel = "BREAK FLOW"; stateColor = 0xFF69F0AE; }
                if (overrun && !overrunBeeped) { overrunBeeped = true; beep(); }
                if (!overrun) overrunBeeped = false;
                long tm = Timers.todayMs(c) / 60000;
                lineText = "Today " + (tm >= 60 ? (tm / 60) + "h " : "") + (tm % 60) + "m";
            } else if (mode == M_STOP) {
                int s = Timers.swState(c);
                v = Timers.swElapsed(c, now);
                countdown = false;
                live = s == 1;
                if (s == 0) { stateLabel = "READY"; stateColor = hudColor; }
                else if (s == 1) { stateLabel = "RUNNING"; stateColor = 0xFF4FC3F7; }
                else { stateLabel = "PAUSED"; stateColor = 0xFFFFD54F; }
                lineText = Timers.lapLine(c);
            } else {
                if (Timers.tmAdvance(c, now)) { if (Prefs.b(c, "tm_tbeep", true)) beep(); TimerAlerts.sync(c); }
                int s = Timers.tmState(c);
                v = Timers.tmRemaining(c, now);
                countdown = true;
                live = s == 1;
                redDigits = s == 3;
                if (s == 0) { stateLabel = "SET TIME"; stateColor = hudColor; lineText = "Slide up or down on a tile"; }
                else if (s == 1) { stateLabel = "TIMER"; stateColor = 0xFFFF8A65; }
                else if (s == 2) { stateLabel = "PAUSED"; stateColor = 0xFFFFD54F; }
                else { stateLabel = "TIME'S UP"; stateColor = 0xFFFF5252; }
            }
            long secs = countdown ? (v < 0 ? (-v) / 1000 : (v + 999) / 1000) : v / 1000;
            if (secs >= 6000) { n1 = two(secs / 3600); n2 = two(secs % 3600 / 60); u1 = "HR"; u2 = "MIN"; }
            else { n1 = two(secs / 60); n2 = two(secs % 60); u1 = "MIN"; u2 = "SEC"; }
        }

        boolean first = t1Now.isEmpty();
        if (first || !n1.equals(t1Now) || !n2.equals(t2Now)) {
            f1 = !first && !n1.equals(t1Now);
            f2 = !first && !n2.equals(t2Now);
            t1Old = t1Now; t2Old = t2Now; t1Now = n1; t2Now = n2;
            if (f1 || f2) flipStart = SystemClock.uptimeMillis();
        }
        invalidate();
        long period = live ? 1000 : 60000;
        handler.postDelayed(tickR, period - (now % period) + 5);
    }

    // ------------------------------------------------------------ drawing
    private void drawText(Canvas c, String t, RectF r, int part) {
        c.save();
        if (part == 1) c.clipRect(r.left, r.top, r.right, r.centerY());
        else if (part == 2) c.clipRect(r.left, r.centerY(), r.right, r.bottom);
        digit.setColor(drawDigit);
        c.drawText(t, r.centerX(), r.centerY() + digitOff, digit);
        c.restore();
    }

    private void drawFace(Canvas c, RectF r) {
        if (blurBmp != null && tileAlpha < 0.99f) {
            c.save();
            clipPath.reset();
            clipPath.addRoundRect(r, corner, corner, Path.Direction.CW);
            c.clipPath(clipPath);
            c.translate(-shiftDx, -shiftDy);
            c.drawBitmap(blurBmp, null, full, imgP);
            c.restore();
        }
        tileP.setColor(tileColor);
        tileP.setAlpha((int) (tileAlpha * 255));
        c.drawRoundRect(r, corner, corner, tileP);
    }

    private void flap(Canvas c, RectF r, String t, boolean top, float sy) {
        if (sy <= 0.01f) return;
        float cy = r.centerY();
        c.save();
        c.scale(1, sy, r.centerX(), cy);
        if (top) c.clipRect(r.left, r.top, r.right, cy); else c.clipRect(r.left, cy, r.right, r.bottom);
        tileP.setColor(tileColor);
        tileP.setAlpha(255);
        c.drawRoundRect(r, corner, corner, tileP);
        drawText(c, t, r, 0);
        c.restore();
    }

    private void drawTile(Canvas c, RectF r, String nw, String old, float p) {
        drawFace(c, r);
        if (p >= 1f) drawText(c, nw, r, 0);
        else {
            drawText(c, nw, r, 1);
            drawText(c, old, r, 2);
            if (p < 0.5f) flap(c, r, old, true, 1 - 2 * p); else flap(c, r, nw, false, 2 * (p - 0.5f));
        }
        if (bg != null) {   // real split between the halves: copy the background back over a thin strip
            float cy = r.centerY(), g = splitGap / 2f;
            srcR.set((int) (r.left + shiftDx), (int) (cy - g + shiftDy), (int) (r.right + shiftDx), (int) (cy + g + shiftDy));
            dstR.set(r.left, cy - g, r.right, cy + g);
            c.drawBitmap(bg, srcR, dstR, null);
        }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (bg != null) c.drawBitmap(bg, 0, 0, null); else c.drawColor(0xFF000000);
        float p = 1f;
        if (flipStart > 0) {
            p = (SystemClock.uptimeMillis() - flipStart) / (float) FLIP_MS;
            if (p >= 1f) { p = 1f; f1 = f2 = false; flipStart = 0; }
            else postInvalidateOnAnimation();
        }
        drawDigit = redDigits ? 0xFFFF6B6B : digitColor;
        boolean inTrans = false;
        if (transStart > 0 && snap != null) {
            float t = (SystemClock.uptimeMillis() - transStart) / (float) TRANS_MS;
            if (t >= 1f) { transStart = 0; snap.recycle(); snap = null; }
            else {
                inTrans = true;
                drawTransition(c, w, h, t * t * (3f - 2f * t), p);   // smooth start and stop
                postInvalidateOnAnimation();
            }
        }
        if (!inTrans) drawContent(c, p);

        if (showBat && batPct >= 0) drawBattery(c);
        if (mode == M_CLOCK && !bellText.isEmpty()) drawBell(c);
        drawDots(c);
        drawBar(c);
        drawBrightness(c);
        drawGlow(c);
        drawCorners(c);
    }

    /** Everything that belongs to the current page (tiles, labels, buttons or the calendar). */
    private void drawContent(Canvas c, float p) {
        if (mode == M_CAL) { drawCalendar(c); return; }
        c.save();
        c.translate(shiftDx, shiftDy);
        drawTile(c, hr, t1Now, t1Old, f1 ? p : 1f);
        drawTile(c, mr, t2Now, t2Old, f2 ? p : 1f);
        small.setColor((drawDigit & 0x00FFFFFF) | 0xCC000000);
        float pad = hr.height() * 0.06f, ty = hr.height() * 0.115f;
        if (mode == M_CLOCK) {
            small.setTextAlign(Paint.Align.CENTER);
            if (showDate) c.drawText(dateS, hr.centerX(), hr.top + ty, small);
            if (showDay) c.drawText(dayS, mr.centerX(), mr.top + ty, small);
            small.setTextAlign(Paint.Align.LEFT);
            if (!ampm.isEmpty()) c.drawText(ampm, hr.left + pad, hr.bottom - pad, small);
            small.setTextAlign(Paint.Align.RIGHT);
            if (!sec.isEmpty()) {
                float old = small.getTextSize();
                small.setTextSize(old * 1.3f);
                c.drawText(sec, mr.right - pad, mr.bottom - pad, small);
                small.setTextSize(old);
            }
        } else {
            small.setTextAlign(Paint.Align.CENTER);
            c.drawText(u1, hr.centerX(), hr.top + ty, small);
            c.drawText(u2, mr.centerX(), mr.top + ty, small);
            if (mode == M_ALARM && !ampm.isEmpty()) { small.setTextAlign(Paint.Align.LEFT); c.drawText(ampm, hr.left + pad, hr.bottom - pad, small); }
            if (overrun) {   // minus sign
                Paint m = new Paint(Paint.ANTI_ALIAS_FLAG);
                m.setColor(0xFFFF6B6B);
                c.drawRoundRect(new RectF(hr.left + pad, hr.bottom - pad - 5 * dp, hr.left + pad + 20 * dp, hr.bottom - pad), 2 * dp, 2 * dp, m);
            }
        }
        c.restore();
        drawHud(c);
    }

    private void drawHud(Canvas c) {
        float inset = cornerR * 0.29f, w = getWidth();
        boolean land = w > getHeight();
        hudP.setColor(stateColor);
        hudP.setTextSize(16 * dp);
        hudP.setLetterSpacing(0.12f);
        hudP.setTextAlign(Paint.Align.CENTER);
        float cx = w / 2f;
        c.drawText(stateLabel, cx, (land ? 34 : 76) * dp + inset * 0.3f, hudP);
        hudP.setLetterSpacing(0f);
        hudP.setColor((hudColor & 0x00FFFFFF) | 0xAA000000);
        hudP.setTextSize(12 * dp);
        c.drawText(lineText, cx, (land ? 52 : 92) * dp + inset * 0.3f, hudP);
        if (mode == M_ALARM) drawChips(c);
        for (int i = 0; i < nBtn; i++) drawButton(c, btn[i], btnId[i], btnId[i] == B_START || btnId[i] == B_FLOW || btnId[i] == B_SWGO || btnId[i] == B_TGO || btnId[i] == B_ASAVE, btnId[i] == pressedId);
        if (hasTgl) {
            int sel = (mode == M_POMO || mode == M_STOP) ? 0 : 1;
            int[] ic = mode <= M_FLOW ? new int[]{IC_TOMATO, IC_WAVE} : new int[]{IC_WATCH, IC_GLASS};
            for (int i = 0; i < 2; i++) {
                float r = tgl[i].width() / 2f;
                btnP.setStyle(Paint.Style.FILL);
                btnP.setColor(i == sel ? digitColor : tileColor);
                c.drawCircle(tgl[i].centerX(), tgl[i].centerY(), r, btnP);
                drawIcon(c, ic[i], tgl[i].centerX(), tgl[i].centerY(), r * 0.5f, i == sel ? tileColor : digitColor);
            }
        }
    }

    private static final int G_PLAY = 1, G_PAUSE = 2, G_SKIP = 3, G_STOP = 4, G_CUP = 5, G_FLAG = 6, G_RESET = 7, G_CHECK = 8, G_LIST = 9, G_TAG = 10, G_NOTE = 11, G_TRASH = 12, G_CLOSE = 13;

    private int glyphFor(int id) {
        Context c = getContext();
        switch (id) {
            case B_START: return Timers.pState(c) == 0 || Timers.pPaused(c) ? G_PLAY : G_PAUSE;
            case B_SKIP: return G_SKIP;
            case B_STOP: return G_STOP;
            case B_FLOW: return Timers.fState(c) == 1 ? G_CUP : G_PLAY;      // cup = take a break
            case B_FEND: return G_CHECK;
            case B_SWGO: return Timers.swState(c) == 1 ? G_PAUSE : G_PLAY;
            case B_LAP: return G_FLAG;
            case B_LAPS: return G_LIST;
            case B_ASAVE: return G_CHECK;
            case B_ALABEL: return G_TAG;
            case B_ASOUND: return G_NOTE;
            case B_ADEL: return G_TRASH;
            case B_ACANCEL: return G_CLOSE;
            case B_SWRST: return G_RESET;
            case B_TGO: { int s = Timers.tmState(c); return s == 1 ? G_PAUSE : (s == 3 ? G_RESET : G_PLAY); }
            default: return G_RESET;
        }
    }

    private void drawButton(Canvas c, RectF r, int id, boolean primary, boolean pressed) {
        c.save();
        if (pressed) c.scale(0.94f, 0.94f, r.centerX(), r.centerY());   // springy press feedback
        btnP.setStyle(Paint.Style.FILL);
        btnP.setColor(primary ? digitColor : tileColor);
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, btnP);
        int col = primary ? tileColor : digitColor;
        if (id == B_PRESET) {   // the only text button: it shows the focus / rest minutes
            btnP.setColor(col);
            btnP.setTextSize(15 * dp);
            btnP.setTextAlign(Paint.Align.CENTER);
            Context cx = getContext();
            c.drawText(Timers.focusMin(cx) + " / " + Timers.breakMin(cx) + " min ▲", r.centerX(), r.centerY() - (btnP.ascent() + btnP.descent()) / 2f, btnP);
        } else {
            drawGlyph(c, glyphFor(id), r.centerX(), r.centerY(), r.height() * 0.32f, col);
        }
        c.restore();
    }

    private void drawGlyph(Canvas c, int g, float cx, float cy, float r, int col) {
        iconP.setColor(col);
        iconP.setStrokeWidth(Math.max(1.8f * dp, r * 0.16f));
        iconP.setStrokeCap(Paint.Cap.ROUND);
        iconP.setStrokeJoin(Paint.Join.ROUND);
        Path p = new Path();
        switch (g) {
            case G_PLAY:
                iconP.setStyle(Paint.Style.FILL_AND_STROKE);
                p.moveTo(cx - 0.4f * r, cy - 0.6f * r); p.lineTo(cx + 0.6f * r, cy); p.lineTo(cx - 0.4f * r, cy + 0.6f * r); p.close();
                c.drawPath(p, iconP);
                break;
            case G_PAUSE:
                iconP.setStyle(Paint.Style.FILL);
                c.drawRoundRect(new RectF(cx - 0.55f * r, cy - 0.6f * r, cx - 0.15f * r, cy + 0.6f * r), 0.1f * r, 0.1f * r, iconP);
                c.drawRoundRect(new RectF(cx + 0.15f * r, cy - 0.6f * r, cx + 0.55f * r, cy + 0.6f * r), 0.1f * r, 0.1f * r, iconP);
                break;
            case G_SKIP:
                iconP.setStyle(Paint.Style.FILL_AND_STROKE);
                p.moveTo(cx - 0.55f * r, cy - 0.55f * r); p.lineTo(cx + 0.35f * r, cy); p.lineTo(cx - 0.55f * r, cy + 0.55f * r); p.close();
                c.drawPath(p, iconP);
                c.drawLine(cx + 0.6f * r, cy - 0.55f * r, cx + 0.6f * r, cy + 0.55f * r, iconP);
                break;
            case G_STOP:
                iconP.setStyle(Paint.Style.FILL);
                c.drawRoundRect(new RectF(cx - 0.5f * r, cy - 0.5f * r, cx + 0.5f * r, cy + 0.5f * r), 0.15f * r, 0.15f * r, iconP);
                break;
            case G_CUP:
                iconP.setStyle(Paint.Style.STROKE);
                p.moveTo(cx - 0.55f * r, cy - 0.2f * r); p.lineTo(cx + 0.35f * r, cy - 0.2f * r);
                p.lineTo(cx + 0.25f * r, cy + 0.5f * r); p.lineTo(cx - 0.45f * r, cy + 0.5f * r); p.close();
                c.drawPath(p, iconP);
                c.drawArc(new RectF(cx + 0.15f * r, cy - 0.1f * r, cx + 0.7f * r, cy + 0.35f * r), -90, 180, false, iconP);
                c.drawLine(cx - 0.15f * r, cy - 0.5f * r, cx - 0.15f * r, cy - 0.75f * r, iconP);
                break;
            case G_FLAG:
                iconP.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - 0.45f * r, cy - 0.7f * r, cx - 0.45f * r, cy + 0.7f * r, iconP);
                iconP.setStyle(Paint.Style.FILL_AND_STROKE);
                p.moveTo(cx - 0.45f * r, cy - 0.7f * r); p.lineTo(cx + 0.6f * r, cy - 0.35f * r); p.lineTo(cx - 0.45f * r, cy); p.close();
                c.drawPath(p, iconP);
                break;
            case G_CLOSE:
                iconP.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - 0.5f * r, cy - 0.5f * r, cx + 0.5f * r, cy + 0.5f * r, iconP);
                c.drawLine(cx + 0.5f * r, cy - 0.5f * r, cx - 0.5f * r, cy + 0.5f * r, iconP);
                break;
            case G_TRASH:
                iconP.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - 0.65f * r, cy - 0.5f * r, cx + 0.65f * r, cy - 0.5f * r, iconP);
                c.drawLine(cx - 0.2f * r, cy - 0.5f * r, cx - 0.2f * r, cy - 0.75f * r, iconP);
                c.drawLine(cx + 0.2f * r, cy - 0.5f * r, cx + 0.2f * r, cy - 0.75f * r, iconP);
                c.drawLine(cx - 0.2f * r, cy - 0.75f * r, cx + 0.2f * r, cy - 0.75f * r, iconP);
                p.moveTo(cx - 0.5f * r, cy - 0.5f * r); p.lineTo(cx - 0.4f * r, cy + 0.7f * r); p.lineTo(cx + 0.4f * r, cy + 0.7f * r); p.lineTo(cx + 0.5f * r, cy - 0.5f * r);
                c.drawPath(p, iconP);
                break;
            case G_NOTE:
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - 0.3f * r, cy + 0.5f * r, 0.3f * r, iconP);
                iconP.setStyle(Paint.Style.STROKE);
                p.moveTo(cx - 0.02f * r, cy + 0.45f * r); p.lineTo(cx - 0.02f * r, cy - 0.65f * r); p.lineTo(cx + 0.55f * r, cy - 0.4f * r);
                c.drawPath(p, iconP);
                break;
            case G_TAG:
                iconP.setStyle(Paint.Style.STROKE);
                p.moveTo(cx - 0.65f * r, cy - 0.5f * r); p.lineTo(cx + 0.1f * r, cy - 0.5f * r); p.lineTo(cx + 0.7f * r, cy); p.lineTo(cx + 0.1f * r, cy + 0.5f * r); p.lineTo(cx - 0.65f * r, cy + 0.5f * r); p.close();
                c.drawPath(p, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - 0.3f * r, cy, 0.1f * r, iconP);
                break;
            case G_LIST:
                iconP.setStyle(Paint.Style.STROKE);
                for (int i = -1; i <= 1; i++) c.drawLine(cx - 0.25f * r, cy + i * 0.5f * r, cx + 0.65f * r, cy + i * 0.5f * r, iconP);
                iconP.setStyle(Paint.Style.FILL);
                for (int i = -1; i <= 1; i++) c.drawCircle(cx - 0.65f * r, cy + i * 0.5f * r, 0.1f * r, iconP);
                break;
            case G_CHECK:
                iconP.setStyle(Paint.Style.STROKE);
                p.moveTo(cx - 0.6f * r, cy); p.lineTo(cx - 0.15f * r, cy + 0.45f * r); p.lineTo(cx + 0.65f * r, cy - 0.45f * r);
                c.drawPath(p, iconP);
                break;
            default: {   // reset: circular arrow
                iconP.setStyle(Paint.Style.STROKE);
                c.drawArc(new RectF(cx - 0.6f * r, cy - 0.6f * r, cx + 0.6f * r, cy + 0.6f * r), -50, 280, false, iconP);
                float ex = cx - 0.386f * r, ey = cy - 0.46f * r;   // end of the arc (230 degrees)
                iconP.setStyle(Paint.Style.FILL);
                p.moveTo(ex + 0.3f * r, ey - 0.25f * r); p.lineTo(ex + 0.16f * r, ey + 0.25f * r); p.lineTo(ex - 0.2f * r, ey - 0.2f * r); p.close();
                c.drawPath(p, iconP);
            }
        }
    }

    private void drawIcon(Canvas c, int id, float cx, float cy, float r, int col) {
        iconP.setColor(col);
        iconP.setStyle(Paint.Style.STROKE);
        iconP.setStrokeWidth(Math.max(1.6f * dp, r * 0.15f));
        iconP.setStrokeCap(Paint.Cap.ROUND);
        iconP.setStrokeJoin(Paint.Join.ROUND);
        switch (id) {
            case IC_GEAR: {
                c.drawCircle(cx, cy, r * 0.42f, iconP);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(cx + (float) Math.cos(a) * r * 0.64f, cy + (float) Math.sin(a) * r * 0.64f,
                            cx + (float) Math.cos(a) * r * 0.9f, cy + (float) Math.sin(a) * r * 0.9f, iconP);
                }
                break;
            }
            case IC_COG: {
                Path p = new Path();
                float ro = 0.92f * r, ri = 0.68f * r;
                double[] da = {-14, -8, 8, 14};
                float[] rr = {ri, ro, ro, ri};
                for (int i = 0; i < 8; i++)
                    for (int k = 0; k < 4; k++) {
                        double t = i * Math.PI / 4 + Math.toRadians(da[k]);
                        float x = cx + (float) Math.cos(t) * rr[k], y = cy + (float) Math.sin(t) * rr[k];
                        if (i == 0 && k == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                p.close();
                c.drawPath(p, iconP);
                c.drawCircle(cx, cy, 0.3f * r, iconP);
                break;
            }
            case IC_CALENDAR: {
                c.drawRoundRect(new RectF(cx - 0.8f * r, cy - 0.7f * r, cx + 0.8f * r, cy + 0.8f * r), 0.2f * r, 0.2f * r, iconP);
                c.drawLine(cx - 0.8f * r, cy - 0.2f * r, cx + 0.8f * r, cy - 0.2f * r, iconP);
                c.drawLine(cx - 0.4f * r, cy - 0.95f * r, cx - 0.4f * r, cy - 0.5f * r, iconP);
                c.drawLine(cx + 0.4f * r, cy - 0.95f * r, cx + 0.4f * r, cy - 0.5f * r, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + 0.35f * r, 0.18f * r, iconP);
                break;
            }
            case IC_BELL: {
                Path p = new Path();
                p.moveTo(cx - 0.75f * r, cy + 0.5f * r);
                p.lineTo(cx - 0.55f * r, cy + 0.35f * r);
                p.quadTo(cx - 0.55f * r, cy - 0.75f * r, cx, cy - 0.75f * r);
                p.quadTo(cx + 0.55f * r, cy - 0.75f * r, cx + 0.55f * r, cy + 0.35f * r);
                p.lineTo(cx + 0.75f * r, cy + 0.5f * r);
                p.close();
                c.drawPath(p, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + 0.82f * r, 0.15f * r, iconP);
                break;
            }
            case IC_IMAGE: {
                c.drawRoundRect(new RectF(cx - 0.85f * r, cy - 0.65f * r, cx + 0.85f * r, cy + 0.65f * r), 0.2f * r, 0.2f * r, iconP);
                Path p = new Path();
                p.moveTo(cx - 0.85f * r, cy + 0.4f * r);
                p.lineTo(cx - 0.3f * r, cy - 0.1f * r);
                p.lineTo(cx + 0.05f * r, cy + 0.25f * r);
                p.lineTo(cx + 0.35f * r, cy - 0.02f * r);
                p.lineTo(cx + 0.85f * r, cy + 0.45f * r);
                c.drawPath(p, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx + 0.4f * r, cy - 0.32f * r, 0.13f * r, iconP);
                break;
            }
            case IC_SLIDERS: {
                float[] ys = {-0.55f, 0f, 0.55f}, xs = {-0.3f, 0.4f, -0.1f};
                for (int i = 0; i < 3; i++) {
                    iconP.setStyle(Paint.Style.STROKE);
                    c.drawLine(cx - 0.85f * r, cy + ys[i] * r, cx + 0.85f * r, cy + ys[i] * r, iconP);
                    iconP.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx + xs[i] * r, cy + ys[i] * r, 0.2f * r, iconP);
                }
                break;
            }
            case IC_TOMATO: {
                c.drawCircle(cx, cy + 0.15f * r, 0.7f * r, iconP);
                Path p = new Path();
                p.moveTo(cx - 0.35f * r, cy - 0.75f * r);
                p.lineTo(cx, cy - 0.5f * r);
                p.lineTo(cx + 0.35f * r, cy - 0.75f * r);
                c.drawPath(p, iconP);
                break;
            }
            case IC_WAVE: {
                Path p = new Path();
                p.moveTo(cx - 0.9f * r, cy);
                p.cubicTo(cx - 0.5f * r, cy - 0.9f * r, cx - 0.1f * r, cy - 0.9f * r, cx, cy);
                p.cubicTo(cx + 0.1f * r, cy + 0.9f * r, cx + 0.5f * r, cy + 0.9f * r, cx + 0.9f * r, cy);
                c.drawPath(p, iconP);
                break;
            }
            case IC_WATCH: {
                c.drawCircle(cx, cy + 0.12f * r, 0.7f * r, iconP);
                c.drawLine(cx, cy - 0.7f * r, cx, cy - 0.55f * r, iconP);
                c.drawLine(cx - 0.2f * r, cy - 0.78f * r, cx + 0.2f * r, cy - 0.78f * r, iconP);
                c.drawLine(cx, cy + 0.12f * r, cx + 0.3f * r, cy - 0.15f * r, iconP);
                break;
            }
            case IC_GLASS: {
                Path p = new Path();
                p.moveTo(cx - 0.5f * r, cy - 0.85f * r);
                p.lineTo(cx + 0.5f * r, cy - 0.85f * r);
                p.lineTo(cx, cy);
                p.lineTo(cx + 0.5f * r, cy + 0.85f * r);
                p.lineTo(cx - 0.5f * r, cy + 0.85f * r);
                p.lineTo(cx, cy);
                p.close();
                c.drawPath(p, iconP);
                break;
            }
            default: {   // sun
                c.drawCircle(cx, cy, r * 0.38f, iconP);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(cx + (float) Math.cos(a) * r * 0.6f, cy + (float) Math.sin(a) * r * 0.6f,
                            cx + (float) Math.cos(a) * r * 0.9f, cy + (float) Math.sin(a) * r * 0.9f, iconP);
                }
            }
        }
    }

    private void drawBar(Canvas c) {
        float p = barProgress();
        if (p <= 0.01f) return;
        float alpha = Math.min(1f, p * 1.3f), s = 0.86f + 0.14f * p, ty = (1f - Math.min(p, 1f)) * 26 * dp;
        int layer = c.saveLayerAlpha(barBg.left - 24 * dp, barBg.top - 48 * dp, barBg.right + 24 * dp, barBg.bottom + 48 * dp, (int) (alpha * 255));
        c.translate(0, ty);
        c.scale(s, s, barBg.centerX(), barBg.centerY());
        btnP.setStyle(Paint.Style.FILL);
        btnP.setColor((tileColor & 0x00FFFFFF) | 0xF2000000);
        c.drawRoundRect(barBg, barBg.height() / 2f, barBg.height() / 2f, btnP);
        int[] ic = {IC_GEAR, IC_BELL, IC_IMAGE, IC_SLIDERS};
        for (int i = 0; i < nBar; i++) {
            int icon = barAct[i] == A_GLOBAL ? IC_COG : barAct[i] == A_ALARM ? IC_BELL : barAct[i] == A_APPEAR ? IC_IMAGE : barAct[i] == A_TODAY ? IC_CALENDAR : IC_SLIDERS;
            drawIcon(c, icon, barR[i].centerX(), barR[i].centerY(), barR[i].width() * 0.36f, digitColor);
        }
        c.restoreToCount(layer);
    }

    private void drawDots(Canvas c) {
        if (mode == M_ALARM || mode == M_CAL) return;
        int cur = curPage();
        boolean bar = barVisible || barAnimStart != 0;
        btnP.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 3; i++) {
            btnP.setColor((hudColor & 0x00FFFFFF) | ((i == cur ? (bar ? 0xFF : 0xAA) : (bar ? 0x99 : 0x55)) << 24));
            c.drawCircle(dot[i].centerX(), dot[i].centerY(), (i == cur ? 4f : 3f) * dp, btnP);
        }
    }

    private void drawBrightness(Canvas c) {
        if (SystemClock.uptimeMillis() > brightUntil) return;
        float w = 132 * dp, h = 48 * dp, cx = getWidth() / 2f, cy = getHeight() * 0.16f;
        RectF r = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        btnP.setStyle(Paint.Style.FILL);
        btnP.setColor((tileColor & 0x00FFFFFF) | 0xEE000000);
        c.drawRoundRect(r, h / 2, h / 2, btnP);
        drawIcon(c, IC_SUN, r.left + 28 * dp, cy, 11 * dp, digitColor);
        btnP.setColor(digitColor);
        btnP.setTextSize(18 * dp);
        btnP.setTextAlign(Paint.Align.LEFT);
        c.drawText(brightPct + "%", r.left + 50 * dp, cy - (btnP.ascent() + btnP.descent()) / 2f, btnP);
    }

    private void drawBell(Canvas c) {
        float y = 22 * dp + cornerR * 0.2f;
        hudP.setColor((hudColor & 0x00FFFFFF) | 0xCC000000);
        hudP.setTextSize(14 * dp);
        hudP.setTextAlign(Paint.Align.LEFT);
        float total = 20 * dp + hudP.measureText(bellText), x = getWidth() / 2f - total / 2f + 8 * dp;
        Path b = new Path();
        b.moveTo(x - 8 * dp, y + 13 * dp);
        b.lineTo(x - 6 * dp, y + 11 * dp);
        b.quadTo(x - 6 * dp, y, x, y);
        b.quadTo(x + 6 * dp, y, x + 6 * dp, y + 11 * dp);
        b.lineTo(x + 8 * dp, y + 13 * dp);
        b.close();
        hudP.setStyle(Paint.Style.FILL);
        c.drawPath(b, hudP);
        c.drawCircle(x, y + 16 * dp, 2 * dp, hudP);
        c.drawText(bellText, x + 14 * dp, y + 13 * dp, hudP);
    }

    private void drawBattery(Canvas c) {
        float bw = 22 * dp, bh = 11 * dp, x = getWidth() - 14 * dp - bw - cornerR * 0.29f, y = 10 * dp + cornerR * 0.2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor((hudColor & 0x00FFFFFF) | 0xDD000000);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        c.drawRoundRect(new RectF(x, y, x + bw, y + bh), 2 * dp, 2 * dp, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(x + bw, y + bh * .3f, x + bw + 2 * dp, y + bh * .7f, p);
        c.drawRect(x + 2.5f * dp, y + 2.5f * dp, x + 2.5f * dp + (bw - 5 * dp) * batPct / 100f, y + bh - 2.5f * dp, p);
        p.setTextSize(13 * dp);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText((charging ? "+" : "") + batPct + "%", x - 6 * dp, y + bh - 0.5f * dp, p);
    }

    private void drawCorners(Canvas c) {
        if (cornerR <= 0) return;
        float w = getWidth(), h = getHeight();
        c.drawPath(cornerPath, blackP);
        c.save(); c.scale(-1, 1, w / 2f, 0); c.drawPath(cornerPath, blackP); c.restore();
        c.save(); c.scale(1, -1, 0, h / 2f); c.drawPath(cornerPath, blackP); c.restore();
        c.save(); c.scale(-1, -1, w / 2f, h / 2f); c.drawPath(cornerPath, blackP); c.restore();
    }

    // ------------------------------------------------------------ touch
    private int hitButton(float x, float y) {
        for (int i = 0; i < nBtn; i++) if (btn[i].contains(x, y)) return btnId[i];
        return 0;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (dream) return false;
        sgd.onTouchEvent(e);
        int a = e.getActionMasked();
        Context c = getContext();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX(); downY = e.getY(); lastY = downY;
            downT = SystemClock.uptimeMillis();
            moved = false; holdMode = false; gestureDead = false; slideActive = false; slideTile = 0; slideAcc = 0; glowFired = false;
            calScrolling = false;
            calDrag = mode == M_CAL && calScrollMax > 0 && calEvRect.contains(downX, downY);
            if (calDrag) {
                if (calFling != null) calFling.forceFinished(true);
                if (calVt != null) calVt.recycle();
                calVt = VelocityTracker.obtain();
                calVt.addMovement(e);
            }
            pressedId = barVisible ? 0 : hitButton(downX, downY);
            touchBar();
            if (mode == M_ALARM || (mode == M_TIMER && Timers.tmState(c) == 0)) {
                if (hr.contains(downX, downY)) slideTile = 1; else if (mr.contains(downX, downY)) slideTile = 2;
            }
            handler.removeCallbacks(holdR);
            handler.postDelayed(holdR, HOLD_MS);
            invalidate();
            return true;
        }
        if (gestureDead || sgd.isInProgress()) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { gestureDead = false; pressedId = 0; invalidate(); }
            return true;
        }
        switch (a) {
            case MotionEvent.ACTION_POINTER_DOWN:
                gestureDead = true;
                handler.removeCallbacks(holdR);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float x = e.getX(), y = e.getY(), dx = x - downX, dy = y - downY;
                if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    moved = true;
                    pressedId = 0;
                    if (!holdMode) handler.removeCallbacks(holdR);
                    if (calDrag && !holdMode && Math.abs(dy) > Math.abs(dx)) calScrolling = true;   // vertical drag on the event list
                    invalidate();
                }
                if (calDrag && calVt != null) calVt.addMovement(e);
                if (calScrolling) {
                    calScroll = Math.max(0, Math.min(calScrollMax, calScroll + (lastY - y)));
                    lastY = y;
                    invalidate();
                    return true;
                }
                if (!holdMode && !glowFired && !slideActive && mode != M_ALARM) {   // end-of-page glow
                    float adx0 = Math.abs(dx), ady0 = Math.abs(dy);
                    if (mode == M_CAL) {
                        if (dy > 56 * dp && ady0 > adx0 * 1.4f) { glow(3); glowFired = true; }          // nothing above the calendar
                    } else if (adx0 > 56 * dp && adx0 > ady0 * 1.4f && downX > 12 * dp && downX < getWidth() - 12 * dp) {
                        int target = dx > 0 ? curPage() - 1 : curPage() + 1;
                        if (target < 0) { glow(1); glowFired = true; } else if (target > 2) { glow(2); glowFired = true; }
                    }
                }
                if (holdMode) {   // hold, then drag up/down = brightness
                    brightF = Math.max(5f, Math.min(100f, brightF + (lastY - y) / (getHeight() * 0.6f) * 100f));
                    int pc = Math.round(brightF);
                    if (pc != brightPct) {
                        brightPct = pc;
                        brightUntil = SystemClock.uptimeMillis() + 1300;
                        if (host != null) host.brightness(pc, false);
                        handler.removeCallbacks(invalR);
                        handler.postDelayed(invalR, 1400);
                        invalidate();
                    }
                } else if (slideTile != 0 && moved && Math.abs(dy) > Math.abs(dx)) {   // Timer: slide on a tile to set it
                    slideAcc += lastY - y;
                    float step = (mode == M_ALARM ? (slideTile == 1 ? 24 : 12) : 22) * dp;
                    boolean changed = false;
                    while (slideAcc >= step) { slideBy(1); slideAcc -= step; changed = true; }
                    while (slideAcc <= -step) { slideBy(-1); slideAcc += step; changed = true; }
                    if (changed) { slideActive = true; performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); t1Now = ""; tick(); }
                }
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(holdR);
                pressedId = 0;
                if (holdMode) { holdMode = false; if (host != null) host.brightness(brightPct, true); invalidate(); return true; }
                float dx = e.getX() - downX, dy = e.getY() - downY, adx = Math.abs(dx), ady = Math.abs(dy);
                if (slideActive) { slideActive = false; invalidate(); return true; }
                if (calScrolling) {   // let the list keep moving a little
                    calScrolling = false;
                    if (calVt != null) {
                        calVt.addMovement(e);
                        calVt.computeCurrentVelocity(1000);
                        float vy = calVt.getYVelocity();
                        calVt.recycle(); calVt = null;
                        if (Math.abs(vy) > 300 * dp / 2.6f) {
                            if (calFling == null) calFling = new OverScroller(getContext());
                            calFling.fling(0, (int) calScroll, 0, (int) -vy, 0, 0, 0, (int) calScrollMax);
                            postInvalidateOnAnimation();
                        }
                    }
                    invalidate();
                    return true;
                }
                if (!moved) { handleTap(e.getX(), e.getY()); invalidate(); return true; }
                if (mode == M_ALARM) { invalidate(); return true; }   // no page swipes while editing an alarm
                if (mode == M_CAL) {   // calendar: left/right = month, up = back to the clock
                    if (adx > 64 * dp && adx > ady * 1.4f) calShift(dx > 0 ? -1 : 1);
                    else if (-dy > 72 * dp && ady > adx * 1.4f) leaveCalendar();
                } else if (adx > 64 * dp && adx > ady * 1.4f && downX > 12 * dp && downX < getWidth() - 12 * dp) {
                    goPage(dx > 0 ? curPage() - 1 : curPage() + 1);        // swipe right -> Stopwatch side, left -> Pomodoro side
                } else if (dy > 72 * dp && ady > adx * 1.4f && mode == M_CLOCK) {
                    goCalendar();                                           // swipe down on the clock -> calendar
                } else if (-dy > 72 * dp && ady > adx * 1.4f && host != null) {
                    host.openSheet(Panels.K_GLOBAL);                        // swipe up -> settings sheet
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(holdR);
                pressedId = 0; holdMode = false; slideActive = false; calScrolling = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------ transitions + glow
    private void drawSnap(Canvas c, float alpha) {
        if (snap == null) return;
        snapP.setAlpha((int) (Math.max(0f, Math.min(1f, alpha)) * 255));
        snapDst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(snap, null, snapDst, snapP);
    }

    private void drawLive(Canvas c, float p, float alpha) {
        int layer = alpha < 0.99f ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (Math.max(0f, alpha) * 255)) : c.save();
        drawContent(c, p);
        c.restoreToCount(layer);
    }

    /** Maps the screen rectangle onto the rotated face of a 3D box (perspective) so both pages can be drawn as real faces. */
    private boolean quad(int w, int h, float theta, float zc, float hx) {
        float dist = Math.max(w, h) * 2.6f, cx = w / 2f, cy = h / 2f;
        float[] src = {0, 0, w, 0, w, h, 0, h}, dst = new float[8];
        double th = Math.toRadians(theta), cs = Math.cos(th), sn = Math.sin(th);
        for (int i = 0; i < 4; i++) {
            float x = src[2 * i] - cx, y = src[2 * i + 1] - cy;
            float u = transVertical ? y : x, v = transVertical ? x : y;
            float ur = (float) (hx + (u - hx) * cs + zc * sn);
            float z = (float) ((u - hx) * sn - zc * cs + zc);
            float sc = dist / (dist + z);
            dst[2 * i] = cx + (transVertical ? v * sc : ur * sc);
            dst[2 * i + 1] = cy + (transVertical ? ur * sc : v * sc);
        }
        return mtx.setPolyToPoly(src, 0, dst, 0, 4);
    }

    /** Draws the old page (snapshot) and the new page together. e goes from 0 to 1. */
    private void drawTransition(Canvas c, int w, int h, float e, float p) {
        float dirS = transDir == 0 ? 1 : transDir, ax = transVertical ? h : w;
        switch (transStyleNow) {
            case 0: {   // slide: the two pages move together like a pushed strip
                float d = dirS * ax;
                c.save();
                if (transVertical) c.translate(0, -d * e); else c.translate(-d * e, 0);
                drawSnap(c, 1f);
                c.restore();
                c.save();
                if (transVertical) c.translate(0, d * (1 - e)); else c.translate(d * (1 - e), 0);
                drawContent(c, p);
                c.restore();
                break;
            }
            case 2: {   // zoom: old page grows and fades, new page grows into place
                c.save();
                float so = 1f + 0.25f * e;
                c.scale(so, so, w / 2f, h / 2f);
                drawSnap(c, 1f - e);
                c.restore();
                c.save();
                float sn = 0.8f + 0.2f * e;
                c.scale(sn, sn, w / 2f, h / 2f);
                drawLive(c, p, e);
                c.restore();
                break;
            }
            case 3:     // flip: the page turns around like a card
                if (e < 0.5f) { if (quad(w, h, -dirS * 180f * e, 0, 0)) { c.save(); c.concat(mtx); drawSnap(c, 1f); c.restore(); } }
                else if (quad(w, h, dirS * 180f * (1 - e), 0, 0)) { c.save(); c.concat(mtx); drawContent(c, p); c.restore(); }
                break;
            case 4: {   // swivel: the old page swings open like a door and the new page is behind it
                c.save();
                float sn = 0.94f + 0.06f * e;
                c.scale(sn, sn, w / 2f, h / 2f);
                drawContent(c, p);
                c.restore();
                if (quad(w, h, dirS * 90f * e, 0, -dirS * ax / 2f)) { c.save(); c.concat(mtx); drawSnap(c, 1f); c.restore(); }
                break;
            }
            case 5: {   // rotate
                c.save();
                c.rotate(dirS * 30f * e, w / 2f, h / 2f);
                float so = 1f - 0.25f * e;
                c.scale(so, so, w / 2f, h / 2f);
                drawSnap(c, 1f - e);
                c.restore();
                c.save();
                c.rotate(-dirS * 30f * (1 - e), w / 2f, h / 2f);
                float sn = 1f - 0.25f * (1 - e);
                c.scale(sn, sn, w / 2f, h / 2f);
                drawLive(c, p, e);
                c.restore();
                break;
            }
            case 6: {   // cube: two faces of a turning box are visible at the same time
                float th = -dirS * 90f * e;
                if (quad(w, h, th, ax / 2f, 0)) { c.save(); c.concat(mtx); drawSnap(c, 1f); c.restore(); }
                if (quad(w, h, th + dirS * 90f, ax / 2f, 0)) { c.save(); c.concat(mtx); drawContent(c, p); c.restore(); }
                break;
            }
            default:    // fade: cross-fade
                drawSnap(c, 1f - e);
                drawLive(c, p, e);
        }
    }

    /** A soft glowing border on the screen edge: "there is no page beyond this one". edge: 1 left, 2 right, 3 top, 4 bottom. */
    private void glow(int edge) {
        if (reduceAnim) return;
        glowEdge = edge;
        glowStart = SystemClock.uptimeMillis();
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        invalidate();
    }

    private void drawGlow(Canvas c) {
        if (glowEdge == 0) return;
        float t = (SystemClock.uptimeMillis() - glowStart) / 800f;
        if (t >= 1f) { glowEdge = 0; return; }
        float a = (float) Math.sin(Math.PI * Math.sqrt(t)), w = getWidth(), h = getHeight(), s = 60 * dp;
        int c0 = (accent & 0x00FFFFFF) | ((int) (a * 200) << 24), c1 = accent & 0x00FFFFFF;
        switch (glowEdge) {
            case 1: glowP.setShader(new LinearGradient(0, 0, s, 0, c0, c1, Shader.TileMode.CLAMP)); c.drawRect(0, 0, s, h, glowP); break;
            case 2: glowP.setShader(new LinearGradient(w, 0, w - s, 0, c0, c1, Shader.TileMode.CLAMP)); c.drawRect(w - s, 0, w, h, glowP); break;
            case 3: glowP.setShader(new LinearGradient(0, 0, 0, s, c0, c1, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, s, glowP); break;
            default: glowP.setShader(new LinearGradient(0, h, 0, h - s, c0, c1, Shader.TileMode.CLAMP)); c.drawRect(0, h - s, w, h, glowP);
        }
        glowP.setShader(null);
        postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------ calendar page
    private void goCalendar() { if (mode == M_CLOCK) animateMode(M_CAL, -1, true); }

    private void leaveCalendar() { if (mode == M_CAL) animateMode(M_CLOCK, 1, true); }

    private void enterCalendar() {
        Calendar t = Calendar.getInstance();
        calY = t.get(Calendar.YEAR); calM = t.get(Calendar.MONTH); calSel = t.get(Calendar.DAY_OF_MONTH);
        calReload();
        if (Cal.needsRefresh(getContext()))
            Cal.refreshAsync(getContext().getApplicationContext(), false, new Runnable() { public void run() { calReload(); invalidate(); } });
    }

    private void calToday() {
        animateRun(new Runnable() {
            public void run() {
                Calendar t = Calendar.getInstance();
                calY = t.get(Calendar.YEAR); calM = t.get(Calendar.MONTH); calSel = t.get(Calendar.DAY_OF_MONTH);
                calReload();
                doLayout(getWidth(), getHeight());
            }
        }, 0, 1);
    }

    private void calShift(final int delta) {
        animateRun(new Runnable() {
            public void run() {
                calM += delta;
                if (calM < 0) { calM = 11; calY--; } else if (calM > 11) { calM = 0; calY++; }
                Calendar t = Calendar.getInstance();
                calSel = t.get(Calendar.YEAR) == calY && t.get(Calendar.MONTH) == calM ? t.get(Calendar.DAY_OF_MONTH) : 0;
                calReload();
                doLayout(getWidth(), getHeight());
            }
        }, delta, 0);
    }

    private void calReload() {
        calEv = Cal.eventsFor(getContext(), calY, calM);
        calResetScroll();
        java.util.Arrays.fill(calCount, 0);
        for (Cal.Ev e : calEv) if (e.d >= 1 && e.d <= 31 && calCount[e.d]++ == 0) calColor[e.d] = e.color;
    }

    private void layoutCalendar(int w, int h, float inset) {
        boolean land = w > h;
        float mg = Math.min(w, h) * 0.04f, gap = 6 * dp;
        GregorianCalendar g = new GregorianCalendar(calY, calM, 1);
        calOffset = ((g.get(Calendar.DAY_OF_WEEK) - 1) - calWeek + 7) % 7;
        calDays = g.getActualMaximum(Calendar.DAY_OF_MONTH);
        int rows = (calOffset + calDays + 6) / 7;
        float hy = (showBat ? 30 : 16) * dp + inset * 0.3f, hs = 44 * dp;
        calPrev.set(mg + inset, hy, mg + inset + hs, hy + hs);
        calNext.set(w - mg - inset - hs, hy, w - mg - inset, hy + hs);
        float top = hy + hs + 30 * dp, cs, gx0, lL, lT, lR, lB;
        if (!land) {
            cs = Math.min((w - 2 * mg - 6 * gap) / 7f, (h - top - 150 * dp - (rows - 1) * gap) / rows);
            gx0 = (w - (7 * cs + 6 * gap)) / 2f;
            lL = mg; lR = w - mg; lT = top + rows * cs + (rows - 1) * gap + 14 * dp; lB = h - mg;
        } else {
            float areaW = w * 0.56f - mg;
            cs = Math.min((areaW - 6 * gap) / 7f, (h - top - mg - (rows - 1) * gap) / rows);
            float gw = 7 * cs + 6 * gap;
            if (calSide == 0) {   // grid on the left, date tile + events on the right
                gx0 = mg + inset + Math.max(0, (areaW - gw) / 2f);
                lL = gx0 + gw + 22 * dp; lR = w - mg - inset;
            } else {              // grid on the right
                gx0 = w - mg - inset - gw - Math.max(0, (areaW - gw) / 2f);
                lL = mg + inset; lR = gx0 - 22 * dp;
            }
            lT = top - 24 * dp; lB = h - mg;
        }
        calCs = Math.max(cs, 10);
        for (int i = 0; i < 42; i++) {
            int r = i / 7, col = i % 7;
            calCell[i].set(gx0 + col * (calCs + gap), top + r * (calCs + gap), gx0 + col * (calCs + gap) + calCs, top + r * (calCs + gap) + calCs);
        }
        calList.set(lL, lT, lR, lB);
    }

    private boolean calTap(float x, float y) {
        if (calPrev.contains(x, y)) { calShift(-1); return true; }
        if (calNext.contains(x, y)) { calShift(1); return true; }
        if (y < calPrev.bottom && x > calPrev.right && x < calNext.left) { calToday(); return true; }
        for (int d = 1; d <= calDays; d++)
            if (calCell[calOffset + d - 1].contains(x, y)) {
                calSel = calSel == d ? 0 : d;
                calResetScroll();
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                return true;
            }
        return false;
    }

    private void drawCalendar(Canvas c) {
        float w = getWidth();
        hudP.setStyle(Paint.Style.FILL);
        hudP.setLetterSpacing(0f);
        hudP.setTextAlign(Paint.Align.CENTER);
        hudP.setColor(hudColor);
        hudP.setTextSize(22 * dp);
        String title = new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(new GregorianCalendar(calY, calM, 1).getTime());
        c.drawText(title, w / 2f, calPrev.centerY() - (hudP.ascent() + hudP.descent()) / 2f, hudP);
        for (int k = 0; k < 2; k++) {   // previous / next month buttons
            RectF r = k == 0 ? calPrev : calNext;
            btnP.setStyle(Paint.Style.FILL);
            btnP.setColor(tileColor);
            c.drawCircle(r.centerX(), r.centerY(), r.width() / 2f, btnP);
            iconP.setColor(digitColor);
            iconP.setStyle(Paint.Style.STROKE);
            iconP.setStrokeWidth(2.2f * dp);
            iconP.setStrokeCap(Paint.Cap.ROUND);
            iconP.setStrokeJoin(Paint.Join.ROUND);
            float dx = (k == 0 ? -1 : 1) * 4 * dp, cx = r.centerX(), cy = r.centerY();
            Path p = new Path();
            p.moveTo(cx - dx, cy - 8 * dp); p.lineTo(cx + dx, cy); p.lineTo(cx - dx, cy + 8 * dp);
            c.drawPath(p, iconP);
        }
        String[] dn = {"S", "M", "T", "W", "T", "F", "S"};
        hudP.setTextSize(12 * dp);
        hudP.setColor((hudColor & 0x00FFFFFF) | 0xAA000000);
        for (int col = 0; col < 7; col++) c.drawText(dn[(col + calWeek) % 7], calCell[col].centerX(), calCell[0].top - 9 * dp, hudP);

        Calendar t = Calendar.getInstance();
        boolean thisMonth = t.get(Calendar.YEAR) == calY && t.get(Calendar.MONTH) == calM;
        int today = t.get(Calendar.DAY_OF_MONTH);
        float rad = calCs * 0.22f;
        for (int d = 1; d <= calDays; d++) {
            RectF r = calCell[calOffset + d - 1];
            boolean isToday = thisMonth && d == today;
            tileP.setColor(isToday ? digitColor : tileColor);
            tileP.setAlpha((int) ((isToday ? 1f : Math.max(tileAlpha, 0.6f)) * 255));
            c.drawRoundRect(r, rad, rad, tileP);
            btnP.setStyle(Paint.Style.FILL);
            btnP.setTextAlign(Paint.Align.CENTER);
            btnP.setTextSize(calCs * 0.4f);
            btnP.setColor(isToday ? tileColor : digitColor);
            c.drawText(String.valueOf(d), r.centerX(), r.centerY() - (btnP.ascent() + btnP.descent()) / 2f - (calCount[d] > 0 ? calCs * 0.05f : 0), btnP);
            if (calCount[d] > 0) {
                btnP.setColor(calColor[d]);
                c.drawCircle(r.centerX(), r.bottom - calCs * 0.17f, Math.max(2.5f * dp, calCs * 0.07f), btnP);
            }
            if (d == calSel) {
                btnP.setStyle(Paint.Style.STROKE);
                btnP.setStrokeWidth(2.5f * dp);
                btnP.setColor(accent);
                c.drawRoundRect(r, rad, rad, btnP);
                btnP.setStyle(Paint.Style.FILL);
            }
        }
        drawCalList(c);
    }

    private void calResetScroll() {
        calScroll = 0;
        if (calFling != null) calFling.forceFinished(true);
    }

    private void drawCalList(Canvas c) {
        if (calFling != null && !calFling.isFinished() && calFling.computeScrollOffset()) {   // fling after a scroll
            calScroll = calFling.getCurrY();
            postInvalidateOnAnimation();
        }
        boolean land = getWidth() > getHeight();
        List<Cal.Ev> items = new ArrayList<Cal.Ev>();
        if (calSel > 0) { for (Cal.Ev e : calEv) if (e.d == calSel) items.add(e); } else items = calEv;
        float x = calList.left, y = calList.top;
        String dayFmt = calDayFull ? "EEEE" : "EEE";
        if (land) {
            float ly = y + 4 * dp;
            if (calSel > 0) {   // a date is selected: big date number, smaller day name under it, both aligned left
                Date sel = new GregorianCalendar(calY, calM, calSel).getTime();
                String num = String.valueOf(calSel), day = new SimpleDateFormat(dayFmt, Locale.getDefault()).format(sel);
                Rect b = new Rect();
                calTp.setTypeface(digit.getTypeface());
                calTp.setTextAlign(Paint.Align.LEFT);
                calTp.setTextSize(Math.min(calList.height() * 0.30f, calList.width() * 0.42f));
                calTp.getTextBounds(num, 0, num.length(), b);
                calTp.setColor(digitColor);
                float top = y + 6 * dp;
                c.drawText(num, x - b.left, top - b.top, calTp);
                float numBottom = top + b.height();
                calTp.setTypeface(hudP.getTypeface());
                calTp.setTextSize(Math.max(16 * dp, Math.min(calTp.getTextSize() * 0.24f, 30 * dp)));
                calTp.setColor((hudColor & 0x00FFFFFF) | 0xDD000000);
                float dayBase = numBottom + 10 * dp - calTp.ascent();
                c.drawText(TextUtils.ellipsize(day, calTp, calList.width(), TextUtils.TruncateAt.END).toString(), x + 2 * dp, dayBase, calTp);
                ly = dayBase + calTp.descent() + 16 * dp;
            }
            // no date selected (e.g. after changing the month): just the events, the month is already in the top bar
            drawEvents(c, items, x, ly, calList.width(), calList.bottom, calSel == 0);
            return;
        }
        String head = calSel > 0 ? new SimpleDateFormat(dayFmt + ", d MMMM", Locale.getDefault()).format(new GregorianCalendar(calY, calM, calSel).getTime()) : "This month";
        hudP.setTextAlign(Paint.Align.LEFT);
        hudP.setTextSize(15 * dp);
        hudP.setColor(hudColor);
        c.drawText(head, x, y + 14 * dp, hudP);
        drawEvents(c, items, x, y + 26 * dp, calList.width(), calList.bottom, calSel == 0);
    }

    /** The event list scrolls (drag or fling) when it does not fit; a thin bar on the right shows where you are. */
    private void drawEvents(Canvas c, List<Cal.Ev> items, float x, float ly, float width, float bottom, boolean withDay) {
        float lineH = 24 * dp, viewH = Math.max(0, bottom - ly);
        calEvRect.set(x, ly, x + width, bottom);
        calTp.setTextAlign(Paint.Align.LEFT);
        calTp.setTypeface(hudP.getTypeface());
        calTp.setTextSize(14 * dp);
        if (items.isEmpty()) {
            calScrollMax = 0; calScroll = 0;
            hudP.setTextAlign(Paint.Align.LEFT);
            hudP.setTextSize(13 * dp);
            hudP.setColor((hudColor & 0x00FFFFFF) | 0x99000000);
            c.drawText(calSel > 0 ? "Nothing on this day" : (Cal.load(getContext()).isEmpty() ? "Add a calendar in the page settings (icon below)" : "No holidays this month"), x + 4 * dp, ly + 16 * dp, hudP);
            return;
        }
        int n = items.size();
        float content = n * lineH + 4 * dp;
        calScrollMax = Math.max(0, content - viewH);
        calScroll = Math.max(0, Math.min(calScroll, calScrollMax));
        boolean scrolls = calScrollMax > 0;
        c.save();
        c.clipRect(x - 4 * dp, ly, x + width, bottom);
        int first = Math.max(0, (int) (calScroll / lineH)), last = Math.min(n - 1, (int) ((calScroll + viewH) / lineH) + 1);
        for (int i = first; i <= last; i++) {
            Cal.Ev e = items.get(i);
            float by = ly + i * lineH - calScroll;
            btnP.setStyle(Paint.Style.FILL);
            btnP.setColor(e.color);
            c.drawCircle(x + 8 * dp, by + 11 * dp, 4 * dp, btnP);
            calTp.setColor(hudColor);
            String txt = (withDay ? e.d + "   " : "") + e.title;
            c.drawText(TextUtils.ellipsize(txt, calTp, width - (scrolls ? 34 : 24) * dp, TextUtils.TruncateAt.END).toString(), x + 20 * dp, by + 16 * dp, calTp);
        }
        c.restore();
        if (scrolls) {   // scroll indicator
            float barH = Math.max(24 * dp, viewH * viewH / content), by = ly + (viewH - barH) * (calScroll / calScrollMax);
            btnP.setStyle(Paint.Style.FILL);
            btnP.setColor((hudColor & 0x00FFFFFF) | 0x55000000);
            float bx = x + width - 4 * dp;
            c.drawRoundRect(new RectF(bx, by, bx + 3 * dp, by + barH), 1.5f * dp, 1.5f * dp, btnP);
        }
    }

    // ------------------------------------------------------------ alarm editing (on the clock itself)
    public boolean isEditing() { return editAlarm != null; }

    /** Opens the flip tiles as an alarm editor: slide up/down on the tiles to set the time. */
    public void editAlarm(Alarms.Alarm a, boolean isNew) {
        editAlarm = a;
        editNew = isNew;
        animateMode(M_ALARM, 0);
    }

    public void refreshEdit() { if (editAlarm != null) { tick(); invalidate(); } }

    public void cancelEdit() { if (editAlarm != null) finishEdit(); }

    private void finishEdit() {
        editAlarm = null;
        setMode(M_CLOCK);
        if (host != null) host.openSheet(Panels.K_ALARMS);   // back to the alarm list
    }

    private void adjustAlarm(boolean hours, int dir) {
        if (editAlarm == null) return;
        if (hours) editAlarm.h = (editAlarm.h + dir + 24) % 24; else editAlarm.m = (editAlarm.m + dir + 60) % 60;
    }

    private void slideBy(int dir) {
        if (mode == M_ALARM) adjustAlarm(slideTile == 1, dir); else Timers.tmAdjust(getContext(), slideTile == 1, dir);
    }

    private void alarmButton(int id) {
        final Context c = getContext();
        if (editAlarm == null) return;
        switch (id) {
            case B_ACANCEL: finishEdit(); break;
            case B_ASAVE:
                editAlarm.on = true;
                Alarms.put(c, editAlarm);
                Alarms.schedule(c, editAlarm);
                finishEdit();
                break;
            case B_ASOUND: if (host != null) host.pickSound(editAlarm); break;
            case B_ALABEL: {
                final EditText e = new EditText(c);
                e.setSingleLine(true);
                e.setHint("Label (optional)");
                e.setText(editAlarm.label);
                LinearLayout l = new LinearLayout(c);
                int p = (int) (16 * dp);
                l.setPadding(p, p, p, p);
                l.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                UI.dlg(c, true).setTitle("Alarm label").setView(UI.scroll(c, l))
                    .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { editAlarm.label = e.getText().toString().trim(); t1Now = ""; tick(); }
                    }).setNegativeButton("Cancel", null).show();
                break;
            }
            case B_ADEL:
                UI.dlg(c, true).setTitle("Delete this alarm?")
                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Alarms.remove(c, editAlarm.id);
                            new File(c.getFilesDir(), "alarm_" + editAlarm.id + ".snd").delete();
                            finishEdit();
                        }
                    }).setNegativeButton("Cancel", null).show();
                break;
            default: break;
        }
    }

    private void drawChips(Canvas c) {
        String[] n = {"S", "M", "T", "W", "T", "F", "S"};
        for (int i = 0; i < 7; i++) {
            boolean on = editAlarm != null && ((editAlarm.days >> i) & 1) == 1;
            btnP.setStyle(Paint.Style.FILL);
            btnP.setColor(on ? digitColor : tileColor);
            c.drawCircle(chip[i].centerX(), chip[i].centerY(), chip[i].width() / 2f, btnP);
            btnP.setColor(on ? tileColor : digitColor);
            btnP.setTextSize(14 * dp);
            btnP.setTextAlign(Paint.Align.CENTER);
            c.drawText(n[i], chip[i].centerX(), chip[i].centerY() - (btnP.ascent() + btnP.descent()) / 2f, btnP);
        }
    }

    private void handleTap(float x, float y) {
        if (mode == M_ALARM) {
            for (int i = 0; i < 7; i++) if (chip[i].contains(x, y) && editAlarm != null) {
                editAlarm.days ^= 1 << i;
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                tick();
                return;
            }
            int ab = hitButton(x, y);
            if (ab != 0) onButton(ab);
            return;
        }
        if (barVisible && barProgress() > 0.4f) {
            for (int i = 0; i < nBar; i++) if (barR[i].contains(x, y)) { barAction(barAct[i]); return; }
            showBar(false);
            return;
        }
        if (mode == M_CAL) { if (!calTap(x, y)) showBar(true); return; }
        if (hasTgl) for (int i = 0; i < 2; i++) if (tgl[i].contains(x, y)) { setSub(i); return; }
        int b = hitButton(x, y);
        if (b != 0) { onButton(b); return; }
        for (int i = 0; i < 3; i++) if (dot[i].contains(x, y)) { goPage(i); return; }
        showBar(true);
    }

    private void onButton(int id) {
        Context c = getContext();
        long now = System.currentTimeMillis();
        if (id >= B_ASAVE) { alarmButton(id); return; }
        if ((id == B_START || id == B_FLOW || id == B_TGO) && Build.VERSION.SDK_INT >= 33 && c instanceof Activity
                && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                && !Prefs.b(c, "tm_asked", false)) {
            Prefs.put(c, "tm_asked", true);
            ((Activity) c).requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        switch (id) {
            case B_START: Timers.pStartPause(c, now); break;
            case B_SKIP: Timers.pSkip(c, now); break;
            case B_STOP: Timers.pStop(c, now); break;
            case B_PRESET:
                if (Timers.pState(c) != 0) Toast.makeText(c, "Stop the timer to change durations", Toast.LENGTH_SHORT).show();
                else showPresetMenu(btn[0]);
                return;
            case B_FLOW: Timers.fStartBreak(c, now); break;
            case B_FEND: {
                long tot = Timers.fEnd(c, now);
                Toast.makeText(c, "Session total: " + (tot / 60000) + " min of flow", Toast.LENGTH_LONG).show();
                break;
            }
            case B_SWGO: Timers.swStartPause(c, now); break;
            case B_LAP: Timers.swLap(c, now); break;
            case B_SWRST: Timers.swReset(c); break;
            case B_LAPS: if (host != null) host.openSheet(Panels.K_LAPS); return;
            case B_TGO: Timers.tmStartPause(c, now); break;
            case B_TRST: Timers.tmReset(c); break;
            default: break;
        }
        overrunBeeped = false;
        t1Now = "";
        TimerAlerts.sync(c);
        tick();
    }

    /** Drop-up menu: opens above the button (or below if there is no room) and scrolls on short screens. */
    private void showPresetMenu(RectF anchor) {
        final Context c = getContext();
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bgd = new GradientDrawable();
        bgd.setColor(0xF2202020);
        bgd.setCornerRadius(20 * dp);
        l.setBackground(bgd);
        int sel = Prefs.i(c, "tm_preset", 0);
        String[] items = {"25 / 5 minutes", "50 / 10 minutes", "90 / 20 minutes",
                "Custom (" + Prefs.i(c, "tm_focus", 25) + " / " + Prefs.i(c, "tm_break", 5) + ")…"};
        ScrollView sv = new ScrollView(c);
        sv.addView(l);
        final PopupWindow pw = new PopupWindow(sv, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        for (int i = 0; i < items.length; i++) {
            TextView t = new TextView(c);
            t.setText(items[i]);
            t.setTextSize(16);
            t.setTextColor(i == sel ? accent : 0xFFFFFFFF);
            t.setPadding((int) (22 * dp), (int) (14 * dp), (int) (30 * dp), (int) (14 * dp));
            final int idx = i;
            t.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    pw.dismiss();
                    if (idx == 3) customDialog();
                    else { Prefs.put(c, "tm_preset", idx); t1Now = ""; tick(); }
                }
            });
            l.addView(t);
        }
        pw.setOutsideTouchable(true);
        pw.setBackgroundDrawable(new ColorDrawable(0));
        l.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        int mh = l.getMeasuredHeight(), gp = (int) (8 * dp);
        int above = loc[1] + (int) anchor.top - 2 * gp;
        int below = getHeight() - (int) anchor.bottom - 2 * gp;
        boolean up = above >= mh || above >= below;
        int ph = Math.max((int) (80 * dp), Math.min(mh, up ? above : below));
        pw.setHeight(ph);
        int y = up ? loc[1] + (int) anchor.top - ph - gp : loc[1] + (int) anchor.bottom + gp;
        pw.showAtLocation(this, Gravity.NO_GRAVITY, loc[0] + (int) anchor.left, y);
    }

    private EditText num(Context c, String hint, int v) {
        EditText e = new EditText(c);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint(hint);
        e.setText(String.valueOf(v));
        return e;
    }

    private int parse(EditText e, int d) {
        try { return Integer.parseInt(e.getText().toString().trim()); } catch (Exception x) { return d; }
    }

    private void customDialog() {
        final Context c = getContext();
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * dp);
        l.setPadding(p, p, p, p);
        final EditText f = num(c, "Focus (minutes)", Prefs.i(c, "tm_focus", 25));
        final EditText b = num(c, "Rest (minutes)", Prefs.i(c, "tm_break", 5));
        l.addView(f);
        l.addView(b);
        UI.dlg(c, true).setTitle("Custom focus / rest").setView(UI.scroll(c, l))
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Prefs.put(c, "tm_focus", Math.max(1, Math.min(240, parse(f, 25))));
                        Prefs.put(c, "tm_break", Math.max(1, Math.min(60, parse(b, 5))));
                        Prefs.put(c, "tm_preset", 3);
                        t1Now = "";
                        tick();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
