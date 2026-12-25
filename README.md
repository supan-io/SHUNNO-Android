# SHUNNO Android

Stage 1 Android app for SHUNNO. Native Kotlin app with local chat storage.

The web app in `supan-io/SHUNNO` is not changed by this project.

## What Stage 1 does

- Google login through Supabase in a browser tab. It returns through `shunno://auth-callback`.
- Email login inside the app with a 6-digit code from Supabase Auth OTP. No browser opens.
- Chat through the existing `https://shunno-delta.vercel.app/api/chat` endpoint. One request per message.
- Chats are saved in a local SQLite database on the phone and synced with the SHUNNO web app for signed-in users. See "Chat sync" below.
- New AI replies appear with a smooth pen-writing animation and a small ink nib at the writing point. See "Handwriting animation" below.
- Notebook for plain-text notes inside the app. Notes use the same local SQLite database, newest first, with delete and auto-save. Notes make no network calls and stay on the phone only.
- Video player for local videos. Pick a video with the Android file picker (no storage permission needed), keep a remembered list of picked videos, and play them in the app with Media3 ExoPlayer. The list is stored in the same local SQLite database. Videos stay on the phone only.
- Files browser for one picked folder. Pick a folder with the Android folder picker and the app remembers that access. Browse folders and files, search the current folder, open a file with another app, rename or delete files. No storage permission is needed. Everything stays on the phone.
- No AI keys are in the app. No tracker calls are made. Signed-in chats are stored in Supabase (`public.shunno_chats`) so the web app and the APK show the same list.
- Old chats open offline. New AI replies need internet.

## Look and feel (0.2.0)

The UI follows the MagicOS 10 "light and translucent" design from Honor: soft gradient background with colour clouds, big rounded glass cards, rounded icon tiles, large pill buttons and toggles, and larger bold titles. SHUNNO brand colours (teal accent, day/night palette) and the SHUNNO star logo are kept. All shapes are vector drawables in `res/drawable`; no binary assets were added.

## Chat sync (0.2.1)

The web app and the APK log in to the same Supabase project (SHUNNO, ref `cxtxlkxbmxpdkzbbpghu`) and share one table: `public.shunno_chats`. The web repo README ("Android sync") and `supabase/chats.sql` describe the table and its row level security rules (each user sees only rows where `user_id = auth.uid()`).

What the APK does:

- Uses the signed-in user's access token with the publishable key on every request. No service role key is in the app.
- Chat id is a UUID shared with the web. The same chat row is updated on the web and on the phone, so no duplicate is made.
- Messages use the web format: `{ "role": "user" | "assistant", "content": "...", "usedSearch"? }`. The web fields `type` and `imageUrl` are not stored by the APK; an image message from the web shows its caption text on the phone.
- SQLite is the offline copy. The chat list shows local chats at once, then merges the server list.
- Pull: `GET /rest/v1/shunno_chats?select=id,title,messages,updated_at&order=updated_at.desc`. New server chats are added to SQLite. Server chats changed on the web (for example a rename) update the local copy when the local copy has no unsent change. Local copies of chats deleted on the web are removed.
- Push: `POST /rest/v1/shunno_chats?on_conflict=id` with `Prefer: resolution=merge-duplicates,return=minimal`. Runs only when a message is saved (send or reply). Old local chats from before 0.2.1 get a UUID and are pushed on the first sync.
- Delete: `DELETE /rest/v1/shunno_chats?id=eq.<id>&user_id=eq.<uid>`. Delete all uses `DELETE /rest/v1/shunno_chats?user_id=eq.<uid>`. A failed server delete is queued in SQLite (`pending_deletes`) and retried on the next sync, so the chat does not come back.
- Sync runs when the chat list opens (and after login) and on send/delete. There is no polling and no sync on each keystroke.
- Errors are quiet. If a server call fails (offline, expired login, server error), the app keeps the local data and the chat UI keeps working. Unsent changes stay marked `pending = 1` and are pushed on the next sync.
- SQLite schema v5 adds `conversations.remote_id`, `conversations.pending` and the `pending_deletes` table. The upgrade is additive; old chats, notes, videos and files are kept.

## Handwriting animation (0.2.2)

When a new AI reply arrives, the chat shows it as if a pen is writing it:

- The reply text is revealed from left to right, line by line, in a deep blue-black ink colour. In night theme the ink is a light blue-white so it stays readable on the dark bubble.
- A small glowing ink nib moves along the writing point, with a slight hand wobble.
- Speed is about 26 to 35 characters per second. Long replies write faster (about 70 characters per second, capped at 9 seconds).
- A tap on the bubble while it is writing shows the full reply at once. When writing ends, the text fades back to the normal bubble colour and stays selectable and copyable as before.
- Only new AI replies animate. User messages, old chats loaded from SQLite, and chats pulled from the web do not animate.
- Cost is low: the full text is laid out once and each frame only clips the draw and adds the nib. There is no bitmap per character, no polling, and the input bar stays free.

The animation lives in `InkRevealTextView.kt` (a `TextView` subclass used only in the AI bubble).

## Download

Get the latest test APK here:

https://github.com/supan-io/SHUNNO-Android/releases/latest/download/shunno.apk

Allow "install unknown apps" for your browser when Android asks.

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

GitHub Actions builds an APK on each push. To publish a new APK, run the **Build Android APK** workflow manually with a new version value, or push a tag such as `v0.1.1`. The workflow uploads the APK as the release asset `shunno.apk`.

## Signing

GitHub Actions can build a signed release APK. If the four secrets below are missing, the workflow builds a debug APK instead so it never fails.

### 1. Make a keystore (one time)

Run this command on your computer with JDK installed. Replace the placeholders with your own values:

```bash
keytool -genkeypair -v -keystore shunno-release.jks -alias shunno -keyalg RSA -keysize 2048 -validity 10000 -storepass CHANGE_THIS_STORE_PASSWORD -keypass CHANGE_THIS_KEY_PASSWORD
```

Keep `shunno-release.jks` safe and keep the passwords safe. Do not commit them to this repo.

### 2. Turn the keystore into one line of base64

```bash
base64 -w 0 shunno-release.jks > shunno-release.jks.b64
```

On macOS use `base64 -i shunno-release.jks -o shunno-release.jks.b64`.

### 3. Add four secrets in GitHub

1. Open the repo on GitHub.
2. Go to **Settings** -> **Secrets and variables** -> **Actions**.
3. Click **New repository secret** and add these four:
   - `KEYSTORE_BASE64`: the full text inside `shunno-release.jks.b64`.
   - `KEYSTORE_PASSWORD`: the store password you used.
   - `KEY_ALIAS`: the alias you used, for example `shunno`.
   - `KEY_PASSWORD`: the key password you used.
4. Save each secret.

The workflow decodes the keystore to a temp file on the runner, builds `assembleRelease`, and publishes the signed APK as `shunno.apk`. No secret is printed in the logs. The workflow file has no keystore or password in it.

### Warning

The APK signature must stay the same for updates. If you change the keystore or any of the four secret values later, Android will refuse to install the new APK over the old one. Users must then uninstall the app and lose all local data: chats, notes, videos, and the saved Files folder.
