package com.adawoodjee.notes.poc.ui.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.sync.SoftPillButton
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Full-screen app lock gate with official Notes smile mark, BiometricPrompt trigger,
 * and optional 4–6 digit PIN keypad.
 */
@Composable
fun LockScreen(
    biometricAvailable: Boolean,
    hasPin: Boolean,
    onRequestBiometric: () -> Unit,
    onVerifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var enteredPin by remember { mutableStateOf("") }
    var showPinPad by remember { mutableStateOf(!biometricAvailable && hasPin) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val logoRes = if (colors.isDark) R.drawable.smile_dark else R.drawable.smile_light

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Image(
                painter = painterResource(logoRes),
                contentDescription = "Notes",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(44.dp)
                    .fillMaxWidth(0.6f),
            )
            Text(
                text = "Notes is locked",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.foreground,
            )

            if (showPinPad && hasPin) {
                Text(
                    text = "Enter your PIN",
                    fontSize = 13.5.sp,
                    color = colors.mutedForeground,
                )
                PinDots(length = enteredPin.length.coerceAtLeast(0), maxDots = 6)

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        fontSize = 12.5.sp,
                        color = colors.destructive,
                    )
                }

                PinKeypad(
                    onDigit = { digit ->
                        if (enteredPin.length < 6) {
                            errorMessage = null
                            enteredPin += digit
                        }
                    },
                    onBackspace = {
                        if (enteredPin.isNotEmpty()) {
                            errorMessage = null
                            enteredPin = enteredPin.dropLast(1)
                        }
                    },
                    onSubmit = {
                        if (enteredPin.length in 4..6) {
                            if (onVerifyPin(enteredPin)) {
                                enteredPin = ""
                                errorMessage = null
                                onUnlocked()
                            } else {
                                errorMessage = "Incorrect PIN. Try again."
                                enteredPin = ""
                            }
                        }
                    },
                    canSubmit = enteredPin.length in 4..6,
                )

                if (biometricAvailable) {
                    TextButton(onClick = onRequestBiometric) {
                        Text(
                            text = "Use biometric or device lock",
                            fontSize = 13.5.sp,
                            color = colors.tint,
                        )
                    }
                }
            } else {
                Text(
                    text = "Verify your identity to view your notes.",
                    fontSize = 14.sp,
                    color = colors.mutedForeground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SoftPillButton(
                    label = if (biometricAvailable) "Unlock" else "Enter PIN",
                    fillWidth = true,
                    onClick = {
                        if (biometricAvailable) {
                            onRequestBiometric()
                        } else if (hasPin) {
                            showPinPad = true
                        } else {
                            onUnlocked()
                        }
                    },
                )
                if (biometricAvailable && hasPin) {
                    TextButton(onClick = { showPinPad = true }) {
                        Text(
                            text = "Use PIN instead",
                            fontSize = 13.5.sp,
                            color = colors.tint,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PinSetupDialog(
    onSavePin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var stepConfirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val current = if (stepConfirm) confirmPin else firstPin

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.popover,
        titleContentColor = colors.foreground,
        textContentColor = colors.foreground,
        title = {
            Text(
                text = if (stepConfirm) "Confirm app PIN" else "Set app PIN",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (stepConfirm) {
                        "Re-enter the same 4–6 digits."
                    } else {
                        "Choose a 4–6 digit PIN to unlock Notes."
                    },
                    fontSize = 13.sp,
                    color = colors.mutedForeground,
                    textAlign = TextAlign.Center,
                )
                PinDots(length = current.length, maxDots = 6)
                if (!error.isNullOrBlank()) {
                    Text(text = error!!, fontSize = 12.sp, color = colors.destructive)
                }
                PinKeypad(
                    onDigit = { d ->
                        if (current.length < 6) {
                            error = null
                            if (stepConfirm) confirmPin += d else firstPin += d
                        }
                    },
                    onBackspace = {
                        if (current.isNotEmpty()) {
                            error = null
                            if (stepConfirm) confirmPin = confirmPin.dropLast(1)
                            else firstPin = firstPin.dropLast(1)
                        }
                    },
                    onSubmit = {
                        if (!stepConfirm) {
                            if (firstPin.length in 4..6) {
                                stepConfirm = true
                            }
                        } else {
                            if (confirmPin == firstPin) {
                                onSavePin(firstPin)
                            } else {
                                error = "PINs did not match. Try again."
                                firstPin = ""
                                confirmPin = ""
                                stepConfirm = false
                            }
                        }
                    },
                    canSubmit = current.length in 4..6,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.mutedForeground)
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun PinDots(length: Int, maxDots: Int) {
    val colors = NotesThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until maxDots) {
            val filled = i < length
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (filled) colors.tint else colors.muted)
                    .border(1.dp, if (filled) colors.tint else colors.border, CircleShape),
            )
        }
    }
}

@Composable
private fun PinKeypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    canSubmit: Boolean,
) {
    val colors = NotesThemeTokens.colors
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("⌫", "0", "✓"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in rows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (key in row) {
                    val isSubmit = key == "✓"
                    val isBack = key == "⌫"
                    val enabled = !isSubmit || canSubmit
                    val bg = when {
                        isSubmit && canSubmit -> colors.tintButton
                        isSubmit -> colors.muted.copy(alpha = 0.5f)
                        isBack -> colors.secondary
                        else -> colors.card
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .border(0.5.dp, colors.border, CircleShape)
                            .clickable(enabled = enabled) {
                                when (key) {
                                    "⌫" -> onBackspace()
                                    "✓" -> onSubmit()
                                    else -> onDigit(key)
                                }
                            },
                    ) {
                        when (key) {
                            "✓" -> Icon(
                                imageVector = NotesIcons.Check,
                                contentDescription = "Confirm PIN",
                                tint = if (canSubmit) colors.onAccent else colors.mutedForeground.copy(alpha = 0.4f),
                                modifier = Modifier.size(22.dp),
                            )
                            "⌫" -> Text(
                                text = "⌫",
                                fontSize = 20.sp,
                                color = colors.foreground,
                            )
                            else -> Text(
                                text = key,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.foreground,
                            )
                        }
                    }
                }
            }
        }
    }
}
