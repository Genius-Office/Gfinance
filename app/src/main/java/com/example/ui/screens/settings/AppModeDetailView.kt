package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppMode
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*

@Composable
fun AppModeDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val currentMode by viewModel.appMode.collectAsState()
    val isPro = currentMode == AppMode.PRO

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateGrey50)
            .testTag("app_mode_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Active Status Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isPro) DarkNavyBackground else SlateGrey900
                ),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.5.dp,
                    if (isPro) MintAccent.copy(alpha = 0.5f) else EmeraldGreenLight.copy(alpha = 0.5f)
                ),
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
                                color = if (isPro) MintAccent.copy(alpha = 0.2f) else ForestGreenPrimary.copy(alpha = 0.3f),
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPro) Icons.Default.WorkspacePremium else Icons.Default.School,
                                        contentDescription = null,
                                        tint = if (isPro) MintAccent else EmeraldGreenLight,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = if (isPro) "Pro Mode Active" else "Learner Mode Active",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                                Text(
                                    text = if (isPro) "Classic, uncluttered view • No explanations" else "Explanations & feature guides available",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey300
                                )
                            }
                        }

                        Switch(
                            checked = isPro,
                            onCheckedChange = { checked ->
                                viewModel.setAppMode(if (checked) AppMode.PRO else AppMode.LEARNER)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreenPrimary,
                                uncheckedThumbColor = SlateGrey300,
                                uncheckedTrackColor = SlateGrey700
                            ),
                            modifier = Modifier.testTag("app_mode_toggle_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = SlateGrey700.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap any card below to switch modes instantly",
                            fontSize = 12.sp,
                            color = SlateGrey400
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPro) MintAccent.copy(alpha = 0.2f) else EmeraldGreenLight.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = currentMode.badgeLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPro) MintAccent else EmeraldGreenLight,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Section Title
        item {
            Text(
                text = "CHOOSE APPLICATION MODE",
                style = MaterialTheme.typography.labelSmall,
                color = SlateGrey600,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // 1. Learner Mode Option Card
        item {
            val isSelected = currentMode == AppMode.LEARNER
            val borderColor by animateColorAsState(
                if (isSelected) ForestGreenPrimary else Color(0xFFE2E8F0),
                tween(200)
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) PureWhite else Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { viewModel.setAppMode(AppMode.LEARNER) }
                    .testTag("select_learner_mode_card")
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
                                color = if (isSelected) ForestGreenPrimary.copy(alpha = 0.15f) else SlateGrey200,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.School,
                                        contentDescription = null,
                                        tint = if (isSelected) ForestGreenPrimary else SlateGrey600,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Learner Mode",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = SlateGrey900
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = ForestGreenPrimary
                                        ) {
                                            Text(
                                                text = "ACTIVE",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Exploratory & educational with feature context",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey600
                                )
                            }
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = { viewModel.setAppMode(AppMode.LEARNER) },
                            colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = SlateGrey200)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "What is enabled in Learner Mode:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = SlateGrey800
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    ModeFeatureBullet(
                        icon = Icons.Default.Info,
                        text = "Explanations on what different features & formulas mean are fully available"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.MenuBook,
                        text = "Step-by-step master guides, answers & Knowledge Centre available via Top Bar"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.Lightbulb,
                        text = "Contextual helper tips, subtitles & instructions beneath tabs and cards"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.Description,
                        text = "Full descriptions for allocation frameworks, budget rules & habit psychology"
                    )
                }
            }
        }

        // 2. Pro Mode Option Card
        item {
            val isSelected = currentMode == AppMode.PRO
            val borderColor by animateColorAsState(
                if (isSelected) NavyAccent else Color(0xFFE2E8F0),
                tween(200)
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) PureWhite else Color(0xFFF8FAFC)
                ),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { viewModel.setAppMode(AppMode.PRO) }
                    .testTag("select_pro_mode_card")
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
                                color = if (isSelected) NavyAccent.copy(alpha = 0.15f) else SlateGrey200,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.WorkspacePremium,
                                        contentDescription = null,
                                        tint = if (isSelected) NavyPrimary else SlateGrey600,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Pro Mode",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = SlateGrey900
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = DarkNavyBackground
                                        ) {
                                            Text(
                                                text = "ACTIVE",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Clean, classic, icon-driven view • No explanations",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey600
                                )
                            }
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = { viewModel.setAppMode(AppMode.PRO) },
                            colors = RadioButtonDefaults.colors(selectedColor = NavyPrimary)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = SlateGrey200)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "What changes in Pro Mode:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = SlateGrey800
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    ModeFeatureBullet(
                        icon = Icons.Default.DoneAll,
                        text = "Removes all explanations of app functionality, formulas, and tabs"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.ViewCompact,
                        text = "Eliminates empty vacant spaces with a compact, classic arrangement"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.Widgets,
                        text = "Streamlined features, tabs, and buttons focused purely on metrics & actions"
                    )
                    ModeFeatureBullet(
                        icon = Icons.Default.Speed,
                        text = "Clean executive view: minimal distraction and faster financial operations"
                    )
                }
            }
        }

        // Side-by-Side Comparison Matrix
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Feature Layout Comparison",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Key visual differences between the two modes",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    ComparisonRow(
                        attribute = "Feature Explanations",
                        learnerVal = "Detailed & visible",
                        proVal = "Hidden / Removed"
                    )
                    HorizontalDivider(color = SlateGrey100, modifier = Modifier.padding(vertical = 8.dp))

                    ComparisonRow(
                        attribute = "Vacant Space & Padding",
                        learnerVal = "Standard spacing",
                        proVal = "Compact & classic"
                    )
                    HorizontalDivider(color = SlateGrey100, modifier = Modifier.padding(vertical = 8.dp))

                    ComparisonRow(
                        attribute = "Top Bar Help Button",
                        learnerVal = "Always visible",
                        proVal = "Clean & uncluttered"
                    )
                    HorizontalDivider(color = SlateGrey100, modifier = Modifier.padding(vertical = 8.dp))

                    ComparisonRow(
                        attribute = "Tab & Button Layout",
                        learnerVal = "Icons + Subtitles",
                        proVal = "Pure Icons & Metrics"
                    )
                    HorizontalDivider(color = SlateGrey100, modifier = Modifier.padding(vertical = 8.dp))

                    ComparisonRow(
                        attribute = "Settings Items",
                        learnerVal = "2-line explanations",
                        proVal = "Sleek 54dp classic tiles"
                    )
                }
            }
        }

        // Graced footer spacer
        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ModeFeatureBullet(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ForestGreenPrimary,
            modifier = Modifier
                .size(16.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = SlateGrey700,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun ComparisonRow(
    attribute: String,
    learnerVal: String,
    proVal: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = attribute,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = SlateGrey800,
            modifier = Modifier.weight(1.2f)
        )
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = EmeraldGreenLight.copy(alpha = 0.15f),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = learnerVal,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = ForestGreenPrimary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = NavyPrimary.copy(alpha = 0.1f),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = proVal,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = NavyPrimary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}
