package com.streamcast.iptv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B0F17)
val SurfaceDark = Color(0xFF131A27)
val SurfaceElevated = Color(0xFF1C2638)
val AccentBlue = Color(0xFF38BDF8)
val StarGold = Color(0xFFFBBF24)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val DangerRed = Color(0xFFF87171)
val SuccessGreen = Color(0xFF34D399)
val BadgePurple = Color(0xFFA78BFA)

private val StreamCastColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color(0xFF042333),
    secondary = StarGold,
    onSecondary = Color(0xFF291C00),
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = DangerRed
)

@Composable
fun StreamCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StreamCastColorScheme,
        content = content
    )
}
