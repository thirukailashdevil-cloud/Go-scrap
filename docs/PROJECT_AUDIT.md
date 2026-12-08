# GoScrap – Phase 1 Existing Project Audit & Target Architecture

**Company:** Zovial Imperium Private Limited  
**Date:** 2026-12-08  
**Selected Target Stack:** *GoScrap Local Development Stack* (PDF specification: Local NestJS + Local PostgreSQL + Prisma + Socket.IO + Local Storage Interface + Firebase FCM, portable to Hostinger VPS Docker/R2 later).

---

## 1. Existing Application Audit

| Workspace Component | Location | Current State | Action Plan |
|---|---|---|---|
| Legacy Website (`apps/web`) | Removed | React 19 SSR site (`apps/web`, `bun.lock`, `knip.json`, `HOW-TO-RUN.md`, root `package.json`) removed on 2026-12-08 | **Removed** — pure native Android + backend project. |
| Legacy BaaS | `apps/pocketbase` | PocketBase `0.40.4` + SQLite (`pb_data/data.db`), backup at `apps/pocketbase/.backups/pb_data_20261205_2245` | **Preserve** for controlled migration & rollback until PostgreSQL cutover is verified. |
| Mobile App | `apps/android` | Native Kotlin + Jetpack Compose (`com.zovial.goscrap` / `com.emergent.scrapifypickup.j88y76.dev`), Room, DataStore, WorkManager, Retrofit/OkHttp, Coil, FCM | **Upgrade** to Clean Architecture + Hilt + 3-role navigation (`Customer`, `Pickup Agent`, `Admin`) + NestJS REST + Socket.IO client. |

### Verified Local Machine Environment
- **Node.js:** `v24.21.0`, **npm:** `11.19.0`
- **PostgreSQL:** `12.13` (`postgresql-x64-12` Windows service running on `127.0.0.1:5432`)
- **Git:** `2.50.1.windows.1`
- **Android Tooling:** Android Studio `2026.2.2`, JBR `25.0.4.1`, Gradle `9.6.0`, AGP `9.5.3`, SDK `37` (`android-37.0`), connected **Motorola Edge 70 Fusion** (`Android 17`, `1272x2772`, `450dpi`), PC Wi-Fi LAN IP `192.168.1.9`.
- **Docker:** Not installed locally (PostgreSQL runs natively on Windows for Phase 1–5 local dev).

---

## 2. Existing Feature Inventory

- **Implemented in `apps/android` (PocketBase-connected):**
  - Splash (`api/health`), 3-slide Onboarding, Email/Password Login, Register, Password Reset.
  - Home Dashboard, 8-stream Material Catalog (`PAP`, `PET`, `MET`, `EEE`, `GLS`, `PAP_20`, `TEX`, `BLK`) + Corporate Registry (`DIPP270780`), Pickup Request + History + Cancel (Room + WorkManager queue), Profile + Avatar upload, Notifications, Settings (Carbon Dark/Light theme), Support Tickets.
  - Chat Inbox & 1-to-1 Chat UI (PocketBase SSE; currently blocked on `zovial.in` with `404` because mobile collections were not deployed to Hostinger).
- **Missing vs. Target Multi-Role Requirements:**
  - Role-based routing & authorization (`CUSTOMER`, `PICKUP_AGENT`, `ADMIN`).
  - Customer address book, material quantity/price estimates, multi-photo booking attachments, status timeline, reviews & complaints.
  - Pickup Agent workflow (assigned jobs, accept/start/verify materials/actual weight entry/pickup photos/completion/map navigation).
  - Admin workflow (manage customers, agents, categories, materials, pricing rules, slots, service areas, assignments, complaints, reports, audit logs).

---

## 3. PocketBase Collection Assessment

| Collection | Local `data.db` Rows | Live `zovial.in` | Migration Notes |
|---|---|---|---|
| `_superusers` | `1` | Active | Do not migrate; seed NestJS admin account directly. |
| `users` | `0` | Active (`200`) | Standard bcrypt hashes (`$2a$10$`). Map old 15-char ID -> UUID (`legacy_pb_id`). Verify hash compatibility; flag `must_reauth` if incompatible. |
| `partnership_requests` | `0` | Active (`create` public) | Web lead collection (`apps/web`). Preserved in PocketBase. |
| `pickup_requests`, `conversations`, `messages`, `user_blocks`, `user_reports`, `notifications`, `support_tickets` | `0` (migrations `1793400001..4` unapplied) | `404` | Superseded by NestJS + PostgreSQL + Prisma schema. |

---

## 4. Target Architecture Summary (Local Dev Stack — ₹0 Subscription)

- **Android (`apps/android`):** Kotlin, Jetpack Compose, Material 3, MVVM + Clean Architecture, Hilt, Retrofit, OkHttp, Socket.IO Android client, Room, DataStore, Firebase FCM. Connects to `http://192.168.1.9:3000/api/v1/` (physical phone over Wi-Fi) or `http://10.0.2.2:3000/api/v1/` (emulator).
- **Backend (`apps/api`):** NestJS modular monolith (`0.0.0.0:3000`), JWT access + rotating refresh tokens, bcrypt, Swagger (`/api/docs`), Socket.IO WebSocket Gateway, replaceable `StorageService` (`uploads/{profiles,pickup-images,waste-images,chat-attachments}` locally; Cloudflare R2 later), FCM push service. **Zero online payment gateways.**
- **Database:** Local PostgreSQL (`goscrap` database) via Prisma ORM with UUID primary keys, UTC timestamps, and full relational integrity across operational + chat tables (`chat_conversations`, `chat_participants`, `chat_messages`, `chat_message_reads`, `chat_attachments`).
