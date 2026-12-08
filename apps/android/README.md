# GO SCRAP Native Android Application

Native Kotlin + Jetpack Compose Android client for **GO SCRAP** (*Universal Recycling Solutions* by Zovial Imperium Private Limited), built inside `apps/android/` and integrated with the existing PocketBase backend at `https://zovial.in/hcgi/platform/`.

## Architecture & Stack

- **UI:** Jetpack Compose + Material 3 (`compose-bom:2026.08.00`), Edge-to-Edge (`enableEdgeToEdge` + `WindowInsets.safeDrawing` / `imePadding`), portrait-optimized for high-density phones (verified on Motorola Edge 70 Fusion `1272x2772`, `450dpi`, Android 17 / API 37).
- **Architecture:** MVVM + Repository + `AppContainer` manual DI (`StateFlow` + Coroutines + Navigation Compose).
- **Networking:** Retrofit `2.12.0` + OkHttp `5.5.1` + Kotlinx Serialization (`1.13.0`) + OkHttp SSE (`RealtimeSseClient`) for PocketBase `/api/realtime`.
- **Offline & Persistence:** Room SQLite (`2.8.5` via KSP `2.3.15`), DataStore Preferences (`1.3.0`), WorkManager (`2.12.0`) for queued pickup & message retry with `client_msg_id` deduplication.
- **Media & Push:** Coil 3 (`3.6.3`) + Android Photo Picker (`PickVisualMedia`), Firebase Cloud Messaging client service (`GoScrapFirebaseMessagingService`, server-side credentials remain strictly on PocketBase).

## Application Identity

- **Base `applicationId`:** `com.emergent.scrapifypickup.j88y76` (preserved for future signed Play Store releases).
- **Debug `applicationIdSuffix`:** `.dev` → installs side-by-side as `com.emergent.scrapifypickup.j88y76.dev` so any existing Play Store installation is never overwritten.

## PocketBase Backend Collections & Migrations

Migrations added under `apps/pocketbase/pb_migrations/` (with `pb_data` backup under `apps/pocketbase/.backups/`):
1. `1793400001_extend_users_for_mobile.js` — `phone`, `address`, `city`, `fcm_token` (hidden), `is_online`, `last_seen`, authenticated member lookup rules.
2. `1793400002_create_pickup_requests.js` — owner-scoped doorstep scrap pickup requests (`pending` → `scheduled` → `in_progress` → `completed` / `cancelled`).
3. `1793400003_create_chat_collections.js` — `conversations`, `messages` (unique `(conversation, sender, client_msg_id)`), `user_blocks`, `user_reports`.
4. `1793400004_create_notifications_and_support.js` — `notifications`, `support_tickets`.
5. Hook `apps/pocketbase/pb_hooks/goscrap-messaging.pb.js` — block enforcement, conversation preview/unread updates, pickup/chat notification generation, optional server-side FCM v1 push.

> **Deployment Note:** Deploy `apps/pocketbase/pb_migrations` and `apps/pocketbase/pb_hooks` to the live `zovial.in` PocketBase host to activate `pickup_requests`, `conversations`, `messages`, `notifications`, and `support_tickets` on production (`users` and `/api/realtime` are already live).

## Build & Run on Physical Device (Windows PowerShell)

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd "E:\College project\backup\apps\android"
.\gradlew.bat :app:assembleDebug :app:installDebug --max-workers=2
adb shell am start -W -n com.emergent.scrapifypickup.j88y76.dev/com.zovial.goscrap.MainActivity
```

Debug APK output path: `apps/android/app/build/outputs/apk/debug/app-debug.apk`.
