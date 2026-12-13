# GoScrap – Complete Implementation Audit and Pending Work Report

**Audit Date:** 2026-12-11  
**Repository:** `c:\Users\tecdo\Downloads\backup\backup` (HEAD `a597e32`)  
**Scope Audited:** Native Android (`apps/android`), NestJS Backend (`apps/api`), PostgreSQL/Prisma (`apps/api/prisma`), Docker (`docker-compose.yml`, `apps/api/Dockerfile`), PocketBase (`apps/pocketbase`), Firebase FCM, and Cloud Config (`render.yaml`). Website and payment features remain excluded.

---

## Classification Legend

- **VERIFIED** – Source code and observed test/runtime checks in this codebase demonstrate correct functionality.
- **IMPLEMENTED_UNVERIFIED** – Source code exists and compiles, but end-to-end runtime/multi-device behaviour has not been verified yet (or latest edits have not been re-verified against a running database/server).
- **PARTIAL** – Only some required behaviour exists or works under specific conditions.
- **MISSING** – Required functionality or automation script does not exist yet.
- **BLOCKED** – Waiting on external credentials, console registration, or third-party setup.

---

## Fresh Verification Baseline (Run During This Audit)

| Check | Command | Observed Result |
| :--- | :--- | :--- |
| Prisma Schema Validation | `npx prisma validate` | **PASS** (`schema.prisma is valid`) |
| NestJS Build | `npm run build` (`nest build`) | **PASS** (0 TypeScript errors) |
| Backend Unit Tests | `npm test` (`jest`) | **PASS** (`4` suites, `16` tests passed: `notifications.service.spec.ts`, `supabase-storage.service.spec.ts`, `users-chat.spec.ts`, `auth.service.spec.ts`) |
| Backend E2E Suite | `npm run test:e2e` | **FAILED** (`PrismaClientInitializationError: Can't reach database server at localhost:5433` — local Docker Postgres daemon is currently stopped; previously passed `1/1` in `GOSCRAP_FCM_VALIDATION_REPORT.md` when local Docker Postgres was running) |
| Android Debug APK | `.\gradlew.bat :app:assembleDebug` | **PASS** (verified on `a597e32`, APK `27,198,157` bytes) |
| Android Automated Tests | `*Test*.kt` search under `apps/android/app/src` | **MISSING** (`0` unit/instrumented test files found) |
| Device Auth UI Smoke | `adb install -r` + `uiautomator dump` on `motorola_edge_70_fusion` | **PASS** for Eco Login UI (no Admin quick button) & 5s logo hold -> `AdminAuthScreen` |

---

## 1. Completed Features (with Source References & Status)

| Feature | Classification | Source References | Evidence / Notes |
| :--- | :--- | :--- | :--- |
| **Core NestJS App, Health & Swagger** | **VERIFIED** | `apps/api/src/main.ts`, `app.module.ts`, `app.controller.ts` | Global prefix `api/v1`, CORS, global `ValidationPipe` (`whitelist`, `transform`, `forbidNonWhitelisted`), `GET /api/v1/health` verified locally and on Render (`200 OK`). |
| **PostgreSQL + Prisma Schema & Non-Destructive Migrations** | **VERIFIED** | `apps/api/prisma/schema.prisma`, `migrations/20261209230323_init`, `20261210141541_add_pickup_started_notification`, `20261211194000_customer_chat_otp_devices`, `prisma/rollbacks/20261211194000_rollback.sql`, `prisma/seed.ts` | Relational models for `users` (`go_scrap_id` sequence `GS-100001+`), `refresh_tokens`, `email_otps`, `user_devices`, `blocked_users`, `user_reports`, `addresses`, `service_areas`, `material_categories`, `materials`, `pricing_rules`, `pickup_slots`, `pickups`, `pickup_items`, `pickup_images`, `pickup_status_history`, `reviews`, `complaints`, `notifications`, `audit_logs`, and `chat_*` tables. `prisma validate` passed; all 3 migrations applied cleanly on Supabase. |
| **JWT Auth, Refresh Token Rotation & Admin Endpoint Isolation** | **VERIFIED** | `apps/api/src/auth/auth.controller.ts`, `auth.service.ts`, `jwt.strategy.ts`, `common/guards/jwt-auth.guard.ts`, `common/guards/roles.guard.ts` | `bcryptjs` hashing, SHA-256 hashed refresh tokens with rotation, `POST /auth/logout`, `POST /auth/logout-all`, and dedicated `POST /auth/admin/login` (rejects `CUSTOMER`/`PICKUP_AGENT` with `403`, verified by Jest unit tests). |
| **Catalog, Pricing Engine & Service Areas** | **VERIFIED** | `apps/api/src/catalog/catalog.controller.ts`, `catalog.service.ts`, `apps/api/prisma/seed.ts` | Public read routes (`categories`, `materials`, `slots`, `service-areas`, `POST /catalog/estimate`) and `@Roles(UserRole.ADMIN)` write routes. Live `/catalog/*` verified on Render (`3` categories, `8` materials, `3` slots, `3` service areas). |
| **Customer Address Book** | **VERIFIED** | `apps/api/src/addresses/addresses.controller.ts`, `addresses.service.ts`, `apps/android/.../AddressesScreen.kt` | JWT-protected CRUD scoped to `user.id` (`GET/POST /addresses`, `PATCH /:id`, `PATCH /:id/default`, `DELETE /:id`). |
| **Pickup Lifecycle & Status History** | **IMPLEMENTED_UNVERIFIED** | `apps/api/src/pickups/pickups.controller.ts`, `pickups.service.ts`, `PickupsScreen.kt`, `AgentScreens.kt`, `AdminScreens.kt` | Strict role decorators and state checks: `createPickup` (`CUSTOMER`), `assignAgent` (`ADMIN`), `agentAccept`/`agentStart`/`agentVerify`/`agentComplete` (`PICKUP_AGENT`), `cancelPickup`, `submitReview`, and `AuditLog` entries. Code verified via previous local E2E pass (`GOSCRAP_FCM_VALIDATION_REPORT.md`), **not yet tested end-to-end across multiple physical phones after recent changes**. |
| **Pluggable File Storage (`local`, `supabase`, `r2`)** | **VERIFIED** | `apps/api/src/storage/storage.interface.ts`, `storage.module.ts`, `local-storage.service.ts`, `supabase-storage.service.ts`, `r2-storage.service.ts` | Replaceable `STORAGE_SERVICE` across 4 logical buckets (`profiles`, `pickup-images`, `waste-images`, `chat-attachments`). Supabase Storage `saveFile`/public read/cleanup verified (`200`), unit tests pass (`2/2`), R2 driver implemented for future VPS/R2 use. |
| **Customer Discovery, Blocking & Reporting** | **IMPLEMENTED_UNVERIFIED** | `apps/api/src/users/users.controller.ts`, `users.service.ts`, `users-chat.spec.ts`, `apps/android/.../NewChatScreen.kt` | Normalizes & validates `GS-xxxxxx`, strips private fields (`email`/`phone`/`passwordHash`), enforces two-way block checks, persists `blocked_users` & `user_reports`. Unit-tested (`users-chat.spec.ts`), **pending live Render redeploy and device test**. |
| **Email OTP Registration & Login** | **IMPLEMENTED_UNVERIFIED** | `apps/api/src/auth/email.service.ts`, `auth.service.ts`, `apps/android/.../AuthScreens.kt`, `AuthViewModel.kt` | 6-digit `crypto.randomInt` OTP, HMAC-SHA256 hash in `email_otps`, 5-min expiry, max 5 attempts, 60s resend cooldown, IP & email rate limits, env-based `nodemailer` / Resend delivery. Unit-tested (`auth.service.spec.ts`), **real email delivery unverified without SMTP credentials on server**. |
| **Socket.IO Real-Time Chat + Room Offline Sync** | **IMPLEMENTED_UNVERIFIED** | `apps/api/src/chat/chat.gateway.ts`, `chat.service.ts`, `chat.controller.ts`, `apps/android/.../SocketIoChatClient.kt`, `ChatRepository.kt`, `Daos.kt`, `ChatInboxScreen.kt`, `ChatDetailScreen.kt`, `SyncWorkers.kt` | JWT Socket.IO handshake, membership guard (`ensureParticipant`), duplicate-free `DIRECT`/`PICKUP_CHAT`/`SUPPORT_CHAT`, cursor pagination (`before`), `clientMsgId` idempotency, `typing_update`, `presence_update`, `message_delivered`, `message_read`, `Room` cache + retry/offline outbox sync. **Single-device UI compiles; live multi-device Socket.IO sync awaits physical testing**. |
| **Firebase Admin & Android FCM Integration** | **PARTIAL** | `apps/api/src/notifications/notifications.service.ts`, `apps/android/.../GoScrapFirebaseMessagingService.kt`, `MainActivity.kt`, `GOSCRAP_FCM_VALIDATION_REPORT.md` | Local single-device FCM was verified earlier (`GOSCRAP_FCM_VALIDATION_REPORT.md`, 6 event types + foreground/background/swipe-terminated). Recently upgraded with `user_devices` multi-device FCM table, `/chat/device-tokens`, and `conversationId` notification deep-linking (`IMPLEMENTED_UNVERIFIED` on live multi-device). |
| **Android Eco Login & Hidden 5s Admin Gesture** | **VERIFIED** *(UI/gesture)* / **IMPLEMENTED_UNVERIFIED** *(live Render login)* | `apps/android/.../AuthScreens.kt`, `AuthRepository.kt`, `MainActivity.kt`, `apps/api/src/auth/auth.controller.ts` | Eco Login UI verified on `motorola_edge_70_fusion` (Admin quick button removed; 5s continuous logo long-press opens `AdminAuthScreen`). Live `/auth/admin/login` awaits Render redeploy (`404` on older Render build). |
| **Account Switching & Cache Isolation** | **IMPLEMENTED_UNVERIFIED** | `apps/android/.../SessionStore.kt`, `AuthRepository.kt`, `ProfileScreens.kt`, `ProfileViewModel.kt` | `ProfileScreen` shows `goScrapId` Copy/Share, Switch/Add Account sheet (requiring OTP login on switch), wipes Room tables (`userDao`, `pickupDao`, `conversationDao`, `messageDao`, `notificationDao`), unregisters current device token (`DELETE /chat/device-tokens/current`), and supports `POST /auth/logout-all`. **Pending multi-account switching test on device**. |

---

## 2. Partially Implemented Features (`PARTIAL`)

1. **Multi-Device Verification & Notification Deep-Linking (`PARTIAL`):**
   - Single-device FCM delivery (`users.fcm_token`) was previously tested locally on 1 phone (`GOSCRAP_FCM_VALIDATION_REPORT.md`).
   - Multi-device `user_devices` delivery and tapping notifications to open `Routes.chatDetail(conversationId)` in `MainActivity.kt` are coded and unit-tested (`notifications.service.spec.ts`), **not yet tested on 2–3 physical devices**.
2. **Release Build & Firebase Package Setup (`PARTIAL`):**
   - `apps/android/app/google-services.json` currently registers **only** `com.emergent.scrapifypickup.j88y76.dev` (debug build). Release `applicationId` (`com.emergent.scrapifypickup.j88y76`) is missing from `google-services.json` and `build.gradle.kts` has no release signing config.
3. **Production Deployment State (`PARTIAL`):**
   - Currently deployed on **Render Free + Supabase Free** (`https://go-scrap.onrender.com`), which is running commit `939b914` while latest backend commits (`64838a1`, `a597e32`) sit on `origin/main` awaiting Render **Manual Deploy**. Hostinger VPS + Nginx + Cloudflare R2 remain unconfigured (`MISSING` / deferred).
4. **WorkManager Background Sync (`PARTIAL`):**
   - `MessageSyncWorker` and `PickupSyncWorker` exist in `apps/android/.../worker/SyncWorkers.kt`, and `MainActivity.kt` triggers `syncPendingMessages()` on `NetworkMonitor.isOnline`, **but `SyncWorkers` are not explicitly scheduled via `WorkManager.enqueueUniquePeriodicWork` in `GoScrapApp.kt` or repositories**, meaning queued retries depend on `MainActivity` remaining active while online.

---

## 3. Not Implemented Features (`MISSING`)

1. **PocketBase-to-PostgreSQL Migration Tooling (`MISSING`):**
   - No export/ETL/verification script exists to migrate records or uploaded files from `apps/pocketbase/pb_data/data.db` (`172,032` bytes) into PostgreSQL (`legacyPbId` / `mustReauth` schema fields exist as unused hooks).
2. **Cancellation & Verification Notification Triggers (`MISSING`):**
   - `PickupsService.cancelPickup` and `PickupsService.agentVerify` (`apps/api/src/pickups/pickups.service.ts`) do not emit `notifications.notifyUser(...)` push alerts when a pickup is cancelled or weights are verified.
3. **Hostinger VPS / Nginx / Automated Backup Infrastructure (`MISSING`):**
   - No Nginx reverse proxy config, systemd/Docker production compose (`apps/api` container + Postgres + TLS certs), automated `pg_dump` cron backup/restore scripts, or monitoring stack exist in the repo.
4. **Automated Android Unit & UI Tests (`MISSING`):**
   - Zero unit tests (`src/test`) or Compose instrumented tests (`src/androidTest`) exist in `apps/android`.
5. **Release Keystore & Signed AAB/APK Config (`MISSING`):**
   - No `signingConfigs` block for release builds in `apps/android/app/build.gradle.kts`.

---

## 4. Bugs and Security Vulnerabilities

1. **[MEDIUM — Security] Unauthenticated File Downloads (`local` & `supabase` Storage):**
   - `apps/api/src/main.ts` (`app.useStaticAssets(uploadDir, { prefix: '/uploads/' })`) and `SupabaseStorageService` (`goscrap-uploads` public bucket) serve uploaded pickup images, waste photos, and chat attachments via static public URLs without validating JWT auth or pickup/conversation membership. Anyone with the URL can download the attachment directly.
2. **[MEDIUM — Auth/Authorization] `complaint` creation does not check `pickupId` ownership:**
   - In `PickupsService.createComplaint` (`apps/api/src/pickups/pickups.service.ts#L568-L578`), if an authenticated customer passes another user's `pickupId`, ownership is not verified before linking `complaint.pickupId`.
3. **[MEDIUM — Security/Ops] Swagger Docs Exposed Unconditionally:**
   - `apps/api/src/main.ts#L31-L38` mounts `/api/docs` regardless of `NODE_ENV === 'production'`. Should be disabled or protected behind auth in production.
4. **[LOW — Reliability] Random `pickupCode` Collision Risk:**
   - `PickupsService.generatePickupCode()` (`Math.floor(100000 + Math.random() * 900000)`) uses `GS-xxxxxx` formatted random codes without uniqueness retry in `createPickup` (whereas `User.goScrapId` uses Postgres sequence `goscrap_user_id_seq` — both also share the `GS-` prefix visually, though in separate tables).
5. **[LOW — Code Hygiene / Config] Legacy Hardcoded Reference in `BuildConfig`:**
   - `apps/android/app/build.gradle.kts#L22` still defines unused `POCKETBASE_BASE_URL = "https://zovial.in/hcgi/platform/"`, and `.env` / Firebase service account files sit on disk locally (properly `.gitignore`d, **never committed**, verified earlier).
6. **[OPERATIONAL BUG — Sync Mismatch] Render Running Outdated Backend Build:**
   - `https://go-scrap.onrender.com` returned `404` on `/api/v1/auth/admin/login` and `/api/v1/auth/send-otp` because Render did not auto-deploy commits `64838a1` / `a597e32`. Current APK calls `/auth/admin/login` and `/auth/send-otp`, which will fail until Render redeploys.
7. **[LOW — Bug] `Message` Clear vs. Pagination Ordering on Offline `Room` Cache:**
   - `ChatDetailScreen.kt` checks `firstVisibleItemIndex == 0` for `onLoadMore()`, and `PickupDao`/`MessageDao` rely on `clearLocalCachedData()` during switch; if a customer has >40 messages and reloads after app restart, `loadMessages()` currently upserts latest `40` messages without pruning stale deleted messages if server-deleted later.

---

## 5. Missing Tests

| Area | Current State | Missing Coverage |
| :--- | :--- | :--- |
| **Backend Auth OTP & Admin Guard E2E** | Unit tests only (`auth.service.spec.ts`) | Supertest E2E against live Postgres for `/auth/send-otp`, `/auth/verify-otp` (expiry, cooldown, rate limit, wrong-attempt lock), `/auth/admin/login` (`403` for customer/agent), and `/auth/logout-all`. |
| **Backend Customer Discovery, Block & Socket.IO E2E** | Unit tests (`users-chat.spec.ts`); Socket.IO tested only manually earlier | Automated WebSocket integration test verifying unauthorized `join_conversation`, typing events, presence updates, duplicate-free `DIRECT` conversations, and blocked messaging `403`. |
| **Backend Existing E2E (`app.e2e-spec.ts`)** | Fails right now (`localhost:5433` down) | Must run with Docker Postgres active (`docker compose up -d`). |
| **Android Unit Tests (`app/src/test`)** | **0 tests** | ViewModel state tests (`AuthViewModel`, `ChatViewModel`, `PickupViewModel`, `ProfileViewModel`), `SessionStore` multi-account separation, and DTO serialization tests. |
| **Android UI / Multi-Device Physical Tests** | Single-device Login UI & legacy local FCM only | Physical phone verification of: Customer registration + OTP, Customer-Agent-Admin booking lifecycle, 2-to-3 phone real-time chat + reconnection after Wi-Fi drop, unauthorized chat isolation, and account switching cache wipe. |

---

## 6. Firebase Configuration Requirements

- **Currently Present (Debug Only):**
  - `apps/android/app/google-services.json` (`project_id: "go-scarp"`, package `com.emergent.scrapifypickup.j88y76.dev`)
  - Local service account JSON `apps/api/go-scarp-firebase-adminsdk-fbsvc-c67f20de0a.json` (gitignored) & Render env `FIREBASE_SERVICE_ACCOUNT_JSON`.
- **Missing / Required for Production & Multi-Device:**
  1. Register **release** package `com.emergent.scrapifypickup.j88y76` in Firebase Console -> Project `go-scarp` -> add its SHA-1 / SHA-256 release keystore fingerprints -> download updated `google-services.json` into `apps/android/app/`.
  2. Set `FIREBASE_SERVICE_ACCOUNT_PATH` (local `.env` if testing FCM locally) or `FIREBASE_SERVICE_ACCOUNT_JSON` (cloud/VPS env).
  3. Re-test multi-device `UserDevice` push delivery (`/chat/device-tokens`) in foreground, background, terminated (swipe), and notification-tap deep-linking (`conversationId`) on physical devices.

---

## 7. PocketBase Migration Requirements

- **Observed PocketBase State:** `apps/pocketbase/pb_data/data.db` (`172,032` bytes), `.backups/pb_data_20261205_2245/`, and migrations `1793386427`–`1793400004` (`users`, `pickup_requests`, chat, notifications, support, `partnership_requests`) exist untouched.
- **Prepared Schema Hooks:** `User.legacyPbId` and `User.mustReauth` exist in `apps/api/prisma/schema.prisma`.
- **Missing Requirements (`MISSING`):**
  1. Keep an immutable cold copy of `apps/pocketbase/pb_data/` before running any export.
  2. Build an idempotent migration script (`apps/api/prisma/migrate-pocketbase.ts` reading `pb_data/data.db` read-only via SQLite) to:
     - Map `users` (`id -> legacyPbId`, preserve emails/roles/names, mark `mustReauth: true` if password hashes are incompatible so migrated users log in via Email OTP, generate `GS-xxxxxx` `goScrapId`).
     - Map `addresses`, `materials`/`pricing`, `pickup_requests -> pickups` + `pickup_items`, `chat_*` collections, and `notifications`/`complaints`.
     - Copy/upload PocketBase `pb_data/storage/` files into `apps/api/uploads` or cloud object storage (`Supabase Storage` / `R2`), updating `avatar_url`, `pickup_images.url`, and `chat_attachments.url`.
  3. Validate row counts, foreign keys, and spot-check migrated accounts before retiring PocketBase.

---

## 8. Production Deployment Requirements

- **Current Cloud Demo (Free Tier — `PARTIAL`):**
  - **Render (`https://go-scrap.onrender.com`):** Needs `SMTP_HOST`, `SMTP_PORT`, `SMTP_SECURE`, `SMTP_USER`, `SMTP_PASS`, `SMTP_FROM` (or `RESEND_API_KEY`) configured in Render **Environment**, followed by **Manual Deploy -> Deploy latest commit (`a597e32`)**.
- **Target VPS / Full Production Checklist (`MISSING`):**
  1. Provision VPS (e.g., Hostinger VPS) with Docker & Docker Compose.
  2. Run production `apps/api` container + managed/containerized PostgreSQL (`16-alpine`) + TLS termination via Nginx with WebSocket Upgrade headers (`proxy_set_header Upgrade $http_upgrade; proxy_set_header Connection "upgrade";` for Socket.IO).
  3. Enforce `NODE_ENV=production`, strong `JWT_ACCESS_SECRET` / `JWT_REFRESH_SECRET`, restricted `CORS` origins, and disable/protect Swagger (`/api/docs`).
  4. Decide attachment access model: signed/authenticated media proxy endpoints vs. public bucket (`R2` / `Supabase`).
  5. Configure automated daily `pg_dump` backups + documented restore drill, log rotation/monitoring, and a signed Android release APK/AAB (`signingConfigs.release` + Play/Firebase release package registration).

---

## 9. Prioritized Pending-Task Checklist

### Priority 1 – Deploy & Complete End-to-End Physical Device Testing (`BLOCKED` / `IMPLEMENTED_UNVERIFIED`)
- [ ] Add `SMTP_*` (or `RESEND_API_KEY`) env vars on Render & trigger **Manual Deploy** (`a597e32`) so `/auth/send-otp`, `/auth/admin/login`, `/users/search`, `/chat/conversations/direct` go live (**BLOCKED on SMTP creds + Render click**).
- [ ] Start local Docker Postgres (`docker compose up -d`) and run `npm run test:e2e`, plus add E2E tests for OTP, Customer-to-Customer DM, and Admin Portal.
- [ ] Test Customer Email OTP registration/login & password login + logout on a physical phone.
- [ ] Test hidden 5s logo hold -> Admin login (`adminLogin`) and agent assignment on a physical phone.
- [ ] Test Pickup Agent login, `accept -> start -> verify weights -> complete` + waste photo upload on a physical phone.
- [ ] Complete the GoScrap pickup milestone end-to-end (Customer creates -> Admin assigns -> Chat -> Agent verifies weight & completes -> Customer submits review).
- [ ] Test 3-device Customer-to-Customer chat (`GS-100001` / `GS-100002` / `GS-100003`) over mobile data/Wi-Fi, persistence across app kill/relaunch, read/delivered receipts, `clientMsgId` deduplication, image attachments, offline reconnection recovery, and account switching isolation.
- [ ] Verify unauthorized user receives `403` when attempting to read or join someone else's booking conversation (`REST` + `Socket.IO`).

### Priority 2 – Firebase Push Notifications & Missing Triggers (`PARTIAL` / `MISSING`)
- [x] Firebase project (`go-scarp`), debug `google-services.json`, `firebase-admin` SDK, and single-device local FCM verified (`GOSCRAP_FCM_VALIDATION_REPORT.md`).
- [ ] Register **release** `applicationId` (`com.emergent.scrapifypickup.j88y76`) in Firebase Console and update `google-services.json`.
- [ ] Re-verify `UserDevice` multi-device push tokens (`/chat/device-tokens`) in foreground, background, closed/recents-swiped state, and notification-tap deep-linking (`conversationId`) across multiple phones.
- [ ] Add push notifications for `PICKUP_CANCELLED` and `PICKUP_VERIFIED` (`PickupsService.cancelPickup`, `agentVerify`).

### Priority 3 – Security Fixes & PocketBase Migration (`MISSING` / `PARTIAL`)
- [ ] Verify `pickupId` ownership in `PickupsService.createComplaint` and disable/protect Swagger `/api/docs` when `NODE_ENV=production`.
- [ ] Schedule `SyncWorkers` (`MessageSyncWorker`, `PickupSyncWorker`) cleanly with WorkManager network constraints.
- [ ] Decide whether attachments require authenticated/signed download URLs instead of public `/uploads/` & public bucket URLs.
- [ ] Export `apps/pocketbase/pb_data/data.db` (`172,032` bytes), keep immutable backup, build & run PocketBase -> PostgreSQL migration + file migration script, and validate record counts.
- [ ] Add Android unit/ViewModel tests (`app/src/test`).

### Priority 4 – Full Production Readiness (`MISSING`)
- [ ] Provision Hostinger VPS with Docker + PostgreSQL + Nginx HTTPS/WSS reverse proxy.
- [ ] Migrate storage to Cloudflare R2 (or production S3/Supabase) and configure production secrets.
- [ ] Automate PostgreSQL backups & test restore (`prisma/rollbacks/20261211194000_rollback.sql` + `pg_dump`).
- [ ] Add production monitoring/alerting and configure Android release keystore to build signed APK/AAB.

---

## 10. Exact Commands to Run & Verify the Application

### A. Start Local Postgres + Backend (`apps/api`)
```powershell
cd c:\Users\tecdo\Downloads\backup\backup
docker compose up -d postgres

cd apps\api
npx prisma validate
npx prisma migrate deploy
npx prisma db seed
npm run build
npm test
npm run test:e2e
npm run start:dev
```

### B. Verify Live Render Backend (`https://go-scrap.onrender.com`)
```powershell
Invoke-RestMethod "https://go-scrap.onrender.com/api/v1/health"
Invoke-RestMethod "https://go-scrap.onrender.com/api/v1/catalog/materials"
```

### C. Build & Install Android App (`apps/android`)
```powershell
cd c:\Users\tecdo\Downloads\backup\backup\apps\android
.\gradlew.bat :app:assembleDebug :app:installDebug
# Optional override for local Wi-Fi backend instead of Render:
# .\gradlew.bat :app:assembleDebug :app:installDebug "-PGOSCRAP_API_URL=http://192.168.1.7:3000/api/v1/" "-PGOSCRAP_SOCKET_URL=http://192.168.1.7:3000"
```

*(Report complete. No application source code, PocketBase data, or production deployment was modified during this audit. Awaiting your approval before implementing Priority 1–3 fixes or running migration scripts.)*
