package com.example.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*

@Composable
fun AnimationsVisualEffectsDetailView(
    viewModel: FinanceViewModel,
    onOpenLayoutSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()
    val themePreference by viewModel.themePreference.collectAsState()
    val financeColors = LocalFinanceColors.current
    val colorScheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("animations_settings_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (onOpenLayoutSettings != null) {
            item {
                val layoutConfig by viewModel.appearanceLayoutConfig.collectAsState()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenLayoutSettings)
                        .testTag("appearance_open_layout_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.DashboardCustomize,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.set_anim_layout_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.set_anim_layout_sub, layoutConfig.normalizedTabCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = stringResource(R.string.set_anim_open_layout_cd),
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        // Appearance / Theme Mode Selector Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("appearance_theme_mode_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when (themePreference) {
                                        ThemePreference.DARK -> Icons.Default.DarkMode
                                        ThemePreference.LIGHT -> Icons.Default.LightMode
                                        ThemePreference.SYSTEM -> Icons.Default.SettingsBrightness
                                    },
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        val activeThemeLabel = when (themePreference) {
                            ThemePreference.SYSTEM -> stringResource(R.string.set_anim_theme_system)
                            ThemePreference.LIGHT -> stringResource(R.string.set_anim_theme_light)
                            ThemePreference.DARK -> stringResource(R.string.set_anim_theme_dark)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.set_anim_theme_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.set_anim_active_theme, activeThemeLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = listOf(
                            Triple(ThemePreference.SYSTEM, stringResource(R.string.set_anim_theme_system), Icons.Default.SettingsBrightness),
                            Triple(ThemePreference.LIGHT, stringResource(R.string.set_anim_theme_light), Icons.Default.LightMode),
                            Triple(ThemePreference.DARK, stringResource(R.string.set_anim_theme_dark), Icons.Default.DarkMode)
                        )
                        options.forEach { (pref, shortLabel, icon) ->
                            val selected = themePreference == pref
                            val containerBg by animateColorAsState(
                                targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                animationSpec = tween(if (isAnimationsEnabled) 180 else 0),
                                label = "theme_chip_bg"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) colorScheme.primary else financeColors.cardBorder,
                                animationSpec = tween(if (isAnimationsEnabled) 180 else 0),
                                label = "theme_chip_border"
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = containerBg,
                                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.setThemePreference(pref) }
                                    .testTag("theme_mode_${pref.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = shortLabel,
                                        tint = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = shortLabel,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.set_anim_theme_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        // Master Toggle Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isAnimationsEnabled) colorScheme.primary.copy(alpha = 0.15f) else colorScheme.surfaceVariant,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Animation,
                                        contentDescription = null,
                                        tint = if (isAnimationsEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.set_anim_motion_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        if (isAnimationsEnabled) R.string.set_anim_motion_on else R.string.set_anim_motion_off
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isAnimationsEnabled) colorScheme.primary else colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = isAnimationsEnabled,
                            onCheckedChange = { viewModel.toggleAnimationsEnabled(it) },
                            modifier = Modifier.testTag("toggle_animations_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreenPrimary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = financeColors.cardBorder)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.set_anim_motion_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Interactive Preview Card
        item {
            val previewSyncTitle = stringResource(R.string.set_anim_synced_sample)
            val previewSyncSubtitle = "M-Pesa → HaloPesa • ${stringResource(R.string.nav_milestones)}: 64%"
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.set_anim_preview_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.set_anim_preview_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        PreviewSyncPulseBadge(
                            isAnimationsEnabled = isAnimationsEnabled,
                            containerColor = if (isAnimationsEnabled) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                            contentColor = if (isAnimationsEnabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            viewModel.triggerSyncAnimation(
                                title = previewSyncTitle,
                                subtitle = previewSyncSubtitle
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_sync_animation_button"),
                        enabled = isAnimationsEnabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite,
                            disabledContainerColor = colorScheme.surfaceVariant,
                            disabledContentColor = colorScheme.onSurfaceVariant
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isAnimationsEnabled) Icons.Default.PlayArrow else Icons.Default.PauseCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (isAnimationsEnabled) R.string.set_anim_preview_btn else R.string.set_anim_enable_preview
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Feature Breakdown Cards
        item {
            Text(
                text = stringResource(R.string.set_anim_capabilities),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AnimationFeatureRow(
                        icon = Icons.Default.SyncAlt,
                        title = stringResource(R.string.set_anim_cap1_title),
                        description = stringResource(R.string.set_anim_cap1_sub),
                        tint = financeColors.positive
                    )

                    HorizontalDivider(color = financeColors.cardBorder)

                    AnimationFeatureRow(
                        icon = Icons.AutoMirrored.Filled.ShowChart,
                        title = stringResource(R.string.set_anim_cap2_title),
                        description = stringResource(R.string.set_anim_cap2_sub),
                        tint = financeColors.income
                    )

                    HorizontalDivider(color = financeColors.cardBorder)

                    AnimationFeatureRow(
                        icon = Icons.Default.Flag,
                        title = stringResource(R.string.set_anim_cap3_title),
                        description = stringResource(R.string.set_anim_cap3_sub),
                        tint = financeColors.warning
                    )
                }
            }
        }

        // Account Balances Recalculation Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Calculate,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.set_anim_resync_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.set_anim_cap1_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { viewModel.recalculateAndSyncAllAccountBalances() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recalculate_balances_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colorScheme.primary),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.set_anim_resync_btn), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSyncPulseBadge(
    isAnimationsEnabled: Boolean,
    containerColor: Color,
    contentColor: Color
) {
    val scaleModifier = if (isAnimationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "preview_pulse")
        val pulseState = infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )
        Modifier.graphicsLayer {
            val s = pulseState.value
            scaleX = s
            scaleY = s
        }
    } else {
        Modifier
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .size(42.dp)
            .then(scaleModifier)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.Sync,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun AnimationFeatureRow(
    icon: ImageVector,
    title: String,
    description: String,
    tint: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.14f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
    }
}
