package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.domain.CurrencyService
import com.example.domain.starter.SamplePlanCatalog
import com.example.domain.starter.StarterSampleState
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun SampleBadgePill(language: AppLanguage, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFFFEF3C7),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Text(
            text = SamplePlanCatalog.badgeLabel(language),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF92400E),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun SampleHeaderBanner(
    language: AppLanguage,
    titleEn: String,
    titleSw: String,
    subtitleEn: String,
    subtitleSw: String,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSw = language == AppLanguage.SWAHILI
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("starter_sample_banner")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SampleBadgePill(language)
                    Text(
                        text = if (isSw) titleSw else titleEn,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onRemoveAllSamples,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("remove_all_samples_button")
                ) {
                    Text(
                        text = if (isSw) "Ondoa mifano yote" else "Remove all samples",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonExpense
                    )
                }
            }
            Text(
                text = if (isSw) subtitleSw else subtitleEn,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Read-only sample records shown on Records screen (NEVER convertible, NEVER affect totals/balances).
 */
@Composable
fun SampleRecordsPreviewSection(
    sampleState: StarterSampleState,
    language: AppLanguage,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
    val records = sampleState.visibleRecords()
    if (records.isEmpty()) return
    val isSw = language == AppLanguage.SWAHILI

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_records_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            titleEn = "Example Records (TZS 800,000 plan)",
            titleSw = "Mifano ya Miamala (Mpango wa TZS 800,000)",
            subtitleEn = "Read-only examples to show how entries look. They never change balances, totals, or AI advice and cannot be converted.",
            subtitleSw = "Mifano ya kuona tu jinsi miamala inavyoonekana. Haibadilishi salio, jumla wala ushauri wa AI na haiwezi kubadilishwa kuwa halisi.",
            onRemoveAllSamples = onRemoveAllSamples
        )
        records.forEach { rec ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SampleBadgePill(language)
                            Text(
                                text = rec.titleFor(language),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${rec.categoryFor(language)} · ${rec.accountLabelFor(language)}",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = CurrencyService.format(rec.amountTzs, "TZS"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = when (rec.type) {
                            "INCOME" -> ForestGreenPrimary
                            "TRANSFER" -> Color(0xFF0284C7)
                            else -> CrimsonExpense
                        }
                    )
                }
            }
        }
    }
}

/**
 * Sample budgets section (TZS 800,000 monthly plan) with "Use this" review dialog.
 */
@Composable
fun SampleBudgetsSection(
    sampleState: StarterSampleState,
    language: AppLanguage,
    onUseSampleBudget: (SamplePlanCatalog.SampleBudget, Double) -> Unit,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
    val budgets = sampleState.visibleBudgets()
    if (budgets.isEmpty()) return
    val isSw = language == AppLanguage.SWAHILI
    var reviewingBudget by remember { mutableStateOf<SamplePlanCatalog.SampleBudget?>(null) }
    var amountInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_budgets_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            titleEn = "Sample Monthly Budgets (TZS 800,000)",
            titleSw = "Bajeti za Mfano za Mwezi (TZS 800,000)",
            subtitleEn = "Illustrative amounts for an 80/10/10 plan. Tap 'Use this' to review and add any budget to your real plan.",
            subtitleSw = "Viwango vya mfano kwa mpango wa 80/10/10. Bonyeza 'Tumia hii' kukagua na kuongeza kwenye bajeti yako halisi.",
            onRemoveAllSamples = onRemoveAllSamples
        )
        budgets.forEach { b ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SampleBadgePill(language)
                            Text(
                                text = b.titleFor(language),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = CurrencyService.format(b.amountTzs, "TZS"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            reviewingBudget = b
                            amountInput = b.amountTzs.toLong().toString()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isSw) "Tumia hii" else "Use this", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    reviewingBudget?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingBudget = null },
            title = { Text(if (isSw) "Kagua Bajeti" else "Review Sample Budget", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.titleFor(language), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(if (isSw) "Kiwango cha Mwezi (TZS)" else "Monthly Limit (TZS)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountInput.replace(",", "").toDoubleOrNull() ?: target.amountTzs
                    onUseSampleBudget(target, amt)
                    reviewingBudget = null
                }) {
                    Text(if (isSw) "Hifadhi Halisi" else "Add Real Budget")
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingBudget = null }) {
                    Text(if (isSw) "Ghairi" else "Cancel")
                }
            }
        )
    }
}

/**
 * Sample goals, milestones & habits section for Milestones screen with "Use this" review dialogs.
 */
@Composable
fun SampleGoalsHabitsSection(
    sampleState: StarterSampleState,
    language: AppLanguage,
    onUseSampleGoal: (SamplePlanCatalog.SampleGoal, Double) -> Unit,
    onUseSampleMilestone: (SamplePlanCatalog.SampleMilestone, Double) -> Unit,
    onUseSampleHabit: (SamplePlanCatalog.SampleHabit) -> Unit,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
    val goals = sampleState.visibleGoals()
    val milestones = sampleState.visibleMilestones()
    val habits = sampleState.visibleHabits()
    if (goals.isEmpty() && milestones.isEmpty() && habits.isEmpty()) return
    val isSw = language == AppLanguage.SWAHILI

    var reviewingGoal by remember { mutableStateOf<SamplePlanCatalog.SampleGoal?>(null) }
    var goalTargetInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_goals_habits_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            titleEn = "Sample Goals, Milestones & Habits",
            titleSw = "Mifano ya Malengo, Hatua na Tabia",
            subtitleEn = "Tap 'Use this' on any item to review and save it as your own real goal, milestone, or habit.",
            subtitleSw = "Bonyeza 'Tumia hii' kwenye kipengele chochote ili kukagua na kukihifadhi kama chako halisi.",
            onRemoveAllSamples = onRemoveAllSamples
        )

        goals.forEach { g ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SampleBadgePill(language)
                            Text(g.titleFor(language), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "${CurrencyService.format(g.targetAmountTzs, "TZS")} · ${CurrencyService.format(g.monthlyAmountTzs, "TZS")}/mo · ${g.durationMonths}m",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            reviewingGoal = g
                            goalTargetInput = g.targetAmountTzs.toLong().toString()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isSw) "Tumia hii" else "Use this", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        milestones.forEach { m ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SampleBadgePill(language)
                            Text(m.titleFor(language), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(m.subtitleFor(language), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = { onUseSampleMilestone(m, m.targetAmountTzs) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isSw) "Tumia hii" else "Use this", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        habits.forEach { h ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SampleBadgePill(language)
                            Text(h.titleFor(language), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(h.frequencyFor(language), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(
                        onClick = { onUseSampleHabit(h) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isSw) "Tumia hii" else "Use this", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    reviewingGoal?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingGoal = null },
            title = { Text(if (isSw) "Kagua Lengo" else "Review Sample Goal", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.titleFor(language), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = goalTargetInput,
                        onValueChange = { goalTargetInput = it },
                        label = { Text(if (isSw) "Lengo la Kiasi (TZS)" else "Target Amount (TZS)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = goalTargetInput.replace(",", "").toDoubleOrNull() ?: target.targetAmountTzs
                    onUseSampleGoal(target, amt)
                    reviewingGoal = null
                }) {
                    Text(if (isSw) "Hifadhi Halisi" else "Add Real Goal")
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingGoal = null }) {
                    Text(if (isSw) "Ghairi" else "Cancel")
                }
            }
        )
    }
}

/**
 * Sample reminders section for Planner screen with "Use this" review dialog (sends zero notifications while sample).
 */
@Composable
fun SampleRemindersSection(
    sampleState: StarterSampleState,
    language: AppLanguage,
    onUseSampleReminder: (SamplePlanCatalog.SampleReminder, Double?) -> Unit,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reminders = sampleState.visibleReminders()
    if (reminders.isEmpty()) return
    val isSw = language == AppLanguage.SWAHILI
    var reviewingReminder by remember { mutableStateOf<SamplePlanCatalog.SampleReminder?>(null) }
    var amountInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_reminders_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            titleEn = "Sample Reminders & Bills",
            titleSw = "Vikumbusho na Bili za Mfano",
            subtitleEn = "Samples never send notifications. Tap 'Use this' to review and activate any reminder.",
            subtitleSw = "Mifano haitumi arifa. Bonyeza 'Tumia hii' kukagua na kuwasha kikumbusho chochote.",
            onRemoveAllSamples = onRemoveAllSamples
        )
        reminders.forEach { rem ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SampleBadgePill(language)
                            Text(rem.titleFor(language), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val amtLabel = rem.amountTzs?.let { "${CurrencyService.format(it, "TZS")} · " } ?: ""
                        Text(
                            text = "$amtLabel${rem.scheduleFor(language)}",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (rem.amountTzs != null) {
                                reviewingReminder = rem
                                amountInput = rem.amountTzs.toLong().toString()
                            } else {
                                onUseSampleReminder(rem, null)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isSw) "Tumia hii" else "Use this", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    reviewingReminder?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingReminder = null },
            title = { Text(if (isSw) "Kagua Kikumbusho" else "Review Sample Reminder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.titleFor(language)} (${target.scheduleFor(language)})", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(if (isSw) "Kiasi (TZS)" else "Amount (TZS)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountInput.replace(",", "").toDoubleOrNull() ?: target.amountTzs
                    onUseSampleReminder(target, amt)
                    reviewingReminder = null
                }) {
                    Text(if (isSw) "Washa Kikumbusho" else "Use Reminder")
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingReminder = null }) {
                    Text(if (isSw) "Ghairi" else "Cancel")
                }
            }
        )
    }
}
