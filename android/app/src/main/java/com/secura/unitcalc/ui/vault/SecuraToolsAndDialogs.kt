package com.secura.unitcalc.ui.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.secura.unitcalc.crypto.SecuraCipher
import com.secura.unitcalc.crypto.VaultRepository
import com.secura.unitcalc.ui.security.PinVerifyVisualState
import com.secura.unitcalc.ui.theme.FadingSingleLineHint
import com.secura.unitcalc.ui.theme.LocalSecuraDisplayFont
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraLockerEmblem
import com.secura.unitcalc.ui.theme.SecuraTooltip
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import com.secura.unitcalc.ui.theme.contrastOnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/**
 * Scrambled 0-9 keypad PIN verification screen with top-left Back arrow
 * matching Secura's "Verify Current PIN" screen.
 */
@Composable
fun RandomizedPinVerifyDialog(
    title: String = "Verify Current PIN",
    subtitle: String = "Enter your current PIN to authorize this change",
    expectedLength: Int = 4,
    onDismiss: () -> Unit,
    onVerify: suspend (String) -> String?
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val displayFont = LocalSecuraDisplayFont.current
    val targetLen = expectedLength.coerceIn(4, 12)

    var attemptSeed by remember { mutableIntStateOf(0) }
    val shuffledDigits = remember(attemptSeed) { (0..9).map { it.toString() }.shuffled() }

    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var verifyState by remember { mutableStateOf(PinVerifyVisualState.IDLE) }
    val shakeOffset = remember { Animatable(0f) }

    val checkFillProgress by animateFloatAsState(
        targetValue = if (verifyState == PinVerifyVisualState.VERIFYING) 1f else 0f,
        animationSpec = if (verifyState == PinVerifyVisualState.VERIFYING) tween(1400) else tween(120),
        label = "verify_check_fill"
    )

    fun submitPin(pin: String) {
        if (verifyState == PinVerifyVisualState.VERIFYING || pin.length < targetLen) return
        scope.launch {
            verifyState = PinVerifyVisualState.VERIFYING
            errorMsg = null
            val err = onVerify(pin)
            if (err == null) {
                verifyState = PinVerifyVisualState.SUCCESS
                delay(180)
            } else {
                verifyState = PinVerifyVisualState.WRONG
                errorMsg = err
                entered = ""
                attemptSeed += 1
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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

    Dialog(
        onDismissRequest = { if (!isChecking) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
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
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SecuraTooltipIconButton(
                        tooltip = "Back",
                        icon = SecuraBackIcon,
                        onClick = onDismiss,
                        enabled = !isChecking,
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                    Text("Security Verification", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationX = shakeOffset.value }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SecuraLockerEmblem(size = 54.dp)
                        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

                        Spacer(Modifier.height(6.dp))
                        PinSlotStrip(
                            enteredLength = entered.length,
                            slotCount = maxOf(targetLen, entered.length),
                            isError = verifyState == PinVerifyVisualState.WRONG,
                            isSuccess = verifyState == PinVerifyVisualState.SUCCESS
                        )

                        if (errorMsg != null) {
                            Text(errorMsg!!, color = SecuraColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 18.dp)
                ) {
                    for (r in 0..2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            for (c in 0..2) {
                                val digit = shuffledDigits[r * 3 + c]
                                ExpressiveKeypadCircle(label = digit, fontFamily = displayFont, enabled = !isChecking && entered.length < 12) {
                                    entered += digit
                                    errorMsg = null
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Backspace bottom-left
                        SecuraTooltip(label = "Backspace") {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                tonalElevation = 2.dp,
                                modifier = Modifier
                                    .size(64.dp)
                                    .shadow(4.dp, CircleShape)
                                    .clip(CircleShape)
                                    .clickable(enabled = !isChecking && entered.isNotEmpty()) {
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

                        ExpressiveKeypadCircle(label = shuffledDigits[9], fontFamily = displayFont, enabled = !isChecking && entered.length < 12) {
                            entered += shuffledDigits[9]
                            errorMsg = null
                        }

                        // Check button bottom-right (faded until PIN entered, fills on verify, Green/Red cross shake)
                        val checkColor by animateColorAsState(
                            targetValue = when (verifyState) {
                                PinVerifyVisualState.SUCCESS -> SecuraColors.Emerald
                                PinVerifyVisualState.WRONG -> SecuraColors.Rose
                                PinVerifyVisualState.VERIFYING -> MaterialTheme.colorScheme.primary
                                PinVerifyVisualState.IDLE -> if (readyToCheck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            label = "v_check_color"
                        )
                        val checkFg = when {
                            verifyState == PinVerifyVisualState.SUCCESS || verifyState == PinVerifyVisualState.WRONG -> Color.White
                            readyToCheck || isChecking -> contrastOnColor(MaterialTheme.colorScheme.primary)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        }

                        SecuraTooltip(label = "Verify PIN") {
                            Surface(
                                shape = CircleShape,
                                color = checkColor,
                                modifier = Modifier
                                    .size(64.dp)
                                    .graphicsLayer {
                                        translationX = if (verifyState == PinVerifyVisualState.WRONG) shakeOffset.value * 0.6f else 0f
                                    }
                                    .clip(CircleShape)
                                    .clickable(enabled = readyToCheck && !isChecking) { submitPin(entered) }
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
                                    Icon(
                                        imageVector = if (verifyState == PinVerifyVisualState.WRONG) Icons.Rounded.Close else Icons.Rounded.Check,
                                        contentDescription = "Verify",
                                        tint = checkFg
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

/**
 * Unified PIN-Entry & Confirmation keypad screen for configuring/updating
 * Primary Vault PIN, Decoy PIN, or Panic Shred PIN with matching aesthetics.
 */
@Composable
fun PinSetupKeypadDialog(
    headerTitle: String,
    enterPrompt: String,
    confirmPrompt: String = "Re-enter the new PIN to confirm",
    allowClearOption: Boolean = false,
    onClearPin: (suspend () -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirmNewPin: suspend (String) -> String?
) {
    val scope = rememberCoroutineScope()
    val displayFont = LocalSecuraDisplayFont.current
    var stepConfirm by remember { mutableStateOf(false) }
    var firstPin by remember { mutableStateOf("") }
    var currentInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun handleAdvance() {
        if (currentInput.length < 4) {
            errorMsg = "Enter at least 4 digits."
            return
        }
        if (!stepConfirm) {
            firstPin = currentInput
            currentInput = ""
            errorMsg = null
            stepConfirm = true
        } else if (currentInput != firstPin) {
            errorMsg = "PINs did not match. Try confirming again."
            currentInput = ""
        } else {
            saving = true
            errorMsg = null
            scope.launch {
                val err = onConfirmNewPin(firstPin)
                saving = false
                if (err != null) {
                    errorMsg = err
                    stepConfirm = false
                    firstPin = ""
                    currentInput = ""
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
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
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SecuraTooltipIconButton(
                            tooltip = "Back",
                            icon = SecuraBackIcon,
                            enabled = !saving,
                            tint = MaterialTheme.colorScheme.onBackground,
                            onClick = {
                                if (stepConfirm) {
                                    stepConfirm = false
                                    currentInput = ""
                                    errorMsg = null
                                } else {
                                    onDismiss()
                                }
                            }
                        )
                        Text(headerTitle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    if (allowClearOption && onClearPin != null) {
                        TextButton(enabled = !saving, onClick = {
                            saving = true
                            scope.launch {
                                onClearPin()
                                saving = false
                                onDismiss()
                            }
                        }) {
                            Text("Disable PIN", color = SecuraColors.Rose, fontSize = 12.sp)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SecuraLockerEmblem(size = 54.dp)
                        Text(
                            if (stepConfirm) "Confirm New PIN" else headerTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            if (stepConfirm) confirmPrompt else enterPrompt,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        PinSlotStrip(
                            enteredLength = currentInput.length,
                            slotCount = maxOf(if (stepConfirm) firstPin.length else 4, currentInput.length),
                            isError = errorMsg != null,
                            isSuccess = false
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = SecuraColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            row.forEach { d ->
                                ExpressiveKeypadCircle(label = d, fontFamily = displayFont, enabled = !saving) {
                                    if (currentInput.length < 12) {
                                        currentInput += d
                                        errorMsg = null
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier.size(64.dp).shadow(4.dp, CircleShape).clip(CircleShape).clickable(enabled = !saving && currentInput.isNotEmpty()) {
                                currentInput = currentInput.dropLast(1)
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace")
                            }
                        }

                        ExpressiveKeypadCircle(label = "0", fontFamily = displayFont, enabled = !saving) {
                            if (currentInput.length < 12) {
                                currentInput += "0"
                                errorMsg = null
                            }
                        }

                        val ready = currentInput.length >= 4
                        Surface(
                            shape = CircleShape,
                            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(64.dp).clip(CircleShape).clickable(enabled = ready && !saving) {
                                handleAdvance()
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Continue",
                                    tint = if (ready) contrastOnColor(MaterialTheme.colorScheme.primary) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinSlotStrip(
    enteredLength: Int,
    slotCount: Int,
    isError: Boolean,
    isSuccess: Boolean = false
) {
    Row(horizontalArrangement = Arrangement.spacedBy(if (slotCount > 6) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until slotCount) {
            val filled = i < enteredLength
            val active = i == enteredLength
            Box(
                modifier = Modifier
                    .size(
                        width = when {
                            slotCount > 6 -> 32.dp
                            slotCount > 4 -> 40.dp
                            else -> 48.dp
                        },
                        height = 54.dp
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            isError -> SecuraColors.Rose.copy(alpha = 0.25f)
                            isSuccess -> SecuraColors.Emerald
                            filled -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .then(
                        if (active && !isError) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                        else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (filled) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isSuccess) Color.White else contrastOnColor(MaterialTheme.colorScheme.primary))
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveKeypadCircle(
    label: String,
    fontFamily: FontFamily,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 18.dp else 32.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pin_key_corner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pin_key_scale"
    )

    Surface(
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .size(64.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(4.dp, RoundedCornerShape(corner))
            .clip(RoundedCornerShape(corner))
            .clickable(enabled = enabled, interactionSource = interactionSource, indication = ripple(), onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontFamily = fontFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * Encrypted Website/Username/Password Manager stored inside active Vault namespace.
 */
@Composable
fun PasswordVaultView(
    passwords: List<VaultRepository.VaultPasswordEntry>,
    onSavePassword: (VaultRepository.VaultPasswordEntry) -> Unit,
    onDeletePassword: (String) -> Unit,
    onCopySensitive: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("All") }
    var showEditorFor by remember { mutableStateOf<VaultRepository.VaultPasswordEntry?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    val filtered = remember(passwords, search, categoryFilter) {
        val q = search.trim().lowercase()
        passwords.filter { p ->
            val catOk = categoryFilter == "All" || p.category == categoryFilter
            catOk && (q.isEmpty() || p.siteName.lowercase().contains(q) || p.username.lowercase().contains(q) || p.url.lowercase().contains(q))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f).height(48.dp)) {
                    TextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { FadingSingleLineHint("Search logins...", fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                }
                Button(onClick = { creatingNew = true }, shape = CircleShape, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Login")
                }
            }
        }

        item {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Social", "Finance", "Work", "Email", "Other").forEach { c ->
                    val active = categoryFilter == c
                    Surface(
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clip(CircleShape).clickable { categoryFilter = c }
                    ) {
                        Text(
                            c,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) contrastOnColor(MaterialTheme.colorScheme.primary) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                        Text("No Saved Credentials", fontWeight = FontWeight.Bold)
                        Text("Tap '+ Login' to store encrypted websites, usernames, and generated passwords.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { pw ->
                var reveal by remember(pw.id) { mutableStateOf(false) }
                val strength = remember(pw.password) { SecuraCipher.evaluatePasswordStrength(pw.password) }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        (pw.siteName.ifBlank { pw.url }).take(1).uppercase().ifBlank { "?" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pw.siteName.ifBlank { pw.url }, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (pw.url.isNotBlank()) {
                                    Text(pw.url, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text(pw.category, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }

                        if (pw.username.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                    .clickable { onCopySensitive(pw.username) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pw.username, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy username", modifier = Modifier.size(16.dp))
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                .clickable { onCopySensitive(pw.password) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (reveal) pw.password else "•".repeat(pw.password.length.coerceIn(6, 16)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    strength.label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (strength.tier <= 1) SecuraColors.Rose else SecuraColors.Emerald
                                )
                                Icon(
                                    if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Reveal",
                                    modifier = Modifier.size(18.dp).clickable { reveal = !reveal }
                                )
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy password", modifier = Modifier.size(16.dp))
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showEditorFor = pw }) { Text("Edit") }
                            TextButton(onClick = { onDeletePassword(pw.id) }) { Text("Delete", color = SecuraColors.Rose) }
                        }
                    }
                }
            }
        }
    }

    if (creatingNew || showEditorFor != null) {
        PasswordEditorDialog(
            initial = showEditorFor,
            onDismiss = { creatingNew = false; showEditorFor = null },
            onSave = { entry -> onSavePassword(entry); creatingNew = false; showEditorFor = null }
        )
    }
}

@Composable
private fun PasswordEditorDialog(
    initial: VaultRepository.VaultPasswordEntry?,
    onDismiss: () -> Unit,
    onSave: (VaultRepository.VaultPasswordEntry) -> Unit
) {
    var siteName by remember { mutableStateOf(initial?.siteName ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "Personal") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = { Text(if (initial == null) "Save Encrypted Login" else "Edit Login") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = siteName, onValueChange = { siteName = it }, label = { Text("Website / App Name *") }, shape = RoundedCornerShape(14.dp), singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL (optional)") }, shape = RoundedCornerShape(14.dp), singleLine = true)
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username / Email *") }, shape = RoundedCornerShape(14.dp), singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password *") },
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { password = SecuraCipher.generateStrongPassword(18) }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Generate")
                        }
                    }
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Personal", "Social", "Finance", "Work", "Email", "Other").forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, shape = RoundedCornerShape(14.dp), minLines = 2)
            }
        },
        confirmButton = {
            Button(
                enabled = siteName.isNotBlank() && password.isNotBlank(),
                shape = CircleShape,
                onClick = {
                    onSave(
                        VaultRepository.VaultPasswordEntry(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            siteName = siteName.trim(),
                            url = url.trim(),
                            username = username.trim(),
                            password = password,
                            category = category,
                            notes = notes.trim(),
                            updatedAt = ""
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

enum class SecuraToolPage(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badgeColor: Color
) {
    PASSWORD_GEN("Password Generator", "High-entropy CSPRNG passphrases", Icons.Rounded.Password, SecuraColors.Emerald),
    TEXT_CIPHER("Text Cipher Lab", "AES-256-GCM armored text blocks", Icons.Rounded.Sms, SecuraColors.Indigo),
    PORTABLE_SECURA("Portable .secura", "Create & open standalone containers", Icons.Rounded.EnhancedEncryption, SecuraColors.FolderAccentBlue),
    EXIF_STRIPPER("Photo EXIF Stripper", "Erase GPS & camera metadata", Icons.Rounded.HideImage, SecuraColors.Amber),
    INTEGRITY_CHECK("Checksum Inspector", "Inspect vault SHA-256 fingerprints", Icons.Rounded.VerifiedUser, Color(0xFF7C3AED))
}

/**
 * Grid of AstraCrypt-inspired Security Tools where each tile opens a dedicated animated subpage
 * with a top-left Back button. Easily extensible for future tools.
 */
@Composable
fun SecurityToolsLabTab(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    allItems: List<VaultRepository.VaultItemEntry>,
    onCopySensitive: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onReloadVault: () -> Unit,
    onLaunchStandaloneEncrypt: () -> Unit,
    onLaunchStandaloneDecrypt: () -> Unit
) {
    var activeTool by remember { mutableStateOf<SecuraToolPage?>(null) }

    AnimatedContent(
        targetState = activeTool,
        transitionSpec = {
            if (targetState != null) {
                (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 6 }) togetherWith
                    (fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { -it / 10 })
            } else {
                (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { -it / 6 }) togetherWith
                    (fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { it / 10 })
            }
        },
        label = "tools_page_nav"
    ) { page ->
        if (page == null) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(SecuraToolPage.entries) { tool ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.95f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "tool_card_scale"
                    )
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(interactionSource = interaction, indication = ripple()) {
                                activeTool = tool
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = tool.badgeColor.copy(alpha = 0.14f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(tool.icon, contentDescription = null, tint = tool.badgeColor, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tool.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tool.subtitle, fontSize = 11.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .padding(bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecuraTooltipIconButton(
                        tooltip = "Back to Tools",
                        icon = SecuraBackIcon,
                        onClick = { activeTool = null }
                    )
                    Text(page.title, style = MaterialTheme.typography.headlineMedium, fontSize = 19.sp)
                }

                when (page) {
                    SecuraToolPage.PASSWORD_GEN -> PasswordGeneratorPage(onCopySensitive = onCopySensitive)
                    SecuraToolPage.TEXT_CIPHER -> TextCipherPage(onCopySensitive = onCopySensitive, onShowMessage = onShowMessage)
                    SecuraToolPage.PORTABLE_SECURA -> PortableSecuraPage(
                        onLaunchStandaloneEncrypt = onLaunchStandaloneEncrypt,
                        onLaunchStandaloneDecrypt = onLaunchStandaloneDecrypt
                    )
                    SecuraToolPage.EXIF_STRIPPER -> ExifStripperPage(
                        repo = repo,
                        vaultMode = vaultMode,
                        vaultKey = vaultKey,
                        vaultPinSecret = vaultPinSecret,
                        photoItems = allItems.filter { it.kind == "photo" },
                        onShowMessage = onShowMessage,
                        onReloadVault = onReloadVault
                    )
                    SecuraToolPage.INTEGRITY_CHECK -> ChecksumInspectorPage(
                        items = allItems,
                        onCopySensitive = onCopySensitive
                    )
                }
            }
        }
    }
}

@Composable
private fun PasswordGeneratorPage(onCopySensitive: (String) -> Unit) {
    var pwLen by remember { mutableFloatStateOf(20f) }
    var useSymbols by remember { mutableStateOf(true) }
    var generatedPw by remember { mutableStateOf(SecuraCipher.generateStrongPassword(20)) }

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = SecuraColors.TerminalBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text(generatedPw, color = SecuraColors.Emerald, fontFamily = FontFamily.Monospace, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Length: ${pwLen.toInt()} chars", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Symbols", fontSize = 13.sp)
                    Checkbox(checked = useSymbols, onCheckedChange = { useSymbols = it })
                }
            }
            Slider(value = pwLen, onValueChange = { pwLen = it }, valueRange = 10f..40f)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = {
                        val raw = SecuraCipher.generateStrongPassword(pwLen.toInt())
                        generatedPw = if (useSymbols) raw else raw.filter { it.isLetterOrDigit() }.padEnd(pwLen.toInt(), '7')
                    }
                ) { Text("Regenerate") }
                FilledTonalButton(
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = { onCopySensitive(generatedPw) }
                ) { Text("Copy Safe") }
            }
        }
    }
}

@Composable
private fun TextCipherPage(onCopySensitive: (String) -> Unit, onShowMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var plainTextMsg by remember { mutableStateOf("") }
    var msgPass by remember { mutableStateOf("") }
    var msgOutput by remember { mutableStateOf("") }

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Encrypt private messages into shareable AES-256-GCM blocks or decrypt received blocks.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = plainTextMsg,
                onValueChange = { plainTextMsg = it },
                label = { Text("Message or SECURA_MSG:... block") },
                minLines = 4,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = msgPass,
                onValueChange = { msgPass = it },
                label = { Text("Shared Secret Password") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = plainTextMsg.isNotBlank() && msgPass.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = {
                        scope.launch {
                            val armored = withContext(Dispatchers.Default) {
                                val enc = SecuraCipher.encryptBytesToSecuraV2(
                                    plain = plainTextMsg.toByteArray(StandardCharsets.UTF_8),
                                    password = msgPass,
                                    meta = SecuraCipher.ContainerMeta("msg.txt", "text/plain", "text", plainTextMsg.length.toLong(), ""),
                                    iterations = 120_000
                                )
                                "SECURA_MSG:" + Base64.encodeToString(enc, Base64.NO_WRAP)
                            }
                            msgOutput = armored
                        }
                    }
                ) { Text("Encrypt") }
                FilledTonalButton(
                    enabled = plainTextMsg.contains("SECURA_MSG:") && msgPass.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.Default) {
                                runCatching {
                                    val b64 = plainTextMsg.trim().substringAfter("SECURA_MSG:")
                                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                                    String(SecuraCipher.decryptSecuraContainer(bytes, msgPass).data, StandardCharsets.UTF_8)
                                }
                            }
                            res.onSuccess { msgOutput = it }.onFailure { onShowMessage("Invalid password or corrupted block") }
                        }
                    }
                ) { Text("Decrypt") }
            }
            if (msgOutput.isNotBlank()) {
                Surface(
                    color = SecuraColors.TerminalBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onCopySensitive(msgOutput) }
                ) {
                    Text(msgOutput, color = SecuraColors.Emerald, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
                }
            }
        }
    }
}

@Composable
private fun PortableSecuraPage(onLaunchStandaloneEncrypt: () -> Unit, onLaunchStandaloneDecrypt: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Create portable .secura v2 files compatible across Android & Web, or inspect and decrypt received .secura containers directly in memory.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onLaunchStandaloneEncrypt, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Encrypt Storage File -> .secura")
            }
            OutlinedButton(onClick = onLaunchStandaloneDecrypt, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Open / Decrypt External .secura")
            }
        }
    }
}

@Composable
private fun ExifStripperPage(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    photoItems: List<VaultRepository.VaultItemEntry>,
    onShowMessage: (String) -> Unit,
    onReloadVault: () -> Unit
) {
    val scope = rememberCoroutineScope()
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Re-encode vault photos cleanly in RAM to scrub embedded GPS coordinates, camera model tags, and EXIF timestamps.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (photoItems.isEmpty()) {
                Text("No encrypted photos in your vault yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            } else {
                photoItems.forEach { photo ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(photo.title, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = {
                            scope.launch {
                                val stripped = withContext(Dispatchers.IO) {
                                    val res = repo.readItemDecrypted(vaultMode, photo.id, vaultKey, vaultPinSecret)
                                    val bmp = BitmapFactory.decodeByteArray(res.data, 0, res.data.size) ?: return@withContext false
                                    val cleanBaos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, cleanBaos)
                                    bmp.recycle()
                                    repo.replaceItemBytes(vaultMode, photo.id, vaultKey, vaultPinSecret, cleanBaos.toByteArray())
                                    true
                                }
                                if (stripped) {
                                    onShowMessage("EXIF metadata scrubbed")
                                    onReloadVault()
                                } else onShowMessage("Unable to process image")
                            }
                        }) { Text("Strip EXIF") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecksumInspectorPage(
    items: List<VaultRepository.VaultItemEntry>,
    onCopySensitive: (String) -> Unit
) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tap any sealed entry below to copy its verified SHA-256 hash fingerprint.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (items.isEmpty()) {
                Text("No encrypted files indexed.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                items.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().clickable { onCopySensitive(item.sha256) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("SHA-256: ${item.sha256}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecycleBinDialog(
    trashedItems: List<VaultRepository.VaultItemEntry>,
    onRestore: (VaultRepository.VaultItemEntry) -> Unit,
    onDeleteForever: (VaultRepository.VaultItemEntry) -> Unit,
    onEmptyBin: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SecuraTooltipIconButton(
                            tooltip = "Back",
                            icon = SecuraBackIcon,
                            onClick = onDismiss,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                        Text("Recycle Bin (${trashedItems.size})", style = MaterialTheme.typography.headlineMedium)
                    }
                    if (trashedItems.isNotEmpty()) {
                        TextButton(onClick = onEmptyBin) { Text("Empty Bin", color = SecuraColors.Rose) }
                    }
                }
                if (trashedItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Recycle Bin is clean.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(trashedItems, key = { it.id }) { item ->
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Tap Restore to recover", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    TextButton(onClick = { onRestore(item) }) { Text("Restore") }
                                    IconButton(onClick = { onDeleteForever(item) }) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = "Shred", tint = SecuraColors.Rose)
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

@Composable
fun ActivityDialog(
    repo: VaultRepository,
    vaultMode: String,
    activities: List<VaultRepository.ActivityLogEntry>,
    onClearLogs: () -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    var zoomedSelfie by remember { mutableStateOf<Bitmap?>(null) }
    val fmt = remember { DateTimeFormatter.ofPattern("MMM d, h:mm a") }

    val filtered = remember(activities, filter) {
        activities.filter { filter == "ALL" || it.category == filter || (filter == "ALERTS" && it.severity == "alert") }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SecuraTooltipIconButton(
                            tooltip = "Back",
                            icon = SecuraBackIcon,
                            onClick = onDismiss,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                        Text("Activity", style = MaterialTheme.typography.headlineMedium)
                    }
                    if (activities.isNotEmpty() && vaultMode == "real") {
                        TextButton(onClick = onClearLogs) { Text("Clear") }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All", "ALERTS" to "Alerts", "VAULT" to "Vault").forEach { (id, label) ->
                        FilterChip(selected = filter == id, onClick = { filter = id }, shape = CircleShape, label = { Text(label, fontSize = 12.sp) })
                    }
                }

                if (vaultMode != "real" || filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No activity recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filtered, key = { it.id + it.timestamp }) { ev ->
                            var thumb by remember(ev.photoFileName) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(ev.photoFileName) {
                                val fn = ev.photoFileName ?: return@LaunchedEffect
                                thumb = withContext(Dispatchers.IO) {
                                    repo.loadIntruderPhotoBytes(fn)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                                }
                            }
                            val tint = when (ev.severity) {
                                "alert" -> SecuraColors.Rose
                                "warn" -> SecuraColors.Amber
                                else -> MaterialTheme.colorScheme.primary
                            }
                            val niceTime = remember(ev.timestamp) {
                                runCatching { Instant.parse(ev.timestamp).atZone(ZoneId.systemDefault()).format(fmt) }.getOrDefault(ev.timestamp)
                            }
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = tint.copy(alpha = 0.14f), modifier = Modifier.size(44.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                when (ev.severity) {
                                                    "alert" -> Icons.Rounded.GppBad
                                                    "warn" -> Icons.Rounded.WarningAmber
                                                    else -> Icons.Rounded.VerifiedUser
                                                },
                                                contentDescription = null,
                                                tint = tint
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(ev.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (ev.severity == "alert") SecuraColors.Rose else MaterialTheme.colorScheme.onSurface)
                                        Text(ev.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(niceTime, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f))
                                    }
                                    thumb?.let { bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Intruder Selfie",
                                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).clickable { zoomedSelfie = bmp }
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

    zoomedSelfie?.let { bmp ->
        Dialog(onDismissRequest = { zoomedSelfie = null }) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "Intruder capture", modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)))
                    Button(onClick = { zoomedSelfie = null }, shape = CircleShape) { Text("Close") }
                }
            }
        }
    }
}

@Composable
fun DecoySetupDialog(
    hasDecoyConfigured: Boolean,
    onChangeDecoyPin: () -> Unit,
    onSeedSamplesWithPin: () -> Unit,
    onImportFileIntoDecoyWithPin: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = { Text("Decoy Space & Samples") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (hasDecoyConfigured) "Decoy Vault PIN is armed. Use the verified keypad to rotate your Decoy PIN, populate sample files, or import harmless media into the decoy space."
                    else "Set a separate Decoy PIN using the verified keypad. Typing Decoy PIN opens an isolated vault with dummy notes & spreadsheets.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onChangeDecoyPin, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                    Text(if (hasDecoyConfigured) "Change Decoy PIN" else "Set Decoy PIN")
                }
                if (hasDecoyConfigured) {
                    OutlinedButton(onClick = onSeedSamplesWithPin, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                        Text("Seed Realistic Sample Pack")
                    }
                    OutlinedButton(onClick = onImportFileIntoDecoyWithPin, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                        Text("+ Import File Into Decoy")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun CustomAccentPickerDialog(
    initialAccentHex: Long,
    onSelectHex: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(Color(initialAccentHex).toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1].coerceIn(0.25f, 1f)) }
    var value by remember { mutableFloatStateOf(hsv[2].coerceIn(0.32f, 0.85f)) }

    val previewColor = remember(hue, sat, value) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    }
    val extraPresets = remember {
        listOf(0xFF2563EBL, 0xFFDB2777L, 0xFF059669L, 0xFFEA580CL, 0xFF4F46E5L, 0xFF0284C7L)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = { Text("Custom Accent Color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = previewColor,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Accent Preview", color = contrastOnColor(previewColor), fontWeight = FontWeight.Bold)
                    }
                }
                Text("Hue (${hue.toInt()}°)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
                Text("Saturation", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0.25f..1f)
                Text("Brightness", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = value, onValueChange = { value = it }, valueRange = 0.30f..0.85f)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    extraPresets.forEach { hex ->
                        Surface(
                            shape = CircleShape,
                            color = Color(hex),
                            modifier = Modifier.size(30.dp).clip(CircleShape).clickable {
                                val arr = FloatArray(3)
                                android.graphics.Color.colorToHSV(Color(hex).toArgb(), arr)
                                hue = arr[0]; sat = arr[1]; value = arr[2]
                            }
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shape = CircleShape,
                onClick = {
                    val longHex = (previewColor.toArgb().toLong() and 0xFFFFFFFFL) or 0xFF000000L
                    onSelectHex(longHex)
                    onDismiss()
                }
            ) { Text("Apply Color") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
