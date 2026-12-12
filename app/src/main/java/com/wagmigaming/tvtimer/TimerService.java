package com.wagmigaming.tvtimer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Always-running service: every few seconds it asks BYOB for this station's
 * session, and twice a second it updates what is drawn on screen.
 */
public final class TimerService extends Service {

    public static final long SYNC_EVERY_MS = 5000;
    private static final long TICK_MS = 500;
    private static final String CHANNEL = "timer";

    private Store store;
    private SyncClient sync;
    private OverlayController overlay;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread syncThread;
    private Handler syncHandler;

    // What was on screen last tick, to detect start / extend / end.
    private boolean wasActive;
    private String lastId = "";
    private long lastEnds;
    private static final long DEMO_LOCK_MS = 20_000;
    private long alertedForEnds = -1;   // end time we already showed the 5-minute alert for

    public static void start(Context c) {
        Intent i = new Intent(c, TimerService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    /** Ask for an immediate sync (e.g. after settings change). */
    public static void syncNow(Context c) {
        Intent i = new Intent(c, TimerService.class).setAction("sync");
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        sync = new SyncClient(store);
        overlay = new OverlayController(this);
        goForeground();

        wasActive = store.active();
        lastId = store.sessionId();
        lastEnds = store.endsAt();

        syncThread = new HandlerThread("byob-sync");
        syncThread.start();
        syncHandler = new Handler(syncThread.getLooper());
        syncHandler.post(syncLoop);
        main.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        if (intent != null && "sync".equals(intent.getAction()) && syncHandler != null) {
            syncHandler.removeCallbacks(syncLoop);
            syncHandler.post(syncLoop);
        }
        return START_STICKY;
    }

    private final Runnable syncLoop = new Runnable() {
        @Override public void run() {
            if (store.configured() && !store.demo()) sync.syncOnce();
            syncHandler.postDelayed(this, SYNC_EVERY_MS);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            main.postDelayed(this, TICK_MS);
        }
    };

    private void render() {
        boolean active = store.active();
        String station = store.stationName();

        if (!active) {
            if (wasActive) {
                overlay.hideAll();
                overlay.showBanner("Thanks for playing at WAGMI Gaming!", station, 6);
            }
            wasActive = false;
            lastId = "";
            lastEnds = 0;
            return;
        }

        String id = store.sessionId();
        long ends = store.endsAt();

        if (!wasActive || !id.equals(lastId)) {
            overlay.hideAll();
            String who = store.customer().isEmpty() ? "" : ", " + store.customer();
            String sub = ends > 0
                    ? bookedText() + " booked · ends at " + clock(ends)
                    : "Open session · billed for the time you play";
            overlay.showBanner("Session started" + who + " · " + station, sub, 12);
        } else if (ends > 0 && ends > lastEnds + 30_000) {
            overlay.showBanner("Time added · " + station, "Now ends at " + clock(ends), 10);
        }
        wasActive = true;
        lastId = id;
        lastEnds = ends;

        long rem = store.remainingMs();
        if (rem < 0) {                 // open session: nothing to count down
            overlay.hideCountdown();
            overlay.hideLock();
        } else if (rem == 0) {         // booked time is over
            overlay.hideCountdown();
            if (store.demo() && store.now() - ends > DEMO_LOCK_MS) {
                // Test session: release the lock by itself so the TV is never stuck.
                store.saveSession(false, "", 0, 0, 0, "", Store.DEFAULT_COUNTDOWN_SECONDS);
                store.setDemo(false);
                return;
            }
            overlay.showLock(station);
        } else {
            overlay.hideLock();
            int cd = store.countdownSeconds();
            boolean longEnough = store.startedAt() <= 0 || ends - store.startedAt() >= (Store.ALERT_SECONDS + 60) * 1000L;
            if (rem <= Store.ALERT_SECONDS * 1000L && rem > cd * 1000L
                    && alertedForEnds != ends && longEnough) {
                overlay.showBanner("5 minutes left · " + station,
                        "Ends at " + clock(ends) + " · see the counter to extend", 10);
                alertedForEnds = ends;
            }
            if (cd > 0 && rem <= cd * 1000L) overlay.showCountdown(rem);
            else overlay.hideCountdown();
        }
    }

    private String bookedText() {
        int min = store.bookedMinutes();
        if (min <= 0 && store.endsAt() > 0 && store.startedAt() > 0) {
            min = (int) Math.round((store.endsAt() - store.startedAt()) / 60000.0);
        }
        int h = min / 60, m = min % 60;
        if (h > 0 && m > 0) return h + " hr " + m + " min";
        if (h > 0) return h + (h == 1 ? " hr" : " hrs");
        return m + " min";
    }

    private static String clock(long epochMs) {
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(epochMs));
    }

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Session timer",
                    NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("WAGMI TV Timer")
                .setContentText("Watching for sessions on this station")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (syncHandler != null) syncHandler.removeCallbacksAndMessages(null);
        if (syncThread != null) syncThread.quitSafely();
        overlay.hideAll();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
