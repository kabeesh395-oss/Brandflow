package com.example.brandflow.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.brandflow.data.ai.FirebaseAiContentProvider
import com.example.brandflow.data.repository.BrandFlowRepository
import com.example.brandflow.data.repository.BrandFlowStore
import com.example.brandflow.data.repository.DraftContentEditInput
import com.example.brandflow.data.repository.GuestBrandFlowStore
import com.example.brandflow.data.repository.workspaceIdentityId
import com.example.brandflow.data.storage.LocalBrandAssetStore
import com.example.brandflow.domain.ai.AiCampaignBrief
import com.example.brandflow.domain.ai.AiContentProvider
import com.example.brandflow.domain.ai.AiResult
import com.example.brandflow.domain.ai.GeneratedCampaignDraft
import com.example.brandflow.domain.festival.FestivalCatalog
import com.example.brandflow.domain.model.AuditLogEntry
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
import com.example.brandflow.domain.poster.DeterministicPosterRenderer
import com.example.brandflow.domain.poster.PosterAspectRatio
import com.example.brandflow.domain.poster.PosterSpec
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

sealed interface AiStudioState {
    data object Idle : AiStudioState
    data class Generating(val statusMessage: String) : AiStudioState
    data class Generated(
        val clientRequestId: String,
        val brief: AiCampaignBrief,
        val draft: GeneratedCampaignDraft,
        val savedDraftId: String? = null
    ) : AiStudioState

    data class Failed(
        val message: String,
        val violations: List<String> = emptyList(),
        val retryable: Boolean = true
    ) : AiStudioState
}

enum class BrandFlowTab(val label: String) {
    BRAND("Brand"),
    STUDIO("Studio"),
    POSTER("Poster"),
    CALENDAR("Calendar"),
    APPROVALS("Approvals")
}

/**
 * Owner-scoped ViewModel keyed per authenticated UID (`viewModel(key = uid)`).
 *
 * Listener hygiene:
 * - Uses flatMapLatest over activeBusinessId so switching workspaces or signing out
 *   deterministically cancels and disposes all previous Firestore snapshot listeners.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BrandFlowViewModel(
    val ownerUid: String,
    private val repository: BrandFlowStore,
    private val aiProvider: AiContentProvider,
    private val localAssetStore: LocalBrandAssetStore,
    val isGuestSession: Boolean = false
) : ViewModel() {

    private val _activeTab = MutableStateFlow(BrandFlowTab.BRAND)
    val activeTab: StateFlow<BrandFlowTab> = _activeTab.asStateFlow()

    private val _activeBusinessId = MutableStateFlow<String?>(null)
    val activeBusinessId: StateFlow<String?> = _activeBusinessId.asStateFlow()

    private val _aiStudioState = MutableStateFlow<AiStudioState>(AiStudioState.Idle)
    val aiStudioState: StateFlow<AiStudioState> = _aiStudioState.asStateFlow()

    private val _anchoredEvent = MutableStateFlow<MarketingEvent?>(null)
    val anchoredEvent: StateFlow<MarketingEvent?> = _anchoredEvent.asStateFlow()

    private val _selectedPosterDraftId = MutableStateFlow<String?>(null)
    val selectedPosterDraftId: StateFlow<String?> = _selectedPosterDraftId.asStateFlow()

    private val _localLogoAsset = MutableStateFlow<BrandAssetRef.LocalPersistentAsset?>(null)
    val localLogoAsset: StateFlow<BrandAssetRef.LocalPersistentAsset?> = _localLogoAsset.asStateFlow()

    private val _localLogoBitmap = MutableStateFlow<Bitmap?>(null)
    val localLogoBitmap: StateFlow<Bitmap?> = _localLogoBitmap.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _isSavingMutation = MutableStateFlow(false)
    val isSavingMutation: StateFlow<Boolean> = _isSavingMutation.asStateFlow()

    // In-flight AI lock to prevent concurrent duplicate requests
    private var activeAiRequestInFlight = false
    private var activeAiRequestJob: Job? = null
    private var activeAiRequestId: String? = null

    val businessesState: StateFlow<StreamState<List<BusinessWorkspace>>> =
        repository.observeBusinesses(ownerUid)
            .map<List<BusinessWorkspace>, StreamState<List<BusinessWorkspace>>> { list ->
                if (_activeBusinessId.value == null && list.isNotEmpty()) {
                    selectBusiness(list.first().id)
                } else if (_activeBusinessId.value != null && list.none { it.id == _activeBusinessId.value }) {
                    selectBusiness(list.firstOrNull()?.id)
                }
                if (!isGuestSession && list.isNotEmpty()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        localAssetStore.reconcileOrphanedAssets(list.map { it.id }.toSet())
                    }
                }
                StreamState.Success(list)
            }
            .catch { error -> emit(unwrapFirestoreStreamError(error, "Failed to load workspaces")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = StreamState.Loading
            )

    val brandGuidelineState: StateFlow<StreamState<BrandGuideline?>> =
        _activeBusinessId.flatMapLatest { bizId ->
            if (bizId.isNullOrBlank()) {
                flowOf<StreamState<BrandGuideline?>>(StreamState.Success(null))
            } else {
                repository.observeBrandGuideline(ownerUid, bizId)
                    .map<BrandGuideline?, StreamState<BrandGuideline?>> { StreamState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreStreamError(error, "Failed to load Brand Memory")) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StreamState.Loading
        )

    val draftsState: StateFlow<StreamState<List<CampaignDraft>>> =
        _activeBusinessId.flatMapLatest { bizId ->
            if (bizId.isNullOrBlank()) {
                flowOf<StreamState<List<CampaignDraft>>>(StreamState.Success(emptyList()))
            } else {
                repository.observeDrafts(ownerUid, bizId)
                    .map<List<CampaignDraft>, StreamState<List<CampaignDraft>>> { StreamState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreStreamError(error, "Failed to load campaign drafts")) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StreamState.Loading
        )

    val customEventsState: StateFlow<StreamState<List<MarketingEvent>>> =
        _activeBusinessId.flatMapLatest { bizId ->
            if (bizId.isNullOrBlank()) {
                flowOf<StreamState<List<MarketingEvent>>>(StreamState.Success(emptyList()))
            } else {
                repository.observeCustomEvents(ownerUid, bizId)
                    .map<List<MarketingEvent>, StreamState<List<MarketingEvent>>> { StreamState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreStreamError(error, "Failed to load custom events")) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StreamState.Loading
        )

    val allCalendarEvents: StateFlow<List<MarketingEvent>> =
        customEventsState.map { state ->
            val custom = (state as? StreamState.Success)?.data.orEmpty()
            (FestivalCatalog.curatedEvents + custom).sortedBy { it.dateIso }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = FestivalCatalog.curatedEvents.sortedBy { it.dateIso }
        )

    val auditLogsState: StateFlow<StreamState<List<AuditLogEntry>>> =
        _activeBusinessId.flatMapLatest { bizId ->
            if (bizId.isNullOrBlank()) {
                flowOf<StreamState<List<AuditLogEntry>>>(StreamState.Success(emptyList()))
            } else {
                repository.observeAuditLogs(ownerUid, bizId)
                    .map<List<AuditLogEntry>, StreamState<List<AuditLogEntry>>> { StreamState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreStreamError(error, "Failed to load audit log")) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StreamState.Loading
        )

    val activeBusiness: StateFlow<BusinessWorkspace?> =
        combine(businessesState, _activeBusinessId) { state, id ->
            val list = (state as? StreamState.Success)?.data.orEmpty()
            list.firstOrNull { it.id == id } ?: list.firstOrNull()
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null
        )

    fun selectTab(tab: BrandFlowTab) {
        _activeTab.value = tab
    }

    fun selectBusiness(businessId: String?) {
        if (_activeBusinessId.value == businessId && _localLogoAsset.value?.businessId == businessId) return
        // An in-flight response belongs to the workspace that started it. Cancel it before
        // changing tenant so stale results can never be saved into another business.
        activeAiRequestJob?.cancel()
        activeAiRequestJob = null
        activeAiRequestInFlight = false
        activeAiRequestId = null
        _activeBusinessId.value = businessId
        _aiStudioState.value = AiStudioState.Idle
        _selectedPosterDraftId.value = null
        _anchoredEvent.value = null
        reloadLocalLogo(businessId)
    }

    fun clearBanners() {
        _bannerMessage.value = null
        _errorBanner.value = null
    }

    fun anchorFestivalInStudio(event: MarketingEvent) {
        _anchoredEvent.value = event
        _activeTab.value = BrandFlowTab.STUDIO
    }

    fun clearAnchoredFestival() {
        _anchoredEvent.value = null
    }

    fun openDraftInPoster(draftId: String) {
        _selectedPosterDraftId.value = draftId
        _activeTab.value = BrandFlowTab.POSTER
    }

    // =========================================================================
    // Workspace & Brand Memory Actions
    // =========================================================================

    fun createBusiness(
        name: String,
        industry: String,
        region: String,
        automationMode: AutomationMode
    ) {
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val identity = workspaceIdentityId(name, industry, region)
            // A previously loaded workspace from older builds may still have a random ID.
            // Reopen it without writing; do not rename or migrate existing workspace records.
            val legacyWorkspace = (businessesState.value as? StreamState.Success)?.data.orEmpty()
                .firstOrNull {
                    it.id != identity && workspaceIdentityId(it.name, it.industry, it.region) == identity
                }
            val result = legacyWorkspace?.let { Result.success(it.id) }
                ?: repository.createBusiness(name, industry, region, automationMode)
            _isSavingMutation.value = false
            result.onSuccess { newId ->
                selectBusiness(newId)
                _bannerMessage.value = "Opened isolated workspace \"${name.trim()}\"."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Failed to create workspace."
            }
        }
    }

    fun updateAutomationMode(mode: AutomationMode) {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.updateAutomationMode(bizId, mode)
            _isSavingMutation.value = false
            result.onSuccess {
                _bannerMessage.value = "Workspace governance updated to ${mode.displayName}."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Failed to update automation mode."
            }
        }
    }

    fun saveBrandGuideline(
        tagline: String,
        voiceTone: String,
        targetAudience: String,
        primaryColorHex: String,
        accentColorHex: String,
        contactLine: String,
        bannedPhrasesRaw: String
    ) {
        val bizId = _activeBusinessId.value ?: return
        val bannedList = bannedPhrasesRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.saveBrandGuideline(
                businessId = bizId,
                tagline = tagline,
                voiceTone = voiceTone,
                targetAudience = targetAudience,
                primaryColorHex = primaryColorHex,
                accentColorHex = accentColorHex,
                contactLine = contactLine,
                bannedPhrases = bannedList
            )
            _isSavingMutation.value = false
            result.onSuccess {
                _bannerMessage.value = "Brand Memory saved for active workspace."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Could not save Brand Memory."
            }
        }
    }

    fun importLocalLogoFromPicker(context: Context, pickerUriString: String) {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            clearBanners()
            val result = withContext(Dispatchers.IO) {
                localAssetStore.importFromPickerUri(
                    context = context,
                    businessId = bizId,
                    pickerUri = BrandAssetRef.TransientPickerUri(pickerUriString)
                )
            }
            result.onSuccess { asset ->
                _localLogoAsset.value = asset
                _localLogoBitmap.value = withContext(Dispatchers.IO) { localAssetStore.loadLogoBitmap(bizId) }
                _bannerMessage.value = "Logo saved in durable local app storage (this device only)."
            }.onFailure { err ->
                _errorBanner.value = "Logo import failed (existing logo preserved): ${err.message}"
            }
        }
    }

    fun removeLocalLogo() {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { localAssetStore.deleteBusinessAssets(bizId) }
            _localLogoAsset.value = null
            _localLogoBitmap.value = null
            _bannerMessage.value = "Removed local logo file for this workspace."
        }
    }

    private fun reloadLocalLogo(businessId: String?) {
        viewModelScope.launch {
            if (businessId.isNullOrBlank()) {
                _localLogoAsset.value = null
                _localLogoBitmap.value = null
                return@launch
            }
            val (asset, bmp) = withContext(Dispatchers.IO) {
                localAssetStore.getLogoAsset(businessId) to localAssetStore.loadLogoBitmap(businessId)
            }
            if (_activeBusinessId.value == businessId) {
                _localLogoAsset.value = asset
                _localLogoBitmap.value = bmp
            }
        }
    }

    // =========================================================================
    // Grounded AI Content Studio Actions (Bounded Fallback + Duplicate Guard)
    // =========================================================================

    fun generateAiDraft(
        platform: CampaignPlatform,
        campaignGoal: String,
        explicitOfferText: String,
        preferredTemplate: PosterTemplateId
    ) {
        if (activeAiRequestInFlight) return
        val business = activeBusiness.value ?: run {
            _errorBanner.value = "Create or select a business workspace first."
            return
        }
        val guideline = (brandGuidelineState.value as? StreamState.Success)?.data
            ?: BrandGuideline(ownerUid = ownerUid, businessId = business.id)
        val festival = _anchoredEvent.value
        val requestId = "req_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        val brief = AiCampaignBrief(
            clientRequestId = requestId,
            businessName = business.name,
            industry = business.industry,
            region = business.region,
            guideline = guideline,
            platform = platform,
            campaignGoal = campaignGoal,
            explicitOfferText = explicitOfferText,
            festivalTitle = festival?.title,
            festivalId = festival?.id,
            preferredTemplate = preferredTemplate
        )

        activeAiRequestInFlight = true
        activeAiRequestId = requestId
        clearBanners()
        _aiStudioState.value = AiStudioState.Generating("Preparing grounded brief...")

        activeAiRequestJob = viewModelScope.launch {
            try {
                val result = aiProvider.generateCampaignDraft(brief) { status ->
                    if (activeAiRequestId == requestId) {
                        _aiStudioState.value = AiStudioState.Generating(status)
                    }
                }
                if (activeAiRequestId != requestId) return@launch
                when (result) {
                    is AiResult.Success -> {
                        _aiStudioState.value = AiStudioState.Generated(
                            clientRequestId = requestId,
                            brief = brief,
                            draft = result.draft,
                            savedDraftId = null
                        )
                    }
                    is AiResult.Failure -> {
                        _aiStudioState.value = AiStudioState.Failed(
                            message = result.userMessage,
                            violations = result.violations,
                            retryable = result.retryable
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeAiRequestId == requestId) {
                    _aiStudioState.value = AiStudioState.Failed(
                        message = e.message?.takeIf { it.isNotBlank() }
                            ?: "Couldn't reach the AI service. Check your connection and try again.",
                        retryable = true
                    )
                }
            } finally {
                if (activeAiRequestId == requestId) {
                    activeAiRequestInFlight = false
                    activeAiRequestJob = null
                    activeAiRequestId = null
                }
            }
        }
    }

    fun persistGeneratedDraft() {
        val bizId = _activeBusinessId.value ?: return
        val generatedState = _aiStudioState.value as? AiStudioState.Generated ?: return
        if (generatedState.savedDraftId != null || _isSavingMutation.value) return

        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.createDraftIdempotent(
                businessId = bizId,
                clientRequestId = generatedState.clientRequestId,
                title = generatedState.draft.title,
                platform = generatedState.brief.platform,
                headline = generatedState.draft.headline,
                caption = generatedState.draft.caption,
                ctaText = generatedState.draft.ctaText,
                hashtags = generatedState.draft.hashtags,
                posterTemplateId = generatedState.brief.preferredTemplate,
                providerModel = generatedState.draft.providerModelUsed,
                explicitOfferText = generatedState.brief.explicitOfferText,
                festivalId = generatedState.brief.festivalId
            )
            _isSavingMutation.value = false
            result.onSuccess { draftId ->
                _aiStudioState.value = generatedState.copy(savedDraftId = draftId)
                _selectedPosterDraftId.value = draftId
                _bannerMessage.value = "Draft saved (v1) to Approval Queue."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Failed to save draft."
            }
        }
    }

    // =========================================================================
    // Universal Versioned Draft Content Edit & Atomic Approval Transitions
    // =========================================================================

    fun editDraftContent(input: DraftContentEditInput) {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.editDraftContent(bizId, input)
            _isSavingMutation.value = false
            result.onSuccess { nextVersion ->
                _bannerMessage.value = "Saved draft edits atomically (now v$nextVersion)."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Failed to save draft edits."
            }
        }
    }

    fun transitionDraftStatus(
        draft: CampaignDraft,
        targetStatus: DraftStatus,
        reviewerNote: String? = null
    ) {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.transitionDraftStatus(
                businessId = bizId,
                draftId = draft.id,
                expectedVersion = draft.version,
                targetStatus = targetStatus,
                reviewerNote = reviewerNote
            )
            _isSavingMutation.value = false
            result.onSuccess { nextVersion ->
                val note = if (targetStatus == DraftStatus.APPROVED) {
                    "Approved (v$nextVersion). Ready for manual export — autonomous publishing is disabled."
                } else {
                    "Moved to ${targetStatus.displayName} (v$nextVersion)."
                }
                _bannerMessage.value = note
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Approval transition rejected."
            }
        }
    }

    // =========================================================================
    // Custom Marketing Event & Deterministic Poster Export
    // =========================================================================

    fun createCustomEvent(
        title: String,
        dateIso: String,
        country: String,
        state: String,
        language: String,
        dateType: FestivalDateType,
        verificationStatus: FestivalVerificationStatus,
        businessRelevance: String,
        suggestedAngle: String
    ) {
        val bizId = _activeBusinessId.value ?: return
        viewModelScope.launch {
            _isSavingMutation.value = true
            clearBanners()
            val result = repository.createCustomEvent(
                businessId = bizId,
                title = title,
                dateIso = dateIso,
                country = country,
                state = state,
                language = language,
                dateType = dateType,
                dateSource = "Owner Custom Entry",
                verificationStatus = verificationStatus,
                businessRelevance = businessRelevance,
                category = "Custom Campaign",
                suggestedAngle = suggestedAngle
            )
            _isSavingMutation.value = false
            result.onSuccess {
                _bannerMessage.value = "Added \"$title\" ($dateIso) to workspace calendar."
            }.onFailure { err ->
                _errorBanner.value = err.message ?: "Could not add custom event."
            }
        }
    }

    suspend fun exportPosterToTempCache(
        cacheDir: File,
        spec: PosterSpec
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val rendered = DeterministicPosterRenderer.renderBitmap(spec, _localLogoBitmap.value)
            try {
                val file = DeterministicPosterRenderer.exportToTempCache(
                    cacheDir = cacheDir,
                    bitmap = rendered,
                    filenamePrefix = spec.businessName
                )
                Result.success(file)
            } finally {
                rendered.recycle()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun <T> unwrapFirestoreStreamError(error: Throwable, fallback: String): StreamState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        return StreamState.Error(root.message ?: fallback)
    }

    companion object {
        fun createDefault(context: Context, ownerUid: String): BrandFlowViewModel {
            return BrandFlowViewModel(
                ownerUid = ownerUid,
                repository = BrandFlowRepository(context),
                aiProvider = FirebaseAiContentProvider(),
                localAssetStore = LocalBrandAssetStore(context),
                isGuestSession = false
            )
        }

        fun createGuest(context: Context, guestSessionId: String): BrandFlowViewModel {
            return BrandFlowViewModel(
                ownerUid = guestSessionId,
                repository = GuestBrandFlowStore(guestSessionId, context.applicationContext),
                aiProvider = FirebaseAiContentProvider(),
                localAssetStore = LocalBrandAssetStore(context),
                isGuestSession = true
            )
        }
    }
}
