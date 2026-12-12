# BrandFlow AI — System Architecture & Trade-Offs

## 1. High-Level Architectural Style: Modular Monolith (Mobile-First Foundation)

BrandFlow AI uses a **Clean Modular Monolith** packaged inside the Android app under `com.example.brandflow`:

```text
com.example.brandflow/
├── domain/          # Pure Kotlin business contracts, models, state machines, guardrails, renderers
│   ├── model/       # TenantModels, BrandAssetRef (strict URI/storage separation)
│   ├── approval/    # ApprovalStateMachine (transition graph + universal version concurrency)
│   ├── ai/          # AiContentProvider, AiModelConfig, AiDraftValidator, BrandClaimGuard
│   ├── festival/    # FestivalCatalog (fixed vs variable lunar/regional intelligence)
│   ├── poster/      # DeterministicPosterRenderer (Android Canvas 1:1 & 4:5)
│   └── adapters/    # Replaceable Phase 2 contracts (Social, Reels, Analytics, Remote Storage)
├── data/            # Concrete Phase 1 infrastructure adapters
│   ├── firebase/    # AppCheckInitializer, FirestoreErrorHandler
│   ├── auth/        # GoogleAuthHelper (Jetpack Credential Manager)
│   ├── storage/     # LocalBrandAssetStore (durable filesDir/brand_assets/)
│   ├── ai/          # FirebaseAiContentProvider (bounded single fallback + schema validation)
│   └── repository/  # BrandFlowRepository (owner-scoped named Firestore + atomic transactions)
└── ui/              # Jetpack Compose Editorial Studio UI + StateFlow ViewModel
    ├── BrandFlowViewModel.kt
    ├── BrandFlowApp.kt
    └── screens/     # Auth, Workspaces/Brand, Studio/Poster, Calendar/Approvals
```

---

## 2. Core Architectural Trade-Offs

| Decision Area | Phase 1 Choice | Rationale | Phase 2+ Evolution Path |
| --- | --- | --- | --- |
| **System Topology** | Modular monolith inside Android client + Firebase Firestore & AI Logic | Fastest zero-ops foundation on Spark tier; strict package seams allow extracting services later without rewrites. | Introduce a thin TypeScript/Kotlin backend API for server-verified audits, OAuth token vaults, scheduled publishing, and presigned media uploads. |
| **Multi-Tenancy Model** | Owner-scoped path `users/{uid}/businesses/{businessId}/...` | Zero-trust rules with `request.auth.uid == uid` prevent cross-tenant leakage with zero server code. | Migrate to top-level `businesses/{businessId}` + `members/{uid}` RBAC once collaborative agencies/teams are built. |
| **AI Content Layer** | `AiContentProvider` interface backed by Firebase AI Logic (`gemini-4-hydrogen` + single fallback `gemini-3.5-flash-lite`) | No client API keys; App Check attestation; strict JSON schema + `BrandClaimGuard` prevent fabricated claims. | Swap or route through backend AI gateway (OpenAI/Anthropic/vLLM/Gemini) implementing the same `AiContentProvider` contract. |
| **Poster Generation** | Deterministic Android Canvas renderer | Guarantees 100% accurate business names, verified contact lines, hex brand colors, and logos with zero garbled AI text and zero paid image-generation billing. | Optional Phase 2 background art layer composited underneath the deterministic typography/logo layer. |
| **Image & Asset Storage** | Four-tier `BrandAssetRef` separation: `TransientPickerUri` → durable `filesDir/brand_assets/` → disposable `cacheDir/poster_exports/` → future `RemoteCloudAsset` | Avoids persisting broken Photo Picker `content://` URIs and avoids provisioning paid Blaze Cloud Storage before approval. | Implement `RemoteAssetStorageAdapter` backed by Cloudflare R2 / MinIO / S3 / Firebase Storage via backend presigned URLs. |
| **Audit Logging** | Atomic transaction writes tagged `CLIENT_APPEND_ONLY` with immutable rules (`update/delete: false`) | Provides real, queryable change history while staying honest about client trust boundaries. | Move publishing, OAuth, billing, and RBAC audit writes to trusted backend emitting `SERVER_VERIFIED` records. |
| **Draft Concurrency** | Universal monotonic `version: Long` checked on **every** content edit AND every approval transition | Prevents lost updates and guarantees reviewers approve the exact content version they inspected. | Keep identical optimistic locking (`If-Match` / `expectedVersion`) on Phase 2 REST APIs. |

---

## 3. Replaceable Open-Source & Standards-First Strategy

- **Media Storage (`RemoteAssetStorageAdapter`)**: Designed around standard S3-compatible object keys and SHA-256 checksums (works with MinIO, Cloudflare R2, AWS S3, or GCS).
- **AI Execution (`AiContentProvider`)**: Decoupled from Firebase SDK types; domain layer consumes only pure Kotlin `AiCampaignBrief` and `AiResult`.
- **Social Channels (`SocialPublishingAdapter`)**: Restricted strictly to official platform APIs (Meta Graph API, LinkedIn Marketing API, WhatsApp Business Cloud API, X API v2) via backend OAuth — zero scraping or unauthorized automation.
- **Reels Video Pipeline (`ReelsMediaPipelineAdapter`)**: Isolated behind an async job contract so server-side workers (e.g., Remotion/FFmpeg in isolated licensed containers) can be evaluated without tainting the Android APK license.
