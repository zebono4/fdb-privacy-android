package com.fckdatabrokers.android;

import android.content.Context;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONObject;

final class AutomationRunner {
    private AutomationRunner() { }

    static JSONObject run(Context context) {
        try {
            String password = SecureMailStore.readPassword(context);
            if (password.isEmpty()) return new JSONObject().put("error", "Automatic sending is enabled but no SMTP app password is stored.");
            int limit = AutomationPrefs.get(context).getInt(AutomationPrefs.LIMIT, AutomationPrefs.DEFAULT_LIMIT);
            boolean readReplies = AutomationPrefs.get(context).getBoolean(AutomationPrefs.READ_REPLIES, false);
            if (!Python.isStarted()) Python.start(new AndroidPlatform(context.getApplicationContext()));
            PyObject api = Python.getInstance().getModule("android_api");
            JSONObject payload = new JSONObject()
                    .put("password", password)
                    .put("limit", limit)
                    .put("send", true)
                    .put("read", readReplies);
            return new JSONObject(api.callAttr("handle", "auto_run", payload.toString()).toJava(String.class));
        } catch (Throwable error) {
            JSONObject result = new JSONObject();
            try {
                result.put("error", error.getMessage() == null ? error.toString() : error.getMessage());
            } catch (Exception ignored) { }
            return result;
        }
    }
}
