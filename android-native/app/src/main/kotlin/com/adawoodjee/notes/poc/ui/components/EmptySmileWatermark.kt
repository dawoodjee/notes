package com.adawoodjee.notes.poc.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/** Quiet brand smile shown where an empty list would otherwise say so in words. */
@Composable
fun EmptySmileWatermark(bottomOffset: Dp = 120.dp, modifier: Modifier = Modifier, loading: Boolean = false) {
    val logoRes = if (NotesThemeTokens.colors.isDark) R.drawable.smile_dark else R.drawable.smile_light
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(start = 32.dp, end = 32.dp, bottom = bottomOffset),
    ) {
        Image(
            painter = painterResource(logoRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = 0.24f,
            modifier = Modifier
                .width(112.dp)
                .height(25.dp),
        )
        if (loading) LoadingSpinner(Modifier.offset(y = 42.dp))
    }
}

/** Avoid flashing a spinner on fast local reads. Keep the mark in place. */
@Composable
internal fun LoadingSpinner(modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = NotesThemeTokens.colors.mutedForeground) {
    val visible = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(350)
        visible.value = true
    }
    if (visible.value) {
        CircularProgressIndicator(modifier.size(18.dp), color = color, strokeWidth = 2.dp)
    }
}
