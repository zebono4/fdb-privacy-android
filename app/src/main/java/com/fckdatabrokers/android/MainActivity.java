package com.fckdatabrokers.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Mobile control surface for the upstream f*ck_data_brokers engine. */
public class MainActivity extends Activity {
    private static final int BG = Color.rgb(245, 247, 246);
    private static final int SURFACE = Color.WHITE;
    private static final int INK = Color.rgb(21, 37, 43);
    private static final int MUTED = Color.rgb(101, 116, 122);
    private static final int TEAL = Color.rgb(11, 107, 97);
    private static final int ORANGE = Color.rgb(215, 107, 52);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Python python;
    private PyObject api;
    private LinearLayout content;
    private TextView toolbarSubtitle;
    private String currentPage = "home";
    private JSONObject lastBootstrap;

    private interface ResultCallback {
        void done(JSONObject result);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(this));
        }
        python = Python.getInstance();
        api = python.getModule("android_api");
        buildShell();
        call("bootstrap", new JSONObject(), result -> {
            lastBootstrap = result;
            if (result.optJSONObject("profile") == null || result.optJSONObject("profile").length() == 0) {
                showSetup(false);
            } else {
                showHome();
            }
        });
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void buildShell() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(dp(20), dp(18), dp(20), dp(12));
        TextView title = label("FDB Privacy", 25, INK);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        toolbar.addView(title, matchWrap());
        toolbarSubtitle = label("Your data, handled locally", 13, MUTED);
        toolbar.addView(toolbarSubtitle, matchWrap());
        shell.addView(toolbar, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(4), dp(18), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.setPadding(dp(8), dp(6), dp(8), dp(8));
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(SURFACE);
        nav.addView(navButton("Home", "home"), new LinearLayout.LayoutParams(0, dp(48), 1));
        nav.addView(navButton("Brokers", "brokers"), new LinearLayout.LayoutParams(0, dp(48), 1));
        nav.addView(navButton("Requests", "requests"), new LinearLayout.LayoutParams(0, dp(48), 1));
        nav.addView(navButton("More", "more"), new LinearLayout.LayoutParams(0, dp(48), 1));
        shell.addView(nav, matchWrap());
        setContentView(shell);
    }

    private Button navButton(String text, final String page) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setTextColor(page.equals(currentPage) ? TEAL : MUTED);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setOnClickListener(v -> {
            currentPage = page;
            if (page.equals("home")) showHome();
            else if (page.equals("brokers")) showBrokers();
            else if (page.equals("requests")) showRequests();
            else showMore();
        });
        return button;
    }

    private void call(String action, JSONObject payload, ResultCallback callback) {
        setBusy(true);
        worker.execute(() -> {
            JSONObject result;
            try {
                PyObject raw = api.callAttr("handle", action, payload.toString());
                String json = raw.toJava(String.class);
                result = new JSONObject(json);
            } catch (Throwable error) {
                result = new JSONObject();
                try {
                    result.put("error", error.getMessage() == null ? error.toString() : error.getMessage());
                } catch (JSONException ignored) {
                }
            }
            JSONObject finalResult = result;
            main.post(() -> {
                setBusy(false);
                if (finalResult.has("error")) {
                    showError(finalResult.optString("error", "Something went wrong."));
                } else {
                    callback.done(finalResult);
                }
            });
        });
    }

    private void setBusy(boolean busy) {
        if (toolbarSubtitle == null) return;
        toolbarSubtitle.setText(busy ? "Working securely…" : "Your data, handled locally");
    }

    private void clear(String heading, String intro) {
        content.removeAllViews();
        if (heading != null) {
            TextView h = label(heading, 24, INK);
            h.setTypeface(null, android.graphics.Typeface.BOLD);
            content.addView(h, matchWrap());
            if (intro != null && !intro.isEmpty()) {
                content.addView(label(intro, 14, MUTED), margin(0, 5, 0, 14));
            }
        }
    }

    private void showHome() {
        currentPage = "home";
        call("dashboard", new JSONObject(), this::renderHome);
    }

    private void renderHome(JSONObject data) {
        lastBootstrap = data;
        JSONObject profile = data.optJSONObject("profile");
        if (profile == null || profile.length() == 0) {
            showSetup(false);
            return;
        }
        clear("Privacy control", "A quiet, local-first way to ask data brokers to remove you.");
        JSONObject status = data.optJSONObject("status");
        if (status != null) {
            LinearLayout stats = new LinearLayout(this);
            stats.setOrientation(LinearLayout.HORIZONTAL);
            stats.addView(stat(status.optString("brokers_known", "0"), "brokers"), new LinearLayout.LayoutParams(0, dp(82), 1));
            stats.addView(stat(status.optString("requests", "0"), "requests"), new LinearLayout.LayoutParams(0, dp(82), 1));
            stats.addView(stat(status.optString("overdue", "0"), "overdue"), new LinearLayout.LayoutParams(0, dp(82), 1));
            content.addView(stats, margin(0, 3, 0, 14));
        }

        LinearLayout card = card();
        card.addView(label("Hello, " + profile.optString("name", "there"), 18, INK), matchWrap());
        card.addView(label("Your letters use the " + placeLabel(profile.optString("place", "other")) + " rules and stay in the app until you choose what happens next.", 14, MUTED), margin(0, 5, 0, 10));
        card.addView(action("Refresh broker list", true, v -> refreshBrokers()), margin(0, 4, 0, 0));
        card.addView(action("Write the next 20 letters", false, v -> prepareLetters("", false)), margin(0, 8, 0, 0));
        content.addView(card, margin(0, 0, 0, 14));

        LinearLayout safety = card();
        safety.addView(label("The safety rule", 16, TEAL), matchWrap());
        safety.addView(label("The app never sends ID, bypasses CAPTCHA, or clicks a broker link for you. Review every message before sending.", 14, MUTED), margin(0, 5, 0, 0));
        content.addView(safety, margin(0, 0, 0, 14));

        LinearLayout profileCard = card();
        profileCard.addView(label("Your profile", 16, INK), matchWrap());
        profileCard.addView(label(profile.optString("email", "") + " · " + placeLabel(profile.optString("place", "other")), 14, MUTED), margin(0, 5, 0, 8));
        profileCard.addView(action("Edit details", false, v -> showSetup(true)), matchWrap());
        content.addView(profileCard, matchWrap());
    }

    private void showSetup(boolean editing) {
        currentPage = "more";
        JSONObject profile = lastBootstrap == null ? null : lastBootstrap.optJSONObject("profile");
        if (profile == null) profile = new JSONObject();
        clear(editing ? "Edit your details" : "Start with your details", "Only the minimum needed to identify you is used. No street address, birthday or ID.");

        EditText name = input("Full legal name", profile.optString("name", ""));
        EditText email = input("Email brokers can reply to", profile.optString("email", ""));
        EditText email2 = input("Other email addresses (optional, comma separated)", profile.optString("email2", ""));
        EditText country = input("Country or territory (optional)", profile.optString("country", ""));
        EditText city = input("Town or city (optional)", profile.optString("city", ""));
        EditText region = input("State, province or region (optional)", profile.optString("region", ""));
        content.addView(field("Name", name));
        content.addView(field("Primary email", email));
        content.addView(field("Other emails", email2));
        content.addView(field("Country", country));
        content.addView(field("City", city));
        content.addView(field("Region", region));

        content.addView(label("Where you live", 13, MUTED), margin(0, 8, 0, 4));
        Spinner place = spinner(placeLabels(), selectedPlace(profile.optString("place", "other")));
        content.addView(place, margin(0, 0, 0, 8));

        Switch replyOnly = new Switch(this);
        replyOnly.setText("Primary email is only for privacy requests");
        replyOnly.setTextColor(INK);
        replyOnly.setTextSize(14);
        replyOnly.setChecked(profile.optBoolean("reply_only", false));
        content.addView(replyOnly, margin(0, 4, 0, 14));

        Button save = action("Save profile", true, v -> {
            JSONObject body = new JSONObject();
            try {
                body.put("name", value(name));
                body.put("email", value(email));
                body.put("email2", value(email2));
                body.put("country", value(country));
                body.put("city", value(city));
                body.put("region", value(region));
                body.put("place", placeKeys().get(place.getSelectedItemPosition()));
                body.put("reply_only", replyOnly.isChecked());
            } catch (JSONException ignored) {
            }
            call("profile_save", body, result -> {
                lastBootstrap = result;
                toast("Profile saved");
                showHome();
            });
        });
        content.addView(save, margin(0, 3, 0, 10));
        if (editing) content.addView(action("Cancel", false, v -> showHome()), matchWrap());
    }

    private void showBrokers() {
        currentPage = "brokers";
        JSONObject body = new JSONObject();
        call("search_brokers", body, this::renderBrokers);
    }

    private void renderBrokers(JSONObject data) {
        clear("Broker directory", "Search the bundled list, then choose who gets a letter. App platforms and work-contact sellers stay protected by default.");
        EditText search = input("Search brokers by name or email", "");
        Button find = action("Search", true, v -> {
            JSONObject body = new JSONObject();
            try { body.put("query", value(search)); } catch (JSONException ignored) { }
            call("search_brokers", body, this::renderBrokers);
        });
        content.addView(field("", search), matchWrap());
        content.addView(find, margin(0, 6, 0, 12));

        JSONArray rows = data.optJSONArray("brokers");
        if (rows == null || rows.length() == 0) {
            LinearLayout empty = card();
            empty.addView(label("No local broker list yet", 17, INK), matchWrap());
            empty.addView(label("Refresh the public registries from Home when you have a connection.", 14, MUTED), margin(0, 5, 0, 8));
            empty.addView(action("Refresh now", false, v -> refreshBrokers()), matchWrap());
            content.addView(empty, matchWrap());
            return;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject broker = rows.optJSONObject(i);
            if (broker != null) addBrokerCard(broker);
        }
    }

    private void addBrokerCard(JSONObject broker) {
        LinearLayout box = card();
        box.addView(label(broker.optString("name", "Unknown broker"), 17, INK), matchWrap());
        String contact = broker.optString("email", "");
        if (contact.isEmpty()) contact = broker.optString("form_url", "Form only");
        box.addView(label(contact, 13, MUTED), margin(0, 3, 0, 3));
        box.addView(label(broker.optString("status", "Not asked yet"), 13, TEAL), margin(0, 0, 0, 7));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(action("Draft request", true, v -> prepareLetters(broker.optString("name", ""), false)), new LinearLayout.LayoutParams(0, dp(48), 1));
        String url = broker.optString("rights_url", "");
        if (url.isEmpty()) url = broker.optString("website", "");
        final String openUrl = url;
        buttons.addView(action("Open page", false, v -> openUrl(openUrl)), marginWeight(8, 0, 0, 0, 0, 1));
        box.addView(buttons, matchWrap());
        content.addView(box, margin(0, 0, 0, 10));
    }

    private void showRequests() {
        currentPage = "requests";
        call("requests", new JSONObject(), this::renderRequests);
    }

    private void renderRequests(JSONObject data) {
        clear("Your requests", "Drafts stay local. Open a message in your mail app, submit a form yourself, or use the optional SMTP path in More.");
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(action("Refresh", false, v -> showRequests()), new LinearLayout.LayoutParams(0, dp(48), 1));
        actions.addView(action("Reply analysis", true, v -> showReply()), marginWeight(8, 0, 0, 0, 0, 1));
        content.addView(actions, margin(0, 0, 0, 12));
        LinearLayout mailActions = new LinearLayout(this);
        mailActions.setOrientation(LinearLayout.HORIZONTAL);
        mailActions.addView(action("Send queued by SMTP", false, v -> promptPassword("send")), new LinearLayout.LayoutParams(0, dp(48), 1));
        mailActions.addView(action("Read IMAP replies", false, v -> promptPassword("inbox")), marginWeight(8, 0, 0, 0, 0, 1));
        content.addView(mailActions, margin(0, 0, 0, 12));

        JSONArray rows = data.optJSONArray("requests");
        if (rows == null || rows.length() == 0) {
            LinearLayout empty = card();
            empty.addView(label("Nothing written yet", 17, INK), matchWrap());
            empty.addView(label("Create drafts from the Brokers screen or write the next batch from Home.", 14, MUTED), margin(0, 5, 0, 0));
            content.addView(empty, matchWrap());
            return;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject request = rows.optJSONObject(i);
            if (request != null) addRequestCard(request);
        }
    }

    private void addRequestCard(JSONObject request) {
        LinearLayout box = card();
        box.addView(label(request.optString("broker", "Broker"), 17, INK), matchWrap());
        box.addView(label(request.optString("status", ""), 13, TEAL), margin(0, 3, 0, 5));
        String ref = request.optString("ref", "");
        box.addView(label(ref + (request.optString("sent", "").isEmpty() ? "" : " · sent " + request.optString("sent")), 12, MUTED), margin(0, 0, 0, 5));
        String preview = request.optString("body", "").replace('\n', ' ');
        if (preview.length() > 180) preview = preview.substring(0, 180) + "…";
        box.addView(label(preview, 13, MUTED), margin(0, 0, 0, 8));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(action("Preview", false, v -> previewRequest(request)), new LinearLayout.LayoutParams(0, dp(48), 1));
        if (request.optString("via", "email").equals("form") || request.optString("state", "").startsWith("form")) {
            String url = request.optString("form_url", "");
            buttons.addView(action("Open form", true, v -> openUrl(url)), marginWeight(8, 0, 0, 0, 0, 1));
            buttons.addView(action("Check", false, v -> checkForm(ref, url)), marginWeight(8, 0, 0, 0, 0, 1));
            buttons.addView(action("Submitted", false, v -> markSent(ref)), marginWeight(8, 0, 0, 0, 0, 1));
        } else if (request.optString("state", "").equals("draft")) {
            buttons.addView(action("Email", true, v -> compose(request)), marginWeight(8, 0, 0, 0, 0, 1));
            buttons.addView(action("Mark sent", false, v -> markSent(ref)), marginWeight(8, 0, 0, 0, 0, 1));
        } else {
            buttons.addView(action("Analyze reply", true, v -> showReply(ref)), marginWeight(8, 0, 0, 0, 0, 1));
        }
        box.addView(buttons, matchWrap());
        content.addView(box, margin(0, 0, 0, 10));
    }

    private void showReply() { showReply(""); }

    private void showReply(String initialRef) {
        clear("Read a broker reply", "Paste the reply text. The upstream classifier will explain it and draft the next safe step without clicking links.");
        EditText ref = input("Request reference (optional, e.g. req-1a2b3c4d)", initialRef);
        ref.setSingleLine(true);
        EditText text = input("Paste the broker's reply", "");
        text.setSingleLine(false);
        text.setMinLines(10);
        text.setGravity(Gravity.TOP | Gravity.START);
        content.addView(field("Reference", ref));
        content.addView(field("Reply", text));
        content.addView(action("Analyze reply", true, v -> {
            JSONObject body = new JSONObject();
            try { body.put("ref", value(ref)); body.put("text", value(text)); } catch (JSONException ignored) { }
            call("reply", body, result -> {
                JSONObject reply = result.optJSONObject("reply");
                if (reply != null) showReplyResult(reply);
            });
        }), margin(0, 8, 0, 0));
        content.addView(action("Back to requests", false, v -> showRequests()), margin(0, 8, 0, 0));
    }

    private void showReplyResult(JSONObject reply) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this);
        String text = reply.optString("broker", "Broker") + "\n\n" + reply.optString("meaning", "");
        JSONObject answer = reply.optJSONObject("answer");
        if (answer != null) text += "\n\nDraft answer:\n" + answer.optString("body", "");
        dialog.setTitle("Reply understood as: " + reply.optString("kind", "unclear"));
        dialog.setMessage(text);
        dialog.setPositiveButton("Done", null);
        dialog.show();
    }

    private void showMore() {
        currentPage = "more";
        call("dashboard", new JSONObject(), this::renderMore);
    }

    private void renderMore(JSONObject data) {
        lastBootstrap = data;
        clear("More tools", "Settings, safeguards and the parts of the original tool that do not fit on the home screen.");
        LinearLayout profile = card();
        profile.addView(label("Profile", 17, INK), matchWrap());
        profile.addView(label(data.optJSONObject("profile") == null ? "Not configured" : data.optJSONObject("profile").optString("email", ""), 14, MUTED), margin(0, 4, 0, 8));
        profile.addView(action("Edit details", false, v -> showSetup(true)), matchWrap());
        content.addView(profile, margin(0, 0, 0, 10));

        LinearLayout switches = card();
        switches.addView(label("Policy controls", 17, INK), matchWrap());
        Switch apps = new Switch(this);
        apps.setText("Avoid app platforms unless explicitly named");
        apps.setTextColor(INK);
        apps.setTextSize(14);
        apps.setChecked(data.optBoolean("avoid_apps", false));
        apps.setOnCheckedChangeListener((buttonView, isChecked) -> {
            JSONObject body = new JSONObject();
            try { body.put("avoid", isChecked); } catch (JSONException ignored) { }
            call("toggle_apps", body, result -> toast("App policy updated"));
        });
        switches.addView(apps, margin(0, 5, 0, 0));
        Switch business = new Switch(this);
        business.setText("Include sellers of work contacts");
        business.setTextColor(INK);
        business.setTextSize(14);
        business.setChecked(data.optBoolean("business", false));
        business.setOnCheckedChangeListener((buttonView, isChecked) -> {
            JSONObject body = new JSONObject();
            try { body.put("on", isChecked); } catch (JSONException ignored) { }
            call("toggle_business", body, result -> toast("Work-contact policy updated"));
        });
        switches.addView(business, margin(0, 0, 0, 0));
        content.addView(switches, margin(0, 0, 0, 10));

        content.addView(action("Configure encrypted SMTP / IMAP", false, v -> showMailSettings()), margin(0, 0, 0, 8));
        content.addView(action("Automatic sending", false, v -> showAutomationSettings()), margin(0, 0, 0, 8));
        content.addView(action("Send queued letters by SMTP", false, v -> promptPassword("send")), margin(0, 0, 0, 8));
        content.addView(action("Read broker replies from IMAP", false, v -> promptPassword("inbox")), margin(0, 0, 0, 8));
        content.addView(action("Run safe routine (refresh + draft + reminders)", false, v -> routine()), margin(0, 0, 0, 8));
        content.addView(action("Chase overdue requests", false, v -> chase()), margin(0, 0, 0, 8));
        content.addView(action("Check a password against known leaks", false, v -> showPasswordCheck()), margin(0, 0, 0, 8));
        content.addView(action("Official privacy steps for my location", false, v -> showMoreInfo()), margin(0, 0, 0, 8));
        content.addView(action("Add a broker by hand", false, v -> addBrokerDialog()), margin(0, 0, 0, 8));
        content.addView(action("About and safety", false, v -> aboutDialog()), matchWrap());
    }

    private void showMailSettings() {
        clear("Mail settings", "Optional: the app can send through your own encrypted SMTP server and read replies through IMAP. Passwords are entered only for a send/read action and are not saved here.");
        EditText smtp = input("SMTP server, e.g. smtp.gmail.com:587", "");
        EditText imap = input("IMAP server, e.g. imap.gmail.com:993", "");
        EditText smtpUser = input("SMTP username", currentEmail());
        EditText imapUser = input("IMAP username", currentEmail());
        EditText smtpSecurity = input("SMTP security: starttls or ssl", "starttls");
        EditText imapSecurity = input("IMAP security: ssl or starttls", "ssl");
        content.addView(field("SMTP", smtp));
        content.addView(field("IMAP", imap));
        content.addView(field("SMTP username", smtpUser));
        content.addView(field("IMAP username", imapUser));
        content.addView(field("SMTP security", smtpSecurity));
        content.addView(field("IMAP security", imapSecurity));
        content.addView(action("Save mail settings", true, v -> {
            JSONObject body = new JSONObject();
            try {
                body.put("smtp_server", value(smtp)); body.put("imap_server", value(imap));
                body.put("smtp_user", value(smtpUser)); body.put("imap_user", value(imapUser));
                body.put("smtp_security", value(smtpSecurity)); body.put("imap_security", value(imapSecurity));
            } catch (JSONException ignored) { }
            call("configure_mail", body, result -> { toast("Mail settings saved"); showMore(); });
        }), margin(0, 8, 0, 0));
        content.addView(label("For a no-password path, use the Email button on a request and review it in your normal mail app.", 13, MUTED), margin(0, 12, 0, 0));
    }

    private void showAutomationSettings() {
        SharedPreferences prefs = AutomationPrefs.get(this);
        clear("Automatic sending", "Opt in to a background run that refreshes the broker list, prepares safe email drafts and sends queued email letters through your encrypted SMTP server.");
        Switch enabled = new Switch(this);
        enabled.setText("Enable automatic sending");
        enabled.setTextColor(INK);
        enabled.setTextSize(15);
        enabled.setChecked(prefs.getBoolean(AutomationPrefs.ENABLED, false));
        content.addView(enabled, margin(0, 0, 0, 10));

        EditText interval = input("Run interval in hours (minimum 1)", Integer.toString(prefs.getInt(AutomationPrefs.INTERVAL_HOURS, AutomationPrefs.DEFAULT_INTERVAL_HOURS)));
        interval.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText limit = input("Maximum email letters per run (1-100)", Integer.toString(prefs.getInt(AutomationPrefs.LIMIT, AutomationPrefs.DEFAULT_LIMIT)));
        limit.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText password = input("SMTP app password (leave blank to keep the saved one)", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        content.addView(field("Interval", interval));
        content.addView(field("Batch limit", limit));
        content.addView(field("Password", password));

        Switch readReplies = new Switch(this);
        readReplies.setText("Also check IMAP replies during each run");
        readReplies.setTextColor(INK);
        readReplies.setTextSize(14);
        readReplies.setChecked(prefs.getBoolean(AutomationPrefs.READ_REPLIES, false));
        content.addView(readReplies, margin(0, 2, 0, 8));
        String stored = SecureMailStore.hasPassword(this) ? "An encrypted SMTP app password is stored in Android Keystore." : "No SMTP app password is stored yet.";
        content.addView(label(stored, 13, MUTED), margin(0, 0, 0, 8));
        content.addView(label("The app never sends web forms, bypasses CAPTCHAs, clicks broker links or sends identity documents. Gmail and similar providers require an app password, not your normal account password.", 13, MUTED), margin(0, 0, 0, 12));
        content.addView(action("Save automation", true, v -> {
            try {
                int hours = Math.max(1, Integer.parseInt(value(interval)));
                int batch = Math.max(1, Math.min(100, Integer.parseInt(value(limit))));
                boolean turnOn = enabled.isChecked();
                String newPassword = value(password);
                if (turnOn && newPassword.isEmpty() && !SecureMailStore.hasPassword(this)) {
                    throw new IllegalArgumentException("Enter an SMTP app password before enabling automatic sending.");
                }
                if (!newPassword.isEmpty()) SecureMailStore.savePassword(this, newPassword);
                prefs.edit().putBoolean(AutomationPrefs.ENABLED, turnOn)
                        .putInt(AutomationPrefs.INTERVAL_HOURS, hours)
                        .putInt(AutomationPrefs.LIMIT, batch)
                        .putBoolean(AutomationPrefs.READ_REPLIES, readReplies.isChecked()).apply();
                if (turnOn) AutomationScheduler.schedule(this, hours); else AutomationScheduler.cancel(this);
                toast(turnOn ? "Automatic sending enabled" : "Automatic sending disabled");
                showMore();
            } catch (Exception error) {
                showError(error.getMessage() == null ? error.toString() : error.getMessage());
            }
        }), margin(0, 4, 0, 8));
        content.addView(action("Disable and erase saved password", false, v -> {
            AutomationScheduler.cancel(this);
            SecureMailStore.clear(this);
            prefs.edit().clear().apply();
            toast("Automatic sending disabled and password erased");
            showMore();
        }), matchWrap());
    }

    private void showPasswordCheck() {
        clear("Password safety check", "Only the first five characters of the SHA-1 fingerprint leave the phone. The password itself is never stored.");
        EditText password = input("Password", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        content.addView(field("Password", password));
        content.addView(action("Check now", true, v -> {
            JSONObject body = new JSONObject();
            try { body.put("password", value(password)); } catch (JSONException ignored) { }
            call("password_check", body, result -> new AlertDialog.Builder(this)
                    .setTitle("Password check")
                    .setMessage(result.optString("verdict", "Nothing checked."))
                    .setPositiveButton("Done", null).show());
        }), margin(0, 8, 0, 0));
    }

    private void showMoreInfo() {
        call("more", new JSONObject(), result -> {
            JSONArray items = result.optJSONArray("items");
            StringBuilder body = new StringBuilder();
            if (items != null) for (int i = 0; i < items.length(); i++) body.append("• ").append(items.optString(i)).append("\n\n");
            new AlertDialog.Builder(this).setTitle("Official steps").setMessage(body.length() == 0 ? "Nothing extra is listed for this location yet." : body.toString()).setPositiveButton("Done", null).show();
        });
    }

    private void refreshBrokers() {
        call("refresh", new JSONObject(), result -> {
            JSONObject refresh = result.optJSONObject("refresh");
            toast(refresh == null ? "Broker list refreshed" : "Loaded " + refresh.optString("in_registry", "the") + " entries");
            showBrokers();
        });
    }

    private void prepareLetters(String match, boolean everything) {
        JSONObject body = new JSONObject();
        try { body.put("match", match); body.put("limit", match.isEmpty() ? 20 : 1); body.put("everything", everything); } catch (JSONException ignored) { }
        call("prepare_letters", body, result -> {
            JSONArray created = result.optJSONArray("created");
            toast(created == null ? "Letters prepared" : created.length() + " letter(s) prepared");
            showRequests();
        });
    }

    private void markSent(String ref) {
        JSONObject body = new JSONObject();
        JSONArray refs = new JSONArray(); refs.put(ref);
        try { body.put("refs", refs); } catch (JSONException ignored) { }
        call("mark_sent", body, result -> { toast("Recorded as sent"); showRequests(); });
    }

    private void checkForm(String ref, String url) {
        JSONObject body = new JSONObject();
        try { body.put("ref", ref); body.put("url", url); } catch (JSONException ignored) { }
        call("form_check", body, result -> {
            JSONObject check = result.optJSONObject("form_check");
            if (check == null) return;
            StringBuilder message = new StringBuilder(check.optString("meaning", ""));
            JSONArray fields = check.optJSONArray("fields");
            if (fields != null && fields.length() > 0) {
                message.append("\n\nFields found:\n");
                for (int i = 0; i < fields.length(); i++) {
                    JSONObject field = fields.optJSONObject(i);
                    if (field != null) message.append("• ").append(field.optString("label", "field")).append("\n");
                }
            }
            AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Form check").setMessage(message.toString()).setPositiveButton("Done", null);
            JSONArray needs = check.optJSONArray("needs");
            boolean asksForId = false;
            if (needs != null) for (int i = 0; i < needs.length(); i++) asksForId |= "identity document".equals(needs.optString(i)) || "photo of you".equals(needs.optString(i));
            if (asksForId) dialog.setNeutralButton("Decline ID", (d, w) -> noid(ref));
            dialog.show();
        });
    }

    private void noid(String ref) {
        JSONObject body = new JSONObject();
        try { body.put("ref", ref); } catch (JSONException ignored) { }
        call("noid", body, result -> { toast("ID request declined; follow-up prepared"); showRequests(); });
    }

    private void chase() {
        call("chase", new JSONObject(), result -> {
            JSONObject chase = result.optJSONObject("chase");
            int reminders = chase == null || chase.optJSONArray("reminders") == null ? 0 : chase.optJSONArray("reminders").length();
            int complaints = chase == null || chase.optJSONArray("complaints") == null ? 0 : chase.optJSONArray("complaints").length();
            new AlertDialog.Builder(this).setTitle("Follow-up check")
                    .setMessage(reminders + " reminder(s) prepared. " + complaints + " complaint route(s) are ready to review.")
                    .setPositiveButton("Done", (d, w) -> showRequests()).show();
        });
    }

    private void routine() {
        JSONObject body = new JSONObject();
        try { body.put("limit", 20); } catch (JSONException ignored) { }
        call("routine", body, result -> {
            JSONObject done = result.optJSONObject("routine");
            String message = done == null ? "Routine completed." : "Wrote " + done.optString("letters_written", "0") + " letter(s), " + done.optString("forms_waiting", "0") + " form(s), and " + done.optString("reminders_written", "0") + " reminder(s). Nothing was sent.";
            new AlertDialog.Builder(this).setTitle("Safe routine").setMessage(message).setPositiveButton("Review requests", (d, w) -> showRequests()).show();
        });
    }

    private void promptPassword(String action) {
        EditText password = input("App password (not saved)", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        String title = action.equals("send") ? "Send queued letters" : "Read IMAP replies";
        new AlertDialog.Builder(this).setTitle(title).setMessage("The password is used for this action only and is not stored by the app.")
                .setView(password).setNegativeButton("Cancel", null).setPositiveButton("Continue", (d, w) -> {
                    JSONObject body = new JSONObject();
                    try { body.put("password", value(password)); if (action.equals("send")) body.put("limit", 20); } catch (JSONException ignored) { }
                    call(action, body, result -> {
                        toast(action.equals("send") ? "Queued mail processed" : "Mailbox checked");
                        showRequests();
                    });
                }).show();
    }

    private void compose(JSONObject request) {
        String to = request.optString("email", "");
        if (to.isEmpty()) {
            toast("This request has no email address; use its form instead.");
            return;
        }
        String uri = "mailto:" + Uri.encode(to) + "?subject=" + Uri.encode(request.optString("subject", "")) + "&body=" + Uri.encode(request.optString("body", ""));
        try {
            startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse(uri)));
        } catch (Exception error) {
            toast("No mail app is installed.");
        }
    }

    private void previewRequest(JSONObject request) {
        String body = request.optString("body", "");
        TextView text = label(body, 14, INK);
        text.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this); scroll.addView(text);
        new AlertDialog.Builder(this).setTitle(request.optString("subject", request.optString("broker", "Request"))).setView(scroll)
                .setNeutralButton("Copy", (d, w) -> copy(body)).setPositiveButton("Done", null).show();
    }

    private void addBrokerDialog() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(20), dp(4), dp(20), 0);
        EditText name = input("Company name", "");
        EditText email = input("Privacy email", "");
        EditText website = input("Privacy page (optional)", "");
        form.addView(name, margin(0, 4, 0, 8)); form.addView(email, margin(0, 0, 0, 8)); form.addView(website, matchWrap());
        new AlertDialog.Builder(this).setTitle("Add a broker").setView(form).setNegativeButton("Cancel", null).setPositiveButton("Add", (d, w) -> {
            JSONObject body = new JSONObject();
            try { body.put("name", value(name)); body.put("email", value(email)); body.put("website", value(website)); } catch (JSONException ignored) { }
            call("add_broker", body, result -> { toast("Broker added"); showBrokers(); });
        }).show();
    }

    private void aboutDialog() {
        new AlertDialog.Builder(this).setTitle("FDB Privacy")
                .setMessage("A phone UI for the open-source f*ck_data_brokers project. The upstream engine stays responsible for legal wording, request tracking, reply reading and safety rules.\n\nReview every letter and form yourself. This app is not legal advice.")
                .setPositiveButton("Done", null).show();
    }

    private void showError(String message) {
        new AlertDialog.Builder(this).setTitle("Could not complete that").setMessage(message).setPositiveButton("OK", null).show();
    }

    private void openUrl(String url) {
        if (url == null || url.isEmpty()) { toast("No privacy page is recorded for this broker."); return; }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception error) { toast("No browser is installed."); }
    }

    private void copy(String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("FDB Privacy", text));
        toast("Copied");
    }

    private String currentEmail() {
        return lastBootstrap == null ? "" : lastBootstrap.optJSONObject("profile") == null ? "" : lastBootstrap.optJSONObject("profile").optString("email", "");
    }

    private String placeLabel(String key) {
        if (lastBootstrap != null) {
            JSONArray places = lastBootstrap.optJSONArray("places");
            if (places != null) for (int i = 0; i < places.length(); i++) if (key.equals(places.optJSONObject(i).optString("key"))) return places.optJSONObject(i).optString("label", key);
        }
        return key;
    }

    private List<String> placeKeys() {
        List<String> keys = new ArrayList<>();
        if (lastBootstrap != null) {
            JSONArray places = lastBootstrap.optJSONArray("places");
            if (places != null) for (int i = 0; i < places.length(); i++) keys.add(places.optJSONObject(i).optString("key", "other"));
        }
        if (keys.isEmpty()) keys.add("other");
        return keys;
    }

    private List<String> placeLabels() {
        List<String> labels = new ArrayList<>();
        for (String key : placeKeys()) labels.add(placeLabel(key));
        return labels;
    }

    private int selectedPlace(String place) {
        List<String> keys = placeKeys();
        int index = keys.indexOf(place);
        return index < 0 ? keys.size() - 1 : index;
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackgroundResource(com.fckdatabrokers.android.R.drawable.fdb_card);
        return box;
    }

    private LinearLayout stat(String value, String caption) {
        LinearLayout box = card();
        box.setPadding(dp(10), dp(9), dp(10), dp(8));
        TextView number = label(value, 22, TEAL); number.setGravity(Gravity.CENTER); number.setTypeface(null, android.graphics.Typeface.BOLD);
        TextView text = label(caption, 11, MUTED); text.setGravity(Gravity.CENTER);
        box.addView(number, matchWrap()); box.addView(text, matchWrap());
        return box;
    }

    private LinearLayout field(String caption, EditText edit) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        if (caption != null && !caption.isEmpty()) box.addView(label(caption, 13, MUTED), margin(0, 0, 0, 3));
        box.addView(edit, matchWrap());
        return box;
    }

    private EditText input(String hint, String value) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setText(value == null ? "" : value);
        edit.setTextColor(INK); edit.setHintTextColor(MUTED); edit.setTextSize(15); edit.setSingleLine(true);
        edit.setBackgroundResource(com.fckdatabrokers.android.R.drawable.fdb_input);
        edit.setPadding(dp(12), dp(10), dp(12), dp(10));
        return edit;
    }

    private Spinner spinner(List<String> values, int selected) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, values);
        spinner.setAdapter(adapter); spinner.setSelection(selected);
        return spinner;
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(size); view.setTextColor(color); view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); return view;
    }

    private Button action(String text, boolean primary, View.OnClickListener listener) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false); button.setTextSize(14); button.setTextColor(primary ? Color.WHITE : TEAL); button.setGravity(Gravity.CENTER); button.setOnClickListener(listener);
        button.setBackgroundResource(primary ? com.fckdatabrokers.android.R.drawable.fdb_primary : com.fckdatabrokers.android.R.drawable.fdb_secondary);
        return button;
    }

    private String value(EditText edit) { return edit.getText() == null ? "" : edit.getText().toString().trim(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private LinearLayout.LayoutParams margin(int l, int t, int r, int b) { LinearLayout.LayoutParams p = matchWrap(); p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p; }
    private LinearLayout.LayoutParams marginWeight(int l, int t, int r, int b, int width, float weight) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width == 0 ? 0 : dp(width), -2, weight); p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p; }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
