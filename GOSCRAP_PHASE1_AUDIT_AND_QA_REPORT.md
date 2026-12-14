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
- **Admin KPIs & Sequence IDs (`admin.service.ts`, `ApiDtos.kt`, `AdminScreens.kt`):**
  - Added `approvedAgentRequests` and `rejectedAgentRequests` to `getDashboard()`, `goScrapId` + `isEmailVerified` to `listUsers()`, sequence-generated `GS-` IDs in `createStaffUser()`, and KPI cards (`Pending Req`, `Approved Req`, `Rejected Req`) on `AdminDashboardScreen`.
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
| 9 | Two separate physical Android devices chat test (Device A + Device B) | **IMPLEMENTED BUT NOT VERIFIED** | Only **1** physical Android phone (`ZA223HLT6S`) was paired during this session; Customer B ran via live WebSocket against the same backend |
| 10 | Live Render deployment (`https://go-scrap.onrender.com`) | **PENDING** | Clean Render-targeted APK restored on `ZA223HLT6S`; Render dashboard requires `REGISTRATION_OTP_REQUIRED=false` + **Manual Deploy -> Deploy latest commit** |

---

## 4. Manual Steps to Test on Two Physical Phones Against Render

1. **Deploy Updated Backend on Render:**
   - Open Render -> **Environment** -> add/verify: `REGISTRATION_OTP_REQUIRED=false`, `BOOTSTRAP_ADMIN_USERNAME=Nithu`, `BOOTSTRAP_ADMIN_PASSWORD=<your Admin password>`.
   - Trigger **Manual Deploy -> Deploy latest commit** on `main` (`https://go-scrap.onrender.com/api/v1/auth/config` should return `{"registrationOtpRequired":false}`).
2. **Install the APK on Both Devices:**
   - The debug APK (`apps/android/app/build/outputs/apk/debug/app-debug.apk`) points to `https://go-scrap.onrender.com/api/v1/` and is already reinstalled on your Motorola phone (`ZA223HLT6S`). Share/install it on Device B.
3. **Verify Two-Device Chat:**
   - Device A: register Customer A -> check **Profile** for your `GS-10000X` ID.
   - Device B: register Customer B -> open **Chat -> + -> Find Customer by GoScrap ID**, enter Device A's `GS-10000X`, and send a message!
