package com.secura.unitcalc.ui.calculator

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secura.unitcalc.calculator.MathEngine
import com.secura.unitcalc.calculator.UnitConverter
import com.secura.unitcalc.calculator.UtilityTools
import com.secura.unitcalc.ui.theme.FadingSingleLineHint
import com.secura.unitcalc.ui.theme.LocalSecuraDisplayFont
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraTooltip
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import com.secura.unitcalc.ui.theme.contrastOnColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class CalcTool(val label: String, val icon: ImageVector) {
    CALCULATOR("Calculator", Icons.Rounded.Calculate),
    CONVERTER("Unit converter", Icons.Rounded.SwapHoriz),
    DATE("Date calculator", Icons.Rounded.CalendarMonth),
    TIME("Time zones", Icons.Rounded.Schedule),
    BMI("Body mass", Icons.Rounded.MonitorWeight),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@Immutable
data class CalcHistoryEntry(
    val id: Long,
    val expr: String,
    val rawResult: String,
    val formatted: String,
    val pinned: Boolean = false
)

private val sciTokenRegex = Regex("(asinh?|acosh?|atanh?|sinh?|cosh?|tanh?|sqrt\\(|cbrt\\(|ln\\(|log\\(|abs\\(|exp\\()$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorSuiteScreen(
    themeMode: String,
    onChangeTheme: (String) -> Unit,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    vaultConfigured: Boolean,
    biometricAvailable: Boolean,
    initialTool: CalcTool = CalcTool.CALCULATOR,
    onEvaluateEquals: suspend (String) -> Boolean,
    onSaveVaultPins: suspend (realPin: String, decoyPin: String, panicPin: String) -> String?,
    onRequestBiometricUnlock: () -> Unit,
    onCopyText: (String) -> Unit,
    onShowMessage: (String) -> Unit = {},
    onExitApp: () -> Unit = {}
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var activeTool by remember(initialTool) { mutableStateOf(initialTool) }
    var lastBackAtMs by remember { mutableLongStateOf(0L) }
    var angleMode by remember { mutableStateOf(MathEngine.AngleMode.DEG) }
    var groupingMode by remember { mutableStateOf(MathEngine.GroupingMode.WESTERN) }
    var precision by remember { mutableIntStateOf(10) }
    var showScientific by remember { mutableStateOf(false) }
    var showFractions by remember { mutableStateOf(true) }
    var vibrationsEnabled by remember { mutableStateOf(true) }

    var expression by remember { mutableStateOf("") }
    var invSci by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(listOf<CalcHistoryEntry>()) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSetupDialog by remember { mutableStateOf(false) }
    var aboutTapCount by remember { mutableIntStateOf(0) }
    var equalsFillingActive by remember { mutableStateOf(false) }
    var equalsWrongTint by remember { mutableStateOf(false) }
    val equalsFillProgress by animateFloatAsState(
        targetValue = if (equalsFillingActive) 1f else 0f,
        animationSpec = if (equalsFillingActive) tween(durationMillis = 1900) else tween(durationMillis = 160),
        label = "eq_fill"
    )

    BackHandler(enabled = !drawerState.isOpen) {
        when {
            showHistorySheet -> showHistorySheet = false
            activeTool != initialTool -> activeTool = initialTool
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackAtMs <= 2000L) {
                    onExitApp()
                } else {
                    lastBackAtMs = now
                    onShowMessage("Swipe back again to exit")
                }
            }
        }
    }

    suspend fun triggerVerifyEquals(candidate: String): Boolean {
        equalsWrongTint = false
        val fillTimer = if (vaultConfigured) {
            scope.launch {
                delay(1000)
                equalsFillingActive = true
            }
        } else null
        val matched = onEvaluateEquals(candidate)
        fillTimer?.cancel()
        equalsFillingActive = false
        if (!matched && vaultConfigured && candidate.matches(Regex("^\\d{4,12}$"))) {
            equalsWrongTint = true
            delay(550)
            equalsWrongTint = false
        }
        return matched
    }

    val liveEval by remember {
        derivedStateOf {
            MathEngine.evaluate(expression, angleMode, autoCloseParens = true)
        }
    }

    val performHaptic: () -> Unit = remember(vibrationsEnabled, haptic) {
        {
            if (vibrationsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(290.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Calculate, contentDescription = null, tint = Color.White)
                        }
                        Column {
                            Text("UnitCalc", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            Text("Calculator & Unit Suite", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(bottom = 10.dp))
                CalcTool.entries.forEach { tool ->
                    NavigationDrawerItem(
                        icon = { Icon(tool.icon, contentDescription = tool.label) },
                        label = { Text(tool.label, fontWeight = FontWeight.SemiBold) },
                        selected = activeTool == tool,
                        onClick = {
                            activeTool = tool
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
        if (activeTool == CalcTool.CALCULATOR) {
            // Fullscreen edge-to-edge Unitto calculator surface
            CalculatorMainScreen(
                expression = expression,
                liveEval = liveEval,
                angleMode = angleMode,
                groupingMode = groupingMode,
                precision = precision,
                showScientific = showScientific,
                showFractions = showFractions,
                invSci = invSci,
                equalsFillProgress = equalsFillProgress,
                equalsWrongTint = equalsWrongTint,
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onOpenHistory = { showHistorySheet = true },
                onToggleScientific = { showScientific = !showScientific },
                onToggleAngleMode = {
                    performHaptic()
                    angleMode = if (angleMode == MathEngine.AngleMode.DEG) MathEngine.AngleMode.RAD else MathEngine.AngleMode.DEG
                },
                onToggleInv = {
                    performHaptic()
                    invSci = !invSci
                },
                onAppend = { token ->
                    performHaptic()
                    expression += token
                },
                onBackspace = {
                    performHaptic()
                    if (expression.isNotEmpty()) {
                        val match = sciTokenRegex.find(expression)
                        expression = if (match != null) expression.dropLast(match.value.length) else expression.dropLast(1)
                    }
                },
                onClear = {
                    performHaptic()
                    expression = ""
                },
                onEquals = {
                    performHaptic()
                    val trimmed = expression.trim()
                    if (trimmed.isNotEmpty()) {
                        val evalSnapshot = liveEval
                        if (evalSnapshot is MathEngine.EvalResult.Success) {
                            val formatted = MathEngine.formatNumber(evalSnapshot.value, groupingMode, precision)
                            val rawStr = evalSnapshot.value.toBigDecimal().stripTrailingZeros().toPlainString()
                            history = (listOf(
                                CalcHistoryEntry(
                                    id = System.nanoTime(),
                                    expr = trimmed,
                                    rawResult = rawStr,
                                    formatted = formatted
                                )
                            ) + history).take(60)
                            expression = rawStr
                        }
                        scope.launch {
                            if (triggerVerifyEquals(trimmed)) {
                                expression = ""
                            }
                        }
                    }
                },
                onCopyResult = { valueStr -> onCopyText(valueStr) }
            )
        } else {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                activeTool.label,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (activeTool == CalcTool.SETTINGS) 20.sp else 19.sp
                            )
                        },
                        navigationIcon = {
                            SecuraTooltipIconButton(
                                tooltip = "Open Tools Menu",
                                icon = Icons.Rounded.Menu,
                                onClick = { scope.launch { drawerState.open() } }
                            )
                        },
                        actions = {
                            if (activeTool == CalcTool.CONVERTER) {
                                SecuraTooltipIconButton(
                                    tooltip = "History",
                                    icon = Icons.Rounded.History,
                                    onClick = { showHistorySheet = true }
                                )
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    AnimatedContent(
                        targetState = activeTool,
                        transitionSpec = {
                            (fadeIn(tween(115)) + slideInHorizontally(tween(130)) { it / 16 }) togetherWith
                                (fadeOut(tween(90)) + slideOutHorizontally(tween(100)) { -it / 20 })
                        },
                        label = "calc_tool_transition"
                    ) { toolTarget ->
                        when (toolTarget) {
                            CalcTool.CONVERTER -> UnitConverterScreen(
                                groupingMode = groupingMode,
                                precision = precision,
                                performHaptic = performHaptic,
                                equalsFillProgress = equalsFillProgress,
                                equalsWrongTint = equalsWrongTint,
                                onEvaluateEqualsCandidate = { candidate, onReset ->
                                    scope.launch {
                                        if (triggerVerifyEquals(candidate)) onReset()
                                    }
                                }
                            )
                            CalcTool.DATE -> DateCalculatorBody(onCopyResult = onCopyText)
                            CalcTool.TIME -> TimeZonesBody()
                            CalcTool.BMI -> BmiBody()
                            CalcTool.SETTINGS -> UnittoSettingsBody(
                                themeMode = themeMode,
                                onChangeTheme = onChangeTheme,
                                groupingMode = groupingMode,
                                onChangeGrouping = { groupingMode = it },
                                precision = precision,
                                onChangePrecision = { precision = it },
                                showFractions = showFractions,
                                onToggleFractions = { showFractions = !showFractions },
                                vibrationsEnabled = vibrationsEnabled,
                                onToggleVibrations = { vibrationsEnabled = !vibrationsEnabled },
                                keepScreenOn = keepScreenOn,
                                onToggleKeepScreenOn = { onToggleKeepScreenOn(!keepScreenOn) },
                                vaultConfigured = vaultConfigured,
                                onOpenSetup = { showSetupDialog = true },
                                onAboutTap = {
                                    aboutTapCount += 1
                                    if (aboutTapCount >= 5) {
                                        aboutTapCount = 0
                                        showSetupDialog = true
                                    }
                                }
                            )
                            CalcTool.CALCULATOR -> Unit
                        }
                    }
                }
            }
        }
    }

    // History Bottom Sheet — biometric quick trigger placed discreetly in the top-right header
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("History", style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (history.isNotEmpty()) {
                            IconButton(
                                onClick = { history = history.filter { it.pinned } }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear unpinned",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (biometricAvailable) {
                            IconButton(
                                onClick = {
                                    showHistorySheet = false
                                    onRequestBiometricUnlock()
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Fingerprint,
                                    contentDescription = "Sync verification",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }
                if (history.isEmpty()) {
                    Text(
                        "No calculations recorded yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 28.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(history.sortedByDescending { it.pinned }, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expression = item.expr
                                        showHistorySheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = {
                                            history = history.map {
                                                if (it.id == item.id) it.copy(pinned = !it.pinned) else it
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = "Pin",
                                            tint = if (item.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                        Text(item.expr, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("= ${item.formatted}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    }
                                    IconButton(onClick = { onCopyText(item.rawResult) }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSetupDialog) {
        StealthPinSetupDialog(
            onDismiss = { showSetupDialog = false },
            onSave = { r, d, p ->
                val err = onSaveVaultPins(r, d, p)
                if (err == null) showSetupDialog = false
                err
            }
        )
    }
}

@Composable
private fun CalculatorMainScreen(
    expression: String,
    liveEval: MathEngine.EvalResult,
    angleMode: MathEngine.AngleMode,
    groupingMode: MathEngine.GroupingMode,
    precision: Int,
    showScientific: Boolean,
    showFractions: Boolean,
    invSci: Boolean,
    equalsFillProgress: Float = 0f,
    equalsWrongTint: Boolean = false,
    onOpenDrawer: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleScientific: () -> Unit,
    onToggleAngleMode: () -> Unit,
    onToggleInv: () -> Unit,
    onAppend: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit,
    onCopyResult: (String) -> Unit
) {
    val exprScroll = rememberScrollState()
    LaunchedEffect(expression) {
        exprScroll.scrollTo(exprScroll.maxValue)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        // Unitto curved top display container with top actions & bottom drag handle pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount > 22f && !showScientific) onToggleScientific()
                        else if (dragAmount < -22f && showScientific) onToggleScientific()
                    }
                },
            shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SecuraTooltipIconButton(
                        tooltip = "Open Menu",
                        icon = Icons.Rounded.Menu,
                        onClick = onOpenDrawer
                    )
                    SecuraTooltipIconButton(
                        tooltip = "History",
                        icon = Icons.Rounded.History,
                        onClick = onOpenHistory
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(exprScroll),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        val displayFont = LocalSecuraDisplayFont.current
                        Text(
                            text = expression.ifEmpty { "0" },
                            fontFamily = displayFont,
                            fontSize = if (expression.length > 14) 32.sp else 42.sp,
                            lineHeight = 50.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showFractions && liveEval is MathEngine.EvalResult.Success && liveEval.fraction != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = liveEval.fraction,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        val previewText = when (liveEval) {
                            is MathEngine.EvalResult.Success -> MathEngine.formatNumber(liveEval.value, groupingMode, precision)
                            is MathEngine.EvalResult.Failure -> if (expression.isNotEmpty()) liveEval.error else ""
                        }
                        Text(
                            text = previewText,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = liveEval is MathEngine.EvalResult.Success) {
                                if (liveEval is MathEngine.EvalResult.Success) {
                                    onCopyResult(liveEval.value.toBigDecimal().stripTrailingZeros().toPlainString())
                                }
                            }
                        )
                    }
                }

                // Bottom drag/tap handle pill matching Unitto screenshots
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = onToggleScientific
                        )
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    )
                }
            }
        }

        // Unitto flat borderless scientific strip + circular chevron button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UnittoSciTextButton("√", modifier = Modifier.weight(1f)) { onAppend("sqrt(") }
                UnittoSciTextButton("π", modifier = Modifier.weight(1f)) { onAppend("π") }
                UnittoSciTextButton("^", modifier = Modifier.weight(1f)) { onAppend("^") }
                UnittoSciTextButton("!", modifier = Modifier.weight(1f)) { onAppend("!") }
                Box(modifier = Modifier.width(52.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleScientific),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (showScientific) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Toggle scientific panel",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showScientific,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        UnittoSciTextButton(
                            angleMode.name,
                            highlighted = true,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleAngleMode
                        )
                        UnittoSciTextButton(
                            if (invSci) "sin⁻¹" else "sin",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "asin(" else "sin(") }
                        UnittoSciTextButton(
                            if (invSci) "cos⁻¹" else "cos",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "acos(" else "cos(") }
                        UnittoSciTextButton(
                            if (invSci) "tan⁻¹" else "tan",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "atan(" else "tan(") }
                        Spacer(modifier = Modifier.width(52.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        UnittoSciTextButton(
                            "INV",
                            highlighted = invSci,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleInv
                        )
                        UnittoSciTextButton(
                            if (invSci) "∛" else "e",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "cbrt(" else "e") }
                        UnittoSciTextButton(
                            if (invSci) "eˣ" else "ln",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "exp(" else "ln(") }
                        UnittoSciTextButton(
                            if (invSci) "10ˣ" else "log",
                            modifier = Modifier.weight(1f)
                        ) { onAppend(if (invSci) "10^(" else "log(") }
                        Spacer(modifier = Modifier.width(52.dp))
                    }
                }
            }
        }

        // Ergonomic 4x5 Pill Keypad matching screenshot geometry
        CalculatorKeypad(
            expression = expression,
            equalsFillProgress = equalsFillProgress,
            equalsWrongTint = equalsWrongTint,
            onAppend = onAppend,
            onBackspace = onBackspace,
            onClear = onClear,
            onEquals = onEquals
        )
    }
}

@Composable
private fun UnittoSciTextButton(
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CalculatorKeypad(
    expression: String,
    equalsFillProgress: Float,
    equalsWrongTint: Boolean,
    onAppend: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit
) {
    val displayFont = LocalSecuraDisplayFont.current
    val rows = remember {
        listOf(
            listOf("AC", "( )", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "⌫", "=")
        )
    }
    val eqBg by animateColorAsState(
        targetValue = if (equalsWrongTint) lerp(MaterialTheme.colorScheme.primary, SecuraColors.Rose, 0.42f) else MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = 250),
        label = "eq_bg"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { key ->
                    val isNumberKey = key in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".")
                    val bgColor = when (key) {
                        "AC" -> MaterialTheme.colorScheme.errorContainer
                        "=" -> eqBg
                        "( )", "%", "÷", "×", "−", "+" -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    }
                    val fgColor = when (key) {
                        "AC" -> MaterialTheme.colorScheme.onErrorContainer
                        "=" -> contrastOnColor(eqBg)
                        "( )", "%", "÷", "×", "−", "+" -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val interactionSource = remember(key) { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val keyCorner by animateDpAsState(
                        targetValue = if (pressed) 18.dp else 32.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "calc_key_corner"
                    )
                    val keyScale by animateFloatAsState(
                        targetValue = if (pressed) 0.92f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "calc_key_scale"
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .graphicsLayer { scaleX = keyScale; scaleY = keyScale }
                            .clip(RoundedCornerShape(keyCorner))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple()
                            ) {
                                when (key) {
                                    "AC" -> onClear()
                                    "⌫" -> onBackspace()
                                    "=" -> onEquals()
                                    "( )" -> {
                                        val opens = expression.count { it == '(' }
                                        val closes = expression.count { it == ')' }
                                        val last = expression.lastOrNull()
                                        val shouldClose = opens > closes && last != null &&
                                            (last.isDigit() || last == 'π' || last == 'e' || last == ')' || last == '!')
                                        onAppend(if (shouldClose) ")" else "(")
                                    }
                                    "÷" -> onAppend("/")
                                    "×" -> onAppend("*")
                                    "−" -> onAppend("-")
                                    else -> onAppend(key)
                                }
                            },
                        shape = RoundedCornerShape(keyCorner),
                        color = bgColor
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (key == "=" && equalsFillProgress > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(equalsFillProgress.coerceIn(0f, 1f))
                                        .align(Alignment.BottomCenter)
                                        .background(contrastOnColor(eqBg).copy(alpha = 0.22f))
                                )
                            }
                            if (key == "⌫") {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "Backspace",
                                    tint = fgColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Text(
                                    text = key,
                                    fontFamily = if (isNumberKey) displayFont else MaterialTheme.typography.titleMedium.fontFamily,
                                    fontSize = when {
                                        key == "AC" -> 20.sp
                                        key in listOf("÷", "×", "−", "+", "=") -> 27.sp
                                        else -> 23.sp
                                    },
                                    fontWeight = if (key == "AC") FontWeight.Bold else FontWeight.Medium,
                                    color = fgColor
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
private fun UnitConverterScreen(
    groupingMode: MathEngine.GroupingMode,
    precision: Int,
    performHaptic: () -> Unit,
    equalsFillProgress: Float = 0f,
    equalsWrongTint: Boolean = false,
    onEvaluateEqualsCandidate: (String, () -> Unit) -> Unit = { _, _ -> }
) {
    val displayFont = LocalSecuraDisplayFont.current
    var selectedCatId by remember { mutableStateOf("length") }
    var fromId by remember { mutableStateOf("m") }
    var toId by remember { mutableStateOf("ft") }
    var inputExpr by remember { mutableStateOf("1") }
    var pickerMode by remember { mutableStateOf<String?>(null) } // null | "from" | "to"
    var favorites by remember { mutableStateOf(setOf("m", "ft", "km", "mi", "kg", "lb", "USD", "INR")) }

    val category = remember(selectedCatId) { UnitConverter.categories.first { it.id == selectedCatId } }
    val fromUnit = remember(category, fromId) { category.units.firstOrNull { it.id == fromId } ?: category.units.first() }
    val toUnit = remember(category, toId) { category.units.firstOrNull { it.id == toId } ?: category.units.getOrElse(1) { category.units.first() } }

    val evalInput = remember(inputExpr) { MathEngine.evaluate(inputExpr, MathEngine.AngleMode.DEG, true) }
    val inputNumeric = if (evalInput is MathEngine.EvalResult.Success) evalInput.value else (inputExpr.toDoubleOrNull() ?: 0.0)
    val convertedVal = remember(selectedCatId, fromUnit.id, toUnit.id, inputNumeric) {
        UnitConverter.convert(selectedCatId, fromUnit.id, toUnit.id, inputNumeric)
    }

    if (pickerMode != null) {
        var search by remember { mutableStateOf("") }
        var showOnlyFavs by remember { mutableStateOf(false) }
        val targetIsFrom = pickerMode == "from"
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SecuraTooltipIconButton(
                        tooltip = "Back",
                        icon = SecuraBackIcon,
                        onClick = { pickerMode = null }
                    )
                    TextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { FadingSingleLineHint("Search units...", fontSize = 14.sp) },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showOnlyFavs = !showOnlyFavs }) {
                        Icon(
                            if (showOnlyFavs) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorites",
                            tint = if (showOnlyFavs) SecuraColors.Rose else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UnitConverter.categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCatId == cat.id,
                        onClick = {
                            selectedCatId = cat.id
                            fromId = cat.units.first().id
                            toId = cat.units.getOrElse(1) { cat.units.first() }.id
                        },
                        label = { Text(cat.name) }
                    )
                }
            }

            val units = category.units.filter { u ->
                val q = search.trim().lowercase()
                val favOk = !showOnlyFavs || u.id in favorites
                favOk && (q.isEmpty() || u.name.lowercase().contains(q) || u.symbol.lowercase().contains(q))
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(units, key = { it.id }) { u ->
                    val isSelected = if (targetIsFrom) u.id == fromUnit.id else u.id == toUnit.id
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                if (targetIsFrom) fromId = u.id else toId = u.id
                                pickerMode = null
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    u.name,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    u.symbol,
                                    fontSize = 12.sp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                favorites = if (u.id in favorites) favorites - u.id else favorites + u.id
                            }) {
                                Icon(
                                    if (u.id in favorites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Right-aligned dual stacked display matching screenshot 1000050598.png
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = inputExpr.ifEmpty { "0" },
                fontFamily = displayFont,
                fontSize = 40.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = fromUnit.symbol,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (convertedVal.isFinite()) MathEngine.formatNumber(convertedVal, groupingMode, minOf(precision, 6)) else "—",
                fontFamily = displayFont,
                fontSize = 44.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = toUnit.symbol,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Two equal pill buttons with centered Swap arrow
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(CircleShape)
                    .clickable { pickerMode = "from" },
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        fromUnit.name,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
            IconButton(onClick = {
                performHaptic()
                val tmp = fromId
                fromId = toId
                toId = tmp
            }) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap units")
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(CircleShape)
                    .clickable { pickerMode = "to" },
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        toUnit.name,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }

        // Built-in Converter Keypad (uses same Rammetto/custom display font + '=' unlock trigger)
        val rows = remember {
            listOf(
                listOf("AC", "( )", "−", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "+"),
                listOf("1", "2", "3", "√"),
                listOf("0", ".", "⌫", "=")
            )
        }
        val convEqBg by animateColorAsState(
            targetValue = if (equalsWrongTint) lerp(MaterialTheme.colorScheme.primary, SecuraColors.Rose, 0.42f) else MaterialTheme.colorScheme.primary,
            animationSpec = tween(250),
            label = "conv_eq_bg"
        )
        Column(
            modifier = Modifier.padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { key ->
                        val isDigitKey = key in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".")
                        val bg = when (key) {
                            "AC" -> MaterialTheme.colorScheme.errorContainer
                            "=" -> convEqBg
                            "( )", "√", "÷", "×", "−", "+" -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                        }
                        val fg = when (key) {
                            "AC" -> MaterialTheme.colorScheme.onErrorContainer
                            "=" -> contrastOnColor(convEqBg)
                            "( )", "√", "÷", "×", "−", "+" -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        val keyInteraction = remember(key) { MutableInteractionSource() }
                        val pressed by keyInteraction.collectIsPressedAsState()
                        val corner by animateDpAsState(if (pressed) 18.dp else 30.dp, label = "conv_corner")
                        val scale by animateFloatAsState(if (pressed) 0.93f else 1f, label = "conv_scale")
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(RoundedCornerShape(corner))
                                .clickable(
                                    interactionSource = keyInteraction,
                                    indication = ripple()
                                ) {
                                    performHaptic()
                                    when (key) {
                                        "AC" -> inputExpr = "0"
                                        "⌫" -> inputExpr = if (inputExpr.length <= 1) "0" else inputExpr.dropLast(1)
                                        "=" -> {
                                            val candidate = inputExpr.trim()
                                            onEvaluateEqualsCandidate(candidate) { inputExpr = "1" }
                                            if (evalInput is MathEngine.EvalResult.Success) {
                                                inputExpr = evalInput.value.toBigDecimal().stripTrailingZeros().toPlainString()
                                            }
                                        }
                                        "√" -> inputExpr = if (inputExpr == "0") "sqrt(" else "${inputExpr}sqrt("
                                        "( )" -> {
                                            val opens = inputExpr.count { it == '(' }
                                            val closes = inputExpr.count { it == ')' }
                                            val next = if (opens > closes) ")" else "("
                                            inputExpr = if (inputExpr == "0" && next == "(") "(" else inputExpr + next
                                        }
                                        "÷" -> inputExpr += "/"
                                        "×" -> inputExpr += "*"
                                        "−" -> inputExpr += "-"
                                        else -> inputExpr = if (inputExpr == "0" && key != ".") key else inputExpr + key
                                    }
                                },
                            shape = RoundedCornerShape(corner),
                            color = bg
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (key == "=" && equalsFillProgress > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight(equalsFillProgress.coerceIn(0f, 1f))
                                            .align(Alignment.BottomCenter)
                                            .background(contrastOnColor(convEqBg).copy(alpha = 0.22f))
                                    )
                                }
                                if (key == "⌫") {
                                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace", tint = fg)
                                } else {
                                    Text(
                                        key,
                                        fontFamily = if (isDigitKey || key == "=") displayFont else MaterialTheme.typography.titleMedium.fontFamily,
                                        fontSize = if (key == "AC") 19.sp else 22.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = fg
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
private fun DateCalculatorBody(onCopyResult: (String) -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Add/Subtract, 1 = Difference
    var startDate by remember { mutableStateOf(LocalDate.now()) }
    var endDate by remember { mutableStateOf(LocalDate.now().plusDays(45)) }
    var subtract by remember { mutableStateOf(false) }
    var yearsStr by remember { mutableStateOf("") }
    var monthsStr by remember { mutableStateOf("") }
    var daysStr by remember { mutableStateOf("14") }
    val fmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy") }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Add/Subtract") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Difference") })
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedTab == 0) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Start Date", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            startDate.format(fmt),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(onClick = { startDate = LocalDate.now() }, label = { Text("Today") })
                            AssistChip(onClick = { startDate = startDate.minusDays(1) }, label = { Text("-1d") })
                            AssistChip(onClick = { startDate = startDate.plusDays(1) }, label = { Text("+1d") })
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable { subtract = false },
                        color = if (!subtract) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add", tint = if (!subtract) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable { subtract = true },
                        color = if (subtract) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Subtract", tint = if (subtract) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                OutlinedTextField(
                    value = yearsStr,
                    onValueChange = { yearsStr = it.filter(Char::isDigit) },
                    label = { Text("Years") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = monthsStr,
                        onValueChange = { monthsStr = it.filter(Char::isDigit) },
                        label = { Text("Months") },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = daysStr,
                        onValueChange = { daysStr = it.filter(Char::isDigit) },
                        label = { Text("Days") },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                val target = UtilityTools.addDuration(
                    base = startDate,
                    years = yearsStr.toIntOrNull() ?: 0,
                    months = monthsStr.toIntOrNull() ?: 0,
                    days = daysStr.toIntOrNull() ?: 0,
                    subtract = subtract
                )
                Button(
                    onClick = { onCopyResult(target.toString()) },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Result: ${target.format(fmt)}", fontWeight = FontWeight.Bold)
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Start", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(startDate.format(fmt), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { startDate = startDate.minusDays(7) }, contentPadding = PaddingValues(4.dp)) { Text("-7d") }
                                TextButton(onClick = { startDate = LocalDate.now() }, contentPadding = PaddingValues(4.dp)) { Text("Now") }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("End", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(endDate.format(fmt), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { endDate = endDate.plusDays(7) }, contentPadding = PaddingValues(4.dp)) { Text("+7d") }
                                TextButton(onClick = { endDate = endDate.plusMonths(1) }, contentPadding = PaddingValues(4.dp)) { Text("+1m") }
                            }
                        }
                    }
                }
                val diff = UtilityTools.dateDifference(startDate, endDate)
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${diff.years}y ${diff.months}m ${diff.days}d", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        Text("${diff.totalDays} total days (${diff.weeks} weeks, ${diff.remainingDays} days)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeZonesBody() {
    var offsetHours by remember { mutableFloatStateOf(0f) }
    val zones = remember(offsetHours) { UtilityTools.formatZones(offsetHours) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Offset: ${if (offsetHours >= 0) "+%.1fh".format(offsetHours) else "%.1fh".format(offsetHours)}", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { offsetHours = 0f }) { Text("Reset") }
                }
                Slider(value = offsetHours, onValueChange = { offsetHours = it }, valueRange = -12f..12f)
            }
        }
        zones.forEach { z ->
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(z.label, fontWeight = FontWeight.SemiBold)
                        Text(z.dateText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(z.timeText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun BmiBody() {
    var isImperial by remember { mutableStateOf(false) }
    var cmStr by remember { mutableStateOf("175") }
    var kgStr by remember { mutableStateOf("70") }
    var ftStr by remember { mutableStateOf("5") }
    var inStr by remember { mutableStateOf("9") }
    var lbsStr by remember { mutableStateOf("154") }

    val (heightCm, weightKg) = if (!isImperial) {
        (cmStr.toDoubleOrNull() ?: 0.0) to (kgStr.toDoubleOrNull() ?: 0.0)
    } else {
        val totalInches = ((ftStr.toDoubleOrNull() ?: 0.0) * 12.0) + (inStr.toDoubleOrNull() ?: 0.0)
        (totalInches * 2.54) to ((lbsStr.toDoubleOrNull() ?: 0.0) * 0.45359237)
    }
    val result = UtilityTools.calculateBmi(heightCm, weightKg)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Segmented toggle matching 1000050602.png
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Metric", true to "Imperial").forEach { (imp, label) ->
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { isImperial = imp },
                    color = if (isImperial == imp) MaterialTheme.colorScheme.primary else Color.Transparent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isImperial == imp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (!isImperial) {
            OutlinedTextField(
                value = cmStr,
                onValueChange = { cmStr = it },
                label = { Text("Height, cm") },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = kgStr,
                onValueChange = { kgStr = it },
                label = { Text("Weight, kg") },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ftStr,
                    onValueChange = { ftStr = it },
                    label = { Text("Height, ft") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = inStr,
                    onValueChange = { inStr = it },
                    label = { Text("Height, in") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = lbsStr,
                onValueChange = { lbsStr = it },
                label = { Text("Weight, lbs") },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (result != null) {
            val badgeColor = when (result.category) {
                "Normal Weight" -> SecuraColors.Emerald
                "Obese" -> SecuraColors.Rose
                else -> SecuraColors.Amber
            }
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${result.bmi}", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = badgeColor)
                    Text(result.category, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = badgeColor)
                    Text("Healthy reference range: ${result.healthyRangeKg}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun UnittoSettingsBody(
    themeMode: String,
    onChangeTheme: (String) -> Unit,
    groupingMode: MathEngine.GroupingMode,
    onChangeGrouping: (MathEngine.GroupingMode) -> Unit,
    precision: Int,
    onChangePrecision: (Int) -> Unit,
    showFractions: Boolean,
    onToggleFractions: () -> Unit,
    vibrationsEnabled: Boolean,
    onToggleVibrations: () -> Unit,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    vaultConfigured: Boolean,
    onOpenSetup: () -> Unit,
    onAboutTap: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "APPEARANCE & DISPLAY",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Theme Mode", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text("Matches calculator & system contrast", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        listOf("light" to "Light", "dark" to "Dark", "system" to "Auto").forEach { (mode, label) ->
                            val selected = themeMode == mode
                            Surface(
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                shadowElevation = if (selected) 2.dp else 0.dp,
                                modifier = Modifier.weight(1f).clip(CircleShape).clickable { onChangeTheme(mode) }
                            ) {
                                Text(
                                    label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Text(
            "FORMATTING & INPUT",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Number Grouping", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text("Separator format for large results", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MathEngine.GroupingMode.entries.forEach { g ->
                            FilterChip(selected = groupingMode == g, onClick = { onChangeGrouping(g) }, shape = CircleShape, label = { Text(g.name) })
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fractional Output Badge", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Display simplified rational pills", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = showFractions, onCheckedChange = { onToggleFractions() })
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Decimal Precision", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("$precision significant digits", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { if (precision > 4) onChangePrecision(precision - 2) }) { Text("−", fontWeight = FontWeight.Bold) }
                        FilledTonalIconButton(onClick = { if (precision < 12) onChangePrecision(precision + 2) }) { Text("+", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        Text(
            "BEHAVIOR & HARDWARE",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Vibration, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("Keypad Haptics", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Subtle tactile feedback on touch", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = vibrationsEnabled, onCheckedChange = { onToggleVibrations() })
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LightMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("Keep Screen Awake", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Prevent sleep while calculating", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = keepScreenOn, onCheckedChange = { onToggleKeepScreenOn() })
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onAboutTap).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("About UnitCalc v3.0", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Offline scientific calculator & unit suite", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (!vaultConfigured) {
            Button(onClick = onOpenSetup, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Setup Privacy Lock")
            }
        }
    }
}

@Composable
private fun StealthPinSetupDialog(
    onDismiss: () -> Unit,
    onSave: suspend (String, String, String) -> String?
) {
    val scope = rememberCoroutineScope()
    var realPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var panicPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Configure Calculator Lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Type your PIN followed by '=' on the calculator to unlock. After configuration, all lock hints disappear from the calculator.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = realPin,
                    onValueChange = { realPin = it },
                    label = { Text("Primary PIN (min 4 chars) *") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !saving
                )
                OutlinedTextField(
                    value = decoyPin,
                    onValueChange = { decoyPin = it },
                    label = { Text("Decoy PIN (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !saving
                )
                OutlinedTextField(
                    value = panicPin,
                    onValueChange = { panicPin = it },
                    label = { Text("Panic Wipe PIN (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !saving
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    errorMsg = null
                    scope.launch {
                        val err = onSave(realPin.trim(), decoyPin.trim(), panicPin.trim())
                        saving = false
                        if (err != null) errorMsg = err
                    }
                }
            ) {
                if (saving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        }
    )
}
