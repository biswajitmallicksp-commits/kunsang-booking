package in.naturelover.kunsang;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Shows the live booking page. Web changes appear here without a new APK. */
public class MainActivity extends Activity {
    static final String HOST = "biswajitmallicksp-commits.github.io";
    /** The homestay's own address. GitHub forwards the first one here once it is connected. */
    static final String HOST2 = "kunsang.biswajitmallick.in";
    static final String HOME = "https://" + HOST + "/kunsang-booking/staff/";
    static final String BACK = "(function(){try{var d=document.querySelector('dialog[open]');if(d){d.close();return 1}"
            + "if(view==='staff'){if(token&&S&&tab!=='today'){document.querySelector('[data-tab=today]').click();return 1}return 0}"
            + "document.querySelector('#tStaff').click();return 1}catch(e){}return 0})()";
    static final int PICK = 41;
    android.webkit.ValueCallback<Uri[]> files;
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
        web.setWebChromeClient(new WebChromeClient() {
            /** Lets staff choose pictures and videos for the Views page. */
            @Override public boolean onShowFileChooser(WebView v, android.webkit.ValueCallback<Uri[]> done, FileChooserParams p) {
                if (files != null) files.onReceiveValue(null);
                files = done;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"})
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(i, PICK); return true; }
                catch (ActivityNotFoundException e) { files = null; toast("ছবি বাছার অ্যাপ ফোনে নেই"); return false; }
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && (HOST.equals(u.getHost()) || HOST2.equals(u.getHost()))) return false;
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
        if (state == null || web.restoreState(state) == null) web.loadUrl(target(getIntent()));
        News.schedule(this);
    }

    /** A tapped notification carries the booking number. */
    static String target(Intent i) {
        String id = i == null ? null : i.getStringExtra("booking");
        return id == null || !id.matches("KH-[A-Z0-9]{4,10}") ? HOME : HOME + "#staff/" + id + "/" + System.currentTimeMillis();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra("booking")) web.loadUrl(target(i));
    }

    /** Asks for notifications, then asks Android not to put the checks to sleep. Each is asked once. */
    void askPermissions() {
        android.content.SharedPreferences p = News.prefs(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (!p.getBoolean("askedN", false)) { p.edit().putBoolean("askedN", true).apply(); requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 2); return; }
        }
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        if (!p.getBoolean("askedB", false) && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
            p.edit().putBoolean("askedB", true).apply();
            try { startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (ActivityNotFoundException e) { /* this phone has no such screen */ }
        }
    }
    @Override public void onRequestPermissionsResult(int code, String[] n, int[] r) { if (code == 2) askPermissions(); }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }

    @Override public void onBackPressed() {
        web.evaluateJavascript(BACK, r -> { if (!"1".equals(r)) finish(); });
    }

    class Bridge {
        /** Called by the page after a staff login, so the phone can look for new bookings by itself. */
        @JavascriptInterface public void setSession(String token, String api) {
            if (token == null || token.length() > 300 || api == null || !api.startsWith("https://script.google.com/macros/s/")) return;
            android.content.SharedPreferences p = News.prefs(MainActivity.this);
            boolean fresh = !token.equals(p.getString("token", ""));
            if (fresh) { p.edit().putString("token", token).putString("api", api).putLong("since", 0).remove("snap").remove("own").apply(); News.checkSoon(MainActivity.this); }
            News.schedule(MainActivity.this);
            runOnUiThread(() -> askPermissions());
        }
        @JavascriptInterface public void clearSession() { News.prefs(MainActivity.this).edit().remove("token").remove("since").remove("snap").remove("own").remove("watch").apply(); }
        /** On for the kitchen and operations login: news of every booking change, and a count each morning. */
        @JavascriptInterface public void setWatch(boolean on) {
            android.content.SharedPreferences p = News.prefs(MainActivity.this);
            if (p.getBoolean("watch", false) == on) return;
            p.edit().putBoolean("watch", on).remove("snap").apply(); News.checkSoon(MainActivity.this);
        }
        @JavascriptInterface public void own(String id) { if (id != null && id.matches("KH-[A-Z0-9]{4,12}")) News.own(MainActivity.this, id); }
        @JavascriptInterface public void checkNow() { News.checkSoon(MainActivity.this); }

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
        if (req == PICK) {
            if (files == null) return;
            java.util.List<Uri> u = new java.util.ArrayList<>();
            if (res == RESULT_OK && data != null) {
                android.content.ClipData c = data.getClipData();
                if (c != null) for (int i = 0; i < c.getItemCount(); i++) u.add(c.getItemAt(i).getUri());
                else if (data.getData() != null) u.add(data.getData());
            }
            files.onReceiveValue(u.isEmpty() ? null : u.toArray(new Uri[0])); files = null;
            return;
        }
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
