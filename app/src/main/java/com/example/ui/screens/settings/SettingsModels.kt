package com.example.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

/**
 * Settings sections available in the Settings Portal.
 * Each entry holds @StringRes IDs for localized display plus English fallback keys.
 */
enum class SettingsSection(
    val title: String,
    val subtitle: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    val icon: ImageVector,
    val testTag: String
) {
    DEFAULT_BASE_CURRENCY(
        title = "Default Base Currency",
        subtitle = "Primary currency, formatting & live conversion calculator",
        titleRes = R.string.setting_currency_title,
        subtitleRes = R.string.setting_currency_sub,
        icon = Icons.Default.Paid,
        testTag = "setting_item_default_base_currency"
    ),
    APP_MODE(
        title = "App Mode (Learner vs Pro)",
        subtitle = "Switch between explanatory Learner mode and sleek Pro mode",
        titleRes = R.string.setting_app_mode_title,
        subtitleRes = R.string.setting_app_mode_sub,
        icon = Icons.Default.Tune,
        testTag = "setting_item_app_mode"
    ),
    DATA_ENTRY_SETTINGS(
        title = "Data Entry Settings",
        subtitle = "Section layout, defaults, suggestions, quick amounts & Group Recording",
        titleRes = R.string.setting_data_entry_title,
        subtitleRes = R.string.setting_data_entry_sub,
        icon = Icons.AutoMirrored.Filled.PlaylistAddCheck,
        testTag = "setting_item_data_entry_settings"
    ),
    WIDGET_CUSTOMIZATION(
        title = "Widget & Quick Entry Button",
        subtitle = "Green floating button, transparency, finance & lifestyle icons, default account & category",
        titleRes = R.string.setting_widget_title,
        subtitleRes = R.string.setting_widget_sub,
        icon = Icons.Default.Widgets,
        testTag = "setting_item_widget_customization"
    ),
    AUTO_ENTRIES_SMS_SENSOR(
        title = "Auto Entries Feed & SMS Sensor",
        subtitle = "Auto-detect bank & mobile money SMS, Income/Expense, sender/receiver, amount, whitelist & triggers",
        titleRes = R.string.setting_sms_title,
        subtitleRes = R.string.setting_sms_sub,
        icon = Icons.Default.Sms,
        testTag = "setting_item_auto_entries_sms_sensor"
    ),
    ACCOUNTS_AND_CATEGORIES(
        title = "Accounts & Categories",
        subtitle = "Manage accounts, expense & income categories — reorder, edit, hide, merge & delete safely",
        titleRes = R.string.setting_accounts_cats_title,
        subtitleRes = R.string.setting_accounts_cats_sub,
        icon = Icons.Default.AccountBalanceWallet,
        testTag = "setting_item_accounts_categories"
    ),
    ACCOUNTS_AND_GROUPINGS(
        title = "Accounts & Groupings",
        subtitle = "Portfolios, Banks, Mobile Money, Cash & internal transfers",
        titleRes = R.string.setting_accounts_groupings_title,
        subtitleRes = R.string.setting_accounts_groupings_sub,
        icon = Icons.Default.AccountBalance,
        testTag = "setting_item_accounts_groupings"
    ),
    ALLOCATION_AND_STRATEGY_FRAMEWORK(
        title = "Allocation and Strategy Framework",
        subtitle = "50/30/20, custom rules, hierarchical groups & subdivisions",
        titleRes = R.string.setting_allocation_title,
        subtitleRes = R.string.setting_allocation_sub,
        icon = Icons.Default.AccountTree,
        testTag = "setting_item_allocation_strategy_framework"
    ),
    CATEGORIES_AND_SUB_CATEGORIES(
        title = "Categories and Sub Categories",
        subtitle = "Expense & income categories, custom subcategories",
        titleRes = R.string.setting_categories_sub_title,
        subtitleRes = R.string.setting_categories_sub_sub,
        icon = Icons.Default.Category,
        testTag = "setting_item_categories_subcategories"
    ),
    TRANSFER_RATES_GUIDE_AND_AI(
        title = "Transfer Rates Guide & AI",
        subtitle = "Carrier fee guides, tariff tables, AI summaries & calculator",
        titleRes = R.string.setting_tariffs_title,
        subtitleRes = R.string.setting_tariffs_sub,
        icon = Icons.Default.AutoAwesome,
        testTag = "setting_item_transfer_rates_guide_ai"
    ),
    LANGUAGE_SETTINGS(
        title = "Language Settings",
        subtitle = "App language, Option 2: Swahili (Kiswahili) & other languages",
        titleRes = R.string.setting_language_title,
        subtitleRes = R.string.setting_language_sub,
        icon = Icons.Default.Language,
        testTag = "setting_item_language_settings"
    ),
    SECURITY_AND_APP_LOCK(
        title = "Security & Privacy",
        subtitle = "App Lock, PIN code, Biometrics, Privacy Screen & AI Cloud Consent",
        titleRes = R.string.setting_security_title,
        subtitleRes = R.string.setting_security_sub,
        icon = Icons.Default.Lock,
        testTag = "setting_item_security_app_lock"
    ),
    APPEARANCE_LAYOUT(
        title = "Appearance & Layout",
        subtitle = "Bottom tab count (5, 6 or 7), dashboard cards, shortcuts & drag order",
        titleRes = R.string.setting_layout_title,
        subtitleRes = R.string.setting_layout_sub,
        icon = Icons.Default.DashboardCustomize,
        testTag = "setting_item_appearance_layout"
    ),
    ANIMATIONS_AND_VISUAL_EFFECTS(
        title = "Appearance, Theme & Motion",
        subtitle = "Dark/Light/System theme mode, sync animations & chart motion",
        titleRes = R.string.setting_theme_motion_title,
        subtitleRes = R.string.setting_theme_motion_sub,
        icon = Icons.Default.Animation,
        testTag = "setting_item_animations_visual_effects"
    ),
    ENTRY_REMINDERS(
        title = "Daily Entry Reminders",
        subtitle = "Set scheduled reminder time & frequency to fill income & expense records",
        titleRes = R.string.setting_reminders_title,
        subtitleRes = R.string.setting_reminders_sub,
        icon = Icons.Default.NotificationsActive,
        testTag = "setting_item_entry_reminders"
    ),
    BACKUP_AND_RESTORE(
        title = "Backup & Restore",
        subtitle = "Export and import financial data, Google Drive cloud backup, AES-256 encryption & lost-device recovery",
        titleRes = R.string.setting_backup_title,
        subtitleRes = R.string.setting_backup_sub,
        icon = Icons.Default.Backup,
        testTag = "setting_item_backup_restore"
    ),
    RESET_AND_FRESH_START(
        title = "Reset & Fresh Start",
        subtitle = "Clear selected personal financial data and application records to start afresh. Choose exactly what you want to reset.",
        titleRes = R.string.setting_reset_title,
        subtitleRes = R.string.setting_reset_sub,
        icon = Icons.Default.RestartAlt,
        testTag = "setting_item_reset_fresh_start"
    )
}
