package com.example.domain.advisory

import java.util.UUID

enum class AnswerStyle(val label: String) {
    SIMPLE("Simple"),
    DETAILED("Detailed")
}

enum class AdvisorToneMode(val label: String, val description: String) {
    FORMAL("Formal Advisor", "Clear, structured professional guidance"),
    FRIENDLY("Friendly Coach", "Warm, conversational, relatable everyday tone"),
    SWAHILI_MIX("Kiswahili + English", "Natural East African Swahili-English mix")
}

enum class AdvisoryPeriod(val label: String, val swahiliLabel: String, val daysApprox: Int) {
    THIS_WEEK("This Week", "Wiki Hii", 7),
    THIS_MONTH("This Month", "Mwezi Huu", 30),
    LAST_30_DAYS("Last 30 Days", "Siku 30 Zilizopita", 30),
    LAST_90_DAYS("Last 90 Days", "Siku 90 Zilizopita", 90),
    LAST_MONTH("Last Month", "Mwezi Uliopita", 30),
    THIS_YEAR("This Year", "Mwaka Huu", 365)
}

enum class AdvisoryAppTarget {
    RECORDS,
    BUDGETS,
    ALLOCATION,
    GOALS,
    HABITS,
    BACKUP,
    DATA_ENTRY_SETTINGS
}

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM
}

enum class DraftPlanKind(val label: String) {
    GOAL("Create Goal"),
    BUDGET("Set Budget"),
    MILESTONE("Add Milestone"),
    CHALLENGE("Start Challenge")
}

data class AdvisorMemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val summary: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class AdvisoryConsentAndSettings(
    val hasConsentedToCloudAi: Boolean = false,
    val aiEnabled: Boolean = true,
    val autoAddWithoutConfirmation: Boolean = false, // OFF by default per spec
    val answerStyle: AnswerStyle = AnswerStyle.SIMPLE,
    val toneMode: AdvisorToneMode = AdvisorToneMode.FORMAL,
    val informalToneDeclined: Boolean = false,
    val coachingTipsEnabled: Boolean = true,
    val alertsEnabled: Boolean = false, // Opt-in per spec
    val excludedAccountIds: Set<Long> = emptySet(),
    val excludedCategories: Set<String> = emptySet(),
    val flashModelName: String = "gemini-2.5-flash",
    val deepReviewModelName: String = "gemini-2.5-pro",
    val userRegion: String = "",
    val dailyRequestLimit: Int = 60,
    val rememberedPreferences: List<AdvisorMemoryItem> = emptyList()
)

data class PeriodSnapshot(
    val period: AdvisoryPeriod,
    val startMillis: Long,
    val endMillis: Long,
    val totalIncome: Double,
    val totalExpenses: Double,
    val totalFees: Double,
    val netBalance: Double,
    val entryCount: Int,
    val currency: String
)

data class EvidenceSummary(
    val periodLabel: String,
    val entryCount: Int,
    val transactionIds: List<Long>,
    val excludedIds: Set<Long> = emptySet(),
    val description: String = ""
)

data class AdvisoryChartSlice(
    val label: String,
    val amount: Double,
    val count: Int,
    val percentage: Int,
    val transactionIds: List<Long>,
    val colorHex: String
)

data class DeepReviewItem(
    val transactionId: Long,
    val title: String,
    val category: String,
    val subcategory: String,
    val amount: Double,
    val currency: String,
    val dateMillis: Long,
    val groupLabel: String,
    val isUnclear: Boolean = false,
    val isGroupRecorded: Boolean = false,
    val isExcludedByUser: Boolean = false
)

data class ChatDraftEntry(
    val draftId: String = UUID.randomUUID().toString(),
    val title: String,
    val amount: Double,
    val currency: String = "TZS",
    val type: String = "EXPENSE", // EXPENSE, INCOME, TRANSFER
    val category: String = "Other Expenses",
    val subcategory: String = "",
    val accountId: Long? = null,
    val accountName: String = "",
    val toAccountId: Long? = null,
    val toAccountName: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val estimatedFee: Double = 0.0,
    val duplicateWarning: String? = null,
    val isUncertain: Boolean = false,
    val isSaved: Boolean = false,
    val isCancelled: Boolean = false,
    val savedTransactionId: Long? = null
)

data class ChatDraftPlan(
    val draftId: String = UUID.randomUUID().toString(),
    val kind: DraftPlanKind,
    val title: String,
    val category: String = "",
    val targetAmount: Double,
    val monthlyContribution: Double = 0.0,
    val targetDateMillis: Long = System.currentTimeMillis() + 180L * 86_400_000L,
    val currency: String = "TZS",
    val notes: String = "",
    val isSaved: Boolean = false
)

data class FeatureDeepLinkAction(
    val label: String,
    val target: AdvisoryAppTarget
)

data class ToneUpgradePrompt(
    val proposedTone: AdvisorToneMode,
    val message: String,
    val resolved: Boolean = false
)

data class WhatIfSummary(
    val scenarioLabel: String,
    val categoryName: String,
    val currentMonthlySpend: Double,
    val projectedMonthlySavings: Double,
    val goalTitle: String?,
    val currentMonthsToGoal: Int?,
    val newMonthsToGoal: Int?,
    val currency: String
)

data class DataQualityReport(
    val scorePercent: Int,
    val totalEntries: Int,
    val clearEntries: Int,
    val vagueEntries: Int,
    val vagueEntryIds: List<Long>,
    val categorySuggestions: List<VagueEntrySuggestion> = emptyList()
)

data class VagueEntrySuggestion(
    val transactionId: Long,
    val currentTitle: String,
    val currentCategory: String,
    val suggestedCategory: String,
    val suggestedSubcategory: String,
    val amount: Double,
    val currency: String,
    val isApplied: Boolean = false
)

data class RoutineQuestionStep(
    val stepId: String = UUID.randomUUID().toString(),
    val questionText: String,
    val category: String,
    val subcategory: String,
    val defaultTitle: String,
    val defaultAccountId: Long?,
    val defaultAccountName: String,
    val typicalAmount: Double?,
    val patternReason: String,
    val answerAmount: Double? = null,
    val answered: Boolean = false,
    val skipped: Boolean = false
)

data class RoutineCheckInSession(
    val sessionId: String = UUID.randomUUID().toString(),
    val title: String,
    val languageIsSwahili: Boolean,
    val steps: List<RoutineQuestionStep>,
    val currentStepIndex: Int = 0,
    val isFinished: Boolean = false
) {
    val currentStep: RoutineQuestionStep?
        get() = if (!isFinished && currentStepIndex in steps.indices) steps[currentStepIndex] else null
}

data class AdvisoryChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isDeepReview: Boolean = false,
    val isDietAnalysis: Boolean = false,
    val poweredByCloudGemini: Boolean = false,
    val evidence: EvidenceSummary? = null,
    val chartSlices: List<AdvisoryChartSlice> = emptyList(),
    val deepReviewItems: List<DeepReviewItem> = emptyList(),
    val leftOutCount: Int = 0,
    val draftEntries: List<ChatDraftEntry> = emptyList(),
    val draftPlans: List<ChatDraftPlan> = emptyList(),
    val featureLinks: List<FeatureDeepLinkAction> = emptyList(),
    val coachingTip: String? = null,
    val toneUpgradePrompt: ToneUpgradePrompt? = null,
    val whatIfSummary: WhatIfSummary? = null,
    val vagueSuggestions: List<VagueEntrySuggestion> = emptyList(),
    val disclaimerLabel: String = "General financial guidance only — not professional financial or medical advice.",
    val feedbackRating: Int? = null // +1 thumbs up, -1 thumbs down
)

data class AdvisoryConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Financial Chat",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val messages: List<AdvisoryChatMessage> = emptyList(),
    val coachingTipShown: Boolean = false
)

data class AdvisoryAlertItem(
    val id: String,
    val title: String,
    val detail: String,
    val severity: String, // "HIGH", "MEDIUM", "INFO"
    val relatedTransactionIds: List<Long> = emptyList(),
    val actionTarget: AdvisoryAppTarget? = null
)
