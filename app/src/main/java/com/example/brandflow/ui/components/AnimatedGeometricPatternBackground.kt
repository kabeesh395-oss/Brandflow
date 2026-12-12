package com.example.brandflow.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.ui.theme.CornflowerBlue
import com.example.ui.theme.Mirage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-screen animated geometric background faithfully reproducing the interlocking
 * Cornflower Blue (#665EF3) and deep Mirage (#101828) segmented ring, sweeping C-arc,
 * and floating disc pattern.
 *
 * Performance note:
 * Animated state values are read exclusively inside Canvas's DrawScope lambda so the
 * composable tree never recomposes on animation frames.
 */
@Composable
fun AnimatedGeometricPatternBackground(
    modifier: Modifier = Modifier,
    baseColor: Color = Mirage,
    patternColor: Color = CornflowerBlue,
    patternAlpha: Float = 0.56f
) {
    val transition = rememberInfiniteTransition(label = "brandflow_pattern_bg")

    val swayDegrees by transition.animateFloat(
        initialValue = -7.5f,
        targetValue = 7.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sway_degrees"
    )

    val orbitalPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_phase"
    )

    val breatheScale by transition.animateFloat(
        initialValue = 0.975f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe_scale"
    )

    val shimmerAlpha by transition.animateFloat(
        initialValue = patternAlpha * 0.88f,
        targetValue = patternAlpha,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer_alpha"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = baseColor)

        val unit = min(size.width, size.height)
        val driftX = cos(orbitalPhase) * unit * 0.022f
        val driftY = sin(orbitalPhase) * unit * 0.026f

        val activeBlue = patternColor.copy(alpha = shimmerAlpha.coerceIn(0.12f, 0.92f))
        val secondaryBlue = patternColor.copy(alpha = (shimmerAlpha * 0.84f).coerceIn(0.10f, 0.88f))
        val ringStroke = unit * 0.195f

        // ---------------------------------------------------------------------
        // 1. Top-left wide sweeping segmented arc (matches upper-left curve)
        // ---------------------------------------------------------------------
        withTransform({
            rotate(degrees = swayDegrees * 0.65f, pivot = Offset(size.width * 0.24f, -unit * 0.08f))
            translate(left = driftX * 0.6f, top = driftY * 0.5f)
        }) {
            drawSegmentedRingArc(
                center = Offset(size.width * 0.24f, -unit * 0.08f),
                radius = unit * 0.34f,
                strokeWidth = ringStroke * 0.92f,
                startAngle = 12f,
                sweepAngle = 152f,
                color = secondaryBlue
            )
        }

        // ---------------------------------------------------------------------
        // 2. Top-right floating solid Cornflower Blue orb (cradled by mid-right arc)
        // ---------------------------------------------------------------------
        val topOrbCenter = Offset(
            x = size.width * 0.82f - driftX * 0.9f,
            y = size.height * 0.18f + driftY * 0.8f
        )
        drawCircle(
            color = activeBlue,
            radius = unit * 0.155f * breatheScale,
            center = topOrbCenter
        )

        // ---------------------------------------------------------------------
        // 3. Hero interlocking segmented ring (center-left) + Mirage halo + center disc
        // ---------------------------------------------------------------------
        val heroCenter = Offset(
            x = size.width * 0.30f + driftX * 0.7f,
            y = size.height * 0.56f - driftY * 0.5f
        )
        val heroOuterRadius = unit * 0.44f
        val heroHaloRadius = unit * 0.285f
        val heroCoreDiscRadius = unit * 0.155f

        withTransform({
            rotate(degrees = swayDegrees, pivot = heroCenter)
        }) {
            // Upper-left bold sweeping C-arc segment
            drawSegmentedRingArc(
                center = heroCenter,
                radius = heroOuterRadius,
                strokeWidth = ringStroke,
                startAngle = 134f,
                sweepAngle = 192f,
                color = activeBlue
            )
            // Lower counter-arc segment separated by diagonal Mirage gutter slices
            drawSegmentedRingArc(
                center = heroCenter,
                radius = heroOuterRadius,
                strokeWidth = ringStroke,
                startAngle = -14f,
                sweepAngle = 126f,
                color = activeBlue
            )
        }

        // Crisp dark Mirage concentric negative-space ring around center disc
        drawCircle(
            color = baseColor,
            radius = heroHaloRadius,
            center = heroCenter
        )

        // Solid Cornflower Blue core disc floating gently inside the Mirage halo
        drawCircle(
            color = activeBlue,
            radius = heroCoreDiscRadius * breatheScale,
            center = heroCenter
        )

        // ---------------------------------------------------------------------
        // 4. Mid-right concave interlocking C-arc wrapping the upper-right orb
        // ---------------------------------------------------------------------
        val rightArcCenter = Offset(
            x = size.width * 0.84f - driftX * 0.5f,
            y = size.height * 0.20f + driftY * 0.6f
        )
        withTransform({
            rotate(degrees = -swayDegrees * 0.9f, pivot = rightArcCenter)
        }) {
            drawSegmentedRingArc(
                center = rightArcCenter,
                radius = unit * 0.375f,
                strokeWidth = ringStroke * 0.94f,
                startAngle = 36f,
                sweepAngle = 114f,
                color = secondaryBlue
            )
        }

        // ---------------------------------------------------------------------
        // 5. Bottom-right sweeping arc + Mirage inner counter-circle
        // ---------------------------------------------------------------------
        val bottomRightCenter = Offset(
            x = size.width * 0.88f + driftX * 0.6f,
            y = size.height * 0.93f - driftY * 0.7f
        )
        withTransform({
            rotate(degrees = swayDegrees * 0.8f, pivot = bottomRightCenter)
        }) {
            drawSegmentedRingArc(
                center = bottomRightCenter,
                radius = unit * 0.36f,
                strokeWidth = ringStroke * 0.96f,
                startAngle = 186f,
                sweepAngle = 136f,
                color = activeBlue
            )
        }
        drawCircle(
            color = baseColor,
            radius = unit * 0.21f,
            center = bottomRightCenter
        )
    }
}

private fun DrawScope.drawSegmentedRingArc(
    center: Offset,
    radius: Float,
    strokeWidth: Float,
    startAngle: Float,
    sweepAngle: Float,
    color: Color
) {
    val diameter = radius * 2f
    drawArc(
        color = color,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(diameter, diameter),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
    )
}
