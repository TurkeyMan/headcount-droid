// Something a view reads again and again for as long as it is shown.
package io.github.turkeyman.headcount.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What [read] gave last, kept while it is read again. A reading that fails leaves what was read before in place and
 * says why it is no longer up to date; the next that succeeds takes that away.
 */
class Reread<T : Any>(private val read: suspend () -> T) {
    /** [value] is null until a reading has succeeded. [failed] is why the latest did not, in the company's words. */
    data class State<T>(val value: T? = null, val failed: String? = null)

    private val kept = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> get() = kept

    /** Reads once. */
    suspend fun once() {
        kept.value = try { State(read()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { State(kept.value.value, e.message ?: "no answer") }
    }

    /** Reads now and then every [every] ms, until it is cancelled. */
    suspend fun keep(every: Long): Nothing { while (true) { once(); delay(every) } }
}
