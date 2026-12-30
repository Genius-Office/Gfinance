package com.example.domain

import android.content.Context
import android.content.SharedPreferences

class WidgetPreferences(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("widget_config_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): WidgetConfig {
        val isEnabled = prefs.getBoolean("widget_enabled", true)
        val showInApp = prefs.getBoolean("widget_show_in_app", true)
        val transparency = prefs.getInt("widget_transparency", 90).coerceIn(20, 100)
        val iconId = prefs.getString("widget_icon_id", "plus") ?: "plus"
        val colorName = prefs.getString("widget_color_theme", WidgetGreenColor.FOREST_GREEN.name) ?: WidgetGreenColor.FOREST_GREEN.name
        val colorTheme = try { WidgetGreenColor.valueOf(colorName) } catch (_: Exception) { WidgetGreenColor.FOREST_GREEN }
        val customColorHex = prefs.getLong("widget_custom_color_hex", 0xFF1E3A8A)
        val sizeName = prefs.getString("widget_button_size", WidgetButtonSize.STANDARD.name) ?: WidgetButtonSize.STANDARD.name
        val buttonSize = try { WidgetButtonSize.valueOf(sizeName) } catch (_: Exception) { WidgetButtonSize.STANDARD }

        val defaultAccId = prefs.getLong("widget_default_account_id", 0L)
        val defaultAccName = prefs.getString("widget_default_account_name", "Default Account") ?: "Default Account"
        val defaultCatId = prefs.getLong("widget_default_category_id", 0L)
        val defaultCatName = prefs.getString("widget_default_category_name", "General") ?: "General"
        val defaultType = prefs.getString("widget_default_entry_type", "EXPENSE") ?: "EXPENSE"
        val showPresets = prefs.getBoolean("widget_show_presets", true)
        val haptics = prefs.getBoolean("widget_haptics", true)
        val defaultNote = prefs.getString("widget_default_note", "Daily Expense") ?: "Daily Expense"
        val useDefaultNote = prefs.getBoolean("widget_use_default_note", false)

        return WidgetConfig(
            isEnabled = isEnabled,
            showInAppFloatingButton = showInApp,
            transparencyPercent = transparency,
            selectedIconId = iconId,
            colorTheme = colorTheme,
            customColorHex = (customColorHex and 0x00FFFFFFL) or 0xFF000000L,
            buttonSize = buttonSize,
            defaultAccountId = defaultAccId,
            defaultAccountName = defaultAccName,
            defaultCategoryId = defaultCatId,
            defaultCategoryName = defaultCatName,
            defaultEntryType = defaultType,
            showQuickAmountPresets = showPresets,
            enableHapticFeedback = haptics,
            defaultNote = defaultNote,
            useDefaultNote = useDefaultNote
        )
    }

    fun saveConfig(config: WidgetConfig) {
        prefs.edit()
            .putBoolean("widget_enabled", config.isEnabled)
            .putBoolean("widget_show_in_app", config.showInAppFloatingButton)
            .putInt("widget_transparency", config.transparencyPercent)
            .putString("widget_icon_id", config.selectedIconId)
            .putString("widget_color_theme", config.colorTheme.name)
            .putLong("widget_custom_color_hex", config.customColorHex)
            .putString("widget_button_size", config.buttonSize.name)
            .putLong("widget_default_account_id", config.defaultAccountId)
            .putString("widget_default_account_name", config.defaultAccountName)
            .putLong("widget_default_category_id", config.defaultCategoryId)
            .putString("widget_default_category_name", config.defaultCategoryName)
            .putString("widget_default_entry_type", config.defaultEntryType)
            .putBoolean("widget_show_presets", config.showQuickAmountPresets)
            .putBoolean("widget_haptics", config.enableHapticFeedback)
            .putString("widget_default_note", config.defaultNote)
            .putBoolean("widget_use_default_note", config.useDefaultNote)
            .apply()
    }
}
