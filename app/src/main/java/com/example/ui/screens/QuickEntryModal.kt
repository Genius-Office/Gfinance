package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AccountEntity
import com.example.domain.CategoryRegistry
import com.example.domain.WidgetConfig
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

/**
 * Session storage for remembering floating Quick Entry window position across openings.
 */
object QuickEntrySessionState {
    var offsetX: Float = 0f
    var offsetY: Float = 0f
}

/**
 * Redesigned Quick Entry Content matching the modern reference layout:
 * - Header with App Logo, "Quick Entry", "GFinance Widget Shortcut", and Close button.
 * - Large segmented Expense / Income control with center Transfer button (⇄).
 * - Amount Card with currency badge and big numeric input.
 * - Quick Amount Presets (+1,000, +5,000, +10,000, +20,000, +50,000).
 * - Account and Category side-by-side dropdown selectors.
 * - Full-width Sub-Category selector.
 * - Separate Note and Description fields with icons and default note support.
 * - Date picker row + Instant Entry indicator.
 * - Save Entry / Save Transfer with smooth ~1-second success confirmation animation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEntryContent(
    widgetConfig: WidgetConfig,
    accounts: List<AccountEntity>,
    baseCurrency: String,
    onSaveFull: (
        amount: Double,
        type: String,
        title: String,
        category: String,
        subcategory: String,
        fromAccountId: Long?,
        toAccountId: Long?,
        note: String,
        description: String,
        dateMillis: Long
    ) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onHeaderDrag: ((Offset) -> Unit)? = null,
    initialDateMillis: Long? = null
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Modes & Types
    var isTransferMode by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf(widgetConfig.defaultEntryType) } // "EXPENSE" or "INCOME"

    // Amount State
    var amountText by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf(false) }

    // Notes & Description: Note pre-filled with default note if configured
    var noteText by remember {
        mutableStateOf(
            if (widgetConfig.useDefaultNote && widgetConfig.defaultNote.isNotBlank()) {
                widgetConfig.defaultNote
            } else {
                ""
            }
        )
    }
    var descriptionText by remember { mutableStateOf("") }

    // Accounts
    var selectedAccount by remember(accounts, widgetConfig.defaultAccountId) {
        mutableStateOf(
            accounts.find { it.id == widgetConfig.defaultAccountId }
                ?: accounts.firstOrNull()
        )
    }
    var selectedToAccount by remember(accounts, selectedAccount) {
        mutableStateOf(
            accounts.firstOrNull { it.id != selectedAccount?.id }
        )
    }
    var accountError by remember { mutableStateOf(false) }

    // Categories & Subcategories
    val availableCategories = remember(selectedType, isTransferMode) {
        if (isTransferMode) {
            listOf("Transfers & Movements")
        } else if (selectedType == "EXPENSE") {
            CategoryRegistry.getOrderedExpenseCategories(context)
        } else {
            CategoryRegistry.getOrderedIncomeCategories(context)
        }
    }

    var selectedCategory by remember(selectedType, isTransferMode, widgetConfig.defaultCategoryName) {
        mutableStateOf(
            if (isTransferMode) {
                "Transfers & Movements"
            } else if (availableCategories.contains(widgetConfig.defaultCategoryName)) {
                widgetConfig.defaultCategoryName
            } else {
                availableCategories.firstOrNull() ?: "General"
            }
        )
    }

    val availableSubcategories = remember(selectedCategory, selectedType, isTransferMode) {
        if (isTransferMode) {
            emptyList()
        } else {
            CategoryRegistry.getOrderedSubcategories(selectedCategory, context)
        }
    }

    var selectedSubcategory by remember(selectedCategory, availableSubcategories) {
        mutableStateOf(availableSubcategories.firstOrNull() ?: "")
    }

    // Date
    var selectedDateMillis by remember(initialDateMillis) {
        mutableLongStateOf(initialDateMillis ?: System.currentTimeMillis())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    // Dropdown visibility states
    var showAccountDropdown by remember { mutableStateOf(false) }
    var showToAccountDropdown by remember { mutableStateOf(false) }
    var showCategoryDropdown by remember { mutableStateOf(false) }
    var showSubcategoryDropdown by remember { mutableStateOf(false) }

    // Focus Requesters for intelligent automatic field navigation
    val focusRequesterAmount = remember { FocusRequester() }
    val focusRequesterNote = remember { FocusRequester() }
    val focusRequesterDescription = remember { FocusRequester() }

    // ~1-Second Saved Confirmation Animation State
    var showSavedAnimation by remember { mutableStateOf(false) }

    LaunchedEffect(showSavedAnimation) {
        if (showSavedAnimation) {
            delay(1000L)
            onDismiss()
        }
    }

    // Validation & Save Logic
    fun validateAndSave() {
        val cleanAmountStr = amountText.replace(",", "").trim()
        val parsedAmount = cleanAmountStr.toDoubleOrNull()
        if (parsedAmount == null || parsedAmount <= 0.0) {
            amountError = true
            Toast.makeText(context, "Please enter a valid amount", Toast.LENGTH_SHORT).show()
            focusRequesterAmount.requestFocus()
            return
        }

        if (selectedAccount == null) {
            accountError = true
            Toast.makeText(context, "Please select an account", Toast.LENGTH_SHORT).show()
            showAccountDropdown = true
            return
        }

        if (isTransferMode) {
            if (selectedToAccount == null || selectedToAccount?.id == selectedAccount?.id) {
                Toast.makeText(context, "Please select a different destination account", Toast.LENGTH_SHORT).show()
                showToAccountDropdown = true
                return
            }

            val transferTitle = "Transfer: ${selectedAccount?.name} → ${selectedToAccount?.name}"
            onSaveFull(
                parsedAmount,
                "TRANSFER",
                transferTitle,
                "Transfers & Movements",
                "",
                selectedAccount?.id,
                selectedToAccount?.id,
                noteText.trim(),
                descriptionText.trim(),
                selectedDateMillis
            )
            showSavedAnimation = true
        } else {
            val entryTitle = when {
                descriptionText.isNotBlank() -> descriptionText.trim()
                noteText.isNotBlank() -> noteText.trim()
                selectedSubcategory.isNotBlank() -> selectedSubcategory
                else -> selectedCategory
            }

            onSaveFull(
                parsedAmount,
                selectedType,
                entryTitle,
                selectedCategory,
                selectedSubcategory,
                selectedAccount?.id,
                if (selectedType == "INCOME") selectedAccount?.id else null,
                noteText.trim(),
                descriptionText.trim(),
                selectedDateMillis
            )
            showSavedAnimation = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(Color.White)
            .border(1.2.dp, Color(0xFFE2E8F0), RoundedCornerShape(26.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // -------------------------------------------------------------
            // 1. HEADER (Draggable handle area)
            // -------------------------------------------------------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onHeaderDrag != null) {
                            Modifier.pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onHeaderDrag(dragAmount)
                                }
                            }
                        } else Modifier
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF15803D), // Forest Green
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.TrendingUp,
                                contentDescription = "Quick Entry Icon",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Quick Entry",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "GFinance Widget Shortcut",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF15803D)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("quick_entry_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // -------------------------------------------------------------
            // 2. TRANSACTION TYPE SELECTOR (Expense ⇄ Income)
            // -------------------------------------------------------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_entry_type_selector"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Expense Button
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (!isTransferMode && selectedType == "EXPENSE") Color(0xFF15803D) else Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, if (!isTransferMode && selectedType == "EXPENSE") Color(0xFF15803D) else Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            isTransferMode = false
                            selectedType = "EXPENSE"
                        }
                        .testTag("quick_entry_expense_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = if (!isTransferMode && selectedType == "EXPENSE") Color.White else Color(0xFF334155),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Expense",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (!isTransferMode && selectedType == "EXPENSE") Color.White else Color(0xFF334155)
                        )
                    }
                }

                // Center Transfer Button (⇄)
                Surface(
                    shape = CircleShape,
                    color = if (isTransferMode) Color(0xFF15803D) else Color(0xFFF1F5F9),
                    border = BorderStroke(1.2.dp, if (isTransferMode) Color(0xFF15803D) else Color(0xFFCBD5E1)),
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable {
                            isTransferMode = !isTransferMode
                        }
                        .testTag("quick_entry_transfer_mode_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                            contentDescription = "Transfer Mode",
                            tint = if (isTransferMode) Color.White else Color(0xFF334155),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Income Button
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (!isTransferMode && selectedType == "INCOME") Color(0xFF15803D) else Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, if (!isTransferMode && selectedType == "INCOME") Color(0xFF15803D) else Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            isTransferMode = false
                            selectedType = "INCOME"
                        }
                        .testTag("quick_entry_income_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = if (!isTransferMode && selectedType == "INCOME") Color.White else Color(0xFF334155),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Income",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (!isTransferMode && selectedType == "INCOME") Color.White else Color(0xFF334155)
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // 3. AMOUNT FIELD
            // -------------------------------------------------------------
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF8FAFC),
                border = BorderStroke(1.2.dp, if (amountError) Color(0xFFEF4444) else Color(0xFFE2E8F0)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { focusRequesterAmount.requestFocus() }
                    .testTag("quick_entry_amount_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(1.2.dp, Color(0xFF94A3B8)),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (baseCurrency.equals("TZS", ignoreCase = true)) "TzS" else baseCurrency.take(3),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Enter Amount ($baseCurrency)",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B),
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Box(
                        contentAlignment = Alignment.CenterEnd,
                        modifier = Modifier.widthIn(min = 120.dp)
                    ) {
                        BasicTextField(
                            value = amountText,
                            onValueChange = { input ->
                                val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }
                                amountText = filtered
                                amountError = false
                            },
                            textStyle = TextStyle(
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A),
                                textAlign = TextAlign.End
                            ),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = {
                                    focusManager.clearFocus()
                                    showAccountDropdown = true
                                }
                            ),
                            singleLine = true,
                            cursorBrush = SolidColor(Color(0xFF15803D)),
                            modifier = Modifier
                                .focusRequester(focusRequesterAmount)
                                .testTag("quick_entry_amount_input"),
                            decorationBox = { innerTextField ->
                                if (amountText.isBlank()) {
                                    Text(
                                        text = "0.00",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF94A3B8),
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                innerTextField()
                            }
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // 4. QUICK AMOUNT PRESETS (+1,000, +5,000, +10,000, +20,000, +50,000)
            // -------------------------------------------------------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_entry_presets_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presets = listOf(
                    1000L to "+1,000",
                    5000L to "+5,000",
                    10000L to "+10,000",
                    20000L to "+20,000",
                    50000L to "+50,000"
                )
                presets.forEach { (value, label) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFECFDF5),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val cur = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
                                val next = cur + value
                                amountText = if (next % 1.0 == 0.0) next.toLong().toString() else String.format(Locale.US, "%.2f", next)
                                amountError = false
                                // Auto-navigate to Account dropdown
                                focusManager.clearFocus()
                                showAccountDropdown = true
                            }
                            .testTag("preset_$value")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF065F46)
                            )
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // 5. ACCOUNT & CATEGORY (OR FROM / TO ACCOUNTS IN TRANSFER MODE)
            // -------------------------------------------------------------
            if (isTransferMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // From Account Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (accountError) Color(0xFFEF4444) else Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAccountDropdown = true }
                                .testTag("quick_entry_from_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "From Account",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = Color(0xFF0F172A),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedAccount?.name ?: "Select",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showAccountDropdown,
                            onDismissRequest = { showAccountDropdown = false }
                        ) {
                            accounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = Color(0xFF64748B))
                                        }
                                    },
                                    onClick = {
                                        selectedAccount = acc
                                        accountError = false
                                        showAccountDropdown = false
                                        if (selectedToAccount?.id == acc.id) {
                                            selectedToAccount = accounts.firstOrNull { it.id != acc.id }
                                        }
                                        // Auto-advance to To Account
                                        showToAccountDropdown = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Color(0xFF15803D))
                                    }
                                )
                            }
                        }
                    }

                    // To Account Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showToAccountDropdown = true }
                                .testTag("quick_entry_to_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "To Account",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = Color(0xFF15803D),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedToAccount?.name ?: "Select",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showToAccountDropdown,
                            onDismissRequest = { showToAccountDropdown = false }
                        ) {
                            accounts.filter { it.id != selectedAccount?.id }.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = Color(0xFF64748B))
                                        }
                                    },
                                    onClick = {
                                        selectedToAccount = acc
                                        showToAccountDropdown = false
                                        focusRequesterNote.requestFocus()
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Color(0xFF15803D))
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Account Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (accountError) Color(0xFFEF4444) else Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAccountDropdown = true }
                                .testTag("quick_entry_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "Account",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = Color(0xFF0F172A),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedAccount?.name ?: "Select",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showAccountDropdown,
                            onDismissRequest = { showAccountDropdown = false }
                        ) {
                            accounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = Color(0xFF64748B))
                                        }
                                    },
                                    onClick = {
                                        selectedAccount = acc
                                        accountError = false
                                        showAccountDropdown = false
                                        // Auto-advance to Category
                                        showCategoryDropdown = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Color(0xFF15803D))
                                    }
                                )
                            }
                        }
                    }

                    // Category Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showCategoryDropdown = true }
                                .testTag("quick_entry_category_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "Category",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Restaurant,
                                            contentDescription = null,
                                            tint = Color(0xFF0F172A),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedCategory,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showCategoryDropdown,
                            onDismissRequest = { showCategoryDropdown = false }
                        ) {
                            availableCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) },
                                    onClick = {
                                        selectedCategory = cat
                                        showCategoryDropdown = false
                                        // Auto-advance to Subcategory
                                        val subs = CategoryRegistry.getOrderedSubcategories(cat, context)
                                        if (subs.isNotEmpty()) {
                                            selectedSubcategory = subs.first()
                                            showSubcategoryDropdown = true
                                        } else {
                                            selectedSubcategory = ""
                                            focusRequesterNote.requestFocus()
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Category, contentDescription = null, tint = Color(0xFF15803D))
                                    }
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // 6. SUB-CATEGORY SELECTOR (Full Width)
                // -------------------------------------------------------------
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showSubcategoryDropdown = true }
                            .testTag("quick_entry_subcategory_button")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "Sub-Category",
                                fontSize = 11.sp,
                                color = Color(0xFF64748B)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalOffer,
                                        contentDescription = null,
                                        tint = Color(0xFF0F172A),
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = selectedSubcategory.ifBlank { "Select Sub-Category" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = showSubcategoryDropdown,
                        onDismissRequest = { showSubcategoryDropdown = false }
                    ) {
                        if (availableSubcategories.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("No subcategories available", fontSize = 12.sp, color = Color(0xFF64748B)) },
                                onClick = { showSubcategoryDropdown = false }
                            )
                        } else {
                            availableSubcategories.forEach { sub ->
                                DropdownMenuItem(
                                    text = { Text(sub, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) },
                                    onClick = {
                                        selectedSubcategory = sub
                                        showSubcategoryDropdown = false
                                        // Auto-advance to Note field
                                        focusRequesterNote.requestFocus()
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.LocalOffer, contentDescription = null, tint = Color(0xFF15803D))
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // 7. NOTE FIELD
            // -------------------------------------------------------------
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { focusRequesterNote.requestFocus() }
                    .testTag("quick_entry_note_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = Color(0xFF15803D),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Note",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.5.sp,
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.Normal
                            ),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusRequesterDescription.requestFocus() }
                            ),
                            cursorBrush = SolidColor(Color(0xFF15803D)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequesterNote)
                                .testTag("quick_entry_note_input"),
                            decorationBox = { innerTextField ->
                                if (noteText.isBlank()) {
                                    Text(
                                        text = "Add a short note (optional)",
                                        fontSize = 13.5.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                                innerTextField()
                            }
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // -------------------------------------------------------------
            // 8. DESCRIPTION FIELD
            // -------------------------------------------------------------
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { focusRequesterDescription.requestFocus() }
                    .testTag("quick_entry_description_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Article,
                        contentDescription = null,
                        tint = Color(0xFF15803D),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Description",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicTextField(
                            value = descriptionText,
                            onValueChange = { descriptionText = it },
                            maxLines = 2,
                            textStyle = TextStyle(
                                fontSize = 13.5.sp,
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.Normal
                            ),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            cursorBrush = SolidColor(Color(0xFF15803D)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequesterDescription)
                                .testTag("quick_entry_description_input"),
                            decorationBox = { innerTextField ->
                                if (descriptionText.isBlank()) {
                                    Text(
                                        text = "Add more details (optional)",
                                        fontSize = 13.5.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                                innerTextField()
                            }
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // -------------------------------------------------------------
            // 9. DATE SELECTOR & INSTANT ENTRY INDICATOR
            // -------------------------------------------------------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showDatePicker = true }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                        .testTag("quick_entry_date_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = "Select Date",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Date: ${SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(selectedDateMillis))}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF334155)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = Color(0xFF15803D),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Instant Entry",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF15803D)
                    )
                }
            }

            // -------------------------------------------------------------
            // 10. CANCEL & SAVE ENTRY BUTTONS
            // -------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, Color(0xFFCBD5E1)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quick_entry_cancel_button")
                ) {
                    Text(
                        text = "Cancel",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color(0xFF0F172A)
                    )
                }

                Button(
                    onClick = { validateAndSave() },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D)),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("quick_entry_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isTransferMode) "Save Transfer" else "Save Entry",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = Color.White
                    )
                }
            }
        }

        // -----------------------------------------------------------------
        // ~1-SECOND SAVED CONFIRMATION ANIMATION OVERLAY
        // -----------------------------------------------------------------
        AnimatedVisibility(
            visible = showSavedAnimation,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut()
        ) {
            Surface(
                color = Color(0xFF15803D).copy(alpha = 0.96f),
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.matchParentSize()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF15803D),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isTransferMode) "✓ Transfer Saved" else "✓ Saved",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }

    // Material 3 Date Picker Dialog
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { selectedDateMillis = it }
                    showDatePicker = false
                }) {
                    Text("OK", color = Color(0xFF15803D), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = Color(0xFF64748B))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/**
 * Backward-compatible overload of QuickEntryContent.
 */
@Composable
fun QuickEntryContent(
    widgetConfig: WidgetConfig,
    accounts: List<AccountEntity>,
    baseCurrency: String,
    onSave: (amount: Double, type: String, title: String, category: String, accountId: Long?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) = QuickEntryContent(
    widgetConfig = widgetConfig,
    accounts = accounts,
    baseCurrency = baseCurrency,
    onSaveFull = { amount, type, title, category, _, fromAcc, _, _, _, _ ->
        onSave(amount, type, title, category, fromAcc)
    },
    onDismiss = onDismiss,
    modifier = modifier
)

/**
 * Floating, repositionable Quick Entry Dialog window.
 * The window can be dragged via its header and remembers position during the session.
 */
@Composable
fun QuickEntryDialog(
    widgetConfig: WidgetConfig,
    accounts: List<AccountEntity>,
    baseCurrency: String,
    onSave: (
        amount: Double,
        type: String,
        title: String,
        category: String,
        subcategory: String,
        fromAccountId: Long?,
        toAccountId: Long?,
        note: String,
        description: String,
        dateMillis: Long
    ) -> Unit,
    onDismiss: () -> Unit,
    initialDateMillis: Long? = null
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val maxDragX = screenWidthPx * 0.35f
    val maxDragY = screenHeightPx * 0.35f

    var dragOffsetX by remember {
        mutableFloatStateOf(QuickEntrySessionState.offsetX.coerceIn(-maxDragX, maxDragX))
    }
    var dragOffsetY by remember {
        mutableFloatStateOf(QuickEntrySessionState.offsetY.coerceIn(-maxDragY, maxDragY))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.50f))
                .clickable { onDismiss() }
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(dragOffsetX.roundToInt(), dragOffsetY.roundToInt()) }
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clickable(enabled = false) {}
                    .testTag("quick_entry_floating_panel")
            ) {
                QuickEntryContent(
                    widgetConfig = widgetConfig,
                    accounts = accounts,
                    baseCurrency = baseCurrency,
                    onSaveFull = onSave,
                    onDismiss = onDismiss,
                    initialDateMillis = initialDateMillis,
                    onHeaderDrag = { dragAmount ->
                        val newX = (QuickEntrySessionState.offsetX + dragAmount.x).coerceIn(-maxDragX, maxDragX)
                        val newY = (QuickEntrySessionState.offsetY + dragAmount.y).coerceIn(-maxDragY, maxDragY)
                        QuickEntrySessionState.offsetX = newX
                        QuickEntrySessionState.offsetY = newY
                        dragOffsetX = newX
                        dragOffsetY = newY
                    }
                )
            }
        }
    }
}

/**
 * Backward-compatible overload of QuickEntryDialog.
 */
@Composable
fun QuickEntryDialog(
    widgetConfig: WidgetConfig,
    accounts: List<AccountEntity>,
    baseCurrency: String,
    onSave: (amount: Double, type: String, title: String, category: String, accountId: Long?) -> Unit,
    onDismiss: () -> Unit
) = QuickEntryDialog(
    widgetConfig = widgetConfig,
    accounts = accounts,
    baseCurrency = baseCurrency,
    onSave = { amount, type, title, category, _, fromAcc, _, _, _, _ ->
        onSave(amount, type, title, category, fromAcc)
    },
    onDismiss = onDismiss
)
