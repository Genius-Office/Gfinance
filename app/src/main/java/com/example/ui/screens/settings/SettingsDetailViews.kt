package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.*
import com.example.domain.*
import com.example.ui.AllocationGroupWithSubdivisions
import com.example.ui.IncomeAllocationPlan
import com.example.ui.theme.*
import java.util.Locale

// =========================================================================
// 1. DEFAULT BASE CURRENCY DETAIL VIEW
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefaultBaseCurrencyDetailView(
    baseCurrency: String,
    currencySymbol: String,
    currencyList: List<String>,
    onSelectCurrency: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var calcAmountInput by remember { mutableStateOf("100000") }
    var calcSourceCurrency by remember { mutableStateOf(if (baseCurrency == "TZS") "USD" else "TZS") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.set_curr_tab_currencies), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Paid, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.set_curr_tab_converter), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedTab == 0) {
                // Active Currency Banner
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ForestGreenPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.set_curr_active_label), color = PureWhite.copy(alpha = 0.85f), fontSize = 12.sp)
                                Text(
                                    text = if (baseCurrency == "TZS") "TZS (TSh)" else baseCurrency,
                                    color = PureWhite,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                                Text(
                                    text = stringResource(R.string.set_curr_symbol_val, currencySymbol),
                                    color = PaleGreenContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = PureWhite.copy(alpha = 0.2f),
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = PureWhite, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = stringResource(R.string.set_curr_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                items(currencyList) { curr ->
                    val isSelected = baseCurrency == curr
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectCurrency(curr) }
                            .testTag("currency_option_$curr"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surface,
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) colorScheme.primary else financeColors.cardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) ForestGreenPrimary else colorScheme.surfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = CurrencyService.getSymbol(curr),
                                            color = if (isSelected) PureWhite else colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (curr == "TZS") "TZS (TSh)" else curr,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                    )
                                    Text(
                                        text = "1 USD ≈ ${CurrencyService.formatDisplayAmount(CurrencyService.convert(1.0, "USD", curr), curr)}",
                                        fontSize = 11.sp,
                                        color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (isSelected) {
                                Surface(
                                    shape = CircleShape,
                                    color = ForestGreenPrimary,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.label_selected), tint = PureWhite, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 1: Live Converter Calculator
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(stringResource(R.string.set_curr_calc_title), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                            Text(stringResource(R.string.set_curr_calc_desc, baseCurrency), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)

                            OutlinedTextField(
                                value = calcAmountInput,
                                onValueChange = { calcAmountInput = it },
                                label = { Text(stringResource(R.string.set_curr_amount_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            Text("${stringResource(R.string.action_select)} ${stringResource(R.string.set_curr_tab_currencies)}:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                currencyList.forEach { curr ->
                                    FilterChip(
                                        selected = calcSourceCurrency == curr,
                                        onClick = { calcSourceCurrency = curr },
                                        label = { Text(curr, fontSize = 11.5.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = colorScheme.surfaceVariant,
                                            labelColor = colorScheme.onSurface,
                                            selectedContainerColor = ForestGreenPrimary,
                                            selectedLabelColor = PureWhite
                                        )
                                    )
                                }
                            }

                            val inputNum = calcAmountInput.replace(",", "").trim().toDoubleOrNull() ?: 0.0
                            val converted = CurrencyService.convert(inputNum, calcSourceCurrency, baseCurrency)

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(stringResource(R.string.set_curr_converted_label, baseCurrency), fontSize = 11.5.sp, color = colorScheme.onPrimaryContainer)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = CurrencyService.formatDisplayAmount(converted, baseCurrency, withSuffixSlashEquals = true),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 20.sp,
                                        color = colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.set_curr_rate_val,
                                            calcSourceCurrency,
                                            CurrencyService.formatDisplayAmount(CurrencyService.convert(1.0, calcSourceCurrency, baseCurrency), baseCurrency)
                                        ),
                                        fontSize = 11.sp,
                                        color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// ACCOUNTS & GROUPINGS DETAIL VIEW
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsGroupingsDetailView(
    accounts: List<AccountEntity>,
    baseCurrency: String,
    currencySymbol: String,
    totalAccountWealth: Double,
    onAddAccount: () -> Unit,
    onEditAccount: (AccountEntity) -> Unit,
    onDeleteAccount: (AccountEntity) -> Unit,
    onTransfer: () -> Unit,
    accountGroupOrder: List<String> = emptyList(),
    onMoveAccount: ((accountId: Long, moveUp: Boolean) -> Unit)? = null,
    onMoveAccountGroup: ((groupName: String, moveUp: Boolean) -> Unit)? = null,
    onResetAccountOrder: (() -> Unit)? = null,
    onResetAccountGroupOrder: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedGroupFilter by remember { mutableStateOf("All") }
    var showRearrangeAccountsDialog by remember { mutableStateOf(false) }
    var showRearrangeGroupsDialog by remember { mutableStateOf(false) }

    val allGroups = remember(accounts, accountGroupOrder) {
        val actualGroups = accounts.map { it.group.ifBlank { "General" } }.distinct()
        val sorted = actualGroups.sortedWith(Comparator { g1, g2 ->
            val idx1 = accountGroupOrder.indexOfFirst { it.equals(g1, ignoreCase = true) }
            val idx2 = accountGroupOrder.indexOfFirst { it.equals(g2, ignoreCase = true) }
            when {
                idx1 != -1 && idx2 != -1 -> idx1.compareTo(idx2)
                idx1 != -1 -> -1
                idx2 != -1 -> 1
                else -> g1.compareTo(g2)
            }
        })
        listOf("All") + sorted
    }

    val filteredAccounts = remember(accounts, selectedGroupFilter) {
        if (selectedGroupFilter == "All") accounts
        else accounts.filter { it.group.equals(selectedGroupFilter, ignoreCase = true) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Wealth Hero Card
        Card(
            colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
            border = BorderStroke(1.dp, financeColors.heroCardBorder),
            shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(stringResource(R.string.label_total_wealth), fontSize = 12.sp, color = SlateGrey300, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = CurrencyService.formatDisplayAmount(totalAccountWealth, baseCurrency, withSuffixSlashEquals = true),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = PureWhite
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAddAccount,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("accounts_add_account_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.ac_add_account), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = onTransfer,
                        colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = SlateGrey900),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_quick_transfer_button")
                    ) {
                        Icon(Icons.Default.SyncAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = SlateGrey900)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.type_transfer), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = SlateGrey900, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showRearrangeAccountsDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        border = BorderStroke(1.dp, SlateGrey500),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rearrange_accounts_button")
                    ) {
                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.accounts_reorder_btn), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = { showRearrangeGroupsDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        border = BorderStroke(1.dp, SlateGrey500),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rearrange_groups_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.accounts_reorder_groups), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Group Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allGroups.forEach { grp ->
                val isSelected = selectedGroupFilter == grp
                val displayGroup = when {
                    grp == "All" -> stringResource(R.string.entry_group_all)
                    grp == "General" -> stringResource(R.string.label_general)
                    else -> grp
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedGroupFilter = grp },
                    label = {
                        Text(
                            displayGroup,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 150.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colorScheme.surfaceVariant,
                        labelColor = colorScheme.onSurface,
                        selectedContainerColor = ForestGreenPrimary,
                        selectedLabelColor = PureWhite
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filteredAccounts.isEmpty()) {
                item {
                    val emptyGrpLabel = when {
                        selectedGroupFilter == "All" -> stringResource(R.string.entry_group_all)
                        selectedGroupFilter == "General" -> stringResource(R.string.label_general)
                        else -> selectedGroupFilter
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.entry_no_accounts_in_group, emptyGrpLabel), color = colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(filteredAccounts) { acc ->
                    var menuExpanded by remember { mutableStateOf(false) }
                    val accIndex = accounts.indexOfFirst { it.id == acc.id }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = CircleShape,
                                    color = try { Color(android.graphics.Color.parseColor(acc.colorHex)) } catch (_: Exception) { NavyPrimary },
                                    modifier = Modifier.size(12.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            acc.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = acc.group.ifBlank { stringResource(R.string.label_general) },
                                                fontSize = 10.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .widthIn(max = 88.dp)
                                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (accIndex != -1) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "#${accIndex + 1}",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${acc.type} • ${stringResource(R.string.accounts_initial_balance, acc.currency)}: ${String.format(Locale.US, "%,.2f", acc.initialBalance)}",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = if (acc.currentBalance >= 0) colorScheme.onSurface else financeColors.expense
                                )

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_options), tint = colorScheme.onSurfaceVariant)
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.accounts_move_acc_up)) },
                                            onClick = {
                                                menuExpanded = false
                                                onMoveAccount?.invoke(acc.id, true)
                                            },
                                            leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                                            enabled = accIndex > 0
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.accounts_move_acc_down)) },
                                            onClick = {
                                                menuExpanded = false
                                                onMoveAccount?.invoke(acc.id, false)
                                            },
                                            leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                                            enabled = accIndex < accounts.size - 1
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ac_edit_account)) },
                                            onClick = {
                                                menuExpanded = false
                                                onEditAccount(acc)
                                            },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_delete), color = financeColors.expense) },
                                            onClick = {
                                                menuExpanded = false
                                                onDeleteAccount(acc)
                                            },
                                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = financeColors.expense) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rearrange Accounts Dialog
    if (showRearrangeAccountsDialog) {
        AlertDialog(
            onDismissRequest = { showRearrangeAccountsDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.accounts_reorder_btn), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colorScheme.onSurface)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        stringResource(R.string.accounts_reorder_hint),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(accounts) { acc ->
                            val idx = accounts.indexOfFirst { it.id == acc.id }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = ForestGreenPrimary,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("${idx + 1}", fontSize = 11.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                            Text(
                                                acc.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${acc.group} • ${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onMoveAccount?.invoke(acc.id, true) },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.action_move_up),
                                                tint = if (idx > 0) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveAccount?.invoke(acc.id, false) },
                                            enabled = idx < accounts.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.action_move_down),
                                                tint = if (idx < accounts.size - 1) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRearrangeAccountsDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onResetAccountOrder?.invoke() },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary)
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        )
    }

    // Rearrange Groups Dialog
    if (showRearrangeGroupsDialog) {
        val nonAllGroups = remember(allGroups) { allGroups.filter { it != "All" } }
        AlertDialog(
            onDismissRequest = { showRearrangeGroupsDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.accounts_reorder_groups), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colorScheme.onSurface)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        stringResource(R.string.accounts_reorder_hint),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(nonAllGroups) { grpName ->
                            val idx = nonAllGroups.indexOf(grpName)
                            val count = accounts.count { it.group.equals(grpName, ignoreCase = true) }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = NavyPrimary,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("${idx + 1}", fontSize = 11.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                if (grpName == "General") stringResource(R.string.label_general) else grpName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = colorScheme.onSurface
                                            )
                                            Text(stringResource(R.string.backup_acc_count, count), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onMoveAccountGroup?.invoke(grpName, true) },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.action_move_up),
                                                tint = if (idx > 0) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveAccountGroup?.invoke(grpName, false) },
                                            enabled = idx < nonAllGroups.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.action_move_down),
                                                tint = if (idx < nonAllGroups.size - 1) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRearrangeGroupsDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onResetAccountGroupOrder?.invoke() },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary)
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        )
    }
}

// =========================================================================
// 5. ALLOCATION AND STRATEGY FRAMEWORK DETAIL VIEW
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllocationFrameworkDetailView(
    frameworks: List<AllocationStrategyFramework>,
    allocationPlan: IncomeAllocationPlan,
    allocationGroupsWithSubdivisions: List<AllocationGroupWithSubdivisions>,
    baseCurrency: String,
    onSelectFramework: (AllocationStrategyFramework) -> Unit,
    onCreateFramework: () -> Unit,
    onEditFramework: (AllocationStrategyFramework) -> Unit,
    onDeleteFramework: (String) -> Unit,
    onResetFrameworks: () -> Unit,
    onAddAllocationGroup: () -> Unit,
    onAddSubdivision: (Long?) -> Unit,
    onEditGroup: (AllocationGroupEntity) -> Unit,
    onEditSubdivision: (AllocationSubdivisionEntity) -> Unit,
    onDeleteGroup: (AllocationGroupEntity) -> Unit,
    onDeleteSubdivision: (AllocationSubdivisionEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedGroupIds by remember { mutableStateOf(setOf<Long>()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.budget_chip_framework), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.PieChart, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.eval_groups_title), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.AccountTree, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedTab == 0) {
                item {
                    val activeFw = allocationPlan.selectedFramework
                    Card(
                        colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                        border = BorderStroke(1.dp, financeColors.heroCardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onEditFramework(activeFw) }
                            .testTag("active_framework_card")
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(stringResource(R.string.inc_eval_fw_title), color = SlateGrey300, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(activeFw.name, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = ForestGreenPrimary) {
                                        Text(
                                            activeFw.formulaString,
                                            color = PureWhite,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = 100.dp)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.fw_editor_customize_title),
                                        tint = SlateGrey300,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                                val palette = listOf(MintAccent, IncomeBlueDarkSurface, WarningAmber, ExpenseRedDarkSurface, Color(0xFFA78BFA))
                                activeFw.segments.forEachIndexed { i, seg ->
                                    Box(modifier = Modifier.weight(seg.percentage.toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(palette.getOrElse(i) { MintAccent }))
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeFw.segments.forEach { seg ->
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            seg.name,
                                            color = SlateGrey300,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("${seg.percentage.toInt()}%", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.inc_eval_fw_title), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = onCreateFramework,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("create_custom_framework_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.inc_eval_new_custom), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                items(frameworks) { fw ->
                    val isSelected = fw.id == allocationPlan.selectedFramework.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surface,
                        border = BorderStroke(1.dp, if (isSelected) colorScheme.primary else financeColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEditFramework(fw) }
                            .testTag("framework_card_${fw.id}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                    Text(
                                        fw.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        fw.formulaString,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isSelected) {
                                        Button(
                                            onClick = { onSelectFramework(fw) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ForestGreenPrimary,
                                                contentColor = PureWhite
                                            ),
                                            shape = RoundedCornerShape(6.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Text(stringResource(R.string.action_select), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onEditFramework(fw) },
                                        modifier = Modifier.testTag("edit_framework_${fw.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = stringResource(R.string.action_edit),
                                            tint = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (fw.isCustom) {
                                        IconButton(onClick = { onDeleteFramework(fw.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = financeColors.expense, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            if (fw.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    fw.description,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item {
                    TextButton(
                        onClick = onResetFrameworks,
                        colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.budget_reset_defaults_btn), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                // TAB 1: Groups & Subdivisions
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.inc_eval_groups_settings), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = onAddAllocationGroup,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("add_allocation_group_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.eval_groups_add_btn), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                items(allocationGroupsWithSubdivisions) { itemGroup ->
                    val grp = itemGroup.group
                    val subs = itemGroup.subdivisions
                    val isExpanded = expandedGroupIds.contains(grp.id)

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = try { Color(android.graphics.Color.parseColor(grp.colorHex)) } catch (_: Exception) { ForestGreenPrimary },
                                        modifier = Modifier.size(12.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            grp.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${stringResource(R.string.goal_card_target)}: ${grp.targetPercentage}% • ${pluralStringResource(R.plurals.count_items, subs.size, subs.size)}",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onAddSubdivision(grp.id) }) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = stringResource(R.string.action_add), tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onEditGroup(grp) }) {
                                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDeleteGroup(grp) }) {
                                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = financeColors.expense, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        expandedGroupIds = if (isExpanded) expandedGroupIds - grp.id else expandedGroupIds + grp.id
                                    }) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = stringResource(if (isExpanded) R.string.action_collapse else R.string.action_expand),
                                            tint = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = financeColors.cardBorder)
                                Spacer(modifier = Modifier.height(8.dp))

                                if (subs.isEmpty()) {
                                    Text(stringResource(R.string.ac_no_subcategories_yet), fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                                } else {
                                    subs.forEach { sub ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                                            ) {
                                                Box(modifier = Modifier.size(6.dp).background(colorScheme.onSurfaceVariant, CircleShape))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        sub.name,
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 12.5.sp,
                                                        color = colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (sub.percentageOfGroup > 0) "${sub.percentageOfGroup}%" else "$baseCurrency ${String.format(Locale.US, "%,.0f", sub.flatAmount)}",
                                                        fontSize = 10.5.sp,
                                                        color = colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            Row {
                                                IconButton(onClick = { onEditSubdivision(sub) }, modifier = Modifier.size(28.dp)) {
                                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                                }
                                                IconButton(onClick = { onDeleteSubdivision(sub) }, modifier = Modifier.size(28.dp)) {
                                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_delete), tint = financeColors.expense, modifier = Modifier.size(15.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 6. CATEGORIES AND SUB CATEGORIES DETAIL VIEW
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoriesSubcategoriesDetailView(
    customCategories: List<CustomCategoryEntity>,
    onAddCategory: () -> Unit,
    onEditCategory: (CustomCategoryEntity) -> Unit,
    onUpdateCustomCategory: (CustomCategoryEntity) -> Unit = onEditCategory,
    onAddSubcategoryToCustom: (CustomCategoryEntity, String) -> Unit,
    onAddSubcategoryToStandard: (String, String) -> Unit,
    onMoveCategory: ((isExpense: Boolean, categoryName: String, moveUp: Boolean, currentOrder: List<String>) -> List<String>)? = null,
    onMoveSubcategory: ((categoryName: String, subName: String, moveUp: Boolean, currentSubs: List<String>) -> List<String>)? = null,
    onResetCategoryOrder: ((isExpense: Boolean) -> Unit)? = null,
    onResetSubcategoryOrder: ((categoryName: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedCategoryNames by remember { mutableStateOf(setOf<String>()) }
    var newSubcategoryInput by remember { mutableStateOf("") }
    var activeCategoryForNewSub by remember { mutableStateOf<String?>(null) }
    var refreshOrderTrigger by remember { mutableIntStateOf(0) }
    var showRearrangeCategoriesDialog by remember { mutableStateOf(false) }
    var rearrangingSubcategoriesCategory by remember { mutableStateOf<String?>(null) }

    val effectiveExpenseCategories = remember(customCategories, refreshOrderTrigger) {
        val map = linkedMapOf<String, List<String>>()
        val orderedNames = CategoryRegistry.getOrderedExpenseCategories(context)

        orderedNames.forEach { catName ->
            val customOverride = customCategories.firstOrNull { it.name.equals(catName, ignoreCase = true) }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(catName, context)
            if (customOverride != null) {
                val subs = customOverride.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                map[catName] = if (subs.isNotEmpty()) (orderedSubs + subs).distinct() else orderedSubs
            } else {
                map[catName] = orderedSubs
            }
        }
        customCategories.filter { it.type.equals("EXPENSE", ignoreCase = true) && !CategoryRegistry.expenseCategories.containsKey(it.name) }.forEach { customCat ->
            val subs = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(customCat.name, context)
            val merged = (orderedSubs.filter { s -> subs.any { it.equals(s, ignoreCase = true) } } + subs).distinct()
            map[customCat.name] = if (merged.isNotEmpty()) merged else listOf("General")
        }
        map
    }

    val effectiveIncomeCategories = remember(customCategories, refreshOrderTrigger) {
        val map = linkedMapOf<String, List<String>>()
        val orderedNames = CategoryRegistry.getOrderedIncomeCategories(context)

        orderedNames.forEach { catName ->
            val customOverride = customCategories.firstOrNull { it.name.equals(catName, ignoreCase = true) }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(catName, context)
            if (customOverride != null) {
                val subs = customOverride.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                map[catName] = if (subs.isNotEmpty()) (orderedSubs + subs).distinct() else orderedSubs
            } else {
                map[catName] = orderedSubs
            }
        }
        customCategories.filter { it.type.equals("INCOME", ignoreCase = true) && !CategoryRegistry.incomeCategories.containsKey(it.name) }.forEach { customCat ->
            val subs = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(customCat.name, context)
            val merged = (orderedSubs.filter { s -> subs.any { it.equals(s, ignoreCase = true) } } + subs).distinct()
            map[customCat.name] = if (merged.isNotEmpty()) merged else listOf("General")
        }
        map
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.type_expense), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.type_income), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("${stringResource(R.string.label_custom)} (${customCategories.size})", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (selectedTab) {
                            0 -> "${stringResource(R.string.budget_expense_categories)} (${effectiveExpenseCategories.size})"
                            1 -> "${stringResource(R.string.budget_income_categories)} (${effectiveIncomeCategories.size})"
                            else -> "${stringResource(R.string.label_custom)} (${customCategories.size})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selectedTab == 0 || selectedTab == 1) {
                            OutlinedButton(
                                onClick = { showRearrangeCategoriesDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colorScheme.primary),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("rearrange_categories_button")
                            ) {
                                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_reorder), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Button(
                            onClick = onAddCategory,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("add_custom_category_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.eval_groups_add_cat), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (selectedTab == 0 || selectedTab == 1) {
                val catMap = if (selectedTab == 0) effectiveExpenseCategories else effectiveIncomeCategories
                val catList = catMap.entries.toList()
                val isExpense = selectedTab == 0

                items(catList) { (catName, subs) ->
                    val isExpanded = expandedCategoryNames.contains(catName)
                    val catIndex = catList.indexOfFirst { it.key == catName }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        if (selectedTab == 0) Icons.Default.Category else Icons.AutoMirrored.Filled.TrendingUp,
                                        contentDescription = null,
                                        tint = if (selectedTab == 0) financeColors.warning else financeColors.positive,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(catName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colorScheme.onSurface)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = colorScheme.surfaceVariant
                                            ) {
                                                Text("#${catIndex + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                            }
                                        }
                                        Text(pluralStringResource(R.plurals.count_subcategories, subs.size, subs.size), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (catIndex > 0) {
                                                val allNames = catList.map { it.key }
                                                onMoveCategory?.invoke(isExpense, catName, true, allNames)
                                                refreshOrderTrigger++
                                            }
                                        },
                                        enabled = catIndex > 0,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            contentDescription = stringResource(R.string.action_move_up),
                                            tint = if (catIndex > 0) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (catIndex < catList.size - 1) {
                                                val allNames = catList.map { it.key }
                                                onMoveCategory?.invoke(isExpense, catName, false, allNames)
                                                refreshOrderTrigger++
                                            }
                                        },
                                        enabled = catIndex < catList.size - 1,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = stringResource(R.string.action_move_down),
                                            tint = if (catIndex < catList.size - 1) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(onClick = { activeCategoryForNewSub = if (activeCategoryForNewSub == catName) null else catName }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = stringResource(R.string.ac_add_sub), tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            expandedCategoryNames = if (isExpanded) expandedCategoryNames - catName else expandedCategoryNames + catName
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = stringResource(if (isExpanded) R.string.action_collapse else R.string.action_expand),
                                            tint = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (activeCategoryForNewSub == catName) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newSubcategoryInput,
                                        onValueChange = { newSubcategoryInput = it },
                                        placeholder = { Text(stringResource(R.string.entry_sub_name_label), fontSize = 12.sp) },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 56.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Button(
                                        onClick = {
                                            if (newSubcategoryInput.isNotBlank()) {
                                                onAddSubcategoryToStandard(catName, newSubcategoryInput.trim())
                                                newSubcategoryInput = ""
                                                activeCategoryForNewSub = null
                                                refreshOrderTrigger++
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ForestGreenPrimary,
                                            contentColor = PureWhite
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.height(56.dp)
                                    ) {
                                        Text(stringResource(R.string.action_add), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = financeColors.cardBorder)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${stringResource(R.string.label_subcategories)} (${subs.size}):", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                                    TextButton(
                                        onClick = { rearrangingSubcategoriesCategory = catName },
                                        colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("rearrange_subs_${catName}")
                                    ) {
                                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(stringResource(R.string.action_reorder), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    subs.forEachIndexed { subIdx, sub ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.surfaceVariant,
                                            border = BorderStroke(1.dp, financeColors.cardBorder)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text("${subIdx + 1}. ", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant)
                                                Text(sub, fontSize = 11.5.sp, color = colorScheme.onSurface)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 2: Custom Categories
                if (customCategories.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.ac_no_matching_categories), color = colorScheme.onSurfaceVariant, fontSize = 12.5.sp)
                        }
                    }
                } else {
                    items(customCategories) { customCat ->
                        val subList = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surface,
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(customCat.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colorScheme.onSurface)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = if (customCat.type == "EXPENSE") financeColors.expenseContainer else financeColors.incomeContainer
                                            ) {
                                                Text(
                                                    text = stringResource(if (customCat.type == "EXPENSE") R.string.type_expense else R.string.type_income),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (customCat.type == "EXPENSE") financeColors.expense else financeColors.income,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(pluralStringResource(R.plurals.count_subcategories, subList.size, subList.size), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (subList.size > 1) {
                                            TextButton(
                                                onClick = { rearrangingSubcategoriesCategory = customCat.name },
                                                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(stringResource(R.string.action_reorder), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        IconButton(onClick = { onEditCategory(customCat) }) {
                                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (subList.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        subList.forEachIndexed { sIdx, sub ->
                                            Surface(shape = RoundedCornerShape(6.dp), color = colorScheme.surfaceVariant) {
                                                Text("${sIdx + 1}. $sub", fontSize = 11.sp, color = colorScheme.onSurface, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rearrange Categories Dialog
    if (showRearrangeCategoriesDialog) {
        val isExpense = selectedTab == 0
        val currentCategories = if (isExpense) effectiveExpenseCategories.keys.toList() else effectiveIncomeCategories.keys.toList()

        AlertDialog(
            onDismissRequest = { showRearrangeCategoriesDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.action_reorder)}: ${stringResource(if (isExpense) R.string.budget_expense_categories else R.string.budget_income_categories)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        stringResource(R.string.ac_reorder_tip),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(currentCategories) { catName ->
                            val idx = currentCategories.indexOf(catName)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = ForestGreenPrimary,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("${idx + 1}", fontSize = 11.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(catName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                onMoveCategory?.invoke(isExpense, catName, true, currentCategories)
                                                refreshOrderTrigger++
                                            },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.action_move_up),
                                                tint = if (idx > 0) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                onMoveCategory?.invoke(isExpense, catName, false, currentCategories)
                                                refreshOrderTrigger++
                                            },
                                            enabled = idx < currentCategories.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.action_move_down),
                                                tint = if (idx < currentCategories.size - 1) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRearrangeCategoriesDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetCategoryOrder?.invoke(isExpense)
                        refreshOrderTrigger++
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary)
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        )
    }

    // Rearrange Subcategories Dialog
    rearrangingSubcategoriesCategory?.let { targetCat ->
        val currentSubs = (effectiveExpenseCategories[targetCat]
            ?: effectiveIncomeCategories[targetCat]
            ?: customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }?.subcategoriesCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: CategoryRegistry.getDefaultSubcategories(targetCat))

        AlertDialog(
            onDismissRequest = { rearrangingSubcategoriesCategory = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${stringResource(R.string.action_reorder)}: $targetCat", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        stringResource(R.string.ac_reorder_tip),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(currentSubs) { subName ->
                            val sIdx = currentSubs.indexOf(subName)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = NavyPrimary,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("${sIdx + 1}", fontSize = 11.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(subName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                val customCat = customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }
                                                val updatedSubs = onMoveSubcategory?.invoke(targetCat, subName, true, currentSubs) ?: currentSubs
                                                if (customCat != null) {
                                                    onUpdateCustomCategory(customCat.copy(subcategoriesCsv = updatedSubs.joinToString(", ")))
                                                }
                                                refreshOrderTrigger++
                                            },
                                            enabled = sIdx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.action_move_up),
                                                tint = if (sIdx > 0) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val customCat = customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }
                                                val updatedSubs = onMoveSubcategory?.invoke(targetCat, subName, false, currentSubs) ?: currentSubs
                                                if (customCat != null) {
                                                    onUpdateCustomCategory(customCat.copy(subcategoriesCsv = updatedSubs.joinToString(", ")))
                                                }
                                                refreshOrderTrigger++
                                            },
                                            enabled = sIdx < currentSubs.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.action_move_down),
                                                tint = if (sIdx < currentSubs.size - 1) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { rearrangingSubcategoriesCategory = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetSubcategoryOrder?.invoke(targetCat)
                        refreshOrderTrigger++
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary)
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        )
    }
}

// =========================================================================
// 7. TRANSFER RATES GUIDE & AI DETAIL VIEW
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferRatesGuideAiDetailView(
    transferRateGuides: List<TransferRateGuideEntity>,
    tariffSchedules: List<TariffSchedule>,
    tariffFeeSettings: TariffFeeSettings = TariffFeeSettings(),
    onUpdateTariffFeeSettings: (TariffFeeSettings.() -> TariffFeeSettings) -> Unit = {},
    currencySymbol: String,
    baseCurrency: String,
    onAddGuide: () -> Unit,
    onEditGuide: (TransferRateGuideEntity) -> Unit,
    onDeleteGuide: (TransferRateGuideEntity) -> Unit,
    onSaveTariffTier: (scheduleId: String, tier: TariffTier) -> Unit,
    onDeleteTariffTier: (scheduleId: String, tierId: String) -> Unit,
    onResetTariffSchedules: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var calcTransferAmount by remember { mutableStateOf("50000") }
    var selectedGuideForCalc by remember { mutableStateOf(transferRateGuides.firstOrNull()?.id ?: 0L) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.setting_tariffs_title), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.label_fees), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedTab == 0) {
                item {
                    OfficialTransferTariffsSection(
                        schedules = tariffSchedules,
                        tariffFeeSettings = tariffFeeSettings,
                        onUpdateFeeSettings = onUpdateTariffFeeSettings,
                        currencySymbol = currencySymbol,
                        baseCurrency = baseCurrency,
                        onSaveTier = onSaveTariffTier,
                        onDeleteTier = onDeleteTariffTier,
                        onResetDefaults = onResetTariffSchedules
                    )
                }

                item {
                    HorizontalDivider(color = financeColors.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.label_custom)} • ${stringResource(R.string.label_transaction_fees)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Button(
                            onClick = onAddGuide,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("add_rate_guide_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_add), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (transferRateGuides.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.entry_no_tariff_found), color = colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(transferRateGuides) { guide ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = colorScheme.primary.copy(alpha = 0.15f),
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.NetworkCell, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(guide.title, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = colorScheme.onSurface)
                                            Text(
                                                text = if (guide.percentageRate > 0) "${guide.percentageRate}%" else stringResource(R.string.label_fee_amount, "$currencySymbol${String.format(Locale.US, "%,.0f", guide.defaultFee)}"),
                                                fontSize = 11.5.sp,
                                                color = colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Row {
                                        IconButton(onClick = { onEditGuide(guide) }) {
                                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteGuide(guide) }) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = financeColors.expense, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (guide.aiSummary.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = colorScheme.primaryContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp)) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(guide.aiSummary, fontSize = 11.5.sp, color = colorScheme.onPrimaryContainer, lineHeight = 16.sp)
                                        }
                                    }
                                }

                                if (guide.rawContent.isNotBlank()) {
                                    Text(guide.rawContent, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 1: Fee Calculator
                item {
                    OfficialFeeCalculatorCard(
                        schedules = tariffSchedules,
                        currencySymbol = currencySymbol,
                        baseCurrency = baseCurrency
                    )
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(stringResource(R.string.label_transaction_fees), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)

                            OutlinedTextField(
                                value = calcTransferAmount,
                                onValueChange = { calcTransferAmount = it },
                                label = { Text(stringResource(R.string.tariff_transfer_amt, baseCurrency)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            if (transferRateGuides.isNotEmpty()) {
                                Text("${stringResource(R.string.action_select)}:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    transferRateGuides.forEach { g ->
                                        FilterChip(
                                            selected = selectedGuideForCalc == g.id,
                                            onClick = { selectedGuideForCalc = g.id },
                                            label = { Text(g.title, fontSize = 11.5.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = colorScheme.surfaceVariant,
                                                labelColor = colorScheme.onSurface,
                                                selectedContainerColor = ForestGreenPrimary,
                                                selectedLabelColor = PureWhite
                                            )
                                        )
                                    }
                                }

                                val activeG = transferRateGuides.find { it.id == selectedGuideForCalc } ?: transferRateGuides.first()
                                val amt = calcTransferAmount.replace(",", "").trim().toDoubleOrNull() ?: 0.0
                                val fee = if (activeG.percentageRate > 0) amt * (activeG.percentageRate / 100.0) else activeG.defaultFee
                                val totalRequired = amt + fee

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            stringResource(R.string.label_fee_amount, "$currencySymbol${String.format(Locale.US, "%,.2f", fee)}"),
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onPrimaryContainer,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            stringResource(R.string.tariff_total_debit, "$currencySymbol${String.format(Locale.US, "%,.2f", totalRequired)}"),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = colorScheme.onPrimaryContainer,
                                            fontSize = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
