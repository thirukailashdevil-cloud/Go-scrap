# GO SCRAP – Complete Real-Device End-to-End QA, Integration Audit & Repair Report

**Audit Date:** 2026-12-12  
**Physical Device:** Motorola Edge 70 Fusion (`motorola edge 70 fusion`, Android `17`, Serial `ZA223HLT6S`, Wireless ADB `adb-ZA223HLT6S-gIsLFT._adb-tls-connect._tcp`)  
**Installed Package:** `com.emergent.scrapifypickup.j88y76.dev` (`versionCode=1`, `versionName=1.0.0-dev`, `minSdk=26`, `targetSdk=36`)  
**Git Branch & Source State:** `main` (`4c86a29` + local backend fixes audited & verified below)

---

## A. Environment Report

| Component | Configured Value / Source State | Observed Live Status | Status |
| :--- | :--- | :--- | :--- |
| **Connected Physical Device** | `adb devices -l`: `motorola_edge_70_fusion` (`product:marvel_gh`, `device:marvel`, `ZA223HLT6S`) | Android `17`, `/data/user/0` `213G` total (`88G` used / `125G` free), Wireless Debugging authorized | **PASS** |
| **Android Default API / Socket URL** | `apps/android/app/build.gradle.kts`: `https://go-scrap.onrender.com/api/v1/` and `https://go-scrap.onrender.com` | Reinstalled clean production-URL debug APK (`PID 15040`), `GET /api/v1/health` → **`200`** | **PASS** |
| **Render Deployed Backend** | `https://go-scrap.onrender.com` | **Running outdated commit `939b914`** (no auto-deploy from GitHub Public Git Repo): `POST /auth/login` with `deviceId` returns `400`; `/auth/send-otp`, `/auth/verify-otp`, `/auth/admin/login`, `/chat/device-tokens` return `404` | **BLOCKED** |
| **Local NestJS + Supabase Test Harness** | Same workspace NestJS (`4c86a29` + QA fixes) on `127.0.0.1:3000` via `adb reverse tcp:3000 tcp:3000` connected directly to Supabase PostgreSQL + real Firebase Admin SDK | Used exclusively for unblocked end-to-end physical-device + Supabase + real FCM validation while Render awaits Manual Deploy | **PASS** *(QA Harness)* |
| **Supabase PostgreSQL & Prisma** | `aws-1-ap-southeast-2.pooler.supabase.com:6543` (`scyqsltjogmpmdqvsnrr`), Prisma `6.19.3` | Local `.env` points to stopped `localhost:5433` (`P1001`); Supabase live DB has all `3` migrations applied (`20261209230323_init`, `20261210141541_add_pickup_started_notification`, `20261211194000_customer_chat_otp_devices`), `26` tables, `38` foreign keys, `41` unique indexes | **PASS** *(Supabase)* |
| **Firebase Cloud Messaging (`go-scarp`)** | Android `google-services.json` (`.dev` package), Backend `FIREBASE_SERVICE_ACCOUNT_PATH` | `FirebaseApp initialization successful` + `Firebase Admin initialized for FCM push notifications`; real pushes delivered to Motorola phone. Release package `com.emergent.scrapifypickup.j88y76` not in `google-services.json` | **PASS** *(Debug)* / **FAIL** *(Release Config)* |
| **Email OTP Provider** | `apps/api/src/auth/email.service.ts` (`SMTP_HOST`/`SMTP_USER`/`SMTP_PASS` or `RESEND_API_KEY`) | Unset in local `.env` and Render; `POST /auth/send-otp` cleanly returns **`503`** | **BLOCKED** |

> **Scope & Honesty Note:** Tests marked **PASS (Local NestJS + Supabase + Real FCM)** executed on the physical Motorola phone via `adb reverse tcp:3000` against the actual workspace NestJS server connected to the live Supabase PostgreSQL database and live Firebase Admin SDK, **before** rebuilding and restoring the default `https://go-scrap.onrender.com` APK onto the phone. Production Render (`https://go-scrap.onrender.com`) remains **BLOCKED** for new auth/OTP/device-token flows until Render Manual Deploy + Email OTP env vars are applied.

---

## B. Three-Portal Test Results

### 1. Customer Portal (`GS-100003` — `Ananya Customer`)

| Test ID | Feature | Expected | Actual | Status | Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **CUST-01** | Fresh Install, Onboarding & Notification Permission | Onboarding displays; `POST_NOTIFICATIONS` granted; Eco Login loads cleanly | `01 / DOORSTEP COLLECTION` rendered; `SKIP` reached Eco Login with `Connected: goscrap-api (ok)` | **PASS** | `qa1_launch.png`, `qa2_login.png` |
| **CUST-02** | Customer Login vs Live Render (`939b914`) | `POST /auth/login` with `deviceId`/`deviceName`/`fcmToken` returns `201` | Render returns `400 Bad Request` (`property deviceId/deviceName/fcmToken should not exist`) | **BLOCKED** | Render probe & prior device QA |
| **CUST-03** | Customer Login on Physical Phone (`4c86a29` + Supabase) | `201 Created`, JWT persisted in DataStore, FCM registered in `user_devices`, Customer Dashboard loads | `POST /auth/login` → `201`, `POST /chat/device-tokens` → `201`, `user_devices` persisted 142-char `fcmToken`, `Hello, Ananya Customer` dashboard loaded | **PASS** *(Local NestJS + Supabase)* | `qa4_cust_dashboard.png`, `USER_DEVICES` DB query |
| **CUST-04** | Invalid Credentials & Non-Existent Login | `401 Unauthorized` without token issuance | `POST /auth/login` wrong password returned `401` | **PASS** | Auth API & security run (`badPass: 401`) |
| **CUST-05** | Email OTP Registration & Verification (`send-otp`/`verify-otp`) | Real 6-digit OTP email delivered; verify marks email verified & issues `GS-xxxxxx` | Render returns `404`; local `4c86a29` returns `503` because `SMTP_*`/`RESEND_API_KEY` are not configured (OTP unit tests pass in Jest) | **BLOCKED** *(Real Email)* / **PASS** *(Unit)* | `OTP_SEND_WITHOUT_SMTP: 503`, `auth.service.spec.ts` |
| **CUST-06** | Create Doorstep Scrap Pickup on Phone (`GS-909525`) | Selects `Paper (₹14/KG)`, submits pickup, persists `pickups`, `pickup_items`, `pickup_status_history`, and Admin `PICKUP_CREATED` notification | `POST /pickups` → `201` (`GS-909525`), `My Pickups (1)`, Supabase rows verified (`status: PENDING`, `2.0 kg`, `₹28`) | **PASS** *(Local NestJS + Supabase)* | `qa6b_cust_pickup_done.png`, `qa7_my_pickups.png`, `PICKUPS_DB` query |
| **CUST-07** | App Restart Session Persistence | Force-stop & relaunch restores Customer Dashboard cleanly | Reopened directly to `Hello, Ananya Customer` without re-login | **PASS** *(Local NestJS + Supabase)* | `qa8_restart_persist.png`, `SESSION_RESTART_PERSISTED=True` |
| **CUST-08** | Customer Profile & Unique GoScrap ID | Displays `GS-100003`, `Copy ID`, `Share ID`, `Switch / Add Account` | Verified `GS-100003`, `Copy ID`, `Share ID`, `1 saved` address | **PASS** *(Local NestJS + Supabase)* | `qa17_profile.png` |
| **CUST-09** | Customer Search (`GS-100004`) & 1-to-1 DM on Phone | Search returns public profile only (no email/phone); sending message persists | Returned `govardhan` (`GS-100004`), omitted private fields; sent `Hi_Govardhan_QA` cleanly | **PASS** *(Local NestJS + Supabase)* | `qa10_found_cust.png`, `qa12_chat_sent.png` |
| **CUST-10** | Customer Completed Pickup Review | After completion, customer submits 5-star review | `POST /pickups/.../review` returned `201` and saved review | **PASS** *(Local NestJS + Supabase)* | `REVIEW_CREATE: 201` |
| **CUST-11** | Customer Logout & Device Token Deactivation | Confirmation dialog clears tokens/Room cache and sets `user_devices.isActive = false` | `DELETE /chat/device-tokens/current` → `200`, `POST /auth/logout` → `201`, DB confirmed `isActive: false` | **PASS** *(Local NestJS + Supabase)* | `CUST_DEVICES_NOW` query & Logcat `pid 9132` |

### 2. Pickup Agent Portal (`GS-100002` — `Karthik Pickup Agent`)

| Test ID | Feature | Expected | Actual | Status | Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **AGNT-01** | Agent Login on Physical Phone | Authenticates `PICKUP_AGENT`, opens `Assigned Pickups` (`Jobs`/`Chat`/`Profile`), registers device | `POST /auth/login` → `201`, `GET /pickups/assigned` → `200`, `POST /chat/device-tokens` → `201`, `Assigned Pickups` loaded | **PASS** *(Local NestJS + Supabase)* | `qa19_agent_dash.png`, Logcat `pid 9132` |
| **AGNT-02** | View Assigned Pickup (`GS-909525`) | Displays `GS-909525`, customer contact/address (`18 Mint Street`), `Chat`, `Photo`, `Verify` | Rendered cleanly on phone matching Supabase record | **PASS** *(Local NestJS + Supabase)* | `qa19_agent_dash.png` |
| **AGNT-03** | Accept & Start Pickup Transitions | `ASSIGNED` → `ACCEPTED` → `IN_PROGRESS` with status history & customer notifications | `PATCH /pickups/.../accept` → `200`, `PATCH /pickups/.../start` → `200`, FCM alerts delivered to Customer | **PASS** *(Local NestJS + Supabase)* | `AGENT_ACCEPT_STATUS: 200`, `AGENT_START_STATUS: 200`, `qa13_fcm_shade.png` |
| **AGNT-04** | Verify Weights & Complete Pickup on Phone | Opens `Verify GS-909525` dialog, updates weight (`2.0 kg`), marks `VERIFIED` then `COMPLETED` | `PATCH .../verify` → `200`, UI switched to `VERIFIED` → `Complete` → `PATCH .../complete` → `200` (`COMPLETED`) | **PASS** *(Local NestJS + Supabase)* | `qa20_agent_verify.png`, `qa21_agent_verified.png`, `qa22_agent_completed.png`, `COMPLETED_PICKUP_DB` |
| **AGNT-05** | Agent Sign Out & Cross-Agent Isolation | Sign out clears Agent device (`isActive: false`); unrelated agent cannot accept (`403`) | DB confirmed Agent `deviceKey` deactivated on logout; `pickups.service.spec.ts` verifies wrong-agent `403` | **PASS** | `FINAL_USER_DEVICES_SNAPSHOT`, `pickups.service.spec.ts` |

### 3. Administrator Portal (`GS-100001` — `GoScrap Admin`)

| Test ID | Feature | Expected | Actual | Status | Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **ADM-01** | Hidden Admin Entry & 5s Logo Gesture | Zero visible Admin quick buttons on Login; 5s hold on `GO SCRAP` opens `Administrator Access` | Visible quick login shows `Customer` & `Agent` only; 5.6s hold opened `RESTRICTED PORTAL` (`Server-Verified Admin Sign-In`) | **PASS** | `qa24b_admin_gate.png` |
| **ADM-02** | Non-Admin Rejection on Admin Login | `customer@goscrap.in` & `agent@goscrap.in` rejected with `403` | Phone displayed `"Administrator privileges are required for this portal"` (`403`); API suite verified `custOnAdmin: 403`, `agentOnAdmin: 403` | **PASS** *(Local NestJS + Supabase)* | `qa25_admin_reject_cust.png`, `LOGINS_AND_RBAC_GATES` |
| **ADM-03** | Admin Auth & Operations Dashboard Counts | `admin@goscrap.in` authenticates (`201`) and displays real DB counts | Loaded `Completed: 1`, `Verified kg: 2.0`, `Customers: 2`, `Active Agents: 1`, `Open Tickets: 0` matching Supabase | **PASS** *(Local NestJS + Supabase)* | `qa26c_admin_dashboard_loaded.png`, Logcat `GET /admin/dashboard <-- 200` |
| **ADM-04** | Admin Assign Pickup to Agent & Audit Log | Admin assigns `GS-909525` → Agent (`ASSIGNED`), persists `ASSIGN_PICKUP_AGENT` audit log, creates pickup conversation | `PATCH /pickups/.../assign` → `200`, `ASSIGN_PICKUP_AGENT` logged in `audit_logs`, pickup chat `066cf4dd-...` created | **PASS** *(Local NestJS + Supabase)* | `ADMIN_ASSIGN_STATUS: 200`, `QA_AUDIT_LOGS` |
| **ADM-05** | Staff Creation `goScrapId` Fix | Staff users created via `/admin/users` receive `goScrapId` & `isEmailVerified: true` | Code fixed in `AdminService.createStaffUser`; verified build & type-check (runtime POST not executed to avoid polluting prod users) | **PASS** *(Code + Build)* / **NOT TESTED** *(Live POST)* | `apps/api/src/admin/admin.service.ts` |

---

## C. Integration Test Results

| Integration Boundary | Expected Behavior | Actual Result | Status |
| :--- | :--- | :--- | :--- |
| **Android ↔ Live Render (`939b914`)** | Health, Auth, OTP, Chat, Pickups aligned | `/health` → `200`; `/auth/login` with `deviceId` → `400`; `/auth/send-otp`, `/auth/admin/login`, `/chat/device-tokens` → `404` | **BLOCKED** *(Render Outdated)* |
| **Android ↔ Local NestJS (`4c86a29+`) ↔ Supabase DB** | Full REST + DataStore + Room persistence | Customer/Agent/Admin logins, pickup lifecycle, review, DM & pickup chat, notifications persisted in Supabase | **PASS** *(QA Harness)* |
| **Auth ↔ JWT & Refresh Rotation** | Short-lived JWT, single-use rotating refresh tokens, logout revocation | `refreshOk: 201`, `replayRejected: 401`, `logoutOk: 201`, `postLogoutRefreshRejected: 401` | **PASS** |
| **OTP ↔ Email Provider** | 6-digit hashed OTP delivered via SMTP/Resend | Returns `503` when `SMTP_*` / `RESEND_API_KEY` absent (no mocked OTP bypass) | **BLOCKED** |
| **Firebase Admin ↔ Android FCM (`go-scarp`)** | Foreground, Background, Killed-process delivery + deep-link + invalid token cleanup | Foreground `Agent assigned to GS-909525`, Background `Pickup GS-909525 accepted`, Killed (`am kill`, empty PID) `Karthik Pickup Agent: Please keep scrap ready for GS-909525` delivered; tapping notification opened exact chat `066cf4dd-...`; stale legacy token auto-deactivated (`isActive: false`) | **PASS** *(Debug Package)* |
| **Database Relationships (`schema.prisma` ↔ Supabase)** | `26` tables, `38` foreign keys, `41` unique indexes, full pickup & chat relations | `statusHistory` verified exact 6-step chain `NULL -> PENDING -> ASSIGNED -> ACCEPTED -> IN_PROGRESS -> VERIFIED -> COMPLETED`; `0` duplicate `user_devices`; post-cleanup `users=4`, `pickups=0`, `convs=0` | **PASS** |

---

## D. Security Report

1. **Verified Passing Security Controls:**
   - **RBAC Matrix (`JwtAuthGuard` + `RolesGuard`):** Unauthenticated/malformed JWT `/auth/me` → `401`. Customer → `/admin/dashboard`, `/pickups/assigned`, `/pickups/:id/assign`, `/auth/admin/login` all → `403`. Agent → `/admin/dashboard`, `/pickups`, `/pickups/my`, `/auth/admin/login` all → `403`.
   - **Data Ownership & Privacy:** Public search (`GET /users/search?goScrapId=GS-100004`) omits email, phone, and password hashes. Unrelated Agent blocked from Customer DM thread (`403`). `/auth/me` and `/admin/users` omit `passwordHash` and `fcmToken`.
   - **JWT Refresh Reuse & Revocation:** Replaying a rotated refresh token returns `401`; refreshing after `/auth/logout` returns `401`.
   - **Token Clearing & Separation on Android:** Sign-out confirmation explicitly calls `DELETE /chat/device-tokens/current`, `POST /auth/logout`, clears Room DAOs (`user`, `pickup`, `conversation`, `message`, `notification`), and clears DataStore session.
   - **Zero Secret Leaks in APK:** Release network config preserves `cleartextTrafficPermitted="false"`; temporary debug `127.0.0.1` cleartext override was removed before final APK rebuild.
2. **Resolved Security/Validation Issues (See Section E):**
   - Fixed `PickupsService.createComplaint` missing `pickupId` existence (`404`) & ownership (`403`) checks.
   - Guarded public Swagger UI (`/api/docs`) in `apps/api/src/main.ts` when `NODE_ENV=production`.
   - Set `goScrapId` + `isEmailVerified: true` in `AdminService.createStaffUser`.
3. **Remaining Low/Medium Hardening Notes:**
   - Static `/uploads/` route and public Supabase bucket `goscrap-uploads` remain unauthenticated if URLs are guessed (recommend signed URLs/auth proxy post-MVP).
   - Release `applicationId` (`com.emergent.scrapifypickup.j88y76`) must be registered in Firebase Console before signing release builds.

---

## E. Failure and Repair Report

| Issue | Root Cause | Affected File(s) | Change Made & Regression Check | Before | After |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Stale error leaked across auth screens on system Back** | Error only cleared inside explicit button handlers, not system Back navigation | [AuthViewModel.kt](file:///c:/Users/tecdo/Downloads/backup/backup/apps/android/app/src/main/java/com/zovial/goscrap/ui/auth/AuthViewModel.kt), [MainActivity.kt](file:///c:/Users/tecdo/Downloads/backup/backup/apps/android/app/src/main/java/com/zovial/goscrap/MainActivity.kt) | Added `clearError()` + `LaunchedEffect(currentRoute)` across `LOGIN`, `REGISTER`, `ADMIN_AUTH` (`4c86a29`) | Error remained visible after Back press (`01_login_eco.png`) | `STALE_ERROR_LEAKED: NO (CLEAN)` verified on phone (`qa_after_system_back.png`) |
| **Complaint linking lacked `pickupId` existence & ownership check** | `PickupsService.createComplaint` wrote `dto.pickupId` directly without verifying record or owner | [pickups.controller.ts](file:///c:/Users/tecdo/Downloads/backup/backup/apps/api/src/pickups/pickups.controller.ts), [pickups.service.ts](file:///c:/Users/tecdo/Downloads/backup/backup/apps/api/src/pickups/pickups.service.ts) | Passed `user.role`, checked `NotFoundException` (`404`) & `ForbiddenException` (`403`); added [pickups.service.spec.ts](file:///c:/Users/tecdo/Downloads/backup/backup/apps/api/src/pickups/pickups.service.spec.ts) (`6` tests) | Foreign `pickupId` failed with `500`/accepted cross-user link | Returns `404` (`bogusComplaint404`) / `403` for non-owner (`22/22` Jest tests pass) |
| **Swagger UI active unconditionally in production** | `SwaggerModule.setup('api/docs', ...)` ran regardless of `NODE_ENV` | [main.ts](file:///c:/Users/tecdo/Downloads/backup/backup/apps/api/src/main.ts) | Gated behind `NODE_ENV !== 'production' || SWAGGER_ENABLED === 'true'` | `/api/docs` exposed in production | Disabled in production unless explicitly enabled |
| **Admin-created staff lacked `goScrapId` & verified flag** | `AdminService.createStaffUser` omitted `goScrapId` and `isEmailVerified` | [admin.service.ts](file:///c:/Users/tecdo/Downloads/backup/backup/apps/api/src/admin/admin.service.ts) | Generated sequential `GS-xxxxxx` & set `isEmailVerified: true` | `goScrapId: null` on new staff | Populated automatically on creation (verified by `nest build`) |
| **Render running `939b914` & missing Email OTP secrets** | Render Public Git repo requires Manual Deploy; `SMTP_*` / `RESEND_API_KEY` unset | External Render Dashboard | **External blocker — requires user action in Render** | `400`/`404` on Render auth endpoints | Awaits user Render Manual Deploy + env vars |

---

## F. Real-Device Evidence

- **Physical Phone Screenshots (`C:/Users/tecdo/.gemini/antigravity/brain/367e4df6-a99e-4623-9a34-af700a8d06be/scratch/qa_run2/`):**
  - Launch & Login: `qa1_launch.png`, `qa2_login.png`
  - Customer Portal: `qa4_cust_dashboard.png`, `qa6b_cust_pickup_done.png`, `qa7_my_pickups.png`, `qa8_restart_persist.png`, `qa10_found_cust.png`, `qa12_chat_sent.png`, `qa17_profile.png`
  - Real FCM Delivery & Deep-Link: `qa13_fcm_shade.png`, `qa15c_notif_visible.png`, `qa16b_chat_loaded.png`
  - Agent Portal: `qa19_agent_dash.png`, `qa20_agent_verify.png`, `qa21_agent_verified.png`, `qa22_agent_completed.png`
  - Admin Portal: `qa24b_admin_gate.png`, `qa25_admin_reject_cust.png`, `qa26c_admin_dashboard_loaded.png`
- **Logcat Evidence:** `PID 2601` / `9132` (QA run) and final `PID 15040` (restored `https://go-scrap.onrender.com` build) confirmed `FirebaseApp initialization successful` and zero fatal crashes.
- **Database Evidence:** Clean restoration after QA (`POST_CLEANUP_USERS: 4`, `POST_CLEANUP_PICKUPS: 0`, `POST_CLEANUP_CONVS: 0`).

---

## G. Final Completion Summary

- **Automated Checks:**
  - Backend: `npx prisma validate` **PASS**; `npm run build` **PASS**; `npm test` **PASS (`5/5` suites, `22/22` tests)**.
  - Android: `.\gradlew.bat :app:assembleDebug` **PASS** (restored default `https://go-scrap.onrender.com/api/v1/` APK installed via `adb install -r` → `Success`); `.\gradlew.bat testDebugUnitTest` → **`NO-SOURCE`** (Android unit/instrumentation tests **NOT IMPLEMENTED**).
- **Functional & Security Verdict:**
  - Across **Customer Portal**, **Agent Portal**, **5s Hidden Admin Portal**, **Full Pickup Lifecycle (`PENDING` → `COMPLETED`)**, **Direct & Pickup Chat**, **JWT Rotation/RBAC/Ownership**, **Supabase PostgreSQL Integrity**, and **Real Foreground/Background/Terminated FCM Push Delivery**, **all executed tests PASSED** against the updated NestJS codebase (`4c86a29` + QA fixes) + Supabase DB + Firebase Admin SDK on the Motorola Edge 70 Fusion.
  - **Remaining External Blockers Before Production Sign-Off:**
    1. **Render Manual Deploy** to deploy latest GitHub commit (`a597e32` / `4c86a29+`) to `https://go-scrap.onrender.com`.
    2. **Configure Real Email OTP Credentials** (`SMTP_*` or `RESEND_API_KEY`) in Render Environment and rerun live registration OTP test.
    3. **Register Release Package (`com.emergent.scrapifypickup.j88y76`) in Firebase Console** prior to release builds.
