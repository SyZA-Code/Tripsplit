package com.example.tripsplit.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/**
 * Turns a screen's data Flow into one that never crashes the screen: an exception becomes an
 * error UI state, and [retry] re-subscribes to a fresh upstream (showing the loading state first).
 *
 * Without this, any exception in a Room Flow or in mapping (e.g. a corrupt row) would
 * propagate out of stateIn and crash the app.
 */
class RetryTrigger {
    private val attempts = MutableStateFlow(0)

    fun retry() = attempts.update { it + 1 }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> guard(loading: T, error: (Throwable) -> T, upstream: () -> Flow<T>): Flow<T> =
        attempts.flatMapLatest { attempt ->
            upstream()
                .onStart { if (attempt > 0) emit(loading) }
                .catch { emit(error(it)) }
        }
}
