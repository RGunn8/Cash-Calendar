package com.rgunn.lunchcashflow.mvi

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

abstract class BaseStore<S, I, E>(
    initialState: S,
) : Store<S, I, E> {

    protected val scope: CoroutineScope = MainScope()

    private val _state = MutableStateFlow(initialState)
    override val state: StateFlow<S> = _state

    private val effectsChannel = Channel<E>(capacity = Channel.BUFFERED)
    override val effects: Flow<E> = effectsChannel.receiveAsFlow()

    override fun dispatch(intent: I) {
        scope.launch {
            handleIntent(intent)
        }
    }

    protected abstract suspend fun handleIntent(intent: I)

    protected fun reduce(reducer: (S) -> S) {
        _state.value = reducer(_state.value)
    }

    protected suspend fun emitEffect(effect: E) {
        effectsChannel.send(effect)
    }

    override fun close() {
        scope.cancel()
        effectsChannel.close()
    }
}
