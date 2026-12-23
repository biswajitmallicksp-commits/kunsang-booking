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

/**
 * Looks at the bookings about every 15 minutes, also when the app is closed.
 * Admins hear of new online bookings. The kitchen and operations login ("watch") hears of every change that alters who stays when.
 */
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
            JSONObject r = new JSONObject(post(api, new JSONObject().put("action", p.getBoolean("watch", false) ? "list" : "news").put("token", token).put("since", p.getLong("since", 0)).toString()));
            if (!token.equals(p.getString("token", null))) return; // logged out meanwhile
            if (!r.optBoolean("ok")) {
                if ("session".equals(r.optString("error"))) {
                    p.edit().remove("token").remove("since").remove("snap").apply();
                    show(c, "login", "আবার লগইন করুন", "লগইন না করলে নতুন বুকিংয়ের খবর আসবে না।", null);
                }
                return;
            }
            JSONObject d = r.getJSONObject("data");
            if (d.has("bookings")) { watch(c, p, d); return; }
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

    /** Compares the bookings with the last look and tells what changed. The first look only remembers. */
    static void watch(Context c, SharedPreferences p, JSONObject d) throws JSONException {
        String today = d.getJSONObject("info").getString("today");
        JSONArray all = d.getJSONArray("bookings");
        String was = p.getString("snap", null);
        JSONObject old = was == null ? null : new JSONObject(was), now = new JSONObject();
        for (int i = 0; i < all.length(); i++) {
            JSONObject b = all.getJSONObject(i), k = new JSONObject();
            JSONArray rooms = b.getJSONArray("rooms");
            List<String> names = new ArrayList<>();
            for (int j = 0; j < rooms.length(); j++) names.add(rooms.getString(j).replaceAll("\\s*\\(.*", ""));
            Collections.sort(names);
            k.put("g", b.optString("guest")).put("s", b.getString("status")).put("i", b.getString("in")).put("o", b.getString("out"))
                .put("a", b.optInt("adults")).put("c", b.optInt("kids")).put("r", String.join(", ", names)).put("w", b.optString("source"));
            now.put(b.getString("id"), k);
        }
        String sum = p.getString("sumDay", "");
        if (old == null) sum = today;
        else {
            JSONObject own = new JSONObject(p.getString("own", "{}"));
            for (Iterator<String> it = now.keys(); it.hasNext(); ) {
                String id = it.next(); JSONObject n = now.getJSONObject(id), o = old.optJSONObject(id);
                if (mine(own, id) || n.getString("o").compareTo(today) < 0) continue;
                String s = n.getString("s"), t = null;
                boolean moved = o != null && !(n.getString("i") + n.getString("o") + n.getString("r") + n.getInt("a") + "/" + n.getInt("c")).equals(o.getString("i") + o.getString("o") + o.getString("r") + o.getInt("a") + "/" + o.getInt("c"));
                if (o == null) t = s.equals("Pending") ? "নতুন অনুরোধ, পাকা করতে হবে" : "নতুন বুকিং";
                else if (o.getString("s").equals("Pending") && !s.equals("Pending")) t = "বুকিং পাকা হয়েছে";
                else if (s.equals("Checked-out") && !o.getString("s").equals(s) && n.getString("o").compareTo(today) > 0) t = "আগেই চেক-আউট হয়েছে";
                else if (moved) t = "বুকিং বদলেছে";
                if (t != null) show(c, id, t + name(n), line(n) + (moved ? "\nআগে ছিল: " + line(o) : ""), id);
            }
            for (Iterator<String> it = old.keys(); it.hasNext(); ) {
                String id = it.next(); JSONObject o = old.getJSONObject(id);
                // A request that was never confirmed may simply have run out; that changes nothing for the kitchen.
                if (now.has(id) || mine(own, id) || o.getString("o").compareTo(today) < 0 || o.getString("s").equals("Pending")) continue;
                show(c, id, "বুকিং বাতিল" + name(o), line(o), null);
            }
            if (!today.equals(sum) && Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(Calendar.HOUR_OF_DAY) >= 7) {
                sum = today;
                show(c, "day", "আজ " + total(now, today)[0] + " জন থাকবেন", "আজ " + told(now, today) + "\nকাল " + told(now, next(today)), null);
            }
        }
        p.edit().putString("snap", now.toString()).putString("sumDay", sum).apply();
    }
    /** Changes made on this phone in the last half hour are not news to the person holding it. */
    static boolean mine(JSONObject own, String id) { return System.currentTimeMillis() - own.optLong(id, 0) < 30 * 60000L; }
    static synchronized void own(Context c, String id) {
        SharedPreferences p = prefs(c);
        try {
            JSONObject a = new JSONObject(p.getString("own", "{}")), b = new JSONObject();
            for (Iterator<String> it = a.keys(); it.hasNext(); ) { String k = it.next(); if (mine(a, k)) b.put(k, a.getLong(k)); }
            p.edit().putString("own", b.put(id, System.currentTimeMillis()).toString()).apply();
        } catch (JSONException e) { p.edit().remove("own").apply(); }
    }
    static String name(JSONObject b) throws JSONException { String g = b.getString("g").trim(); return g.isEmpty() ? "" : ": " + g; }
    static String line(JSONObject b) throws JSONException {
        int k = b.getInt("c");
        return day(b.getString("i")) + " থেকে " + day(b.getString("o")) + ", " + (b.getInt("a") + k) + " জন" + (k > 0 ? " (বাচ্চা " + k + ")" : "") + ", " + b.getString("r");
    }
    /** Confirmed people on a date: staying the night, children among them, arriving, leaving. */
    static int[] total(JSONObject all, String d) throws JSONException {
        int[] n = new int[4];
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            JSONObject b = all.getJSONObject(it.next()); String s = b.getString("s"), i = b.getString("i"), o = b.getString("o");
            if (s.equals("Pending") || s.equals("Checked-out") && o.compareTo(d) > 0) continue;
            int h = b.getInt("a") + b.getInt("c");
            if (i.compareTo(d) <= 0 && d.compareTo(o) < 0) { n[0] += h; n[1] += b.getInt("c"); }
            if (i.equals(d)) n[2] += h;
            if (o.equals(d)) n[3] += h;
        }
        return n;
    }
    static String told(JSONObject all, String d) throws JSONException {
        int[] n = total(all, d);
        return "(" + day(d) + "): " + n[0] + " জন থাকবেন" + (n[1] > 0 ? " (বাচ্চা " + n[1] + ")" : "") + ", আসছেন " + n[2] + ", ফিরছেন " + n[3];
    }
    static String next(String iso) {
        Calendar c = new GregorianCalendar(Integer.parseInt(iso.substring(0, 4)), Integer.parseInt(iso.substring(5, 7)) - 1, Integer.parseInt(iso.substring(8)));
        c.add(Calendar.DATE, 1);
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DATE));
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
            NotificationChannel ch = new NotificationChannel(CHANNEL, "বুকিংয়ের খবর", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            m.createNotificationChannel(ch);
            b = new Notification.Builder(c, CHANNEL);
        } else b = new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        m.notify(tag, 1, b.setSmallIcon(R.drawable.ic_note).setColor(0xFF12463F).setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(pi).build());
    }
}
