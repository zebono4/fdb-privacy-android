# FDB Privacy Android app

This folder contains an Android Studio app around the upstream `f*ck_data_brokers` Python engine. The engine and its reviewed broker/law data are copied into `app/src/main/python/fuck_data_brokers`; the app calls it through `android_api.py` and stores its state in Android app-private storage.

## Standalone install

`FDB-Privacy.apk` is self-contained. Install it directly on an Android phone; the phone does not need Python, Termux, Android Studio, the original repository, or a local server. Internet access is used only for live broker refreshes, encrypted mail, form checks, and the password-leak lookup.

## Build

1. Install Android Studio and the Android SDK platform 35.
2. Install Python 3.12 and make sure `python` is on the build machine's PATH. Chaquopy uses the same Python major/minor version configured in `app/build.gradle`.
3. Open this `data-brokers-android` folder in Android Studio and let Gradle sync.
4. Run the `app` configuration on an arm64 phone or an x86_64 emulator, or build `:app:assembleDebug`.

The first build downloads the Android Gradle and Chaquopy plugins. The APK includes the Python runtime, so it is larger than a normal Java-only app.

## Mobile workflows

- Set up the minimum personal details and jurisdiction.
- Refresh/search the bundled and public broker list.
- Draft letters and form sheets with the upstream legal templates.
- Review, copy, hand off to the phone's mail app, and mark requests sent/submitted.
- Paste replies for the upstream classifier to interpret and answer.
- Check forms, chase overdue requests, toggle app/work-contact policies, and check a password against Have I Been Pwned's k-anonymity endpoint.
- Run a safe routine which refreshes the list, drafts the next batch and prepares reminders without sending anything.
- Optionally configure encrypted SMTP/IMAP. The UI does not save a mail password; manual mail-app handoff remains the default.

## Optional automatic sending

Open More -> Automatic sending to opt in. Enter an SMTP app password, choose a run interval and a per-run limit, then enable it. The password is encrypted with Android Keystore. Android runs the job only when network access is available; each run refreshes the list, prepares safe email drafts and sends queued email letters. It does not submit web forms, solve CAPTCHAs, click broker links or send identity documents. Disable the option to cancel the schedule and erase the saved password.

The app intentionally keeps CAPTCHA, identity documents, link-clicking and final send/submission decisions in the user's hands. It is not legal advice.

## Upstream source

The Python package, data files and tests are from https://github.com/gary23w/f-ck_data_brokers and remain under its MIT license. Review `policy.md` before using the tool.
