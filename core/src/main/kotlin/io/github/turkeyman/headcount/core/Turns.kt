// Stopping the turn an agent is in, as one view of the agent does it, the ways an agent is paused, and the forms that
// move work between people: an agent's work handed to another, and a worker started on something.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.Turn
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.TicketSummary
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Fold
import io.github.turkeyman.headcount.core.settings.Input
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One view's stopping of turns. It stops the turn that was shown when it was asked and no later one, and says no more
 * of a turn it stopped than that it has ended, since it may have ended by itself.
 */
class TurnStop(private val company: Company) {
    /** [note] is what to say of the last stop, if anything; [asked] is the key of the turn being stopped here, until it has ended. */
    data class State(val note: String? = null, val asked: String? = null)

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    // The turn the agent was last seen in, and whether the company has taken up the stop that was asked for. The turn
    // may end before the company answers or after, so each of the two looks at the other when it comes.
    private var latest: Turn? = null
    private var asked: Turn? = null
    private var taken = false

    /** Told the turn the agent is in now, whenever that changes. */
    fun seen(now: Turn?) { latest = now; settle() }

    /** Stops [turn]. A refusal, or an answer that never came, is said in [state]; after either it can be asked again. */
    suspend fun stop(turn: Turn) {
        asked = turn; taken = false
        kept.value = State(asked = turn.key)
        try {
            company.stop(turn)
            if (asked === turn) { taken = true; settle() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (asked !== turn) return
            asked = null
            kept.value = State(if (e is ServeUnavailable) "It is not known whether the turn was stopped." else "Not stopped: " + (e.message ?: "the company refused it."))
        }
    }

    /** Whether the turn the agent is in [now] is being stopped: nothing more is to be asked of it until it has ended. */
    fun waiting(now: Turn?): Boolean = now != null && (kept.value.asked == now.key || company.isStopping(now))

    // Once the stop was taken up and the agent is no longer in that turn, that is said, and it is said once.
    private fun settle() {
        val mine = asked ?: return
        if (!taken || mine.key == latest?.key) return
        asked = null
        kept.value = State(if (latest != null) "That turn has ended. It is in another now." else "That turn has ended. It carries on with your next message.")
    }
}

/** A way to pause an agent or let it carry on: what the button says, what is said if it is refused, and what it does. */
class PauseWay(val label: String, val failed: String, val run: suspend () -> Unit) {
    /** Does it. Gives what to say where it did not plainly happen: a refusal, or an answer that never came, after which it may have been done. */
    suspend fun attempt(): String? = try { run(); null }
        catch (e: CancellationException) { throw e }
        catch (e: ServeUnavailable) { "The answer was lost, so it is not known whether that was done. Look before you do it again." }
        catch (e: Exception) { failed + ": " + (e.message ?: "the company refused it.") }
}

/**
 * The ways [person] can be paused now. One the company holds back is not anyone's to resume, so it has none. Stopping
 * at once is offered only while a turn is still ending after a pause was asked for.
 */
fun pauseWays(company: Company, person: Person): List<PauseWay> {
    if (person.state == AgentState.Retired || person.state == AgentState.Human || person.held || person.handle == company.me.handle) return emptyList()
    val paused = person.state == AgentState.Paused
    return listOfNotNull(
        if (paused) PauseWay("Resume ${person.name}", "${person.name} was not resumed") { company.pause(person.handle, false) }
        else PauseWay("Pause ${person.name}", "${person.name} was not paused") { company.pause(person.handle, true) },
        PauseWay("Stop ${person.name} now", "${person.name} was not stopped") { company.pause(person.handle, true, now = true) }.takeIf { person.pausing })
}

/** Moving work between people. Each suspends until the company has taken it, and throws with the reason where it is refused. */
interface TeamWork {
    /** Every model on every account that offers it, the strongest first: the account, the model's id, and its name. */
    suspend fun models(): List<Triple<String, String, String>>

    /** Asks [handle] to hand all it has in hand to [to], who is at work. */
    suspend fun handOver(handle: String, to: String, note: String)

    /** Starts a worker of the pool [position]. Gives its handle, where the company said it. */
    suspend fun start(position: String, ticket: String?, brief: String, account: String?, model: String?, effort: String?): String?
}

/** How hard a model may be asked to think, the least first. */
internal val EFFORTS = listOf("minimal", "low", "medium", "high", "xhigh", "max")

/** Whether [person]'s work can be handed to another from here: only one from a pool who is at work. A standing role is given to another in the settings. */
fun handsOver(company: Company, person: Person): Boolean = person.live && person.pool != null && pauseWays(company, person).isNotEmpty()

/** The form that hands all [person] has in hand to another who is at work. Throws where nobody is there to take it. */
fun handOverForm(company: Company, person: Person): Field.Form {
    val others = company.snapshot.value.people.filter { it.kind == PersonKind.Agent && it.live && it.handle != person.handle && it.state != AgentState.Paused }.sortedBy { it.name.lowercase() }
    if (others.isEmpty()) throw IllegalStateException("Another agent has to be at work to take it in, and none is.")
    return Field.Form("Hand over the work of ${person.name}", listOf(
        Input.Choice("to", "To", others.map { it.handle to "${it.name} · ${it.role}" }, value = others.first().handle),
        Input.Text("note", "Note", "What the brief should cover, if anything in particular.", long = true, max = 2000)), "Hand over",
        "${person.name} writes a brief for the one you choose. Once that has arrived, their open tickets and review checks go along with it, and ${person.name} is retired. Until then they keep everything.") { values ->
        company.teamWork.handOver(person.handle, values["to"].orEmpty(), values["note"].orEmpty().trim())
        null
    }
}

/** Whether a worker can be started on a ticket: it is nobody's, and not finished. */
fun isFree(assignee: String?, status: String): Boolean = assignee.isNullOrEmpty() && status.replace('_', ' ') !in setOf("done", "cancelled", "signed off")

/**
 * The form that starts a worker on a ticket, on what is written, or on both. [pool] and [ticket] are chosen from the
 * start; the ticket need not be among those the company lists. [made] is called with the handle of who was started.
 */
suspend fun workerForm(company: Company, pool: String? = null, ticket: TicketSummary? = null, made: (String) -> Unit = {}): Field.Form {
    val now = company.snapshot.value
    if (now.pools.isEmpty()) throw IllegalStateException("This company has no pool to start a worker from.")
    val models = company.teamWork.models()
    val free = listOfNotNull(ticket) + now.tickets.filter { it.id != ticket?.id && isFree(it.assignee, it.status) }
    return Field.Form("Start a worker", listOf(
        Input.Choice("position", "As", now.pools.map { it.id to it.title }, value = pool ?: now.pools.first().id),
        Input.Choice("ticket", "Ticket", listOf("" to "None, only what is written below") + free.map { it.id to "${it.id} ${it.title}" }, value = ticket?.id.orEmpty(), help = "It is given to the worker."),
        Input.Text("brief", "What to do", "With a ticket, only what the ticket does not say.", long = true)), "Start",
        "A worker does one thing in a session of its own, and is gone when that is done.",
        folds = listOf(Fold("What it runs on", listOf(
            Input.Choice("model", "Model", listOf("" to "As its role has it") + models.mapIndexed { at, (account, _, name) -> at.toString() to "$name on $account" }),
            Input.Choice("effort", "Effort", listOf("" to "The usual") + EFFORTS.map { it to it }))))) { values ->
        val brief = values["brief"].orEmpty().trim()
        val on = values["ticket"].orEmpty()
        if (on.isEmpty() && brief.isEmpty()) throw IllegalArgumentException("Choose a ticket, or write what the worker is to do.")
        val chosen = values["model"]?.toIntOrNull()?.let(models::getOrNull)
        company.teamWork.start(values["position"].orEmpty(), on.ifEmpty { null }, brief, chosen?.first, chosen?.second, values["effort"].orEmpty().ifEmpty { null })?.let(made)
        null
    }
}
