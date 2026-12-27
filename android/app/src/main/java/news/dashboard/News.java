package news.dashboard;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Loads the brief from the website and keeps the last good copy on the phone. */
final class News {
    /** The website. The app shows this same page, and the widget reads the same data.json, so phone and iPad always agree. */
    static final String SITE = "https://guogabriel.github.io/news-dashboard/";
    static final long HOUR = 3600_000L, DAY = 24 * HOUR;

    /** One at a time: the app and the 30-minute job can both ask. Call off the main thread. Returns false if it did not load: then the last copy stays. */
    static synchronized boolean refresh(Context c) {
        try {
            JSONObject brief = new JSONObject(get(SITE + "data.json"));
            brief.getJSONArray("items");
            write(c, brief);
            return true;
        } catch (IOException | JSONException e) { Log.w("News", "brief", e); return false; }
    }

    /** The stories in the order of the file: the most important first. */
    static List<JSONObject> stories(JSONObject brief) {
        JSONArray a = brief.optJSONArray("items");
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; a != null && i < Math.min(a.length(), 30); i++) if (a.optJSONObject(i) != null && !a.optJSONObject(i).optString("title").isEmpty()) out.add(a.optJSONObject(i));
        return out;
    }

    /** The line for the topics that have no story, the same as on the website. Empty if each has one. */
    static String quiet(List<JSONObject> stories) {
        List<String> none = new ArrayList<>();
        for (String s : new String[] {"News", "AI", "Gaming"}) if (stories.stream().noneMatch(i -> i.optString("section").equals(s))) none.add(s.equals("News") ? "world or local news" : s);
        return none.isEmpty() ? "" : "Nothing big in " + String.join(" or ", none) + " today.";
    }

    /** "Breaking" or "New", else the topic. */
    static String word(JSONObject i) { String l = i.optString("label"); return l.equals("Breaking") || l.equals("New") ? l : i.optString("section"); }

    /** A time in ms, or 0. The daily run may give only a day. */
    static long time(String t) {
        try { return (t.length() == 10 ? java.time.LocalDate.parse(t).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant() : java.time.OffsetDateTime.parse(t).toInstant()).toEpochMilli(); }
        catch (java.time.DateTimeException e) { return 0; }
    }

    static String age(long ms) { return ms < HOUR ? Math.max(1, ms / 60_000) + "m" : ms < DAY ? ms / HOUR + "h" : ms / DAY + "d"; }

    private static String get(String address) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(10_000);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);   // readAllBytes needs Android 13
            return out.toString("UTF-8").trim();
        }
        finally { h.disconnect(); }
    }

    private static AtomicFile file(Context c) { return new AtomicFile(new File(c.getFilesDir(), "news.json")); }

    static JSONObject read(Context c) {
        try { return new JSONObject(new String(file(c).readFully(), StandardCharsets.UTF_8)); } catch (IOException | JSONException e) { return new JSONObject(); }
    }

    static void write(Context c, JSONObject o) {
        AtomicFile f = file(c);
        FileOutputStream s = null;
        try { s = f.startWrite(); s.write(o.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(s); }
        catch (IOException e) { Log.w("News", "save", e); if (s != null) f.failWrite(s); }
    }
}
