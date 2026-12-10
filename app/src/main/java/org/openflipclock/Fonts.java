package org.openflipclock;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;

/** Clock fonts come from the fonts built into Android (no files added to the APK). */
final class Fonts {
    static final String[] NAMES = {"Sans (default)", "Condensed", "Serif", "Monospace", "Casual", "Cursive", "Serif mono"};
    static final String[] FAMILY = {"sans-serif", "sans-serif-condensed", "serif", "monospace", "casual", "cursive", "serif-monospace"};
    static final String[] WEIGHTS = {"Thin", "Light", "Regular", "Medium", "Bold", "Black"};
    private static final int[] CSS = {100, 300, 400, 500, 700, 900};

    static Typeface get(Context c) {
        int f = Math.min(FAMILY.length - 1, Prefs.i(c, "font_family", 0)), w = Math.min(5, Prefs.i(c, "font_weight", 4));
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(Typeface.create(FAMILY[f], Typeface.NORMAL), CSS[w], false);
        if (f == 0) {
            String[] n = {"sans-serif-thin", "sans-serif-light", "sans-serif", "sans-serif-medium", "sans-serif", "sans-serif-black"};
            return Typeface.create(n[w], w == 4 ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (f == 1) return Typeface.create(w <= 1 ? "sans-serif-condensed-light" : "sans-serif-condensed", w >= 4 ? Typeface.BOLD : Typeface.NORMAL);
        return Typeface.create(FAMILY[f], w >= 3 ? Typeface.BOLD : Typeface.NORMAL);
    }
}
