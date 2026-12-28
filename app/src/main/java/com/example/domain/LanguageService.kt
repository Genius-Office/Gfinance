package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Supported Languages in GFinance.
 * As requested:
 * Option 1: English (Default)
 * Option 2: Swahili (Kiswahili)
 * Followed by other international & regional languages.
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
        sampleGreeting = "Karibu GFinance - Mfumo madhubuti wa usimamizi wa fedha, bajeti na akiba.",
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
            if (code == null) return ENGLISH
            return values().firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
        }
    }
}

/**
 * Glossary item for financial phrases in different languages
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
 * Centralized Language & Localization Service.
 */
object LanguageService {
    private const val PREFS_NAME = "gfinance_language_prefs"
    private const val KEY_LANG_CODE = "selected_language_code"

    private val _currentLanguage = MutableStateFlow(AppLanguage.ENGLISH)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    private var sharedPreferences: SharedPreferences? = null

    fun initialize(context: Context) {
        if (sharedPreferences == null) {
            sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedCode = sharedPreferences?.getString(KEY_LANG_CODE, "en")
            _currentLanguage.value = AppLanguage.fromCode(savedCode)
        }
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        _currentLanguage.value = language
        if (sharedPreferences == null) {
            sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        sharedPreferences?.edit()?.putString(KEY_LANG_CODE, language.code)?.apply()

        // Update default locale
        try {
            val locale = Locale(language.code)
            Locale.setDefault(locale)
            val config = context.resources.configuration
            config.setLocale(locale)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Translated term lookup with complete fallback
     */
    fun getString(key: String, language: AppLanguage = _currentLanguage.value): String {
        val langMap = translations[language.code] ?: translations["en"] ?: emptyMap()
        return langMap[key] ?: translations["en"]?.get(key) ?: key
    }

    // Comprehensive translations for UI elements across all supported languages
    private val translations: Map<String, Map<String, String>> = mapOf(
        "en" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Dashboard",
            "nav_records" to "Records",
            "nav_budgets" to "Budgets",
            "nav_milestones" to "Milestones",
            "nav_journal" to "Planner",
            "nav_advisory" to "AI Advisory",
            "nav_settings" to "Settings",
            "btn_new_entry" to "New Entry",
            "btn_help" to "Help & Guide",
            "top_help_title" to "Help & Knowledge Centre",
            "total_wealth" to "Total Wealth",
            "net_cash_flow" to "Net Cash Flow",
            "total_income" to "Total Income",
            "total_expenses" to "Total Expenses",
            "action_save" to "Save",
            "action_cancel" to "Cancel",
            "action_search" to "Search",
            "action_apply" to "Apply",
            "setting_lang_title" to "Language Settings",
            "setting_lang_subtitle" to "English (Default), Option 2: Swahili & other languages",
            "language_swahili_label" to "Option 2: Swahili (Kiswahili)",
            "active_language" to "Active Language",
            "language_applied_toast" to "Language changed successfully!",
            "cloud_sync" to "Cloud Sync",
            "base_currency" to "Base Currency",
            "accounts" to "Accounts"
        ),
        "sw" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Dashibodi",
            "nav_records" to "Kumbukumbu",
            "nav_budgets" to "Bajeti",
            "nav_milestones" to "Malengo",
            "nav_journal" to "Shajara",
            "nav_advisory" to "Ushauri wa AI",
            "nav_settings" to "Mipangilio",
            "btn_new_entry" to "Ingizo Jipya",
            "btn_help" to "Msaada & Mwongozo",
            "top_help_title" to "Kituo cha Msaada & Mwongozo",
            "total_wealth" to "Jumla ya Mali",
            "net_cash_flow" to "Mtiririko Halisi wa Fedha",
            "total_income" to "Jumla ya Mapato",
            "total_expenses" to "Jumla ya Matumizi",
            "action_save" to "Hifadhi",
            "action_cancel" to "Ghairi",
            "action_search" to "Tafuta",
            "action_apply" to "Tekeleza",
            "setting_lang_title" to "Mipangilio ya Lugha",
            "setting_lang_subtitle" to "Kiingereza, Chaguo la 2: Kiswahili & lugha nyinginezo",
            "language_swahili_label" to "Chaguo la 2: Kiswahili (Afrika Mashariki)",
            "active_language" to "Lugha Inayotumika",
            "language_applied_toast" to "Lugha imebadilishwa kuwa Kiswahili kwa mafanikio!",
            "cloud_sync" to "Usawazishaji Wingu",
            "base_currency" to "Sarafu Msingi",
            "accounts" to "Akaunti"
        ),
        "fr" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Tableau de bord",
            "nav_records" to "Registres",
            "nav_budgets" to "Budgets",
            "nav_milestones" to "Objectifs",
            "nav_journal" to "Journal",
            "nav_advisory" to "Conseil IA",
            "nav_settings" to "Paramètres",
            "btn_new_entry" to "Nouvelle entrée",
            "btn_help" to "Aide & Guide",
            "top_help_title" to "Centre d'aide et connaissances",
            "total_wealth" to "Richesse totale",
            "net_cash_flow" to "Flux de trésorerie net",
            "total_income" to "Revenu total",
            "total_expenses" to "Dépenses totales",
            "action_save" to "Enregistrer",
            "action_cancel" to "Annuler",
            "action_search" to "Rechercher",
            "action_apply" to "Appliquer",
            "setting_lang_title" to "Paramètres de langue",
            "setting_lang_subtitle" to "Anglais, Option 2: Swahili & autres langues",
            "language_swahili_label" to "Option 2: Swahili (Afrique de l'Est)",
            "active_language" to "Langue active",
            "language_applied_toast" to "Langue changée avec succès!",
            "cloud_sync" to "Synchro Cloud",
            "base_currency" to "Devise de base",
            "accounts" to "Comptes"
        ),
        "es" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Panel",
            "nav_records" to "Registros",
            "nav_budgets" to "Presupuestos",
            "nav_milestones" to "Metas",
            "nav_journal" to "Diario",
            "nav_advisory" to "Asesoría IA",
            "nav_settings" to "Ajustes",
            "btn_new_entry" to "Nueva entrada",
            "btn_help" to "Ayuda y Guía",
            "top_help_title" to "Centro de ayuda y conocimientos",
            "total_wealth" to "Patrimonio total",
            "net_cash_flow" to "Flujo de caja neto",
            "total_income" to "Ingresos totales",
            "total_expenses" to "Gastos totales",
            "action_save" to "Guardar",
            "action_cancel" to "Cancelar",
            "action_search" to "Buscar",
            "action_apply" to "Aplicar",
            "setting_lang_title" to "Configuración de idioma",
            "setting_lang_subtitle" to "Inglés, Opción 2: Swahili y otros idiomas",
            "language_swahili_label" to "Opción 2: Swahili (África Oriental)",
            "active_language" to "Idioma activo",
            "language_applied_toast" to "¡Idioma cambiado con éxito!",
            "cloud_sync" to "Sincronización en la nube",
            "base_currency" to "Moneda base",
            "accounts" to "Cuentas"
        ),
        "ar" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "لوحة التحكم",
            "nav_records" to "السجلات",
            "nav_budgets" to "الميزانيات",
            "nav_milestones" to "الأهداف",
            "nav_journal" to "اليوميات",
            "nav_advisory" to "استشارات AI",
            "nav_settings" to "الإعدادات",
            "btn_new_entry" to "إدخال جديد",
            "btn_help" to "المساعدة والدليل",
            "top_help_title" to "مركز المساعدة والمعرفة",
            "total_wealth" to "إجمالي الثروة",
            "net_cash_flow" to "صافي التدفق النقدي",
            "total_income" to "إجمالي الدخل",
            "total_expenses" to "إجمالي المصروفات",
            "action_save" to "حفظ",
            "action_cancel" to "إلغاء",
            "action_search" to "بحث",
            "action_apply" to "تطبيق",
            "setting_lang_title" to "إعدادات اللغة",
            "setting_lang_subtitle" to "الإنجليزية، الخيار 2: السواحيلية ولغات أخرى",
            "language_swahili_label" to "الخيار 2: السواحيلية (شرق أفريقيا)",
            "active_language" to "اللغة الحالية",
            "language_applied_toast" to "تم تغيير اللغة بنجاح!",
            "cloud_sync" to "المزامنة السحابية",
            "base_currency" to "العملة الأساسية",
            "accounts" to "الحسابات"
        ),
        "de" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Dashboard",
            "nav_records" to "Einträge",
            "nav_budgets" to "Budgets",
            "nav_milestones" to "Meilensteine",
            "nav_journal" to "Tagebuch",
            "nav_advisory" to "KI-Beratung",
            "nav_settings" to "Einstellungen",
            "btn_new_entry" to "Neuer Eintrag",
            "btn_help" to "Hilfe & Handbuch",
            "top_help_title" to "Hilfe & Wissenszentrum",
            "total_wealth" to "Gesamtvermögen",
            "net_cash_flow" to "Netto-Cashflow",
            "total_income" to "Gesamteinnahmen",
            "total_expenses" to "Gesamtausgaben",
            "action_save" to "Speichern",
            "action_cancel" to "Abbrechen",
            "action_search" to "Suchen",
            "action_apply" to "Anwenden",
            "setting_lang_title" to "Spracheinstellungen",
            "setting_lang_subtitle" to "Englisch, Option 2: Swahili & weitere Sprachen",
            "language_swahili_label" to "Option 2: Swahili (Ostafrika)",
            "active_language" to "Aktive Sprache",
            "language_applied_toast" to "Sprache erfolgreich geändert!",
            "cloud_sync" to "Cloud-Synchronisation",
            "base_currency" to "Basiswährung",
            "accounts" to "Konten"
        ),
        "pt" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "Painel",
            "nav_records" to "Registros",
            "nav_budgets" to "Orçamentos",
            "nav_milestones" to "Metas",
            "nav_journal" to "Diário",
            "nav_advisory" to "Consultoria IA",
            "nav_settings" to "Configurações",
            "btn_new_entry" to "Novo registro",
            "btn_help" to "Ajuda & Guia",
            "top_help_title" to "Central de Ajuda e Conhecimento",
            "total_wealth" to "Patrimônio total",
            "net_cash_flow" to "Fluxo de caixa líquido",
            "total_income" to "Renda total",
            "total_expenses" to "Despesas totais",
            "action_save" to "Salvar",
            "action_cancel" to "Cancelar",
            "action_search" to "Pesquisar",
            "action_apply" to "Aplicar",
            "setting_lang_title" to "Configurações de Idioma",
            "setting_lang_subtitle" to "Inglês, Opção 2: Swahili e outros idiomas",
            "language_swahili_label" to "Opção 2: Swahili (África Oriental)",
            "active_language" to "Idioma ativo",
            "language_applied_toast" to "Idioma alterado com sucesso!",
            "cloud_sync" to "Sincronização na nuvem",
            "base_currency" to "Moeda base",
            "accounts" to "Contas"
        ),
        "hi" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "डैशबोर्ड",
            "nav_records" to "रिकॉर्ड",
            "nav_budgets" to "बजट",
            "nav_milestones" to "मील के पत्थर",
            "nav_journal" to "जर्नल",
            "nav_advisory" to "एआई सलाह",
            "nav_settings" to "सेटिंग्स",
            "btn_new_entry" to "नई प्रविष्टि",
            "btn_help" to "मदद और गाइड",
            "top_help_title" to "सहायता और ज्ञान केंद्र",
            "total_wealth" to "कुल संपत्ति",
            "net_cash_flow" to "शुद्ध नकदी प्रवाह",
            "total_income" to "कुल आय",
            "total_expenses" to "कुल व्यय",
            "action_save" to "सहेजें",
            "action_cancel" to "रद्द करें",
            "action_search" to "खोजें",
            "action_apply" to "लागू करें",
            "setting_lang_title" to "भाषा सेटिंग्स",
            "setting_lang_subtitle" to "अंग्रेजी, विकल्प 2: स्वाहिली और अन्य भाषाएं",
            "language_swahili_label" to "विकल्प 2: स्वाहिली (पूर्वी अफ्रीका)",
            "active_language" to "सक्रिय भाषा",
            "language_applied_toast" to "भाषा सफलतापूर्वक बदल दी गई!",
            "cloud_sync" to "क्लाउड सिंक",
            "base_currency" to "मूल मुद्रा",
            "accounts" to "खाते"
        ),
        "zh" to mapOf(
            "app_title" to "GFinance",
            "nav_dashboard" to "仪表盘",
            "nav_records" to "记录",
            "nav_budgets" to "预算",
            "nav_milestones" to "里程碑",
            "nav_journal" to "日记",
            "nav_advisory" to "AI 顾问",
            "nav_settings" to "设置",
            "btn_new_entry" to "新增记录",
            "btn_help" to "帮助与指南",
            "top_help_title" to "帮助与知识中心",
            "total_wealth" to "总财富",
            "net_cash_flow" to "净现金流",
            "total_income" to "总收入",
            "total_expenses" to "总支出",
            "action_save" to "保存",
            "action_cancel" to "取消",
            "action_search" to "搜索",
            "action_apply" to "应用",
            "setting_lang_title" to "语言设置",
            "setting_lang_subtitle" to "英语，选项 2：斯瓦希里语及其他语言",
            "language_swahili_label" to "选项 2：斯瓦希里语 (东非)",
            "active_language" to "当前语言",
            "language_applied_toast" to "语言切换成功！",
            "cloud_sync" to "云同步",
            "base_currency" to "基准货币",
            "accounts" to "账户"
        )
    )

    /**
     * Financial Glossary comparing English & Swahili terminology with explanations
     */
    val financialGlossary: List<FinancialGlossaryItem> = listOf(
        FinancialGlossaryItem(
            termKey = "income",
            englishTerm = "Income / Revenue",
            swahiliTerm = "Mapato",
            swahiliExplanation = "Fedha zote unazoingiza kutokana na mishahara, faida ya biashara, uwekezaji au vibarua.",
            englishExplanation = "All monetary earnings received from wages, business profits, investments or side hustles.",
            category = "Core"
        ),
        FinancialGlossaryItem(
            termKey = "expenses",
            englishTerm = "Expenses / Spending",
            swahiliTerm = "Matumizi",
            swahiliExplanation = "Fedha zote unazolipia bidhaa, huduma, kodi, bili za umeme/maji na mahitaji mengine.",
            englishExplanation = "Outflows of money paid for goods, services, utilities, rent, food, and daily needs.",
            category = "Core"
        ),
        FinancialGlossaryItem(
            termKey = "budget",
            englishTerm = "Budget & Allocation",
            swahiliTerm = "Bajeti & Mgao wa Fedha",
            swahiliExplanation = "Mpango wa makadirio na ukomo wa fedha unazopanga kutumia kabla ya matumizi halisi.",
            englishExplanation = "A structured financial estimate determining spending limits before money is spent.",
            category = "Planning"
        ),
        FinancialGlossaryItem(
            termKey = "milestones",
            englishTerm = "Milestones & Financial Goals",
            swahiliTerm = "Malengo & Hatua za Fedha",
            swahiliExplanation = "Mipango maalum unayolenga kuifikia, kama kununua kiwanja, gari, ada ya shule au mtaji.",
            englishExplanation = "Specific targets with completion timelines, such as emergency funds, real estate or investments.",
            category = "Goals"
        ),
        FinancialGlossaryItem(
            termKey = "journal",
            englishTerm = "Financial Journal & Diary",
            swahiliTerm = "Shajara ya Fedha",
            swahiliExplanation = "Kumbukumbu ya kila siku unapoandika hisia, sababu za matumizi na maamuzi ya kifedha.",
            englishExplanation = "A daily reflective log tracking emotional spending drivers and financial decisions.",
            category = "Habits"
        ),
        FinancialGlossaryItem(
            termKey = "ai_advisory",
            englishTerm = "AI Financial Advisory",
            swahiliTerm = "Ushauri wa Kifedha wa AI",
            swahiliExplanation = "Uchambuzi wa akili mnemba unaobainisha mianya ya upotevu wa fedha na kukupa ushauri bora.",
            englishExplanation = "Automated machine intelligence auditing financial patterns and suggesting optimizations.",
            category = "Intelligence"
        ),
        FinancialGlossaryItem(
            termKey = "carrier_rates",
            englishTerm = "Transfer Rates & Tariffs",
            swahiliTerm = "Gharama & Tozo za Miamala",
            swahiliExplanation = "Mwongozo wa viwango vya makato ya kutuma na kutoa fedha kupitia mitandao (M-Pesa, Airtel, Tigo).",
            englishExplanation = "Official tariff charts detailing sending and withdrawal fees across telecom & bank carriers.",
            category = "Transfers"
        ),
        FinancialGlossaryItem(
            termKey = "allocation_strategy",
            englishTerm = "50/30/20 Strategy Framework",
            swahiliTerm = "Mfumo wa Mgao wa 50/30/20",
            swahiliExplanation = "Mgawanyo wa asilimia: 50% Mahitaji Muhimu, 30% Matamanio ya Maisha, 20% Akiba na Uwekezaji.",
            englishExplanation = "Income framework apportioning 50% to Needs, 30% to Wants, and 20% to Savings & Investments.",
            category = "Framework"
        ),
        FinancialGlossaryItem(
            termKey = "cloud_sync",
            englishTerm = "Cloud Sync & Backup",
            swahiliTerm = "Usawazishaji & Nakala ya Wingu",
            swahiliExplanation = "Kuhifadhi data zako mtandaoni kwenye Google Drive ili usipoteze kumbukumbu simu ikiharibika.",
            englishExplanation = "Automated secure backups stored in Google Drive protecting your transactions from loss.",
            category = "Security"
        )
    )
}
