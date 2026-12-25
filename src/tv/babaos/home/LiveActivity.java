package tv.babaos.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Baba TV: the existing player from the desktop prototype, for now. It runs in its own process. */
public class LiveActivity extends Activity {
    // Google's reserved host for bundled pages. Served from the app, never from the network.
    private static final String PAGE = "https://appassets.androidplatform.net/Live.html";
    /** Opens on the channel list, and leaving that list returns to BabaOS. */
    private static final String START = "<style>#main{visibility:hidden}</style><script>home=function(){HorizonHost.leave(channels.length>1)};channelsPage()</script>";
    private WebView web;
    private ValueCallback<Uri[]> picking;

    public class Host {
        @JavascriptInterface public boolean installed(String key) { return false; }
        @JavascriptInterface public boolean open(String key) { return false; }
        @JavascriptInterface public boolean store(String key) { return false; }
        @JavascriptInterface public boolean settings() { return false; }
        @JavascriptInterface public void ready() { }
        @JavascriptInterface public boolean hasOriginal() { return false; }
        @JavascriptInterface public boolean original() { return false; }
        /** Added channels live in memory only, so the player stays open behind the home screen while it has some. */
        @JavascriptInterface public void leave(boolean keep) {
            runOnUiThread(() -> {
                startActivity(new Intent(LiveActivity.this, MainActivity.class).putExtra("back", true));
                if (keep) moveTaskToBack(true); else finish();
            });
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        web = new WebView(this);
        web.setBackgroundColor(0xff080e19);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true); // files the person picks
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        web.addJavascriptInterface(new Host(), "HorizonHost");
        web.setWebViewClient(new WebViewClient() {
            // The bridge must never be visible to a website, so no other page may load here.
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !PAGE.equals(r.getUrl().toString()); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                boolean page = PAGE.equals(r.getUrl().toString());
                if (!page && !r.isForMainFrame() && !"appassets.androidplatform.net".equals(r.getUrl().getHost())) return null;
                byte[] body = new byte[0];
                if (page) try (InputStream in = getAssets().open("Live.html")) {
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[16384];
                    for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                    body = o.toString("UTF-8").replace("HORIZON ", "BABAOS ").replace("<h1>Live TV</h1>", "<h1>Baba TV</h1>").replace("Horizon test channel", "BabaOS test channel").replace("</body>", START + "</body>").getBytes(StandardCharsets.UTF_8);
                } catch (IOException e) { /* an empty page */ }
                return new WebResourceResponse(page ? "text/html" : "text/plain", "utf-8", new ByteArrayInputStream(body));
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { finish(); return true; }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> done, FileChooserParams p) {
                if (picking != null) picking.onReceiveValue(null);
                picking = done;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                // Many TVs ship an empty placeholder instead of a file browser.
                ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
                boolean usable = r != null && !r.activityInfo.packageName.endsWith("frameworkpackagestubs");
                try { if (usable) startActivityForResult(i, 1); } catch (ActivityNotFoundException e) { usable = false; }
                if (!usable) { picking = null; done.onReceiveValue(null); js("hostNoFiles()"); }
                return true;
            }
        });
        setContentView(web);
        web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        web.requestFocus();
        web.loadUrl(PAGE);
    }

    private void js(String call) { web.evaluateJavascript("typeof " + call.substring(0, call.indexOf('(')) + "==='function'&&" + call, null); }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (picking == null) return;
        picking.onReceiveValue(result == RESULT_OK && data != null && data.getData() != null ? new Uri[]{data.getData()} : null);
        picking = null;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) js("hostBack()");
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER) e = new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), KeyEvent.KEYCODE_ENTER, e.getRepeatCount(), e.getMetaState());
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onResume() { super.onResume(); web.onResume(); web.requestFocus(); js("hostShown()"); }
    @Override protected void onStop() { js("hostHidden()"); web.onPause(); super.onStop(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
