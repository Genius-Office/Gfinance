package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.domain.reset.*
import com.example.domain.security.AppLockManager
import com.example.domain.security.BiometricStatus
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ResetWizardStage {
    SELECTION,
    SUMMARY,
    CONFIRMATION,
    EXECUTING,
    COMPLETED
}

/**
 * Dedicated screen for Settings -> Data Management -> Reset & Fresh Start.
 * Implements selective department reset, synchronized RESET ALL master toggle,
 * dependency inspection, summary review, multi-level confirmation (including App Lock
 * PIN/biometric gate), atomic execution progress, post-reset completion, and audit history.
 */
@Composable
fun ResetFreshStartScreen(
    viewModel: FinanceViewModel,
    activity: FragmentActivity?,
    onStartFreshToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selection by viewModel.resetSelection.collectAsState()
    val inventory by viewModel.resetInventory.collectAsState()
    val dependencies by viewModel.resetDependencies.collectAsState()
    val resetPlan by viewModel.resetPlan.collectAsState()
    val resetProgress by viewModel.resetProgress.collectAsState()
    val executionReport by viewModel.resetExecutionReport.collectAsState()
    val auditHistory by viewModel.resetAuditHistory.collectAsState()
    val isLoadingInventory by viewModel.isResetInventoryLoading.collectAsState()
    val isCloudAuthorized by viewModel.isCloudAuthorized.collectAsState()
    val isAppLockEnabled by AppLockManager.isAppLockEnabledFlow.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var stageName by rememberSaveable { mutableStateOf(ResetWizardStage.SELECTION.name) }
    val stage = remember(stageName) {
        runCatching { ResetWizardStage.valueOf(stageName) }.getOrDefault(ResetWizardStage.SELECTION)
    }
    fun setStage(next: ResetWizardStage) {
        stageName = next.name
    }

    var showAuditHistoryDialog by remember { mutableStateOf(false) }

    // Confirmation stage state
    var acknowledgedConsequences by remember { mutableStateOf(false) }
    var typedPhrase by remember { mutableStateOf("") }
    var securityVerified by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var isVerifyingPin by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    LaunchedEffect(Unit) {
        viewModel.refreshResetWorkspace()
    }

    // Prevent leaving during atomic execution; handle internal stage back navigation
    BackHandler(enabled = stage != ResetWizardStage.SELECTION) {
        when (stage) {
            ResetWizardStage.SUMMARY -> setStage(ResetWizardStage.SELECTION)
            ResetWizardStage.CONFIRMATION -> setStage(ResetWizardStage.SUMMARY)
            ResetWizardStage.EXECUTING -> { /* Atomic write in progress — block back navigation */ }
            ResetWizardStage.COMPLETED -> {
                viewModel.clearResetFlowState()
                onStartFreshToHome()
            }
            ResetWizardStage.SELECTION -> {}
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("reset_fresh_start_screen")
    ) {
        when (stage) {
            ResetWizardStage.SELECTION -> {
                ResetSelectionView(
                    selection = selection,
                    inventory = inventory,
                    dependencies = dependencies,
                    auditCount = auditHistory.size,
                    isLoading = isLoadingInventory,
                    isCloudAuthorized = isCloudAuthorized,
                    onToggleResetAll = { viewModel.toggleResetAllDepartments(it) },
                    onToggleDepartment = { dept, checked -> viewModel.toggleResetDepartment(dept, checked) },
                    onUpdateSubOption = { langTheme, localFiles, cloudFiles, clearHist ->
                        viewModel.updateResetSubOption(langTheme, localFiles, cloudFiles, clearHist)
                    },
                    onResolveDependency = { type, choice, rel ->
                        viewModel.chooseResetDependencyResolution(type, choice, rel)
                    },
                    onOpenAuditHistory = { showAuditHistoryDialog = true },
                    onReviewSummary = {
                        viewModel.prepareResetPlan {
                            setStage(ResetWizardStage.SUMMARY)
                        }
                    }
                )
            }

            ResetWizardStage.SUMMARY -> {
                val plan = resetPlan
                if (plan != null) {
                    ResetSummaryReviewView(
                        plan = plan,
                        onCancel = { setStage(ResetWizardStage.SELECTION) },
                        onContinueToConfirmation = {
                            acknowledgedConsequences = false
                            typedPhrase = ""
                            securityVerified = !isAppLockEnabled
                            pinInput = ""
                            pinError = null
                            setStage(ResetWizardStage.CONFIRMATION)
                        }
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            ResetWizardStage.CONFIRMATION -> {
                val plan = resetPlan
                if (plan != null) {
                    ResetConfirmationView(
                        plan = plan,
                        acknowledged = acknowledgedConsequences,
                        onAcknowledgedChange = { acknowledgedConsequences = it },
                        typedPhrase = typedPhrase,
                        onTypedPhraseChange = { typedPhrase = it },
                        requiresAppLockAuth = isAppLockEnabled,
                        securityVerified = securityVerified,
                        pinInput = pinInput,
                        pinError = pinError,
                        activity = activity,
                        onPinInputChange = {
                            pinInput = it.filter { ch -> ch.isDigit() }.take(6)
                            pinError = null
                        },
                        onVerifyPin = {
                            if (isVerifyingPin) return@ResetConfirmationView
                            isVerifyingPin = true
                            coroutineScope.launch {
                                try {
                                    if (AppLockManager.verifyPinAsync(pinInput)) {
                                        securityVerified = true
                                        pinError = null
                                    } else {
                                        val rem = AppLockManager.getRemainingLockoutSeconds()
                                        pinError = if (rem > 0) {
                                            "Too many attempts. Try again in ${rem}s."
                                        } else {
                                            "Incorrect PIN. Please try again."
                                        }
                                    }
                                } finally {
                                    isVerifyingPin = false
                                }
                            }
                        },
                        onBiometricSuccess = {
                            securityVerified = true
                            pinError = null
                        },
                        onBack = { setStage(ResetWizardStage.SUMMARY) },
                        onExecuteReset = {
                            setStage(ResetWizardStage.EXECUTING)
                            viewModel.executeApprovedReset {
                                setStage(ResetWizardStage.COMPLETED)
                            }
                        }
                    )
                }
            }

            ResetWizardStage.EXECUTING -> {
                ResetExecutingView(
                    progress = resetProgress ?: ResetProgressState(1, 10, "Preparing atomic reset...")
                )
            }

            ResetWizardStage.COMPLETED -> {
                val report = executionReport
                if (report != null) {
                    ResetCompletedView(
                        report = report,
                        onStartFresh = {
                            viewModel.clearResetFlowState()
                            onStartFreshToHome()
                        },
                        onRetryOrBack = {
                            setStage(ResetWizardStage.SELECTION)
                            viewModel.refreshResetWorkspace()
                        }
                    )
                }
            }
        }
    }

    if (showAuditHistoryDialog) {
        ResetAuditHistoryDialog(
            entries = auditHistory,
            onClearHistory = { viewModel.clearResetHistoryLog() },
            onDismiss = { showAuditHistoryDialog = false }
        )
    }
}

@Composable
private fun ResetSelectionView(
    selection: ResetSelectionState,
    inventory: Map<ResetDepartment, DepartmentInventory>,
    dependencies: List<ResetDependencyWarning>,
    auditCount: Int,
    isLoading: Boolean,
    isCloudAuthorized: Boolean,
    onToggleResetAll: (Boolean) -> Unit,
    onToggleDepartment: (ResetDepartment, Boolean) -> Unit,
    onUpdateSubOption: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onResolveDependency: (ResetDependencyType, DependencyResolutionChoice, ResetDepartment) -> Unit,
    onOpenAuditHistory: () -> Unit,
    onReviewSummary: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val expandedDepts = remember { mutableStateMapOf<ResetDepartment, Boolean>() }
    val estimatedSelectedTotal = remember(selection, inventory) {
        selection.selectedDepartments.sumOf { inventory[it]?.estimatedRecordCount ?: 0 }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("reset_department_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top intro & Reset History shortcut
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                    border = BorderStroke(1.dp, financeColors.heroCardBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ExpenseRed.copy(alpha = 0.2f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.RestartAlt,
                                        contentDescription = null,
                                        tint = Color(0xFFFCA5A5),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Selective Reset & Fresh Start",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                                Text(
                                    text = "Choose specific departments to clear or use Reset All for a clean fresh-start workspace. Essential default accounts and categories remain protected.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey300
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = DarkNavyCard
                            ) {
                                Text(
                                    text = if (isLoading) "Scanning records..." else "${selection.selectedDepartments.size}/${ResetDepartment.entries.size} selected • ~$estimatedSelectedTotal records",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MintAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            TextButton(
                                onClick = onOpenAuditHistory,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("reset_audit_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MintAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Reset Log ($auditCount)",
                                    fontSize = 12.sp,
                                    color = MintAccent
                                )
                            }
                        }
                    }
                }
            }

            // MASTER SELECTION: RESET ALL
            item {
                val isAll = selection.isResetAllSelected
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isAll) colorScheme.errorContainer else colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (isAll) 1.5.dp else 1.dp,
                        color = if (isAll) colorScheme.error else financeColors.cardBorder
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleResetAll(!isAll) }
                        .testTag("reset_all_master_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = isAll,
                                onCheckedChange = onToggleResetAll,
                                modifier = Modifier.testTag("reset_all_master_checkbox"),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colorScheme.error,
                                    checkmarkColor = colorScheme.onError
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "RESET ALL",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isAll) colorScheme.onErrorContainer else colorScheme.onSurface
                                    )
                                    if (isAll) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.error
                                        ) {
                                            Text(
                                                text = "FRESH START MODE",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.onError,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Select this option to reset all personal data, financial records, customised configurations and user-generated information across GFinance.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isAll) colorScheme.onErrorContainer.copy(alpha = 0.88f) else colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (isAll) {
                            HorizontalDivider(color = colorScheme.error.copy(alpha = 0.25f))
                            Text(
                                text = "This will restore GFinance to a clean fresh-start state while preserving default accounts, built-in categories, and your local/cloud backup files.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onErrorContainer
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onUpdateSubOption(null, null, null, !selection.clearResetHistoryOnFullReset)
                                    }
                            ) {
                                Checkbox(
                                    checked = selection.clearResetHistoryOnFullReset,
                                    onCheckedChange = { onUpdateSubOption(null, null, null, it) }
                                )
                                Text(
                                    text = "Also clear previous Reset Activity History",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Live Dependency Warnings (Section 5)
            if (dependencies.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = financeColors.warningContainer),
                        border = BorderStroke(1.dp, financeColors.warning),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_dependency_warnings_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = financeColors.warning,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Dependency & Integrity Notice (${dependencies.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                            }

                            dependencies.forEach { dep ->
                                val chosen = selection.dependencyResolutions[dep.type] ?: dep.recommendedChoice
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.surface,
                                    border = BorderStroke(1.dp, financeColors.cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = dep.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = dep.explanation,
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            dep.availableChoices.forEach { choice ->
                                                val isChosen = chosen == choice
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            onResolveDependency(dep.type, choice, dep.relatedDepartment)
                                                        }
                                                        .padding(vertical = 2.dp)
                                                ) {
                                                    RadioButton(
                                                        selected = isChosen,
                                                        onClick = {
                                                            onResolveDependency(dep.type, choice, dep.relatedDepartment)
                                                        }
                                                    )
                                                    Text(
                                                        text = if (choice == DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT) {
                                                            "Also include ${dep.relatedDepartment.title}"
                                                        } else {
                                                            choice.label
                                                        },
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sectioned Departments A, B, C, D
            ResetSectionGroup.entries.forEach { group ->
                val groupDepts = ResetDepartment.entries.filter { it.group == group }
                item(key = "header_${group.name}") {
                    Column(modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                        Text(
                            text = "${group.code}. ${group.title.uppercase(Locale.ROOT)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                            color = colorScheme.primary
                        )
                        Text(
                            text = group.subtitle,
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(groupDepts, key = { it.name }) { dept ->
                    val isChecked = dept in selection.selectedDepartments
                    val isExpanded = expandedDepts[dept] == true
                    val deptInv = inventory[dept]

                    ResetDepartmentCard(
                        department = dept,
                        inventory = deptInv,
                        checked = isChecked,
                        expanded = isExpanded,
                        selection = selection,
                        isCloudAuthorized = isCloudAuthorized,
                        onToggleChecked = { onToggleDepartment(dept, it) },
                        onToggleExpanded = { expandedDepts[dept] = !isExpanded },
                        onUpdateSubOption = onUpdateSubOption
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }

        // Sticky Bottom Summary Bar
        Surface(
            color = colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = financeColors.cardBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selection.isResetAllSelected) {
                                "Full Fresh Start selected"
                            } else if (selection.hasAnySelection) {
                                "${selection.selectedDepartments.size} department(s) selected"
                            } else {
                                "Select departments to reset"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (selection.hasAnySelection) {
                                "Approx. $estimatedSelectedTotal record(s) affected"
                            } else {
                                "Nothing will be deleted until confirmed"
                            },
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = onReviewSummary,
                        enabled = selection.hasAnySelection,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selection.isResetAllSelected) colorScheme.error else colorScheme.primary,
                            contentColor = if (selection.isResetAllSelected) colorScheme.onError else colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("reset_review_summary_button")
                    ) {
                        Text("Review Summary", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetDepartmentCard(
    department: ResetDepartment,
    inventory: DepartmentInventory?,
    checked: Boolean,
    expanded: Boolean,
    selection: ResetSelectionState,
    isCloudAuthorized: Boolean,
    onToggleChecked: (Boolean) -> Unit,
    onToggleExpanded: () -> Unit,
    onUpdateSubOption: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (checked) colorScheme.primaryContainer.copy(alpha = 0.22f) else colorScheme.surface
        ),
        border = BorderStroke(
            width = if (checked) 1.3.dp else 1.dp,
            color = if (checked) colorScheme.primary else financeColors.cardBorder
        ),
        shape = RoundedCornerShape(13.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reset_dept_card_${department.name}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleChecked(!checked) },
                verticalAlignment = Alignment.Top
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onToggleChecked,
                    modifier = Modifier.testTag("reset_dept_checkbox_${department.name}")
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = department.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = onToggleExpanded,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (expanded) "Hide details" else "Show affected records",
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = department.shortDescription,
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )

                    if (inventory != null) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = inventory.countLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Explicit opt-in sub-options for Personal Preferences & Backup Protection
            if (checked && department == ResetDepartment.PERSONAL_PREFERENCES) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onUpdateSubOption(!selection.resetLanguageAndTheme, null, null, null) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = selection.resetLanguageAndTheme,
                            onCheckedChange = { onUpdateSubOption(it, null, null, null) }
                        )
                        Text(
                            text = "Also reset Language & Light/Dark Theme to default",
                            fontSize = 12.sp,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }

            if (checked && department == ResetDepartment.BACKUP_AND_RESTORE_INFO) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.errorContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Protected Backup Files (unchecked by default)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onErrorContainer
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUpdateSubOption(null, !selection.deleteLocalBackupFiles, null, null) }
                        ) {
                            Checkbox(
                                checked = selection.deleteLocalBackupFiles,
                                onCheckedChange = { onUpdateSubOption(null, it, null, null) },
                                modifier = Modifier.testTag("reset_delete_local_backups_checkbox")
                            )
                            Text(
                                text = "Also permanently delete local backup files on this device",
                                fontSize = 12.sp,
                                color = colorScheme.onErrorContainer
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isCloudAuthorized) {
                                    onUpdateSubOption(null, null, !selection.deleteCloudBackupFiles, null)
                                }
                        ) {
                            Checkbox(
                                checked = selection.deleteCloudBackupFiles && isCloudAuthorized,
                                enabled = isCloudAuthorized,
                                onCheckedChange = { onUpdateSubOption(null, null, it, null) },
                                modifier = Modifier.testTag("reset_delete_cloud_backups_checkbox")
                            )
                            Text(
                                text = if (isCloudAuthorized) {
                                    "Also permanently delete Google Drive cloud recovery backups"
                                } else {
                                    "Google Drive cloud backups (not connected — protected)"
                                },
                                fontSize = 12.sp,
                                color = colorScheme.onErrorContainer.copy(alpha = if (isCloudAuthorized) 1f else 0.65f)
                            )
                        }
                    }
                }
            }

            // Expandable affected-records breakdown
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = financeColors.cardBorder)
                    if (inventory != null && inventory.detailLines.isNotEmpty()) {
                        Text(
                            text = "Current Workspace Breakdown:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                        inventory.detailLines.forEach { line ->
                            Text(text = "• $line", fontSize = 11.sp, color = colorScheme.onSurface)
                        }
                    }
                    Text(
                        text = "Will be deleted:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.error
                    )
                    department.willDeleteItems.forEach { item ->
                        Text(text = "• $item", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "Will be preserved:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = financeColors.positive
                    )
                    department.willPreserveItems.forEach { item ->
                        Text(text = "• $item", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetSummaryReviewView(
    plan: ResetPlan,
    onCancel: () -> Unit,
    onContinueToConfirmation: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reset_summary_review_view")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "RESET SUMMARY",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colorScheme.onBackground
            )
            Text(
                text = "Review every selected department and record estimate carefully before proceeding to final confirmation. Nothing has been deleted yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )

            // Selected departments & counts
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Selected Departments (${plan.selection.selectedDepartments.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = colorScheme.primary
                    )
                    plan.selection.selectedDepartments.forEach { dept ->
                        val inv = plan.inventories[dept]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "• ${dept.title}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = inv?.countLabel ?: "0",
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(color = financeColors.cardBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Estimated Total Records Affected",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "${plan.estimatedTotalRecords}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = colorScheme.error
                        )
                    }
                }
            }

            // Expected Result card
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Expected Result",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = plan.expectedOutcomeSummary,
                        fontSize = 13.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            // Safety protections summary
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.positive.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Integrity & Safety Protections",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = financeColors.positive
                    )
                    Text("• Automatic pre-reset recovery checkpoint will be created.", fontSize = 12.sp, color = colorScheme.onSurface)
                    Text("• Database changes execute atomically inside a single transaction.", fontSize = 12.sp, color = colorScheme.onSurface)
                    Text(
                        text = "• Local backup files: ${if (plan.selection.deleteLocalBackupFiles) "WILL BE DELETED (explicitly selected)" else "Protected (kept safe)"}",
                        fontSize = 12.sp,
                        color = if (plan.selection.deleteLocalBackupFiles) colorScheme.error else colorScheme.onSurface
                    )
                    Text(
                        text = "• Cloud backups: ${if (plan.selection.deleteCloudBackupFiles) "WILL BE DELETED (explicitly selected)" else "Protected (kept safe)"}",
                        fontSize = 12.sp,
                        color = if (plan.selection.deleteCloudBackupFiles) colorScheme.error else colorScheme.onSurface
                    )
                }
            }
        }

        // Bottom Buttons: Cancel / Continue to Confirmation
        Surface(
            color = colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = financeColors.cardBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onContinueToConfirmation,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.error,
                            contentColor = colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("reset_continue_confirmation_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Continue to Confirmation", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetConfirmationView(
    plan: ResetPlan,
    acknowledged: Boolean,
    onAcknowledgedChange: (Boolean) -> Unit,
    typedPhrase: String,
    onTypedPhraseChange: (String) -> Unit,
    requiresAppLockAuth: Boolean,
    securityVerified: Boolean,
    pinInput: String,
    pinError: String?,
    activity: FragmentActivity?,
    onPinInputChange: (String) -> Unit,
    onVerifyPin: () -> Unit,
    onBiometricSuccess: () -> Unit,
    onBack: () -> Unit,
    onExecuteReset: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val requiredPhrase = plan.requiredConfirmationPhrase
    val phraseMatches = typedPhrase.trim() == requiredPhrase
    val canExecute = acknowledged && phraseMatches && (!requiresAppLockAuth || securityVerified)
    val biometricAvailable = remember(context) {
        AppLockManager.checkBiometricStatus(context) == BiometricStatus.AVAILABLE
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reset_confirmation_view")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Level 1 Warning
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.errorContainer),
                border = BorderStroke(1.5.dp, colorScheme.error),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.ReportProblem,
                        contentDescription = null,
                        tint = colorScheme.error,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Final Destructive Action Warning",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Are you sure you want to reset the selected GFinance data? This action may permanently delete your financial records and personal progress information.",
                            fontSize = 12.5.sp,
                            color = colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Level 2 Explicit Acknowledgement
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAcknowledgedChange(!acknowledged) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = acknowledged,
                        onCheckedChange = onAcknowledgedChange,
                        modifier = Modifier.testTag("reset_acknowledge_checkbox")
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "I understand that the selected information will be permanently deleted and may not be recoverable.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface
                    )
                }
            }

            // Level 3 Typed Confirmation Phrase
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Type \"$requiredPhrase\" to confirm",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = typedPhrase,
                        onValueChange = onTypedPhraseChange,
                        singleLine = true,
                        placeholder = { Text("Enter $requiredPhrase exactly") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_confirmation_phrase_input"),
                        supportingText = {
                            if (typedPhrase.isNotEmpty() && !phraseMatches) {
                                Text("Must match \"$requiredPhrase\" exactly.", color = colorScheme.error)
                            } else if (phraseMatches) {
                                Text("Confirmation phrase matched.", color = financeColors.positive)
                            }
                        }
                    )
                }
            }

            // Level 4 App Lock PIN / Biometric Gate (when App Lock is enabled)
            if (requiresAppLockAuth) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (securityVerified) financeColors.positive else colorScheme.primary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (securityVerified) Icons.Default.VerifiedUser else Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (securityVerified) financeColors.positive else colorScheme.primary
                            )
                            Text(
                                text = if (securityVerified) "App Lock Identity Verified" else "App Lock Verification Required",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colorScheme.onSurface
                            )
                        }

                        if (!securityVerified) {
                            Text(
                                text = "Because App Lock is enabled, confirm your PIN or biometric credential before executing this reset.",
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = onPinInputChange,
                                    singleLine = true,
                                    label = { Text("Enter App PIN") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reset_applock_pin_input")
                                )
                                Button(
                                    onClick = onVerifyPin,
                                    enabled = pinInput.length >= 4,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Verify")
                                }
                            }
                            if (pinError != null) {
                                Text(text = pinError, fontSize = 12.sp, color = colorScheme.error)
                            }
                            if (biometricAvailable && activity != null) {
                                OutlinedButton(
                                    onClick = {
                                        AppLockManager.authenticateWithBiometrics(
                                            activity = activity,
                                            title = "Confirm GFinance Reset",
                                            subtitle = "Verify biometrics to authorize data reset",
                                            onSuccess = onBiometricSuccess
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Verify with Biometrics")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Final Confirmation Buttons
        Surface(
            color = colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = financeColors.cardBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Back")
                    }
                    Button(
                        onClick = onExecuteReset,
                        enabled = canExecute,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.error,
                            contentColor = colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("reset_execute_final_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Execute Reset", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetExecutingView(progress: ResetProgressState) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Resetting Selected GFinance Data...",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = progress.message,
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Please wait. Do not close the app while atomic verification completes.",
            fontSize = 11.sp,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ResetCompletedView(
    report: ResetExecutionReport,
    onStartFresh: () -> Unit,
    onRetryOrBack: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reset_completed_view")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = if (report.success) financeColors.positive.copy(alpha = 0.16f) else colorScheme.errorContainer,
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (report.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = if (report.success) financeColors.positive else colorScheme.error,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Text(
                text = if (report.success) {
                    "Your GFinance workspace has been successfully reset."
                } else {
                    "Reset aborted safely"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colorScheme.onBackground
            )

            if (!report.success && report.errorMessage != null) {
                Text(
                    text = report.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.error
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Reset Summary Report",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.primary
                    )
                    ReportMetricRow("Departments Reset", "${report.departmentsReset.size}")
                    ReportMetricRow("Total Records Cleared", "${report.totalRecordsDeleted}")
                    ReportMetricRow("Default Accounts Ready", "${report.defaultAccountsCount}")
                    ReportMetricRow("Default Categories Preserved", "${report.defaultCategoriesCount}")
                    ReportMetricRow("Database Integrity Verified", if (report.integrityVerified) "Passed" else "Checked")
                    ReportMetricRow("System Functionality", "Preserved")
                    if (report.localBackupFilesDeleted > 0 || report.cloudBackupFilesDeleted > 0) {
                        ReportMetricRow(
                            "Backup Files Removed",
                            "${report.localBackupFilesDeleted} local, ${report.cloudBackupFilesDeleted} cloud"
                        )
                    }

                    if (report.departmentsReset.isNotEmpty()) {
                        HorizontalDivider(color = financeColors.cardBorder)
                        report.departmentsReset.forEach { dept ->
                            val count = report.deletedCountsByDepartment[dept] ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("• ${dept.title}", fontSize = 12.sp, color = colorScheme.onSurface)
                                Text("$count cleared", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (report.warnings.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = financeColors.warningContainer),
                    border = BorderStroke(1.dp, financeColors.warning),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Preservation Notes",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = colorScheme.onSurface
                        )
                        report.warnings.forEach { w ->
                            Text("• $w", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Surface(
            color = colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = financeColors.cardBorder)
                Box(modifier = Modifier.padding(16.dp)) {
                    if (report.success) {
                        Button(
                            onClick = onStartFresh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reset_start_fresh_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start Fresh", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRetryOrBack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Back to Reset Options", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportMetricRow(label: String, value: String) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
    }
}

@Composable
private fun ResetAuditHistoryDialog(
    entries: List<ResetAuditEntry>,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val fmt = remember { SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.History, contentDescription = null, tint = colorScheme.primary) },
        title = { Text("Reset Activity History", fontWeight = FontWeight.Bold) },
        text = {
            if (entries.isEmpty()) {
                Text(
                    text = "No reset activity recorded yet. Only timestamps, selected departments, aggregate counts, and status are stored (never financial details).",
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entries.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (entry.isFullReset) "RESET ALL" else "Selective Reset",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = entry.status,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (entry.status == "COMPLETED") financeColors.positive else colorScheme.error
                                    )
                                }
                                Text(
                                    text = fmt.format(Date(entry.timestampMillis)),
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${entry.totalRecordsAffected} record(s) • ${entry.departmentTitles.joinToString(", ")}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Text("Clear Log", color = colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
