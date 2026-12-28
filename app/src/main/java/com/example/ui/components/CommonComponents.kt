package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun GracedFooter(
    modifier: Modifier = Modifier,
    isDarkBackground: Boolean = false
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 16.dp)
            .testTag("graced_footer_card"),
        color = if (isDarkBackground) Color(0xFF1E293B).copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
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
                    color = if (isDarkBackground) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.2.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Secured Financial Growth & Lifestyle Mastery",
                style = MaterialTheme.typography.bodySmall,
                color = if (isDarkBackground) Color(0xFF94A3B8) else SlateGrey400
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = if (isDarkBackground) ForestGreenPrimary.copy(alpha = 0.3f) else ForestGreenPrimary.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "#GRACED",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDarkBackground) MintAccent else ForestGreenPrimary,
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
                text = "No transaction data for this month",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateGrey400
            )
        }
        return
    }

    val total = categorySpending.sumOf { it.second }.coerceAtLeast(1.0)
    val colors = listOf(
        ForestGreenPrimary,
        NavyPrimary,
        ForestGreenLight,
        NavyAccent,
        SlateGrey600,
        WarningAmber,
        ExpenseRed,
        SlateGrey400
    )

    // Opening animation keyed on animationKey (Dashboard open / selected month change)
    val animProgress = remember(animationKey) { Animatable(0f) }
    LaunchedEffect(animationKey) {
        animProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 850,
                easing = FastOutSlowInEasing
            )
        )
    }

    val progress = animProgress.value
    // Scale starts slightly reduced (0.88f) and expands smoothly to 1.0f
    val chartScale = 0.88f + (0.12f * progress)
    // Alpha smoothly fades in
    val chartAlpha = (progress * 1.25f).coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Donut Canvas with scale & alpha
        Box(
            modifier = Modifier
                .size(130.dp)
                .graphicsLayer {
                    scaleX = chartScale
                    scaleY = chartScale
                    alpha = chartAlpha
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(110.dp)) {
                var startAngle = -90f
                val strokeWidth = 26f
                val canvasSize = size.minDimension - strokeWidth

                categorySpending.forEachIndexed { index, pair ->
                    val fullSweep = ((pair.second / total) * 360f).toFloat()
                    val sweep = fullSweep * progress
                    if (sweep > 0.5f) {
                        drawArc(
                            color = colors[index % colors.size],
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                            size = Size(canvasSize, canvasSize),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                    startAngle += sweep
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { alpha = chartAlpha }
            ) {
                Text(
                    text = "Total",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateGrey400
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

        // Legend list with staggered/smooth fade in
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
                .graphicsLayer { alpha = chartAlpha },
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                    Spacer(modifier = Modifier.width(6.dp))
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
                        color = SlateGrey500
                    )
                }
            }
        }
    }
}
