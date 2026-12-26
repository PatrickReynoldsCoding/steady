package com.patrickreynolds.steady.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

/** The phone app's dark-theme state colours, so both apps mean the same thing by green and red. */
private val Ok = Color(0xFF6CC48F)
private val Warn = Color(0xFFE3B558)
private val Stop = Color(0xFFEA8585)
private val Muted = Color(0xFF9BA8B4)

/** True in the black-and-white look: meaning comes from words and boxes, never colour. */
val LocalPlain = staticCompositionLocalOf { false }

@Composable
fun WatchTheme(plain: Boolean, content: @Composable () -> Unit) {
    val colors = if (plain) {
        Colors(
            primary = Color.White, onPrimary = Color.Black,
            secondary = Color.White, onSecondary = Color.Black,
            surface = Color.Black, onSurface = Color.White, onSurfaceVariant = Color.White,
            background = Color.Black, onBackground = Color.White,
        )
    } else {
        Colors(primary = Color(0xFF8FB6DE), onPrimary = Color(0xFF0E2033))
    }
    CompositionLocalProvider(LocalPlain provides plain) {
        MaterialTheme(colors = colors, content = content)
    }
}

fun HrState.word(note: String?): String = when (this) {
    HrState.NO_READING -> note ?: "No reading"
    HrState.BELOW -> "Fine"
    HrState.HIGH -> "High"
    HrState.OVER -> "Rest"
}

@Composable
fun mutedColor(): Color = if (LocalPlain.current) Color.White else Muted

/**
 * The state word. Colour says it at a glance; the box says it without colour too:
 * no box = fine, outline = high, filled = rest.
 */
@Composable
fun StateWord(state: HrState, note: String?) {
    val plain = LocalPlain.current
    val colour = when {
        plain -> Color.White
        state == HrState.BELOW -> Ok
        state == HrState.HIGH -> Warn
        state == HrState.OVER -> Stop
        else -> Muted
    }
    val shape = RoundedCornerShape(12.dp)
    val box = when (state) {
        HrState.HIGH -> Modifier.border(3.dp, colour, shape)
        HrState.OVER -> Modifier.background(colour, shape)
        else -> Modifier
    }
    val long = state == HrState.NO_READING
    Text(
        text = state.word(note),
        modifier = box.padding(horizontal = 14.dp, vertical = 2.dp),
        color = if (state == HrState.OVER) Color.Black else colour,
        fontSize = if (long) 18.sp else 28.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
    )
}
