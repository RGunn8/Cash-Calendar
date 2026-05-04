package com.rgunn.lunchcashflow.platform

/**
 * Best-effort CSV file picker.
 *
 * Returns the file contents as text, or null if cancelled/unsupported.
 */
expect suspend fun pickCsvFileText(): String?
