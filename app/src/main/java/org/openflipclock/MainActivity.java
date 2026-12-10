package org.openflipclock;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.os.Build;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/**
 * One screen: the clock pages plus in-app sheets (settings, appearance...) that slide over it.
 * Swipe up (or tap, then the icons) opens a sheet; its own back button returns to the clock.
 */
public class MainActivity extends Activity implements FlipClockView.Host, Panels.Actions {
    static boolean visible;
    private static final List<String> KEEP = Arrays.asList("wh_key", "px_key", "bing_day", "alarms", "lib", "mode", "pf_sub", "st_sub",
            "tm_pstate", "tm_pend", "tm_ppaused", "tm_prem", "tm_round", "tm_plong", "tm_fstate", "tm_fstart", "tm_fend", "tm_ftotal",
            "tm_today", "tm_day", "tm_tstate", "tm_tend", "tm_trem", "tm_asked", "cals", "notif_asked", "exact_asked");

    private FrameLayout root;
    private FlipClockView v;
    private View scrim;
    private LinearLayout panel, col;
    private ScrollView scroll;
    private Alarms.Alarm soundAlarm;
    private FrameLayout body;
    private TextView title;
    private boolean sheetOpen;
    private final ArrayList<Page> stack = new ArrayList<Page>();

    /** One screen inside the sheet: either rows built into a scrolling column, or a full view (e.g. the wallpaper browser). */
    private static final class Page { String title; Panels.PageBuilder b; View view; }
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable refreshR = new Runnable() { public void run() { refreshAll(); } };

    // ------------------------------------------------------------------ setup
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        v = new FlipClockView(this);
        v.host = this;
        root.addView(v);
        scrim = new View(this);
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { closeSheet(); } });
        root.addView(scrim);
        buildPanel();
        setContentView(root);
    }

    /**
     * Bottom sheet container. Pulling down closes it: from the header, or from the content as soon as the content is
     * scrolled to its top (even when that happens in the middle of the same gesture). A quick downward flick closes it too.
     */
    private static final class SheetLayout extends LinearLayout {
        interface Cb { boolean inHeader(float y); boolean contentAtTop(); void close(); }
        Cb cb;
        private float sx, startRaw, baseY, lastRaw, topAccum;
        private boolean drag, headerTouch;
        private android.view.VelocityTracker vt;
        private final int slop;

        SheetLayout(Context c) { super(c); slop = ViewConfiguration.get(c).getScaledTouchSlop(); }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = e.getRawX(); startRaw = lastRaw = e.getRawY(); topAccum = 0; drag = false;
                    headerTouch = cb != null && cb.inHeader(e.getY());
                    if (vt != null) vt.recycle();
                    vt = android.view.VelocityTracker.obtain();
                    vt.addMovement(e);
                    break;
                case MotionEvent.ACTION_MOVE: {
                    if (vt != null) vt.addMovement(e);
                    float raw = e.getRawY(), ddy = raw - lastRaw;
                    lastRaw = raw;
                    boolean atTop = cb != null && (headerTouch || cb.contentAtTop());
                    if (atTop && ddy > 0) topAccum += ddy; else if (ddy < 0) topAccum = 0;
                    if (!drag && atTop && topAccum > slop * 1.5f && Math.abs(e.getRawX() - sx) < Math.abs(raw - startRaw) * 1.5f) {
                        drag = true;
                        baseY = raw - topAccum;
                    }
                    break;
                }
                default: break;
            }
            return drag;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!drag) return true;
            if (vt != null) vt.addMovement(e);
            float dy = Math.max(0f, e.getRawY() - baseY);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_MOVE) setTranslationY(dy);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                drag = false;
                float vy = 0;
                if (vt != null) { vt.computeCurrentVelocity(1000); vy = vt.getYVelocity(); vt.recycle(); vt = null; }
                float d = getResources().getDisplayMetrics().density;
                if (a == MotionEvent.ACTION_UP && cb != null && (dy > getHeight() * 0.22f || vy > 900 * d)) cb.close();
                else animate().translationY(0).setDuration(180);
            }
            return true;
        }
    }

    private static final class BackButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BackButton(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x26FFFFFF);
            c.drawCircle(w / 2f, h / 2f, Math.min(w, h) / 2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w * 0.07f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(0xFFFFFFFF);
            Path a = new Path();
            a.moveTo(w * 0.58f, h * 0.3f);
            a.lineTo(w * 0.4f, h * 0.5f);
            a.lineTo(w * 0.58f, h * 0.7f);
            c.drawPath(a, p);
        }
    }

    private void buildPanel() {
        final SheetLayout sl = new SheetLayout(this);
        panel = sl;
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);
        panel.setClickable(true);   // taps on the sheet must not reach the clock behind it

        final LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 6));
        BackButton back = new BackButton(this);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { pop(); } });
        header.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 40), UI.dp(this, 40)));
        title = new TextView(this);
        title.setTextSize(20);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(UI.dp(this, 14), 0, 0, 0);
        header.addView(title);
        panel.addView(header);
        sl.cb = new SheetLayout.Cb() {   // swipe down closes the sheet whenever its content is scrolled to the top
            public boolean inHeader(float y) { return y < header.getHeight(); }
            public boolean contentAtTop() {
                if (stack.isEmpty()) return false;
                Page p = stack.get(stack.size() - 1);
                if (p.view instanceof Browser) return ((Browser) p.view).atTop();
                return p.view == null && scroll.getScrollY() == 0;
            }
            public void close() { closeSheet(); }
        };

        scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 28));
        scroll.addView(col);
        body = new FrameLayout(this);
        panel.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(panel);
    }

    private int dur(int ms) { return Prefs.b(this, "reduce_anim", false) ? 0 : ms; }

    // ------------------------------------------------------------------ sheets
    @Override public void openSheet(final int kind) {
        UI.theme(true, v.accent());
        UI.onChange = refreshR;
        if (kind == Panels.K_ALARMS) ensureAlarmPermissions();
        FrameLayout.LayoutParams lp = sizePanel();
        GradientDrawable g = new GradientDrawable();
        float r = UI.dp(this, 28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setColor((ColorUtil.blend(0xFF14161B, v.tileCol(), 0.85f) & 0x00FFFFFF) | 0xF5000000);
        panel.setBackground(g);
        stack.clear();
        Page first = new Page();
        first.title = Panels.title(kind);
        first.b = new Panels.PageBuilder() { public void build(LinearLayout c) { Panels.build(MainActivity.this, kind, c, MainActivity.this); } };
        stack.add(first);
        render(0);
        if (!sheetOpen) {
            sheetOpen = true;
            scrim.setAlpha(0f);
            scrim.setVisibility(View.VISIBLE);
            scrim.animate().alpha(1f).setDuration(dur(220));
            panel.setTranslationY(lp.height);
            panel.setVisibility(View.VISIBLE);
            panel.animate().translationY(0).setDuration(dur(300)).setInterpolator(new DecelerateInterpolator(1.8f));
        }
    }

    private FrameLayout.LayoutParams sizePanel() {
        boolean land = root.getWidth() > root.getHeight();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(UI.dp(this, 560), root.getWidth()),
                (int) (root.getHeight() * (land ? 0.92f : 0.78f)), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        panel.setLayoutParams(lp);
        return lp;
    }

    /** Builds a page's rows. If something goes wrong the error is shown in the sheet instead of closing the app. */
    private void buildSafe(Panels.PageBuilder b) {
        try { b.build(col); }
        catch (Throwable t) {
            android.util.Log.e("OpenFlipClock", "Could not build settings page", t);
            TextView e = new TextView(this);
            e.setText("This page could not be shown (" + t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "") + ").\nPlease report it, together with your Android version.");
            e.setTextColor(0xFFFF8A80);
            e.setTextSize(13);
            e.setPadding(UI.dp(this, 6), UI.dp(this, 12), UI.dp(this, 6), UI.dp(this, 12));
            e.setTextIsSelectable(true);
            col.addView(e);
        }
    }

    /** The app handles rotation itself, so the sheet is re-sized and its page rebuilt (e.g. landscape thumbnails). */
    @Override public void onConfigurationChanged(android.content.res.Configuration nc) {
        super.onConfigurationChanged(nc);
        root.post(new Runnable() {
            public void run() {
                if (!sheetOpen) return;
                sizePanel();
                rebuild();
            }
        });
    }

    private void render(int dir) {
        Page p = stack.get(stack.size() - 1);
        title.setText(p.title);
        body.removeAllViews();
        UI.theme(true, v.accent());
        UI.onChange = refreshR;
        if (p.view != null) body.addView(p.view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        else {
            col.removeAllViews();
            buildSafe(p.b);
            body.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            scroll.scrollTo(0, 0);
        }
        if (dir != 0 && sheetOpen) {   // pages slide in from the side
            body.setAlpha(0f);
            body.setTranslationX(dir * UI.dp(this, 40));
            body.animate().alpha(1f).translationX(0).setDuration(dur(220)).setInterpolator(new DecelerateInterpolator());
        } else { body.setAlpha(1f); body.setTranslationX(0); }
    }

    @Override public void push(String t, Panels.PageBuilder b) {
        Page p = new Page();
        p.title = t; p.b = b;
        stack.add(p);
        render(1);
    }

    @Override public void pushView(String t, View view) {
        Page p = new Page();
        p.title = t; p.view = view;
        stack.add(p);
        render(1);
    }

    /** The sheet's back button: previous page, or close the sheet when on the first page. */
    @Override public void pop() {
        if (!sheetOpen) return;
        if (stack.size() > 1) { stack.remove(stack.size() - 1); render(-1); }
        else closeSheet();
    }

    @Override public void switchSheet(int kind) { openSheet(kind); }

    /** Closes the sheet and turns the clock tiles into the alarm editor (slide up/down to set the time). */
    @Override public void editAlarm(Alarms.Alarm al, boolean isNew) {
        closeSheet();
        v.editAlarm(al, isNew);
    }

    private void ensureAlarmPermissions() {
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.b(this, "notif_asked", false)
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            Prefs.put(this, "notif_asked", true);
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3);
        }
        if (Build.VERSION.SDK_INT >= 31 && !Prefs.b(this, "exact_asked", false)
                && !((AlarmManager) getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms()) {
            Prefs.put(this, "exact_asked", true);
            UI.dlg(this, true).setTitle("Allow exact alarms")
                .setMessage("Android needs your permission to ring alarms on time.")
                .setPositiveButton("Open settings", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:" + getPackageName())));
                    }
                }).setNegativeButton("Later", null).show();
        }
    }

    @Override public void pickSound(final Alarms.Alarm al) {
        soundAlarm = al;
        UI.dlg(this, true).setTitle("Alarm sound")
            .setItems(new String[]{"Default alarm sound", "System sounds…", "Local file…"}, new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int which) {
                    if (which == 0) { al.sound = ""; v.refreshEdit(); }
                    else if (which == 1) {
                        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM);
                        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                        if (!al.sound.isEmpty() && !al.sound.equals("file")) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(al.sound));
                        startActivityForResult(i, 11);
                    } else {
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("audio/*");
                        startActivityForResult(Intent.createChooser(i, "Choose sound"), 12);
                    }
                }
            }).show();
    }

    @Override public void rebuild() {
        if (!sheetOpen || stack.isEmpty()) return;
        Page p = stack.get(stack.size() - 1);
        if (p.view != null) return;
        final int sy = scroll.getScrollY();
        UI.theme(true, v.accent());
        col.removeAllViews();
        buildSafe(p.b);
        scroll.post(new Runnable() { public void run() { scroll.scrollTo(0, sy); } });
    }

    private void closeSheet() {
        if (!sheetOpen) return;
        sheetOpen = false;
        scrim.animate().alpha(0f).setDuration(dur(200));
        panel.animate().translationY(panel.getHeight()).setDuration(dur(240)).setInterpolator(new AccelerateInterpolator())
            .withEndAction(new Runnable() {
                public void run() {
                    panel.setVisibility(View.GONE);
                    scrim.setVisibility(View.GONE);
                    body.removeAllViews();
                    stack.clear();
                    UI.theme(false, 0);
                    refreshAll();
                }
            });
    }

    @Override public void onBackPressed() {
        if (sheetOpen) pop();
        else if (v.isEditing()) v.cancelEdit();
        else if (v.getMode() != FlipClockView.M_CLOCK) v.goPage(1);
        else super.onBackPressed();
    }

    // ------------------------------------------------------------------ refresh / window / brightness
    private void refreshAll() {
        applyWindow();
        applyBrightness();
        if (v.rev != Prefs.rev(this)) v.reload(); else v.applyPrefs();
        scheduleAuto();
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        UI.onChange = refreshR;
        applyWindow();
        if (v.rev != Prefs.rev(this)) v.reload();
        v.start();
        scheduleAuto();
        brightRun.run();
        checkBing();
        if (sheetOpen) { UI.theme(true, v.accent()); UI.onChange = refreshR; rebuild(); }
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        v.stop();
        h.removeCallbacksAndMessages(null);
    }

    @Override protected void onDestroy() {
        UI.onChange = null;
        UI.theme(false, 0);
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) applyWindow();
    }

    private void applyWindow() {
        if (Prefs.b(this, "keepon", true)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        int o = Prefs.i(this, "orient", 0);
        setRequestedOrientation(o == 1 ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : o == 2 ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);

        View d = getWindow().getDecorView();
        if (Prefs.b(this, "fullscreen", true)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    private void setBrightnessPct(int pct, boolean forceLow) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = (!forceLow && pct >= 100) ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.01f, pct / 100f);
        getWindow().setAttributes(lp);
    }

    private void applyBrightness() {
        int lvl = Prefs.i(this, "bright", 100);
        boolean dim = false;
        if (Prefs.b(this, "dim_on", false)) {
            Calendar cal = Calendar.getInstance();
            int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            int a = Prefs.i(this, "dim_from", 1320), b = Prefs.i(this, "dim_to", 360);
            dim = a <= b ? (m >= a && m < b) : (m >= a || m < b);
        }
        if (dim) lvl = Prefs.i(this, "dim_level", 10);
        setBrightnessPct(lvl, dim);
    }

    private final Runnable brightRun = new Runnable() {
        public void run() { applyBrightness(); h.postDelayed(this, 60000); }
    };

    @Override public void brightness(int percent, boolean commit) {
        setBrightnessPct(percent, false);
        if (commit) Prefs.put(this, "bright", percent);
    }

    // ------------------------------------------------------------------ navigation to the older full-screen tools
    private void go(Intent i) {
        UI.theme(false, 0);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override public void openWallhaven() { pushView("Wallhaven", new Browser(this, "wh", this)); }
    @Override public void openSource(boolean pexels) { pushView(pexels ? "Pexels" : "Bing daily", new Browser(this, pexels ? "px" : "bing", this)); }

    @Override public void screensaver() {
        try { go(new Intent(Settings.ACTION_DREAM_SETTINGS)); }
        catch (Exception e) { go(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); }
    }

    @Override public void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        UI.theme(false, 0);
        startActivityForResult(Intent.createChooser(i, "Choose image"), 1);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if ((req == 11 || req == 12) && res == RESULT_OK && data != null && soundAlarm != null) {
            if (req == 11) {
                Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                soundAlarm.sound = u == null ? "" : u.toString();
                v.refreshEdit();
            } else if (data.getData() != null) {
                final Uri su = data.getData();
                final Alarms.Alarm al = soundAlarm;
                new Thread(new Runnable() {
                    public void run() {
                        try {
                            byte[] bytes = Img.readAll(getContentResolver().openInputStream(su));
                            java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "alarm_" + al.id + ".snd"));
                            o.write(bytes);
                            o.close();
                            al.sound = "file";
                            runOnUiThread(new Runnable() { public void run() { v.refreshEdit(); } });
                        } catch (Exception e) {
                            runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, "Could not import sound", Toast.LENGTH_LONG).show(); } });
                        }
                    }
                }).start();
            }
            return;
        }
        if (req != 1 || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        final Context c = getApplicationContext();
        Toast.makeText(this, "Importing…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    Img.importBytes(c, Img.readAll(getContentResolver().openInputStream(u)), "bg_local.jpg");
                    Prefs.put(c, "look", Prefs.A_LOCAL);
                    Library.record(c, "bg_local.jpg");
                    runOnUiThread(new Runnable() { public void run() { v.reload(); } });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() { Toast.makeText(MainActivity.this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
                    });
                }
            }
        }).start();
    }

    @Override public void reset() {
        SharedPreferences sp = Prefs.sp(this);
        SharedPreferences.Editor e = sp.edit();
        for (String k : new ArrayList<String>(sp.getAll().keySet())) if (!KEEP.contains(k) && !k.startsWith("sw_")) e.remove(k);
        e.putLong("rev", System.nanoTime()).apply();
        refreshAll();
        rebuild();
    }

    // ------------------------------------------------------------------ Bing daily + Wallhaven auto-update (only while on screen)
    private void checkBing() {
        if (Prefs.i(this, "look", 0) != Prefs.A_BING || !Prefs.b(this, "bing_auto", false)) return;
        final Context c = getApplicationContext();
        final int today = Timers.dayNum();
        if (Prefs.i(c, "bing_day", -1) == today) return;
        Prefs.put(c, "bing_day", today);
        new Thread(new Runnable() {
            public void run() {
                try {
                    ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                    if (Prefs.b(c, "wh_wifi", true) && cm.isActiveNetworkMetered()) { Prefs.put(c, "bing_day", -1); return; }
                    Sources.bingAuto(c);
                } catch (Exception e) { Prefs.put(c, "bing_day", -1); return; }
                h.post(new Runnable() { public void run() { v.reload(); } });
            }
        }).start();
    }

    private final Runnable autoRun = new Runnable() {
        public void run() {
            final Context c = getApplicationContext();
            new Thread(new Runnable() {
                public void run() {
                    Prefs.put(c, "wh_last", System.currentTimeMillis());
                    try {
                        boolean wifiOnly = Prefs.b(c, "wh_wifi", true);
                        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                        if (!(wifiOnly && cm.isActiveNetworkMetered())) Wallhaven.autoUpdate(c);
                    } catch (Exception ignored) { }
                    h.post(new Runnable() { public void run() { v.reload(); scheduleAuto(); } });
                }
            }).start();
        }
    };

    private void scheduleAuto() {
        h.removeCallbacks(autoRun);
        if (Prefs.i(this, "look", 0) != Prefs.A_WALLHAVEN || !Prefs.b(this, "wh_auto", false)) return;
        long interval = Math.max(5, Prefs.l(this, "wh_interval", 30)) * 60000L;
        long delay = Math.max(1500, Prefs.l(this, "wh_last", 0) + interval - System.currentTimeMillis());
        h.postDelayed(autoRun, delay);
    }
}
