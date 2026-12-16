package com.fckdatabrokers.android;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AutoSendJobService extends JobService {
    private ExecutorService executor;

    @Override
    public boolean onStartJob(JobParameters params) {
        executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            JSONObject result = AutomationRunner.run(getApplicationContext());
            SharedPreferences.Editor editor = AutomationPrefs.get(getApplicationContext()).edit()
                    .putLong(AutomationPrefs.LAST_RUN, System.currentTimeMillis())
                    .putString(AutomationPrefs.LAST_RESULT, result.toString());
            editor.apply();
            jobFinished(params, result.has("error"));
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (executor != null) executor.shutdownNow();
        return true;
    }
}
