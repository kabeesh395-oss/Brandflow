# BrandFlow AI — Testing Strategy & Quality Gate Checklist

## 1. Testing Pyramid in Phase 1

1. **Pure JVM Domain Unit Tests (`BrandFlowDomainUnitTest.kt`)**
   - `ApprovalStateMachine`: valid transition graph, unauthorized skips (`DRAFT → APPROVED`, `CHANGES_REQUESTED → APPROVED`), edit/delete locks during `PENDING_APPROVAL` / `APPROVED`, `AUTONOMOUS_PUBLISHING_SIDE_EFFECT_ENABLED == false`.
   - Universal Draft Concurrency: stale `expectedVersion` rejected on both content edits (`StaleDraftVersionException`) and approval validation.
   - `BrandClaimGuard`: blocks banned phrases, invented currency prices, invented percentage discounts, promo formulas, and unverified emails/URLs/phones; allows explicit user-supplied offers and verified Brand Memory contact details.
   - `FestivalCatalog`: separates `FIXED_DATE` vs. `VARIABLE_LUNAR_REGIONAL` events and enforces manual date verification / zero auto-publish on unverified festivals.
   - `BrandAssetRef` & `AiDraftValidator`: rejects `content://` and `file://` schemes in `RemoteCloudAsset`; validates field bounds and hashtag normalization.

2. **Robolectric Integration Tests (`BrandFlowIntegrationRobolectricTest.kt`, `@Config(sdk = [36])`)**
   - `FirebaseAiContentProvider` (with injected `StructuredAiModelInvoker`): primary success, single bounded fallback on HTTP 503 (`invocations == 2`), zero fallback on HTTP 403 App Check error (`invocations == 1`), malformed JSON rejection without fake success, quota exceeded handling after bounded fallback, and `BrandClaimGuard` rejection even when JSON schema passes.
   - `LocalBrandAssetStore`: verifies logos are stored in durable `filesDir` (never `cacheDir`), corrupted imports fail safely while preserving prior valid logo, missing files return `null` gracefully, and orphaned business folders are cleaned up.
   - `DeterministicPosterRenderer`: renders all 3 templates across `1:1` and `4:5` dimensions with logo bitmap and exports PNG into disposable `cacheDir/poster_exports/`.

3. **Robolectric Compose UI Tests (`BrandFlowUiRobolectricTest.kt`, `@Config(sdk = [36])`)**
   - Verifies `WorkspacesBrandScreen` workspace switching, Brand Memory form, and durable local logo disclosure.
   - Verifies `FestivalCalendarScreen` fixed vs. variable lunar/regional filtering.
   - Verifies `ApprovalsAuditScreen` draft version badge, approval controls, and honest `CLIENT_APPEND_ONLY` trust notice.

4. **Firestore Emulator Zero-Trust Security Rules Tests (`firestore.test.js`)**
   - Unauthenticated denial across all paths.
   - Owner workspace CRUD, cross-user read/write/update/delete denial, ghost field rejection, future timestamp rejection, `AUTONOMOUS` mode rejection.
   - Brand Memory path parity, valid cloud object key acceptance, and `content://` / `file://` / `logoUri` rejection.
   - Universal draft `version++` concurrency, stale concurrent edit rejection, stale approval rejection, unauthorized state skip rejection, edit lock during `PENDING_APPROVAL`, and `APPROVED` delete denial.
   - `CLIENT_APPEND_ONLY` audit log enforcement, `SERVER_VERIFIED` & `actorUid` spoofing denial, and update/delete immutability.
   - Marketing event date format & cross-business isolation validation.

---

## 2. Final Quality Gate Matrix (`G-01` – `G-08`)

| Gate | Description | Environment | Status |
| --- | --- | --- | --- |
| **G-01** | Android Debug Compilation (`compile_applet`) | AI Studio | Verified in Phase 1 |
| **G-02** | JVM Domain Unit Tests + Robolectric Integration Tests (`:app:testDebugUnitTest`) | AI Studio | Verified in Phase 1 |
| **G-03** | Firestore Emulator Security Rules Tests (`node --test firestore.test.js`) | AI Studio | Verified in Phase 1 |
| **G-04** | Robolectric Compose UI Tests (`BrandFlowUiRobolectricTest`) | AI Studio | Verified in Phase 1 |
| **G-05** | Dependency, Security & License Review (no hardcoded secrets, no anonymous auth, Apache-2.0/OFL-1.1 audit) | AI Studio | Verified in Phase 1 |
| **G-06** | README & Architecture Documentation Verification | AI Studio | Verified in Phase 1 |
| **G-07** | Live Device / Physical Emulator QA (Google Sign-In round-trip, live Gemini streaming + App Check debug token, Photo Picker & Share Sheet end-to-end) | **Pending Antigravity Verification** | Cannot execute in headless AI Studio container (no ADB/emulator access) |
| **G-08** | Production Release Verification (Play Integrity attestation, release signing, explicit approval + deployment of `firestore.rules` to live project) | **Pending Antigravity Verification** | Intentionally gated on explicit user approval & Play Console linkage |
