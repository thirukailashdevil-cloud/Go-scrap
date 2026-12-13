# GoScrap – Auth Repair, Admin Bootstrap & Admin-Approved Agent Onboarding QA Report

**Date:** 2026-12-13  
**Physical Device Tested:** Motorola Edge 70 Fusion (`motorola_edge_70_fusion`, Android 17, ADB serial `adb-ZA223HLT6S-gIsLFT._adb-tls-connect._tcp`)  
**Installed Debug Package:** `com.emergent.scrapifypickup.j88y76.dev`  
**Database Verified:** Supabase PostgreSQL (`npx prisma migrate deploy` up to date across 4 migrations)  
**Notification Service:** Firebase Admin SDK (`go-scarp`) + real FCM delivery on paired physical device  

---

## 1. Root Causes Found & Fixed

1. **Production/Render Version & Env Mismatch:** Render deployment (`https://go-scrap.onrender.com`) runs an older commit without `POST /api/v1/auth/send-otp`, `POST /api/v1/auth/admin/login`, `AgentRegistrationRequest`, or `SMTP_*` / `RESEND_API_KEY` / `BOOTSTRAP_ADMIN_*` environment variables.
2. **Customer Registration & Password Login Breakage:**
   - `RegisterScreen` / `AuthViewModel` / `AuthService` did not enforce required phone number + Confirm Password matching, and OTP registration could previously create users without a bcrypt password hash.
   - `POST /auth/register` could create unverified `User` rows directly before Email OTP verification; `POST /auth/login` did not reject unverified emails or surface Agent approval statuses (`PENDING` / `REJECTED`).
3. **Agent Account Creation Gate:** Applicants selecting `Pickup Agent` had no isolated `agent_registration_requests` workflow; now zero `users` rows are created until an authorized `ADMIN` approves the request inside a single Prisma transaction.
4. **Admin Credentials & Auth:** Added unique case-insensitive `users.username` (`Nithu`), an idempotent CLI bootstrap (`apps/api/prisma/bootstrap-admin.ts` reading `BOOTSTRAP_ADMIN_USERNAME` and `BOOTSTRAP_ADMIN_PASSWORD` only from gitignored `.env`), and `/api/v1/auth/admin/login` accepting `username` or `email` with bcrypt + server-side `ADMIN` role enforcement.

---

## 2. Database & Migration Summary

- **Prisma Schema:** `apps/api/prisma/schema.prisma`
  - Added `User.username` (`@unique`), `OtpPurpose.AGENT_REGISTER`, `NotificationType.AGENT_REGISTRATION_REQUEST`, `AgentRequestStatus` (`PENDING` | `APPROVED` | `REJECTED`), and `AgentRegistrationRequest` model.
- **Migration Applied (`npx prisma migrate deploy`):** `apps/api/prisma/migrations/20261212213000_admin_username_agent_requests/migration.sql`
  - Includes unique case-insensitive username index (`users_username_lower_uq`) and partial unique index preventing duplicate pending agent applications (`agent_registration_requests_pending_email_uq`).
- **Rollback Script:** `apps/api/prisma/rollbacks/20261212213000_rollback.sql`
- **Admin Bootstrap Executed:** `npm run bootstrap:admin`
  - Verified single unambiguous Admin account (`id: df651a62-f41d-43ba-b4f7-935e2c28efbf`, `goScrapId: GS-100001`, `username: Nithu`, `email: admin@goscrap.in`, `role: ADMIN`, bcrypt hash stored; plaintext credentials never committed or logged).

---

## 3. End-to-End Test Matrix

| Test ID | Flow / Requirement | Result | Evidence / Notes |
| --- | --- | --- | --- |
| `QA-01` | Prisma schema validate & Supabase migration | **PASS** | `npx prisma validate` valid; `4 migrations found`, schema up to date |
| `QA-02` | NestJS build & Jest test suite | **PASS** | `nest build` exit `0`; `7 passed / 7` suites, `29 passed / 29` unit/integration tests (`auth-repair.spec.ts`, `agent-registration.service.spec.ts`, plus existing 5 suites) |
| `QA-03` | Android Gradle debug build & physical APK install | **PASS** | `:app:assembleDebug` (`BUILD SUCCESSFUL`), `adb install -r` `Success` on Motorola Edge 70 Fusion |
| `QA-04` | Secret Admin entry & `Nithu` login on physical phone | **PASS** | 5.6s long-press on `GO SCRAP` logo opened `Administrator Access`; authenticated `Nithu` to Admin Operations Dashboard |
| `QA-05` | Agent registration UI fields & Confirm Password validation | **PASS** | `RegisterScreen` rendered `Customer`/`Pickup Agent` selector, phone field, `Vehicle / Service Zone Details`, Confirm Password mismatch banner |
| `QA-06` | Pending Agent request DB & pre-approval login block | **PASS** | Two verified `AgentRegistrationRequest` rows created (`PENDING`); zero `users` rows before approval; `POST /auth/login` returned `403 Your Agent registration is awaiting Admin approval.` |
| `QA-07` | Admin DB + live FCM push notification delivery on phone | **PASS** | `2` `AGENT_REGISTRATION_REQUEST` records saved in `notifications`; real FCM push received on Motorola phone while backgrounded (`dumpsys notification --noredact`: `New Agent Registration Request`) |
| `QA-08` | Admin Approval on phone (atomic transaction + `GS-` ID) | **PASS** | Tapped `APPROVE` on `QA Agent Approve` -> created `PICKUP_AGENT` user (`GS-100005`, `isActive: true`, `isEmailVerified: true`, bcrypt hash), cleared request `passwordHash = null`, logged `APPROVE_AGENT_REGISTRATION` in `audit_logs`; repeat tap safely returned already `APPROVED` |
| `QA-09` | Admin Rejection on phone (required reason + hash cleared) | **PASS** | Tapped `REJECT` on `QA Agent Reject` -> status `REJECTED`, `createdUserId = null`, `passwordHash = null`, logged `REJECT_AGENT_REGISTRATION` in `audit_logs` |
| `QA-10` | Rejected Agent login blocked on physical phone | **PASS** | Login screen showed `"Your Agent registration request was not approved. Please contact the administrator."` |
| `QA-11` | Approved Agent login on phone + Agent Portal + FCM token | **PASS** | `qa-agent-approve@goscrap.in` opened `Assigned Pickups` (`AGENT CONSOLE / DISPATCH`), Profile showed `GS-100005` + welcome notification; `user_devices` persisted active `android-bd09d422-65c5-4f32-a981-837497e55934` FCM token |
| `QA-12` | Role-Based Access Control & public `/auth/login` Admin block | **PASS** | Customer (`403`) and Approved Agent (`403`) blocked on `/admin/agent-requests`; bad Admin password rejected (`401`); Admin blocked on `/auth/login` (`403`) |
| `QA-13` | Customer JWT persistence & logout cleanup on phone | **PASS** | Customer session persisted across `am force-stop` relaunch; Sign Out returned to empty Login screen |
| `QA-14` | Email OTP unconfigured guard (`503`, zero unverified users) | **PASS** | Without `SMTP_*`/`RESEND_API_KEY`, `POST /auth/send-otp` & `POST /auth/register` return `503` and create zero unverified `User` rows |
| `QA-15` | Live Email OTP inbox delivery to device | **BLOCKED** | Requires owner `SMTP_HOST`, `SMTP_USER`, `SMTP_PASS` (or `RESEND_API_KEY`) configured in `.env` and Render |
| `QA-16` | Live Render cloud deployment (`https://go-scrap.onrender.com`) | **BLOCKED** | Requires pushing to GitHub and deploying the updated service on Render with env vars set |
| `QA-17` | 3-device concurrent Customer-to-Customer testing | **NOT TESTED** | Only 1 physical Android device (`ZA223HLT6S`) was paired via ADB during this session |

---

## 4. Clean State Verification After QA

- Temporary QA users, requests, OTPs, test notifications, and QA audit entries were removed from Supabase PostgreSQL after testing (`POST_CLEANUP_USERS` contains only the 4 expected accounts: `GS-100001` Admin `Nithu`, `GS-100002` Agent, `GS-100003` Customer, `GS-100004` Customer; `pickups: 0`, `agent_registration_requests: 0`).
- Temporary local QA server daemon was stopped and `adb reverse tcp:3000` was removed.
- Clean default APK pointing to `https://go-scrap.onrender.com/api/v1/` was rebuilt (`.\gradlew.bat :app:assembleDebug`) and reinstalled on the Motorola device.

---

## 5. Next Steps Required by Owner for Live Online Operation

1. Push the new commit on `main` to GitHub (`git push origin main`).
2. Open Render Web Service -> **Environment** and configure:
   - `BOOTSTRAP_ADMIN_USERNAME=Nithu`
   - `BOOTSTRAP_ADMIN_PASSWORD=<your Admin password>`
   - Email provider: either `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS`, `SMTP_FROM` OR `RESEND_API_KEY`, `SMTP_FROM`
3. Trigger **Manual Deploy -> Deploy latest commit** on Render (`apps/api` Dockerfile).
