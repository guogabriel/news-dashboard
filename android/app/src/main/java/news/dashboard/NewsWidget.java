package news.dashboard;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.text.format.DateFormat;
import android.util.*;
import android.view.*;
import android.widget.RemoteViews;
import java.util.*;
import org.json.JSONObject;

/** The home-screen widget: the brief, with the first story on the blue block and the rest as a list. A tap anywhere opens the full dashboard. */
public class NewsWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RefreshJob.schedule(c);
        draw(c);
    }

    static void draw(Context c) {
        JSONObject brief = News.read(c);
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, NewsWidget.class), new RemoteViews(Map.of(
            new SizeF(100, 80), view(c, brief, false, false), new SizeF(100, 230), view(c, brief, false, true),
            new SizeF(260, 110), view(c, brief, true, false), new SizeF(260, 230), view(c, brief, true, true))));
    }

    /** Wide: with the notes. High: with the list. */
    private static RemoteViews view(Context c, JSONObject brief, boolean wide, boolean high) {
        long now = System.currentTimeMillis(), at = News.time(brief.optString("at"));
        List<JSONObject> items = News.stories(brief);
        String quiet = News.quiet(items);
        boolean list = high && !items.isEmpty() && (items.size() > 1 || !quiet.isEmpty());
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Intent open = new Intent(c, MainActivity.class);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE));
        JSONObject first = items.isEmpty() ? new JSONObject() : items.get(0);
        String note = first.optString("note");
        v.setTextViewText(R.id.lead_label, News.word(first));
        v.setTextViewText(R.id.lead_meta, items.isEmpty() ? "" : meta(first, now));
        v.setTextViewText(R.id.lead_title, !items.isEmpty() ? first.optString("title") : at == 0 ? "Loading stories" : now - at > 26 * News.HOUR ? "No update since " + DateFormat.format("MMM d", at) : "Nothing big today");
        v.setTextViewTextSize(R.id.lead_title, TypedValue.COMPLEX_UNIT_SP, wide ? 22 : 17);
        v.setInt(R.id.lead_title, "setMaxLines", list ? 3 : 5);
        v.setTextViewText(R.id.lead_note, note);
        v.setViewVisibility(R.id.lead_note, wide && !note.isEmpty() ? View.VISIBLE : View.GONE);
        v.setViewLayoutHeight(R.id.lead, list ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT, TypedValue.COMPLEX_UNIT_PX);   // always: the phone reuses the views of another size
        v.setViewVisibility(R.id.list, list ? View.VISIBLE : View.GONE);
        if (!list) return v;
        RemoteViews.RemoteCollectionItems.Builder rows = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        for (int n = 1; n < items.size(); n++) {
            JSONObject i = items.get(n);
            String word = News.word(i);
            RemoteViews r = row(c, i.optString("title"), wide ? i.optString("note") : "", word, meta(i, now));
            r.setColor(R.id.section, "setTextColor", !word.equals(i.optString("section")) ? R.color.mark : word.equals("AI") ? R.color.ai : word.equals("Gaming") ? R.color.gaming : R.color.news);
            rows.addItem(n, r);
        }
        if (!quiet.isEmpty()) rows.addItem(0, row(c, "", quiet, "", ""));
        v.setRemoteAdapter(R.id.list, rows.build());
        v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_MUTABLE));   // a list needs a mutable one. `open` names the class, so nobody can send it elsewhere
        return v;
    }

    /** A story, or with a note alone the line for the quiet topics. */
    private static RemoteViews row(Context c, String title, String note, String word, String meta) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.row);
        r.setTextViewText(R.id.title, title);
        r.setTextViewText(R.id.note, note);
        r.setTextViewText(R.id.section, word);
        r.setTextViewText(R.id.meta, meta);
        r.setViewVisibility(R.id.title, title.isEmpty() ? View.GONE : View.VISIBLE);
        r.setViewVisibility(R.id.note, note.isEmpty() ? View.GONE : View.VISIBLE);
        r.setViewVisibility(R.id.about, title.isEmpty() ? View.GONE : View.VISIBLE);
        r.setViewVisibility(R.id.line, title.isEmpty() ? View.GONE : View.VISIBLE);
        r.setOnClickFillInIntent(R.id.row, new Intent());
        return r;
    }

    private static String meta(JSONObject i, long now) { long t = News.time(i.optString("time")); return i.optString("source") + (t > 0 ? ", " + News.age(now - t) : ""); }
}
