// One change asked of the company from a page of settings, and what is known of how it went.
package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import kotlinx.coroutines.CancellationException

/** How a change went. */
sealed interface Went {
    /** It was made. */
    data object Done : Went

    /** It was not made, and [why] says so in words for the person. */
    data class Refused(val why: String) : Went

    /**
     * Nothing tells whether it was made: the answer never came, or the server failed while it was at it. [says] is
     * that in words for the person. What is shown is to be read again before anything is asked a second time, so
     * that what is then offered is what holds now; see [PageReading.unknown].
     */
    data class Unknown(val says: String) : Went
}

/** What is said where it is not known whether a change was made. */
const val NOT_KNOWN = "The answer was lost, so it is not known whether this was done."

/** Does [what] and says how it went. Being cancelled is not an answer, and is thrown on. */
suspend fun attempt(what: suspend () -> Unit): Went = try {
    what()
    Went.Done
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    if (e is ServeUnavailable || (e is ServeRefused && !Unsent.refused(e))) Went.Unknown(NOT_KNOWN) else Went.Refused(e.message ?: "The company refused it.")
}
