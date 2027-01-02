package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun GracedFooter(
    modifier: Modifier = Modifier,
    isDarkBackground: Boolean = false
) {
    val containerColor = if (isDarkBackground) {
        SlateGrey800.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val titleColor = if (isDarkBackground) PureWhite else MaterialTheme.colorScheme.onSurface
    val subtitleColor = if (isDarkBackground) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant
    val badgeBg = if (isDarkBackground) DarkGreenContainer else MaterialTheme.colorScheme.primaryContainer
    val badgeFg = if (isDarkBackground) MintAccent else MaterialTheme.colorScheme.onPrimaryContainer

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 16.dp)
            .testTag("graced_footer_card"),
        color = containerColor,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(ForestGreenLight, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "GFINANCE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    letterSpacing = 1.2.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "#GRACED",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    letterSpacing = 1.5.sp
                )
            }
        }
    }
}

@Composable
fun SimpleDonutChart(
    categorySpending: List<Pair<String, Double>>,
    currencySymbol: String,
    animationKey: Any? = null,
    modifier: Modifier = Modifier
) {
    if (categorySpending.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.budget_hist_no_tx_month),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val animationsEnabled = LocalAnimationsEnabled.current
    val total = categorySpending.sumOf { it.second }.coerceAtLeast(1.0)
    val colors = listOf(
        ForestGreenPrimary,
        NavyAccent,
        ForestGreenLight,
        WarningAmber,
        ExpenseRed,
        Color(0xFF8B5CF6),
        Color(0xFF06B6D4),
        SlateGrey500
    )

    val animProgress = remember(animationKey, animationsEnabled) {
        Animatable(if (animationsEnabled) 0f else 1f)
    }
    LaunchedEffect(animationKey, animationsEnabled) {
        if (animationsEnabled) {
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 700,
                    easing = FastOutSlowInEasing
                )
            )
        } else {
            animProgress.snapTo(1f)
        }
    }

    val progress = animProgress.value
    val chartScale = 0.9f + (0.1f * progress)
    val chartAlpha = (progress * 1.25f).coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(134.dp)
                .graphicsLayer {
                    scaleX = chartScale
                    scaleY = chartScale
                    alpha = chartAlpha
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(114.dp)) {
                var startAngle = -90f
                val strokeWidth = 24f
                val canvasSize = size.minDimension - strokeWidth
                val gapDegrees = if (categorySpending.size > 1) 2.5f else 0f

                categorySpending.forEachIndexed { index, pair ->
                    val fullSweep = ((pair.second / total) * 360f).toFloat()
                    val animatedSweep = fullSweep * progress
                    val drawableSweep = (animatedSweep - gapDegrees).coerceAtLeast(if (animatedSweep > 0.8f) 0.8f else 0f)
                    if (drawableSweep > 0.5f) {
                        drawArc(
                            color = colors[index % colors.size],
                            startAngle = startAngle,
                            sweepAngle = drawableSweep,
                            useCenter = false,
                            topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                            size = Size(canvasSize, canvasSize),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                    }
                    startAngle += animatedSweep
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { alpha = chartAlpha }
            ) {
                Text(
                    text = stringResource(R.string.label_total),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$currencySymbol${String.format(Locale.US, "%,.0f", total)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
                .graphicsLayer { alpha = chartAlpha },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categorySpending.take(5).forEachIndexed { index, pair ->
                val pct = ((pair.second / total) * 100).toInt()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(colors[index % colors.size], CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = pair.first,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
