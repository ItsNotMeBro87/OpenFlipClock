package org.openflipclock;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Calendar;

/** Ringing screen shown over the lock screen, styled like the clock: flip tiles in your colors. */
public class AlarmRingActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        final int id = getIntent().getIntExtra("id", 0);
        Alarms.Alarm a = Alarms.get(this, id);

        int tile = Prefs.i(this, "theme_tile", 0xFF212121), dig = Prefs.i(this, "theme_digit", 0xFFB0B0B0);
        boolean h24 = Prefs.i(this, "hfmt", DateFormat.is24HourFormat(this) ? 1 : 0) == 1;
        Calendar cal = Calendar.getInstance();
        int hh = cal.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
        if (!h24 && hh == 0) hh = 12;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean land = dm.widthPixels > dm.heightPixels;
        float side = land ? Math.min(dm.heightPixels * 0.5f, dm.widthPixels * 0.26f) : Math.min(dm.widthPixels * 0.6f, dm.heightPixels * 0.24f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int p = UI.dp(this, 20);
        root.setPadding(p, p, p, p);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        tiles.setGravity(Gravity.CENTER);
        tiles.addView(tile(String.format("%02d", hh), side, tile, dig));
        tiles.addView(tile(String.format("%02d", cal.get(Calendar.MINUTE)), side, tile, dig));
        ScaleAnimation pulse = new ScaleAnimation(1f, 1.04f, 1f, 1.04f, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        pulse.setDuration(800);
        pulse.setRepeatMode(Animation.REVERSE);
        pulse.setRepeatCount(Animation.INFINITE);
        tiles.startAnimation(pulse);
        root.addView(tiles);

        TextView lab = new TextView(this);
        lab.setText(a == null || a.label.isEmpty() ? "Alarm" : a.label);
        lab.setTextSize(20);
        lab.setTextColor(dig);
        lab.setGravity(Gravity.CENTER);
        lab.setPadding(0, UI.dp(this, 20), 0, UI.dp(this, 20));
        root.addView(lab);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        btns.setGravity(Gravity.CENTER);
        btns.addView(pill("Snooze", tile, dig, new View.OnClickListener() { public void onClick(View v) { send(AlarmService.A_SNOOZE, id); } }));
        btns.addView(pill("Dismiss", dig, tile, new View.OnClickListener() { public void onClick(View v) { send(AlarmService.A_DISMISS, id); } }));
        root.addView(btns);

        ScrollView sv = new ScrollView(this);   // scrolls on short screens
        sv.setFillViewport(true);
        sv.setBackgroundColor(0xFF000000);
        sv.addView(root, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    private TextView tile(String text, float side, int bg, int fg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(fg);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, side * 0.58f);
        t.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(side * 0.12f);
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) side, (int) side);
        int m = UI.dp(this, 8);
        lp.setMargins(m, m, m, m);
        t.setLayoutParams(lp);
        return t;
    }

    private Button pill(String text, int bg, int fg, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(UI.dp(this, 28));
        b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UI.dp(this, 200), UI.dp(this, 56));
        lp.setMargins(UI.dp(this, 8), UI.dp(this, 8), UI.dp(this, 8), UI.dp(this, 8));
        b.setLayoutParams(lp);
        return b;
    }

    private void send(String action, int id) {
        startService(new Intent(this, AlarmService.class).setAction(action).putExtra("id", id));
        finish();
    }

    @Override public void onBackPressed() { }   // must choose Snooze or Dismiss
}
