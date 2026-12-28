package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.FinanceRepository
import com.example.domain.*
import com.example.domain.backup.*
import com.example.domain.backup.export.*
import com.example.ui.theme.ThemePreference
import com.example.widget.QuickEntryWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DashboardPreferences(
    val showCharts: Boolean = true,
    val showProgress: Boolean = true,
    val showHabits: Boolean = true,
    val showGoals: Boolean = true,
    val showReminders: Boolean = true,
    val showIncomeEvaluator: Boolean = true,
    val showBudgetAlerts: Boolean = false,
    val showCloudSync: Boolean = false
)

data class AllocationGroupWithSubdivisions(
    val group: AllocationGroupEntity,
    val subdivisions: List<AllocationSubdivisionEntity>
)

data class IncomeAllocationPlan(
    val totalIncome: Double = 3000.0,
    val selectedFramework: AllocationStrategyFramework = AllocationStrategyFramework.defaultFrameworks().first(),
    val ruleNameOverride: String? = null,
    val currency: String = "TZS"
) {
    val ruleName: String get() = ruleNameOverride ?: selectedFramework.name
    val segments: List<AllocationSegment> get() = selectedFramework.segments

    fun getSegmentAmount(segment: AllocationSegment): Double {
        return segment.calculatedAmount(totalIncome, currency)
    }

    // Backward-compatibility properties
    val needsPercent: Int get() = selectedFramework.segments.getOrNull(0)?.percentage?.toInt() ?: 50
    val wantsPercent: Int get() = selectedFramework.segments.getOrNull(1)?.percentage?.toInt() ?: 30
    val savingsPercent: Int get() = selectedFramework.segments.getOrNull(2)?.percentage?.toInt() ?: 20
    val needsAmount: Double get() = CurrencyService.approximateAmount(totalIncome * (needsPercent / 100.0), currency)
    val wantsAmount: Double get() = CurrencyService.approximateAmount(totalIncome * (wantsPercent / 100.0), currency)
    val savingsAmount: Double get() = CurrencyService.approximateAmount(totalIncome * (savingsPercent / 100.0), currency)
}

enum class JournalSortOption(val displayName: String, val category: String) {
    DEFAULT("Default Order", "Default"),
    TYPE("Type (Reminders, Notes, Next Expenses, Rules)", "Type"),
    DATE_DESC("Date (Newest First)", "Date"),
    DATE_ASC("Date (Oldest First)", "Date"),
    DAYS_LEFT_ASC("Days Left (Most Urgent First)", "Days Left"),
    DAYS_LEFT_DESC("Days Left (Furthest First)", "Days Left"),
    AMOUNT_DESC("Amount (High to Low)", "Other"),
    AMOUNT_ASC("Amount (Low to High)", "Other"),
    TITLE_AZ("Title (A to Z)", "Other")
}

enum class NextExpenseSortOption(val displayName: String, val category: String) {
    DEFAULT("Default (Due Date)", "Default"),
    AMOUNT_DESC("Amount: High to Low", "Amount"),
    AMOUNT_ASC("Amount: Low to High", "Amount"),
    DAYS_LEFT_ASC("Time Left: Soonest First", "Time Left"),
    DAYS_LEFT_DESC("Time Left: Furthest First", "Time Left"),
    TITLE_AZ("Title: A to Z", "Title"),
    RECURRENCE("Recurrence Type", "Recurrence")
}

class FinanceViewModel(application: Application) : AndroidViewModel(application) {

    // Google Drive Backup & Settings Cloud Sync
    val googleDriveBackupService = GoogleDriveBackupService(application)
    private val _googleDriveConfig = MutableStateFlow(googleDriveBackupService.loadConfig())
    val googleDriveConfig: StateFlow<GoogleDriveBackupConfig> = _googleDriveConfig.asStateFlow()

    // Unified Architecture Backup & Restore Manager
    val unifiedBackupManager = UnifiedBackupManager(application)
    val backupSystemConfig: StateFlow<BackupSystemConfig> = unifiedBackupManager.config
    val isBackupBusy: StateFlow<Boolean> = unifiedBackupManager.isBusy
    val availableBackups: StateFlow<List<BackupItem>> = unifiedBackupManager.availableBackups
    val detectedCloudBackup: StateFlow<BackupItem?> = unifiedBackupManager.detectedCloudBackup
    val isCloudAuthorized: StateFlow<Boolean> = unifiedBackupManager.isCloudAuthorized
    val cloudSyncError: StateFlow<String?> = unifiedBackupManager.cloudSyncError
    val hasBackupPassphrase: StateFlow<Boolean> = unifiedBackupManager.backupPassphraseHint

    private val _backupOAuthClientId = MutableStateFlow(unifiedBackupManager.authManager.getOAuthClientId())
    val backupOAuthClientId: StateFlow<String> = _backupOAuthClientId.asStateFlow()

    fun setBackupOAuthClientId(clientId: String) {
        unifiedBackupManager.authManager.setOAuthClientId(clientId)
        _backupOAuthClientId.value = unifiedBackupManager.authManager.getOAuthClientId()
        showMessage("OAuth Client ID saved")
    }

    fun setBackupPassphrase(passphrase: String?) {
        unifiedBackupManager.setBackupPassphrase(passphrase)
        showMessage(
            if (passphrase.isNullOrBlank()) "Switched to automatic account-linked cloud encryption"
            else "Custom AES-256-GCM recovery passphrase enabled"
        )
    }

    fun buildGoogleDriveAuthUri(): Uri = unifiedBackupManager.authManager.buildAuthorizationIntentUri()

    fun handleGoogleDriveAuthCallback(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = unifiedBackupManager.handleGoogleAuthCallback(uri)
            res.onSuccess { email ->
                val discovered = unifiedBackupManager.discoverCloudBackups()
                withContext(Dispatchers.Main) {
                    _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                    if (discovered.isNotEmpty()) {
                        showMessage("Connected to $email — found ${discovered.size} cloud backup(s) ready to restore!")
                    } else {
                        showMessage("Google Drive connected as $email")
                    }
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    showMessage("Google Drive sign-in failed: ${err.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun disconnectGoogleDriveAccount() {
        unifiedBackupManager.disconnectGoogleAccount()
        _googleDriveConfig.value = googleDriveBackupService.loadConfig()
        showMessage("Google Drive disconnected (Local-only backup active)")
    }

    fun discoverRemoteCloudBackups() {
        viewModelScope.launch(Dispatchers.IO) {
            val found = unifiedBackupManager.discoverCloudBackups()
            withContext(Dispatchers.Main) {
                if (found.isNotEmpty()) {
                    showMessage("Found ${found.size} encrypted cloud backup snapshot(s) in Google Drive!")
                } else {
                    val err = unifiedBackupManager.cloudSyncError.value
                    showMessage(err ?: "No cloud backups found in your Google Drive app vault yet.")
                }
            }
        }
    }

    fun performCloudBackupNow() {
        performUnifiedBackup(destination = BackupDestination.GOOGLE_DRIVE, isAuto = false, isSilent = false)
    }

    // Theme Appearance Preference (System / Light / Dark)
    private val themePrefsStore = application.getSharedPreferences("app_theme_prefs", Context.MODE_PRIVATE)
    private val _themePreference = MutableStateFlow(
        try {
            ThemePreference.valueOf(
                themePrefsStore.getString("theme_preference", ThemePreference.SYSTEM.name) ?: ThemePreference.SYSTEM.name
            )
        } catch (_: Exception) {
            ThemePreference.SYSTEM
        }
    )
    val themePreference: StateFlow<ThemePreference> = _themePreference.asStateFlow()

    fun setThemePreference(pref: ThemePreference) {
        _themePreference.value = pref
        themePrefsStore.edit().putString("theme_preference", pref.name).apply()
        showMessage("Appearance switched to ${pref.label}")
    }

    // Storage Access Framework (SAF) Custom Export State
    private val _customExportState = MutableStateFlow<BackupExportState>(BackupExportState.Idle)
    val customExportState: StateFlow<BackupExportState> = _customExportState.asStateFlow()

    fun resetCustomExportState() {
        _customExportState.value = BackupExportState.Idle
    }

    /**
     * Executes backup export to user-selected SAF Uri location.
     */
    fun exportBackupToCustomLocation(
        uri: Uri?,
        suggestedFileName: String = BackupEngine.generateJsonFileName(),
        onComplete: ((CustomExportResult) -> Unit)? = null
    ) {
        if (uri == null) {
            _customExportState.value = BackupExportState.Cancelled
            onComplete?.invoke(CustomExportResult.Cancelled)
            return
        }

        viewModelScope.launch {
            _customExportState.value = BackupExportState.Preparing
            try {
                val dataJson = exportDatabaseJsonContent()
                val settingsJson = exportSettingsJsonContent()

                _customExportState.value = BackupExportState.Saving
                val result = unifiedBackupManager.exportToCustomUri(
                    destinationUri = uri,
                    dataJsonString = dataJson,
                    settingsJsonString = settingsJson,
                    suggestedFileName = suggestedFileName
                )

                when (result) {
                    is CustomExportResult.Success -> {
                        updateLastBackupTimestamp(result.validation.timestamp)
                        _customExportState.value = BackupExportState.Success(
                            fileName = result.fileName,
                            bytesWritten = result.bytesWritten,
                            formattedDate = result.validation.formattedDate,
                            recordsCount = result.validation.counts.totalRecordsCount
                        )
                        showMessage("Backup exported successfully to ${result.fileName}!")
                    }
                    is CustomExportResult.Failure -> {
                        _customExportState.value = BackupExportState.Error(result.errorMessage)
                        showMessage(result.errorMessage)
                    }
                    is CustomExportResult.Cancelled -> {
                        _customExportState.value = BackupExportState.Cancelled
                    }
                }
                onComplete?.invoke(result)
            } catch (e: Exception) {
                val err = "Export failed: ${e.localizedMessage}"
                _customExportState.value = BackupExportState.Error(err)
                showMessage(err)
                onComplete?.invoke(CustomExportResult.Failure(err, e))
            }
        }
    }

    private val _isDriveSyncing = MutableStateFlow(false)
    val isDriveSyncing: StateFlow<Boolean> = _isDriveSyncing.asStateFlow()

    private val _driveBackupHistory = MutableStateFlow<List<File>>(emptyList())
    val driveBackupHistory: StateFlow<List<File>> = _driveBackupHistory.asStateFlow()

    private val _detailedBackupHistory = MutableStateFlow<List<GoogleDriveBackupItem>>(emptyList())
    val detailedBackupHistory: StateFlow<List<GoogleDriveBackupItem>> = _detailedBackupHistory.asStateFlow()

    private val _detectedEmailBackup = MutableStateFlow<GoogleDriveBackupItem?>(null)
    val detectedEmailBackup: StateFlow<GoogleDriveBackupItem?> = _detectedEmailBackup.asStateFlow()

    private val _previouslyUsedEmails = MutableStateFlow<List<String>>(emptyList())
    val previouslyUsedEmails: StateFlow<List<String>> = _previouslyUsedEmails.asStateFlow()

    fun checkEmailBackups(email: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val backups = googleDriveBackupService.findBackupsForEmail(email)
            _detectedEmailBackup.value = backups.firstOrNull()
        }
    }

    fun refreshUsedEmails() {
        viewModelScope.launch(Dispatchers.IO) {
            _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
        }
    }

    fun refreshDriveBackupHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
            _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
        }
    }

    private val _isUserCustomEvaluatorIncome = MutableStateFlow(false)

    // Dashboard Customization
    private val dashboardPrefsStore = application.getSharedPreferences("dashboard_prefs_store", Context.MODE_PRIVATE)

    private fun loadDashboardPreferences(): DashboardPreferences {
        return DashboardPreferences(
            showCharts = dashboardPrefsStore.getBoolean("show_charts", true),
            showProgress = dashboardPrefsStore.getBoolean("show_progress", true),
            showHabits = dashboardPrefsStore.getBoolean("show_habits", true),
            showGoals = dashboardPrefsStore.getBoolean("show_goals", true),
            showReminders = dashboardPrefsStore.getBoolean("show_reminders", true),
            showIncomeEvaluator = dashboardPrefsStore.getBoolean("show_income_evaluator", true),
            showBudgetAlerts = dashboardPrefsStore.getBoolean("show_budget_alerts", false),
            showCloudSync = dashboardPrefsStore.getBoolean("show_cloud_sync", false)
        )
    }

    private fun persistDashboardPreferences(prefs: DashboardPreferences) {
        dashboardPrefsStore.edit()
            .putBoolean("show_charts", prefs.showCharts)
            .putBoolean("show_progress", prefs.showProgress)
            .putBoolean("show_habits", prefs.showHabits)
            .putBoolean("show_goals", prefs.showGoals)
            .putBoolean("show_reminders", prefs.showReminders)
            .putBoolean("show_income_evaluator", prefs.showIncomeEvaluator)
            .putBoolean("show_budget_alerts", prefs.showBudgetAlerts)
            .putBoolean("show_cloud_sync", prefs.showCloudSync)
            .apply()
    }

    private val _dashboardPrefs = MutableStateFlow(loadDashboardPreferences())
    val dashboardPrefs: StateFlow<DashboardPreferences> = _dashboardPrefs.asStateFlow()

    fun updatePreferences(update: DashboardPreferences.() -> DashboardPreferences) {
        val newPrefs = _dashboardPrefs.value.update()
        _dashboardPrefs.value = newPrefs
        persistDashboardPreferences(newPrefs)
    }

    // App Animations & Motion Effects Preference
    private val animationPrefsStore = application.getSharedPreferences("app_animation_prefs", Context.MODE_PRIVATE)
    private val _isAnimationsEnabled = MutableStateFlow(animationPrefsStore.getBoolean("animations_enabled", true))
    val isAnimationsEnabled: StateFlow<Boolean> = _isAnimationsEnabled.asStateFlow()

    fun toggleAnimationsEnabled(enabled: Boolean) {
        _isAnimationsEnabled.value = enabled
        animationPrefsStore.edit().putBoolean("animations_enabled", enabled).apply()
        showMessage(if (enabled) "App animations and visual effects enabled" else "Animations disabled (static performance mode)")
    }

    // App Mode: Learner Mode vs Pro Mode
    private val appModePrefsStore = application.getSharedPreferences("app_mode_prefs", Context.MODE_PRIVATE)
    private val _appMode = MutableStateFlow(
        if (appModePrefsStore.getString("app_mode", AppMode.LEARNER.id) == AppMode.PRO.id) AppMode.PRO else AppMode.LEARNER
    )
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    fun setAppMode(mode: AppMode) {
        _appMode.value = mode
        appModePrefsStore.edit().putString("app_mode", mode.id).apply()
        showMessage(
            if (mode == AppMode.PRO) "Pro Mode activated: Explanations removed & sleek classic view enabled"
            else "Learner Mode activated: Explanations & feature guides available"
        )
    }

    // Quick Entry Widget & Floating Screen Button Configuration
    private val widgetPrefs = WidgetPreferences(application)
    private val _widgetConfig = MutableStateFlow(widgetPrefs.loadConfig())
    val widgetConfig: StateFlow<WidgetConfig> = _widgetConfig.asStateFlow()

    fun updateWidgetConfig(transform: WidgetConfig.() -> WidgetConfig) {
        val current = _widgetConfig.value
        val updated = current.transform()
        _widgetConfig.value = updated
        widgetPrefs.saveConfig(updated)
        try {
            QuickEntryWidgetProvider.updateAllWidgets(getApplication())
        } catch (_: Exception) {}
    }

    fun setWidgetTransparency(percent: Int) {
        updateWidgetConfig { copy(transparencyPercent = percent.coerceIn(20, 100)) }
    }

    fun setWidgetIcon(iconId: String) {
        updateWidgetConfig { copy(selectedIconId = iconId) }
    }

    fun setWidgetColorTheme(color: WidgetGreenColor) {
        updateWidgetConfig { copy(colorTheme = color) }
    }

    fun setWidgetCustomColor(colorHex: Long) {
        val opaqueHex = (colorHex and 0x00FFFFFFL) or 0xFF000000L
        updateWidgetConfig {
            copy(
                colorTheme = WidgetGreenColor.CUSTOM,
                customColorHex = opaqueHex
            )
        }
    }

    fun setWidgetButtonSize(size: WidgetButtonSize) {
        updateWidgetConfig { copy(buttonSize = size) }
    }

    fun setWidgetDefaultAccount(accountId: Long, accountName: String) {
        updateWidgetConfig { copy(defaultAccountId = accountId, defaultAccountName = accountName) }
        showMessage("Widget default account set to: $accountName")
    }

    fun setWidgetDefaultCategory(categoryId: Long, categoryName: String) {
        updateWidgetConfig { copy(defaultCategoryId = categoryId, defaultCategoryName = categoryName) }
        showMessage("Widget default category set to: $categoryName")
    }

    fun setWidgetDefaultEntryType(type: String) {
        updateWidgetConfig { copy(defaultEntryType = type) }
    }

    fun setWidgetInAppFloatingButton(show: Boolean) {
        updateWidgetConfig { copy(showInAppFloatingButton = show) }
        showMessage(if (show) "Screen floating widget button enabled" else "Screen floating widget button disabled")
    }

    // SMS Auto Sensor Configuration & Management
    private val smsSensorPrefs = SmsSensorPreferences(application)
    private val _smsSensorConfig = MutableStateFlow(smsSensorPrefs.loadConfig())
    val smsSensorConfig: StateFlow<SmsSensorConfig> = _smsSensorConfig.asStateFlow()

    fun updateSmsSensorConfig(transform: SmsSensorConfig.() -> SmsSensorConfig) {
        val current = _smsSensorConfig.value
        val updated = current.transform()
        _smsSensorConfig.value = updated
        smsSensorPrefs.saveConfig(updated)
    }

    fun toggleSmsSensor(enabled: Boolean) {
        updateSmsSensorConfig { copy(isEnabled = enabled) }
        showMessage(if (enabled) "SMS Auto Sensor activated" else "SMS Auto Sensor deactivated")
    }

    fun toggleSmsDirectAutoAdd(direct: Boolean) {
        updateSmsSensorConfig { copy(directAutoAdd = direct) }
        showMessage(if (direct) "Direct Automatic Ledger Input enabled" else "Notification Review mode enabled")
    }

    fun toggleSmsFilterBySenders(filter: Boolean) {
        updateSmsSensorConfig { copy(filterBySenders = filter) }
        showMessage(if (filter) "Filtering by trusted senders only" else "Listening to all SMS senders")
    }

    fun toggleSmsFilterByKeywords(filter: Boolean) {
        updateSmsSensorConfig { copy(filterByKeywords = filter) }
    }

    fun toggleSmsAutoMatchSenderToAccount(match: Boolean) {
        updateSmsSensorConfig { copy(autoMatchSenderToAccount = match) }
    }

    fun setSmsDefaultAccount(accountId: Long, accountName: String) {
        updateSmsSensorConfig { copy(defaultAccountId = accountId, defaultAccountName = accountName) }
        showMessage("Default SMS Account set to: $accountName")
    }

    fun setSmsMinAmountThreshold(threshold: Double) {
        updateSmsSensorConfig { copy(minAmountThreshold = threshold) }
    }

    fun addAllowedSender(sender: String) {
        val clean = sender.trim().uppercase(Locale.ROOT)
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            if (!allowedSenders.contains(clean)) copy(allowedSenders = allowedSenders + clean) else this
        }
        showMessage("Added '$clean' to trusted senders")
    }

    fun removeAllowedSender(sender: String) {
        updateSmsSensorConfig {
            copy(allowedSenders = allowedSenders.filterNot { it.equals(sender, ignoreCase = true) })
        }
        showMessage("Removed '$sender' from trusted senders")
    }

    fun resetAllowedSendersToDefault() {
        updateSmsSensorConfig { copy(allowedSenders = SmsSensorConfig.defaultPresetSenders) }
        showMessage("Reset trusted senders to defaults")
    }

    fun addCustomRequiredKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            if (!customRequiredKeywords.contains(clean)) copy(customRequiredKeywords = customRequiredKeywords + clean) else this
        }
        showMessage("Added required trigger keyword: '$clean'")
    }

    fun removeCustomRequiredKeyword(keyword: String) {
        updateSmsSensorConfig {
            copy(customRequiredKeywords = customRequiredKeywords.filterNot { it.equals(keyword, ignoreCase = true) })
        }
    }

    fun addIncomeKeyword(keyword: String) {
        val clean = keyword.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            if (!incomeKeywords.contains(clean)) copy(incomeKeywords = incomeKeywords + clean) else this
        }
        showMessage("Added income keyword: '$clean'")
    }

    fun removeIncomeKeyword(keyword: String) {
        updateSmsSensorConfig {
            copy(incomeKeywords = incomeKeywords.filterNot { it.equals(keyword, ignoreCase = true) })
        }
    }

    fun addExpenseKeyword(keyword: String) {
        val clean = keyword.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            if (!expenseKeywords.contains(clean)) copy(expenseKeywords = expenseKeywords + clean) else this
        }
        showMessage("Added expense keyword: '$clean'")
    }

    fun removeExpenseKeyword(keyword: String) {
        updateSmsSensorConfig {
            copy(expenseKeywords = expenseKeywords.filterNot { it.equals(keyword, ignoreCase = true) })
        }
    }

    fun addUserName(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            if (userNames.none { it.equals(clean, ignoreCase = true) }) copy(userNames = userNames + clean) else this
        }
        showMessage("Added '$clean' to your account names")
    }

    fun removeUserName(name: String) {
        updateSmsSensorConfig {
            copy(userNames = userNames.filterNot { it.equals(name, ignoreCase = true) })
        }
    }

    fun addIncomeSource(source: String, categoryGroup: String = "") {
        val clean = source.trim()
        if (clean.isBlank()) return
        updateSmsSensorConfig {
            val updatedSources = if (incomeSources.none { it.equals(clean, ignoreCase = true) }) {
                incomeSources + clean
            } else incomeSources
            val updatedGroups = if (categoryGroup.isNotBlank()) {
                incomeSourceGroups + (clean.lowercase(Locale.ROOT) to categoryGroup.trim())
            } else incomeSourceGroups
            copy(incomeSources = updatedSources, incomeSourceGroups = updatedGroups)
        }
        showMessage("Added '$clean' to income sources")
    }

    fun removeIncomeSource(source: String) {
        updateSmsSensorConfig {
            copy(
                incomeSources = incomeSources.filterNot { it.equals(source, ignoreCase = true) },
                incomeSourceGroups = incomeSourceGroups.filterKeys { !it.equals(source, ignoreCase = true) }
            )
        }
    }

    fun removeMerchantMemory(key: String) {
        updateSmsSensorConfig {
            copy(merchantMemory = merchantMemory.filterKeys { !it.equals(key, ignoreCase = true) })
        }
    }

    private fun buildLiveSmsContext(): Triple<List<SmsOwnAccount>, List<SmsRecentTransaction>, SmsCategoryCatalog> {
        val ownAccounts = accounts.value.map { acc ->
            SmsOwnAccount(
                id = acc.id,
                name = acc.name,
                type = acc.type,
                group = acc.group,
                currency = acc.currency,
                phoneNumbers = acc.phoneNumbersCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                accountNumbers = acc.accountNumbersCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                senderIds = acc.smsSenderIdsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                currentBalance = acc.currentBalance
            )
        }

        val cutoff = System.currentTimeMillis() - 72L * 60L * 60L * 1000L
        val dbRecent = transactions.value
            .filter { it.dateMillis >= cutoff }
            .map { tx ->
                SmsRecentTransaction(
                    id = tx.id,
                    type = tx.type,
                    amount = tx.amount,
                    fee = tx.transferRateOrFee,
                    currency = tx.currency,
                    dateMillis = tx.dateMillis,
                    referenceCode = tx.referenceCode,
                    provider = tx.provider,
                    fromAccountId = tx.fromAccountId,
                    toAccountId = tx.toAccountId,
                    counterpartyName = tx.counterpartyName,
                    counterpartyNumber = tx.counterpartyNumber,
                    balanceAfter = tx.balanceAfter,
                    rawText = tx.rawSharedText ?: "",
                    isPendingReview = false,
                    title = tx.title,
                    notes = tx.notes
                )
            }
        val pendingRecent = smsSensorPrefs.loadPendingReviews().map { r ->
            SmsRecentTransaction(
                id = r.id,
                type = r.type,
                amount = r.amount,
                fee = r.fee,
                currency = r.currency,
                dateMillis = r.dateMillis,
                referenceCode = r.referenceCode,
                provider = r.provider,
                fromAccountId = r.fromAccountId,
                toAccountId = r.toAccountId,
                counterpartyName = r.counterpartyName,
                counterpartyNumber = r.counterpartyNumber,
                balanceAfter = r.balanceAfter,
                rawText = r.rawSmsBody,
                isPendingReview = true,
                title = r.title,
                notes = r.note
            )
        }

        val expGroups = LinkedHashMap<String, List<String>>()
        CategoryRegistry.expenseCategories.forEach { (k, v) -> expGroups[k] = v }
        CategoryRegistry.otherCategories.forEach { (k, v) -> expGroups.putIfAbsent(k, v) }
        val incGroups = LinkedHashMap<String, List<String>>()
        CategoryRegistry.incomeCategories.forEach { (k, v) -> incGroups[k] = v }
        customCategories.value.forEach { cc ->
            val subs = cc.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            if (cc.type.equals("INCOME", ignoreCase = true)) {
                incGroups[cc.name] = ((incGroups[cc.name] ?: emptyList()) + subs).distinct()
            } else {
                expGroups[cc.name] = ((expGroups[cc.name] ?: emptyList()) + subs).distinct()
            }
        }
        return Triple(ownAccounts, dbRecent + pendingRecent, SmsCategoryCatalog(expGroups, incGroups))
    }

    fun testParseSms(sender: String, smsBody: String): SmsDetectionResult {
        val baseCurr = baseCurrency.value
        val (ownAccounts, recentTxs, catalog) = buildLiveSmsContext()
        return SmsTransactionParser.parseSms(
            senderAddress = sender,
            smsBody = smsBody,
            config = _smsSensorConfig.value,
            fallbackCurrency = baseCurr,
            ownAccounts = ownAccounts,
            recentTransactions = recentTxs,
            categoryCatalog = catalog,
            receivedAtMillis = System.currentTimeMillis()
        )
    }

    fun parseSharedTextWithSmsEngine(
        rawText: String,
        senderAddress: String = "",
        receivedAtMillis: Long = System.currentTimeMillis()
    ): SmsDetectionResult {
        val (ownAccounts, recentTxs, catalog) = buildLiveSmsContext()
        val cfg = _smsSensorConfig.value.let {
            if (senderAddress.isBlank()) it.copy(filterBySenders = false, filterByKeywords = false)
            else it
        }
        return SmsTransactionParser.parseSms(
            senderAddress = senderAddress,
            smsBody = rawText,
            config = cfg,
            fallbackCurrency = baseCurrency.value,
            ownAccounts = ownAccounts,
            recentTransactions = recentTxs,
            categoryCatalog = catalog,
            receivedAtMillis = receivedAtMillis
        )
    }

    fun ingestAutoDetectedTransaction(result: SmsDetectionResult, rawSms: String) {
        if (!result.isMatched || result.action == SmsParseAction.IGNORE) {
            showMessage("SMS ignored: ${result.reason}")
            return
        }
        viewModelScope.launch {
            try {
                val accs = accounts.value

                if (result.action == SmsParseAction.MERGE && result.mergeWithId != null && result.mergeWithId > 0L) {
                    val existing = repository.getTransactionById(result.mergeWithId)
                    if (existing != null) {
                        val mergedType = if (result.type.equals("TRANSFER", true) || existing.type.equals("TRANSFER", true)) "TRANSFER" else existing.type
                        val mergedFrom = if (mergedType == "TRANSFER") (result.fromAccountId ?: existing.fromAccountId) else (existing.fromAccountId ?: result.fromAccountId)
                        val mergedTo = if (mergedType == "TRANSFER") (result.toAccountId ?: existing.toAccountId) else (existing.toAccountId ?: result.toAccountId)
                        val primaryAcc = accs.find { it.id == (mergedFrom ?: mergedTo) }
                        val finalCurr = primaryAcc?.currency ?: existing.currency
                        val incomingFee = if (result.currency.equals(finalCurr, true)) result.fee else CurrencyService.convert(result.fee, result.currency, finalCurr)
                        val mergedTitle = if (mergedType == "TRANSFER" && mergedFrom != null && mergedTo != null) {
                            "Transfer: ${accs.find { it.id == mergedFrom }?.name ?: "Account"} → ${accs.find { it.id == mergedTo }?.name ?: "Account"}"
                        } else if (result.cleanTitle.length > existing.title.length) result.cleanTitle else existing.title
                        val merged = existing.copy(
                            title = mergedTitle,
                            type = mergedType,
                            fromAccountId = mergedFrom,
                            toAccountId = mergedTo,
                            transferRateOrFee = maxOf(existing.transferRateOrFee, incomingFee),
                            counterpartyName = if (result.counterpartyName.length > existing.counterpartyName.length) result.counterpartyName else existing.counterpartyName,
                            counterpartyNumber = existing.counterpartyNumber.ifBlank { result.counterpartyNumber },
                            referenceCode = existing.referenceCode.ifBlank { result.referenceCode },
                            provider = if (existing.provider.isBlank()) result.provider else existing.provider,
                            balanceAfter = result.balanceAfter ?: existing.balanceAfter,
                            balanceGap = result.balanceGap ?: existing.balanceGap,
                            needsCheck = existing.needsCheck || result.needsCheck,
                            checkNote = listOf(existing.checkNote, result.checkNote).filter { it.isNotBlank() }.distinct().joinToString("; "),
                            rawSharedText = listOfNotNull(existing.rawSharedText, rawSms).distinct().joinToString("\n---\n"),
                            notes = listOf(existing.notes, "Merged SMS: ${result.note.ifBlank { result.reason }}").filter { it.isNotBlank() }.joinToString(" | "),
                            updatedAt = System.currentTimeMillis()
                        )
                        updateTransaction(merged)
                        smsSensorPrefs.removePendingReviewByRawText(rawSms)
                        showMessage("Merged with existing transaction (#${existing.id})")
                        return@launch
                    }
                }

                val targetAccount = (result.fromAccountId ?: result.toAccountId)?.let { id -> accs.find { it.id == id } }
                    ?: _smsSensorConfig.value.defaultAccountId.takeIf { it > 0 }?.let { id -> accs.find { it.id == id } }
                    ?: accs.firstOrNull()

                val finalFrom = when (result.type.uppercase(Locale.ROOT)) {
                    "INCOME" -> null
                    "TRANSFER" -> result.fromAccountId ?: targetAccount?.id
                    else -> result.fromAccountId ?: targetAccount?.id
                }
                val finalTo = when (result.type.uppercase(Locale.ROOT)) {
                    "EXPENSE" -> null
                    "TRANSFER" -> result.toAccountId
                    else -> result.toAccountId ?: targetAccount?.id
                }
                val primaryAcc = accs.find { it.id == (finalFrom ?: finalTo) } ?: targetAccount
                val finalCurr = primaryAcc?.currency ?: result.currency
                val convertedAmt = if (result.currency.equals(finalCurr, true)) result.amount else CurrencyService.convert(result.amount, result.currency, finalCurr)
                val convertedFee = if (result.currency.equals(finalCurr, true)) result.fee else CurrencyService.convert(result.fee, result.currency, finalCurr)

                val notes = listOfNotNull(
                    result.note.takeIf { it.isNotBlank() },
                    "SMS: ${result.senderAddress.ifBlank { result.provider }}",
                    result.referenceCode.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                    convertedFee.takeIf { it > 0 }?.let { "Fee: ${CurrencyService.format(it, finalCurr)}" },
                    result.balanceGap?.takeIf { Math.abs(it) > 0.01 }?.let { "Balance gap: ${CurrencyService.format(it, finalCurr)}" },
                    result.checkNote.takeIf { it.isNotBlank() }?.let { "Flag: $it" }
                ).joinToString(" • ")

                val tx = TransactionEntity(
                    title = result.cleanTitle.ifBlank { result.counterpartyName.ifBlank { result.senderAddress } },
                    amount = convertedAmt,
                    currency = finalCurr,
                    type = result.type.uppercase(Locale.ROOT),
                    category = result.category.ifBlank { "Others" },
                    subcategory = result.subcategory.ifBlank { if (result.counterpartyName.isNotBlank()) result.counterpartyName else "SMS Feed" },
                    dateMillis = result.dateMillis,
                    notes = notes,
                    rawSharedText = rawSms,
                    isAutoParsed = true,
                    fromAccountId = finalFrom,
                    toAccountId = finalTo,
                    transferRateOrFee = convertedFee,
                    needsCheck = result.needsCheck,
                    checkNote = result.checkNote,
                    referenceCode = result.referenceCode,
                    provider = result.provider,
                    balanceAfter = result.balanceAfter,
                    balanceGap = result.balanceGap,
                    counterpartyName = result.counterpartyName,
                    counterpartyNumber = result.counterpartyNumber,
                    possibleDuplicateOf = result.possibleDuplicateOf,
                    confidence = result.confidence
                )

                repository.insertTransaction(tx)

                when (tx.type) {
                    "INCOME" -> {
                        if (finalTo != null) {
                            val acc = repository.getAccountById(finalTo)
                            if (acc != null) {
                                val delta = if (finalCurr.equals(acc.currency, true)) convertedAmt else CurrencyService.convert(convertedAmt, finalCurr, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                                syncAccountChangeToLinkedGoals(finalTo, delta, "Auto SMS income: ${tx.title}", tx.dateMillis)
                            }
                        }
                    }
                    "EXPENSE" -> {
                        if (finalFrom != null) {
                            val acc = repository.getAccountById(finalFrom)
                            if (acc != null) {
                                val totalDebit = convertedAmt + convertedFee
                                val delta = if (finalCurr.equals(acc.currency, true)) totalDebit else CurrencyService.convert(totalDebit, finalCurr, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - delta))
                                syncAccountChangeToLinkedGoals(finalFrom, -delta, "Auto SMS expense: ${tx.title}", tx.dateMillis)
                            }
                        }
                    }
                    "TRANSFER" -> {
                        if (finalFrom != null) {
                            val acc = repository.getAccountById(finalFrom)
                            if (acc != null) {
                                val totalDebit = convertedAmt + convertedFee
                                val delta = if (finalCurr.equals(acc.currency, true)) totalDebit else CurrencyService.convert(totalDebit, finalCurr, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - delta))
                                syncAccountChangeToLinkedGoals(finalFrom, -delta, "Auto SMS transfer out: ${tx.title}", tx.dateMillis)
                            }
                        }
                        if (finalTo != null) {
                            val acc = repository.getAccountById(finalTo)
                            if (acc != null) {
                                val delta = if (finalCurr.equals(acc.currency, true)) convertedAmt else CurrencyService.convert(convertedAmt, finalCurr, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                                syncAccountChangeToLinkedGoals(finalTo, delta, "Auto SMS transfer in: ${tx.title}", tx.dateMillis)
                            }
                        }
                    }
                }

                smsSensorPrefs.removePendingReviewByRawText(rawSms)
                val formatted = CurrencyService.formatDisplayAmount(convertedAmt, finalCurr)
                val flag = if (result.needsCheck) "🔴" else "🟢"
                showMessage("$flag Auto-Entry saved: $formatted (${tx.title})")
            } catch (e: Exception) {
                showMessage("Failed to ingest auto-entry: ${e.localizedMessage}")
            }
        }
    }

    fun correctAndVerifyAutoEntry(
        transactionId: Long,
        newTitle: String,
        newAmount: Double,
        newType: String,
        newCategory: String,
        newSubcategory: String,
        fromAccountId: Long? = null,
        toAccountId: Long? = null,
        newNotes: String,
        newDescription: String = "",
        keepAutoBadge: Boolean = true,
        newAccountId: Long? = null
    ) {
        val effectiveFromAccount = fromAccountId ?: if (newType != "INCOME") newAccountId else null
        val effectiveToAccount = toAccountId ?: if (newType == "INCOME") newAccountId else null
        viewModelScope.launch {
            try {
                val existing = repository.getTransactionById(transactionId) ?: return@launch
                val updated = existing.copy(
                    title = newTitle,
                    amount = newAmount,
                    type = newType,
                    category = newCategory,
                    subcategory = newSubcategory,
                    notes = newNotes,
                    rawSharedText = if (newDescription.isNotBlank()) newDescription else existing.rawSharedText,
                    fromAccountId = if (newType == "INCOME") null else effectiveFromAccount,
                    toAccountId = if (newType == "EXPENSE") null else effectiveToAccount,
                    isAutoParsed = keepAutoBadge,
                    needsCheck = false,
                    checkNote = "",
                    updatedAt = System.currentTimeMillis()
                )
                updateTransaction(updated)

                // Save MERCHANT_MEMORY whenever user confirms/corrects a detected record
                val merchantCandidate = existing.counterpartyName.ifBlank { newTitle }
                val normKey = SmsTransactionParser.normalizeMerchantKey(merchantCandidate)
                if (normKey.isNotBlank() && newCategory.isNotBlank() && !newType.equals("TRANSFER", ignoreCase = true)) {
                    smsSensorPrefs.saveMerchantMemory(normKey, newCategory)
                    _smsSensorConfig.value = _smsSensorConfig.value.copy(
                        merchantMemory = _smsSensorConfig.value.merchantMemory + (normKey to newCategory)
                    )
                }

                showMessage("Auto entry verified & flag cleared!")
            } catch (e: Exception) {
                showMessage("Error updating transaction: ${e.localizedMessage}")
            }
        }
    }

    fun saveMerchantMemoryForEntry(merchantName: String, category: String) {
        val normKey = SmsTransactionParser.normalizeMerchantKey(merchantName)
        if (normKey.isBlank() || category.isBlank()) return
        smsSensorPrefs.saveMerchantMemory(normKey, category)
        _smsSensorConfig.value = _smsSensorConfig.value.copy(
            merchantMemory = _smsSensorConfig.value.merchantMemory + (normKey to category)
        )
    }

    fun dismissPendingSmsReview(reviewId: Long) {
        smsSensorPrefs.removePendingReview(reviewId)
    }

    fun dismissPendingSmsReviewByRawText(rawText: String) {
        smsSensorPrefs.removePendingReviewByRawText(rawText)
    }

    fun toggleAppMode() {
        val next = if (_appMode.value == AppMode.PRO) AppMode.LEARNER else AppMode.PRO
        setAppMode(next)
    }

    // Sync feedback animation event (subtle Lottie / Compose feedback)
    data class SyncAnimationEvent(
        val title: String,
        val subtitle: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    private val _syncAnimationEvent = MutableStateFlow<SyncAnimationEvent?>(null)
    val syncAnimationEvent: StateFlow<SyncAnimationEvent?> = _syncAnimationEvent.asStateFlow()

    fun triggerSyncAnimation(title: String, subtitle: String = "") {
        if (_isAnimationsEnabled.value) {
            _syncAnimationEvent.value = SyncAnimationEvent(title, subtitle)
        }
    }

    fun clearSyncAnimation() {
        _syncAnimationEvent.value = null
    }

    // Journal & Next Expense Sorting & Customization (Persisted)
    private val sortPrefsStore = application.getSharedPreferences("sort_order_prefs", Context.MODE_PRIVATE)

    private val _journalSortOption = MutableStateFlow(
        try {
            JournalSortOption.valueOf(
                sortPrefsStore.getString("journal_sort_option", JournalSortOption.DEFAULT.name)
                    ?: JournalSortOption.DEFAULT.name
            )
        } catch (_: Exception) {
            JournalSortOption.DEFAULT
        }
    )
    val journalSortOption: StateFlow<JournalSortOption> = _journalSortOption.asStateFlow()

    fun setJournalSortOption(option: JournalSortOption) {
        _journalSortOption.value = option
        sortPrefsStore.edit().putString("journal_sort_option", option.name).apply()
    }

    private val _nextExpenseSortOption = MutableStateFlow(
        try {
            NextExpenseSortOption.valueOf(
                sortPrefsStore.getString("next_expense_sort_option", NextExpenseSortOption.DEFAULT.name)
                    ?: NextExpenseSortOption.DEFAULT.name
            )
        } catch (_: Exception) {
            NextExpenseSortOption.DEFAULT
        }
    )
    val nextExpenseSortOption: StateFlow<NextExpenseSortOption> = _nextExpenseSortOption.asStateFlow()

    fun setNextExpenseSortOption(option: NextExpenseSortOption) {
        _nextExpenseSortOption.value = option
        sortPrefsStore.edit().putString("next_expense_sort_option", option.name).apply()
    }

    // Allocation Strategy Frameworks Persistence & Management
    private val allocationPrefs = application.getSharedPreferences("allocation_framework_prefs", Context.MODE_PRIVATE)

    private val _frameworks = MutableStateFlow<List<AllocationStrategyFramework>>(loadFrameworks())
    val frameworks: StateFlow<List<AllocationStrategyFramework>> = _frameworks.asStateFlow()

    // Income Evaluator Plan
    private val _allocationPlan = MutableStateFlow(
        IncomeAllocationPlan(
            totalIncome = 3000.0,
            selectedFramework = loadSelectedFramework(_frameworks.value)
        )
    )
    val allocationPlan: StateFlow<IncomeAllocationPlan> = _allocationPlan.asStateFlow()

    private fun loadFrameworks(): List<AllocationStrategyFramework> {
        val json = allocationPrefs.getString("saved_frameworks", null)
        return AllocationStrategyFramework.decodeList(json)
    }

    private fun loadSelectedFramework(currentList: List<AllocationStrategyFramework>): AllocationStrategyFramework {
        val selectedId = allocationPrefs.getString("selected_framework_id", null)
        return currentList.firstOrNull { it.id == selectedId } 
            ?: currentList.firstOrNull() 
            ?: AllocationStrategyFramework.defaultFrameworks().first()
    }

    private fun persistFrameworks(list: List<AllocationStrategyFramework>) {
        allocationPrefs.edit()
            .putString("saved_frameworks", AllocationStrategyFramework.encodeList(list))
            .apply()
    }

    private fun persistSelectedFrameworkId(id: String) {
        allocationPrefs.edit()
            .putString("selected_framework_id", id)
            .apply()
    }

    private val database = AppDatabase.getDatabase(application, viewModelScope)
    private val repository: FinanceRepository = FinanceRepository(database)

    // Currencies & Language
    val baseCurrency: StateFlow<String> = CurrencyService.baseCurrency
    val rates = CurrencyService.rates
    val lastSynced = CurrencyService.lastSyncedMillis
    val currentLanguage: StateFlow<AppLanguage> = LanguageService.currentLanguage

    // Transactions
    val transactions: StateFlow<List<TransactionEntity>> = repository.allTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Budgets
    val budgets: StateFlow<List<BudgetEntity>> = repository.allBudgets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Goals
    val goals: StateFlow<List<GoalEntity>> = repository.allGoals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Habits
    val habits: StateFlow<List<HabitEntity>> = repository.allHabits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Notes & Reminders
    val notes: StateFlow<List<JournalNoteEntity>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Pinned Planner Rule
    private val plannerPrefs = application.getSharedPreferences("planner_prefs", Context.MODE_PRIVATE)
    private val _pinnedRuleId = MutableStateFlow<Long?>(
        if (plannerPrefs.contains("pinned_rule_id")) {
            val saved = plannerPrefs.getLong("pinned_rule_id", -1L)
            if (saved != -1L) saved else null
        } else {
            null
        }
    )
    val pinnedRuleId: StateFlow<Long?> = _pinnedRuleId.asStateFlow()

    fun pinRule(ruleId: Long) {
        _pinnedRuleId.value = ruleId
        plannerPrefs.edit().putLong("pinned_rule_id", ruleId).apply()
        showMessage("Rule pinned to Planner header")
    }

    fun unpinRule(ruleId: Long? = null) {
        if (ruleId == null || _pinnedRuleId.value == ruleId) {
            _pinnedRuleId.value = null
            plannerPrefs.edit().putLong("pinned_rule_id", -1L).apply()
            showMessage("Rule unpinned")
        }
    }

    fun duplicateNote(note: JournalNoteEntity) {
        viewModelScope.launch {
            val copy = note.copy(
                id = 0,
                title = if (note.title.endsWith(" (Copy)")) note.title else "${note.title} (Copy)",
                timestampMillis = System.currentTimeMillis()
            )
            repository.insertNote(copy)
            showMessage("Duplicated '${note.title}'")
        }
    }

    // Next Expenses (Upcoming Expenses)
    val nextExpenses: StateFlow<List<NextExpenseEntity>> = repository.allNextExpenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // User Feedback
    val feedbackList: StateFlow<List<UserFeedbackEntity>> = repository.allFeedback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Account Ordering & Group Ordering Preferences
    private val accountOrderPrefs = application.getSharedPreferences("account_order_prefs", Context.MODE_PRIVATE)

    private val _accountOrderIds = MutableStateFlow<List<Long>>(
        accountOrderPrefs.getString("account_order_ids", "")
            ?.split(",")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?: emptyList()
    )
    val accountOrderIds: StateFlow<List<Long>> = _accountOrderIds.asStateFlow()

    private val _accountGroupOrder = MutableStateFlow<List<String>>(
        accountOrderPrefs.getString("account_group_order", null)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: listOf("In hand", "buz & savings ✨📠", "Network 💰", "Network", "Banks", "Savings / Investments", "Investments", "Savings", "Cash", "Liabilities", "Other")
    )
    val accountGroupOrder: StateFlow<List<String>> = _accountGroupOrder.asStateFlow()

    private val _isAccountsTabActive = MutableStateFlow(false)
    val isAccountsTabActive: StateFlow<Boolean> = _isAccountsTabActive.asStateFlow()

    fun setAccountsTabActive(active: Boolean) {
        _isAccountsTabActive.value = active
    }

    private val _isSettingsSubPageActive = MutableStateFlow(false)
    val isSettingsSubPageActive: StateFlow<Boolean> = _isSettingsSubPageActive.asStateFlow()

    fun setSettingsSubPageActive(active: Boolean) {
        _isSettingsSubPageActive.value = active
    }

    private val _isDetailedFinancialPageActive = MutableStateFlow(false)
    val isDetailedFinancialPageActive: StateFlow<Boolean> = _isDetailedFinancialPageActive.asStateFlow()

    fun setDetailedFinancialPageActive(active: Boolean) {
        _isDetailedFinancialPageActive.value = active
    }

    private val _showAddMilestoneOrGoalDialog = MutableStateFlow(false)
    val showAddMilestoneOrGoalDialog: StateFlow<Boolean> = _showAddMilestoneOrGoalDialog.asStateFlow()

    fun triggerAddMilestoneOrGoal() {
        _showAddMilestoneOrGoalDialog.value = true
    }

    fun dismissAddMilestoneOrGoal() {
        _showAddMilestoneOrGoalDialog.value = false
    }

    fun updateAccountOrder(newIds: List<Long>) {
        _accountOrderIds.value = newIds
        accountOrderPrefs.edit().putString("account_order_ids", newIds.joinToString(",")).apply()
    }

    fun updateAccountGroupOrder(newGroups: List<String>) {
        _accountGroupOrder.value = newGroups
        accountOrderPrefs.edit().putString("account_group_order", newGroups.joinToString(",")).apply()
    }

    // Accounts Management ordered by user preferences
    val accounts: StateFlow<List<AccountEntity>> = combine(repository.allAccounts, _accountOrderIds) { rawAccounts, orderIds ->
        if (orderIds.isEmpty()) {
            rawAccounts
        } else {
            rawAccounts.sortedWith(Comparator { a1, a2 ->
                val idx1 = orderIds.indexOf(a1.id)
                val idx2 = orderIds.indexOf(a2.id)
                when {
                    idx1 != -1 && idx2 != -1 -> idx1.compareTo(idx2)
                    idx1 != -1 -> -1
                    idx2 != -1 -> 1
                    else -> a1.id.compareTo(a2.id)
                }
            })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Custom Categories
    val customCategories: StateFlow<List<CustomCategoryEntity>> = repository.allCustomCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Allocation Strategy Buckets
    val allocationBuckets: StateFlow<List<AllocationBucketEntity>> = repository.allAllocationBuckets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Allocation Groups & Subdivisions
    val allocationGroups: StateFlow<List<AllocationGroupEntity>> = repository.allAllocationGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allocationSubdivisions: StateFlow<List<AllocationSubdivisionEntity>> = repository.allAllocationSubdivisions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allocationGroupsWithSubdivisions: StateFlow<List<AllocationGroupWithSubdivisions>> =
        combine(allocationGroups, allocationSubdivisions) { groups, subs ->
            val distinctGroups = groups.distinctBy { it.name.trim().lowercase() }
            distinctGroups.map { group ->
                AllocationGroupWithSubdivisions(
                    group = group,
                    subdivisions = subs.filter { it.groupId == group.id }
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Transfer Rate Guides
    val transferRateGuides: StateFlow<List<TransferRateGuideEntity>> = repository.allTransferRateGuides
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())


    // Cloud Sync & Device Backup State
    private val syncPrefs = application.getSharedPreferences("sync_backup_prefs", Context.MODE_PRIVATE)

    private val _isCloudSyncEnabled = MutableStateFlow(syncPrefs.getBoolean("cloud_sync_enabled", true))
    val isCloudSyncEnabled: StateFlow<Boolean> = _isCloudSyncEnabled.asStateFlow()

    private val _lastBackupTimestamp = MutableStateFlow(syncPrefs.getLong("last_backup_timestamp", 0L))
    val lastBackupTimestamp: StateFlow<Long> = _lastBackupTimestamp.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    init {
        LanguageService.initialize(application)
        CurrencyService.initialize(application)
        // Deduplicate ONLY exact duplicate allocation group names (never delete valid 3rd/4th groups!)
        viewModelScope.launch(Dispatchers.IO) {
            repository.allAllocationGroups.collect { groups ->
                val seenNames = mutableSetOf<String>()
                val duplicatesToDelete = mutableListOf<AllocationGroupEntity>()
                for (grp in groups) {
                    val key = grp.name.trim().lowercase()
                    if (key in seenNames) {
                        duplicatesToDelete.add(grp)
                    } else {
                        seenNames.add(key)
                    }
                }
                for (dup in duplicatesToDelete) {
                    repository.deleteAllocationGroup(dup)
                }
            }
        }
        viewModelScope.launch {
            repository.allTransactions.collect { txs ->
                if (!_isUserCustomEvaluatorIncome.value) {
                    val accumulatedInc = txs.filter { it.type.equals("INCOME", ignoreCase = true) }
                        .sumOf { CurrencyService.convert(it.amount, it.currency, CurrencyService.baseCurrency.value) }
                    if (accumulatedInc > 0) {
                        _allocationPlan.value = _allocationPlan.value.copy(totalIncome = accumulatedInc)
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
            _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
            unifiedBackupManager.refreshBackups()
            val cfg = unifiedBackupManager.config.value
            if (cfg.isAutoBackupEnabled) {
                BackupSyncScheduler.schedulePeriodicBackup(application, cfg.autoFrequency)
            }
            if (unifiedBackupManager.isAutoBackupDue()) {
                performUnifiedBackup(isAuto = true, isSilent = true)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawTxs = repository.getAllTransactionsList()
                val rawAccs = repository.getAllAccountsList()
                if (rawAccs.isNotEmpty()) {
                    val primaryAcc = rawAccs.first()
                    rawTxs.forEach { tx ->
                        if (tx.fromAccountId == null && tx.toAccountId == null) {
                            val matchedAcc = rawAccs.find { acc ->
                                tx.notes.contains(acc.name, ignoreCase = true) ||
                                (acc.name.contains("Cash", ignoreCase = true) && tx.notes.contains("Cash", ignoreCase = true)) ||
                                (acc.name.contains("M-Pesa", ignoreCase = true) && tx.notes.contains("M-Pesa", ignoreCase = true)) ||
                                (acc.name.contains("HaloPesa", ignoreCase = true) && tx.notes.contains("HaloPesa", ignoreCase = true))
                            } ?: primaryAcc

                            if (tx.type.equals("INCOME", ignoreCase = true)) {
                                repository.updateTransaction(tx.copy(toAccountId = matchedAcc.id))
                            } else if (tx.type.equals("TRANSFER", ignoreCase = true)) {
                                val destAcc = rawAccs.find { it.id != matchedAcc.id } ?: primaryAcc
                                repository.updateTransaction(tx.copy(fromAccountId = matchedAcc.id, toAccountId = destAcc.id))
                            } else {
                                repository.updateTransaction(tx.copy(fromAccountId = matchedAcc.id))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        viewModelScope.launch {
            repository.allNotes.collect { noteList ->
                if (!plannerPrefs.contains("pinned_rule_id") && _pinnedRuleId.value == null) {
                    val defaultRule = noteList.find { it.tag == "RULE" }
                    if (defaultRule != null) {
                        _pinnedRuleId.value = defaultRule.id
                        plannerPrefs.edit().putLong("pinned_rule_id", defaultRule.id).apply()
                    }
                }
            }
        }
    }

    fun updateGoogleDriveConfig(
        email: String,
        isEnabled: Boolean,
        frequency: BackupFrequency,
        folderName: String = "GFinance_Backups",
        maxRetentionCount: Int = 10
    ) {
        val updated = _googleDriveConfig.value.copy(
            email = email.trim(),
            isEnabled = isEnabled,
            frequency = frequency,
            folderName = folderName.trim().ifBlank { "GFinance_Backups" },
            maxRetentionCount = maxRetentionCount
        )
        _googleDriveConfig.value = updated
        googleDriveBackupService.saveConfig(updated)
        showMessage("Google Drive backup settings saved (Folder: ${updated.folderName})")
    }

    fun connectGoogleAccount(email: String) {
        val updated = googleDriveBackupService.connectAccount(email)
        _googleDriveConfig.value = updated
        _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
        checkEmailBackups(email)
        showMessage("Google Account connected: $email")
    }

    fun disconnectGoogleAccount() {
        val updated = googleDriveBackupService.disconnectAccount()
        _googleDriveConfig.value = updated
        showMessage("Google Account disconnected (Local-only mode active)")
    }

    fun exportSettingsJsonContent(): String {
        val root = org.json.JSONObject()
        root.put("baseCurrency", baseCurrency.value)
        root.put("incomeEvaluatorAmount", _allocationPlan.value.totalIncome)
        root.put("isUserCustomEvaluatorIncome", _isUserCustomEvaluatorIncome.value)
        root.put("selectedFrameworkId", _allocationPlan.value.selectedFramework.id)
        root.put("selectedFrameworkName", _allocationPlan.value.selectedFramework.name)
        root.put("selectedLanguageCode", currentLanguage.value.code)
        root.put("appMode", _appMode.value.id)

        val pinnedId = _pinnedRuleId.value
        if (pinnedId != null && pinnedId > 0) {
            root.put("pinnedRuleId", pinnedId)
        }

        // Frameworks serialization
        val fwArray = org.json.JSONArray()
        _frameworks.value.forEach { fw ->
            fwArray.put(fw.toJson())
        }
        root.put("customFrameworks", fwArray)

        val prefs = _dashboardPrefs.value
        val prefsJson = org.json.JSONObject().apply {
            put("showCharts", prefs.showCharts)
            put("showProgress", prefs.showProgress)
            put("showHabits", prefs.showHabits)
            put("showGoals", prefs.showGoals)
            put("showReminders", prefs.showReminders)
            put("showIncomeEvaluator", prefs.showIncomeEvaluator)
            put("showBudgetAlerts", prefs.showBudgetAlerts)
            put("showCloudSync", prefs.showCloudSync)
        }
        root.put("dashboardPreferences", prefsJson)

        val driveCfg = _googleDriveConfig.value
        val driveJson = org.json.JSONObject().apply {
            put("email", driveCfg.email)
            put("isConnected", driveCfg.isConnected)
            put("isEnabled", driveCfg.isEnabled)
            put("frequency", driveCfg.frequency.name)
            put("folderName", driveCfg.folderName)
            put("maxRetentionCount", driveCfg.maxRetentionCount)
            put("lastBackupTimestamp", driveCfg.lastBackupTimestamp)
            put("lastBackupFileName", driveCfg.lastBackupFileName)
            put("lastBackupSizeBytes", driveCfg.lastBackupSizeBytes)
            put("lastStatusMessage", driveCfg.lastStatusMessage)
        }
        root.put("googleDriveConfig", driveJson)

        // Unified backup config
        val bkpCfg = backupSystemConfig.value
        val bkpJson = org.json.JSONObject().apply {
            put("preferredDestination", bkpCfg.preferredDestination.name)
            put("isAutoBackupEnabled", bkpCfg.isAutoBackupEnabled)
            put("autoFrequency", bkpCfg.autoFrequency.name)
            put("googleAccountEmail", bkpCfg.googleAccountEmail)
            put("driveFolderName", bkpCfg.driveFolderName)
            put("maxRetentionCount", bkpCfg.maxRetentionCount)
        }
        root.put("unifiedBackupConfig", bkpJson)

        // SMS sensor & Widget & Custom Words & Reminders & Visual Evaluator & Ordering & Theme/Animations
        root.put("animationsEnabled", _isAnimationsEnabled.value)
        root.put("themePreference", _themePreference.value.name)
        root.put("journalSortOption", _journalSortOption.value.name)
        root.put("nextExpenseSortOption", _nextExpenseSortOption.value.name)
        root.put("accountOrderIds", _accountOrderIds.value.joinToString(","))
        root.put("accountGroupOrder", _accountGroupOrder.value.joinToString(","))
        root.put("expenseGroupsJson", ExpenseGroup.encodeGroups(_expenseGroups.value))
        root.put("expenseCategoryGroupMapJson", ExpenseGroup.encodeCategoryMap(_expenseCategoryGroupMap.value))

        try {
            val smsPrefs = SmsSensorPreferences(getApplication()).loadConfig()
            val smsJson = org.json.JSONObject().apply {
                put("isEnabled", smsPrefs.isEnabled)
                put("directAutoAdd", smsPrefs.directAutoAdd)
                put("filterBySenders", smsPrefs.filterBySenders)
                put("filterByKeywords", smsPrefs.filterByKeywords)
                put("allowedSenders", org.json.JSONArray(smsPrefs.allowedSenders))
                put("incomeKeywords", org.json.JSONArray(smsPrefs.incomeKeywords))
                put("expenseKeywords", org.json.JSONArray(smsPrefs.expenseKeywords))
                put("customRequiredKeywords", org.json.JSONArray(smsPrefs.customRequiredKeywords))
                put("defaultAccountId", smsPrefs.defaultAccountId)
                put("defaultAccountName", smsPrefs.defaultAccountName)
                put("autoMatchSender", smsPrefs.autoMatchSenderToAccount)
                put("minAmount", smsPrefs.minAmountThreshold)
                put("notify", smsPrefs.notifyOnDetection)
                put("userNames", org.json.JSONArray(smsPrefs.userNames))
                put("incomeSources", org.json.JSONArray(smsPrefs.incomeSources))
                put("incomeSourceGroups", org.json.JSONObject(smsPrefs.incomeSourceGroups))
                put("merchantMemory", org.json.JSONObject(smsPrefs.merchantMemory))
            }
            root.put("smsSensorConfig", smsJson)
        } catch (_: Exception) {}

        try {
            val widgetConfig = WidgetPreferences(getApplication()).loadConfig()
            val widgetJson = org.json.JSONObject().apply {
                put("isEnabled", widgetConfig.isEnabled)
                put("showInAppFloatingButton", widgetConfig.showInAppFloatingButton)
                put("transparencyPercent", widgetConfig.transparencyPercent)
                put("selectedIconId", widgetConfig.selectedIconId)
                put("colorTheme", widgetConfig.colorTheme.name)
                put("customColorHex", widgetConfig.customColorHex)
                put("buttonSize", widgetConfig.buttonSize.name)
                put("defaultAccountId", widgetConfig.defaultAccountId)
                put("defaultAccountName", widgetConfig.defaultAccountName)
                put("defaultCategoryId", widgetConfig.defaultCategoryId)
                put("defaultCategoryName", widgetConfig.defaultCategoryName)
                put("defaultEntryType", widgetConfig.defaultEntryType)
                put("showQuickAmountPresets", widgetConfig.showQuickAmountPresets)
                put("enableHapticFeedback", widgetConfig.enableHapticFeedback)
                put("defaultNote", widgetConfig.defaultNote)
                put("useDefaultNote", widgetConfig.useDefaultNote)
            }
            root.put("widgetConfig", widgetJson)
        } catch (_: Exception) {}

        try {
            val remPrefs = EntryReminderPreferences(getApplication()).loadConfig()
            val remJson = org.json.JSONObject().apply {
                put("isEnabled", remPrefs.isEnabled)
                put("hourOfDay", remPrefs.hour)
                put("minute", remPrefs.minute)
                put("frequency", remPrefs.frequency.name)
                put("remindOnlyIfNoEntriesToday", remPrefs.remindOnlyIfNoEntriesToday)
                put("customMessage", remPrefs.customMessage)
                put("playSoundAndVibrate", remPrefs.playSoundAndVibrate)
                put("enableWeekendReminders", remPrefs.enableWeekendReminders)
            }
            root.put("entryReminderConfig", remJson)
        } catch (_: Exception) {}

        try {
            val catOrderJson = org.json.JSONObject().apply {
                put("expenseOrder", org.json.JSONArray(CategoryRegistry.getOrderedExpenseCategories(getApplication())))
                put("incomeOrder", org.json.JSONArray(CategoryRegistry.getOrderedIncomeCategories(getApplication())))
            }
            root.put("categoryOrders", catOrderJson)
        } catch (_: Exception) {}

        try {
            val customWords = DescriptionWordService.getCustomWords(getApplication())
            val wordsJson = org.json.JSONObject()
            customWords.forEach { (cat, words) ->
                wordsJson.put(cat, org.json.JSONArray(words))
            }
            root.put("customDescriptionWords", wordsJson)
        } catch (_: Exception) {}

        return root.toString(2)
    }

    fun restoreSettingsFromJson(settingsJson: String) {
        try {
            if (settingsJson.isBlank()) return
            val root = org.json.JSONObject(settingsJson)
            if (root.has("selectedLanguageCode")) {
                val code = root.getString("selectedLanguageCode")
                setAppLanguage(AppLanguage.fromCode(code))
            }
            if (root.has("appMode")) {
                val modeStr = root.getString("appMode")
                setAppMode(if (modeStr.equals("pro", ignoreCase = true)) AppMode.PRO else AppMode.LEARNER)
            }
            if (root.has("animationsEnabled")) {
                val anim = root.optBoolean("animationsEnabled", true)
                _isAnimationsEnabled.value = anim
                animationPrefsStore.edit().putBoolean("animations_enabled", anim).apply()
            }
            if (root.has("themePreference")) {
                try {
                    val tp = ThemePreference.valueOf(root.getString("themePreference"))
                    _themePreference.value = tp
                    themePrefsStore.edit().putString("theme_preference", tp.name).apply()
                } catch (_: Exception) {}
            }
            if (root.has("journalSortOption")) {
                try {
                    setJournalSortOption(JournalSortOption.valueOf(root.getString("journalSortOption")))
                } catch (_: Exception) {}
            }
            if (root.has("nextExpenseSortOption")) {
                try {
                    setNextExpenseSortOption(NextExpenseSortOption.valueOf(root.getString("nextExpenseSortOption")))
                } catch (_: Exception) {}
            }
            if (root.has("baseCurrency")) {
                setBaseCurrency(root.getString("baseCurrency"))
            }
            if (root.has("incomeEvaluatorAmount")) {
                val amt = root.getDouble("incomeEvaluatorAmount")
                val isManual = root.optBoolean("isUserCustomEvaluatorIncome", true)
                setIncomeEvaluatorAmount(amt, isUserManual = isManual)
            }
            if (root.has("pinnedRuleId")) {
                val pid = root.getLong("pinnedRuleId")
                if (pid > 0) pinRule(pid)
            }
            if (root.has("customFrameworks")) {
                val fwArray = root.getJSONArray("customFrameworks")
                val list = mutableListOf<AllocationStrategyFramework>()
                for (i in 0 until fwArray.length()) {
                    val fwObj = fwArray.getJSONObject(i)
                    list.add(AllocationStrategyFramework.fromJson(fwObj))
                }
                if (list.isNotEmpty()) {
                    _frameworks.value = list
                    persistFrameworks(list)
                }
            }
            if (root.has("selectedFrameworkId")) {
                val selId = root.optString("selectedFrameworkId", "")
                val matched = _frameworks.value.find { it.id == selId }
                if (matched != null) {
                    _allocationPlan.value = _allocationPlan.value.copy(selectedFramework = matched)
                    persistSelectedFrameworkId(matched.id)
                }
            }
            if (root.has("accountOrderIds")) {
                val ids = root.optString("accountOrderIds", "")
                    .split(",").mapNotNull { it.trim().toLongOrNull() }
                if (ids.isNotEmpty()) updateAccountOrder(ids)
            }
            if (root.has("accountGroupOrder")) {
                val grps = root.optString("accountGroupOrder", "")
                    .split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (grps.isNotEmpty()) updateAccountGroupOrder(grps)
            }
            if (root.has("expenseGroupsJson")) {
                val rawGroups = root.optString("expenseGroupsJson", "")
                if (rawGroups.isNotBlank()) {
                    val decoded = ExpenseGroup.decodeGroups(rawGroups)
                    _expenseGroups.value = decoded
                    evaluatorPrefs.edit().putString("expense_groups", rawGroups).apply()
                }
            }
            if (root.has("expenseCategoryGroupMapJson")) {
                val rawMap = root.optString("expenseCategoryGroupMapJson", "")
                if (rawMap.isNotBlank()) {
                    val decoded = ExpenseGroup.decodeCategoryMap(rawMap)
                    _expenseCategoryGroupMap.value = decoded
                    evaluatorPrefs.edit().putString("category_group_map", rawMap).apply()
                }
            }
            if (root.has("dashboardPreferences")) {
                val p = root.getJSONObject("dashboardPreferences")
                updatePreferences {
                    copy(
                        showCharts = p.optBoolean("showCharts", showCharts),
                        showProgress = p.optBoolean("showProgress", showProgress),
                        showHabits = p.optBoolean("showHabits", showHabits),
                        showGoals = p.optBoolean("showGoals", showGoals),
                        showReminders = p.optBoolean("showReminders", showReminders),
                        showIncomeEvaluator = p.optBoolean("showIncomeEvaluator", showIncomeEvaluator),
                        showBudgetAlerts = p.optBoolean("showBudgetAlerts", showBudgetAlerts),
                        showCloudSync = p.optBoolean("showCloudSync", showCloudSync)
                    )
                }
            }
            if (root.has("googleDriveConfig")) {
                val d = root.getJSONObject("googleDriveConfig")
                val email = d.optString("email", "")
                val enabled = d.optBoolean("isEnabled", false)
                val freqStr = d.optString("frequency", BackupFrequency.DAILY.name)
                val folderName = d.optString("folderName", "GFinance_Backups")
                val maxRet = d.optInt("maxRetentionCount", 10)
                val freq = try { BackupFrequency.valueOf(freqStr) } catch (_: Exception) { BackupFrequency.DAILY }
                updateGoogleDriveConfig(email, enabled, freq, folderName, maxRet)
            }
            if (root.has("unifiedBackupConfig")) {
                val u = root.getJSONObject("unifiedBackupConfig")
                val destStr = u.optString("preferredDestination", BackupDestination.LOCAL.name)
                val dest = try { BackupDestination.valueOf(destStr) } catch (_: Exception) { BackupDestination.LOCAL }
                val auto = u.optBoolean("isAutoBackupEnabled", true)
                val freqStr = u.optString("autoFrequency", BackupFrequency.DAILY.name)
                val freq = try { BackupFrequency.valueOf(freqStr) } catch (_: Exception) { BackupFrequency.DAILY }
                val folder = u.optString("driveFolderName", "GFinance_Backups")
                val maxRet = u.optInt("maxRetentionCount", 10)
                unifiedBackupManager.updateConfig(
                    preferredDestination = dest,
                    isAutoBackupEnabled = auto,
                    autoFrequency = freq,
                    driveFolderName = folder,
                    maxRetentionCount = maxRet
                )
            }
            if (root.has("smsSensorConfig")) {
                try {
                    val s = root.getJSONObject("smsSensorConfig")
                    fun jsonStringList(key: String, fallback: List<String>): List<String> {
                        val arr = s.optJSONArray(key) ?: return fallback
                        return (0 until arr.length()).mapNotNull { idx -> arr.optString(idx)?.takeIf { it.isNotBlank() } }
                    }
                    fun jsonStringMap(key: String, fallback: Map<String, String>): Map<String, String> {
                        val obj = s.optJSONObject(key) ?: return fallback
                        val map = linkedMapOf<String, String>()
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = obj.optString(k, "")
                            if (k.isNotBlank() && v.isNotBlank()) map[k] = v
                        }
                        return map
                    }
                    updateSmsSensorConfig {
                        copy(
                            isEnabled = s.optBoolean("isEnabled", isEnabled),
                            directAutoAdd = s.optBoolean("directAutoAdd", directAutoAdd),
                            filterBySenders = s.optBoolean("filterBySenders", filterBySenders),
                            filterByKeywords = s.optBoolean("filterByKeywords", filterByKeywords),
                            allowedSenders = jsonStringList("allowedSenders", allowedSenders),
                            incomeKeywords = jsonStringList("incomeKeywords", incomeKeywords),
                            expenseKeywords = jsonStringList("expenseKeywords", expenseKeywords),
                            customRequiredKeywords = jsonStringList("customRequiredKeywords", customRequiredKeywords),
                            userNames = jsonStringList("userNames", userNames),
                            incomeSources = jsonStringList("incomeSources", incomeSources),
                            incomeSourceGroups = jsonStringMap("incomeSourceGroups", incomeSourceGroups),
                            merchantMemory = jsonStringMap("merchantMemory", merchantMemory),
                            defaultAccountId = s.optLong("defaultAccountId", defaultAccountId),
                            defaultAccountName = s.optString("defaultAccountName", defaultAccountName),
                            autoMatchSenderToAccount = s.optBoolean("autoMatchSender", autoMatchSenderToAccount),
                            minAmountThreshold = s.optDouble("minAmount", minAmountThreshold),
                            notifyOnDetection = s.optBoolean("notify", notifyOnDetection)
                        )
                    }
                } catch (_: Exception) {}
            }
            if (root.has("widgetConfig")) {
                try {
                    val w = root.getJSONObject("widgetConfig")
                    updateWidgetConfig {
                        copy(
                            isEnabled = w.optBoolean("isEnabled", isEnabled),
                            showInAppFloatingButton = w.optBoolean("showInAppFloatingButton", showInAppFloatingButton),
                            transparencyPercent = w.optInt("transparencyPercent", transparencyPercent),
                            selectedIconId = w.optString("selectedIconId", selectedIconId),
                            colorTheme = try { WidgetGreenColor.valueOf(w.optString("colorTheme", colorTheme.name)) } catch (_: Exception) { colorTheme },
                            customColorHex = (w.optLong("customColorHex", customColorHex) and 0x00FFFFFFL) or 0xFF000000L,
                            buttonSize = try { WidgetButtonSize.valueOf(w.optString("buttonSize", buttonSize.name)) } catch (_: Exception) { buttonSize },
                            defaultAccountId = w.optLong("defaultAccountId", defaultAccountId),
                            defaultAccountName = w.optString("defaultAccountName", defaultAccountName),
                            defaultCategoryId = w.optLong("defaultCategoryId", defaultCategoryId),
                            defaultCategoryName = w.optString("defaultCategoryName", defaultCategoryName),
                            defaultEntryType = w.optString("defaultEntryType", defaultEntryType),
                            showQuickAmountPresets = w.optBoolean("showQuickAmountPresets", showQuickAmountPresets),
                            enableHapticFeedback = w.optBoolean("enableHapticFeedback", enableHapticFeedback),
                            defaultNote = w.optString("defaultNote", defaultNote),
                            useDefaultNote = w.optBoolean("useDefaultNote", useDefaultNote)
                        )
                    }
                } catch (_: Exception) {}
            }
            if (root.has("entryReminderConfig")) {
                try {
                    val r = root.getJSONObject("entryReminderConfig")
                    val remPrefs = EntryReminderPreferences(getApplication())
                    val cur = remPrefs.loadConfig()
                    val freq = try { ReminderFrequency.valueOf(r.optString("frequency", cur.frequency.name)) } catch (_: Exception) { cur.frequency }
                    val updated = cur.copy(
                        isEnabled = r.optBoolean("isEnabled", cur.isEnabled),
                        hour = r.optInt("hourOfDay", r.optInt("hour", cur.hour)),
                        minute = r.optInt("minute", cur.minute),
                        frequency = freq,
                        remindOnlyIfNoEntriesToday = r.optBoolean("remindOnlyIfNoEntriesToday", cur.remindOnlyIfNoEntriesToday),
                        customMessage = r.optString("customMessage", cur.customMessage),
                        playSoundAndVibrate = r.optBoolean("playSoundAndVibrate", cur.playSoundAndVibrate),
                        enableWeekendReminders = r.optBoolean("enableWeekendReminders", cur.enableWeekendReminders)
                    )
                    remPrefs.saveConfig(updated)
                } catch (_: Exception) {}
            }
            if (root.has("categoryOrders")) {
                try {
                    val co = root.getJSONObject("categoryOrders")
                    co.optJSONArray("expenseOrder")?.let { arr ->
                        val list = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                        if (list.isNotEmpty()) CategoryRegistry.saveCategoryOrder(getApplication(), true, list)
                    }
                    co.optJSONArray("incomeOrder")?.let { arr ->
                        val list = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                        if (list.isNotEmpty()) CategoryRegistry.saveCategoryOrder(getApplication(), false, list)
                    }
                } catch (_: Exception) {}
            }
            if (root.has("customDescriptionWords")) {
                try {
                    val cw = root.getJSONObject("customDescriptionWords")
                    val map = mutableMapOf<String, List<String>>()
                    val keys = cw.keys()
                    while (keys.hasNext()) {
                        val cat = keys.next()
                        val arr = cw.optJSONArray(cat) ?: continue
                        map[cat] = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    }
                    if (map.isNotEmpty()) DescriptionWordService.saveCustomWords(getApplication(), map)
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun performGoogleDriveBackup(
        customEmail: String? = null,
        customFrequency: BackupFrequency? = null,
        customFolder: String? = null,
        isSilent: Boolean = false,
        onComplete: ((GoogleDriveBackupResult) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isDriveSyncing.value = true
            try {
                val currentCfg = _googleDriveConfig.value
                val targetEmail = customEmail?.trim() ?: currentCfg.email.trim()
                val targetFreq = customFrequency ?: currentCfg.frequency
                val targetFolder = customFolder?.trim()?.ifBlank { currentCfg.folderName } ?: currentCfg.folderName

                val dataJson = exportDatabaseJsonContent()
                val settingsJson = exportSettingsJsonContent()

                val result = googleDriveBackupService.performBackup(
                    dataJson = dataJson,
                    settingsJson = settingsJson,
                    userEmail = targetEmail,
                    frequency = targetFreq,
                    folderName = targetFolder
                )

                _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _isDriveSyncing.value = false

                if (!isSilent) {
                    if (result.success) {
                        showMessage("Backed up to Google Drive folder '$targetFolder' for $targetEmail!")
                    } else {
                        showMessage("Drive backup failed: ${result.message}")
                    }
                }
                onComplete?.invoke(result)
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val fail = GoogleDriveBackupResult(
                    success = false,
                    message = e.localizedMessage ?: "Unexpected error during Google Drive backup"
                )
                if (!isSilent) showMessage(fail.message)
                onComplete?.invoke(fail)
            }
        }
    }

    fun restoreFromGoogleDriveLatest(onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isDriveSyncing.value = true
            try {
                val envelope = googleDriveBackupService.getLatestBackupEnvelope()
                if (envelope == null) {
                    _isDriveSyncing.value = false
                    val msg = "No Google Drive backup file found in cloud storage."
                    showMessage(msg)
                    onComplete(false, msg)
                    return@launch
                }
                val (dataJson, settingsJson) = envelope
                val count = repository.importFullDatabaseJson(dataJson)
                restoreSettingsFromJson(settingsJson)
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Restored $count records and application settings from Google Drive backup!"
                showMessage(msg)
                onComplete(true, msg)
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore from Google Drive: ${e.localizedMessage}"
                showMessage(errMsg)
                onComplete(false, errMsg)
            }
        }
    }

    fun restoreFromEmailBackup(email: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            _isDriveSyncing.value = true
            try {
                val envelope = googleDriveBackupService.getBackupEnvelopeForEmail(email)
                if (envelope == null) {
                    _isDriveSyncing.value = false
                    val msg = "No cloud backup found for $email."
                    showMessage(msg)
                    onComplete(false, msg)
                    return@launch
                }
                val (dataJson, settingsJson) = envelope
                val count = repository.importFullDatabaseJson(dataJson)
                restoreSettingsFromJson(settingsJson)
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig().copy(email = email)
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Successfully restored $count financial records and all application settings for $email!"
                showMessage(msg)
                onComplete(true, msg)
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore backup for $email: ${e.localizedMessage}"
                showMessage(errMsg)
                onComplete(false, errMsg)
            }
        }
    }

    fun restoreFromSpecificDriveFile(file: File, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isDriveSyncing.value = true
            try {
                val content = file.readText()
                val envelope = org.json.JSONObject(content)
                val dataJson = envelope.getJSONObject("data").toString()
                val settingsJson = envelope.optJSONObject("settings")?.toString() ?: "{}"
                val count = repository.importFullDatabaseJson(dataJson)
                restoreSettingsFromJson(settingsJson)
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Restored $count records & settings from ${file.name}!"
                showMessage(msg)
                onComplete(true, msg)
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore: ${e.localizedMessage}"
                showMessage(errMsg)
                onComplete(false, errMsg)
            }
        }
    }

    fun deleteDriveBackupFile(file: File) {
        try {
            googleDriveBackupService.deleteBackupFile(file)
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
            showMessage("Backup snapshot deleted.")
        } catch (e: Exception) {
            showMessage("Could not delete file: ${e.localizedMessage}")
        }
    }

    fun getAvailableDriveFolders(): List<String> = googleDriveBackupService.getAvailableFolders()

    fun setCloudSyncEnabled(enabled: Boolean) {
        _isCloudSyncEnabled.value = enabled
        syncPrefs.edit().putBoolean("cloud_sync_enabled", enabled).apply()
        if (enabled) {
            showMessage("Cloud sync enabled: Automatic local backup active")
            triggerLocalBackup(isAuto = true)
        } else {
            showMessage("Cloud sync disabled")
        }
    }

    fun updateLastBackupTimestamp(timestamp: Long = System.currentTimeMillis()) {
        _lastBackupTimestamp.value = timestamp
        syncPrefs.edit().putLong("last_backup_timestamp", timestamp).apply()
    }

    /**
     * Executes backup using the Unified Backup Engine and requested destination
     * (Local Device, Google Drive, or Both).
     */
    fun performUnifiedBackup(
        destination: BackupDestination? = null,
        isAuto: Boolean = false,
        isSilent: Boolean = false,
        onComplete: ((BackupOperationResult) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val dest = destination ?: unifiedBackupManager.config.value.preferredDestination
            val dataJson = exportDatabaseJsonContent()
            val settingsJson = exportSettingsJsonContent()

            val result = unifiedBackupManager.executeBackup(
                dataJsonString = dataJson,
                settingsJsonString = settingsJson,
                destination = dest,
                isAuto = isAuto
            )

            updateLastBackupTimestamp(result.timestamp)

            // Keep legacy drive config and file list in sync
            _googleDriveConfig.value = googleDriveBackupService.loadConfig()
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()

            if (!isSilent) {
                showMessage(result.message)
            }
            onComplete?.invoke(result)
        }
    }

    /**
     * Restores user application data and settings atomically inside a Room transaction.
     * Supports encrypted .gfenc envelopes, optional recovery passphrase, and safe rollback.
     */
    fun restoreFromUnifiedBackup(
        backupJson: String,
        replaceMode: Boolean = true,
        passphrase: String? = null,
        onComplete: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val accountEmail = unifiedBackupManager.authManager.getConnectedEmail()
                    .ifBlank { unifiedBackupManager.config.value.googleAccountEmail }
                val effectivePassphrase = passphrase ?: unifiedBackupManager.getBackupPassphrase()

                // 1. Verify backup package integrity, version & decrypt if encrypted
                val validation = BackupEngine.validateBackupJson(
                    jsonString = backupJson,
                    accountEmail = accountEmail,
                    passphrase = effectivePassphrase
                )
                if (!validation.isValid) {
                    val err = validation.errorMessage ?: "Invalid or corrupted backup package."
                    withContext(Dispatchers.Main) {
                        showMessage(err)
                        onComplete(false, err)
                    }
                    return@launch
                }

                // 2. Generate automatic safety backup before modifying current database
                try {
                    val curData = exportDatabaseJsonContent()
                    val curSettings = exportSettingsJsonContent()
                    unifiedBackupManager.createPreRestoreSafetyBackup(curData, curSettings)
                } catch (_: Exception) {}

                // 3. Extract decrypted payload
                val resolvedJson = validation.rawJson.ifBlank { backupJson }
                val (dataObj, settingsObj) = BackupEngine.extractPayloadForRestore(
                    jsonString = resolvedJson,
                    accountEmail = accountEmail,
                    passphrase = effectivePassphrase
                )

                // 4. Atomic transactional import (clear + insert or ID-remapped merge inside withTransaction)
                val restoredCount = repository.importFullDatabaseJson(
                    jsonString = dataObj.toString(),
                    replaceMode = replaceMode
                )

                // 5. Restore all application configurations & settings
                withContext(Dispatchers.Main) {
                    restoreSettingsFromJson(settingsObj.toString())
                }

                // 6. Recompute balances, state, and refresh AI advisory
                recalculateAndSyncAllAccountBalances()
                updateLastBackupTimestamp(System.currentTimeMillis())
                unifiedBackupManager.refreshBackups()
                refreshAiReport()

                val modeStr = if (replaceMode) "Restored and reconstructed" else "Merged"
                val successMsg = "$modeStr $restoredCount financial records and all application settings from backup (${validation.formattedDate})!"
                withContext(Dispatchers.Main) {
                    showMessage(successMsg)
                    onComplete(true, successMsg)
                }
            } catch (e: Exception) {
                val err = "Failed to restore backup (no changes applied): ${e.localizedMessage}"
                withContext(Dispatchers.Main) {
                    showMessage(err)
                    onComplete(false, err)
                }
            }
        }
    }

    /**
     * Downloads a remote Google Drive or local BackupItem on Dispatchers.IO and restores it atomically.
     */
    fun restoreFromCloudItem(
        item: BackupItem,
        replaceMode: Boolean = true,
        passphrase: String? = null,
        onComplete: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val content = unifiedBackupManager.getBackupContent(item, passphrase)
            if (content.isNullOrBlank()) {
                val err = unifiedBackupManager.cloudSyncError.value
                    ?: "Could not download or decrypt backup '${item.fileName}'. Verify sign-in and passphrase."
                withContext(Dispatchers.Main) {
                    showMessage(err)
                    onComplete(false, err)
                }
                return@launch
            }
            restoreFromUnifiedBackup(content, replaceMode, passphrase, onComplete)
        }
    }

    fun triggerLocalBackup(isAuto: Boolean = false, onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            try {
                _isSyncing.value = true
                performUnifiedBackup(
                    destination = BackupDestination.LOCAL,
                    isAuto = isAuto,
                    isSilent = isAuto
                ) { res ->
                    _isSyncing.value = false
                    onComplete?.invoke(res.success)
                }
            } catch (e: Exception) {
                _isSyncing.value = false
                onComplete?.invoke(false)
            }
        }
    }

    suspend fun exportDatabaseJsonContent(): String {
        return repository.exportFullDatabaseFromDb()
    }

    fun restoreDatabaseFromJson(jsonString: String, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                val count = repository.importFullDatabaseJson(jsonString)
                updateLastBackupTimestamp(System.currentTimeMillis())
                showMessage("Database restored successfully ($count entries recovered)!")
                refreshAiReport()
                onComplete(true, "Restored $count entries from backup.")
            } catch (e: Exception) {
                e.printStackTrace()
                showMessage("Restore error: ${e.localizedMessage}")
                onComplete(false, e.localizedMessage ?: "Invalid backup file")
            }
        }
    }

    fun setIncomeEvaluatorAmount(amount: Double, isUserManual: Boolean = true) {
        if (isUserManual) {
            _isUserCustomEvaluatorIncome.value = true
        }
        _allocationPlan.value = _allocationPlan.value.copy(totalIncome = amount)
    }

    fun resetIncomeEvaluatorToAccumulated() {
        _isUserCustomEvaluatorIncome.value = false
        val accumulatedInc = transactions.value.filter { it.type.equals("INCOME", ignoreCase = true) }
            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency.value) }
        _allocationPlan.value = _allocationPlan.value.copy(totalIncome = if (accumulatedInc > 0) accumulatedInc else 3000.0)
    }

    fun selectFramework(framework: AllocationStrategyFramework) {
        persistSelectedFrameworkId(framework.id)
        _allocationPlan.value = _allocationPlan.value.copy(
            selectedFramework = framework,
            ruleNameOverride = null
        )
    }

    fun selectFrameworkById(frameworkId: String) {
        val found = _frameworks.value.firstOrNull { it.id == frameworkId }
        if (found != null) {
            selectFramework(found)
        }
    }

    fun setIncomeEvaluatorRule(rule: String) {
        val match = _frameworks.value.firstOrNull { it.name.equals(rule, ignoreCase = true) }
        if (match != null) {
            selectFramework(match)
        } else {
            val partial = _frameworks.value.firstOrNull { it.name.contains(rule.substringBefore(" Rule"), ignoreCase = true) }
            if (partial != null) {
                selectFramework(partial)
            } else {
                _allocationPlan.value = _allocationPlan.value.copy(ruleNameOverride = rule)
            }
        }
    }

    fun saveOrUpdateFramework(framework: AllocationStrategyFramework) {
        val currentList = _frameworks.value.toMutableList()
        val index = currentList.indexOfFirst { it.id == framework.id }
        if (index >= 0) {
            currentList[index] = framework
        } else {
            currentList.add(framework)
        }
        _frameworks.value = currentList
        persistFrameworks(currentList)

        if (_allocationPlan.value.selectedFramework.id == framework.id) {
            _allocationPlan.value = _allocationPlan.value.copy(selectedFramework = framework, ruleNameOverride = null)
        }
        showMessage("Framework '${framework.name}' (${framework.formulaString}) saved!")
    }

    fun saveAndSelectFramework(framework: AllocationStrategyFramework) {
        saveOrUpdateFramework(framework)
        selectFramework(framework)
    }

    fun deleteFramework(frameworkId: String) {
        val currentList = _frameworks.value.toMutableList()
        val itemToRemove = currentList.firstOrNull { it.id == frameworkId } ?: return
        currentList.removeAll { it.id == frameworkId }
        val updatedList = if (currentList.isEmpty()) AllocationStrategyFramework.defaultFrameworks() else currentList
        _frameworks.value = updatedList
        persistFrameworks(updatedList)

        if (_allocationPlan.value.selectedFramework.id == frameworkId) {
            val fallback = updatedList.first()
            selectFramework(fallback)
        }
        showMessage("Framework '${itemToRemove.name}' removed.")
    }

    fun resetFrameworksToDefault() {
        val defaults = AllocationStrategyFramework.defaultFrameworks()
        _frameworks.value = defaults
        persistFrameworks(defaults)
        selectFramework(defaults.first())
        showMessage("Reset to default strategy frameworks.")
    }

    // ================= VISUAL EVALUATOR GROUPS & MAPPING =================
    private val evaluatorPrefs = application.getSharedPreferences("visual_evaluator_prefs", Context.MODE_PRIVATE)

    private val _expenseGroups = MutableStateFlow<List<ExpenseGroup>>(
        ExpenseGroup.decodeGroups(evaluatorPrefs.getString("expense_groups", null))
    )
    val expenseGroups: StateFlow<List<ExpenseGroup>> = _expenseGroups.asStateFlow()

    private val _expenseCategoryGroupMap = MutableStateFlow<Map<String, String>>(
        ExpenseGroup.decodeCategoryMap(evaluatorPrefs.getString("category_group_map", null))
    )
    val expenseCategoryGroupMap: StateFlow<Map<String, String>> = _expenseCategoryGroupMap.asStateFlow()

    fun addExpenseGroup(name: String, colorHex: String, description: String = "") {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        if (_expenseGroups.value.any { it.name.equals(trimmed, ignoreCase = true) }) {
            showMessage("Group '$trimmed' already exists")
            return
        }
        val updated = _expenseGroups.value + ExpenseGroup(
            name = trimmed,
            colorHex = colorHex,
            isDefault = false,
            description = description.ifBlank { "Custom expense evaluation group" }
        )
        _expenseGroups.value = updated
        evaluatorPrefs.edit().putString("expense_groups", ExpenseGroup.encodeGroups(updated)).apply()
        showMessage("Expense group '$trimmed' added")
    }

    fun deleteExpenseGroup(groupName: String) {
        val existing = _expenseGroups.value.find { it.name.equals(groupName, ignoreCase = true) }
        if (existing == null) return
        if (existing.isDefault) {
            showMessage("Default group '${existing.name}' cannot be deleted")
            return
        }
        val updatedGroups = _expenseGroups.value.filterNot { it.name.equals(groupName, ignoreCase = true) }
        _expenseGroups.value = updatedGroups
        evaluatorPrefs.edit().putString("expense_groups", ExpenseGroup.encodeGroups(updatedGroups)).apply()

        // Reassign any categories mapped to this deleted group to "Essentials"
        val updatedMap = _expenseCategoryGroupMap.value.mapValues { (_, group) ->
            if (group.equals(groupName, ignoreCase = true)) "Essentials" else group
        }
        _expenseCategoryGroupMap.value = updatedMap
        evaluatorPrefs.edit().putString("category_group_map", ExpenseGroup.encodeCategoryMap(updatedMap)).apply()
        showMessage("Group '${existing.name}' deleted. Categories reassigned to Essentials.")
    }

    fun setCategoryExpenseGroup(category: String, groupName: String) {
        val trimmedCat = category.trim()
        if (trimmedCat.isBlank()) return
        val updatedMap = _expenseCategoryGroupMap.value.toMutableMap()
        updatedMap[trimmedCat] = groupName
        _expenseCategoryGroupMap.value = updatedMap
        evaluatorPrefs.edit().putString("category_group_map", ExpenseGroup.encodeCategoryMap(updatedMap)).apply()
    }

    fun resetExpenseGroupsToDefault() {
        val defGroups = ExpenseGroup.defaultGroups()
        val defMap = ExpenseGroup.defaultCategoryMapping()
        _expenseGroups.value = defGroups
        _expenseCategoryGroupMap.value = defMap
        evaluatorPrefs.edit()
            .putString("expense_groups", ExpenseGroup.encodeGroups(defGroups))
            .putString("category_group_map", ExpenseGroup.encodeCategoryMap(defMap))
            .apply()
        showMessage("Expense groups and categorizations reset to defaults")
    }

    fun syncFrameworkToAllocationGroups(framework: AllocationStrategyFramework) {
        viewModelScope.launch {
            val entities = framework.segments.map { seg ->
                AllocationGroupEntity(
                    name = seg.name,
                    targetPercentage = seg.percentage,
                    colorHex = seg.colorHex,
                    notes = seg.description
                )
            }
            repository.replaceAllAllocationGroups(entities)
            showMessage("Synced '${framework.name}' to ${entities.size} Budget Allocation Groups!")
        }
    }

    fun setCustomPercentages(needs: Int, wants: Int, savings: Int) {
        val custom = AllocationStrategyFramework(
            name = "Custom $needs/$wants/$savings",
            description = "Custom 3-segment allocation rule",
            segments = listOf(
                AllocationSegment(name = "Daily & Essential Needs", percentage = needs.toDouble(), colorHex = "#047857"),
                AllocationSegment(name = "Lifestyle & Discretionary", percentage = wants.toDouble(), colorHex = "#1E3A8A"),
                AllocationSegment(name = "Savings & Investments", percentage = savings.toDouble(), colorHex = "#D97706")
            ),
            isCustom = true
        )
        saveAndSelectFramework(custom)
    }

    // AI Financial Report
    private val _aiReport = MutableStateFlow<AiFinancialReport?>(null)
    val aiReport: StateFlow<AiFinancialReport?> = _aiReport.asStateFlow()

    private val _isGeneratingReport = MutableStateFlow(false)
    val isGeneratingReport: StateFlow<Boolean> = _isGeneratingReport.asStateFlow()

    private var aiReportJob: Job? = null

    fun refreshAiReport() {
        aiReportJob?.cancel()
        aiReportJob = viewModelScope.launch {
            delay(600L)
            _isGeneratingReport.value = true
            try {
                val report = withContext(Dispatchers.Default) {
                    AiAdvisoryEngine.generateComprehensiveReport(
                        transactions = transactions.value,
                        budgets = budgets.value,
                        goals = goals.value,
                        habits = habits.value,
                        baseCurrency = baseCurrency.value
                    )
                }
                _aiReport.value = report
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isGeneratingReport.value = false
            }
        }
    }

    // Auto-Parse Dialog State
    private val _sharedTextToParse = MutableStateFlow<String?>(null)
    val sharedTextToParse: StateFlow<String?> = _sharedTextToParse.asStateFlow()
    private val _sharedSmsSender = MutableStateFlow("")
    val sharedSmsSender: StateFlow<String> = _sharedSmsSender.asStateFlow()
    private val _sharedSmsReceivedAt = MutableStateFlow(0L)
    val sharedSmsReceivedAt: StateFlow<Long> = _sharedSmsReceivedAt.asStateFlow()

    fun setSharedTextToParse(text: String?, senderAddress: String = "", receivedAtMillis: Long = 0L) {
        _sharedSmsSender.value = senderAddress
        _sharedSmsReceivedAt.value = receivedAtMillis
        _sharedTextToParse.value = text
    }

    // Banner / Snack message
    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    fun showMessage(msg: String) {
        _userMessage.value = msg
    }

    fun clearMessage() {
        _userMessage.value = null
    }

    // Synchronize account balance adjustments with linked goals and milestones trends
    private suspend fun syncAccountChangeToLinkedGoals(
        accountId: Long,
        amountChange: Double, // positive = increase in funds, negative = decrease in funds
        trendNote: String,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        if (Math.abs(amountChange) < 0.001) return
        val linkedGoals = repository.getGoalsByAccountId(accountId)
        linkedGoals.forEach { g ->
            val newAmount = (g.currentAmount + amountChange).coerceAtLeast(0.0)
            repository.updateGoal(g.copy(currentAmount = newAmount, isAchieved = newAmount >= g.targetAmount))
            repository.insertGoalTrend(
                GoalTrendEntity(
                    goalId = g.id,
                    amountChange = amountChange,
                    resultingAmount = newAmount,
                    note = trendNote,
                    timestampMillis = timestampMillis
                )
            )
        }
    }

    // Transaction Actions
    fun addTransaction(
        title: String,
        amount: Double,
        currency: String = "TZS",
        type: String = "EXPENSE",
        category: String = "General",
        subcategory: String = "",
        notes: String = "",
        rawSharedText: String? = null,
        isAutoParsed: Boolean = false,
        fromAccountId: Long? = null,
        toAccountId: Long? = null,
        transferRateOrFee: Double = 0.0
    ) {
        val targetFrom = fromAccountId ?: if (type == "EXPENSE") accounts.value.firstOrNull()?.id else null
        val targetTo = toAccountId ?: if (type == "INCOME") accounts.value.firstOrNull()?.id else null

        recordComprehensiveTransaction(
            title = title,
            amount = amount,
            currency = currency,
            type = type,
            category = category,
            subcategory = subcategory,
            notes = notes,
            fromAccountId = targetFrom,
            toAccountId = targetTo,
            transferRateOrFee = transferRateOrFee,
            rawSharedText = rawSharedText,
            isAutoParsed = isAutoParsed
        )
    }

    fun updateTransaction(transaction: TransactionEntity) {
        viewModelScope.launch {
            fun conv(amt: Double, txCurr: String, accCurr: String): Double =
                if (txCurr.equals(accCurr, ignoreCase = true)) amt
                else CurrencyService.convert(amt, txCurr, accCurr)

            val oldTx = repository.getTransactionById(transaction.id)
            repository.updateTransaction(transaction)

            // Revert old transaction's effects on accounts & linked goals (multi-currency accurate)
            if (oldTx != null) {
                when (oldTx.type.uppercase()) {
                    "EXPENSE" -> {
                        val payingAccId = oldTx.fromAccountId ?: oldTx.toAccountId
                        if (payingAccId != null) {
                            val acc = repository.getAccountById(payingAccId) ?: accounts.value.find { it.id == payingAccId }
                            if (acc != null) {
                                val delta = conv(oldTx.amount + oldTx.transferRateOrFee, oldTx.currency, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                                syncAccountChangeToLinkedGoals(payingAccId, delta, "Revert previous expense for update: ${oldTx.title}")
                            }
                        }
                    }
                    "INCOME" -> {
                        val receivingAccId = oldTx.toAccountId ?: oldTx.fromAccountId
                        if (receivingAccId != null) {
                            val acc = repository.getAccountById(receivingAccId) ?: accounts.value.find { it.id == receivingAccId }
                            if (acc != null) {
                                val delta = conv(oldTx.amount, oldTx.currency, acc.currency)
                                repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - delta))
                                syncAccountChangeToLinkedGoals(receivingAccId, -delta, "Revert previous income for update: ${oldTx.title}")
                            }
                        }
                    }
                    "TRANSFER" -> {
                        if (oldTx.fromAccountId != null) {
                            val fromAcc = repository.getAccountById(oldTx.fromAccountId) ?: accounts.value.find { it.id == oldTx.fromAccountId }
                            if (fromAcc != null) {
                                val restore = conv(oldTx.amount + oldTx.transferRateOrFee, oldTx.currency, fromAcc.currency)
                                repository.updateAccount(fromAcc.copy(currentBalance = fromAcc.currentBalance + restore))
                                syncAccountChangeToLinkedGoals(oldTx.fromAccountId, restore, "Revert previous transfer from ${fromAcc.name}")
                            }
                        }
                        if (oldTx.toAccountId != null) {
                            val toAcc = repository.getAccountById(oldTx.toAccountId) ?: accounts.value.find { it.id == oldTx.toAccountId }
                            if (toAcc != null) {
                                val deduct = conv(oldTx.amount, oldTx.currency, toAcc.currency)
                                repository.updateAccount(toAcc.copy(currentBalance = toAcc.currentBalance - deduct))
                                syncAccountChangeToLinkedGoals(oldTx.toAccountId, -deduct, "Revert previous transfer to ${toAcc.name}")
                            }
                        }
                    }
                }
            }

            // Apply new transaction's effects on accounts & linked goals (multi-currency accurate)
            when (transaction.type.uppercase()) {
                "EXPENSE" -> {
                    val payingAccId = transaction.fromAccountId ?: transaction.toAccountId
                    if (payingAccId != null) {
                        val acc = repository.getAccountById(payingAccId) ?: accounts.value.find { it.id == payingAccId }
                        if (acc != null) {
                            val delta = conv(transaction.amount + transaction.transferRateOrFee, transaction.currency, acc.currency)
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - delta))
                            syncAccountChangeToLinkedGoals(payingAccId, -delta, "Updated expense: ${transaction.title}")
                        }
                    }
                }
                "INCOME" -> {
                    val receivingAccId = transaction.toAccountId ?: transaction.fromAccountId
                    if (receivingAccId != null) {
                        val acc = repository.getAccountById(receivingAccId) ?: accounts.value.find { it.id == receivingAccId }
                        if (acc != null) {
                            val delta = conv(transaction.amount, transaction.currency, acc.currency)
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                            syncAccountChangeToLinkedGoals(receivingAccId, delta, "Updated income: ${transaction.title}")
                        }
                    }
                }
                "TRANSFER" -> {
                    if (transaction.fromAccountId != null) {
                        val fromAcc = repository.getAccountById(transaction.fromAccountId) ?: accounts.value.find { it.id == transaction.fromAccountId }
                        if (fromAcc != null) {
                            val deduct = conv(transaction.amount + transaction.transferRateOrFee, transaction.currency, fromAcc.currency)
                            repository.updateAccount(fromAcc.copy(currentBalance = fromAcc.currentBalance - deduct))
                            syncAccountChangeToLinkedGoals(transaction.fromAccountId, -deduct, "Updated transfer from ${fromAcc.name}")
                        }
                    }
                    if (transaction.toAccountId != null) {
                        val toAcc = repository.getAccountById(transaction.toAccountId) ?: accounts.value.find { it.id == transaction.toAccountId }
                        if (toAcc != null) {
                            val add = conv(transaction.amount, transaction.currency, toAcc.currency)
                            repository.updateAccount(toAcc.copy(currentBalance = toAcc.currentBalance + add))
                            syncAccountChangeToLinkedGoals(transaction.toAccountId, add, "Updated transfer to ${toAcc.name}")
                        }
                    }
                }
            }

            showMessage("Transaction updated & balances synchronized")
            refreshAiReport()
        }
    }

    fun importTransactionsWithAutoCreation(
        transactionsToImport: List<TransactionEntity>,
        rowAccountNames: List<String> = emptyList(),
        onComplete: (count: Int, accountsCreated: Int, categoriesCreated: Int, subsCreated: Int) -> Unit = { _, _, _, _ -> }
    ) {
        viewModelScope.launch {
            // 1. Process Accounts: auto-create missing accounts
            val existingAccounts = accounts.value.toMutableList()
            val accountMap = existingAccounts.associateBy { it.name.trim().lowercase(Locale.ROOT) }.toMutableMap()
            var newAccountsCount = 0

            val uniqueAccountNames = rowAccountNames
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("Standard", ignoreCase = true) }
                .distinct()

            uniqueAccountNames.forEach { rawAccName ->
                val key = rawAccName.lowercase(Locale.ROOT)
                if (!accountMap.containsKey(key)) {
                    val group = when {
                        key.contains("mpesa") || key.contains("m-pesa") || key.contains("airtel") || key.contains("tigo") || key.contains("halo") || key.contains("mobile") -> "Mobile Money"
                        key.contains("cash") || key.contains("pocket") || key.contains("wallet") -> "Cash"
                        key.contains("save") || key.contains("saving") -> "Savings"
                        key.contains("invest") || key.contains("stock") || key.contains("crypto") -> "Investments"
                        else -> "Banks"
                    }
                    val type = when (group) {
                        "Cash" -> "CASH"
                        "Savings" -> "SAVINGS"
                        "Investments" -> "INVESTMENT"
                        else -> "CHECKING"
                    }
                    val colorHex = when (group) {
                        "Mobile Money" -> "#D97706"
                        "Cash" -> "#16A34A"
                        "Savings" -> "#0D9488"
                        "Investments" -> "#7C3AED"
                        else -> "#1E3A8A"
                    }
                    val newAcc = AccountEntity(
                        name = rawAccName,
                        type = type,
                        group = group,
                        currency = baseCurrency.value,
                        initialBalance = 0.0,
                        currentBalance = 0.0,
                        colorHex = colorHex
                    )
                    val newId = repository.insertAccount(newAcc)
                    val createdAcc = newAcc.copy(id = newId)
                    accountMap[key] = createdAcc
                    existingAccounts.add(createdAcc)
                    newAccountsCount++
                }
            }

            // 2. Process Categories & Subcategories: auto-create missing categories/subcategories
            val existingCustom = customCategories.value.toMutableList()
            var newCategoriesCount = 0
            var newSubsCount = 0

            transactionsToImport.forEach { tx ->
                val catName = tx.category.trim().ifBlank { "Other" }
                val subcatName = tx.subcategory.trim()
                val isExpense = !tx.type.equals("INCOME", ignoreCase = true)

                val builtInCategories = if (isExpense) CategoryRegistry.expenseCategories else CategoryRegistry.incomeCategories
                val existsInBuiltIn = builtInCategories.keys.any { it.equals(catName, ignoreCase = true) }
                val matchingCustom = existingCustom.find { it.name.equals(catName, ignoreCase = true) }

                if (!existsInBuiltIn && matchingCustom == null) {
                    val initialSub = if (subcatName.isNotBlank()) subcatName else "General"
                    val newCat = CustomCategoryEntity(
                        name = catName,
                        type = if (isExpense) "EXPENSE" else "INCOME",
                        subcategoriesCsv = initialSub
                    )
                    val id = repository.insertCustomCategory(newCat)
                    existingCustom.add(newCat.copy(id = id))
                    newCategoriesCount++
                    if (subcatName.isNotBlank()) newSubsCount++
                } else if (subcatName.isNotBlank()) {
                    val builtInSubs = CategoryRegistry.getDefaultSubcategories(catName)
                    val inBuiltInSubs = builtInSubs.any { it.equals(subcatName, ignoreCase = true) }

                    if (matchingCustom != null) {
                        val currentSubs = matchingCustom.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        if (!inBuiltInSubs && !currentSubs.any { it.equals(subcatName, ignoreCase = true) }) {
                            val updatedCsv = if (matchingCustom.subcategoriesCsv.isBlank()) subcatName else "${matchingCustom.subcategoriesCsv}, $subcatName"
                            val updated = matchingCustom.copy(subcategoriesCsv = updatedCsv)
                            repository.updateCustomCategory(updated)
                            val idx = existingCustom.indexOfFirst { it.id == matchingCustom.id }
                            if (idx >= 0) existingCustom[idx] = updated
                            newSubsCount++
                        }
                    } else if (!inBuiltInSubs) {
                        val newCustomOverride = CustomCategoryEntity(
                            name = catName,
                            type = if (isExpense) "EXPENSE" else "INCOME",
                            subcategoriesCsv = subcatName
                        )
                        val id = repository.insertCustomCategory(newCustomOverride)
                        existingCustom.add(newCustomOverride.copy(id = id))
                        newSubsCount++
                    }
                }
            }

            // 3. Process and Insert Transactions with Account linkages & Balances
            var importedCount = 0
            val accountBalanceDeltas = mutableMapOf<Long, Double>()

            transactionsToImport.forEachIndexed { index, tx ->
                val assignedAccountId: Long? = if (tx.fromAccountId != null) {
                    tx.fromAccountId
                } else {
                    val rawAcc = if (index in rowAccountNames.indices) rowAccountNames[index].trim().lowercase(Locale.ROOT) else ""
                    accountMap[rawAcc]?.id ?: existingAccounts.firstOrNull()?.id
                }

                val isIncome = tx.type.equals("INCOME", ignoreCase = true)
                val finalTx = if (isIncome) {
                    tx.copy(fromAccountId = null, toAccountId = assignedAccountId)
                } else {
                    tx.copy(fromAccountId = assignedAccountId)
                }
                repository.insertTransaction(finalTx)
                importedCount++

                if (assignedAccountId != null) {
                    val targetAcc = existingAccounts.find { it.id == assignedAccountId }
                    val convertedAmt = if (targetAcc != null && !finalTx.currency.equals(targetAcc.currency, ignoreCase = true)) {
                        CurrencyService.convert(finalTx.amount, finalTx.currency, targetAcc.currency)
                    } else {
                        finalTx.amount
                    }
                    val currentDelta = accountBalanceDeltas.getOrDefault(assignedAccountId, 0.0)
                    val delta = when (finalTx.type.uppercase(Locale.ROOT)) {
                        "INCOME" -> convertedAmt
                        "EXPENSE" -> -convertedAmt
                        "TRANSFER" -> -convertedAmt
                        else -> -convertedAmt
                    }
                    accountBalanceDeltas[assignedAccountId] = currentDelta + delta
                }
            }

            // Update affected accounts balances
            accountBalanceDeltas.forEach { (accId, delta) ->
                val acc = repository.getAccountById(accId) ?: existingAccounts.find { it.id == accId }
                if (acc != null) {
                    repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                }
            }

            refreshAiReport()
            val msg = buildString {
                append("Imported $importedCount records!")
                if (newAccountsCount > 0) append(" Added $newAccountsCount new accounts.")
                if (newCategoriesCount > 0) append(" Added $newCategoriesCount new categories.")
                if (newSubsCount > 0) append(" Added $newSubsCount new subcategories.")
            }
            showMessage(msg)
            onComplete(importedCount, newAccountsCount, newCategoriesCount, newSubsCount)
        }
    }

    fun importTransactions(
        transactionsToImport: List<TransactionEntity>,
        onComplete: (Int) -> Unit = {}
    ) {
        importTransactionsWithAutoCreation(transactionsToImport, emptyList()) { count, _, _, _ ->
            onComplete(count)
        }
    }

    fun deleteTransaction(transaction: TransactionEntity) {
        viewModelScope.launch {
            fun conv(amt: Double, txCurr: String, accCurr: String): Double =
                if (txCurr.equals(accCurr, ignoreCase = true)) amt
                else CurrencyService.convert(amt, txCurr, accCurr)

            when (transaction.type.uppercase()) {
                "EXPENSE" -> {
                    val payingAccId = transaction.fromAccountId ?: transaction.toAccountId
                    if (payingAccId != null) {
                        val acc = repository.getAccountById(payingAccId) ?: accounts.value.find { it.id == payingAccId }
                        if (acc != null) {
                            val delta = conv(transaction.amount + transaction.transferRateOrFee, transaction.currency, acc.currency)
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + delta))
                            syncAccountChangeToLinkedGoals(payingAccId, delta, "Revert deleted expense: ${transaction.title}")
                        }
                    }
                }
                "INCOME" -> {
                    val receivingAccId = transaction.toAccountId ?: transaction.fromAccountId
                    if (receivingAccId != null) {
                        val acc = repository.getAccountById(receivingAccId) ?: accounts.value.find { it.id == receivingAccId }
                        if (acc != null) {
                            val delta = conv(transaction.amount, transaction.currency, acc.currency)
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - delta))
                            syncAccountChangeToLinkedGoals(receivingAccId, -delta, "Revert deleted income: ${transaction.title}")
                        }
                    }
                }
                "TRANSFER" -> {
                    if (transaction.fromAccountId != null) {
                        val fromAcc = repository.getAccountById(transaction.fromAccountId) ?: accounts.value.find { it.id == transaction.fromAccountId }
                        if (fromAcc != null) {
                            val restore = conv(transaction.amount + transaction.transferRateOrFee, transaction.currency, fromAcc.currency)
                            repository.updateAccount(fromAcc.copy(currentBalance = fromAcc.currentBalance + restore))
                            syncAccountChangeToLinkedGoals(transaction.fromAccountId, restore, "Revert deleted transfer from ${fromAcc.name}")
                        }
                    }
                    if (transaction.toAccountId != null) {
                        val toAcc = repository.getAccountById(transaction.toAccountId) ?: accounts.value.find { it.id == transaction.toAccountId }
                        if (toAcc != null) {
                            val deduct = conv(transaction.amount, transaction.currency, toAcc.currency)
                            repository.updateAccount(toAcc.copy(currentBalance = toAcc.currentBalance - deduct))
                            syncAccountChangeToLinkedGoals(transaction.toAccountId, -deduct, "Revert deleted transfer to ${toAcc.name}")
                        }
                    }
                }
            }

            repository.deleteTransaction(transaction)
            showMessage("Transaction deleted & account balance updated")
            refreshAiReport()
        }
    }

    /**
     * Re-inserts a recently deleted transaction (Swipe-to-Undo) and reapplies its account balance impact.
     */
    fun restoreDeletedTransaction(transaction: TransactionEntity) {
        recordComprehensiveTransaction(
            title = transaction.title,
            amount = transaction.amount,
            currency = transaction.currency,
            type = transaction.type,
            category = transaction.category,
            subcategory = transaction.subcategory,
            dateMillis = transaction.dateMillis,
            notes = transaction.notes,
            fromAccountId = transaction.fromAccountId,
            toAccountId = transaction.toAccountId,
            transferRateOrFee = transaction.transferRateOrFee,
            rawSharedText = transaction.rawSharedText,
            isAutoParsed = transaction.isAutoParsed,
            receiptPath = transaction.receiptPath
        )
    }

    /**
     * Re-inserts a recently deleted note/reminder (Swipe-to-Undo).
     */
    fun restoreDeletedNote(note: JournalNoteEntity) {
        viewModelScope.launch {
            repository.insertNote(note.copy(id = 0))
            showMessage("Restored '${note.title}'")
        }
    }

    fun clearAllTransactions(resetBalancesToInitial: Boolean = true) {
        viewModelScope.launch {
            repository.clearTransactions()
            if (resetBalancesToInitial) {
                accounts.value.forEach { acc ->
                    repository.updateAccount(acc.copy(currentBalance = acc.initialBalance))
                }
            }
            showMessage("All transactions cleared & account balances refreshed")
            refreshAiReport()
        }
    }

    // Comprehensive Transaction Entry (Income, Expense, Transfer with Multi-Currency Account Balance Sync)
    fun recordComprehensiveTransaction(
        title: String,
        amount: Double,
        currency: String,
        type: String, // "INCOME", "EXPENSE", "TRANSFER"
        category: String,
        subcategory: String = "",
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = "",
        fromAccountId: Long? = null,
        toAccountId: Long? = null,
        transferRateOrFee: Double = 0.0,
        rawSharedText: String? = null,
        isAutoParsed: Boolean = false,
        receiptPath: String? = null
    ) {
        viewModelScope.launch {
            fun toAccCurrency(amt: Double, accCurrency: String): Double {
                return if (currency.equals(accCurrency, ignoreCase = true)) amt
                else CurrencyService.convert(amt, currency, accCurrency)
            }
            when (type.uppercase()) {
                "TRANSFER" -> {
                    if (fromAccountId != null && toAccountId != null && fromAccountId != toAccountId) {
                        val fromAcc = repository.getAccountById(fromAccountId) ?: accounts.value.find { it.id == fromAccountId }
                        val toAcc = repository.getAccountById(toAccountId) ?: accounts.value.find { it.id == toAccountId }

                        if (fromAcc != null) {
                            val totalDebit = toAccCurrency(amount + transferRateOrFee, fromAcc.currency)
                            val newFromBal = fromAcc.currentBalance - totalDebit
                            repository.updateAccount(fromAcc.copy(currentBalance = newFromBal))
                            syncAccountChangeToLinkedGoals(fromAccountId, -totalDebit, "Transfer out to ${toAcc?.name ?: "account"}", dateMillis)
                        }
                        if (toAcc != null) {
                            val creditAmt = toAccCurrency(amount, toAcc.currency)
                            val newToBal = toAcc.currentBalance + creditAmt
                            repository.updateAccount(toAcc.copy(currentBalance = newToBal))
                            syncAccountChangeToLinkedGoals(toAccountId, creditAmt, "Transfer in from ${fromAcc?.name ?: "account"}", dateMillis)
                        }

                        val defaultTransferTitle = if (fromAcc != null && toAcc != null) {
                            "Transfer: ${fromAcc.name} → ${toAcc.name}"
                        } else {
                            "Account Transfer"
                        }

                        repository.insertTransaction(
                            TransactionEntity(
                                title = title.ifBlank { defaultTransferTitle },
                                amount = amount,
                                currency = currency,
                                type = "TRANSFER",
                                category = category.ifBlank { "Transfers & Movements" },
                                subcategory = subcategory.ifBlank { "Internal Transfer" },
                                dateMillis = dateMillis,
                                notes = if (transferRateOrFee > 0) "$notes (Fee: $currency$transferRateOrFee)".trim() else notes,
                                rawSharedText = rawSharedText,
                                isAutoParsed = isAutoParsed,
                                fromAccountId = fromAccountId,
                                toAccountId = toAccountId,
                                transferRateOrFee = transferRateOrFee,
                                receiptPath = receiptPath
                            )
                        )
                        triggerSyncAnimation(
                            title = "Transfer Synchronized",
                            subtitle = "${fromAcc?.name ?: "Source"} → ${toAcc?.name ?: "Destination"} • Milestones Updated"
                        )
                    } else {
                        showMessage("Error: Source and destination accounts must be different.")
                        return@launch
                    }
                }

                "EXPENSE" -> {
                    var payingAccName = "Account"
                    val targetAccId = fromAccountId ?: toAccountId ?: accounts.value.firstOrNull()?.id
                    if (targetAccId != null) {
                        val acc = repository.getAccountById(targetAccId) ?: accounts.value.find { it.id == targetAccId }
                        if (acc != null) {
                            payingAccName = acc.name
                            val debitAmt = toAccCurrency(amount + transferRateOrFee, acc.currency)
                            val newBal = acc.currentBalance - debitAmt
                            repository.updateAccount(acc.copy(currentBalance = newBal))
                            syncAccountChangeToLinkedGoals(targetAccId, -debitAmt, "Expense debit: ${title.ifBlank { category }}", dateMillis)
                        }
                    }

                    repository.insertTransaction(
                        TransactionEntity(
                            title = title.ifBlank { "Expense Entry" },
                            amount = amount,
                            currency = currency,
                            type = "EXPENSE",
                            category = category.ifBlank { "General Expenses" },
                            subcategory = subcategory,
                            dateMillis = dateMillis,
                            notes = notes,
                            rawSharedText = rawSharedText,
                            isAutoParsed = isAutoParsed,
                            fromAccountId = targetAccId,
                            toAccountId = null,
                            transferRateOrFee = transferRateOrFee,
                            receiptPath = receiptPath
                        )
                    )
                    triggerSyncAnimation(
                        title = "Expense Deducted",
                        subtitle = "-${CurrencyService.formatDisplayAmount(amount, currency)} from $payingAccName • Milestones Updated"
                    )
                }

                "INCOME" -> {
                    var receivingAccName = "Account"
                    val targetAccId = toAccountId ?: fromAccountId ?: accounts.value.firstOrNull()?.id
                    if (targetAccId != null) {
                        val acc = repository.getAccountById(targetAccId) ?: accounts.value.find { it.id == targetAccId }
                        if (acc != null) {
                            receivingAccName = acc.name
                            val creditAmt = toAccCurrency(amount, acc.currency)
                            val newBal = acc.currentBalance + creditAmt
                            repository.updateAccount(acc.copy(currentBalance = newBal))
                            syncAccountChangeToLinkedGoals(targetAccId, creditAmt, "Income deposit: ${title.ifBlank { category }}", dateMillis)
                        }
                    }

                    repository.insertTransaction(
                        TransactionEntity(
                            title = title.ifBlank { "Income Entry" },
                            amount = amount,
                            currency = currency,
                            type = "INCOME",
                            category = category.ifBlank { "Other Income" },
                            subcategory = subcategory,
                            dateMillis = dateMillis,
                            notes = notes,
                            rawSharedText = rawSharedText,
                            isAutoParsed = isAutoParsed,
                            fromAccountId = null,
                            toAccountId = targetAccId,
                            transferRateOrFee = 0.0,
                            receiptPath = receiptPath
                        )
                    )
                    triggerSyncAnimation(
                        title = "Income Credited",
                        subtitle = "+${CurrencyService.formatDisplayAmount(amount, currency)} to $receivingAccName • Milestones Updated"
                    )
                }

                else -> {
                    val targetFrom = fromAccountId ?: accounts.value.firstOrNull()?.id
                    if (targetFrom != null) {
                        val acc = repository.getAccountById(targetFrom) ?: accounts.value.find { it.id == targetFrom }
                        if (acc != null) {
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - toAccCurrency(amount, acc.currency)))
                        }
                    }
                    if (toAccountId != null) {
                        val acc = repository.getAccountById(toAccountId) ?: accounts.value.find { it.id == toAccountId }
                        if (acc != null) {
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + toAccCurrency(amount, acc.currency)))
                        }
                    }
                    repository.insertTransaction(
                        TransactionEntity(
                            title = title.ifBlank { "$type Entry" },
                            amount = amount,
                            currency = currency,
                            type = type,
                            category = category.ifBlank { "General" },
                            subcategory = subcategory,
                            dateMillis = dateMillis,
                            notes = notes,
                            rawSharedText = rawSharedText,
                            isAutoParsed = isAutoParsed,
                            fromAccountId = targetFrom,
                            toAccountId = toAccountId,
                            transferRateOrFee = transferRateOrFee,
                            receiptPath = receiptPath
                        )
                    )
                }
            }

            showMessage("Transaction saved successfully & account balance updated!")
            refreshAiReport()
            if (_isCloudSyncEnabled.value || backupSystemConfig.value.isAutoBackupEnabled) {
                BackupSyncScheduler.scheduleDebouncedSync(getApplication())
            }
        }
    }

    // Recalculates and strictly aligns every account balance with multi-currency conversion
    fun recalculateAndSyncAllAccountBalances() {
        viewModelScope.launch(Dispatchers.IO) {
            val allTxs = repository.getAllTransactionsList()
            val allAccs = repository.getAllAccountsList()
            if (allAccs.isEmpty()) return@launch

            allAccs.forEach { acc ->
                fun conv(amt: Double, txCurr: String): Double =
                    if (txCurr.equals(acc.currency, ignoreCase = true)) amt
                    else CurrencyService.convert(amt, txCurr, acc.currency)

                val totalIncome = allTxs.filter {
                    it.type.equals("INCOME", ignoreCase = true) &&
                    (it.toAccountId == acc.id || (it.toAccountId == null && it.fromAccountId == acc.id))
                }.sumOf { conv(it.amount, it.currency) }

                val totalExpense = allTxs.filter {
                    it.type.equals("EXPENSE", ignoreCase = true) &&
                    (it.fromAccountId == acc.id || (it.fromAccountId == null && it.toAccountId == acc.id))
                }.sumOf { conv(it.amount + it.transferRateOrFee, it.currency) }

                val transfersIn = allTxs.filter {
                    it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == acc.id
                }.sumOf { conv(it.amount, it.currency) }

                val transfersOut = allTxs.filter {
                    it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == acc.id
                }.sumOf { conv(it.amount + it.transferRateOrFee, it.currency) }

                val expectedBalance = acc.initialBalance + totalIncome - totalExpense + transfersIn - transfersOut
                if (Math.abs(acc.currentBalance - expectedBalance) > 0.001) {
                    repository.updateAccount(acc.copy(currentBalance = expectedBalance))
                }
            }
            withContext(Dispatchers.Main) {
                showMessage("Account balances verified & synchronized!")
                triggerSyncAnimation(
                    title = "Ledger Reconciled",
                    subtitle = "All accounts verified & synchronized with ledger"
                )
            }
        }
    }

    // Account Actions
    fun addAccount(
        name: String,
        type: String,
        group: String = "Banks",
        currency: String = "TZS",
        initialBalance: Double = 0.0,
        colorHex: String = "#1E3A8A"
    ) {
        viewModelScope.launch {
            repository.insertAccount(
                AccountEntity(
                    name = name.ifBlank { "New Account" },
                    type = type,
                    group = group.ifBlank { "Banks" },
                    currency = currency,
                    initialBalance = initialBalance,
                    currentBalance = initialBalance,
                    colorHex = colorHex
                )
            )
            showMessage("Account '$name' created!")
        }
    }

    fun addAccountWithGroup(
        name: String,
        group: String,
        type: String,
        currency: String = "TZS",
        initialBalance: Double = 0.0,
        colorHex: String = "#1E3A8A"
    ) {
        addAccount(name = name, type = type, group = group, currency = currency, initialBalance = initialBalance, colorHex = colorHex)
    }

    fun updateAccount(account: AccountEntity) {
        viewModelScope.launch {
            val oldAcc = accounts.value.find { it.id == account.id }
            repository.updateAccount(account)
            if (oldAcc != null && Math.abs(account.currentBalance - oldAcc.currentBalance) > 0.001) {
                val diff = account.currentBalance - oldAcc.currentBalance
                syncAccountChangeToLinkedGoals(
                    accountId = account.id,
                    amountChange = diff,
                    trendNote = if (diff > 0) "Manual deposit adjustment on ${account.name}" else "Manual withdrawal adjustment on ${account.name}"
                )
            }
            showMessage("Account '${account.name}' updated!")
        }
    }

    // Account & Account Group Rearrangement Actions
    fun moveAccountOrder(accountId: Long, moveUp: Boolean) {
        val currentAccounts = accounts.value
        val currentIds = currentAccounts.map { it.id }.toMutableList()
        val index = currentIds.indexOf(accountId)
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex in 0 until currentIds.size) {
            val item = currentIds.removeAt(index)
            currentIds.add(targetIndex, item)
            _accountOrderIds.value = currentIds
            accountOrderPrefs.edit().putString("account_order_ids", currentIds.joinToString(",")).apply()
            showMessage("Account reordered!")
        }
    }

    fun moveAccountGroupOrder(groupName: String, moveUp: Boolean) {
        val currentGroups = _accountGroupOrder.value.toMutableList()
        // Ensure all groups that exist in actual accounts are represented
        accounts.value.forEach { acc ->
            val grp = acc.group.ifBlank { "Other" }
            if (!currentGroups.any { it.equals(grp, ignoreCase = true) }) {
                currentGroups.add(grp)
            }
        }
        val index = currentGroups.indexOfFirst { it.equals(groupName, ignoreCase = true) }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex in 0 until currentGroups.size) {
            val item = currentGroups.removeAt(index)
            currentGroups.add(targetIndex, item)
            _accountGroupOrder.value = currentGroups
            accountOrderPrefs.edit().putString("account_group_order", currentGroups.joinToString(",")).apply()
            showMessage("Account group reordered!")
        }
    }

    fun resetAccountOrder() {
        _accountOrderIds.value = emptyList()
        accountOrderPrefs.edit().remove("account_order_ids").apply()
        showMessage("Account order reset to default")
    }

    fun resetAccountGroupOrder() {
        val defaults = listOf("Banks", "Mobile Money", "Cash", "Investments", "Savings", "Network", "Liabilities", "Other")
        _accountGroupOrder.value = defaults
        accountOrderPrefs.edit().remove("account_group_order").apply()
        showMessage("Account groups order reset to default")
    }

    // Category & Subcategory Rearrangement Actions
    fun moveCategoryOrder(isExpense: Boolean, categoryName: String, moveUp: Boolean, currentOrder: List<String>): List<String> {
        val updated = CategoryRegistry.moveCategory(getApplication(), isExpense, categoryName, moveUp, currentOrder)
        showMessage("Category '$categoryName' moved ${if (moveUp) "up" else "down"}")
        return updated
    }

    fun moveSubcategoryOrder(categoryName: String, subName: String, moveUp: Boolean, currentSubs: List<String>): List<String> {
        val updated = CategoryRegistry.moveSubcategory(getApplication(), categoryName, subName, moveUp, currentSubs)
        showMessage("Subcategory '$subName' moved ${if (moveUp) "up" else "down"}")
        return updated
    }

    fun resetCategoryOrder(isExpense: Boolean) {
        CategoryRegistry.resetCategoryOrder(getApplication(), isExpense)
        showMessage("Category order reset to default")
    }

    fun resetSubcategoryOrder(categoryName: String) {
        CategoryRegistry.resetSubcategoryOrder(getApplication(), categoryName)
        showMessage("Subcategories order for '$categoryName' reset to default")
    }

    fun toggleAccountHidden(account: AccountEntity) {
        viewModelScope.launch {
            repository.updateAccountHidden(account.id, !account.isHidden)
            showMessage(if (!account.isHidden) "Account '${account.name}' hidden from normal view" else "Account '${account.name}' shown in normal view")
        }
    }

    fun toggleAccountExcludedFromWealth(account: AccountEntity) {
        viewModelScope.launch {
            repository.updateAccountExcludedFromWealth(account.id, !account.isExcludedFromWealth)
            showMessage(if (!account.isExcludedFromWealth) "'${account.name}' excluded from total wealth" else "'${account.name}' included in total wealth")
        }
    }

    val previousTitles: StateFlow<List<String>> = transactions.map { list ->
        list.map { it.title.trim() }.filter { it.isNotBlank() }.distinct()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val previousDescriptions: StateFlow<List<String>> = transactions.map { list ->
        list.map { it.notes.trim() }.filter { it.isNotBlank() }.distinct()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            repository.deleteAccount(account)
            showMessage("Account '${account.name}' removed.")
        }
    }

    // Custom Category Actions
    fun addCustomCategory(name: String, type: String, subcategories: List<String>) {
        viewModelScope.launch {
            repository.insertCustomCategory(
                CustomCategoryEntity(
                    name = name.trim(),
                    type = type,
                    subcategoriesCsv = subcategories.joinToString(",") { it.trim() }
                )
            )
            showMessage("Category '$name' added!")
        }
    }

    fun updateCustomCategory(category: CustomCategoryEntity) {
        viewModelScope.launch {
            repository.updateCustomCategory(category)
            showMessage("Category '${category.name}' updated!")
        }
    }

    fun deleteCustomCategory(category: CustomCategoryEntity) {
        viewModelScope.launch {
            repository.deleteCustomCategory(category)
            showMessage("Category '${category.name}' removed.")
        }
    }

    // Allocation Framework Actions (Percentage or Flat Distribution)
    fun addAllocationBucket(name: String, mode: String, value: Double, notes: String = "") {
        viewModelScope.launch {
            repository.insertAllocationBucket(
                AllocationBucketEntity(
                    name = name.ifBlank { "Allocation Target" },
                    mode = mode,
                    value = value,
                    notes = notes
                )
            )
            showMessage("Allocation bucket '$name' saved.")
        }
    }

    fun updateAllocationBucket(bucket: AllocationBucketEntity) {
        viewModelScope.launch {
            repository.updateAllocationBucket(bucket)
            showMessage("Allocation bucket '${bucket.name}' updated!")
        }
    }

    fun deleteAllocationBucket(bucket: AllocationBucketEntity) {
        viewModelScope.launch {
            repository.deleteAllocationBucket(bucket)
            showMessage("Allocation bucket '${bucket.name}' removed.")
        }
    }

    fun saveAllocationFramework(buckets: List<AllocationBucketEntity>) {
        viewModelScope.launch {
            repository.saveAllocationBuckets(buckets)
            showMessage("Allocation framework distribution updated!")
        }
    }

    // Allocation Groups & Subdivisions Actions
    fun addAllocationGroup(name: String, targetPercentage: Double, colorHex: String = "#047857", notes: String = "") {
        viewModelScope.launch {
            repository.insertAllocationGroup(
                AllocationGroupEntity(
                    name = name.ifBlank { "New Allocation Group" },
                    targetPercentage = targetPercentage,
                    colorHex = colorHex,
                    notes = notes
                )
            )
            showMessage("Allocation group '$name' added!")
        }
    }

    fun updateAllocationGroup(group: AllocationGroupEntity) {
        viewModelScope.launch {
            repository.updateAllocationGroup(group)
            showMessage("Allocation group '${group.name}' updated!")
        }
    }

    fun deleteAllocationGroup(group: AllocationGroupEntity) {
        viewModelScope.launch {
            repository.deleteAllocationGroup(group)
            showMessage("Allocation group '${group.name}' and all subdivisions deleted.")
        }
    }

    fun addAllocationSubdivision(
        groupId: Long,
        name: String,
        percentageOfGroup: Double,
        flatAmount: Double = 0.0,
        notes: String = ""
    ) {
        viewModelScope.launch {
            repository.insertAllocationSubdivision(
                AllocationSubdivisionEntity(
                    groupId = groupId,
                    name = name.ifBlank { "New Division" },
                    percentageOfGroup = percentageOfGroup,
                    flatAmount = flatAmount,
                    notes = notes
                )
            )
            showMessage("Subdivision '$name' created under group!")
        }
    }

    fun updateAllocationSubdivision(subdivision: AllocationSubdivisionEntity) {
        viewModelScope.launch {
            repository.updateAllocationSubdivision(subdivision)
            showMessage("Subdivision '${subdivision.name}' updated!")
        }
    }

    fun deleteAllocationSubdivision(subdivision: AllocationSubdivisionEntity) {
        viewModelScope.launch {
            repository.deleteAllocationSubdivision(subdivision)
            showMessage("Subdivision '${subdivision.name}' removed.")
        }
    }

    fun updateTransferRateGuide(guide: TransferRateGuideEntity) {
        viewModelScope.launch {
            repository.updateTransferRateGuide(guide)
            showMessage("Transfer rate guide '${guide.title}' updated.")
        }
    }

    // Transfer Rate Guides & AI Rate Analysis
    fun addTransferRateGuide(
        title: String,
        rawContent: String,
        defaultFee: Double = 0.0,
        percentageRate: Double = 0.0
    ) {
        viewModelScope.launch {
            val sym = CurrencyService.getSymbol(baseCurrency.value)
            val summary = if (percentageRate > 0 && defaultFee > 0) {
                "Base fee: $sym$defaultFee plus $percentageRate% volume markup."
            } else if (percentageRate > 0) {
                "Variable fee: $percentageRate% per transfer volume."
            } else if (defaultFee > 0) {
                "Flat fee: $sym$defaultFee per transfer settlement."
            } else {
                "Zero-fee transfer rule."
            }

            repository.insertTransferRateGuide(
                TransferRateGuideEntity(
                    title = title.ifBlank { "Transfer Rates Guide" },
                    rawContent = rawContent,
                    aiSummary = summary,
                    defaultFee = defaultFee,
                    percentageRate = percentageRate
                )
            )
            showMessage("Transfer rate guide '$title' added.")
        }
    }

    fun deleteTransferRateGuide(guide: TransferRateGuideEntity) {
        viewModelScope.launch {
            repository.deleteTransferRateGuide(guide)
            showMessage("Transfer rate guide removed.")
        }
    }

    // AI Rate Suggester for Transfers
    fun suggestTransferRate(amount: Double): Pair<Double, String> {
        val guides = transferRateGuides.value
        if (guides.isEmpty()) return Pair(0.0, "Standard zero-fee transfer")

        // Use the most suitable guide (or latest active guide)
        val guide = guides.first()
        val calculatedFee = guide.defaultFee + (amount * (guide.percentageRate / 100.0))
        val roundedFee = Math.round(calculatedFee * 100.0) / 100.0
        val sym = CurrencyService.getSymbol(baseCurrency.value)
        val explanation = "AI Suggestion (${guide.title}): Base $sym${guide.defaultFee} + ${guide.percentageRate}% = $sym$roundedFee"
        return Pair(roundedFee, explanation)
    }

    // Official Tiered Transfer Tariff Schedules (Vodacom M-Pesa & CRDB Bank)
    private val tariffPrefs by lazy { TransferTariffPreferences(getApplication()) }
    private val _tariffSchedules = MutableStateFlow(tariffPrefs.loadSchedules())
    val tariffSchedules: StateFlow<List<TariffSchedule>> = _tariffSchedules.asStateFlow()

    fun saveTariffTier(scheduleId: String, tier: TariffTier) {
        val updated = _tariffSchedules.value.map { schedule ->
            if (schedule.id != scheduleId) {
                schedule
            } else {
                val existingIndex = schedule.tiers.indexOfFirst { it.id == tier.id }
                val newTiers = if (existingIndex >= 0) {
                    schedule.tiers.toMutableList().apply { set(existingIndex, tier) }
                } else {
                    schedule.tiers + tier
                }.sortedBy { it.fromAmount }
                schedule.copy(tiers = newTiers)
            }
        }
        tariffPrefs.saveSchedules(updated)
        _tariffSchedules.value = updated
        showMessage("Tariff tier saved")
    }

    fun deleteTariffTier(scheduleId: String, tierId: String) {
        val updated = _tariffSchedules.value.map { schedule ->
            if (schedule.id != scheduleId) {
                schedule
            } else {
                schedule.copy(tiers = schedule.tiers.filterNot { it.id == tierId })
            }
        }
        tariffPrefs.saveSchedules(updated)
        _tariffSchedules.value = updated
        showMessage("Tariff tier removed")
    }

    fun resetTariffSchedulesToDefault() {
        val defaults = tariffPrefs.resetToDefaults()
        _tariffSchedules.value = defaults
        showMessage("Restored official Vodacom M-Pesa & CRDB Bank tariffs")
    }

    fun suggestTariffFees(
        fromAccount: AccountEntity?,
        toAccount: AccountEntity?,
        amount: Double
    ): List<TariffMatchResult> {
        return TransferTariffMatcher.suggestForTransfer(
            schedules = _tariffSchedules.value,
            fromAccount = fromAccount,
            toAccount = toAccount,
            amount = amount
        )
    }

    // Budget Actions
    fun updateBudget(budget: BudgetEntity) {
        viewModelScope.launch {
            repository.updateBudget(budget)
            showMessage("Budget plan updated for ${budget.category}")
        }
    }

    fun addOrUpdateBudget(
        category: String,
        monthlyLimit: Double,
        alertThresholdPercent: Int = 80,
        subcategory: String = ""
    ) {
        viewModelScope.launch {
            val existing = budgets.value.find {
                it.category.equals(category, ignoreCase = true) &&
                it.subcategory.equals(subcategory, ignoreCase = true)
            }
            if (existing != null) {
                repository.updateBudget(
                    existing.copy(
                        monthlyLimit = monthlyLimit,
                        alertThresholdPercent = alertThresholdPercent,
                        subcategory = subcategory
                    )
                )
            } else {
                repository.insertBudget(
                    BudgetEntity(
                        category = category,
                        subcategory = subcategory,
                        monthlyLimit = monthlyLimit,
                        monthYearKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date()),
                        alertThresholdPercent = alertThresholdPercent
                    )
                )
            }
            val title = if (subcategory.isNotBlank()) "$category ($subcategory)" else category
            showMessage("Budget plan updated for $title")
        }
    }

    fun deleteBudget(budget: BudgetEntity) {
        viewModelScope.launch {
            repository.deleteBudget(budget)
            showMessage("Budget deleted")
        }
    }

    // Goal Actions
    fun addGoal(
        title: String,
        targetAmount: Double,
        currentAmount: Double = 0.0,
        type: String = "SAVINGS",
        period: String = "YEARLY",
        notes: String = "",
        targetDateMillis: Long = System.currentTimeMillis() + 180L * 24 * 60 * 60 * 1000,
        linkedAccountId: Long? = null
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val goalId = repository.insertGoal(
                GoalEntity(
                    title = title,
                    targetAmount = targetAmount,
                    currentAmount = currentAmount,
                    targetDateMillis = targetDateMillis,
                    type = type,
                    period = period,
                    notes = notes,
                    createdAtMillis = now,
                    linkedAccountId = linkedAccountId
                )
            )
            repository.insertGoalTrend(
                GoalTrendEntity(
                    goalId = goalId,
                    amountChange = currentAmount,
                    resultingAmount = currentAmount,
                    note = "Goal established",
                    timestampMillis = now
                )
            )
            showMessage("Financial milestone registered!")
        }
    }

    fun contributeToGoal(
        goal: GoalEntity,
        amount: Double,
        note: String = "Funds added",
        syncWithAccount: Boolean = true
    ) {
        viewModelScope.launch {
            val newAmount = goal.currentAmount + amount
            val updated = goal.copy(
                currentAmount = newAmount,
                isAchieved = newAmount >= goal.targetAmount
            )
            repository.updateGoal(updated)

            if (syncWithAccount && goal.linkedAccountId != null) {
                val acc = accounts.value.find { it.id == goal.linkedAccountId }
                if (acc != null) {
                    repository.updateAccount(acc.copy(currentBalance = acc.currentBalance + amount))
                }
            }

            repository.insertGoalTrend(
                GoalTrendEntity(
                    goalId = goal.id,
                    amountChange = amount,
                    resultingAmount = newAmount,
                    note = note.ifBlank { "Contribution added" }
                )
            )
            showMessage("Contributed ${CurrencyService.getSymbol(baseCurrency.value)}${String.format("%,.2f", amount)} to ${goal.title}")
        }
    }

    fun withdrawFromGoal(
        goal: GoalEntity,
        amount: Double,
        note: String = "Funds withdrawn",
        syncWithAccount: Boolean = true
    ) {
        viewModelScope.launch {
            val newAmount = (goal.currentAmount - amount).coerceAtLeast(0.0)
            val updated = goal.copy(
                currentAmount = newAmount,
                isAchieved = newAmount >= goal.targetAmount
            )
            repository.updateGoal(updated)

            if (syncWithAccount && goal.linkedAccountId != null) {
                val acc = accounts.value.find { it.id == goal.linkedAccountId }
                if (acc != null) {
                    repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - amount))
                }
            }

            repository.insertGoalTrend(
                GoalTrendEntity(
                    goalId = goal.id,
                    amountChange = -amount,
                    resultingAmount = newAmount,
                    note = note.ifBlank { "Withdrawal recorded" }
                )
            )
            showMessage("Withdrew ${CurrencyService.getSymbol(baseCurrency.value)}${String.format("%,.2f", amount)} from ${goal.title}")
        }
    }

    fun linkGoalToAccount(goal: GoalEntity, accountId: Long?) {
        viewModelScope.launch {
            val acc = if (accountId != null) accounts.value.find { it.id == accountId } else null
            val updated = goal.copy(
                linkedAccountId = accountId
            )
            repository.updateGoal(updated)
            repository.insertGoalTrend(
                GoalTrendEntity(
                    goalId = goal.id,
                    amountChange = 0.0,
                    resultingAmount = updated.currentAmount,
                    note = if (acc != null) "Linked to account: ${acc.name}" else "Unlinked from account"
                )
            )
            showMessage(if (acc != null) "Linked goal to ${acc.name}" else "Account unlinked")
        }
    }

    fun syncGoalWithAccount(goal: GoalEntity) {
        val accountId = goal.linkedAccountId ?: return
        viewModelScope.launch {
            val account = accounts.value.find { it.id == accountId }
            if (account != null) {
                val diff = account.currentBalance - goal.currentAmount
                val updated = goal.copy(
                    currentAmount = account.currentBalance,
                    isAchieved = account.currentBalance >= goal.targetAmount
                )
                repository.updateGoal(updated)
                if (Math.abs(diff) > 0.01) {
                    repository.insertGoalTrend(
                        GoalTrendEntity(
                            goalId = goal.id,
                            amountChange = diff,
                            resultingAmount = account.currentBalance,
                            note = "Account Balance Synced (${account.name})"
                        )
                    )
                }
                showMessage("Synced goal funds with ${account.name} balance!")
            }
        }
    }

    fun updateGoal(goal: GoalEntity) {
        viewModelScope.launch {
            repository.updateGoal(goal)
            showMessage("Goal '${goal.title}' updated!")
        }
    }

    fun updateGoalDeadline(goalId: Long, newDeadlineMillis: Long) {
        viewModelScope.launch {
            val goal = repository.getGoalById(goalId) ?: goals.value.find { it.id == goalId }
            if (goal != null) {
                val updated = goal.copy(targetDateMillis = newDeadlineMillis)
                repository.updateGoal(updated)
                val formatted = com.example.domain.DateCountdownUtil.formatDeadline(newDeadlineMillis)
                showMessage("Milestone deadline updated to $formatted")
                triggerSyncAnimation(
                    title = "Milestone Deadline Changed",
                    subtitle = "${goal.title} • Target: $formatted"
                )
            }
        }
    }

    fun deleteGoal(goal: GoalEntity) {
        viewModelScope.launch {
            repository.deleteGoal(goal)
            showMessage("Goal removed")
        }
    }

    // Goal Sub-Tasks
    fun getSubTasksForGoal(goalId: Long): Flow<List<GoalSubTaskEntity>> {
        return repository.getSubTasksForGoal(goalId)
    }

    fun addSubTask(goalId: Long, title: String, targetAmount: Double = 0.0) {
        viewModelScope.launch {
            repository.insertSubTask(
                GoalSubTaskEntity(
                    goalId = goalId,
                    title = title.trim(),
                    targetAmount = targetAmount,
                    isCompleted = false,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            showMessage("Sub-task added!")
        }
    }

    fun toggleSubTask(subTask: GoalSubTaskEntity) {
        viewModelScope.launch {
            val updated = subTask.copy(isCompleted = !subTask.isCompleted)
            repository.updateSubTask(updated)
            if (updated.isCompleted) {
                showMessage("Sub-task marked completed! 🎉")
            }
        }
    }

    fun deleteSubTask(subTask: GoalSubTaskEntity) {
        viewModelScope.launch {
            repository.deleteSubTask(subTask)
            showMessage("Sub-task removed")
        }
    }

    // Goal Trends
    fun getTrendsForGoal(goalId: Long): Flow<List<GoalTrendEntity>> {
        return repository.getTrendsForGoal(goalId)
    }

    // Habit Actions
    fun toggleHabitToday(habit: HabitEntity) {
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        toggleHabitDate(habit, todayStr)
    }

    fun toggleHabitDate(habit: HabitEntity, dateStr: String) {
        viewModelScope.launch {
            val datesList = habit.historyDates.split(",").filter { it.isNotBlank() }.toMutableSet()
            val isAdded = if (datesList.contains(dateStr)) {
                datesList.remove(dateStr)
                false
            } else {
                datesList.add(dateStr)
                true
            }

            // Recalculate streaks accurately
            val (newStreak, newBest) = calculateStreaksFromDates(datesList)
            val updatedBestStreak = maxOf(habit.bestStreak, newBest)

            val updated = habit.copy(
                currentStreak = newStreak,
                bestStreak = updatedBestStreak,
                historyDates = datesList.sorted().joinToString(","),
                lastCompletedDate = if (isAdded) dateStr else habit.lastCompletedDate
            )
            repository.updateHabit(updated)
            val statusMsg = if (isAdded) {
                "Marked '${habit.title}' done for $dateStr! Streak: $newStreak 🔥"
            } else {
                "Removed completion for $dateStr from '${habit.title}'"
            }
            showMessage(statusMsg)
        }
    }

    fun updateHabit(habit: HabitEntity) {
        viewModelScope.launch {
            repository.updateHabit(habit)
            showMessage("Habit '${habit.title}' updated successfully")
        }
    }

    fun addHabit(
        title: String,
        category: String,
        targetDays: Int = 5,
        description: String = "",
        colorHex: String = "#1E78FF",
        timeOfDay: String = "ANYTIME",
        frequency: String = "EVERYDAY",
        repsLabel: String = "1 REP"
    ) {
        viewModelScope.launch {
            repository.insertHabit(
                HabitEntity(
                    title = title,
                    category = category,
                    targetDaysPerWeek = targetDays,
                    description = description,
                    colorHex = colorHex,
                    timeOfDay = timeOfDay,
                    frequency = frequency,
                    repsLabel = repsLabel
                )
            )
            showMessage("New habit '$title' added!")
        }
    }

    private fun calculateStreaksFromDates(datesSet: Set<String>): Pair<Int, Int> {
        if (datesSet.isEmpty()) return Pair(0, 0)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsedDates = datesSet.mapNotNull {
            try { sdf.parse(it) } catch (_: Exception) { null }
        }.sorted()
        if (parsedDates.isEmpty()) return Pair(0, 0)

        val dayMillis = 24 * 60 * 60 * 1000L
        var maxStreak = 1
        var currentRun = 1
        for (i in 1 until parsedDates.size) {
            val diff = (parsedDates[i].time - parsedDates[i - 1].time) / dayMillis
            if (diff == 1L) {
                currentRun++
                if (currentRun > maxStreak) maxStreak = currentRun
            } else if (diff > 1L) {
                currentRun = 1
            }
        }

        // Current streak counting backwards from today or yesterday
        val todayCal = java.util.Calendar.getInstance()
        val todayStr = sdf.format(todayCal.time)
        val checkCal = java.util.Calendar.getInstance()
        if (!datesSet.contains(todayStr)) {
            checkCal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }

        var streak = 0
        while (datesSet.contains(sdf.format(checkCal.time))) {
            streak++
            checkCal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }

        return Pair(streak, maxOf(maxStreak, streak))
    }

    fun deleteHabit(habit: HabitEntity) {
        viewModelScope.launch {
            repository.deleteHabit(habit)
            showMessage("Habit removed")
        }
    }

    // Notes & Reminders Actions
    fun addNoteOrReminder(
        title: String,
        content: String,
        tag: String,
        dueDateMillis: Long? = null,
        reminderAmount: Double? = null,
        activityType: String = "EXPENSE",
        linkedGoalId: Long? = null
    ) {
        viewModelScope.launch {
            repository.insertNote(
                JournalNoteEntity(
                    title = title,
                    content = content,
                    tag = tag,
                    dueDateMillis = dueDateMillis,
                    reminderAmount = reminderAmount,
                    activityType = activityType,
                    linkedGoalId = linkedGoalId
                )
            )
            showMessage("Entry saved to records")
        }
    }

    fun toggleReminderCompleted(note: JournalNoteEntity) {
        viewModelScope.launch {
            repository.updateNote(note.copy(isCompleted = !note.isCompleted))
            val msg = if (!note.isCompleted) "Expense reminder marked as settled!" else "Marked as pending"
            showMessage(msg)
        }
    }

    fun updateNote(note: JournalNoteEntity) {
        viewModelScope.launch {
            repository.updateNote(note)
            showMessage("Note updated successfully")
        }
    }

    fun completeReminderWithTransaction(
        note: JournalNoteEntity,
        recordAsTransaction: Boolean = false,
        transactionType: String = "EXPENSE",
        amount: Double? = null,
        accountId: Long? = null
    ) {
        viewModelScope.launch {
            repository.updateNote(note.copy(isCompleted = true))
            if (recordAsTransaction && amount != null && amount > 0) {
                recordComprehensiveTransaction(
                    title = note.title,
                    amount = amount,
                    currency = baseCurrency.value,
                    type = transactionType,
                    category = if (transactionType == "INCOME") "Other Income" else "General Expenses",
                    subcategory = "Completed Reminder",
                    notes = note.content,
                    fromAccountId = if (transactionType == "EXPENSE") accountId else null,
                    toAccountId = if (transactionType == "INCOME") accountId else null
                )
                showMessage("Reminder completed & recorded as $transactionType!")
            } else {
                showMessage("Reminder marked as completed! Shifted to Completed tab.")
            }
        }
    }

    fun deleteNote(note: JournalNoteEntity) {
        viewModelScope.launch {
            if (_pinnedRuleId.value == note.id) {
                unpinRule(note.id)
            }
            repository.deleteNote(note)
            showMessage("Note removed")
        }
    }

    // ================= NEXT EXPENSES (UPCOMING EXPENSES) =================

    fun addNextExpense(
        title: String,
        amount: Double,
        currency: String = baseCurrency.value,
        category: String = "Home Utilities",
        subcategory: String = "",
        recurrenceType: String = "MONTHLY",
        customIntervalDays: Int = 30,
        nextDueDateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ) {
        viewModelScope.launch {
            repository.insertNextExpense(
                NextExpenseEntity(
                    title = title,
                    amount = amount,
                    currency = currency,
                    category = category,
                    subcategory = subcategory,
                    recurrenceType = recurrenceType,
                    customIntervalDays = customIntervalDays,
                    nextDueDateMillis = nextDueDateMillis,
                    notes = notes
                )
            )
            showMessage("Upcoming expense '$title' added to Planner!")
        }
    }

    fun updateNextExpense(expense: NextExpenseEntity) {
        viewModelScope.launch {
            repository.updateNextExpense(expense)
            expense.linkedReminderId?.let { linkId ->
                val linkedNote = notes.value.find { it.id == linkId }
                if (linkedNote != null) {
                    repository.updateNote(
                        linkedNote.copy(
                            title = "Upcoming: ${expense.title}",
                            reminderAmount = expense.amount,
                            dueDateMillis = expense.nextDueDateMillis,
                            content = expense.notes
                        )
                    )
                }
            }
            showMessage("Upcoming expense updated")
        }
    }

    fun deleteNextExpense(expense: NextExpenseEntity) {
        viewModelScope.launch {
            repository.deleteNextExpense(expense)
            expense.linkedReminderId?.let { linkId ->
                val linkedNote = notes.value.find { it.id == linkId }
                if (linkedNote != null) {
                    repository.deleteNote(linkedNote)
                }
            }
            showMessage("Upcoming expense removed")
        }
    }

    fun toggleNextExpenseReminder(expense: NextExpenseEntity) {
        viewModelScope.launch {
            if (!expense.isAddedToReminders) {
                val newReminderId = repository.insertNote(
                    JournalNoteEntity(
                        title = "Upcoming: ${expense.title}",
                        content = if (expense.notes.isNotBlank()) expense.notes else "Planned upcoming expense of ${CurrencyService.formatDisplayAmount(expense.amount, expense.currency)}",
                        tag = "REMINDER",
                        dueDateMillis = expense.nextDueDateMillis,
                        reminderAmount = expense.amount,
                        activityType = "EXPENSE"
                    )
                )
                repository.updateNextExpense(expense.copy(isAddedToReminders = true, linkedReminderId = newReminderId))
                showMessage("Added '${expense.title}' to Reminders list!")
            } else {
                expense.linkedReminderId?.let { linkId ->
                    val linkedNote = notes.value.find { it.id == linkId }
                    if (linkedNote != null) {
                        repository.deleteNote(linkedNote)
                    }
                }
                repository.updateNextExpense(expense.copy(isAddedToReminders = false, linkedReminderId = null))
                showMessage("Removed '${expense.title}' from Reminders list")
            }
        }
    }

    fun markNextExpensePaid(
        expense: NextExpenseEntity,
        fromAccountId: Long? = null,
        recordAsTransaction: Boolean = true
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (recordAsTransaction) {
                recordComprehensiveTransaction(
                    title = expense.title,
                    amount = expense.amount,
                    currency = expense.currency,
                    type = "EXPENSE",
                    category = expense.category,
                    subcategory = expense.subcategory,
                    dateMillis = now,
                    notes = "Paid planned expense: ${expense.notes}",
                    fromAccountId = fromAccountId ?: accounts.value.firstOrNull()?.id
                )
            }

            val nextDateMillis = when (expense.recurrenceType) {
                "MONTHLY" -> {
                    val cal = java.util.Calendar.getInstance()
                    cal.timeInMillis = expense.nextDueDateMillis
                    cal.add(java.util.Calendar.MONTH, 1)
                    cal.timeInMillis
                }
                "CUSTOMIZABLE" -> {
                    expense.nextDueDateMillis + (expense.customIntervalDays.toLong() * 24 * 60 * 60 * 1000L)
                }
                else -> {
                    expense.nextDueDateMillis
                }
            }

            val isFullyPaid = expense.recurrenceType == "NO_MONTHS"

            val updated = expense.copy(
                lastPaymentDateMillis = now,
                lastPaymentAmount = expense.amount,
                nextDueDateMillis = if (!isFullyPaid) nextDateMillis else expense.nextDueDateMillis,
                isPaid = isFullyPaid
            )

            repository.updateNextExpense(updated)

            expense.linkedReminderId?.let { linkId ->
                val linkedNote = notes.value.find { it.id == linkId }
                if (linkedNote != null) {
                    if (isFullyPaid) {
                        repository.updateNote(linkedNote.copy(isCompleted = true))
                    } else {
                        repository.updateNote(linkedNote.copy(dueDateMillis = nextDateMillis))
                    }
                }
            }

            showMessage("Marked '${expense.title}' as paid!")
        }
    }

    // Currency Actions
    fun setBaseCurrency(curr: String) {
        CurrencyService.setBaseCurrency(curr)
        showMessage("Base currency changed to $curr")
        refreshAiReport()
    }

    // Language Actions
    fun setAppLanguage(lang: AppLanguage) {
        LanguageService.setLanguage(getApplication(), lang)
        val msg = if (lang == AppLanguage.SWAHILI) {
            "Lugha imebadilishwa kuwa Kiswahili kwa mafanikio!"
        } else {
            "Language changed to ${lang.title}"
        }
        showMessage(msg)
    }

    fun syncCurrencyRates() {
        CurrencyService.syncRates { msg ->
            showMessage(msg)
        }
    }

    // Feedback Action
    fun submitFeedback(type: String, rating: Int, message: String) {
        viewModelScope.launch {
            repository.insertFeedback(
                UserFeedbackEntity(
                    feedbackType = type,
                    rating = rating,
                    message = message
                )
            )
            showMessage("Feedback submitted. Thank you for making GFinance better!")
        }
    }

    // CSV & Report Exporters
    fun getCsvContent(): String {
        return repository.generateTransactionsCsv(transactions.value)
    }

    fun getFormattedStatement(): String {
        return repository.generateFormattedFinancialReport(
            transactions = transactions.value,
            budgets = budgets.value,
            goals = goals.value,
            baseCurrency = baseCurrency.value,
            monthYear = SimpleDateFormat("MMMM yyyy", Locale.US).format(Date())
        )
    }

    fun importCsv(csvString: String) {
        viewModelScope.launch {
            val count = repository.importCsvRecords(csvString)
            showMessage("Imported $count compatible financial records successfully!")
            refreshAiReport()
        }
    }

    fun performCloudBackup(onComplete: (String) -> Unit) {
        performUnifiedBackup(
            destination = BackupDestination.GOOGLE_DRIVE,
            isAuto = false,
            isSilent = false
        ) { res ->
            onComplete(res.message)
        }
    }

    // =========================================================================
    // MMBAK IMPORT & COMPLETE LOCAL BACKUP
    // =========================================================================

    fun analyzeMmbakFile(
        uri: android.net.Uri,
        context: android.content.Context,
        onResult: (com.example.domain.MmbakImportService.MmbakParsedData?, List<com.example.domain.MmbakImportService.AccountMappingItem>?, String?) -> Unit
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                val fileName = cursor?.use {
                    if (it.moveToFirst()) {
                        val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) it.getString(idx) else "imported.mmbak"
                    } else "imported.mmbak"
                } ?: "imported.mmbak"

                val currentAccs = accounts.value
                val currentTxs = transactions.value

                val parsed = com.example.domain.MmbakImportService.parseMmbakFile(
                    context = context,
                    uri = uri,
                    fileName = fileName,
                    existingAccounts = currentAccs,
                    existingTransactions = currentTxs,
                    defaultCurrency = baseCurrency.value
                )

                val mappings = com.example.domain.MmbakImportService.buildProposedAccountMappings(parsed.accounts, currentAccs)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onResult(parsed, mappings, null)
                }
            } catch (e: Exception) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onResult(null, null, e.localizedMessage ?: "Failed to read .mmbak file.")
                }
            }
        }
    }

    fun commitMmbakImport(
        parsedData: com.example.domain.MmbakImportService.MmbakParsedData,
        accountMappings: List<com.example.domain.MmbakImportService.AccountMappingItem>,
        strategy: com.example.domain.MmbakImportService.DuplicateStrategy,
        onComplete: (com.example.domain.MmbakImportService.MmbakImportReport) -> Unit
    ) {
        viewModelScope.launch {
            val report = repository.executeMmbakImport(parsedData, accountMappings, strategy)
            refreshAiReport()
            val totalImported = report.incomeImported + report.expensesImported + report.transfersImported
            showMessage("MMBAK Import complete: $totalImported transactions imported!")
            onComplete(report)
        }
    }

    suspend fun createCompleteLocalBackupString(): String {
        val prefsJson = dashboardPrefs.value.let { p ->
            org.json.JSONObject().apply {
                put("showCharts", p.showCharts)
                put("showProgress", p.showProgress)
                put("showHabits", p.showHabits)
                put("showGoals", p.showGoals)
                put("showReminders", p.showReminders)
                put("showIncomeEvaluator", p.showIncomeEvaluator)
                put("showBudgetAlerts", p.showBudgetAlerts)
                put("showCloudSync", p.showCloudSync)
            }
        }
        val driveCfgJson = googleDriveConfig.value.let { c ->
            org.json.JSONObject().apply {
                put("email", c.email)
                put("isConnected", c.isConnected)
                put("isEnabled", c.isEnabled)
                put("frequency", c.frequency.name)
                put("folderName", c.folderName)
                put("maxRetentionCount", c.maxRetentionCount)
            }
        }

        // Frameworks serialization
        val fwArray = org.json.JSONArray()
        _frameworks.value.forEach { fw ->
            fwArray.put(fw.toJson())
        }

        val dataJson = repository.exportFullDatabaseFromDb()

        return repository.createCompleteLocalBackup(
            dataJsonString = dataJson,
            baseCurrency = baseCurrency.value,
            appMode = if (appMode.value == AppMode.PRO) "PRO" else "LEARNER",
            languageCode = currentLanguage.value.code,
            evaluatorIncome = _allocationPlan.value.totalIncome,
            isManualEvaluator = _isUserCustomEvaluatorIncome.value,
            dashboardPrefsJson = prefsJson,
            driveConfigJson = driveCfgJson,
            pinnedRuleId = _pinnedRuleId.value,
            customFrameworksJson = fwArray
        )
    }

    suspend fun exportMmbakCompatibleString(): String {
        return createCompleteLocalBackupString()
    }

    fun clearAppCacheAndTempData(context: android.content.Context): String {
        viewModelScope.launch(Dispatchers.IO) {
            var freedFiles = 0
            var freedBytes = 0L
            try {
                context.cacheDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".xls") || file.name.endsWith(".csv") || file.name.endsWith(".json") || file.name.endsWith(".db") || file.name.endsWith(".bin"))) {
                        freedBytes += file.length()
                        if (file.delete()) freedFiles++
                    }
                }
                val cleanedOld = com.example.domain.LocalBackupService.cleanupOldSafetyBackups(context)
                freedFiles += cleanedOld
            } catch (_: Exception) {}
            val kb = freedBytes / 1024
            withContext(Dispatchers.Main) {
                showMessage("Cleared $freedFiles temporary cache files ($kb KB freed)!")
            }
        }
        return "Cleaning temporary cache files..."
    }

    fun resetAllFinancialData(
        context: android.content.Context,
        onComplete: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                // 1. Always create a safety backup before resetting
                val currentBackup = createCompleteLocalBackupString()
                com.example.domain.LocalBackupService.createSafetyBackup(context, currentBackup)

                // 2. Wipe database tables
                repository.clearAllFinancialData()
                // Recalculate balances and refresh
                recalculateAndSyncAllAccountBalances()
                refreshAiReport()
                val msg = "Financial records reset successfully. An automatic safety backup was preserved."
                showMessage(msg)
                onComplete(true, msg)
            } catch (e: Exception) {
                val err = "Failed to reset data: ${e.localizedMessage}"
                showMessage(err)
                onComplete(false, err)
            }
        }
    }

    fun restoreFromCompleteLocalBackup(
        backupJson: String,
        replaceMode: Boolean,
        context: android.content.Context,
        onComplete: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                if (replaceMode) {
                    val currentBackup = createCompleteLocalBackupString()
                    com.example.domain.LocalBackupService.createSafetyBackup(context, currentBackup)
                }

                val (count, settingsObj) = repository.restoreCompleteLocalBackup(backupJson, replaceMode)
                restoreSettingsFromJson(settingsObj.toString())
                updateLastBackupTimestamp(System.currentTimeMillis())
                refreshAiReport()
                val modeText = if (replaceMode) "Replaced all records with" else "Merged"
                val msg = "Successfully $modeText $count financial records and restored app settings!"
                showMessage(msg)
                onComplete(true, msg)
            } catch (e: Exception) {
                val err = "Failed to restore backup: ${e.localizedMessage}"
                showMessage(err)
                onComplete(false, err)
            }
        }
    }
}
