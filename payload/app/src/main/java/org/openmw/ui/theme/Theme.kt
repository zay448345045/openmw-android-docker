package org.openmw.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    background = Color(0xFF1E1E1E),
    primary = Color(0xFF1E1E1E),
    secondary = Color(202, 165, 96),
    tertiary = Color(202, 165, 96),
    surface = Color(0xFF1E1E1E), // Example dark surface color
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White,
    primaryContainer = Color(0xFFCAA560).copy(alpha = 0.8f), // Tonal button color
    onPrimaryContainer = Color.Black,  // Text on tonal buttons
)

private val LightColorScheme = lightColorScheme(
    background = Color(0xFF1E1E1E),
    primary = Color(202, 165, 96),
    secondary = Color(202, 165, 96),
    tertiary = Color(202, 165, 96),
    surface = Color(0xFF1E1E1E), // Example dark surface color
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White,
    primaryContainer = Color(0xFFCAA560).copy(alpha = 0.8f), // Tonal button color
    onPrimaryContainer = Color.Black,  // Text on tonal buttons
)

@Composable
fun OpenMWTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      content = content
    )
}