package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay

/**
 * Subtle Compose Animation indicator that displays when a transaction syncs with
 * linked accounts and updates the milestones UI, or when recalculations occur.
 * Respects the user's animation preference in Settings.
 */
@Composable
fun SyncAnimationOverlay(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()
    val syncEvent by viewModel.syncAnimationEvent.collectAsState()
    var lastEvent by remember { mutableStateOf(syncEvent) }

    // Cache last non-null event so exit animation renders smoothly instead of disappearing immediately
    LaunchedEffect(syncEvent) {
        if (syncEvent != null) {
            lastEvent = syncEvent
            delay(2800)
            viewModel.clearSyncAnimation()
        }
    }

    AnimatedVisibility(
        visible = isAnimationsEnabled && syncEvent != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(animationSpec = tween(250)),
        exit = slideOutVertically(
            targetOffsetY = { -it },
            animationSpec = tween(220)
        ) + fadeOut(animationSpec = tween(200)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .statusBarsPadding()
    ) {
        val event = lastEvent ?: return@AnimatedVisibility

        // Subtle infinite transition for sync icon spin, halo pulse, and border shimmer.
        // Kept as State<Float> and read strictly inside graphicsLayer / drawWithContent
        // so composition never runs at 60fps.
        val infiniteTransition = rememberInfiniteTransition(label = "sync_pulse")
        val iconRotationState = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sync_rotation"
        )
        val haloPulseScaleState = infiniteTransition.animateFloat(
            initialValue = 0.90f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sync_halo_scale"
        )
        val borderAlphaState = infiniteTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sync_border_alpha"
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = 12.dp, shape = RoundedCornerShape(16.dp), spotColor = ForestGreenPrimary)
                .drawWithContent {
                    drawContent()
                    val alpha = borderAlphaState.value
                    val strokePx = 1.5.dp.toPx()
                    val radiusPx = 16.dp.toPx()
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                ForestGreenPrimary.copy(alpha = alpha),
                                EmeraldGreenLight.copy(alpha = alpha),
                                MintAccent.copy(alpha = alpha)
                            )
                        ),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                        style = Stroke(width = strokePx)
                    )
                }
                .clickable { viewModel.clearSyncAnimation() }
                .testTag("sync_milestone_animation_overlay"),
            shape = RoundedCornerShape(16.dp),
            color = SlateGrey900.copy(alpha = 0.96f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Single clean status icon with pulsing halo (graphicsLayer avoids relayout)
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    val pulse = haloPulseScaleState.value
                                    scaleX = pulse
                                    scaleY = pulse
                                }
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            EmeraldGreenLight.copy(alpha = 0.40f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenPrimary,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = stringResource(R.string.sync_overlay_title),
                                    tint = PureWhite,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer {
                                            rotationZ = iconRotationState.value
                                        }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = event.title.ifBlank { stringResource(R.string.sync_overlay_title) },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (event.subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = event.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { viewModel.clearSyncAnimation() },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = SlateGrey300,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
