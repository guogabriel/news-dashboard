package news.dashboard;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.util.Log;
import android.webkit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** The full dashboard: the website itself, or with no connection a copy of its page with the last saved picks. */
public class MainActivity extends Activity {
    private static final String OFFLINE = "https://news.dashboard.invalid/";   // never leaves the phone: both of its files are answered below
    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.ground));
        web.getSettings().setJavaScriptEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                String url = r.getUrl().toString();
                if (r.isForMainFrame() && !url.equals(OFFLINE) || url.equals(News.SITE + "data.json")) v.loadUrl(OFFLINE);   // the page can still come from the cache when its stories do not load
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String url = r.getUrl().toString();
                if (!url.startsWith(OFFLINE)) return null;
                try {
                    if (url.equals(OFFLINE)) return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                    JSONObject picks = News.read(MainActivity.this).optJSONObject("picks");
                    if (url.equals(OFFLINE + "data.json") && picks != null) return new WebResourceResponse("application/json", "utf-8", new ByteArrayInputStream(picks.toString().getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) { Log.w("News", url, e); }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String url = r.getUrl().toString();
                if (url.startsWith(News.SITE)) return false;
                if (url.startsWith("https://")) try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (ActivityNotFoundException e) { Log.w("News", "no browser", e); }
                return true;
            }
        });
        setContentView(web);
        RefreshJob.schedule(this);
    }

    @Override protected void onStart() {
        super.onStart();
        if (web.getUrl() == null || !web.getUrl().startsWith(News.SITE)) web.loadUrl(News.SITE);   // the first start, or the last try had no connection. The page itself loads new stories each time it comes back
        new Thread(() -> {
            News.refresh(getApplicationContext());
            NewsWidget.draw(getApplicationContext());
        }).start();
    }

    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
