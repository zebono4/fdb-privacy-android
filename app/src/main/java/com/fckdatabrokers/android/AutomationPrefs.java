package com.fckdatabrokers.android;

import android.content.Context;
import android.content.SharedPreferences;

final class AutomationPrefs {
    static final String NAME = "fdb_automation";
    static final String ENABLED = "enabled";
    static final String INTERVAL_HOURS = "interval_hours";
    static final String LIMIT = "limit";
    static final String READ_REPLIES = "read_replies";
    static final String LAST_RUN = "last_run";
    static final String LAST_RESULT = "last_result";
    static final int DEFAULT_INTERVAL_HOURS = 24;
    static final int DEFAULT_LIMIT = 20;

    private AutomationPrefs() { }

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
