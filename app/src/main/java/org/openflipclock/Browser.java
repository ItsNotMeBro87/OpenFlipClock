package org.openflipclock;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Wallpaper browser shown inside the app (as a sheet page) for Wallhaven ("wh"), Pexels ("px") and Bing daily ("bing").
 * Tap a thumbnail to preview, then set it as wallpaper or go back.
 */
final class Browser extends LinearLayout {
    private final Context ctx;
    private final String kind;
    private final Panels.Actions act;
    private final List<Sources.Item> items = new ArrayList<Sources.Item>();
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private GridView grid;
    private BaseAdapter ad;
    private EditText q;
    private TextView status;
    private int page = 1, gen = 0;
    private boolean loading, more = true;
    private String query = "";

    Browser(Context c, String kind, Panels.Actions a) {
        super(c);
        ctx = c; this.kind = kind; act = a;
        setOrientation(VERTICAL);
        int p = UI.dp(c, 12);
        setPadding(p, 0, p, p);
        boolean wh = kind.equals("wh"), px = kind.equals("px");

        if (wh || px) {
            LinearLayout row = new LinearLayout(c);
            q = new EditText(c);
            q.setHint(px ? "Search Pexels (empty = curated)" : "Search Wallhaven");
            q.setHintTextColor(UI.cSub);
            q.setTextColor(UI.cText);
            q.setSingleLine(true);
            q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0x16FFFFFF);
            g.setCornerRadius(UI.dp(c, 24));
            q.setBackground(g);
            q.setPadding(UI.dp(c, 16), 0, UI.dp(c, 16), 0);
            q.setOnEditorActionListener((v, actionId, e) -> { doSearch(); return true; });
            LayoutParams ql = new LayoutParams(0, UI.dp(c, 44), 1);
            ql.rightMargin = UI.dp(c, 6);
            row.addView(q, ql);
            row.addView(UI.button(c, "Go", v -> doSearch()), new LayoutParams(UI.dp(c, 72), UI.dp(c, 44)));
            addView(row);
        }
        LinearLayout row2 = new LinearLayout(c);
        if (wh) {
            row2.addView(UI.button(c, "Filters", v -> filtersDialog()), wl());
            row2.addView(UI.button(c, "API key", v -> keyDialog()), wl());
            row2.addView(UI.button(c, "Auto-update", v -> autoDialog()), wl());
        } else if (px) {
            row2.addView(UI.button(c, "Orientation", v -> orientDialog()), wl());
            row2.addView(UI.button(c, "API key", v -> keyDialog()), wl());
        } else {
            row2.addView(UI.button(c, "Region", v -> regionDialog()), wl());
            row2.addView(UI.button(c, "Daily update", v -> dailyDialog()), wl());
        }
        LayoutParams r2 = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2.topMargin = UI.dp(c, 8);
        addView(row2, r2);
        TextView note = new TextView(c);
        note.setTextSize(12);
        note.setTextColor(UI.cSub);
        note.setPadding(UI.dp(c, 6), UI.dp(c, 4), 0, 0);
        note.setText(px ? "Photos provided by Pexels (pexels.com)" : wh ? "Wallpapers from wallhaven.cc" : "Bing's picture of the day, last 8 days. Pictures belong to their owners; personal use.");
        addView(note);
        status = new TextView(c);
        status.setTextColor(UI.cSub);
        status.setPadding(UI.dp(c, 6), UI.dp(c, 4), 0, UI.dp(c, 4));
        addView(status);

        grid = new GridView(c);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(UI.dp(c, 130));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(UI.dp(c, 8));
        grid.setVerticalSpacing(UI.dp(c, 8));
        ad = new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup parent) {
                ImageView iv = (ImageView) cv;
                if (iv == null) {
                    iv = new ImageView(ctx);
                    iv.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(ctx, 96)));
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setBackgroundColor(0x22FFFFFF);
                    iv.setClipToOutline(true);
                    iv.setOutlineProvider(new ViewOutlineProvider() {
                        @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), UI.dp(ctx, 14)); }
                    });
                }
                String url = items.get(i).thumb;
                iv.setTag(url);
                Bitmap bm = cache.get(url);
                if (bm != null) iv.setImageBitmap(bm); else { iv.setImageDrawable(null); load(url, iv); }
                return iv;
            }
        };
        grid.setAdapter(ad);
        grid.setOnItemClickListener((parent, v, i, id) -> preview(items.get(i)));
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int s) { }
            public void onScroll(AbsListView v, int first, int vis, int total) {
                if (!kind.equals("bing") && more && !loading && total > 0 && first + vis >= total - 4) search(false);
            }
        });
        addView(grid, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (px && Prefs.s(c, "px_key", "").trim().isEmpty()) keyDialog(); else search(true);
    }

    /** True when the picture grid is scrolled to its very top (used so a swipe down can close the sheet). */
    boolean atTop() { return grid == null || grid.getChildCount() == 0 || (grid.getFirstVisiblePosition() == 0 && grid.getChildAt(0).getTop() >= 0); }

    private LayoutParams wl() {
        LayoutParams lp = new LayoutParams(0, UI.dp(ctx, 44), 1);
        lp.rightMargin = UI.dp(ctx, 6);
        return lp;
    }

    @Override protected void onDetachedFromWindow() { pool.shutdownNow(); super.onDetachedFromWindow(); }

    // ------------------------------------------------------------------ loading
    private void doSearch() {
        query = q.getText().toString().trim();
        InputMethodManager im = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(q.getWindowToken(), 0);
        search(true);
    }

    private List<Sources.Item> fetch(int pg) throws Exception {
        if (kind.equals("px")) return Sources.pexels(ctx, query, pg);
        if (kind.equals("bing")) return Sources.bing(ctx);
        List<Sources.Item> out = new ArrayList<Sources.Item>();
        for (Wallhaven.Item w : Wallhaven.search(ctx, query, Wallhaven.SORTS[Prefs.i(ctx, "wh_sort", 0)], pg)) {
            Sources.Item it = new Sources.Item();
            it.thumb = w.thumb; it.preview = w.large; it.full = w.path; it.caption = w.res;
            out.add(it);
        }
        return out;
    }

    /** A new search always wins over a request still in flight, so "Go" works immediately. */
    private void search(boolean reset) {
        if (!reset && loading) return;
        if (reset) { gen++; page = 1; items.clear(); ad.notifyDataSetChanged(); more = true; }
        loading = true;
        status.setText("Loading…");
        final int pg = page, g = gen;
        pool.execute(() -> {
            try {
                final List<Sources.Item> r = fetch(pg);
                post(() -> {
                    if (g != gen) return;
                    items.addAll(r); more = !r.isEmpty() && !kind.equals("bing"); page++; loading = false;
                    ad.notifyDataSetChanged();
                    status.setText(items.isEmpty() ? "No results" : "");
                });
            } catch (final Exception e) {
                post(() -> { if (g != gen) return; loading = false; status.setText("Error: " + e.getMessage()); });
            }
        });
    }

    private void load(final String url, final ImageView iv) {
        pool.execute(() -> {
            try {
                byte[] d = Sources.get(url, null);
                final Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length);
                if (bm == null) return;
                cache.put(url, bm);
                iv.post(() -> { if (url.equals(iv.getTag())) iv.setImageBitmap(bm); });
            } catch (Exception ignored) { }
        });
    }

    // ------------------------------------------------------------------ preview + set
    private void preview(final Sources.Item it) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(VERTICAL);
        int p = UI.dp(ctx, 12);
        l.setPadding(p, p, p, p);
        ImageView iv = new ImageView(ctx);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setTag(it.preview);
        Bitmap bm = cache.get(it.preview);
        if (bm != null) iv.setImageBitmap(bm); else load(it.preview, iv);
        l.addView(iv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView cap = new TextView(ctx);
        cap.setText(it.caption);
        cap.setTextSize(13);
        cap.setPadding(0, UI.dp(ctx, 8), 0, 0);
        l.addView(cap);
        AlertDialog.Builder b = UI.dlg(ctx, true).setView(UI.scroll(ctx, l))   // scrollable in landscape
            .setPositiveButton("Set as wallpaper", (d, w) -> setWallpaper(it))
            .setNegativeButton("Back", null);
        if (kind.equals("px") && it.link != null)
            b.setNeutralButton("Open on Pexels", (d, w) -> { try { ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(it.link))); } catch (Exception ignored) { } });
        b.show();
    }

    private void setWallpaper(final Sources.Item it) {
        Toast.makeText(ctx, "Downloading…", Toast.LENGTH_SHORT).show();
        final Context app = ctx.getApplicationContext();
        final int look = kind.equals("px") ? Prefs.A_PEXELS : kind.equals("bing") ? Prefs.A_BING : Prefs.A_WALLHAVEN;
        new Thread(() -> {
            try {
                Sources.download(app, it, Prefs.bgFile(look));
                Prefs.put(app, "look", look);
                Library.record(app, Prefs.bgFile(look));
                post(() -> { Toast.makeText(ctx, "Wallpaper set", Toast.LENGTH_SHORT).show(); UI.changed(); act.pop(); });
            } catch (final Exception e) {
                post(() -> Toast.makeText(ctx, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    // ------------------------------------------------------------------ dialogs
    private void keyDialog() {
        final boolean px = kind.equals("px");
        final String key = px ? "px_key" : "wh_key";
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(VERTICAL);
        int p = UI.dp(ctx, 16);
        l.setPadding(p, p, p, p);
        TextView n = new TextView(ctx);
        n.setTextSize(13);
        n.setText(px ? "Get a free key at pexels.com/api and paste it here. Pexels limits requests (about 200 per hour)."
                : "Optional. Needed only for NSFW results. Find it in your wallhaven.cc account settings.");
        l.addView(n);
        final EditText e = new EditText(ctx);
        e.setSingleLine(true);
        e.setHint("API key");
        e.setText(Prefs.s(ctx, key, ""));
        l.addView(e);
        UI.dlg(ctx, true).setTitle(px ? "Pexels API key" : "Wallhaven API key").setView(UI.scroll(ctx, l))
            .setPositiveButton("Save", (d, w) -> { Prefs.put(ctx, key, e.getText().toString().trim()); search(true); })
            .setNegativeButton("Cancel", null).show();
    }

    private void filtersDialog() {
        ScrollView sv = new ScrollView(ctx);
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(VERTICAL);
        int p = UI.dp(ctx, 16);
        l.setPadding(p, p, p, p);
        sv.addView(l);
        l.addView(UI.label(ctx, "Categories", true));
        l.addView(UI.check(ctx, "General", "wh_gen", true));
        l.addView(UI.check(ctx, "Anime", "wh_ani", true));
        l.addView(UI.check(ctx, "People", "wh_peo", true));
        l.addView(UI.label(ctx, "Purity", true));
        l.addView(UI.check(ctx, "SFW", "wh_sfw", true));
        l.addView(UI.check(ctx, "Sketchy", "wh_sky", false));
        CheckBox ns = UI.check(ctx, "NSFW (needs API key)", "wh_nsfw", false);
        ns.setOnCheckedChangeListener((b, on) -> {
            Prefs.put(ctx, "wh_nsfw", on);
            if (on && Prefs.s(ctx, "wh_key", "").trim().isEmpty()) keyDialog();
        });
        l.addView(ns);
        l.addView(UI.label(ctx, "Orientation", true));
        l.addView(UI.spinner(ctx, new String[]{"Any", "Wide (landscape)", "Portrait"}, "wh_ratio", 0, null));
        l.addView(UI.label(ctx, "Sort by", true));
        l.addView(UI.spinner(ctx, new String[]{"Latest", "Relevance", "Random", "Views", "Favorites", "Toplist"}, "wh_sort", 0, null));
        UI.dlg(ctx, true).setTitle("Filters").setView(sv).setPositiveButton("Apply", (d, w) -> search(true)).show();
    }

    private void autoDialog() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(VERTICAL);
        int p = UI.dp(ctx, 16);
        l.setPadding(p, p, p, p);
        final CheckBox on = new CheckBox(ctx);
        on.setText("Change wallpaper automatically");
        on.setChecked(Prefs.b(ctx, "wh_auto", false));
        l.addView(on);
        final EditText qe = new EditText(ctx);
        qe.setHint("Search query (empty = random)");
        qe.setSingleLine(true);
        qe.setText(Prefs.s(ctx, "wh_query", ""));
        l.addView(qe);
        l.addView(UI.label(ctx, "Change every", false));
        LinearLayout r = new LinearLayout(ctx);
        long mins = Math.max(5, Prefs.l(ctx, "wh_interval", 30));
        boolean hrs = mins >= 60 && mins % 60 == 0;
        final EditText num = new EditText(ctx);
        num.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        num.setText(String.valueOf(hrs ? mins / 60 : mins));
        final Spinner unit = new Spinner(ctx);
        unit.setAdapter(new ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_dropdown_item, new String[]{"minutes", "hours"}));
        unit.setSelection(hrs ? 1 : 0);
        r.addView(num, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(unit);
        l.addView(r);
        final CheckBox wifi = new CheckBox(ctx);
        wifi.setText("Only on unmetered network (Wi-Fi)");
        wifi.setChecked(Prefs.b(ctx, "wh_wifi", true));
        l.addView(wifi);
        TextView note = new TextView(ctx);
        note.setTextSize(12);
        note.setText("Pictures are not collected: each new wallpaper replaces the previous one. Runs only while the clock is on screen. Minimum 5 minutes.");
        l.addView(note);
        UI.dlg(ctx, true).setTitle("Auto-update").setView(UI.scroll(ctx, l))
            .setPositiveButton("Save", (d, w) -> {
                long v = 30;
                try { v = Long.parseLong(num.getText().toString().trim()); } catch (Exception ignored) { }
                if (unit.getSelectedItemPosition() == 1) v *= 60;
                Prefs.put(ctx, "wh_interval", Math.max(5L, v));
                Prefs.put(ctx, "wh_query", qe.getText().toString().trim());
                Prefs.put(ctx, "wh_wifi", wifi.isChecked());
                Prefs.put(ctx, "wh_auto", on.isChecked());
                Prefs.put(ctx, "wh_last", 0L);
                if (on.isChecked()) Prefs.put(ctx, "look", Prefs.A_WALLHAVEN);
                UI.changed();
            }).setNegativeButton("Cancel", null).show();
    }

    private void orientDialog() {
        UI.dlg(ctx, true).setTitle("Orientation")
            .setSingleChoiceItems(new String[]{"Match my screen", "Any", "Landscape", "Portrait"}, Prefs.i(ctx, "px_orient", 0),
                (d, w) -> { Prefs.put(ctx, "px_orient", w); d.dismiss(); search(true); })
            .setNegativeButton("Cancel", null).show();
    }

    private void regionDialog() {
        UI.dlg(ctx, true).setTitle("Region")
            .setSingleChoiceItems(Sources.MKT_NAMES, Prefs.i(ctx, "bing_mkt", 0),
                (d, w) -> { Prefs.put(ctx, "bing_mkt", w); d.dismiss(); search(true); })
            .setNegativeButton("Cancel", null).show();
    }

    private void dailyDialog() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(VERTICAL);
        int p = UI.dp(ctx, 16);
        l.setPadding(p, p, p, p);
        l.addView(UI.check(ctx, "Update wallpaper automatically once a day", "bing_auto", false));
        l.addView(UI.check(ctx, "Only on unmetered network (Wi-Fi)", "wh_wifi", true));
        TextView n = new TextView(ctx);
        n.setTextSize(12);
        n.setText("Checked when the clock is opened. The previous picture is replaced, nothing piles up on your phone.");
        l.addView(n);
        UI.dlg(ctx, true).setTitle("Daily update").setView(UI.scroll(ctx, l)).setPositiveButton("OK", null).show();
    }
}
