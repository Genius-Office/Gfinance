package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Supported Languages in GFinance.
 * Option 1: English (Default)
 * Option 2: Swahili (Kiswahili) — full app localization via res/values-sw/strings.xml
 * Followed by additional international & regional languages (falling back to English
 * with Arabic RTL layout support).
 */
enum class AppLanguage(
    val code: String,
    val title: String,
    val nativeName: String,
    val subtitle: String,
    val flag: String,
    val orderIndex: Int,
    val sampleGreeting: String,
    val regionLabel: String
) {
    ENGLISH(
        code = "en",
        title = "English",
        nativeName = "English",
        subtitle = "Option 1 • Default system language (Global)",
        flag = "🇺🇸",
        orderIndex = 1,
        sampleGreeting = "Welcome to GFinance - Financial intelligence at your fingertips.",
        regionLabel = "Global / North America / Europe"
    ),
    SWAHILI(
        code = "sw",
        title = "Swahili",
        nativeName = "Kiswahili",
        subtitle = "Option 2 • Lugha ya Kiswahili (Afrika Mashariki)",
        flag = "🇹🇿",
        orderIndex = 2,
        sampleGreeting = "Karibu GFinance - Mfumo rahisi wa kusimamia pesa, bajeti na akiba.",
        regionLabel = "Afrika Mashariki (Tanzania, Kenya, Uganda, Rwanda, DRC)"
    ),
    FRENCH(
        code = "fr",
        title = "French",
        nativeName = "Français",
        subtitle = "Option 3 • Langue française (Europe, Canada & Afrique)",
        flag = "🇫🇷",
        orderIndex = 3,
        sampleGreeting = "Bienvenue sur GFinance - Gestion financière intelligente.",
        regionLabel = "Europe, Canada & Afrique francophone"
    ),
    SPANISH(
        code = "es",
        title = "Spanish",
        nativeName = "Español",
        subtitle = "Option 4 • Idioma español (España & América Latina)",
        flag = "🇪🇸",
        orderIndex = 4,
        sampleGreeting = "Bienvenido a GFinance - Control total de tus finanzas.",
        regionLabel = "España & América Latina"
    ),
    ARABIC(
        code = "ar",
        title = "Arabic",
        nativeName = "العربية",
        subtitle = "Option 5 • اللغة العربية (الشرق الأوسط وشمال أفريقيا)",
        flag = "🇸🇦",
        orderIndex = 5,
        sampleGreeting = "مرحبًا بك في GFinance - إدارة مالية ذكية وموثوقة.",
        regionLabel = "الشرق الأوسط وشمال أفريقيا"
    ),
    GERMAN(
        code = "de",
        title = "German",
        nativeName = "Deutsch",
        subtitle = "Option 6 • Deutsche Sprache (Deutschland, Österreich, Schweiz)",
        flag = "🇩🇪",
        orderIndex = 6,
        sampleGreeting = "Willkommen bei GFinance - Ihre intelligente Finanzverwaltung.",
        regionLabel = "Deutschland, Österreich & Schweiz"
    ),
    PORTUGUESE(
        code = "pt",
        title = "Portuguese",
        nativeName = "Português",
        subtitle = "Option 7 • Língua portuguesa (Brasil, Moçambique, Angola)",
        flag = "🇧🇷",
        orderIndex = 7,
        sampleGreeting = "Bem-vindo ao GFinance - Gestão financeira inteligente e segura.",
        regionLabel = "Brasil, Moçambique, Angola & Portugal"
    ),
    HINDI(
        code = "hi",
        title = "Hindi",
        nativeName = "हिन्दी",
        subtitle = "Option 8 • मानक हिन्दी (भारत)",
        flag = "🇮🇳",
        orderIndex = 8,
        sampleGreeting = "GFinance में आपका स्वागत है - आपका व्यक्तिगत वित्तीय प्रबंधक।",
        regionLabel = "भारत (India)"
    ),
    CHINESE(
        code = "zh",
        title = "Chinese (Simplified)",
        nativeName = "简体中文",
        subtitle = "Option 9 • 简体中文 (全球)",
        flag = "🇨🇳",
        orderIndex = 9,
        sampleGreeting = "欢迎来到 GFinance - 智能财务与预算管理系统。",
        regionLabel = "中国及全球华人社区"
    );

    companion object {
        fun fromCode(code: String?): AppLanguage {
            if (code.isNullOrBlank()) return ENGLISH
            val base = code.trim().substringBefore('-').substringBefore('_')
            return entries.firstOrNull { it.code.equals(base, ignoreCase = true) } ?: ENGLISH
        }
    }
}

/**
 * Glossary item for financial phrases in English & Swahili.
 */
data class FinancialGlossaryItem(
    val termKey: String,
    val englishTerm: String,
    val swahiliTerm: String,
    val swahiliExplanation: String,
    val englishExplanation: String,
    val category: String
)

/**
 * Centralized Android Per-App Language & Localization Service.
 *
 * - Single source of truth for English & Kiswahili UI strings: res/values/strings.xml and
 *   res/values-sw/strings.xml, applied via AppCompatDelegate.setApplicationLocales().
 * - Persists selected language code in SharedPreferences alongside AppCompat's per-app locale
 *   storage so receivers, widgets, and background jobs resolve localized resources on API 24-36.
 * - Preserves the additional 7 listed languages (falling back to English, Arabic RTL kept).
 * - Formats dates with Swahili month/day names when Kiswahili is active while keeping currency
 *   and numeric formatting unchanged.
 */
object LanguageService {
    private const val PREFS_NAME = "gfinance_language_prefs"
    private const val KEY_LANG_CODE = "selected_language_code"

    private val _currentLanguage = MutableStateFlow(AppLanguage.ENGLISH)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    @Volatile
    private var sharedPreferences: SharedPreferences? = null
    private val initLock = Any()

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        val prefs = sharedPreferences ?: synchronized(initLock) {
            sharedPreferences ?: appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also {
                sharedPreferences = it
            }
        }

        // Prefer Android system per-app locale if already set (e.g. from Android 13+ App Languages)
        val systemAppLocaleCode = runCatching {
            val locales = AppCompatDelegate.getApplicationLocales()
            if (!locales.isEmpty) locales[0]?.language else null
        }.getOrNull()

        val savedCode = prefs.getString(KEY_LANG_CODE, null)
        val resolved = when {
            !systemAppLocaleCode.isNullOrBlank() -> AppLanguage.fromCode(systemAppLocaleCode)
            !savedCode.isNullOrBlank() -> AppLanguage.fromCode(savedCode)
            else -> AppLanguage.ENGLISH
        }

        if (savedCode != resolved.code) {
            prefs.edit().putString(KEY_LANG_CODE, resolved.code).apply()
        }
        _currentLanguage.value = resolved
        applyProcessLocale(resolved)

        // Ensure AppCompat per-app locales match saved preference on API 24-32
        if (systemAppLocaleCode.isNullOrBlank() && resolved != AppLanguage.ENGLISH) {
            applyAppCompatLocales(resolved)
        }
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val previous = _currentLanguage.value
        _currentLanguage.value = language
        val appCtx = context.applicationContext ?: context
        val prefs = sharedPreferences ?: synchronized(initLock) {
            sharedPreferences ?: appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also {
                sharedPreferences = it
            }
        }
        prefs.edit().putString(KEY_LANG_CODE, language.code).apply()
        applyProcessLocale(language)
        if (previous != language || getAppliedAppCompatLocaleCode() != language.code) {
            applyAppCompatLocales(language)
        }
    }

    private fun getAppliedAppCompatLocaleCode(): String? = runCatching {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (!locales.isEmpty) locales[0]?.language else null
    }.getOrNull()

    private fun applyProcessLocale(language: AppLanguage) {
        runCatching {
            Locale.setDefault(localeFor(language))
        }
    }

    private fun applyAppCompatLocales(language: AppLanguage) {
        val locales = LocaleListCompat.forLanguageTags(language.code)
        runCatching {
            val mainLooper = Looper.getMainLooper()
            if (mainLooper == null || Looper.myLooper() == mainLooper) {
                AppCompatDelegate.setApplicationLocales(locales)
            } else {
                Handler(mainLooper).post {
                    runCatching { AppCompatDelegate.setApplicationLocales(locales) }
                }
            }
        }
    }

    /**
     * Returns the Locale used for dates and Android resource resolution.
     * Swahili uses sw-TZ so month/day names appear in everyday Tanzanian Swahili.
     */
    fun localeFor(language: AppLanguage = _currentLanguage.value): Locale = when (language) {
        AppLanguage.SWAHILI -> Locale.forLanguageTag("sw-TZ")
        AppLanguage.ENGLISH -> Locale.US
        else -> Locale.forLanguageTag(language.code)
    }

    /**
     * Returns a Context configured with the chosen app language so widgets, BroadcastReceivers,
     * JobServices, notifications, and ViewModel toasts always resolve res/values-sw/strings.xml
     * vs res/values/strings.xml on every Android version (API 24-36).
     */
    fun localizedContext(context: Context, language: AppLanguage = _currentLanguage.value): Context {
        return runCatching {
            val config = Configuration(context.resources.configuration)
            val targetLocale = when (language) {
                AppLanguage.SWAHILI -> Locale.forLanguageTag("sw")
                AppLanguage.ENGLISH -> Locale.ENGLISH
                else -> Locale.forLanguageTag(language.code)
            }
            config.setLocale(targetLocale)
            config.setLayoutDirection(targetLocale)
            context.createConfigurationContext(config)
        }.getOrElse { context }
    }

    fun getLocalizedString(
        context: Context,
        @StringRes resId: Int,
        vararg args: Any,
        language: AppLanguage = _currentLanguage.value
    ): String {
        val locCtx = localizedContext(context, language)
        return if (args.isEmpty()) locCtx.getString(resId) else locCtx.getString(resId, *args)
    }

    fun getLocalizedQuantityString(
        context: Context,
        @PluralsRes resId: Int,
        quantity: Int,
        vararg args: Any,
        language: AppLanguage = _currentLanguage.value
    ): String {
        val locCtx = localizedContext(context, language)
        return if (args.isEmpty()) {
            locCtx.resources.getQuantityString(resId, quantity, quantity)
        } else {
            locCtx.resources.getQuantityString(resId, quantity, *args)
        }
    }

    /**
     * Formats a date using localized month/day names (Swahili when Kiswahili is active)
     * while keeping numeric/currency formatting consistent elsewhere.
     */
    fun formatLocalizedDate(
        millis: Long,
        pattern: String,
        language: AppLanguage = _currentLanguage.value
    ): String {
        val dateLocale = when (language) {
            AppLanguage.SWAHILI -> Locale.forLanguageTag("sw-TZ")
            else -> Locale.US
        }
        return SimpleDateFormat(pattern, dateLocale).format(Date(millis))
    }

    /**
     * Resolves a navigation label for all 9 supported languages:
     * - English & Kiswahili come strictly from Android XML resources (single source of truth).
     * - Other 7 languages keep their existing translated labels (falling back to English).
     */
    fun getNavLabel(
        context: Context,
        navKey: String,
        short: Boolean = false,
        language: AppLanguage = _currentLanguage.value
    ): String {
        val effectiveKey = if (short && !navKey.endsWith("_short")) "${navKey}_short" else navKey
        if (language == AppLanguage.ENGLISH || language == AppLanguage.SWAHILI) {
            val resId = navKeyToStringRes[effectiveKey] ?: navKeyToStringRes[navKey]
            if (resId != null) return getLocalizedString(context, resId, language = language)
        }
        return otherLanguageLabels[language.code]?.get(effectiveKey)
            ?: otherLanguageLabels[language.code]?.get(navKey)
            ?: navKeyToStringRes[effectiveKey]?.let { getLocalizedString(context, it, language = AppLanguage.ENGLISH) }
            ?: navKeyToStringRes[navKey]?.let { getLocalizedString(context, it, language = AppLanguage.ENGLISH) }
            ?: navKey
    }

    /**
     * Compatibility lookup for non-Context unit tests & legacy callers.
     * English & Swahili UI code should use stringResource(R.string.*) or UiText.StringResource.
     */
    fun getString(key: String, language: AppLanguage = _currentLanguage.value): String {
        if (language == AppLanguage.SWAHILI) {
            return swahiliCoreFallback[key] ?: englishCoreFallback[key] ?: key
        }
        if (language == AppLanguage.ENGLISH) {
            return englishCoreFallback[key] ?: key
        }
        return otherLanguageLabels[language.code]?.get(key)
            ?: englishCoreFallback[key]
            ?: key
    }

    fun getShortNavLabel(navKey: String, language: AppLanguage = _currentLanguage.value): String {
        val shortKey = if (navKey.endsWith("_short")) navKey else "${navKey}_short"
        return getString(shortKey, language)
    }

    private val navKeyToStringRes: Map<String, Int> = mapOf(
        "nav_dashboard" to R.string.nav_dashboard,
        "nav_records" to R.string.nav_records,
        "nav_budgets" to R.string.nav_budgets,
        "nav_milestones" to R.string.nav_milestones,
        "nav_journal" to R.string.nav_planner,
        "nav_advisory" to R.string.nav_advisory,
        "nav_settings" to R.string.nav_settings,
        "nav_dashboard_short" to R.string.nav_dashboard_short,
        "nav_records_short" to R.string.nav_records_short,
        "nav_budgets_short" to R.string.nav_budgets_short,
        "nav_milestones_short" to R.string.nav_milestones_short,
        "nav_journal_short" to R.string.nav_planner_short,
        "nav_advisory_short" to R.string.nav_advisory_short,
        "nav_settings_short" to R.string.nav_settings_short
    )

    private val englishCoreFallback: Map<String, String> = mapOf(
        "app_title" to "GFinance",
        "nav_dashboard" to "Dashboard",
        "nav_records" to "Records",
        "nav_budgets" to "Budgets",
        "nav_milestones" to "Milestones",
        "nav_journal" to "Planner",
        "nav_advisory" to "AI Advisory",
        "nav_settings" to "Settings",
        "nav_dashboard_short" to "Home",
        "nav_records_short" to "Records",
        "nav_budgets_short" to "Budget",
        "nav_milestones_short" to "Goals",
        "nav_journal_short" to "Planner",
        "nav_advisory_short" to "AI",
        "nav_settings_short" to "More"
    )

    private val swahiliCoreFallback: Map<String, String> = mapOf(
        "app_title" to "GFinance",
        "nav_dashboard" to "Nyumbani",
        "nav_records" to "Miamala",
        "nav_budgets" to "Bajeti",
        "nav_milestones" to "Malengo",
        "nav_journal" to "Mipango",
        "nav_advisory" to "Mshauri",
        "nav_settings" to "Mipangilio",
        "nav_dashboard_short" to "Nyumbani",
        "nav_records_short" to "Miamala",
        "nav_budgets_short" to "Bajeti",
        "nav_milestones_short" to "Malengo",
        "nav_journal_short" to "Mipango",
        "nav_advisory_short" to "Mshauri",
        "nav_settings_short" to "Zaidi"
    )

    // Retained navigation labels for the other 7 listed languages (fall back to English for all else)
    private val otherLanguageLabels: Map<String, Map<String, String>> = mapOf(
        "fr" to mapOf(
            "nav_dashboard" to "Tableau de bord", "nav_records" to "Registres", "nav_budgets" to "Budgets",
            "nav_milestones" to "Objectifs", "nav_journal" to "Agenda", "nav_advisory" to "Conseil IA", "nav_settings" to "Paramètres",
            "nav_dashboard_short" to "Accueil", "nav_records_short" to "Registres", "nav_budgets_short" to "Budget",
            "nav_milestones_short" to "Buts", "nav_journal_short" to "Agenda", "nav_advisory_short" to "IA", "nav_settings_short" to "Plus"
        ),
        "es" to mapOf(
            "nav_dashboard" to "Panel", "nav_records" to "Registros", "nav_budgets" to "Presupuestos",
            "nav_milestones" to "Metas", "nav_journal" to "Plan", "nav_advisory" to "Asesoría IA", "nav_settings" to "Ajustes",
            "nav_dashboard_short" to "Inicio", "nav_records_short" to "Datos", "nav_budgets_short" to "Presup.",
            "nav_milestones_short" to "Metas", "nav_journal_short" to "Plan", "nav_advisory_short" to "IA", "nav_settings_short" to "Más"
        ),
        "ar" to mapOf(
            "nav_dashboard" to "لوحة التحكم", "nav_records" to "السجلات", "nav_budgets" to "الميزانيات",
            "nav_milestones" to "الأهداف", "nav_journal" to "المخطط", "nav_advisory" to "استشارات AI", "nav_settings" to "الإعدادات",
            "nav_dashboard_short" to "الرئيسية", "nav_records_short" to "السجل", "nav_budgets_short" to "الميزانية",
            "nav_milestones_short" to "الأهداف", "nav_journal_short" to "المخطط", "nav_advisory_short" to "AI", "nav_settings_short" to "المزيد"
        ),
        "de" to mapOf(
            "nav_dashboard" to "Dashboard", "nav_records" to "Einträge", "nav_budgets" to "Budgets",
            "nav_milestones" to "Meilensteine", "nav_journal" to "Planer", "nav_advisory" to "KI-Beratung", "nav_settings" to "Einstellungen",
            "nav_dashboard_short" to "Start", "nav_records_short" to "Einträge", "nav_budgets_short" to "Budget",
            "nav_milestones_short" to "Ziele", "nav_journal_short" to "Planer", "nav_advisory_short" to "KI", "nav_settings_short" to "Mehr"
        ),
        "pt" to mapOf(
            "nav_dashboard" to "Painel", "nav_records" to "Registros", "nav_budgets" to "Orçamentos",
            "nav_milestones" to "Metas", "nav_journal" to "Plano", "nav_advisory" to "Consultoria IA", "nav_settings" to "Configurações",
            "nav_dashboard_short" to "Início", "nav_records_short" to "Dados", "nav_budgets_short" to "Orçam.",
            "nav_milestones_short" to "Metas", "nav_journal_short" to "Plano", "nav_advisory_short" to "IA", "nav_settings_short" to "Mais"
        ),
        "hi" to mapOf(
            "nav_dashboard" to "डैशबोर्ड", "nav_records" to "रिकॉर्ड", "nav_budgets" to "बजट",
            "nav_milestones" to "लक्ष्य", "nav_journal" to "प्लानर", "nav_advisory" to "एआई सलाह", "nav_settings" to "सेटिंग्स",
            "nav_dashboard_short" to "होम", "nav_records_short" to "रिकॉर्ड", "nav_budgets_short" to "बजट",
            "nav_milestones_short" to "लक्ष्य", "nav_journal_short" to "प्लानर", "nav_advisory_short" to "AI", "nav_settings_short" to "अधिक"
        ),
        "zh" to mapOf(
            "nav_dashboard" to "仪表盘", "nav_records" to "记录", "nav_budgets" to "预算",
            "nav_milestones" to "里程碑", "nav_journal" to "计划", "nav_advisory" to "AI 顾问", "nav_settings" to "设置",
            "nav_dashboard_short" to "首页", "nav_records_short" to "记录", "nav_budgets_short" to "预算",
            "nav_milestones_short" to "目标", "nav_journal_short" to "计划", "nav_advisory_short" to "AI", "nav_settings_short" to "更多"
        )
    )

    /**
     * Financial Glossary comparing English & Swahili terminology with everyday explanations.
     */
    val financialGlossary: List<FinancialGlossaryItem> = listOf(
        FinancialGlossaryItem(
            termKey = "income",
            englishTerm = "Income / Revenue",
            swahiliTerm = "Mapato",
            swahiliExplanation = "Fedha zote unazoingiza kutokana na mshahara, biashara, uwekezaji au vibarua.",
            englishExplanation = "All money received from salary, business profits, investments, or side work.",
            category = "Core"
        ),
        FinancialGlossaryItem(
            termKey = "expenses",
            englishTerm = "Expenses / Spending",
            swahiliTerm = "Matumizi",
            swahiliExplanation = "Fedha zote unazolipia chakula, usafiri, kodi, umeme, maji na mahitaji mengine.",
            englishExplanation = "Money spent on food, transport, rent, electricity, water, and daily needs.",
            category = "Core"
        ),
        FinancialGlossaryItem(
            termKey = "budget",
            englishTerm = "Budget & Allocation",
            swahiliTerm = "Bajeti na Mgao wa Pesa",
            swahiliExplanation = "Mpango wa kiwango cha juu cha matumizi unachojiwekea kabla ya kutumia pesa.",
            englishExplanation = "A spending limit plan you set for each category before money is spent.",
            category = "Planning"
        ),
        FinancialGlossaryItem(
            termKey = "milestones",
            englishTerm = "Milestones & Goals",
            swahiliTerm = "Malengo",
            swahiliExplanation = "Malengo maalum unayoweka akiba kuyafikia, kama akiba ya dharura, kiwanja au ada.",
            englishExplanation = "Specific targets with deadlines, such as an emergency fund, land, or school fees.",
            category = "Goals"
        ),
        FinancialGlossaryItem(
            termKey = "journal",
            englishTerm = "Planner & Reminders",
            swahiliTerm = "Mipango na Vikumbusho",
            swahiliExplanation = "Sehemu ya kuandika madokezo, sheria zako za pesa na vikumbusho vya bili zinazokuja.",
            englishExplanation = "A place for notes, pinned money rules, and reminders for upcoming bills.",
            category = "Habits"
        ),
        FinancialGlossaryItem(
            termKey = "ai_advisory",
            englishTerm = "AI Advisory",
            swahiliTerm = "Mshauri",
            swahiliExplanation = "Msaidizi anayekagua matumizi yako na kukupa ushauri rahisi wa kuboresha akiba.",
            englishExplanation = "An assistant that reviews your spending patterns and suggests ways to save more.",
            category = "Intelligence"
        ),
        FinancialGlossaryItem(
            termKey = "carrier_rates",
            englishTerm = "Transfer Tariffs",
            swahiliTerm = "Viwango vya makato",
            swahiliExplanation = "Jedwali la makato ya kutuma na kutoa pesa kwenye mitandao (M-Pesa, Airtel, Mixx) na benki.",
            englishExplanation = "Official fee tables for sending and withdrawing money on mobile money and banks.",
            category = "Transfers"
        ),
        FinancialGlossaryItem(
            termKey = "allocation_strategy",
            englishTerm = "50/30/20 Framework",
            swahiliTerm = "Mfumo wa 50/30/20",
            swahiliExplanation = "Mgawanyo wa mapato: 50% Mahitaji, 30% Matamanio, 20% Akiba na Uwekezaji.",
            englishExplanation = "Income rule dividing 50% for Needs, 30% for Wants, and 20% for Savings & Investment.",
            category = "Framework"
        ),
        FinancialGlossaryItem(
            termKey = "cloud_sync",
            englishTerm = "Backup & Restore",
            swahiliTerm = "Hifadhi nakala na Rudisha taarifa",
            swahiliExplanation = "Kuhifadhi nakala salama kwenye Google Drive ili uweze kurudisha taarifa zako ukipoteza simu.",
            englishExplanation = "Encrypted backups on Google Drive so you can restore your records if you lose your phone.",
            category = "Security"
        )
    )
}
