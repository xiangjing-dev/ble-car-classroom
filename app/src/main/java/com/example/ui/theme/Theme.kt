package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun BleCarClassroomTheme(
    themeId: String = AppPalettes.DEFAULT_THEME_ID,
    content: @Composable () -> Unit
) {
    val palette = applyAppThemePalette(themeId)
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
    }

    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.ac,
            onPrimary = palette.onAc,
            primaryContainer = palette.acs,
            onPrimaryContainer = palette.tx,
            secondary = palette.ac,
            onSecondary = palette.onAc,
            secondaryContainer = palette.acs,
            onSecondaryContainer = palette.tx,
            tertiary = palette.ok,
            onTertiary = palette.onAc,
            background = palette.bg,
            onBackground = palette.tx,
            surface = palette.card,
            onSurface = palette.tx,
            surfaceVariant = palette.acs,
            onSurfaceVariant = palette.sub,
            error = palette.dg,
            onError = palette.onAc,
            outline = palette.ln,
            outlineVariant = palette.ln
        )
    } else {
        darkColorScheme(
            primary = palette.ac,
            onPrimary = palette.onAc,
            primaryContainer = palette.acs,
            onPrimaryContainer = palette.tx,
            secondary = palette.ac,
            onSecondary = palette.onAc,
            secondaryContainer = palette.acs,
            onSecondaryContainer = palette.tx,
            tertiary = palette.ok,
            onTertiary = palette.onAc,
            background = palette.bg,
            onBackground = palette.tx,
            surface = palette.card,
            onSurface = palette.tx,
            surfaceVariant = palette.acs,
            onSurfaceVariant = palette.sub,
            error = palette.dg,
            onError = palette.onAc,
            outline = palette.ln,
            outlineVariant = palette.ln
        )
    }

    CompositionLocalProvider(LocalAppColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildAppTypography(palette),
            shapes = AppShapes,
            content = content
        )
    }
}
