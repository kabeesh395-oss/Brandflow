package com.example.brandflow.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.brandflow.domain.poster.PosterColorParser
import com.example.ui.theme.Cornflower20
import com.example.ui.theme.CornflowerBlue
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.Jungle20
import com.example.ui.theme.JungleGreen
import com.example.ui.theme.Mirage
import com.example.ui.theme.Mirage10
import com.example.ui.theme.Mirage20
import com.example.ui.theme.Mirage60

/**
 * Geometric concentric arc brandmark drawn purely on Canvas.
 */
@Composable
fun BrandFlowGeometricMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    markColor: Color = Mirage
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = this.size.minDimension * 0.24f
        val inset = stroke / 2f
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(
            color = markColor,
            startAngle = -140f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        drawCircle(
            color = markColor,
            radius = this.size.minDimension * 0.145f,
            center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        )
    }
}

/**
 * Bold interlocking concentric ring hero artwork inspired by Swiss geometric brand systems.
 */
@Composable
fun GeometricRingsHeroBanner(
    eyebrow: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = CornflowerBlue,
    ringColor: Color = Cornflower20.copy(alpha = 0.28f),
    secondaryRingColor: Color = Mirage.copy(alpha = 0.22f),
    contentColor: Color = CrispWhite,
    badgeText: String? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = backgroundColor,
        shape = MaterialTheme.shapes.large
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokeLarge = size.minDimension * 0.22f
                val strokeThin = 3.dp.toPx()

                // Large interlocking ring top-right
                drawCircle(
                    color = ringColor,
                    radius = size.minDimension * 0.58f,
                    center = Offset(size.width * 0.90f, size.height * 0.18f),
                    style = Stroke(width = strokeLarge)
                )
                // Contrasting secondary ring bottom-right
                drawCircle(
                    color = secondaryRingColor,
                    radius = size.minDimension * 0.36f,
                    center = Offset(size.width * 0.72f, size.height * 0.96f),
                    style = Stroke(width = strokeLarge * 0.78f)
                )
                // Crisp architectural hairline arc top-left
                drawCircle(
                    color = contentColor.copy(alpha = 0.18f),
                    radius = size.minDimension * 0.42f,
                    center = Offset(size.width * 0.08f, size.height * 0.08f),
                    style = Stroke(width = strokeThin)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        BrandFlowGeometricMark(size = 20.dp, markColor = contentColor)
                        Text(
                            text = eyebrow,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor.copy(alpha = 0.88f)
                        )
                    }
                    if (badgeText != null) {
                        Surface(
                            color = Mirage.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = contentColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = contentColor
                )

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.90f)
                )
            }
        }
    }
}

/**
 * Swiss Brand-Guideline specification card with top hairline header rule and index metadata.
 */
@Composable
fun BrandSpecSheetCard(
    sectionCode: String,
    sectionLabel: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = sectionCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = sectionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                if (headerAction != null) {
                    headerAction()
                }
            }
            content()
        }
    }
}

/**
 * Interactive "Using Tints" 80/60/40/20/10 swatch matrix rendered live from Brand Memory colors.
 */
@Composable
fun ColorTintMatrixPreview(
    primaryColorHex: String,
    accentColorHex: String,
    modifier: Modifier = Modifier
) {
    val accentBase = Color(PosterColorParser.parseHexOrDefault(accentColorHex, 0xFF12B76A.toInt()))
    val primaryBase = Color(PosterColorParser.parseHexOrDefault(primaryColorHex, 0xFF665EF3.toInt()))
    val mirageBase = Mirage

    val columns = listOf(
        Triple("ACCENT", accentColorHex.uppercase(), accentBase),
        Triple("PRIMARY", primaryColorHex.uppercase(), primaryBase),
        Triple("MIRAGE", "#101828", mirageBase)
    )
    val tintSteps = listOf(0.80f to "80%", 0.60f to "60%", 0.40f to "40%", 0.20f to "20%", 0.10f to "10%")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, Mirage10, MaterialTheme.shapes.medium)
            .background(CrispWhite)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Using Tints",
                style = MaterialTheme.typography.titleSmall,
                color = Mirage
            )
            Text(
                text = "LIVE BRAND PALETTE SCALE",
                style = MaterialTheme.typography.labelSmall,
                color = Mirage60
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            columns.forEach { (label, hex, baseColor) ->
                val headerText = if (baseColor.luminance() > 0.42f) Mirage else CrispWhite
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .background(baseColor)
                            .padding(8.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Column {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = headerText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = hex,
                                style = MaterialTheme.typography.labelSmall,
                                color = headerText.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                    tintSteps.forEach { (ratio, pctLabel) ->
                        val tinted = lerp(CrispWhite, baseColor, ratio)
                        val stepText = if (tinted.luminance() > 0.48f) Mirage else CrispWhite
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .background(tinted)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = pctLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = stepText
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Logo Safezone specimen frame matching the geometric brand guideline sheet.
 */
@Composable
fun LogoSafezoneFrame(
    modifier: Modifier = Modifier,
    accentSurface: Color = Jungle20,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accentSurface)
            .border(1.dp, Mirage20, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        // Subtle architectural corner crosshairs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val m = 8.dp.toPx()
            val c = 5.dp.toPx()
            val guideColor = Mirage.copy(alpha = 0.22f)
            val corners = listOf(
                Offset(m, m),
                Offset(size.width - m, m),
                Offset(m, size.height - m),
                Offset(size.width - m, size.height - m)
            )
            corners.forEach { pt ->
                drawLine(guideColor, Offset(pt.x - c / 2f, pt.y - c / 2f), Offset(pt.x + c / 2f, pt.y + c / 2f), 1.dp.toPx())
                drawLine(guideColor, Offset(pt.x + c / 2f, pt.y - c / 2f), Offset(pt.x - c / 2f, pt.y + c / 2f), 1.dp.toPx())
            }
        }
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}
