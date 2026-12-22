package app.p3dr0.scrcpyclient.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF9185FF), // Lighter, more vibrant purple
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF4C4494),
    onPrimaryContainer = Color(0xFFE2DDFF),
    secondary = Color(0xFF00F5D4), // Extremely vibrant mint/teal
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF005047),
    onSecondaryContainer = Color(0xFF8FFFEF),
    tertiary = Color(0xFFFF7096), // Vibrant pink accent
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF700030),
    onTertiaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF0B0B0F), // Near-black for deep contrast
    onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF14141A), // Dark surface
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF22222C),
    onSurfaceVariant = Color(0xFFC7C5D0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF6555E5), // Vivid purple
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2DDFF),
    onPrimaryContainer = Color(0xFF1C0062),
    secondary = Color(0xFF006A60), // Teal accent
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF70FFF0),
    onSecondaryContainer = Color(0xFF00201C),
    background = Color(0xFFFDFBFF), // Clean light
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFFDFBFF),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE4E1EC),
    onSurfaceVariant = Color(0xFF46464F),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

/**
 * Scrcpy client theme with Material 3 design.
 * Supports dynamic colors on Android 12+ and dark mode.
 */
@Composable
fun ScrcpyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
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
    
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()
            
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MaterialTheme.typography.copy(
            displaySmall = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
            headlineMedium = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            titleMedium = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )
    ) {
        Surface(color = colorScheme.background) {
            content()
        }
    }
}

/**
 * A clickable modifier that adds a subtle tactile scale effect (0.98f) 
 * on press.
 */
fun Modifier.premiumClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "clickScale"
    )

    this
        .scale(scale)
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = onClick
        )
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Press) isPressed = true
                    if (event.type == PointerEventType.Release || event.type == PointerEventType.Exit) isPressed = false
                }
            }
        }
}

