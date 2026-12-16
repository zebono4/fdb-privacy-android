package com.fckdatabrokers.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && AutomationPrefs.get(context).getBoolean(AutomationPrefs.ENABLED, false)) {
            int hours = AutomationPrefs.get(context).getInt(AutomationPrefs.INTERVAL_HOURS, AutomationPrefs.DEFAULT_INTERVAL_HOURS);
            try { AutomationScheduler.schedule(context, hours); } catch (RuntimeException ignored) { }
        }
    }
}
