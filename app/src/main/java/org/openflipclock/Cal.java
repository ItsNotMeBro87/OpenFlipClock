package org.openflipclock;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Calendar subscriptions (ICS / iCal feeds, e.g. public holidays). Feeds are downloaded only when you add them,
 * press Refresh, or open the calendar and a feed is older than a week. They are kept on the phone as plain files.
 */
final class Cal {
    static final class Src { int id; String name = "", url = ""; boolean on = true; long fetched; int color; }
    static final class Ev { int y, m, d; String title; int color; }
    private static final class Raw { int y, m, d, span = 1; String title; boolean yearly; }

    static final int[] COLORS = {0xFFFF8A65, 0xFF4FC3F7, 0xFF81C784, 0xFFBA68C8, 0xFFFFD54F, 0xFFF06292};
    /** Country name -> Office Holidays feed name (https://www.officeholidays.com/ics/<name>). */
    static final String[][] COUNTRIES = {
        {"Indonesia", "indonesia"}, {"Malaysia", "malaysia"}, {"Singapore", "singapore"}, {"Philippines", "philippines"},
        {"Thailand", "thailand"}, {"Vietnam", "vietnam"}, {"India", "india"}, {"Pakistan", "pakistan"}, {"Bangladesh", "bangladesh"},
        {"Japan", "japan"}, {"South Korea", "south-korea"}, {"China", "china"}, {"Australia", "australia"}, {"New Zealand", "new-zealand"},
        {"United Kingdom", "united-kingdom"}, {"Ireland", "ireland"}, {"United States", "usa"}, {"Canada", "canada"}, {"Mexico", "mexico"},
        {"Brazil", "brazil"}, {"Argentina", "argentina"}, {"Germany", "germany"}, {"France", "france"}, {"Spain", "spain"}, {"Italy", "italy"},
        {"Netherlands", "netherlands"}, {"Belgium", "belgium"}, {"Switzerland", "switzerland"}, {"Austria", "austria"}, {"Poland", "poland"},
        {"Sweden", "sweden"}, {"Norway", "norway"}, {"Denmark", "denmark"}, {"Finland", "finland"}, {"Portugal", "portugal"},
        {"Turkey", "turkey"}, {"Saudi Arabia", "saudi-arabia"}, {"United Arab Emirates", "united-arab-emirates"}, {"Egypt", "egypt"},
        {"South Africa", "south-africa"}, {"Nigeria", "nigeria"}, {"Kenya", "kenya"}};
    static {
        Arrays.sort(COUNTRIES, new Comparator<String[]>() { public int compare(String[] a, String[] b) { return a[0].compareToIgnoreCase(b[0]); } });
    }
    private static final long STALE = 7L * 24 * 3600 * 1000;
    private static final Map<Integer, List<Raw>> cache = new HashMap<Integer, List<Raw>>();
    private static final Map<Integer, Long> stamp = new HashMap<Integer, Long>();
    static String lastError = "";

    // ------------------------------------------------------------------ sources
    static List<Src> load(Context c) {
        List<Src> l = new ArrayList<Src>();
        try {
            JSONArray a = new JSONArray(Prefs.s(c, "cals", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Src s = new Src();
                s.id = o.getInt("id"); s.name = o.optString("name"); s.url = o.optString("url");
                s.on = o.optBoolean("on", true); s.fetched = o.optLong("fetched"); s.color = o.optInt("color", COLORS[0]);
                l.add(s);
            }
        } catch (Exception ignored) { }
        return l;
    }

    static void save(Context c, List<Src> l) {
        JSONArray a = new JSONArray();
        try {
            for (Src s : l) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("name", s.name); o.put("url", s.url); o.put("on", s.on); o.put("fetched", s.fetched); o.put("color", s.color);
                a.put(o);
            }
        } catch (Exception ignored) { }
        Prefs.put(c, "cals", a.toString());
    }

    static File file(Context c, int id) { return new File(c.getFilesDir(), "cal_" + id + ".ics"); }

    static Src add(Context c, String name, String url) {
        List<Src> l = load(c);
        int id = 1;
        for (Src s : l) id = Math.max(id, s.id + 1);
        Src n = new Src();
        n.id = id; n.name = name; n.url = normalizeUrl(url); n.color = COLORS[id % COLORS.length];
        l.add(n);
        save(c, l);
        return n;
    }

    static void update(Context c, Src s) {
        List<Src> l = load(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == s.id) l.set(i, s);
        save(c, l);
    }

    static void remove(Context c, int id) {
        List<Src> l = load(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        save(c, l);
        file(c, id).delete();
        cache.remove(id);
        stamp.remove(id);
    }

    /** webcal:// links work too, and a "subscribe" page link from officeholidays.com is turned into its feed link. */
    static String normalizeUrl(String u) {
        u = u.trim();
        if (u.toLowerCase(Locale.ROOT).startsWith("webcals://")) u = "https://" + u.substring(10);
        else if (u.toLowerCase(Locale.ROOT).startsWith("webcal://")) u = "https://" + u.substring(9);
        else if (!u.toLowerCase(Locale.ROOT).startsWith("http")) u = "https://" + u;
        if (u.contains("officeholidays.com/subscribe/")) u = u.replace("officeholidays.com/subscribe/", "officeholidays.com/ics/");
        return u;
    }

    // ------------------------------------------------------------------ download
    static void fetch(Context c, Src s) throws IOException {
        HttpURLConnection u = (HttpURLConnection) new URL(normalizeUrl(s.url)).openConnection();
        u.setConnectTimeout(15000);
        u.setReadTimeout(30000);
        u.setRequestProperty("User-Agent", "OpenFlipClock/0.3 (calendar subscription)");
        u.setRequestProperty("Accept", "text/calendar, */*");
        int code = u.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code);
        byte[] d;
        try { d = Img.readAll(u.getInputStream()); } finally { u.disconnect(); }
        if (d.length > 6 * 1024 * 1024) throw new IOException("Calendar file is too large");
        String head = new String(d, 0, Math.min(d.length, 200), "UTF-8");
        if (!head.contains("BEGIN:VCALENDAR")) throw new IOException("That link is not an ICS calendar feed");
        FileOutputStream o = new FileOutputStream(file(c, s.id));
        o.write(d);
        o.close();
        s.fetched = System.currentTimeMillis();
        update(c, s);
        cache.remove(s.id);
    }

    static boolean needsRefresh(Context c) {
        long now = System.currentTimeMillis();
        for (Src s : load(c)) if (s.on && (s.fetched == 0 || now - s.fetched > STALE)) return true;
        return false;
    }

    /** Downloads in the background; "done" runs on the main thread. */
    static void refreshAsync(final Context app, final boolean force, final Runnable done) {
        new Thread(new Runnable() {
            public void run() {
                long now = System.currentTimeMillis();
                StringBuilder err = new StringBuilder();
                for (Src s : load(app)) {
                    if (!s.on || !(force || s.fetched == 0 || now - s.fetched > STALE)) continue;
                    try { fetch(app, s); } catch (Exception e) { err.append(s.name).append(": ").append(e.getMessage()).append("  "); }
                }
                lastError = err.toString().trim();
                if (done != null) new Handler(Looper.getMainLooper()).post(done);
            }
        }).start();
    }

    // ------------------------------------------------------------------ parsing
    private static int[] ymd(String v) {
        v = v.trim();
        try {
            int y = Integer.parseInt(v.substring(0, 4)), m = Integer.parseInt(v.substring(4, 6)) - 1, d = Integer.parseInt(v.substring(6, 8));
            if (v.endsWith("Z") && v.length() >= 15) {   // UTC time -> local date
                SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                Calendar c = Calendar.getInstance();
                c.setTime(f.parse(v.substring(0, 15)));
                return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), v.length() > 8 ? 0 : 1};
            }
            return new int[]{y, m, d, v.length() == 8 ? 1 : 0};
        } catch (Exception e) { return null; }
    }

    private static String unescape(String s) { return s.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\"); }

    private static List<Raw> parse(File f) throws IOException {
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        List<String> lines = new ArrayList<String>();
        StringBuilder cur = null;
        String ln;
        while ((ln = br.readLine()) != null) {   // unfold continuation lines
            if ((ln.startsWith(" ") || ln.startsWith("\t")) && cur != null) cur.append(ln.substring(1));
            else { if (cur != null) lines.add(cur.toString()); cur = new StringBuilder(ln); }
        }
        if (cur != null) lines.add(cur.toString());
        br.close();
        List<Raw> out = new ArrayList<Raw>();
        Raw r = null;
        boolean has = false, dateOnly = false;
        int[] end = null;
        for (String l : lines) {
            if (l.equals("BEGIN:VEVENT")) { r = new Raw(); has = false; dateOnly = false; end = null; }
            else if (l.equals("END:VEVENT")) {
                if (r != null && has && r.title != null) {
                    if (dateOnly && end != null) {
                        GregorianCalendar a = new GregorianCalendar(r.y, r.m, r.d), b = new GregorianCalendar(end[0], end[1], end[2]);
                        r.span = Math.max(1, (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0));   // end date is exclusive
                    }
                    out.add(r);
                }
                r = null;
            } else if (r != null) {
                int c = l.indexOf(':');
                if (c < 0) continue;
                String key = l.substring(0, c), val = l.substring(c + 1), name = key.contains(";") ? key.substring(0, key.indexOf(';')) : key;
                if (name.equals("DTSTART")) { int[] d = ymd(val); if (d != null) { r.y = d[0]; r.m = d[1]; r.d = d[2]; dateOnly = d[3] == 1; has = true; } }
                else if (name.equals("DTEND")) end = ymd(val);
                else if (name.equals("SUMMARY")) r.title = unescape(val);
                else if (name.equals("RRULE")) r.yearly = val.contains("FREQ=YEARLY") && !val.contains("INTERVAL");
            }
        }
        return out;
    }

    private static List<Raw> raw(Context c, Src s) {
        File f = file(c, s.id);
        if (!f.exists()) return new ArrayList<Raw>();
        Long st = stamp.get(s.id);
        if (st == null || st != f.lastModified() || !cache.containsKey(s.id)) {
            try { cache.put(s.id, parse(f)); } catch (Exception e) { cache.put(s.id, new ArrayList<Raw>()); }
            stamp.put(s.id, f.lastModified());
        }
        return cache.get(s.id);
    }

    /** All events of one month (month is 0-11), sorted by day. */
    static List<Ev> eventsFor(Context c, int year, int month) {
        List<Ev> out = new ArrayList<Ev>();
        for (Src s : load(c)) {
            if (!s.on) continue;
            for (Raw r : raw(c, s)) {
                if (r.yearly) {
                    if (r.m == month && year >= r.y) out.add(ev(year, month, r.d, r.title, s.color));
                } else {
                    GregorianCalendar g = new GregorianCalendar(r.y, r.m, r.d);
                    for (int i = 0; i < r.span && i < 62; i++) {
                        if (g.get(Calendar.YEAR) == year && g.get(Calendar.MONTH) == month) out.add(ev(year, month, g.get(Calendar.DAY_OF_MONTH), r.title, s.color));
                        g.add(Calendar.DAY_OF_MONTH, 1);
                    }
                }
            }
        }
        Collections.sort(out, new Comparator<Ev>() {
            public int compare(Ev a, Ev b) { return a.d != b.d ? a.d - b.d : a.title.compareTo(b.title); }
        });
        return out;
    }

    private static Ev ev(int y, int m, int d, String t, int col) {
        Ev e = new Ev();
        e.y = y; e.m = m; e.d = d; e.title = t; e.color = col;
        return e;
    }
}
