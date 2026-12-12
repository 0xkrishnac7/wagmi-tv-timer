package com.wagmigaming.tvtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the timer service when the TV powers on or the app is updated. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        TimerService.start(context);
    }
}
