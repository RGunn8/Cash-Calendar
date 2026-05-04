package com.rgunn.lunchcashflow.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Design tokens (v1)
 *
 * Keep these small and stable. Prefer adding new tokens over changing existing meanings.
 */

@Immutable
data class Spacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
)

@Immutable
data class Radii(
    val sm: Dp = 6.dp,
    val md: Dp = 10.dp,
    val lg: Dp = 14.dp,
)

@Immutable
data class Elevations(
    val flat: Dp = 0.dp,
    val sm: Dp = 1.dp,
    val md: Dp = 2.dp,
    val lg: Dp = 4.dp,
)

@Immutable
data class Sizes(
    val icon: Dp = 20.dp,
    val touchTarget: Dp = 48.dp,
    val markerDot: Dp = 6.dp,
)

val LocalSpacing = compositionLocalOf { Spacing() }
val LocalRadii = compositionLocalOf { Radii() }
val LocalElevations = compositionLocalOf { Elevations() }
val LocalSizes = compositionLocalOf { Sizes() }
