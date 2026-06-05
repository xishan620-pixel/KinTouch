package com.oxinur.kintouch.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Facebook dark-mode ash backgrounds + KinTouch teal/sage accents.
// #18191A = page bg  |  #242526 = card/surface  |  #3A3B3C = input/variant
private val DarkColors = darkColorScheme(
    primary             = Color(0xFF51D8EC),   // bright teal (logo accent)
    onPrimary           = Color(0xFF003640),
    primaryContainer    = Color(0xFF004E5C),
    onPrimaryContainer  = Color(0xFF9DEEFF),
    secondary           = Color(0xFFA1D0B8),   // sage green (logo accent)
    onSecondary         = Color(0xFF023828),
    secondaryContainer  = Color(0xFF1E4E3C),
    onSecondaryContainer= Color(0xFFBCEDD3),
    tertiary            = Color(0xFFB2C8E4),
    onTertiary          = Color(0xFF1B324B),
    tertiaryContainer   = Color(0xFF334963),
    onTertiaryContainer = Color(0xFFD4E4FF),
    background          = Color(0xFF18191A),   // FB dark bg
    onBackground        = Color(0xFFE4E6EB),   // FB primary text
    surface             = Color(0xFF242526),   // FB card color
    onSurface           = Color(0xFFE4E6EB),
    surfaceVariant      = Color(0xFF3A3B3C),   // FB secondary bg
    onSurfaceVariant    = Color(0xFFB0B3B8),   // FB secondary text
    outline             = Color(0xFF6B6C6E),
    error               = Color(0xFFFFB4AB),
    onError             = Color(0xFF690005),
    errorContainer      = Color(0xFF93000A),
    onErrorContainer    = Color(0xFFFFDAD6),
)

@Composable
fun KinTouchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
