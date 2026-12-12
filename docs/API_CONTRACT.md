# BrandFlow AI — Phase 2 Backend API Contract Proposal

In Phase 1, BrandFlow AI operates directly against owner-scoped Firebase Firestore and Firebase AI Logic to stay serverless and Spark-tier compatible. When Antigravity introduces a trusted backend API (for web/mobile parity, collaborative RBAC, presigned object storage, server-verified audits, and official social publishing), all endpoints should adhere to the contract below.

## 1. Conventions
- **Base Path**: `/api/v1`
- **Authentication**: `Authorization: Bearer <Firebase ID Token>` + `X-Firebase-AppCheck: <App Check Token>`
- **Tenant Scoping**: Explicit `{businessId}` path parameter verified server-side against `members/{uid}` RBAC table.
- **Optimistic Concurrency**: Draft mutations require `If-Match: "<version>"` (or `expectedVersion` in JSON body) and return `409 Conflict` with `{ "currentVersion": N }` on stale writes.
- **Idempotency**: Creation/generation/publish endpoints require `Idempotency-Key: <clientRequestId>`.

---

## 2. Core Endpoints

### Workspaces & Brand Memory
| Method | Endpoint | Purpose |
| --- | --- | --- |
| `GET` | `/api/v1/businesses` | List business workspaces the authenticated user owns or belongs to. |
| `POST` | `/api/v1/businesses` | Create a new business workspace and assign `OWNER` membership. |
| `GET` | `/api/v1/businesses/{businessId}/brand` | Fetch Brand Memory guidelines and verified remote asset metadata. |
| `PUT` | `/api/v1/businesses/{businessId}/brand` | Update Brand Memory (rejects `content://`/`file://` URIs). |

### Presigned Remote Media Storage (S3 / Cloudflare R2 / MinIO)
| Method | Endpoint | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/businesses/{businessId}/assets/upload-url` | Issue short-lived presigned PUT URL (enforces MIME type, size cap, tenant prefix). |
| `POST` | `/api/v1/businesses/{businessId}/assets/{assetId}/commit` | Verify uploaded object checksum (`sha256`) and persist `RemoteCloudAsset` metadata. |
| `DELETE` | `/api/v1/businesses/{businessId}/assets/{assetId}` | Delete remote asset and record `SERVER_VERIFIED` audit event. |

### Campaign Drafts, AI Generation & Atomic Approvals
| Method | Endpoint | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/businesses/{businessId}/drafts/generate` | Server-side AI orchestration with `Idempotency-Key`, bounded fallback, and `BrandClaimGuard`. |
| `PATCH` | `/api/v1/businesses/{businessId}/drafts/{draftId}` | Edit draft content (requires `expectedVersion` + editable state; increments `version`). |
| `POST` | `/api/v1/businesses/{businessId}/drafts/{draftId}/transitions` | Transition status (`PENDING_APPROVAL`, `APPROVED`, `CHANGES_REQUESTED`) with exact `expectedVersion` and `SERVER_VERIFIED` audit log. **Never publishes as a side effect.** |

### Official Social Publishing & Analytics (Phase 2+)
| Method | Endpoint | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/businesses/{businessId}/channels/{platform}/oauth/start` | Initiate official OAuth2 flow (Meta Graph, LinkedIn, WhatsApp Cloud, X v2). |
| `POST` | `/api/v1/businesses/{businessId}/publish-jobs` | Schedule/publish an `APPROVED` draft (checks festival `verificationStatus != UNVERIFIED_NEEDS_REVIEW`). |
| `GET` | `/api/v1/businesses/{businessId}/analytics/summary` | Return real verified platform metrics or `{ "status": "NOT_CONNECTED" }`. |
| `GET` | `/api/v1/businesses/{businessId}/audit-logs` | Paginated timeline distinguishing `CLIENT_APPEND_ONLY` vs. `SERVER_VERIFIED` records. |
