package com.wagmigaming.tvtimer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Setup screen, opened from the TV's app list. Staff enter this TV's
 * pairing code once; after that the app runs by itself in the background.
 */
public final class MainActivity extends Activity {

    private Store store;
    private EditText codeField, urlField, keyField;
    private TextView status;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        TimerService.start(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(48), dp(32), dp(48), dp(32));
        col.setBackgroundColor(Color.BLACK);

        col.addView(label("WAGMI TV Timer", 30, Color.parseColor("#FF2A2A"), true));
        col.addView(label("Shows BYOB session time on this TV, a countdown in the last minutes, "
                + "and locks the screen when time is up.", 15, Color.parseColor("#D6D6DE"), false));

        col.addView(gap(18));
        col.addView(label("1. TV code (from BYOB → Settings → Stations)", 17, Color.WHITE, true));
        codeField = field(store.tvCode(), "e.g. 7K3P9Q", false);
        col.addView(codeField);

        col.addView(gap(10));
        col.addView(label("2. Allow the app to draw over the PS5 picture", 17, Color.WHITE, true));
        col.addView(button("Allow display over other apps", v -> openOverlaySettings()));

        col.addView(gap(10));
        col.addView(label("Advanced: BYOB server (leave blank to use the built-in one)", 14,
                Color.parseColor("#A6A6B3"), false));
        urlField = field(rawPref("sb_url"), store.supabaseUrl(), false);
        keyField = field(rawPref("sb_key"), store.hasBuiltInKey() ? "Built-in anon key" : "Paste BYOB anon key", true);
        col.addView(urlField);
        col.addView(keyField);

        col.addView(gap(12));
        col.addView(button("Save and connect", v -> {
            store.saveSettings(urlField.getText().toString(), keyField.getText().toString(),
                    codeField.getText().toString());
            store.setDemo(false);
            TimerService.syncNow(this);
        }));

        col.addView(gap(18));
        col.addView(label("Test without BYOB", 17, Color.WHITE, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("Start 6-min test", v -> demoStart()));
        row.addView(button("+2 min", v -> demoExtend()));
        row.addView(button("End test", v -> demoEnd()));
        col.addView(row);

        col.addView(gap(18));
        status = label("", 15, Color.parseColor("#FFD400"), false);
        status.setGravity(Gravity.START);
        col.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
        codeField.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(refresh);
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            status.setText(statusText());
            main.postDelayed(this, 1000);
        }
    };

    private String statusText() {
        StringBuilder b = new StringBuilder();
        boolean overlay = Settings.canDrawOverlays(this);
        b.append(overlay ? "✓ Can draw over other apps" : "✗ Not allowed to draw over other apps yet (step 2)").append('\n');
        if (store.demo()) b.append("Test mode is on (BYOB sync paused)\n");
        if (!store.configured()) {
            b.append(store.anonKey().isEmpty() ? "✗ No BYOB anon key in this build\n" : "");
            b.append("✗ Enter this TV's code and press Save and connect\n");
        } else {
            b.append("Station: ").append(store.stationName().isEmpty() ? "—" : store.stationName()).append('\n');
            long ok = store.lastSyncOk();
            b.append("Last sync: ").append(ok == 0 ? "never" : new SimpleDateFormat("h:mm:ss a", Locale.US).format(new Date(ok))).append('\n');
            if (!store.lastError().isEmpty()) b.append("✗ ").append(store.lastError()).append('\n');
        }
        if (store.active()) {
            long rem = store.remainingMs();
            b.append("Session: ").append(rem < 0 ? "open (no end time)"
                    : rem == 0 ? "time is up" : (rem / 60000) + " min " + (rem / 1000 % 60) + " s left");
        } else {
            b.append("Session: none");
        }
        return b.toString();
    }

    private void openOverlaySettings() {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (ActivityNotFoundException e2) {
                status.setText("This TV hides that setting. From a computer on the same Wi-Fi run:\n"
                        + "adb shell appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            }
        }
    }

    // ---------- test mode: a fake 6-minute PS5 session, no BYOB needed ----------

    private void demoStart() {
        store.setDemo(true);
        long now = store.now();
        store.saveStation(store.stationName().isEmpty() ? "Test station" : store.stationName(), "PS5");
        store.saveSession(true, "demo-" + now, now, now + 6 * 60_000L, 6, "Test", Store.DEFAULT_COUNTDOWN_SECONDS);
    }

    private void demoExtend() {
        if (!store.demo() || !store.active()) return;
        long base = Math.max(store.now(), store.endsAt());
        store.saveSession(true, store.sessionId(), store.startedAt(), base + 2 * 60_000L,
                store.bookedMinutes() + 2, store.customer(), store.countdownSeconds());
    }

    private void demoEnd() {
        store.saveSession(false, "", 0, 0, 0, "", Store.DEFAULT_COUNTDOWN_SECONDS);
        store.setDemo(false);
        TimerService.syncNow(this);
    }

    // ---------- small UI helpers ----------

    private String rawPref(String key) {
        return getSharedPreferences("wagmi_tv", MODE_PRIVATE).getString(key, "");
    }

    private TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText field(String value, String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.parseColor("#77778A"));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        e.setInputType(secret
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        return e;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private View gap(int dpH) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(dpH)));
        return v;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
