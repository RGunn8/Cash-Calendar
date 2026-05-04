package com.rgunn.lunchcashflow.model

import kotlinx.datetime.Clock
import kotlin.random.Random

object Ids {
    fun newId(prefix: String): String {
        val t = Clock.System.now().toEpochMilliseconds()
        val r = Random.nextLong().toString(16).replace("-", "")
        return "${prefix}_${t}_$r"
    }
}
