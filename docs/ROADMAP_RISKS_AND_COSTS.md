# BrandFlow AI — Phased Roadmap, Cost Control, Licensing & Unresolved Decisions

## 1. Phased Development Roadmap

| Phase | Scope | Key Deliverables |
| --- | --- | --- |
| **Phase 1 (Complete — This Repo)** | Foundation & Architecture Setup | Modular Android app, owner-scoped Firestore + Google Sign-In, durable `filesDir` logo store, live Gemini via Firebase AI Logic with bounded fallback & `BrandClaimGuard`, deterministic Canvas poster renderer, fixed vs. lunar festival catalog, atomic versioned approval workflow, local emulator rules tests, Robolectric & JVM unit tests, handoff documentation. |
| **Phase 2 (Antigravity)** | Trusted Backend, RBAC & Cloud Media | Backend API service, `businesses/{id}/members/{uid}` RBAC, S3/R2 presigned logo/poster storage (`RemoteAssetStorageAdapter`), `SERVER_VERIFIED` audit logging, Play Integrity release rollout, live Firestore rules deployment. |
| **Phase 3 (Antigravity)** | Official Social Channels & Scheduling | Meta Graph API (Instagram/Facebook), LinkedIn Marketing API, WhatsApp Business Cloud API OAuth vault, explicit scheduled publishing worker (never bypassing approval or unverified festival gates), real channel analytics ingestion. |
| **Phase 4 (Antigravity)** | Reels Video Pipeline & Web Console | Isolated server-side video rendering workers (license-audited), web dashboard sharing the Phase 2 API contract, multi-language regional festival feeds. |

---

## 2. Cost Control & Billing Matrix

**Phase 1 Hard Constraint**: Zero paid resources provisioned and zero Firebase Blaze billing upgrades performed.

| Capability | Phase 1 Status | Billing / Plan Requirement | Cost Control Guardrail |
| --- | --- | --- | --- |
| **Firebase Auth (Google Sign-In)** | Active | Spark (Free tier) | No phone SMS auth (paid). |
| **Cloud Firestore (Named DB)** | Active (Emulator verified; prod rules gated) | Spark (Free tier limits) | Owner-scoped queries with `.limit(40..100)`, strict listener disposal on switch/background. |
| **Firebase AI Logic (`gemini-4-hydrogen` + `gemini-3.5-flash-lite`)** | Active | Free-tier eligible models; App Check enforced | Bounded execution (1 primary + max 1 fallback), `maxOutputTokens = 4096`, in-flight button lock, `clientRequestId` deduplication. Paid models (`gemini-4-argon`, `gemini-nano-banana-2.1`) strictly avoided. |
| **Local Logo Storage & Poster Export** | Active | $0 (Device `filesDir` & `cacheDir`) | 8 MB import cap, 512px logo downsampling, automatic orphan cleanup, cache export sweep (max 5 files). |
| **Firebase Cloud Storage** | **NOT Provisioned** | **Requires Blaze Billing Plan** | Deferred until explicit user approval; `RemoteAssetStorageAdapter` also supports Cloudflare R2 (zero egress) / MinIO. |
| **Official Social APIs / Backend Hosting / Video Rendering** | **NOT Provisioned** | External cloud/API fees (e.g., X API tiers, WhatsApp conversation fees, server compute) | Isolated behind unconfigured Phase 2 interfaces. |

---

## 3. Open-Source Licensing & External Dependency Risk Register

| Dependency / Category | License / Policy | Risk Level | Mitigation |
| --- | --- | --- | --- |
| **Android Jetpack, Kotlin, Coroutines, Material 3, Firebase Android SDKs, Coil** | Apache-2.0 | Low | Commercial SaaS friendly; preserve standard `NOTICE` attributions. |
| **Locally Bundled Google Fonts (`Playfair Display`, `Plus Jakarta Sans`, `JetBrains Mono`)** | SIL Open Font License 1.1 (OFL-1.1) | Low | Commercial embedding permitted; never resell font files standalone. |
| **Future Reels Video Pipeline (FFmpeg / libx264)** | **LGPL v2.1 / GPL v2+** | **High** | **Never bundle GPL builds in the Android APK.** Run strictly in isolated backend container workers or use platform `Media3 Transformer` (Apache-2.0) on Android. |
| **Meta / LinkedIn / WhatsApp / X Social APIs** | Proprietary Platform Developer Policies | Medium–High | Require business verification, App Review, official OAuth tokens stored server-side, and human-in-the-loop approval. Never use unofficial scrapers. |
| **Lunar / Regional Festival Dates** | Calendar accuracy & regional variance (e.g., Tamil Panchanga vs. North India vs. Hijri moon sighting) | Medium | Explicit `dateType`, `dateSource`, `verificationStatus` fields; unverified festivals can never auto-publish. |

---

## 4. Unresolved Technical Decisions (For Antigravity Evaluation)

1. **Remote Object Storage Provider**: Choose between **Cloudflare R2** (S3-compatible, zero egress), **self-hosted MinIO**, or **Firebase Cloud Storage** (Blaze plan) before implementing `RemoteAssetStorageAdapter`.
2. **Backend Stack & Hosting**: Select Phase 2 backend runtime (e.g., Ktor/Kotlin for shared domain validation vs. TypeScript/Fastify/Cloud Run) and database topology (Firestore Admin SDK vs. PostgreSQL + Firestore sync).
3. **Production App Check Migration**: Confirm Play Console linkage timeline to swap release `RecaptchaEnterprise` path for `PlayIntegrityAppCheckProviderFactory`.
4. **Festival Data Provider**: Decide whether annual `VARIABLE_LUNAR_REGIONAL` dates are curated via a versioned JSON feed maintained by admins or integrated with a licensed regional calendar API.
5. **Reels Rendering Architecture**: Decide between on-device Apache-2.0 `Media3 Transformer` (zero server GPU cost) vs. cloud worker rendering (consistent cross-platform web + mobile output).
