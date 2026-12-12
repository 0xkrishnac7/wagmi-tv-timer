package com.wagmigaming.tvtimer;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Asks BYOB (Supabase) what is happening on this TV's station.
 *
 * Calls the database function tv_station_state(p_code) and expects:
 * {
 *   "ok": true,
 *   "server_now_ms": 1765500000000,
 *   "station": { "name": "PS5-1", "type": "PS5" },
 *   "session": null | {
 *       "id": "uuid",
 *       "started_at_ms": 1765496400000,
 *       "ends_at_ms": 1765500000000,      // null for an open session
 *       "booked_minutes": 60,             // null for an open session
 *       "customer": "Rahul",              // first name only
 *       "countdown_seconds": 120          // 0 = no countdown on this station
 *   }
 * }
 * or { "ok": false, "error": "invalid_code" }.
 */
public final class SyncClient {

    private final Store store;

    public SyncClient(Store store) { this.store = store; }

    /** Returns null on success, or a short error message. */
    public String syncOnce() {
        HttpURLConnection c = null;
        long sentAt = System.currentTimeMillis();
        try {
            URL url = new URL(store.supabaseUrl() + "/rest/v1/rpc/tv_station_state");
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("apikey", store.anonKey());
            c.setRequestProperty("Authorization", "Bearer " + store.anonKey());

            JSONObject body = new JSONObject();
            body.put("p_code", store.tvCode());
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = c.getResponseCode();
            String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            long receivedAt = System.currentTimeMillis();
            if (code >= 400) return fail("Server " + code + ": " + shorten(text));

            JSONObject res = new JSONObject(text);
            if (!res.optBoolean("ok", false)) {
                String err = res.optString("error", "unknown");
                return fail("invalid_code".equals(err) ? "TV code not found in BYOB" : err);
            }

            // Clock offset: server time minus the middle of our request.
            long serverNow = res.optLong("server_now_ms", 0L);
            long offset = serverNow > 0 ? serverNow - (sentAt + receivedAt) / 2 : 0L;

            JSONObject st = res.optJSONObject("station");
            if (st != null) store.saveStation(st.optString("name", ""), st.optString("type", ""));

            if (res.isNull("session")) {
                store.saveSession(false, "", 0, 0, 0, "", Store.DEFAULT_COUNTDOWN_SECONDS);
            } else {
                JSONObject s = res.getJSONObject("session");
                long ends = s.isNull("ends_at_ms") ? 0L : s.optLong("ends_at_ms", 0L);
                int booked = s.isNull("booked_minutes") ? 0 : s.optInt("booked_minutes", 0);
                store.saveSession(true,
                        s.optString("id", ""),
                        s.optLong("started_at_ms", 0L),
                        ends,
                        booked,
                        s.isNull("customer") ? "" : s.optString("customer", ""),
                        s.optInt("countdown_seconds", Store.DEFAULT_COUNTDOWN_SECONDS));
            }
            store.saveSync(offset, null);
            return null;
        } catch (Exception e) {
            return fail(e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private String fail(String msg) {
        store.saveSync(0, msg);
        return msg;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    private static String shorten(String s) {
        return s.length() > 120 ? s.substring(0, 120) + "…" : s;
    }
}
