package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.components.ComprehensiveEntryDialog
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    account: AccountEntity,
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    onOpenStats: (AccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    val transactions by viewModel.transactions.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val latestAccount = remember(accounts, account.id) {
        accounts.find { it.id == account.id } ?: account
    }

    var selectedPeriodTab by remember { mutableStateOf("Monthly") } // Daily, Monthly, Annually
    val calendar = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    var selectedMonthYear by remember { mutableStateOf(calendar.clone() as Calendar) }
    val monthYearFormat = remember { SimpleDateFormat("MMM yyyy", Locale.US) }
    val dateGroupFormat = remember { SimpleDateFormat("dd EEE MM.yyyy", Locale.US) }

    var showAddTxDialog by remember { mutableStateOf(false) }
    var showEditAccountDialog by remember { mutableStateOf(false) }

    val curYear = selectedMonthYear.get(Calendar.YEAR)
    val curMonth = selectedMonthYear.get(Calendar.MONTH)

    // Filter transactions associated with this account (or transfers to/from it)
    val accountTransactions = remember(transactions, latestAccount, curYear, curMonth, selectedPeriodTab) {
        transactions.filter { tx ->
            val isLinked = tx.fromAccountId == latestAccount.id ||
                    tx.toAccountId == latestAccount.id ||
                    tx.notes.contains(latestAccount.name, ignoreCase = true) ||
                    (latestAccount.name.contains("HaloPesa", ignoreCase = true) && tx.notes.contains("HaloPesa", ignoreCase = true))

            if (!isLinked) return@filter false

            val cal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
            when (selectedPeriodTab) {
                "Monthly" -> cal.get(Calendar.YEAR) == curYear && cal.get(Calendar.MONTH) == curMonth
                "Annually" -> cal.get(Calendar.YEAR) == curYear
                else -> true
            }
        }.sortedByDescending { it.dateMillis }
    }

    // Metrics for statement
    val depositTotal = remember(accountTransactions, latestAccount) {
        accountTransactions.filter {
            (it.type.equals("INCOME", ignoreCase = true) && (it.toAccountId == latestAccount.id || (it.toAccountId == null && it.fromAccountId == latestAccount.id))) ||
            (it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == latestAccount.id)
        }.sumOf { it.amount }
    }
    val withdrawalTotal = remember(accountTransactions, latestAccount) {
        accountTransactions.filter {
            (it.type.equals("EXPENSE", ignoreCase = true) && (it.fromAccountId == latestAccount.id || (it.fromAccountId == null && it.toAccountId == latestAccount.id))) ||
            (it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == latestAccount.id)
        }.sumOf { it.amount + (if (it.fromAccountId == latestAccount.id) it.transferRateOrFee else 0.0) }
    }
    val netTotal = depositTotal - withdrawalTotal

    // Group transactions by date
    val groupedByDate = remember(accountTransactions) {
        accountTransactions.groupBy { tx ->
            dateGroupFormat.format(Date(tx.dateMillis))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = latestAccount.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp)
                        )

                        // Month switcher: < Sept 2026 >
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                val c = selectedMonthYear.clone() as Calendar
                                c.add(Calendar.MONTH, -1)
                                selectedMonthYear = c
                            }) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Month", tint = Color.LightGray)
                            }
                            Text(
                                text = monthYearFormat.format(selectedMonthYear.time),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            IconButton(onClick = {
                                val c = selectedMonthYear.clone() as Calendar
                                c.add(Calendar.MONTH, 1)
                                selectedMonthYear = c
                            }) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Next Month", tint = Color.LightGray)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkNavyBackground
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTxDialog = true },
                containerColor = Color(0xFFEF5350), // Coral Red '+' matching Page 5 screenshot
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.testTag("account_add_tx_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Transaction to Account", modifier = Modifier.size(28.dp))
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DarkNavyBackground)
                .testTag("account_detail_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Period Switcher: Daily | Monthly | Annually
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    listOf("Daily", "Monthly", "Annually").forEach { period ->
                        val isSelected = selectedPeriodTab == period
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable { selectedPeriodTab = period }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = period,
                                color = if (isSelected) Color.White else SlateGrey400,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(2.5.dp)
                                        .background(Color(0xFFEF5350), RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }

            // Account Overview & Status Header Card
            item {
                Surface(
                    color = DarkNavySurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = latestAccount.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = ForestGreenPrimary.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = latestAccount.group,
                                            color = MintAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = 110.dp)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Current Balance",
                                    fontSize = 11.5.sp,
                                    color = SlateGrey400
                                )
                                Text(
                                    text = CurrencyService.formatDisplayAmount(latestAccount.currentBalance, latestAccount.currency, withSuffixSlashEquals = true),
                                    color = if (latestAccount.currentBalance > 0) Color(0xFF64B5F6) else if (latestAccount.currentBalance < 0) Color(0xFFEF9A9A) else Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { onOpenStats(latestAccount) }) {
                                    Icon(Icons.Default.BarChart, contentDescription = "Account Statistics", tint = MintAccent)
                                }
                                IconButton(onClick = { showEditAccountDialog = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit Account", tint = Color.LightGray)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Toggles for Asset Contribution & Visibility (Requirements 9 & 10)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include in Total Assets",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (!latestAccount.isExcludedFromWealth) "Contributes to overall Assets calculation" else "Excluded from Total Assets calculation",
                                    fontSize = 10.5.sp,
                                    color = SlateGrey400
                                )
                            }
                            Switch(
                                checked = !latestAccount.isExcludedFromWealth,
                                onCheckedChange = { isIncluded ->
                                    viewModel.updateAccount(latestAccount.copy(isExcludedFromWealth = !isIncluded))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PureWhite,
                                    checkedTrackColor = ForestGreenPrimary
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (!latestAccount.isHidden) "Show Account in Overview" else "Hide Account from Overview",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (!latestAccount.isHidden) "Account is visible in Accounts tab" else "Account is hidden from standard view",
                                    fontSize = 10.5.sp,
                                    color = SlateGrey400
                                )
                            }
                            Switch(
                                checked = !latestAccount.isHidden,
                                onCheckedChange = { isVisible ->
                                    viewModel.updateAccount(latestAccount.copy(isHidden = !isVisible))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PureWhite,
                                    checkedTrackColor = ForestGreenPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Statement Date Range + Action Icons
            item {
                Surface(
                    color = DarkNavySurface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Activity Statement", fontSize = 11.sp, color = SlateGrey400)
                                Text("Selected Horizon Breakdown", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 4 Metrics: Inflows (Deposit) | Outflows (Withdrawal) | Net | Balance
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Inflows", color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    CurrencyService.formatDisplayAmount(depositTotal, latestAccount.currency, withSuffixSlashEquals = true),
                                    color = Color(0xFF90CAF9),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Outflows", color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    CurrencyService.formatDisplayAmount(withdrawalTotal, latestAccount.currency, withSuffixSlashEquals = true),
                                    color = Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Net", color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    "${if (netTotal < 0) "-" else ""}${CurrencyService.formatDisplayAmount(Math.abs(netTotal), latestAccount.currency, withSuffixSlashEquals = true)}",
                                    color = if (netTotal >= 0) Color(0xFF90CAF9) else Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Balance", color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    CurrencyService.formatDisplayAmount(latestAccount.currentBalance, latestAccount.currency, withSuffixSlashEquals = true),
                                    color = if (latestAccount.currentBalance > 0) Color(0xFF64B5F6) else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }
            }

            // Grouped Transactions List
            if (groupedByDate.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No entries recorded for this account period.", color = SlateGrey400, fontSize = 13.sp)
                    }
                }
            } else {
                groupedByDate.forEach { (dateStr, entries) ->
                    item(key = "acc_date_header_$dateStr") {
                        // Date Header bar: Day | Date | Total Income / Expense
                        val dayDeposit = entries.filter {
                            (it.type.equals("INCOME", ignoreCase = true) && (it.toAccountId == latestAccount.id || (it.toAccountId == null && it.fromAccountId == latestAccount.id))) ||
                            (it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == latestAccount.id)
                        }.sumOf { it.amount }
                        val dayWithdrawal = entries.filter {
                            (it.type.equals("EXPENSE", ignoreCase = true) && (it.fromAccountId == latestAccount.id || (it.fromAccountId == null && it.toAccountId == latestAccount.id))) ||
                            (it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == latestAccount.id)
                        }.sumOf { it.amount + (if (it.fromAccountId == latestAccount.id) it.transferRateOrFee else 0.0) }

                        Surface(
                            color = DarkNavySurface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(dateStr, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayDeposit, latestAccount.currency, withSuffixSlashEquals = true),
                                        color = Color(0xFF90CAF9),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayWithdrawal, latestAccount.currency, withSuffixSlashEquals = true),
                                        color = Color(0xFFEF9A9A),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    items(entries, key = { it.id }) { tx ->
                        Surface(
                            color = DarkNavyCard,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = tx.category,
                                            color = Color.LightGray,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (tx.notes.contains("Balance", ignoreCase = true)) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = tx.notes.substringAfter("(").substringBefore(")").let { if (it.isNotBlank()) "($it)" else "" },
                                                color = Color(0xFF81C784),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Text(
                                        text = tx.title,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }

                                val isDeposit = (tx.type.equals("INCOME", ignoreCase = true) && (tx.toAccountId == latestAccount.id || (tx.toAccountId == null && tx.fromAccountId == latestAccount.id))) ||
                                        (tx.type.equals("TRANSFER", ignoreCase = true) && tx.toAccountId == latestAccount.id)
                                val amountPrefix = if (isDeposit) "+" else "-"
                                Text(
                                    text = "$amountPrefix${CurrencyService.formatDisplayAmount(tx.amount, tx.currency, withSuffixSlashEquals = true)}",
                                    color = if (isDeposit) Color(0xFF90CAF9) else Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTxDialog) {
        ComprehensiveEntryDialog(
            viewModel = viewModel,
            initialType = "EXPENSE",
            initialAccountId = latestAccount.id,
            onDismiss = { showAddTxDialog = false }
        )
    }

    if (showEditAccountDialog) {
        var editName by remember { mutableStateOf(latestAccount.name) }
        var editBalance by remember { mutableStateOf(latestAccount.currentBalance.toString()) }
        var isHidden by remember { mutableStateOf(latestAccount.isHidden) }
        var isExcluded by remember { mutableStateOf(latestAccount.isExcludedFromWealth) }
        var phoneNumbersCsv by remember { mutableStateOf(latestAccount.phoneNumbersCsv) }
        var accountNumbersCsv by remember { mutableStateOf(latestAccount.accountNumbersCsv) }
        var smsSenderIdsCsv by remember { mutableStateOf(latestAccount.smsSenderIdsCsv) }

        AlertDialog(
            onDismissRequest = { showEditAccountDialog = false },
            title = { Text("Account Preferences") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Account Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editBalance,
                        onValueChange = { editBalance = it },
                        label = { Text("Current Balance") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()
                    Text("SMS Auto-Detection Links (comma-separated)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = phoneNumbersCsv,
                        onValueChange = { phoneNumbersCsv = it },
                        label = { Text("Phone Numbers") },
                        placeholder = { Text("e.g. 0712345678, 255712345678", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = accountNumbersCsv,
                        onValueChange = { accountNumbersCsv = it },
                        label = { Text("Account Numbers / Last 4") },
                        placeholder = { Text("e.g. 0152345678900, 4829", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smsSenderIdsCsv,
                        onValueChange = { smsSenderIdsCsv = it },
                        label = { Text("SMS Sender IDs") },
                        placeholder = { Text("e.g. M-PESA, MPESA, CRDB", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hide from normal view", fontSize = 13.sp)
                        Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Exclude from total wealth fund", fontSize = 13.sp)
                        Switch(checked = isExcluded, onCheckedChange = { isExcluded = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val bal = editBalance.toDoubleOrNull() ?: latestAccount.currentBalance
                    viewModel.updateAccount(
                        latestAccount.copy(
                            name = editName.trim().ifBlank { latestAccount.name },
                            currentBalance = bal,
                            isHidden = isHidden,
                            isExcludedFromWealth = isExcluded,
                            phoneNumbersCsv = phoneNumbersCsv.trim(),
                            accountNumbersCsv = accountNumbersCsv.trim(),
                            smsSenderIdsCsv = smsSenderIdsCsv.trim()
                        )
                    )
                    showEditAccountDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditAccountDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
