package com.example.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.domain.DashboardItemId
import com.example.ui.DashboardPreferences
import com.example.ui.FinanceViewModel
import com.example.ui.theme.LocalFinanceColors

/**
 * Settings → Appearance → Layout
 * Lets users pick 5, 6, or 7 bottom navigation tabs and show/hide/drag-reorder
 * every dashboard card and feature shortcut.
 */
@Composable
fun AppearanceLayoutDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val layoutConfig by viewModel.appearanceLayoutConfig.collectAsState()
    val dashboardPrefs by viewModel.dashboardPrefs.collectAsState()
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("appearance_layout_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Bottom Navigation Tabs Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bottom_tabs_selector_card")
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
                                    imageVector = Icons.Default.ViewCarousel,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.set_layout_tabs_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.set_layout_tabs_sub, layoutConfig.normalizedTabCount),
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
                        val choices = listOf(
                            Triple(5, stringResource(R.string.set_layout_5_tabs), stringResource(R.string.set_layout_default_tag)),
                            Triple(6, stringResource(R.string.set_layout_6_tabs), stringResource(R.string.set_layout_plus_planner)),
                            Triple(7, stringResource(R.string.set_layout_7_tabs), stringResource(R.string.set_layout_plus_ai))
                        )
                        choices.forEach { (count, title, subtitle) ->
                            val selected = layoutConfig.normalizedTabCount == count
                            val bg by animateColorAsState(
                                targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                label = "tab_choice_bg_$count"
                            )
                            val fg = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = bg,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) colorScheme.primary else financeColors.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.setBottomTabCount(count) }
                                    .testTag("bottom_tab_choice_$count")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = fg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitle,
                                        fontSize = 11.sp,
                                        color = fg.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = when (layoutConfig.normalizedTabCount) {
                                    6 -> stringResource(R.string.set_layout_6_desc)
                                    7 -> stringResource(R.string.set_layout_7_desc)
                                    else -> stringResource(R.string.set_layout_5_desc)
                                },
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // Dashboard Cards & Shortcuts Order Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_layout_customizer_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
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
                                    text = stringResource(R.string.set_layout_cards_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.set_layout_cards_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    DashboardCustomizerContent(
                        prefs = dashboardPrefs,
                        onToggleVisibility = { itemId, visible ->
                            viewModel.updatePreferences { withVisibility(itemId, visible) }
                        },
                        onMoveItem = { fromIndex, toIndex ->
                            viewModel.updatePreferences { withMovedOrder(fromIndex, toIndex) }
                        },
                        onResetToDefault = {
                            viewModel.resetDashboardPreferencesToDefault()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Reusable drag-and-drop dashboard layout customizer used by both
 * Settings → Appearance → Layout and the HomeScreen Customize dialog.
 */
@Composable
fun DashboardCustomizerContent(
    prefs: DashboardPreferences,
    onToggleVisibility: (DashboardItemId, Boolean) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onResetToDefault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val orderedIds = remember(prefs.itemOrder) {
        prefs.normalizedOrder().mapNotNull { DashboardItemId.fromId(it) }
    }

    var draggedId by remember { mutableStateOf<DashboardItemId?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(168f) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        orderedIds.forEachIndexed { index, itemId ->
            val isVisible = prefs.isVisible(itemId)
            val isDragging = draggedId == itemId
            val currentIndex by rememberUpdatedState(index)
            val totalCount by rememberUpdatedState(orderedIds.size)
            val itemLabel = dashboardItemLabel(itemId)
            val itemDescription = dashboardItemDescription(itemId)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDragging) colorScheme.primaryContainer.copy(alpha = 0.55f)
                else if (isVisible) colorScheme.surfaceVariant.copy(alpha = 0.45f)
                else colorScheme.surfaceVariant.copy(alpha = 0.2f),
                border = BorderStroke(
                    width = if (isDragging) 1.5.dp else 1.dp,
                    color = if (isDragging) colorScheme.primary else financeColors.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 10f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        scaleX = if (isDragging) 1.02f else 1f
                        scaleY = if (isDragging) 1.02f else 1f
                    }
                    .onSizeChanged { sz ->
                        if (sz.height > 0) rowHeightPx = sz.height.toFloat() + 18f
                    }
                    .testTag("dashboard_item_row_${itemId.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Drag handle with compact 36.dp width so label column keeps generous space on 360dp phones
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 44.dp)
                            .pointerInput(itemId) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggedId = itemId
                                        dragOffsetY = 0f
                                    },
                                    onDragEnd = {
                                        draggedId = null
                                        dragOffsetY = 0f
                                    },
                                    onDragCancel = {
                                        draggedId = null
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val threshold = rowHeightPx * 0.65f
                                        if (dragOffsetY > threshold && currentIndex < totalCount - 1) {
                                            onMoveItem(currentIndex, currentIndex + 1)
                                            dragOffsetY -= rowHeightPx
                                        } else if (dragOffsetY < -threshold && currentIndex > 0) {
                                            onMoveItem(currentIndex, currentIndex - 1)
                                            dragOffsetY += rowHeightPx
                                        }
                                    }
                                )
                            }
                            .testTag("drag_handle_${itemId.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = stringResource(R.string.ac_drag_reorder_cd, itemLabel),
                            tint = if (isDragging) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Icon(
                        imageVector = dashboardItemIcon(itemId),
                        contentDescription = null,
                        tint = if (isVisible) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = itemLabel,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (isVisible) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (itemId.isShortcut) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_layout_shortcut_badge),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = itemDescription,
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Compact up/down reorder buttons + Switch leaving ample room for title text
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { onMoveItem(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("move_up_${itemId.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.action_move_up),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onMoveItem(index, index + 1) },
                            enabled = index < orderedIds.lastIndex,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("move_down_${itemId.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.action_move_down),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Switch(
                            checked = isVisible,
                            onCheckedChange = { onToggleVisibility(itemId, it) },
                            modifier = Modifier.testTag("toggle_dashboard_${itemId.id}")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        OutlinedButton(
            onClick = onResetToDefault,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("reset_dashboard_layout_button")
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.set_layout_reset_default), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun dashboardItemLabel(id: DashboardItemId): String = when (id) {
    DashboardItemId.EXECUTIVE_SUMMARY -> stringResource(R.string.label_balance)
    DashboardItemId.BUDGET_ALERTS -> stringResource(R.string.home_hide_budget_alerts)
        .removePrefix("Hide ")
        .removePrefix("Ficha ")
        .replaceFirstChar { it.uppercase() }
    DashboardItemId.SPENDING_CHART -> stringResource(R.string.records_visual_breakdown)
    DashboardItemId.INCOME_EVALUATOR -> stringResource(R.string.home_income_allocation_title)
    DashboardItemId.HABITS -> stringResource(R.string.home_habits_title)
    DashboardItemId.GOALS -> stringResource(R.string.home_milestones_title)
    DashboardItemId.REMINDERS -> stringResource(R.string.home_reminders_title)
    DashboardItemId.SHORTCUT_PLANNER -> stringResource(R.string.home_shortcut_planner_title)
    DashboardItemId.SHORTCUT_ADVISORY -> stringResource(R.string.home_shortcut_advisory_title)
    DashboardItemId.SHORTCUT_RECORDS -> stringResource(R.string.home_shortcut_records_title)
    DashboardItemId.SHORTCUT_BUDGETS -> stringResource(R.string.home_shortcut_budgets_title)
}

@Composable
private fun dashboardItemDescription(id: DashboardItemId): String = when (id) {
    DashboardItemId.EXECUTIVE_SUMMARY -> stringResource(R.string.home_subtitle)
    DashboardItemId.BUDGET_ALERTS -> stringResource(R.string.budget_monthly_limits_sub)
    DashboardItemId.SPENDING_CHART -> stringResource(R.string.pie_touch_hint)
    DashboardItemId.INCOME_EVALUATOR -> stringResource(R.string.inc_eval_subtitle)
    DashboardItemId.HABITS -> stringResource(R.string.home_habits_empty_hint)
    DashboardItemId.GOALS -> stringResource(R.string.help_topic_goals_sub)
    DashboardItemId.REMINDERS -> stringResource(R.string.help_topic_planner_sub)
    DashboardItemId.SHORTCUT_PLANNER -> stringResource(R.string.home_shortcut_planner_sub)
    DashboardItemId.SHORTCUT_ADVISORY -> stringResource(R.string.home_shortcut_advisory_sub)
    DashboardItemId.SHORTCUT_RECORDS -> stringResource(R.string.home_shortcut_records_sub)
    DashboardItemId.SHORTCUT_BUDGETS -> stringResource(R.string.home_shortcut_budgets_sub)
}

private fun dashboardItemIcon(id: DashboardItemId): ImageVector = when (id) {
    DashboardItemId.EXECUTIVE_SUMMARY -> Icons.Default.AccountBalanceWallet
    DashboardItemId.BUDGET_ALERTS -> Icons.Default.WarningAmber
    DashboardItemId.SPENDING_CHART -> Icons.AutoMirrored.Filled.ShowChart
    DashboardItemId.INCOME_EVALUATOR -> Icons.Default.PieChart
    DashboardItemId.HABITS -> Icons.Default.CheckCircle
    DashboardItemId.GOALS -> Icons.Default.Flag
    DashboardItemId.REMINDERS -> Icons.Default.NotificationsActive
    DashboardItemId.SHORTCUT_PLANNER -> Icons.AutoMirrored.Filled.EventNote
    DashboardItemId.SHORTCUT_ADVISORY -> Icons.Default.AutoAwesome
    DashboardItemId.SHORTCUT_RECORDS -> Icons.AutoMirrored.Filled.ReceiptLong
    DashboardItemId.SHORTCUT_BUDGETS -> Icons.Default.TrackChanges
}
