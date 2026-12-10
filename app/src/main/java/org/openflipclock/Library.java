package org.openflipclock;

import android.content.Context;
import android.graphics.Bitmap;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * Wallpaper library: the last 20 wallpapers you picked yourself ("recent") plus any number of starred ones.
 * Starred wallpapers are never deleted automatically. Each entry is a screen-sized JPEG + a small thumbnail.
 */
final class Library {
    static final int MAX_RECENT = 20;
    static final class Entry { String id; boolean star; long ts; }

    static File dir(Context c) { File d = new File(c.getFilesDir(), "lib"); d.mkdirs(); return d; }
    static File full(Context c, String id) { return new File(dir(c), id + ".jpg"); }
    static File thumb(Context c, String id) { return new File(dir(c), id + "_t.jpg"); }

    static List<Entry> load(Context c) {
        List<Entry> l = new ArrayList<Entry>();
        try {
            JSONArray a = new JSONArray(Prefs.s(c, "lib", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.id = o.getString("id"); e.star = o.optBoolean("star"); e.ts = o.optLong("ts");
                l.add(e);
            }
        } catch (Exception ignored) { }
        return l;
    }

    static void save(Context c, List<Entry> l) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : l) { JSONObject o = new JSONObject(); o.put("id", e.id); o.put("star", e.star); o.put("ts", e.ts); a.put(o); }
        } catch (Exception ignored) { }
        Prefs.put(c, "lib", a.toString());
    }

    private static String md5(byte[] d) throws Exception {
        byte[] h = MessageDigest.getInstance("MD5").digest(d);
        StringBuilder sb = new StringBuilder();
        for (byte b : h) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static void write(File f, byte[] d) throws IOException {
        FileOutputStream o = new FileOutputStream(f);
        o.write(d);
        o.close();
    }

    /** Adds the current background file (e.g. bg_wh.jpg) to the library. Same picture again = moved to the front. */
    static void record(Context c, String bgName) {
        try {
            File src = new File(c.getFilesDir(), bgName);
            if (!src.exists()) return;
            byte[] d = Img.readAll(new FileInputStream(src));
            String id = md5(d);
            Prefs.put(c, "lib_cur", id);
            List<Entry> l = load(c);
            Entry e = null;
            for (Entry x : l) if (x.id.equals(id)) e = x;
            if (e != null) e.ts = System.currentTimeMillis();
            else {
                write(full(c, id), d);
                Bitmap b = Img.decode(d, 320);
                if (b != null) {
                    float s = 320f / Math.max(b.getWidth(), b.getHeight());
                    Bitmap t = s < 1 ? Bitmap.createScaledBitmap(b, Math.max(1, (int) (b.getWidth() * s)), Math.max(1, (int) (b.getHeight() * s)), true) : b;
                    FileOutputStream o = new FileOutputStream(thumb(c, id));
                    t.compress(Bitmap.CompressFormat.JPEG, 80, o);
                    o.close();
                }
                e = new Entry();
                e.id = id; e.ts = System.currentTimeMillis();
                l.add(e);
            }
            trim(c, l);
            save(c, l);
        } catch (Exception ignored) { }
    }

    private static void trim(Context c, List<Entry> l) {
        List<Entry> rec = new ArrayList<Entry>();
        for (Entry e : l) if (!e.star) rec.add(e);
        Collections.sort(rec, new Comparator<Entry>() { public int compare(Entry a, Entry b) { return Long.compare(b.ts, a.ts); } });
        for (int i = MAX_RECENT; i < rec.size(); i++) { delFiles(c, rec.get(i).id); l.remove(rec.get(i)); }
    }

    private static void delFiles(Context c, String id) { full(c, id).delete(); thumb(c, id).delete(); }

    static void setStar(Context c, String id, boolean star) {
        List<Entry> l = load(c);
        for (Entry e : l) if (e.id.equals(id)) { e.star = star; if (!star) e.ts = System.currentTimeMillis(); }   // unstarred = most recent, so it is not deleted by accident
        trim(c, l);
        save(c, l);
    }

    static void remove(Context c, String id) {
        List<Entry> l = load(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) l.remove(i);
        delFiles(c, id);
        save(c, l);
    }

    /** Makes a library picture the current background. */
    static void apply(Context c, String id) throws IOException {
        Prefs.put(c, "lib_cur", id);
        write(new File(c.getFilesDir(), "bg_lib.jpg"), Img.readAll(new FileInputStream(full(c, id))));
        Prefs.put(c, "look", Prefs.A_LIB);
    }

    static long bytes(Context c) {
        long n = 0;
        File[] f = dir(c).listFiles();
        if (f != null) for (File x : f) n += x.length();
        return n;
    }
}
