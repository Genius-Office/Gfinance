package com.example.ui.screens.settings

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*

@Composable
fun AnimationsVisualEffectsDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateGrey50)
            .testTag("animations_settings_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Toggle Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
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
                                color = if (isAnimationsEnabled) ForestGreenPrimary.copy(alpha = 0.15f) else SlateGrey200,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Animation,
                                        contentDescription = null,
                                        tint = if (isAnimationsEnabled) ForestGreenPrimary else SlateGrey500,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "App Animations & Motion",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = if (isAnimationsEnabled) "Enabled (Fluid motion & sync effects)" else "Disabled (Static performance mode)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isAnimationsEnabled) ForestGreenPrimary else SlateGrey500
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
                    HorizontalDivider(color = SlateGrey100)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "When enabled, the app plays subtle Compose animations to indicate when a transaction syncs with linked accounts, updates savings milestones, and animates line chart and graph transitions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Test Animation Action
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Interactive Preview",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Press the button below to test how the subtle sync animation banner appears when transactions affect linked accounts and milestones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            viewModel.triggerSyncAnimation(
                                title = "Account & Milestone Synced",
                                subtitle = "M-PESA → HaloPesa • Target Progress: 64%"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_sync_animation_button"),
                        enabled = isAnimationsEnabled,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAnimationsEnabled) "Preview Sync Animation" else "Enable Animations to Preview",
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Feature Breakdown Cards
        item {
            Text(
                text = "ANIMATION CAPABILITIES",
                style = MaterialTheme.typography.labelSmall,
                color = SlateGrey500,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AnimationFeatureRow(
                        icon = Icons.Default.SyncAlt,
                        title = "Account & Milestone Synchronization",
                        description = "Triggers a subtle glowing sync indicator when an income deposit, expense deduction, or internal transfer moves funds and adjusts milestone balances.",
                        tint = ForestGreenPrimary
                    )

                    HorizontalDivider(color = SlateGrey100)

                    AnimationFeatureRow(
                        icon = Icons.Default.ShowChart,
                        title = "Visual Evaluator & Line Charts",
                        description = "Smoothly animates line paths, points, and horizontal scrolling across front and backward months on category trend graphs.",
                        tint = NavyAccent
                    )

                    HorizontalDivider(color = SlateGrey100)

                    AnimationFeatureRow(
                        icon = Icons.Default.Flag,
                        title = "Milestone Goals Progress Pulse",
                        description = "Displays a gentle pulse effect on goal progress meters when account deposits increase accumulation toward target goals.",
                        tint = GracedGold
                    )
                }
            }
        }

        // Account Balances Recalculation Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Calculate,
                            contentDescription = null,
                            tint = ForestGreenPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Account Ledger Formulas & Re-Sync",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = SlateGrey900
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Recalculate every account's current balance strictly from its starting balance plus all income entries, minus expense entries, and adjusted for account transfers and fees.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { viewModel.recalculateAndSyncAllAccountBalances() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recalculate_balances_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForestGreenPrimary)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Recalculate & Reconcile All Accounts", color = ForestGreenPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimationFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    tint: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.12f),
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
                color = SlateGrey900
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = SlateGrey600,
                lineHeight = 16.sp
            )
        }
    }
}
