package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEntryCorrectionDialog(
    transaction: TransactionEntity,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        amount: Double,
        type: String,
        category: String,
        subcategory: String,
        fromAccountId: Long?,
        toAccountId: Long?,
        notes: String,
        description: String
    ) -> Unit,
    onRequestSplit: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var type by remember { mutableStateOf(transaction.type.uppercase()) }
    var title by remember { mutableStateOf(transaction.title) }
    var amountText by remember { mutableStateOf(transaction.amount.toString()) }
    var category by remember { mutableStateOf(transaction.category) }
    var subcategory by remember { mutableStateOf(transaction.subcategory) }
    var notes by remember { mutableStateOf(transaction.notes) }
    var description by remember { mutableStateOf(transaction.rawSharedText ?: "") }

    // Account state: for Expense/Income we have a single primary account; for Transfer we have From and To.
    var fromAccountId by remember {
        mutableStateOf(transaction.fromAccountId ?: accounts.firstOrNull()?.id)
    }
    var toAccountId by remember {
        mutableStateOf(
            transaction.toAccountId ?: accounts.getOrNull(1)?.id ?: accounts.firstOrNull()?.id
        )
    }

    // Modal state for pickers
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showSubcategoryPicker by remember { mutableStateOf(false) }
    var showFromAccountPicker by remember { mutableStateOf(false) }
    var showToAccountPicker by remember { mutableStateOf(false) }
    var showSingleAccountPicker by remember { mutableStateOf(false) }

    // Colors matching screenshot
    val darkCardBackground = Color(0xFF071422)
    val fieldBackground = Color(0xFF0B1A2A)
    val fieldBorderColor = Color(0xFF1E3A5F)
    val mintAccent = Color(0xFF00E599)
    val textWhite = Color.White
    val textGrey = Color(0xFF94A3B8)
    val textMuted = Color(0xFF64748B)
    val expenseRed = Color(0xFFEF4444)

    // Subcategory options derived from CategoryRegistry
    val availableSubcategories = remember(category, type) {
        if (type == "TRANSFER") {
            listOf("Internal Transfer", "Bank to Mobile", "Mobile to Bank", "P2P Payment", "ATM Cash-Out", "Merchant Lipa")
        } else {
            CategoryRegistry.getDefaultSubcategories(category).ifEmpty {
                CategoryRegistry.getOrderedSubcategories(category, context)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .imePadding()
                .padding(vertical = 12.dp)
                .testTag("correct_auto_entry_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = darkCardBackground,
            border = BorderStroke(1.5.dp, mintAccent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // 1. TOP HEADER: "Correct Auto Entry" + Pill Badge ⚡ AUTO + Close Button ✕
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.auto_correct_title),
                            color = textWhite,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        val flagBg = if (transaction.needsCheck) Color(0xFFFEE2E2) else Color(0xFF86EFAC)
                        val flagInk = if (transaction.needsCheck) Color(0xFF991B1B) else Color(0xFF064E3B)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = flagBg
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = if (transaction.needsCheck) Icons.Default.Flag else Icons.Default.Bolt,
                                    contentDescription = if (transaction.needsCheck) stringResource(R.string.label_needs_check) else stringResource(R.string.label_auto_verified),
                                    tint = flagInk,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(if (transaction.needsCheck) R.string.badge_check else R.string.badge_auto),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = flagInk
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp).testTag("dialog_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = textGrey,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 2. TOP CENTER TOGGLE (Expense | Transfer Center Circle | Income)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Outer Toggle Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C2237))
                            .border(BorderStroke(1.dp, Color(0xFF1E3A5F)), RoundedCornerShape(12.dp))
                            .padding(2.dp)
                    ) {
                        // Expense Button
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable {
                                    type = "EXPENSE"
                                }
                                .testTag("type_toggle_expense"),
                            shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                            color = if (type == "EXPENSE") expenseRed else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = if (type == "EXPENSE") textWhite else textGrey,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.type_expense),
                                    color = if (type == "EXPENSE") textWhite else textGrey,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Middle Gap for the Floating Center Circle
                        Spacer(modifier = Modifier.width(42.dp))

                        // Income Button
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable {
                                    type = "INCOME"
                                }
                                .testTag("type_toggle_income"),
                            shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp, topStart = 4.dp, bottomStart = 4.dp),
                            color = if (type == "INCOME") mintAccent else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                    contentDescription = null,
                                    tint = if (type == "INCOME") Color(0xFF06281E) else textGrey,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.type_income),
                                    color = if (type == "INCOME") Color(0xFF06281E) else textGrey,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Floating Center Transfer Toggle Button
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable {
                                type = if (type == "TRANSFER") "EXPENSE" else "TRANSFER"
                            }
                            .testTag("type_toggle_transfer_center"),
                        shape = CircleShape,
                        color = if (type == "TRANSFER") mintAccent else darkCardBackground,
                        border = BorderStroke(1.5.dp, mintAccent)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = stringResource(R.string.auto_correct_change_transfer),
                                tint = if (type == "TRANSFER") Color(0xFF06281E) else mintAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                if (type == "TRANSFER") {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.auto_correct_transfer_mode),
                        color = mintAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3. SCROLLABLE FORM FIELDS
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (transaction.needsCheck || transaction.balanceGap != null || transaction.possibleDuplicateOf != null || transaction.referenceCode.isNotBlank()) {
                        val isFlagged = transaction.needsCheck || (transaction.balanceGap != null && kotlin.math.abs(transaction.balanceGap) > 0.01) || transaction.possibleDuplicateOf != null
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isFlagged) Color(0xFF3F1215) else Color(0xFF0B2E22),
                            border = BorderStroke(1.dp, if (isFlagged) expenseRed else mintAccent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        imageVector = if (isFlagged) Icons.Default.Flag else Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = if (isFlagged) expenseRed else mintAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isFlagged) stringResource(R.string.auto_correct_needs_review) else stringResource(R.string.auto_correct_verified_sms),
                                        color = if (isFlagged) Color(0xFFFCA5A5) else mintAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                if (transaction.checkNote.isNotBlank()) {
                                    Text(text = transaction.checkNote, color = textWhite, fontSize = 11.5.sp)
                                }
                                if (transaction.balanceGap != null && kotlin.math.abs(transaction.balanceGap) > 0.01) {
                                    Text(
                                        text = stringResource(
                                            R.string.records_balance_gap,
                                            transaction.currency,
                                            String.format(java.util.Locale.US, "%,.2f", transaction.balanceGap)
                                        ),
                                        color = Color(0xFFFCA5A5),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (transaction.possibleDuplicateOf != null) {
                                    Text(
                                        text = stringResource(R.string.records_possible_duplicate, transaction.possibleDuplicateOf),
                                        color = Color(0xFFFCA5A5),
                                        fontSize = 11.sp
                                    )
                                }
                                val refPart = transaction.referenceCode.takeIf { it.isNotBlank() }?.let {
                                    stringResource(R.string.label_ref_code, it)
                                }
                                val feePart = transaction.transferRateOrFee.takeIf { it > 0.0 }?.let {
                                    stringResource(
                                        R.string.label_fee_amount,
                                        "${transaction.currency} ${String.format(java.util.Locale.US, "%,.2f", it)}"
                                    )
                                }
                                val metaLine = listOfNotNull(
                                    transaction.provider.takeIf { it.isNotBlank() },
                                    refPart,
                                    feePart
                                ).joinToString(" • ")
                                if (metaLine.isNotBlank()) {
                                    Text(text = metaLine, color = textGrey, fontSize = 10.5.sp)
                                }
                                Text(
                                    text = stringResource(R.string.auto_correct_remembers_merchant),
                                    color = textMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    // Field 1: Title / Counterparty Name
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.auto_correct_title_label)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PersonOutline,
                                contentDescription = null,
                                tint = textGrey,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (title.isNotEmpty()) {
                                IconButton(onClick = { title = "" }, modifier = Modifier.size(40.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = textGrey,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = mintAccent,
                            unfocusedBorderColor = fieldBorderColor,
                            focusedContainerColor = fieldBackground,
                            unfocusedContainerColor = fieldBackground,
                            focusedTextColor = textWhite,
                            unfocusedTextColor = textWhite,
                            focusedLabelColor = mintAccent,
                            unfocusedLabelColor = textGrey
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auto_entry_title_field")
                    )

                    // Field 2: Amount (Currency) with single-decimal validation
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { input ->
                            val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                            val dotIdx = filtered.indexOf('.')
                            amountText = if (dotIdx >= 0) {
                                filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                            } else {
                                filtered
                            }
                        },
                        label = { Text(stringResource(R.string.records_amount_currency, transaction.currency)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Savings,
                                contentDescription = null,
                                tint = textGrey,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = mintAccent,
                            unfocusedBorderColor = fieldBorderColor,
                            focusedContainerColor = fieldBackground,
                            unfocusedContainerColor = fieldBackground,
                            focusedTextColor = textWhite,
                            unfocusedTextColor = textWhite,
                            focusedLabelColor = mintAccent,
                            unfocusedLabelColor = textGrey
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auto_entry_amount_field")
                    )

                    // Field 3: Category
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.label_category)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.GridView,
                                    contentDescription = null,
                                    tint = textGrey,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.split_pick_category),
                                    tint = textGrey
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = mintAccent,
                                unfocusedBorderColor = fieldBorderColor,
                                focusedContainerColor = fieldBackground,
                                unfocusedContainerColor = fieldBackground,
                                focusedTextColor = textWhite,
                                unfocusedTextColor = textWhite,
                                focusedLabelColor = mintAccent,
                                unfocusedLabelColor = textGrey
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCategoryPicker = true }
                                .testTag("auto_entry_category_field")
                        )
                        // Invisible click overlay for the read-only box
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { showCategoryPicker = true }
                        )
                    }

                    // Field 4: Sub Category (real placeholder instead of fake value string)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = subcategory,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.label_subcategory)) },
                            placeholder = { Text("${stringResource(R.string.action_select)} ${stringResource(R.string.label_subcategory)}", color = textGrey) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.LocalOffer,
                                    contentDescription = null,
                                    tint = textGrey,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.label_subcategory),
                                    tint = textGrey
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = mintAccent,
                                unfocusedBorderColor = fieldBorderColor,
                                focusedContainerColor = fieldBackground,
                                unfocusedContainerColor = fieldBackground,
                                focusedTextColor = textWhite,
                                unfocusedTextColor = textWhite,
                                focusedLabelColor = mintAccent,
                                unfocusedLabelColor = textGrey
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSubcategoryPicker = true }
                                .testTag("auto_entry_subcategory_field")
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { showSubcategoryPicker = true }
                        )
                    }

                    // Field 5: Account Selection
                    if (type == "TRANSFER") {
                        // From Account
                        val fromAccountName = accounts.find { it.id == fromAccountId }?.name
                            ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_account)}"
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = fromAccountName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("${stringResource(R.string.label_from)} ${stringResource(R.string.label_account)}") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalance,
                                        contentDescription = null,
                                        tint = textGrey,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = textGrey)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = mintAccent,
                                    unfocusedBorderColor = fieldBorderColor,
                                    focusedContainerColor = fieldBackground,
                                    unfocusedContainerColor = fieldBackground,
                                    focusedTextColor = textWhite,
                                    unfocusedTextColor = textWhite,
                                    focusedLabelColor = mintAccent,
                                    unfocusedLabelColor = textGrey
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("from_account_field")
                            )
                            Box(modifier = Modifier.matchParentSize().clickable { showFromAccountPicker = true })
                        }

                        // To Account
                        val toAccountName = accounts.find { it.id == toAccountId }?.name
                            ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_to_account)}"
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = toAccountName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.label_to_account)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = textGrey,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = textGrey)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = mintAccent,
                                    unfocusedBorderColor = fieldBorderColor,
                                    focusedContainerColor = fieldBackground,
                                    unfocusedContainerColor = fieldBackground,
                                    focusedTextColor = textWhite,
                                    unfocusedTextColor = textWhite,
                                    focusedLabelColor = mintAccent,
                                    unfocusedLabelColor = textGrey
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("to_account_field")
                            )
                            Box(modifier = Modifier.matchParentSize().clickable { showToAccountPicker = true })
                        }
                    } else {
                        // Single Account for Expense or Income
                        val currentAccountId = if (type == "EXPENSE") fromAccountId else toAccountId
                        val accountName = accounts.find { it.id == currentAccountId }?.name
                            ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_account)}"
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = accountName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(if (type == "EXPENSE") stringResource(R.string.label_paying_account) else stringResource(R.string.label_receiving_account)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalance,
                                        contentDescription = null,
                                        tint = textGrey,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = textGrey)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = mintAccent,
                                    unfocusedBorderColor = fieldBorderColor,
                                    focusedContainerColor = fieldBackground,
                                    unfocusedContainerColor = fieldBackground,
                                    focusedTextColor = textWhite,
                                    unfocusedTextColor = textWhite,
                                    focusedLabelColor = mintAccent,
                                    unfocusedLabelColor = textGrey
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("single_account_field")
                            )
                            Box(modifier = Modifier.matchParentSize().clickable { showSingleAccountPicker = true })
                        }
                    }

                    // Field 6: Notes / Sensor Info
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(stringResource(R.string.auto_correct_notes_label)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = textGrey,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        minLines = 1,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = mintAccent,
                            unfocusedBorderColor = fieldBorderColor,
                            focusedContainerColor = fieldBackground,
                            unfocusedContainerColor = fieldBackground,
                            focusedTextColor = textWhite,
                            unfocusedTextColor = textWhite,
                            focusedLabelColor = mintAccent,
                            unfocusedLabelColor = textGrey
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auto_entry_notes_field")
                    )

                    // Field 7: Description
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(stringResource(R.string.label_description)) },
                        placeholder = { Text(stringResource(R.string.auto_correct_desc_hint), color = textGrey) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = textGrey,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = mintAccent,
                            unfocusedBorderColor = fieldBorderColor,
                            focusedContainerColor = fieldBackground,
                            unfocusedContainerColor = fieldBackground,
                            focusedTextColor = textWhite,
                            unfocusedTextColor = textWhite,
                            focusedLabelColor = mintAccent,
                            unfocusedLabelColor = textGrey
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auto_entry_description_field")
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 4. BOTTOM ACTION BUTTONS: Cancel (Outlined Mint) | Save Corrections (Filled Mint)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("auto_entry_cancel_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, mintAccent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = mintAccent
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = mintAccent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            val parsedAmt = amountText.toDoubleOrNull() ?: transaction.amount
                            val fromAcc = if (type == "INCOME") null else fromAccountId
                            val toAcc = if (type == "EXPENSE") null else toAccountId
                            onSave(
                                title,
                                parsedAmt,
                                type,
                                category,
                                subcategory,
                                fromAcc,
                                toAcc,
                                notes,
                                description
                            )
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .height(50.dp)
                            .testTag("auto_entry_save_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mintAccent,
                            contentColor = Color(0xFF06281E)
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.auto_correct_save_btn),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF06281E),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (onRequestSplit != null && transaction.type.equals("EXPENSE", ignoreCase = true)) {
                    OutlinedButton(
                        onClick = onRequestSplit,
                        border = BorderStroke(1.dp, mintAccent.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = mintAccent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                            .heightIn(min = 48.dp)
                            .testTag("auto_entry_split_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CallSplit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.auto_correct_split_btn), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // Modal Pickers
    if (showCategoryPicker) {
        val categoryOptions = remember(type) {
            when (type) {
                "TRANSFER" -> listOf("Mobile Money Transfer", "Bank Transfer", "Wallet Transfer", "Cash Deposit", "Cash Withdrawal", "P2P Payment", "Other Transfer")
                "INCOME" -> CategoryRegistry.getOrderedIncomeCategories(context)
                else -> CategoryRegistry.getOrderedExpenseCategories(context)
            }
        }
        AlertDialog(
            onDismissRequest = { showCategoryPicker = false },
            title = { Text(stringResource(R.string.split_pick_category), fontWeight = FontWeight.Bold, color = textWhite) },
            containerColor = darkCardBackground,
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    categoryOptions.forEach { cat ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable {
                                    category = cat
                                    subcategory = ""
                                    showCategoryPicker = false
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = if (category == cat) Color(0xFF0C2A44) else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cat,
                                    color = if (category == cat) mintAccent else textWhite,
                                    fontWeight = if (category == cat) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.5.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoryPicker = false }) {
                    Text(stringResource(R.string.action_close), color = mintAccent)
                }
            }
        )
    }

    if (showSubcategoryPicker) {
        var customSubInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubcategoryPicker = false },
            title = { Text("${stringResource(R.string.action_select)} ${stringResource(R.string.label_subcategory)}", fontWeight = FontWeight.Bold, color = textWhite) },
            containerColor = darkCardBackground,
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    if (availableSubcategories.isNotEmpty()) {
                        availableSubcategories.forEach { sub ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        subcategory = sub
                                        showSubcategoryPicker = false
                                    },
                                shape = RoundedCornerShape(8.dp),
                                color = if (subcategory == sub) Color(0xFF0C2A44) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sub,
                                        color = if (subcategory == sub) mintAccent else textWhite,
                                        fontWeight = if (subcategory == sub) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Custom subcategory input
                    Text(stringResource(R.string.auto_correct_custom_sub_hint), fontSize = 12.sp, color = textGrey)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = customSubInput,
                        onValueChange = { customSubInput = it },
                        label = { Text(stringResource(R.string.auto_correct_custom_sub_label)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = mintAccent,
                            unfocusedBorderColor = fieldBorderColor,
                            focusedContainerColor = fieldBackground,
                            unfocusedContainerColor = fieldBackground,
                            focusedTextColor = textWhite,
                            unfocusedTextColor = textWhite,
                            focusedLabelColor = mintAccent,
                            unfocusedLabelColor = textGrey
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row {
                    if (customSubInput.isNotBlank()) {
                        Button(
                            onClick = {
                                subcategory = customSubInput.trim()
                                showSubcategoryPicker = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = mintAccent)
                        ) {
                            Text(stringResource(R.string.auto_correct_use_custom), color = Color(0xFF06281E))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    TextButton(onClick = { showSubcategoryPicker = false }) {
                        Text(stringResource(R.string.action_cancel), color = textGrey)
                    }
                }
            }
        )
    }

    if (showFromAccountPicker) {
        AccountSelectionDialog(
            title = "${stringResource(R.string.label_from)} ${stringResource(R.string.label_account)}",
            accounts = accounts,
            selectedId = fromAccountId,
            darkCardBackground = darkCardBackground,
            mintAccent = mintAccent,
            textWhite = textWhite,
            onSelect = {
                fromAccountId = it
                showFromAccountPicker = false
            },
            onDismiss = { showFromAccountPicker = false }
        )
    }

    if (showToAccountPicker) {
        AccountSelectionDialog(
            title = stringResource(R.string.label_to_account),
            accounts = accounts,
            selectedId = toAccountId,
            darkCardBackground = darkCardBackground,
            mintAccent = mintAccent,
            textWhite = textWhite,
            onSelect = {
                toAccountId = it
                showToAccountPicker = false
            },
            onDismiss = { showToAccountPicker = false }
        )
    }

    if (showSingleAccountPicker) {
        val currentAccountId = if (type == "EXPENSE") fromAccountId else toAccountId
        AccountSelectionDialog(
            title = if (type == "EXPENSE") stringResource(R.string.label_paying_account) else stringResource(R.string.label_receiving_account),
            accounts = accounts,
            selectedId = currentAccountId,
            darkCardBackground = darkCardBackground,
            mintAccent = mintAccent,
            textWhite = textWhite,
            onSelect = {
                if (type == "EXPENSE") {
                    fromAccountId = it
                } else {
                    toAccountId = it
                }
                showSingleAccountPicker = false
            },
            onDismiss = { showSingleAccountPicker = false }
        )
    }
}

@Composable
private fun AccountSelectionDialog(
    title: String,
    accounts: List<AccountEntity>,
    selectedId: Long?,
    darkCardBackground: Color,
    mintAccent: Color,
    textWhite: Color,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, color = textWhite, fontSize = 16.sp) },
        containerColor = darkCardBackground,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                accounts.forEach { acc ->
                    val isSelected = acc.id == selectedId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onSelect(acc.id) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) Color(0xFF0C2A44) else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = acc.name,
                                    color = if (isSelected) mintAccent else textWhite,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.5.sp
                                )
                                Text(
                                    text = "${acc.group} • ${acc.currency}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = mintAccent)
            }
        }
    )
}
