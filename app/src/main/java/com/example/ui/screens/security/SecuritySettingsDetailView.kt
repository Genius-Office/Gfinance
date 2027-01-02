package com.example.ui.screens.security

import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import android.widget.Toast
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.domain.CategoryRegistry
import com.example.domain.LanguageService
import com.example.domain.security.AppLockManager
import com.example.domain.security.AuthMethod
import com.example.domain.security.BiometricStatus
import com.example.domain.security.LockTimeoutOption
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.screens.advisory.AdvisoryPrivacySettingsDialog
import com.example.ui.theme.CrimsonExpense
import com.example.ui.theme.ExpenseRedDarkSurface
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Safely unwraps any ContextWrapper chain (e.g. themed/localized Context) to find the host FragmentActivity.
 */
tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

private enum class SensitiveSecurityAction {
    DISABLE_LOCK,
    CHANGE_PIN
}

@Composable
fun SecuritySettingsDetailView(
    activity: FragmentActivity?,
    modifier: Modifier = Modifier,
    viewModel: FinanceViewModel? = null
) {
    val context = LocalContext.current
    val resolvedActivity = activity ?: remember(context) { context.findFragmentActivity() }
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val isAppLockEnabled by AppLockManager.isAppLockEnabledFlow.collectAsState()
    val authMethod by AppLockManager.currentAuthMethodFlow.collectAsState()
    val lockTimeout by AppLockManager.lockTimeoutFlow.collectAsState()
    val isPrivacyScreenEnabled by AppLockManager.privacyScreenEnabledFlow.collectAsState()

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var pinSetupPurpose by remember { mutableStateOf("SETUP") } // "SETUP", "CHANGE"
    var pendingVerificationAction by remember { mutableStateOf<SensitiveSecurityAction?>(null) }
    var showDisableConfirmDialog by remember { mutableStateOf(false) }
    var showTimeoutDropdown by remember { mutableStateOf(false) }
    var showAiPrivacyDialog by remember { mutableStateOf(false) }

    val biometricStatus = remember(context) { AppLockManager.checkBiometricStatus(context) }

    fun executeVerifiedAction(action: SensitiveSecurityAction) {
        when (action) {
            SensitiveSecurityAction.DISABLE_LOCK -> {
                AppLockManager.setAppLockEnabled(false)
                Toast.makeText(
                    context,
                    LanguageService.getLocalizedString(context, R.string.sec_app_lock_disabled),
                    Toast.LENGTH_SHORT
                ).show()
            }
            SensitiveSecurityAction.CHANGE_PIN -> {
                pinSetupPurpose = "CHANGE"
                showPinSetupDialog = true
            }
        }
    }

    fun requestVerificationFor(action: SensitiveSecurityAction) {
        if (!AppLockManager.hasPinConfigured()) {
            executeVerifiedAction(action)
            return
        }
        val canUseBiometric = authMethod == AuthMethod.BIOMETRIC &&
                biometricStatus == BiometricStatus.AVAILABLE

        if (canUseBiometric && resolvedActivity != null) {
            val title = LanguageService.getLocalizedString(
                context,
                if (action == SensitiveSecurityAction.DISABLE_LOCK) {
                    R.string.sec_verify_disable_title
                } else {
                    R.string.sec_verify_change_title
                }
            )
            val subtitle = LanguageService.getLocalizedString(
                context,
                if (action == SensitiveSecurityAction.DISABLE_LOCK) {
                    R.string.sec_verify_disable_bio
                } else {
                    R.string.sec_verify_change_bio
                }
            )
            AppLockManager.authenticateWithBiometrics(
                activity = resolvedActivity,
                title = title,
                subtitle = subtitle,
                negativeButtonText = LanguageService.getLocalizedString(context, R.string.lock_use_pin),
                onSuccess = {
                    executeVerifiedAction(action)
                },
                onError = { errorCode, err ->
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        // User chose PIN fallback
                        pendingVerificationAction = action
                    } else if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.sec_auth_required, err.toString()),
                            Toast.LENGTH_SHORT
                        ).show()
                        pendingVerificationAction = action
                    }
                }
            )
        } else {
            pendingVerificationAction = action
        }
    }

    // Current PIN Verification Dialog (enforced before disabling lock or changing PIN)
    pendingVerificationAction?.let { action ->
        VerifyCurrentPinDialog(
            title = stringResource(
                if (action == SensitiveSecurityAction.DISABLE_LOCK) {
                    R.string.sec_verify_pin_disable
                } else {
                    R.string.sec_verify_current_pin
                }
            ),
            subtitle = stringResource(
                if (action == SensitiveSecurityAction.DISABLE_LOCK) {
                    R.string.sec_enter_pin_disable
                } else {
                    R.string.sec_enter_pin_change
                }
            ),
            onDismiss = { pendingVerificationAction = null },
            onVerified = {
                pendingVerificationAction = null
                executeVerifiedAction(action)
            }
        )
    }

    // PIN Setup / Change Flow
    if (showPinSetupDialog) {
        PinSetupDialog(
            title = stringResource(
                if (pinSetupPurpose == "CHANGE") R.string.sec_change_pin_title else R.string.sec_setup_pin_title
            ),
            onDismiss = { showPinSetupDialog = false },
            onPinSetSuccess = {
                showPinSetupDialog = false
                AppLockManager.setAppLockEnabled(true)
                val msg = LanguageService.getLocalizedString(
                    context,
                    if (pinSetupPurpose == "CHANGE") {
                        R.string.sec_pin_updated_toast
                    } else {
                        R.string.sec_pin_enabled_toast
                    }
                )
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Disable confirmation dialog
    if (showDisableConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDisableConfirmDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.sec_disable_dialog_title),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.sec_disable_dialog_body),
                    fontSize = 13.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisableConfirmDialog = false
                        requestVerificationFor(SensitiveSecurityAction.DISABLE_LOCK)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.sec_disable_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = colorScheme.onSurfaceVariant)
                }
            },
            containerColor = colorScheme.surface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    // Optional AI Advisory Privacy & Cloud Consent Dialog (when FinanceViewModel is attached)
    if (showAiPrivacyDialog && viewModel != null) {
        val advisorySettings by viewModel.advisorySettings.collectAsState()
        val accounts by viewModel.accounts.collectAsState()
        val customCategories by viewModel.customCategories.collectAsState()
        val transactions by viewModel.transactions.collectAsState()
        val allCategoryNames = remember(customCategories, transactions) {
            (CategoryRegistry.expenseCategories.keys +
                CategoryRegistry.incomeCategories.keys +
                customCategories.map { it.name } +
                transactions.map { it.category })
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }
        AdvisoryPrivacySettingsDialog(
            settings = advisorySettings,
            accounts = accounts,
            allCategoryNames = allCategoryNames,
            onUpdateSettings = { viewModel.updateAdvisorySettings(it) },
            onDeleteMemory = { viewModel.deleteAdvisorMemory(it) },
            onDeleteAllChats = { viewModel.deleteAllAdvisoryChats() },
            onDismiss = { showAiPrivacyDialog = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ================= 1. STATUS HERO CARD =================
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_lock_status_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(
                1.2.dp,
                if (isAppLockEnabled) financeColors.positive.copy(alpha = 0.75f) else financeColors.cardBorder
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isAppLockEnabled) financeColors.positiveContainer else colorScheme.surfaceVariant,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isAppLockEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = if (isAppLockEnabled) financeColors.positive else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sec_app_lock_title),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.sec_app_lock_sub),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Status Badge
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isAppLockEnabled) financeColors.positiveContainer else colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isAppLockEnabled) financeColors.positive.copy(alpha = 0.5f) else financeColors.cardBorder
                        )
                    ) {
                        Text(
                            text = stringResource(
                                if (isAppLockEnabled) R.string.sec_enabled_badge else R.string.sec_disabled_badge
                            ),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isAppLockEnabled) financeColors.positive else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = financeColors.cardBorder, thickness = 0.8.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.sec_primary_method),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant,
                            letterSpacing = 0.5.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val primaryMethodLabel = when {
                            !isAppLockEnabled -> stringResource(R.string.sec_not_configured)
                            authMethod == AuthMethod.BIOMETRIC -> stringResource(R.string.sec_biometric_title)
                            else -> stringResource(R.string.sec_pin_code_title)
                        }
                        Text(
                            text = primaryMethodLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isAppLockEnabled) {
                        Button(
                            onClick = { AppLockManager.lockNow() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.sec_lock_now), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = {
                                pinSetupPurpose = "SETUP"
                                showPinSetupDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(stringResource(R.string.sec_set_up), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ================= 2. AUTHENTICATION METHOD SELECTOR =================
        Text(
            text = stringResource(R.string.sec_auth_method_header),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp
        )

        // Method 1: Biometric
        val isBioAvailable = biometricStatus == BiometricStatus.AVAILABLE
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (isBioAvailable) {
                        if (!AppLockManager.hasPinConfigured()) {
                            Toast.makeText(
                                context,
                                LanguageService.getLocalizedString(context, R.string.sec_pin_first_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                            pinSetupPurpose = "SETUP"
                            showPinSetupDialog = true
                        } else {
                            if (resolvedActivity != null) {
                                AppLockManager.authenticateWithBiometrics(
                                    activity = resolvedActivity,
                                    title = LanguageService.getLocalizedString(context, R.string.sec_enable_bio_title),
                                    subtitle = LanguageService.getLocalizedString(context, R.string.sec_enable_bio_sub),
                                    negativeButtonText = LanguageService.getLocalizedString(context, R.string.action_cancel),
                                    onSuccess = {
                                        AppLockManager.setAuthMethod(AuthMethod.BIOMETRIC)
                                        AppLockManager.setAppLockEnabled(true)
                                        Toast.makeText(
                                            context,
                                            LanguageService.getLocalizedString(context, R.string.sec_bio_enabled_toast),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onError = { _, err ->
                                        Toast.makeText(
                                            context,
                                            LanguageService.getLocalizedString(context, R.string.sec_bio_error_toast, err.toString()),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                        }
                    } else if (biometricStatus == BiometricStatus.NOT_ENROLLED) {
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.sec_bio_not_enrolled),
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.sec_bio_not_available),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                .testTag("auth_method_biometric"),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (authMethod == AuthMethod.BIOMETRIC && isAppLockEnabled) {
                    colorScheme.primary.copy(alpha = 0.7f)
                } else {
                    financeColors.cardBorder
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RadioButton(
                        selected = authMethod == AuthMethod.BIOMETRIC && isAppLockEnabled,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colorScheme.primary,
                            unselectedColor = colorScheme.onSurfaceVariant
                        )
                    )

                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = if (isBioAvailable) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.sec_biometric_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isBioAvailable) colorScheme.onSurface else colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when (biometricStatus) {
                                BiometricStatus.AVAILABLE -> stringResource(R.string.sec_biometric_sub)
                                BiometricStatus.NOT_ENROLLED -> stringResource(R.string.sec_bio_enroll_hint)
                                BiometricStatus.NOT_SUPPORTED -> stringResource(R.string.sec_bio_not_available)
                            },
                            fontSize = 12.sp,
                            color = if (biometricStatus == BiometricStatus.NOT_SUPPORTED) {
                                financeColors.expense
                            } else {
                                colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        // Method 2: PIN Code
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (!AppLockManager.hasPinConfigured()) {
                        pinSetupPurpose = "SETUP"
                        showPinSetupDialog = true
                    } else {
                        AppLockManager.setAuthMethod(AuthMethod.PIN)
                        AppLockManager.setAppLockEnabled(true)
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.sec_pin_active_sub),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .testTag("auth_method_pin"),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (authMethod == AuthMethod.PIN && isAppLockEnabled) {
                    colorScheme.primary.copy(alpha = 0.7f)
                } else {
                    financeColors.cardBorder
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RadioButton(
                        selected = authMethod == AuthMethod.PIN && isAppLockEnabled,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colorScheme.primary,
                            unselectedColor = colorScheme.onSurfaceVariant
                        )
                    )

                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Pin,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.sec_pin_code_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.sec_pin_code_sub),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ================= 3. LOCK TIMEOUT & PRIVACY SCREEN =================
        Text(
            text = stringResource(R.string.sec_timing_privacy_header),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Lock Automatically dropdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.sec_lock_auto_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier.clickable { showTimeoutDropdown = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = lockTimeout.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showTimeoutDropdown,
                            onDismissRequest = { showTimeoutDropdown = false }
                        ) {
                            LockTimeoutOption.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            fontWeight = if (option == lockTimeout) FontWeight.Bold else FontWeight.Normal,
                                            color = if (option == lockTimeout) colorScheme.primary else colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        AppLockManager.setLockTimeout(option)
                                        showTimeoutDropdown = false
                                        Toast.makeText(
                                            context,
                                            LanguageService.getLocalizedString(context, R.string.sec_lock_timing_toast, option.label),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = financeColors.cardBorder, thickness = 0.8.dp)

                // Privacy Screen Toggle (FLAG_SECURE)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("privacy_screen_toggle_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.sec_privacy_screen_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.sec_privacy_screen_sub),
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = isPrivacyScreenEnabled,
                        onCheckedChange = { enabled ->
                            AppLockManager.setPrivacyScreenEnabled(enabled)
                            resolvedActivity?.window?.let { win ->
                                if (enabled) {
                                    win.setFlags(
                                        WindowManager.LayoutParams.FLAG_SECURE,
                                        WindowManager.LayoutParams.FLAG_SECURE
                                    )
                                } else {
                                    win.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                                }
                            }
                            Toast.makeText(
                                context,
                                LanguageService.getLocalizedString(
                                    context,
                                    if (enabled) R.string.sec_privacy_enabled_toast else R.string.sec_privacy_disabled_toast
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.testTag("privacy_screen_switch")
                    )
                }
            }
        }

        // ================= 3B. AI ADVISORY PRIVACY & CLOUD CONSENT =================
        Text(
            text = stringResource(R.string.sec_ai_privacy_header),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp
        )

        val aiConsentSummary = if (viewModel != null) {
            val advSettings by viewModel.advisorySettings.collectAsState()
            when {
                !advSettings.aiEnabled -> stringResource(R.string.sec_ai_disabled)
                advSettings.hasConsentedToCloudAi -> stringResource(
                    R.string.sec_ai_cloud_enabled,
                    advSettings.excludedAccountIds.size
                )
                else -> stringResource(R.string.sec_ai_on_device)
            }
        } else {
            stringResource(R.string.sec_ai_manage_sub)
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = viewModel != null) { showAiPrivacyDialog = true }
                .testTag("security_ai_privacy_card"),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sec_ai_privacy_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = aiConsentSummary,
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (viewModel != null) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = stringResource(R.string.sec_open_ai_privacy),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // ================= 4. SECURITY ACTIONS =================
        if (isAppLockEnabled) {
            Text(
                text = stringResource(R.string.sec_actions_header),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurfaceVariant,
                letterSpacing = 0.8.sp
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Action 1: Change PIN (requires verifying current PIN/biometric first!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                requestVerificationFor(SensitiveSecurityAction.CHANGE_PIN)
                            }
                            .padding(14.dp)
                            .testTag("action_change_pin"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Password,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.sec_change_pin_btn),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder, thickness = 0.8.dp)

                    // Action 2: Disable App Lock (requires confirmation + verifying current PIN/biometric!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDisableConfirmDialog = true }
                            .padding(14.dp)
                            .testTag("action_disable_app_lock"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = financeColors.expense,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.sec_disable_lock_btn),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = financeColors.expense
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = financeColors.expense.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        GracedFooter(isDarkBackground = financeColors.isDark)
    }
}

@Composable
private fun VerifyCurrentPinDialog(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    val targetLength = remember { AppLockManager.getConfiguredPinLength() }
    val hasExplicitLength = remember { AppLockManager.hasExplicitPinLength() }
    val shakeOffset = remember { Animatable(0f) }

    fun triggerErrorShake() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        coroutineScope.launch {
            val offsets = listOf(14f, -14f, 10f, -10f, 6f, -6f, 0f)
            for (target in offsets) {
                shakeOffset.animateTo(target, animationSpec = tween(durationMillis = 42))
            }
        }
    }

    fun attemptVerify(pin: String) {
        if (isVerifying) return
        if (AppLockManager.isLockoutActive()) {
            val secs = AppLockManager.getRemainingLockoutSeconds()
            errorMessage = LanguageService.getLocalizedString(context, R.string.sec_temp_locked, secs)
            enteredPin = ""
            triggerErrorShake()
            return
        }
        isVerifying = true
        coroutineScope.launch {
            try {
                if (AppLockManager.verifyPinAsync(pin)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onVerified()
                } else {
                    triggerErrorShake()
                    enteredPin = ""
                    errorMessage = if (AppLockManager.isLockoutActive()) {
                        LanguageService.getLocalizedString(
                            context,
                            R.string.lock_too_many_attempts,
                            AppLockManager.getRemainingLockoutSeconds()
                        )
                    } else {
                        LanguageService.getLocalizedString(context, R.string.sec_incorrect_pin_retry)
                    }
                }
            } finally {
                isVerifying = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .systemBarsPadding()
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 380.dp)
                    .testTag("verify_current_pin_dialog"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF07121B)),
                border = BorderStroke(1.2.dp, Color(0xFF162D42))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF042F28),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = Color(0xFF00E599),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = Color(0xFF88A2B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = subtitle,
                        fontSize = 13.sp,
                        color = Color(0xFF88A2B8),
                        textAlign = TextAlign.Center
                    )

                    val dotCount = if (hasExplicitLength) targetLength else maxOf(4, enteredPin.length)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                    ) {
                        for (i in 0 until dotCount) {
                            val isFilled = i < enteredPin.length
                            val dotScale by animateFloatAsState(
                                targetValue = if (isFilled) 1.18f else 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "verify_dot_scale_$i"
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (isFilled) Color(0xFF00E599) else Color(0xFF162D42),
                                animationSpec = tween(durationMillis = 150),
                                label = "verify_dot_color_$i"
                            )
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .scale(dotScale)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .border(
                                        1.2.dp,
                                        if (isFilled) Color(0xFF00E599) else Color(0xFF284862),
                                        CircleShape
                                    )
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = errorMessage != null,
                        enter = fadeIn(tween(150)) + expandVertically(),
                        exit = fadeOut(tween(120)) + shrinkVertically()
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            color = ExpenseRedDarkSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val rows = listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf("C", "0", "DEL")
                        )

                        for (row in rows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (key in row) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = !isVerifying) {
                                                when (key) {
                                                    "C" -> {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        enteredPin = ""
                                                        errorMessage = null
                                                    }
                                                    "DEL" -> {
                                                        if (enteredPin.isNotEmpty()) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            enteredPin = enteredPin.dropLast(1)
                                                            errorMessage = null
                                                        }
                                                    }
                                                    else -> {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        errorMessage = null
                                                        val maxDigits = if (hasExplicitLength) targetLength else 6
                                                        if (enteredPin.length < maxDigits) {
                                                            val next = enteredPin + key
                                                            enteredPin = next
                                                            if (hasExplicitLength && next.length == targetLength) {
                                                                attemptVerify(next)
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF0C1D2E),
                                        border = BorderStroke(1.dp, Color(0xFF1B384F))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (key == "DEL") {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                    contentDescription = stringResource(R.string.lock_backspace_cd),
                                                    tint = Color(0xFF88A2B8),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = key,
                                                    fontSize = if (key == "C") 14.sp else 19.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (key == "C") ExpenseRedDarkSurface else PureWhite
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF1B384F))
                        ) {
                            Text(
                                text = stringResource(R.string.action_cancel),
                                color = Color(0xFF88A2B8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (!hasExplicitLength) {
                            Button(
                                onClick = { attemptVerify(enteredPin) },
                                enabled = !isVerifying && enteredPin.length >= 4,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF00E599),
                                    contentColor = Color(0xFF07121B),
                                    disabledContainerColor = Color(0xFF132B40),
                                    disabledContentColor = Color(0xFF88A2B8)
                                )
                            ) {
                                Text(
                                    text = stringResource(R.string.sec_verify_btn),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
