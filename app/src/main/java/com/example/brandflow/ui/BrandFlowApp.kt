package com.example.brandflow.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.brandflow.data.auth.firebaseAuthOrNull
import com.example.brandflow.data.auth.googleWebClientIdOrNull
import com.example.brandflow.data.auth.signOutSafely
import com.example.brandflow.ui.screens.AiContentStudioScreen
import com.example.brandflow.ui.screens.ApprovalsAuditScreen
import com.example.brandflow.ui.screens.AuthScreen
import com.example.brandflow.ui.screens.DeterministicPosterScreen
import com.example.brandflow.ui.screens.FestivalCalendarScreen
import com.example.brandflow.ui.screens.WorkspacesBrandScreen
import com.google.firebase.auth.FirebaseAuth
import java.util.UUID

@Composable
fun BrandFlowApp() {
    val auth = remember { firebaseAuthOrNull() }
    BrandFlowApp(firebaseAuth = auth)
}

@Composable
internal fun BrandFlowApp(firebaseAuth: FirebaseAuth?) {
    val context = LocalContext.current
    val googleSignInAvailable = remember(context, firebaseAuth) {
        firebaseAuth != null && context.googleWebClientIdOrNull() != null
    }
    var currentUser by remember(firebaseAuth) { mutableStateOf(firebaseAuth?.currentUser) }
    var guestSessionId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(firebaseAuth) {
        val listener = firebaseAuth?.let { auth ->
            FirebaseAuth.AuthStateListener {
                currentUser = it.currentUser
                if (it.currentUser != null) {
                    guestSessionId = null
                }
            }.also(auth::addAuthStateListener)
        }
        onDispose {
            if (listener != null) {
                firebaseAuth?.removeAuthStateListener(listener)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        com.example.brandflow.ui.components.AnimatedGeometricPatternBackground(
            modifier = Modifier.fillMaxSize()
        )

        val user = currentUser
        val activeGuestId = guestSessionId
        when {
            user != null -> {
                // Key by uid so signing out or switching Google accounts disposes previous listeners and ViewModels.
                key(user.uid) {
                    AuthenticatedStudioShell(
                        ownerUid = user.uid,
                        userEmail = user.email.orEmpty(),
                        isGuestSession = false,
                        onSignedOut = { currentUser = null }
                    )
                }
            }

            activeGuestId != null -> {
                // Temporary in-memory guest session — no Firebase Auth or Firestore calls.
                key(activeGuestId) {
                    AuthenticatedStudioShell(
                        ownerUid = activeGuestId,
                        userEmail = "",
                        isGuestSession = true,
                        onSignedOut = { guestSessionId = null }
                    )
                }
            }

            else -> {
                AuthScreen(
                    googleSignInEnabled = googleSignInAvailable,
                    onAuthSuccess = {
                        guestSessionId = null
                        currentUser = firebaseAuth?.currentUser
                    },
                    onContinueAsGuest = {
                        guestSessionId = "guest_${UUID.randomUUID().toString().replace("-", "").take(10)}"
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatedStudioShell(
    ownerUid: String,
    userEmail: String,
    isGuestSession: Boolean = false,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BrandFlowViewModel = viewModel(
        key = "${if (isGuestSession) "guest" else "auth"}_$ownerUid",
        factory = viewModelFactory {
            initializer {
                if (isGuestSession) {
                    BrandFlowViewModel.createGuest(context.applicationContext, ownerUid)
                } else {
                    BrandFlowViewModel.createDefault(context.applicationContext, ownerUid)
                }
            }
        }
    )

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val businessesState by viewModel.businessesState.collectAsStateWithLifecycle()
    val activeBusiness by viewModel.activeBusiness.collectAsStateWithLifecycle()
    val brandGuidelineState by viewModel.brandGuidelineState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val allCalendarEvents by viewModel.allCalendarEvents.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val aiStudioState by viewModel.aiStudioState.collectAsStateWithLifecycle()
    val anchoredEvent by viewModel.anchoredEvent.collectAsStateWithLifecycle()
    val selectedPosterDraftId by viewModel.selectedPosterDraftId.collectAsStateWithLifecycle()
    val localLogoAsset by viewModel.localLogoAsset.collectAsStateWithLifecycle()
    val localLogoBitmap by viewModel.localLogoBitmap.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSavingMutation.collectAsStateWithLifecycle()

    val guideline = (brandGuidelineState as? StreamState.Success)?.data
    val drafts = (draftsState as? StreamState.Success)?.data.orEmpty()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = com.example.ui.theme.Mirage.copy(alpha = 0.86f)
                        ),
                        title = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                com.example.brandflow.ui.components.BrandFlowGeometricMark(
                                    size = 24.dp,
                                    markColor = com.example.ui.theme.CornflowerBlue
                                )
                                Column {
                                    Text(
                                        text = activeBusiness?.name ?: "BrandFlow AI",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = com.example.ui.theme.CrispWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            isGuestSession -> "GUEST SESSION • TEMPORARY"
                                            userEmail.isNotBlank() -> "OWNER • $userEmail"
                                            else -> "OWNER-SCOPED BRAND SYSTEM"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = com.example.ui.theme.Cornflower40,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    if (isGuestSession) {
                                        viewModel.selectBusiness(null)
                                        onSignedOut()
                                    } else {
                                        signOutSafely(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            onBeforeSignOut = { viewModel.selectBusiness(null) },
                                            onSignOutComplete = onSignedOut
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = if (isGuestSession) "Exit guest session" else "Sign out",
                                    tint = com.example.ui.theme.CrispWhite
                                )
                            }
                        }
                    )
                    androidx.compose.material3.HorizontalDivider(
                        thickness = 1.dp,
                        color = com.example.ui.theme.CornflowerBlue.copy(alpha = 0.30f)
                    )
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    Column {
                        androidx.compose.material3.HorizontalDivider(
                            thickness = 1.dp,
                            color = com.example.ui.theme.CornflowerBlue.copy(alpha = 0.30f)
                        )
                        NavigationBar(
                            containerColor = com.example.ui.theme.Mirage.copy(alpha = 0.90f),
                            tonalElevation = 0.dp
                        ) {
                            BrandFlowTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                        selectedIconColor = com.example.ui.theme.CrispWhite,
                                        selectedTextColor = com.example.ui.theme.Cornflower20,
                                        indicatorColor = com.example.ui.theme.CornflowerBlue.copy(alpha = 0.42f),
                                        unselectedIconColor = com.example.ui.theme.Mirage40,
                                        unselectedTextColor = com.example.ui.theme.Mirage40
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = com.example.ui.theme.Mirage.copy(alpha = 0.90f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        BrandFlowTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                                    selectedIconColor = com.example.ui.theme.CrispWhite,
                                    selectedTextColor = com.example.ui.theme.Cornflower20,
                                    indicatorColor = com.example.ui.theme.CornflowerBlue.copy(alpha = 0.42f),
                                    unselectedIconColor = com.example.ui.theme.Mirage40,
                                    unselectedTextColor = com.example.ui.theme.Mirage40
                                ),
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        if (errorBanner != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = errorBanner.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { viewModel.clearBanners() }) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        } else if (bannerMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = bannerMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { viewModel.clearBanners() }) {
                                        Text("OK")
                                    }
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (activeTab) {
                                BrandFlowTab.BRAND -> WorkspacesBrandScreen(
                                    businessesState = businessesState,
                                    activeBusiness = activeBusiness,
                                    guidelineState = brandGuidelineState,
                                    localLogoAsset = localLogoAsset,
                                    localLogoBitmap = localLogoBitmap,
                                    isSaving = isSaving,
                                    onSelectBusiness = { viewModel.selectBusiness(it) },
                                    onCreateBusiness = { n, i, r, m -> viewModel.createBusiness(n, i, r, m) },
                                    onUpdateAutomationMode = { viewModel.updateAutomationMode(it) },
                                    onSaveBrandGuideline = { t, v, a, p, ac, c, b ->
                                        viewModel.saveBrandGuideline(t, v, a, p, ac, c, b)
                                    },
                                    onLogoPicked = { uri -> viewModel.importLocalLogoFromPicker(context, uri) },
                                    onRemoveLogo = { viewModel.removeLocalLogo() }
                                )

                                BrandFlowTab.STUDIO -> AiContentStudioScreen(
                                    activeBusiness = activeBusiness,
                                    guideline = guideline,
                                    anchoredEvent = anchoredEvent,
                                    aiState = aiStudioState,
                                    isSaving = isSaving,
                                    onClearAnchoredEvent = { viewModel.clearAnchoredFestival() },
                                    onGenerate = { p, g, o, tmpl -> viewModel.generateAiDraft(p, g, o, tmpl) },
                                    onSaveGeneratedDraft = { viewModel.persistGeneratedDraft() },
                                    onOpenInPoster = { viewModel.openDraftInPoster(it) }
                                )

                                BrandFlowTab.POSTER -> DeterministicPosterScreen(
                                    activeBusiness = activeBusiness,
                                    guideline = guideline,
                                    drafts = drafts,
                                    selectedDraftId = selectedPosterDraftId,
                                    localLogoBitmap = localLogoBitmap,
                                    onSelectDraft = { id -> if (id != null) viewModel.openDraftInPoster(id) },
                                    onExportPosterPng = { cacheDir, spec ->
                                        viewModel.exportPosterToTempCache(cacheDir, spec)
                                    }
                                )

                                BrandFlowTab.CALENDAR -> FestivalCalendarScreen(
                                    activeBusiness = activeBusiness,
                                    events = allCalendarEvents,
                                    onDraftInStudio = { viewModel.anchorFestivalInStudio(it) },
                                    onCreateCustomEvent = { t, d, co, st, la, dt, vs, rel, ang ->
                                        viewModel.createCustomEvent(t, d, co, st, la, dt, vs, rel, ang)
                                    }
                                )

                                BrandFlowTab.APPROVALS -> ApprovalsAuditScreen(
                                    activeBusiness = activeBusiness,
                                    draftsState = draftsState,
                                    auditLogsState = auditLogsState,
                                    isSaving = isSaving,
                                    onEditDraft = { viewModel.editDraftContent(it) },
                                    onTransitionDraft = { d, s, n -> viewModel.transitionDraftStatus(d, s, n) },
                                    onOpenInPoster = { viewModel.openDraftInPoster(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: BrandFlowTab): ImageVector = when (tab) {
    BrandFlowTab.BRAND -> Icons.Filled.Storefront
    BrandFlowTab.STUDIO -> Icons.Filled.AutoAwesome
    BrandFlowTab.POSTER -> Icons.Filled.Brush
    BrandFlowTab.CALENDAR -> Icons.Filled.CalendarMonth
    BrandFlowTab.APPROVALS -> Icons.Filled.FactCheck
}
