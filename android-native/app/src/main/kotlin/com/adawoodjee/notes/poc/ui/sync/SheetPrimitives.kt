package com.adawoodjee.notes.poc.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

@Composable
internal fun GroupCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(0.5.dp, colors.border, shape),
    ) {
        content()
    }
}

@Composable
internal fun GroupDivider(startPaddingDp: Int = 14) {
    val colors = NotesThemeTokens.colors
    HorizontalDivider(
        color = colors.border.copy(alpha = 0.7f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = startPaddingDp.dp),
    )
}

@Composable
internal fun PillInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.secondary)
            .border(0.75.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, color = colors.mutedForeground, fontSize = 14.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            textStyle = TextStyle(
                color = if (enabled && !readOnly) colors.foreground else colors.mutedForeground,
                fontSize = 14.sp,
            ),
            cursorBrush = SolidColor(colors.tint),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SoftPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    neutral: Boolean = false,
    destructive: Boolean = false,
    fillWidth: Boolean = false,
) {
    val colors = NotesThemeTokens.colors
    val bg = when {
        destructive -> colors.destructive.copy(alpha = if (enabled) 0.14f else 0.08f)
        neutral -> colors.muted.copy(alpha = if (enabled) 1f else 0.55f)
        else -> colors.tintButton.copy(alpha = if (enabled) 1f else 0.45f)
    }
    val fg = when {
        destructive -> colors.destructive.copy(alpha = if (enabled) 1f else 0.5f)
        neutral -> colors.foreground.copy(alpha = if (enabled) 1f else 0.5f)
        else -> colors.onAccent.copy(alpha = if (enabled) 1f else 0.55f)
    }
    val base = modifier
        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
        .clip(RoundedCornerShape(999.dp))
        .background(bg)
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 9.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = base,
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val colors = NotesThemeTokens.colors
    Text(
        text = text.uppercase(),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = colors.mutedForeground,
        modifier = modifier.padding(start = 14.dp, bottom = 2.dp),
    )
}

@Composable
internal fun GroupNavRow(
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconTint: Color? = null,
    trailingText: String? = null,
    titleColor: Color? = null,
    showChevron: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint ?: colors.mutedForeground,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                color = titleColor ?: colors.foreground,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = colors.mutedForeground,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                fontSize = 13.sp,
                color = colors.mutedForeground,
            )
        }
        if (showChevron) {
            Icon(
                imageVector = com.adawoodjee.notes.poc.ui.components.NotesIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedForeground.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
