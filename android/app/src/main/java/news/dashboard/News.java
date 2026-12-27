package news.dashboard;

import android.content.Context;
import android.text.Html;
import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.*;
import java.time.Instant;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Loads the daily picks (labels, summaries) and the public feeds, and keeps the last good copy of each on the phone. */
final class News {
    /** The website. The app shows this same page, and the widget reads the same data.json, so phone and iPad always agree. */
    static final String SITE = "https://guogabriel.github.io/news-dashboard/";
    static final long HOUR = 3600_000L, DAY = 24 * HOUR;
    private static final String CBC = "https://www.cbc.ca/webfeed/rss/rss-", GLOBAL = "https://globalnews.ca/",
        HOYO = "https://bbs-api-os.hoyolab.com/community/post/wapi/getNewsList?page_size=5&type=1&gids=";
    /** key, section, how many, then address and source name: a second address is asked only when the first fails. */
    private static final String[][] FEEDS = {
        {"world", "News", "7", CBC + "world", "CBC", GLOBAL + "world/feed/", "Global News"},
        {"canada", "News", "7", CBC + "canada", "CBC", GLOBAL + "canada/feed/", "Global News"},
        {"montreal", "News", "7", CBC + "canada-montreal", "CBC Montreal", GLOBAL + "montreal/feed/", "Global News"},
        {"china", "News", "7", "https://www.scmp.com/rss/4/feed/", "SCMP"},
        {"ai", "AI", "12", "https://techcrunch.com/category/artificial-intelligence/feed/", "TechCrunch"},
        {"minecraft", "Gaming", "5", "https://www.minecraft.net/en-us/feeds/community-content/rss", "Minecraft"},
        {"genshin", "Gaming", "3", HOYO + 2, "Genshin"}, {"starrail", "Gaming", "3", HOYO + 6, "Star Rail"}, {"zenless", "Gaming", "3", HOYO + 8, "Zenless"},
    };
    private static final Pattern ITEM = Pattern.compile("<item[ >].*?</item>", Pattern.DOTALL), WORD = Pattern.compile("[\\p{L}\\d]{4,}");

    /** One at a time: the app and the 30-minute job can both ask. Call off the main thread. Returns false if nothing loaded. */
    static synchronized boolean refresh(Context c) {
        JSONObject saved = read(c);
        boolean any = false;
        try {
            try {
                JSONObject picks = new JSONObject(get(SITE + "data.json"));
                picks.getJSONArray("items");
                saved.put("picks", picks);
                any = true;
            } catch (IOException | JSONException e) { Log.w("News", "picks", e); }
            JSONObject feeds = saved.optJSONObject("feeds");
            if (feeds == null) feeds = new JSONObject();
            for (String[] f : FEEDS) for (int i = 3; i < f.length; i += 2) try {
                JSONArray list = parse(get(f[i]), f[1], f[i + 1], Integer.parseInt(f[2]));
                if (list.length() == 0) continue;
                feeds.put(f[0], list);
                any = true;
                break;
            } catch (IOException | JSONException e) { Log.w("News", f[0], e); }   // the last good headlines of this feed stay
            saved.put("feeds", feeds);
            if (any) write(c, saved);
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return any;
    }

    /** A feed's body as items in the shape of data.json, the newest first. */
    static JSONArray parse(String body, String section, String source, int most) throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        if (body.startsWith("{")) {
            JSONArray posts = new JSONObject(body).getJSONObject("data").getJSONArray("list");
            for (int i = 0; i < posts.length(); i++) {
                JSONObject p = posts.getJSONObject(i).getJSONObject("post");
                add(out, section, source + ": " + p.getString("subject"), "HoYoLAB", "https://www.hoyolab.com/article/" + p.getString("post_id"), p.getLong("created_at") * 1000);
            }
        } else {
            Matcher m = ITEM.matcher(body);
            while (m.find()) {
                String url = tag(m.group(), "link");
                if (url.isEmpty()) { Matcher a = Pattern.compile("<a10:link[^>]*href=\"([^\"]+)\"").matcher(m.group()); if (a.find()) url = plain(a.group(1)); }
                if (!url.endsWith("-es")) add(out, section, tag(m.group(), "title"), source, url, date(tag(m.group(), "pubDate")));   // Minecraft posts each piece in Spanish too
            }
        }
        out.sort((a, b) -> Long.compare(time(b), time(a)));
        return new JSONArray(out.subList(0, Math.min(most, out.size())));
    }

    private static void add(List<JSONObject> out, String section, String title, String source, String url, long at) throws JSONException {
        if (!title.isEmpty() && at > 0)
            out.add(new JSONObject().put("section", section).put("label", "").put("title", title).put("note", "").put("source", source).put("url", url).put("time", Instant.ofEpochMilli(at).toString()));
    }

    /** What a tab of the widget shows. Top: the daily picks, Breaking first. Latest: newer headlines that the picks do not cover. A section: its picks, then its headlines. */
    static List<JSONObject> stories(JSONObject saved, String tab, long now) {
        JSONObject picked = saved.optJSONObject("picks"), feeds = saved.optJSONObject("feeds");
        List<JSONObject> picks = list(picked == null ? null : picked.optJSONArray("items")), all = new ArrayList<>(), latest = new ArrayList<>();
        picks.sort((a, b) -> Boolean.compare(b.optString("label").equals("Breaking"), a.optString("label").equals("Breaking")));
        if (feeds != null) for (Iterator<String> k = feeds.keys(); k.hasNext(); ) all.addAll(list(feeds.optJSONArray(k.next())));
        all.sort((a, b) -> Long.compare(time(b), time(a)));
        List<Set<String>> known = new ArrayList<>();
        for (JSONObject i : picks) known.add(words(i));
        for (JSONObject i : all) {
            Set<String> w = words(i);
            if (now - time(i) > keep(i) || known.stream().anyMatch(k -> same(k, w))) continue;
            known.add(w);
            latest.add(i);
        }
        if (tab.equals("Latest") || tab.equals("Top") && picks.isEmpty()) return latest;
        if (tab.equals("Top")) return picks;
        picks.addAll(latest);
        picks.removeIf(i -> !i.optString("section").equals(tab));
        return picks;
    }

    static List<JSONObject> list(JSONArray a) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }

    /** The time of a story in ms, or 0. The daily run may give only a day. */
    static long time(JSONObject i) {
        String t = i.optString("time");
        try { return (t.length() == 10 ? java.time.LocalDate.parse(t).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant() : java.time.OffsetDateTime.parse(t).toInstant()).toEpochMilli(); }
        catch (java.time.DateTimeException e) { return 0; }
    }

    static String age(long ms) { return ms < HOUR ? Math.max(1, ms / 60_000) + "m" : ms < DAY ? ms / HOUR + "h" : ms / DAY + "d"; }

    private static long keep(JSONObject i) { String s = i.optString("section"); return s.equals("News") ? DAY * 3 / 2 : s.equals("AI") ? 4 * DAY : 21 * DAY; }

    private static Set<String> words(JSONObject i) {
        Set<String> out = new HashSet<>();
        Matcher m = WORD.matcher(i.optString("title").toLowerCase(Locale.ROOT));
        while (m.find()) out.add(m.group());
        return out;
    }

    static boolean same(Set<String> a, Set<String> b) {
        long n = a.stream().filter(b::contains).count();
        return n >= 3 && n >= 0.6 * Math.min(a.size(), b.size());
    }

    private static String tag(String item, String name) {
        Matcher m = Pattern.compile("<" + name + "(?: [^>]*)?>(.*?)</" + name + ">", Pattern.DOTALL).matcher(item);
        return m.find() ? plain(m.group(1)) : "";
    }

    private static String plain(String v) { return Html.fromHtml(v.replaceAll("<!\\[CDATA\\[|\\]\\]>", ""), 0).toString().trim(); }

    private static long date(String v) {
        try { return new SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss z", Locale.US).parse(v.replaceFirst(" Z$", " GMT")).getTime(); } catch (ParseException e) { return 0; }
    }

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
