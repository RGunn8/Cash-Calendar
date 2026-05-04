package com.rgunn.lunchcashflow.di

import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module

private var koinApp: KoinApplication? = null

/**
 * Starts Koin if it is not already started.
 *
 * This app uses Compose entrypoints where code can run multiple times; this helper makes startup idempotent.
 */
fun initKoinOnce(vararg modules: Module) {
    if (koinApp != null) return

    koinApp = startKoin {
        modules(modules.toList())
    }
}

fun appKoin(): Koin {
    return requireNotNull(koinApp) {
        "Koin has not been started yet. Call initKoinOnce(...) from the platform entrypoint before rendering App()."
    }.koin
}
