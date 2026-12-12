package com.wagmigaming.tvtimer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Opened from the TV's app list.
 *
 * 1. Connect: until a station code from BYOB is entered and confirmed, this is the only screen.
 * 2. Permission: one-time "display over other apps" so the timer can show on top of the PS5.
 * 3. Status: which station this TV follows, whether BYOB is reachable, and a 6-minute test.
 */
public final class MainActivity extends Activity {

    private static final int RED = Color.parseColor("#FF2A2A");
    private static final int YELLOW = Color.parseColor("#FFD400");
    private static final int GREEN = Color.parseColor("#3DDC84");
    private static final int GREY = Color.parseColor("#D6D6DE");
    private static final int DIM = Color.parseColor("#8A8A99");

    private Store store;
    private final Handler main = new Handler(Looper.getMainLooper());

    private enum Screen { CONNECT, PERMISSION, STATUS }
    private Screen screen;
    private boolean changingStation;   // "Change station" pressed from the status screen
    private boolean showAdvanced;

    // connect screen
    private EditText codeField, urlField, keyField;
    private TextView connectMsg;
    private Button connectBtn;
    // status screen
    private TextView statusLine, sessionLine;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        TimerService.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        show(pickScreen());
        main.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(refresh);
    }

    @Override
    public void onBackPressed() {
        if (screen == Screen.CONNECT && changingStation && store.connected()) {
            changingStation = false;
            show(pickScreen());
            return;
        }
        super.onBackPressed();
    }

    private Screen pickScreen() {
        if (!store.connected() || changingStation) return Screen.CONNECT;
        if (!Settings.canDrawOverlays(this)) return Screen.PERMISSION;
        return Screen.STATUS;
    }

    private void show(Screen s) {
        screen = s;
        statusLine = sessionLine = null;
        switch (s) {
            case CONNECT: buildConnect(); break;
            case PERMISSION: buildPermission(); break;
            default: buildStatus(); break;
        }
    }

    // ---------------------------------------------------------------- 1. connect

    private void buildConnect() {
        LinearLayout col = page();
        col.addView(brand());
        col.addView(label(changingStation ? "Connect this TV to another station" : "Connect this TV", 34, Color.WHITE, true, true));
        col.addView(gap(8));
        col.addView(label("In BYOB, open Stations and find the station this TV belongs to.\n"
                + "Enter its 6-character TV code below.", 17, GREY, false, true));
        col.addView(gap(26));

        codeField = new EditText(this);
        codeField.setHint("TV CODE");
        codeField.setSingleLine(true);
        codeField.setGravity(Gravity.CENTER);
        codeField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        codeField.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        codeField.setLetterSpacing(0.25f);
        codeField.setTextColor(Color.WHITE);
        codeField.setHintTextColor(Color.parseColor("#44444F"));
        codeField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        codeField.setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(6)});
        codeField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        codeField.setOnEditorActionListener((v, actionId, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) { connect(); return true; }
            return false;
        });
        codeField.setBackground(box());
        codeField.setPadding(dp(16), dp(14), dp(16), dp(14));
        col.addView(codeField, fixedWidth(360));

        col.addView(gap(18));
        connectBtn = primary("Connect", v -> connect());
        col.addView(connectBtn, fixedWidth(360));

        col.addView(gap(14));
        connectMsg = label("", 17, YELLOW, false, true);
        col.addView(connectMsg, fixedWidth(640));

        // Server settings, only needed if this build has no BYOB key.
        boolean needKey = !store.hasBuiltInKey() && store.anonKey().isEmpty();
        urlField = field(raw("sb_url"), store.supabaseUrl());
        keyField = field(raw("sb_key"), store.hasBuiltInKey() ? "Built-in key (leave blank)" : "Paste BYOB anon key");
        LinearLayout adv = new LinearLayout(this);
        adv.setOrientation(LinearLayout.VERTICAL);
        adv.addView(label("BYOB server (leave blank to use the built-in one)", 14, DIM, false, false));
        adv.addView(urlField);
        adv.addView(label("BYOB public key (anon key, never the service_role key)", 14, DIM, false, false));
        adv.addView(keyField);
        adv.setVisibility(showAdvanced || needKey ? View.VISIBLE : View.GONE);

        col.addView(gap(30));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(secondary("Test this TV without BYOB", v -> { demoStart(); toStatusForTest(); }));
        row.addView(secondary(adv.getVisibility() == View.VISIBLE ? "Hide advanced" : "Advanced settings", v -> {
            showAdvanced = adv.getVisibility() != View.VISIBLE;
            adv.setVisibility(showAdvanced ? View.VISIBLE : View.GONE);
            ((Button) v).setText(showAdvanced ? "Hide advanced" : "Advanced settings");
        }));
        if (changingStation) row.addView(secondary("Cancel", v -> onBackPressed()));
        col.addView(row);
        col.addView(gap(10));
        col.addView(adv, fixedWidth(640));
        if (needKey) {
            connectMsg.setText("This app doesn't have the BYOB key built in. Paste it under Advanced first.");
        } else if (store.demo() && store.active()) {
            connectMsg.setTextColor(GREEN);
            connectMsg.setText("6-minute test running. Switch to the PS5 input to watch it. "
                    + "Alert at 5 min left, countdown from 2 min, lock at 0 (ends by itself after 20 s).");
        }

        setPage(col);
        codeField.requestFocus();
        main.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && codeField != null) imm.showSoftInput(codeField, InputMethodManager.SHOW_IMPLICIT);
        }, 300);
    }

    private void connect() {
        final String code = codeField.getText().toString().trim().toUpperCase(Locale.US);
        if (code.length() != 6) {
            connectMsg.setTextColor(YELLOW);
            connectMsg.setText("The TV code has 6 letters and numbers. You'll find it next to the station in BYOB.");
            return;
        }
        final String urlIn = urlField.getText().toString().trim().replaceAll("/+$", "");
        final String keyIn = keyField.getText().toString().trim();
        final String url = urlIn.isEmpty() ? store.builtInOrDefaultUrl() : urlIn;
        final String key = keyIn.isEmpty() ? store.builtInKey() : keyIn;

        connectBtn.setEnabled(false);
        connectBtn.setText("Checking…");
        connectMsg.setTextColor(GREY);
        connectMsg.setText("Checking the code with BYOB…");
        new Thread(() -> {
            String err = new SyncClient(store).verify(code, url, key);
            main.post(() -> {
                if (isFinishing() || screen != Screen.CONNECT) return;
                connectBtn.setEnabled(true);
                connectBtn.setText("Connect");
                if (err != null) {
                    connectMsg.setTextColor(RED);
                    connectMsg.setText(err);
                    codeField.requestFocus();
                    return;
                }
                store.saveConnection(urlIn, keyIn, code);
                store.setDemo(false);
                changingStation = false;
                TimerService.syncNow(this);
                show(pickScreen());
            });
        }, "verify-code").start();
    }

    // ---------------------------------------------------------------- 2. permission

    private void buildPermission() {
        LinearLayout col = page();
        col.addView(brand());
        if (store.connected()) col.addView(label("✓  Connected to " + stationOrCode(), 30, GREEN, true, true));
        col.addView(gap(18));
        col.addView(label("One last step", 26, Color.WHITE, true, true));
        col.addView(gap(6));
        col.addView(label("Allow the timer to show on top of the PS5 picture.\n"
                + "On the next screen, find WAGMI TV Timer and switch it on, then press Back.", 17, GREY, false, true));
        col.addView(gap(24));
        Button open = primary("Open the setting", v -> openOverlaySettings());
        col.addView(open, fixedWidth(360));
        col.addView(gap(14));
        statusLine = label("", 15, YELLOW, false, true);
        col.addView(statusLine, fixedWidth(720));
        setPage(col);
        open.requestFocus();
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (ActivityNotFoundException e2) {
                if (statusLine != null) statusLine.setText("This TV hides that setting. It can be switched on once from a "
                        + "computer on the same Wi-Fi:\nadb shell appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            }
        }
    }

    // ---------------------------------------------------------------- 3. status

    private void buildStatus() {
        LinearLayout col = page();
        col.addView(brand());
        col.addView(label("This TV shows", 17, GREY, false, true));
        col.addView(label(stationOrCode(), 54, Color.WHITE, true, true));
        col.addView(gap(6));
        statusLine = label("", 17, GREEN, true, true);
        col.addView(statusLine);
        sessionLine = label("", 17, GREY, false, true);
        col.addView(sessionLine);
        col.addView(gap(8));
        col.addView(label("You can leave this screen. The timer keeps running and starts by itself when the TV turns on.",
                15, DIM, false, true), fixedWidth(720));

        col.addView(gap(26));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        Button done = primary("Done", v -> finish());
        row.addView(done);
        row.addView(secondary("Change station", v -> { changingStation = true; show(Screen.CONNECT); }));
        col.addView(row);

        col.addView(gap(22));
        col.addView(label("Test on this TV (no BYOB needed)", 15, DIM, true, true));
        LinearLayout test = new LinearLayout(this);
        test.setGravity(Gravity.CENTER);
        test.addView(secondary("Start 6-min test", v -> demoStart()));
        test.addView(secondary("+2 min", v -> demoExtend()));
        test.addView(secondary("End test", v -> demoEnd()));
        col.addView(test);

        setPage(col);
        done.requestFocus();
    }

    private void toStatusForTest() {
        // Testing before connecting: skip straight to the permission/status screens.
        if (!Settings.canDrawOverlays(this)) { show(Screen.PERMISSION); return; }
        if (store.connected()) { changingStation = false; show(Screen.STATUS); return; }
        if (connectMsg != null) {
            connectMsg.setTextColor(GREEN);
            connectMsg.setText("6-minute test started. Switch to the PS5 input to watch it. "
                    + "Alert at 5 min left, countdown from 2 min, lock at 0 (ends by itself after 20 s).");
        }
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (screen == Screen.PERMISSION && Settings.canDrawOverlays(MainActivity.this)) {
                show(pickScreen());
            } else if (screen == Screen.STATUS && statusLine != null) {
                updateStatus();
            }
            main.postDelayed(this, 1000);
        }
    };

    private void updateStatus() {
        if (store.demo()) {
            statusLine.setTextColor(YELLOW);
            statusLine.setText("Test running · BYOB paused on this TV");
        } else if (!store.lastError().isEmpty()) {
            statusLine.setTextColor(RED);
            statusLine.setText("✗  Can't reach BYOB right now · " + store.lastError());
        } else {
            long ok = store.lastSyncOk();
            statusLine.setTextColor(GREEN);
            statusLine.setText("●  Connected to BYOB · last checked "
                    + (ok == 0 ? "—" : new SimpleDateFormat("h:mm:ss a", Locale.US).format(new Date(ok))));
        }
        if (!Settings.canDrawOverlays(this)) {
            sessionLine.setText("The timer isn't allowed to show over other apps. Close and reopen this app to fix it.");
            return;
        }
        if (store.active()) {
            long rem = store.remainingMs();
            sessionLine.setText(rem < 0 ? "Session running · open (no end time)"
                    : rem == 0 ? "Time is up · screen locked until staff extend"
                    : "Session running · " + (rem / 60000) + " min " + (rem / 1000 % 60) + " s left");
        } else {
            sessionLine.setText("No session running");
        }
    }

    // ---------------------------------------------------------------- test mode

    private void demoStart() {
        store.setDemo(true);
        long now = store.now();
        if (store.stationName().isEmpty()) store.saveStation("Test station", "PS5");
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

    // ---------------------------------------------------------------- UI helpers

    private String stationOrCode() {
        String n = store.stationName();
        return n.isEmpty() || "Test station".equals(n) ? "code " + store.tvCode() : n;
    }

    private String raw(String key) {
        return getSharedPreferences("wagmi_tv", MODE_PRIVATE).getString(key, "");
    }

    private LinearLayout page() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(48), dp(36), dp(48), dp(36));
        return col;
    }

    private void setPage(LinearLayout col) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.BLACK);
        LinearLayout center = new LinearLayout(this);
        center.setGravity(Gravity.CENTER);
        center.addView(col);
        scroll.addView(center);
        setContentView(scroll);
    }

    private TextView brand() {
        TextView t = label("WAGMI GAMING · TV TIMER", 15, RED, true, true);
        t.setLetterSpacing(0.25f);
        t.setPadding(0, 0, 0, dp(14));
        return t;
    }

    private TextView label(String s, float sp, int color, boolean bold, boolean center) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (center) t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.parseColor("#66667A"));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        return e;
    }

    private Button primary(String s, View.OnClickListener l) {
        return button(s, l, RED, Color.parseColor("#FF5A5A"), Color.WHITE, 20);
    }

    private Button secondary(String s, View.OnClickListener l) {
        return button(s, l, Color.parseColor("#22222A"), Color.parseColor("#3A3A46"), GREY, 15);
    }

    /** Buttons with a clear white outline when the TV remote focuses them. */
    private Button button(String s, View.OnClickListener l, int fill, int focusFill, int textColor, float sp) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(22), dp(12), dp(22), dp(12));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(focusFill, Color.WHITE, 3));
        bg.addState(new int[]{android.R.attr.state_pressed}, rounded(focusFill, Color.WHITE, 3));
        bg.addState(new int[]{}, rounded(fill, fill, 0));
        b.setBackground(bg);
        b.setStateListAnimator(null);
        b.setFocusable(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), dp(6), dp(8), dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private StateListDrawable box() {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(Color.parseColor("#141418"), RED, 3));
        bg.addState(new int[]{}, rounded(Color.parseColor("#141418"), Color.parseColor("#3A3A46"), 2));
        return bg;
    }

    private GradientDrawable rounded(int fill, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(12));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private LinearLayout.LayoutParams fixedWidth(int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        return lp;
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
