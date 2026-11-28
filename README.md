# WABridge – WhatsApp Broadcast Manager

Offline-first native Android app (Kotlin, Jetpack Compose, Material 3, MVVM, Room) for managing contacts and
groups and working through WhatsApp broadcasts with a guided, confirm-every-send queue.

- No WhatsApp Business API / Cloud API, no Firebase, no backend, no subscriptions.
- All data stays on the device (Room database).
- Minimum Android 8.0 (API 26). Compile/target SDK 34.

## Sign in

The app opens on a sign-in screen. User ID: `Rohit`. The password is stored only as a salted SHA-256 hash in
`utils/AuthManager.kt`. To change the password, generate a new hash:

```
python3 -c "import hashlib;print(hashlib.sha256(('WABridge::v1::'+'YOUR_NEW_PASSWORD').encode()).hexdigest())"
```

and replace `PASSWORD_HASH`. This is a local gate against casual access; it cannot stop someone who can modify the
APK, so keep using your phone's screen lock too.

## Build the APK

### Option A: GitHub Actions (no computer needed)
1. Push this project to a GitHub repository (branch `main`).
2. Open **Actions → Build APK**; it runs on every push (or press *Run workflow*).
3. Download `WABridge-debug.apk` from the run's **Artifacts**, or from **Releases → WABridge debug build (latest)**.

### Option B: Android Studio
1. Open the project folder in Android Studio (Koala or newer, JDK 17). Let Gradle sync.
2. **Build → Build APK(s)**, or run `gradle assembleDebug`.
3. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

Install it (allow "install unknown apps" for your file manager/browser).

## Features

- **Dashboard**: stats, quick actions, recent campaigns, settings shortcut.
- **Contacts**: add/edit/delete, search, A–Z / Z–A sort, filter by group, multi-select, live duplicate warning,
  unique international numbers, CSV import/export, optional phone-contacts import (permission asked only when used).
- **Groups**: unlimited groups with icon and colour, many-to-many membership, add/remove/move members.
  Deleting a group never deletes contacts.
- **Broadcast (5 steps)**: Recipients (all / groups / individuals, exclusions, de-duplication) → Message
  (bold/italic/strike, emoji, links, `{name}` `{phone}` `{group}`, preview, templates) → Media (any file type,
  image and document preview) → Preview (save draft) → Send (start now or schedule a reminder).
- **Queue**: current recipient, personalised preview, next/previous, Open WhatsApp, Mark as Sent, Skip, Pause,
  Resume, Stop. After you return from WhatsApp you are asked to confirm; confirming opens the next chat so a whole
  group is quick to work through. Progress is saved and survives app restarts.
- **Templates**: categories, attachments, six defaults.
- **History**: status filters, progress, attachment info, retry skipped/pending, delete.
- **Settings**: WhatsApp / WhatsApp Business choice, default country code, theme, import options,
  database backup and restore, privacy information, about, sign out.

## WhatsApp limitations (by design)

WhatsApp offers no public API for third-party apps to send messages silently, so WABridge never sends by itself:

- Text-only messages open `https://wa.me/<number>?text=<message>` in WhatsApp with the text pre-filled.
  **You press Send.** Then you confirm in WABridge (this is user-confirmed, not verified delivery).
- Attachments use `ACTION_SEND` / `ACTION_SEND_MULTIPLE` with `content://` URIs through a `FileProvider`.
  `wa.me` cannot attach media, and WhatsApp may ask you to pick the chat; the message is copied to the clipboard
  so you can paste it as a caption.
- Scheduling is a reminder notification only (WorkManager). It may be a few minutes late and never sends anything.
- No Accessibility Service or automation is used. Delivery and read status are never claimed.

"Send to everyone in the group" therefore means: every person in the selected group(s) is placed in the queue
and WABridge walks you through them one by one.

## Project structure

```
app/src/main/java/com/nxthub/wabridge/
  data/database/{dao,entities}   Room entities, DAOs, database
  data/repository               Repository
  domain/{model,usecase}         Models, recipient resolver, message personalisation
  presentation/                  dashboard, contacts, groups, broadcast, history, templates, settings, components, theme
  navigation/                    Routes and bottom navigation
  whatsapp/                      WhatsApp launcher (wa.me + share intents)
  work/                          Reminder scheduling (WorkManager)
  utils/                         Phone parsing, CSV, files/backup, auth
```
