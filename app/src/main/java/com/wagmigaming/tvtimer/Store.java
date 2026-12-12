package com.wagmigaming.tvtimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings for this TV plus the last session state received from BYOB.
 * The state is saved, so if the internet or power drops the TV keeps
 * counting down from the last known end time.
 */
public final class Store {

    /** BYOB's Supabase project (from desk-session-manager.lovable.app). */
    public static final String DEFAULT_SUPABASE_URL = "https://kjiyjftxchvzjqcvyefz.supabase.co";
    public static final int DEFAULT_COUNTDOWN_SECONDS = 120;
    /** One-time "5 minutes left" alert, shown before the countdown starts. */
    public static final int ALERT_SECONDS = 300;

    private final SharedPreferences p;
    private final String builtInUrl;
    private final String builtInKey;

    public Store(Context c) {
        p = c.getApplicationContext().getSharedPreferences("wagmi_tv", Context.MODE_PRIVATE);
        builtInUrl = c.getString(R.string.byob_supabase_url);
        String k = c.getString(R.string.byob_anon_key);
        builtInKey = k.startsWith("PASTE_") ? "" : k;
    }

    // ---------------- settings (entered once on each TV) ----------------

    /** Values typed on the TV override the ones built into the app. */
    public synchronized String supabaseUrl() {
        String v = p.getString("sb_url", "");
        return v.isEmpty() ? (builtInUrl.isEmpty() ? DEFAULT_SUPABASE_URL : builtInUrl) : v;
    }
    public synchronized String anonKey() {
        String v = p.getString("sb_key", "");
        return v.isEmpty() ? builtInKey : v;
    }
    public synchronized boolean hasBuiltInKey() { return !builtInKey.isEmpty(); }
    public String builtInKey() { return builtInKey; }
    public String builtInOrDefaultUrl() { return builtInUrl.isEmpty() ? DEFAULT_SUPABASE_URL : builtInUrl; }
    /** Pairing code shown next to the station in BYOB → Settings → Stations. */
    public synchronized String tvCode() { return p.getString("tv_code", ""); }

    /** Empty url/key keep the built-in values. */
    public synchronized void saveSettings(String url, String key, String code) {
        p.edit().putString("sb_url", url.trim().replaceAll("/+$", ""))
                .putString("sb_key", key.trim())
                .putString("tv_code", code.trim().toUpperCase(java.util.Locale.US))
                .apply();
    }

    /** Saves a code only after BYOB has confirmed it. */
    public synchronized void saveConnection(String url, String key, String code) {
        saveSettings(url, key, code);
        p.edit().putString("sync_err", "").putLong("sync_ok", System.currentTimeMillis()).apply();
    }

    /** True once a station code has been entered and confirmed by BYOB. */
    public synchronized boolean connected() { return !tvCode().isEmpty(); }

    public synchronized boolean configured() {
        return !anonKey().isEmpty() && !tvCode().isEmpty();
    }

    // ---------------- last known state ----------------

    public synchronized String stationName() { return p.getString("st_name", ""); }
    public synchronized String stationType() { return p.getString("st_type", ""); }

    public synchronized boolean active() { return p.getBoolean("s_active", false); }
    public synchronized String sessionId() { return p.getString("s_id", ""); }
    public synchronized long startedAt() { return p.getLong("s_started", 0L); }
    /** 0 means an open session with no booked end time. */
    public synchronized long endsAt() { return p.getLong("s_ends", 0L); }
    public synchronized int bookedMinutes() { return p.getInt("s_booked", 0); }
    public synchronized String customer() { return p.getString("s_customer", ""); }
    public synchronized int countdownSeconds() { return p.getInt("s_countdown", DEFAULT_COUNTDOWN_SECONDS); }

    /** Server clock minus TV clock, so a wrong TV clock does not break the timer. */
    public synchronized long clockOffsetMs() { return p.getLong("clock_off", 0L); }
    public synchronized long lastSyncOk() { return p.getLong("sync_ok", 0L); }
    public synchronized String lastError() { return p.getString("sync_err", ""); }
    public synchronized boolean demo() { return p.getBoolean("demo", false); }

    public synchronized void saveStation(String name, String type) {
        p.edit().putString("st_name", name).putString("st_type", type).apply();
    }

    public synchronized void saveSession(boolean active, String id, long started, long ends,
                                         int bookedMin, String customer, int countdownSec) {
        p.edit().putBoolean("s_active", active)
                .putString("s_id", id)
                .putLong("s_started", started)
                .putLong("s_ends", ends)
                .putInt("s_booked", bookedMin)
                .putString("s_customer", customer)
                .putInt("s_countdown", countdownSec)
                .apply();
    }

    public synchronized void saveSync(long offsetMs, String error) {
        SharedPreferences.Editor e = p.edit().putString("sync_err", error == null ? "" : error);
        if (error == null) e.putLong("clock_off", offsetMs).putLong("sync_ok", System.currentTimeMillis());
        e.apply();
    }

    public synchronized void setDemo(boolean on) { p.edit().putBoolean("demo", on).apply(); }

    // ---------------- derived ----------------

    public synchronized long now() { return System.currentTimeMillis() + clockOffsetMs(); }

    /** Milliseconds left (0 once time is up), or -1 for an open session without an end time. */
    public synchronized long remainingMs() {
        if (!active()) return 0L;
        if (endsAt() <= 0) return -1L;
        return Math.max(0L, endsAt() - now());
    }
}
