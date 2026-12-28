package com.example.ui.screens.settings

import android.accounts.AccountManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.*
import com.example.domain.*
import com.example.ui.AllocationGroupWithSubdivisions
import com.example.ui.DashboardPreferences
import com.example.ui.FinanceViewModel
import com.example.ui.IncomeAllocationPlan
import com.example.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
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
    var selectedTab by remember { mutableIntStateOf(0) }
    var calcAmountInput by remember { mutableStateOf("100000") }
    var calcSourceCurrency by remember { mutableStateOf(if (baseCurrency == "TZS") "USD" else "TZS") }

    Column(modifier = modifier.fillMaxSize().background(SlateGrey50)) {
        // Design Tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Currency Selection", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.Paid, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Live Converter Calculator", fontWeight = FontWeight.Bold) },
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
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Active Base Currency", color = PureWhite.copy(alpha = 0.8f), fontSize = 12.sp)
                                Text(
                                    text = if (baseCurrency == "TZS") "TZS (Tanzanian Shilling)" else baseCurrency,
                                    color = PureWhite,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                                Text("Symbol: $currencySymbol", color = EmeraldGreenLight, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                        text = "Global calculations, dashboard summaries, budget metrics, and pie chart breakdowns are automatically calculated in your selected base currency.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey700
                    )
                }

                // Currency Grid/List
                items(currencyList) { curr ->
                    val isSelected = baseCurrency == curr
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectCurrency(curr) }
                            .testTag("currency_option_$curr"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) PaleGreenContainer else PureWhite,
                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ForestGreenPrimary else SlateGrey200)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) ForestGreenPrimary else SlateGrey100,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = CurrencyService.getSymbol(curr),
                                            color = if (isSelected) PureWhite else SlateGrey800,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (curr == "TZS") "TZS (Tanzanian Shilling - TSh)" else curr,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isSelected) DarkGreenContainer else SlateGrey900
                                    )
                                    Text(
                                        text = "1 USD ≈ ${CurrencyService.formatDisplayAmount(CurrencyService.convert(1.0, "USD", curr), curr)}",
                                        fontSize = 11.sp,
                                        color = SlateGrey600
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
                                        Icon(Icons.Default.Check, contentDescription = "Selected", tint = PureWhite, modifier = Modifier.size(14.dp))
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
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SlateGrey200),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Real-Time Exchange Rate Calculator", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = SlateGrey900)
                            Text("Convert any foreign currency into your active base currency ($baseCurrency) using calibrated market exchange rates.", fontSize = 12.sp, color = SlateGrey600)

                            OutlinedTextField(
                                value = calcAmountInput,
                                onValueChange = { calcAmountInput = it },
                                label = { Text("Amount to convert") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            Text("Select Source Currency:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                currencyList.forEach { curr ->
                                    FilterChip(
                                        selected = calcSourceCurrency == curr,
                                        onClick = { calcSourceCurrency = curr },
                                        label = { Text(curr, fontSize = 11.5.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ForestGreenPrimary,
                                            selectedLabelColor = PureWhite
                                        )
                                    )
                                }
                            }

                            val inputNum = calcAmountInput.toDoubleOrNull() ?: 0.0
                            val converted = CurrencyService.convert(inputNum, calcSourceCurrency, baseCurrency)

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PaleGreenContainer,
                                border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Converted Equivalent in $baseCurrency:", fontSize = 11.5.sp, color = DarkGreenContainer)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = CurrencyService.formatDisplayAmount(converted, baseCurrency, withSuffixSlashEquals = true),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 20.sp,
                                        color = DarkGreenContainer
                                    )
                                    Text(
                                        text = "Rate: 1 $calcSourceCurrency = ${CurrencyService.formatDisplayAmount(CurrencyService.convert(1.0, calcSourceCurrency, baseCurrency), baseCurrency)}",
                                        fontSize = 11.sp,
                                        color = SlateGrey700,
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

    Column(modifier = modifier.fillMaxSize().background(SlateGrey50)) {
        // Wealth Hero Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey900),
            shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("Total Net Worth In Accounts", fontSize = 12.sp, color = SlateGrey300, fontWeight = FontWeight.Medium)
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
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("accounts_add_account_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Account", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onTransfer,
                        colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = SlateGrey900),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("settings_quick_transfer_button")
                    ) {
                        Icon(Icons.Default.SyncAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = SlateGrey900)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Transfer", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = SlateGrey900)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Rearrange Actions Row
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showRearrangeAccountsDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        border = BorderStroke(1.dp, SlateGrey600),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("rearrange_accounts_button")
                    ) {
                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rearrange Accounts", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = PureWhite)
                    }

                    OutlinedButton(
                        onClick = { showRearrangeGroupsDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        border = BorderStroke(1.dp, SlateGrey600),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("rearrange_groups_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rearrange Groups", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = PureWhite)
                    }
                }
            }
        }

        // Group Filter Chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allGroups.forEach { grp ->
                val isSelected = selectedGroupFilter == grp
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedGroupFilter = grp },
                    label = { Text(grp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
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
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No accounts found in this group.", color = SlateGrey600)
                    }
                }
            } else {
                items(filteredAccounts) { acc ->
                    var menuExpanded by remember { mutableStateOf(false) }
                    val accIndex = accounts.indexOfFirst { it.id == acc.id }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PureWhite,
                        border = BorderStroke(1.dp, SlateGrey200),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = CircleShape,
                                    color = try { Color(android.graphics.Color.parseColor(acc.colorHex)) } catch (e: Exception) { NavyPrimary },
                                    modifier = Modifier.size(12.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(acc.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = SlateGrey100
                                        ) {
                                            Text(acc.group.ifBlank { "General" }, fontSize = 10.sp, color = SlateGrey700, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                                        }
                                        if (accIndex != -1) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = PaleGreenContainer.copy(alpha = 0.5f)
                                            ) {
                                                Text("#${accIndex + 1}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = DarkGreenContainer, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${acc.type} • Initial: ${acc.currency} ${String.format(Locale.US, "%,.2f", acc.initialBalance)}",
                                        fontSize = 11.sp,
                                        color = SlateGrey600
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = if (acc.currentBalance >= 0) SlateGrey900 else ExpenseRed
                                )

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = SlateGrey600)
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Move Up in Order") },
                                            onClick = {
                                                menuExpanded = false
                                                onMoveAccount?.invoke(acc.id, true)
                                            },
                                            leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                                            enabled = accIndex > 0
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Move Down in Order") },
                                            onClick = {
                                                menuExpanded = false
                                                onMoveAccount?.invoke(acc.id, false)
                                            },
                                            leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                                            enabled = accIndex < accounts.size - 1
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Edit / Rename") },
                                            onClick = {
                                                menuExpanded = false
                                                onEditAccount(acc)
                                            },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete Account", color = ExpenseRed) },
                                            onClick = {
                                                menuExpanded = false
                                                onDeleteAccount(acc)
                                            },
                                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = ExpenseRed) }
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
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = ForestGreenPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rearrange Accounts", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        "Reorder accounts according to your needs. Use the arrows to move accounts up or down.",
                        fontSize = 12.sp,
                        color = SlateGrey600,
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
                                color = SlateGrey100,
                                border = BorderStroke(1.dp, SlateGrey200),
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
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SlateGrey900)
                                            Text("${acc.group} • ${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}", fontSize = 11.sp, color = SlateGrey600)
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
                                                contentDescription = "Move Up",
                                                tint = if (idx > 0) ForestGreenPrimary else SlateGrey300
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveAccount?.invoke(acc.id, false) },
                                            enabled = idx < accounts.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Move Down",
                                                tint = if (idx < accounts.size - 1) ForestGreenPrimary else SlateGrey300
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetAccountOrder?.invoke()
                    }
                ) {
                    Text("Reset Default", color = SlateGrey600)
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
                    Icon(Icons.Default.Tune, contentDescription = null, tint = ForestGreenPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rearrange Account Groups", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        "Reorder account categories/groups (e.g. Banks, Mobile Money, Cash) according to your needs.",
                        fontSize = 12.sp,
                        color = SlateGrey600,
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
                                color = SlateGrey100,
                                border = BorderStroke(1.dp, SlateGrey200),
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
                                            Text(grpName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SlateGrey900)
                                            Text("$count ${if (count == 1) "account" else "accounts"}", fontSize = 11.sp, color = SlateGrey600)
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
                                                contentDescription = "Move Up",
                                                tint = if (idx > 0) ForestGreenPrimary else SlateGrey300
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveAccountGroup?.invoke(grpName, false) },
                                            enabled = idx < nonAllGroups.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Move Down",
                                                tint = if (idx < nonAllGroups.size - 1) ForestGreenPrimary else SlateGrey300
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetAccountGroupOrder?.invoke()
                    }
                ) {
                    Text("Reset Default", color = SlateGrey600)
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
    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedGroupIds by remember { mutableStateOf(setOf<Long>()) }

    Column(modifier = modifier.fillMaxSize().background(SlateGrey50)) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Framework Rules", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.PieChart, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Structure & Subdivisions", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.AccountTree, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedTab == 0) {
                // Active Framework Hero
                item {
                    val activeFw = allocationPlan.selectedFramework
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SlateGrey900),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Active Strategy Framework", color = SlateGrey300, fontSize = 11.5.sp)
                                    Text(activeFw.name, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Surface(shape = RoundedCornerShape(6.dp), color = ForestGreenPrimary) {
                                    Text(activeFw.formulaString, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Segment Bars
                            Row(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                                val palette = listOf(ForestGreenPrimary, NavyPrimary, WarningAmber, ExpenseRed, Color(0xFF8B5CF6))
                                activeFw.segments.forEachIndexed { i, seg ->
                                    Box(modifier = Modifier.weight(seg.percentage.toFloat()).fillMaxHeight().background(palette.getOrElse(i) { ForestGreenPrimary }))
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                activeFw.segments.forEach { seg ->
                                    Column {
                                        Text(seg.name, color = SlateGrey300, fontSize = 10.sp)
                                        Text("${seg.percentage.toInt()}%", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
                        Text("AVAILABLE FRAMEWORKS", style = MaterialTheme.typography.labelSmall, color = SlateGrey600, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = onCreateFramework,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("create_custom_framework_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New Framework", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                items(frameworks) { fw ->
                    val isSelected = fw.id == allocationPlan.selectedFramework.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) PaleGreenContainer else PureWhite,
                        border = BorderStroke(1.dp, if (isSelected) ForestGreenPrimary else SlateGrey200),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Column {
                                        Text(fw.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                        Text(fw.formulaString, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = ForestGreenPrimary)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isSelected) {
                                        Button(
                                            onClick = { onSelectFramework(fw) },
                                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                                            shape = RoundedCornerShape(6.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Text("Select", fontSize = 11.5.sp)
                                        }
                                    }
                                    if (fw.isCustom) {
                                        IconButton(onClick = { onEditFramework(fw) }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = SlateGrey600, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteFramework(fw.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ExpenseRed, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            if (fw.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(fw.description, fontSize = 11.sp, color = SlateGrey600)
                            }
                        }
                    }
                }

                item {
                    TextButton(
                        onClick = onResetFrameworks,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = SlateGrey600)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset Strategy Frameworks to Default", color = SlateGrey600, fontSize = 12.sp)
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
                        Text("HIERARCHICAL ALLOCATION GROUPS", style = MaterialTheme.typography.labelSmall, color = SlateGrey600, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = onAddAllocationGroup,
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("add_allocation_group_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Group", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                items(allocationGroupsWithSubdivisions) { itemGroup ->
                    val grp = itemGroup.group
                    val subs = itemGroup.subdivisions
                    val isExpanded = expandedGroupIds.contains(grp.id)

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PureWhite,
                        border = BorderStroke(1.dp, SlateGrey200),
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
                                        color = try { Color(android.graphics.Color.parseColor(grp.colorHex)) } catch (e: Exception) { ForestGreenPrimary },
                                        modifier = Modifier.size(12.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(grp.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                        Text("Target: ${grp.targetPercentage}% • ${subs.size} Subdivisions", fontSize = 11.sp, color = SlateGrey600)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onAddSubdivision(grp.id) }) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Add Sub", tint = ForestGreenPrimary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onEditGroup(grp) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = SlateGrey600, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDeleteGroup(grp) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ExpenseRed, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        expandedGroupIds = if (isExpanded) expandedGroupIds - grp.id else expandedGroupIds + grp.id
                                    }) {
                                        Icon(if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                                    }
                                }
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = SlateGrey100)
                                Spacer(modifier = Modifier.height(8.dp))

                                if (subs.isEmpty()) {
                                    Text("No subdivisions yet. Tap '+' above to add one.", fontSize = 11.5.sp, color = SlateGrey500)
                                } else {
                                    subs.forEach { sub ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(modifier = Modifier.size(6.dp).background(SlateGrey400, CircleShape))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(sub.name, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = SlateGrey800)
                                                    Text(
                                                        text = if (sub.percentageOfGroup > 0) "${sub.percentageOfGroup}% of group" else "Flat: ${String.format(Locale.US, "%,.0f", sub.flatAmount)}",
                                                        fontSize = 10.5.sp,
                                                        color = SlateGrey600
                                                    )
                                                }
                                            }

                                            Row {
                                                IconButton(onClick = { onEditSubdivision(sub) }, modifier = Modifier.size(24.dp)) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = SlateGrey500, modifier = Modifier.size(14.dp))
                                                }
                                                IconButton(onClick = { onDeleteSubdivision(sub) }, modifier = Modifier.size(24.dp)) {
                                                    Icon(Icons.Default.Close, contentDescription = "Delete", tint = ExpenseRed, modifier = Modifier.size(14.dp))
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
    onAddSubcategoryToCustom: (CustomCategoryEntity, String) -> Unit,
    onAddSubcategoryToStandard: (String, String) -> Unit,
    onMoveCategory: ((isExpense: Boolean, categoryName: String, moveUp: Boolean, currentOrder: List<String>) -> List<String>)? = null,
    onMoveSubcategory: ((categoryName: String, subName: String, moveUp: Boolean, currentSubs: List<String>) -> List<String>)? = null,
    onResetCategoryOrder: ((isExpense: Boolean) -> Unit)? = null,
    onResetSubcategoryOrder: ((categoryName: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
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
        
        // Populate standard categories in customized order
        orderedNames.forEach { catName ->
            val defaultSubs = CategoryRegistry.getDefaultSubcategories(catName)
            val customOverride = customCategories.firstOrNull { it.name.equals(catName, ignoreCase = true) }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(catName, context)
            if (customOverride != null) {
                val subs = customOverride.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                map[catName] = if (subs.isNotEmpty()) (orderedSubs + subs).distinct() else orderedSubs
            } else {
                map[catName] = orderedSubs
            }
        }
        // Also include any user-created custom categories of type EXPENSE
        customCategories.filter { it.type.equals("EXPENSE", ignoreCase = true) && !CategoryRegistry.expenseCategories.containsKey(it.name) }.forEach { customCat ->
            val subs = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val orderedSubs = CategoryRegistry.getOrderedSubcategories(customCat.name, context)
            map[customCat.name] = if (orderedSubs.isNotEmpty() && orderedSubs != listOf("General")) orderedSubs else if (subs.isNotEmpty()) subs else listOf("General")
        }
        map
    }

    val effectiveIncomeCategories = remember(customCategories, refreshOrderTrigger) {
        val map = linkedMapOf<String, List<String>>()
        val orderedNames = CategoryRegistry.getOrderedIncomeCategories(context)
        
        orderedNames.forEach { catName ->
            val defaultSubs = CategoryRegistry.getDefaultSubcategories(catName)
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
            map[customCat.name] = if (orderedSubs.isNotEmpty() && orderedSubs != listOf("General")) orderedSubs else if (subs.isNotEmpty()) subs else listOf("General")
        }
        map
    }

    Column(modifier = modifier.fillMaxSize().background(SlateGrey50)) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Expense Categories", fontWeight = FontWeight.Bold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Income Categories", fontWeight = FontWeight.Bold) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Custom (${customCategories.size})", fontWeight = FontWeight.Bold) }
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
                            0 -> "EXPENSE CATEGORIES (${effectiveExpenseCategories.size})"
                            1 -> "INCOME CATEGORIES (${effectiveIncomeCategories.size})"
                            else -> "CUSTOM USER CATEGORIES (${customCategories.size})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateGrey600,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selectedTab == 0 || selectedTab == 1) {
                            OutlinedButton(
                                onClick = { showRearrangeCategoriesDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("rearrange_categories_button")
                            ) {
                                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreenPrimary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Rearrange", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ForestGreenPrimary)
                            }
                        }

                        Button(
                            onClick = onAddCategory,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("add_custom_category_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Category", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                        color = PureWhite,
                        border = BorderStroke(1.dp, SlateGrey200),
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
                                        if (selectedTab == 0) Icons.Default.Category else Icons.Default.TrendingUp,
                                        contentDescription = null,
                                        tint = if (selectedTab == 0) WarningAmber else ForestGreenPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(catName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = SlateGrey100
                                            ) {
                                                Text("#${catIndex + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SlateGrey700, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                            }
                                        }
                                        Text("${subs.size} subcategories", fontSize = 11.sp, color = SlateGrey600)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Move Up / Move Down buttons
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
                                            contentDescription = "Move Category Up",
                                            tint = if (catIndex > 0) ForestGreenPrimary else SlateGrey300,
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
                                            contentDescription = "Move Category Down",
                                            tint = if (catIndex < catList.size - 1) ForestGreenPrimary else SlateGrey300,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(onClick = { activeCategoryForNewSub = catName }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Add Sub", tint = ForestGreenPrimary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            expandedCategoryNames = if (isExpanded) expandedCategoryNames - catName else expandedCategoryNames + catName
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                                    }
                                }
                            }

                            if (activeCategoryForNewSub == catName) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newSubcategoryInput,
                                        onValueChange = { newSubcategoryInput = it },
                                        placeholder = { Text("New subcategory name...", fontSize = 11.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = RoundedCornerShape(6.dp)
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
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                                        modifier = Modifier.height(44.dp)
                                    ) {
                                        Text("Add", fontSize = 11.5.sp)
                                    }
                                }
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = SlateGrey100)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Subcategories (${subs.size}):", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                                    TextButton(
                                        onClick = { rearrangingSubcategoriesCategory = catName },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("rearrange_subs_${catName}")
                                    ) {
                                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreenPrimary)
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Rearrange Order", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreenPrimary)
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
                                            color = SlateGrey100,
                                            border = BorderStroke(1.dp, SlateGrey200)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text("${subIdx + 1}. ", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SlateGrey500)
                                                Text(sub, fontSize = 11.5.sp, color = SlateGrey800)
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
                            Text("No custom categories added yet. Tap 'Add Category' above.", color = SlateGrey600, fontSize = 12.5.sp)
                        }
                    }
                } else {
                    items(customCategories) { customCat ->
                        val subList = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PureWhite,
                            border = BorderStroke(1.dp, SlateGrey200),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(customCat.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = if (customCat.type == "EXPENSE") PaleGreenContainer else NavyPrimary.copy(alpha = 0.15f)
                                            ) {
                                                Text(customCat.type, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (customCat.type == "EXPENSE") DarkGreenContainer else NavyPrimary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                                            }
                                        }
                                        Text("${subList.size} subcategories", fontSize = 11.sp, color = SlateGrey600)
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (subList.size > 1) {
                                            TextButton(
                                                onClick = { rearrangingSubcategoriesCategory = customCat.name },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreenPrimary)
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text("Order", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreenPrimary)
                                            }
                                        }
                                        IconButton(onClick = { onEditCategory(customCat) }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = SlateGrey600, modifier = Modifier.size(18.dp))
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
                                            Surface(shape = RoundedCornerShape(6.dp), color = SlateGrey100) {
                                                Text("${sIdx + 1}. $sub", fontSize = 11.sp, color = SlateGrey800, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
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
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = ForestGreenPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rearrange ${if (isExpense) "Expense" else "Income"} Categories", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        "Reorder categories according to your needs. This sequence will be reflected across your reports, analytics, and entry pickers.",
                        fontSize = 12.sp,
                        color = SlateGrey600,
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
                                color = SlateGrey100,
                                border = BorderStroke(1.dp, SlateGrey200),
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
                                        Text(catName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SlateGrey900)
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
                                                contentDescription = "Move Up",
                                                tint = if (idx > 0) ForestGreenPrimary else SlateGrey300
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
                                                contentDescription = "Move Down",
                                                tint = if (idx < currentCategories.size - 1) ForestGreenPrimary else SlateGrey300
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetCategoryOrder?.invoke(isExpense)
                        refreshOrderTrigger++
                    }
                ) {
                    Text("Reset Default", color = SlateGrey600)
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
                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = ForestGreenPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rearrange Subcategories: $targetCat", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Text(
                        "Reorder subcategories for '$targetCat' according to your preference.",
                        fontSize = 12.sp,
                        color = SlateGrey600,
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
                                color = SlateGrey100,
                                border = BorderStroke(1.dp, SlateGrey200),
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
                                        Text(subName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SlateGrey900)
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                val customCat = customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }
                                                val updatedSubs = onMoveSubcategory?.invoke(targetCat, subName, true, currentSubs) ?: currentSubs
                                                if (customCat != null) {
                                                    onEditCategory(customCat.copy(subcategoriesCsv = updatedSubs.joinToString(", ")))
                                                }
                                                refreshOrderTrigger++
                                            },
                                            enabled = sIdx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = "Move Up",
                                                tint = if (sIdx > 0) ForestGreenPrimary else SlateGrey300
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val customCat = customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }
                                                val updatedSubs = onMoveSubcategory?.invoke(targetCat, subName, false, currentSubs) ?: currentSubs
                                                if (customCat != null) {
                                                    onEditCategory(customCat.copy(subcategoriesCsv = updatedSubs.joinToString(", ")))
                                                }
                                                refreshOrderTrigger++
                                            },
                                            enabled = sIdx < currentSubs.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Move Down",
                                                tint = if (sIdx < currentSubs.size - 1) ForestGreenPrimary else SlateGrey300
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetSubcategoryOrder?.invoke(targetCat)
                        refreshOrderTrigger++
                    }
                ) {
                    Text("Reset Default", color = SlateGrey600)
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
    currencySymbol: String,
    baseCurrency: String,
    onAddGuide: () -> Unit,
    onEditGuide: (TransferRateGuideEntity) -> Unit,
    onDeleteGuide: (TransferRateGuideEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var calcTransferAmount by remember { mutableStateOf("50000") }
    var selectedGuideForCalc by remember { mutableStateOf(transferRateGuides.firstOrNull()?.id ?: 0L) }

    Column(modifier = modifier.fillMaxSize().background(SlateGrey50)) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Tariff Guides & AI", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Fee Calculator", fontWeight = FontWeight.Bold) },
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("MOBILE MONEY & BANK TARIFF GUIDES", style = MaterialTheme.typography.labelSmall, color = SlateGrey600, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = onAddGuide,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("add_rate_guide_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Guide", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (transferRateGuides.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No transfer rate guides added yet.", color = SlateGrey600)
                        }
                    }
                } else {
                    items(transferRateGuides) { guide ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = PureWhite),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SlateGrey200),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = CircleShape,
                                            color = ForestGreenPrimary.copy(alpha = 0.15f),
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.NetworkCell, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(guide.title, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = SlateGrey900)
                                            Text(
                                                text = if (guide.percentageRate > 0) "${guide.percentageRate}% transaction rate" else "Default fee: $currencySymbol${String.format(Locale.US, "%,.0f", guide.defaultFee)}",
                                                fontSize = 11.5.sp,
                                                color = ForestGreenPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Row {
                                        IconButton(onClick = { onEditGuide(guide) }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = SlateGrey600, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteGuide(guide) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ExpenseRed, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (guide.aiSummary.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = PaleGreenContainer.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp)) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(guide.aiSummary, fontSize = 11.5.sp, color = DarkGreenContainer, lineHeight = 16.sp)
                                        }
                                    }
                                }

                                if (guide.rawContent.isNotBlank()) {
                                    Text(guide.rawContent, fontSize = 11.sp, color = SlateGrey600, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 1: Fee Calculator
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SlateGrey200),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Transaction Fee Estimator", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = SlateGrey900)

                            OutlinedTextField(
                                value = calcTransferAmount,
                                onValueChange = { calcTransferAmount = it },
                                label = { Text("Transfer Amount ($baseCurrency)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            if (transferRateGuides.isNotEmpty()) {
                                Text("Select Provider Guide:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    transferRateGuides.forEach { g ->
                                        FilterChip(
                                            selected = selectedGuideForCalc == g.id,
                                            onClick = { selectedGuideForCalc = g.id },
                                            label = { Text(g.title, fontSize = 11.5.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ForestGreenPrimary,
                                                selectedLabelColor = PureWhite
                                            )
                                        )
                                    }
                                }

                                val activeG = transferRateGuides.find { it.id == selectedGuideForCalc } ?: transferRateGuides.first()
                                val amt = calcTransferAmount.toDoubleOrNull() ?: 0.0
                                val fee = if (activeG.percentageRate > 0) amt * (activeG.percentageRate / 100.0) else activeG.defaultFee
                                val totalRequired = amt + fee

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = PaleGreenContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Estimated Fee: $currencySymbol${String.format(Locale.US, "%,.2f", fee)}", fontWeight = FontWeight.Bold, color = DarkGreenContainer, fontSize = 14.sp)
                                        Text("Total Account Debit: $currencySymbol${String.format(Locale.US, "%,.2f", totalRequired)}", fontWeight = FontWeight.ExtraBold, color = DarkGreenContainer, fontSize = 16.sp)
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
