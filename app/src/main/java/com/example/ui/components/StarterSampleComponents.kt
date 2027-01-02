package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppLanguage
import com.example.domain.CurrencyService
import com.example.domain.starter.SamplePlanCatalog
import com.example.domain.starter.StarterSampleState
import com.example.ui.theme.*

@Composable
fun SampleBadgePill(language: AppLanguage, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFFFEF3C7),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.sample_badge),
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
    title: String,
    subtitle: String,
    onRemoveAllSamples: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                        text = title,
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
                        text = stringResource(R.string.sample_remove_all),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonExpense
                    )
                }
            }
            Text(
                text = subtitle,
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_records_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            title = stringResource(R.string.sample_records_title),
            subtitle = stringResource(R.string.sample_records_sub),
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
            title = stringResource(R.string.sample_budgets_title),
            subtitle = stringResource(R.string.sample_budgets_sub),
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
                        Text(
                            text = stringResource(R.string.sample_use_this),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    reviewingBudget?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingBudget = null },
            title = {
                Text(
                    text = stringResource(R.string.sample_review_budget),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.titleFor(language), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(stringResource(R.string.sample_monthly_limit_tzs)) },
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
                    Text(stringResource(R.string.sample_add_real_budget))
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingBudget = null }) {
                    Text(stringResource(R.string.action_cancel))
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

    var reviewingGoal by remember { mutableStateOf<SamplePlanCatalog.SampleGoal?>(null) }
    var goalTargetInput by remember { mutableStateOf("") }
    val monthUnit = stringResource(R.string.label_month).lowercase()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sample_goals_habits_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SampleHeaderBanner(
            language = language,
            title = stringResource(R.string.sample_goals_title),
            subtitle = stringResource(R.string.sample_goals_sub),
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
                            text = "${CurrencyService.format(g.targetAmountTzs, "TZS")} · ${CurrencyService.format(g.monthlyAmountTzs, "TZS")}/$monthUnit · ${g.durationMonths} $monthUnit",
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
                        Text(stringResource(R.string.sample_use_this), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                        Text(stringResource(R.string.sample_use_this), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                        Text(stringResource(R.string.sample_use_this), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    reviewingGoal?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingGoal = null },
            title = {
                Text(
                    text = stringResource(R.string.sample_review_goal),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.titleFor(language), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = goalTargetInput,
                        onValueChange = { goalTargetInput = it },
                        label = { Text(stringResource(R.string.sample_target_amount_tzs)) },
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
                    Text(stringResource(R.string.sample_add_real_goal))
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingGoal = null }) {
                    Text(stringResource(R.string.action_cancel))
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
            title = stringResource(R.string.sample_reminders_title),
            subtitle = stringResource(R.string.sample_reminders_sub),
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
                        Text(stringResource(R.string.sample_use_this), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    reviewingReminder?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewingReminder = null },
            title = {
                Text(
                    text = stringResource(R.string.sample_review_reminder),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.titleFor(language)} (${target.scheduleFor(language)})", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(stringResource(R.string.sample_amount_tzs)) },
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
                    Text(stringResource(R.string.sample_use_reminder))
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewingReminder = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
