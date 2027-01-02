package com.example.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.SmsDetectionResult
import com.example.domain.SmsSensorConfig
import com.example.ui.FinanceViewModel
import com.example.ui.components.AutoEntryCorrectionDialog
import com.example.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEntriesSmsSensorDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val config by viewModel.smsSensorConfig.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val expenseCatalogCategories by viewModel.visibleExpenseCatalogCategories.collectAsState()
    val transactions by viewModel.transactions.collectAsState()

    val allAutoTransactions = remember(transactions) {
        transactions.filter { it.isAutoParsed }
    }
    val autoTransactions = remember(allAutoTransactions) {
        allAutoTransactions.take(10)
    }
    val currentLanguage by LanguageService.currentLanguage.collectAsState()

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECEIVE_SMS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasSmsPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECEIVE_SMS
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val receiveGranted = permissions[Manifest.permission.RECEIVE_SMS] ?: false
        hasSmsPermission = receiveGranted
        if (receiveGranted) {
            Toast.makeText(
                context,
                LanguageService.getLocalizedString(context, R.string.sms_perm_granted),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                context,
                LanguageService.getLocalizedString(context, R.string.sms_perm_required),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Input states for adding new sender / keywords / user names / income sources
    var newSenderInput by remember { mutableStateOf("") }
    var newCustomKeywordInput by remember { mutableStateOf("") }
    var newIncomeKeywordInput by remember { mutableStateOf("") }
    var newExpenseKeywordInput by remember { mutableStateOf("") }
    var newUserNameInput by remember { mutableStateOf("") }
    var newIncomeSourceInput by remember { mutableStateOf("") }
    var newIncomeSourceGroup by remember { mutableStateOf("") }
    var showAccountDropdown by remember { mutableStateOf(false) }

    // Confirmation dialog for keyword removal (prevents accidental one-way deletion)
    var keywordPendingRemoval by remember { mutableStateOf<Pair<String, String>?>(null) }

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
            .background(colorScheme.background)
            .testTag("auto_entries_sms_sensor_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. MASTER STATUS & SENSOR TOGGLE CARD
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (config.isEnabled) colorScheme.surface else colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    1.2.dp,
                    if (config.isEnabled) colorScheme.primary.copy(alpha = 0.5f) else financeColors.cardBorder
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_sensor_master_card")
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
                                color = if (config.isEnabled) ForestGreenPrimary else SlateGrey600,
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
                                    text = stringResource(R.string.sms_sensor_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        if (config.isEnabled) R.string.sms_listening_sub else R.string.sms_paused_sub
                                    ),
                                    fontSize = 12.sp,
                                    color = if (config.isEnabled) colorScheme.primary else colorScheme.onSurfaceVariant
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
                            color = financeColors.warningContainer,
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f)),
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
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = financeColors.warning, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = stringResource(R.string.sms_perm_banner),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface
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
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = WarningAmber,
                                        contentColor = WarningAmber.contrastingInk()
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text(stringResource(R.string.sms_grant_btn), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Sensor Quick Metrics
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(shape = RoundedCornerShape(6.dp), color = colorScheme.primaryContainer) {
                                Text(
                                    text = stringResource(R.string.sms_auto_mark),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.sms_auto_mark_sub),
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = stringResource(R.string.sms_auto_entries_count, autoTransactions.size),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 2. INGESTION BEHAVIOR & ACCOUNT ROUTING
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = stringResource(R.string.sms_routing_header),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sms_direct_auto_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                            Text(stringResource(R.string.sms_direct_auto_sub), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = config.directAutoAdd,
                            onCheckedChange = { viewModel.toggleSmsDirectAutoAdd(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sms_auto_match_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                            Text(stringResource(R.string.sms_auto_match_sub), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = config.autoMatchSenderToAccount,
                            onCheckedChange = { viewModel.toggleSmsAutoMatchSenderToAccount(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Add tariffs switch (Page 10)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.sms_add_tariffs_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                            Text(
                                text = stringResource(R.string.sms_add_tariffs_sub),
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.estimateFeesFromTariffs,
                            onCheckedChange = { enabled ->
                                viewModel.updateSmsSensorConfig { copy(estimateFeesFromTariffs = enabled) }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary),
                            modifier = Modifier.testTag("sms_add_tariffs_switch")
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Default Account Picker
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.sms_fallback_account_title), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurfaceVariant)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAccountDropdown = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (config.defaultAccountId == 0L) {
                                            stringResource(R.string.sms_auto_detect_default)
                                        } else {
                                            config.defaultAccountName
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = colorScheme.onSurfaceVariant)
                                }
                            }

                            DropdownMenu(
                                expanded = showAccountDropdown,
                                onDismissRequest = { showAccountDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sms_auto_detect_first), fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        viewModel.setSmsDefaultAccount(0L, "Auto Detect / Default")
                                        showAccountDropdown = false
                                    }
                                )
                                accounts.forEach { acc ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${acc.name} (${acc.currency})",
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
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

        // 2B. EXPENSE CLASSIFICATION OVERRIDES (Page 10)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth().testTag("sms_expense_classification_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sms_expense_class_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.sms_expense_class_sub),
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        if (config.expenseClassifications.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    viewModel.updateSmsSensorConfig { copy(expenseClassifications = emptyMap()) }
                                }
                            ) {
                                Text(stringResource(R.string.action_reset), fontSize = 12.sp)
                            }
                        }
                    }

                    val availableCats = remember(expenseCatalogCategories) {
                        expenseCatalogCategories.ifEmpty {
                            com.example.domain.CategoryRegistry.expenseCategories.entries.map { (catName, subs) ->
                                com.example.domain.catalog.CatalogCategoryItem(
                                    name = catName, type = "EXPENSE", iconKey = "other", colorHex = "#334155",
                                    isHidden = false, isCustom = false, isProtectedOthers = false, isProtectedFees = false, entryCount = 0,
                                    subcategories = subs.map { s ->
                                        com.example.domain.catalog.CatalogSubcategoryItem(s, catName, "EXPENSE", "other", "#334155", false, 0)
                                    }
                                )
                            }
                        }
                    }

                    com.example.domain.SmsExpenseClassificationKey.entries.forEach { key ->
                        val saved = config.expenseClassifications[key.id]
                        val defaultCat = availableCats.firstOrNull { it.name.equals(key.defaultCategory, ignoreCase = true) }?.name ?: "Others"
                        val activeCat = saved?.category?.takeIf { c -> availableCats.any { it.name.equals(c, ignoreCase = true) } } ?: defaultCat
                        val activeCatObj = availableCats.firstOrNull { it.name.equals(activeCat, ignoreCase = true) }
                        val availableSubs = activeCatObj?.subcategories?.map { it.name }.orEmpty()
                        val defaultSub = availableSubs.firstOrNull { it.equals(key.defaultSubcategory, ignoreCase = true) } ?: ""
                        val activeSub = saved?.subcategory ?: defaultSub

                        var catExpanded by remember(key.id) { mutableStateOf(false) }
                        var subExpanded by remember(key.id) { mutableStateOf(false) }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = key.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        OutlinedCard(
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { catExpanded = true }
                                                .testTag("sms_class_cat_${key.id.lowercase(Locale.ROOT)}")
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = activeCat,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        DropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                                            availableCats.forEach { catItem ->
                                                DropdownMenuItem(
                                                    text = { Text(catItem.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    onClick = {
                                                        val firstSub = catItem.subcategories.firstOrNull()?.name ?: ""
                                                        viewModel.updateSmsSensorConfig {
                                                            copy(
                                                                expenseClassifications = expenseClassifications +
                                                                    (key.id to com.example.domain.SmsExpenseClassification(catItem.name, firstSub))
                                                            )
                                                        }
                                                        catExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Box(modifier = Modifier.weight(1f)) {
                                        OutlinedCard(
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = availableSubs.isNotEmpty()) { subExpanded = true }
                                                .testTag("sms_class_sub_${key.id.lowercase(Locale.ROOT)}")
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = activeSub.ifBlank { stringResource(R.string.label_general) },
                                                    fontSize = 11.5.sp,
                                                    color = if (activeSub.isBlank()) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        DropdownMenu(expanded = subExpanded, onDismissRequest = { subExpanded = false }) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.sms_none_general)) },
                                                onClick = {
                                                    viewModel.updateSmsSensorConfig {
                                                        copy(
                                                            expenseClassifications = expenseClassifications +
                                                                (key.id to com.example.domain.SmsExpenseClassification(activeCat, ""))
                                                        )
                                                    }
                                                    subExpanded = false
                                                }
                                            )
                                            availableSubs.forEach { subName ->
                                                DropdownMenuItem(
                                                    text = { Text(subName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    onClick = {
                                                        viewModel.updateSmsSensorConfig {
                                                            copy(
                                                                expenseClassifications = expenseClassifications +
                                                                    (key.id to com.example.domain.SmsExpenseClassification(activeCat, subName))
                                                            )
                                                        }
                                                        subExpanded = false
                                                    }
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

        // 3. TRUSTED SENDERS WHITELIST SETTINGS
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                                text = stringResource(R.string.sms_trusted_senders_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    if (config.filterBySenders) R.string.sms_trusted_senders_on else R.string.sms_trusted_senders_off
                                ),
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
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
                            text = stringResource(R.string.sms_allowed_senders_count, config.allowedSenders.size),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )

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
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, sender),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = colorScheme.primaryContainer,
                                        selectedLabelColor = colorScheme.onPrimaryContainer,
                                        selectedTrailingIconColor = colorScheme.onPrimaryContainer
                                    ),
                                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f))
                                )
                            }
                        }

                        // Add Custom Sender Field (>= 56dp height)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newSenderInput,
                                onValueChange = { newSenderInput = it },
                                placeholder = { Text(stringResource(R.string.sms_add_sender_hint), fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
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
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreenPrimary,
                                    contentColor = PureWhite
                                ),
                                modifier = Modifier.height(56.dp)
                            ) {
                                Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                            }
                        }

                        TextButton(
                            onClick = { viewModel.resetAllowedSendersToDefault() },
                            colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.sms_reset_senders), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 4. DETECTION TRIGGERS & KEYWORDS
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                                text = stringResource(R.string.sms_rules_header),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.sms_rules_sub),
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Income Keywords
                    Text(stringResource(R.string.sms_income_kw_title), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = financeColors.positive)
                    if (config.incomeKeywords.isEmpty()) {
                        Text(stringResource(R.string.sms_no_income_kw), fontSize = 11.sp, color = financeColors.warning)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.incomeKeywords.forEach { kw ->
                                InputChip(
                                    selected = true,
                                    onClick = { keywordPendingRemoval = "INCOME" to kw },
                                    label = { Text(kw, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, kw),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    },
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = financeColors.positiveContainer,
                                        selectedLabelColor = colorScheme.onPrimaryContainer,
                                        selectedTrailingIconColor = colorScheme.onPrimaryContainer
                                    ),
                                    border = BorderStroke(1.dp, financeColors.positive.copy(alpha = 0.35f))
                                )
                            }
                        }
                    }

                    // Inline Add Income Keyword Field
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newIncomeKeywordInput,
                            onValueChange = { newIncomeKeywordInput = it },
                            placeholder = { Text(stringResource(R.string.sms_add_income_kw_hint), fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_income_keyword_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                if (newIncomeKeywordInput.isNotBlank()) {
                                    viewModel.addIncomeKeyword(newIncomeKeywordInput)
                                    newIncomeKeywordInput = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            modifier = Modifier.height(56.dp)
                        ) {
                            Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Expense Keywords
                    Text(stringResource(R.string.sms_expense_kw_title), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = financeColors.expense)
                    if (config.expenseKeywords.isEmpty()) {
                        Text(stringResource(R.string.sms_no_expense_kw), fontSize = 11.sp, color = financeColors.warning)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.expenseKeywords.forEach { kw ->
                                InputChip(
                                    selected = true,
                                    onClick = { keywordPendingRemoval = "EXPENSE" to kw },
                                    label = { Text(kw, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, kw),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    },
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = financeColors.expenseContainer,
                                        selectedLabelColor = financeColors.expense,
                                        selectedTrailingIconColor = financeColors.expense
                                    ),
                                    border = BorderStroke(1.dp, financeColors.expense.copy(alpha = 0.35f))
                                )
                            }
                        }
                    }

                    // Inline Add Expense Keyword Field
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newExpenseKeywordInput,
                            onValueChange = { newExpenseKeywordInput = it },
                            placeholder = { Text(stringResource(R.string.sms_add_expense_kw_hint), fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_expense_keyword_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                if (newExpenseKeywordInput.isNotBlank()) {
                                    viewModel.addExpenseKeyword(newExpenseKeywordInput)
                                    newExpenseKeywordInput = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            modifier = Modifier.height(56.dp)
                        ) {
                            Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                        }
                    }

                    TextButton(
                        onClick = {
                            viewModel.updateSmsSensorConfig {
                                copy(
                                    incomeKeywords = SmsSensorConfig.defaultIncomeKeywords,
                                    expenseKeywords = SmsSensorConfig.defaultExpenseKeywords
                                )
                            }
                            Toast.makeText(
                                context,
                                LanguageService.getLocalizedString(context, R.string.sms_kw_reset_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("reset_keywords_default_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.sms_reset_kw_btn), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Custom Required Keyword in Message
                    Text(stringResource(R.string.sms_must_contain_title), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    if (config.customRequiredKeywords.isEmpty()) {
                        Text(stringResource(R.string.sms_no_must_contain), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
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
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, kw),
                                            modifier = Modifier.size(12.dp)
                                        )
                                    },
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = colorScheme.surfaceVariant,
                                        selectedLabelColor = colorScheme.onSurface,
                                        selectedTrailingIconColor = colorScheme.onSurfaceVariant
                                    )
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
                            placeholder = { Text(stringResource(R.string.sms_require_kw_hint), fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp),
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SlateGrey700,
                                contentColor = PureWhite
                            ),
                            modifier = Modifier.height(56.dp)
                        ) {
                            Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 4B. USER NAMES & INCOME SOURCES & MERCHANT MEMORY
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_personal_rules_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.sms_personal_header),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface
                    )

                    // USER_NAMES
                    Text(
                        text = stringResource(R.string.sms_your_names_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    if (config.userNames.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.userNames.forEach { name ->
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeUserName(name) },
                                    label = { Text(name, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, name),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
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
                            value = newUserNameInput,
                            onValueChange = { newUserNameInput = it },
                            placeholder = { Text(stringResource(R.string.sms_your_name_hint), fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_user_name_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                if (newUserNameInput.isNotBlank()) {
                                    viewModel.addUserName(newUserNameInput)
                                    newUserNameInput = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                            modifier = Modifier.height(56.dp)
                        ) {
                            Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // INCOME_SOURCES
                    Text(
                        text = stringResource(R.string.sms_income_sources_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = financeColors.positive
                    )
                    if (config.incomeSources.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.incomeSources.forEach { src ->
                                val mapped = config.incomeSourceGroups[src.lowercase(Locale.ROOT)]
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeIncomeSource(src) },
                                    label = {
                                        Text(
                                            text = if (!mapped.isNullOrBlank()) "$src → $mapped" else src,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, src),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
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
                            value = newIncomeSourceInput,
                            onValueChange = { newIncomeSourceInput = it },
                            placeholder = { Text(stringResource(R.string.sms_payer_hint), fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_income_source_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                if (newIncomeSourceInput.isNotBlank()) {
                                    viewModel.addIncomeSource(newIncomeSourceInput, newIncomeSourceGroup)
                                    newIncomeSourceInput = ""
                                    newIncomeSourceGroup = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                            modifier = Modifier.height(56.dp)
                        ) {
                            Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedTextField(
                        value = newIncomeSourceGroup,
                        onValueChange = { newIncomeSourceGroup = it },
                        placeholder = { Text(stringResource(R.string.sms_opt_income_cat_hint), fontSize = 11.5.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    if (config.merchantMemory.isNotEmpty()) {
                        HorizontalDivider(color = financeColors.cardBorder)
                        Text(
                            text = stringResource(R.string.sms_merchant_memory_title, config.merchantMemory.size),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.merchantMemory.forEach { (merchant, cat) ->
                                InputChip(
                                    selected = false,
                                    onClick = { viewModel.removeMerchantMemory(merchant) },
                                    label = { Text("$merchant → $cat", fontSize = 11.sp) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.sms_forget_cd, merchant),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. INTERACTIVE LIVE SMS SENSOR TEST SIMULATOR
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, financeColors.heroCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_sensor_test_simulator")
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, tint = MintAccent)
                            Text(stringResource(R.string.sms_simulator_title), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PureWhite)
                        }
                        Surface(shape = RoundedCornerShape(6.dp), color = DarkNavyCard) {
                            Text(stringResource(R.string.sms_test_lab_badge), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MintAccent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }

                    Text(
                        text = "Simulate an incoming SMS from any mobile network or bank to test automatic detection of amount, sender/receiver, and Income/Expense categorization.",
                        fontSize = 11.5.sp,
                        color = SlateGrey300
                    )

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
                            label = { Text(stringResource(R.string.sms_preset_mpesa_exp), fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkNavyCard)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "TIGOPESA"
                                simSmsBody = "Umepokea TSh 80,000 kutoka kwa Sarah Mushi tarehe 30/09/2026. Kumbukumbu: 9A8D76. Salio jipya ni TSh 210,000."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text(stringResource(R.string.sms_preset_tigo_inc), fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkNavyCard)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "CRDB"
                                simSmsBody = "CRDB Alert: Your A/C *4829 has been debited by TZS 150,000 on 30-Sep at SHOPPERS SUPERMARKET. Bal: TZS 450,000."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text(stringResource(R.string.sms_preset_crdb_deb), fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkNavyCard)
                        )
                        SuggestionChip(
                            onClick = {
                                simSender = "BANK"
                                simSmsBody = "Direct Deposit: Acct credited with USD 2,500.00 from GLOBAL TECH CORP - SALARY."
                                simResult = viewModel.testParseSms(simSender, simSmsBody)
                            },
                            label = { Text(stringResource(R.string.sms_preset_salary), fontSize = 11.sp, color = PureWhite) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkNavyCard)
                        )
                    }

                    OutlinedTextField(
                        value = simSender,
                        onValueChange = { simSender = it },
                        label = { Text(stringResource(R.string.sms_sender_id_label), color = SlateGrey300) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = MintAccent,
                            unfocusedBorderColor = DarkNavyBorder,
                            focusedContainerColor = DarkNavyInputBg,
                            unfocusedContainerColor = DarkNavyInputBg
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = simSmsBody,
                        onValueChange = { simSmsBody = it },
                        label = { Text(stringResource(R.string.sms_content_label), color = SlateGrey300) },
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = MintAccent,
                            unfocusedBorderColor = DarkNavyBorder,
                            focusedContainerColor = DarkNavyInputBg,
                            unfocusedContainerColor = DarkNavyInputBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                    )

                    Button(
                        onClick = {
                            simResult = viewModel.testParseSms(simSender, simSmsBody)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sms_sensor_run_test_button")
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.sms_run_analysis), fontWeight = FontWeight.Bold)
                    }

                    // Detection Results Panel
                    simResult?.let { res ->
                        val isIgnored = !res.isMatched || res.action == com.example.domain.SmsParseAction.IGNORE
                        val isFlagged = isIgnored || res.needsCheck
                        val borderColor = if (isFlagged) CrimsonExpense else MintAccent.copy(alpha = 0.55f)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isIgnored) CrimsonExpense.copy(alpha = 0.22f) else DarkNavyCard,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sms_sensor_test_result")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            imageVector = if (isFlagged) Icons.Default.Flag else Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = if (isFlagged) WarningAmberLightText else MintAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = when {
                                                isIgnored -> stringResource(R.string.sms_status_ignored)
                                                res.action == com.example.domain.SmsParseAction.MERGE -> stringResource(
                                                    R.string.sms_status_merge,
                                                    res.mergeWithId ?: 0L
                                                )
                                                res.needsCheck -> stringResource(R.string.sms_status_needs_check)
                                                else -> stringResource(R.string.sms_status_verified)
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (isFlagged) WarningAmberLightText else MintAccent
                                        )
                                    }

                                    if (!isIgnored) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = when (res.type.uppercase(Locale.ROOT)) {
                                                "INCOME" -> ForestGreenPrimary
                                                "TRANSFER" -> ClassificationIncomeBlue
                                                else -> CrimsonExpense
                                            }
                                        ) {
                                            Text(
                                                text = when (res.type.uppercase(Locale.ROOT)) {
                                                    "INCOME" -> stringResource(R.string.type_income)
                                                    "TRANSFER" -> stringResource(R.string.type_transfer)
                                                    else -> stringResource(R.string.type_expense)
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = PureWhite,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                if (!isIgnored) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(stringResource(R.string.sms_detected_amount), fontSize = 11.sp, color = SlateGrey300)
                                            Text(
                                                text = CurrencyService.formatDisplayAmount(res.amount, res.currency),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite
                                            )
                                            if (res.fee > 0.0) {
                                                Text(
                                                    text = stringResource(
                                                        R.string.label_fee_amount,
                                                        CurrencyService.formatDisplayAmount(res.fee, res.currency)
                                                    ),
                                                    fontSize = 11.sp,
                                                    color = SlateGrey200
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = when (res.type) {
                                                    "INCOME" -> stringResource(R.string.sms_sender_source)
                                                    "TRANSFER" -> stringResource(R.string.sms_transfer_party)
                                                    else -> stringResource(R.string.sms_receiver_payee)
                                                },
                                                fontSize = 11.sp,
                                                color = SlateGrey300
                                            )
                                            Text(
                                                text = res.counterpartyName.ifBlank { stringResource(R.string.sms_unknown) },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite
                                            )
                                            if (res.provider.isNotBlank()) {
                                                Text(text = res.provider, fontSize = 10.5.sp, color = SlateGrey300)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(R.string.acc_detail_category_val, res.category),
                                            fontSize = 12.sp,
                                            color = SlateGrey200
                                        )
                                        if (res.referenceCode.isNotBlank()) {
                                            Text(
                                                text = stringResource(R.string.label_ref_code, res.referenceCode),
                                                fontSize = 12.sp,
                                                color = SlateGrey300
                                            )
                                        }
                                    }

                                    if (res.note.isNotBlank()) {
                                        Text(
                                            text = stringResource(R.string.sms_note_val, res.note),
                                            fontSize = 11.sp,
                                            color = SlateGrey200
                                        )
                                    }
                                    if (res.balanceAfter != null) {
                                        val balText = stringResource(
                                            R.string.sms_balance_after_val,
                                            CurrencyService.formatDisplayAmount(res.balanceAfter, res.currency)
                                        )
                                        val gapText = res.balanceGap?.takeIf { kotlin.math.abs(it) > 0.01 }?.let {
                                            "  " + stringResource(
                                                R.string.sms_gap_short,
                                                CurrencyService.formatDisplayAmount(it, res.currency)
                                            )
                                        } ?: ""
                                        Text(
                                            text = balText + gapText,
                                            fontSize = 11.sp,
                                            color = if (res.balanceGap != null && kotlin.math.abs(res.balanceGap) > 0.01) WarningAmberLightText else SlateGrey200
                                        )
                                    }
                                    if (res.possibleDuplicateOf != null) {
                                        Text(
                                            text = stringResource(R.string.sms_possible_dup_short, res.possibleDuplicateOf),
                                            fontSize = 11.sp,
                                            color = WarningAmberLightText
                                        )
                                    }
                                    if (res.checkNote.isNotBlank()) {
                                        Text(
                                            text = stringResource(R.string.sms_check_val, res.checkNote),
                                            fontSize = 11.sp,
                                            color = WarningAmberLightText
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.sms_confidence_val, (res.confidence * 100).toInt()),
                                        fontSize = 10.5.sp,
                                        color = SlateGrey300
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Button(
                                        onClick = {
                                            viewModel.ingestAutoDetectedTransaction(res, simSmsBody)
                                            Toast.makeText(
                                                context,
                                                LanguageService.getLocalizedString(context, R.string.sms_saved_auto_toast),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MintAccent,
                                            contentColor = MintAccent.contrastingInk()
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sms_sensor_ingest_test_button")
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (res.action == com.example.domain.SmsParseAction.MERGE) {
                                                    R.string.sms_apply_merge_btn
                                                } else {
                                                    R.string.sms_save_ingest_btn
                                                }
                                            ),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.sms_reason_val, res.reason),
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

        // 6. RECENT AUTO-DETECTED ENTRIES
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sms_recent_header),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurfaceVariant,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = stringResource(R.string.sms_found_count, autoTransactions.size),
                    fontSize = 11.sp,
                    color = colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (autoTransactions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Inbox, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                        Text(stringResource(R.string.sms_no_auto_entries), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colorScheme.onSurface)
                        Text(
                            text = stringResource(R.string.sms_no_auto_entries_sub),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(autoTransactions, key = { it.id }) { tx ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { transactionToEdit = tx }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = tx.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (tx.needsCheck) financeColors.expenseContainer else financeColors.positiveContainer
                                ) {
                                    Icon(
                                        imageVector = if (tx.needsCheck) Icons.Default.Flag else Icons.Default.Bolt,
                                        contentDescription = stringResource(
                                            if (tx.needsCheck) R.string.label_needs_check else R.string.label_auto_verified
                                        ),
                                        tint = if (tx.needsCheck) financeColors.expense else financeColors.positive,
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
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text("•", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    text = LanguageService.formatLocalizedDate(tx.dateMillis, "MMM dd, HH:mm", currentLanguage),
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        val txTypeUpper = tx.type.uppercase(Locale.ROOT)
                        val amountPrefix = when (txTypeUpper) {
                            "EXPENSE" -> "- "
                            "TRANSFER" -> "↔ "
                            else -> "+ "
                        }
                        val amountColor = when (txTypeUpper) {
                            "EXPENSE" -> financeColors.expense
                            "TRANSFER" -> financeColors.income
                            else -> financeColors.positive
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = amountPrefix + CurrencyService.formatDisplayAmount(tx.amount, tx.currency),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = amountColor
                            )

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { transactionToEdit = tx }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                                    Text(stringResource(R.string.sms_correct_btn), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // CONFIRMATION DIALOG: REMOVE SMS KEYWORD
    keywordPendingRemoval?.let { (kind, kw) ->
        val isIncome = kind == "INCOME"
        val kindLabel = stringResource(if (isIncome) R.string.type_income else R.string.type_expense)
        AlertDialog(
            onDismissRequest = { keywordPendingRemoval = null },
            title = {
                Text(
                    text = stringResource(R.string.sms_remove_kw_title, kindLabel),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.sms_remove_kw_body, kw, kindLabel),
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isIncome) viewModel.removeIncomeKeyword(kw) else viewModel.removeExpenseKeyword(kw)
                        keywordPendingRemoval = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.next_exp_remove), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { keywordPendingRemoval = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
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
