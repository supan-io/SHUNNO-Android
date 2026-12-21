# SHUNNO Android

Stage 1 Android app for SHUNNO. Native Kotlin app with local chat storage.

The web app in `supan-io/SHUNNO` is not changed by this project.

## What Stage 1 does

- Google login through Supabase in a browser tab. It returns through `shunno://auth-callback`.
- Email login inside the app with a 6-digit code from Supabase Auth OTP. No browser opens.
- Chat through the existing `https://shunno-delta.vercel.app/api/chat` endpoint. One request per message.
- Chats are saved in a local SQLite database on the phone.
- Notebook for plain-text notes inside the app. Notes use the same local SQLite database, newest first, with delete and auto-save. Notes make no network calls and stay on the phone only.
- Video player for local videos. Pick a video with the Android file picker (no storage permission needed), keep a remembered list of picked videos, and play them in the app with Media3 ExoPlayer. The list is stored in the same local SQLite database. Videos stay on the phone only.
- Files browser for one picked folder. Pick a folder with the Android folder picker and the app remembers that access. Browse folders and files, search the current folder, open a file with another app, rename or delete files. No storage permission is needed. Everything stays on the phone.
- No AI keys are in the app. No tracker calls are made. No chat is saved on the server by this app.
- Old chats open offline. New AI replies need internet.

## Download

Get the latest test APK here:

https://github.com/supan-io/SHUNNO-Android/releases/latest/download/shunno.apk

The release APK is a debug build for testing. Allow "install unknown apps" for your browser when Android asks.

## One-time Supabase setup

1. Open your Supabase project dashboard.
2. Go to **Authentication** -> **URL Configuration**.
3. Add this to **Redirect URLs**:
   `shunno://auth-callback`
4. Save.

For email login, also check these settings:

1. Go to **Authentication** -> **Providers** and make sure **Email** is enabled.
2. Go to **Authentication** -> **Email Templates** and open **Magic Link** and **Confirm signup**.
   Add `{{ .Token }}` to the email body, for example: `Your SHUNNO code is {{ .Token }}`.
   Without this, the email has only a link and no 6-digit code.

The existing site URL and Google login setup do not need to change.

## Build

Use JDK 17, Android SDK 34, and Gradle 8.7. Then run:

```bash
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds a debug APK on each push. To publish a new test APK, run the **Build Android APK** workflow manually with a new version value, or push a tag such as `v0.1.1`. The workflow uploads the APK as the release asset `shunno.apk`.

## Signing

Stage 1 releases use the debug signing key for testing. Before public release, create a release keystore and store it in GitHub Secrets. Never commit a keystore or password to this repo.
