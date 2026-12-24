# SHUNNO Android

Stage 1 Android app for SHUNNO. Native Kotlin app with local chat storage.

The web app in `supan-io/SHUNNO` is not changed by this project.

## What Stage 1 does

- Google login through Supabase in a browser tab. It returns through `shunno://auth-callback`.
- Email login inside the app with a 6-digit code from Supabase Auth OTP. No browser opens.
- Chat through the existing `https://shunno-delta.vercel.app/api/chat` endpoint. One request per message.
- Chats are saved in a local SQLite database on the phone. See "Browser chat history" below for web sync.
- Notebook for plain-text notes inside the app. Notes use the same local SQLite database, newest first, with delete and auto-save. Notes make no network calls and stay on the phone only.
- Video player for local videos. Pick a video with the Android file picker (no storage permission needed), keep a remembered list of picked videos, and play them in the app with Media3 ExoPlayer. The list is stored in the same local SQLite database. Videos stay on the phone only.
- Files browser for one picked folder. Pick a folder with the Android folder picker and the app remembers that access. Browse folders and files, search the current folder, open a file with another app, rename or delete files. No storage permission is needed. Everything stays on the phone.
- No AI keys are in the app. No tracker calls are made. No chat is saved on the server by this app.
- Old chats open offline. New AI replies need internet.

## Look and feel (0.2.0)

The UI follows the MagicOS 10 "light and translucent" design from Honor: soft gradient background with colour clouds, big rounded glass cards, rounded icon tiles, large pill buttons and toggles, and larger bold titles. SHUNNO brand colours (teal accent, day/night palette) and the SHUNNO star logo are kept. All shapes are vector drawables in `res/drawable`; no binary assets were added.

## Browser chat history

The web app at https://shunno-delta.vercel.app does **not** keep chats in Supabase. Checked in `supan-io/SHUNNO` (main, and the live `script.js` is the same file):

- `storage.js` saves every chat in the browser's own IndexedDB (`SHUNNO_LOCAL_DB`, store `chats`). Fields: `id`, `title`, `messages`, `updatedAt`.
- `auth.js` uses Supabase only for login (Google and email code). It stores no chats.
- `api/chat.js` only sends one message to the AI and returns a reply. It does not save anything.
- There is no `supabase.from(...)` call for chats anywhere in the web repo.

So browser chats live only inside that browser on that device. The APK cannot read them, and APK chats cannot show on the web. No sync code was added to the APK, because there is no shared server storage to read or write yet.

To make sync work, the web app must store each user's chats in Supabase first:

1. Create one table in the Supabase project (SQL editor):

```sql
create table public.chats (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null default 'New Chat',
  messages jsonb not null default '[]'::jsonb,
  updated_at timestamptz not null default now()
);
alter table public.chats enable row level security;
create policy "own chats" on public.chats
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);
```

2. Change `storage.js` in the web app so `saveLocalChat`, `getLocalChats`, `getLocalChat` and `deleteLocalChat` write to and read from this table with the signed-in user's Supabase session (`window.shunnoSupabase`). Use the same chat shape (`id`, `title`, `messages`, `updatedAt`) so the current `script.js` keeps working. Keep IndexedDB only as an offline cache.
3. After that, the APK can use the same table with the same user token and the same publishable key: pull the user's chats on login and push local changes. No extra table or per-device copy is needed.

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
