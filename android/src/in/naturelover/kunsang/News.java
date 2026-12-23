package in.naturelover.kunsang;

import android.app.*;
import android.content.*;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Looks for new online bookings about every 15 minutes, also when the app is closed, and shows a notification for each. */
public class News extends BroadcastReceiver {
    static final long EVERY = 15 * 60 * 1000L;
    static final String CHANNEL = "bookings";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("news", Context.MODE_PRIVATE); }

    static void schedule(Context c) {
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, News.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY, pi);
    }

    static void checkSoon(Context c) { Context a = c.getApplicationContext(); new Thread(() -> check(a)).start(); }

    /** Runs on the timer, after a restart of the phone and after an app update. */
    @Override public void onReceive(Context c, Intent i) {
        schedule(c);
        PendingResult done = goAsync();
        Context a = c.getApplicationContext();
        new Thread(() -> { try { check(a); } finally { done.finish(); } }).start();
    }

    static synchronized void check(Context c) {
        SharedPreferences p = prefs(c);
        String token = p.getString("token", null), api = p.getString("api", null);
        if (token == null || api == null) return;
        try {
            JSONObject r = new JSONObject(post(api, new JSONObject().put("action", "news").put("token", token).put("since", p.getLong("since", 0)).toString()));
            if (!token.equals(p.getString("token", null))) return; // logged out meanwhile
            if (!r.optBoolean("ok")) {
                if ("session".equals(r.optString("error"))) {
                    p.edit().remove("token").remove("since").apply();
                    show(c, "login", "আবার লগইন করুন", "লগইন না করলে নতুন বুকিংয়ের খবর আসবে না।", null);
                }
                return;
            }
            JSONObject d = r.getJSONObject("data");
            JSONArray items = d.getJSONArray("items");
            LinkedHashSet<String> seen = new LinkedHashSet<>(Arrays.asList(p.getString("seen", "").split(",")));
            for (int i = 0; i < items.length(); i++) {
                JSONObject b = items.getJSONObject(i);
                String id = b.getString("id");
                if (!seen.add(id)) continue;
                show(c, id, "নতুন বুকিং: " + b.getString("guest"), day(b.getString("in")) + " থেকে " + day(b.getString("out")) + ", " + b.getInt("heads") + " জন, " + b.getString("rooms"), id);
            }
            List<String> keep = new ArrayList<>(seen);
            if (keep.size() > 100) keep = keep.subList(keep.size() - 100, keep.size());
            // Two minutes of overlap, so a booking being saved right now is not missed. "seen" stops repeats.
            p.edit().putLong("since", d.getLong("now") - 120000).putString("seen", String.join(",", keep)).apply();
        } catch (Exception e) { android.util.Log.w("Kunsang", "check: " + e); } // no internet: the next look catches up
    }

    static String day(String iso) { return iso.substring(8) + "/" + iso.substring(5, 7); }

    /** Apps Script answers a POST with a redirect to the result. */
    static String post(String url, String body) throws IOException {
        HttpURLConnection h = open(url);
        h.setDoOutput(true); h.setRequestMethod("POST"); h.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
        try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        for (int i = 0; i < 5; i++) {
            int code = h.getResponseCode();
            if (code < 300 || code > 399) break;
            URL next = new URL(h.getURL(), h.getHeaderField("Location"));
            h.disconnect(); h = open(next.toString());
        }
        if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { h.disconnect(); }
    }
    static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setInstanceFollowRedirects(false); h.setConnectTimeout(10000); h.setReadTimeout(25000);
        return h;
    }

    static void show(Context c, String tag, String title, String text, String booking) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (booking != null) open.putExtra("booking", booking);
        PendingIntent pi = PendingIntent.getActivity(c, tag.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "নতুন বুকিং", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            m.createNotificationChannel(ch);
            b = new Notification.Builder(c, CHANNEL);
        } else b = new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        m.notify(tag, 1, b.setSmallIcon(R.drawable.ic_note).setColor(0xFF12463F).setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(pi).build());
    }
}
