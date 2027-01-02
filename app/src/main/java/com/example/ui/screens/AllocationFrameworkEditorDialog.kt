package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.AllocationSegment
import com.example.domain.AllocationStrategyFramework
import com.example.domain.LanguageService
import com.example.ui.theme.*
import java.util.Locale
import java.util.UUID

val ALLOCATION_COLOR_PALETTE = listOf(
    "#047857", // Forest Green
    "#1E3A8A", // Royal Navy
    "#D97706", // Graced Gold
    "#7C3AED", // Purple / Violet
    "#0284C7", // Sky Blue
    "#E11D48", // Rose Red
    "#0D9488", // Teal
    "#D946EF"  // Fuchsia
)

data class SegmentDraft(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var percentageStr: String,
    var description: String,
    var colorHex: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllocationFrameworkEditorDialog(
    initialFramework: AllocationStrategyFramework?,
    onDismiss: () -> Unit,
    onSave: (AllocationStrategyFramework) -> Unit
) {
    val context = LocalContext.current
    val isEditing = initialFramework != null
    val defaultNewTitle = stringResource(R.string.fw_editor_new_title)

    var frameworkName by remember {
        mutableStateOf(initialFramework?.name ?: defaultNewTitle)
    }
    var frameworkDescription by remember {
        mutableStateOf(initialFramework?.description ?: "")
    }

    val segments = remember {
        mutableStateListOf<SegmentDraft>().apply {
            if (initialFramework != null && initialFramework.segments.isNotEmpty()) {
                addAll(
                    initialFramework.segments.map { seg ->
                        val pctStr = if (seg.percentage % 1.0 == 0.0) {
                            seg.percentage.toInt().toString()
                        } else {
                            String.format(Locale.US, "%.1f", seg.percentage)
                        }
                        SegmentDraft(
                            id = seg.id,
                            name = seg.name,
                            percentageStr = pctStr,
                            description = seg.description,
                            colorHex = seg.colorHex
                        )
                    }
                )
            } else {
                // Default 3 segments (e.g. 50/30/20 initial template)
                add(
                    SegmentDraft(
                        name = "Daily & Essential Needs",
                        percentageStr = "50",
                        description = "Housing, groceries, utility bills, transportation & minimum debt",
                        colorHex = "#047857"
                    )
                )
                add(
                    SegmentDraft(
                        name = "Lifestyle & Discretionary",
                        percentageStr = "30",
                        description = "Dining out, entertainment, shopping, hobbies & personal leisure",
                        colorHex = "#1E3A8A"
                    )
                )
                add(
                    SegmentDraft(
                        name = "Savings & Investments",
                        percentageStr = "20",
                        description = "Emergency reserve vault, stock market DCA & retirement capital",
                        colorHex = "#D97706"
                    )
                )
            }
        }
    }

    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Live total percentage computation
    val totalPercentage by remember {
        derivedStateOf {
            segments.sumOf { it.percentageStr.toDoubleOrNull() ?: 0.0 }
        }
    }

    val isBalanced = Math.abs(totalPercentage - 100.0) < 0.01
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val animatedTotalProgress by animateFloatAsState(
        targetValue = (totalPercentage / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(350) else snap(),
        label = "allocationTotalProgress"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .imePadding()
                .testTag("framework_editor_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Dialog Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEditing) stringResource(R.string.fw_editor_customize_title) else stringResource(R.string.fw_editor_new_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.fw_editor_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable Form Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Framework Name & Overview Description
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = frameworkName,
                                onValueChange = {
                                    frameworkName = it
                                    errorMessage = null
                                },
                                label = { Text(stringResource(R.string.fw_editor_name_label)) },
                                placeholder = { Text(stringResource(R.string.fw_editor_name_hint)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("framework_name_input")
                            )

                            OutlinedTextField(
                                value = frameworkDescription,
                                onValueChange = { frameworkDescription = it },
                                label = { Text(stringResource(R.string.fw_editor_summary_label)) },
                                placeholder = { Text(stringResource(R.string.fw_editor_summary_hint)) },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Live Allocation Percentage Gauge
                    val gaugeColor = when {
                        isBalanced -> financeColors.positive
                        totalPercentage < 100.0 -> financeColors.warning
                        else -> financeColors.expense
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                isBalanced -> financeColors.positiveContainer
                                totalPercentage < 100.0 -> financeColors.warningContainer
                                else -> financeColors.expenseContainer
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (isBalanced) Icons.Default.CheckCircle else Icons.Default.Info,
                                        contentDescription = null,
                                        tint = gaugeColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.fw_editor_target_gauge),
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = String.format(Locale.US, "%.1f%% / 100%%", totalPercentage),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = gaugeColor
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            LinearProgressIndicator(
                                progress = { animatedTotalProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = gaugeColor,
                                trackColor = MaterialTheme.colorScheme.outlineVariant
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = when {
                                    isBalanced -> stringResource(R.string.fw_editor_sum_100)
                                    totalPercentage < 100.0 -> stringResource(
                                        R.string.fw_editor_unallocated,
                                        String.format(Locale.US, "%.1f", 100.0 - totalPercentage)
                                    )
                                    else -> stringResource(
                                        R.string.fw_editor_exceeds,
                                        String.format(Locale.US, "%.1f", totalPercentage - 100.0)
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isBalanced) financeColors.positive else if (totalPercentage < 100.0) MaterialTheme.colorScheme.onSurfaceVariant else financeColors.expense
                            )
                        }
                    }

                    // Segments Header & Counter
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.fw_editor_segments_header, segments.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 0.5.sp
                        )

                        Text(
                            text = segments.joinToString("/") { seg ->
                                val num = seg.percentageStr.toDoubleOrNull() ?: 0.0
                                if (num % 1.0 == 0.0) num.toInt().toString() else String.format(Locale.US, "%.0f", num)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    // Segment Cards
                    segments.forEachIndexed { index, seg ->
                        val segColor = try {
                            Color(android.graphics.Color.parseColor(seg.colorHex))
                        } catch (e: Exception) {
                            ForestGreenPrimary
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("segment_card_$index"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Segment Card Header
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .background(segColor, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.fw_editor_segment_num, index + 1),
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }

                                    if (segments.size > 1) {
                                        IconButton(
                                            onClick = {
                                                segments.removeAt(index)
                                                errorMessage = null
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = stringResource(R.string.fw_editor_remove_segment_cd),
                                                tint = ExpenseRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                // Inputs: Name and Percentage
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = seg.name,
                                        onValueChange = {
                                            segments[index] = seg.copy(name = it)
                                            errorMessage = null
                                        },
                                        label = { Text(stringResource(R.string.fw_editor_seg_name_label)) },
                                        placeholder = { Text(stringResource(R.string.fw_editor_seg_name_hint)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(2f)
                                    )

                                    OutlinedTextField(
                                        value = seg.percentageStr,
                                        onValueChange = { raw ->
                                            val digitsAndDots = raw.filter { char -> char.isDigit() || char == '.' }
                                            val firstDot = digitsAndDots.indexOf('.')
                                            val sanitized = if (firstDot >= 0) {
                                                digitsAndDots.substring(0, firstDot + 1) +
                                                    digitsAndDots.substring(firstDot + 1).replace(".", "")
                                            } else {
                                                digitsAndDots
                                            }
                                            segments[index] = seg.copy(percentageStr = sanitized)
                                            errorMessage = null
                                        },
                                        label = { Text(stringResource(R.string.fw_editor_share)) },
                                        suffix = { Text("%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1.2f)
                                    )
                                }

                                // Description for this allocation
                                OutlinedTextField(
                                    value = seg.description,
                                    onValueChange = {
                                        segments[index] = seg.copy(description = it)
                                    },
                                    label = { Text(stringResource(R.string.fw_editor_desc_label)) },
                                    placeholder = { Text(stringResource(R.string.fw_editor_desc_hint)) },
                                    maxLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Color Selector Palette
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.fw_editor_color),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    ALLOCATION_COLOR_PALETTE.forEach { hex ->
                                        val color = try {
                                            Color(android.graphics.Color.parseColor(hex))
                                        } catch (e: Exception) {
                                            ForestGreenPrimary
                                        }
                                        val isSelected = seg.colorHex.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                                .border(
                                                    width = if (isSelected) 2.dp else 0.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    segments[index] = seg.copy(colorHex = hex)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = color.contrastingInk(),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Add Segment Button (e.g. to turn 3 segments to 4, 5, etc.)
                    Button(
                        onClick = {
                            val remaining = (100.0 - totalPercentage).coerceAtLeast(0.0)
                            val defaultPctStr = if (remaining > 0) {
                                if (remaining % 1.0 == 0.0) remaining.toInt().toString() else String.format(Locale.US, "%.1f", remaining)
                            } else "10"
                            val nextColor = ALLOCATION_COLOR_PALETTE.getOrElse(segments.size % ALLOCATION_COLOR_PALETTE.size) { "#7C3AED" }
                            val newIndex = segments.size + 1
                            val suggestedName = LanguageService.getLocalizedString(context, R.string.fw_editor_segment_num, newIndex)
                            segments.add(
                                SegmentDraft(
                                    name = suggestedName,
                                    percentageStr = defaultPctStr,
                                    description = "",
                                    colorHex = nextColor
                                )
                            )
                            errorMessage = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_segment_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.fw_editor_add_segment, segments.size + 1),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Error notice if any
                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ExpenseRed.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = ExpenseRed, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(errorMessage ?: "", color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Dialog Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = {
                            if (frameworkName.isBlank()) {
                                errorMessage = LanguageService.getLocalizedString(context, R.string.fw_editor_err_name)
                                return@Button
                            }
                            if (segments.isEmpty()) {
                                errorMessage = LanguageService.getLocalizedString(context, R.string.fw_editor_err_min_seg)
                                return@Button
                            }
                            for ((idx, seg) in segments.withIndex()) {
                                if (seg.name.isBlank()) {
                                    errorMessage = LanguageService.getLocalizedString(context, R.string.fw_editor_err_seg_name, idx + 1)
                                    return@Button
                                }
                                val p = seg.percentageStr.toDoubleOrNull()
                                if (p == null || p <= 0) {
                                    errorMessage = LanguageService.getLocalizedString(context, R.string.fw_editor_err_seg_pct, seg.name)
                                    return@Button
                                }
                            }

                            if (!isBalanced) {
                                errorMessage = LanguageService.getLocalizedString(
                                    context,
                                    R.string.fw_editor_err_total,
                                    String.format(Locale.US, "%.1f", totalPercentage)
                                )
                                return@Button
                            }

                            val finalSegments = segments.map { s ->
                                AllocationSegment(
                                    id = s.id,
                                    name = s.name.trim(),
                                    percentage = s.percentageStr.toDoubleOrNull() ?: 0.0,
                                    description = s.description.trim(),
                                    colorHex = s.colorHex
                                )
                            }

                            val result = AllocationStrategyFramework(
                                id = initialFramework?.id ?: UUID.randomUUID().toString(),
                                name = frameworkName.trim(),
                                description = frameworkDescription.trim(),
                                segments = finalSegments,
                                isCustom = initialFramework?.isCustom ?: true
                            )
                            onSave(result)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier
                            .weight(2f)
                            .testTag("save_framework_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.fw_editor_save_apply), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
