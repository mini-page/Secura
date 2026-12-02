package com.secura.unitcalc

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.secura.unitcalc.crypto.VaultRepository
import com.secura.unitcalc.security.AppIconManager
import com.secura.unitcalc.security.BiometricHelper
import com.secura.unitcalc.security.IntruderCamera
import com.secura.unitcalc.security.StealthSensors
import com.secura.unitcalc.ui.calculator.CalcTool
import com.secura.unitcalc.ui.calculator.CalculatorSuiteScreen
import com.secura.unitcalc.ui.onboarding.OnboardingScreen
import com.secura.unitcalc.ui.security.SecuraLockGateScreen
import com.secura.unitcalc.ui.theme.LocalSecuraDisplayFont
import com.secura.unitcalc.ui.theme.SecuraLockerEmblem
import com.secura.unitcalc.ui.theme.SecuraNotificationBanner
import com.secura.unitcalc.ui.theme.SecuraUnitCalcTheme
import com.secura.unitcalc.ui.vault.VaultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppRootStage { LOADING, ONBOARDING, VAULT, LOCKED_GATE }

class MainActivity : FragmentActivity() {

    private lateinit var repo: VaultRepository
    private var sensors: StealthSensors? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repo = VaultRepository(applicationContext)

        setContent {
            val scope = rememberCoroutineScope()
            val bootHint = remember { AppIconManager.readBootHint(applicationContext) }
            val launchedComponent = remember { intent?.component?.className ?: "" }
            val launchedOption = remember(launchedComponent) {
                AppIconManager.resolveActiveOption(applicationContext, launchedComponent)
            }

            var themeMode by remember { mutableStateOf(bootHint?.themeMode ?: "system") }
            var accentHex by remember { mutableLongStateOf(bootHint?.accentHex ?: 0xFF575992L) }
            var fontChoice by remember { mutableStateOf(bootHint?.fontChoice ?: "classic") }
            var customFontPath by remember { mutableStateOf<String?>(null) }

            var keepScreenOn by remember { mutableStateOf(false) }
            var vaultConfig by remember { mutableStateOf<VaultRepository.VaultConfig?>(null) }
            var configLoaded by remember { mutableStateOf(false) }
            var unlockedSession by remember { mutableStateOf<VaultRepository.TriggerMatch.Unlocked?>(null) }
            var failedPinStreak by remember { mutableIntStateOf(0) }
            var clipboardCountdown by remember { mutableIntStateOf(0) }
            var suppressNextAutoLock by remember { mutableStateOf(false) }
            var backgroundedAtMs by remember { mutableLongStateOf(0L) }
            var showInteractiveTour by remember { mutableStateOf(false) }

            var bannerState by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
            LaunchedEffect(bannerState) {
                if (bannerState != null) {
                    delay(2600)
                    bannerState = null
                }
            }
            val showBanner: (String, Boolean) -> Unit = remember {
                { msg, isError -> bannerState = msg to isError }
            }

            LaunchedEffect(Unit) {
                val loaded = withContext(Dispatchers.IO) { repo.loadConfig() }
                vaultConfig = loaded
                if (loaded != null) {
                    themeMode = loaded.themeMode
                    accentHex = loaded.accentHex
                    fontChoice = loaded.fontChoice
                    customFontPath = loaded.customFontPath
                }
                configLoaded = true
            }

            val lockVault: () -> Unit = remember {
                {
                    unlockedSession = null
                    backgroundedAtMs = 0L
                }
            }

            DisposableEffect(keepScreenOn, unlockedSession) {
                if (keepScreenOn && unlockedSession == null) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }

            // Enforce FLAG_SECURE + Sensitivity-configurable Shake Lock
            DisposableEffect(
                unlockedSession,
                vaultConfig?.shakeToLock,
                vaultConfig?.shakeSensitivity,
                vaultConfig?.allowScreenshots
            ) {
                val blockShots = unlockedSession != null && !(vaultConfig?.allowScreenshots ?: false)
                if (blockShots) {
                    window.setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }

                if (unlockedSession != null && vaultConfig?.shakeToLock != false) {
                    sensors = StealthSensors(
                        context = applicationContext,
                        sensitivity = vaultConfig?.shakeSensitivity ?: 0.5f
                    ) {
                        runOnUiThread { lockVault() }
                    }.also { it.start() }
                } else {
                    sensors?.stop()
                    sensors = null
                }
                onDispose {
                    sensors?.stop()
                    sensors = null
                }
            }

            // Real configurable Auto-Lock Grace Window + SAF exemption
            DisposableEffect(lifecycle, vaultConfig?.autoLockSeconds) {
                val observer = LifecycleEventObserver { _, event ->
                    val graceMs = (vaultConfig?.autoLockSeconds ?: 300).toLong() * 1000L
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            if (unlockedSession != null && !suppressNextAutoLock) {
                                if (graceMs <= 0L) {
                                    lockVault()
                                } else {
                                    backgroundedAtMs = System.currentTimeMillis()
                                }
                            }
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            suppressNextAutoLock = false
                            val bgAt = backgroundedAtMs
                            backgroundedAtMs = 0L
                            if (bgAt > 0L && unlockedSession != null && graceMs >= 0L) {
                                val elapsed = System.currentTimeMillis() - bgAt
                                if (elapsed >= graceMs) {
                                    lockVault()
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(clipboardCountdown) {
                if (clipboardCountdown > 0) {
                    delay(1000)
                    if (clipboardCountdown == 1) {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                    clipboardCountdown -= 1
                }
            }

            val copySensitive: (String) -> Unit = remember(vaultConfig?.clipboardClearSeconds) {
                { text ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("text", text))
                    val secs = vaultConfig?.clipboardClearSeconds ?: 45
                    clipboardCountdown = secs
                    showBanner("Copied — auto-clears in ${secs}s", false)
                }
            }

            val biometricHardware = remember { BiometricHelper.isAvailable(this@MainActivity) }
            val canBiometricUnlock = configLoaded &&
                vaultConfig?.realVerifier != null &&
                vaultConfig?.biometricEnabled == true &&
                biometricHardware

            val updateAppearance: (VaultRepository.VaultConfig) -> Unit = remember {
                { next ->
                    vaultConfig = next
                    themeMode = next.themeMode
                    accentHex = next.accentHex
                    fontChoice = next.fontChoice
                    customFontPath = next.customFontPath
                    AppIconManager.saveBootHint(
                        context = applicationContext,
                        themeMode = next.themeMode,
                        accentHex = next.accentHex,
                        fontChoice = next.fontChoice,
                        disguiseAsCalculator = next.disguiseAsCalculator,
                        activeAlias = next.activeAlias
                    )
                }
            }

            val evaluateUnlockPin: suspend (String) -> Boolean = remember(vaultConfig) {
                { candidate ->
                    val match = withContext(Dispatchers.Default) {
                        repo.checkCalculatorTrigger(candidate)
                    }
                    when (match) {
                        is VaultRepository.TriggerMatch.Unlocked -> {
                            failedPinStreak = 0
                            updateAppearance(match.config)
                            unlockedSession = match
                            if (match.mode == "real" && !match.config.tourCompleted) {
                                showInteractiveTour = true
                            }
                            true
                        }
                        VaultRepository.TriggerMatch.PanicWiped -> {
                            failedPinStreak = 0
                            vaultConfig = null
                            unlockedSession = null
                            true
                        }
                        VaultRepository.TriggerMatch.None -> {
                            if (vaultConfig?.realVerifier != null && candidate.matches(Regex("^\\d{4,12}$"))) {
                                failedPinStreak += 1
                                if (failedPinStreak >= 2 && vaultConfig?.intruderSelfieEnabled == true) {
                                    IntruderCamera.captureSilentFrontPhoto(
                                        context = applicationContext,
                                        lifecycleOwner = this@MainActivity
                                    ) { jpeg, diag ->
                                        scope.launch(Dispatchers.IO) {
                                            repo.recordIntruderAttempt(
                                                candidate = candidate,
                                                reason = "Failed PIN Attempt",
                                                jpegBytes = jpeg,
                                                cameraDiag = diag
                                            )
                                        }
                                    }
                                } else {
                                    scope.launch(Dispatchers.IO) {
                                        repo.recordIntruderAttempt(candidate, "Failed PIN Attempt")
                                    }
                                }
                            }
                            false
                        }
                    }
                }
            }

            val launchBiometrics: () -> Unit = remember {
                {
                    suppressNextAutoLock = true
                    BiometricHelper.authenticate(
                        activity = this@MainActivity,
                        title = "Identity Check",
                        subtitle = "Verify to unlock private space",
                        onSuccess = {
                            suppressNextAutoLock = false
                            scope.launch {
                                val match = withContext(Dispatchers.Default) {
                                    repo.unlockRealVaultViaBiometrics()
                                }
                                if (match != null) {
                                    failedPinStreak = 0
                                    updateAppearance(match.config)
                                    unlockedSession = match
                                    if (!match.config.tourCompleted) {
                                        showInteractiveTour = true
                                    }
                                } else {
                                    showBanner("Enter your PIN once to bind quick biometric unlock", true)
                                }
                            }
                        },
                        onError = { suppressNextAutoLock = false }
                    )
                }
            }

            // Route launcher identity: AliasUnitCalc / AliasUnitTools -> Unit Converter directly; AliasCalcLite -> Calculator directly
            val calcInitialTool = remember(launchedComponent, vaultConfig?.activeAlias) {
                val isUnitCalc = launchedComponent.endsWith("AliasUnitCalc") ||
                    launchedComponent.endsWith("AliasUnitTools") ||
                    (launchedComponent.isEmpty() && AppIconManager.normalizeAlias(vaultConfig?.activeAlias ?: launchedOption.aliasSimpleName) == "AliasUnitCalc")
                val effectiveAlias = AppIconManager.normalizeAlias(vaultConfig?.activeAlias ?: launchedOption.aliasSimpleName)
                if (isUnitCalc && effectiveAlias != "AliasCalcLite") CalcTool.CONVERTER else CalcTool.CALCULATOR
            }

            SecuraUnitCalcTheme(
                themeMode = themeMode,
                accentHex = accentHex,
                fontChoice = fontChoice,
                customFontPath = customFontPath
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val stage = when {
                        !configLoaded -> AppRootStage.LOADING
                        vaultConfig?.realVerifier == null -> AppRootStage.ONBOARDING
                        unlockedSession != null -> AppRootStage.VAULT
                        else -> AppRootStage.LOCKED_GATE
                    }

                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            val openingVault = targetState == AppRootStage.VAULT
                            val enter = fadeIn(tween(if (openingVault) 180 else 130)) +
                                scaleIn(initialScale = if (openingVault) 0.96f else 0.99f, animationSpec = tween(180))
                            val exit = fadeOut(tween(110))
                            enter togetherWith exit
                        },
                        label = "root_stage_transition"
                    ) { activeStage ->
                        when (activeStage) {
                            AppRootStage.LOADING -> {
                                val disguiseMode = vaultConfig?.disguiseAsCalculator ?: bootHint?.disguiseAsCalculator ?: true
                                val activeAliasOpt = vaultConfig?.let { AppIconManager.findOption(it.activeAlias) } ?: launchedOption
                                val splashDisguiseOpt = when {
                                    !activeAliasOpt.isOriginalSecura -> activeAliasOpt
                                    disguiseMode -> AppIconManager.findOption("AliasCalcLite")
                                    else -> null
                                }
                                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            if (splashDisguiseOpt != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(24.dp),
                                                    color = Color(splashDisguiseOpt.bgHex),
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier.size(86.dp)
                                                ) {
                                                    Image(
                                                        painter = painterResource(splashDisguiseOpt.fgResId),
                                                        contentDescription = splashDisguiseOpt.displayName,
                                                        modifier = Modifier.fillMaxSize().padding(8.dp)
                                                    )
                                                }
                                                Text(
                                                    splashDisguiseOpt.displayName.uppercase(),
                                                    fontFamily = LocalSecuraDisplayFont.current,
                                                    fontSize = 20.sp,
                                                    letterSpacing = 2.sp,
                                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
                                                )
                                            } else {
                                                SecuraLockerEmblem(size = 86.dp)
                                                Text(
                                                    "SECURA",
                                                    fontFamily = LocalSecuraDisplayFont.current,
                                                    fontSize = 22.sp,
                                                    letterSpacing = 3.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            AppRootStage.ONBOARDING -> {
                                OnboardingScreen(
                                    biometricHardwareReady = biometricHardware,
                                    onPrepareExternalPicker = { suppressNextAutoLock = true },
                                    onCompleteSetup = { payload ->
                                        try {
                                            val result = withContext(Dispatchers.Default) {
                                                val saved = repo.setupPins(
                                                    realPin = payload.realPin,
                                                    decoyPin = payload.decoyPin,
                                                    panicPin = payload.panicPin,
                                                    biometricEnabled = payload.biometricEnabled,
                                                    intruderSelfieEnabled = payload.intruderSelfieEnabled,
                                                    activeAlias = payload.activeAlias,
                                                    promptDeleteAfterImport = payload.promptDeleteAfterImport,
                                                    disguiseAsCalculator = payload.disguiseAsCalculator
                                                )
                                                AppIconManager.switchAlias(applicationContext, payload.activeAlias)
                                                repo.openRealSessionWithPin(payload.realPin, saved)
                                            }
                                            updateAppearance(result.config)
                                            unlockedSession = result
                                            showInteractiveTour = true
                                            null
                                        } catch (e: Exception) {
                                            e.message ?: "Failed to save setup"
                                        }
                                    }
                                )
                            }
                            AppRootStage.VAULT -> {
                                val session = unlockedSession ?: return@AnimatedContent
                                VaultScreen(
                                    repo = repo,
                                    vaultMode = session.mode,
                                    vaultKey = session.key,
                                    vaultPinSecret = session.pinSecret,
                                    vaultConfig = vaultConfig ?: session.config,
                                    showInteractiveTour = showInteractiveTour && session.mode == "real",
                                    onDismissInteractiveTour = {
                                        showInteractiveTour = false
                                        vaultConfig?.let { current ->
                                            if (!current.tourCompleted) {
                                                val updated = current.copy(tourCompleted = true)
                                                updateAppearance(updated)
                                                scope.launch(Dispatchers.IO) { repo.saveConfig(updated) }
                                            }
                                        }
                                    },
                                    onReplayTour = { showInteractiveTour = true },
                                    onPrepareExternalPicker = { suppressNextAutoLock = true },
                                    onConfigUpdated = updateAppearance,
                                    clipboardCountdown = clipboardCountdown,
                                    onLockNow = lockVault,
                                    onExitApp = { lockVault(); finish() },
                                    onCopySensitive = copySensitive,
                                    onShowMessage = { msg -> showBanner(msg, false) }
                                )
                            }
                            AppRootStage.LOCKED_GATE -> {
                                val isDisguised = vaultConfig?.disguiseAsCalculator != false
                                if (isDisguised) {
                                    CalculatorSuiteScreen(
                                        themeMode = themeMode,
                                        onChangeTheme = { mode ->
                                            themeMode = mode
                                            vaultConfig?.let { current ->
                                                val updated = current.copy(themeMode = mode)
                                                updateAppearance(updated)
                                                scope.launch(Dispatchers.IO) { repo.saveConfig(updated) }
                                            }
                                        },
                                        keepScreenOn = keepScreenOn,
                                        onToggleKeepScreenOn = { keepScreenOn = it },
                                        vaultConfigured = vaultConfig?.realVerifier != null,
                                        biometricAvailable = canBiometricUnlock,
                                        initialTool = calcInitialTool,
                                        onEvaluateEquals = evaluateUnlockPin,
                                        onSaveVaultPins = { realPin, decoyPin, panicPin ->
                                            try {
                                                val saved = withContext(Dispatchers.Default) {
                                                    repo.setupPins(realPin, decoyPin, panicPin)
                                                }
                                                updateAppearance(saved)
                                                showBanner("Trigger PIN saved. Enter PIN + '=' to unlock", false)
                                                null
                                            } catch (e: Exception) {
                                                e.message ?: "Invalid PIN configuration"
                                            }
                                        },
                                        onRequestBiometricUnlock = launchBiometrics,
                                        onCopyText = { text ->
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("calc", text))
                                            showBanner("Copied", false)
                                        },
                                        onShowMessage = { msg -> showBanner(msg, false) },
                                        onExitApp = { finish() }
                                    )
                                } else {
                                    SecuraLockGateScreen(
                                        expectedPinLength = vaultConfig?.realPinLength ?: 4,
                                        biometricAvailable = canBiometricUnlock,
                                        onEvaluatePin = evaluateUnlockPin,
                                        onRequestBiometricUnlock = launchBiometrics
                                    )
                                }
                            }
                        }
                    }

                    // Unified Secura In-App Notification Pill Overlay
                    SecuraNotificationBanner(
                        message = bannerState?.first,
                        isError = bannerState?.second == true,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                    )
                }
            }
        }
    }
}
