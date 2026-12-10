package org.openflipclock;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.*;

/**
 * Small widget helpers. When {@link #dark} is on (in-app sheets) rows become rounded dark "cards" tinted with
 * the clock's accent colour; the old full-screen activities keep the plain light style.
 */
final class UI {
    static final String VERSION = "v0.3.5 Beta";

    interface IntCb { void run(int v); }

    static boolean dark = false;
    static int cText = 0xFF212121, cSub = 0xFF757575, cAccent = 0xFF00796B;
    static Runnable onChange;

    static void theme(boolean d, int accent) {
        dark = d;
        if (d) { cText = 0xFFFFFFFF; cSub = 0xFF9AA0A6; cAccent = accent; }
        else { cText = 0xFF212121; cSub = 0xFF757575; cAccent = 0xFF00796B; }
    }

    static void changed() { if (onChange != null) onChange.run(); }

    static AlertDialog.Builder dlg(Context c, boolean dk) {
        return dk ? new AlertDialog.Builder(c, AlertDialog.THEME_DEVICE_DEFAULT_DARK) : new AlertDialog.Builder(c);
    }

    static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + .5f); }

    static void card(Context c, View v) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x16FFFFFF);
        g.setCornerRadius(dp(c, 20));
        v.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 8);
        v.setLayoutParams(lp);
    }

    static TextView label(Context c, String t, boolean header) {
        TextView tv = new TextView(c);
        tv.setText(t);
        if (header) {
            tv.setTextSize(13);
            tv.setAllCaps(true);
            tv.setLetterSpacing(0.08f);
            tv.setTextColor(dark ? cAccent : 0xFF00796B);
            tv.setPadding(dark ? dp(c, 6) : 0, dp(c, 20), 0, dp(c, 8));
        } else {
            tv.setTextSize(16);
            if (dark) tv.setTextColor(cText);
            tv.setPadding(0, dp(c, 8), 0, 0);
        }
        return tv;
    }

    /** A modern on/off switch tinted with the accent colour. */
    static Switch toggle(Context c) {
        Switch sw = new Switch(c);
        int on = dark ? cAccent : 0xFF00796B;
        int[][] st = {{android.R.attr.state_checked}, {}};
        ColorStateList thumb = new ColorStateList(st, new int[]{on, dark ? 0xFFB0B5BA : 0xFFECECEC});
        ColorStateList track = new ColorStateList(st, new int[]{(on & 0x00FFFFFF) | 0x77000000, dark ? 0x44FFFFFF : 0x55000000});
        // Switch.setThumbTintList / setTrackTintList only exist on Android 6.0+ (API 23). Calling them on Android 5.x
        // crashed every settings sheet in v0.3.4. Tinting the drawables directly works on every version (API 21+).
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                sw.setThumbTintList(thumb);
                sw.setTrackTintList(track);
            } else {
                android.graphics.drawable.Drawable th = sw.getThumbDrawable(), tr = sw.getTrackDrawable();
                if (th != null) { th = th.mutate(); th.setTintList(thumb); sw.setThumbDrawable(th); }
                if (tr != null) { tr = tr.mutate(); tr.setTintList(track); sw.setTrackDrawable(tr); }
            }
        } catch (Throwable ignored) { }   // an untinted switch is better than a crash
        return sw;
    }

    static CompoundButton check(Context c, String t, String k, boolean d) { return check(c, t, k, d, null); }

    static CompoundButton check(final Context c, String t, final String k, boolean d, final Runnable after) {
        Switch cb = toggle(c);
        cb.setText(t);
        cb.setChecked(Prefs.b(c, k, d));
        if (dark) {
            cb.setTextColor(cText);
            cb.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
            card(c, cb);
        }
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Prefs.put(c, k, on);
                changed();
                if (after != null) after.run();
            }
        });
        return cb;
    }

    static Spinner spinner(final Context c, String[] items, final String k, final int d, final IntCb cb) {
        Spinner sp = new Spinner(c);
        sp.setAdapter(new ArrayAdapter<String>(c, android.R.layout.simple_spinner_dropdown_item, items));
        sp.setSelection(Prefs.i(c, k, d), false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                if (pos != Prefs.i(c, k, d)) { Prefs.put(c, k, pos); if (cb != null) cb.run(pos); }
            }
            public void onNothingSelected(AdapterView<?> a) { }
        });
        return sp;
    }

    static Button button(Context c, String t, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(t);
        b.setOnClickListener(l);
        if (dark) {
            b.setAllCaps(false);
            b.setTextColor(cText);
            GradientDrawable g = new GradientDrawable();
            g.setColor((cAccent & 0x00FFFFFF) | 0x40000000);
            g.setCornerRadius(dp(c, 24));
            b.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 48));
            lp.bottomMargin = dp(c, 8);
            b.setLayoutParams(lp);
        }
        return b;
    }

    // ---------- tap-to-open rows (no inline spinners/sliders, so scrolling can't change a setting) ----------
    static LinearLayout row(Context c, String title, String value) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 12);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(16);
        t.setTextColor(cText);
        TextView v = new TextView(c);
        v.setText(value);
        v.setTextSize(13);
        v.setTextColor(cSub);
        r.addView(t);
        r.addView(v);
        r.setClickable(true);
        if (dark) {
            r.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
            card(c, r);
        } else {
            r.setPadding(0, p, 0, p);
            TypedValue tv = new TypedValue();
            if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) r.setBackgroundResource(tv.resourceId);
        }
        return r;
    }

    static void setValue(LinearLayout r, String s) { ((TextView) r.getChildAt(1)).setText(s); }

    static View choiceRow(final Context c, final String title, final String[] items, final String key, final int def, final IntCb cb) {
        final boolean dk = dark;
        final LinearLayout r = row(c, title, items[Math.min(items.length - 1, Prefs.i(c, key, def))]);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dlg(c, dk).setTitle(title)
                    .setSingleChoiceItems(items, Math.min(items.length - 1, Prefs.i(c, key, def)), new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Prefs.put(c, key, w);
                            setValue(r, items[w]);
                            d.dismiss();
                            changed();
                            if (cb != null) cb.run(w);
                        }
                    }).setNegativeButton("Cancel", null).show();
            }
        });
        return r;
    }

    static View sliderRow(final Context c, final String title, final String key, final int max, final int def, final String unit) {
        final boolean dk = dark;
        final int accent = cAccent;
        final LinearLayout r = row(c, title, Prefs.i(c, key, def) + unit);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                LinearLayout l = new LinearLayout(c);
                l.setOrientation(LinearLayout.VERTICAL);
                int p = dp(c, 20);
                l.setPadding(p, p, p, p);
                final TextView tv = new TextView(c);
                tv.setTextSize(18);
                final SeekBar sb = new SeekBar(c);
                sb.setMax(max);
                sb.setProgress(Prefs.i(c, key, def));
                if (dk) {
                    sb.setProgressTintList(ColorStateList.valueOf(accent));
                    sb.setThumbTintList(ColorStateList.valueOf(accent));
                }
                tv.setText(sb.getProgress() + unit);
                sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int pr, boolean u) { tv.setText(pr + unit); }
                    public void onStartTrackingTouch(SeekBar s) { }
                    public void onStopTrackingTouch(SeekBar s) { }
                });
                l.addView(tv);
                l.addView(sb);
                dlg(c, dk).setTitle(title).setView(scroll(c, l))
                    .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Prefs.put(c, key, sb.getProgress());
                            setValue(r, sb.getProgress() + unit);
                            changed();
                        }
                    }).setNegativeButton("Cancel", null).show();
            }
        });
        return r;
    }

    static String colorName(int v) { return v == 0 ? "Automatic" : String.format("#%06X", v & 0xFFFFFF); }

    static View colorRow(Context c, String title, String key) { return colorRow(c, title, key, null); }

    static View colorRow(final Context c, final String title, final String key, final Panels.Actions act) {
        final boolean dk = dark;
        final LinearLayout r = row(c, title, colorName(Prefs.i(c, key, 0)));
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (act != null) {   // in-app page: colour wheel + Select / Automatic, with the sheet's back button
                    act.push(title, new Panels.PageBuilder() {
                        public void build(LinearLayout col) {
                            final ColorPicker pk = new ColorPicker(c, Prefs.i(c, key, 0));
                            col.addView(pk, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                            Button sel = button(c, "Select", new View.OnClickListener() {
                                public void onClick(View x) { Prefs.put(c, key, pk.getColor()); changed(); act.pop(); }
                            });
                            Button auto = button(c, "Automatic", new View.OnClickListener() {
                                public void onClick(View x) { Prefs.put(c, key, 0); changed(); act.pop(); }
                            });
                            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) sel.getLayoutParams();
                            if (lp != null) lp.topMargin = dp(c, 16);
                            col.addView(sel);
                            col.addView(auto);
                        }
                    });
                    return;
                }
                final ColorPicker cp = new ColorPicker(c, Prefs.i(c, key, 0));
                LinearLayout l = new LinearLayout(c);
                int p = dp(c, 16);
                l.setPadding(p, p, p, p);
                l.addView(cp, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                dlg(c, dk).setTitle(title).setView(scroll(c, l))   // scrollable, so it still fits in landscape
                    .setPositiveButton("Select", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Prefs.put(c, key, cp.getColor());
                            setValue(r, colorName(cp.getColor()));
                            changed();
                        }
                    })
                    .setNeutralButton("Automatic", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Prefs.put(c, key, 0);
                            setValue(r, colorName(0));
                            changed();
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
            }
        });
        return r;
    }

    static String hm(int mins) { return String.format("%02d:%02d", mins / 60, mins % 60); }

    static View timeRow(final Context c, final String title, final String key, final int def) {
        final LinearLayout r = row(c, title, hm(Prefs.i(c, key, def)));
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int cur = Prefs.i(c, key, def);
                new android.app.TimePickerDialog(c, new android.app.TimePickerDialog.OnTimeSetListener() {
                    public void onTimeSet(TimePicker tp, int h, int m) {
                        Prefs.put(c, key, h * 60 + m);
                        setValue(r, hm(h * 60 + m));
                        changed();
                    }
                }, cur / 60, cur % 60, true).show();
            }
        });
        return r;
    }

    static ScrollView scroll(Context c, View v) {
        ScrollView s = new ScrollView(c);
        s.addView(v);
        return s;
    }
}
