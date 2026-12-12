# BrandFlow AI — Database Design

## 1. Named Firestore Database

BrandFlow AI uses a dedicated named Firestore database configured in `app/src/main/res/values/firebase_applet_config.xml`:

- **Project ID**: `gen-lang-client-0016885675`
- **Database ID**: `ai-studio-android-brandflo-437a99f6-fab2-4470-862c-661010575c19`
- **Access Pattern**: Always instantiated via `FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))`.

---

## 2. Phase 1 Owner-Scoped Tenant Hierarchy

Collaborative multi-user membership is intentionally deferred to Phase 2+. In Phase 1, every business tenant and sub-resource is strictly nested under the authenticated owner UID:

```text
users/{uid}/
└── businesses/{businessId}                       # BusinessWorkspace
    ├── brand/guideline                           # BrandGuideline (singleton per business)
    ├── drafts/{draftId}                          # CampaignDraft (versioned, workflow-governed)
    ├── events/{eventId}                          # MarketingEvent (custom business events)
    └── auditLogs/{logId}                         # AuditLogEntry (CLIENT_APPEND_ONLY, immutable)
```

---

## 3. Collection Schemas & Key Invariants

### `businesses/{businessId}`
- `ownerUid: String` (immutable, must equal path `{uid}` and `request.auth.uid`)
- `name: String` (2–80 chars), `industry: String` (2–60 chars), `region: String` (2–60 chars)
- `automationMode: String` (`"MANUAL"` or `"APPROVAL_REQUIRED"` only — `"AUTONOMOUS"` is rejected by rules)
- `createdAt`, `updatedAt`: `Timestamp` (non-future)

### `brand/guideline`
- `ownerUid`, `businessId` (must match document path)
- `tagline`, `voiceTone`, `targetAudience`, `primaryColorHex` (`^#[0-9A-Fa-f]{6}$`), `accentColorHex` (`^#[0-9A-Fa-f]{6}$`), `contactLine`, `bannedPhrases: List<String>` (max 25)
- Optional future cloud asset pointers: `remoteAssetId`, `remoteAssetProvider`, `remoteAssetObjectKey`, `remoteAssetChecksumSha256`
- **Hard Rule**: `content://` and `file://` URIs are strictly rejected by `firestore.rules` (`isNonLocalUriString`). Local logos live strictly in device `filesDir/brand_assets/{businessId}/`.

### `drafts/{draftId}`
- `ownerUid`, `businessId` (immutable, path-verified), `clientRequestId` (immutable deduplication key)
- Content fields: `title`, `platformTarget`, `festivalId?`, `headline`, `caption`, `ctaText`, `hashtags` (max 15), `posterTemplateId`, `explicitOfferText?`, `providerModel`
- Governance fields:
  - `status`: `DRAFT` | `PENDING_APPROVAL` | `APPROVED` | `CHANGES_REQUESTED` (created strictly as `DRAFT`)
  - `version: Long`: starts at `1`, **must increment by exactly `+1` on every content edit and every status transition**
  - `reviewerNote?`: max 500 chars
- Deletion allowed ONLY while `status` is `DRAFT` or `CHANGES_REQUESTED` (`APPROVED` and `PENDING_APPROVAL` cannot be deleted).

### `events/{eventId}`
- `ownerUid`, `businessId`, `title`, `dateIso` (`YYYY-MM-DD`)
- Festival intelligence metadata: `country`, `state`, `language`, `dateType` (`FIXED_DATE` | `VARIABLE_LUNAR_REGIONAL`), `dateSource`, `verificationStatus` (`VERIFIED_FIXED` | `YEAR_VERIFIED` | `UNVERIFIED_NEEDS_REVIEW`), `businessRelevance`, `category`, `suggestedAngle`

### `auditLogs/{logId}`
- `ownerUid`, `businessId`, `actorUid` (must equal `request.auth.uid`)
- `trustOrigin`: must equal `"CLIENT_APPEND_ONLY"` on client writes (`"SERVER_VERIFIED"` is blocked from client SDKs)
- `action`, `targetType`, `targetId`, `fromStatus?`, `toStatus?`, `draftVersion?`, `summary`, `createdAt`
- **Immutable**: `allow update, delete: if false;`

---

## 4. Phase 2 Collaborative Multi-User RBAC Migration Blueprint

When Antigravity introduces multi-user agency/team collaboration in Phase 2:
1. Promote tenants to top-level `businesses/{businessId}` with a `members/{uid}` subcollection storing `{ role: "OWNER" | "EDITOR" | "APPROVER" | "VIEWER", invitedBy, joinedAt }`.
2. Replace `isOwner(uid)` rule helpers with `hasBusinessRole(businessId, allowedRoles)` backed by `exists(...)` / `get(...)` lookups or Firebase Auth custom claims refreshed via backend.
3. Require backend-mediated membership invites and role mutations so no client can self-escalate to `APPROVER` or `OWNER`.
4. Maintain identical `version++` optimistic concurrency and transition rules so concurrent editors/approvers across devices never overwrite each other.
