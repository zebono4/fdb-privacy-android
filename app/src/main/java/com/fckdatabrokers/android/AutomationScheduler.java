package com.fckdatabrokers.android;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;

final class AutomationScheduler {
    static final int JOB_ID = 2301;

    private AutomationScheduler() { }

    static void schedule(Context context, int intervalHours) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) throw new IllegalStateException("Android background scheduling is unavailable.");
        scheduler.cancel(JOB_ID);
        long interval = Math.max(1, intervalHours) * 60L * 60L * 1000L;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, AutoSendJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setPeriodic(interval)
                .build();
        if (scheduler.schedule(job) <= 0) throw new IllegalStateException("Android rejected the background schedule.");
    }

    static void cancel(Context context) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) scheduler.cancel(JOB_ID);
    }
}
