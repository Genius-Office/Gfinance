package com.example.ui.screens.security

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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.domain.LanguageService
import com.example.domain.security.AppLockManager
import com.example.domain.security.AuthMethod
import com.example.domain.security.BiometricStatus
import com.example.ui.theme.CrimsonExpense
import com.example.ui.theme.ExpenseRedDarkSurface
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun AppLockScreen(
    activity: FragmentActivity?,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var isLockoutActive by remember { mutableStateOf(AppLockManager.isLockoutActive()) }
    var lockoutSeconds by remember { mutableIntStateOf(AppLockManager.getRemainingLockoutSeconds()) }
    var showForgotPinDialog by remember { mutableStateOf(false) }
    var confirmResetStep by remember { mutableStateOf(false) }

    val currentAuthMethod by AppLockManager.currentAuthMethodFlow.collectAsState()
    val configuredPinLength by AppLockManager.configuredPinLengthFlow.collectAsState()
    val isKeystoreRecoveryNeeded by AppLockManager.isKeystoreRecoveryNeededFlow.collectAsState()
    val hasExplicitLength = remember(configuredPinLength) { AppLockManager.hasExplicitPinLength() }
    val biometricStatus = remember(context) { AppLockManager.checkBiometricStatus(context) }

    val showBioButton = currentAuthMethod == AuthMethod.BIOMETRIC &&
            biometricStatus == BiometricStatus.AVAILABLE &&
            activity != null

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

    fun launchBiometricPrompt(
        title: String = LanguageService.getLocalizedString(context, R.string.lock_unlock_title),
        subtitle: String = LanguageService.getLocalizedString(context, R.string.lock_biometric_subtitle)
    ) {
        if (activity == null || biometricStatus != BiometricStatus.AVAILABLE) return
        AppLockManager.authenticateWithBiometrics(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negativeButtonText = LanguageService.getLocalizedString(context, R.string.lock_use_pin),
            onSuccess = {
                onUnlocked()
            },
            onError = { errorCode, errString ->
                val isUserCancel = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                if (!isUserCancel) {
                    errorMessage = errString.toString().ifBlank {
                        LanguageService.getLocalizedString(context, R.string.lock_bio_unavailable)
                    }
                }
            },
            onFailed = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                errorMessage = LanguageService.getLocalizedString(context, R.string.lock_bio_failed)
            }
        )
    }

    fun submitPin(pinToCheck: String) {
        if (isLockoutActive || isVerifying) return
        isVerifying = true
        coroutineScope.launch {
            try {
                val matches = AppLockManager.verifyPinAsync(pinToCheck)
                if (matches) {
                    errorMessage = null
                    onUnlocked()
                } else {
                    triggerErrorShake()
                    if (AppLockManager.isLockoutActive()) {
                        isLockoutActive = true
                        lockoutSeconds = AppLockManager.getRemainingLockoutSeconds()
                        errorMessage = LanguageService.getLocalizedString(
                            context,
                            R.string.lock_too_many_attempts,
                            lockoutSeconds
                        )
                    } else {
                        val attempts = AppLockManager.getFailedAttempts()
                        val nextLockoutAt = if (attempts < 5) 5 else 10
                        val attemptsLeft = (nextLockoutAt - attempts).coerceAtLeast(1)
                        errorMessage = LanguageService.getLocalizedString(
                            context,
                            R.string.lock_incorrect_pin,
                            attemptsLeft
                        )
                    }
                    enteredPin = ""
                }
            } finally {
                isVerifying = false
            }
        }
    }

    // Countdown timer for lockout (polls elapsed realtime while lockout is active so timer never freezes)
    LaunchedEffect(isLockoutActive) {
        while (isLockoutActive) {
            val remaining = AppLockManager.getRemainingLockoutSeconds()
            lockoutSeconds = remaining
            if (remaining <= 0) {
                isLockoutActive = false
                errorMessage = null
                break
            }
            delay(500L)
        }
    }

    // Auto-launch biometric prompt when lock screen appears if biometric is active & available
    LaunchedEffect(showBioButton) {
        if (showBioButton && !isLockoutActive) {
            delay(300L)
            launchBiometricPrompt()
        }
    }

    fun handlePinKey(key: String) {
        if (isLockoutActive || isVerifying) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        errorMessage = null

        val targetLength = AppLockManager.getConfiguredPinLength()
        val maxDigits = if (hasExplicitLength) targetLength else 6

        if (enteredPin.length < maxDigits) {
            val newPin = enteredPin + key
            enteredPin = newPin

            // Auto-verify ONLY when exact configured PIN length is reached
            if (hasExplicitLength && newPin.length == targetLength) {
                submitPin(newPin)
            }
        }
    }

    fun handleBackspace() {
        if (isVerifying) return
        if (enteredPin.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    // Forgot PIN recovery dialog — requires OS Device Credential / Biometric verification before resetting lock
    if (showForgotPinDialog) {
        AlertDialog(
            onDismissRequest = {
                showForgotPinDialog = false
                confirmResetStep = false
            },
            title = {
                Text(
                    text = stringResource(
                        if (confirmResetStep) R.string.lock_verify_identity else R.string.lock_forgot_pin_title
                    ),
                    fontWeight = FontWeight.Bold,
                    color = PureWhite
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!confirmResetStep) {
                        Text(
                            text = stringResource(
                                if (biometricStatus == BiometricStatus.AVAILABLE && activity != null) {
                                    R.string.lock_forgot_pin_bio_body
                                } else {
                                    R.string.lock_forgot_pin_body
                                }
                            ),
                            fontSize = 13.5.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.lock_forgot_pin_confirm_body),
                            fontSize = 13.5.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            },
            confirmButton = {
                if (!confirmResetStep && biometricStatus == BiometricStatus.AVAILABLE && activity != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { confirmResetStep = true }) {
                            Text(
                                text = stringResource(R.string.lock_reset_lock_btn),
                                color = ExpenseRedDarkSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = {
                                showForgotPinDialog = false
                                launchBiometricPrompt(
                                    title = LanguageService.getLocalizedString(context, R.string.lock_emergency_bio_title),
                                    subtitle = LanguageService.getLocalizedString(context, R.string.lock_emergency_bio_sub)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E599),
                                contentColor = Color(0xFF07121B)
                            )
                        ) {
                            Text(stringResource(R.string.lock_use_biometrics), fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (!confirmResetStep) {
                    Button(
                        onClick = { confirmResetStep = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonExpense,
                            contentColor = PureWhite
                        )
                    ) {
                        Text(stringResource(R.string.lock_reset_app_lock), fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = {
                            showForgotPinDialog = false
                            confirmResetStep = false
                            if (activity != null) {
                                AppLockManager.authenticateWithDeviceCredential(
                                    activity = activity,
                                    title = LanguageService.getLocalizedString(context, R.string.lock_verify_screen_title),
                                    subtitle = LanguageService.getLocalizedString(context, R.string.lock_verify_screen_sub),
                                    onSuccess = {
                                        AppLockManager.resetLockWithVerification()
                                        onUnlocked()
                                    },
                                    onError = { _, errMsg ->
                                        errorMessage = errMsg.toString().ifBlank {
                                            LanguageService.getLocalizedString(context, R.string.lock_device_cred_required)
                                        }
                                    }
                                )
                            } else {
                                errorMessage = LanguageService.getLocalizedString(context, R.string.lock_device_cred_failed)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonExpense,
                            contentColor = PureWhite
                        )
                    ) {
                        Text(stringResource(R.string.lock_verify_reset_btn), fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showForgotPinDialog = false
                        confirmResetStep = false
                    }
                ) {
                    Text(stringResource(R.string.action_cancel), color = Color(0xFF88A2B8))
                }
            },
            containerColor = Color(0xFF0C1D2E),
            shape = RoundedCornerShape(16.dp)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04101A))
            .systemBarsPadding()
            .clickable(enabled = false) {}
            .testTag("app_lock_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 380.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // App Icon & Lock Badge
            Box(contentAlignment = Alignment.BottomEnd) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF072421),
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = Color(0xFF00E599),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF04101A),
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF00E599),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "GFinance",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isLockoutActive -> stringResource(R.string.lock_locked_failed_sub)
                        showBioButton -> stringResource(R.string.lock_touch_bio_or_pin, configuredPinLength)
                        hasExplicitLength -> stringResource(R.string.lock_enter_n_pin, configuredPinLength)
                        else -> stringResource(R.string.lock_enter_pin_generic)
                    },
                    fontSize = 13.sp,
                    color = if (isLockoutActive) ExpenseRedDarkSurface else Color(0xFF88A2B8),
                    textAlign = TextAlign.Center
                )
            }

            // Masked PIN dots with spring fill + horizontal error shake
            val dotCount = if (hasExplicitLength) configuredPinLength else maxOf(4, enteredPin.length)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(vertical = 12.dp)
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
                        label = "lock_dot_scale_$i"
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (isFilled) Color(0xFF00E599) else Color(0xFF132B40),
                        animationSpec = tween(durationMillis = 160),
                        label = "lock_dot_color_$i"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (isFilled) Color(0xFF00E599) else Color(0xFF224460),
                        animationSpec = tween(durationMillis = 160),
                        label = "lock_dot_border_$i"
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .scale(dotScale)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(1.2.dp, borderColor, CircleShape)
                    )
                }
            }

            // Keystore recovery banner if device keystore was invalidated (e.g. after OS restore/lock reset)
            AnimatedVisibility(
                visible = isKeystoreRecoveryNeeded,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF3B2A08),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.lock_keys_changed),
                            color = Color(0xFFFDE68A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                        TextButton(
                            onClick = {
                                confirmResetStep = true
                                showForgotPinDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.lock_recover_device_btn),
                                color = Color(0xFF00E599),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Animated error or lockout banner
            AnimatedVisibility(
                visible = errorMessage != null || isLockoutActive,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonExpense.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ExpenseRedDarkSurface.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isLockoutActive) {
                            stringResource(R.string.lock_wait_seconds, lockoutSeconds)
                        } else {
                            errorMessage ?: ""
                        },
                        color = ExpenseRedDarkSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Keypad
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val bottomLeftKey = when {
                    showBioButton -> "BIO"
                    !hasExplicitLength -> "OK"
                    else -> "EMPTY"
                }
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf(bottomLeftKey, "0", "DEL")
                )

                for (row in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (key in row) {
                            if (key == "EMPTY") {
                                Spacer(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                )
                            } else {
                                val keyEnabled = !isLockoutActive && !isVerifying && (key != "OK" || enteredPin.length >= 4)
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = keyEnabled) {
                                            when (key) {
                                                "BIO" -> {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    launchBiometricPrompt()
                                                }
                                                "OK" -> submitPin(enteredPin)
                                                "DEL" -> handleBackspace()
                                                else -> handlePinKey(key)
                                            }
                                        }
                                        .testTag("app_lock_key_$key"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (key == "OK" && keyEnabled) Color(0xFF072421) else Color(0xFF0C1D2E),
                                    border = BorderStroke(
                                        1.dp,
                                        if (key == "OK" && keyEnabled) Color(0xFF00E599) else Color(0xFF183850)
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        when (key) {
                                            "DEL" -> {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                    contentDescription = stringResource(R.string.lock_backspace_cd),
                                                    tint = Color(0xFF88A2B8),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            "BIO" -> {
                                                Icon(
                                                    imageVector = Icons.Default.Fingerprint,
                                                    contentDescription = stringResource(R.string.lock_biometric_cd),
                                                    tint = Color(0xFF00E599),
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                            "OK" -> {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.lock_submit_pin_cd),
                                                    tint = if (keyEnabled) Color(0xFF00E599) else Color(0xFF47637A),
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            else -> {
                                                Text(
                                                    text = key,
                                                    fontSize = 20.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PureWhite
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

            // Explicit unlock button when legacy PIN length is unknown and >= 4 digits entered
            if (!hasExplicitLength && enteredPin.length in 4..6 && !isLockoutActive) {
                Button(
                    onClick = { submitPin(enteredPin) },
                    enabled = !isVerifying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E599),
                        contentColor = Color(0xFF07121B)
                    )
                ) {
                    Text(
                        text = stringResource(R.string.lock_unlock_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            // Forgot PIN recovery button
            TextButton(
                onClick = {
                    confirmResetStep = false
                    showForgotPinDialog = true
                },
                modifier = Modifier.testTag("app_lock_forgot_pin")
            ) {
                Text(
                    text = stringResource(R.string.lock_forgot_pin_btn),
                    color = Color(0xFF88A2B8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
