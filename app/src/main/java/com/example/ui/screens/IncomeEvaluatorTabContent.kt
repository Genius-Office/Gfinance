package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AllocationGroupEntity
import com.example.domain.AllocationStrategyFramework
import com.example.domain.AppMode
import com.example.domain.LanguageService
import com.example.ui.AllocationGroupWithSubdivisions
import com.example.ui.FinanceViewModel
import com.example.ui.IncomeAllocationPlan
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncomeEvaluatorTabContent(
    viewModel: FinanceViewModel,
    allocationPlan: IncomeAllocationPlan,
    frameworks: List<AllocationStrategyFramework>,
    allocationGroupsWithSubdivisions: List<AllocationGroupWithSubdivisions>,
    allocationGroups: List<AllocationGroupEntity>,
    accumulatedIncome: Double,
    currencySymbol: String,
    useManualAmountOverride: Boolean,
    onToggleManualOverride: () -> Unit,
    manualIncomeInput: String,
    onManualIncomeInputChange: (String) -> Unit,
    onShowFrameworkInfo: () -> Unit,
    onEditFramework: (AllocationStrategyFramework?) -> Unit,
    onDeleteFramework: (AllocationStrategyFramework) -> Unit,
    onResetFrameworks: () -> Unit,
    appMode: AppMode = AppMode.LEARNER,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("income_evaluator_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. TOP HEADER & REVENUE ENTRY CARD (MATCHING GUIDE IMAGE)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("income_evaluator_header_card"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF031626)),
                border = BorderStroke(1.2.dp, Color(0xFF00E599).copy(alpha = 0.5f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    // Top Row: Title & Subtitle with proper typography and word arrangement
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(38.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF00E599))
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            val headerTitle = stringResource(R.string.home_income_allocation_title)
                            val titleWords = headerTitle.split(" ")
                            Text(
                                text = buildAnnotatedString {
                                    if (titleWords.size >= 3) {
                                        withStyle(SpanStyle(color = Color.White)) { append("${titleWords[0]} ") }
                                        withStyle(SpanStyle(color = Color(0xFF00E599))) { append("${titleWords[1]} ") }
                                        withStyle(SpanStyle(color = Color.White)) { append(titleWords.drop(2).joinToString(" ")) }
                                    } else {
                                        withStyle(SpanStyle(color = Color.White)) { append(headerTitle) }
                                    }
                                },
                                fontSize = 20.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.inc_eval_subtitle),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                color = Color(0xFF8DA4B8),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Income source mode toggle chip (Tracked vs Manual Override)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onToggleManualOverride() }
                                .testTag("evaluator_income_source_toggle"),
                            shape = RoundedCornerShape(20.dp),
                            color = if (useManualAmountOverride) Color(0xFF0A2238) else Color(0xFF00E599).copy(alpha = 0.18f),
                            border = BorderStroke(
                                1.dp,
                                if (useManualAmountOverride) Color(0xFF334155) else Color(0xFF00E599)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (useManualAmountOverride) Icons.Default.Edit else Icons.Default.AutoGraph,
                                    contentDescription = null,
                                    tint = Color(0xFF00E599),
                                    modifier = Modifier.size(14.dp)
                                )
                                val trackedAmtStr = "$currencySymbol${String.format(Locale.US, "%,.0f", accumulatedIncome)}"
                                Text(
                                    text = if (useManualAmountOverride) {
                                        stringResource(R.string.inc_eval_manual_override, trackedAmtStr)
                                    } else {
                                        stringResource(R.string.inc_eval_using_tracked, trackedAmtStr)
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Input Field (Rounded Pill matching guide image)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xFFEDF2F7)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color(0xFF5A738E),
                                modifier = Modifier.size(24.dp)
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                if (manualIncomeInput.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.inc_eval_enter_custom),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                BasicTextField(
                                    value = manualIncomeInput,
                                    onValueChange = { newVal ->
                                        val digitsAndDots = newVal.filter { it.isDigit() || it == '.' }
                                        val firstDot = digitsAndDots.indexOf('.')
                                        val filtered = if (firstDot >= 0) {
                                            digitsAndDots.substring(0, firstDot + 1) +
                                                digitsAndDots.substring(firstDot + 1).replace(".", "")
                                        } else {
                                            digitsAndDots
                                        }
                                        onManualIncomeInputChange(filtered)
                                        filtered.toDoubleOrNull()?.let { amt ->
                                            viewModel.setIncomeEvaluatorAmount(amt, isUserManual = true)
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = TextStyle(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("evaluator_income_field")
                                )
                            }

                            if (manualIncomeInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        onManualIncomeInputChange("")
                                        viewModel.setIncomeEvaluatorAmount(0.0, isUserManual = true)
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Row of 3 Quick Add Buttons scaled to active currency
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val trimmedSym = currencySymbol.trim().uppercase(Locale.US)
                        val quickAddAmounts = remember(trimmedSym) {
                            when {
                                trimmedSym in setOf("TZS", "TSH", "UGX", "USH", "RWF", "KRW", "NGN") -> listOf(
                                    5000.0 to "5,000",
                                    10000.0 to "10,000",
                                    50000.0 to "50,000"
                                )
                                trimmedSym in setOf("KES", "KSH", "JPY", "¥", "INR", "₹", "ZAR", "R") -> listOf(
                                    500.0 to "500",
                                    1000.0 to "1,000",
                                    5000.0 to "5,000"
                                )
                                else -> listOf(
                                    100.0 to "100",
                                    500.0 to "500",
                                    1000.0 to "1,000"
                                )
                            }
                        }
                        quickAddAmounts.forEach { (amt, label) ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clickable {
                                        val cur = manualIncomeInput.toDoubleOrNull() ?: 0.0
                                        val updated = cur + amt
                                        val formatted = String.format(Locale.US, "%.0f", updated)
                                        onManualIncomeInputChange(formatted)
                                        viewModel.setIncomeEvaluatorAmount(updated, isUserManual = true)
                                    }
                                    .testTag("quick_add_btn_${amt.toInt()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF0A2238),
                                border = BorderStroke(1.dp, Color(0xFF00E599).copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF00C48C),
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = Color(0xFF031626),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. ALLOCATION STRATEGY FRAMEWORK CARD (MATCHING GUIDE IMAGE)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("strategy_selection_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    // Header Row: Target Icon + Title & Subtitle + Info Icon
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.TrackChanges,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Column {
                                Text(
                                    text = stringResource(R.string.inc_eval_fw_title),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.inc_eval_fw_sub),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onShowFrameworkInfo,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = stringResource(R.string.inc_eval_fw_info_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Framework Cards List
                    frameworks.forEach { fw ->
                        val isSelected = allocationPlan.selectedFramework.id == fw.id || allocationPlan.ruleName == fw.name
                        val selectedBg = if (financeColors.isDark) ForestGreenPrimary.copy(alpha = 0.22f) else Color(0xFFF0FDF4)
                        val unselectedBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .clickable { viewModel.selectFramework(fw) }
                                .testTag("framework_item_${fw.id}"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) selectedBg else unselectedBg,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else financeColors.cardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Custom double-ring radio for selected state matching image
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = fw.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )

                                        // Formula pill badge (e.g. "50/30/20" or "50/20/20/10")
                                        Surface(
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = fw.formulaString,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .widthIn(max = 110.dp)
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = fw.summaryBreakdown,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                IconButton(
                                    onClick = { onEditFramework(fw) },
                                    modifier = Modifier.size(32.dp).testTag("edit_framework_${fw.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "${stringResource(R.string.action_edit)} ${fw.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                if (fw.isCustom) {
                                    IconButton(
                                        onClick = { onDeleteFramework(fw) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "${stringResource(R.string.action_delete)} ${fw.name}",
                                            tint = financeColors.expense,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Settings Budget Groups Option
                    if (allocationGroupsWithSubdivisions.isNotEmpty()) {
                        val totalSubs = allocationGroupsWithSubdivisions.sumOf { it.subdivisions.size }
                        val isSettingsSelected = allocationPlan.ruleName == "Custom Framework (From Settings)"
                        val selectedBg = if (financeColors.isDark) ForestGreenPrimary.copy(alpha = 0.22f) else Color(0xFFF0FDF4)
                        val unselectedBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .clickable { viewModel.setIncomeEvaluatorRule("Custom Framework (From Settings)") }
                                .testTag("framework_item_settings_groups"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSettingsSelected) selectedBg else unselectedBg,
                            border = BorderStroke(
                                width = if (isSettingsSelected) 1.5.dp else 1.dp,
                                color = if (isSettingsSelected) MaterialTheme.colorScheme.primary else financeColors.cardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSettingsSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.inc_eval_groups_settings),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.inc_eval_groups_summary, allocationGroups.size, totalSubs),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Row wrapped in FlowRow so actions never clip on 360dp phones
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onEditFramework(null) },
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00684A),
                                contentColor = PureWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.height(44.dp).testTag("new_custom_framework_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = PureWhite,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.inc_eval_new_custom),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val fw = allocationPlan.selectedFramework
                                val templateText = buildString {
                                    appendLine("${fw.name} (${fw.formulaString}):")
                                    fw.segments.forEach { seg ->
                                        appendLine("• ${seg.name}: ${seg.percentage}% (${seg.description})")
                                    }
                                }
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Framework Template", templateText))
                                Toast.makeText(
                                    context,
                                    LanguageService.getLocalizedString(context, R.string.inc_eval_template_copied, language = currentLanguage),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.height(44.dp).testTag("copy_template_framework_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.inc_eval_copy_template),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        TextButton(
                            onClick = onResetFrameworks,
                            modifier = Modifier.height(44.dp).testTag("reset_frameworks_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.action_reset),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Calculated Distribution Plan Breakdown
        item {
            val isCustomSettingsGroups = allocationPlan.ruleName == "Custom Framework (From Settings)" && allocationGroupsWithSubdivisions.isNotEmpty()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("distribution_plan_results_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                border = BorderStroke(1.dp, Color(0xFF334155))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.inc_eval_arranged_plan),
                                style = MaterialTheme.typography.labelMedium,
                                color = MintAccent,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${allocationPlan.ruleName} (${allocationPlan.selectedFramework.formulaString})",
                                style = MaterialTheme.typography.bodySmall,
                                color = PureWhite.copy(alpha = 0.85f)
                            )
                        }
                        Surface(
                            color = Color(0xFF0F172A),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "#GRACED",
                                style = MaterialTheme.typography.labelSmall,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (isCustomSettingsGroups) {
                        val distinctGroupsWithSubs = allocationGroupsWithSubdivisions
                            .distinctBy { it.group.name.trim().lowercase() }
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            distinctGroupsWithSubs.forEach { groupWithSubs ->
                                val group = groupWithSubs.group
                                val subs = groupWithSubs.subdivisions
                                val groupColor = try {
                                    Color(android.graphics.Color.parseColor(group.colorHex))
                                } catch (e: Exception) {
                                    ForestGreenLight
                                }.ensureDarkSurfaceReadable()
                                val groupAmount = allocationPlan.totalIncome * (group.targetPercentage / 100.0)
                                val animatedGroupProgress by animateFloatAsState(
                                    targetValue = (group.targetPercentage / 100.0).toFloat().coerceIn(0f, 1f),
                                    animationSpec = if (animationsEnabled) tween(450) else snap(),
                                    label = "groupProgress_${group.id}"
                                )

                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Box(modifier = Modifier.size(10.dp).background(groupColor, CircleShape))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${group.name} (${group.targetPercentage.toInt()}%)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PureWhite,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "$currencySymbol${String.format(Locale.US, "%,.2f", groupAmount)}",
                                            fontWeight = FontWeight.Bold,
                                            color = MintAccent
                                        )
                                    }

                                    if (group.notes.isNotBlank()) {
                                        Text(
                                            text = group.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SlateGrey400,
                                            modifier = Modifier.padding(start = 18.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    LinearProgressIndicator(
                                        progress = { animatedGroupProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 18.dp)
                                            .height(4.dp)
                                            .clip(CircleShape),
                                        color = groupColor,
                                        trackColor = Color(0xFF0F172A)
                                    )

                                    if (subs.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 18.dp)
                                                .background(Color(0xFF0F172A).copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                                .padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            subs.forEach { sub ->
                                                val subAmount = groupAmount * (sub.percentageOfGroup / 100.0)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                        Icon(
                                                            Icons.Default.SubdirectoryArrowRight,
                                                            contentDescription = null,
                                                            tint = SlateGrey400,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = stringResource(R.string.inc_eval_pct_of_group, sub.name, sub.percentageOfGroup.toInt()),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = PureWhite.copy(alpha = 0.9f),
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", subAmount)}",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = PureWhite
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            allocationPlan.segments.forEach { seg ->
                                val segColor = try {
                                    Color(android.graphics.Color.parseColor(seg.colorHex))
                                } catch (e: Exception) {
                                    ForestGreenLight
                                }.ensureDarkSurfaceReadable()
                                val segAmount = seg.calculatedAmount(allocationPlan.totalIncome)
                                val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
                                val animatedSegProgress by animateFloatAsState(
                                    targetValue = (seg.percentage / 100.0).toFloat().coerceIn(0f, 1f),
                                    animationSpec = if (animationsEnabled) tween(450) else snap(),
                                    label = "segProgress_${seg.id}"
                                )

                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Box(modifier = Modifier.size(10.dp).background(segColor, CircleShape))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${seg.name} ($pctStr%)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PureWhite,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "$currencySymbol${String.format(Locale.US, "%,.2f", segAmount)}",
                                            fontWeight = FontWeight.Bold,
                                            color = MintAccent
                                        )
                                    }

                                    if (seg.description.isNotBlank()) {
                                        Text(
                                            text = seg.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SlateGrey400,
                                            modifier = Modifier.padding(start = 18.dp, top = 2.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    LinearProgressIndicator(
                                        progress = { animatedSegProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 18.dp)
                                            .height(4.dp)
                                            .clip(CircleShape),
                                        color = segColor,
                                        trackColor = Color(0xFF0F172A)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Action: Share arranged financial plan portal
                    Button(
                        onClick = {
                            val planHeader = LanguageService.getLocalizedString(context, R.string.inc_eval_arranged_plan, language = currentLanguage)
                            val incomeLbl = LanguageService.getLocalizedString(context, R.string.budget_evaluated_income, language = currentLanguage)
                            val fwLbl = LanguageService.getLocalizedString(context, R.string.budget_chip_framework, language = currentLanguage)
                            val descLbl = LanguageService.getLocalizedString(context, R.string.label_description, language = currentLanguage)
                            val shareTitle = LanguageService.getLocalizedString(context, R.string.inc_eval_share_plan, language = currentLanguage)
                            val planSummary = buildString {
                                appendLine("GFINANCE - $planHeader")
                                appendLine("--------------------------------------------------")
                                appendLine("$incomeLbl: $currencySymbol${String.format(Locale.US, "%,.2f", allocationPlan.totalIncome)}")
                                appendLine("$fwLbl: ${allocationPlan.ruleName} (${allocationPlan.selectedFramework.formulaString})")
                                if (allocationPlan.selectedFramework.description.isNotBlank()) {
                                    appendLine("$descLbl: ${allocationPlan.selectedFramework.description}")
                                }
                                appendLine()
                                if (isCustomSettingsGroups) {
                                    allocationGroupsWithSubdivisions.distinctBy { it.group.name.trim().lowercase() }.forEach { grpItem ->
                                        val grpAmt = allocationPlan.totalIncome * (grpItem.group.targetPercentage / 100.0)
                                        appendLine("• ${grpItem.group.name} (${grpItem.group.targetPercentage.toInt()}%): $currencySymbol${String.format(Locale.US, "%,.2f", grpAmt)}")
                                        grpItem.subdivisions.forEach { s ->
                                            val sAmt = grpAmt * (s.percentageOfGroup / 100.0)
                                            val subLabel = LanguageService.getLocalizedString(
                                                context,
                                                R.string.inc_eval_pct_of_group,
                                                s.name,
                                                s.percentageOfGroup.toInt(),
                                                language = currentLanguage
                                            )
                                            appendLine("   - $subLabel: $currencySymbol${String.format(Locale.US, "%,.2f", sAmt)}")
                                        }
                                    }
                                } else {
                                    allocationPlan.segments.forEachIndexed { idx, seg ->
                                        val segAmt = seg.calculatedAmount(allocationPlan.totalIncome)
                                        val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
                                        appendLine("${idx + 1}. ${seg.name} ($pctStr%): $currencySymbol${String.format(Locale.US, "%,.2f", segAmt)}")
                                        if (seg.description.isNotBlank()) {
                                            appendLine("   $descLbl: ${seg.description}")
                                        }
                                    }
                                }
                                appendLine()
                                appendLine("#GRACED")
                            }

                            val shareIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, planSummary)
                                putExtra(Intent.EXTRA_TITLE, shareTitle)
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(shareIntent, shareTitle))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_financial_plan_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.inc_eval_share_plan), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }

                    // Quick Sync to Budget Groups
                    if (!isCustomSettingsGroups) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.syncFrameworkToAllocationGroups(allocationPlan.selectedFramework)
                                Toast.makeText(
                                    context,
                                    LanguageService.getLocalizedString(
                                        context,
                                        R.string.inc_eval_synced_groups,
                                        allocationPlan.selectedFramework.name,
                                        language = currentLanguage
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MintAccent)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.inc_eval_sync_strategy), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // #GRACED footer
        item {
            GracedFooter(isDarkBackground = true)
        }
    }
}
