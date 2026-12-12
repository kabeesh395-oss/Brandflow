package com.example.brandflow.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.brandflow.domain.festival.FestivalCatalog
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.BusinessWorkspace
import com.example.brandflow.domain.model.CampaignDraft
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.MarketingEvent
import com.example.brandflow.domain.model.PosterTemplateId
import com.example.brandflow.domain.poster.DeterministicPosterRenderer
import com.example.brandflow.domain.poster.PosterAspectRatio
import com.example.brandflow.domain.poster.PosterSpec
import com.example.brandflow.ui.AiStudioState
import com.example.ui.theme.ApprovedEmerald
import com.example.ui.theme.ApprovedEmeraldContainer
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberContainer
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun AiContentStudioScreen(
    activeBusiness: BusinessWorkspace?,
    guideline: BrandGuideline?,
    anchoredEvent: MarketingEvent?,
    aiState: AiStudioState,
    isSaving: Boolean,
    onClearAnchoredEvent: () -> Unit,
    onGenerate: (CampaignPlatform, String, String, PosterTemplateId) -> Unit,
    onSaveGeneratedDraft: () -> Unit,
    onOpenInPoster: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPlatform by remember { mutableStateOf(CampaignPlatform.INSTAGRAM) }
    var selectedTemplate by remember { mutableStateOf(PosterTemplateId.EDITORIAL_FRAME) }
    var campaignGoal by remember(anchoredEvent?.id) {
        mutableStateOf(
            anchoredEvent?.let { "Campaign for ${it.title}: ${it.suggestedAngle}" }.orEmpty()
        )
    }
    var explicitOffer by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (activeBusiness == null) {
            item {
                EmptyWorkspaceNotice("Create or select a business workspace in the Brand tab to use AI Content Studio.")
            }
            return@LazyColumn
        }

        item {
            com.example.brandflow.ui.components.GeometricRingsHeroBanner(
                eyebrow = "AI CONTENT STUDIO",
                title = "Grounded Campaign Copy",
                subtitle = "Provider-independent Gemini workflow grounded in ${activeBusiness.name}'s Brand Memory with Brand Claim Guard.",
                backgroundColor = com.example.ui.theme.Mirage,
                ringColor = com.example.ui.theme.CornflowerBlue.copy(alpha = 0.55f),
                secondaryRingColor = com.example.ui.theme.JungleGreen.copy(alpha = 0.45f),
                contentColor = com.example.ui.theme.CrispWhite,
                badgeText = "CLAIM GUARD"
            )
        }

        item {
            com.example.brandflow.ui.components.BrandSpecSheetCard(
                sectionCode = "BRANDFLOW® STUDIO",
                sectionLabel = "03 / BRIEF"
            ) {
                Text("AI Content Studio", style = MaterialTheme.typography.headlineSmall)

                    if (anchoredEvent != null) {
                        Surface(
                            color = PendingAmberContainer,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Anchored: ${anchoredEvent.title} (${anchoredEvent.dateIso})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PendingAmber
                                    )
                                    if (FestivalCatalog.requiresManualDateVerification(anchoredEvent)) {
                                        Text(
                                            text = "Variable / unverified regional date — verify calendar date before manual posting.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PendingAmber
                                        )
                                    }
                                }
                                IconButton(onClick = onClearAnchoredEvent) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove anchored event")
                                }
                            }
                        }
                    }

                    Text("Target Channel", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CampaignPlatform.entries) { platform ->
                            FilterChip(
                                selected = selectedPlatform == platform,
                                onClick = { selectedPlatform = platform },
                                label = { Text(platform.label) },
                                modifier = Modifier.testTag("studio_platform_${platform.name.lowercase()}")
                            )
                        }
                    }

                    Text("Poster Layout Template", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PosterTemplateId.entries) { tmpl ->
                            FilterChip(
                                selected = selectedTemplate == tmpl,
                                onClick = { selectedTemplate = tmpl },
                                label = { Text(tmpl.displayName) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = campaignGoal,
                        onValueChange = { campaignGoal = it.take(400) },
                        label = { Text("Campaign Brief / Goal *") },
                        placeholder = { Text("e.g., Introduce weekend tasting menu for local families") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("studio_goal_input")
                    )

                    OutlinedTextField(
                        value = explicitOffer,
                        onValueChange = { explicitOffer = it.take(100) },
                        label = { Text("Explicit Offer or Price (Optional)") },
                        placeholder = { Text("Leave blank if none — Brand Claim Guard blocks invented offers") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("studio_offer_input")
                    )

                    if (guideline?.contactLine.isNullOrBlank()) {
                        Text(
                            text = "Tip: Add a verified contact line in Brand Memory if you want contact details allowed in copy and posters.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    Button(
                        onClick = {
                            onGenerate(selectedPlatform, campaignGoal, explicitOffer, selectedTemplate)
                        },
                        enabled = aiState !is AiStudioState.Generating && campaignGoal.trim().length >= 4,
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("studio_generate_button")
                    ) {
                        if (aiState is AiStudioState.Generating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Generating...")
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Generate Grounded Draft")
                        }
                    }
                }
            }

        // Studio Output / Status Card
        item {
            when (aiState) {
                AiStudioState.Idle -> Unit
                is AiStudioState.Generating -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(aiState.statusMessage, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is AiStudioState.Failed -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = "Error", tint = MaterialTheme.colorScheme.error)
                                Text(
                                    text = "Generation Stopped — No Draft Saved",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = aiState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            aiState.violations.forEach { v ->
                                Text(
                                    text = "• $v",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
                is AiStudioState.Generated -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, ApprovedEmerald)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = ApprovedEmeraldContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = "CLAIM GUARD PASSED • ${aiState.draft.providerModelUsed}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApprovedEmerald,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(aiState.draft.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = aiState.draft.headline,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(aiState.draft.caption, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "CTA: ${aiState.draft.ctaText}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            if (aiState.draft.hashtags.isNotEmpty()) {
                                Text(
                                    text = aiState.draft.hashtags.joinToString(" "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            if (aiState.draft.visualDirectionNote.isNotBlank()) {
                                Text(
                                    text = "Visual Direction: ${aiState.draft.visualDirectionNote}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onSaveGeneratedDraft,
                                    enabled = aiState.savedDraftId == null && !isSaving,
                                    modifier = Modifier.weight(1f).testTag("studio_save_draft_button")
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = "Save draft", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(if (aiState.savedDraftId != null) "Saved (v1)" else "Save Draft (v1)")
                                }
                                if (aiState.savedDraftId != null) {
                                    OutlinedButton(
                                        onClick = { onOpenInPoster(aiState.savedDraftId) },
                                        modifier = Modifier.testTag("studio_open_poster_button")
                                    ) {
                                        Icon(Icons.Filled.Brush, contentDescription = "Poster", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("Poster")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeterministicPosterScreen(
    activeBusiness: BusinessWorkspace?,
    guideline: BrandGuideline?,
    drafts: List<CampaignDraft>,
    selectedDraftId: String?,
    localLogoBitmap: Bitmap?,
    onSelectDraft: (String?) -> Unit,
    onExportPosterPng: suspend (File, PosterSpec) -> Result<File>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val selectedDraft = drafts.firstOrNull { it.id == selectedDraftId } ?: drafts.firstOrNull()

    var templateId by remember(selectedDraft?.id) {
        mutableStateOf(selectedDraft?.templateEnum() ?: PosterTemplateId.EDITORIAL_FRAME)
    }
    var aspectRatio by remember { mutableStateOf(PosterAspectRatio.SQUARE_1_1) }
    var headline by remember(selectedDraft?.id, activeBusiness?.id) {
        mutableStateOf(
            selectedDraft?.headline?.ifBlank { null }
                ?: activeBusiness?.let { "Crafted by ${it.name}" }
                ?: "Editorial Campaign Poster"
        )
    }
    var bodySnippet by remember(selectedDraft?.id) {
        mutableStateOf(
            selectedDraft?.caption?.take(180)?.ifBlank { null }
                ?: "Deterministic Canvas layout keeps business name, offer, logo, and verified contact line 100% accurate."
        )
    }
    var ctaText by remember(selectedDraft?.id) {
        mutableStateOf(selectedDraft?.ctaText?.ifBlank { "Explore Now" } ?: "Explore Now")
    }
    var offerText by remember(selectedDraft?.id) {
        mutableStateOf(selectedDraft?.explicitOfferText.orEmpty())
    }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val spec = remember(
        activeBusiness,
        guideline,
        headline,
        bodySnippet,
        ctaText,
        offerText,
        templateId,
        aspectRatio
    ) {
        PosterSpec(
            businessName = activeBusiness?.name ?: "Your Business",
            tagline = guideline?.tagline.orEmpty(),
            headline = headline.ifBlank { "Campaign Headline" },
            bodySnippet = bodySnippet,
            ctaText = ctaText,
            explicitOfferText = offerText.takeIf { it.isNotBlank() },
            contactLine = guideline?.contactLine.orEmpty(),
            primaryColorHex = guideline?.primaryColorHex ?: "#665EF3",
            accentColorHex = guideline?.accentColorHex ?: "#12B76A",
            templateId = templateId,
            aspectRatio = aspectRatio
        )
    }

    val previewBitmap = remember(spec, localLogoBitmap) {
        DeterministicPosterRenderer.renderBitmap(spec, localLogoBitmap)
    }
    DisposableEffect(previewBitmap) {
        onDispose {
            if (!previewBitmap.isRecycled) {
                previewBitmap.recycle()
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (activeBusiness == null) {
            item {
                EmptyWorkspaceNotice("Create or select a business workspace in the Brand tab to render deterministic posters.")
            }
            return@LazyColumn
        }

        item {
            com.example.brandflow.ui.components.BrandSpecSheetCard(
                sectionCode = "BRANDFLOW® CANVAS",
                sectionLabel = "04 / POSTER SYSTEM"
            ) {
                Text("Deterministic Poster Canvas", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Programmatic Android Canvas guarantees exact brand typography, geometric motifs, logo, and verified contact line — zero AI text garbling.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                    if (drafts.isNotEmpty()) {
                        Text("Load from Saved Draft", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(drafts, key = { it.id }) { draft ->
                                FilterChip(
                                    selected = draft.id == selectedDraft?.id,
                                    onClick = { onSelectDraft(draft.id) },
                                    label = { Text("${draft.title.take(22)} (v${draft.version})") }
                                )
                            }
                        }
                    }

                    // Rendered Canvas Poster Preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center
                    ) {
                        val ratio = aspectRatio.widthPx.toFloat() / aspectRatio.heightPx.toFloat()
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Deterministic poster preview for ${activeBusiness.name}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio)
                                .testTag("deterministic_poster_preview")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosterAspectRatio.entries.forEach { ratio ->
                            FilterChip(
                                selected = aspectRatio == ratio,
                                onClick = { aspectRatio = ratio },
                                label = { Text(ratio.label) }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PosterTemplateId.entries) { tmpl ->
                            FilterChip(
                                selected = templateId == tmpl,
                                onClick = { templateId = tmpl },
                                label = { Text(tmpl.displayName) },
                                modifier = Modifier.testTag("poster_template_${tmpl.name.lowercase()}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = headline,
                        onValueChange = { headline = it.take(140) },
                        label = { Text("Poster Headline") },
                        modifier = Modifier.fillMaxWidth().testTag("poster_headline_input")
                    )
                    OutlinedTextField(
                        value = offerText,
                        onValueChange = { offerText = it.take(100) },
                        label = { Text("Explicit Offer Badge (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bodySnippet,
                        onValueChange = { bodySnippet = it.take(240) },
                        label = { Text("Supporting Copy") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ctaText,
                        onValueChange = { ctaText = it.take(80) },
                        label = { Text("Call-to-Action Pill") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (exportStatus != null) {
                        Text(
                            text = exportStatus.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                exportStatus = "Rendering PNG into disposable cache..."
                                val res = onExportPosterPng(context.cacheDir, spec)
                                res.onSuccess { outFile ->
                                    exportStatus = "Exported PNG (${outFile.length() / 1024} KB) to temp cache."
                                    val shareUri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        outFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Poster PNG"))
                                }.onFailure { err ->
                                    exportStatus = "Export failed: ${err.message}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_poster_png_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share PNG", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Export & Share PNG")
                    }
                }
            }
        }
    }

@Composable
fun EmptyWorkspaceNotice(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Workspace Required", style = MaterialTheme.typography.titleMedium)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
