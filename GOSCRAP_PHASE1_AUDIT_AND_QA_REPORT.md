# GoScrap – Phase 1: Backend Audit, Non-OTP Registration, Admin Setup & Chat QA Report

**Date:** 2026-12-14  
**Scope:** Backend stabilization (`REGISTRATION_OTP_REQUIRED=false`), interactive initial Admin CLI (`npm run admin:create`), approval-gated Agent onboarding, Admin KPIs, Socket.IO & RBAC security, and Customer-to-Customer real-time chat testing on physical Android (`motorola_edge_70_fusion`, Android 17, `ZA223HLT6S`).  

---

## 1. Backend Audit & Bugs Identified

1. **Non-OTP Registration Blocked in `AuthService` & `AgentRegistrationService`:**
   - `AuthService.register()` previously delegated exclusively to `sendOtp()`, failing with `503` without an email provider and blocking Customer registration without OTP.
   - `AuthService.login()` rejected all users with `isEmailVerified === false`, which blocked non-OTP Phase 1 customers whose verification state must honestly stay `false`.
   - `AgentRegistrationService.verifyEmailOwnership()` and `approveRequest()` unconditionally blocked submissions and Admin approvals when `emailVerified === false`.
2. **Missing Interactive Initial Admin Setup CLI (`npm run admin:create`):**
   - Only `bootstrap:admin` (non-interactive `.env` script) existed; there was no interactive terminal script prompting safely with masked password input and duplicate-Admin protection.
3. **Admin Dashboard KPIs & Staff GoScrap ID Generation (`AdminService`):**
   - `getDashboard()` lacked `approvedAgentRequests` and `rejectedAgentRequests` counts; `listUsers()` omitted `goScrapId` and `isEmailVerified`; `createStaffUser()` used manual `MAX(GS-)` scanning instead of PostgreSQL sequence generation (`goscrap_user_id_seq`).
4. **Socket.IO Deactivated-User & Unhandled-Exception Gap (`ChatGateway`):**
   - `handleConnection()` checked JWT signature without checking `user.isActive` in PostgreSQL, and `@SubscribeMessage` handlers did not wrap authorization rejections into clean `{ ok: false, error }` responses.

---

## 2. Bugs Fixed & Architecture Preserved

- **Feature Flag `REGISTRATION_OTP_REQUIRED=false` (`GET /api/v1/auth/config`):**
  - Added to `apps/api/.env`, `apps/api/.env.example`, and `render.yaml` (`AuthController.getAuthConfig()` + `AuthService.register()` + `AuthService.login()`).
  - Phase 1 creates active `CUSTOMER` accounts directly with truthful **`isEmailVerified: false`** and zero `email_otps` rows, while preserving full Email OTP support (`REGISTRATION_OTP_REQUIRED=true`) for Phase 2.
- **Approval-Gated Agent Onboarding Without OTP (`AgentRegistrationService`):**
  - `POST /api/v1/agent-registration/request` creates `PENDING` `AgentRegistrationRequest` with truthful **`emailVerified: false`**, notifies Admin (DB + FCM + Socket.IO), creates **zero** `User` rows before Admin approval, and allows Admin `approveRequest()` / `rejectRequest()` cleanly.
- **Interactive Initial Admin CLI (`apps/api/prisma/admin-create.ts`, `"admin:create"` in `package.json`):**
  - Prompts for username, email, full name, and masked TTY password, verifies no `ADMIN` already exists, hashes password with bcrypt, and never logs plaintext credentials.
- **Admin KPIs, Health Checks & Sequence IDs (`app.controller.ts`, `admin.service.ts`, `ApiDtos.kt`, `AdminScreens.kt`):**
  - Added `/api/v1/health/live` and `/api/v1/health/ready` (`SELECT 1` Supabase database readiness check) while keeping `/api/v1/health`.
  - Added `totalPickups`, `approvedAgentRequests`, and `rejectedAgentRequests` to `getDashboard()` + `AdminDashboardDto`/`AdminDashboardScreen` KPI cards (`Total Pickups`, `Pending Req`, `Approved Req`, `Rejected Req`), added `goScrapId` & `isEmailVerified` to `listUsers()`, and removed manual `MAX(GS-)` scanning in `createStaffUser()` in favor of PostgreSQL sequence assignment.
- **ChatGateway Hardening (`chat.gateway.ts`):**
  - Verified `user.isActive` on WebSocket handshake (`handleConnection`) and wrapped Socket.IO room/message handlers cleanly in `try/catch`.
- **Android Phase 1 Support (`AuthRepository.kt`, `GoScrapApi.kt`, `AuthViewModel.kt`, `AuthScreens.kt`, `MainActivity.kt`):**
  - Reads `/auth/config`; renders **`CREATE CUSTOMER ACCOUNT`** / **`SUBMIT AGENT APPLICATION`** when `registrationOtpRequired == false` and auto-switches to OTP UI when enabled.

---

## 3. Feature & Test Matrix

| # | Area / Test Case | Status | Observed Evidence |
| --- | --- | --- | --- |
| 1 | Backend Prisma schema, `nest build` & Jest unit tests | **COMPLETED AND VERIFIED** | `npx prisma validate` valid; `nest build` exit `0`; Jest: **8 passed / 8** suites, **38 passed / 38** tests |
| 2 | Database integration & cleanup (Supabase PostgreSQL) | **COMPLETED AND VERIFIED** | Customer, Agent requests, chats, messages, reads persisted cleanly; post-QA cleanup verified `4` baseline users, `0` pickups/convs/requests |
| 3 | Customer registration without OTP on physical Android device | **COMPLETED AND VERIFIED** | Phone (`ZA223HLT6S`) `CREATE CUSTOMER ACCOUNT` logged directly into Customer Home (`GS-100006`); DB confirmed `isEmailVerified: false`, `0` OTP rows |
| 4 | Duplicate email prevention & Customer login/logout/restart persistence | **COMPLETED AND VERIFIED** | Duplicate returned `409`; immediate login `201`; bad password `401`; session persisted across `am force-stop`; profile `PATCH /auth/me` `200`; refresh `201` |
| 5 | Interactive initial Admin CLI (`npm run admin:create`) | **COMPLETED AND VERIFIED** | Verified existing `ADMIN` (`Nithu`, `GS-100001`) detected and duplicate Admin creation blocked cleanly |
| 6 | Pickup Agent registration without OTP + Admin Approval & Rejection | **COMPLETED AND VERIFIED** | `PENDING` request (`emailVerified: false`, zero `User` rows, pre-approval `403`); Admin approve created `GS-100008` (`PICKUP_AGENT`, `/pickups/assigned` `200`); reject blocked login (`403`); Admin KPIs updated |
| 7 | Authorization & JWT / Socket.IO Security Matrix | **COMPLETED AND VERIFIED** | Invalid JWT `401`; expired JWT `401`; invalid refresh `401`; Customer -> `/admin/dashboard` `403` & `/pickups/assigned` `403`; public profile omitted PII; deactivated user socket closed (`DEACTIVATED_SOCKET_CHECK: closed`) |
| 8 | Customer-to-Customer Discovery (`GS-xxxxxx`) & Real-Time Chat (1 Physical Phone + Live Socket.IO Peer) | **COMPLETED AND VERIFIED (Single-Phone + Live WS)** | Phone (`GS-100006`) searched `GS-100007` (public profile only), sent `"Hi CustB from Motorola"`, received live Socket.IO reply `"Reply from CustB SocketIO"` with `✓✓` receipts; history survived `am force-stop`; outsider `403` + `{ ok: false }` |
| 9 | Pickup Request E2E (Customer A + Customer B -> Admin -> Assign Agent) & Notifications | **COMPLETED AND VERIFIED (API + DB)** | Created `GS-557848` & `GS-994605` (server JWT owner enforced), Customer B blocked on Request A (`403`/`403`), Admin dashboard `totalPickups: 2`, `2` `PICKUP_CREATED` Admin DB notifications persisted, `PATCH /pickups/:id/assign` set `ASSIGNED` |
| 10 | Render Health & Readiness Endpoints (`/health`, `/health/live`, `/health/ready`) | **COMPLETED AND VERIFIED (Local Supabase Boot)** | `GET /api/v1/health/live` (`200 ok`), `GET /api/v1/health/ready` (`200 ready`, `database: connected`) |
| 11 | Two separate physical Android devices chat & pickup test (Device A + Device B) | **IMPLEMENTED BUT NOT VERIFIED** | Only **1** physical Android phone (`ZA223HLT6S`) was paired during this session; updated APK uploaded for user installation on Devices A & B |
| 12 | Live Render deployment (`https://go-scrap.onrender.com`) | **PENDING** | `GET /api/v1/health` returned `200`, while `GET /api/v1/auth/config` returned `404` — Render awaits **Manual Deploy -> Deploy latest commit** + `REGISTRATION_OTP_REQUIRED=false` |

---

## 4. Updated APK Download URL & Manual Two-Device Testing

- **Public APK Download URL (latest Render-targeted build):**
  `https://scyqsltjogmpmdqvsnrr.supabase.co/storage/v1/object/public/goscrap-uploads/releases/GoScrap-online.apk` (`HTTP HEAD 200`, `27,350,548` bytes)
- **Local Build Path:** `apps/android/app/build/outputs/apk/debug/app-debug.apk` (also installed onto paired `ZA223HLT6S`).

1. **Deploy Updated Backend on Render:**
   - Open Render -> **Environment** -> add/verify: `REGISTRATION_OTP_REQUIRED=false` (remove temporary `BOOTSTRAP_ADMIN_*` credentials if not needed after `Nithu` creation).
   - Trigger **Manual Deploy -> Deploy latest commit** on `main` (`https://go-scrap.onrender.com/api/v1/auth/config` should return `{"registrationOtpRequired":false}`, and `/api/v1/health/ready` `{"status":"ready","database":"connected"}`).
2. **Install the APK on Both Devices:**
   - Download & install `GoScrap-online.apk` from the URL above on Device A and Device B (Motorola phone `ZA223HLT6S` is already updated).
3. **Verify Two-Device Chat & Pickup Flows:**
   - Register Customer A on Device A and Customer B on Device B -> open **Chat -> + -> Find Customer by GoScrap ID**, message in real time, then create Request A & Request B and manage/assign them as Admin `Nithu`!
