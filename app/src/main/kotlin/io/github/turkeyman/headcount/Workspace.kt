package io.github.turkeyman.headcount

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import io.github.turkeyman.headcount.core.HireForm
import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.Waiting
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.settings.Field
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The lists of the navigator. Changing between them never changes what is open. */
enum class Mode(val title: String, val icon: String) {
    Attention("Attention", "attention"), Team("Team", "team"), Chats("Chats", "chats"), Tickets("Tickets", "tickets"), Knowledge("Knowledge", "knowledge")
}

/**
 * What is open, and which of it shows.
 *
 * On a desk the web client lays open views side by side. A phone shows one at a time, so here the open views are
 * a short row of tabs (the dock) that is always one tap away: several conversations stay in hand, each with its
 * draft, and the navigator chooses what joins them. `showing` is null while the navigator itself is on screen.
 *
 * Back retraces: from a view to the one it was opened from, and at last to the navigator. It never closes a view.
 * Closing one leaves what was typed in it and not sent, as the web client does: it is there when the view is opened
 * again, until it is sent or emptied.
 */
class Workspace(open: List<Address> = emptyList(), showing: Address? = null, trail: List<Address?> = emptyList(), mode: Mode = Mode.Attention, private val unsent: Unsent = Unsent()) {
    var mode by mutableStateOf(mode)
    /** The open views, in the order they were opened. The order does not change as they are used, so a tab stays where it was. */
    var open by mutableStateOf(open); private set
    var showing by mutableStateOf(showing); private set
    /** What was showing before each step forward; null stands for the navigator. */
    private var trail by mutableStateOf(trail)
    /**
     * What has been typed and not sent, by what it was typed for, as [unsent] holds it: that keeps it on the device, so
     * that it is there again after the app was closed. It is read here and changed through [typed] and [send].
     */
    val drafts = mutableStateMapOf<String, String>().apply { putAll(unsent.drafts) }
    /** The warning that stands with unsent text that may have been sent as the app went, by what it was typed for. */
    val doubts = mutableStateMapOf<String, String>().apply { putAll(unsent.doubts) }
    /** The pictures waiting to be sent, by the chat they were chosen for; [unsent] keeps them as it keeps the text. */
    val pictures = mutableStateMapOf<String, List<Waiting>>().apply { putAll(unsent.pictures) }
    /** Shows what [unsent] now holds for [key]. */
    private fun shown(key: String) {
        unsent.drafts[key].let { if (it == null) drafts.remove(key) else drafts[key] = it }
        unsent.pictures[key].let { if (it == null) pictures.remove(key) else pictures[key] = it }
        unsent.doubts[key].let { if (it == null) doubts.remove(key) else doubts[key] = it }
    }

    /** [text] is what is now typed for [key]. */
    fun typed(key: String, text: String) { unsent.typed(key, text); shown(key) }

    /** [waiting] are the pictures that now wait for [key]. */
    fun pictured(key: String, waiting: List<Waiting>) { unsent.pictured(key, waiting); shown(key) }

    /** Keeps the data of [picture], to wait once [pictured] says for what. It is large: not for the main thread, as [picture] is not. */
    fun shelve(picture: Picture): Waiting = unsent.shelve(picture)

    /** The picture [of] stands for, or null where its data is gone. */
    fun picture(of: Waiting): Picture? = unsent.picture(of)

    /**
     * Sends what was typed for [key] by [act], as [Unsent.send] does: refused, [text] is typed again; with no word of
     * how it went, it comes back with the warning [says].
     */
    suspend fun <T> send(key: String, text: String, says: String, whole: Boolean = false, act: suspend () -> T): T =
        try { unsent.send(key, text, says, whole) { shown(key); act() } } finally { shown(key) }

    /**
     * Sends what was typed for [key] with every picture that waits for it, as [Unsent.post] does: [read] gives the data
     * of each, and [act] is given them all, or nothing is sent. The pictures wait again where the text comes back.
     */
    suspend fun <T> post(key: String, text: String, says: String, read: suspend (Waiting) -> Picture?, act: suspend (List<Picture>) -> T): T =
        try { unsent.post(key, text, says, { shown(key); read(it) }) { shown(key); act(it) } } finally { shown(key) }

    /** Which face of a view was last chosen, by address: an agent's chat, session or context. Kept while the app is open. */
    val faces = mutableStateMapOf<String, String>()
    /** The post a link named in a chat, by the chat's address, until the chat has marked it and brought it into sight. */
    val pointed = mutableStateMapOf<String, String>()

    /** The form that lies over everything until it is sent or given up. What is typed in it is not kept when the app is reclaimed. */
    var form by mutableStateOf<Field.Form?>(null); private set
    /** The form that adds an agent, while it is open. */
    var hiring by mutableStateOf<HireForm?>(null)
    /** What could not be begun: what was wanted and why not, until it is put away. */
    var refused by mutableStateOf<Pair<String, String>?>(null)
    /** Counts the forms that did what they do, so a view that shows what one changed reads it again. */
    var changes by mutableStateOf(0); private set

    /** Shows the form [make] gives. Where what it begins from cannot be read, [failing] says what was wanted and the reason follows it. */
    fun fill(scope: CoroutineScope, failing: String, make: suspend () -> Field.Form) {
        scope.launch {
            try { form = make() } catch (e: CancellationException) { throw e } catch (e: Exception) { refused = failing to (e.message ?: "The company did not answer.") }
        }
    }

    /** Puts the form away; [done] says that it did something. */
    fun formDone(done: Boolean) { form = null; if (done) changes++ }

    /** Opens what [named] names and shows it. A link to one post of a chat opens the chat and says which post is meant. */
    fun show(named: Address) {
        val address = named.whole
        // Naming a post asks for the chat itself, whichever face of the person was last read.
        named.post?.let { pointed[address.key] = it; faces.remove(address.key) }
        if (address == showing) return
        if (address !in open) open = open + address
        trail = (trail + showing).takeLast(MAX_TRAIL)
        showing = address
    }

    /** Opens [address] without leaving what is showing: the phone's "open beside". */
    fun openBehind(named: Address) { val address = named.whole; named.post?.let { pointed[address.key] = it }; if (address !in open) open = open + address }

    /** Shows the navigator, leaving everything open. */
    fun home() {
        if (showing == null) return
        trail = (trail + showing).takeLast(MAX_TRAIL)
        showing = null
    }

    /** Steps back. False when there is nowhere to go back to, so the system may leave the app. */
    fun back(): Boolean {
        // Views closed since are skipped.
        val at = trail.indexOfLast { it == null || it in open }
        if (at < 0) { if (showing == null) return false; showing = null; trail = emptyList(); return true }
        showing = trail[at]
        trail = trail.take(at)
        return true
    }

    fun close(address: Address) {
        open = open - address
        if (showing == address) { showing = null; back() }
    }

    fun closeAll() { open = emptyList(); showing = null; trail = emptyList() }

    companion object {
        private const val MAX_TRAIL = 32
        private const val NONE = ""

        /**
         * Saved across rotation and the system reclaiming the app: what was open comes back. What was typed is not saved
         * here: [unsent] keeps it, and outlives the app being closed too.
         */
        fun saver(unsent: Unsent): Saver<Workspace, Any> = listSaver(
            save = { w -> listOf(w.open.map { it.key }, w.showing?.key ?: NONE, w.trail.map { it?.key ?: NONE }, w.mode.name) },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val strings = saved as List<Any>
                Workspace((strings[0] as List<String>).map(::Address), (strings[1] as String).takeIf { it != NONE }?.let(::Address),
                    (strings[2] as List<String>).map { key -> key.takeIf { it != NONE }?.let(::Address) }, Mode.valueOf(strings[3] as String), unsent)
            },
        )
    }
}
