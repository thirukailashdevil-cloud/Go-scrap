# GoScrap – FCM Notification System Validation Report

**Date:** 2026-12-10  
**Scope:** Native Android (`apps/android`) + NestJS Backend (`apps/api`) + PostgreSQL (`goscrap-postgres`)  
**Physical Test Device:** Motorola Edge 70 Fusion (`Android 17`, `adb-ZA223HLT6S-gIsLFT._adb-tls-connect._tcp`)  
**Backend Host:** `http://192.168.1.7:3000/api/v1/` (NestJS + `firebase-admin` `13.5.0`)

---

## Executive Summary

End-to-end audit and live physical-device testing of Firebase Cloud Messaging (FCM) were completed across **Customer**, **Pickup Agent**, and **Admin** roles. During the audit, four concrete notification/token gaps were identified and fixed:

1. **Missing `PICKUP_STARTED` trigger:** Added `NotificationType.PICKUP_STARTED` to Prisma schema (migration `20261210141541_add_pickup_started_notification`) and `PickupsService.agentStart`, plus Admin alert on `PickupsService.createComplaint`.
2. **Logout & account-switch token leakage:** Updated `AuthService.logout` to clear `users.fcm_token = null` and `AuthService.updateFcmToken` to deduplicate the device token across other accounts; updated `AuthRepository.logout` on Android to clear active tray notifications (`NotificationManagerCompat.cancelAll()`).
3. **Invalid/expired FCM token cleanup:** Updated `NotificationsService.notifyUser` to clear `users.fcm_token` on `messaging/registration-token-not-registered`, `messaging/invalid-registration-token`, `messaging/mismatched-credential`, and `messaging/invalid-argument` (malformed registration token).
4. **Android 13+ background/terminated channel routing & preference check:** Added `android.notification.channelId = "goscrap_updates"` to FCM payloads, `com.google.firebase.messaging.default_notification_channel_id` metadata to `AndroidManifest.xml`, and `notificationsEnabled` check in `GoScrapFirebaseMessagingService.onMessageReceived`.

---

## Fixes Applied During Validation

| File | Change |
|---|---|
| `apps/api/prisma/schema.prisma` | Added `PICKUP_STARTED` to `enum NotificationType` (migration `20261210141541_add_pickup_started_notification`). |
| `apps/api/src/notifications/notifications.service.ts` | Reuses existing `firebase-admin` app if initialized; sets `android.priority = 'high'` + `channelId = 'goscrap_updates'`; includes `type`, `title`, `body` in `data`; clears `fcm_token` on invalid/unregistered/malformed token errors; skips inactive users. |
| `apps/api/src/auth/auth.service.ts` | `logout()` clears `fcmToken: null`; `updateFcmToken()` clears the same token from any other user row before binding to the active user. |
| `apps/api/src/pickups/pickups.service.ts` | `agentStart()` emits `PICKUP_STARTED` to customer; `createComplaint()` emits `COMPLAINT_UPDATED` to active admins. |
| `apps/api/src/notifications/notifications.service.spec.ts` | Added 5 unit tests covering FCM disabled, missing key file, `registration-token-not-registered`, `invalid-argument`, and per-user query scoping. |
| `apps/api/test/app.e2e-spec.ts` | Extended E2E assertions for `PICKUP_STARTED`, `CHAT_MESSAGE`, `COMPLAINT_UPDATED`, FCM token registration/deduplication/logout, and non-exposure of `fcmToken`/`passwordHash`. |
| `apps/android/app/src/main/AndroidManifest.xml` | Added `com.google.firebase.messaging.default_notification_channel_id` = `goscrap_updates`. |
| `apps/android/app/src/main/java/com/zovial/goscrap/notifications/GoScrapFirebaseMessagingService.kt` | Respects `sessionStore.current().notificationsEnabled` and `isLoggedIn` for foreground delivery. |
| `apps/android/app/src/main/java/com/zovial/goscrap/data/repository/AuthRepository.kt` | Calls `NotificationManagerCompat.from(context).cancelAll()` on logout. |

---

## 1. Automated Tests & Build Validation

### Backend Tests (`apps/api`)
- **Build (`npm run build`):** Passed (0 errors).
- **Unit Tests (`npm test`):** `PASS src/notifications/notifications.service.spec.ts` — **5 passed, 5 total**:
  - Gracefully disables FCM when `FIREBASE_SERVICE_ACCOUNT_PATH` is empty.
  - Gracefully handles missing service account file without throwing.
  - Clears `fcm_token` on `messaging/registration-token-not-registered`.
  - Clears `fcm_token` on `messaging/invalid-argument` (malformed token).
  - Scopes `listForUser` and `markRead` strictly to the authenticated `userId`.
- **E2E Tests (`npm run test:e2e`):** `PASS test/app.e2e-spec.ts` — **1 passed, 1 total** (`2919 ms` test duration), verifying registration, refresh rotation, pickup booking, image upload, Admin assignment, Agent accept/start/verify/complete, review, chat persistence, complaint creation/resolution, notification generation, FCM token endpoints, and response sanitization.

### Android Build Validation (`apps/android`)
- **`.\gradlew.bat :app:assembleDebug :app:installDebug --max-workers=2`:** `BUILD SUCCESSFUL in 4m 18s` (`41 actionable tasks: 10 executed, 31 up-to-date`), `:app:processDebugGoogleServices` executed cleanly, APK installed on `motorola edge 70 fusion - 17`.

---

## 2. Database & Credential Inspection

### PostgreSQL `notifications` Counts (Observed after tests)
| `type` | Count |
|---|---|
| `CHAT_MESSAGE` | 14 |
| `AGENT_ASSIGNED` | 12 |
| `COMPLAINT_UPDATED` | 7 |
| `PICKUP_CREATED` | 7 |
| `PICKUP_ACCEPTED` | 5 |
| `PICKUP_COMPLETED` | 5 |
| `PICKUP_STARTED` | 4 |

### PostgreSQL `users.fcm_token` State (Observed across account switches)
- After Customer logout: `customer@goscrap.in` `fcm_token` = `NULL`.
- After Agent sign-in on phone: `agent@goscrap.in` `fcm_token` = `f6SRwJtUTMeOZ8RCsZ...`, `customer@goscrap.in` = `NULL`.
- After Agent logout & Admin sign-in on phone: `admin@goscrap.in` `fcm_token` = `f6SRwJtUTMeOZ8RCsZUC...`, `agent@goscrap.in` = `NULL`, `customer@goscrap.in` = `NULL`.
- After live invalid-token test (`invalid-fcm-token-live-test` on `customer@goscrap.in`): server logged `code=messaging/invalid-argument` -> `Cleared invalid FCM token for user d09b3d97-5e23-4771-bb81-2bd10d57ba27`, and `customer@goscrap.in` `fcm_token` reverted to `NULL`.

### Credentials & Security Verification
- `git status --ignored -s` confirmed ignored status (`!!`) for:
  - `apps/android/app/google-services.json`
  - `apps/api/.env`
  - `apps/api/go-scarp-firebase-adminsdk-fbsvc-c67f20de0a.json`
- Verified `.gitignore` ignores `apps/api/*service-account*.json`, `apps/api/*firebase-adminsdk*.json`, `apps/**/.env`, and `google-services.json`.
- Verified live `/api/v1/auth/me` and `/api/v1/admin/users` responses never return `fcmToken` or `passwordHash`; server logs never print token values or private key fields.

---

## 3. Source-Code Verification vs. Live Physical Device Results

| Requirement | Source-Code Verification | Actual Device Test Result (Motorola Edge 70 Fusion) |
|---|---|---|
| **1. Firebase Admin SDK init & error handling** | `NotificationsService.onModuleInit` checks empty path, missing file, existing `admin.apps`, and catches init errors. Unit tests passed. | NestJS started with `Firebase Admin initialized for FCM push notifications.` and delivered live pushes to device. |
| **2. Android FCM token generation, upload & account association** | `MainActivity.kt` calls `FirebaseMessaging.getInstance().token` on login; `GoScrapFirebaseMessagingService.onNewToken` uploads via `AuthRepository.updateFcmToken`. | Verified 142-char token (`f6SRwJtUTMeOZ8RCsZUC...`) persisted in PostgreSQL on sign-in for Customer, Agent, and Admin. |
| **3. Delivery for Customer, Pickup Agent & Admin** | Triggers present in `PickupsService` and `ChatService` for all 3 roles. | **Customer:** `GS-285727` & `TKT-810100` delivered.<br>**Pickup Agent:** `Assigned pickup GS-722572` delivered.<br>**Admin:** `New pickup request GS-394721` & `New support ticket TKT-686100` delivered. |
| **4a. Foreground delivery** | `GoScrapFirebaseMessagingService.onMessageReceived` calls `showLocalNotification`. | Delivered `[FG] Agent chat message test` + all 5 pickup/complaint alerts while `MainActivity` was active. |
| **4b. Background delivery** | Payload includes `notification` + `android.notification.channelId = goscrap_updates` + manifest default channel. | Home key pressed (`keyevent 3`); `[BG] Background FCM push test` delivered to `goscrap_updates`. |
| **4c. Terminated delivery** | Same OS-managed `notification` payload + high priority. | Swiped app from Recents (`pidof` empty): `[SWIPE_TERM] Terminated after swipe test` **delivered**.<br>*(Note: after `am force-stop`, Android OS sets `stopped=true` and blocks FCM until manual relaunch.)* |
| **5. Event triggers (Chat, Assign, Accept, Start, Complete, Complaint)** | `CHAT_MESSAGE`, `AGENT_ASSIGNED`, `PICKUP_ACCEPTED`, `PICKUP_STARTED` (fixed), `PICKUP_COMPLETED`, `COMPLAINT_UPDATED`. | All 6 event types verified via `adb shell dumpsys notification --noredact` on device. |
| **6. Channel, permissions & Android 13+ behavior** | `POST_NOTIFICATIONS` declared in manifest & requested at runtime in `MainActivity.kt`; `GoScrapFirebaseMessagingService.ensureChannel` creates `goscrap_updates` (`IMPORTANCE_HIGH`). | Verified `NotificationChannel{mId='goscrap_updates', mName=GO SCRAP Updates, mImportance=4}` in `dumpsys notification`; `importance=DEFAULT` enabled for `com.emergent.scrapifypickup.j88y76.dev`. |
| **7. Invalid / expired token handling** | `NotificationsService.notifyUser` clears `fcmToken` on `registration-token-not-registered`, `invalid-registration-token`, `mismatched-credential`, and `invalid-argument`. | Verified live with `invalid-fcm-token-live-test`: Firebase rejected with `messaging/invalid-argument`, backend cleared token to `NULL` in PostgreSQL. |
| **8. Authorization isolation** | `NotificationsController` uses `JwtAuthGuard` + `@CurrentUser()`; `NotificationsService` filters by `userId`. | Verified live: Customer and Admin `GET /api/v1/notifications` returned only records matching each account's own UUID. |
| **9. Logout & account switching** | `AuthService.logout` clears `fcmToken`; `updateFcmToken` removes token from other users; Android cancels notifications on logout. | Verified live: Customer logout cleared DB token & device tray; Agent login bound token to Agent; `[ISOLATION_TEST]` to logged-out Customer did **not** push to Agent's phone. |
| **10. Credentials excluded from Git & unexposed** | `.gitignore` rules verified; DTO/Prisma selects omit `fcmToken` & `passwordHash`. | `git status --ignored -s` showed all 3 sensitive files ignored; `/auth/me` & logs leaked no credentials. |

---

## 4. Final Classification

### VERIFIED
- Firebase Admin SDK initialization (`go-scarp-firebase-adminsdk-fbsvc-c67f20de0a.json`) and graceful fallback (`notifications.service.spec.ts`).
- Android FCM token registration on sign-in (`MainActivity.kt` → `PATCH /api/v1/auth/me/fcm-token` → `users.fcm_token`).
- Live physical-device notification delivery across **Customer**, **Pickup Agent**, and **Admin** roles.
- Live physical-device delivery in **Foreground**, **Background**, and **Terminated (Recents swipe)** states.
- All 6 required notification events: **New chat messages**, **Pickup assignment**, **Pickup acceptance**, **Pickup started**, **Pickup completed**, and **Complaint updates**.
- Android 13+ `POST_NOTIFICATIONS` permission flow and `goscrap_updates` (`IMPORTANCE_HIGH`) notification channel configuration (`dumpsys notification`).
- Invalid/malformed FCM token automatic cleanup (`messaging/registration-token-not-registered` in unit tests; `messaging/invalid-argument` in unit tests and live Firebase test).
- Per-account notification authorization isolation (`GET /api/v1/notifications` and `markRead`).
- Logout cleanup and Customer → Pickup Agent → Admin account-switching isolation on the same physical phone (verified in PostgreSQL and `dumpsys notification`).
- Exclusion of `google-services.json`, `.env`, and Firebase Admin private key from Git, API responses, and logs.
- Backend unit tests (`5/5`), backend E2E test (`1/1`), and Android debug build + install (`BUILD SUCCESSFUL`).

### IMPLEMENTED_NOT_DEVICE_TESTED
- `GoScrapFirebaseMessagingService.onNewToken` background token-rotation callback (verified in source code; spontaneous Firebase instance token rotation was not triggered on-device).
- Settings `notificationsEnabled` toggle suppressing foreground local notifications in `GoScrapFirebaseMessagingService.onMessageReceived` (implemented in source code; not toggled off and re-tested on-device).
- Release build (`assembleRelease` / R8 minification) FCM behavior.

### PARTIAL
- **Terminated state after `am force-stop`:** Normal user termination by swiping from Recents (`pidof` empty) delivered FCM pushes (`VERIFIED`), whereas `adb shell am force-stop` places the app in Android's `stopped=true` state where Android OS blocks broadcasts/FCM until the user manually opens the app.
- **`notificationsEnabled` toggle scope:** Suppresses foreground notifications rendered by `GoScrapFirebaseMessagingService.onMessageReceived`, whereas background/terminated `notification`-block pushes are displayed directly by Android OS unless OS-level app notifications are turned off or `fcm_token` is cleared.

### MISSING
- **Cancellation & Verification triggers:** `PickupsService.cancelPickup` and `PickupsService.agentVerify` update pickup status/history in PostgreSQL without sending push notifications (`PICKUP_CANCELLED` / `PICKUP_VERIFIED`).
- **Notification tap deep-linking:** Tapping a notification opens `MainActivity` but does not parse `data` extras (`pickupId`, `conversationId`, `complaintId`) to navigate directly to the target screen.
- **Release app entry in `google-services.json`:** Only the debug package `com.emergent.scrapifypickup.j88y76.dev` is currently registered in `apps/android/app/google-services.json`; `com.emergent.scrapifypickup.j88y76` should be added in Firebase Console before building a release APK.

### BLOCKED
- **None** for local development validation. (Release/Play Store FCM testing is deferred until release signing and registering `com.emergent.scrapifypickup.j88y76` in Firebase Console.)
