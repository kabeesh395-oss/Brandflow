package com.example.brandflow.data.repository

import android.content.Context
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
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Shared storage contract implemented by both [BrandFlowRepository] (Google-authenticated
 * owner-scoped Firestore) and [GuestBrandFlowStore] (persistent device-local guest workspace).
 */
interface BrandFlowStore {
    fun observeBusinesses(ownerUid: String): Flow<List<BusinessWorkspace>>
    fun observeBrandGuideline(ownerUid: String, businessId: String): Flow<BrandGuideline?>
    fun observeDrafts(ownerUid: String, businessId: String): Flow<List<CampaignDraft>>
    fun observeCustomEvents(ownerUid: String, businessId: String): Flow<List<MarketingEvent>>
    fun observeAuditLogs(ownerUid: String, businessId: String): Flow<List<AuditLogEntry>>

    suspend fun createBusiness(
        name: String,
        industry: String,
        region: String,
        automationMode: AutomationMode
    ): Result<String>

    suspend fun updateAutomationMode(
        businessId: String,
        automationMode: AutomationMode
    ): Result<Unit>

    suspend fun saveBrandGuideline(
        businessId: String,
        tagline: String,
        voiceTone: String,
        targetAudience: String,
        primaryColorHex: String,
        accentColorHex: String,
        contactLine: String,
        bannedPhrases: List<String>,
        remoteAsset: BrandAssetRef.RemoteCloudAsset? = null
    ): Result<Unit>

    suspend fun createDraftIdempotent(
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
        explicitOfferText: String? = null,
        festivalId: String? = null
    ): Result<String>

    suspend fun editDraftContent(
        businessId: String,
        input: DraftContentEditInput
    ): Result<Long>

    suspend fun transitionDraftStatus(
        businessId: String,
        draftId: String,
        expectedVersion: Long,
        targetStatus: DraftStatus,
        reviewerNote: String? = null
    ): Result<Long>

    suspend fun createCustomEvent(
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
    ): Result<String>
}

/**
 * Device-local store for Guest Sessions.
 *
 * Security & honesty guarantees:
 * - Performs ZERO Firebase Auth anonymous sign-ins and ZERO Firestore reads/writes.
 * - Enforces the exact same ApprovalStateMachine, universal optimistic version checks,
 *   validation rules, and CLIENT_APPEND_ONLY activity log semantics as cloud mode.
 * - Guest data stays in app-private storage and never syncs to Firebase or another device.
 */
class GuestBrandFlowStore(
    private val guestSessionId: String,
    private val context: Context? = null
) : BrandFlowStore {

    private val mutex = Mutex()

    private val businessesFlow = MutableStateFlow<List<BusinessWorkspace>>(emptyList())
    private val guidelinesFlow = MutableStateFlow<Map<String, BrandGuideline>>(emptyMap())
    private val draftsFlow = MutableStateFlow<Map<String, List<CampaignDraft>>>(emptyMap())
    private val eventsFlow = MutableStateFlow<Map<String, List<MarketingEvent>>>(emptyMap())
    private val auditLogsFlow = MutableStateFlow<Map<String, List<AuditLogEntry>>>(emptyMap())

    init {
        restoreLocalData()
    }

    override fun observeBusinesses(ownerUid: String): Flow<List<BusinessWorkspace>> =
        businessesFlow

    override fun observeBrandGuideline(ownerUid: String, businessId: String): Flow<BrandGuideline?> =
        guidelinesFlow.map { it[businessId] }

    override fun observeDrafts(ownerUid: String, businessId: String): Flow<List<CampaignDraft>> =
        draftsFlow.map { it[businessId].orEmpty() }

    override fun observeCustomEvents(ownerUid: String, businessId: String): Flow<List<MarketingEvent>> =
        eventsFlow.map { it[businessId].orEmpty() }

    override fun observeAuditLogs(ownerUid: String, businessId: String): Flow<List<AuditLogEntry>> =
        auditLogsFlow.map { it[businessId].orEmpty() }

    override suspend fun createBusiness(
        name: String,
        industry: String,
        region: String,
        automationMode: AutomationMode
    ): Result<String> = runCatching {
        val cleanName = name.trim()
        val cleanIndustry = industry.trim()
        val cleanRegion = region.trim()
        require(cleanName.length in 2..80) { "Business name must be 2–80 characters." }
        require(cleanIndustry.length in 2..60) { "Industry must be 2–60 characters." }
        require(cleanRegion.length in 2..60) { "Region must be 2–60 characters." }

        val now = Timestamp.now()
        val businessId = workspaceIdentityId(cleanName, cleanIndustry, cleanRegion)
        val workspace = BusinessWorkspace(
            id = businessId,
            ownerUid = guestSessionId,
            name = cleanName,
            industry = cleanIndustry,
            region = cleanRegion,
            automationMode = automationMode.name,
            createdAt = now,
            updatedAt = now
        )
        val defaultGuideline = BrandGuideline(
            id = "guideline",
            ownerUid = guestSessionId,
            businessId = businessId,
            tagline = "",
            voiceTone = "Clear, modern, trustworthy",
            targetAudience = "",
            primaryColorHex = "#665EF3",
            accentColorHex = "#12B76A",
            contactLine = "",
            bannedPhrases = emptyList(),
            updatedAt = now
        )

        mutex.withLock {
            if (businessesFlow.value.any { it.id == businessId }) return@withLock businessId
            businessesFlow.value = listOf(workspace) + businessesFlow.value
            guidelinesFlow.value = guidelinesFlow.value + (businessId to defaultGuideline)
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.WORKSPACE_CREATED,
                targetType = AuditTargetType.WORKSPACE,
                targetId = businessId,
                summary = "Created device-local workspace \"$cleanName\" (${automationMode.displayName})."
            )
            businessId
        }
    }

    override suspend fun updateAutomationMode(
        businessId: String,
        automationMode: AutomationMode
    ): Result<Unit> = runCatching {
        require(businessId.isNotBlank())
        val now = Timestamp.now()
        mutex.withLock {
            val existing = businessesFlow.value.firstOrNull { it.id == businessId }
                ?: throw IllegalStateException("Workspace not found.")
            val updated = existing.copy(automationMode = automationMode.name, updatedAt = now)
            businessesFlow.value = businessesFlow.value.map { if (it.id == businessId) updated else it }
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.WORKSPACE_UPDATED,
                targetType = AuditTargetType.WORKSPACE,
                targetId = businessId,
                summary = "Updated guest workspace governance to ${automationMode.displayName}."
            )
        }
    }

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
    ): Result<Unit> = runCatching {
        val cleanTagline = tagline.trim().take(140)
        val cleanVoice = voiceTone.trim()
        val cleanAudience = targetAudience.trim().take(180)
        val cleanPrimary = primaryColorHex.trim().uppercase()
        val cleanAccent = accentColorHex.trim().uppercase()
        val cleanContact = contactLine.trim().take(140)
        val cleanBanned = bannedPhrases.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20)

        require(cleanVoice.length in 2..80) { "Brand voice must be 2–80 characters." }
        require(HEX_COLOR_REGEX.matches(cleanPrimary)) { "Primary color must be a 6-digit hex code like #665EF3." }
        require(HEX_COLOR_REGEX.matches(cleanAccent)) { "Accent color must be a 6-digit hex code like #12B76A." }

        val updated = BrandGuideline(
            id = "guideline",
            ownerUid = guestSessionId,
            businessId = businessId,
            tagline = cleanTagline,
            voiceTone = cleanVoice,
            targetAudience = cleanAudience,
            primaryColorHex = cleanPrimary,
            accentColorHex = cleanAccent,
            contactLine = cleanContact,
            bannedPhrases = cleanBanned,
            remoteAssetId = remoteAsset?.assetId,
            remoteAssetProvider = remoteAsset?.provider,
            remoteAssetObjectKey = remoteAsset?.objectKey,
            remoteAssetChecksumSha256 = remoteAsset?.checksumSha256,
            updatedAt = Timestamp.now()
        )

        mutex.withLock {
            guidelinesFlow.value = guidelinesFlow.value + (businessId to updated)
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.BRAND_MEMORY_UPDATED,
                targetType = AuditTargetType.BRAND_MEMORY,
                targetId = "guideline",
                summary = "Updated Brand Memory palette ($cleanPrimary / $cleanAccent) in guest session."
            )
        }
    }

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
    ): Result<String> = runCatching {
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
        val now = Timestamp.now()

        mutex.withLock {
            val currentList = draftsFlow.value[businessId].orEmpty()
            if (currentList.any { it.id == draftId }) {
                return@withLock draftId
            }
            val draft = CampaignDraft(
                id = draftId,
                ownerUid = guestSessionId,
                businessId = businessId,
                clientRequestId = safeReqId,
                title = cleanTitle,
                platformTarget = platform.name,
                festivalId = cleanFestivalId,
                headline = cleanHeadline,
                caption = cleanCaption,
                ctaText = cleanCta,
                hashtags = cleanTags,
                posterTemplateId = posterTemplateId.name,
                explicitOfferText = cleanOffer,
                status = DraftStatus.DRAFT.name,
                version = 1L,
                providerModel = cleanProvider,
                createdAt = now,
                updatedAt = now
            )
            draftsFlow.value = draftsFlow.value + (businessId to (listOf(draft) + currentList))
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.DRAFT_CREATED,
                targetType = AuditTargetType.DRAFT,
                targetId = draftId,
                toStatus = DraftStatus.DRAFT,
                draftVersion = 1L,
                summary = "Created guest draft \"$cleanTitle\" via $cleanProvider (v1)."
            )
            draftId
        }
    }

    override suspend fun editDraftContent(
        businessId: String,
        input: DraftContentEditInput
    ): Result<Long> = runCatching {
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

        mutex.withLock {
            val currentList = draftsFlow.value[businessId].orEmpty()
            val existing = currentList.firstOrNull { it.id == input.draftId }
                ?: throw IllegalStateException("Campaign draft no longer exists.")

            val nextVersion = ApprovalStateMachine
                .validateContentEdit(existing.statusEnum(), input.expectedVersion, existing.version)
                .getOrThrow()

            val updated = existing.copy(
                title = cleanTitle,
                platformTarget = input.platform.name,
                headline = cleanHeadline,
                caption = cleanCaption,
                ctaText = cleanCta,
                hashtags = cleanTags,
                posterTemplateId = input.posterTemplateId.name,
                explicitOfferText = cleanOffer,
                festivalId = cleanFestivalId,
                version = nextVersion,
                updatedAt = Timestamp.now()
            )
            draftsFlow.value = draftsFlow.value + (
                businessId to currentList.map { if (it.id == input.draftId) updated else it }
            )
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.DRAFT_EDITED,
                targetType = AuditTargetType.DRAFT,
                targetId = input.draftId,
                fromStatus = existing.statusEnum(),
                toStatus = existing.statusEnum(),
                draftVersion = nextVersion,
                summary = "Edited draft \"$cleanTitle\" (v${existing.version} -> v$nextVersion)."
            )
            nextVersion
        }
    }

    override suspend fun transitionDraftStatus(
        businessId: String,
        draftId: String,
        expectedVersion: Long,
        targetStatus: DraftStatus,
        reviewerNote: String?
    ): Result<Long> = runCatching {
        val cleanNote = reviewerNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }
        mutex.withLock {
            val currentList = draftsFlow.value[businessId].orEmpty()
            val existing = currentList.firstOrNull { it.id == draftId }
                ?: throw IllegalStateException("Campaign draft no longer exists.")

            val currentStatus = existing.statusEnum()
            when (val versionCheck = ApprovalStateMachine.validateExpectedVersion(expectedVersion, existing.version)) {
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

            val nextVersion = existing.version + 1L
            val updated = existing.copy(
                status = targetStatus.name,
                version = nextVersion,
                reviewerNote = cleanNote ?: existing.reviewerNote,
                updatedAt = Timestamp.now()
            )
            draftsFlow.value = draftsFlow.value + (
                businessId to currentList.map { if (it.id == draftId) updated else it }
            )
            appendAuditLocked(
                businessId = businessId,
                action = auditAction,
                targetType = AuditTargetType.DRAFT,
                targetId = draftId,
                fromStatus = currentStatus,
                toStatus = targetStatus,
                draftVersion = nextVersion,
                summary = "Moved \"${existing.title}\" ${currentStatus.displayName} -> ${targetStatus.displayName} (v$nextVersion)."
            )
            nextVersion
        }
    }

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
    ): Result<String> = runCatching {
        val cleanTitle = title.trim()
        val cleanDate = dateIso.trim()
        require(cleanTitle.length in 2..120) { "Event title must be 2–120 characters." }
        require(DATE_ISO_REGEX.matches(cleanDate)) { "Date must use YYYY-MM-DD format." }

        val eventId = "guest_evt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val event = MarketingEvent(
            id = eventId,
            ownerUid = guestSessionId,
            businessId = businessId,
            title = cleanTitle,
            dateIso = cleanDate,
            country = country.trim().uppercase().take(16).ifBlank { "GLOBAL" },
            state = state.trim().take(40),
            language = language.trim().lowercase().take(16).ifBlank { "en" },
            dateType = dateType.name,
            dateSource = dateSource.trim().take(120).ifBlank { "Guest Custom Entry" },
            verificationStatus = verificationStatus.name,
            businessRelevance = businessRelevance.trim().take(160).ifBlank { "Custom business campaign" },
            category = category.trim().take(60).ifBlank { "Custom Launch" },
            suggestedAngle = suggestedAngle.trim().take(300).ifBlank { "Announce verified business update." },
            createdAt = Timestamp.now()
        )

        mutex.withLock {
            val currentList = eventsFlow.value[businessId].orEmpty()
            eventsFlow.value = eventsFlow.value + (businessId to (currentList + event).sortedBy { it.dateIso })
            appendAuditLocked(
                businessId = businessId,
                action = AuditAction.EVENT_CREATED,
                targetType = AuditTargetType.EVENT,
                targetId = eventId,
                summary = "Added guest event \"$cleanTitle\" ($cleanDate, ${verificationStatus.displayName})."
            )
        }
        eventId
    }

    private fun appendAuditLocked(
        businessId: String,
        action: AuditAction,
        targetType: AuditTargetType,
        targetId: String,
        summary: String,
        fromStatus: DraftStatus? = null,
        toStatus: DraftStatus? = null,
        draftVersion: Long? = null
    ) {
        val entry = AuditLogEntry(
            id = "guest_log_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            ownerUid = guestSessionId,
            businessId = businessId,
            actorUid = guestSessionId,
            trustOrigin = AuditTrustOrigin.CLIENT_APPEND_ONLY.name,
            action = action.name,
            targetType = targetType.name,
            targetId = targetId,
            fromStatus = fromStatus?.name,
            toStatus = toStatus?.name,
            draftVersion = draftVersion,
            summary = summary.trim().take(280),
            createdAt = Timestamp.now()
        )
        val existing = auditLogsFlow.value[businessId].orEmpty()
        auditLogsFlow.value = auditLogsFlow.value + (businessId to (listOf(entry) + existing).take(50))
        persistLocalData()
    }

    private fun persistLocalData() {
        runCatching {
            val root = JSONObject()
            root.put("businesses", JSONArray().apply {
                businessesFlow.value.forEach { business ->
                    put(JSONObject().apply {
                        put("id", business.id); put("name", business.name); put("industry", business.industry)
                        put("region", business.region); put("automationMode", business.automationMode)
                        put("createdAt", business.createdAt?.toDate()?.time ?: JSONObject.NULL)
                        put("updatedAt", business.updatedAt?.toDate()?.time ?: JSONObject.NULL)
                    })
                }
            })
            root.put("guidelines", JSONArray().apply {
                guidelinesFlow.value.values.forEach { guideline ->
                    put(JSONObject().apply {
                        put("businessId", guideline.businessId); put("tagline", guideline.tagline)
                        put("voiceTone", guideline.voiceTone); put("targetAudience", guideline.targetAudience)
                        put("primaryColorHex", guideline.primaryColorHex); put("accentColorHex", guideline.accentColorHex)
                        put("contactLine", guideline.contactLine); put("bannedPhrases", JSONArray(guideline.bannedPhrases))
                        put("updatedAt", guideline.updatedAt?.toDate()?.time ?: JSONObject.NULL)
                    })
                }
            })
            root.put("drafts", JSONObject().apply {
                draftsFlow.value.forEach { (businessId, drafts) ->
                    put(businessId, JSONArray().apply { drafts.forEach { draft ->
                        put(JSONObject().apply {
                            put("id", draft.id); put("businessId", draft.businessId); put("clientRequestId", draft.clientRequestId)
                            put("title", draft.title); put("platformTarget", draft.platformTarget); put("festivalId", draft.festivalId ?: JSONObject.NULL)
                            put("headline", draft.headline); put("caption", draft.caption); put("ctaText", draft.ctaText)
                            put("hashtags", JSONArray(draft.hashtags)); put("posterTemplateId", draft.posterTemplateId)
                            put("explicitOfferText", draft.explicitOfferText ?: JSONObject.NULL); put("status", draft.status)
                            put("version", draft.version); put("reviewerNote", draft.reviewerNote ?: JSONObject.NULL)
                            put("providerModel", draft.providerModel); put("createdAt", draft.createdAt?.toDate()?.time ?: JSONObject.NULL)
                            put("updatedAt", draft.updatedAt?.toDate()?.time ?: JSONObject.NULL)
                        })
                    } })
                }
            })
            root.put("events", JSONObject().apply {
                eventsFlow.value.forEach { (businessId, events) ->
                    put(businessId, JSONArray().apply { events.forEach { event ->
                        put(JSONObject().apply {
                            put("id", event.id); put("businessId", event.businessId); put("title", event.title); put("dateIso", event.dateIso)
                            put("country", event.country); put("state", event.state); put("language", event.language)
                            put("dateType", event.dateType); put("dateSource", event.dateSource)
                            put("verificationStatus", event.verificationStatus); put("businessRelevance", event.businessRelevance)
                            put("category", event.category); put("suggestedAngle", event.suggestedAngle)
                            put("createdAt", event.createdAt?.toDate()?.time ?: JSONObject.NULL)
                        })
                    } })
                }
            })
            root.put("audit", JSONObject().apply {
                auditLogsFlow.value.forEach { (businessId, logs) ->
                    put(businessId, JSONArray().apply { logs.forEach { log ->
                        put(JSONObject().apply {
                            put("id", log.id); put("businessId", log.businessId); put("trustOrigin", log.trustOrigin)
                            put("action", log.action); put("targetType", log.targetType); put("targetId", log.targetId)
                            put("fromStatus", log.fromStatus ?: JSONObject.NULL); put("toStatus", log.toStatus ?: JSONObject.NULL)
                            put("draftVersion", log.draftVersion ?: JSONObject.NULL); put("summary", log.summary)
                            put("createdAt", log.createdAt?.toDate()?.time ?: JSONObject.NULL)
                        })
                    } })
                }
            })
            context?.getSharedPreferences("brandflow_local_guest", Context.MODE_PRIVATE)
                ?.edit()?.putString(guestSessionId, root.toString())?.apply()
        }
    }

    private fun restoreLocalData() {
        runCatching {
            val raw = context?.getSharedPreferences("brandflow_local_guest", Context.MODE_PRIVATE)
                ?.getString(guestSessionId, null) ?: return
            val root = JSONObject(raw)
            val businesses = root.optJSONArray("businesses") ?: JSONArray()
            businessesFlow.value = (0 until businesses.length()).map { i ->
                val item = businesses.getJSONObject(i)
                BusinessWorkspace(
                    id = item.getString("id"), ownerUid = guestSessionId, name = item.getString("name"),
                    industry = item.getString("industry"), region = item.getString("region"),
                    automationMode = item.optString("automationMode", AutomationMode.APPROVAL_REQUIRED.name),
                    createdAt = item.timestamp("createdAt"), updatedAt = item.timestamp("updatedAt")
                )
            }
            val guidelines = root.optJSONArray("guidelines") ?: JSONArray()
            guidelinesFlow.value = (0 until guidelines.length()).associate { i ->
                val item = guidelines.getJSONObject(i)
                val businessId = item.getString("businessId")
                businessId to BrandGuideline(
                    ownerUid = guestSessionId, businessId = businessId, tagline = item.optString("tagline"),
                    voiceTone = item.optString("voiceTone", "Clear, modern, trustworthy"),
                    targetAudience = item.optString("targetAudience"), primaryColorHex = item.optString("primaryColorHex", "#665EF3"),
                    accentColorHex = item.optString("accentColorHex", "#12B76A"), contactLine = item.optString("contactLine"),
                    bannedPhrases = item.optJSONArray("bannedPhrases").strings(), updatedAt = item.timestamp("updatedAt")
                )
            }
            draftsFlow.value = root.optJSONObject("drafts").asMap { businessId, array ->
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    CampaignDraft(
                        id = item.getString("id"), ownerUid = guestSessionId, businessId = businessId,
                        clientRequestId = item.optString("clientRequestId"), title = item.optString("title"),
                        platformTarget = item.optString("platformTarget"), festivalId = item.nullableString("festivalId"),
                        headline = item.optString("headline"), caption = item.optString("caption"), ctaText = item.optString("ctaText"),
                        hashtags = item.optJSONArray("hashtags").strings(), posterTemplateId = item.optString("posterTemplateId"),
                        explicitOfferText = item.nullableString("explicitOfferText"), status = item.optString("status"),
                        version = item.optLong("version", 1L), reviewerNote = item.nullableString("reviewerNote"),
                        providerModel = item.optString("providerModel"), createdAt = item.timestamp("createdAt"), updatedAt = item.timestamp("updatedAt")
                    )
                }
            }
            eventsFlow.value = root.optJSONObject("events").asMap { businessId, array ->
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    MarketingEvent(
                        id = item.getString("id"), ownerUid = guestSessionId, businessId = businessId, title = item.optString("title"),
                        dateIso = item.optString("dateIso"), country = item.optString("country"), state = item.optString("state"),
                        language = item.optString("language"), dateType = item.optString("dateType"), dateSource = item.optString("dateSource"),
                        verificationStatus = item.optString("verificationStatus"), businessRelevance = item.optString("businessRelevance"),
                        category = item.optString("category"), suggestedAngle = item.optString("suggestedAngle"), createdAt = item.timestamp("createdAt")
                    )
                }
            }
            auditLogsFlow.value = root.optJSONObject("audit").asMap { businessId, array ->
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    AuditLogEntry(
                        id = item.getString("id"), ownerUid = guestSessionId, businessId = businessId, actorUid = guestSessionId,
                        trustOrigin = item.optString("trustOrigin"), action = item.optString("action"), targetType = item.optString("targetType"),
                        targetId = item.optString("targetId"), fromStatus = item.nullableString("fromStatus"), toStatus = item.nullableString("toStatus"),
                        draftVersion = if (item.isNull("draftVersion")) null else item.optLong("draftVersion"), summary = item.optString("summary"),
                        createdAt = item.timestamp("createdAt")
                    )
                }
            }
        }
    }

    private fun JSONObject.timestamp(key: String): Timestamp? =
        if (isNull(key) || !has(key)) null else Timestamp(Date(optLong(key)))

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key) || !has(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }

    private fun <T> JSONObject?.asMap(mapper: (String, JSONArray) -> List<T>): Map<String, List<T>> {
        if (this == null) return emptyMap()
        val result = mutableMapOf<String, List<T>>()
        val keys = keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = mapper(key, optJSONArray(key) ?: JSONArray())
        }
        return result
    }

    companion object {
        private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
        private val DATE_ISO_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    }
}
