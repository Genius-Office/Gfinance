package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import java.util.Locale

private fun formatAccountCurrencyAmount(amount: Double, currency: String): String {
    return if (CurrencyService.isTshCurrency(currency)) {
        CurrencyService.formatDisplayAmount(amount, currency, withSuffixSlashEquals = true)
    } else {
        val sign = if (amount < 0) "-" else ""
        val sym = CurrencyService.getSymbol(currency)
        "$sign$sym${CurrencyService.formatDisplayAmount(kotlin.math.abs(amount), currency, withSuffixSlashEquals = false)}"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AccountsTabContent(
    viewModel: FinanceViewModel,
    onSelectAccount: (AccountEntity) -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsState()
    val accountGroupOrder by viewModel.accountGroupOrder.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()

    var showHiddenAccounts by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var accountToManage by remember { mutableStateOf<AccountEntity?>(null) }
    var isReorderMode by remember { mutableStateOf(false) }

    // Wealth calculation (Assets, Liabilities, Total)
    // Assets: Accounts contributing to assets with non-credit, non-negative balance
    // Liabilities: Credit accounts or negative balances
    val wealthAccounts = remember(accounts) {
        accounts.filter { !it.isExcludedFromWealth }
    }

    val totalAssets = remember(wealthAccounts, baseCurrency) {
        wealthAccounts.filter { it.type != "CREDIT" && !it.group.equals("Liabilities", ignoreCase = true) && it.currentBalance >= 0 }
            .sumOf { CurrencyService.convert(it.currentBalance, it.currency, baseCurrency) }
    }

    val totalLiabilities = remember(wealthAccounts, baseCurrency) {
        wealthAccounts.filter { it.type == "CREDIT" || it.group.equals("Liabilities", ignoreCase = true) || it.currentBalance < 0 }
            .sumOf { Math.abs(CurrencyService.convert(it.currentBalance, it.currency, baseCurrency)) }
    }

    val totalWealth = totalAssets - totalLiabilities

    // Accounts display filter: hide hidden accounts unless toggled
    val displayAccounts = remember(accounts, showHiddenAccounts) {
        accounts.filter { acc ->
            showHiddenAccounts || !acc.isHidden
        }
    }

    // Group accounts by their group, preserving user custom group order
    val groupedAccounts = remember(displayAccounts, accountGroupOrder) {
        val rawGroups = displayAccounts.groupBy { it.group.ifBlank { "Other Accounts" } }
        rawGroups.toList().sortedWith(Comparator { g1, g2 ->
            val idx1 = accountGroupOrder.indexOfFirst { it.equals(g1.first, ignoreCase = true) }
            val idx2 = accountGroupOrder.indexOfFirst { it.equals(g2.first, ignoreCase = true) }
            when {
                idx1 != -1 && idx2 != -1 -> idx1.compareTo(idx2)
                idx1 != -1 -> -1
                idx2 != -1 -> 1
                else -> g1.first.compareTo(g2.first)
            }
        }).toMap()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkNavyBackground)
            .testTag("accounts_tab_content")
    ) {
        // ================= 1. COMPACT ACCOUNTS SUMMARY BAR (Assets | Liabilities | Total) =================
        // Matches exact visual reference: Assets (Blue), Liabilities (Red), Total (White)
        Surface(
            color = DarkNavyBackground,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Assets Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Assets",
                        color = SlateGrey400,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = formatAccountCurrencyAmount(totalAssets, baseCurrency),
                        color = Color(0xFF64B5F6), // Blue matching screenshot
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Liabilities Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Liabilities",
                        color = SlateGrey400,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = formatAccountCurrencyAmount(totalLiabilities, baseCurrency),
                        color = Color(0xFFEF9A9A), // Red matching screenshot
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Total Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Total",
                        color = SlateGrey400,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = formatAccountCurrencyAmount(totalWealth, baseCurrency),
                        color = Color.White, // White/neutral matching screenshot
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Horizontal subtle divider after summary
        HorizontalDivider(
            color = Color.White.copy(alpha = 0.08f),
            thickness = 0.8.dp,
            modifier = Modifier.fillMaxWidth()
        )

        // ================= 2. REORDER MODE BANNER (When active) =================
        AnimatedVisibility(
            visible = isReorderMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                color = DarkNavySurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = null,
                            tint = MintAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reorder Mode • Move groups or accounts",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = { isReorderMode = false },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Done", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    }
                }
            }
        }

        // Subtle subheader actions row (Add Account, Reorder, Hidden Accounts Toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${accounts.size} Accounts • ${groupedAccounts.size} Groups",
                color = SlateGrey400,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Direct Add Account (+) Button
                IconButton(
                    onClick = { showAddAccountDialog = true },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("accounts_add_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add New Account",
                        tint = MintAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Reorder Mode Toggle Button
                IconButton(
                    onClick = {
                        isReorderMode = !isReorderMode
                        if (isReorderMode) {
                            Toast.makeText(context, "Reorder mode enabled. Tap arrows to rearrange items.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isReorderMode) Icons.Default.Check else Icons.Default.SwapVert,
                        contentDescription = "Reorder Accounts",
                        tint = if (isReorderMode) MintAccent else SlateGrey400,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Stats Button
                IconButton(
                    onClick = onOpenStats,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BarChart,
                        contentDescription = "Total Statistics",
                        tint = SlateGrey400,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // More Options Menu
                Box {
                    IconButton(
                        onClick = { showOptionsMenu = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Accounts Menu",
                            tint = SlateGrey400,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showOptionsMenu,
                        onDismissRequest = { showOptionsMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Add New Account") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = {
                                showOptionsMenu = false
                                showAddAccountDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showHiddenAccounts) "Hide Inactive/Hidden Accounts" else "Show All Hidden Accounts") },
                            leadingIcon = {
                                Icon(
                                    if (showHiddenAccounts) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            },
                            onClick = {
                                showHiddenAccounts = !showHiddenAccounts
                                showOptionsMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isReorderMode) "Exit Reorder Mode" else "Reorder Accounts & Groups") },
                            leadingIcon = { Icon(Icons.Default.SwapVert, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = {
                                isReorderMode = !isReorderMode
                                showOptionsMenu = false
                            }
                        )
                    }
                }
            }
        }

        // ================= 3. ACCOUNTS LIST GROUPED (Matching Screenshot Layout) =================
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("accounts_grouped_list"),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            if (displayAccounts.isEmpty()) {
                item(key = "accounts_empty_state") {
                    val hasHidden = accounts.any { it.isHidden }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkNavySurface),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MintAccent,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (hasHidden) "All Accounts Are Hidden" else "No Accounts Yet",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (hasHidden) {
                                    "Unhide existing accounts or create a new account to track balances."
                                } else {
                                    "Add your cash, mobile money, or bank accounts to start tracking wealth."
                                },
                                color = SlateGrey400,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { showAddAccountDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ForestGreenPrimary,
                                        contentColor = PureWhite
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add New Account", fontWeight = FontWeight.SemiBold)
                                }
                                if (hasHidden && !showHiddenAccounts) {
                                    OutlinedButton(
                                        onClick = { showHiddenAccounts = true },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MintAccent)
                                    ) {
                                        Text("Show Hidden Accounts", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val groupNames = groupedAccounts.keys.toList()

            groupNames.forEachIndexed { groupIndex, groupName ->
                val accList = groupedAccounts[groupName] ?: emptyList()
                val groupTotal = accList.sumOf { CurrencyService.convert(it.currentBalance, it.currency, baseCurrency) }

                // Group Header Row
                item(key = "group_header_$groupName") {
                    Surface(
                        color = Color(0xFF141923), // Slightly distinct group header band
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    isReorderMode = true
                                    Toast.makeText(context, "Reorder mode active", Toast.LENGTH_SHORT).show()
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                if (isReorderMode) {
                                    IconButton(
                                        onClick = { viewModel.moveAccountGroupOrder(groupName, moveUp = true) },
                                        enabled = groupIndex > 0,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move group up",
                                            tint = if (groupIndex > 0) Color.White else Color.DarkGray,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.moveAccountGroupOrder(groupName, moveUp = false) },
                                        enabled = groupIndex < groupNames.size - 1,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Move group down",
                                            tint = if (groupIndex < groupNames.size - 1) Color.White else Color.DarkGray,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                }

                                Text(
                                    text = groupName,
                                    color = Color(0xFFECEFF1),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Group Total converted to baseCurrency
                            val groupTotalText = formatAccountCurrencyAmount(groupTotal, baseCurrency)
                            Text(
                                text = groupTotalText,
                                color = if (groupTotal > 0) Color(0xFF64B5F6) else if (groupTotal < 0) Color(0xFFEF9A9A) else Color(0xFF90A4AE),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp)
                }

                // Individual Accounts within this Group
                itemsIndexed(accList, key = { _, acc -> acc.id }) { accIndexInGroup, acc ->

                    Column(modifier = Modifier.animateItem()) {
                        Surface(
                            color = DarkNavyBackground,
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onSelectAccount(acc) },
                                    onLongClick = {
                                        isReorderMode = true
                                        Toast.makeText(context, "Reorder mode active for ${acc.name}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                .testTag("account_item_${acc.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left side: Name & subtle status icons
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    if (isReorderMode) {
                                        IconButton(
                                            onClick = { viewModel.moveAccountOrder(acc.id, moveUp = true) },
                                            enabled = accIndexInGroup > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = "Move account up",
                                                tint = if (accIndexInGroup > 0) MintAccent else SlateGrey600,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.moveAccountOrder(acc.id, moveUp = false) },
                                            enabled = accIndexInGroup < accList.size - 1,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Move account down",
                                                tint = if (accIndexInGroup < accList.size - 1) MintAccent else SlateGrey600,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }

                                    if (acc.isHidden) {
                                        Icon(
                                            imageVector = Icons.Default.VisibilityOff,
                                            contentDescription = "Hidden Account",
                                            tint = SlateGrey400,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }

                                    Text(
                                        text = acc.name,
                                        color = if (acc.isHidden) SlateGrey400 else Color(0xFFF1F5F9),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )

                                    if (acc.isExcludedFromWealth) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "(Excluded)",
                                            color = SlateGrey400,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                // Right side: Balance formatted in account's currency
                                val balanceText = formatAccountCurrencyAmount(acc.currentBalance, acc.currency)

                                val balanceColor = when {
                                    acc.currentBalance > 0 -> Color(0xFF64B5F6)
                                    acc.currentBalance < 0 -> Color(0xFFEF9A9A)
                                    else -> SlateGrey400
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = balanceText,
                                        color = balanceColor,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )

                                    // Quick options trigger (enlarged tap target & readable SlateGrey400 tint)
                                    IconButton(
                                        onClick = { accountToManage = acc },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Account Settings",
                                            tint = SlateGrey400,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Subtle separator line beneath each account
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.05f),
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(start = 16.dp)
                        )
                    }
                }

                // Spacing divider between groups
                item(key = "group_spacer_$groupName") {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }

    // ================= ACCOUNT PREFERENCES MODAL =================
    accountToManage?.let { acc ->
        AlertDialog(
            onDismissRequest = { accountToManage = null },
            title = {
                Text(
                    text = acc.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Current Balance: ${formatAccountCurrencyAmount(acc.currentBalance, acc.currency)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    HorizontalDivider()

                    // Asset Contribution Setting (Requirement 10)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include in Total Assets",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (!acc.isExcludedFromWealth) "Contributes to overall Assets calculation" else "Excluded from Total Assets calculation",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = !acc.isExcludedFromWealth,
                            onCheckedChange = { isIncluded ->
                                viewModel.updateAccount(acc.copy(isExcludedFromWealth = !isIncluded))
                                accountToManage = null
                            }
                        )
                    }

                    HorizontalDivider()

                    // Hide / Show Account Setting (Requirement 9)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (acc.isHidden) "Account is Hidden" else "Account is Visible",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (acc.isHidden) "Tap to unhide and restore to overview" else "Hide from normal accounts overview",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = !acc.isHidden,
                            onCheckedChange = { isVisible ->
                                viewModel.updateAccount(acc.copy(isHidden = !isVisible))
                                accountToManage = null
                            }
                        )
                    }

                    HorizontalDivider()

                    // Quick Jump to Details
                    OutlinedButton(
                        onClick = {
                            val target = acc
                            accountToManage = null
                            onSelectAccount(target)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("View Full Account Details & Statements")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { accountToManage = null }) {
                    Text("Close")
                }
            }
        )
    }

    // ================= ADD NEW ACCOUNT DIALOG =================
    if (showAddAccountDialog) {
        var newName by remember { mutableStateOf("") }
        var newGroup by remember { mutableStateOf("Network 💰") }
        var newBalanceStr by remember { mutableStateOf("") }
        val availableGroups = remember {
            listOf("In hand", "buz & savings ✨📠", "Network 💰", "Banks", "Savings / Investments", "Other Accounts")
        }

        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = { Text("Add New Account", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Account Name") },
                        placeholder = { Text("e.g. M-PESA, Cash Daily, CRDB...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Select Account Group:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        availableGroups.chunked(2).forEach { rowGroups ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowGroups.forEach { grp ->
                                    FilterChip(
                                        selected = newGroup == grp,
                                        onClick = { newGroup = grp },
                                        label = { Text(grp, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newBalanceStr,
                        onValueChange = { input ->
                            val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                            val dotIdx = filtered.indexOf('.')
                            newBalanceStr = if (dotIdx >= 0) {
                                filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                            } else filtered
                        },
                        label = { Text("Initial Balance ($baseCurrency)") },
                        placeholder = { Text("0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            val bal = newBalanceStr.toDoubleOrNull() ?: 0.0
                            viewModel.addAccountWithGroup(
                                name = newName.trim(),
                                group = newGroup,
                                type = if (newGroup.contains("Bank", ignoreCase = true)) "SAVINGS" else if (newGroup.contains("In hand", ignoreCase = true)) "CASH" else "CHECKING",
                                currency = baseCurrency,
                                initialBalance = bal
                            )
                        }
                        showAddAccountDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Create Account", color = PureWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddAccountDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
