package com.example.brandflow.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.brandflow.data.auth.attemptAutoSignIn
import com.example.brandflow.data.auth.onGoogleSignInClicked
import com.example.brandflow.ui.components.BrandFlowGeometricMark
import com.example.ui.theme.CornflowerBlue
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.Mirage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier,
    onContinueAsGuest: () -> Unit = {},
    googleSignInEnabled: Boolean = true,
    enableAutoSignIn: Boolean = true,
    introDurationMs: Long = 1400L
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var showIntro by remember { mutableStateOf(introDurationMs > 0L) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(enableAutoSignIn, googleSignInEnabled) {
        if (enableAutoSignIn && googleSignInEnabled) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = onAuthSuccess,
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    LaunchedEffect(showIntro, introDurationMs) {
        if (showIntro && introDurationMs > 0L) {
            delay(introDurationMs)
            showIntro = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        AnimatedContent(
            targetState = showIntro,
            transitionSpec = {
                (fadeIn(animationSpec = tween(420, easing = FastOutSlowInEasing)) +
                    slideInVertically(animationSpec = tween(420, easing = FastOutSlowInEasing)) { it / 14 })
                    .togetherWith(fadeOut(animationSpec = tween(260)))
            },
            label = "intro_to_login_transition",
            modifier = Modifier.fillMaxSize()
        ) { isIntroStage ->
            if (isIntroStage) {
                BrandIntroStage(
                    onSkip = { showIntro = false }
                )
            } else {
                CleanLoginStage(
                    isSigningIn = isSigningIn,
                    authError = authError,
                    googleSignInEnabled = googleSignInEnabled,
                    onGoogleSignInClick = {
                        authError = null
                        isSigningIn = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isSigningIn = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isSigningIn = false
                                authError = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isSigningIn = false
                            }
                        )
                    },
                    onContinueAsGuestClick = onContinueAsGuest
                )
            }
        }
    }
}

@Composable
private fun BrandIntroStage(
    onSkip: () -> Unit
) {
    val scale = remember { Animatable(0.86f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            alpha.animateTo(1f, animationSpec = tween(480, easing = FastOutSlowInEasing))
        }
        launch {
            scale.animateTo(1f, animationSpec = tween(560, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("intro_screen")
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onSkip
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .scale(scale.value)
                .alpha(alpha.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Surface(
                color = CornflowerBlue,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    BrandFlowGeometricMark(
                        size = 44.dp,
                        markColor = CrispWhite
                    )
                }
            }
            Text(
                text = "BrandFlow AI",
                style = MaterialTheme.typography.displaySmall,
                color = CrispWhite
            )
        }
    }
}

@Composable
private fun CleanLoginStage(
    isSigningIn: Boolean,
    authError: String?,
    googleSignInEnabled: Boolean,
    onGoogleSignInClick: () -> Unit,
    onContinueAsGuestClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .testTag("login_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // Minimal centered brand emblem + wordmark over the animated pattern
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    color = CornflowerBlue,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BrandFlowGeometricMark(
                            size = 38.dp,
                            markColor = CrispWhite
                        )
                    }
                }
                Text(
                    text = "BrandFlow AI",
                    style = MaterialTheme.typography.displayMedium,
                    color = CrispWhite
                )
            }

            Spacer(modifier = Modifier.weight(1.35f))

            if (authError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                ) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (googleSignInEnabled) {
                Button(
                    onClick = onGoogleSignInClick,
                    enabled = !isSigningIn,
                    modifier = Modifier.fillMaxWidth().height(56.dp).testTag("google_sign_in_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrispWhite,
                        contentColor = Mirage,
                        disabledContainerColor = CrispWhite.copy(alpha = 0.72f),
                        disabledContentColor = Mirage.copy(alpha = 0.6f)
                    )
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Mirage, strokeWidth = 2.dp)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            GoogleGMark(modifier = Modifier.size(20.dp))
                            Text("Sign in with Google", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Mirage)
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Text(
                        "Firebase sign-in is not configured in this build. Continue as guest to try local workflows.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Secondary outlined button for entering the device-local workspace.
            OutlinedButton(
                onClick = onContinueAsGuestClick,
                enabled = !isSigningIn,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("continue_as_guest_button"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.25.dp, CrispWhite.copy(alpha = 0.34f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Mirage.copy(alpha = 0.56f),
                    contentColor = CrispWhite,
                    disabledContainerColor = Mirage.copy(alpha = 0.32f),
                    disabledContentColor = CrispWhite.copy(alpha = 0.5f)
                )
            ) {
                Text(
                    text = "Continue as Guest",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = CrispWhite
                )
            }
        }
    }
}

@Composable
private fun GoogleGMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.19f
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(inset, inset)

        // Red top-left arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Yellow left arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 155f,
            sweepAngle = 62f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Green bottom arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Blue right arc + horizontal bar
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -6f,
            sweepAngle = 54f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, size.height * 0.50f),
            end = Offset(size.width - inset * 0.6f, size.height * 0.50f),
            strokeWidth = stroke
        )
    }
}
