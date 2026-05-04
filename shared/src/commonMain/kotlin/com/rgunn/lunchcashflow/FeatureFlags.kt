package com.rgunn.lunchcashflow

/**
 * Feature flags for staging incremental work.
 *
 * Keep these as compile-time constants (no persistence) so unfinished features can be hidden.
 */
object FeatureFlags {
    /** Lunch Money integration UI is v2. Keep plumbing/code but hide from UI for v1. */
    const val LUNCH_MONEY_UI_ENABLED: Boolean = false
}
