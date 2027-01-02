package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.TrendingUp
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
import androidx.compose.ui.res.stringResource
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
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AccountPickerContext
import com.example.domain.CategoryRegistry
import com.example.domain.DataEntryConfig
import com.example.domain.LanguageService
import com.example.domain.OptionalEntryField
import com.example.domain.PickerRankingEngine
import com.example.domain.QuickEntryConfig
import com.example.domain.QuickEntryFilterEngine
import com.example.domain.WidgetConfig
import com.example.domain.catalog.CatalogCategoryItem
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.util.Locale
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
    initialDateMillis: Long? = null,
    dataEntryConfig: DataEntryConfig = DataEntryConfig(),
    expenseCategories: List<CatalogCategoryItem>? = null,
    incomeCategories: List<CatalogCategoryItem>? = null,
    transactions: List<TransactionEntity> = emptyList(),
    quickEntryConfig: QuickEntryConfig = QuickEntryConfig()
) {
    val context = LocalContext.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val focusManager = LocalFocusManager.current
    val financeColors = LocalFinanceColors.current
    val cardBg = MaterialTheme.colorScheme.surface
    val fieldBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val borderCol = MaterialTheme.colorScheme.outlineVariant
    val primaryText = MaterialTheme.colorScheme.onSurface
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val accentPrimary = MaterialTheme.colorScheme.primary
    val solidActionGreen = ForestGreenPrimary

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

    // Filter out hidden accounts from picker (already Quick-Entry-filtered when passed from ViewModel/QuickEntryActivity)
    val pickerAccounts = remember(accounts, quickEntryConfig) {
        QuickEntryFilterEngine.resolveQuickEntryAccounts(accounts, quickEntryConfig)
            .ifEmpty { accounts.filter { !it.isHidden }.ifEmpty { accounts } }
    }

    // Track explicit user picks so suggestions NEVER overwrite a user's choice
    var userPickedAccount by remember { mutableStateOf(false) }
    var userPickedToAccount by remember { mutableStateOf(false) }
    var userPickedCategory by remember { mutableStateOf(false) }

    // Accounts (prefer QuickEntryConfig default -> DataEntryConfig default/last-used -> WidgetConfig default -> first account)
    var selectedAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var selectedToAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var accountError by remember { mutableStateOf(false) }

    LaunchedEffect(pickerAccounts, quickEntryConfig.defaultAccountKey, widgetConfig.defaultAccountId, dataEntryConfig.defaultAccountId) {
        if (pickerAccounts.isEmpty()) return@LaunchedEffect
        val currentStillValid = selectedAccount != null && pickerAccounts.any { it.id == selectedAccount?.id }
        if (!currentStillValid) {
            val defaultByKey = if (quickEntryConfig.defaultAccountKey.isNotBlank()) {
                pickerAccounts.find { QuickEntryConfig.accountStableKey(it) == quickEntryConfig.defaultAccountKey }
            } else null
            val preferredId = when {
                dataEntryConfig.defaultAccountId > 0L -> dataEntryConfig.defaultAccountId
                dataEntryConfig.canSuggestAccounts() && dataEntryConfig.lastUsedAccountId > 0L -> dataEntryConfig.lastUsedAccountId
                widgetConfig.defaultAccountId > 0L -> widgetConfig.defaultAccountId
                else -> 0L
            }
            selectedAccount = defaultByKey
                ?: pickerAccounts.find { it.id == preferredId }
                ?: pickerAccounts.find { it.id == widgetConfig.defaultAccountId }
                ?: pickerAccounts.firstOrNull()
        } else if (userPickedAccount) {
            // Keep same account ID with refreshed live name/balance
            selectedAccount = pickerAccounts.find { it.id == selectedAccount?.id }
        }
        val toValid = selectedToAccount != null && selectedToAccount?.id != selectedAccount?.id && pickerAccounts.any { it.id == selectedToAccount?.id }
        if (!toValid) {
            val defaultToByKey = if (quickEntryConfig.defaultToAccountKey.isNotBlank()) {
                pickerAccounts.find { it.id != selectedAccount?.id && QuickEntryConfig.accountStableKey(it) == quickEntryConfig.defaultToAccountKey }
            } else null
            selectedToAccount = defaultToByKey ?: pickerAccounts.firstOrNull { it.id != selectedAccount?.id }
        } else if (userPickedToAccount) {
            selectedToAccount = pickerAccounts.find { it.id == selectedToAccount?.id }
        }
    }

    // Live Categories & Subcategories (same catalog data as normal form, filtered by Quick Entry settings)
    val activeCatalogCategories = remember(selectedType, isTransferMode, expenseCategories, incomeCategories, quickEntryConfig) {
        if (isTransferMode) {
            emptyList()
        } else if (selectedType == "INCOME") {
            val raw = incomeCategories ?: CategoryRegistry.getOrderedIncomeCategories(context).map { name ->
                CatalogCategoryItem(
                    name = name, type = "INCOME", iconKey = "salary", colorHex = "#047857",
                    isHidden = false, isCustom = false, isProtectedOthers = false, isProtectedFees = false, entryCount = 0,
                    subcategories = CategoryRegistry.getOrderedSubcategories(name, context, "INCOME").map { s ->
                        com.example.domain.catalog.CatalogSubcategoryItem(s, name, "INCOME", "salary", "#047857", false, 0)
                    }
                )
            }
            QuickEntryFilterEngine.resolveQuickEntryCategories("INCOME", raw, quickEntryConfig)
        } else {
            val raw = expenseCategories ?: CategoryRegistry.getOrderedExpenseCategories(context).map { name ->
                CatalogCategoryItem(
                    name = name, type = "EXPENSE", iconKey = "food", colorHex = "#EA580C",
                    isHidden = false, isCustom = false, isProtectedOthers = false, isProtectedFees = false, entryCount = 0,
                    subcategories = CategoryRegistry.getOrderedSubcategories(name, context, "EXPENSE").map { s ->
                        com.example.domain.catalog.CatalogSubcategoryItem(s, name, "EXPENSE", "food", "#EA580C", false, 0)
                    }
                )
            }
            QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", raw, quickEntryConfig)
        }
    }

    val availableCategories = remember(activeCatalogCategories, isTransferMode) {
        if (isTransferMode) listOf("Transfers & Movements")
        else activeCatalogCategories.map { it.name }
    }

    var selectedCategory by remember { mutableStateOf("") }
    LaunchedEffect(selectedType, isTransferMode, availableCategories, quickEntryConfig.defaultExpenseCategory, quickEntryConfig.defaultIncomeCategory) {
        if (isTransferMode) {
            selectedCategory = "Transfers & Movements"
        } else if (!userPickedCategory || availableCategories.none { it.equals(selectedCategory, ignoreCase = true) }) {
            val qeDefault = if (selectedType == "INCOME") quickEntryConfig.defaultIncomeCategory else quickEntryConfig.defaultExpenseCategory
            selectedCategory = availableCategories.firstOrNull { it.equals(qeDefault, ignoreCase = true) }
                ?: availableCategories.firstOrNull { it.equals(widgetConfig.defaultCategoryName, ignoreCase = true) }
                ?: availableCategories.firstOrNull()
                ?: "Others"
        }
    }

    val activeSelectedCategoryObj = remember(activeCatalogCategories, selectedCategory) {
        activeCatalogCategories.firstOrNull { it.name.equals(selectedCategory, ignoreCase = true) }
    }

    val availableSubcategories = remember(activeSelectedCategoryObj, isTransferMode) {
        if (isTransferMode) emptyList()
        else activeSelectedCategoryObj?.subcategories?.map { it.name }.orEmpty()
    }

    var selectedSubcategory by remember(selectedCategory, availableSubcategories) {
        mutableStateOf(availableSubcategories.firstOrNull() ?: "")
    }

    // Smart Rankings restricted strictly to items allowed in Quick Entry!
    val showQuickRanks = dataEntryConfig.suggestionsEnabled && dataEntryConfig.showPickerQuickSuggestions
    val rankedFromAccounts = remember(pickerAccounts, transactions, selectedType, isTransferMode, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        val ctx = when {
            isTransferMode -> AccountPickerContext.TRANSFER_SOURCE
            selectedType == "INCOME" -> AccountPickerContext.INCOME
            else -> AccountPickerContext.EXPENSE
        }
        PickerRankingEngine.rankAccounts(pickerAccounts, transactions, ctx, historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis)
    }
    val rankedToAccounts = remember(pickerAccounts, transactions, selectedAccount?.id, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        PickerRankingEngine.rankAccounts(
            pickerAccounts, transactions, AccountPickerContext.TRANSFER_DESTINATION,
            historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis,
            excludeAccountId = selectedAccount?.id
        )
    }
    val rankedCategories = remember(activeCatalogCategories, transactions, selectedType, isTransferMode, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        if (isTransferMode) com.example.domain.RankedPickerSections()
        else PickerRankingEngine.rankCategories(activeCatalogCategories, transactions, selectedType, historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis)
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

    // Auto-focus amount input immediately when QuickEntry modal opens
    LaunchedEffect(Unit) {
        delay(120L)
        try {
            focusRequesterAmount.requestFocus()
        } catch (_: Exception) {
        }
    }

    // ~1-Second Saved Confirmation Animation State & double-save guard
    var showSavedAnimation by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    // Inline confirmation pill for "Save & Add Another" rapid entry flow
    var showInlineSavedPill by remember { mutableStateOf(false) }

    LaunchedEffect(showSavedAnimation) {
        if (showSavedAnimation) {
            delay(1000L)
            onDismiss()
        }
    }

    LaunchedEffect(showInlineSavedPill) {
        if (showInlineSavedPill) {
            delay(2200L)
            showInlineSavedPill = false
        }
    }

    // Validation & Save Logic
    fun validateAndSave(addAnother: Boolean = false) {
        if (isSaving) return
        val cleanAmountStr = amountText.replace(",", "").trim()
        val parsedAmount = cleanAmountStr.toDoubleOrNull()
        if (parsedAmount == null || parsedAmount <= 0.0) {
            amountError = true
            Toast.makeText(
                context,
                LanguageService.getLocalizedString(context, R.string.entry_err_valid_amount),
                Toast.LENGTH_SHORT
            ).show()
            focusRequesterAmount.requestFocus()
            return
        }

        if (selectedAccount == null) {
            accountError = true
            Toast.makeText(
                context,
                LanguageService.getLocalizedString(context, R.string.entry_err_choose_account),
                Toast.LENGTH_SHORT
            ).show()
            showAccountDropdown = true
            return
        }

        if (isTransferMode) {
            if (selectedToAccount == null || selectedToAccount?.id == selectedAccount?.id) {
                val errRes = if (selectedToAccount == null) {
                    R.string.qe_error_select_both_accounts
                } else {
                    R.string.qe_error_same_account
                }
                Toast.makeText(
                    context,
                    LanguageService.getLocalizedString(context, errRes),
                    Toast.LENGTH_SHORT
                ).show()
                showToAccountDropdown = true
                return
            }

            val transferTitle = LanguageService.getLocalizedString(
                context,
                R.string.label_transfer_title,
                selectedAccount?.name.orEmpty(),
                selectedToAccount?.name.orEmpty()
            )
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
        }

        isSaving = true
        if (addAnother) {
            amountText = ""
            amountError = false
            descriptionText = ""
            isSaving = false
            noteText = if (widgetConfig.useDefaultNote && widgetConfig.defaultNote.isNotBlank()) {
                widgetConfig.defaultNote
            } else {
                ""
            }
            showInlineSavedPill = true
            try {
                focusRequesterAmount.requestFocus()
            } catch (_: Exception) {
            }
        } else {
            showSavedAnimation = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .shadow(16.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(cardBg)
            .border(1.2.dp, borderCol, RoundedCornerShape(26.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        color = solidActionGreen,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = stringResource(R.string.qe_icon_cd),
                                tint = PureWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.qe_title),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Text(
                            text = stringResource(R.string.qe_widget_shortcut),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentPrimary
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("quick_entry_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = secondaryText,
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
                    .animateContentSize()
                    .testTag("quick_entry_type_selector"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Expense Button
                val isExpSel = !isTransferMode && selectedType == "EXPENSE"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isExpSel) solidActionGreen else fieldBg,
                    border = BorderStroke(1.dp, if (isExpSel) solidActionGreen else borderCol),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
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
                            tint = if (isExpSel) PureWhite else primaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.type_expense),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (isExpSel) PureWhite else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Center Transfer Button (⇄)
                Surface(
                    shape = CircleShape,
                    color = if (isTransferMode) solidActionGreen else fieldBg,
                    border = BorderStroke(1.2.dp, if (isTransferMode) solidActionGreen else borderCol),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            isTransferMode = !isTransferMode
                        }
                        .testTag("quick_entry_transfer_mode_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                            contentDescription = stringResource(R.string.qe_transfer_mode),
                            tint = if (isTransferMode) PureWhite else primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Income Button
                val isIncSel = !isTransferMode && selectedType == "INCOME"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isIncSel) solidActionGreen else fieldBg,
                    border = BorderStroke(1.dp, if (isIncSel) solidActionGreen else borderCol),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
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
                            tint = if (isIncSel) PureWhite else primaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.type_income),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (isIncSel) PureWhite else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // 3. AMOUNT FIELD (Compact height & balanced width so template fits)
            // -------------------------------------------------------------
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = fieldBg,
                border = BorderStroke(1.2.dp, if (amountError) MaterialTheme.colorScheme.error else borderCol),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable { focusRequesterAmount.requestFocus() }
                    .testTag("quick_entry_amount_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.wrapContentWidth()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, secondaryText),
                            modifier = Modifier.size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (baseCurrency.equals("TZS", ignoreCase = true)) "TzS" else baseCurrency.take(3),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = secondaryText
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.records_amount_currency, baseCurrency),
                            fontSize = 11.5.sp,
                            color = secondaryText,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        contentAlignment = Alignment.CenterEnd,
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(min = 84.dp)
                    ) {
                        BasicTextField(
                            value = amountText,
                            onValueChange = { input ->
                                val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }
                                val dotIdx = filtered.indexOf('.')
                                amountText = if (dotIdx >= 0) {
                                    filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                                } else filtered
                                amountError = false
                            },
                            textStyle = TextStyle(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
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
                            cursorBrush = SolidColor(accentPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequesterAmount)
                                .testTag("quick_entry_amount_input"),
                            decorationBox = { innerTextField ->
                                if (amountText.isBlank()) {
                                    Text(
                                        text = "0.00",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = secondaryText.copy(alpha = 0.7f),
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
            // 4. QUICK AMOUNT PRESETS (driven by Data Entry Settings)
            // -------------------------------------------------------------
            if (widgetConfig.showQuickAmountPresets && dataEntryConfig.canSuggestAmounts()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_entry_presets_row"),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val presets = dataEntryConfig.quickAmounts.take(5).map { v ->
                        v to "+${String.format(Locale.US, "%,d", v)}"
                    }
                    presets.forEach { (value, label) ->
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = financeColors.positiveContainer,
                            border = BorderStroke(1.dp, financeColors.positive.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    val cur = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
                                    val next = cur + value
                                    amountText = if (next % 1.0 == 0.0) next.toLong().toString() else String.format(Locale.US, "%.2f", next)
                                    amountError = false
                                }
                                .testTag("preset_$value")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Bold,
                                    color = if (financeColors.isDark) MintAccent else DarkGreenContainer
                                )
                            }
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
                            color = fieldBg,
                            border = BorderStroke(1.dp, if (accountError) MaterialTheme.colorScheme.error else borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAccountDropdown = true }
                                .testTag("quick_entry_from_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "${stringResource(R.string.label_from)} ${stringResource(R.string.label_account)}",
                                    fontSize = 11.sp,
                                    color = secondaryText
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
                                            tint = primaryText,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedAccount?.name ?: stringResource(R.string.action_select),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showAccountDropdown,
                            onDismissRequest = { showAccountDropdown = false }
                        ) {
                            if (showQuickRanks && (rankedFromAccounts.lastUsed != null || rankedFromAccounts.mostUsed.isNotEmpty())) {
                                rankedFromAccounts.lastUsed?.let { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_last_used, acc.name), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = accentPrimary) },
                                        onClick = {
                                            selectedAccount = acc
                                            userPickedAccount = true
                                            accountError = false
                                            showAccountDropdown = false
                                            if (selectedToAccount?.id == acc.id) selectedToAccount = pickerAccounts.firstOrNull { it.id != acc.id }
                                            showToAccountDropdown = true
                                        },
                                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                rankedFromAccounts.mostUsed.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_most_used_val, acc.name), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText) },
                                        onClick = {
                                            selectedAccount = acc
                                            userPickedAccount = true
                                            accountError = false
                                            showAccountDropdown = false
                                            if (selectedToAccount?.id == acc.id) selectedToAccount = pickerAccounts.firstOrNull { it.id != acc.id }
                                            showToAccountDropdown = true
                                        },
                                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                HorizontalDivider()
                            }
                            pickerAccounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    },
                                    onClick = {
                                        selectedAccount = acc
                                        userPickedAccount = true
                                        accountError = false
                                        showAccountDropdown = false
                                        if (selectedToAccount?.id == acc.id) {
                                            selectedToAccount = pickerAccounts.firstOrNull { it.id != acc.id }
                                        }
                                        // Auto-advance to To Account
                                        showToAccountDropdown = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = accentPrimary)
                                    }
                                )
                            }
                        }
                    }

                    // To Account Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = fieldBg,
                            border = BorderStroke(1.dp, borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showToAccountDropdown = true }
                                .testTag("quick_entry_to_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.label_to_account),
                                    fontSize = 11.sp,
                                    color = secondaryText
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
                                            tint = accentPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedToAccount?.name ?: stringResource(R.string.action_select),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showToAccountDropdown,
                            onDismissRequest = { showToAccountDropdown = false }
                        ) {
                            if (showQuickRanks && (rankedToAccounts.lastUsed != null || rankedToAccounts.mostUsed.isNotEmpty())) {
                                rankedToAccounts.lastUsed?.let { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_last_used, acc.name), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = accentPrimary) },
                                        onClick = {
                                            selectedToAccount = acc
                                            userPickedToAccount = true
                                            showToAccountDropdown = false
                                        },
                                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                rankedToAccounts.mostUsed.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_most_used_val, acc.name), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText) },
                                        onClick = {
                                            selectedToAccount = acc
                                            userPickedToAccount = true
                                            showToAccountDropdown = false
                                        },
                                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                HorizontalDivider()
                            }
                            pickerAccounts.filter { it.id != selectedAccount?.id }.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    },
                                    onClick = {
                                        selectedToAccount = acc
                                        userPickedToAccount = true
                                        showToAccountDropdown = false
                                        if (dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)) {
                                            runCatching { focusRequesterNote.requestFocus() }
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = accentPrimary)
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
                            color = fieldBg,
                            border = BorderStroke(1.dp, if (accountError) MaterialTheme.colorScheme.error else borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAccountDropdown = true }
                                .testTag("quick_entry_account_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.label_account),
                                    fontSize = 11.sp,
                                    color = secondaryText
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
                                            tint = primaryText,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedAccount?.name ?: stringResource(R.string.action_select),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showAccountDropdown,
                            onDismissRequest = { showAccountDropdown = false }
                        ) {
                            if (showQuickRanks && (rankedFromAccounts.lastUsed != null || rankedFromAccounts.mostUsed.isNotEmpty())) {
                                rankedFromAccounts.lastUsed?.let { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_last_used, acc.name), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = accentPrimary) },
                                        onClick = {
                                            selectedAccount = acc
                                            userPickedAccount = true
                                            accountError = false
                                            showAccountDropdown = false
                                            showCategoryDropdown = true
                                        },
                                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                rankedFromAccounts.mostUsed.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_most_used_val, acc.name), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText) },
                                        onClick = {
                                            selectedAccount = acc
                                            userPickedAccount = true
                                            accountError = false
                                            showAccountDropdown = false
                                            showCategoryDropdown = true
                                        },
                                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                HorizontalDivider()
                            }
                            pickerAccounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${acc.group} • ${acc.currency}", fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    },
                                    onClick = {
                                        selectedAccount = acc
                                        userPickedAccount = true
                                        accountError = false
                                        showAccountDropdown = false
                                        // Auto-advance to Category
                                        showCategoryDropdown = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = accentPrimary)
                                    }
                                )
                            }
                        }
                    }

                    // Category Card
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = fieldBg,
                            border = BorderStroke(1.dp, borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showCategoryDropdown = true }
                                .testTag("quick_entry_category_button")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.label_category),
                                    fontSize = 11.sp,
                                    color = secondaryText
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
                                            tint = primaryText,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = selectedCategory,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showCategoryDropdown,
                            onDismissRequest = { showCategoryDropdown = false }
                        ) {
                            fun pickQuickCategory(catName: String) {
                                selectedCategory = catName
                                userPickedCategory = true
                                showCategoryDropdown = false
                                val subs = activeCatalogCategories
                                    .firstOrNull { it.name.equals(catName, ignoreCase = true) }
                                    ?.subcategories?.map { it.name }.orEmpty()
                                if (subs.isNotEmpty()) {
                                    selectedSubcategory = subs.first()
                                    showSubcategoryDropdown = true
                                } else {
                                    selectedSubcategory = ""
                                    if (dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)) {
                                        runCatching { focusRequesterNote.requestFocus() }
                                    }
                                }
                            }
                            if (showQuickRanks && (rankedCategories.lastUsed != null || rankedCategories.mostUsed.isNotEmpty())) {
                                rankedCategories.lastUsed?.let { cat ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_last_used, cat.name), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = accentPrimary) },
                                        onClick = { pickQuickCategory(cat.name) },
                                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                rankedCategories.mostUsed.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.entry_most_used_val, cat.name), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText) },
                                        onClick = { pickQuickCategory(cat.name) },
                                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, tint = accentPrimary) }
                                    )
                                }
                                HorizontalDivider()
                            }
                            availableCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = primaryText) },
                                    onClick = { pickQuickCategory(cat) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Category, contentDescription = null, tint = accentPrimary)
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
                        color = fieldBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showSubcategoryDropdown = true }
                            .testTag("quick_entry_subcategory_button")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = stringResource(R.string.label_subcategory),
                                fontSize = 10.5.sp,
                                color = secondaryText
                            )
                            Spacer(modifier = Modifier.height(2.dp))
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
                                        tint = primaryText,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = selectedSubcategory.ifBlank { "${stringResource(R.string.action_select)} ${stringResource(R.string.label_subcategory)}" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = if (selectedSubcategory.isNotBlank()) primaryText else secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = secondaryText,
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
                                text = { Text(stringResource(R.string.qe_no_subs), fontSize = 12.sp, color = secondaryText) },
                                onClick = { showSubcategoryDropdown = false }
                            )
                        } else {
                            availableSubcategories.forEach { sub ->
                                DropdownMenuItem(
                                    text = { Text(sub, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = primaryText) },
                                    onClick = {
                                        selectedSubcategory = sub
                                        showSubcategoryDropdown = false
                                        // Auto-advance to Note field
                                        if (dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)) {
                                            runCatching { focusRequesterNote.requestFocus() }
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.LocalOffer, contentDescription = null, tint = accentPrimary)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // 7 & 8. OPTIONAL FIELDS (Order & Visibility from Data Entry Settings)
            // -------------------------------------------------------------
            val quickOptionalOrder = remember(dataEntryConfig.fieldOrder, dataEntryConfig.visibleFields) {
                dataEntryConfig.orderedVisibleFields().filter {
                    it == OptionalEntryField.NOTE || it == OptionalEntryField.DESCRIPTION
                }
            }
            quickOptionalOrder.forEach { field ->
                when (field) {
                    OptionalEntryField.NOTE -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = fieldBg,
                            border = BorderStroke(1.dp, borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)) {
                                        runCatching { focusRequesterNote.requestFocus() }
                                    }
                                }
                                .testTag("quick_entry_note_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.label_note),
                                        fontSize = 10.5.sp,
                                        color = secondaryText
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    BasicTextField(
                                        value = noteText,
                                        onValueChange = { noteText = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = primaryText,
                                            fontWeight = FontWeight.Normal
                                        ),
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = {
                                                if (dataEntryConfig.isFieldVisible(OptionalEntryField.DESCRIPTION)) {
                                                    runCatching { focusRequesterDescription.requestFocus() }
                                                } else {
                                                    focusManager.clearFocus()
                                                }
                                            }
                                        ),
                                        cursorBrush = SolidColor(accentPrimary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesterNote)
                                            .testTag("quick_entry_note_input"),
                                        decorationBox = { innerTextField ->
                                            if (noteText.isBlank()) {
                                                Text(
                                                    text = stringResource(R.string.qe_note_hint),
                                                    fontSize = 13.sp,
                                                    color = secondaryText
                                                )
                                            }
                                            innerTextField()
                                        }
                                    )
                                }
                            }
                        }
                    }
                    OptionalEntryField.DESCRIPTION -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = fieldBg,
                            border = BorderStroke(1.dp, borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (dataEntryConfig.isFieldVisible(OptionalEntryField.DESCRIPTION)) {
                                        runCatching { focusRequesterDescription.requestFocus() }
                                    }
                                }
                                .testTag("quick_entry_description_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Article,
                                    contentDescription = null,
                                    tint = accentPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.label_description),
                                        fontSize = 11.sp,
                                        color = secondaryText
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    BasicTextField(
                                        value = descriptionText,
                                        onValueChange = { descriptionText = it },
                                        maxLines = 2,
                                        textStyle = TextStyle(
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            fontWeight = FontWeight.Normal
                                        ),
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = { focusManager.clearFocus() }
                                        ),
                                        cursorBrush = SolidColor(accentPrimary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesterDescription)
                                            .testTag("quick_entry_description_input"),
                                        decorationBox = { innerTextField ->
                                            if (descriptionText.isBlank()) {
                                                Text(
                                                    text = stringResource(R.string.qe_desc_hint),
                                                    fontSize = 13.5.sp,
                                                    color = secondaryText
                                                )
                                            }
                                            innerTextField()
                                        }
                                    )
                                }
                            }
                        }
                    }
                    else -> {}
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
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("quick_entry_date_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = stringResource(R.string.records_pick_date),
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            R.string.acc_detail_date_val,
                            LanguageService.formatLocalizedDate(selectedDateMillis, "MMM dd, yyyy", currentLanguage)
                        ),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryText
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = accentPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.qe_instant_entry),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentPrimary
                    )
                }
            }

            // Inline confirmation pill for "Save & Add Another"
            AnimatedVisibility(
                visible = showInlineSavedPill,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = financeColors.positiveContainer,
                    border = BorderStroke(1.dp, financeColors.positive.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_entry_inline_saved_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = financeColors.positive,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.qe_saved_next),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (financeColors.isDark) MintAccent else DarkGreenContainer
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // 10. SAVE & ADD ANOTHER / SAVE ENTRY / CANCEL BUTTONS
            // -------------------------------------------------------------
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { validateAndSave(addAnother = true) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, solidActionGreen),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1.05f)
                            .height(48.dp)
                            .testTag("quick_entry_save_another_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = if (financeColors.isDark) MintAccent else solidActionGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.entry_save_add_another),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (financeColors.isDark) MintAccent else solidActionGreen
                        )
                    }

                    Button(
                        onClick = { validateAndSave(addAnother = false) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = solidActionGreen,
                            contentColor = PureWhite
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_entry_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isTransferMode) stringResource(R.string.qe_save_transfer) else stringResource(R.string.qe_save_entry),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = PureWhite
                        )
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(34.dp)
                        .testTag("quick_entry_cancel_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = secondaryText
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
                color = solidActionGreen.copy(alpha = 0.96f),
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
                            color = PureWhite,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = solidActionGreen,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isTransferMode) stringResource(R.string.qe_transfer_saved) else stringResource(R.string.qe_saved),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite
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
                    Text(stringResource(R.string.action_confirm), color = accentPrimary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel), color = secondaryText)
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
    initialDateMillis: Long? = null,
    dataEntryConfig: DataEntryConfig = DataEntryConfig(),
    expenseCategories: List<CatalogCategoryItem>? = null,
    incomeCategories: List<CatalogCategoryItem>? = null,
    transactions: List<TransactionEntity> = emptyList(),
    quickEntryConfig: QuickEntryConfig = QuickEntryConfig()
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
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(dragOffsetX.roundToInt(), dragOffsetY.roundToInt()) }
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .testTag("quick_entry_floating_panel")
            ) {
                QuickEntryContent(
                    widgetConfig = widgetConfig,
                    accounts = accounts,
                    baseCurrency = baseCurrency,
                    onSaveFull = onSave,
                    onDismiss = onDismiss,
                    initialDateMillis = initialDateMillis,
                    dataEntryConfig = dataEntryConfig,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    transactions = transactions,
                    quickEntryConfig = quickEntryConfig,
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
