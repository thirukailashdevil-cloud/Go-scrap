# GoScrap iOS Support Audit & KMP Architecture

**Branch:** `feature/ios-support` (branched from `main` commit `a1e67ab`)
**Environment Executed:** Windows 10/11 (Android + KMP Android target validated locally; iOS compilation/Simulator/signing require macOS + Xcode)

---

## 1. Existing Architecture & Baseline

| Layer | Technology | Version / Location |
|---|---|---|
| Android App | Kotlin + Jetpack Compose + Material 3 | `apps/android/app` (`com.emergent.scrapifypickup.j88y76`, debug `.dev`) |
| Android Toolchain | Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.3.21`, KSP `2.3.15` | `apps/android/gradle/libs.versions.toml` |
| Android Networking / Local | Retrofit `2.12.0`, OkHttp `5.5.1`, Room `2.8.5`, DataStore `1.3.0`, Socket.IO `2.1.1` | Preserved untouched |
| Push / Calling | Firebase Messaging `26.0.2`, Stream WebRTC `1.3.10` (`arm64-v8a`, `armeabi-v7a`) | Preserved untouched |
| Backend API | NestJS + Prisma + Supabase PostgreSQL | `apps/api` (`https://go-scrap.onrender.com/api/v1/`) |
| Roles | `CUSTOMER`, `PICKUP_AGENT`, `ADMIN` | Enforced server-side via JWT + `RolesGuard` |

**Android baseline (commit `a1e67ab`):**
- `:app:assembleDebug` succeeded (`50,529,893 bytes`, installed on `motorola edge 70 fusion - 17`, zero crashes).
- No pre-existing Android unit tests (`apps/android/app/src/test` absent).

---

## 2. KMP Migration Strategy (Zero-Risk Android Preservation)

Instead of rewriting `apps/android/app`, this branch adds:
1. **`shared/`** — A new Kotlin Multiplatform module wired into `apps/android/settings.gradle.kts` via `include(":shared"); project(":shared").projectDir = file("../../shared")`.
   - Uses AGP 9.x's required **`com.android.kotlin.multiplatform.library`** plugin (NOT `com.android.library`).
   - Targets: `android` (with host tests), `iosArm64`, `iosSimulatorArm64` (framework `GoScrapShared`).
   - Shared stack: Ktor `3.6.3` (`OkHttp` on Android, `Darwin` on iOS), `kotlinx.serialization-json` `1.13.0`, `kotlinx.coroutines` `1.10.2`.
2. **`iosApp/`** — Native **SwiftUI** application (`iOS 16.0+`, XcodeGen `project.yml`) consuming `GoScrapShared.framework`.
   - Why SwiftUI instead of migrating Android UI to Compose Multiplatform: avoids any risk to the live production Android app while delivering native iOS safe areas, Dynamic Island, keyboard handling, dark mode, Keychain, APNs/FCM, and tab navigation.
3. **`apps/android/app/`** — **Completely untouched.** Application ID, signing, Retrofit, Room, DataStore, FCM, WebRTC, and every existing screen remain identical.

---

## 3. Repository Module Layout

```text
Go-scrap/
├── apps/
│   ├── android/                 Existing production Android app (untouched)
│   └── api/                     Existing NestJS + Prisma backend (untouched)
├── shared/                      New KMP shared module (:shared)
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/kotlin/com/zovial/goscrap/shared/
│       │   ├── config/          GoScrapConfig (API/Socket URLs, support info)
│       │   ├── models/          All @Serializable DTOs matching NestJS contracts
│       │   ├── validation/      Email normalization, OTP/phone/reg validation, Aadhaar masking
│       │   ├── authentication/  AuthSession, SecureTokenStore expect, GoScrapApiException
│       │   ├── networking/      Ktor GoScrapHttpClient (502/503/504 GET retry + 401 refresh)
│       │   └── repositories/    GoScrapSdk (auth, catalog, pickups, admin, chat, notifications)
│       ├── commonTest/kotlin/   AuthValidationTest (runs on JVM host)
│       ├── androidMain/kotlin/  OkHttp Ktor engine + InMemoryTokenStore
│       └── iosMain/kotlin/      Darwin Ktor engine + AppleKeychainTokenStore (Security.framework)
├── iosApp/                      New native SwiftUI iOS project
│   ├── project.yml              XcodeGen spec (SPM Firebase Core + Messaging)
│   └── GoScrap/
│       ├── App/                 GoScrapApp.swift, AppState.swift, GoScrapTheme.swift
│       ├── Features/Auth/       Email OTP, Password, Customer/Agent Reg, Admin Login, Forgot PW
│       ├── Features/Customer/   Home, Materials/Rates, Pickups & Scheduling
│       ├── Features/Agent/      Agent Profile, Live Stats, Filters, Accept/Start/Complete
│       ├── Features/Admin/      8-metric Dashboard, Pickups, Agent Requests, Agents, Users
│       ├── Features/Chat/       Chat Inbox, Chat Detail, Profile & Dark Mode
│       ├── Notifications/       PushNotificationManager + GoScrapAppDelegate (APNs + FCM)
│       ├── Platform/            NetworkStatusMonitor, LocationPermissionHelper, CameraCaptureSheet
│       └── Resources/           Info.plist, GoScrap.entitlements
└── docs/
    └── IOS_SUPPORT_AUDIT.md     This document
```

---

## 4. Existing Android Functionality Inventory & iOS Parity

| Feature Area | Existing Backend Endpoints | Android | iOS (`iosApp`) |
|---|---|---|---|
| Email OTP Login / Resend | `POST auth/send-otp`, `auth/resend-otp`, `auth/verify-otp` | Live | Implemented via `GoScrapSdk` |
| Password Login & GoScrap ID | `POST auth/login`, `auth/refresh`, `auth/logout` | Live | Implemented (Keychain + auto-refresh) |
| Customer Registration | `POST auth/register`, `GET auth/config` | Live | Implemented (with `EMAIL_ALREADY_REGISTERED` redirect) |
| Forgot / Reset Password | `POST auth/forgot-password`, `auth/reset-password` | Live | Implemented (with password eye icons) |
| Agent Registration (Approval) | `POST agent-registration/request`, `GET agent-registration/status` | Live | Implemented (masked Aadhaar, pending status) |
| Restricted Admin Login | `POST auth/admin/login` | Live | Implemented (server-verified) |
| Customer Portal | `catalog/*`, `addresses`, `pickups/my`, `POST pickups` | Live | Implemented (Home, Rates, Pickups, Schedule) |
| Pickup Agent Portal | `pickups/assigned`, `accept`, `start`, `verify`, `complete` | Live | Implemented (Profile, Stats, Filters, Actions) |
| Admin Portal | `admin/dashboard`, `users`, `agents/summary`, `agent-requests/*` | Live | Implemented (Dashboard, Pickups, Requests, Agents, Users) |
| Chat (REST) | `chat/conversations`, `messages`, `read` | Live (+ Socket.IO/WebRTC) | REST inbox/detail implemented; Socket.IO & WebRTC pending macOS phase |
| Notifications | `notifications`, `notifications/devices/register` | Live (FCM) | APNs + Firebase Messaging wrapper implemented |
| Agent KYC File Upload & Signed URL View | `POST agent-registration/documents`, `GET admin/agent-requests/:id/documents` | Live | DTOs + API ready; SwiftUI multipart uploader pending macOS test |

---

## 5. Dependency & Version Compatibility

Pinned in `apps/android/gradle/libs.versions.toml`:
- `agp = "9.5.3"` (`com.android.kotlin.multiplatform.library` for `:shared`)
- `kotlin = "2.3.21"` (`org.jetbrains.kotlin.multiplatform`)
- `ktor = "3.6.3"` (`core`, `content-negotiation`, `serialization-kotlinx-json`, `okhttp`, `darwin`)
- `kotlinxCoroutines = "1.10.2"` (`core`, `test`)
- `kotlinxSerializationJson = "1.13.0"`
- **iOS SPM (`iosApp/project.yml`):** `firebase-ios-sdk` `from: "11.0.0"` (`FirebaseCore`, `FirebaseMessaging`)

No existing Android `:app` dependency was upgraded, removed, or modified.

---

## 6. Security & Authentication Implementation

- **Single source of truth:** Both Android and iOS hit `https://go-scrap.onrender.com/api/v1/`.
- **Cross-platform accounts:** Same registered account works on both platforms; emails normalized via `AuthValidation.normalizeEmail()`.
- **iOS Secure Storage:** `AppleKeychainTokenStore` stores `access_token`, `refresh_token`, `user_json`, and `device_id` in Apple Keychain (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`) — never `UserDefaults`.
- **Android Secure Storage:** Existing DataStore `SessionStore` preserved untouched.
- **No secrets in Git:** `GoogleService-Info.plist`, `google-services.json`, `.env`, signing certs, and provisioning profiles are excluded / not committed.
- **Role enforcement:** Backend enforces `CUSTOMER`, `PICKUP_AGENT`, and `ADMIN` via JWT + `RolesGuard`.

---

## 7. Firebase / APNs Setup Requirements (Manual on macOS + Apple Developer)

1. In **Apple Developer Portal**:
   - Register Bundle ID `com.emergent.scrapifypickup.j88y76`.
   - Enable **Push Notifications** capability.
   - Create an **APNs Auth Key (`.p8`)** and note Key ID + Team ID.
2. In **Firebase Console** (project `go-scarp`):
   - Add an **iOS app** with Bundle ID `com.emergent.scrapifypickup.j88y76`.
   - Upload the `.p8` APNs Auth Key under **Project Settings → Cloud Messaging → Apple app configuration**.
   - Download **`GoogleService-Info.plist`** and place it in `iosApp/GoScrap/Resources/` (add to `.gitignore` — do not commit!).
3. In `iosApp/GoScrap/Resources/GoScrap.entitlements`, switch `aps-environment` to `production` for Release / App Store builds.
4. No backend changes are needed: `POST /api/v1/notifications/devices/register` already accepts `platform: "ios"`.

---

## 8. Environment Variables

No new backend environment variables are required for iOS support. Existing Render env vars continue serving both Android and iOS:
- `DATABASE_URL`, `DIRECT_URL`, `JWT_ACCESS_SECRET`, `JWT_REFRESH_SECRET`
- `RESEND_API_KEY`, `EMAIL_FROM`, `REGISTRATION_OTP_REQUIRED`
- `FIREBASE_SERVICE_ACCOUNT_JSON` (used by Firebase Admin SDK to deliver to both FCM Android and APNs-backed FCM iOS tokens)
- `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_STORAGE_BUCKET`, `SUPABASE_PRIVATE_BUCKET`

---

## 9. Build & Testing Results (Windows Environment)

| Check | Status | Notes |
|---|---|---|
| Android baseline (`:app:assembleDebug` on `a1e67ab`) | **PASS** | `50,529,893 bytes`, installed on Motorola Edge 70 Fusion |
| KMP `:shared` Android compile (`:shared:compileAndroidMain`) | **PASS** | AGP `9.5.3` `com.android.kotlin.multiplatform.library` + Ktor `3.6.3` |
| KMP `:shared` common unit tests (`:shared:testAndroidHostTest`) | **PASS** | `AuthValidationTest` passed on JVM host (`BUILD SUCCESSFUL`) |
| Android regression (`:app:assembleDebug` after Phase 2 fixes) | **PASS** | Zero errors; `:app` completely untouched |
| Phase 2 static Swift/Kotlin-Native audit (Windows) | **PASS** | Fixed 3 compile errors (`import Combine`, `import UIKit`, `AuthSession.Companion.shared.from`), fixed `CFBridgingRetain` leak in `AppleKeychainTokenStore`, added `Assets.xcassets` (`LaunchBackground`, `AppIcon`), added offline banner, Customer Notifications + Cancel Pickup, and Admin Assign/Reassign/Reject/Fix/Suspend actions |
| iOS `GoScrapShared.framework` compile (`iosArm64` / `iosSimulatorArm64`) | **BLOCKED (Windows)** | Host OS is `Microsoft Windows NT 10.0.26300.0`; `xcodebuild`, `xcodegen`, and `swift` are not available |
| iOS SwiftUI build, Simulator launch & interactive QA | **BLOCKED (Windows)** | Requires macOS + Xcode 16+ + XcodeGen |
| APNs / FCM iOS device push test | **BLOCKED (Apple Developer / macOS)** | Requires physical iPhone + `.p8` key + `GoogleService-Info.plist` |

*(No iOS compilation or Simulator test results have been fabricated.)*

---

## 10. Remaining macOS / Xcode Steps

1. Clone repo on a Mac and checkout `feature/ios-support`.
2. Install Xcode 16+, JDK 17+, and XcodeGen (`brew install xcodegen`).
3. Place `GoogleService-Info.plist` in `iosApp/GoScrap/Resources/` (keep gitignored).
4. Generate the Xcode project:
   ```bash
   cd iosApp && xcodegen generate
   ```
5. Build the KMP framework and open Xcode:
   ```bash
   cd ../apps/android && ./gradlew :shared:embedAndSignAppleFrameworkForXcode
   open ../../iosApp/GoScrap.xcodeproj
   ```
   *(Or let Xcode's pre-build script run it automatically after setting `DEVELOPMENT_TEAM` in Signing & Capabilities.)*
6. Run on iPhone Simulator (iPhone 16 / SE / Pro Max) and physical iPhone to verify:
   - Email OTP & Password login, logout, session restore from Keychain
   - Duplicate registration redirect (`EMAIL_ALREADY_REGISTERED`)
   - Customer pickup creation, Agent accept/start/complete, Admin approval & metrics
   - Push notification registration & foreground/tap routing
   - Light mode, dark mode, safe areas, Dynamic Island, keyboard avoidance

---

## 11. App Store Deployment Checklist

- Configure Apple Developer Team, Distribution Certificate & Provisioning Profile (never commit).
- Switch `aps-environment` to `production`.
- Provide App Privacy nutrition labels (Contact Info, Identifiers, User Content, Location).
- Add final app icon assets (`Assets.xcassets/AppIcon.appiconset`) and launch screen branding.
- Archive in Xcode → Upload to App Store Connect → TestFlight internal QA → Submit for App Review.
- Complete pending iOS features if required for parity with Android: multipart KYC document & scrap photo upload UI, real-time Socket.IO chat client, and WebRTC calling (`docs/CHAT_WEBRTC_SETUP.md`).
