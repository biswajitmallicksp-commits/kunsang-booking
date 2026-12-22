package in.naturelover.kunsang;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Shows the live booking page. Web changes appear here without a new APK. */
public class MainActivity extends Activity {
    static final String HOST = "biswajitmallicksp-commits.github.io";
    static final String HOME = "https://" + HOST + "/kunsang-booking/#staff";
    static final String BACK = "(function(){try{var d=document.querySelector('dialog[open]');if(d){d.close();return 1}"
            + "if(view!=='home'){document.querySelector('.brand').click();return 1}}catch(e){}return 0})()";
    WebView web;
    String pending;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(new Bridge(), "KunsangApp");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); }
                catch (ActivityNotFoundException e) { toast("এটা খোলার অ্যাপ ফোনে নেই"); }
                return true;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) v.loadDataWithBaseURL(null,
                    "<meta name=viewport content='width=device-width'><body style='font:18px sans-serif;padding:32px 24px;background:#E9F1F0;color:#17322D'>"
                    + "<h2>ইন্টারনেট নেই</h2><p>মোবাইল ডেটা বা Wi-Fi চালু করে আবার চেষ্টা করুন।</p>"
                    + "<p><a style='display:inline-block;background:#12463F;color:#fff;padding:14px 22px;text-decoration:none' href='" + HOME + "'>আবার চেষ্টা করুন</a></p>",
                    "text/html", "utf-8", null);
            }
        });
        if (state == null || web.restoreState(state) == null) web.loadUrl(HOME);
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }

    @Override public void onBackPressed() {
        web.evaluateJavascript(BACK, r -> { if (!"1".equals(r)) finish(); });
    }

    class Bridge {
        /** The page hands over its Excel (CSV) file; the person picks where to save it. */
        @JavascriptInterface public void saveCsv(String name, String text) {
            runOnUiThread(() -> {
                pending = text;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/csv").putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, 1); } catch (ActivityNotFoundException e) { toast("ফাইল সেভ করা গেল না"); }
            });
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 1) return;
        String text = pending; pending = null;
        if (res != RESULT_OK || data == null || data.getData() == null || text == null) return;
        try (OutputStream o = getContentResolver().openOutputStream(data.getData(), "wt")) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
            toast("ফাইল সেভ হয়েছে");
        } catch (Exception e) { toast("ফাইল সেভ করা গেল না"); }
    }

    void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }
}
