package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvisoryFeedbackScreen(
    viewModel: FinanceViewModel,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = isActive) {
        onBack()
    }
    val aiReport by viewModel.aiReport.collectAsState()
    val isGenerating by viewModel.isGeneratingReport.collectAsState()
    val feedbackList by viewModel.feedbackList.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    var feedbackType by remember { mutableStateOf("FEATURE_REQUEST") }
    var ratingInt by remember { mutableIntStateOf(5) }
    var feedbackMessage by remember { mutableStateOf("") }
    var showSubmittedBanner by remember { mutableStateOf(false) }

    val financeColors = LocalFinanceColors.current
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    LaunchedEffect(showSubmittedBanner) {
        if (showSubmittedBanner) {
            delay(3000)
            showSubmittedBanner = false
        }
    }

    // Auto-generate report if null
    LaunchedEffect(Unit) {
        if (aiReport == null) {
            viewModel.refreshAiReport()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("advisory_analytics_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Title
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Advisory & Feedback",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Expert financial synthesis, repetitive pattern optimizations, and user telemetry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { viewModel.refreshAiReport() },
                    modifier = Modifier.testTag("refresh_ai_report_button")
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh Advisory",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // AI Executive Overview Diagnosis Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_diagnosis_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                border = BorderStroke(1.dp, financeColors.heroCardBorder)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MintAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "AI STRATEGY ADVISOR",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MintAccent,
                                letterSpacing = 1.sp
                            )
                        }
                        Surface(
                            color = SlateGrey800,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "#GRACED INTELLIGENCE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = aiReport?.summaryOverview ?: "Analyzing your transactions, budget distributions, and lifestyle habits across expert financial models...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PureWhite,
                        lineHeight = 22.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = SlateGrey700)
                    Spacer(modifier = Modifier.height(14.dp))

                    // 50/30/20 Target Visualization
                    Text(
                        text = "50/30/20 RATIO PERFORMANCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateGrey400,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Needs (Target 50%): ${aiReport?.needsRatio ?: 50}%", style = MaterialTheme.typography.bodySmall, color = PureWhite)
                        Text("Wants (Target 30%): ${aiReport?.wantsRatio ?: 30}%", style = MaterialTheme.typography.bodySmall, color = PureWhite)
                        Text("Savings (Target 20%): ${aiReport?.savingsRatio ?: 20}%", style = MaterialTheme.typography.bodySmall, color = MintAccent, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .weight((aiReport?.needsRatio ?: 50).coerceAtLeast(1).toFloat())
                                .fillMaxHeight()
                                .background(ForestGreenLight)
                        )
                        Box(
                            modifier = Modifier
                                .weight((aiReport?.wantsRatio ?: 30).coerceAtLeast(1).toFloat())
                                .fillMaxHeight()
                                .background(NavyAccent)
                        )
                        Box(
                            modifier = Modifier
                                .weight((aiReport?.savingsRatio ?: 20).coerceAtLeast(1).toFloat())
                                .fillMaxHeight()
                                .background(GracedGold)
                        )
                    }
                }
            }
        }

        // Multi-Angle Financial Expert Perspectives
        item {
            Text(
                text = "Expert Financial Perspectives",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        aiReport?.expertAdvices?.let { advices ->
            items(
                items = advices,
                key = { advice -> "${advice.expertName}_${advice.expertTitle}_${advice.priorityLevel}" }
            ) { advice ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.School,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = advice.expertName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = advice.expertTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Surface(
                                color = if (advice.priorityLevel == "HIGH") financeColors.expenseContainer else financeColors.positiveContainer,
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = advice.priorityLevel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (advice.priorityLevel == "HIGH") financeColors.expense else financeColors.positive,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = advice.recommendation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        }

        // Repetitive Information & Habit Pattern Insights
        if (!aiReport?.repetitivePatternSuggestions.isNullOrEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGreenContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Repeat, contentDescription = null, tint = MintAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Daily Repetitive Pattern AI Suggestions",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))

                        aiReport?.repetitivePatternSuggestions?.forEach { suggestion ->
                            Row(modifier = Modifier.padding(vertical = 4.dp)) {
                                Text("• ", color = MintAccent, fontWeight = FontWeight.Bold)
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaleGreenContainer,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // User Feedback Tracking Dashboard Portal
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("user_feedback_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "User Feedback & Satisfaction Telemetry",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Log feedback, feature requests, or report system issues to guide ongoing platform evolution.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Star rating
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Satisfaction: ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        (1..5).forEach { star ->
                            IconButton(
                                onClick = { ratingInt = star },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (star <= ratingInt) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "$star Stars",
                                    tint = GracedGold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Feedback Category
                    Text(
                        "Type",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("FEATURE_REQUEST", "BUG_REPORT", "SATISFACTION").forEach { type ->
                            FilterChip(
                                selected = feedbackType == type,
                                onClick = { feedbackType = type },
                                label = { Text(type.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = feedbackMessage,
                        onValueChange = { feedbackMessage = it },
                        label = { Text("Your Feedback or Request") },
                        placeholder = { Text("What feature or financial workflow would you like next?") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(85.dp)
                            .testTag("feedback_message_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            if (feedbackMessage.isNotBlank()) {
                                viewModel.submitFeedback(feedbackType, ratingInt, feedbackMessage)
                                feedbackMessage = ""
                                showSubmittedBanner = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavyPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("submit_feedback_button")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Log User Feedback")
                    }

                    AnimatedVisibility(
                        visible = showSubmittedBanner,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = financeColors.positiveContainer,
                            border = BorderStroke(1.dp, financeColors.positive.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = financeColors.positive,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Feedback logged! Thank you for helping improve GFinance.",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = financeColors.positive
                                )
                            }
                        }
                    }

                    if (feedbackList.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Tracked Feedback History (${feedbackList.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        feedbackList.take(3).forEach { fb ->
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${fb.feedbackType} (${fb.rating}★)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = dateFormat.format(Date(fb.timestampMillis)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = fb.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // #GRACED footer
        item {
            GracedFooter()
        }
    }
}
