// One filling-in of a form: sending what was written, and what is known of how that went.
package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Sends what a form does and keeps how it went: [busy] while the company has not answered, [refused] with its reason,
 * and [unknown] with the name of what was tried where the answer was lost.
 *
 * A lost answer leaves the change perhaps made. From then on nothing is sent but by [again], which sends exactly what
 * was sent before, whatever has been written in the form since.
 */
class Filling(private val form: Field.Form) {
    data class State(val busy: Boolean = false, val refused: String? = null, val unknown: String? = null)

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    private var last: (suspend () -> Unit)? = null

    /** Does what the form does with [values] as they stand now. True once it is done. */
    suspend fun save(values: Map<String, String>): Boolean {
        val sent = values.toMap()
        return attempt(form.submit, fresh = true) { form.run(sent) }
    }

    /** Does the other thing the form offers. True once it is done. */
    suspend fun other(): Boolean = form.other?.let { attempt(it.label, fresh = true, it.run) } ?: false

    /** Does again what may have been done. True once it is done. */
    suspend fun again(): Boolean {
        val what = last ?: return false
        return attempt(kept.value.unknown ?: return false, fresh = false, what)
    }

    private suspend fun attempt(name: String, fresh: Boolean, what: suspend () -> Unit): Boolean {
        val now = kept.value
        if (now.busy || fresh && now.unknown != null) return false
        kept.value = State(busy = true)
        last = null
        try {
            what()
            kept.value = State()
            return true
        } catch (e: CancellationException) {
            kept.value = State()
            throw e
        } catch (e: ServeUnavailable) {
            last = what
            kept.value = State(unknown = name)
        } catch (e: Exception) {
            kept.value = State(refused = e.message ?: "The company refused it.")
        }
        return false
    }
}
