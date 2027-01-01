// Adding a company to the server, for an administrator of a server that can take another one in.
package io.github.turkeyman.headcount.core.serve

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * It is not known whether the company was made. [companies] are those the person may open now, and [found] those of
 * them that have the name asked for and were not there before. One may be of this request or of another, as from
 * another device, so it is for the person to say.
 */
class CompanyNotKnown(val companies: List<CompanyEntry>, val found: List<CompanyEntry>, val before: List<CompanyEntry>) : Exception("The answer was lost.")

/** The companies could not be read, so the server was not asked to make one: nothing could have been told of a lost answer afterwards. */
class CompanyNotAsked : Exception("The server does not answer. Nothing was added.")

/**
 * The companies of one Serve: [list] reads those this person may open, and [ask] asks the server itself with a POST
 * of a body at a path, as [ServeClient.ask] does. A reading is waited for no longer than [readMs], and the making of
 * a company no longer than [makeMs].
 */
class ServerCompanies(private val list: suspend () -> List<CompanyEntry>, private val ask: suspend (String, JsonObject) -> JsonElement,
    private val readMs: Long = 15_000, private val makeMs: Long = 60_000) {
    /** Those the person may open now, which may be none; null where that could not be read in time. */
    private suspend fun now(): List<CompanyEntry>? = try { withTimeout(readMs) { list() } } catch (e: TimeoutCancellationException) { null } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /**
     * Whether this person is an administrator of this server: true where they may add a company to it as well, false
     * where they may not, and null for one who is not, or where that could not be asked. An older server does not say
     * that it takes a company, and cannot.
     */
    suspend fun administers(): Boolean? = try { withTimeout(readMs) { ((ask("/api/serve/admin", JsonObject(emptyMap())) as? JsonObject)?.get("adds_companies") as? JsonPrimitive)?.let { !it.isString && it.content == "true" } == true } }
        catch (e: TimeoutCancellationException) { null } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** Whether this person may add a company to this server. */
    suspend fun mayAdd(): Boolean = administers() == true

    /**
     * Adds a company called [name], with this person as [handle] in it. Gives all they may open now, and the id of
     * the new one. Without an answer that can be used it is not known whether it was made, and asking again would
     * make a second: [CompanyNotKnown] is thrown then. Only what the server itself refuses is thrown as it says it:
     * an answer that cannot be read, or that names no company, leaves it as open as no answer does. Where the
     * companies cannot be read first, nothing is asked, and [CompanyNotAsked] is thrown.
     *
     * [since] is what was there before an earlier asking of the same whose answer was lost: what is found afterwards
     * is told against that, so that a company the earlier asking made is still found.
     */
    suspend fun add(name: String, handle: String, since: List<CompanyEntry>? = null): Pair<List<CompanyEntry>, String> {
        // A list that could not be read would tell nothing later of what was made. One with none in it does: the person has no company yet.
        val read = now() ?: throw CompanyNotAsked()
        val before = since ?: read
        val id = try {
            withTimeout(makeMs) { ((ask("/api/serve/admin/companies", buildJsonObject { put("name", name); put("handle", handle) }) as? JsonObject)?.get("id") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } }
        } catch (e: TimeoutCancellationException) { null } catch (e: CancellationException) { throw e } catch (e: ServeRefused) { if (e.status in UNHEARD) null else throw e } catch (_: Exception) { null }
        val after = now() ?: read
        if (id != null) return (if (after.any { it.id == id }) after else read + CompanyEntry(id, name)) to id
        throw CompanyNotKnown(after, after.filter { one -> one.name == name && before.none { it.id == one.id } }, before)
    }

    private companion object {
        /** What stands between the phone and the server answers with these when the server itself said nothing. */
        val UNHEARD = setOf(502, 503, 504)
    }
}

/**
 * The form that adds a company: what is known of how the asking went. [handle] is what the person is called in the
 * company that is open, offered as what to be called in the new one. For one who has no company yet, [first], it is
 * what they sign in with.
 *
 * Once the answer was lost nothing is asked again but by [again], which asks exactly what was asked before, and what
 * was found meanwhile is offered to be opened in its place.
 */
class NewCompany(private val companies: ServerCompanies, val handle: String, val first: Boolean = false) {
    /** What is said under the field for the handle. */
    val handleHelp: String get() = if (first || handle.isEmpty()) "What its agents call you." else "What its agents call you, as @$handle here."

    /** A company made, or found after a lost answer: all the person may open, and the one to open. */
    data class Made(val companies: List<CompanyEntry>, val open: CompanyEntry)

    /**
     * [refused] says why nothing was added by what was asked last. [lost] says what to make of an answer that never
     * came, and [found] is what can be opened in place of asking again, each with the words for its button. Both
     * stay until the company is opened or asking again makes one: asking again and failing settles nothing of the
     * first asking, so [refused] can stand beside them.
     */
    data class State(val busy: Boolean = false, val refused: String? = null, val lost: String? = null, val found: List<Pair<String, Made>> = emptyList())

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    private var last: Pair<String, String>? = null
    // What was there before the first asking whose answer was lost, and what was said of it.
    private var before: List<CompanyEntry>? = null
    private var open = State()

    /** Adds the company as the form is filled in. Gives it once it is made, and null where it was not or that is not known. */
    suspend fun add(name: String, handle: String): Made? {
        if (kept.value.busy || kept.value.lost != null) return null
        val called = name.trim()
        val me = handle.trim().removePrefix("@")
        if (called.isEmpty() || me.isEmpty()) { kept.value = State(refused = if (called.isEmpty()) "Give the company a name." else "Say what you are to be called in it."); return null }
        return attempt(called, me)
    }

    /** Asks again what may have been done already. */
    suspend fun again(): Made? {
        val (name, me) = last ?: return null
        if (kept.value.busy || kept.value.lost == null) return null
        return attempt(name, me)
    }

    /**
     * Opens [found], one of those found after a lost answer, in place of asking again. Not while it is being asked
     * again: that asking may make a company, and leaving then would lose what comes of it.
     */
    fun choose(found: Made): Made? = found.takeIf { !kept.value.busy && kept.value.found.any { it.second == found } }

    private suspend fun attempt(name: String, me: String): Made? {
        kept.value = open.copy(busy = true)
        try {
            val (all, id) = companies.add(name, me, before)
            last = null; before = null; open = State()
            kept.value = State()
            return Made(all, all.first { it.id == id })
        } catch (e: CancellationException) {
            // Given up while it was being asked: the asking may have arrived, so what was open stays open.
            kept.value = open
            throw e
        } catch (e: CompanyNotKnown) {
            last = name to me
            before = e.before
            val several = e.found.size > 1
            open = State(
                lost = "The answer was lost, so this may have been done. " + when { several -> "There are ${e.found.size} new companies of that name now."; e.found.size == 1 -> "There is a new company of that name now."; else -> "Look before you do it again." },
                found = e.found.map { one -> (if (several) "Open ${one.name} (${one.id})" else "Open ${one.name}") to Made(e.companies, one) })
            kept.value = open
        } catch (e: Exception) {
            // Refused, or not asked at all. That says nothing of an earlier asking whose answer was lost: what was said of it stays.
            kept.value = open.copy(refused = e.message ?: "The server refused it.")
        }
        return null
    }

    companion object {
        const val TITLE = "New company"
        const val ABOUT = "It has its own people, agents, tickets and knowledge, apart from the companies already here. You are the first person in it."
        const val GO = "Add and open"
        /** The heading for someone signed in who works in no company of the server. */
        const val NONE = "No company yet"
        /**
         * What they are told, signed in to [server]: [mayAdd] is whether they may add a company to it themselves, and
         * [admin] whether they are an administrator of it, who can give themselves one that is there.
         */
        fun none(server: String, mayAdd: Boolean, admin: Boolean = mayAdd): String =
            if (mayAdd) "You are signed in to $server, but work in none of its companies. Add one of your own, or give yourself access to one that is there."
            else if (admin) "You are signed in to $server, but work in none of its companies. As an administrator of the server, you can give yourself access to one."
            else "You are signed in to $server, but have not been given a company there. Ask an administrator of the server for one."
        /** The most letters taken for the name and for the handle. */
        const val NAME_MOST = 200
        const val HANDLE_MOST = 64
    }
}
