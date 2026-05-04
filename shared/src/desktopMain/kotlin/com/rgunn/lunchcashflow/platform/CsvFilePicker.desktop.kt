package com.rgunn.lunchcashflow.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

actual suspend fun pickCsvFileText(): String? {
    return withContext(Dispatchers.IO) {
        val dialog = FileDialog(null as Frame?, "Select CSV", FileDialog.LOAD)
        dialog.isVisible = true
        val file = dialog.file ?: return@withContext null
        val dir = dialog.directory ?: ""
        val f = File(dir, file)
        if (!f.exists()) return@withContext null
        runCatching { f.readText() }.getOrNull()
    }
}
