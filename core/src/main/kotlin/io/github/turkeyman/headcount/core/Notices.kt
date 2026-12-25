// What was sent to the reader: messages they were named in, changes to what is theirs or what they follow, and
// announcements. Looking at the list marks nothing as read; that is a thing to do by itself.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Fold
import io.github.turkeyman.headcount.core.settings.Input
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** As many notices as a company lists, and as far as it counts those not read. */
const val NOTICES = 60
const val MOST_UNREAD = 50

/**
 * The notices of the reader, as one view lists them. They are read again as time passes, whenever the company counts
 * another number as not read, and after they were marked as read. A reading that fails leaves the list in place.
 */
class NoticeList(private val company: Company) {
    /** [rows] is null until they were read. [failed] is why the latest reading failed; [refused] why marking them as read did not plainly happen. */
    data class State(val rows: List<Notice>? = null, val failed: String? = null, val refused: String? = null, val busy: Boolean = false)

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    // One reading at a time, so that what was asked for last is what stays.
    private val reading = Mutex()
    private var counted: Int? = null
    private var told = false

    /** Reads the list once. */
    suspend fun once() = reading.withLock {
        try { val rows = company.notices(); kept.update { it.copy(rows = rows, failed = null) } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { kept.update { it.copy(failed = e.message ?: "no answer") } }
    }

    /** Reads now and then every [every] ms, until it is cancelled. */
    suspend fun keep(every: Long): Nothing { while (true) { once(); delay(every) } }

    /** Told how many the company counts as not read. The count is read more often than the list: when it changes, there is something to list. */
    suspend fun counts(unread: Int?) {
        val changed = told && unread != counted
        told = true; counted = unread
        if (changed) once()
    }

    /** Marks every notice as read, then reads the list again whatever came of it, as an answer that was lost may have marked them. */
    suspend fun markRead() {
        if (kept.value.busy) return
        kept.update { it.copy(busy = true, refused = null) }
        try {
            val refused = try { company.readNotices(); null }
                catch (e: CancellationException) { throw e }
                catch (e: ServeUnavailable) { "The answer was lost, so it is not known whether they were marked as read." }
                catch (e: Exception) { e.message ?: "The company refused it." }
            kept.update { it.copy(refused = refused) }
            once()
        } finally { kept.update { it.copy(busy = false) } }
    }
}

/**
 * How many notices wait to be read, and that in words. More may wait than the list holds: the company counts all of
 * them, in [counted], as far as it counts. Null words where nothing was read yet.
 */
fun noticesWaiting(rows: List<Notice>?, counted: Int?): Pair<Int, String?> {
    val waiting = maxOf(rows.orEmpty().count { !it.read }, counted ?: 0)
    return waiting to if (rows == null) null else if (waiting == 0) "All read" else "${if (waiting < MOST_UNREAD) waiting.toString() else "$MOST_UNREAD or more"} not read"
}

/** The notices to list, all or only those not read; and what to say where there are none, or under them where there may be more. */
fun noticesListed(rows: List<Notice>, counted: Int?, unreadOnly: Boolean): Pair<List<Notice>, String?> {
    val unread = rows.filter { !it.read }
    val some = if (unreadOnly) unread else rows
    val older = noticesWaiting(rows, counted).first - unread.size
    return some to when {
        some.isNotEmpty() -> "The latest $NOTICES.".takeIf { rows.size >= NOTICES }
        !unreadOnly -> "Nothing was sent to you yet."
        older > 0 -> "You have read the latest ${rows.size}. Older ones are not read yet, and are not listed here."
        else -> "You have read them all."
    }
}

/** The form that tells many people one thing, without a chat and without an answer. */
fun announceForm(company: Company): Field.Form {
    val now = company.snapshot.value
    val tickets = now.tickets.filter { it.status !in setOf("done", "cancelled") }
    val people = now.people.filter { it.handle != company.me.handle }.sortedBy { it.name.lowercase() }
    return Field.Form("Announce", listOf(
        Input.Text("message", "What", long = true, max = 500),
        Input.Many("to", "To", now.roles.map { "@[${it.id}]" to "Everyone who is ${it.title}" } + people.map { "@${it.handle}" to "${it.name} (@${it.handle})" }),
        Input.Choice("delivery", "Agents see it", listOf("next_turn" to "at their next turn", "wake_related_idle" to "at once if it is about the ticket they are on; others at their next turn",
            "wake_all_idle" to "at once, which wakes those who are idle"), value = "next_turn", help = "One that is working sees it at its next turn. None is started for it.")),
        "Send it", "Something short that others should know now. It goes to each of them as a notice, and nobody is asked to answer. What must be found again later belongs in an article.",
        folds = listOf(Fold("About a ticket", listOf(
            Input.Choice("ticket", "Ticket", listOf("" to "None") + tickets.map { it.id to "${it.id} ${it.title}" }),
            Input.Choice("followers", "Its followers", listOf("" to "are not told", "yes" to "are told as well")))))) { values ->
        val message = values["message"].orEmpty().trim().ifEmpty { throw IllegalArgumentException("Say what is to be announced.") }
        val ticket = values["ticket"].orEmpty()
        val followers = values["followers"] == "yes"
        if (followers && ticket.isEmpty()) throw IllegalArgumentException("Choose the ticket whose followers are to be told.")
        val to = values["to"].orEmpty().split(',').filter { it.isNotEmpty() } + listOfNotNull("#$ticket".takeIf { followers })
        if (to.isEmpty()) throw IllegalArgumentException("Choose who is to be told.")
        company.announce(message, to, values["delivery"].orEmpty().ifEmpty { "next_turn" }, ticket.ifEmpty { null })
        null
    }
}
