package com.secura.unitcalc.ui.vault

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secura.unitcalc.crypto.VaultRepository
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors

/**
 * Interactive Guided Tour inside the actual live Vault UI.
 * Automatically navigates between Home, Vault, Passwords, Tools, and Settings
 * while letting the user customize core toggles & palette live with Prev/Next/Skip buttons.
 */
@Composable
fun InteractiveVaultTourOverlay(
    vaultConfig: VaultRepository.VaultConfig,
    onJumpTab: (String) -> Unit, // "home" | "vault_files" | "vault_passwords" | "vault_tools" | "settings"
    onUpdateConfig: (VaultRepository.VaultConfig) -> Unit,
    onOpenDecoySetup: () -> Unit,
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) } // 0..4

    LaunchedEffect(step) {
        when (step) {
            0 -> onJumpTab("home")
            1 -> onJumpTab("vault_files")
            2 -> onJumpTab("vault_passwords")
            3 -> onJumpTab("vault_tools")
            else -> onJumpTab("settings")
        }
    }

    val stepTitle = when (step) {
        0 -> "Home & Quick Vault"
        1 -> "Vault Files, Thumbnails & Folders"
        2 -> "Encrypted Password Manager"
        3 -> "Security & Privacy Tools"
        else -> "Disguise, Screenshots & Appearance"
    }

    val stepDesc = when (step) {
        0 -> "Import photos, videos, audio & documents with '+ Add New File' or the bottom '+' button. Swipe content up to hide the dock for full-screen browsing."
        1 -> "Switch cleanly between List and Grid thumbnails, rename files, organize folders, select multiple files at once, sort/filter, or restore originals back anytime."
        2 -> "Store encrypted logins, URLs & notes with strength indicators and automatic clipboard wiping."
        3 -> "Open dedicated subpages for CSPRNG Password Generation, Armored Text Messages, Portable .secura Files & Photo EXIF Scrubbing."
        else -> "Choose Calculator Disguise vs. Direct PIN Gate, block/allow screenshots, pick custom colors or .ttf fonts, configure Decoy Vault, and monitor Activity."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(enabled = false) {}
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(28.dp))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            "INTERACTIVE TOUR · ${step + 1}/5",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    TextButton(onClick = onFinish, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                        Text("Skip / Close", fontSize = 12.sp)
                    }
                }

                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tour_text"
                ) { s ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stepTitle, style = MaterialTheme.typography.headlineMedium, fontSize = 19.sp)
                        Text(stepDesc, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Live interactive configuration right inside the tour!
                if (step == 4) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Calculator Disguise Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Switch(
                                    checked = vaultConfig.disguiseAsCalculator,
                                    onCheckedChange = { onUpdateConfig(vaultConfig.copy(disguiseAsCalculator = it)) }
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Block Screenshots", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Switch(
                                    checked = !vaultConfig.allowScreenshots,
                                    onCheckedChange = { onUpdateConfig(vaultConfig.copy(allowScreenshots = !it)) }
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SecuraColors.AccentSwatches.take(5).forEach { (hex, _) ->
                                        val selected = vaultConfig.accentHex == hex
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(hex),
                                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
                                            modifier = Modifier.size(26.dp).clip(CircleShape).clickable {
                                                onUpdateConfig(vaultConfig.copy(accentHex = hex))
                                            }
                                        ) {}
                                    }
                                }
                                TextButton(onClick = onOpenDecoySetup) { Text("Decoy PIN") }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        FilledTonalButton(onClick = { step -= 1 }, shape = CircleShape) {
                            Icon(SecuraBackIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Prev")
                        }
                    } else {
                        Spacer(Modifier.width(64.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (i in 0..4) {
                            val w by animateDpAsState(if (i == step) 18.dp else 7.dp, label = "tour_dot")
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .width(w)
                                    .clip(CircleShape)
                                    .background(if (i == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }

                    Button(
                        onClick = { if (step < 4) step += 1 else onFinish() },
                        shape = CircleShape
                    ) {
                        Text(if (step < 4) "Next" else "Finish")
                    }
                }
            }
        }
    }
}
