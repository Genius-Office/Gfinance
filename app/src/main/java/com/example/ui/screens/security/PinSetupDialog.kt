package com.example.ui.screens.security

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.LanguageService
import com.example.domain.security.AppLockManager
import com.example.ui.theme.ExpenseRedDarkSurface
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun PinSetupDialog(
    title: String = stringResource(R.string.pin_setup_title),
    onDismiss: () -> Unit,
    onPinSetSuccess: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(1) } // 1: Enter, 2: Confirm
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val activePin = if (step == 1) firstPin else confirmPin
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

    fun onNumberClick(num: String) {
        if (isSaving) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        errorMessage = null
        if (step == 1) {
            if (firstPin.length < 6) {
                firstPin += num
            }
        } else {
            if (confirmPin.length < firstPin.length.coerceAtLeast(4)) {
                confirmPin += num
            }
        }
    }

    fun onBackspaceClick() {
        if (isSaving) return
        errorMessage = null
        if (step == 1) {
            if (firstPin.isNotEmpty()) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                firstPin = firstPin.dropLast(1)
            }
        } else {
            if (confirmPin.isNotEmpty()) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                confirmPin = confirmPin.dropLast(1)
            }
        }
    }

    fun onContinue() {
        if (isSaving) return
        if (step == 1) {
            if (firstPin.length < 4) {
                errorMessage = LanguageService.getLocalizedString(context, R.string.pin_err_length)
                triggerErrorShake()
                return
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            step = 2
            confirmPin = ""
            errorMessage = null
        } else {
            if (confirmPin != firstPin) {
                // Only clear confirmPin and shake; keep step 2 and firstPin intact
                errorMessage = LanguageService.getLocalizedString(context, R.string.pin_err_mismatch)
                confirmPin = ""
                triggerErrorShake()
                return
            }

            isSaving = true
            coroutineScope.launch {
                try {
                    val saved = AppLockManager.savePinAsync(firstPin)
                    if (saved) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPinSetSuccess(firstPin)
                    } else {
                        errorMessage = LanguageService.getLocalizedString(context, R.string.pin_err_save_failed)
                        triggerErrorShake()
                    }
                } finally {
                    isSaving = false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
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
                    .testTag("pin_setup_card"),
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
                    // Header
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
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = Color(0xFF00E599),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (step == 1) title else stringResource(R.string.pin_confirm_title),
                                fontSize = 17.sp,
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
                        text = if (step == 1) {
                            stringResource(R.string.pin_enter_prompt)
                        } else {
                            stringResource(R.string.pin_reenter_prompt, firstPin.length)
                        },
                        fontSize = 13.sp,
                        color = Color(0xFF88A2B8),
                        textAlign = TextAlign.Center
                    )

                    // Masked PIN dots with spring fill animation & mismatch shake
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(vertical = 10.dp)
                            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                    ) {
                        val length = activePin.length
                        val dotCount = if (step == 2) firstPin.length else maxOf(4, length)
                        for (i in 0 until dotCount) {
                            val isFilled = i < length
                            val dotScale by animateFloatAsState(
                                targetValue = if (isFilled) 1.18f else 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "setup_dot_scale_$i"
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (isFilled) Color(0xFF00E599) else Color(0xFF162D42),
                                animationSpec = tween(durationMillis = 150),
                                label = "setup_dot_color_$i"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (isFilled) Color(0xFF00E599) else Color(0xFF284862),
                                animationSpec = tween(durationMillis = 150),
                                label = "setup_dot_border_$i"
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

                    // Error text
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

                    // Numeric Keypad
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
                                            .clickable {
                                                when (key) {
                                                    "C" -> {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        if (step == 1) firstPin = "" else confirmPin = ""
                                                        errorMessage = null
                                                    }
                                                    "DEL" -> onBackspaceClick()
                                                    else -> onNumberClick(key)
                                                }
                                            }
                                            .testTag("pin_key_$key"),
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

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (step == 2) {
                                    step = 1
                                    confirmPin = ""
                                    errorMessage = null
                                } else {
                                    onDismiss()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF1B384F))
                        ) {
                            Text(
                                text = stringResource(if (step == 2) R.string.action_back else R.string.action_cancel),
                                color = Color(0xFF88A2B8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        val canSubmit = !isSaving && (if (step == 1) firstPin.length >= 4 else confirmPin.length == firstPin.length)
                        Button(
                            onClick = { onContinue() },
                            enabled = canSubmit,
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
                                text = when {
                                    isSaving -> stringResource(R.string.pin_saving)
                                    step == 1 -> stringResource(R.string.action_continue)
                                    else -> stringResource(R.string.pin_save_btn)
                                },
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
