package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.serve.ServeRefused
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One view's asking of an agent its provider stopped to go on from where it was. It is asked once at a time. A
 * refusal is said and can be asked again. Where no answer came it is not known whether the agent went on, so it is
 * not asked again from here: the stop goes by itself if it did.
 */
class GoesOn(private val company: Company, private val handle: String) {
    /** [says] is what came of the last ask, if anything. After an ask whose outcome is [unknown] no more is asked. */
    data class State(val busy: Boolean = false, val says: String = "", val unknown: Boolean = false) {
        val may: Boolean get() = !busy && !unknown
    }

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept

    suspend fun go() {
        if (!kept.value.may) return
        kept.value = State(busy = true)
        kept.value = try {
            State(says = company.goOn(handle).ifBlank { "Asked to go on." })
        } catch (e: CancellationException) {
            kept.value = State(says = UNKNOWN, unknown = true)
            throw e
        } catch (e: Exception) {
            if (e is ServeRefused && e.status < 500 || e is IllegalStateException) State(says = "Could not go on: " + (e.message ?: "the company refused it."))
            else State(says = UNKNOWN, unknown = true)
        }
    }

    private companion object { const val UNKNOWN = "It is not known whether it went on." }
}
