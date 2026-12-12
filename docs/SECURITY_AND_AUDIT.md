# BrandFlow AI — Security, Audit Trust Boundaries & App Check Release Guide

## 1. Zero-Trust Firestore Rules Model

All Firestore rules live in `/firestore.rules` (paired with `/firebase-blueprint.json` and verified by `/firestore.test.js`):
- **Default Deny**: Catch-all `match /{document=**} { allow read, write: if false; }`.
- **Authenticated Owner Isolation**: Every path under `/users/{uid}/businesses/{businessId}/...` requires `request.auth != null && request.auth.uid == uid`.
- **Path-to-Payload Parity**: Every document validates `ownerUid == uid` and `businessId == businessId` to block cross-tenant or cross-business injection.
- **Allowlisted Keys Only**: `hasOnly(...)` blocks ghost fields, shadow writes, and unallowed `logoUri` fields.
- **Universal Optimistic Concurrency**: Every draft mutation (content edits AND workflow transitions) requires `request.resource.data.version == resource.data.version + 1`.
- **Listener Disposal**: `BrandFlowRepository` uses `callbackFlow` with `awaitClose { registration.remove() }`, and `BrandFlowViewModel` uses `flatMapLatest` over `(userUid, activeBusinessId)` so switching accounts or workspaces immediately cancels and removes prior Firestore snapshot listeners.

---

## 2. Honest Audit Trust Boundary (`CLIENT_APPEND_ONLY` vs. `SERVER_VERIFIED`)

**Important Security Principle**: Client-created audit records in Firestore are **NOT tamper-proof** against a malicious authenticated owner who invokes the Firestore API directly with their own ID token.

| Property | Phase 1 (`CLIENT_APPEND_ONLY`) | Phase 2+ (`SERVER_VERIFIED`) |
| --- | --- | --- |
| **Writer** | Android client SDK inside atomic Firestore transaction | Trusted backend service using Firebase Admin SDK |
| **Rules Enforcement** | `actorUid == request.auth.uid`, `ownerUid == uid`, `trustOrigin == 'CLIENT_APPEND_ONLY'`, `allow update, delete: if false` | Client SDKs strictly blocked from writing `trustOrigin == 'SERVER_VERIFIED'` |
| **What it guarantees** | Historical records cannot be edited/deleted after creation; accidental client regressions and cross-user tampering are prevented. | Cryptographically trusted, non-repudiable server timeline independent of client device integrity. |

### Events That MUST Require a Trusted Backend (`SERVER_VERIFIED`) in Phase 2+
1. External social media publishing attempts, retries, cancellations, and platform post IDs.
2. OAuth channel connections, token refreshes, and revocations (Meta, LinkedIn, WhatsApp, X).
3. Team membership invitations, role changes (RBAC), and workspace ownership transfers.
4. Billing/subscription plan changes, quota overrides, and cloud storage presigned URL issuance.
5. Compliance-grade approval sign-offs for regulated teams.

---

## 3. App Check: Strict Debug vs. Release Separation

`AppCheckInitializer.kt` enforces strict build-type separation:

- **Debug Builds (`BuildConfig.DEBUG == true`)**:
  - Uses `DebugAppCheckProviderFactory.getInstance()`.
  - Reads `FIREBASE_APPCHECK_DEBUG_TOKEN` from launch Intent extras (when provided) and persists it synchronously via `.commit()` in `MainActivity.onCreate()` **before** `setContent {}` or any `Firebase.ai` / Firestore usage.
- **Release Builds (`BuildConfig.DEBUG == false`)**:
  - Never installs `DebugAppCheckProviderFactory`.
  - Currently wired to `RecaptchaEnterpriseAppCheckProviderFactory` (present in the project template) when `recaptcha_site_key` is configured, and prepared for **Play Integrity** in production Android distribution.

### Production Play Integrity Setup Checklist (Antigravity Release Gate)
Before shipping a production Play Store build:
1. Add `com.google.firebase:firebase-appcheck-playintegrity` to `gradle/libs.versions.toml` and `app/build.gradle.kts`.
2. Replace the release branch in `AppCheckInitializer.kt` with `PlayIntegrityAppCheckProviderFactory.getInstance()`.
3. Link the Google Play Console app (`com.aistudio.brandflow.mzkpqr`) to Firebase project `gen-lang-client-0016885675`.
4. Register both the **Upload Key SHA-256** and **Play App Signing SHA-256** fingerprints in Firebase Project Settings.
5. Enable the **Google Play Integrity API** in Google Cloud Console for `gen-lang-client-0016885675`.
6. Monitor App Check metrics in Firebase Console before toggling **Enforced** mode for Firebase AI Logic and Cloud Firestore.
7. **Never weaken production App Check enforcement for development convenience.**

---

## 4. Production Deployment Gate

- **Live Firestore Rules NOT Deployed Yet**: Per Phase 1 governance, `firestore.rules` has been tested locally against the Firestore Emulator (`firestore.test.js`) but has **NOT** been deployed to `gen-lang-client-0016885675` automatically. Deploy only after explicit owner approval via Firebase CLI or approved RPC workflow.
- **Zero Hardcoded Secrets**: Verified via repository grep (no API keys, no hardcoded Web Client IDs, no anonymous auth fallback).
