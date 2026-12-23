package com.example.brandflow.data.repository

import android.content.Context
import com.example.R
import com.example.brandflow.data.firebase.OperationType
import com.example.brandflow.data.firebase.handleFirestoreError
import com.example.brandflow.domain.approval.ApprovalStateMachine
import com.example.brandflow.domain.approval.ConcurrencyValidationResult
import com.example.brandflow.domain.approval.StaleDraftVersionException
import com.example.brandflow.domain.approval.TransitionValidationResult
import com.example.brandflow.domain.model.AuditAction
import com.example.brandflow.domain.model.AuditLogEntry
import com.example.brandflow.domain.model.AuditTargetType
import com.example.brandflow.domain.model.AuditTrustOrigin
import com.example.brandflow.domain.model.AutomationMode
import com.example.brandflow.domain.model.BrandAssetRef
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.BusinessWorkspace
import com.example.brandflow.domain.model.CampaignDraft
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.DraftStatus
import com.example.brandflow.domain.model.FestivalDateType
import com.example.brandflow.domain.model.FestivalVerificationStatus
import com.example.brandflow.domain.model.MarketingEvent
import com.example.brandflow.domain.model.PosterTemplateId
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class DraftContentEditInput(
    val draftId: String,
    val expectedVersion: Long,
    val title: String,
    val platform: CampaignPlatform,
    val headline: String,
    val caption: String,
    val ctaText: String,
    val hashtags: List<String>,
    val posterTemplateId: PosterTemplateId,
    val explicitOfferText: String? = null,
    val festivalId: String? = null
)

/**
 * Owner-scoped Firestore repository backed exclusively by the provisioned named database
 * (R.string.firestore_database_id — never default).
 *
 * Security & Concurrency Invariants:
 * - Never self-authenticates; requires an active Google Sign-In UID via requireUserId().
 * - Every draft content edit AND every approval transition runs inside a Firestore runTransaction
 *   with optimistic expectedVersion checks and atomic CLIENT_APPEND_ONLY audit log creation.
 * - Draft creation uses deterministic document ID derived from clientRequestId to prevent duplicates.
 * - Never persists Android Photo Picker content:// URIs or local file:// paths.
 */
class BrandFlowRepository(
    private val db: FirebaseFirestore
) : BrandFlowStore {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Sign-In is required before accessing BrandFlow cloud data.")

    private fun businessesCol(uid: String) =
        db.collection("users").document(uid).collection("businesses")

    private fun businessDoc(uid: String, businessId: String) =
        businessesCol(uid).document(businessId)

    private fun brandDoc(uid: String, businessId: String) =
        businessDoc(uid, businessId).collection("brand").document("guideline")

    private fun draftsCol(uid: String, businessId: String) =
        businessDoc(uid, businessId).collection("drafts")

    private fun eventsCol(uid: String, businessId: String) =
        businessDoc(uid, businessId).collection("events")

    private fun auditLogsCol(uid: String, businessId: String) =
        businessDoc(uid, businessId).collection("auditLogs")

    // =========================================================================
    // Real-time Scoped Observations (disposed cleanly when Flow collector cancels)
    // =========================================================================

    override fun observeBusinesses(ownerUid: String): Flow<List<BusinessWorkspace>> = flow {
        require(ownerUid.isNotBlank()) { "Owner UID must not be blank." }
        val path = "users/$ownerUid/businesses"
        emitAll(
            businessesCol(ownerUid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusinessWorkspace::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> handleStreamError(error, ownerUid, path) }
        )
    }

    override fun observeBrandGuideline(ownerUid: String, businessId: String): Flow<BrandGuideline?> = flow {
        require(ownerUid.isNotBlank() && businessId.isNotBlank())
        val path = "users/$ownerUid/businesses/$businessId/brand/guideline"
        emitAll(
            brandDoc(ownerUid, businessId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        BrandGuideline::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> handleStreamError(error, ownerUid, path) }
        )
    }

    override fun observeDrafts(ownerUid: String, businessId: String): Flow<List<CampaignDraft>> = flow {
        require(ownerUid.isNotBlank() && businessId.isNotBlank())
        val path = "users/$ownerUid/businesses/$businessId/drafts"
        emitAll(
            draftsCol(ownerUid, businessId)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CampaignDraft::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> handleStreamError(error, ownerUid, path) }
        )
    }

    override fun observeCustomEvents(ownerUid: String, businessId: String): Flow<List<MarketingEvent>> = flow {
        require(ownerUid.isNotBlank() && businessId.isNotBlank())
        val path = "users/$ownerUid/businesses/$businessId/events"
        emitAll(
            eventsCol(ownerUid, businessId)
                .orderBy("dateIso", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        MarketingEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> handleStreamError(error, ownerUid, path) }
        )
    }

    override fun observeAuditLogs(ownerUid: String, businessId: String): Flow<List<AuditLogEntry>> = flow {
        require(ownerUid.isNotBlank() && businessId.isNotBlank())
        val path = "users/$ownerUid/businesses/$businessId/auditLogs"
        emitAll(
            auditLogsCol(ownerUid, businessId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        AuditLogEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> handleStreamError(error, ownerUid, path) }
        )
    }

    private fun handleStreamError(error: Throwable, uid: String, path: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
        throw error
    }

    // =========================================================================
    // Business Workspace Mutations
    // =========================================================================

    override suspend fun createBusiness(
        name: String,
        industry: String,
        region: String,
        automationMode: AutomationMode
    ): Result<String> {
        var path = "users/unauthenticated/businesses"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim()
            val cleanIndustry = industry.trim()
            val cleanRegion = region.trim()
            require(cleanName.length in 2..80) { "Business name must be 2–80 characters." }
            require(cleanIndustry.length in 2..60) { "Industry must be 2–60 characters." }
            require(cleanRegion.length in 2..60) { "Region must be 2–60 characters." }

            val businessId = workspaceIdentityId(cleanName, cleanIndustry, cleanRegion)
            val bizRef = businessDoc(uid, businessId)
            val guidelineRef = brandDoc(uid, businessId)
            val logRef = auditLogsCol(uid, businessId).document("log_workspace_created")
            path = bizRef.path

            val bizPayload = mapOf(
                "ownerUid" to uid,
                "name" to cleanName,
                "industry" to cleanIndustry,
                "region" to cleanRegion,
                "automationMode" to automationMode.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            // Child creation rules require an already committed parent. Read before create
            // so concurrent submissions converge without overwriting that parent.
            db.runTransaction { transaction ->
                if (!transaction.get(bizRef).exists()) transaction.set(bizRef, bizPayload)
                Unit
            }.await()

            val defaultBrandPayload = mapOf(
                "ownerUid" to uid,
                "businessId" to businessId,
                "tagline" to "",
                "voiceTone" to "Clear, modern, trustworthy",
                "targetAudience" to "",
                "primaryColorHex" to "#665EF3",
                "accentColorHex" to "#12B76A",
                "contactLine" to "",
                "bannedPhrases" to emptyList<String>(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val auditPayload = buildClientAuditPayload(
                uid = uid,
                businessId = businessId,
                action = AuditAction.WORKSPACE_CREATED,
                targetType = AuditTargetType.WORKSPACE,
                targetId = businessId,
                summary = "Created owner-scoped workspace \"$cleanName\" (${automationMode.displayName})."
            )
            // A retry after an interrupted setup repairs missing children only. Reads must
            // precede writes in a Firestore transaction; preserve any edited Brand Memory.
            db.runTransaction { transaction ->
                val missingGuideline = !transaction.get(guidelineRef).exists()
                val missingAudit = !transaction.get(logRef).exists()
                if (missingGuideline) transaction.set(guidelineRef, defaultBrandPayload)
                if (missingAudit) transaction.set(logRef, auditPayload)
                Unit
            }.await()

            Result.success(businessId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateAutomationMode(
        businessId: String,
        automationMode: AutomationMode
    ): Result<Unit> {
        var path = "users/unauthenticated/businesses/$businessId"
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank())
            val bizRef = businessDoc(uid, businessId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = bizRef.path

            db.runBatch { batch ->
                batch.update(
                    bizRef,
                    mapOf(
                        "automationMode" to automationMode.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    logRef,
                    buildClientAuditPayload(
                        uid = uid,
                        businessId = businessId,
                        action = AuditAction.WORKSPACE_UPDATED,
                        targetType = AuditTargetType.WORKSPACE,
                        targetId = businessId,
                        summary = "Updated workspace governance to ${automationMode.displayName}."
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // =========================================================================
    // Brand Memory Mutations (Strict Prohibition on content:// / file:// URIs)
    // =========================================================================

    override suspend fun saveBrandGuideline(
        businessId: String,
        tagline: String,
        voiceTone: String,
        targetAudience: String,
        primaryColorHex: String,
        accentColorHex: String,
        contactLine: String,
        bannedPhrases: List<String>,
        remoteAsset: BrandAssetRef.RemoteCloudAsset?
    ): Result<Unit> {
        var path = "users/unauthenticated/businesses/$businessId/brand/guideline"
        return try {
            val uid = requireUserId()
            val cleanTagline = tagline.trim().take(140)
            val cleanVoice = voiceTone.trim()
            val cleanAudience = targetAudience.trim().take(180)
            val cleanPrimary = primaryColorHex.trim().uppercase()
            val cleanAccent = accentColorHex.trim().uppercase()
            val cleanContact = contactLine.trim().take(140)
            val cleanBanned = bannedPhrases.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20)

            require(cleanVoice.length in 2..80) { "Brand voice must be 2–80 characters." }
            require(HEX_COLOR_REGEX.matches(cleanPrimary)) { "Primary color must be a 6-digit hex code like #242B6E." }
            require(HEX_COLOR_REGEX.matches(cleanAccent)) { "Accent color must be a 6-digit hex code like #E25845." }

            val ref = brandDoc(uid, businessId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = ref.path

            val payload = mutableMapOf<String, Any?>(
                "ownerUid" to uid,
                "businessId" to businessId,
                "tagline" to cleanTagline,
                "voiceTone" to cleanVoice,
                "targetAudience" to cleanAudience,
                "primaryColorHex" to cleanPrimary,
                "accentColorHex" to cleanAccent,
                "contactLine" to cleanContact,
                "bannedPhrases" to cleanBanned,
                "remoteAssetId" to remoteAsset?.assetId,
                "remoteAssetProvider" to remoteAsset?.provider,
                "remoteAssetObjectKey" to remoteAsset?.objectKey,
                "remoteAssetChecksumSha256" to remoteAsset?.checksumSha256,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.runBatch { batch ->
                batch.set(ref, payload)
                batch.set(
                    logRef,
                    buildClientAuditPayload(
                        uid = uid,
                        businessId = businessId,
                        action = AuditAction.BRAND_MEMORY_UPDATED,
                        targetType = AuditTargetType.BRAND_MEMORY,
                        targetId = "guideline",
                        summary = "Updated Brand Memory palette ($cleanPrimary / $cleanAccent) and guidelines."
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // =========================================================================
    // Campaign Draft Creation (Idempotent), Versioned Edits & Atomic Approvals
    // =========================================================================

    /**
     * Creates a new CampaignDraft idempotently using a deterministic document ID derived from
     * clientRequestId so double-taps or retries cannot create duplicate drafts.
     */
    override suspend fun createDraftIdempotent(
        businessId: String,
        clientRequestId: String,
        title: String,
        platform: CampaignPlatform,
        headline: String,
        caption: String,
        ctaText: String,
        hashtags: List<String>,
        posterTemplateId: PosterTemplateId,
        providerModel: String,
        explicitOfferText: String?,
        festivalId: String?
    ): Result<String> {
        var path = "users/unauthenticated/businesses/$businessId/drafts"
        return try {
            val uid = requireUserId()
            val safeReqId = clientRequestId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
            require(safeReqId.length >= 4) { "Invalid clientRequestId." }

            val cleanTitle = title.trim()
            val cleanHeadline = headline.trim()
            val cleanCaption = caption.trim()
            val cleanCta = ctaText.trim()
            val cleanTags = hashtags.map { it.trim() }.filter { it.isNotEmpty() }.take(15)
            val cleanProvider = providerModel.trim().take(80).ifBlank { "MANUAL_AUTHOR" }
            val cleanOffer = explicitOfferText?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanFestivalId = festivalId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }

            require(cleanTitle.length in 2..120) { "Title must be 2–120 characters." }
            require(cleanHeadline.length in 2..140) { "Headline must be 2–140 characters." }
            require(cleanCaption.length in 5..2200) { "Caption must be 5–2200 characters." }
            require(cleanCta.length in 2..80) { "CTA must be 2–80 characters." }

            val draftId = "draft_$safeReqId"
            val draftRef = draftsCol(uid, businessId).document(draftId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = draftRef.path

            val payload = mutableMapOf<String, Any?>(
                "ownerUid" to uid,
                "businessId" to businessId,
                "clientRequestId" to safeReqId,
                "title" to cleanTitle,
                "platformTarget" to platform.name,
                "festivalId" to cleanFestivalId,
                "headline" to cleanHeadline,
                "caption" to cleanCaption,
                "ctaText" to cleanCta,
                "hashtags" to cleanTags,
                "posterTemplateId" to posterTemplateId.name,
                "explicitOfferText" to cleanOffer,
                "status" to DraftStatus.DRAFT.name,
                "version" to 1L,
                "providerModel" to cleanProvider,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val auditPayload = buildClientAuditPayload(
                uid = uid,
                businessId = businessId,
                action = AuditAction.DRAFT_CREATED,
                targetType = AuditTargetType.DRAFT,
                targetId = draftId,
                toStatus = DraftStatus.DRAFT,
                draftVersion = 1L,
                summary = "Created draft \"$cleanTitle\" via $cleanProvider (v1)."
            )

            db.runTransaction { txn ->
                val existingSnap = txn.get(draftRef)
                if (existingSnap.exists()) {
                    // Idempotent no-op: prevent duplicate draft creation on retry/double-tap
                    return@runTransaction draftId
                }
                txn.set(draftRef, payload)
                txn.set(logRef, auditPayload)
                draftId
            }.await()

            Result.success(draftId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Universal optimistic version check on EVERY draft content edit inside a Firestore transaction,
     * atomically incrementing version and appending a CLIENT_APPEND_ONLY DRAFT_EDITED audit entry.
     */
    override suspend fun editDraftContent(
        businessId: String,
        input: DraftContentEditInput
    ): Result<Long> {
        var path = "users/unauthenticated/businesses/$businessId/drafts/${input.draftId}"
        return try {
            val uid = requireUserId()
            val cleanTitle = input.title.trim()
            val cleanHeadline = input.headline.trim()
            val cleanCaption = input.caption.trim()
            val cleanCta = input.ctaText.trim()
            val cleanTags = input.hashtags.map { it.trim() }.filter { it.isNotEmpty() }.take(15)
            val cleanOffer = input.explicitOfferText?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanFestivalId = input.festivalId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }

            require(cleanTitle.length in 2..120) { "Title must be 2–120 characters." }
            require(cleanHeadline.length in 2..140) { "Headline must be 2–140 characters." }
            require(cleanCaption.length in 5..2200) { "Caption must be 5–2200 characters." }
            require(cleanCta.length in 2..80) { "CTA must be 2–80 characters." }

            val draftRef = draftsCol(uid, businessId).document(input.draftId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = draftRef.path

            val newVersion = db.runTransaction { txn ->
                val snap = txn.get(draftRef)
                if (!snap.exists()) throw IllegalStateException("Campaign draft no longer exists.")

                val currentStatus = DraftStatus.fromRaw(snap.getString("status"))
                val actualVersion = (snap.get("version") as? Number)?.toLong() ?: 0L

                val nextVersion = ApprovalStateMachine
                    .validateContentEdit(currentStatus, input.expectedVersion, actualVersion)
                    .getOrThrow()

                val updates = mutableMapOf<String, Any>(
                    "title" to cleanTitle,
                    "platformTarget" to input.platform.name,
                    "headline" to cleanHeadline,
                    "caption" to cleanCaption,
                    "ctaText" to cleanCta,
                    "hashtags" to cleanTags,
                    "posterTemplateId" to input.posterTemplateId.name,
                    "version" to nextVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanOffer != null) updates["explicitOfferText"] = cleanOffer
                if (cleanFestivalId != null) updates["festivalId"] = cleanFestivalId

                txn.update(draftRef, updates)
                txn.set(
                    logRef,
                    buildClientAuditPayload(
                        uid = uid,
                        businessId = businessId,
                        action = AuditAction.DRAFT_EDITED,
                        targetType = AuditTargetType.DRAFT,
                        targetId = input.draftId,
                        fromStatus = currentStatus,
                        toStatus = currentStatus,
                        draftVersion = nextVersion,
                        summary = "Edited draft \"$cleanTitle\" (v${actualVersion} -> v${nextVersion})."
                    )
                )
                nextVersion
            }.await()

            Result.success(newVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomic approval transition inside a Firestore transaction:
     * validates exact expectedVersion + legal ApprovalStateMachine transition, increments version,
     * and writes CLIENT_APPEND_ONLY audit log atomically. NEVER triggers publishing.
     */
    override suspend fun transitionDraftStatus(
        businessId: String,
        draftId: String,
        expectedVersion: Long,
        targetStatus: DraftStatus,
        reviewerNote: String?
    ): Result<Long> {
        var path = "users/unauthenticated/businesses/$businessId/drafts/$draftId"
        return try {
            val uid = requireUserId()
            val draftRef = draftsCol(uid, businessId).document(draftId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = draftRef.path
            val cleanNote = reviewerNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

            val newVersion = db.runTransaction { txn ->
                val snap = txn.get(draftRef)
                if (!snap.exists()) throw IllegalStateException("Campaign draft no longer exists.")

                val currentStatus = DraftStatus.fromRaw(snap.getString("status"))
                val actualVersion = (snap.get("version") as? Number)?.toLong() ?: 0L
                val title = snap.getString("title").orEmpty().ifBlank { draftId }

                when (val versionCheck = ApprovalStateMachine.validateExpectedVersion(expectedVersion, actualVersion)) {
                    ConcurrencyValidationResult.Valid -> Unit
                    is ConcurrencyValidationResult.StaleVersion ->
                        throw StaleDraftVersionException(
                            versionCheck.expectedVersion,
                            versionCheck.actualVersion,
                            versionCheck.message
                        )
                }

                val auditAction = when (val transition = ApprovalStateMachine.validateTransition(currentStatus, targetStatus)) {
                    is TransitionValidationResult.Allowed -> transition.auditAction
                    is TransitionValidationResult.Rejected -> throw IllegalStateException(transition.reason)
                }

                val nextVersion = actualVersion + 1L
                val updates = mutableMapOf<String, Any>(
                    "status" to targetStatus.name,
                    "version" to nextVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanNote != null) {
                    updates["reviewerNote"] = cleanNote
                }

                txn.update(draftRef, updates)
                txn.set(
                    logRef,
                    buildClientAuditPayload(
                        uid = uid,
                        businessId = businessId,
                        action = auditAction,
                        targetType = AuditTargetType.DRAFT,
                        targetId = draftId,
                        fromStatus = currentStatus,
                        toStatus = targetStatus,
                        draftVersion = nextVersion,
                        summary = "Moved \"$title\" ${currentStatus.displayName} -> ${targetStatus.displayName} (v$nextVersion)."
                    )
                )
                nextVersion
            }.await()

            Result.success(newVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // =========================================================================
    // Custom Marketing Event Mutations
    // =========================================================================

    override suspend fun createCustomEvent(
        businessId: String,
        title: String,
        dateIso: String,
        country: String,
        state: String,
        language: String,
        dateType: FestivalDateType,
        dateSource: String,
        verificationStatus: FestivalVerificationStatus,
        businessRelevance: String,
        category: String,
        suggestedAngle: String
    ): Result<String> {
        var path = "users/unauthenticated/businesses/$businessId/events"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            val cleanDate = dateIso.trim()
            require(cleanTitle.length in 2..120) { "Event title must be 2–120 characters." }
            require(DATE_ISO_REGEX.matches(cleanDate)) { "Date must use YYYY-MM-DD format." }

            val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val eventRef = eventsCol(uid, businessId).document(eventId)
            val logRef = auditLogsCol(uid, businessId).document(newAuditId())
            path = eventRef.path

            val payload = mapOf(
                "ownerUid" to uid,
                "businessId" to businessId,
                "title" to cleanTitle,
                "dateIso" to cleanDate,
                "country" to country.trim().uppercase().take(16).ifBlank { "GLOBAL" },
                "state" to state.trim().take(40),
                "language" to language.trim().lowercase().take(16).ifBlank { "en" },
                "dateType" to dateType.name,
                "dateSource" to dateSource.trim().take(120).ifBlank { "Owner Custom Entry" },
                "verificationStatus" to verificationStatus.name,
                "businessRelevance" to businessRelevance.trim().take(160).ifBlank { "Custom business campaign" },
                "category" to category.trim().take(60).ifBlank { "Custom Launch" },
                "suggestedAngle" to suggestedAngle.trim().take(300).ifBlank { "Announce verified business update." },
                "createdAt" to FieldValue.serverTimestamp()
            )

            db.runBatch { batch ->
                batch.set(eventRef, payload)
                batch.set(
                    logRef,
                    buildClientAuditPayload(
                        uid = uid,
                        businessId = businessId,
                        action = AuditAction.EVENT_CREATED,
                        targetType = AuditTargetType.EVENT,
                        targetId = eventId,
                        summary = "Added custom event \"$cleanTitle\" ($cleanDate, ${verificationStatus.displayName})."
                    )
                )
            }.await()

            Result.success(eventId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun buildClientAuditPayload(
        uid: String,
        businessId: String,
        action: AuditAction,
        targetType: AuditTargetType,
        targetId: String,
        summary: String,
        fromStatus: DraftStatus? = null,
        toStatus: DraftStatus? = null,
        draftVersion: Long? = null
    ): Map<String, Any> = mutableMapOf<String, Any?>(
        "ownerUid" to uid,
        "businessId" to businessId,
        "actorUid" to uid,
        "trustOrigin" to AuditTrustOrigin.CLIENT_APPEND_ONLY.name,
        "action" to action.name,
        "targetType" to targetType.name,
        "targetId" to targetId,
        "fromStatus" to fromStatus?.name,
        "toStatus" to toStatus?.name,
        "draftVersion" to draftVersion,
        "summary" to summary.trim().take(280),
        "createdAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }.mapValues { it.value!! }

    private fun newAuditId(): String =
        "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    companion object {
        private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
        private val DATE_ISO_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    }
}
