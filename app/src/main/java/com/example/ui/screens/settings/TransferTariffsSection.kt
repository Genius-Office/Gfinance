package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.TariffFeeSettings
import com.example.domain.TariffMatchResult
import com.example.domain.TariffProvider
import com.example.domain.TariffSchedule
import com.example.domain.TariffTier
import com.example.domain.TransferCategory
import com.example.domain.TransferTariffMatcher
import com.example.ui.theme.ForestGreenPrimary
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.PureWhite
import java.util.Locale
import java.util.UUID

private fun formatTariffNumber(value: Double): String {
    return if (value % 1.0 == 0.0) {
        String.format(Locale.US, "%,.0f", value)
    } else {
        String.format(Locale.US, "%,.2f", value)
    }
}

private fun formatInputNumber(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        value.toString()
    }
}

@Composable
fun OfficialTransferTariffsSection(
    schedules: List<TariffSchedule>,
    tariffFeeSettings: TariffFeeSettings = TariffFeeSettings(),
    onUpdateFeeSettings: (TariffFeeSettings.() -> TariffFeeSettings) -> Unit = {},
    currencySymbol: String,
    baseCurrency: String,
    onSaveTier: (scheduleId: String, tier: TariffTier) -> Unit,
    onDeleteTier: (scheduleId: String, tierId: String) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var selectedCategory by remember { mutableStateOf<TransferCategory?>(null) }
    var fromQuery by remember { mutableStateOf("") }
    var toQuery by remember { mutableStateOf("") }
    var expandedScheduleId by remember { mutableStateOf<String?>(null) }

    var editingTarget by remember { mutableStateOf<Pair<TariffSchedule, TariffTier?>?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    val fromAmount = fromQuery.replace(",", "").trim().toDoubleOrNull()
    val toAmount = toQuery.replace(",", "").trim().toDoubleOrNull()
    val lookupAmount = when {
        fromAmount != null && fromAmount > 0.0 -> fromAmount
        toAmount != null && toAmount > 0.0 -> toAmount
        else -> null
    }

    val filteredSchedules = remember(schedules, selectedCategory) {
        if (selectedCategory == null) schedules
        else schedules.filter { it.rail.category == selectedCategory }
    }

    val lookupMatches = remember(filteredSchedules, fromAmount, toAmount) {
        if (fromAmount == null && toAmount == null) emptyList()
        else {
            filteredSchedules.mapNotNull { sched ->
                if (fromAmount != null && toAmount != null && toAmount > fromAmount) {
                    // Find tier overlapping the requested [fromAmount, toAmount] range
                    val overlapping = sched.tiers
                        .sortedBy { it.fromAmount }
                        .firstOrNull { tier ->
                            val tierEnd = tier.toAmount ?: Double.MAX_VALUE
                            tier.fromAmount <= toAmount && tierEnd >= fromAmount
                        }
                    overlapping?.let { tier ->
                        val evalAmt = fromAmount.coerceAtLeast(tier.fromAmount)
                        val total = tier.totalCost(evalAmt)
                        val base = if (tier.percentageRate > 0.0) (total - tier.governmentLevy).coerceAtLeast(0.0) else tier.fee
                        TariffMatchResult(sched, tier, evalAmt, base, tier.governmentLevy, total, false)
                    }
                } else {
                    val amt = lookupAmount ?: return@mapNotNull null
                    TransferTariffMatcher.matchSchedule(sched, amt)
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Automatic Fee Rules Card (both OFF by default)
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tariff_fee_switches_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "TRANSACTION FEE OPTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Auto-fill fees",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Fill matching Tariff fee automatically on transfers & eligible expense payments. Manual edits are always kept.",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = tariffFeeSettings.autoFillFees,
                        onCheckedChange = { checked ->
                            onUpdateFeeSettings { copy(autoFillFees = checked) }
                        },
                        modifier = Modifier.testTag("switch_auto_fill_fees")
                    )
                }

                HorizontalDivider(color = financeColors.cardBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Fees on expense entries",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Show an optional fee field on expenses (and one shared fee in Group Recording).",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = tariffFeeSettings.expenseEntryFeesEnabled,
                        onCheckedChange = { checked ->
                            onUpdateFeeSettings { copy(expenseEntryFeesEnabled = checked) }
                        },
                        modifier = Modifier.testTag("switch_expense_entry_fees")
                    )
                }
            }
        }

        // Header + Reset Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "OFFICIAL NETWORK & BANK TARIFFS",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Vodacom M-Pesa (2023) & CRDB Bank (2026)",
                    fontSize = 11.5.sp,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = { confirmReset = true },
                modifier = Modifier.testTag("reset_official_tariffs_button")
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Reset tariffs", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Instant From / To Fee Lookup Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Quick Tariff Range Lookup",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface
                    )
                }

                // Category filter chips: All, Banks, To Mobile, To Cash
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All", fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreenPrimary,
                            selectedLabelColor = PureWhite
                        ),
                        modifier = Modifier.testTag("tariff_filter_all")
                    )
                    TransferCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.label, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreenPrimary,
                                selectedLabelColor = PureWhite
                            ),
                            modifier = Modifier.testTag("tariff_filter_${cat.id}")
                        )
                    }
                }

                // From & To amount inputs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = fromQuery,
                        onValueChange = { fromQuery = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = { Text("From ($baseCurrency)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("e.g. 20000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tariff_lookup_from_input")
                    )
                    OutlinedTextField(
                        value = toQuery,
                        onValueChange = { toQuery = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = { Text("To (Optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("e.g. 29999") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tariff_lookup_to_input")
                    )
                }

                if (fromAmount != null || toAmount != null) {
                    if (lookupMatches.isEmpty()) {
                        Text(
                            text = "No matching fee tier found for this amount and category.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        HorizontalDivider(color = financeColors.cardBorder)
                        Text(
                            text = "Matching Fees (${lookupMatches.size})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            lookupMatches.forEach { match ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = match.schedule.rail.shortTitle,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Range: ${match.tier.rangeShortLabel()} • ${match.breakdownText}",
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (match.totalFee == 0.0) "Free"
                                            else "$currencySymbol${formatTariffNumber(match.totalFee)}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Editable Provider Schedules (Vodacom M-Pesa & CRDB Bank)
        TariffProvider.entries.forEach { provider ->
            val providerSchedules = filteredSchedules.filter { it.provider == provider }
            if (providerSchedules.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (provider == TariffProvider.VODACOM) Icons.Default.PhoneAndroid else Icons.Default.AccountBalance,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = provider.displayName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                providerSchedules.forEach { schedule ->
                    val isExpanded = expandedScheduleId == schedule.id
                    TariffScheduleExpandableCard(
                        schedule = schedule,
                        currencySymbol = currencySymbol,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedScheduleId = if (isExpanded) null else schedule.id
                        },
                        onEditTier = { tier -> editingTarget = schedule to tier },
                        onAddTier = { editingTarget = schedule to null },
                        onDeleteTier = { tierId -> onDeleteTier(schedule.id, tierId) }
                    )
                }
            }
        }
    }

    editingTarget?.let { (schedule, existingTier) ->
        EditTariffTierDialog(
            scheduleTitle = schedule.title,
            currencySymbol = currencySymbol,
            initialTier = existingTier,
            onDismiss = { editingTarget = null },
            onSave = { updatedTier ->
                onSaveTier(schedule.id, updatedTier)
                editingTarget = null
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset Official Tariffs?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This restores all Vodacom M-Pesa (2023) and CRDB Bank (2026) tariff ranges and fees to their official published values.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetDefaults()
                        confirmReset = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
                ) {
                    Text("Restore Defaults")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TariffScheduleExpandableCard(
    schedule: TariffSchedule,
    currencySymbol: String,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditTier: (TariffTier) -> Unit,
    onAddTier: () -> Unit,
    onDeleteTier: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("tariff_schedule_${schedule.id}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = schedule.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${schedule.rail.category.label} • ${schedule.tiers.size} tiers",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse tiers" else "Expand tiers",
                    tint = colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (schedule.extraNotes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = schedule.extraNotes,
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    // Table header aligned identically with data rows (72.dp action cluster)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Amount Range",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1.3f)
                        )
                        Text(
                            text = "Fee / Total",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(72.dp))
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    schedule.tiers.sortedBy { it.fromAmount }.forEach { tier ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tier.rangeShortLabel(),
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .padding(end = 4.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                val costText = when {
                                    tier.percentageRate > 0.0 -> "${tier.percentageRate}%"
                                    tier.fee == 0.0 && tier.governmentLevy == 0.0 -> "Free"
                                    else -> "$currencySymbol${formatTariffNumber(tier.fee + tier.governmentLevy)}"
                                }
                                Text(
                                    text = costText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                when {
                                    tier.governmentLevy > 0.0 -> Text(
                                        text = "${formatTariffNumber(tier.fee)} + ${formatTariffNumber(tier.governmentLevy)} levy",
                                        fontSize = 9.5.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    tier.percentageRate > 0.0 && tier.maxFee != null -> Text(
                                        text = "max ${formatTariffNumber(tier.maxFee)}",
                                        fontSize = 9.5.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.width(72.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(
                                    onClick = { onEditTier(tier) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit tier",
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteTier(tier.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete tier",
                                        tint = financeColors.expense,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = financeColors.cardBorder.copy(alpha = 0.5f))
                    }

                    OutlinedButton(
                        onClick = onAddTier,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Range Tier", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun OfficialFeeCalculatorCard(
    schedules: List<TariffSchedule>,
    currencySymbol: String,
    baseCurrency: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var selectedCategory by remember { mutableStateOf(TransferCategory.MOBILE) }
    val categorySchedules = remember(schedules, selectedCategory) {
        schedules.filter { it.rail.category == selectedCategory }
    }
    var selectedScheduleId by remember(categorySchedules) {
        mutableStateOf(categorySchedules.firstOrNull()?.id)
    }
    var amountInput by remember { mutableStateOf("25000") }

    val activeSchedule = categorySchedules.find { it.id == selectedScheduleId } ?: categorySchedules.firstOrNull()
    val amount = amountInput.replace(",", "").trim().toDoubleOrNull() ?: 0.0
    val match = remember(activeSchedule, amount) {
        if (activeSchedule != null && amount > 0.0) {
            TransferTariffMatcher.matchSchedule(activeSchedule, amount)
        } else null
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Payments,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Official Tariff Calculator (Vodacom & CRDB)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Category Selector: Banks / To Mobile / To Cash
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TransferCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreenPrimary,
                            selectedLabelColor = PureWhite
                        )
                    )
                }
            }

            // Rail Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categorySchedules.forEach { sched ->
                    FilterChip(
                        selected = activeSchedule?.id == sched.id,
                        onClick = { selectedScheduleId = sched.id },
                        label = { Text(sched.rail.shortTitle, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.surfaceVariant,
                            labelColor = colorScheme.onSurface,
                            selectedContainerColor = colorScheme.primary,
                            selectedLabelColor = colorScheme.onPrimary
                        )
                    )
                }
            }

            OutlinedTextField(
                value = amountInput,
                onValueChange = { amountInput = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                label = { Text("Transfer Amount ($baseCurrency)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("official_calc_amount_input")
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (match != null) {
                        Text(
                            text = "Matched Range: ${match.tier.rangeLabel(currencySymbol)}",
                            fontSize = 11.5.sp,
                            color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (match.totalFee == 0.0) "Fee: Free"
                            else "Fee: $currencySymbol${formatTariffNumber(match.totalFee)} (${match.breakdownText})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Total Account Debit: $currencySymbol${formatTariffNumber(amount + match.totalFee)}",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colorScheme.onPrimaryContainer
                        )
                    } else {
                        Text(
                            text = "Enter an amount within the schedule range to calculate the exact fee.",
                            fontSize = 12.5.sp,
                            color = colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTariffTierDialog(
    scheduleTitle: String,
    currencySymbol: String,
    initialTier: TariffTier?,
    onDismiss: () -> Unit,
    onSave: (TariffTier) -> Unit
) {
    var fromStr by remember { mutableStateOf(initialTier?.let { formatInputNumber(it.fromAmount) } ?: "") }
    var toStr by remember { mutableStateOf(initialTier?.toAmount?.let { formatInputNumber(it) } ?: "") }
    var feeStr by remember { mutableStateOf(initialTier?.let { formatInputNumber(it.fee) } ?: "0") }
    var levyStr by remember { mutableStateOf(initialTier?.let { formatInputNumber(it.governmentLevy) } ?: "0") }
    var pctStr by remember {
        mutableStateOf(
            if (initialTier != null && initialTier.percentageRate > 0.0) initialTier.percentageRate.toString() else ""
        )
    }
    var maxFeeStr by remember { mutableStateOf(initialTier?.maxFee?.let { formatInputNumber(it) } ?: "") }

    fun sanitizeSingleDecimal(raw: String): String {
        val sb = StringBuilder()
        var dotSeen = false
        for (c in raw) {
            if (c.isDigit()) sb.append(c)
            else if (c == '.' && !dotSeen) {
                dotSeen = true
                sb.append(c)
            }
        }
        return sb.toString()
    }

    val fromVal = fromStr.replace(",", "").toDoubleOrNull()
    val toCleaned = toStr.replace(",", "").trim()
    val toVal = toCleaned.takeIf { it.isNotBlank() }?.toDoubleOrNull()
    val toValid = toCleaned.isBlank() || (toVal != null && fromVal != null && toVal >= fromVal)
    val feeVal = feeStr.replace(",", "").toDoubleOrNull() ?: 0.0
    val levyVal = levyStr.replace(",", "").toDoubleOrNull() ?: 0.0
    val pctVal = pctStr.replace(",", "").toDoubleOrNull() ?: 0.0
    val maxFeeVal = maxFeeStr.replace(",", "").takeIf { it.isNotBlank() }?.toDoubleOrNull()

    val isValid = fromVal != null && fromVal >= 0.0 && toValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = if (initialTier == null) "Add Tariff Tier" else "Edit Tariff Tier",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = scheduleTitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromStr,
                        onValueChange = { fromStr = sanitizeSingleDecimal(it) },
                        label = { Text("From ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toStr,
                        onValueChange = { toStr = sanitizeSingleDecimal(it) },
                        label = { Text("To (blank = +)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = feeStr,
                        onValueChange = { feeStr = sanitizeSingleDecimal(it) },
                        label = { Text("Base Fee") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = levyStr,
                        onValueChange = { levyStr = sanitizeSingleDecimal(it) },
                        label = { Text("Gov Levy") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pctStr,
                        onValueChange = { pctStr = sanitizeSingleDecimal(it) },
                        label = { Text("% Rate (Opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxFeeStr,
                        onValueChange = { maxFeeStr = sanitizeSingleDecimal(it) },
                        label = { Text("Max Fee (Opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (fromVal != null && toVal != null && toVal < fromVal) {
                    Text(
                        text = "'To' amount must be greater than or equal to 'From'.",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val f = fromVal ?: return@Button
                    onSave(
                        TariffTier(
                            id = initialTier?.id ?: UUID.randomUUID().toString(),
                            fromAmount = f,
                            toAmount = toVal,
                            fee = feeVal,
                            governmentLevy = levyVal,
                            percentageRate = pctVal,
                            maxFee = maxFeeVal
                        )
                    )
                },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
