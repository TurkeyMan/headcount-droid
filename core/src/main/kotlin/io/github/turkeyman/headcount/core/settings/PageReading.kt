// What a page of settings shows while it is open: what was read of it, and whether that can be acted on.
package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.serve.ServeRefused
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Reads [page] and keeps what came of it. A reading that fails leaves what was read before in place, with why.
 *
 * Where it is not known whether something asked from the page was done, see [unknown], what the page shows may no
 * longer hold. Nothing on it is to be asked again until it has been read afresh: the page is [State.locked] from then
 * until a reading that began afterwards has succeeded. If that reading finds that what the page showed is no longer
 * there, the page is [State.gone].
 */
class PageReading(private val page: SettingsPage) {
    /**
     * [sections] are what was last read, null before the first reading; [failed] says why the last reading gave
     * nothing new. [reads] counts the readings that ended. [doubt] says what is known of something asked whose answer
     * was lost, until the page is read again after it was settled.
     */
    data class State(val sections: List<Section>? = null, val failed: String? = null, val reading: Boolean = false, val reads: Int = 0,
        val doubt: String? = null, val locked: Boolean = false, val gone: Boolean = false)

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    // Counts what was asked with its answer lost; a reading settles only what was asked before it began.
    private var asked = 0
    private var settled = 0

    /** Something asked from the page may or may not have been done. Call [read] next. */
    fun unknown() {
        asked++
        kept.value = kept.value.copy(doubt = READING, locked = true)
    }

    /** Reads the page. One reading at a time: a new one is begun by cancelling the one under way. */
    suspend fun read() {
        val began = asked
        kept.value = kept.value.copy(reading = true, doubt = if (kept.value.locked) READING else kept.value.doubt)
        val read = try { Result.success(page.load()) } catch (e: CancellationException) { kept.value = kept.value.copy(reading = false); throw e } catch (e: Exception) { Result.failure(e) }
        val now = kept.value
        // Asked again while this was being read: what it read may be from before, so it settles nothing.
        val open = began != asked
        val doubted = settled != asked
        kept.value = read.fold({ sections ->
            if (!open) settled = began
            now.copy(sections = sections, failed = null, reading = false, reads = now.reads + 1, locked = open, doubt = if (open) READING else if (doubted) READ else null)
        }, { e ->
            // What the page was about is not there any more: that is what came of what was asked.
            val gone = doubted && !open && e is ServeRefused && e.status == 404
            now.copy(failed = e.message ?: "Serve did not answer.", reading = false, reads = now.reads + 1, gone = gone, doubt = if (doubted) (if (open) READING else UNREAD) else now.doubt)
        })
    }

    companion object {
        private const val LOST = "The answer was lost, so it is not known whether this was done. "
        const val READING = LOST + "What holds now is being read; nothing here can be changed until it is."
        const val UNREAD = LOST + "What holds now could not be read, and nothing here can be changed until it is."
        const val READ = LOST + "What is shown here was read since: look before you do it again."
    }
}
