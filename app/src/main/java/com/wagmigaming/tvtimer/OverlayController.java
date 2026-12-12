package com.wagmigaming.tvtimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Draws on top of whatever the TV is showing (including the PS5 HDMI input):
 *  - a banner when a session starts, is extended or ends
 *  - a big countdown in the corner for the last few minutes
 *  - a full-screen "Time's up" lock once the booked time runs out
 * All methods must be called on the main thread.
 */
public final class OverlayController {

    private static final int RED = Color.parseColor("#FF2A2A");
    private static final int YELLOW = Color.parseColor("#FFD400");

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout banner;
    private TextView bannerTitle, bannerSub;
    private final Runnable hideBanner = this::removeBanner;

    private LinearLayout countdown;
    private TextView countdownLabel, countdownTime;

    private LinearLayout lock;
    private TextView lockStation;

    public OverlayController(Context ctx) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean canDraw() {
        return Settings.canDrawOverlays(ctx);
    }

    // ---------------- banner ----------------

    public void showBanner(String title, String subtitle, int seconds) {
        if (!canDraw()) return;
        if (banner == null) {
            banner = new LinearLayout(ctx);
            banner.setOrientation(LinearLayout.VERTICAL);
            banner.setGravity(Gravity.CENTER_HORIZONTAL);
            banner.setPadding(dp(28), dp(16), dp(28), dp(16));
            banner.setBackground(round(Color.parseColor("#E6000000"), RED, 14));
            bannerTitle = text(26, Color.WHITE, true);
            bannerSub = text(16, Color.parseColor("#D6D6DE"), false);
            banner.addView(bannerTitle);
            banner.addView(bannerSub);
            add(banner, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(28), false);
        }
        bannerTitle.setText(title);
        bannerSub.setText(subtitle);
        bannerSub.setVisibility(subtitle == null || subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        main.removeCallbacks(hideBanner);
        main.postDelayed(hideBanner, seconds * 1000L);
    }

    private void removeBanner() {
        remove(banner);
        banner = null;
    }

    // ---------------- countdown ----------------

    public void showCountdown(long remainingMs) {
        if (!canDraw()) return;
        if (countdown == null) {
            // Small see-through pill so it doesn't get in the way of the game.
            countdown = new LinearLayout(ctx);
            countdown.setOrientation(LinearLayout.HORIZONTAL);
            countdown.setGravity(Gravity.CENTER_VERTICAL);
            countdown.setPadding(dp(14), dp(6), dp(14), dp(6));
            countdownLabel = text(10, Color.parseColor("#D6D6DE"), true);
            countdownLabel.setText("TIME LEFT");
            countdownLabel.setLetterSpacing(0.12f);
            countdownTime = text(24, Color.WHITE, true);
            countdownTime.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            countdown.addView(countdownLabel);
            countdown.addView(countdownTime);
            ((LinearLayout.LayoutParams) countdownTime.getLayoutParams()).leftMargin = dp(10);
            add(countdown, Gravity.TOP | Gravity.RIGHT, dp(20), dp(20), false);
        }
        long sec = Math.max(0, (remainingMs + 999) / 1000);
        countdownTime.setText(String.format(Locale.US, "%d:%02d", sec / 60, sec % 60));
        boolean lastMinute = sec <= 60;
        countdown.setBackground(round(lastMinute ? Color.parseColor("#8CB00000") : Color.parseColor("#59000000"),
                Color.parseColor(lastMinute ? "#66FFD400" : "#33FFFFFF"), 18, 1));
        countdown.setAlpha(0.92f);
    }

    public void hideCountdown() {
        remove(countdown);
        countdown = null;
    }

    // ---------------- full-screen lock ----------------

    public void showLock(String station) {
        if (!canDraw()) return;
        if (lock == null) {
            lock = new LinearLayout(ctx);
            lock.setOrientation(LinearLayout.VERTICAL);
            lock.setGravity(Gravity.CENTER);
            lock.setBackgroundColor(Color.BLACK);
            TextView brand = text(22, RED, true);
            brand.setText("WAGMI GAMING");
            brand.setLetterSpacing(0.3f);
            TextView title = text(84, Color.WHITE, true);
            title.setText("TIME'S UP");
            TextView sub = text(24, Color.parseColor("#D6D6DE"), false);
            sub.setText("Please see the counter to extend your session");
            lockStation = text(18, YELLOW, true);
            lock.addView(brand);
            lock.addView(title);
            lock.addView(sub);
            lock.addView(lockStation);
            ((LinearLayout.LayoutParams) title.getLayoutParams()).topMargin = dp(18);
            ((LinearLayout.LayoutParams) lockStation.getLayoutParams()).topMargin = dp(28);
            add(lock, Gravity.CENTER, 0, 0, true);
        }
        lockStation.setText(station == null || station.isEmpty() ? "" : station);
    }

    public void hideLock() {
        remove(lock);
        lock = null;
    }

    public boolean lockShown() { return lock != null; }

    public void hideAll() {
        main.removeCallbacks(hideBanner);
        removeBanner();
        hideCountdown();
        hideLock();
    }

    // ---------------- helpers ----------------

    private void add(View v, int gravity, int x, int y, boolean fullScreen) {
        int size = fullScreen ? WindowManager.LayoutParams.MATCH_PARENT : WindowManager.LayoutParams.WRAP_CONTENT;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        lp.x = x;
        lp.y = y;
        try {
            wm.addView(v, lp);
        } catch (Exception ignored) {
            // Permission revoked or window manager unavailable: nothing to draw on.
        }
    }

    private void remove(View v) {
        if (v == null) return;
        try {
            wm.removeView(v);
        } catch (Exception ignored) { }
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private GradientDrawable round(int fill, int stroke, int radiusDp) {
        return round(fill, stroke, radiusDp, 2);
    }

    private GradientDrawable round(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
