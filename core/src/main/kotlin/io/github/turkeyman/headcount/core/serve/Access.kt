// Access between this company and others, for whoever manages it. One company asks, a manager of the other grants or
// refuses, and either ends it: the same steps whether the two are on one server or on two. Between two servers each
// side also has to know the other for who it is. Here that is done by hand: the request goes as a text, and each
// manager tells the other the code their page shows.
//
// Nothing is sent before the person has seen what is asked and of whom, and a grant or a check names exactly what was
// shown: if that changed meanwhile, the server refuses and the page shows the request anew. A code is a secret while
// it lasts and is never kept on the phone. What Serve refuses is said in its words.
//
// Whoever manages both of two companies of one server is shown all of it once and says yes once for both. Before the
// yes both companies are only read. After it every step has to come out as was shown, and the first that does not
// ends it: what was done by then is a request like any other, for a manager to decide about. Nothing is tried twice.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.RowAction
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The states of a request that is not over. */
private val OPEN = setOf("asked", "pending", "granted", "active")
/** The states of one that is over for good. */
private val OVER = setOf("refused", "withdrawn", "lapsed", "ended")
private val CHAT = listOf("chat")
/** How soon the page is read again: while something is under way, and otherwise. */
private const val FAST_MS = 3_000L
private const val SLOW_MS = 15_000L
/** How long the companies the person can open are good for, and how long what is over is still listed. */
private const val KNOWN_MS = 60_000L
private const val SHOWN_OVER_MS = 30L * 24 * 3600_000
private const val CHANGED = "The request is no longer what you were shown. It is shown anew below: look at it again."
private const val ANEW = "Something is no longer as you were shown, and nothing was sent. It is shown anew below: look at it again."
private const val GONE = "By what the server says now, you can no longer give access for both companies at once. Nothing was sent. Begin again to see what can be done."
private const val WENT_ON = "It went no further. A request that was made by then is one like any other: what stands is shown below, for you to decide about."
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("d MMM")

private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.yes(key: String): Boolean = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
private fun moment(iso: String?): Instant? = try { Instant.parse(iso) } catch (_: Exception) { null }
private fun messages(count: Int) = "$count ${if (count == 1) "message" else "messages"}"

/**
 * The page "Other companies" of a server that keeps access between companies. [read] reads what the server says at a
 * path under the company, "access" or "access/" and a request, and [ask] asks it with a POST of a body at such a path,
 * as "access/ask"; both throw as [ServeClient] does. [ownId] is the name the open company has on its server, and [here]
 * what that server goes by, for a person. [others] gives the companies of this server the person can open. [beside]
 * gives another of them as its own managers are answered, under the same sign-in; without it nobody gives access for
 * two companies at once. [clock] and [zone] say when and where "now" is.
 */
class Access(private val read: suspend (String) -> JsonElement, private val ask: suspend (String, JsonObject) -> JsonElement, private val ownId: String? = null,
    private val here: String = "this server", private val others: suspend () -> List<CompanyEntry> = { emptyList() }, private val beside: ((CompanyEntry) -> Side)? = null,
    private val clock: () -> Long = System::currentTimeMillis, private val zone: ZoneId = ZoneId.systemDefault()) {
    /** A company as its own managers are answered: [read] and [ask] are for it what those of the page are for the open one. */
    class Side(val read: suspend (String) -> JsonElement, val ask: suspend (String, JsonObject) -> JsonElement)

    /** The other company, as a server names it: its two IDs, the short name and title it goes by there, and where other servers reach its server. */
    private data class Peer(val server: String?, val company: String?, val id: String, val title: String, val address: String?)
    private data class One(val request: String, val received: Boolean, val state: String, val name: String, val local: Boolean, val peer: Peer, val checked: Boolean,
        val ours: List<String>, val theirs: List<String>, val missing: List<String>, val terms: String, val code: String?, val codeUntil: String?, val crossed: Boolean,
        val waiting: Int, val trouble: String?, val deadline: String?, val endedAt: String?, val grantedBy: String?, val endedBy: String?) {
        val live get() = state in OPEN
        val far get() = !local
        fun misses(what: String) = what in missing
        /** What ending it is called as it stands: a request in use is ended, one received is refused, one made is withdrawn. */
        val ending get() = if (state == "active") "End" else if (received) "Refuse" else "Withdraw"
    }
    /** How much this company's people have written to another. Only one that is [certain] can be tied to a company. */
    private data class Written(val name: String, val server: String?, val company: String?, val paired: Boolean, val chats: Int, val waiting: Int, val since: String?, val certain: Boolean)
    private data class Said(val server: String, val company: String, val address: String?, val access: List<One>, val chats: List<Written>)
    /** What the person is in the middle of: asking a company, chosen from those they can open or named by its IDs; or handing a request over as text. */
    private sealed interface Step
    private class Asking(val to: CompanyEntry?, val company: String, val server: String, val name: String) : Step
    private class AsText(val request: String, val text: String) : Step
    /**
     * What the server says of two of its companies before anything is asked, each to its own managers: the server, the
     * two companies by their lasting IDs, and how much written in each waits for the other.
     */
    private data class Shown(val server: String, val us: String, val them: String, val here: Int, val there: Int)
    /** Giving a company and this one access to each other with one yes, by who manages both; [shown] is what they are asked about. */
    private class Giving(val to: CompanyEntry, val name: String, val side: Side, val shown: Shown) : Step
    private class Differs(why: String) : Exception(why)

    /** What the server last told. */
    private var said: Said? = null
    /** The companies of this server the person can open, and when that was asked. */
    private var known: List<CompanyEntry> = emptyList()
    private var knownAt = Long.MIN_VALUE
    private var step: Step? = null
    /** What stopped the last thing, until the next is begun. */
    private var note: String? = null
    /** The request that is shown in full whatever its state. */
    private var looking: String? = null

    /** Whether the server has told of this company's access: only one that keeps it does, and only to who manages the company. */
    val offered: Boolean get() = said != null

    val page = SettingsPage("access", "Company", "Other companies", "The companies this one has access to, and that have access to it. One asks, a manager of the other grants it, and either can end it.",
        // A request under way changes by what the other manager does and by the two servers meeting; one in use by what becomes of their server.
        again = { if (said == null) null else if (open().any { it.missing.isNotEmpty() }) FAST_MS else SLOW_MS }) { load(); sections() }

    /** Asks whether the page is [offered], where that is not known yet. A server that fails to say is asked again next time. */
    suspend fun look() {
        if (said != null) return
        try { said = heard() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    /** Shows one request in full whatever its state, as for a notice about it. */
    fun look(request: String) { looking = request }

    private suspend fun load() {
        said = heard()
        if (knownAt == Long.MIN_VALUE || clock() - knownAt > KNOWN_MS) {
            known = try { others() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            knownAt = clock()
        }
        // What a step was about may be over by now.
        (step as? AsText)?.let { if (found(it.request)?.live != true) step = null }
    }

    private fun unread() = ServeUnavailable("What the server says of other companies could not be read.")
    private fun count(told: JsonObject, key: String): Int = when (val given = told[key]) {
        null -> 0
        else -> (given as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it >= 0 } ?: throw unread()
    }
    private fun words(told: JsonObject?, key: String): List<String> = when (val given = told?.get(key)) {
        null -> emptyList()
        else -> (given as? JsonArray ?: throw unread()).map { (it as? JsonPrimitive)?.takeIf { word -> word.isString }?.content ?: throw unread() }
    }

    /** Reads what stands. An answer that is no JSON at all is as unread as one that says something else. */
    private suspend fun heard(): Said = taken(try { read("access") } catch (_: SerializationException) { throw unread() })

    /** One request as the server tells it, whole: what cannot be made out is not read as a request that asks for less. */
    private fun one(told: JsonElement?): One {
        val all = told as? JsonObject ?: throw unread()
        val peer = all["peer"] as? JsonObject ?: throw unread()
        val may = all["permissions"] as? JsonObject ?: throw unread()
        val direction = all.word("direction")?.takeIf { it == "asked" || it == "received" } ?: throw unread()
        return One(all.word("request")?.ifBlank { null } ?: throw unread(), direction == "received", all.word("state")?.ifBlank { null } ?: throw unread(), all.word("name").orEmpty(), all.yes("local"),
            Peer(peer.word("server")?.ifEmpty { null }, peer.word("company")?.ifEmpty { null }, peer.word("id").orEmpty(), peer.word("title").orEmpty(), peer.word("address")?.ifEmpty { null }),
            all.word("identity") == "checked", words(may, "ours"), words(may, "theirs"), words(all, "missing"), all.word("terms") ?: throw unread(), all.word("code")?.ifEmpty { null },
            all.word("code_until")?.ifEmpty { null }, all.yes("crossed"), count(all, "waiting"), all.word("trouble")?.ifEmpty { null }, all.word("deadline")?.ifEmpty { null },
            all.word("ended_at")?.ifEmpty { null }, all.word("granted_by")?.ifEmpty { null }, all.word("ended_by")?.ifEmpty { null })
    }

    /** What the server told, whole: an answer that cannot be made out is not read as fewer requests or as nothing waiting. */
    private fun taken(told: JsonElement): Said {
        val all = told as? JsonObject ?: throw unread()
        val access = (all["access"] as? JsonArray ?: throw unread()).map { one(it) }
        val chats = (all["chats"] as? JsonArray ?: throw unread()).map { each ->
            val chat = each as? JsonObject ?: throw unread()
            Written(chat.word("name") ?: throw unread(), chat.word("server")?.ifEmpty { null }, chat.word("company")?.ifEmpty { null }, chat.yes("paired"), count(chat, "chats"), count(chat, "waiting"), chat.word("since"), chat.yes("certain"))
        }
        return Said(all.word("server")?.ifBlank { null } ?: throw unread(), all.word("company")?.ifBlank { null } ?: throw unread(), all.word("address")?.ifEmpty { null }, access, chats)
    }

    private fun all(): List<One> = said?.access.orEmpty()
    private fun open(): List<One> = all().filter { it.live }
    private fun found(request: String): One? = all().firstOrNull { it.request == request }
    private fun hour(iso: String?) = moment(iso)?.atZone(zone)?.format(HOUR)
    private fun day(iso: String?) = moment(iso)?.atZone(zone)?.format(DAY) ?: "a while ago"
    private fun titleOf(one: One) = one.peer.title.ifEmpty { one.name.ifEmpty { "A company" } }
    private fun called(one: One) = if (one.peer.title.isNotEmpty()) one.peer.title + (if (one.peer.id.isNotEmpty()) " (${one.peer.id})" else "") else "Not known yet"
    private fun where(one: One) = if (one.local) here else one.peer.address ?: "another server"
    /** The other company by what cannot be mistaken: its IDs, as a name can be another's too. */
    private fun idsOf(one: One): List<String> = listOfNotNull(one.peer.company?.let { "Company ID $it" }, one.peer.server?.takeIf { one.far }?.let { "Server ID $it" })
    private fun allows(ours: List<String>, theirs: List<String>) = if (ours == listOf("chat") && theirs == listOf("chat")) "Chat, both ways: the people of each company can write to those of the other."
        else "Yours may: ${ours.joinToString(", ").ifEmpty { "nothing" }}. Theirs may: ${theirs.joinToString(", ").ifEmpty { "nothing" }}."
    private fun releases(count: Int, at: String) = if (count > 0) "${messages(count)} written here ${if (count == 1) "waits" else "wait"} for it, and ${if (count == 1) "is" else "are"} sent at once $at."
        else "Nothing written here waits for it."

    private fun stands(one: One): String {
        val by = when (one.endedBy) { "the other company" -> " by them"; "another request" -> ", for another request between the two"; null, "time" -> ""; else -> " by @" + one.endedBy }
        if (!one.live) return (when (one.state) { "refused" -> "Refused"; "withdrawn" -> "Withdrawn"; "lapsed" -> "Not answered in time"; else -> "Ended" }) +
            (if (one.state == "lapsed") "" else by) + (one.endedAt?.let { ", " + day(it) } ?: "")
        val told = when {
            one.state == "active" -> if (one.misses("live")) "In use here. Their server has still to say the same." else "In use"
            one.received && one.state == "asked" -> "Asks for access. Not answered yet."
            one.received && one.state == "pending" -> "Granted" + (one.grantedBy?.let { " by @$it" } ?: "") + ", but it is not known yet who asks" + (hour(one.codeUntil)?.let { ". That has to be checked by $it" } ?: "") + "."
            one.received -> if (one.misses("their_check")) "Granted. Waiting for their manager to check your company." else "Granted. It begins when the two servers next meet."
            one.misses("grant") -> if (one.misses("check")) "Asked. Their company is not checked yet." else "Asked. Waiting for a manager of theirs to grant it."
            one.misses("check") -> "Granted there. It begins once you have checked their company."
            one.misses("their_check") -> "Granted there. Waiting for their manager to check your company."
            else -> "Granted there. It begins when the two servers next meet."
        }
        return listOfNotNull(told, "They have asked for the same themselves.".takeIf { one.crossed }, one.trouble).joinToString(" ")
    }

    /**
     * A change whose answer never came is not repeated blindly: what stands is read again, and the person is told to
     * look. Gives the answer, or null where none came. What the server refused is thrown in its words, but for a
     * request that is no longer what was shown: that is said, and the request is shown anew.
     */
    private suspend fun sure(change: suspend () -> JsonElement): JsonElement? = try { change() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        if (e is ServeRefused && e.code == "changed") { said = heard(); note = CHANGED; null }
        else if (Unsent.refused(e) || !(e is ServeRefused || e is ServeUnavailable || e is SerializationException)) throw e
        else {
            said = try { heard() } catch (c: CancellationException) { throw c } catch (_: Exception) { throw if (e is SerializationException) ServeUnavailable("The server's answer could not be read.", e) else e }
            note = "No answer came to that. What stands is shown below: look before you do it again."
            null
        }
    }

    private suspend fun askIt(asking: Asking) {
        note = null
        val now = said ?: return
        val got = sure { ask("access/ask", buildJsonObject {
            putJsonObject("to") { put("server", asking.server.ifEmpty { now.server }); put("company", asking.company) }
            putJsonObject("permissions") { putJsonArray("ours") { add("chat") }; putJsonArray("theirs") { add("chat") } }
            if (asking.name.isNotEmpty()) put("name", asking.name)
        }) }
        step = null
        // The request it made is shown in full: to another server it is then handed over as a text.
        ((got as? JsonObject)?.get("access") as? JsonObject)?.word("request")?.let { looking = it }
    }

    /** Says to this server who the other side is, by the code their manager told. The terms of the request as it was shown go along. */
    private suspend fun check(one: One, code: String) {
        note = null
        sure { ask("access/check", buildJsonObject { put("request", one.request); put("terms", one.terms); put("code", code) }) }
    }

    private suspend fun grant(one: One, name: String) {
        note = null
        sure { ask("access/grant", buildJsonObject { put("request", one.request); put("terms", one.terms); if (name.isNotEmpty()) put("name", name) }) }
    }

    /**
     * Refuses, withdraws or ends, whichever the request has come to: it is final. The question was asked of it as it
     * stood, so it is read again first, and one that has come to something else meanwhile is left alone: access that
     * began is not ended under a question about withdrawing a request.
     */
    private suspend fun end(request: String, asked: String) {
        note = null
        val now = heard()
        said = now
        val one = now.access.firstOrNull { it.request == request }?.takeIf { it.live } ?: return
        if (one.ending != asked) throw IllegalStateException("It is no longer as it was when you were asked. Look at it again.")
        sure { ask("access/end", buildJsonObject { put("request", request) }) }
    }

    private suspend fun giveUp(name: String, server: String?, company: String?) {
        note = null
        sure { ask("access/drop", buildJsonObject { put("name", name); server?.let { put("server", it) }; company?.let { put("company", it) } }) }
    }

    // -- giving: one yes for both companies, by who manages both --

    /**
     * Reads both companies, and says what stands between them. Null where this person cannot give access for both: the
     * other company answers as it answers no manager, or as another than the one chosen; something is between the two
     * already, on either side; or what waits is not said.
     */
    private suspend fun facts(side: Side, them: String): Shown? = try {
        val mine = heard().also { said = it }
        val theirs = taken(try { side.read("access") } catch (_: SerializationException) { throw unread() })
        fun between(list: Said, company: String) = list.access.filter { it.peer.server == mine.server && it.peer.company == company }
        fun held(list: Said, company: String) = list.chats.filter { it.certain && it.server == mine.server && it.company == company }.sumOf { it.waiting }
        if (theirs.server != mine.server || theirs.company != them || mine.company == them || (between(mine, them) + between(theirs, mine.company)).any { it.state !in OVER }) null
        else Shown(mine.server, mine.company, them, held(mine, them), held(theirs, mine.company))
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** The request as it has to be on a side until it is granted: new, of the other company, for chat both ways, and good until the time it was made with. */
    private fun fresh(one: One?, request: String, received: Boolean, server: String, company: String, deadline: String?) = one != null && one.request == request && one.received == received &&
        one.state == "asked" && !one.crossed && one.peer.server == server && one.peer.company == company && one.ours == CHAT && one.theirs == CHAT && one.deadline != null && one.deadline == deadline

    /** Begins asking a company that was chosen: as its manager too, where the person is one. Both are read for that, and nothing is sent. */
    private suspend fun begin(to: CompanyEntry, name: String) {
        note = null
        val side = beside?.invoke(to)
        val shown = side?.let { facts(it, to.uid.orEmpty()) }
        step = if (side != null && shown != null) Giving(to, name, side, shown) else Asking(to, to.uid.orEmpty(), "", name)
    }

    /**
     * The person said yes to what was shown. The server is told what it is told otherwise: asked as this company,
     * granted as the other. What comes of it is told as it is: nothing is said to be in use that the server does not say is.
     */
    private suspend fun give(giving: Giving) {
        note = null
        val shown = giving.shown
        var request: String? = null
        var began = false
        try {
            // Both are read again, as before the person was asked: what they say has to be what was shown.
            val now = facts(giving.side, shown.them)
            if (now == null) { step = null; note = GONE; return }
            if (now != shown) { step = Giving(giving.to, giving.name, giving.side, now); note = ANEW; return }
            began = true
            val asked = ask("access/ask", buildJsonObject {
                putJsonObject("to") { put("server", shown.server); put("company", shown.them) }
                putJsonObject("permissions") { putJsonArray("ours") { add("chat") }; putJsonArray("theirs") { add("chat") } }
                if (giving.name.isNotEmpty()) put("name", giving.name)
            }) as? JsonObject
            val made = try { one(asked?.get("access")) } catch (_: ServeUnavailable) { throw Differs("The server did not say which request it made.") }
            request = made.request
            // Only a request made by this yes is granted with it. One that was there already is somebody else's, and waits as it did.
            val again = (asked?.get("again") as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            if (again != false || !made.local || !fresh(made, made.request, false, shown.server, shown.them, made.deadline))
                throw Differs("There was a request between the two already, or the server made another than was asked for.")
            // The request lies with both now, and has to be on each side as it was made: nobody has granted it or changed it
            // meanwhile. What waits for it either way cannot grow from here on, and has to be what was shown.
            val mine = heard().also { said = it }.access.firstOrNull { it.request == made.request }
            val theirs = taken(giving.side.read("access")).access.firstOrNull { it.request == made.request }
            if (mine == null || theirs == null || !fresh(mine, made.request, false, shown.server, shown.them, made.deadline) || mine.terms != made.terms ||
                !fresh(theirs, made.request, true, shown.server, shown.us, made.deadline)) throw Differs("The request is not on both sides as it was made.")
            if (mine.waiting != shown.here || theirs.waiting != shown.there) throw Differs("What waits to be sent is no longer what you were shown.")
            val answer = giving.side.ask("access/grant", buildJsonObject { put("request", made.request); put("terms", theirs.terms) })
            val granted = try { one((answer as? JsonObject)?.get("access")) } catch (_: ServeUnavailable) { null }
            if (granted == null || granted.request != made.request || granted.state !in setOf("granted", "active")) throw Differs("Their server did not say that it is granted.")
            step = null
            looking = made.request
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            val why = when {
                e is Differs || Unsent.refused(e) -> (e.message ?: "The server refused it").trimEnd('.') + "."
                e is ServeRefused || e is ServeUnavailable || e is SerializationException -> "No answer came to one step, so it is not known whether it was done."
                else -> throw e
            }
            step = null
            request?.let { looking = it }
            note = "$why ${if (began) WENT_ON else "Nothing was sent."}"
        }
    }

    private fun waitingSaid(shown: Shown, theirs: String): String {
        fun waiting(count: Int, whose: String, forWhom: String) = if (count > 0) "${messages(count)} written in $whose ${if (count == 1) "waits" else "wait"} for $forWhom" else null
        val release = listOfNotNull(waiting(shown.here, "your company", theirs), waiting(shown.there, theirs, "yours"))
        return if (release.isEmpty()) "Nothing written in either company waits for it." else "${release.joinToString(", and ")}. Giving access sends ${if (shown.here + shown.there == 1) "it" else "them"} at once."
    }

    private fun giving(giving: Giving): Section = Section("Give ${giving.to.name} and your company access to each other",
        "You manage both companies, so your one yes asks as yours and grants as theirs. Nothing is sent until then. Either company can end it at any time.", listOfNotNull(
        Field.Info("Their company", "${giving.to.name} (${giving.to.id})", "Company ID ${giving.shown.them}"),
        Field.Info("On", "$here, as yours"),
        Field.Info("Your company", "${ownId ?: giving.shown.us}, on $here", "Company ID ${giving.shown.us}"),
        Field.Info("Each may", allows(CHAT, CHAT)),
        Field.Info("On giving", waitingSaid(giving.shown, giving.to.name)),
        Field.Info("If it does not get through", "What was done by then stays as a request, which expires within 14 days."),
        giving.name.takeIf { it.isNotEmpty() }?.let { Field.Info("You call it", it, "Its people are written to as @name:handle.") },
        Field.Action("Give access") { give(giving) },
        Field.Action("Not now", "Nothing is sent.") { step = null }))

    /** The companies that can be asked without an ID being typed: those of this server the person can open, but for this one and those asked already. */
    private fun choices(): List<CompanyEntry> = known.filter { one -> one.uid != null && one.uid != said?.company && open().none { it.local && it.peer.company == one.uid } }
    private fun endQuestion(one: One) = when (one.ending) {
        "End" -> "End the access between ${titleOf(one)} and your company? Nothing more is sent either way until one asks again and the other grants it. Their chats stay to be read."
        "Refuse" -> "Refuse ${titleOf(one)}? It is final: they would have to ask again."
        else -> "Withdraw your request to ${titleOf(one)}? It is final: you would have to ask again."
    }
    private fun nameFor(one: One) = one.name.ifEmpty { one.peer.id.takeIf { it.isNotEmpty() && it != ownId && open().none { has -> has.name == it } }.orEmpty() }

    private fun asking(asking: Asking, now: Said): Section = Section("Ask ${asking.to?.name ?: "a company"} for access",
        "Nothing is sent until you ask. A manager of theirs then grants or refuses it, and either company can end it at any time.", listOfNotNull(
        if (asking.to != null) Field.Info("Their company", "${asking.to.name} (${asking.to.id})") else Field.Info("Their company ID", asking.company),
        if (asking.to != null) Field.Info("On", "$here, as yours") else Field.Info("Their server ID", asking.server.ifEmpty { "${now.server} (this server)" }),
        Field.Info("Your company", "${ownId ?: now.company}, on $here"),
        Field.Info("Asked for", allows(listOf("chat"), listOf("chat"))),
        asking.name.takeIf { it.isNotEmpty() }?.let { Field.Info("You call it", it, "Its people are written to as @name:handle.") },
        if (asking.to != null) null else Field.Info("How it gets there", "If that is another server, you hand the request to a manager of theirs as a text, which this page then gives you."),
        Field.Action("Ask") { askIt(asking) },
        Field.Action("Not now", "Nothing is asked.") { step = null }))

    /** Everything about one request, with what the person can do about it now. */
    private fun panel(one: One): Section {
        val id = one.request
        val toGrant = one.received && one.state == "asked"
        val unchecked = one.live && one.far && one.misses("check")
        // A code can be entered once a setup by hand is under way, or the other side has granted without one.
        val byCode = unchecked && (one.code != null || one.codeUntil != null || (!one.received && !one.misses("grant")))
        val text = (step as? AsText)?.takeIf { it.request == id }?.text
        return Section(if (one.received) "${titleOf(one)} asks for access" else "Your request to ${titleOf(one)}",
            if (!one.live || one.checked || one.local) "" else "It is on another server, and what is said of it here is only its word until a manager of yours has checked it.", buildList {
            add(Field.Info("Company", called(one), idsOf(one).joinToString(" · ")))
            add(Field.Info("On", if (one.local) "$here, as yours" else "Another server", one.peer.address?.takeIf { one.far }?.let { "Other servers reach it at $it" }.orEmpty()))
            if (one.live) add(Field.Info("Who it is", if (one.local) "A company of this server" else if (one.checked) "Checked by a manager of yours" else "Not checked"))
            add(Field.Info(if (one.received) "It asks for" else "Asked for", allows(one.ours, one.theirs)))
            add(Field.Info("State", stands(one), one.deadline?.takeIf { one.live && one.state != "active" }?.let { "Good until " + day(it) }.orEmpty()))
            one.code?.let { add(Field.Info("Your code", it, "Tell it to their manager yourself, by a way you trust. They enter it on their page" + (hour(one.codeUntil)?.let { at -> " by $at" } ?: "") + ".", copy = true, secret = true)) }
            // What is typed of a code is not kept on the phone, as nothing typed in secret is.
            if (byCode) add(Field.Form("Their code", listOf(Input.Text("code", "Code", "As ABCD-EFGH-JKLM-NPQR", secret = true)), submit = "Check",
                about = "Their page shows their manager a code. Ask them for it yourself, by a way you trust such as a call you make. Do not use one that reaches you unasked.") { typed ->
                check(one, typed["code"].orEmpty().trim())
                null
            })
            if (toGrant) {
                add(Field.Info("On granting", releases(one.waiting, "when access begins")))
                add(Field.Form(if (unchecked) "Grant, though not checked" else "Grant", listOf(Input.Text("name", "Call it", "As in @name:handle", value = nameFor(one))), submit = "Grant",
                    about = if (unchecked) "Nothing passes yet. It starts an hour in which each manager tells the other the code their page shows, and it begins when both have."
                        else if (one.far) "It begins when the two servers next meet. Until then you can still refuse it." else "It begins at once.") { typed ->
                    grant(one, typed["name"].orEmpty().trim())
                    null
                })
            }
            if (one.live && one.far) {
                if (text != null) add(Field.Info("As text", text, "Give it to a manager of theirs, who opens it on this page of their company. It holds no secret, and allows nothing by itself.", copy = true))
                else add(Field.Action("Show it as text", "To hand to a manager of theirs.") {
                    note = null
                    val given = (ask("access/text", buildJsonObject { put("request", id) }) as? JsonObject)?.word("text")?.ifBlank { null } ?: throw ServeUnavailable("The text the server gave could not be read.")
                    step = AsText(id, given)
                })
            }
            if (one.live) one.ending.let { asked -> add(Field.Action(asked, danger = true, confirm = endQuestion(one)) { end(id, asked) }) }
            if (looking == id && !toGrant) add(Field.Action("Close", "Done here.") { looking = null; if ((step as? AsText)?.request == id) step = null })
        })
    }

    private fun sections(): List<Section> {
        val now = said ?: return emptyList()
        val live = open()
        val certain = now.chats.filter { it.certain }
        val unsure = now.chats.filter { !it.certain }
        val over = all().filter { !it.live && (moment(it.endedAt)?.let { at -> clock() - at.toEpochMilli() < SHOWN_OVER_MS } ?: true) }.reversed().take(10)
        // A request that waits for an answer here is always shown in full, and so is the one the person is at.
        val shown = all().filter { (it.received && it.state == "asked") || it.request == looking || it.request == (step as? AsText)?.request }
        fun given(held: Int) = "${if (held == 1) "It is" else "They are"} never sent, and whoever wrote ${if (held == 1) "it" else "them"} is told."
        fun row(one: One, with: List<String>) = Row(one.request, one.name.ifEmpty { titleOf(one) }, listOf(called(one)) + idsOf(one) + with)
        val byIds = Field.Form("Ask a company by its IDs", listOf(Input.Text("company", "Their company ID"), Input.Text("server", "Their server ID", "Empty for a company on this server"),
            Input.Text("name", "Call it", "As in @name:handle")), submit = "Go on", about = "You are shown what is asked before anything is sent.") { typed ->
            note = null
            step = Asking(null, typed["company"].orEmpty().trim(), typed["server"].orEmpty().trim(), typed["name"].orEmpty().trim())
            null
        }
        val opens = Field.Form("Open a request given as text", listOf(Input.Text("text", "The text you were given")), submit = "Open it") { typed ->
            note = null
            ((sure { ask("access/open", buildJsonObject { put("text", typed["text"].orEmpty().trim()) }) } as? JsonObject)?.get("access") as? JsonObject)?.word("request")?.let { looking = it }
            null
        }
        val choices = choices()
        val chosen = if (choices.isEmpty()) null else Field.Form("Ask a company", listOf(Input.Choice("to", "Company", choices.map { it.uid.orEmpty() to "${it.name} · $here" }), Input.Text("name", "Call it", "As in @name:handle")),
            submit = "Go on", about = "You are shown what is asked before anything is sent.") { typed ->
            val to = choices().firstOrNull { it.uid == typed["to"] } ?: throw IllegalStateException("That company is no longer among those you can open. Choose again.")
            begin(to, typed["name"].orEmpty().trim())
            null
        }
        return buildList {
            note?.let { add(Section(fields = listOf(Field.Info("Mind", it)))) }
            (step as? Asking)?.let { add(asking(it, now)) }
            (step as? Giving)?.let { add(giving(it)) }
            for (one in shown) add(panel(one))
            add(Section("Companies with access", "Each was asked for by a manager of one company and granted by a manager of the other. The people of a company here are written to as @name:handle.", listOf(
                Field.Table("Companies", live.map { one -> row(one, listOf("On " + where(one), stands(one)) + listOfNotNull(one.waiting.takeIf { it > 0 }?.let { "${messages(it)} waiting here" })) },
                    listOf(RowAction("Open") { found -> looking = found.id }) + listOf("End", "Refuse", "Withdraw").map { asked ->
                        RowAction(asked, danger = true, only = { found -> live.firstOrNull { it.request == found.id }?.ending == asked }, asks = { found -> live.first { it.request == found.id }.let(::endQuestion) }) { found -> end(found.id, asked) }
                    }, add = chosen ?: byIds, more = listOfNotNull(byIds.takeIf { chosen != null }, opens)))))
            add(Section("To be asked by its IDs", "A manager of another company who cannot choose this one from a list needs these two to ask it. They are no secret.", listOf(
                Field.Info("Company ID", now.company, copy = true), Field.Info("Server ID", now.server, copy = true),
                Field.Info("Other servers reach it at", now.address ?: "No address of its own: this server connects to the other one", if (now.address == null) "Two servers of which neither can be reached by the other can have no access" else ""))))
            if (over.isNotEmpty()) add(Section("No longer in use", "What was refused, withdrawn or ended of late. None of it comes back: a company asks again.", listOf(
                Field.Table("Requests", over.map { one -> row(one, listOf(stands(one))) }))))
            if (certain.isNotEmpty()) add(Section("Chats with other companies",
                "How much the people of this company have written to each. Whose chats they are and what they say is not shown here. What waits is sent by itself, in the chat it was written in, once there is access.", listOf(
                Field.Table("Chats", certain.map { one ->
                    Row("${one.server}/${one.company}", one.name, listOf(messagesIn(one.chats), if (one.waiting > 0) "${messages(one.waiting)} waiting, since ${day(one.since)}" else "Nothing waiting", if (one.paired) "Has access" else "No access"))
                }, listOf(
                    RowAction("Ask", only = { found -> certain.firstOrNull { "${it.server}/${it.company}" == found.id }?.let { one -> !one.paired && live.none { it.peer.server == one.server && it.peer.company == one.company } } == true }) { found ->
                        certain.first { "${it.server}/${it.company}" == found.id }.let { note = null; step = Asking(null, it.company.orEmpty(), it.server.orEmpty().takeIf { at -> at != now.server }.orEmpty(), it.name) }
                    },
                    RowAction("Give up what waits", danger = true, only = { found -> certain.firstOrNull { "${it.server}/${it.company}" == found.id }?.let { !it.paired && it.waiting > 0 } == true },
                        asks = { found -> certain.first { "${it.server}/${it.company}" == found.id }.let { "Give up the ${messages(it.waiting)} waiting for ${it.name}? ${given(it.waiting)}" } }) { found ->
                        certain.first { "${it.server}/${it.company}" == found.id }.let { giveUp(it.name, it.server, it.company) }
                    })))))
            if (unsure.isNotEmpty()) add(Section("Older chats with no company to ask",
                "Chats from before companies had access to each other, with a company that cannot be told for certain now: another may have its name. Nothing of these is ever sent. What waits in them can only be given up.", listOf(
                Field.Table("Older chats", unsure.map { one -> Row("older/" + one.name, one.name, listOf(messagesIn(one.chats), if (one.waiting > 0) "${messages(one.waiting)} waiting, since ${day(one.since)}" else "Nothing waiting")) }, listOf(
                    RowAction("Give up what waits", danger = true, only = { found -> unsure.firstOrNull { "older/" + it.name == found.id }?.let { it.waiting > 0 } == true },
                        asks = { found -> unsure.first { "older/" + it.name == found.id }.let { "Give up the ${messages(it.waiting)} waiting under the name ${it.name}? ${given(it.waiting)}" } }) { found ->
                        giveUp(unsure.first { "older/" + it.name == found.id }.name, null, null)
                    })))))
        }
    }

    private fun messagesIn(chats: Int) = "$chats ${if (chats == 1) "chat" else "chats"}"
}
