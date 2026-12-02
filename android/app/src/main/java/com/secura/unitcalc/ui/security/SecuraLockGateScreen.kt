package com.secura.unitcalc.ui.security

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secura.unitcalc.ui.theme.LocalSecuraDisplayFont
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraLockerEmblem
import com.secura.unitcalc.ui.theme.SecuraTooltip
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import com.secura.unitcalc.ui.theme.contrastOnColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PinVerifyVisualState { IDLE, VERIFYING, SUCCESS, WRONG }

/**
 * Direct expressive PIN + Biometric Gate shown when Calculator Disguise is disabled.
 * Features exact PIN length slots (no extra phantom slot), biometric shortcut at card top-right,
 * Backspace bottom-left, Check button bottom-right (faded until PIN entered, fills on verify,
 * green ✓ on match, red ✕ shake + auto-clear on wrong), and reshuffling digits per attempt.
 */
@Composable
fun SecuraLockGateScreen(
    expectedPinLength: Int = 4,
    biometricAvailable: Boolean,
    onEvaluatePin: suspend (String) -> Boolean,
    onRequestBiometricUnlock: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val displayFont = LocalSecuraDisplayFont.current

    val targetLen = expectedPinLength.coerceIn(4, 12)
    var attemptSeed by remember { mutableIntStateOf(0) }
    val shuffledDigits = remember(attemptSeed) { (0..9).map { it.toString() }.shuffled() }

    var entered by remember { mutableStateOf("") }
    var verifyState by remember { mutableStateOf(PinVerifyVisualState.IDLE) }
    val shakeOffset = remember { Animatable(0f) }

    val checkFillProgress by animateFloatAsState(
        targetValue = if (verifyState == PinVerifyVisualState.VERIFYING) 1f else 0f,
        animationSpec = if (verifyState == PinVerifyVisualState.VERIFYING) tween(1400) else tween(120),
        label = "gate_check_fill"
    )

    fun submit(pin: String) {
        if (verifyState == PinVerifyVisualState.VERIFYING || pin.length < targetLen) return
        scope.launch {
            verifyState = PinVerifyVisualState.VERIFYING
            val matched = onEvaluatePin(pin)
            if (matched) {
                verifyState = PinVerifyVisualState.SUCCESS
                delay(180)
            } else {
                verifyState = PinVerifyVisualState.WRONG
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                entered = ""
                attemptSeed += 1
                for (dx in listOf(-18f, 18f, -14f, 14f, -8f, 8f, 0f)) {
                    shakeOffset.animateTo(dx, spring(stiffness = Spring.StiffnessHigh))
                }
                delay(420)
                verifyState = PinVerifyVisualState.IDLE
            }
        }
    }

    val isChecking = verifyState == PinVerifyVisualState.VERIFYING
    val readyToCheck = entered.length >= targetLen

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Secura",
                    fontFamily = displayFont,
                    fontSize = 25.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Elevated Lock Card with Biometric at top-right & exact slot count (zero phantom extra slot)
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = shakeOffset.value }
            ) {
                Box(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                    if (biometricAvailable) {
                        Box(modifier = Modifier.align(Alignment.TopEnd)) {
                            SecuraTooltipIconButton(
                                tooltip = "Biometric Unlock",
                                icon = Icons.Rounded.Fingerprint,
                                onClick = onRequestBiometricUnlock,
                                enabled = !isChecking,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SecuraLockerEmblem(size = 62.dp)
                        Text("Unlock Your Vault", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(
                            "Enter your $targetLen-digit PIN",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        val visibleSlots = maxOf(targetLen, entered.length)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (visibleSlots > 6) 6.dp else 10.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            for (i in 0 until visibleSlots) {
                                val filled = i < entered.length
                                val active = i == entered.length && verifyState == PinVerifyVisualState.IDLE
                                val slotBg by animateColorAsState(
                                    targetValue = when {
                                        verifyState == PinVerifyVisualState.WRONG -> SecuraColors.Rose.copy(alpha = 0.22f)
                                        verifyState == PinVerifyVisualState.SUCCESS -> SecuraColors.Emerald
                                        filled -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    label = "slot_bg"
                                )
                                val dotScale by animateFloatAsState(
                                    targetValue = if (filled) 1f else 0f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "slot_dot"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(
                                            width = when {
                                                visibleSlots > 6 -> 32.dp
                                                visibleSlots > 4 -> 40.dp
                                                else -> 48.dp
                                            },
                                            height = 54.dp
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(slotBg)
                                        .then(
                                            if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                            else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (filled) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                                                .clip(CircleShape)
                                                .background(
                                                    if (verifyState == PinVerifyVisualState.SUCCESS) Color.White
                                                    else contrastOnColor(MaterialTheme.colorScheme.primary)
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        if (verifyState == PinVerifyVisualState.WRONG) {
                            Text(
                                "Wrong PIN · Digits reshuffled",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SecuraColors.Rose
                            )
                        }
                    }
                }
            }

            // Shuffled Keypad: Backspace bottom-left | 10th digit middle | Animated Check/Cross bottom-right
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 14.dp)
            ) {
                for (r in 0..2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        for (c in 0..2) {
                            val digit = shuffledDigits[r * 3 + c]
                            GateDigitButton(
                                label = digit,
                                fontFamily = displayFont,
                                enabled = !isChecking && entered.length < 12,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    entered += digit
                                }
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Backspace on bottom-left (under 7)
                    SecuraTooltip(label = "Backspace") {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .size(68.dp)
                                .shadow(3.dp, CircleShape)
                                .clip(CircleShape)
                                .clickable(enabled = !isChecking && entered.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    entered = entered.dropLast(1)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "Backspace",
                                    tint = if (entered.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }

                    // 10th shuffled digit middle
                    GateDigitButton(
                        label = shuffledDigits[9],
                        fontFamily = displayFont,
                        enabled = !isChecking && entered.length < 12,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            entered += shuffledDigits[9]
                        }
                    )

                    // Check button bottom-right (faded until PIN entered, fills on verify, Green Check / Red Cross shake)
                    val checkBtnColor by animateColorAsState(
                        targetValue = when (verifyState) {
                            PinVerifyVisualState.SUCCESS -> SecuraColors.Emerald
                            PinVerifyVisualState.WRONG -> SecuraColors.Rose
                            PinVerifyVisualState.VERIFYING -> MaterialTheme.colorScheme.primary
                            PinVerifyVisualState.IDLE -> if (readyToCheck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        animationSpec = tween(220),
                        label = "check_btn_color"
                    )
                    val checkIconColor = when {
                        verifyState == PinVerifyVisualState.SUCCESS || verifyState == PinVerifyVisualState.WRONG -> Color.White
                        readyToCheck || isChecking -> contrastOnColor(MaterialTheme.colorScheme.primary)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    }

                    SecuraTooltip(label = "Verify & Unlock") {
                        Surface(
                            shape = CircleShape,
                            color = checkBtnColor,
                            modifier = Modifier
                                .size(68.dp)
                                .graphicsLayer {
                                    translationX = if (verifyState == PinVerifyVisualState.WRONG) shakeOffset.value * 0.6f else 0f
                                }
                                .shadow(if (readyToCheck) 6.dp else 1.dp, CircleShape)
                                .clip(CircleShape)
                                .clickable(enabled = readyToCheck && !isChecking) { submit(entered) }
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (verifyState == PinVerifyVisualState.VERIFYING && checkFillProgress > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight(checkFillProgress.coerceIn(0f, 1f))
                                            .align(Alignment.BottomCenter)
                                            .background(Color.White.copy(alpha = 0.25f))
                                    )
                                }
                                AnimatedContent(
                                    targetState = verifyState == PinVerifyVisualState.WRONG,
                                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                                    label = "check_icon_morph"
                                ) { isWrong ->
                                    Icon(
                                        imageVector = if (isWrong) Icons.Rounded.Close else Icons.Rounded.Check,
                                        contentDescription = "Verify",
                                        tint = checkIconColor,
                                        modifier = Modifier.size(28.dp)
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

@Composable
private fun GateDigitButton(
    label: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 18.dp else 34.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "gate_btn_corner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "gate_btn_scale"
    )

    Surface(
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .size(68.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(3.dp, RoundedCornerShape(corner))
            .clip(RoundedCornerShape(corner))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                fontFamily = fontFamily,
                fontSize = 23.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
