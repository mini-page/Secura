package com.secura.unitcalc.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.secura.unitcalc.calculator.MathEngine
import com.secura.unitcalc.crypto.SecuraCipher
import com.secura.unitcalc.security.AppIconManager
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraLockerEmblem
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import kotlinx.coroutines.launch

data class OnboardingSetupPayload(
    val realPin: String,
    val decoyPin: String,
    val panicPin: String,
    val biometricEnabled: Boolean,
    val intruderSelfieEnabled: Boolean,
    val activeAlias: String,
    val promptDeleteAfterImport: Boolean,
    val disguiseAsCalculator: Boolean
)

/**
 * Serene, minimalist 4-step Light/Dark Onboarding matching Secura's classic locker aesthetic:
 * Welcome to Secura -> Important Warning -> Trigger PIN & Permissions -> Live Trigger Sandbox.
 */
@Composable
fun OnboardingScreen(
    biometricHardwareReady: Boolean,
    tourOnly: Boolean = false,
    onPrepareExternalPicker: () -> Unit = {},
    onFinishTourOnly: () -> Unit = {},
    onCompleteSetup: suspend (OnboardingSetupPayload) -> String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) } // 0..3
    var realPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var panicPin by remember { mutableStateOf("") }
    var showAdvancedTriggers by remember { mutableStateOf(false) }

    var biometricEnabled by remember { mutableStateOf(biometricHardwareReady) }
    var intruderEnabled by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var deleteOriginalsPrompt by remember { mutableStateOf(true) }
    var disguiseAsCalculator by remember { mutableStateOf(true) }
    var selectedAlias by remember { mutableStateOf("AliasUnitCalc") }

    var stepError by remember { mutableStateOf<String?>(null) }
    var completing by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        intruderEnabled = granted
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            // Subtle minimal top back slot (zero visual chrome on Slide 1)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (step > 0 && !completing) {
                    SecuraTooltipIconButton(
                        tooltip = "Back",
                        icon = SecuraBackIcon,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            stepError = null
                            step -= 1
                        }
                    )
                }
            }

            // Centered Slide Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(targetState = step, label = "onboarding_slide") { slide ->
                    when (slide) {
                        0 -> WelcomeConceptSlide()
                        1 -> LocalWarningSlide()
                        2 -> SetupTriggerSlide(
                            realPin = realPin,
                            onRealPinChange = { realPin = it; stepError = null },
                            showAdvanced = showAdvancedTriggers,
                            onToggleAdvanced = { showAdvancedTriggers = !showAdvancedTriggers },
                            decoyPin = decoyPin,
                            onDecoyPinChange = { decoyPin = it; stepError = null },
                            panicPin = panicPin,
                            onPanicPinChange = { panicPin = it; stepError = null },
                            biometricHardwareReady = biometricHardwareReady,
                            biometricEnabled = biometricEnabled,
                            onToggleBiometric = { biometricEnabled = it },
                            intruderEnabled = intruderEnabled,
                            onToggleIntruder = { want ->
                                if (want) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) intruderEnabled = true
                                    else {
                                        onPrepareExternalPicker()
                                        runCatching { cameraLauncher.launch(Manifest.permission.CAMERA) }
                                    }
                                } else {
                                    intruderEnabled = false
                                }
                            },
                            deleteOriginalsPrompt = deleteOriginalsPrompt,
                            onToggleDeleteOriginals = { deleteOriginalsPrompt = it },
                            disguiseAsCalculator = disguiseAsCalculator,
                            onToggleDisguise = { wantCalc ->
                                disguiseAsCalculator = wantCalc
                                selectedAlias = if (wantCalc) "AliasUnitCalc" else "AliasSecura"
                            },
                            selectedAlias = selectedAlias,
                            onSelectAlias = { selectedAlias = it },
                            errorText = stepError
                        )
                        else -> SandboxTriggerSlide(
                            targetPin = realPin.trim(),
                            disguiseAsCalculator = disguiseAsCalculator,
                            completing = completing,
                            errorText = stepError,
                            onSuccessPinEquals = {
                                if (!completing) {
                                    completing = true
                                    stepError = null
                                    scope.launch {
                                        val err = onCompleteSetup(
                                            OnboardingSetupPayload(
                                                realPin = realPin.trim(),
                                                decoyPin = decoyPin.trim(),
                                                panicPin = panicPin.trim(),
                                                biometricEnabled = biometricEnabled && biometricHardwareReady,
                                                intruderSelfieEnabled = intruderEnabled,
                                                activeAlias = selectedAlias,
                                                promptDeleteAfterImport = deleteOriginalsPrompt,
                                                disguiseAsCalculator = disguiseAsCalculator
                                            )
                                        )
                                        if (err != null) {
                                            stepError = err
                                            completing = false
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // Classic Animated Dot Indicators + Full-Width Indigo Pill CTA
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp, top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                val totalDots = if (tourOnly) 2 else 4
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until totalDots) {
                        val width by animateDpAsState(if (i == step) 24.dp else 8.dp, label = "dot_w")
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(width)
                                .clip(CircleShape)
                                .background(
                                    if (i == step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }

                if (tourOnly) {
                    Button(
                        onClick = {
                            if (step == 0) step = 1 else onFinishTourOnly()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            if (step == 0) "Next" else "Done",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else if (step < 3) {
                    Button(
                        onClick = {
                            if (step == 2) {
                                val r = realPin.trim()
                                val d = decoyPin.trim()
                                val p = panicPin.trim()
                                when {
                                    r.length < 4 -> stepError = "Enter at least 4 characters for your Primary PIN."
                                    d.isNotEmpty() && d == r -> stepError = "Decoy PIN must differ from Primary PIN."
                                    p.isNotEmpty() && (p == r || p == d) -> stepError = "Panic Wipe PIN must be unique."
                                    else -> {
                                        stepError = null
                                        step = 3
                                    }
                                }
                            } else {
                                stepError = null
                                step += 1
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            text = when (step) {
                                0 -> "Next"
                                1 -> "Get Started"
                                else -> "Continue"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text(
                        "Type your PIN (${realPin.trim().length} digits) and press '=' above",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeConceptSlide() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SecuraLockerEmblem(size = 96.dp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Welcome to Secura",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center
        )
        Text(
            "The Locker Concept",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Text(
            "A secure encrypted space created cleanly on your device for private files, media, and notes — hidden behind a full scientific calculator.",
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LocalWarningSlide() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = SecuraColors.Amber.copy(alpha = 0.14f),
            modifier = Modifier.size(110.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = "Warning",
                    tint = SecuraColors.Amber,
                    modifier = Modifier.size(54.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Important Warning",
            style = MaterialTheme.typography.headlineLarge,
            color = SecuraColors.Amber,
            textAlign = TextAlign.Center
        )
        Text(
            "Local Storage Only",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Text(
            "Files imported into Secura stay encrypted locally with zero cloud copies. Uninstalling without exporting files or keys leads to permanent loss.",
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SetupTriggerSlide(
    realPin: String,
    onRealPinChange: (String) -> Unit,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    decoyPin: String,
    onDecoyPinChange: (String) -> Unit,
    panicPin: String,
    onPanicPinChange: (String) -> Unit,
    biometricHardwareReady: Boolean,
    biometricEnabled: Boolean,
    onToggleBiometric: (Boolean) -> Unit,
    intruderEnabled: Boolean,
    onToggleIntruder: (Boolean) -> Unit,
    deleteOriginalsPrompt: Boolean,
    onToggleDeleteOriginals: (Boolean) -> Unit,
    disguiseAsCalculator: Boolean,
    onToggleDisguise: (Boolean) -> Unit,
    selectedAlias: String,
    onSelectAlias: (String) -> Unit,
    errorText: String?
) {
    var revealPin by remember { mutableStateOf(false) }
    val strength = remember(realPin) { SecuraCipher.evaluatePasswordStrength(realPin) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Set Your Access Key", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Enter any numeric PIN on the calculator and press '=' to open your private vault.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = realPin,
                    onValueChange = onRealPinChange,
                    label = { Text("Primary Calculator PIN (min 4)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = if (revealPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { revealPin = !revealPin }) {
                            Icon(if (revealPin) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle visibility")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (realPin.isNotEmpty()) {
                    val col = when (strength.tier) {
                        1 -> SecuraColors.Rose
                        2 -> SecuraColors.Amber
                        3 -> SecuraColors.Indigo
                        else -> SecuraColors.Emerald
                    }
                    LinearProgressIndicator(
                        progress = { strength.tier / 4f },
                        color = col,
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleAdvanced)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Decoy & Panic Wipe Triggers", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = decoyPin,
                            onValueChange = onDecoyPinChange,
                            label = { Text("Decoy PIN (optional dummy space)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = panicPin,
                            onValueChange = onPanicPinChange,
                            label = { Text("Panic Wipe PIN (optional shredder)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Permissions & Camouflage", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("History Top-Right Biometrics", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (biometricHardwareReady) "Subtle fingerprint icon in History panel" else "Unavailable on device",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(enabled = biometricHardwareReady, checked = biometricEnabled && biometricHardwareReady, onCheckedChange = onToggleBiometric)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Silent Intruder Selfie", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Camera permission for 3x wrong PINs", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = intruderEnabled, onCheckedChange = onToggleIntruder)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Hide Original After Import", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = deleteOriginalsPrompt, onCheckedChange = onToggleDeleteOriginals)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Calculator App Disguise", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (disguiseAsCalculator) "Shows working UnitCalc calculator on open" else "Shows direct Secura PIN & biometric lock screen",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = disguiseAsCalculator, onCheckedChange = onToggleDisguise)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text("App Icon & Launcher Name", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppIconManager.options.forEach { opt ->
                        FilterChip(
                            selected = selectedAlias == opt.aliasSimpleName,
                            onClick = { onSelectAlias(opt.aliasSimpleName) },
                            leadingIcon = {
                                Surface(shape = RoundedCornerShape(7.dp), color = Color(opt.bgHex), modifier = Modifier.size(22.dp)) {
                                    Image(painter = painterResource(opt.fgResId), contentDescription = null, modifier = Modifier.padding(2.dp))
                                }
                            },
                            label = { Text(opt.displayName, fontSize = 12.sp) },
                            shape = CircleShape
                        )
                    }
                }
            }
        }

        if (errorText != null) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Text(errorText, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
private fun SandboxTriggerSlide(
    targetPin: String,
    disguiseAsCalculator: Boolean,
    completing: Boolean,
    errorText: String?,
    onSuccessPinEquals: () -> Unit
) {
    var expr by remember { mutableStateOf("") }
    var feedback by remember(disguiseAsCalculator) {
        mutableStateOf(
            if (disguiseAsCalculator) "Practice calculating (2+2=) or enter your PIN + '=' to arm UnitCalc disguise."
            else "Enter your PIN and press '=' to confirm your Secura Lock Gate."
        )
    }

    val rows = remember {
        listOf(
            listOf("AC", "(", ")", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "⌫", "=")
        )
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (disguiseAsCalculator) "Test Calculator Unlock" else "Verify Lock PIN", style = MaterialTheme.typography.headlineLarge)

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                errorText ?: feedback,
                color = if (errorText != null) SecuraColors.Rose else MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(14.dp)
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(expr.ifEmpty { "0" }, fontSize = 36.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        val bg = when (key) {
                            "AC" -> MaterialTheme.colorScheme.errorContainer
                            "=" -> MaterialTheme.colorScheme.primary
                            "(", ")", "÷", "×", "−", "+" -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val fg = when (key) {
                            "AC" -> MaterialTheme.colorScheme.onErrorContainer
                            "=" -> Color.White
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(enabled = !completing) {
                                    when (key) {
                                        "AC" -> expr = ""
                                        "⌫" -> expr = if (expr.isEmpty()) "" else expr.dropLast(1)
                                        "=" -> {
                                            val clean = expr.trim()
                                            if (clean == targetPin) {
                                                feedback = "PIN verified! Arming UnitCalc camouflage..."
                                                onSuccessPinEquals()
                                            } else {
                                                val res = MathEngine.evaluate(clean)
                                                if (res is MathEngine.EvalResult.Success) {
                                                    val num = res.value.toBigDecimal().stripTrailingZeros().toPlainString()
                                                    feedback = "Normal math result: $num. Now enter your PIN (${"•".repeat(targetPin.length)}) + '='!"
                                                    expr = num
                                                } else {
                                                    feedback = "Tap AC and enter your ${targetPin.length}-char PIN + '='."
                                                }
                                            }
                                        }
                                        "÷" -> expr += "/"
                                        "×" -> expr += "*"
                                        "−" -> expr += "-"
                                        else -> expr += key
                                    }
                                },
                            shape = CircleShape,
                            color = bg
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (key == "=" && completing) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                                } else if (key == "⌫") {
                                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace", tint = fg)
                                } else {
                                    Text(key, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = fg)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
