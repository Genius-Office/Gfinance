package com.example.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.verticalScroll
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
import androidx.core.content.ContextCompat
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.domain.SmsDetectionResult
import com.example.domain.SmsSensorConfig
import com.example.ui.FinanceViewModel
import com.example.ui.components.AutoEntryCorrectionDialog
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEntriesSmsSensorDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val config by viewModel.smsSensorConfig.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()

    val autoTransactions = remember(transactions) {
        transactions.filter { it.isAutoParsed }.take(10)
    }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECEIVE_SMS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val receiveGranted = permissions[Manifest.permission.RECEIVE_SMS] ?: false
        hasSmsPermission = receiveGranted
        if (receiveGranted) {
            Toast.makeText(context, "SMS Auto-Detection permissions granted!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "SMS permission is required for automatic background detection", Toast.LENGTH_LONG).show()
        }
    }

    // Input states for adding new sender / keywords
    var newSenderInput by remember { mutableStateOf("") }
    var newCustomKeywordInput by remember { mutableStateOf("") }
    var newIncomeKeywordInput by remember { mutableStateOf("") }
    var newExpenseKeywordInput by remember { mutableStateOf("") }
    var showAccountDropdown by remember { mutableStateOf(false) }

    // Live Simulator States
    var simSender by remember { mutableStateOf("MPESA") }
    var simSmsBody by remember {
        mutableStateOf("Confirmed. Ksh1,500.00 sent to John Doe 0712345678 on 28/9/26 at 2:15 PM. New M-PESA balance is Ksh4,200.00.")
    }
    var simResult by remember { mutableStateOf<SmsDetectionResult?>(null) }

    // Editing an auto entry modal state
    var transactionToEdit by remember { mutableStateOf<TransactionEntity?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateGrey50)
            .testTag("auto_entries_sms_sensor_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. MASTER STATUS & SENSOR TOGGLE CARD
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (config.isEnabled) PureWhite else SlateGrey100
                ),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    1.2.dp,
                    if (config.isEnabled) ForestGreenPrimary.copy(alpha = 0.5f) else SlateGrey300
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth().testTag("sms_sensor_master_card")
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (config.isEnabled) ForestGreenPrimary else SlateGrey500,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Sms,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Column {
                                Text(
                                    text = "SMS Auto-Entries Sensor",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = if (config.isEnabled) "Actively listening & parsing financial SMS" else "Sensor paused - tap toggle to activate",
                                    fontSize = 12.sp,
                                    color = if (config.isEnabled) ForestGreenPrimary else SlateGrey600
                                )
                            }
                        }

                        Switch(
                            checked = config.isEnabled,
                            onCheckedChange = { isChecked ->
                                viewModel.toggleSmsSensor(isChecked)
                                if (isChecked && !hasSmsPermission) {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.RECEIVE_SMS,
                                            Manifest.permission.READ_SMS
                                        )
                                    )
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreenPrimary
                            ),
                            modifier = Modifier.testTag("sms_sensor_toggle")
                        )
                    }

                    // Permission Warning Banner if permission not granted
                    if (config.isEnabled && !hasSmsPermission) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WarningAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "SMS permission needed for background detection",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SlateGrey800
                                    )
                                }
                                Button(
                                    onClick = {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.RECEIVE_SMS,
                                                Manifest.permission.READ_SMS
                                            )
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WarningAmber),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Grant", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey200)

                    // Sensor Quick Metrics
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(shape = RoundedCornerShape(6.dp), color = PaleGreenContainer) {
                                Text(
                                    text = "⚡ AUTO MARK",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestGreenPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "Applies badge to every detected entry",
                                fontSize = 11.sp,
                                color = SlateGrey600
                            )
                        }

                        Text(
                            text = "${autoTransactions.size} Auto Entries",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateGrey800
                        )
                    }
                }
            }
        }

        // 2. INGESTION BEHAVIOR & ACCOUNT ROUTING
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Ingestion Behavior & Routing",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SlateGrey900
                    )

                    // Direct Ledger Auto-Add vs Review First
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Direct Automatic Input", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SlateGrey900)
                            Text("Directly writes to database without waiting for user confirmation", fontSize = 11.sp, color = SlateGrey500)
                        }
                        Switch(
                            checked = config.directAutoAdd,
                            onCheckedChange = { viewModel.toggleSmsDirectAutoAdd(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Auto-match Sender to Account
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Match Sender to Account", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SlateGrey900)
                            Text("Routes M-Pesa SMS to M-Pesa account, CRDB SMS to CRDB account", fontSize = 11.sp, color = SlateGrey500)
                        }
                        Switch(
                            checked = config.autoMatchSenderToAccount,
                            onCheckedChange = { viewModel.toggleSmsAutoMatchSenderToAccount(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Default Account Picker
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Fallback Default Account", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = SlateGrey700)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SlateGrey50,
                            border = BorderStroke(1.dp, SlateGrey300),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAccountDropdown = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = config.defaultAccountName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateGrey900
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = SlateGrey600)
                            }

                            DropdownMenu(
                                expanded = showAccountDropdown,
                                onDismissRequest = { showAccountDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Auto Detect / First Account", fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        viewModel.setSmsDefaultAccount(0L, "Auto Detect / Default")
                                        showAccountDropdown = false
                                    }
                                )
                                accounts.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text("${acc.name} (${acc.currency})", fontWeight = FontWeight.Medium) },
                                        onClick = {
                                            viewModel.setSmsDefaultAccount(acc.id, acc.name)
                                            showAccountDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. TRUSTED SENDERS WHITELIST SETTINGS
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trusted Senders Filter",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = SlateGrey900
                            )
                            Text(
                                text = if (config.filterBySenders) "Responds only to configured banks & telecom senders" else "Listens to all incoming SMS",
                                fontSize = 11.sp,
                                color = SlateGrey500
                            )
                        }
                        Switch(
                            checked = config.filterBySenders,
                            onCheckedChange = { viewModel.toggleSmsFilterBySenders(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    if (config.filterBySenders) {
                        Text(
                            text = "Allowed Senders List (${config.allowedSenders.size})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SlateGrey600
                        )

                        // Senders Flow / Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.allowedSenders.forEach { sender ->
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeAllowedSender(sender) },
                                    label = { Text(sender, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    trailingIcon = {
                                        Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(14.dp))
                                    },
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = PaleGreenContainer,
                                        selectedLabelColor = ForestGreenPrimary
                                    ),
                                    border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.3f))
                                )
                            }
                        }

                        // Add Custom Sender Field
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newSenderInput,
                                onValueChange = { newSenderInput = it },
                                placeholder = { Text("Add sender (e.g. VODACOM, NMB)", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(10.dp)
                            )
                            Button(
                                onClick = {
                                    if (newSenderInput.isNotBlank()) {
                                        viewModel.addAllowedSender(newSenderInput)
                                        newSenderInput = ""
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                                modifier = Modifier.height(50.dp)
                            ) {
                                Text("Add")
                            }
                        }

                        TextButton(
                            onClick = { viewModel.resetAllowedSendersToDefault() },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset Senders to Defaults", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // 4. DETECTION TRIGGERS & KEYWORDS
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Detection Rules & Trigger Keywords",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SlateGrey900
                    )
                    Text(
                        text = "The sensor inspects message keywords to automatically classify income vs. expense.",
                        fontSize = 11.sp,
                        color = SlateGrey500
                    )

                    // Income Keywords Chips
                    Text("Income Keywords (Credits & Deposits)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreenPrimary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        config.incomeKeywords.forEach { kw ->
                            SuggestionChip(
                                onClick = { viewModel.removeIncomeKeyword(kw) },
                                label = { Text(kw, fontSize = 11.sp) },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = PaleGreenContainer.copy(alpha = 0.5f),
                                    labelColor = ForestGreenPrimary
                                )
                            )
                        }
                    }

                    // Expense Keywords Chips
                    Text("Expense Keywords (Debits & Payments)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CrimsonExpense)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        config.expenseKeywords.forEach { kw ->
                            SuggestionChip(
                                onClick = { viewModel.removeExpenseKeyword(kw) },
                                label = { Text(kw, fontSize = 11.sp) },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = CrimsonExpense.copy(alpha = 0.08f),
                                    labelColor = CrimsonExpense
                                )
                            )
                        }
                    }

                    // Custom Required Keyword in Message
                    Text("Must-Contain Keywords (Optional filter)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey800)
                    if (config.customRequiredKeywords.isEmpty()) {
                        Text("No required filter set (any financial keyword triggers sensor)", fontSize = 11.sp, color = SlateGrey500)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.customRequiredKeywords.forEach { kw ->
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeCustomRequiredKeyword(kw) },
                                    label = { Text(kw, fontSize = 11.sp) },
                                    trailingIcon = { Icon(Icons.Default.Close, null, modifier = Modifier.size(12.dp)) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newCustomKeywordInput,
                            onValueChange = { newCustomKeywordInput = it },
                            placeholder = { Text("Require keyword (e.g. Ref:, TSh, Salio)", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                if (newCustomKeywordInput.isNotBlank()) {
                                    viewModel.addCustomRequiredKeyword(newCustomKeywordInput)
                                    newCustomKeywordInput = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SlateGrey800),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Text("Add")
                        }
                    }
                }
            }
        }

        // 5. INTERACTIVE LIVE SMS SENSOR TEST SIMULATOR
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey900),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().testTag("sms_sensor_test_simulator")
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, tint = EmeraldGreenLight)
                            Text("Live SMS Sensor Simulator", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PureWhite)
                        }
                        Surface(shape = RoundedCornerShape(6.dp), color = SlateGrey800) {
                            Text("TEST LAB", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = EmeraldGreenLight, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }

                    Text(
                        text = "Simulate an incoming SMS from any mobile network or bank to test automatic detection of amount, sender/receiver, and Income/Expense categorization.",
                        fontSize = 11.5.sp,
                        color = SlateGrey300
                    )

                    // Preset Simulator Sample Buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SuggestionChip(
                            onClick = {
                                simSender = "MPESA"
                                simSmsBody = "Confirmed. Ksh1,500.00 sent to John Doe 0712345678 on 28/9/26 at 2:15 PM. New M-PESA balance is Ksh4,200.00."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text("M-Pesa Expense", fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SlateGrey800)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "TIGOPESA"
                                simSmsBody = "Umepokea TSh 80,000 kutoka kwa Sarah Mushi tarehe 30/09/2026. Kumbukumbu: 9A8D76. Salio jipya ni TSh 210,000."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text("Tigo Pesa Income", fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SlateGrey800)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "CRDB"
                                simSmsBody = "CRDB Alert: Your A/C *4829 has been debited by TZS 150,000 on 30-Sep at SHOPPERS SUPERMARKET. Bal: TZS 450,000."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text("CRDB Debit", fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SlateGrey800)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "BANK"
                                simSmsBody = "Direct Deposit: Acct credited with USD 2,500.00 from GLOBAL TECH CORP - SALARY."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text("Salary Deposit", fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SlateGrey800)
                        )
                    }

                    // Sender Input
                    OutlinedTextField(
                        value = simSender,
                        onValueChange = { simSender = it },
                        label = { Text("Sender ID / Address", color = SlateGrey300) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = EmeraldGreenLight,
                            unfocusedBorderColor = SlateGrey700
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // SMS Body Input
                    OutlinedTextField(
                        value = simSmsBody,
                        onValueChange = { simSmsBody = it },
                        label = { Text("SMS Content", color = SlateGrey300) },
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = EmeraldGreenLight,
                            unfocusedBorderColor = SlateGrey700
                        ),
                        modifier = Modifier.fillMaxWidth().height(100.dp)
                    )

                    Button(
                        onClick = {
                            simResult = viewModel.testParseSms(simSender, simSmsBody)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("sms_sensor_run_test_button")
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Run Sensor Analysis", fontWeight = FontWeight.Bold)
                    }

                    // Detection Results Panel
                    simResult?.let { res ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (res.isMatched) SlateGrey800 else CrimsonExpense.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, if (res.isMatched) EmeraldGreenLight.copy(alpha = 0.4f) else CrimsonExpense),
                            modifier = Modifier.fillMaxWidth().testTag("sms_sensor_test_result")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (res.isMatched) "DETECTION SUCCESS" else "DETECTION FAILED",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (res.isMatched) EmeraldGreenLight else WarningAmber
                                    )

                                    if (res.isMatched) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (res.type == "INCOME") ForestGreenPrimary else CrimsonExpense
                                        ) {
                                            Text(
                                                text = res.type,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = PureWhite,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                if (res.isMatched) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text("Detected Amount", fontSize = 11.sp, color = SlateGrey400)
                                            Text(
                                                text = CurrencyService.formatDisplayAmount(res.amount, res.currency),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (res.type == "INCOME") "Sender (Source)" else "Receiver (Payee)",
                                                fontSize = 11.sp,
                                                color = SlateGrey400
                                            )
                                            Text(
                                                text = res.counterpartyName.ifBlank { "Unknown" },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Category: ${res.category}", fontSize = 12.sp, color = SlateGrey300)
                                        if (res.referenceCode.isNotBlank()) {
                                            Text("Ref: ${res.referenceCode}", fontSize = 12.sp, color = SlateGrey400)
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Button(
                                        onClick = {
                                            viewModel.ingestAutoDetectedTransaction(res, simSmsBody)
                                            Toast.makeText(context, "Added to ledger with ⚡ AUTO badge!", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreenLight),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("sms_sensor_ingest_test_button")
                                    ) {
                                        Text("Save & Ingest with ⚡ AUTO Badge", color = SlateGrey900, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Text(
                                        text = "Reason: ${res.reason}",
                                        fontSize = 12.sp,
                                        color = PureWhite
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. RECENT AUTO-DETECTED ENTRIES (WITH ⚡ AUTO BADGE & CORRECTION)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT AUTO-DETECTED ENTRIES",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey600,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = "${autoTransactions.size} found",
                    fontSize = 11.sp,
                    color = ForestGreenPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (autoTransactions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PureWhite,
                    border = BorderStroke(1.dp, SlateGrey200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Inbox, contentDescription = null, tint = SlateGrey400, modifier = Modifier.size(32.dp))
                        Text("No auto-detected entries yet", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey800)
                        Text(
                            text = "When financial SMS messages arrive, they will automatically appear here with the ⚡ AUTO sign for you to review and correct.",
                            fontSize = 12.sp,
                            color = SlateGrey500,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(autoTransactions) { tx ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SlateGrey200),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { transactionToEdit = tx }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = tx.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = SlateGrey900,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                // Small AUTO mark sign (icon only)
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = ForestGreenPrimary.copy(alpha = 0.15f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = "Auto",
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .size(12.dp)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = tx.category,
                                    fontSize = 11.5.sp,
                                    color = SlateGrey600
                                )
                                Text("•", fontSize = 11.5.sp, color = SlateGrey400)
                                Text(
                                    text = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(tx.dateMillis)),
                                    fontSize = 11.5.sp,
                                    color = SlateGrey500
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = (if (tx.type == "EXPENSE") "- " else "+ ") + CurrencyService.formatDisplayAmount(tx.amount, tx.currency),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = if (tx.type == "EXPENSE") CrimsonExpense else ForestGreenPrimary
                            )

                            // Quick "Correct / Edit" affordance
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SlateGrey100,
                                modifier = Modifier.clickable { transactionToEdit = tx }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = SlateGrey700, modifier = Modifier.size(12.dp))
                                    Text("Correct", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey800)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // MODAL: CORRECT / EDIT AUTO ENTRY
    transactionToEdit?.let { tx ->
        AutoEntryCorrectionDialog(
            transaction = tx,
            accounts = accounts,
            onDismiss = { transactionToEdit = null },
            onSave = { updatedTitle, updatedAmount, updatedType, updatedCategory, updatedSubcat, fromAccId, toAccId, updatedNotes, updatedDesc ->
                viewModel.correctAndVerifyAutoEntry(
                    transactionId = tx.id,
                    newTitle = updatedTitle,
                    newAmount = updatedAmount,
                    newType = updatedType,
                    newCategory = updatedCategory,
                    newSubcategory = updatedSubcat,
                    fromAccountId = fromAccId,
                    toAccountId = toAccId,
                    newNotes = updatedNotes,
                    newDescription = updatedDesc,
                    keepAutoBadge = true
                )
                transactionToEdit = null
            }
        )
    }
}
