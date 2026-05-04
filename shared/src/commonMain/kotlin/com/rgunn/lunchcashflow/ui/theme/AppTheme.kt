package com.rgunn.lunchcashflow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val MoneyGreen = Color(0xFF2E7D32)
private val MoneyGreenDark = Color(0xFF1B5E20)

@Composable
fun LunchCashFlowTheme(
    content: @Composable () -> Unit,
) {
    val dark = isSystemInDarkTheme()

    // Material2 colors (Compose MPP). Keep these stable.
    val colors = if (dark) {
        darkColors(
            primary = MoneyGreen,
            primaryVariant = MoneyGreenDark,
            secondary = MoneyGreen,
        )
    } else {
        lightColors(
            primary = MoneyGreen,
            primaryVariant = MoneyGreenDark,
            secondary = MoneyGreen,
        )
    }

    CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalRadii provides Radii(),
        LocalElevations provides Elevations(),
        LocalSizes provides Sizes(),
    ) {
        MaterialTheme(
            colors = colors,
            content = content,
        )
    }
}

/** Convenience accessors (optional use). */
object LcfTokens {
    val spacing: Spacing
        @Composable get() = LocalSpacing.current
    val radii: Radii
        @Composable get() = LocalRadii.current
    val elevations: Elevations
        @Composable get() = LocalElevations.current
    val sizes: Sizes
        @Composable get() = LocalSizes.current
}
