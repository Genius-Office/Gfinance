package com.example.domain.reset

import androidx.annotation.StringRes
import com.example.R
import java.util.UUID

/**
 * Logical grouping of resettable departments inside Settings -> Data Management -> Reset & Fresh Start.
 */
enum class ResetSectionGroup(
    val code: String,
    val title: String,
    val subtitle: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int
) {
    FINANCIAL_RECORDS(
        code = "A",
        title = "Financial Records",
        subtitle = "Transactions, accounts, budgets, allocation rules, and financial goals",
        titleRes = R.string.reset_grp_financial,
        subtitleRes = R.string.reset_grp_financial_sub
    ),
    PERSONAL_TRACKING(
        code = "B",
        title = "Personal Development & Tracking",
        subtitle = "Milestones, habits, planner notes, reminders, and upcoming bills",
        titleRes = R.string.reset_grp_personal,
        subtitleRes = R.string.reset_grp_personal_sub
    ),
    CUSTOMISATION_SETTINGS(
        code = "C",
        title = "Customisation & Personal Settings",
        subtitle = "Custom categories, saved descriptions, display preferences, and SMS detection rules",
        titleRes = R.string.reset_grp_custom,
        subtitleRes = R.string.reset_grp_custom_sub
    ),
    DATA_MANAGEMENT(
        code = "D",
        title = "Data Management",
        subtitle = "Import history, backup settings, and AI Financial Advisory conversations",
        titleRes = R.string.reset_grp_data,
        subtitleRes = R.string.reset_grp_data_sub
    )
}

/**
 * Every individually selectable reset department across GFinance.
 */
enum class ResetDepartment(
    val group: ResetSectionGroup,
    val title: String,
    val shortDescription: String,
    val willDeleteItems: List<String>,
    val willPreserveItems: List<String>,
    @param:StringRes val titleRes: Int
) {
    TRANSACTION_ENTRIES(
        group = ResetSectionGroup.FINANCIAL_RECORDS,
        title = "Transaction Entries",
        shortDescription = "Deletes all recorded expenses, incomes, transfers, receipts, and imported transaction entries.",
        willDeleteItems = listOf(
            "All recorded expenses, incomes, transfers, and group entries",
            "Historical transaction records and imported entries",
            "Attached receipt photo files and imported metadata",
            "Transaction notes, SMS tags, and reference codes"
        ),
        willPreserveItems = listOf(
            "Default expense & income categories and subcategories",
            "Essential transaction recording system structures",
            "Surviving account balances recalculated cleanly to opening values"
        ),
        titleRes = R.string.reset_dept_transactions
    ),
    ACCOUNTS(
        group = ResetSectionGroup.FINANCIAL_RECORDS,
        title = "Accounts",
        shortDescription = "Deletes user-created accounts and resets default GFinance accounts to fresh opening balances.",
        willDeleteItems = listOf(
            "User-created accounts and custom account names/descriptions",
            "Custom account hidden/wealth-exclusion settings and ordering",
            "Account-specific balances reset to default 0.00 fresh-start values"
        ),
        willPreserveItems = listOf(
            "GFinance's 5 essential default accounts (Banks, Savings, Mobile Money, Investments, Cash)",
            "Required account types, groups, and system identifiers"
        ),
        titleRes = R.string.reset_dept_accounts
    ),
    BUDGETS_AND_ALLOCATION(
        group = ResetSectionGroup.FINANCIAL_RECORDS,
        title = "Budgets & Income Allocation",
        shortDescription = "Clears monthly/yearly budgets and restores the default 50/30/20 allocation framework.",
        willDeleteItems = listOf(
            "User-created monthly and yearly budget limits & alert thresholds",
            "Custom income allocation frameworks and target percentages",
            "Custom allocation groups, subdivisions, and evaluator presets"
        ),
        willPreserveItems = listOf(
            "Default 50/30/20 allocation framework templates & buckets",
            "Built-in budgeting and allocation evaluation engine"
        ),
        titleRes = R.string.reset_dept_budgets
    ),
    FINANCIAL_GOALS_INVESTMENTS(
        group = ResetSectionGroup.FINANCIAL_RECORDS,
        title = "Financial Goals & Investments",
        shortDescription = "Clears savings & investment goals, targets, progress trends, and sub-tasks.",
        willDeleteItems = listOf(
            "User-created savings goals and investment goals",
            "Goal targets, progress percentages, sub-tasks, and trend history",
            "Goal-specific notes and linked account associations"
        ),
        willPreserveItems = listOf(
            "Goals & Investments tracking module",
            "Account balances (unless Accounts or Transactions are also reset)"
        ),
        titleRes = R.string.reset_dept_goals
    ),
    MILESTONES_AND_HABITS(
        group = ResetSectionGroup.PERSONAL_TRACKING,
        title = "Milestones & Habits",
        shortDescription = "Clears personal life milestones, habits, daily completion logs, streaks, and achievements.",
        willDeleteItems = listOf(
            "User-created personal milestones and milestone sub-tasks",
            "Habit definitions, daily completion logs, and active/best streaks",
            "Achievement and celebration progress history"
        ),
        willPreserveItems = listOf(
            "Milestones & Habits tracking module",
            "Built-in habit categories and scheduling templates"
        ),
        titleRes = R.string.reset_dept_milestones
    ),
    PLANNER_AND_REMINDERS(
        group = ResetSectionGroup.PERSONAL_TRACKING,
        title = "Planner & Reminders",
        shortDescription = "Clears personal notes, reminders, pinned money rules, and custom upcoming expense schedules.",
        willDeleteItems = listOf(
            "Personal financial notes, bookmarks, and pinned money rules",
            "User-created reminders and reminder completion history",
            "Custom recurring / upcoming expense schedules and daily reminder time"
        ),
        willPreserveItems = listOf(
            "Planner & Reminder notification engine",
            "Default reminder capabilities and alarm channels"
        ),
        titleRes = R.string.reset_dept_planner
    ),
    CUSTOM_CATEGORIES(
        group = ResetSectionGroup.CUSTOMISATION_SETTINGS,
        title = "Custom Categories & Subcategories",
        shortDescription = "Removes user-created expense/income categories, custom subcategories, and custom category order.",
        willDeleteItems = listOf(
            "User-created expense and income categories",
            "User-created subcategories added to custom or standard categories",
            "Custom category and subcategory drag-sort arrangements"
        ),
        willPreserveItems = listOf(
            "All built-in GFinance default expense & income categories",
            "All built-in default subcategories and system category identifiers"
        ),
        titleRes = R.string.reset_dept_custom_cats
    ),
    CUSTOM_DESCRIPTIONS(
        group = ResetSectionGroup.CUSTOMISATION_SETTINGS,
        title = "Custom Descriptions & Saved Phrases",
        shortDescription = "Removes saved custom description words, quick phrases, and personal text templates.",
        willDeleteItems = listOf(
            "User-created saved description words and phrases",
            "Custom description category groups and personal shortcuts"
        ),
        willPreserveItems = listOf(
            "Built-in curated system descriptions and default suggestions"
        ),
        titleRes = R.string.reset_dept_descriptions
    ),
    PERSONAL_PREFERENCES(
        group = ResetSectionGroup.CUSTOMISATION_SETTINGS,
        title = "Personal Application Preferences",
        shortDescription = "Restores dashboard layout, tab count, sort filters, shortcuts, and widget configuration.",
        willDeleteItems = listOf(
            "Custom dashboard card visibility and arrangement order",
            "Bottom tab count, journal/planner sort preferences, and visual evaluator filters",
            "Quick-entry widget appearance, data-entry layout tweaks, and motion settings"
        ),
        willPreserveItems = listOf(
            "Current Language and Light/Dark Theme (unless explicitly selected below)",
            "App Lock, PIN/Biometrics, Base Currency, and core compatibility configs"
        ),
        titleRes = R.string.reset_dept_prefs
    ),
    SMS_AUTO_DETECTION(
        group = ResetSectionGroup.CUSTOMISATION_SETTINGS,
        title = "SMS Auto-Detection Configuration",
        shortDescription = "Resets custom SMS senders, keywords, thresholds, merchant memory, and sender-to-account mappings.",
        willDeleteItems = listOf(
            "Custom trusted SMS senders and required detection keywords",
            "User-defined minimum amount thresholds and pending SMS review queue",
            "Learned merchant-to-category memory and custom sender-to-account mappings",
            "Custom transfer rate guides and tariff schedule overrides"
        ),
        willPreserveItems = listOf(
            "SMS detection engine and built-in Tanzania/bank preset sender lists",
            "Default income/expense detection rules and Android permission handling"
        ),
        titleRes = R.string.reset_dept_sms
    ),
    IMPORT_HISTORY(
        group = ResetSectionGroup.DATA_MANAGEMENT,
        title = "Import History",
        shortDescription = "Clears past import batch logs, reports, and saved column/account mapping profiles.",
        willDeleteItems = listOf(
            "Previous import batch history and import validation reports",
            "Saved reusable import mapping profiles",
            "Remembered import account and category mapping shortcuts"
        ),
        willPreserveItems = listOf(
            "Previously imported transactions (unless Transaction Entries is also selected)",
            "Intelligent Import Wizard and all format parsers (.mmbak, .xlsx, .json, .csv)"
        ),
        titleRes = R.string.reset_dept_import
    ),
    BACKUP_AND_RESTORE_INFO(
        group = ResetSectionGroup.DATA_MANAGEMENT,
        title = "Backup & Restore Information",
        shortDescription = "Clears local backup logs and schedule settings without deleting backup files unless chosen below.",
        willDeleteItems = listOf(
            "Saved auto-backup schedule preferences and backup status history",
            "Local backup history metadata and sync timestamps",
            "Local/Cloud backup files ONLY if explicitly checked in the protected options below"
        ),
        willPreserveItems = listOf(
            "Existing local backup files on device (protected by default)",
            "Existing encrypted Google Drive cloud backups (protected by default)",
            "Backup & Restore engine and encryption capabilities"
        ),
        titleRes = R.string.reset_dept_backup
    ),
    AI_ADVISORY_HISTORY(
        group = ResetSectionGroup.DATA_MANAGEMENT,
        title = "AI Financial Advisory History",
        shortDescription = "Clears saved AI chat conversations, advisor preference memory, and advisory feedback history.",
        willDeleteItems = listOf(
            "Saved AI Advisory chat conversations and past reports",
            "Stored advisor preference memory and daily cloud counter",
            "Submitted advisory feedback logs"
        ),
        willPreserveItems = listOf(
            "AI Advisory chat functionality and grounded analytical engine",
            "Firebase AI Logic & App Check integration"
        ),
        titleRes = R.string.reset_dept_ai
    );

    companion object {
        val allSet: Set<ResetDepartment> = entries.toSet()
    }
}

/**
 * Live record inventory for one resettable department.
 */
data class DepartmentInventory(
    val department: ResetDepartment,
    val estimatedRecordCount: Int,
    val countLabel: String,
    val detailLines: List<String> = emptyList(),
    val protectedExtraCount: Int = 0,
    val protectedExtraLabel: String = ""
)

/**
 * Known cross-department integrity dependencies detected before reset.
 */
enum class ResetDependencyType {
    ACCOUNTS_WITH_SURVIVING_TRANSACTIONS,
    CUSTOM_CATEGORIES_WITH_SURVIVING_TRANSACTIONS,
    TRANSACTIONS_WITH_SURVIVING_GOALS,
    ACCOUNTS_WITH_SURVIVING_GOALS,
    GOALS_WITH_SURVIVING_REMINDERS
}

enum class DependencyResolutionChoice(val label: String) {
    PRESERVE_REFERENCED("Preserve referenced records"),
    INCLUDE_DEPENDENT_DEPARTMENT("Also include dependent department"),
    UNLINK_OR_KEEP_SAFELY("Unlink references safely & keep records"),
    RESET_LINKED_GOAL_PROGRESS("Reset goal progress to 0 & keep goals")
}

data class ResetDependencyWarning(
    val type: ResetDependencyType,
    val title: String,
    val explanation: String,
    val affectedCount: Int,
    val relatedDepartment: ResetDepartment,
    val recommendedChoice: DependencyResolutionChoice,
    val availableChoices: List<DependencyResolutionChoice>
)

/**
 * Live user selection state on the Reset & Fresh Start screen.
 */
data class ResetSelectionState(
    val selectedDepartments: Set<ResetDepartment> = emptySet(),
    val resetLanguageAndTheme: Boolean = false,
    val deleteLocalBackupFiles: Boolean = false,
    val deleteCloudBackupFiles: Boolean = false,
    val clearResetHistoryOnFullReset: Boolean = false,
    val dependencyResolutions: Map<ResetDependencyType, DependencyResolutionChoice> = emptyMap()
) {
    val isResetAllSelected: Boolean
        get() = selectedDepartments.size == ResetDepartment.entries.size

    val hasAnySelection: Boolean
        get() = selectedDepartments.isNotEmpty()

    fun toggleResetAll(checked: Boolean): ResetSelectionState {
        return if (checked) {
            // Reset All selects every resettable department while keeping local/cloud backup file
            // deletion strictly protected (OFF) unless explicitly enabled by the user.
            copy(selectedDepartments = ResetDepartment.allSet)
        } else {
            copy(
                selectedDepartments = emptySet(),
                resetLanguageAndTheme = false,
                deleteLocalBackupFiles = false,
                deleteCloudBackupFiles = false,
                clearResetHistoryOnFullReset = false,
                dependencyResolutions = emptyMap()
            )
        }
    }

    fun toggleDepartment(department: ResetDepartment, checked: Boolean): ResetSelectionState {
        val updated = if (checked) {
            selectedDepartments + department
        } else {
            selectedDepartments - department
        }
        return copy(
            selectedDepartments = updated,
            resetLanguageAndTheme = if (ResetDepartment.PERSONAL_PREFERENCES in updated) resetLanguageAndTheme else false,
            deleteLocalBackupFiles = if (ResetDepartment.BACKUP_AND_RESTORE_INFO in updated) deleteLocalBackupFiles else false,
            deleteCloudBackupFiles = if (ResetDepartment.BACKUP_AND_RESTORE_INFO in updated) deleteCloudBackupFiles else false,
            clearResetHistoryOnFullReset = if (updated.size == ResetDepartment.entries.size) clearResetHistoryOnFullReset else false
        )
    }

    fun withDependencyResolution(
        type: ResetDependencyType,
        choice: DependencyResolutionChoice,
        relatedDepartment: ResetDepartment
    ): ResetSelectionState {
        val nextResolutions = dependencyResolutions + (type to choice)
        val nextDepts = if (choice == DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT) {
            selectedDepartments + relatedDepartment
        } else {
            selectedDepartments
        }
        return copy(
            selectedDepartments = nextDepts,
            dependencyResolutions = nextResolutions
        )
    }
}

/**
 * Structured, validated plan shown on the Review & Confirmation steps and passed to ResetManager.executeReset().
 */
data class ResetPlan(
    val planId: String = UUID.randomUUID().toString(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val selection: ResetSelectionState,
    val inventories: Map<ResetDepartment, DepartmentInventory>,
    val dependencies: List<ResetDependencyWarning>,
    val estimatedTotalRecords: Int,
    val expectedOutcomeSummary: String
) {
    val isFullReset: Boolean
        get() = selection.isResetAllSelected

    val requiredConfirmationPhrase: String
        get() = if (isFullReset) "RESET ALL" else "RESET"
}

/**
 * Progress updates emitted during atomic reset execution.
 */
data class ResetProgressState(
    val stepIndex: Int,
    val totalSteps: Int,
    val message: String
) {
    val fraction: Float
        get() = if (totalSteps <= 0) 0f else (stepIndex.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
}

/**
 * Final report displayed on the Post-Reset completion screen.
 */
data class ResetExecutionReport(
    val success: Boolean,
    val isFullReset: Boolean,
    val completedAtMillis: Long = System.currentTimeMillis(),
    val departmentsReset: List<ResetDepartment>,
    val deletedCountsByDepartment: Map<ResetDepartment, Int>,
    val totalRecordsDeleted: Int,
    val defaultAccountsCount: Int,
    val defaultCategoriesCount: Int,
    val preservedReferencedAccountsCount: Int = 0,
    val preservedReferencedCategoriesCount: Int = 0,
    val localBackupFilesDeleted: Int = 0,
    val cloudBackupFilesDeleted: Int = 0,
    val recoveryCheckpointCreated: Boolean = false,
    val restoredFromCheckpointOnFailure: Boolean = false,
    val integrityVerified: Boolean = false,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Privacy-safe lightweight audit record (never contains financial titles, notes, or amounts).
 */
data class ResetAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val isFullReset: Boolean,
    val departmentTitles: List<String>,
    val totalRecordsAffected: Int,
    val status: String, // "COMPLETED", "FAILED_ROLLED_BACK"
    val note: String = ""
)
