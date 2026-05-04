package com.rgunn.lunchcashflow.mvi

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface Store<S, I, E> {
    val state: StateFlow<S>
    val effects: Flow<E>

    fun dispatch(intent: I)

    /** Call when the store is no longer needed to cancel coroutines and free resources. */
    fun close()
}
