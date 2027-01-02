package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.R
import com.example.data.local.*
import com.example.data.repository.FinanceRepository
import com.example.domain.*
import com.example.domain.backup.*
import com.example.domain.backup.export.*
import com.example.domain.catalog.*
import com.example.domain.starter.*
import com.example.ui.theme.ThemePreference
import com.example.ui.viewmodel.AppContainer
import com.example.widget.QuickEntryWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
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
    val showExecutiveSummary: Boolean = true,
    val showCharts: Boolean = true,
    val showProgress: Boolean = true,
    val showHabits: Boolean = true,
    val showGoals: Boolean = true,
    val showReminders: Boolean = true,
    val showIncomeEvaluator: Boolean = true,
    val showBudgetAlerts: Boolean = true,
    val showCloudSync: Boolean = false,
    val showShortcutPlanner: Boolean = false,
    val showShortcutAdvisory: Boolean = false,
    val showShortcutRecords: Boolean = false,
    val showShortcutBudgets: Boolean = false,
    val itemOrder: List<String> = DashboardItemId.defaultOrderIds
) {
    fun normalizedOrder(): List<String> = DashboardItemId.normalizeOrder(itemOrder)

    fun isVisible(id: DashboardItemId): Boolean = when (id) {
        DashboardItemId.EXECUTIVE_SUMMARY -> showExecutiveSummary
        DashboardItemId.BUDGET_ALERTS -> showBudgetAlerts
        DashboardItemId.SPENDING_CHART -> showCharts
        DashboardItemId.INCOME_EVALUATOR -> showIncomeEvaluator
        DashboardItemId.HABITS -> showHabits
        DashboardItemId.GOALS -> showGoals
        DashboardItemId.REMINDERS -> showReminders
        DashboardItemId.SHORTCUT_PLANNER -> showShortcutPlanner
        DashboardItemId.SHORTCUT_ADVISORY -> showShortcutAdvisory
        DashboardItemId.SHORTCUT_RECORDS -> showShortcutRecords
        DashboardItemId.SHORTCUT_BUDGETS -> showShortcutBudgets
    }

    fun withVisibility(id: DashboardItemId, visible: Boolean): DashboardPreferences = when (id) {
        DashboardItemId.EXECUTIVE_SUMMARY -> copy(showExecutiveSummary = visible)
        DashboardItemId.BUDGET_ALERTS -> copy(showBudgetAlerts = visible)
        DashboardItemId.SPENDING_CHART -> copy(showCharts = visible)
        DashboardItemId.INCOME_EVALUATOR -> copy(showIncomeEvaluator = visible)
        DashboardItemId.HABITS -> copy(showHabits = visible)
        DashboardItemId.GOALS -> copy(showGoals = visible)
        DashboardItemId.REMINDERS -> copy(showReminders = visible)
        DashboardItemId.SHORTCUT_PLANNER -> copy(showShortcutPlanner = visible)
        DashboardItemId.SHORTCUT_ADVISORY -> copy(showShortcutAdvisory = visible)
        DashboardItemId.SHORTCUT_RECORDS -> copy(showShortcutRecords = visible)
        DashboardItemId.SHORTCUT_BUDGETS -> copy(showShortcutBudgets = visible)
    }

    fun areAllHidden(): Boolean = DashboardItemId.entries.none { isVisible(it) }

    fun withMovedOrder(fromIndex: Int, toIndex: Int): DashboardPreferences {
        val list = normalizedOrder().toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return this
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        return copy(itemOrder = list)
    }

    fun withOrder(newOrder: List<String>): DashboardPreferences =
        copy(itemOrder = DashboardItemId.normalizeOrder(newOrder))

    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("showExecutiveSummary", showExecutiveSummary)
        put("showCharts", showCharts)
        put("showProgress", showProgress)
        put("showHabits", showHabits)
        put("showGoals", showGoals)
        put("showReminders", showReminders)
        put("showIncomeEvaluator", showIncomeEvaluator)
        put("showBudgetAlerts", showBudgetAlerts)
        put("showCloudSync", showCloudSync)
        put("showShortcutPlanner", showShortcutPlanner)
        put("showShortcutAdvisory", showShortcutAdvisory)
        put("showShortcutRecords", showShortcutRecords)
        put("showShortcutBudgets", showShortcutBudgets)
        put("itemOrder", normalizedOrder().toJsonArray())
    }

    companion object {
        fun defaultPreferences(): DashboardPreferences = DashboardPreferences()

        fun fromJson(obj: org.json.JSONObject, fallback: DashboardPreferences = DashboardPreferences()): DashboardPreferences {
            val rawOrder = obj.optJSONArray("itemOrder").toStringList()
            val order = if (rawOrder.isNotEmpty()) DashboardItemId.normalizeOrder(rawOrder) else fallback.normalizedOrder()
            return DashboardPreferences(
                showExecutiveSummary = obj.optBoolean("showExecutiveSummary", fallback.showExecutiveSummary),
                showCharts = obj.optBoolean("showCharts", fallback.showCharts),
                showProgress = obj.optBoolean("showProgress", fallback.showProgress),
                showHabits = obj.optBoolean("showHabits", fallback.showHabits),
                showGoals = obj.optBoolean("showGoals", fallback.showGoals),
                showReminders = obj.optBoolean("showReminders", fallback.showReminders),
                showIncomeEvaluator = obj.optBoolean("showIncomeEvaluator", fallback.showIncomeEvaluator),
                showBudgetAlerts = obj.optBoolean("showBudgetAlerts", fallback.showBudgetAlerts),
                showCloudSync = obj.optBoolean("showCloudSync", fallback.showCloudSync),
                showShortcutPlanner = obj.optBoolean("showShortcutPlanner", fallback.showShortcutPlanner),
                showShortcutAdvisory = obj.optBoolean("showShortcutAdvisory", fallback.showShortcutAdvisory),
                showShortcutRecords = obj.optBoolean("showShortcutRecords", fallback.showShortcutRecords),
                showShortcutBudgets = obj.optBoolean("showShortcutBudgets", fallback.showShortcutBudgets),
                itemOrder = order
            )
        }
    }
}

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

data class GroupExpenseItem(
    val amount: Double,
    val description: String = ""
)

data class SplitExpenseItem(
    val amount: Double,
    val description: String,
    val category: String,
    val subcategory: String = "",
    val note: String = ""
)

data class UndoBannerEvent(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String = "Undo",
    val onUndo: () -> Unit
)

class FinanceViewModel(application: Application) : AndroidViewModel(application) {

    private val safeErrorHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        Log.e("FinanceViewModel", "Unhandled coroutine error", throwable)
        val detail = throwable.localizedMessage?.takeIf { it.isNotBlank() } ?: "An unexpected error occurred"
        showMessage("Action could not be completed: $detail")
    }

    private fun launchSafe(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        block: suspend CoroutineScope.() -> Unit
    ): Job = viewModelScope.launch(dispatcher + safeErrorHandler, block = block)

    // Google Drive Backup & Settings Cloud Sync
    val googleDriveBackupService = GoogleDriveBackupService(application)
    private val _googleDriveConfig = MutableStateFlow(googleDriveBackupService.loadConfig())
    val googleDriveConfig: StateFlow<GoogleDriveBackupConfig> = _googleDriveConfig.asStateFlow()

    // Unified Architecture Backup & Restore Manager (process-wide singleton via AppContainer)
    val unifiedBackupManager: UnifiedBackupManager = AppContainer.getUnifiedBackupManager(application)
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
        showMessageRes(R.string.backup_oauth_saved)
    }

    fun setBackupPassphrase(passphrase: String?) {
        unifiedBackupManager.setBackupPassphrase(passphrase)
        showMessageRes(
            if (passphrase.isNullOrBlank()) R.string.backup_passphrase_removed
            else R.string.backup_passphrase_enabled
        )
    }

    fun buildGoogleDriveAuthUri(): Uri = unifiedBackupManager.authManager.buildAuthorizationIntentUri()

    fun handleGoogleDriveAuthCallback(uri: Uri) {
        launchSafe(Dispatchers.IO) {
            finalizeGoogleDriveSignInResult(unifiedBackupManager.handleGoogleAuthCallback(uri))
        }
    }

    fun completeNativeGoogleDriveAuth(accessToken: String, onFinished: (() -> Unit)? = null) {
        launchSafe(Dispatchers.IO) {
            try {
                finalizeGoogleDriveSignInResult(unifiedBackupManager.completeNativeGoogleAuth(accessToken))
            } finally {
                withContext(Dispatchers.Main) {
                    onFinished?.invoke()
                }
            }
        }
    }

    fun reportGoogleDriveAuthError(message: String) {
        unifiedBackupManager.setCloudSyncError(message)
        showMessage(message)
    }

    private suspend fun finalizeGoogleDriveSignInResult(res: Result<String>) {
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

    fun disconnectGoogleDriveAccount() {
        unifiedBackupManager.disconnectGoogleAccount()
        _googleDriveConfig.value = googleDriveBackupService.loadConfig()
        showMessage("Google Drive disconnected (Local-only backup active)")
    }

    fun discoverRemoteCloudBackups() {
        launchSafe(Dispatchers.IO) {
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

        launchSafe(Dispatchers.IO) {
            _customExportState.value = BackupExportState.Preparing
            try {
                val dataJson = exportDatabaseJsonContent()
                val settingsJson = exportSettingsJsonContentIo()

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
                        showMessageRes(R.string.backup_exported_toast, result.fileName)
                    }
                    is CustomExportResult.Failure -> {
                        _customExportState.value = BackupExportState.Error(result.errorMessage)
                        showMessage(result.errorMessage)
                    }
                    is CustomExportResult.Cancelled -> {
                        _customExportState.value = BackupExportState.Cancelled
                    }
                }
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(result)
                }
            } catch (e: Exception) {
                val err = str(R.string.backup_export_failed, e.localizedMessage ?: "")
                _customExportState.value = BackupExportState.Error(err)
                showMessage(err)
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(CustomExportResult.Failure(err, e))
                }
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
        launchSafe(Dispatchers.IO) {
            val backups = googleDriveBackupService.findBackupsForEmail(email)
            _detectedEmailBackup.value = backups.firstOrNull()
        }
    }

    fun refreshUsedEmails() {
        launchSafe(Dispatchers.IO) {
            _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
        }
    }

    fun refreshDriveBackupHistory() {
        launchSafe(Dispatchers.IO) {
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
            _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
        }
    }

    private val _isUserCustomEvaluatorIncome = MutableStateFlow(false)

    // Dashboard Customization
    private val dashboardPrefsStore = application.getSharedPreferences("dashboard_prefs_store", Context.MODE_PRIVATE)

    private fun loadDashboardPreferences(): DashboardPreferences {
        val rawOrderJson = dashboardPrefsStore.getString("item_order_json", null)
        val parsedOrder = runCatching {
            if (rawOrderJson.isNullOrBlank()) DashboardItemId.defaultOrderIds
            else DashboardItemId.normalizeOrder(org.json.JSONArray(rawOrderJson).toStringList())
        }.getOrDefault(DashboardItemId.defaultOrderIds)

        return DashboardPreferences(
            showExecutiveSummary = dashboardPrefsStore.getBoolean("show_executive_summary", true),
            showCharts = dashboardPrefsStore.getBoolean("show_charts", true),
            showProgress = dashboardPrefsStore.getBoolean("show_progress", true),
            showHabits = dashboardPrefsStore.getBoolean("show_habits", true),
            showGoals = dashboardPrefsStore.getBoolean("show_goals", true),
            showReminders = dashboardPrefsStore.getBoolean("show_reminders", true),
            showIncomeEvaluator = dashboardPrefsStore.getBoolean("show_income_evaluator", true),
            showBudgetAlerts = dashboardPrefsStore.getBoolean("show_budget_alerts", true),
            showCloudSync = dashboardPrefsStore.getBoolean("show_cloud_sync", false),
            showShortcutPlanner = dashboardPrefsStore.getBoolean("show_shortcut_planner", false),
            showShortcutAdvisory = dashboardPrefsStore.getBoolean("show_shortcut_advisory", false),
            showShortcutRecords = dashboardPrefsStore.getBoolean("show_shortcut_records", false),
            showShortcutBudgets = dashboardPrefsStore.getBoolean("show_shortcut_budgets", false),
            itemOrder = parsedOrder
        )
    }

    private fun persistDashboardPreferences(prefs: DashboardPreferences) {
        dashboardPrefsStore.edit()
            .putBoolean("show_executive_summary", prefs.showExecutiveSummary)
            .putBoolean("show_charts", prefs.showCharts)
            .putBoolean("show_progress", prefs.showProgress)
            .putBoolean("show_habits", prefs.showHabits)
            .putBoolean("show_goals", prefs.showGoals)
            .putBoolean("show_reminders", prefs.showReminders)
            .putBoolean("show_income_evaluator", prefs.showIncomeEvaluator)
            .putBoolean("show_budget_alerts", prefs.showBudgetAlerts)
            .putBoolean("show_cloud_sync", prefs.showCloudSync)
            .putBoolean("show_shortcut_planner", prefs.showShortcutPlanner)
            .putBoolean("show_shortcut_advisory", prefs.showShortcutAdvisory)
            .putBoolean("show_shortcut_records", prefs.showShortcutRecords)
            .putBoolean("show_shortcut_budgets", prefs.showShortcutBudgets)
            .putString("item_order_json", prefs.normalizedOrder().toJsonArray().toString())
            .apply()
    }

    private val _dashboardPrefs = MutableStateFlow(loadDashboardPreferences())
    val dashboardPrefs: StateFlow<DashboardPreferences> = _dashboardPrefs.asStateFlow()

    fun updatePreferences(update: DashboardPreferences.() -> DashboardPreferences) {
        val newPrefs = _dashboardPrefs.value.update()
        _dashboardPrefs.value = newPrefs
        persistDashboardPreferences(newPrefs)
    }

    fun resetDashboardPreferencesToDefault() {
        val defaults = DashboardPreferences.defaultPreferences()
        _dashboardPrefs.value = defaults
        persistDashboardPreferences(defaults)
        showMessage("Dashboard layout reset to default")
    }

    // Appearance Layout Settings (5, 6, or 7 Bottom Tabs)
    private val appearanceLayoutPrefs = AppearanceLayoutPreferences(application)
    private val _appearanceLayoutConfig = MutableStateFlow(appearanceLayoutPrefs.load())
    val appearanceLayoutConfig: StateFlow<AppearanceLayoutConfig> = _appearanceLayoutConfig.asStateFlow()

    fun setBottomTabCount(count: Int) {
        val updated = AppearanceLayoutConfig(bottomTabCount = count.coerceIn(5, 7))
        _appearanceLayoutConfig.value = updated
        appearanceLayoutPrefs.save(updated)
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

    // Data Entry Settings & Group Recording Configuration
    private val _dataEntryConfig = MutableStateFlow(DataEntryPreferences.load(application))
    val dataEntryConfig: StateFlow<DataEntryConfig> = _dataEntryConfig.asStateFlow()

    // Quick Entry & Widget Selection/Order Settings (Settings -> Data Entry Settings -> Quick Entry)
    private val _quickEntryConfig = MutableStateFlow(QuickEntryPreferences.load(application))
    val quickEntryConfig: StateFlow<QuickEntryConfig> = _quickEntryConfig.asStateFlow()

    // Unified Analytics Time Period shared across Evaluator, Category/Sub-category, Account Detail & Stats
    private val _analyticsPeriodState = MutableStateFlow(AnalyticsPeriodState())
    val analyticsPeriodState: StateFlow<AnalyticsPeriodState> = _analyticsPeriodState.asStateFlow()

    fun updateAnalyticsPeriodState(transform: AnalyticsPeriodState.() -> AnalyticsPeriodState) {
        _analyticsPeriodState.value = _analyticsPeriodState.value.transform()
    }

    fun setAnalyticsPeriodKind(kind: AnalyticsPeriodKind) {
        _analyticsPeriodState.value = _analyticsPeriodState.value.copy(
            kind = kind,
            anchorMillis = if (kind == AnalyticsPeriodKind.MONTH || kind == AnalyticsPeriodKind.DAY || kind == AnalyticsPeriodKind.WEEK || kind == AnalyticsPeriodKind.LAST_3_MONTHS) {
                System.currentTimeMillis()
            } else {
                _analyticsPeriodState.value.anchorMillis
            }
        )
    }

    fun stepAnalyticsPeriod(delta: Int) {
        _analyticsPeriodState.value = _analyticsPeriodState.value.step(delta)
    }

    fun setAnalyticsCustomRange(startMillis: Long, endMillis: Long) {
        _analyticsPeriodState.value = _analyticsPeriodState.value.copy(
            kind = AnalyticsPeriodKind.CUSTOM,
            customStartMillis = minOf(startMillis, endMillis),
            customEndMillis = maxOf(startMillis, endMillis)
        )
    }

    fun openAnalyticsForExactMonth(year: Int, monthZeroBased: Int) {
        _analyticsPeriodState.value = AnalyticsPeriodState.forExactMonth(year, monthZeroBased, _analyticsPeriodState.value)
    }

    fun openAnalyticsForExactYear(year: Int) {
        _analyticsPeriodState.value = AnalyticsPeriodState.forExactYear(year, _analyticsPeriodState.value)
    }

    fun openAnalyticsForExactDay(dayMillis: Long) {
        _analyticsPeriodState.value = AnalyticsPeriodState.forExactDay(dayMillis, _analyticsPeriodState.value)
    }

    fun updateQuickEntryConfig(transform: QuickEntryConfig.() -> QuickEntryConfig) {
        val updated = _quickEntryConfig.value.transform()
        _quickEntryConfig.value = updated
        QuickEntryPreferences.save(getApplication(), updated)
        scheduleWidgetBroadcast(debounceMs = 100L)
    }

    fun resetQuickEntryConfig() {
        val fresh = QuickEntryPreferences.reset(getApplication())
        _quickEntryConfig.value = fresh
        scheduleWidgetBroadcast(debounceMs = 100L)
        showMessage("Quick Entry settings reset to defaults")
    }

    fun selectAllQuickEntryItems() {
        val updated = QuickEntryFilterEngine.selectAll(
            accounts = accounts.value,
            expenseCategories = expenseCatalogCategories.value,
            incomeCategories = incomeCatalogCategories.value,
            current = _quickEntryConfig.value
        )
        _quickEntryConfig.value = updated
        QuickEntryPreferences.save(getApplication(), updated)
        scheduleWidgetBroadcast(debounceMs = 100L)
        showMessage("All accounts and categories selected for Quick Entry")
    }

    private val _undoBannerEvent = MutableStateFlow<UndoBannerEvent?>(null)
    val undoBannerEvent: StateFlow<UndoBannerEvent?> = _undoBannerEvent.asStateFlow()

    fun clearUndoBanner() {
        _undoBannerEvent.value = null
    }

    fun updateDataEntryConfig(transform: DataEntryConfig.() -> DataEntryConfig) {
        val updated = _dataEntryConfig.value.transform()
        _dataEntryConfig.value = updated
        DataEntryPreferences.save(getApplication(), updated)
    }

    fun resetQuickAmounts() {
        updateDataEntryConfig { copy(quickAmounts = DataEntryConfig.DEFAULT_QUICK_AMOUNTS) }
        showMessage("Quick amounts reset to defaults")
    }

    fun clearSuggestionHistory() {
        updateDataEntryConfig { copy(suggestionHistoryClearedAtMillis = System.currentTimeMillis()) }
        showMessage("Suggestion history cleared")
    }

    fun saveLastUsedEntryDefaults(accountId: Long?, category: String, subcategory: String) {
        updateDataEntryConfig {
            copy(
                lastUsedAccountId = accountId?.takeIf { it > 0L } ?: lastUsedAccountId,
                lastUsedCategory = category.ifBlank { lastUsedCategory },
                lastUsedSubcategory = subcategory
            )
        }
    }

    private var widgetUpdateJob: Job? = null

    private fun scheduleWidgetBroadcast(debounceMs: Long = 0L) {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = launchSafe(Dispatchers.Default) {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            try {
                QuickEntryWidgetProvider.updateAllWidgets(getApplication())
            } catch (_: Exception) {}
        }
    }

    fun updateWidgetConfig(transform: WidgetConfig.() -> WidgetConfig) {
        updateWidgetConfig(debounceBroadcastMs = 0L, transform = transform)
    }

    private fun updateWidgetConfig(
        debounceBroadcastMs: Long,
        transform: WidgetConfig.() -> WidgetConfig
    ) {
        val current = _widgetConfig.value
        val updated = current.transform()
        _widgetConfig.value = updated
        widgetPrefs.saveConfig(updated)
        scheduleWidgetBroadcast(debounceMs = debounceBroadcastMs)
    }

    fun setWidgetTransparency(percent: Int) {
        updateWidgetConfig(debounceBroadcastMs = 200L) {
            copy(transparencyPercent = percent.coerceIn(20, 100))
        }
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
                currentBalance = acc.currentBalance,
                sourceId = acc.sourceId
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
                    notes = tx.notes,
                    groupId = tx.groupId,
                    category = tx.category,
                    subcategory = tx.subcategory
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
                notes = r.note,
                category = r.category,
                subcategory = r.subcategory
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
            receivedAtMillis = System.currentTimeMillis(),
            tariffSchedules = _tariffSchedules.value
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
            receivedAtMillis = receivedAtMillis,
            tariffSchedules = _tariffSchedules.value
        )
    }

    fun ingestAutoDetectedTransaction(result: SmsDetectionResult, rawSms: String) {
        if (!result.isMatched || result.action == SmsParseAction.IGNORE) {
            showMessage("SMS ignored: ${result.reason}")
            return
        }
        launchSafe(Dispatchers.IO) {
            try {
                val accs = accounts.value.ifEmpty { repository.getAllAccountsList() }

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
                            str(
                                R.string.label_transfer_title,
                                accs.find { it.id == mergedFrom }?.name ?: str(R.string.label_account),
                                accs.find { it.id == mergedTo }?.name ?: str(R.string.label_account)
                            )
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
                        return@launchSafe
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

                val txTypeUpper = result.type.uppercase(Locale.ROOT)
                val shouldSplitFee = convertedFee > 0.0 && finalFrom != null &&
                    (txTypeUpper == "TRANSFER" || txTypeUpper == "EXPENSE")

                val tx = TransactionEntity(
                    title = result.cleanTitle.ifBlank { result.counterpartyName.ifBlank { result.senderAddress } },
                    amount = convertedAmt,
                    currency = finalCurr,
                    type = txTypeUpper,
                    category = result.category.ifBlank { "Others" },
                    subcategory = result.subcategory.ifBlank { if (result.counterpartyName.isNotBlank()) result.counterpartyName else "SMS Feed" },
                    dateMillis = result.dateMillis,
                    notes = notes,
                    rawSharedText = rawSms,
                    isAutoParsed = true,
                    fromAccountId = finalFrom,
                    toAccountId = finalTo,
                    transferRateOrFee = if (shouldSplitFee) 0.0 else convertedFee,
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

                val insertedId = repository.insertTransaction(tx)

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

                val splitFinalFrom = if (shouldSplitFee) finalFrom else null
                if (splitFinalFrom != null) {
                    val fromName = accs.find { it.id == splitFinalFrom }?.name.orEmpty()
                    val toName = finalTo?.let { id -> accs.find { it.id == id }?.name }
                    repository.ensureTransactionFeeCategory(TransactionFeeHelper.feeSubcategoryForAccount(fromName))
                    repository.insertTransaction(
                        TransactionFeeHelper.createLinkedFeeExpense(
                            parentId = insertedId,
                            parentTitle = tx.title,
                            parentType = tx.type,
                            feeAmount = convertedFee,
                            currency = finalCurr,
                            fromAccountId = splitFinalFrom,
                            fromAccountName = fromName,
                            toAccountName = toName,
                            dateMillis = tx.dateMillis,
                            isAutoParsed = true
                        )
                    )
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
        launchSafe(Dispatchers.IO) {
            try {
                val existing = repository.getTransactionById(transactionId) ?: return@launchSafe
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
        launchSafe(Dispatchers.IO) {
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

    // Accounts & Categories Unified Catalog Manager
    val catalogPrefsStore = CatalogPreferencesStore(application)
    val samplePlanStore = SamplePlanStore(application)
    val accountsCategoriesManager = AccountsCategoriesManager(application, database, catalogPrefsStore)
    val starterSetupManager = StarterSetupManager(application, database, samplePlanStore, catalogPrefsStore)
    private val _catalogVersion = MutableStateFlow(0L)
    val catalogVersion: StateFlow<Long> = _catalogVersion.asStateFlow()

    private val _starterSampleState = MutableStateFlow(samplePlanStore.loadState())
    val starterSampleState: StateFlow<StarterSampleState> = _starterSampleState.asStateFlow()

    private val _forceShowTour = MutableStateFlow(false)
    val forceShowTour: StateFlow<Boolean> = _forceShowTour.asStateFlow()

    fun refreshStarterSampleState() {
        _starterSampleState.value = samplePlanStore.loadState()
    }

    fun completeFirstTimeTour() {
        _starterSampleState.value = samplePlanStore.markTourCompleted(true)
        _forceShowTour.value = false
    }

    fun replayFirstTimeTour() {
        _forceShowTour.value = true
    }

    fun removeAllStarterSamples() {
        _starterSampleState.value = samplePlanStore.removeAllSamples()
        showMessageRes(R.string.vm_sample_removed_all)
    }

    fun useSampleBudget(sample: SamplePlanCatalog.SampleBudget, reviewedAmount: Double = sample.amountTzs) {
        launchSafe(Dispatchers.IO) {
            starterSetupManager.convertSampleBudgetToReal(sample, reviewedAmount)
            withContext(Dispatchers.Main) {
                _starterSampleState.value = samplePlanStore.loadState()
                showMessageRes(R.string.vm_sample_added_budget, sample.titleFor(currentLanguage.value))
            }
        }
    }

    fun useSampleGoal(
        sample: SamplePlanCatalog.SampleGoal,
        reviewedTargetAmount: Double = sample.targetAmountTzs,
        reviewedTargetDateMillis: Long? = null
    ) {
        launchSafe(Dispatchers.IO) {
            starterSetupManager.convertSampleGoalToReal(
                sample = sample,
                language = currentLanguage.value,
                reviewedTargetAmount = reviewedTargetAmount,
                reviewedTargetDateMillis = reviewedTargetDateMillis
            )
            withContext(Dispatchers.Main) {
                _starterSampleState.value = samplePlanStore.loadState()
                showMessageRes(R.string.vm_sample_added_goal, sample.titleFor(currentLanguage.value))
            }
        }
    }

    fun useSampleMilestone(
        sample: SamplePlanCatalog.SampleMilestone,
        reviewedTargetAmount: Double = sample.targetAmountTzs
    ) {
        launchSafe(Dispatchers.IO) {
            starterSetupManager.convertSampleMilestoneToReal(sample, currentLanguage.value, reviewedTargetAmount)
            withContext(Dispatchers.Main) {
                _starterSampleState.value = samplePlanStore.loadState()
                showMessageRes(R.string.vm_sample_added_milestone, sample.titleFor(currentLanguage.value))
            }
        }
    }

    fun useSampleHabit(sample: SamplePlanCatalog.SampleHabit) {
        launchSafe(Dispatchers.IO) {
            starterSetupManager.convertSampleHabitToReal(sample, currentLanguage.value)
            withContext(Dispatchers.Main) {
                _starterSampleState.value = samplePlanStore.loadState()
                showMessageRes(R.string.vm_sample_added_habit, sample.titleFor(currentLanguage.value))
            }
        }
    }

    fun useSampleReminder(
        sample: SamplePlanCatalog.SampleReminder,
        reviewedAmount: Double? = sample.amountTzs,
        reviewedDueDateMillis: Long? = null
    ) {
        launchSafe(Dispatchers.IO) {
            starterSetupManager.convertSampleReminderToReal(
                sample = sample,
                language = currentLanguage.value,
                reviewedAmount = reviewedAmount,
                reviewedDueDateMillis = reviewedDueDateMillis
            )
            withContext(Dispatchers.Main) {
                _starterSampleState.value = samplePlanStore.loadState()
                showMessageRes(R.string.vm_sample_added_reminder, sample.titleFor(currentLanguage.value))
            }
        }
    }

    private fun bumpCatalogVersion() {
        _catalogVersion.value = _catalogVersion.value + 1L
    }

    fun updateAccountOrder(newIds: List<Long>) {
        _accountOrderIds.value = newIds
        accountOrderPrefs.edit().putString("account_order_ids", newIds.joinToString(",")).apply()
        val idToName = accounts.value.associate { it.id to it.name }
        val orderedNames = newIds.mapNotNull { idToName[it] }
        catalogPrefsStore.setAccountOrder(newIds, orderedNames)
        bumpCatalogVersion()
    }

    fun reorderAccounts(orderedAccounts: List<AccountEntity>) {
        val ids = orderedAccounts.map { it.id }
        val names = orderedAccounts.map { it.name }
        _accountOrderIds.value = ids
        accountOrderPrefs.edit().putString("account_order_ids", ids.joinToString(",")).apply()
        catalogPrefsStore.setAccountOrder(ids, names)
        bumpCatalogVersion()
    }

    fun updateAccountGroupOrder(newGroups: List<String>) {
        _accountGroupOrder.value = newGroups
        accountOrderPrefs.edit().putString("account_group_order", newGroups.joinToString(",")).apply()
    }

    // Account Sorting Mode (My order, Name A to Z, Most used, Last used, Highest balance)
    private val _accountSortMode = MutableStateFlow(catalogPrefsStore.getAccountSortMode())
    val accountSortMode: StateFlow<com.example.domain.catalog.AccountSortMode> = _accountSortMode.asStateFlow()

    fun setAccountSortMode(mode: com.example.domain.catalog.AccountSortMode) {
        catalogPrefsStore.setAccountSortMode(mode)
        _accountSortMode.value = mode
        bumpCatalogVersion()
        scheduleWidgetBroadcast(debounceMs = 100L)
        showMessage("Accounts sorted by: ${mode.label}")
    }

    // Accounts Management ordered by chosen AccountSortMode (manual order is always preserved)
    val accounts: StateFlow<List<AccountEntity>> = combine(
        repository.allAccounts,
        _accountOrderIds,
        transactions,
        baseCurrency,
        _catalogVersion
    ) { rawAccounts, orderIds, txs, cur, _ ->
        val state = catalogPrefsStore.loadState()
        val effectiveIds = orderIds.ifEmpty { state.accountOrderIds }
        accountsCategoriesManager.orderAccounts(
            rawAccounts = rawAccounts,
            orderIds = effectiveIds,
            orderNames = state.accountOrderNames,
            sortMode = state.accountSortMode,
            transactions = txs,
            baseCurrency = cur
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleAccounts: StateFlow<List<AccountEntity>> = accounts.map { list ->
        list.filter { !it.isHidden }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickEntryAccounts: StateFlow<List<AccountEntity>> = combine(
        accounts,
        _quickEntryConfig
    ) { sortedAccounts, qeCfg ->
        QuickEntryFilterEngine.resolveQuickEntryAccounts(sortedAccounts, qeCfg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Custom Categories
    val customCategories: StateFlow<List<CustomCategoryEntity>> = repository.allCustomCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Unified Expense & Income Category Catalogs (respecting order, visuals, hidden flags, language & entry counts)
    val expenseCatalogCategories: StateFlow<List<CatalogCategoryItem>> = combine(
        customCategories,
        transactions,
        _catalogVersion,
        currentLanguage
    ) { customCats, txs, _, lang ->
        accountsCategoriesManager.buildCategoriesList(
            type = "EXPENSE",
            customCategories = customCats,
            transactions = txs,
            includeHidden = true,
            language = lang
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incomeCatalogCategories: StateFlow<List<CatalogCategoryItem>> = combine(
        customCategories,
        transactions,
        _catalogVersion,
        currentLanguage
    ) { customCats, txs, _, lang ->
        accountsCategoriesManager.buildCategoriesList(
            type = "INCOME",
            customCategories = customCats,
            transactions = txs,
            includeHidden = true,
            language = lang
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleExpenseCatalogCategories: StateFlow<List<CatalogCategoryItem>> = expenseCatalogCategories.map { list ->
        list.filter { !it.isHidden }.map { cat ->
            cat.copy(subcategories = cat.subcategories.filter { !it.isHidden })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleIncomeCatalogCategories: StateFlow<List<CatalogCategoryItem>> = incomeCatalogCategories.map { list ->
        list.filter { !it.isHidden }.map { cat ->
            cat.copy(subcategories = cat.subcategories.filter { !it.isHidden })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickEntryExpenseCategories: StateFlow<List<CatalogCategoryItem>> = combine(
        expenseCatalogCategories,
        _quickEntryConfig
    ) { cats, qeCfg ->
        QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", cats, qeCfg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickEntryIncomeCategories: StateFlow<List<CatalogCategoryItem>> = combine(
        incomeCatalogCategories,
        _quickEntryConfig
    ) { cats, qeCfg ->
        QuickEntryFilterEngine.resolveQuickEntryCategories("INCOME", cats, qeCfg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Intelligent Financial Import History & Profiles
    val importBatches: StateFlow<List<ImportBatchEntity>> = repository.allImportBatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val importPreferencesStore = com.example.domain.importer.ImportPreferencesStore(application)
    private val _importMappingProfiles = MutableStateFlow(importPreferencesStore.loadProfiles())
    val importMappingProfiles: StateFlow<List<com.example.domain.importer.ImportMappingProfile>> = _importMappingProfiles.asStateFlow()

    // =========================================================================
    // INTERACTIVE AI ADVISORY CHAT & ROUTINE STATE
    // =========================================================================
    private val advisoryPrefsStore = com.example.domain.advisory.AdvisoryPreferencesStore(application)
    private val geminiAdvisoryService = com.example.domain.advisory.GeminiAdvisoryService(application)

    private val _advisorySettings = MutableStateFlow(advisoryPrefsStore.loadSettings())
    val advisorySettings: StateFlow<com.example.domain.advisory.AdvisoryConsentAndSettings> = _advisorySettings.asStateFlow()

    private val _advisorySelectedPeriod = MutableStateFlow(com.example.domain.advisory.AdvisoryPeriod.THIS_MONTH)
    val advisorySelectedPeriod: StateFlow<com.example.domain.advisory.AdvisoryPeriod> = _advisorySelectedPeriod.asStateFlow()

    private val _advisoryConversations = MutableStateFlow(
        advisoryPrefsStore.loadConversations().ifEmpty {
            listOf(com.example.domain.advisory.AdvisoryConversation())
        }
    )
    val advisoryConversations: StateFlow<List<com.example.domain.advisory.AdvisoryConversation>> = _advisoryConversations.asStateFlow()

    private val _activeAdvisoryConversationId = MutableStateFlow(_advisoryConversations.value.first().id)
    val activeAdvisoryConversationId: StateFlow<String> = _activeAdvisoryConversationId.asStateFlow()

    private val _isAdvisoryGenerating = MutableStateFlow(false)
    val isAdvisoryGenerating: StateFlow<Boolean> = _isAdvisoryGenerating.asStateFlow()

    private val _activeRoutineSession = MutableStateFlow<com.example.domain.advisory.RoutineCheckInSession?>(null)
    val activeRoutineSession: StateFlow<com.example.domain.advisory.RoutineCheckInSession?> = _activeRoutineSession.asStateFlow()

    private var advisoryChatJob: Job? = null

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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.Default) {
            repository.allTransactions
                .map { txs ->
                    txs.filter {
                        it.type.equals("INCOME", ignoreCase = true) &&
                            !StarterCatalog.isNonEarningsIncome(it)
                    }.sumOf { CurrencyService.convert(it.amount, it.currency, CurrencyService.baseCurrency.value) }
                }
                .flowOn(Dispatchers.Default)
                .collect { accumulatedInc ->
                    if (!_isUserCustomEvaluatorIncome.value && accumulatedInc > 0) {
                        _allocationPlan.value = _allocationPlan.value.copy(totalIncome = accumulatedInc)
                    }
                }
        }
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            if (!syncPrefs.getBoolean("v17_null_account_backfill_done", false)) {
                try {
                    val rawAccs = repository.getAllAccountsList()
                    if (rawAccs.isNotEmpty()) {
                        val rawTxs = repository.getAllTransactionsList()
                        val primaryAcc = rawAccs.first()
                        val toUpdate = rawTxs.filter { it.fromAccountId == null && it.toAccountId == null }
                        if (toUpdate.isNotEmpty()) {
                            database.withTransaction {
                                toUpdate.forEach { tx ->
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
                        syncPrefs.edit().putBoolean("v17_null_account_backfill_done", true).apply()
                    }
                } catch (e: Exception) {
                    Log.e("FinanceViewModel", "Null-account backfill failed", e)
                }
            }
        }
        launchSafe(Dispatchers.IO) {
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

    suspend fun exportSettingsJsonContentIo(): String = withContext(Dispatchers.IO) {
        exportSettingsJsonContent()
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
        root.put("dashboardPreferences", prefs.toJson())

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
                put("estimateFeesFromTariffs", smsPrefs.estimateFeesFromTariffs)
                val ecObj = org.json.JSONObject()
                smsPrefs.expenseClassifications.forEach { (k, v) ->
                    ecObj.put(k, org.json.JSONObject().apply {
                        put("category", v.category)
                        put("subcategory", v.subcategory)
                    })
                }
                put("expenseClassifications", ecObj)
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
            root.put("catalogPreferences", catalogPrefsStore.exportJson())
        } catch (_: Exception) {}

        try {
            root.put("starterSampleState", samplePlanStore.exportJson())
        } catch (_: Exception) {}

        try {
            val customWords = DescriptionWordService.getCustomWords(getApplication())
            val wordsJson = org.json.JSONObject()
            customWords.forEach { (cat, words) ->
                wordsJson.put(cat, org.json.JSONArray(words))
            }
            root.put("customDescriptionWords", wordsJson)
        } catch (_: Exception) {}

        try {
            root.put("dataEntryConfig", _dataEntryConfig.value.toJson())
        } catch (_: Exception) {}

        try {
            root.put("quickEntryConfig", _quickEntryConfig.value.toJson())
        } catch (_: Exception) {}

        try {
            root.put("appearanceLayoutConfig", _appearanceLayoutConfig.value.toJson())
        } catch (_: Exception) {}

        try {
            root.put("tariffFeeSettings", _tariffFeeSettings.value.toJson())
            root.put("tariffSchedules", tariffPrefs.exportSchedulesJson())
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
                updatePreferences { DashboardPreferences.fromJson(p, fallback = this) }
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
                    val restoredClassifications = linkedMapOf<String, SmsExpenseClassification>()
                    s.optJSONObject("expenseClassifications")?.let { ecObj ->
                        val keys = ecObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val item = ecObj.optJSONObject(k) ?: continue
                            val c = item.optString("category", "").trim()
                            val sub = item.optString("subcategory", "").trim()
                            if (k.isNotBlank() && c.isNotBlank()) {
                                restoredClassifications[k] = SmsExpenseClassification(c, sub)
                            }
                        }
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
                            notifyOnDetection = s.optBoolean("notify", notifyOnDetection),
                            estimateFeesFromTariffs = s.optBoolean("estimateFeesFromTariffs", estimateFeesFromTariffs),
                            expenseClassifications = if (s.has("expenseClassifications")) restoredClassifications else expenseClassifications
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
            if (root.has("catalogPreferences")) {
                try {
                    val cp = root.getJSONObject("catalogPreferences")
                    val restoredCatalog = catalogPrefsStore.importJson(cp)
                    if (restoredCatalog.accountOrderIds.isNotEmpty()) {
                        _accountOrderIds.value = restoredCatalog.accountOrderIds
                        accountOrderPrefs.edit()
                            .putString("account_order_ids", restoredCatalog.accountOrderIds.joinToString(","))
                            .apply()
                    }
                    bumpCatalogVersion()
                } catch (_: Exception) {}
            }
            if (root.has("starterSampleState")) {
                try {
                    _starterSampleState.value = samplePlanStore.importJson(root.getJSONObject("starterSampleState"))
                } catch (_: Exception) {}
            } else {
                // Restored legacy backup: never re-enable first-time tour or sample items over restored data
                _starterSampleState.value = samplePlanStore.removeAllSamples()
                samplePlanStore.markTourCompleted(true)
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
            if (root.has("dataEntryConfig")) {
                try {
                    val de = root.getJSONObject("dataEntryConfig")
                    val restored = DataEntryPreferences.importJson(getApplication(), de)
                    _dataEntryConfig.value = restored
                } catch (_: Exception) {}
            }
            if (root.has("quickEntryConfig")) {
                try {
                    val qe = root.getJSONObject("quickEntryConfig")
                    val restored = QuickEntryPreferences.importJson(getApplication(), qe)
                    _quickEntryConfig.value = restored
                } catch (_: Exception) {}
            }
            _accountSortMode.value = catalogPrefsStore.getAccountSortMode()
            if (root.has("appearanceLayoutConfig")) {
                try {
                    val al = root.getJSONObject("appearanceLayoutConfig")
                    val restored = AppearanceLayoutConfig.fromJson(al)
                    _appearanceLayoutConfig.value = restored
                    appearanceLayoutPrefs.save(restored)
                } catch (_: Exception) {}
            }
            if (root.has("tariffFeeSettings")) {
                try {
                    val tf = root.getJSONObject("tariffFeeSettings")
                    val restored = TariffFeeSettings.fromJson(tf)
                    _tariffFeeSettings.value = restored
                    tariffPrefs.saveFeeSettings(restored)
                } catch (_: Exception) {}
            }
            if (root.has("tariffSchedules")) {
                try {
                    val arr = root.getJSONArray("tariffSchedules")
                    tariffPrefs.importSchedulesJson(arr)
                    _tariffSchedules.value = tariffPrefs.loadSchedules()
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
        launchSafe(Dispatchers.IO) {
            _isDriveSyncing.value = true
            try {
                val currentCfg = _googleDriveConfig.value
                val targetEmail = customEmail?.trim() ?: currentCfg.email.trim()
                val targetFreq = customFrequency ?: currentCfg.frequency
                val targetFolder = customFolder?.trim()?.ifBlank { currentCfg.folderName } ?: currentCfg.folderName

                val dataJson = exportDatabaseJsonContent()
                val settingsJson = exportSettingsJsonContentIo()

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
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(result)
                }
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val fail = GoogleDriveBackupResult(
                    success = false,
                    message = e.localizedMessage ?: "Unexpected error during Google Drive backup"
                )
                if (!isSilent) showMessage(fail.message)
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(fail)
                }
            }
        }
    }

    fun restoreFromGoogleDriveLatest(onComplete: (Boolean, String) -> Unit) {
        launchSafe(Dispatchers.IO) {
            _isDriveSyncing.value = true
            try {
                val envelope = googleDriveBackupService.getLatestBackupEnvelope()
                if (envelope == null) {
                    _isDriveSyncing.value = false
                    val msg = "No Google Drive backup file found in cloud storage."
                    showMessage(msg)
                    withContext(Dispatchers.Main) { onComplete(false, msg) }
                    return@launchSafe
                }
                val (dataJson, settingsJson) = envelope
                val count = repository.importFullDatabaseJson(dataJson)
                withContext(Dispatchers.Main) {
                    restoreSettingsFromJson(settingsJson)
                }
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Restored $count records and application settings from Google Drive backup!"
                showMessage(msg)
                withContext(Dispatchers.Main) { onComplete(true, msg) }
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore from Google Drive: ${e.localizedMessage}"
                showMessage(errMsg)
                withContext(Dispatchers.Main) { onComplete(false, errMsg) }
            }
        }
    }

    fun restoreFromEmailBackup(email: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        launchSafe(Dispatchers.IO) {
            _isDriveSyncing.value = true
            try {
                val envelope = googleDriveBackupService.getBackupEnvelopeForEmail(email)
                if (envelope == null) {
                    _isDriveSyncing.value = false
                    val msg = "No cloud backup found for $email."
                    showMessage(msg)
                    withContext(Dispatchers.Main) { onComplete(false, msg) }
                    return@launchSafe
                }
                val (dataJson, settingsJson) = envelope
                val count = repository.importFullDatabaseJson(dataJson)
                withContext(Dispatchers.Main) {
                    restoreSettingsFromJson(settingsJson)
                }
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig().copy(email = email)
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _previouslyUsedEmails.value = googleDriveBackupService.getPreviouslyUsedEmails()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Successfully restored $count financial records and all application settings for $email!"
                showMessage(msg)
                withContext(Dispatchers.Main) { onComplete(true, msg) }
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore backup for $email: ${e.localizedMessage}"
                showMessage(errMsg)
                withContext(Dispatchers.Main) { onComplete(false, errMsg) }
            }
        }
    }

    fun restoreFromSpecificDriveFile(file: File, onComplete: (Boolean, String) -> Unit) {
        launchSafe(Dispatchers.IO) {
            _isDriveSyncing.value = true
            try {
                val content = file.readText()
                val envelope = org.json.JSONObject(content)
                val dataJson = envelope.getJSONObject("data").toString()
                val settingsJson = envelope.optJSONObject("settings")?.toString() ?: "{}"
                val count = repository.importFullDatabaseJson(dataJson)
                withContext(Dispatchers.Main) {
                    restoreSettingsFromJson(settingsJson)
                }
                updateLastBackupTimestamp(System.currentTimeMillis())
                _googleDriveConfig.value = googleDriveBackupService.loadConfig()
                _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
                _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
                _isDriveSyncing.value = false
                refreshAiReport()
                val msg = "Restored $count records & settings from ${file.name}!"
                showMessage(msg)
                withContext(Dispatchers.Main) { onComplete(true, msg) }
            } catch (e: Exception) {
                _isDriveSyncing.value = false
                val errMsg = "Failed to restore: ${e.localizedMessage}"
                showMessage(errMsg)
                withContext(Dispatchers.Main) { onComplete(false, errMsg) }
            }
        }
    }

    fun deleteDriveBackupFile(file: File) {
        try {
            googleDriveBackupService.deleteBackupFile(file)
            _driveBackupHistory.value = googleDriveBackupService.getBackupFiles()
            _detailedBackupHistory.value = googleDriveBackupService.getDetailedBackupHistory()
            showMessageRes(R.string.backup_deleted_toast)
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
        launchSafe(Dispatchers.IO) {
            val dest = destination ?: unifiedBackupManager.config.value.preferredDestination
            val dataJson = exportDatabaseJsonContent()
            val settingsJson = exportSettingsJsonContentIo()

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
            withContext(Dispatchers.Main) {
                onComplete?.invoke(result)
            }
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
        launchSafe(Dispatchers.IO) {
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
                    return@launchSafe
                }

                // 2. Generate automatic safety backup before modifying current database
                try {
                    val curData = exportDatabaseJsonContent()
                    val curSettings = exportSettingsJsonContentIo()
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
        launchSafe(Dispatchers.IO) {
            val content = unifiedBackupManager.getBackupContent(item, passphrase)
            if (content.isNullOrBlank()) {
                val err = unifiedBackupManager.cloudSyncError.value
                    ?: "Could not download or decrypt backup '${item.fileName}'. Verify sign-in and passphrase."
                withContext(Dispatchers.Main) {
                    showMessage(err)
                    onComplete(false, err)
                }
                return@launchSafe
            }
            restoreFromUnifiedBackup(content, replaceMode, passphrase, onComplete)
        }
    }

    fun triggerLocalBackup(isAuto: Boolean = false, onComplete: ((Boolean) -> Unit)? = null) {
        launchSafe(Dispatchers.IO) {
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
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(false)
                }
            }
        }
    }

    suspend fun exportDatabaseJsonContent(): String {
        return withContext(Dispatchers.IO) {
            repository.exportFullDatabaseFromDb()
        }
    }

    fun restoreDatabaseFromJson(jsonString: String, onComplete: (Boolean, String) -> Unit) {
        launchSafe(Dispatchers.IO) {
            try {
                val count = repository.importFullDatabaseJson(jsonString)
                updateLastBackupTimestamp(System.currentTimeMillis())
                showMessage("Database restored successfully ($count entries recovered)!")
                refreshAiReport()
                withContext(Dispatchers.Main) {
                    onComplete(true, "Restored $count entries from backup.")
                }
            } catch (e: Exception) {
                Log.e("FinanceViewModel", "Database restore error", e)
                showMessage("Restore error: ${e.localizedMessage}")
                withContext(Dispatchers.Main) {
                    onComplete(false, e.localizedMessage ?: "Invalid backup file")
                }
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
        launchSafe(Dispatchers.IO) {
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
        aiReportJob = launchSafe(Dispatchers.Default) {
            delay(600L)
            _isGeneratingReport.value = true
            try {
                val report = AiAdvisoryEngine.generateComprehensiveReport(
                    transactions = transactions.value,
                    budgets = budgets.value,
                    goals = goals.value,
                    habits = habits.value,
                    baseCurrency = baseCurrency.value
                )
                _aiReport.value = report
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FinanceViewModel", "Failed to generate AI report", e)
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

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        LanguageService.getLocalizedString(getApplication(), resId, *args)

    fun showMessage(msg: String) {
        _userMessage.value = msg
    }

    fun showMessageRes(@StringRes resId: Int, vararg args: Any) {
        _userMessage.value = str(resId, *args)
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

    private suspend fun resolveDefaultAccountId(): Long? {
        return accounts.value.firstOrNull()?.id ?: repository.getAllAccountsList().firstOrNull()?.id
    }

    private suspend fun resolveAccount(accountId: Long): AccountEntity? {
        return repository.getAccountById(accountId) ?: accounts.value.find { it.id == accountId }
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
        recordComprehensiveTransaction(
            title = title,
            amount = amount,
            currency = currency,
            type = type,
            category = category,
            subcategory = subcategory,
            notes = notes,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            transferRateOrFee = transferRateOrFee,
            rawSharedText = rawSharedText,
            isAutoParsed = isAutoParsed
        )
    }

    fun updateTransaction(transaction: TransactionEntity, feeUpdate: Double? = null) {
        launchSafe(Dispatchers.IO) {
            val deltas = repository.updateTransactionWithFeeAtomically(transaction, feeUpdate)
            deltas.forEach { d ->
                syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, transaction.dateMillis)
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
        launchSafe(Dispatchers.IO) {
            // 1. Process Accounts: auto-create missing accounts
            val existingAccounts = accounts.value.ifEmpty { repository.getAllAccountsList() }.toMutableList()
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
            val existingCustom = customCategories.value.ifEmpty {
                repository.allCustomCategories.firstOrNull().orEmpty()
            }.toMutableList()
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
            withContext(Dispatchers.Main) {
                onComplete(importedCount, newAccountsCount, newCategoriesCount, newSubsCount)
            }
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
        launchSafe(Dispatchers.IO) {
            val result = repository.deleteTransactionWithFeeAtomically(transaction)
            result.balanceDeltas.forEach { d ->
                syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, transaction.dateMillis)
            }
            _undoBannerEvent.value = UndoBannerEvent(
                message = if (result.deletedFee != null) {
                    "Transaction & linked fee deleted"
                } else {
                    "Transaction deleted"
                },
                actionLabel = str(R.string.action_undo),
                onUndo = {
                    launchSafe(Dispatchers.IO) {
                        val restoreDeltas = repository.restoreTransactionWithFeeAtomically(
                            parent = result.deletedParent,
                            linkedFee = result.deletedFee
                        )
                        restoreDeltas.forEach { d ->
                            syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, result.deletedParent.dateMillis)
                        }
                        showMessage("Transaction restored")
                        refreshAiReport()
                    }
                }
            )
            refreshAiReport()
        }
    }

    /**
     * Records a Group Recording expense batch as individual, independent TransactionEntity
     * rows inside a single database transaction. Deducts each amount once from [fromAccountId],
     * sets a hidden [groupId] used ONLY for Undo and SMS group-total duplicate detection,
     * and posts one Undo banner for the whole save.
     */
    fun recordGroupExpenses(
        items: List<GroupExpenseItem>,
        currency: String,
        category: String,
        subcategory: String,
        dateMillis: Long,
        notes: String,
        fromAccountId: Long?,
        receiptPath: String? = null,
        groupFeeAmount: Double = 0.0,
        onComplete: (groupId: String, count: Int, total: Double) -> Unit = { _, _, _ -> }
    ) {
        val validItems = items.filter { it.amount > 0.0 }
        if (validItems.isEmpty()) return

        launchSafe(Dispatchers.IO) {
            val resolvedFromAccountId = fromAccountId ?: resolveDefaultAccountId()
            val groupId = "grp_${java.util.UUID.randomUUID()}"
            val now = System.currentTimeMillis()
            val total = validItems.sumOf { it.amount }
            val resolvedCategory = category.ifBlank { "Other" }
            val entries = validItems.map { item ->
                val title = item.description.trim().ifBlank { resolvedCategory }
                TransactionEntity(
                    title = title,
                    amount = item.amount,
                    currency = currency,
                    type = "EXPENSE",
                    category = resolvedCategory,
                    subcategory = subcategory,
                    dateMillis = dateMillis,
                    notes = notes,
                    isAutoParsed = false,
                    fromAccountId = resolvedFromAccountId,
                    toAccountId = null,
                    accountId = resolvedFromAccountId,
                    transferRateOrFee = 0.0,
                    status = "COMPLETED",
                    createdAt = now,
                    updatedAt = now,
                    receiptPath = receiptPath?.ifBlank { null },
                    groupId = groupId
                )
            }
            val fromAccount = resolvedFromAccountId?.let { resolveAccount(it) }
            val groupFeeEntry = if (groupFeeAmount > 0.0 && resolvedFromAccountId != null && resolvedFromAccountId > 0L) {
                TransactionFeeHelper.createLinkedGroupFeeExpense(
                    groupId = groupId,
                    itemCount = entries.size,
                    feeAmount = groupFeeAmount,
                    currency = currency,
                    fromAccountId = resolvedFromAccountId,
                    fromAccountName = fromAccount?.name.orEmpty(),
                    dateMillis = dateMillis
                )
            } else null

            try {
                repository.recordGroupExpensesAtomically(entries, resolvedFromAccountId, groupFeeEntry)
                val totalDebit = total + (groupFeeEntry?.amount ?: 0.0)
                if (resolvedFromAccountId != null && resolvedFromAccountId > 0L) {
                    val delta = if (fromAccount != null && !currency.equals(fromAccount.currency, ignoreCase = true)) {
                        CurrencyService.convert(totalDebit, currency, fromAccount.currency)
                    } else totalDebit
                    syncAccountChangeToLinkedGoals(resolvedFromAccountId, -delta, "Group expenses ($resolvedCategory)")
                }
                saveLastUsedEntryDefaults(resolvedFromAccountId, resolvedCategory, subcategory)

                val formattedTotal = CurrencyService.format(total, currency)
                val feeNote = if (groupFeeEntry != null) {
                    " + ${CurrencyService.format(groupFeeEntry.amount, currency)} fee"
                } else ""
                _undoBannerEvent.value = UndoBannerEvent(
                    message = "Saved ${entries.size} entries · $formattedTotal$feeNote",
                    actionLabel = str(R.string.action_undo),
                    onUndo = { undoGroupExpenses(groupId) }
                )
                refreshAiReport()
                withContext(Dispatchers.Main) {
                    onComplete(groupId, entries.size, total)
                }
            } catch (e: Exception) {
                showMessage("Could not save group entries: ${e.message ?: "database error"}")
            }
        }
    }

    /**
     * Undoes every entry sharing [groupId] in one database transaction and restores
     * account balances. Cleans up any receipt photo only if no other row references it.
     */
    fun undoGroupExpenses(groupId: String, onDone: () -> Unit = {}) {
        launchSafe(Dispatchers.IO) {
            val removed = repository.undoGroupExpensesAtomically(groupId)
            if (removed.isEmpty()) {
                withContext(Dispatchers.Main) { onDone() }
                return@launchSafe
            }
            val refundByAccount = mutableMapOf<Long, Double>()
            removed.forEach { item ->
                val accId = item.fromAccountId ?: item.accountId
                if (accId != null && accId > 0L && item.type == "EXPENSE") {
                    refundByAccount[accId] = (refundByAccount[accId] ?: 0.0) + item.amount
                }
            }
            refundByAccount.forEach { (accId, refund) ->
                syncAccountChangeToLinkedGoals(accId, refund, "Undo group save")
            }
            val receiptPaths = removed.mapNotNull { it.receiptPath }.distinct()
            receiptPaths.forEach { path ->
                if (repository.countTransactionsWithReceipt(path) == 0) {
                    runCatching {
                        val file = File(path)
                        if (file.exists()) file.delete()
                    }
                }
            }
            showMessage("Undid ${removed.size} grouped entries and restored balance")
            refreshAiReport()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    /**
     * Splits an auto-detected expense into separate entries whose amounts sum to the
     * original detected amount. Linked fee entries remain separate and untouched.
     */
    fun splitDetectedExpense(
        original: TransactionEntity,
        splits: List<SplitExpenseItem>,
        onResult: (success: Boolean, message: String) -> Unit = { _, _ -> }
    ) {
        if (splits.size < 2) {
            onResult(false, "Add at least 2 split items")
            return
        }
        val valid = splits.filter { it.amount > 0.0 }
        if (valid.size != splits.size) {
            onResult(false, "Each split item needs a valid amount greater than 0")
            return
        }
        val sum = valid.sumOf { it.amount }
        if (kotlin.math.abs(sum - original.amount) > 0.01) {
            val expected = CurrencyService.format(original.amount, original.currency)
            val actual = CurrencyService.format(sum, original.currency)
            onResult(false, "Split total ($actual) must equal detected amount ($expected)")
            return
        }

        launchSafe(Dispatchers.IO) {
            val groupId = original.groupId?.takeIf { it.isNotBlank() } ?: "split_${java.util.UUID.randomUUID()}"
            val now = System.currentTimeMillis()
            val newEntries = valid.map { s ->
                val cat = s.category.ifBlank { original.category.ifBlank { "Other" } }
                TransactionEntity(
                    title = s.description.trim().ifBlank { cat },
                    amount = s.amount,
                    currency = original.currency,
                    type = "EXPENSE",
                    category = cat,
                    subcategory = s.subcategory,
                    dateMillis = original.dateMillis,
                    notes = s.note.ifBlank { original.notes },
                    rawSharedText = original.rawSharedText,
                    isAutoParsed = original.isAutoParsed,
                    fromAccountId = original.fromAccountId,
                    toAccountId = null,
                    accountId = original.accountId ?: original.fromAccountId,
                    transferRateOrFee = 0.0, // Linked fee stays separate
                    status = original.status,
                    sourceId = null,
                    createdAt = now,
                    updatedAt = now,
                    receiptPath = original.receiptPath,
                    needsCheck = false,
                    checkNote = "Split from auto-detected entry",
                    referenceCode = original.referenceCode,
                    provider = original.provider,
                    counterpartyName = original.counterpartyName,
                    counterpartyNumber = original.counterpartyNumber,
                    confidence = 1.0,
                    groupId = groupId
                )
            }
            try {
                repository.splitDetectedExpenseAtomically(original, newEntries)
                val msg = "Split into ${newEntries.size} separate entries"
                showMessage(msg)
                refreshAiReport()
                withContext(Dispatchers.Main) { onResult(true, msg) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Failed to split entry: ${e.message ?: "error"}")
                }
            }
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
        launchSafe(Dispatchers.IO) {
            repository.insertNote(note.copy(id = 0))
            showMessage("Restored '${note.title}'")
        }
    }

    fun clearAllTransactions(resetBalancesToInitial: Boolean = true) {
        launchSafe(Dispatchers.IO) {
            repository.clearTransactions()
            if (resetBalancesToInitial) {
                val allAccs = accounts.value.ifEmpty { repository.getAllAccountsList() }
                allAccs.forEach { acc ->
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
        launchSafe(Dispatchers.IO) {
            when (type.uppercase()) {
                "TRANSFER" -> {
                    if (fromAccountId != null && toAccountId != null && fromAccountId != toAccountId) {
                        val fromAcc = resolveAccount(fromAccountId)
                        val toAcc = resolveAccount(toAccountId)

                        val defaultTransferTitle = if (fromAcc != null && toAcc != null) {
                            str(R.string.label_transfer_title, fromAcc.name, toAcc.name)
                        } else {
                            str(R.string.label_account_transfer)
                        }

                        val effectiveTransferTitle = title.ifBlank { defaultTransferTitle }
                        val hasFee = transferRateOrFee > 0.0
                        val result = repository.recordTransactionWithFeeAtomically(
                            parent = TransactionEntity(
                                title = effectiveTransferTitle,
                                amount = amount,
                                currency = currency,
                                type = "TRANSFER",
                                category = category.ifBlank { "Transfers & Movements" },
                                subcategory = subcategory.ifBlank { "Internal Transfer" },
                                dateMillis = dateMillis,
                                notes = if (hasFee) "$notes (Fee: $currency$transferRateOrFee recorded under Transaction Fees)".trim() else notes,
                                rawSharedText = rawSharedText,
                                isAutoParsed = isAutoParsed,
                                fromAccountId = fromAccountId,
                                toAccountId = toAccountId,
                                transferRateOrFee = 0.0,
                                receiptPath = receiptPath
                            ),
                            feeAmount = transferRateOrFee
                        )
                        result.balanceDeltas.forEach { d ->
                            syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, dateMillis)
                        }
                        triggerSyncAnimation(
                            title = "Transfer Synchronized",
                            subtitle = if (hasFee) {
                                "${fromAcc?.name ?: "Source"} → ${toAcc?.name ?: "Destination"} • Fee saved under Transaction Fees"
                            } else {
                                "${fromAcc?.name ?: "Source"} → ${toAcc?.name ?: "Destination"} • Milestones Updated"
                            }
                        )
                    } else {
                        showMessageRes(R.string.qe_error_same_account)
                        return@launchSafe
                    }
                }

                "EXPENSE" -> {
                    val targetAccId = fromAccountId ?: toAccountId ?: resolveDefaultAccountId()
                    val payingAccName = targetAccId?.let { id ->
                        resolveAccount(id)?.name
                    } ?: "Account"

                    val effectiveExpenseTitle = title.ifBlank { "Expense Entry" }
                    val hasExpenseFee = transferRateOrFee > 0.0 && targetAccId != null
                    val result = repository.recordTransactionWithFeeAtomically(
                        parent = TransactionEntity(
                            title = effectiveExpenseTitle,
                            amount = amount,
                            currency = currency,
                            type = "EXPENSE",
                            category = category.ifBlank { "General Expenses" },
                            subcategory = subcategory,
                            dateMillis = dateMillis,
                            notes = if (hasExpenseFee) "$notes (Fee: $currency$transferRateOrFee recorded under Transaction Fees)".trim() else notes,
                            rawSharedText = rawSharedText,
                            isAutoParsed = isAutoParsed,
                            fromAccountId = targetAccId,
                            toAccountId = null,
                            transferRateOrFee = 0.0,
                            receiptPath = receiptPath
                        ),
                        feeAmount = transferRateOrFee
                    )
                    result.balanceDeltas.forEach { d ->
                        syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, dateMillis)
                    }
                    triggerSyncAnimation(
                        title = "Expense Deducted",
                        subtitle = if (hasExpenseFee) {
                            "-${CurrencyService.formatDisplayAmount(amount + transferRateOrFee, currency)} from $payingAccName • Fee recorded"
                        } else {
                            "-${CurrencyService.formatDisplayAmount(amount, currency)} from $payingAccName • Milestones Updated"
                        }
                    )
                }

                "INCOME" -> {
                    val targetAccId = toAccountId ?: fromAccountId ?: resolveDefaultAccountId()
                    val receivingAccName = targetAccId?.let { id ->
                        resolveAccount(id)?.name
                    } ?: "Account"

                    val result = repository.recordTransactionWithFeeAtomically(
                        parent = TransactionEntity(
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
                        ),
                        feeAmount = 0.0
                    )
                    result.balanceDeltas.forEach { d ->
                        syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, dateMillis)
                    }
                    triggerSyncAnimation(
                        title = "Income Credited",
                        subtitle = "+${CurrencyService.formatDisplayAmount(amount, currency)} to $receivingAccName • Milestones Updated"
                    )
                }

                else -> {
                    fun toAccCurrency(amt: Double, accCurrency: String): Double =
                        if (currency.equals(accCurrency, ignoreCase = true)) amt
                        else CurrencyService.convert(amt, currency, accCurrency)
                    val targetFrom = fromAccountId ?: resolveDefaultAccountId()
                    if (targetFrom != null) {
                        val acc = resolveAccount(targetFrom)
                        if (acc != null) {
                            repository.updateAccount(acc.copy(currentBalance = acc.currentBalance - toAccCurrency(amount, acc.currency)))
                        }
                    }
                    if (toAccountId != null) {
                        val acc = resolveAccount(toAccountId)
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

            showMessageRes(R.string.vm_saved)
            refreshAiReport()
            if (_isCloudSyncEnabled.value || backupSystemConfig.value.isAutoBackupEnabled) {
                BackupSyncScheduler.scheduleDebouncedSync(getApplication())
            }
        }
    }

    // Recalculates and strictly aligns every account balance with multi-currency conversion
    fun recalculateAndSyncAllAccountBalances() {
        launchSafe(Dispatchers.IO) {
            val allTxs = repository.getAllTransactionsList()
            val allAccs = repository.getAllAccountsList()
            if (allAccs.isEmpty()) return@launchSafe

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
                showMessageRes(R.string.vm_accounts_reconciled)
                triggerSyncAnimation(
                    title = str(R.string.sync_overlay_title),
                    subtitle = str(R.string.vm_accounts_reconciled)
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            val oldAcc = resolveAccount(account.id)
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
        launchSafe(Dispatchers.IO) {
            repository.updateAccountHidden(account.id, !account.isHidden)
            showMessage(if (!account.isHidden) "Account '${account.name}' hidden from normal view" else "Account '${account.name}' shown in normal view")
        }
    }

    fun toggleAccountExcludedFromWealth(account: AccountEntity) {
        launchSafe(Dispatchers.IO) {
            repository.updateAccountExcludedFromWealth(account.id, !account.isExcludedFromWealth)
            showMessage(if (!account.isExcludedFromWealth) "'${account.name}' excluded from total wealth" else "'${account.name}' included in total wealth")
        }
    }

    val previousTitles: StateFlow<List<String>> = transactions.map { list ->
        list.map { it.title.trim() }.filter { it.isNotBlank() }.distinct()
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val previousDescriptions: StateFlow<List<String>> = transactions.map { list ->
        list.map { it.notes.trim() }.filter { it.isNotBlank() }.distinct()
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteAccount(account: AccountEntity) {
        launchSafe(Dispatchers.IO) {
            repository.deleteAccount(account)
            showMessage("Account '${account.name}' removed.")
        }
    }

    // Custom Category Actions
    fun addCustomCategory(name: String, type: String, subcategories: List<String>) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.updateCustomCategory(category)
            showMessage("Category '${category.name}' updated!")
        }
    }

    fun deleteCustomCategory(category: CustomCategoryEntity) {
        launchSafe(Dispatchers.IO) {
            repository.deleteCustomCategory(category)
            bumpCatalogVersion()
            showMessage("Category '${category.name}' removed.")
        }
    }

    // =========================================================================
    // ACCOUNTS & CATEGORIES UNIFIED MANAGEMENT (REORDER, EDIT, DELETE, MERGE, UNDO)
    // =========================================================================

    fun reorderCategories(type: String, orderedNames: List<String>) {
        val isExpense = !type.equals("INCOME", ignoreCase = true)
        CategoryRegistry.saveCategoryOrder(getApplication(), isExpense, orderedNames)
        bumpCatalogVersion()
    }

    fun reorderSubcategories(type: String, parentCategory: String, orderedSubNames: List<String>) {
        CategoryRegistry.saveSubcategoryOrder(getApplication(), parentCategory, orderedSubNames, type = type)
        bumpCatalogVersion()
    }

    fun moveCategoryInCatalog(type: String, categoryName: String, moveUp: Boolean) {
        val list = (if (type.equals("INCOME", ignoreCase = true)) incomeCatalogCategories.value else expenseCatalogCategories.value)
            .map { it.name }
            .toMutableList()
        val idx = list.indexOfFirst { it.equals(categoryName, ignoreCase = true) }
        if (idx == -1) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx in list.indices) {
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            reorderCategories(type, list)
        }
    }

    fun moveSubcategoryInCatalog(type: String, parentCategory: String, subName: String, moveUp: Boolean) {
        val cats = if (type.equals("INCOME", ignoreCase = true)) incomeCatalogCategories.value else expenseCatalogCategories.value
        val parent = cats.firstOrNull { it.name.equals(parentCategory, ignoreCase = true) } ?: return
        val list = parent.subcategories.map { it.name }.toMutableList()
        val idx = list.indexOfFirst { it.equals(subName, ignoreCase = true) }
        if (idx == -1) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx in list.indices) {
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            reorderSubcategories(type, parentCategory, list)
        }
    }

    fun setCategoryHidden(type: String, categoryName: String, hidden: Boolean) {
        if (AccountsCategoriesManager.isProtectedOthersCategory(categoryName, type) && hidden) {
            showMessage("The 'Others' category cannot be hidden.")
            return
        }
        catalogPrefsStore.setCategoryHidden(type, categoryName, hidden)
        bumpCatalogVersion()
        showMessage(if (hidden) "'$categoryName' hidden from entry pickers" else "'$categoryName' restored to entry pickers")
    }

    fun setSubcategoryHidden(type: String, parentCategory: String, subName: String, hidden: Boolean) {
        catalogPrefsStore.setSubcategoryHidden(type, parentCategory, subName, hidden)
        bumpCatalogVersion()
        showMessage(if (hidden) "'$subName' hidden from entry pickers" else "'$subName' restored to entry pickers")
    }

    fun bulkSetAccountsHidden(accountIds: Set<Long>, hidden: Boolean) {
        launchSafe(Dispatchers.IO) {
            val all = repository.getAllAccountsList()
            var changed = 0
            all.filter { it.id in accountIds }.forEach { acc ->
                if (!hidden || !AccountsCategoriesManager.isProtectedOthersAccount(acc)) {
                    repository.updateAccountHidden(acc.id, hidden)
                    changed++
                }
            }
            bumpCatalogVersion()
            showMessage(if (hidden) "Hid $changed account(s)" else "Unhid $changed account(s)")
        }
    }

    fun bulkSetCategoriesHidden(type: String, names: Set<String>, hidden: Boolean) {
        var changed = 0
        names.forEach { name ->
            if (!hidden || !AccountsCategoriesManager.isProtectedOthersCategory(name, type)) {
                catalogPrefsStore.setCategoryHidden(type, name, hidden)
                changed++
            }
        }
        bumpCatalogVersion()
        showMessage(if (hidden) "Hid $changed category(ies)" else "Unhid $changed category(ies)")
    }

    fun createCatalogAccount(
        name: String,
        type: String,
        group: String,
        currency: String,
        initialBalance: Double,
        iconKey: String,
        colorHex: String,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.createAccount(
                name = name,
                type = type,
                group = group,
                currency = currency,
                initialBalance = initialBalance,
                iconKey = iconKey,
                colorHex = colorHex
            )
            if (res.success) {
                _accountOrderIds.value = catalogPrefsStore.loadState().accountOrderIds
                bumpCatalogVersion()
            }
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun editCatalogAccount(
        accountId: Long,
        newName: String,
        iconKey: String,
        colorHex: String,
        newGroup: String? = null,
        newType: String? = null,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.editAccount(
                accountId = accountId,
                newName = newName,
                iconKey = iconKey,
                colorHex = colorHex,
                newGroup = newGroup,
                newType = newType
            )
            if (res.success) {
                _smsSensorConfig.value = smsSensorPrefs.loadConfig()
                _widgetConfig.value = widgetPrefs.loadConfig()
                bumpCatalogVersion()
            }
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun createCatalogCategory(
        name: String,
        type: String,
        iconKey: String,
        colorHex: String,
        subcategories: List<String> = emptyList(),
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.createCategory(name, type, iconKey, colorHex, subcategories)
            if (res.success) bumpCatalogVersion()
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun editCatalogCategory(
        oldName: String,
        type: String,
        newName: String,
        iconKey: String,
        colorHex: String,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.editCategory(oldName, type, newName, iconKey, colorHex)
            if (res.success) {
                _smsSensorConfig.value = smsSensorPrefs.loadConfig()
                _widgetConfig.value = widgetPrefs.loadConfig()
                _dataEntryConfig.value = DataEntryPreferences.load(getApplication())
                bumpCatalogVersion()
            }
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun addCatalogSubcategory(
        parentCategory: String,
        type: String,
        subcategoryName: String,
        iconKey: String = "",
        colorHex: String = "",
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.addSubcategory(parentCategory, type, subcategoryName, iconKey, colorHex)
            if (res.success) bumpCatalogVersion()
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun editCatalogSubcategory(
        parentCategory: String,
        type: String,
        oldSubName: String,
        newSubName: String,
        iconKey: String,
        colorHex: String,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.editSubcategory(parentCategory, type, oldSubName, newSubName, iconKey, colorHex)
            if (res.success) {
                _dataEntryConfig.value = DataEntryPreferences.load(getApplication())
                bumpCatalogVersion()
            }
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun moveCatalogSubcategory(
        fromCategory: String,
        toCategory: String,
        type: String,
        subName: String,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.moveSubcategoryToCategory(fromCategory, toCategory, type, subName)
            if (res.success) bumpCatalogVersion()
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    suspend fun previewAccountDeletion(accountId: Long): DeletionImpactPreview? =
        withContext(Dispatchers.IO) { accountsCategoriesManager.previewAccountDeletion(accountId) }

    suspend fun previewCategoryDeletion(categoryName: String, type: String): DeletionImpactPreview =
        withContext(Dispatchers.IO) { accountsCategoriesManager.previewCategoryDeletion(categoryName, type) }

    suspend fun previewSubcategoryDeletion(parentCategory: String, type: String, subName: String): DeletionImpactPreview =
        withContext(Dispatchers.IO) { accountsCategoriesManager.previewSubcategoryDeletion(parentCategory, type, subName) }

    suspend fun previewAccountMerge(sourceId: Long, targetId: Long): MergePreview? =
        withContext(Dispatchers.IO) { accountsCategoriesManager.previewAccountMerge(sourceId, targetId) }

    suspend fun previewCategoryMerge(sourceName: String, targetName: String, type: String): MergePreview? =
        withContext(Dispatchers.IO) { accountsCategoriesManager.previewCategoryMerge(sourceName, targetName, type) }

    private fun handleUndoableCatalogResult(res: CatalogOperationResult) {
        if (res.success) {
            _accountOrderIds.value = catalogPrefsStore.loadState().accountOrderIds
            accountOrderPrefs.edit().putString("account_order_ids", _accountOrderIds.value.joinToString(",")).apply()
            _smsSensorConfig.value = smsSensorPrefs.loadConfig()
            _widgetConfig.value = widgetPrefs.loadConfig()
            _dataEntryConfig.value = DataEntryPreferences.load(getApplication())
            _quickEntryConfig.value = QuickEntryPreferences.load(getApplication())
            _accountSortMode.value = catalogPrefsStore.getAccountSortMode()
            bumpCatalogVersion()
            val snap = res.undoSnapshot
            if (snap != null) {
                _undoBannerEvent.value = UndoBannerEvent(
                    message = res.message,
                    actionLabel = str(R.string.action_undo),
                    onUndo = { undoCatalogOperation(snap) }
                )
            } else {
                showMessage(res.message)
            }
        } else {
            showMessage(res.message)
        }
    }

    fun deleteCatalogAccount(
        accountId: Long,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.deleteAccountAtomically(accountId, policy)
            handleUndoableCatalogResult(res)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun mergeCatalogAccounts(
        sourceId: Long,
        targetId: Long,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.mergeAccountsAtomically(sourceId, targetId)
            handleUndoableCatalogResult(res)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun deleteCatalogCategory(
        categoryName: String,
        type: String,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.deleteCategoryAtomically(categoryName, type, policy)
            handleUndoableCatalogResult(res)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun mergeCatalogCategories(
        sourceName: String,
        targetName: String,
        type: String,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.mergeCategoriesAtomically(sourceName, targetName, type)
            handleUndoableCatalogResult(res)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun deleteCatalogSubcategory(
        parentCategory: String,
        type: String,
        subName: String,
        policy: AffectedLinkPolicy = AffectedLinkPolicy.REASSIGN,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.deleteSubcategoryAtomically(parentCategory, type, subName, policy)
            handleUndoableCatalogResult(res)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    fun undoCatalogOperation(
        snapshot: CatalogOperationUndoSnapshot,
        onResult: ((CatalogOperationResult) -> Unit)? = null
    ) {
        launchSafe(Dispatchers.IO) {
            val res = accountsCategoriesManager.undoCatalogOperation(snapshot)
            if (res.success) {
                val restoredIds = snapshot.accountOrderIdsBefore ?: catalogPrefsStore.loadState().accountOrderIds
                _accountOrderIds.value = restoredIds
                accountOrderPrefs.edit().putString("account_order_ids", restoredIds.joinToString(",")).apply()
                _smsSensorConfig.value = smsSensorPrefs.loadConfig()
                _widgetConfig.value = widgetPrefs.loadConfig()
                _dataEntryConfig.value = DataEntryPreferences.load(getApplication())
                bumpCatalogVersion()
            }
            showMessage(res.message)
            withContext(Dispatchers.Main) { onResult?.invoke(res) }
        }
    }

    // Allocation Framework Actions (Percentage or Flat Distribution)
    fun addAllocationBucket(name: String, mode: String, value: Double, notes: String = "") {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.updateAllocationBucket(bucket)
            showMessage("Allocation bucket '${bucket.name}' updated!")
        }
    }

    fun deleteAllocationBucket(bucket: AllocationBucketEntity) {
        launchSafe(Dispatchers.IO) {
            repository.deleteAllocationBucket(bucket)
            showMessage("Allocation bucket '${bucket.name}' removed.")
        }
    }

    fun saveAllocationFramework(buckets: List<AllocationBucketEntity>) {
        launchSafe(Dispatchers.IO) {
            repository.saveAllocationBuckets(buckets)
            showMessage("Allocation framework distribution updated!")
        }
    }

    // Allocation Groups & Subdivisions Actions
    fun addAllocationGroup(name: String, targetPercentage: Double, colorHex: String = "#047857", notes: String = "") {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.updateAllocationGroup(group)
            showMessage("Allocation group '${group.name}' updated!")
        }
    }

    fun deleteAllocationGroup(group: AllocationGroupEntity) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.updateAllocationSubdivision(subdivision)
            showMessage("Subdivision '${subdivision.name}' updated!")
        }
    }

    fun deleteAllocationSubdivision(subdivision: AllocationSubdivisionEntity) {
        launchSafe(Dispatchers.IO) {
            repository.deleteAllocationSubdivision(subdivision)
            showMessage("Subdivision '${subdivision.name}' removed.")
        }
    }

    fun updateTransferRateGuide(guide: TransferRateGuideEntity) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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

    private val _tariffFeeSettings = MutableStateFlow(tariffPrefs.loadFeeSettings())
    val tariffFeeSettings: StateFlow<TariffFeeSettings> = _tariffFeeSettings.asStateFlow()

    fun updateTariffFeeSettings(update: TariffFeeSettings.() -> TariffFeeSettings) {
        val updated = _tariffFeeSettings.value.update()
        _tariffFeeSettings.value = updated
        tariffPrefs.saveFeeSettings(updated)
    }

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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            val currentBudgets = budgets.value.ifEmpty {
                repository.allBudgets.firstOrNull().orEmpty()
            }
            val existing = currentBudgets.find {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            val newAmount = goal.currentAmount + amount
            val updated = goal.copy(
                currentAmount = newAmount,
                isAchieved = newAmount >= goal.targetAmount
            )
            repository.updateGoal(updated)

            if (syncWithAccount && goal.linkedAccountId != null) {
                val acc = resolveAccount(goal.linkedAccountId)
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
        launchSafe(Dispatchers.IO) {
            val newAmount = (goal.currentAmount - amount).coerceAtLeast(0.0)
            val updated = goal.copy(
                currentAmount = newAmount,
                isAchieved = newAmount >= goal.targetAmount
            )
            repository.updateGoal(updated)

            if (syncWithAccount && goal.linkedAccountId != null) {
                val acc = resolveAccount(goal.linkedAccountId)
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
        launchSafe(Dispatchers.IO) {
            val acc = if (accountId != null) resolveAccount(accountId) else null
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
        launchSafe(Dispatchers.IO) {
            val account = resolveAccount(accountId)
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
        launchSafe(Dispatchers.IO) {
            repository.updateGoal(goal)
            showMessage("Goal '${goal.title}' updated!")
        }
    }

    fun updateGoalDeadline(goalId: Long, newDeadlineMillis: Long) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.deleteGoal(goal)
            showMessage("Goal removed")
        }
    }

    // Goal Sub-Tasks
    fun getSubTasksForGoal(goalId: Long): Flow<List<GoalSubTaskEntity>> {
        return repository.getSubTasksForGoal(goalId)
    }

    fun addSubTask(goalId: Long, title: String, targetAmount: Double = 0.0) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            val updated = subTask.copy(isCompleted = !subTask.isCompleted)
            repository.updateSubTask(updated)
            if (updated.isCompleted) {
                showMessage("Sub-task marked completed! 🎉")
            }
        }
    }

    fun deleteSubTask(subTask: GoalSubTaskEntity) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
            showMessageRes(R.string.vm_saved)
        }
    }

    fun toggleReminderCompleted(note: JournalNoteEntity) {
        launchSafe(Dispatchers.IO) {
            repository.updateNote(note.copy(isCompleted = !note.isCompleted))
            val msg = if (!note.isCompleted) "Expense reminder marked as settled!" else "Marked as pending"
            showMessage(msg)
        }
    }

    fun updateNote(note: JournalNoteEntity) {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            repository.updateNextExpense(expense)
            expense.linkedReminderId?.let { linkId ->
                val currentNotes = notes.value.ifEmpty { repository.allNotes.firstOrNull().orEmpty() }
                val linkedNote = currentNotes.find { it.id == linkId }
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
        launchSafe(Dispatchers.IO) {
            repository.deleteNextExpense(expense)
            expense.linkedReminderId?.let { linkId ->
                val currentNotes = notes.value.ifEmpty { repository.allNotes.firstOrNull().orEmpty() }
                val linkedNote = currentNotes.find { it.id == linkId }
                if (linkedNote != null) {
                    repository.deleteNote(linkedNote)
                }
            }
            showMessage("Upcoming expense removed")
        }
    }

    fun toggleNextExpenseReminder(expense: NextExpenseEntity) {
        launchSafe(Dispatchers.IO) {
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
                    val currentNotes = notes.value.ifEmpty { repository.allNotes.firstOrNull().orEmpty() }
                    val linkedNote = currentNotes.find { it.id == linkId }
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
        launchSafe(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (recordAsTransaction) {
                val resolvedAccountId = fromAccountId ?: resolveDefaultAccountId()
                recordComprehensiveTransaction(
                    title = expense.title,
                    amount = expense.amount,
                    currency = expense.currency,
                    type = "EXPENSE",
                    category = expense.category,
                    subcategory = expense.subcategory,
                    dateMillis = now,
                    notes = "Paid planned expense: ${expense.notes}",
                    fromAccountId = resolvedAccountId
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
                val currentNotes = notes.value.ifEmpty { repository.allNotes.firstOrNull().orEmpty() }
                val linkedNote = currentNotes.find { it.id == linkId }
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
        showMessageRes(R.string.vm_currency_updated, curr)
        refreshAiReport()
    }

    // Language Actions
    fun setAppLanguage(lang: AppLanguage) {
        val app = getApplication<Application>()
        LanguageService.setLanguage(app, lang)
        launchSafe(Dispatchers.IO) {
            starterSetupManager.applyLanguageToStarterAccounts(lang)
            bumpCatalogVersion()
            runCatching { QuickEntryWidgetProvider.updateAllWidgets(getApplication()) }
        }
        val msg = if (lang == AppLanguage.SWAHILI) {
            LanguageService.getLocalizedString(app, R.string.lang_changed_sw_toast, language = lang)
        } else {
            LanguageService.getLocalizedString(app, R.string.lang_changed_toast, lang.title, language = lang)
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
        launchSafe(Dispatchers.IO) {
            repository.insertFeedback(
                UserFeedbackEntity(
                    feedbackType = type,
                    rating = rating,
                    message = message
                )
            )
            showMessageRes(R.string.vm_feedback_thanks)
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
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
            try {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                val fileName = cursor?.use {
                    if (it.moveToFirst()) {
                        val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) it.getString(idx) else "imported.mmbak"
                    } else "imported.mmbak"
                } ?: "imported.mmbak"

                val currentAccs = accounts.value.ifEmpty { repository.getAllAccountsList() }
                val currentTxs = transactions.value.ifEmpty { repository.getAllTransactionsList() }

                val parsed = com.example.domain.MmbakImportService.parseMmbakFile(
                    context = context,
                    uri = uri,
                    fileName = fileName,
                    existingAccounts = currentAccs,
                    existingTransactions = currentTxs,
                    defaultCurrency = baseCurrency.value
                )

                val mappings = com.example.domain.MmbakImportService.buildProposedAccountMappings(parsed.accounts, currentAccs)
                withContext(Dispatchers.Main) {
                    onResult(parsed, mappings, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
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
        launchSafe(Dispatchers.IO) {
            val report = repository.executeMmbakImport(parsedData, accountMappings, strategy)
            refreshAiReport()
            val totalImported = report.incomeImported + report.expensesImported + report.transfersImported
            showMessage("MMBAK Import complete: $totalImported transactions imported!")
            withContext(Dispatchers.Main) {
                onComplete(report)
            }
        }
    }

    suspend fun createCompleteLocalBackupString(): String {
        val prefsJson = dashboardPrefs.value.toJson()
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
            customFrameworksJson = fwArray,
            appearanceLayoutJson = _appearanceLayoutConfig.value.toJson(),
            tariffFeeSettingsJson = _tariffFeeSettings.value.toJson(),
            tariffSchedulesJson = tariffPrefs.exportSchedulesJson()
        )
    }

    suspend fun exportMmbakCompatibleString(): String {
        return createCompleteLocalBackupString()
    }

    fun clearAppCacheAndTempData(context: android.content.Context): String {
        launchSafe(Dispatchers.IO) {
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
        launchSafe(Dispatchers.IO) {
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
                withContext(Dispatchers.Main) {
                    onComplete(true, msg)
                }
            } catch (e: Exception) {
                val err = "Failed to reset data: ${e.localizedMessage}"
                showMessage(err)
                withContext(Dispatchers.Main) {
                    onComplete(false, err)
                }
            }
        }
    }

    fun restoreFromCompleteLocalBackup(
        backupJson: String,
        replaceMode: Boolean,
        context: android.content.Context,
        onComplete: (Boolean, String) -> Unit
    ) {
        launchSafe(Dispatchers.IO) {
            try {
                if (replaceMode) {
                    val currentBackup = createCompleteLocalBackupString()
                    com.example.domain.LocalBackupService.createSafetyBackup(context, currentBackup)
                }

                val (count, settingsObj) = repository.restoreCompleteLocalBackup(backupJson, replaceMode)
                withContext(Dispatchers.Main) {
                    restoreSettingsFromJson(settingsObj.toString())
                }
                updateLastBackupTimestamp(System.currentTimeMillis())
                refreshAiReport()
                val modeText = if (replaceMode) "Replaced all records with" else "Merged"
                val msg = "Successfully $modeText $count financial records and restored app settings!"
                showMessage(msg)
                withContext(Dispatchers.Main) {
                    onComplete(true, msg)
                }
            } catch (e: Exception) {
                val err = "Failed to restore backup: ${e.localizedMessage}"
                showMessage(err)
                withContext(Dispatchers.Main) {
                    onComplete(false, err)
                }
            }
        }
    }

    // =========================================================================
    // INTELLIGENT 8-STAGE FINANCIAL DATA IMPORT & MIGRATION WIZARD ACTIONS
    // =========================================================================

    fun analyzeFinancialImportUri(
        context: Context,
        uri: Uri,
        passphrase: String? = null,
        onResult: (com.example.domain.importer.ParsedImportDocument?, String?) -> Unit
    ) {
        launchSafe(Dispatchers.IO) {
            try {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                val fileName = cursor?.use {
                    if (it.moveToFirst()) {
                        val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) it.getString(idx) else null
                    } else null
                } ?: uri.lastPathSegment?.substringAfterLast("/") ?: "financial_import"

                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    var read: Int
                    while (stream.read(buf).also { read = it } != -1) {
                        total += read
                        if (total > com.example.domain.importer.FinancialImportParsers.MAX_IMPORT_BYTES) {
                            throw IllegalArgumentException("File exceeds the 50 MB import safety limit.")
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: throw IllegalArgumentException("Could not open selected file.")

                val sha = com.example.domain.importer.ImportNormalizer.computeSha256(bytes)
                val previousBatch = repository.findCompletedImportBatchBySha256(sha)
                val parsed = com.example.domain.importer.FinancialImportParsers.parseDocument(
                    context = context,
                    fileName = fileName,
                    bytes = bytes,
                    defaultCurrency = baseCurrency.value,
                    passphrase = passphrase,
                    accountEmail = backupSystemConfig.value.googleAccountEmail,
                    previouslyImportedBatch = previousBatch
                )
                withContext(Dispatchers.Main) {
                    onResult(parsed, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(null, e.localizedMessage ?: "Failed to inspect selected file.")
                }
            }
        }
    }

    fun analyzeFinancialImportBytes(
        context: Context,
        fileName: String,
        bytes: ByteArray,
        passphrase: String? = null,
        onResult: (com.example.domain.importer.ParsedImportDocument?, String?) -> Unit
    ) {
        launchSafe(Dispatchers.IO) {
            try {
                val sha = com.example.domain.importer.ImportNormalizer.computeSha256(bytes)
                val previousBatch = repository.findCompletedImportBatchBySha256(sha)
                val parsed = com.example.domain.importer.FinancialImportParsers.parseDocument(
                    context = context,
                    fileName = fileName,
                    bytes = bytes,
                    defaultCurrency = baseCurrency.value,
                    passphrase = passphrase,
                    accountEmail = backupSystemConfig.value.googleAccountEmail,
                    previouslyImportedBatch = previousBatch
                )
                withContext(Dispatchers.Main) {
                    onResult(parsed, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(null, e.localizedMessage ?: "Failed to parse pasted content.")
                }
            }
        }
    }

    fun buildImportReconciliation(
        document: com.example.domain.importer.ParsedImportDocument,
        onResult: (com.example.domain.importer.ReconciliationState) -> Unit
    ) {
        launchSafe(Dispatchers.Default) {
            val existingAccs = repository.getAllAccountsList()
            val existingCustom = customCategories.value.ifEmpty {
                repository.allCustomCategories.firstOrNull().orEmpty()
            }
            val accMemory = importPreferencesStore.loadAccountMemory()
            val catMemory = importPreferencesStore.loadCategoryMemory()
            val state = com.example.domain.importer.ImportReconciliationEngine.buildReconciliationState(
                document = document,
                existingAccounts = existingAccs,
                existingCustomCategories = existingCustom,
                rememberedAccountMappings = accMemory,
                rememberedCategoryMappings = catMemory,
                defaultCurrency = baseCurrency.value
            )
            withContext(Dispatchers.Main) {
                onResult(state)
            }
        }
    }

    fun validateImportDrafts(
        drafts: List<com.example.domain.importer.ImportTransactionDraft>,
        reconciliation: com.example.domain.importer.ReconciliationState,
        onResult: (List<com.example.domain.importer.ImportTransactionDraft>) -> Unit
    ) {
        launchSafe(Dispatchers.Default) {
            val existingTxs = repository.getAllTransactionsList()
            val existingAccs = repository.getAllAccountsList()
            val validated = com.example.domain.importer.ImportReconciliationEngine.validateAndDetectDuplicates(
                drafts = drafts,
                reconciliation = reconciliation,
                existingTransactions = existingTxs,
                existingAccounts = existingAccs
            )
            withContext(Dispatchers.Main) {
                onResult(validated)
            }
        }
    }

    fun commitIntelligentImport(
        metadata: com.example.domain.importer.ImportFileMetadata,
        drafts: List<com.example.domain.importer.ImportTransactionDraft>,
        reconciliation: com.example.domain.importer.ReconciliationState,
        onComplete: (com.example.domain.importer.ImportExecutionReport) -> Unit,
        onError: (String) -> Unit
    ) {
        launchSafe(Dispatchers.IO) {
            try {
                val output = repository.executeIntelligentImport(
                    metadata = metadata,
                    drafts = drafts,
                    reconciliation = reconciliation,
                    defaultCurrency = baseCurrency.value
                )
                importPreferencesStore.saveAccountMemory(output.learnedAccountMappings)
                importPreferencesStore.saveCategoryMemory(output.learnedCategoryMappings)
                withContext(Dispatchers.Main) {
                    refreshAiReport()
                    showMessage("Imported ${output.report.importedCount} records successfully!")
                    onComplete(output.report)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    val msg = e.localizedMessage ?: "Import failed and was rolled back safely."
                    showMessage(msg)
                    onError(msg)
                }
            }
        }
    }

    fun rollbackImportBatch(
        batchUuid: String,
        onComplete: (Int) -> Unit = {}
    ) {
        launchSafe(Dispatchers.IO) {
            try {
                val removed = repository.rollbackImportBatch(batchUuid)
                withContext(Dispatchers.Main) {
                    refreshAiReport()
                    showMessage("Rolled back $removed imported transactions and restored account balances.")
                    onComplete(removed)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showMessage("Rollback failed: ${e.localizedMessage}")
                    onComplete(0)
                }
            }
        }
    }

    fun saveImportMappingProfile(profile: com.example.domain.importer.ImportMappingProfile) {
        importPreferencesStore.saveProfile(profile)
        _importMappingProfiles.value = importPreferencesStore.loadProfiles()
        showMessage("Saved mapping profile '${profile.name}'")
    }

    fun deleteImportMappingProfile(profileId: String) {
        importPreferencesStore.deleteProfile(profileId)
        _importMappingProfiles.value = importPreferencesStore.loadProfiles()
    }

    fun shareOfficialExcelTemplate(context: Context): Boolean {
        val ok = com.example.domain.importer.GFinanceExcelTemplateGenerator.shareTemplateXlsx(
            context = context,
            accounts = accounts.value,
            customCategories = customCategories.value,
            baseCurrency = baseCurrency.value
        )
        if (!ok) showMessage("Could not share Excel template.")
        return ok
    }

    // =========================================================================
    // INTERACTIVE AI ADVISORY CHAT ACTIONS
    // =========================================================================

    fun updateAdvisorySettings(
        transform: (com.example.domain.advisory.AdvisoryConsentAndSettings) -> com.example.domain.advisory.AdvisoryConsentAndSettings
    ) {
        val updated = transform(_advisorySettings.value)
        _advisorySettings.value = updated
        advisoryPrefsStore.saveSettings(updated)
    }

    fun setAdvisoryPeriod(period: com.example.domain.advisory.AdvisoryPeriod) {
        _advisorySelectedPeriod.value = period
    }

    fun startNewAdvisoryChat() {
        advisoryChatJob?.cancel()
        _isAdvisoryGenerating.value = false
        _activeRoutineSession.value = null
        val fresh = com.example.domain.advisory.AdvisoryConversation()
        val updated = listOf(fresh) + _advisoryConversations.value
        _advisoryConversations.value = updated
        _activeAdvisoryConversationId.value = fresh.id
        advisoryPrefsStore.saveConversations(updated)
    }

    fun selectAdvisoryConversation(conversationId: String) {
        advisoryChatJob?.cancel()
        _isAdvisoryGenerating.value = false
        _activeRoutineSession.value = null
        if (_advisoryConversations.value.any { it.id == conversationId }) {
            _activeAdvisoryConversationId.value = conversationId
        }
    }

    fun deleteAdvisoryConversation(conversationId: String) {
        val remaining = _advisoryConversations.value.filterNot { it.id == conversationId }
        val finalList = remaining.ifEmpty { listOf(com.example.domain.advisory.AdvisoryConversation()) }
        _advisoryConversations.value = finalList
        if (_activeAdvisoryConversationId.value == conversationId) {
            _activeAdvisoryConversationId.value = finalList.first().id
        }
        advisoryPrefsStore.saveConversations(finalList)
        showMessage("Chat deleted")
    }

    fun deleteAllAdvisoryChats() {
        advisoryChatJob?.cancel()
        _isAdvisoryGenerating.value = false
        _activeRoutineSession.value = null
        advisoryPrefsStore.clearAllConversations()
        val fresh = com.example.domain.advisory.AdvisoryConversation()
        _advisoryConversations.value = listOf(fresh)
        _activeAdvisoryConversationId.value = fresh.id
        showMessage("All AI chat history cleared")
    }

    fun stopAdvisoryGeneration() {
        advisoryChatJob?.cancel()
        advisoryChatJob = null
        _isAdvisoryGenerating.value = false
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages.map { m ->
                    if (m.isStreaming) m.copy(isStreaming = false, text = m.text.ifBlank { "Stopped." }) else m
                }
            )
        }
    }

    private fun buildAdvisoryContext(
        conversationTipShown: Boolean = false,
        excludedDeepIds: Set<Long> = emptySet()
    ): com.example.domain.advisory.AdvisoryQueryContext {
        return com.example.domain.advisory.AdvisoryQueryContext(
            allTransactions = transactions.value,
            accounts = accounts.value,
            budgets = budgets.value,
            goals = goals.value,
            habits = habits.value,
            nextExpenses = nextExpenses.value,
            tariffSchedules = tariffSchedules.value,
            baseCurrency = baseCurrency.value,
            appLanguage = currentLanguage.value,
            selectedPeriod = _advisorySelectedPeriod.value,
            settings = _advisorySettings.value,
            conversationTipAlreadyShown = conversationTipShown,
            excludedDeepReviewIds = excludedDeepIds
        )
    }

    private fun mutateActiveConversation(
        persist: Boolean = true,
        transform: (com.example.domain.advisory.AdvisoryConversation) -> com.example.domain.advisory.AdvisoryConversation
    ) {
        val activeId = _activeAdvisoryConversationId.value
        val updated = _advisoryConversations.value.map { conv ->
            if (conv.id == activeId) transform(conv).copy(updatedAtMillis = System.currentTimeMillis()) else conv
        }
        _advisoryConversations.value = updated
        if (persist) {
            launchSafe(Dispatchers.IO) {
                advisoryPrefsStore.saveConversations(updated)
            }
        }
    }

    fun sendAdvisoryMessage(rawText: String, deepReviewRequested: Boolean = false) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return
        if (!_advisorySettings.value.aiEnabled) {
            showMessage("AI Advisory is currently turned OFF in Privacy Settings.")
            return
        }

        // Check if user wants to launch the personalized Daily Routine Check-In
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.contains("daily expense check-in") || lower.contains("routine check-in") ||
            lower.contains("ukaguzi wa matumizi ya leo") || lower.contains("anza ukaguzi")
        ) {
            startDailyRoutineCheckIn(isSwahiliHint = com.example.domain.advisory.AdvisoryPrivacySanitizer.isSwahiliMessage(trimmed, currentLanguage.value))
            return
        }

        // If a Daily Routine Check-In is currently active, route user's reply to it!
        val activeRoutine = _activeRoutineSession.value
        if (activeRoutine != null && !activeRoutine.isFinished) {
            val isStop = lower in setOf("stop", "done", "finish", "end", "maliza", "basi", "tosha")
            if (isStop) {
                finishRoutineCheckInEarly()
            } else {
                val isSkip = lower in setOf("no", "skip", "hapana", "sijaenda", "sikula", "0", "none")
                val parsedNum = Regex("""(\d{1,3}(?:,\d{3})+|\d+(?:\.\d{1,2})?)""").find(trimmed)
                    ?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
                answerRoutineStep(userText = trimmed, amount = parsedNum, skipped = isSkip || (parsedNum == null || parsedNum <= 0.0))
            }
            return
        }

        val userMsg = com.example.domain.advisory.AdvisoryChatMessage(
            role = com.example.domain.advisory.ChatRole.USER,
            text = trimmed
        )
        val placeholderId = java.util.UUID.randomUUID().toString()
        val placeholderMsg = com.example.domain.advisory.AdvisoryChatMessage(
            id = placeholderId,
            role = com.example.domain.advisory.ChatRole.ASSISTANT,
            text = "",
            isStreaming = true,
            isDeepReview = deepReviewRequested
        )

        val currentConv = _advisoryConversations.value.firstOrNull { it.id == _activeAdvisoryConversationId.value }
        val tipShown = currentConv?.coachingTipShown ?: false

        mutateActiveConversation(persist = false) { conv ->
            val newTitle = if (conv.messages.isEmpty()) trimmed.take(42) else conv.title
            conv.copy(title = newTitle, messages = conv.messages + userMsg + placeholderMsg)
        }

        advisoryChatJob?.cancel()
        _isAdvisoryGenerating.value = true
        advisoryChatJob = launchSafe(Dispatchers.IO) {
            try {
                val ctx = buildAdvisoryContext(conversationTipShown = tipShown)
                val response = geminiAdvisoryService.respondToUserMessage(
                    userMessage = trimmed,
                    ctx = ctx,
                    deepReviewRequested = deepReviewRequested,
                    store = advisoryPrefsStore,
                    onStreamChunk = { partial ->
                        // Update in memory only during streaming; persisted once in finally on Dispatchers.IO
                        mutateActiveConversation(persist = false) { conv ->
                            conv.copy(
                                messages = conv.messages.map { m ->
                                    if (m.id == placeholderId) m.copy(text = partial, isStreaming = true) else m
                                }
                            )
                        }
                    }
                )

                val finalMsg = response.copy(id = placeholderId, isStreaming = false)
                mutateActiveConversation(persist = false) { conv ->
                    conv.copy(
                        coachingTipShown = conv.coachingTipShown || !finalMsg.coachingTip.isNullOrBlank(),
                        messages = conv.messages.map { m -> if (m.id == placeholderId) finalMsg else m }
                    )
                }

                // Honor "Add without confirmation" ONLY when explicitly enabled by user (OFF by default!)
                if (_advisorySettings.value.autoAddWithoutConfirmation && finalMsg.draftEntries.isNotEmpty()) {
                    finalMsg.draftEntries.forEach { draft ->
                        approveChatDraftEntry(placeholderId, draft, isAutoAdded = true)
                    }
                }
            } catch (_: CancellationException) {
                // Handled gracefully by Stop button
            } catch (e: Exception) {
                mutateActiveConversation(persist = false) { conv ->
                    conv.copy(
                        messages = conv.messages.map { m ->
                            if (m.id == placeholderId) m.copy(
                                isStreaming = false,
                                text = "I ran into a hiccup (${e.localizedMessage ?: "unknown error"}), but your data is completely safe. Try again or switch to offline summary."
                            ) else m
                        }
                    )
                }
            } finally {
                _isAdvisoryGenerating.value = false
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                    try {
                        advisoryPrefsStore.saveConversations(_advisoryConversations.value)
                    } catch (e: Exception) {
                        Log.e("FinanceViewModel", "Failed to persist advisory conversation", e)
                    }
                }
            }
        }
    }

    // ---- Daily Routine / Personalized Question Flow ----

    fun startDailyRoutineCheckIn(isSwahiliHint: Boolean? = null) {
        val isSw = isSwahiliHint ?: (currentLanguage.value == AppLanguage.SWAHILI)
        val session = com.example.domain.advisory.AdvisoryDataTools.buildDailyRoutineSession(
            allTransactions = transactions.value,
            accounts = com.example.domain.advisory.AdvisoryPrivacySanitizer.filterAllowedAccounts(accounts.value, _advisorySettings.value),
            settings = _advisorySettings.value,
            baseCurrency = baseCurrency.value,
            isSwahili = isSw
        )
        _activeRoutineSession.value = session
        val firstQ = session.currentStep ?: return
        val intro = if (isSw) {
            "Karibu kwenye ukaguzi mfupi wa matumizi ya leo! Nitakuuliza maswali machache kulingana na mazoea yako ya kawaida — unaweza kujibu kiasi, 'Hapana' kuruka, au 'Maliza' wakati wowote.\n\n1/${session.steps.size}: ${firstQ.questionText}"
        } else {
            "Let's do a quick, friendly check-in for today's expenses based on your usual patterns. Reply with an amount, 'Skip' / 'No', or 'Done' anytime to review & confirm!\n\n1/${session.steps.size}: ${firstQ.questionText}"
        }
        mutateActiveConversation { conv ->
            conv.copy(
                title = if (conv.messages.isEmpty()) session.title else conv.title,
                messages = conv.messages + com.example.domain.advisory.AdvisoryChatMessage(
                    role = com.example.domain.advisory.ChatRole.ASSISTANT,
                    text = intro
                )
            )
        }
    }

    fun answerRoutineStep(userText: String, amount: Double?, skipped: Boolean) {
        val session = _activeRoutineSession.value ?: return
        val idx = session.currentStepIndex
        if (idx !in session.steps.indices) return

        val updatedSteps = session.steps.mapIndexed { i, step ->
            if (i == idx) step.copy(answerAmount = if (skipped) null else amount, answered = true, skipped = skipped)
            else step
        }
        val nextIdx = idx + 1
        val finished = nextIdx >= updatedSteps.size
        val nextSession = session.copy(steps = updatedSteps, currentStepIndex = nextIdx, isFinished = finished)

        val userMsg = com.example.domain.advisory.AdvisoryChatMessage(
            role = com.example.domain.advisory.ChatRole.USER,
            text = userText
        )

        if (!finished) {
            _activeRoutineSession.value = nextSession
            val nextQ = updatedSteps[nextIdx]
            val promptMsg = com.example.domain.advisory.AdvisoryChatMessage(
                role = com.example.domain.advisory.ChatRole.ASSISTANT,
                text = "${nextIdx + 1}/${updatedSteps.size}: ${nextQ.questionText}"
            )
            mutateActiveConversation { conv -> conv.copy(messages = conv.messages + userMsg + promptMsg) }
        } else {
            mutateActiveConversation { conv -> conv.copy(messages = conv.messages + userMsg) }
            completeRoutineWithSummary(nextSession)
        }
    }

    fun finishRoutineCheckInEarly() {
        val session = _activeRoutineSession.value ?: return
        completeRoutineWithSummary(session.copy(isFinished = true))
    }

    private fun completeRoutineWithSummary(session: com.example.domain.advisory.RoutineCheckInSession) {
        _activeRoutineSession.value = null
        val answered = session.steps.filter { it.answered && !it.skipped && (it.answerAmount ?: 0.0) > 0.0 }
        val currency = baseCurrency.value
        val isSw = session.languageIsSwahili

        if (answered.isEmpty()) {
            val text = if (isSw) {
                "Sawa kabisa! Hakuna matumizi ya kuongeza kutoka kwenye ukaguzi huu. Tukutane tena baadaye!"
            } else {
                "All good! No expenses were recorded from this check-in. You're always welcome to log entries whenever you're ready."
            }
            mutateActiveConversation { conv ->
                conv.copy(messages = conv.messages + com.example.domain.advisory.AdvisoryChatMessage(role = com.example.domain.advisory.ChatRole.ASSISTANT, text = text))
            }
            return
        }

        val drafts = answered.map { step ->
            com.example.domain.advisory.ChatDraftEntry(
                title = step.defaultTitle,
                amount = step.answerAmount!!,
                currency = currency,
                type = "EXPENSE",
                category = step.category,
                subcategory = step.subcategory,
                accountId = step.defaultAccountId,
                accountName = step.defaultAccountName,
                notes = "Daily Routine Check-In (${step.patternReason})"
            )
        }
        val total = drafts.sumOf { it.amount }
        val byAcc = drafts.groupBy { it.accountName }.entries.joinToString(", ") { (acc, list) ->
            "$acc: ${CurrencyService.format(list.sumOf { it.amount }, currency)}"
        }
        val summaryText = if (isSw) {
            "Muhtasari wa matumizi yako ya leo (${drafts.size} miamala):\n• Jumla: ${CurrencyService.format(total, currency)}\n• Akaunti: $byAcc\n\nKagua rasimu hapa chini na bonyeza Hifadhi kuziingiza moja kwa moja kwenye miamala yako."
        } else {
            "Today's Check-In Summary (${drafts.size} entries):\n• Total spent: ${CurrencyService.format(total, currency)}\n• Accounts: $byAcc\n\nReview the pre-filled drafts below (using your usual payment accounts) and tap Save to add them straight to Records."
        }
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages + com.example.domain.advisory.AdvisoryChatMessage(
                    role = com.example.domain.advisory.ChatRole.ASSISTANT,
                    text = summaryText,
                    draftEntries = drafts
                )
            )
        }
    }

    // ---- Deep Review Live Exclusion & Recalculation ----

    fun removeDeepReviewItemAndRecalculate(messageId: String, transactionId: Long) {
        val conv = _advisoryConversations.value.firstOrNull { it.id == _activeAdvisoryConversationId.value } ?: return
        val targetMsg = conv.messages.firstOrNull { it.id == messageId } ?: return
        val updatedExcluded = (targetMsg.evidence?.excludedIds ?: emptySet()) + transactionId
        val ctx = buildAdvisoryContext(conversationTipShown = true, excludedDeepIds = updatedExcluded)
        val isSw = com.example.domain.advisory.AdvisoryPrivacySanitizer.isSwahiliMessage(targetMsg.text, currentLanguage.value)
        val days = if (targetMsg.evidence?.periodLabel?.contains("90") == true) 90 else 30
        val recalculated = geminiAdvisoryService.buildDietReviewMessage(ctx, days, isSw)

        mutateActiveConversation { c ->
            c.copy(
                messages = c.messages.map { m ->
                    if (m.id == messageId) recalculated.copy(id = messageId, timestampMillis = m.timestampMillis) else m
                }
            )
        }
    }

    // ---- Approval-Gated Chat Draft Entry & Plan Actions ----

    fun approveChatDraftEntry(
        messageId: String,
        draft: com.example.domain.advisory.ChatDraftEntry,
        isAutoAdded: Boolean = false
    ) {
        if (draft.isSaved || draft.isCancelled) return
        launchSafe(Dispatchers.IO) {
            val accId = draft.accountId ?: resolveDefaultAccountId()
            val tx = TransactionEntity(
                title = draft.title,
                amount = draft.amount,
                currency = draft.currency,
                type = draft.type,
                category = draft.category,
                subcategory = draft.subcategory,
                dateMillis = draft.dateMillis,
                notes = draft.notes,
                isAutoParsed = isAutoAdded,
                fromAccountId = if (draft.type == "INCOME") null else accId,
                toAccountId = when (draft.type) {
                    "INCOME" -> accId
                    "TRANSFER" -> draft.toAccountId
                    else -> null
                },
                accountId = accId,
                needsCheck = isAutoAdded && draft.isUncertain,
                checkNote = if (isAutoAdded && draft.isUncertain) "Auto-added from AI chat (please double-check)" else ""
            )
            val result = repository.recordTransactionWithFeeAtomically(tx, feeAmount = draft.estimatedFee)
            result.balanceDeltas.forEach { d ->
                syncAccountChangeToLinkedGoals(d.accountId, d.delta, d.note, draft.dateMillis)
            }
            val savedTx = repository.getTransactionById(result.parentId)

            mutateActiveConversation { conv ->
                conv.copy(
                    messages = conv.messages.map { m ->
                        if (m.id == messageId) {
                            m.copy(
                                draftEntries = m.draftEntries.map { d ->
                                    if (d.draftId == draft.draftId) d.copy(isSaved = true, savedTransactionId = result.parentId) else d
                                }
                            )
                        } else m
                    }
                )
            }

            if (savedTx != null) {
                _undoBannerEvent.value = UndoBannerEvent(
                    message = "Saved '${draft.title}' (${CurrencyService.format(draft.amount, draft.currency)})",
                    actionLabel = str(R.string.action_undo),
                    onUndo = { deleteTransaction(savedTx) }
                )
            }
            refreshAiReport()
        }
    }

    fun editChatDraftEntry(messageId: String, updatedDraft: com.example.domain.advisory.ChatDraftEntry) {
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages.map { m ->
                    if (m.id == messageId) {
                        m.copy(draftEntries = m.draftEntries.map { d -> if (d.draftId == updatedDraft.draftId) updatedDraft else d })
                    } else m
                }
            )
        }
    }

    fun cancelChatDraftEntry(messageId: String, draftId: String) {
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages.map { m ->
                    if (m.id == messageId) {
                        m.copy(draftEntries = m.draftEntries.map { d -> if (d.draftId == draftId) d.copy(isCancelled = true) else d })
                    } else m
                }
            )
        }
    }

    fun approveChatDraftPlan(messageId: String, plan: com.example.domain.advisory.ChatDraftPlan) {
        if (plan.isSaved) return
        launchSafe(Dispatchers.IO) {
            when (plan.kind) {
                com.example.domain.advisory.DraftPlanKind.GOAL,
                com.example.domain.advisory.DraftPlanKind.MILESTONE -> {
                    repository.insertGoal(
                        GoalEntity(
                            title = plan.title,
                            targetAmount = plan.targetAmount,
                            currentAmount = 0.0,
                            targetDateMillis = plan.targetDateMillis,
                            type = "SAVINGS",
                            period = "MONTHLY",
                            notes = plan.notes
                        )
                    )
                    showMessage("Goal '${plan.title}' created!")
                }
                com.example.domain.advisory.DraftPlanKind.BUDGET -> {
                    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                    repository.insertBudget(
                        BudgetEntity(
                            category = plan.category.ifBlank { plan.title },
                            monthlyLimit = plan.targetAmount,
                            monthYearKey = monthKey,
                            alertThresholdPercent = 80
                        )
                    )
                    showMessage("Budget for '${plan.category.ifBlank { plan.title }}' set!")
                }
                com.example.domain.advisory.DraftPlanKind.CHALLENGE -> {
                    repository.insertGoal(
                        GoalEntity(
                            title = plan.title,
                            targetAmount = plan.targetAmount,
                            currentAmount = 0.0,
                            targetDateMillis = plan.targetDateMillis,
                            type = "LIFE_GOAL",
                            period = "MONTHLY",
                            notes = plan.notes
                        )
                    )
                    repository.insertHabit(
                        HabitEntity(
                            title = plan.title,
                            category = "FINANCIAL",
                            targetDaysPerWeek = 7,
                            description = plan.notes,
                            colorHex = "#047857"
                        )
                    )
                    showMessage("Challenge '${plan.title}' linked to Milestones & Habits!")
                }
            }
            mutateActiveConversation { conv ->
                conv.copy(
                    messages = conv.messages.map { m ->
                        if (m.id == messageId) {
                            m.copy(draftPlans = m.draftPlans.map { p -> if (p.draftId == plan.draftId) p.copy(isSaved = true) else p })
                        } else m
                    }
                )
            }
        }
    }

    fun applyVagueCategorySuggestion(messageId: String, suggestion: com.example.domain.advisory.VagueEntrySuggestion) {
        launchSafe(Dispatchers.IO) {
            val tx = repository.getTransactionById(suggestion.transactionId) ?: return@launchSafe
            repository.updateTransaction(
                tx.copy(
                    category = suggestion.suggestedCategory,
                    subcategory = suggestion.suggestedSubcategory,
                    updatedAt = System.currentTimeMillis()
                )
            )
            mutateActiveConversation { conv ->
                conv.copy(
                    messages = conv.messages.map { m ->
                        if (m.id == messageId) {
                            m.copy(
                                vagueSuggestions = m.vagueSuggestions.map { s ->
                                    if (s.transactionId == suggestion.transactionId) s.copy(isApplied = true) else s
                                }
                            )
                        } else m
                    }
                )
            }
            showMessage("Categorized '${suggestion.currentTitle}' -> ${suggestion.suggestedCategory}")
        }
    }

    fun respondToToneUpgrade(
        messageId: String,
        accept: Boolean,
        proposedTone: com.example.domain.advisory.AdvisorToneMode
    ) {
        updateAdvisorySettings { current ->
            if (accept) {
                current.copy(
                    toneMode = proposedTone,
                    informalToneDeclined = false,
                    rememberedPreferences = (current.rememberedPreferences + com.example.domain.advisory.AdvisorMemoryItem(
                        summary = "Prefers ${proposedTone.label} conversation tone"
                    )).distinctBy { it.summary }
                )
            } else {
                current.copy(
                    toneMode = com.example.domain.advisory.AdvisorToneMode.FORMAL,
                    informalToneDeclined = true
                )
            }
        }
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages.map { m ->
                    if (m.id == messageId && m.toneUpgradePrompt != null) {
                        m.copy(toneUpgradePrompt = m.toneUpgradePrompt.copy(resolved = true))
                    } else m
                }
            )
        }
        showMessage(if (accept) "Switched tone to ${proposedTone.label}" else "Keeping formal advisor tone")
    }

    fun rateAdvisoryMessage(messageId: String, rating: Int) {
        mutateActiveConversation { conv ->
            conv.copy(
                messages = conv.messages.map { m ->
                    if (m.id == messageId) m.copy(feedbackRating = rating) else m
                }
            )
        }
    }

    fun addAdvisorMemory(summary: String) {
        val clean = summary.trim()
        if (clean.isBlank()) return
        updateAdvisorySettings { s ->
            s.copy(rememberedPreferences = s.rememberedPreferences + com.example.domain.advisory.AdvisorMemoryItem(summary = clean))
        }
    }

    fun deleteAdvisorMemory(memoryId: String) {
        updateAdvisorySettings { s ->
            s.copy(rememberedPreferences = s.rememberedPreferences.filterNot { it.id == memoryId })
        }
    }

    // =========================================================================
    // SELECTIVE DATA RESET & FRESH START SYSTEM
    // =========================================================================

    private val resetManager by lazy {
        com.example.domain.reset.ResetManager(
            context = getApplication(),
            database = database,
            repository = repository
        )
    }

    private val _resetSelection = MutableStateFlow(com.example.domain.reset.ResetSelectionState())
    val resetSelection: StateFlow<com.example.domain.reset.ResetSelectionState> = _resetSelection.asStateFlow()

    private val _resetInventory = MutableStateFlow<Map<com.example.domain.reset.ResetDepartment, com.example.domain.reset.DepartmentInventory>>(emptyMap())
    val resetInventory: StateFlow<Map<com.example.domain.reset.ResetDepartment, com.example.domain.reset.DepartmentInventory>> = _resetInventory.asStateFlow()

    private val _resetDependencies = MutableStateFlow<List<com.example.domain.reset.ResetDependencyWarning>>(emptyList())
    val resetDependencies: StateFlow<List<com.example.domain.reset.ResetDependencyWarning>> = _resetDependencies.asStateFlow()

    private val _resetPlan = MutableStateFlow<com.example.domain.reset.ResetPlan?>(null)
    val resetPlan: StateFlow<com.example.domain.reset.ResetPlan?> = _resetPlan.asStateFlow()

    private val _resetProgress = MutableStateFlow<com.example.domain.reset.ResetProgressState?>(null)
    val resetProgress: StateFlow<com.example.domain.reset.ResetProgressState?> = _resetProgress.asStateFlow()

    private val _resetExecutionReport = MutableStateFlow<com.example.domain.reset.ResetExecutionReport?>(null)
    val resetExecutionReport: StateFlow<com.example.domain.reset.ResetExecutionReport?> = _resetExecutionReport.asStateFlow()

    private val _resetAuditHistory = MutableStateFlow<List<com.example.domain.reset.ResetAuditEntry>>(emptyList())
    val resetAuditHistory: StateFlow<List<com.example.domain.reset.ResetAuditEntry>> = _resetAuditHistory.asStateFlow()

    private val _isResetInventoryLoading = MutableStateFlow(false)
    val isResetInventoryLoading: StateFlow<Boolean> = _isResetInventoryLoading.asStateFlow()

    fun refreshResetWorkspace() {
        launchSafe(Dispatchers.IO) {
            _isResetInventoryLoading.value = true
            try {
                _resetInventory.value = resetManager.inspectInventory(unifiedBackupManager)
                _resetDependencies.value = resetManager.analyzeDependencies(_resetSelection.value)
                _resetAuditHistory.value = resetManager.auditStore.loadEntries()
            } finally {
                _isResetInventoryLoading.value = false
            }
        }
    }

    fun toggleResetAllDepartments(checked: Boolean) {
        _resetSelection.value = _resetSelection.value.toggleResetAll(checked)
        reanalyzeResetDependencies()
    }

    fun toggleResetDepartment(department: com.example.domain.reset.ResetDepartment, checked: Boolean) {
        _resetSelection.value = _resetSelection.value.toggleDepartment(department, checked)
        reanalyzeResetDependencies()
    }

    fun updateResetSubOption(
        resetLanguageAndTheme: Boolean? = null,
        deleteLocalBackupFiles: Boolean? = null,
        deleteCloudBackupFiles: Boolean? = null,
        clearResetHistoryOnFullReset: Boolean? = null
    ) {
        val cur = _resetSelection.value
        _resetSelection.value = cur.copy(
            resetLanguageAndTheme = resetLanguageAndTheme ?: cur.resetLanguageAndTheme,
            deleteLocalBackupFiles = deleteLocalBackupFiles ?: cur.deleteLocalBackupFiles,
            deleteCloudBackupFiles = deleteCloudBackupFiles ?: cur.deleteCloudBackupFiles,
            clearResetHistoryOnFullReset = clearResetHistoryOnFullReset ?: cur.clearResetHistoryOnFullReset
        )
    }

    fun chooseResetDependencyResolution(
        type: com.example.domain.reset.ResetDependencyType,
        choice: com.example.domain.reset.DependencyResolutionChoice,
        relatedDepartment: com.example.domain.reset.ResetDepartment
    ) {
        _resetSelection.value = _resetSelection.value.withDependencyResolution(type, choice, relatedDepartment)
        reanalyzeResetDependencies()
    }

    private fun reanalyzeResetDependencies() {
        launchSafe(Dispatchers.IO) {
            _resetDependencies.value = resetManager.analyzeDependencies(_resetSelection.value)
        }
    }

    fun prepareResetPlan(onReady: (com.example.domain.reset.ResetPlan) -> Unit = {}) {
        launchSafe(Dispatchers.IO) {
            val plan = resetManager.buildResetPlan(_resetSelection.value, unifiedBackupManager)
            _resetPlan.value = plan
            _resetInventory.value = plan.inventories
            _resetDependencies.value = plan.dependencies
            withContext(Dispatchers.Main) {
                onReady(plan)
            }
        }
    }

    fun executeApprovedReset(onCompleted: (com.example.domain.reset.ResetExecutionReport) -> Unit = {}) {
        val plan = _resetPlan.value ?: return
        launchSafe(Dispatchers.IO) {
            _resetProgress.value = com.example.domain.reset.ResetProgressState(0, 10, "Starting reset...")
            val report = resetManager.executeReset(
                plan = plan,
                unifiedBackupManager = unifiedBackupManager,
                onProgress = { progress -> _resetProgress.value = progress }
            )
            _resetProgress.value = null
            _resetExecutionReport.value = report
            if (report.success) {
                refreshAllModulesAfterReset(plan, report)
            }
            _resetAuditHistory.value = resetManager.auditStore.loadEntries()
            withContext(Dispatchers.Main) {
                onCompleted(report)
            }
        }
    }

    fun clearResetHistoryLog() {
        resetManager.auditStore.clearHistory()
        _resetAuditHistory.value = emptyList()
        showMessage("Reset activity history cleared")
    }

    fun clearResetFlowState() {
        _resetSelection.value = com.example.domain.reset.ResetSelectionState()
        _resetDependencies.value = emptyList()
        _resetPlan.value = null
        _resetProgress.value = null
        _resetExecutionReport.value = null
    }

    private fun refreshAllModulesAfterReset(
        plan: com.example.domain.reset.ResetPlan,
        report: com.example.domain.reset.ResetExecutionReport
    ) {
        val resetSet = report.departmentsReset.toSet()

        if (com.example.domain.reset.ResetDepartment.TRANSACTION_ENTRIES in resetSet) {
            _undoBannerEvent.value = null
            _sharedTextToParse.value = null
            _aiReport.value = null
        }

        if (com.example.domain.reset.ResetDepartment.ACCOUNTS in resetSet) {
            _accountOrderIds.value = emptyList()
            _accountGroupOrder.value = listOf(
                "In hand", "buz & savings ✨📠", "Network 💰", "Network",
                "Banks", "Savings / Investments", "Investments", "Savings", "Cash", "Liabilities", "Other"
            )
            bumpCatalogVersion()
        }
        refreshStarterSampleState()

        if (com.example.domain.reset.ResetDepartment.BUDGETS_AND_ALLOCATION in resetSet) {
            val freshFrameworks = loadFrameworks()
            _frameworks.value = freshFrameworks
            _isUserCustomEvaluatorIncome.value = false
            _allocationPlan.value = IncomeAllocationPlan(
                totalIncome = 0.0,
                selectedFramework = loadSelectedFramework(freshFrameworks)
            )
            _expenseGroups.value = ExpenseGroup.decodeGroups(null)
            _expenseCategoryGroupMap.value = ExpenseGroup.decodeCategoryMap(null)
        }

        if (com.example.domain.reset.ResetDepartment.PLANNER_AND_REMINDERS in resetSet) {
            _pinnedRuleId.value = null
        }

        if (com.example.domain.reset.ResetDepartment.PERSONAL_PREFERENCES in resetSet) {
            _dashboardPrefs.value = loadDashboardPreferences()
            _appearanceLayoutConfig.value = appearanceLayoutPrefs.load()
            _isAnimationsEnabled.value = animationPrefsStore.getBoolean("animations_enabled", true)
            _appMode.value = AppMode.LEARNER
            _widgetConfig.value = widgetPrefs.loadConfig()
            _dataEntryConfig.value = DataEntryPreferences.load(getApplication())
            _quickEntryConfig.value = QuickEntryPreferences.load(getApplication())
            _accountSortMode.value = catalogPrefsStore.getAccountSortMode()
            _journalSortOption.value = JournalSortOption.DEFAULT
            _nextExpenseSortOption.value = NextExpenseSortOption.DEFAULT
            _accountOrderIds.value = emptyList()
            _expenseGroups.value = ExpenseGroup.decodeGroups(null)
            _expenseCategoryGroupMap.value = ExpenseGroup.decodeCategoryMap(null)
            if (plan.selection.resetLanguageAndTheme) {
                _themePreference.value = ThemePreference.SYSTEM
            }
        }

        if (com.example.domain.reset.ResetDepartment.SMS_AUTO_DETECTION in resetSet) {
            _smsSensorConfig.value = smsSensorPrefs.loadConfig()
            _tariffSchedules.value = tariffPrefs.loadSchedules()
            _tariffFeeSettings.value = tariffPrefs.loadFeeSettings()
        }

        if (com.example.domain.reset.ResetDepartment.IMPORT_HISTORY in resetSet) {
            _importMappingProfiles.value = importPreferencesStore.loadProfiles()
        }

        if (com.example.domain.reset.ResetDepartment.BACKUP_AND_RESTORE_INFO in resetSet) {
            _lastBackupTimestamp.value = syncPrefs.getLong("last_backup_timestamp", 0L)
            _isCloudSyncEnabled.value = syncPrefs.getBoolean("cloud_sync_enabled", true)
            unifiedBackupManager.refreshBackups()
            refreshDriveBackupHistory()
        }

        if (com.example.domain.reset.ResetDepartment.AI_ADVISORY_HISTORY in resetSet) {
            _advisorySettings.value = advisoryPrefsStore.loadSettings()
            val freshConv = com.example.domain.advisory.AdvisoryConversation(title = "Financial Chat")
            _advisoryConversations.value = listOf(freshConv)
            _activeAdvisoryConversationId.value = freshConv.id
            _activeRoutineSession.value = null
            _aiReport.value = null
        }

        launchSafe(Dispatchers.IO) {
            _resetInventory.value = resetManager.inspectInventory(unifiedBackupManager)
        }
    }

    override fun onCleared() {
        aiReportJob?.cancel()
        advisoryChatJob?.cancel()
        widgetUpdateJob?.cancel()
        super.onCleared()
    }
}
