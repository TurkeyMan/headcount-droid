// Adding an agent that has a job of its own: what the form asks of a company, and the form.
package io.github.turkeyman.headcount.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * A sign-in agents can run on, or a maker the company has no sign-in with yet, which has no [name]. [ready] is null
 * until its limits and models have been read; [says] tells what it is, or why it is not ready; [command] is what
 * signs it in on the computer the server runs on. [model] is the one a new job would be told to use.
 */
data class SignIn(val id: Long?, val name: String?, val maker: String, val title: String, val ready: Boolean?, val says: String, val command: String?, val model: String?) {
    /** What tells it from the others that are offered. */
    val key: String get() = name ?: "maker:$maker"
}

/** The sign-ins agents can run on, and the makers that none of the company's accounts is with. */
data class SignIns(val accounts: List<SignIn>, val makers: List<SignIn>)

/** A job there is already, as the person was shown it: which role it is, as the company numbers them. */
data class Job(val id: Long, val slug: String, val title: String)

/**
 * It is not known whether the agent, or its job, was made: the answer never came and what holds now could not be
 * read. Asking again could make a second, so the person is told to look first.
 */
class HireNotKnown(message: String) : Exception(message)

/** What a company does to add an agent with a job of its own. */
interface Hires {
    /** What an agent can run on, read afresh with the roles there are. */
    suspend fun read(): SignIns

    /** Reads a sign-in again, setting it up first where the company has none with its maker. Gives what [read] gives. */
    suspend fun check(one: SignIn): SignIns

    /** The titles of the jobs there are, other than the person's own, as last read. */
    fun jobs(): List<String>

    /** The job there is already that [job] would be, or null where it would be a new one. As last read. */
    fun joins(job: String): Job?

    /**
     * Adds the agent [name] with the job [job], and gives its handle. [joins] is the job there is already that the
     * person was shown, or null where they were shown that it would be new; it is refused where that is no longer how
     * it stands. [account] is what a new job runs on.
     *
     * A lost answer is not a refusal. What came of it is read: an agent that is there was added, and one that is not
     * was not. Where that cannot be read either, [HireNotKnown] is thrown.
     */
    suspend fun add(name: String, job: String, joins: Job?, account: SignIn?): String
}

/**
 * The form that adds an agent: what was typed, what it can run on, and how the asking went. [first] greets a person
 * whose company has no agent yet.
 *
 * A job there is already has its own choice of what it runs on, so none is asked for then, and that is said first.
 */
class HireForm(private val hiring: Hires, val first: Boolean = false) {
    /**
     * [offered] are the sign-ins to choose from and [chosen] the [SignIn.key] of the one chosen; [checking] holds
     * those being read again. [joins] is the job there is already that [job] would be. [reading] says how reading
     * what it can run on went, [refused] why the last thing asked was not done, and [lost] that it is not known
     * whether the agent was added: nothing more is added from this form then.
     */
    data class State(val name: String = "", val job: String = "", val jobs: List<String> = emptyList(), val offered: List<SignIn> = emptyList(), val chosen: String? = null,
        val checking: Set<String> = emptySet(), val joins: Job? = null, val busy: Boolean = false, val reading: String = "", val refused: String? = null, val lost: String? = null) {
        /** The sign-in that is chosen. */
        val now: SignIn? get() = offered.firstOrNull { it.key == chosen }
        /** What is said under the fields. */
        val said: String get() = joins?.let { "There is a job ${it.title} already. ${name.trim().ifEmpty { "The agent" }} joins it, and runs on what it runs on." } ?: reading
        /** The words of the button that adds. */
        val go: String get() = if (busy) "Adding…" else "Add ${name.trim().ifEmpty { "agent" }}"
        /** Whether it can be added as it stands. */
        val may: Boolean get() = !busy && lost == null && name.isNotBlank() && job.isNotBlank() && (joins != null || now?.ready == true)
        /** What is said of a chosen sign-in that is not ready: what to run, or that it has to be put right. */
        val help: String? get() = now?.takeIf { it.ready == false && it.key !in checking }?.let { one ->
            one.command?.let { "On the computer the server runs on, run $it and sign in. If it is not found, install ${PROGRAM[one.maker] ?: one.title} first." } ?: "It cannot be used until this is put right."
        }
    }

    private val kept = MutableStateFlow(State(job = if (first) "Assistant" else ""))
    val state: StateFlow<State> get() = kept
    // A company with no sign-in at all is offered each maker; one that has some has chosen its makers already.
    private var bare = false

    fun name(text: String) = kept.update { it.copy(name = text) }
    fun job(text: String) = kept.update { it.copy(job = text, joins = hiring.joins(text)) }

    private fun take(read: SignIns) = kept.update { was ->
        bare = bare || read.accounts.isEmpty()
        val offered = if (bare) (read.accounts + read.makers).sortedBy { it.maker } else read.accounts
        // A maker that was chosen and has been set up since is chosen as the account it became.
        var chosen = was.chosen
        if (chosen != null && chosen.startsWith("maker:") && offered.none { it.key == chosen }) chosen = read.accounts.firstOrNull { "maker:" + it.maker == chosen }?.name
        was.copy(offered = offered, chosen = chosen ?: read.accounts.firstOrNull { it.ready == true }?.name, jobs = hiring.jobs(), joins = hiring.joins(was.job))
    }

    /** Reads what the agent can run on. Gives those that were never read, to be read now with [check]. */
    suspend fun begin(): List<SignIn> {
        kept.update { it.copy(reading = "Reading what it can run on…") }
        return try {
            take(hiring.read())
            kept.update { it.copy(reading = "") }
            kept.value.offered.filter { it.name != null && it.ready == null }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            kept.update { it.copy(reading = "Could not read what it can run on: " + (e.message ?: "no answer")) }
            emptyList()
        }
    }

    /** Chooses [one]; one that was never read is to be read now with [check], and true is given then. */
    fun choose(one: SignIn): Boolean {
        if (kept.value.busy) return false
        kept.update { it.copy(chosen = one.key, refused = null) }
        return one.ready == null
    }

    /** Reads [one] again, setting it up first where the company has no sign-in with its maker. */
    suspend fun check(one: SignIn) {
        if (one.key in kept.value.checking) return
        kept.update { it.copy(checking = it.checking + one.key) }
        try { take(hiring.check(one)) } catch (e: CancellationException) { kept.update { it.copy(checking = it.checking - one.key) }; throw e }
        catch (e: Exception) { kept.update { it.copy(refused = e.message ?: "It could not be read.") } }
        kept.update { it.copy(checking = it.checking - one.key) }
    }

    /** Adds the agent as the form stands. Gives its handle once it is there, and null where it was not added or that is not known. */
    suspend fun add(): String? {
        val was = kept.value
        if (!was.may) return null
        kept.value = was.copy(busy = true, refused = null)
        return try {
            hiring.add(was.name, was.job, was.joins, was.now).also { kept.update { it.copy(busy = false) } }
        } catch (e: CancellationException) { kept.update { it.copy(busy = false) }; throw e } catch (e: HireNotKnown) {
            kept.update { it.copy(busy = false, lost = e.message) }
            null
        } catch (e: Exception) {
            // What it joins is looked at again: a job made for it by then is there to be joined now.
            kept.update { it.copy(busy = false, refused = e.message ?: "The company refused it.", joins = hiring.joins(it.job), jobs = hiring.jobs()) }
            null
        }
    }

    private companion object {
        /** What has to be installed to sign in to each maker. */
        val PROGRAM = mapOf("claude" to "Claude Code", "codex" to "Codex", "gemini" to "Antigravity")
    }
}
