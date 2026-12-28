package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AllocationGroupEntity
import com.example.domain.AllocationStrategyFramework
import com.example.domain.AppMode
import com.example.ui.AllocationGroupWithSubdivisions
import com.example.ui.FinanceViewModel
import com.example.ui.IncomeAllocationPlan
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import java.util.Locale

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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Income",
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Allocation",
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF00E599)
                                )
                                Text(
                                    text = "Evaluator",
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Allocate your income wisely",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                color = Color(0xFF8DA4B8)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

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
                                        text = "Enter custom revenue amount",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                BasicTextField(
                                    value = manualIncomeInput,
                                    onValueChange = { newVal ->
                                        val filtered = newVal.filter { it.isDigit() || it == '.' }
                                        onManualIncomeInputChange(filtered)
                                        filtered.toDoubleOrNull()?.let { amt ->
                                            viewModel.setIncomeEvaluatorAmount(amt, isUserManual = true)
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                                        contentDescription = "Clear",
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Row of 3 Quick Add Buttons: "+ 5,000", "+ 10,000", "+ 50,000"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val quickAddAmounts = listOf(5000.0 to "5,000", 10000.0 to "10,000", 50000.0 to "50,000")
                        quickAddAmounts.forEach { (amt, label) ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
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
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF00C48C),
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = label,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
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
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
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
                                color = Color(0xFFE6F4EA),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.TrackChanges,
                                        contentDescription = null,
                                        tint = Color(0xFF0F5132),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Column {
                                Text(
                                    text = "Allocation Strategy Framework",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = "Your personalized investment allocation plan",
                                    fontSize = 13.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }

                        IconButton(
                            onClick = onShowFrameworkInfo,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Framework Tooltip & Info",
                                tint = Color(0xFF64748B),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Framework Cards List
                    frameworks.forEach { fw ->
                        val isSelected = allocationPlan.selectedFramework.id == fw.id || allocationPlan.ruleName == fw.name

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .clickable { viewModel.selectFramework(fw) }
                                .testTag("framework_item_${fw.id}"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) Color(0xFFF0FDF4) else Color(0xFFF8FAFC),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFF059669) else Color(0xFFE2E8F0)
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
                                            .border(2.5.dp, Color(0xFF059669), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF059669))
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, Color(0xFFCBD5E1), CircleShape)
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
                                            color = Color(0xFF0F172A)
                                        )

                                        // Formula pill badge (e.g. "50/30/20" or "50/20/20/10")
                                        Surface(
                                            color = if (isSelected) Color(0xFFDCFCE7) else Color(0xFFE2E8F0),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = fw.formulaString,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color(0xFF15803D) else Color(0xFF475569),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = fw.summaryBreakdown,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = if (isSelected) Color(0xFF475569) else Color(0xFF64748B),
                                        fontWeight = FontWeight.Normal
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                IconButton(
                                    onClick = { onEditFramework(fw) },
                                    modifier = Modifier.size(32.dp).testTag("edit_framework_${fw.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit ${fw.name}",
                                        tint = if (isSelected) Color(0xFF334155) else Color(0xFF64748B),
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
                                            contentDescription = "Delete ${fw.name}",
                                            tint = ExpenseRed,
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

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .clickable { viewModel.setIncomeEvaluatorRule("Custom Framework (From Settings)") }
                                .testTag("framework_item_settings_groups"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSettingsSelected) Color(0xFFF0FDF4) else Color(0xFFF8FAFC),
                            border = BorderStroke(
                                width = if (isSettingsSelected) 1.5.dp else 1.dp,
                                color = if (isSettingsSelected) Color(0xFF059669) else Color(0xFFE2E8F0)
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
                                            .border(2.5.dp, Color(0xFF059669), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF059669))
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, Color(0xFFCBD5E1), CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Budget Groups Settings",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${allocationGroups.size} Groups • $totalSubs Subdivisions",
                                        fontSize = 12.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Row: "+ New Custom" (Left) and "Copy Template", "Reset" (Right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onEditFramework(null) },
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00684A)),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier.height(44.dp).testTag("new_custom_framework_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "New Custom",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val fw = allocationPlan.selectedFramework
                                    val templateText = buildString {
                                        appendLine("${fw.name} (${fw.formulaString}) Template:")
                                        fw.segments.forEach { seg ->
                                            appendLine("• ${seg.name}: ${seg.percentage}% (${seg.description})")
                                        }
                                    }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Framework Template", templateText))
                                    Toast.makeText(context, "Framework template copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.height(44.dp).testTag("copy_template_framework_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = Color(0xFF334155),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Copy Template",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF334155)
                                )
                            }

                            TextButton(
                                onClick = onResetFrameworks,
                                modifier = Modifier.height(44.dp).testTag("reset_frameworks_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Reset",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF64748B)
                                )
                            }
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
                colors = CardDefaults.cardColors(containerColor = SlateGrey900)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "ARRANGED FINANCIAL PLAN",
                                style = MaterialTheme.typography.labelMedium,
                                color = MintAccent,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${allocationPlan.ruleName} (${allocationPlan.selectedFramework.formulaString})",
                                style = MaterialTheme.typography.bodySmall,
                                color = PureWhite.copy(alpha = 0.8f)
                            )
                        }
                        Surface(
                            color = SlateGrey800,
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
                            .take(2)
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            distinctGroupsWithSubs.forEach { groupWithSubs ->
                                val group = groupWithSubs.group
                                val subs = groupWithSubs.subdivisions
                                val groupColor = try {
                                    Color(android.graphics.Color.parseColor(group.colorHex))
                                } catch (e: Exception) {
                                    ForestGreenLight
                                }
                                val groupAmount = allocationPlan.totalIncome * (group.targetPercentage / 100.0)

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
                                                color = PureWhite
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

                                    if (subs.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 18.dp)
                                                .background(SlateGrey800.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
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
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            Icons.Default.SubdirectoryArrowRight,
                                                            contentDescription = null,
                                                            tint = SlateGrey400,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "${sub.name} (${sub.percentageOfGroup.toInt()}% of group)",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = PureWhite.copy(alpha = 0.9f)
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
                                }
                                val segAmount = seg.calculatedAmount(allocationPlan.totalIncome)
                                val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)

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
                                                color = PureWhite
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
                                        progress = { (seg.percentage / 100.0).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 18.dp)
                                            .height(4.dp)
                                            .clip(CircleShape),
                                        color = segColor,
                                        trackColor = SlateGrey800
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Action: Share arranged financial plan portal
                    Button(
                        onClick = {
                            val planSummary = buildString {
                                appendLine("GFINANCE - NEW FINANCIAL ALLOCATION PLAN")
                                appendLine("--------------------------------------------------")
                                appendLine("Evaluated Revenue: $currencySymbol${String.format(Locale.US, "%,.2f", allocationPlan.totalIncome)}")
                                appendLine("Framework: ${allocationPlan.ruleName} (${allocationPlan.selectedFramework.formulaString})")
                                if (allocationPlan.selectedFramework.description.isNotBlank()) {
                                    appendLine("Summary: ${allocationPlan.selectedFramework.description}")
                                }
                                appendLine()
                                if (isCustomSettingsGroups) {
                                    allocationGroupsWithSubdivisions.distinctBy { it.group.name.trim().lowercase() }.take(2).forEach { grpItem ->
                                        val grpAmt = allocationPlan.totalIncome * (grpItem.group.targetPercentage / 100.0)
                                        appendLine("• ${grpItem.group.name} (${grpItem.group.targetPercentage.toInt()}%): $currencySymbol${String.format(Locale.US, "%,.2f", grpAmt)}")
                                        grpItem.subdivisions.forEach { s ->
                                            val sAmt = grpAmt * (s.percentageOfGroup / 100.0)
                                            appendLine("   - ${s.name} (${s.percentageOfGroup.toInt()}% of group): $currencySymbol${String.format(Locale.US, "%,.2f", sAmt)}")
                                        }
                                    }
                                } else {
                                    allocationPlan.segments.forEachIndexed { idx, seg ->
                                        val segAmt = seg.calculatedAmount(allocationPlan.totalIncome)
                                        val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
                                        appendLine("${idx + 1}. ${seg.name} ($pctStr%): $currencySymbol${String.format(Locale.US, "%,.2f", segAmt)}")
                                        if (seg.description.isNotBlank()) {
                                            appendLine("   Description: ${seg.description}")
                                        }
                                    }
                                }
                                appendLine()
                                appendLine("Organized for long-term compounding growth.")
                                appendLine("#GRACED")
                            }

                            val shareIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, planSummary)
                                putExtra(Intent.EXTRA_TITLE, "My Arranged Financial Plan")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Arranged Plan"))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_financial_plan_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share Arranged Financial Plan Portal")
                    }

                    // Quick Sync to Budget Groups
                    if (!isCustomSettingsGroups) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.syncFrameworkToAllocationGroups(allocationPlan.selectedFramework)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MintAccent)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sync Strategy into Budget Allocation Groups")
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
