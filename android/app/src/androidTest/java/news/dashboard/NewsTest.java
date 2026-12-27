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

    private static final String A = "{\"section\":\"News\",\"label\":\"Breaking\",\"title\":\"A big story with a title of about fifty letters now\",\"note\":\"This says in one or two short sentences why it matters to you, in a hundred and forty letters at the most, so three lines or so.\",\"source\":\"CBS News\",\"time\":\"2026-12-27T04:50:12Z\"}",
        B = A.replace("Breaking", "New").replace("A big", "A new"), C = A.replace("Breaking", "").replace("News\",\"l", "AI\",\"l").replace("A big", "An AI");

    private static JSONObject brief(String at, String... items) throws JSONException { return new JSONObject("{\"at\":\"" + at + "\",\"items\":[" + String.join(",", items) + "]}"); }

    @Test public void readsTheBrief() throws Exception {
        List<JSONObject> l = News.stories(brief("2026-12-27T06:53:00Z", A, B, "{}", "7", C));
        assertEquals(3, l.size());
        assertEquals("[Breaking, New, AI]", List.of(News.word(l.get(0)), News.word(l.get(1)), News.word(l.get(2))).toString());
        assertEquals("Nothing big in Gaming today.", News.quiet(l));
        assertEquals("Nothing big in AI or Gaming today.", News.quiet(l.subList(0, 1)));
        assertEquals(0, News.stories(new JSONObject()).size());
        assertEquals(2 * News.HOUR, News.time("2026-12-27T06:53:00Z") - News.time("2026-12-27T04:53:00Z"));
        assertEquals(0, News.time(""));
        assertTrue(News.time("2026-12-27") > 0);
    }

    /** The real way: the phone's widget service sends the widget to a host, and taps go through it. */
    @Test public void widgetShowsNewsAndOpensTheDashboard() throws Exception {
        assertTrue("no news loaded", News.refresh(c));
        assertTrue("no stories from the website", News.read(c).has("items"));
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
        shot("widget-live");
        String now = java.time.Instant.now().toString();
        show(brief(now));
        shot("widget-none");
        assertEquals("Nothing big today", ((TextView) large.findViewById(R.id.lead_title)).getText().toString());
        assertEquals(View.GONE, large.findViewById(R.id.list).getVisibility());
        show(brief("2026-12-01T12:00:00Z"));
        assertTrue(((TextView) large.findViewById(R.id.lead_title)).getText().toString().startsWith("No update since"));
        show(brief(now, A, B, C));
        shot("widget-brief");
        assertEquals(new JSONObject(A).getString("title"), ((TextView) large.findViewById(R.id.lead_title)).getText().toString());
        assertEquals(3, ((ListView) large.findViewById(R.id.list)).getCount());   // 2 stories and the line for Gaming
        assertTrue(((ListView) large.findViewById(R.id.list)).getChildCount() > 0);
        assertNotNull(small.findViewById(R.id.lead_title));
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

    private void show(JSONObject brief) {
        News.write(c, brief);
        in.runOnMainSync(() -> NewsWidget.draw(c));
        SystemClock.sleep(3000);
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
