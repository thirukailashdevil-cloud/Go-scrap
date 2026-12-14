# GoScrap – Resend Email OTP & Hostinger DNS Integration Report

**Date:** 2026-12-14  
**Domain & Sender Identity:** Owned domain `zovial.in` (Hostinger DNS) • Sending subdomain `mail.zovial.in` • Sender `GoScrap <no-reply@mail.zovial.in>`  
**Backend Hosting:** Render (`https://go-scrap.onrender.com`, Root Directory: `apps/api`)  
**Database:** Supabase PostgreSQL + Prisma ORM  
**Mobile Device Verified:** Motorola Edge 70 Fusion (`ZA223HLT6S`, `com.emergent.scrapifypickup.j88y76.dev`)  

---

## 1. Initial Repository & DNS Audit

- **Backend Auth & OTP Infrastructure:** Reused existing `AuthModule` (`apps/api/src/auth/`) and `AgentRegistrationModule` (`apps/api/src/agent-registration/`) without duplicating controllers, tables, or JWT flows.
- **Prisma Database:** Reused existing `EmailOtp` (`email_otps`), `AgentRegistrationRequest` (`agent_registration_requests`), `User` (`users`), `Notification` (`notifications`), and `AuditLog` (`audit_logs`) models across 4 applied migrations (`npx prisma validate` valid).
- **Hostinger Active Nameservers Confirmed (`nslookup`):**
  - `zovial.in` nameservers: `ns1.dns-parking.com`, `ns2.dns-parking.com` (Hostinger manages active DNS).
  - Existing root `MX`: `5 mx1.hostinger.com`, `10 mx2.hostinger.com` (must be preserved).
  - Existing root `TXT` SPF: `"v=spf1 include:_spf.mail.hostinger.com ~all"` (must be preserved; do not add a duplicate SPF record on `@`).
  - `mail.zovial.in`: currently `Non-existent domain` (clean subdomain for Resend verification).
- **Render Status Confirmed Live:** `POST https://go-scrap.onrender.com/api/v1/auth/send-otp` returned `404 Cannot POST /api/v1/auth/send-otp` because Render has not deployed the latest `main` commits yet and lacks `RESEND_API_KEY`.

---

## 2. Files Created & Modified (Resend + Template + OTP Security)

- **Modified Backend:**
  - `apps/api/package.json` & `apps/api/package-lock.json` — installed official `resend` Node.js SDK (`npm install resend`).
  - `apps/api/src/auth/email.service.ts` — prioritized Resend HTTPS SDK (`port 443`) using `RESEND_API_KEY` + `EMAIL_FROM` (defaulting to `GoScrap <no-reply@mail.zovial.in>`), logs provider `messageId` without logging OTPs/secrets, added responsive white-background HTML + plain-text OTP template (`Subject: GoScrap – Your Email Verification Code`) with 5-minute expiry and security warnings (`GoScrap support will never ask you for your OTP.`).
  - `apps/api/src/auth/auth.service.ts` — added `OTP_EXPIRY_MINUTES` and `OTP_MAX_ATTEMPTS` configuration support plus safe cleanup of expired OTP rows (`>24h` old, preserving active 15m rate-limit counts).
  - `apps/api/src/auth/auth.controller.ts` & `apps/api/src/auth/auth-repair.spec.ts` — `POST /api/v1/auth/send-otp`, `POST /api/v1/auth/resend-otp`, `POST /api/v1/auth/verify-otp`, and `OTP_EXPIRY_MINUTES` / `OTP_MAX_ATTEMPTS` regression coverage.
  - `apps/api/.env.example` & `render.yaml` — configured `RESEND_API_KEY` (`sync: false`), `EMAIL_FROM=GoScrap <no-reply@mail.zovial.in>`, `OTP_EXPIRY_MINUTES=5`, `OTP_TTL_SECONDS=300`, `OTP_RESEND_COOLDOWN_SECONDS=60`, `OTP_MAX_ATTEMPTS=5`, `BOOTSTRAP_ADMIN_*`.
- **Created:**
  - `apps/api/src/auth/email.service.spec.ts` — verifies Resend SDK calls, `EMAIL_FROM` & default `GoScrap <no-reply@mail.zovial.in>`, subject/security copy, `messageId` logging without OTP/secret leakage, Resend error `503` handling, and missing-key `503` guard.
  - `GOSCRAP_RESEND_HOSTINGER_SETUP_REPORT.md` — this report.

---

## 3. API Endpoint Documentation (Canonical Routes Reused)

| Endpoint | Purpose | Auth |
| --- | --- | --- |
| `POST /api/v1/auth/send-otp` | Validate inputs, rate-limit email/IP, hash 6-digit OTP, deliver via Resend (`REGISTER`, `AGENT_REGISTER`, `LOGIN`) | Public |
| `POST /api/v1/auth/resend-otp` | Re-issue new OTP honoring 60s cooldown & invalidating prior unused OTP | Public |
| `POST /api/v1/auth/verify-otp` | Verify OTP (expiry, max 5 attempts, timing-safe HMAC check); atomically create verified `CUSTOMER` or issue `AGENT_REGISTER` `verificationToken` | Public |
| `POST /api/v1/auth/register` | Delegates Customer registration cleanly through OTP flow (zero unverified `User` rows created) | Public |
| `POST /api/v1/agent-registration/request` | Requires verified `AGENT_REGISTER` token; creates `PENDING` request & sends DB + FCM Admin notifications | Public (token-verified) |
| `GET /api/v1/admin/agent-requests` | List Agent registration applications | Admin JWT |
| `POST /api/v1/admin/agent-requests/:id/approve` | Atomic transaction: creates `PICKUP_AGENT` (`GS-xxxxxx`), clears hash, sends email + welcome notification | Admin JWT |
| `POST /api/v1/admin/agent-requests/:id/reject` | Marks `REJECTED`, stores reason, clears temporary password hash, logs audit record | Admin JWT |

---

## 4. Hostinger DNS Configuration Guide (`mail.zovial.in`)

> **Important:** No DNS record values were invented below. Copy the exact Host/Name and Value/Target rows shown in your Resend dashboard (`https://resend.com/domains` -> Add domain -> **`mail.zovial.in`**) before adding them in Hostinger.

Open **Hostinger hPanel → Domains → `zovial.in` → DNS / Nameservers → DNS Records** and add ONLY the records Resend displays for **`mail.zovial.in`** (keep existing `@` MX `mx1.hostinger.com`/`mx2.hostinger.com`, `@` SPF TXT, and website A/CNAME records untouched):

| Record Type | Name / Host *(in Hostinger)* | Value / Target *(exact value from Resend)* | Priority | TTL | Purpose | Verification Status |
| --- | --- | --- | --- | --- | --- | --- |
| `TXT` | `resend._domainkey.mail` *(or exact DKIM host shown by Resend)* | `<COPY_DKIM_TXT_VALUE_FROM_RESEND>` | `-` | Auto / `3600` | Resend DKIM cryptographic signing | **PENDING** (awaiting user entry & Resend Verify) |
| `MX` | `send.mail` *(or exact return-path host shown by Resend)* | `<COPY_MX_TARGET_FROM_RESEND>` | `10` *(or Resend value)* | Auto / `3600` | Bounce & feedback return-path for `mail.zovial.in` | **PENDING** (awaiting user entry & Resend Verify) |
| `TXT` | `send.mail` *(or exact SPF host shown by Resend)* | `<COPY_SPF_TXT_VALUE_FROM_RESEND>` | `-` | Auto / `3600` | SPF authorization on sending subdomain only (never overwrite root `@` SPF) | **PENDING** (awaiting user entry & Resend Verify) |
| `TXT` *(optional if shown by Resend)* | `_dmarc.mail` | `<COPY_DMARC_VALUE_FROM_RESEND>` | `-` | Auto / `3600` | DMARC alignment policy on `mail.zovial.in` | **PENDING** (optional/if shown) |

*Hostinger tip:* When entering `Name` in Hostinger for `zovial.in`, Hostinger automatically appends `.zovial.in` — so if Resend displays `resend._domainkey.mail.zovial.in`, enter `resend._domainkey.mail` in Hostinger's Name field (avoid entering `resend._domainkey.mail.zovial.in.zovial.in`). Once saved, return to Resend (`https://resend.com/domains`) and click **Verify DNS Records**.

---

## 5. Render Production Environment Variables Required

In **Render → Your GoScrap Web Service (`go-scrap.onrender.com`) → Environment**, ensure these keys exist alongside your existing `DATABASE_URL`, `DIRECT_URL`, `JWT_*`, `SUPABASE_*`, and `FIREBASE_SERVICE_ACCOUNT_JSON`:

| Key | Value |
| --- | --- |
| `RESEND_API_KEY` | `<your re_... API key from Resend>` |
| `EMAIL_FROM` | `GoScrap <no-reply@mail.zovial.in>` |
| `OTP_EXPIRY_MINUTES` | `5` |
| `OTP_TTL_SECONDS` | `300` |
| `OTP_RESEND_COOLDOWN_SECONDS` | `60` |
| `OTP_MAX_ATTEMPTS` | `5` |
| `BOOTSTRAP_ADMIN_USERNAME` | `Nithu` |
| `BOOTSTRAP_ADMIN_PASSWORD` | `<your Admin password>` |

Then click **Manual Deploy → Deploy latest commit** so Render builds the latest commit from `main`.

---

## 6. Verification & Feature Status Matrix

| Item / Feature | Status | Observed Evidence |
| --- | --- | --- |
| Existing repository audit & Hostinger NS/MX/SPF inspection | **COMPLETED AND VERIFIED** | `nslookup` verified Hostinger NS (`ns1/ns2.dns-parking.com`), existing MX/SPF preserved on `zovial.in`, `mail.zovial.in` clean |
| Resend Node.js SDK (`resend`) integration & email template | **COMPLETED AND VERIFIED** | `npm run build` exit `0`; `npm test`: `8 passed / 8` suites, `35 passed / 35` tests (`email.service.spec.ts` asserts subject, security text, `EMAIL_FROM`, `messageId` logging, error `503`) |
| Secure OTP hashing, expiry, single-use, 5-attempt limit, cooldown, cleanup | **COMPLETED AND VERIFIED** | Verified in `auth.service.spec.ts` & `auth-repair.spec.ts`; no plain OTP/secrets logged or returned |
| Customer & Agent separated onboarding + Admin Approval + FCM | **COMPLETED AND VERIFIED** | Verified on paired Motorola Edge 70 Fusion (`ZA223HLT6S`) against local NestJS + Supabase PostgreSQL + Firebase Admin (`GOSCRAP_AUTH_REPAIR_AND_AGENT_ONBOARDING_REPORT.md`) |
| Android OTP UI (`RegisterScreen`, `rememberSaveable`, 60s resend, clear error handling) | **COMPLETED AND VERIFIED** | Built (`:app:assembleDebug`) and installed (`com.emergent.scrapifypickup.j88y76.dev`) on `ZA223HLT6S` |
| Resend domain `mail.zovial.in` DNS verification (`DKIM`/`SPF`/`MX`) | **PENDING** | User must add Resend's generated DNS records in Hostinger hPanel and share/verify in Resend |
| Real Gmail inbox OTP delivery via Resend & live Render deployment | **PENDING** | Blocked until Render deploys latest `main` commit with `RESEND_API_KEY` + verified `mail.zovial.in` |
