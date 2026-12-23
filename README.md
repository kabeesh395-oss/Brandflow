# BrandFlow AI — Android Foundation & Architecture Setup

**BrandFlow AI** is a multi-business AI marketing automation SaaS foundation built for **Google AI Studio → GitHub → Google Antigravity** handoff.

This repository delivers **Phase 1 (Foundation & Architecture Setup)**: a clean, modular, strictly tenant-isolated Android (Kotlin + Jetpack Compose) application with provider-independent AI copy generation, deterministic poster rendering, festival intelligence, optimistic-locked draft governance, and zero-trust Firestore security rules.

---

## Development Workflow (AI Studio → GitHub → Antigravity)

| Stage | Tool | Responsibility |
| --- | --- | --- |
| **Step 1** | Google AI Studio | Initial project scaffold, architecture foundation, UI prototype, Firestore schema/rules draft, unit/emulator/Robolectric tests, and handoff docs. |
| **Step 2** | GitHub | Single source of truth for source code, issues, branches, pull requests, release tags, and CI workflows. |
| **Step 3** | Google Antigravity | Primary engineering environment after handoff: live device QA, production rule deployment, Phase 2 backend/RBAC/storage/OAuth modules, Play Integrity release signing, and deployment. |

> Do not edit the same files independently in AI Studio and Antigravity at the same time. Sync through GitHub as the single source of truth.

---

## Phase 1 Capabilities vs. Honest Boundaries

### Implemented & Interactive in Phase 1
1. **Business Workspaces** — Owner-scoped multi-business workspaces (`users/{uid}/businesses/{businessId}`) with Google Sign-In via Jetpack Credential Manager and strict listener teardown on account/workspace switch. When Firebase config is absent, a device-local guest workspace can still be used; its business, brand, drafts, events, and activity log persist in app-private storage and do not sync to cloud.
2. **Brand Memory & Durable Local Logo** — Tagline, voice/tone, target audience, brand colors, verified contact line, banned phrases, and durable app-private logo storage (`Context.filesDir/brand_assets/{businessId}/`) via Android's zero-permission Photo Picker.
3. **AI Content Studio** — Provider-independent `AiContentProvider` backed by Firebase AI Logic (`gemini-4-hydrogen` primary + single bounded fallback to `gemini-3.5-flash-lite`), pre-persistence field validation, `clientRequestId` deduplication, and `BrandClaimGuard` blocking invented prices, discounts, phone numbers, emails, URLs, and banned phrases.
4. **Deterministic Poster Canvas** — Pure Android Canvas renderer (`1:1` 1080×1080 and `4:5` 1080×1350) across 3 templates (`Editorial Frame`, `Bold Promo Split`, `Festival Ribbon`) with temporary PNG share exports to `cacheDir/poster_exports/` via `FileProvider`.
5. **Festival & Marketing Calendar** — Curated fixed-date vs. variable lunar/regional events carrying `country`, `state`, `language`, `dateType`, `dateSource`, `verificationStatus`, and `businessRelevance` plus custom workspace events.
6. **Approval Queue & Client Activity Log** — Strict state machine (`DRAFT → PENDING_APPROVAL → APPROVED / CHANGES_REQUESTED`), universal `version: Long` optimistic locking on every draft edit and approval transition inside atomic Firestore transactions, and immutable `CLIENT_APPEND_ONLY` audit records.

### Explicitly Deferred to Phase 2+ (Honest `NOT_CONNECTED` / `REQUIRES_APPROVAL` Boundaries)
- **Collaborative Multi-User Membership (RBAC)** — Phase 1 is strictly single-owner per workspace.
- **Cross-Device Cloud Media Storage** — Firebase Cloud Storage requires the paid Blaze plan and is intentionally NOT provisioned. Local logos live on-device only and do not survive uninstall/reinstall.
- **Social Publishing Adapters (Meta/LinkedIn/WhatsApp/X)** — Typed interfaces only; no unofficial scrapers, no mocked APIs, and approval NEVER triggers publishing.
- **Reels / Video Rendering Pipeline** — Deferred to backend/worker infrastructure (licensing & compute review required).
- **Channel Analytics** — Typed interface only; zero fabricated metrics.
- **Server-Verified Audit Trail** — Requires a trusted backend service; Phase 1 logs are strictly tagged `CLIENT_APPEND_ONLY`.

---

## Provisioning & Configuration Prerequisites

| Resource | Phase 1 Value / Requirement |
| --- | --- |
| **Android `applicationId`** | `com.aistudio.brandflow.mzkpqr` (`namespace = "com.example"`) |
| **Firebase Project ID** | `gen-lang-client-0016885675` |
| **Named Firestore Database** | `ai-studio-android-brandflo-437a99f6-fab2-4470-862c-661010575c19` (referenced via `@string/firestore_database_id`) |
| **Provisioned Products** | `firestore` (Auth + Named Firestore DB) and `ai_logic` (Firebase AI Logic + App Check). **No Cloud Storage / No Blaze upgrade.** |
| **Debug Keystore SHA-1** | `8A:75:49:C3:EF:5B:D7:99:9F:04:B7:A7:34:84:CE:B5:6A:01:05:F4` (registered in `app/google-services.json`) |
| **Debug Keystore SHA-256** | `89:0F:01:26:0C:BF:73:0D:83:24:E1:52:5E:8A:74:99:63:22:DF:65:C5:97:A1:CD:64:B4:7D:53:9A:5D:BF:63` |
| **Production Rules Deployment** | **Gated on explicit approval** — `firestore.rules` has been verified against the local Firestore Emulator (`firestore.test.js`), NOT deployed to live production automatically. |
| **Secrets** | Zero API keys are hardcoded. `.env.example` contains no secrets. Firebase AI Logic authenticates through App Check without `GEMINI_API_KEY`. |

---

## Local Build & Verification Commands

Use JDK 21, Android SDK Platform 36.1, Build Tools 36.0.0 and Node.js 22. A fresh checkout has no private signing files. For local debug-only verification, create the ignored debug keystore if one is not already present:

```bash
if [[ ! -f debug.keystore ]]; then
  keytool -genkeypair -keystore debug.keystore -storetype PKCS12 \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 30 -dname 'CN=BrandFlow local debug'
fi
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

An ephemeral key is for compilation and local tests only. It will not match the fingerprint registered for production Google Sign-In. Keep the existing AI Studio signing and Firebase configuration for authenticated device QA.

Run the Firestore rules suite in an isolated demo project. This command does not deploy rules or access a live database:

```bash
npm install --no-save --no-package-lock firebase@12.12.1 @firebase/rules-unit-testing@5.0.0 firebase-tools@15.18.0
GCP_PROJECT=demo-brandflow-ci ./node_modules/.bin/firebase emulators:exec \
  --project demo-brandflow-ci --only firestore 'node --test firestore.test.js'
```

---

## Documentation Index

- [Architecture & Trade-Offs](docs/ARCHITECTURE.md)
- [Module Responsibilities & Replaceable Interfaces](docs/MODULE_RESPONSIBILITIES.md)
- [Database Design & Phase 2 RBAC Migration](docs/DATABASE_DESIGN.md)
- [Security, Audit Trust Boundaries & App Check / Play Integrity Guide](docs/SECURITY_AND_AUDIT.md)
- [Phase 2 REST API Contract Proposal](docs/API_CONTRACT.md)
- [Phased Roadmap, Cost Control, Licensing Risks & Unresolved Decisions](docs/ROADMAP_RISKS_AND_COSTS.md)
- [Testing Strategy & Quality Gate Checklist](docs/TESTING_STRATEGY.md)
