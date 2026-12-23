package com.example.brandflow.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.brandflow.data.repository.DraftContentEditInput
import com.example.brandflow.domain.approval.ApprovalStateMachine
import com.example.brandflow.domain.festival.FestivalCatalog
import com.example.brandflow.domain.model.AuditLogEntry
import com.example.brandflow.domain.model.BusinessWorkspace
import com.example.brandflow.domain.model.CampaignDraft
import com.example.brandflow.domain.model.DraftStatus
import com.example.brandflow.domain.model.FestivalDateType
import com.example.brandflow.domain.model.FestivalVerificationStatus
import com.example.brandflow.domain.model.MarketingEvent
import com.example.brandflow.ui.StreamState
import com.example.ui.theme.ApprovedEmerald
import com.example.ui.theme.ApprovedEmeraldContainer
import com.example.ui.theme.AttentionCrimson
import com.example.ui.theme.AttentionCrimsonContainer
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberContainer
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CalendarFilter(val label: String) {
    ALL("All Dates"),
    FIXED("Fixed Date"),
    LUNAR_REGIONAL("Variable Lunar / Regional")
}

@Composable
fun FestivalCalendarScreen(
    activeBusiness: BusinessWorkspace?,
    events: List<MarketingEvent>,
    onDraftInStudio: (MarketingEvent) -> Unit,
    onCreateCustomEvent: (
        String, String, String, String, String,
        FestivalDateType, FestivalVerificationStatus, String, String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf(CalendarFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredEvents = remember(events, filter) {
        when (filter) {
            CalendarFilter.ALL -> events
            CalendarFilter.FIXED -> events.filter { it.dateTypeEnum() == FestivalDateType.FIXED_DATE }
            CalendarFilter.LUNAR_REGIONAL -> events.filter { it.dateTypeEnum() == FestivalDateType.VARIABLE_LUNAR_REGIONAL }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            com.example.brandflow.ui.components.BrandSpecSheetCard(
                sectionCode = "BRANDFLOW® INTELLIGENCE",
                sectionLabel = "05 / CALENDAR",
                containerColor = com.example.ui.theme.Jungle10
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Festival & Marketing Calendar", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Fixed-date holidays separated from variable lunar/regional dates. Unverified events are never auto-published.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (activeBusiness != null) {
                        OutlinedButton(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.testTag("add_custom_event_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add event", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Custom")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(CalendarFilter.entries) { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag("calendar_filter_${item.name.lowercase()}")
                        )
                    }
                }
            }
        }

        items(filteredEvents, key = { it.id.ifBlank { "${it.title}_${it.dateIso}" } }) { event ->
            val needsReview = FestivalCatalog.requiresManualDateVerification(event)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Event,
                                contentDescription = event.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = event.dateIso,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Surface(
                            color = if (needsReview) PendingAmberContainer else ApprovedEmeraldContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (needsReview) Icons.Filled.Warning else Icons.Filled.Verified,
                                    contentDescription = event.verificationStatusEnum().displayName,
                                    tint = if (needsReview) PendingAmber else ApprovedEmerald,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = event.verificationStatusEnum().displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (needsReview) PendingAmber else ApprovedEmerald
                                )
                            }
                        }
                    }

                    Text(event.title, style = MaterialTheme.typography.titleMedium)

                    Text(
                        text = "${event.country}${if (event.state.isNotBlank()) "-${event.state}" else ""} • lang:${event.language} • ${event.dateTypeEnum().displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Source: ${event.dateSource}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Business relevance: ${event.businessRelevance}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = event.suggestedAngle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { onDraftInStudio(event) },
                            enabled = activeBusiness != null,
                            modifier = Modifier.testTag("calendar_draft_button_${event.id}")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "Draft", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Draft in Studio")
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        CreateCustomEventDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { title, dateIso, country, state, language, dateType, status, relevance, angle ->
                showAddDialog = false
                onCreateCustomEvent(title, dateIso, country, state, language, dateType, status, relevance, angle)
            }
        )
    }
}

@Composable
fun ApprovalsAuditScreen(
    activeBusiness: BusinessWorkspace?,
    draftsState: StreamState<List<CampaignDraft>>,
    auditLogsState: StreamState<List<AuditLogEntry>>,
    isSaving: Boolean,
    onEditDraft: (DraftContentEditInput) -> Unit,
    onTransitionDraft: (CampaignDraft, DraftStatus, String?) -> Unit,
    onOpenInPoster: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var statusFilter by remember { mutableStateOf<DraftStatus?>(null) }
    var showAuditSection by remember { mutableStateOf(false) }
    var editingDraft by remember { mutableStateOf<CampaignDraft?>(null) }
    var reviewTarget by remember { mutableStateOf<Pair<CampaignDraft, DraftStatus>?>(null) }

    val drafts = (draftsState as? StreamState.Success)?.data.orEmpty()
    val auditLogs = (auditLogsState as? StreamState.Success)?.data.orEmpty()
    val filteredDrafts = remember(drafts, statusFilter) {
        if (statusFilter == null) drafts else drafts.filter { it.statusEnum() == statusFilter }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeBusiness == null) {
            item {
                EmptyWorkspaceNotice("Create or select a business workspace in the Brand tab to inspect approvals and client activity logs.")
            }
            return@LazyColumn
        }

        item {
            com.example.brandflow.ui.components.BrandSpecSheetCard(
                sectionCode = "BRANDFLOW® GOVERNANCE",
                sectionLabel = "06 / APPROVALS & AUDIT",
                containerColor = com.example.ui.theme.Cornflower10
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Approval Queue & Audit Trail", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Atomic Firestore transactions validate draft version before every edit or status transition. Approving never publishes automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showAuditSection,
                            onClick = { showAuditSection = false },
                            label = { Text("Draft Queue (${drafts.size})") },
                            modifier = Modifier.testTag("approvals_queue_tab")
                        )
                        FilterChip(
                            selected = showAuditSection,
                            onClick = { showAuditSection = true },
                            label = { Text("Client Activity Log (${auditLogs.size})") },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("approvals_audit_tab")
                        )
                    }
                }
            }
        }

        if (!showAuditSection) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = statusFilter == null,
                                onClick = { statusFilter = null },
                                label = { Text("All") }
                            )
                        }
                        items(DraftStatus.entries) { status ->
                            FilterChip(
                                selected = statusFilter == status,
                                onClick = { statusFilter = status },
                                label = { Text(status.displayName) }
                            )
                        }
                    }
                }
            }

            if (draftsState is StreamState.Error) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = draftsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().padding(14.dp)
                        )
                    }
                }
            } else if (filteredDrafts.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = "No drafts in this filter yet. Generate and save a campaign in AI Content Studio.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }
            } else {
                items(filteredDrafts, key = { it.id }) { draft ->
                    DraftApprovalCard(
                        draft = draft,
                        isSaving = isSaving,
                        onEdit = { editingDraft = draft },
                        onOpenPoster = { onOpenInPoster(draft.id) },
                        onRequestTransition = { target ->
                            if (target == DraftStatus.APPROVED || target == DraftStatus.CHANGES_REQUESTED) {
                                reviewTarget = draft to target
                            } else {
                                onTransitionDraft(draft, target, null)
                            }
                        }
                    )
                }
            }
        } else {
            item {
                Surface(
                    color = PendingAmberContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = "Trust Boundary Notice: These records are CLIENT_APPEND_ONLY (immutable updates/deletes enforced in Firestore rules, but not server-verified tamper-proof). Server-verified audit trails for social publishing, OAuth, and RBAC require Phase 2 backend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PendingAmber,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
            if (auditLogs.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = "No activity logged yet for this workspace.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }
            } else {
                items(auditLogs, key = { it.id }) { entry ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.action,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.trustOrigin,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PendingAmber
                                )
                            }
                            Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Actor: ${entry.actorUid.take(12)}… • Target: ${entry.targetType}/${entry.targetId}${entry.draftVersion?.let { " • v$it" } ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    val draftToEdit = editingDraft
    if (draftToEdit != null) {
        EditDraftContentDialog(
            draft = draftToEdit,
            onDismiss = { editingDraft = null },
            onConfirm = { input ->
                editingDraft = null
                onEditDraft(input)
            }
        )
    }

    val pendingReview = reviewTarget
    if (pendingReview != null) {
        ReviewDecisionDialog(
            draft = pendingReview.first,
            targetStatus = pendingReview.second,
            onDismiss = { reviewTarget = null },
            onConfirm = { note ->
                val (d, status) = pendingReview
                reviewTarget = null
                onTransitionDraft(d, status, note)
            }
        )
    }
}

@Composable
private fun DraftApprovalCard(
    draft: CampaignDraft,
    isSaving: Boolean,
    onEdit: () -> Unit,
    onOpenPoster: () -> Unit,
    onRequestTransition: (DraftStatus) -> Unit
) {
    val status = draft.statusEnum()
    val allowedNext = ApprovalStateMachine.allowedNextStatuses(status)
    val canEdit = ApprovalStateMachine.canEditContent(status)

    val (badgeBg, badgeFg) = when (status) {
        DraftStatus.APPROVED -> ApprovedEmeraldContainer to ApprovedEmerald
        DraftStatus.PENDING_APPROVAL -> PendingAmberContainer to PendingAmber
        DraftStatus.CHANGES_REQUESTED -> AttentionCrimsonContainer to AttentionCrimson
        DraftStatus.DRAFT -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        text = "${status.displayName.uppercase()} • v${draft.version}",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "${draft.platformEnum().label} • ${draft.providerModel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(draft.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = draft.headline,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = draft.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!draft.reviewerNote.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Reviewer note: ${draft.reviewerNote}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(8.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canEdit) {
                    item {
                        OutlinedButton(onClick = onEdit, enabled = !isSaving) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit draft", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Edit v${draft.version}")
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = onOpenPoster) {
                        Icon(Icons.Filled.Brush, contentDescription = "Poster", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Poster")
                    }
                }
                items(allowedNext.toList()) { nextStatus ->
                    val label = when (nextStatus) {
                        DraftStatus.PENDING_APPROVAL -> "Submit for Review"
                        DraftStatus.APPROVED -> "Approve v${draft.version}"
                        DraftStatus.CHANGES_REQUESTED -> if (status == DraftStatus.APPROVED) "Re-open" else "Request Changes"
                        DraftStatus.DRAFT -> "Return to Draft"
                    }
                    Button(
                        onClick = { onRequestTransition(nextStatus) },
                        enabled = !isSaving,
                        modifier = Modifier.testTag("transition_${draft.id}_${nextStatus.name.lowercase()}")
                    ) {
                        if (nextStatus == DraftStatus.APPROVED) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                        }
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditDraftContentDialog(
    draft: CampaignDraft,
    onDismiss: () -> Unit,
    onConfirm: (DraftContentEditInput) -> Unit
) {
    BackHandler(onBack = onDismiss)
    var title by remember { mutableStateOf(draft.title) }
    var headline by remember { mutableStateOf(draft.headline) }
    var caption by remember { mutableStateOf(draft.caption) }
    var ctaText by remember { mutableStateOf(draft.ctaText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Draft (Optimistic Lock v${draft.version})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = headline,
                    onValueChange = { headline = it.take(140) },
                    label = { Text("Headline") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(2200) },
                    label = { Text("Caption") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ctaText,
                    onValueChange = { ctaText = it.take(80) },
                    label = { Text("CTA") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        DraftContentEditInput(
                            draftId = draft.id,
                            expectedVersion = draft.version,
                            title = title,
                            platform = draft.platformEnum(),
                            headline = headline,
                            caption = caption,
                            ctaText = ctaText,
                            hashtags = draft.hashtags,
                            posterTemplateId = draft.templateEnum(),
                            explicitOfferText = draft.explicitOfferText,
                            festivalId = draft.festivalId
                        )
                    )
                },
                enabled = title.trim().length >= 2 && headline.trim().length >= 2 && caption.trim().length >= 5 && ctaText.trim().length >= 2
            ) {
                Text("Save v${draft.version + 1}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ReviewDecisionDialog(
    draft: CampaignDraft,
    targetStatus: DraftStatus,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    BackHandler(onBack = onDismiss)
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${targetStatus.displayName} (v${draft.version})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (targetStatus == DraftStatus.APPROVED) {
                        "Confirm approval of exact version v${draft.version}. Approving marks this draft ready for manual export and does NOT publish automatically."
                    } else {
                        "Record revision notes for version v${draft.version}."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    label = { Text("Reviewer Note (Optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(note.takeIf { it.isNotBlank() }) }) {
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CreateCustomEventDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        String, String, String, String, String,
        FestivalDateType, FestivalVerificationStatus, String, String
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)
    var title by remember { mutableStateOf("") }
    var dateIso by remember {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
    var country by remember { mutableStateOf("IN") }
    var state by remember { mutableStateOf("TN") }
    var language by remember { mutableStateOf("en") }
    var dateType by remember { mutableStateOf(FestivalDateType.FIXED_DATE) }
    var status by remember { mutableStateOf(FestivalVerificationStatus.YEAR_VERIFIED) }
    var relevance by remember { mutableStateOf("Local promotion & customer engagement") }
    var angle by remember { mutableStateOf("Announce verified campaign highlight") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Custom Marketing Event") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Event Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dateIso,
                    onValueChange = { dateIso = it.take(10) },
                    label = { Text("Date (YYYY-MM-DD) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it.take(16) },
                        label = { Text("Country") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state,
                        onValueChange = { state = it.take(40) },
                        label = { Text("State") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = language,
                        onValueChange = { language = it.take(16) },
                        label = { Text("Lang") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FestivalDateType.entries.forEach { t ->
                        FilterChip(
                            selected = dateType == t,
                            onClick = { dateType = t },
                            label = { Text(if (t == FestivalDateType.FIXED_DATE) "Fixed" else "Lunar/Reg.") }
                        )
                    }
                }
                OutlinedTextField(
                    value = relevance,
                    onValueChange = { relevance = it.take(160) },
                    label = { Text("Business Relevance") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = angle,
                    onValueChange = { angle = it.take(300) },
                    label = { Text("Suggested Angle") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(title, dateIso, country, state, language, dateType, status, relevance, angle)
                },
                enabled = title.trim().length >= 2 && dateIso.isValidIsoCalendarDate()
            ) {
                Text("Save Event")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

internal fun String.isValidIsoCalendarDate(): Boolean {
    val value = trim()
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(value)) return false
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val position = ParsePosition(0)
    val parsed = format.parse(value, position)
    return parsed != null && position.index == value.length && format.format(parsed) == value
}
