package news.dashboard;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.util.*;
import android.view.*;
import android.widget.RemoteViews;
import java.util.*;
import org.json.JSONObject;

/** The home-screen widget: tabs, the lead story, then the rest as a list. A tap on any story opens the full dashboard. */
public class NewsWidget extends AppWidgetProvider {
    static final String[] TABS = {"Top", "Latest", "News", "AI", "Gaming"};
    private static final int[] TAB = {R.id.tab0, R.id.tab1, R.id.tab2, R.id.tab3, R.id.tab4}, MARK = {R.id.mark0, R.id.mark1, R.id.mark2, R.id.mark3, R.id.mark4};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RefreshJob.schedule(c);
        draw(c);
    }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (!"tab".equals(i.getAction())) return;
        prefs(c).edit().putInt("tab", i.getIntExtra("tab", 0)).apply();   // shortcut: 1 tab for all copies of the widget, key it by widget id if someone places 2
        draw(c);
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("widget", 0); }

    static void draw(Context c) {
        JSONObject saved = News.read(c);
        int tab = prefs(c).getInt("tab", 0);
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, NewsWidget.class), new RemoteViews(Map.of(
            new SizeF(100, 80), view(c, saved, 0, false, false), new SizeF(100, 230), view(c, saved, 0, false, true),
            new SizeF(260, 110), view(c, saved, 0, true, false), new SizeF(260, 230), view(c, saved, tab, true, true))));
    }

    /** Wide: with tabs (if there is a list) and the note of the lead. */
    private static RemoteViews view(Context c, JSONObject saved, int tab, boolean wide, boolean list) {
        long now = System.currentTimeMillis();
        List<JSONObject> items = News.stories(saved, TABS[tab], now);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Intent open = new Intent(c, MainActivity.class);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE));
        v.setViewVisibility(R.id.tabs, wide && list ? View.VISIBLE : View.GONE);
        for (int n = 0; n < TABS.length; n++) {
            v.setColor(TAB[n], "setTextColor", n == tab ? R.color.ink : R.color.soft);
            v.setViewVisibility(MARK[n], n == tab ? View.VISIBLE : View.INVISIBLE);
            v.setOnClickPendingIntent(TAB[n], PendingIntent.getBroadcast(c, n, new Intent(c, NewsWidget.class).setAction("tab").putExtra("tab", n), PendingIntent.FLAG_IMMUTABLE));
        }
        boolean lead = tab == 0 || items.isEmpty();
        v.setViewVisibility(R.id.lead, lead ? View.VISIBLE : View.GONE);
        JSONObject first = items.isEmpty() ? new JSONObject() : items.get(0);
        String label = first.optString("label"), note = first.optString("note");
        v.setTextViewText(R.id.lead_label, label.isEmpty() ? first.optString("section") : label);
        v.setTextViewText(R.id.lead_meta, items.isEmpty() ? "" : meta(first, now));
        v.setTextViewText(R.id.lead_title, !items.isEmpty() ? first.optString("title") : saved.length() == 0 ? "Loading stories" : "Nothing new");
        v.setTextViewTextSize(R.id.lead_title, TypedValue.COMPLEX_UNIT_SP, wide ? 22 : 17);
        v.setInt(R.id.lead_title, "setMaxLines", list ? 3 : 5);
        v.setTextViewText(R.id.lead_note, note);
        v.setViewVisibility(R.id.lead_note, wide && !note.isEmpty() ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.list, list ? View.VISIBLE : View.GONE);
        v.setViewLayoutHeight(R.id.lead, list ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT, TypedValue.COMPLEX_UNIT_PX);   // always: the phone reuses the views of another size
        if (!list) return v;
        RemoteViews.RemoteCollectionItems.Builder rows = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        for (int n = lead ? 1 : 0; n < Math.min(items.size(), 30); n++) rows.addItem(n, row(c, items.get(n), now));
        v.setRemoteAdapter(R.id.list, rows.build());
        v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_MUTABLE));   // a list needs a mutable one. `open` names the class, so nobody can send it elsewhere
        return v;
    }

    private static RemoteViews row(Context c, JSONObject i, long now) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.row);
        String s = i.optString("section");
        r.setTextViewText(R.id.title, i.optString("title"));
        r.setTextViewText(R.id.section, i.optString("label").equals("Breaking") ? "Breaking" : s);
        r.setColor(R.id.section, "setTextColor", s.equals("AI") ? R.color.ai : s.equals("Gaming") ? R.color.gaming : R.color.news);
        r.setTextViewText(R.id.meta, meta(i, now));
        r.setOnClickFillInIntent(R.id.row, new Intent());
        return r;
    }

    private static String meta(JSONObject i, long now) { long t = News.time(i); return i.optString("source") + (t > 0 ? ", " + News.age(now - t) : ""); }
}
