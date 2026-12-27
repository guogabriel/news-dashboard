package news.dashboard;

import static org.junit.Assert.*;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.FileInputStream;
import java.util.*;
import org.json.*;
import org.junit.*;

public class NewsTest {
    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context c = in.getTargetContext();

    @Test public void readsFeeds() throws Exception {
        String rss = "<rss><channel><title>x</title><item><title><![CDATA[Tom &amp; Jerry&#39;s day]]></title><link>https://a.b/1</link><pubDate>Sat, 26 Dec 2026 04:00:00 EST</pubDate></item>"
            + "<item><title>Newer</title><link>https://a.b/2</link><pubDate>Mon, 28 Dec 2026 17:00:00 Z</pubDate></item><item><title>Hola</title><link>https://a.b/x-es</link><pubDate>Mon, 28 Dec 2026 17:00:00 +0000</pubDate></item><item><title>No date</title></item></channel></rss>";
        List<JSONObject> l = News.list(News.parse(rss, "News", "CBC", 5));
        assertEquals(2, l.size());
        assertEquals("Newer", l.get(0).getString("title"));
        assertEquals("Tom & Jerry's day", l.get(1).getString("title"));
        assertEquals("2026-12-26T09:00:00Z", l.get(1).getString("time"));
        l = News.list(News.parse("{\"data\":{\"list\":[{\"post\":{\"subject\":\"Hi\",\"post_id\":\"7\",\"created_at\":1798000000}}]}}", "Gaming", "Genshin", 3));
        assertEquals("Genshin: Hi", l.get(0).getString("title"));
    }

    @Test public void sortsStories() throws Exception {
        long now = News.time(new JSONObject("{\"time\":\"2026-12-27T12:00:00Z\"}"));
        JSONObject saved = new JSONObject("{\"picks\":{\"items\":[{\"section\":\"News\",\"label\":\"Notable\",\"title\":\"Heavy snow possible in Montreal Monday\",\"time\":\"2026-12-27\"},{\"section\":\"AI\",\"label\":\"Breaking\",\"title\":\"Big one\",\"time\":\"\"}]},"
            + "\"feeds\":{\"a\":[{\"section\":\"News\",\"title\":\"Montreal braces for heavy snow Monday\",\"time\":\"2026-12-27T11:00:00Z\"},{\"section\":\"News\",\"title\":\"Fresh\",\"time\":\"2026-12-27T10:00:00Z\"},{\"section\":\"News\",\"title\":\"Too old\",\"time\":\"2026-12-20T10:00:00Z\"}]}}");
        assertEquals("[Big one, Heavy snow possible in Montreal Monday]", titles(saved, "Top", now));
        assertEquals("[Fresh]", titles(saved, "Latest", now));
        assertEquals("[Heavy snow possible in Montreal Monday, Fresh]", titles(saved, "News", now));
        assertEquals("[]", titles(new JSONObject(), "Top", now));
    }

    private static String titles(JSONObject saved, String tab, long now) {
        List<String> out = new ArrayList<>();
        for (JSONObject i : News.stories(saved, tab, now)) out.add(i.optString("title"));
        return out.toString();
    }

    /** The real way: the phone's widget service sends the widget to a host, and taps go through it. */
    @Test public void widgetShowsNewsAndOpensTheDashboard() throws Exception {
        assertTrue("no news loaded", News.refresh(c));
        assertTrue("no picks from the website", News.read(c).has("picks"));
        Activity home = in.startActivitySync(new Intent(c, TestHost.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        in.getUiAutomation().adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET");
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName us = new ComponentName(c, NewsWidget.class);
        AppWidgetHost[] host = new AppWidgetHost[1];
        in.runOnMainSync(() -> { host[0] = new AppWidgetHost(home, 7); host[0].startListening(); });
        LinearLayout[] box = new LinearLayout[1];
        in.runOnMainSync(() -> { box[0] = new LinearLayout(home); box[0].setOrientation(LinearLayout.VERTICAL); box[0].setBackgroundColor(Color.GRAY); box[0].setPadding(0, 90, 0, 0); home.setContentView(box[0]); });
        View large = place(home, host[0], m, us, box[0], 374, 419), small = place(home, host[0], m, us, box[0], 170, 200);
        in.runOnMainSync(() -> NewsWidget.draw(c));
        SystemClock.sleep(4000);
        shot("widget-top");
        TextView title = large.findViewById(R.id.lead_title);
        assertNotNull(title);
        assertEquals(News.stories(News.read(c), "Top", System.currentTimeMillis()).get(0).getString("title"), title.getText().toString());
        assertTrue(((ListView) large.findViewById(R.id.list)).getChildCount() > 1);
        assertNotNull(small.findViewById(R.id.lead_title));
        tap(large.findViewById(R.id.tab4));
        SystemClock.sleep(3000);
        shot("widget-gaming");
        assertEquals(View.GONE, large.findViewById(R.id.lead).getVisibility());
        tap(large.findViewById(R.id.tab0));
        SystemClock.sleep(3000);
        Instrumentation.ActivityMonitor open = in.addMonitor(MainActivity.class.getName(), null, false);
        tap(((ListView) large.findViewById(R.id.list)).getChildAt(0));
        Activity main = in.waitForMonitorWithTimeout(open, 10_000);
        assertNotNull("a tap on a story did not open the dashboard", main);
        SystemClock.sleep(12_000);
        shot("dashboard");
        String[] url = new String[1];
        in.runOnMainSync(() -> url[0] = ((android.webkit.WebView) ((ViewGroup) main.findViewById(android.R.id.content)).getChildAt(0)).getUrl());
        assertEquals(News.SITE, url[0]);
    }

    private View place(Activity home, AppWidgetHost host, AppWidgetManager m, ComponentName us, LinearLayout box, int w, int h) {
        int id = host.allocateAppWidgetId();
        Bundle size = new Bundle();
        size.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, new ArrayList<>(List.of(new android.util.SizeF(w, h))));
        assertTrue(m.bindAppWidgetIdIfAllowed(id, us, size));
        View[] v = new View[1];
        float d = home.getResources().getDisplayMetrics().density;
        in.runOnMainSync(() -> {
            v[0] = host.createView(home, id, m.getAppWidgetInfo(id));
            v[0].setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) (w * d), (int) (h * d));
            p.setMargins(20, 20, 0, 0);
            box.addView(v[0], p);
        });
        return v[0];
    }

    private void tap(View v) throws Exception {
        assertNotNull(v);
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        shell("input tap " + (at[0] + v.getWidth() / 2) + " " + (at[1] + v.getHeight() / 2));
    }

    private void shot(String name) throws Exception { shell("screencap -p /sdcard/Download/" + name + ".png"); }

    private void shell(String command) throws Exception {
        try (ParcelFileDescriptor out = in.getUiAutomation().executeShellCommand(command); FileInputStream s = new FileInputStream(out.getFileDescriptor())) { while (s.read() >= 0) { } }
    }
}
