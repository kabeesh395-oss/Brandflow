package com.example.brandflow.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.brandflow.domain.adapters.IntegrationContractCard
import com.example.brandflow.domain.adapters.Phase1IntegrationRegistry
import com.example.brandflow.domain.model.AutomationMode
import com.example.brandflow.domain.model.BrandAssetRef
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.BusinessWorkspace
import com.example.brandflow.domain.poster.PosterColorParser
import com.example.brandflow.ui.StreamState
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberContainer

@Composable
fun WorkspacesBrandScreen(
    businessesState: StreamState<List<BusinessWorkspace>>,
    activeBusiness: BusinessWorkspace?,
    guidelineState: StreamState<BrandGuideline?>,
    localLogoAsset: BrandAssetRef.LocalPersistentAsset?,
    localLogoBitmap: Bitmap?,
    isSaving: Boolean,
    onSelectBusiness: (String) -> Unit,
    onCreateBusiness: (String, String, String, AutomationMode) -> Unit,
    onUpdateAutomationMode: (AutomationMode) -> Unit,
    onSaveBrandGuideline: (String, String, String, String, String, String, String) -> Unit,
    onLogoPicked: (String) -> Unit,
    onRemoveLogo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onLogoPicked(uri.toString())
        }
    }

    val businesses = (businessesState as? StreamState.Success)?.data.orEmpty()
    val guideline = (guidelineState as? StreamState.Success)?.data

    var tagline by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.tagline.orEmpty())
    }
    var voiceTone by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.voiceTone?.ifBlank { "Clear, editorial, trustworthy" } ?: "Clear, editorial, trustworthy")
    }
    var targetAudience by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.targetAudience.orEmpty())
    }
    var primaryColorHex by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.primaryColorHex?.ifBlank { "#665EF3" } ?: "#665EF3")
    }
    var accentColorHex by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.accentColorHex?.ifBlank { "#12B76A" } ?: "#12B76A")
    }
    var contactLine by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.contactLine.orEmpty())
    }
    var bannedPhrases by remember(activeBusiness?.id, guideline?.updatedAt) {
        mutableStateOf(guideline?.bannedPhrases?.joinToString(", ").orEmpty())
    }

    LaunchedEffect(guideline) {
        if (guideline != null) {
            tagline = guideline.tagline
            voiceTone = guideline.voiceTone.ifBlank { "Clear, editorial, trustworthy" }
            targetAudience = guideline.targetAudience
            primaryColorHex = guideline.primaryColorHex.ifBlank { "#665EF3" }
            accentColorHex = guideline.accentColorHex.ifBlank { "#12B76A" }
            contactLine = guideline.contactLine
            bannedPhrases = guideline.bannedPhrases.joinToString(", ")
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Multi-Business Tenant Workspace Switcher
        item {
            com.example.brandflow.ui.components.BrandSpecSheetCard(
                sectionCode = "BRANDFLOW® GUIDELINES",
                sectionLabel = "01 / WORKSPACES"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Business Workspaces",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Owner-scoped tenant isolation (collaborative teams deferred to Phase 2)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("create_workspace_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "New business", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("New")
                    }
                }

                when (businessesState) {
                    StreamState.Loading -> Text(
                        text = "Loading workspaces...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    is StreamState.Error -> Text(
                        text = businessesState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    is StreamState.Success -> {
                        if (businesses.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "No business workspace yet",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Create your first isolated business tenant to configure Brand Memory, generate grounded campaigns, and render deterministic posters.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        modifier = Modifier.testTag("empty_create_workspace_button")
                                    ) {
                                        Text("Create First Business")
                                    }
                                }
                            }
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(businesses, key = { it.id }) { biz ->
                                    val selected = biz.id == activeBusiness?.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectBusiness(biz.id) },
                                        label = { Text(biz.name) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (selected) Icons.Filled.Check else Icons.Filled.Business,
                                                contentDescription = biz.name,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("workspace_chip_${biz.id}")
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeBusiness != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activeBusiness.industry.uppercase()} • ${activeBusiness.region.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Tenant ID: ${activeBusiness.id}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "Automation Governance (Autonomous Publishing Locked Off)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutomationMode.entries.forEach { mode ->
                            FilterChip(
                                selected = activeBusiness.automationModeEnum() == mode,
                                onClick = { onUpdateAutomationMode(mode) },
                                label = { Text(mode.displayName) },
                                modifier = Modifier.testTag("automation_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // 2. Brand Memory, Logo Safezone & Live "Using Tints" Color Matrix
        if (activeBusiness != null) {
            item {
                com.example.brandflow.ui.components.BrandSpecSheetCard(
                    sectionCode = "PRIMARY LOGO & TINTS",
                    sectionLabel = "02 / BRAND MEMORY"
                ) {
                    Text(
                        text = "Brand Memory — ${activeBusiness.name}",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Grounds AI copywriting, Brand Claim Guard, and Deterministic Poster rendering.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Logo Safezone Specimen Row
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.brandflow.ui.components.LogoSafezoneFrame {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(PosterColorParser.parseHexOrDefault(primaryColorHex, 0xFF665EF3.toInt()))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (localLogoBitmap != null && !localLogoBitmap.isRecycled) {
                                        Image(
                                            bitmap = localLogoBitmap.asImageBitmap(),
                                            contentDescription = "Business logo preview",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        com.example.brandflow.ui.components.BrandFlowGeometricMark(
                                            size = 28.dp,
                                            markColor = Color.White
                                        )
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (localLogoAsset != null) "Logo Safezone • Local Ready" else "Logo Safezone • No Logo Selected",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Stored in app-private filesDir on this device only. Never written as a content:// URI to Firestore; cross-device sync is unavailable in Phase 1.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.testTag("pick_logo_button")
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = "Pick logo", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(if (localLogoAsset != null) "Replace" else "Pick Logo")
                                    }
                                    if (localLogoAsset != null) {
                                        TextButton(
                                            onClick = onRemoveLogo,
                                            modifier = Modifier.testTag("remove_logo_button")
                                        ) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove logo", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.size(4.dp))
                                            Text("Remove")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = tagline,
                        onValueChange = { tagline = it.take(140) },
                        label = { Text("Tagline") },
                        placeholder = { Text("e.g., Small-batch Nilgiri roasts crafted daily") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("brand_tagline_input")
                    )

                    OutlinedTextField(
                        value = voiceTone,
                        onValueChange = { voiceTone = it.take(80) },
                        label = { Text("Brand Voice & Tone *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("brand_voice_input")
                    )

                    OutlinedTextField(
                        value = targetAudience,
                        onValueChange = { targetAudience = it.take(180) },
                        label = { Text("Target Audience") },
                        modifier = Modifier.fillMaxWidth().testTag("brand_audience_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = primaryColorHex,
                            onValueChange = { primaryColorHex = it.take(7) },
                            label = { Text("Primary Hex") },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(PosterColorParser.parseHexOrDefault(primaryColorHex, 0xFF665EF3.toInt())))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("brand_primary_hex_input")
                        )
                        OutlinedTextField(
                            value = accentColorHex,
                            onValueChange = { accentColorHex = it.take(7) },
                            label = { Text("Accent Hex") },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(PosterColorParser.parseHexOrDefault(accentColorHex, 0xFF12B76A.toInt())))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("brand_accent_hex_input")
                        )
                    }

                    // Live interactive "Using Tints" 80/60/40/20/10 brand color scale
                    com.example.brandflow.ui.components.ColorTintMatrixPreview(
                        primaryColorHex = primaryColorHex,
                        accentColorHex = accentColorHex
                    )

                    OutlinedTextField(
                        value = contactLine,
                        onValueChange = { contactLine = it.take(140) },
                        label = { Text("Verified Contact Line (Phone / Web / Handle)") },
                        placeholder = { Text("e.g., +91 98400 00000 | kovaicraft.example") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("brand_contact_input")
                    )

                    OutlinedTextField(
                        value = bannedPhrases,
                        onValueChange = { bannedPhrases = it.take(300) },
                        label = { Text("Banned Phrases (comma-separated)") },
                        placeholder = { Text("e.g., guaranteed, cheapest, #1") },
                        modifier = Modifier.fillMaxWidth().testTag("brand_banned_input")
                    )

                    Button(
                        onClick = {
                            onSaveBrandGuideline(
                                tagline,
                                voiceTone,
                                targetAudience,
                                primaryColorHex,
                                accentColorHex,
                                contactLine,
                                bannedPhrases
                            )
                        },
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_brand_memory_button")
                    ) {
                        Text(if (isSaving) "Saving..." else "Save Brand Memory")
                    }
                }
            }
        }

        // 3. Honest Phase 1 Foundation Contracts (Unconfigured External Adapters)
        item {
            Surface(
                color = com.example.ui.theme.Mirage.copy(alpha = 0.78f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, com.example.ui.theme.CornflowerBlue.copy(alpha = 0.40f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "External Adapter Contracts (Phase 2 Boundaries)",
                        style = MaterialTheme.typography.titleLarge,
                        color = com.example.ui.theme.CrispWhite
                    )
                    Text(
                        text = "Replaceable interfaces prepared for GitHub → Antigravity implementation. No mocked APIs or fabricated analytics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = com.example.ui.theme.Cornflower20
                    )
                }
            }
        }

        items(Phase1IntegrationRegistry.contractCards, key = { it.id }) { card ->
            IntegrationContractCardView(card)
        }
    }

    if (showCreateDialog) {
        CreateWorkspaceDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, industry, region, mode ->
                showCreateDialog = false
                onCreateBusiness(name, industry, region, mode)
            }
        )
    }
}

@Composable
private fun IntegrationContractCardView(card: IntegrationContractCard) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LinkOff,
                        contentDescription = card.title,
                        tint = PendingAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(text = card.title, style = MaterialTheme.typography.titleMedium)
                }
                Surface(
                    color = PendingAmberContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = card.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = PendingAmber,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(text = card.phase1Summary, style = MaterialTheme.typography.bodySmall)
            Text(
                text = card.officialApiOrOssNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = "Cost or prerequisite",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = card.costOrBlockerNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun CreateWorkspaceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, AutomationMode) -> Unit
) {
    BackHandler(onBack = onDismiss)
    var name by remember { mutableStateOf("") }
    var industry by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("IN-TN") }
    var mode by remember { mutableStateOf(AutomationMode.APPROVAL_REQUIRED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Business Workspace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_biz_name_input")
                )
                OutlinedTextField(
                    value = industry,
                    onValueChange = { industry = it.take(60) },
                    label = { Text("Industry *") },
                    placeholder = { Text("e.g., Specialty Coffee, Textiles, SaaS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_biz_industry_input")
                )
                OutlinedTextField(
                    value = region,
                    onValueChange = { region = it.take(60) },
                    label = { Text("Primary Region *") },
                    placeholder = { Text("e.g., IN-TN, US-CA, GLOBAL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_biz_region_input")
                )
                Text("Governance Mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutomationMode.entries.forEach { item ->
                        FilterChip(
                            selected = mode == item,
                            onClick = { mode = item },
                            label = { Text(item.displayName) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, industry, region, mode) },
                enabled = name.trim().length >= 2 && industry.trim().length >= 2 && region.trim().length >= 2,
                modifier = Modifier.testTag("dialog_create_workspace_confirm")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
