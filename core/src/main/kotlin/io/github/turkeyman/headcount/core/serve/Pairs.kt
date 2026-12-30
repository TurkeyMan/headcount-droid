// The companies this one may chat with, for whoever manages it. Two companies are a pair once a manager of each has
// agreed: one invites and hands the invitation over, the other takes it up. Between two servers the manager who invited
// then enters a code that only the other one is shown, so that an invitation in the wrong hands pairs nobody.
//
// An invitation and a code are secrets while they last. They are held here only in memory, until they are handed over,
// taken up or over, and are never taken apart. What Serve refuses is said in its words.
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The states of a pair that is still being made. */
private val UNDER_WAY = setOf("invited", "accepting", "accepted", "unconfirmed")
/** How soon the page is read again: while a pair is being made, and otherwise. */
private const val FAST_MS = 3_000L
private const val SLOW_MS = 15_000L
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("d MMM")

private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.yes(key: String): Boolean = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
private fun moment(iso: String?): Instant? = try { Instant.parse(iso) } catch (_: Exception) { null }
private fun messages(count: Int) = "$count ${if (count == 1) "message" else "messages"}"

/**
 * The page "Other companies". [read] reads what the server says of this company's pairs, and [ask] asks it with a
 * POST of a body at a path under the company, such as "pairs/invite"; both throw as [ServeClient] does. [ownId] is the
 * name the open company has on its server, which no pair may be called. [clock] and [zone] say when and where "now" is.
 */
class Pairs(private val read: suspend () -> JsonElement, private val ask: suspend (String, JsonObject) -> JsonElement, private val ownId: String? = null,
    private val clock: () -> Long = System::currentTimeMillis, private val zone: ZoneId = ZoneId.systemDefault()) {
    /** The other company, as a server names it: its two IDs, and the short name and title it goes by there. */
    private data class Peer(val server: String?, val company: String?, val id: String, val title: String)
    private data class Tie(val id: String, val name: String, val state: String, val peer: Peer, val local: Boolean, val address: String?, val trouble: String?, val code: String?)
    /** How much this company's people have written to another. Only one that is [certain] can be tied to a company. */
    private data class Written(val name: String, val server: String?, val company: String?, val paired: Boolean, val chats: Int, val waiting: Int, val since: String?, val certain: Boolean)
    private data class Said(val server: String, val company: String, val pairs: List<Tie>, val chats: List<Written>)
    /** The invitation just made, until it is handed over. */
    private class Made(val pair: String, val name: String, val text: String, val until: Instant, val far: Boolean)
    /** An invitation that was read and waits to be taken up. */
    private class Looked(val pair: String, val from: Peer, val address: String, val until: Instant, val local: Boolean, val text: String)

    /** What the server last told. */
    private var said: Said? = null
    private var made: Made? = null
    private var looked: Looked? = null
    /** A pair invited whose invitation never arrived here. */
    private var lost: String? = null

    /** Whether the server has told of this company's pairs: only one that pairs companies does, and only to who manages the company. */
    val offered: Boolean get() = said != null

    val page = SettingsPage("pairs", "Company", "Other companies", "The companies this one may chat with. A manager of each has to agree first, and either can end it.",
        // A pair being made changes by what the other manager does, and one in use by what becomes of their server.
        again = { if (said == null) null else if (open().any { it.state in UNDER_WAY }) FAST_MS else SLOW_MS }) { said = heard(); sections() }

    /** Asks whether the page is [offered], where that is not known yet. A server that fails to say is asked again next time. */
    suspend fun look() {
        if (said != null) return
        try { said = heard() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    private fun unread() = ServeUnavailable("What the server says of other companies could not be read.")
    private fun peer(told: JsonObject) = Peer(told.word("server")?.ifEmpty { null }, told.word("company")?.ifEmpty { null }, told.word("id").orEmpty(), told.word("title").orEmpty())
    private fun count(told: JsonObject, key: String): Int = when (val given = told[key]) {
        null -> 0
        else -> (given as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it >= 0 } ?: throw unread()
    }

    /** Reads what stands. An answer that is no JSON at all is as unread as one that says something else. */
    private suspend fun heard(): Said = taken(try { read() } catch (_: SerializationException) { throw unread() })

    /** What the server told, whole: an answer that cannot be made out is not read as fewer pairs or as nothing waiting. */
    private fun taken(told: JsonElement): Said {
        val all = told as? JsonObject ?: throw unread()
        val pairs = (all["pairs"] as? JsonArray ?: throw unread()).map { one ->
            val pair = one as? JsonObject ?: throw unread()
            Tie(pair.word("pair")?.ifBlank { null } ?: throw unread(), pair.word("name") ?: throw unread(), pair.word("state")?.ifBlank { null } ?: throw unread(),
                peer(pair["peer"] as? JsonObject ?: throw unread()), pair.yes("local"), pair.word("address")?.ifEmpty { null }, pair.word("trouble")?.ifEmpty { null }, pair.word("code")?.ifEmpty { null })
        }
        val chats = (all["chats"] as? JsonArray ?: throw unread()).map { one ->
            val chat = one as? JsonObject ?: throw unread()
            Written(chat.word("name") ?: throw unread(), chat.word("server")?.ifEmpty { null }, chat.word("company")?.ifEmpty { null }, chat.yes("paired"), count(chat, "chats"), count(chat, "waiting"), chat.word("since"), chat.yes("certain"))
        }
        return Said(all.word("server")?.ifBlank { null } ?: throw unread(), all.word("company")?.ifBlank { null } ?: throw unread(), pairs, chats)
    }

    private fun open(): List<Tie> = said?.pairs.orEmpty().filter { it.state != "ended" }
    /** What this company's people have waiting for a company, where it is certain which company that is. */
    private fun waitingFor(server: String?, company: String?): Written? = said?.chats.orEmpty().firstOrNull { it.certain && it.server == server && it.company == company }
    private fun waitingOf(pair: Tie?): Written? = pair?.let { waitingFor(it.peer.server, it.peer.company) }
    /** The other company by what cannot be mistaken: the IDs it was invited by or is known by, as a name can be another's too. */
    private fun idsOf(pair: Tie): List<String> = listOfNotNull(pair.peer.company?.let { "Company ID $it" }, pair.peer.server?.takeIf { !pair.local }?.let { "Server ID $it" }, pair.address?.let { "At $it" })
    private fun theirs(pair: Tie) = if (pair.peer.title.isNotEmpty()) "${pair.peer.title} (${pair.peer.id})" else "Not known yet"
    private fun hour(at: Instant) = at.atZone(zone).format(HOUR)
    private fun day(iso: String?) = moment(iso)?.atZone(zone)?.format(DAY) ?: "a while ago"
    private fun releases(chat: Written?, at: String) = if (chat != null && chat.waiting > 0)
        "${messages(chat.waiting)} written here ${if (chat.waiting == 1) "waits" else "wait"} for it, since ${day(chat.since)}. ${if (chat.waiting == 1) "It is" else "They are"} sent at once $at."
        else "Nothing written here waits for it."

    private fun stands(pair: Tie) = when {
        pair.id == lost && pair.state == "invited" -> "Invited, but the invitation was lost on its way here and cannot be shown again. Withdraw it and invite once more."
        pair.state == "invited" -> "Invited. Waiting for a manager of theirs to take it up."
        pair.state == "accepting" -> "Their server has not answered yet. Take up the same invitation again."
        pair.state == "accepted" -> "Taken up. Waiting for you to enter their code."
        pair.state == "unconfirmed" -> "Waiting for their manager to enter your code."
        pair.trouble != null -> "In use, but their server cannot be reached just now: " + pair.trouble
        else -> "In use"
    }

    /**
     * A change whose answer never came is not left in doubt: the server is asked what stands, and [became] tells by
     * that what came of the change. It gives null where the change was made, or the words for what the person does
     * next, which are then said as the reason. Where the server does not say what stands either, the outcome is not
     * known, and that is thrown as it came. Gives the answer, or null where the change was made and its answer lost.
     */
    private suspend fun settled(change: suspend () -> JsonElement, became: (Said) -> String?): JsonElement? = try { change() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        if (Unsent.refused(e) || !(e is ServeRefused || e is ServeUnavailable || e is SerializationException)) throw e
        val now = (try { heard() } catch (c: CancellationException) { throw c } catch (_: Exception) { null })
            ?: throw if (e is SerializationException) ServeUnavailable("The server's answer could not be read.", e) else e
        said = now
        became(now)?.let { throw IllegalStateException("No answer came, and $it") }
        null
    }
    private fun stateOf(now: Said, id: String) = now.pairs.firstOrNull { it.id == id }?.state ?: "ended"

    private suspend fun invite(company: String, server: String, name: String) {
        val before = open().map { it.id }.toSet()
        // The one asked for is told by both IDs, as another server may have a company of the same ID, invited meanwhile. No server named is this one.
        fun invited(now: Said) = now.pairs.firstOrNull { it.state == "invited" && it.peer.company == company && (it.peer.server ?: now.server) == server.ifEmpty { now.server } && it.id !in before }?.id
        val got = settled({ ask("pairs/invite", buildJsonObject { put("company", company); if (server.isNotEmpty()) put("server", server); if (name.isNotEmpty()) put("name", name) }) }) { now ->
            // An invitation made with no answer stands on the server and its text is gone: the list then says so of it.
            lost = invited(now)
            if (lost == null) "no invitation was made. Invite again." else null
        } ?: return
        val told = got as? JsonObject
        val pair = told?.word("pair")?.ifBlank { null }; val text = told?.word("invitation")?.ifBlank { null }; val until = moment(told?.word("until"))
        if (pair == null || text == null || until == null) {
            // It was made, and what came back is not an invitation to hand over: it is lost as one whose answer never came is.
            val now = heard()
            said = now
            lost = invited(now) ?: throw ServeUnavailable("The invitation the server gave could not be read.")
            return
        }
        made = Made(pair, name.ifEmpty { "the other company" }, text, until, server.isNotEmpty() && server != said?.server)
    }

    private suspend fun giveUp(name: String, server: String?, company: String?) {
        settled({ ask("pairs/drop", buildJsonObject { put("name", name); server?.let { put("server", it) }; company?.let { put("company", it) } }) }) { now ->
            if (now.chats.none { it.waiting > 0 && it.name == name && it.server == server && it.company == company }) null else "they wait as before. Give them up again."
        }
    }

    /** Reads who an invitation is from and where it leads. Nobody is contacted, and nothing is taken up. */
    private suspend fun lookAt(text: String) {
        val unread = ServeUnavailable("What the server says of the invitation could not be read.")
        val told = (ask("pairs/read", buildJsonObject { put("invitation", text) }) as? JsonObject)?.get("invitation") as? JsonObject ?: throw unread
        val local = told.yes("local")
        looked = Looked(told.word("pair")?.ifBlank { null } ?: throw unread, peer(told["from"] as? JsonObject ?: throw unread),
            told.word("address")?.ifBlank { null } ?: if (local) "" else throw unread, moment(told.word("until")) ?: throw unread, local, text)
    }

    /** What is kept of a secret is dropped once it is of no use: handed over, taken up or over. */
    private fun forget() {
        made?.let { one -> if (one.until.toEpochMilli() <= clock() || open().firstOrNull { it.id == one.pair }?.state != "invited") made = null }
        looked?.let { if (it.until.toEpochMilli() <= clock()) looked = null }
    }
    private fun nameFor(from: Peer) = from.id.takeIf { it.isNotEmpty() && it != ownId && open().none { pair -> pair.name == it } }.orEmpty()

    private fun sections(): List<Section> {
        forget()
        val now = said ?: return emptyList()
        val pairs = open()
        val sure = now.chats.filter { it.certain }
        val unsure = now.chats.filter { !it.certain }
        fun given(held: Int) = "${if (held == 1) "It is" else "They are"} never sent, and whoever wrote ${if (held == 1) "it" else "them"} is told."
        return buildList {
            made?.let { one ->
                add(Section("Invitation for ${one.name}", "Give it to a manager of that company, by a way you trust: whoever holds it can take it up. It works once, until ${hour(one.until)}, and is not shown again." +
                    (if (one.far) " When they have taken it up, their page shows a code. Ask them for it and enter it here." else ""), listOf(
                    Field.Info("Invitation", one.text, copy = true, secret = true),
                    Field.Info("On pairing", releases(waitingOf(pairs.firstOrNull { it.id == one.pair }), if (one.far) "when you have entered their code" else "when they take it up")),
                    Field.Action("Forget it here", "When they have it.") { made = null })))
            }
            looked?.let { one ->
                add(Section("Invitation from ${one.from.title.ifEmpty { "a company" }}", if (one.local) "From a company on this server."
                    else "From a company on another server. This is what the invitation says of it: nothing is checked until their manager has entered your code.", listOfNotNull(
                    Field.Info("Company", one.from.title.ifEmpty { "Not named" } + (if (one.from.id.isNotEmpty()) " (${one.from.id})" else "")),
                    Field.Info("Company ID", one.from.company.orEmpty()),
                    if (one.local) null else Field.Info("Server ID", one.from.server.orEmpty()),
                    if (one.local) null else Field.Info("Your server connects to", one.address, "To pair, and from then on to carry what is written both ways."),
                    Field.Info("Good until", hour(one.until)),
                    Field.Info("On pairing", releases(waitingFor(one.from.server, one.from.company), if (one.local) "when you pair" else "when their manager has entered your code")),
                    Field.Form("Pair with it", listOf(Input.Text("name", "Call it", value = nameFor(one.from))), submit = "Pair",
                        about = "Its people are then written to as @name:handle. The name cannot be changed later, and a chat keeps the name it was begun under.") { typed ->
                        val name = typed["name"].orEmpty().trim()
                        settled({ ask("pairs/accept", buildJsonObject { put("invitation", one.text); if (name.isNotEmpty()) put("name", name) }) }) { then ->
                            if (stateOf(then, one.pair) in setOf("unconfirmed", "active")) null else "the invitation is not taken up yet. Pair again: it is taken up only once."
                        }
                        looked = null
                        null
                    },
                    Field.Action("Not now", "Nothing is taken up, and the invitation stays good until its time.") { looked = null })))
            }
            for (pair in pairs.filter { it.state == "unconfirmed" && it.code != null }) add(Section("Tell ${pair.name} this code",
                "Tell it to the manager who invited you, who enters it within the hour. Until then nothing passes. Only you are shown it.", listOf(Field.Info("Code", pair.code.orEmpty(), copy = true, secret = true))))
            for (pair in pairs.filter { it.state == "accepted" }) add(Section("Confirm ${pair.name}",
                "A server took up your invitation and says it is ${theirs(pair)}. That is only its word: another company can go by the same name. The IDs below are those you invited. Their manager is shown a code. " +
                    "Ask them for it yourself, by a way you trust such as a call you make, and enter it here within the hour. Do not use a code that reaches you unasked. " +
                    "If they have no code, somebody else took the invitation: withdraw it and invite again.", listOfNotNull(
                    Field.Info("Company ID", pair.peer.company.orEmpty()),
                    Field.Info("Server ID", pair.peer.server.orEmpty()),
                    pair.address?.let { Field.Info("Their server is at", it) },
                    // What is typed of a code is not kept on the phone, as nothing typed in secret is.
                    Field.Form("Their code for ${pair.name}", listOf(Input.Text("code", "Code", "As ABCD-EFGH-JKLM", secret = true)), submit = "Confirm") { typed ->
                        settled({ ask("pairs/confirm", buildJsonObject { put("pair", pair.id); put("code", typed["code"].orEmpty().trim()) }) }) { then ->
                            if (stateOf(then, pair.id) == "active") null else "the pair is not confirmed. Enter their code again."
                        }
                        null
                    },
                    Field.Info("On pairing", releases(waitingOf(pair), "when you confirm")))))
            add(Section("Paired companies", "To invite a company you need its two IDs, which a manager of it finds on this page of theirs. Its people are then written to as @name:handle.", listOf(
                Field.Table("Pairs", pairs.map { pair ->
                    Row(pair.id, pair.name, listOf(theirs(pair)) + idsOf(pair) + (if (pair.local) "On this server" else "On another server") + stands(pair) +
                        listOfNotNull(waitingOf(pair)?.waiting?.takeIf { it > 0 }?.let { "${messages(it)} waiting here" }))
                }, listOf(
                    RowAction("End", danger = true, only = { row -> pairs.firstOrNull { it.id == row.id }?.state == "active" },
                        asks = { row -> "End the pair with ${row.title}? Nothing more is sent either way until a manager of each agrees again. Their chats stay to be read." }) { row -> end(row.id, paired = true) },
                    RowAction("Withdraw", danger = true, only = { row -> pairs.firstOrNull { it.id == row.id }?.state != "active" },
                        asks = { row -> "Withdraw this? ${row.title} is not paired, and the invitation is over." }) { row -> end(row.id, paired = false) }),
                    add = Field.Form("Invite a company", listOf(Input.Text("company", "Their company ID"), Input.Text("server", "Their server ID", "Empty for a company on this server"),
                        Input.Text("name", "Call it", "As in @name:handle")), submit = "Invite a company") { typed ->
                        invite(typed["company"].orEmpty().trim(), typed["server"].orEmpty().trim(), typed["name"].orEmpty().trim())
                        null
                    },
                    more = listOf(Field.Form("Take up an invitation", listOf(Input.Text("invitation", "The invitation you were given", secret = true)), submit = "Read it",
                        about = "It is read first, and you are shown who it is from before anything is taken up.") { typed ->
                        lookAt(typed["invitation"].orEmpty().trim())
                        null
                    })))))
            add(Section("To be invited", "A manager of the other company needs these two to invite this one. They are no secret.", listOf(
                Field.Info("Company ID", now.company, copy = true), Field.Info("Server ID", now.server, copy = true))))
            if (sure.isNotEmpty()) add(Section("Chats with other companies",
                "How much the people of this company have written to each. Whose chats they are and what they say is not shown here. What waits is sent by itself, in the chat it was written in, once the two companies are paired.", listOf(
                Field.Table("Chats", sure.map { one ->
                    Row("${one.server}/${one.company}", one.name, listOf(messagesIn(one.chats), if (one.waiting > 0) "${messages(one.waiting)} waiting, since ${day(one.since)}" else "Nothing waiting", if (one.paired) "Paired" else "Not paired"))
                }, listOf(
                    RowAction("Invite", only = { row -> sure.firstOrNull { "${it.server}/${it.company}" == row.id }?.let { one -> !one.paired && pairs.none { it.peer.server == one.server && it.peer.company == one.company } } == true }) { row ->
                        sure.first { "${it.server}/${it.company}" == row.id }.let { invite(it.company.orEmpty(), it.server.orEmpty(), it.name) }
                    },
                    RowAction("Give up what waits", danger = true, only = { row -> sure.firstOrNull { "${it.server}/${it.company}" == row.id }?.let { !it.paired && it.waiting > 0 } == true },
                        asks = { row -> sure.first { "${it.server}/${it.company}" == row.id }.let { "Give up the ${messages(it.waiting)} waiting for ${it.name}? ${given(it.waiting)}" } }) { row ->
                        sure.first { "${it.server}/${it.company}" == row.id }.let { giveUp(it.name, it.server, it.company) }
                    })))))
            if (unsure.isNotEmpty()) add(Section("Older chats with no company to pair",
                "Chats from before companies were paired, with a company that cannot be told for certain now: another may have its name. Pairing sends nothing of these. What waits in them can only be given up.", listOf(
                Field.Table("Older chats", unsure.map { one -> Row("older/" + one.name, one.name, listOf(messagesIn(one.chats), if (one.waiting > 0) "${messages(one.waiting)} waiting, since ${day(one.since)}" else "Nothing waiting")) }, listOf(
                    RowAction("Give up what waits", danger = true, only = { row -> unsure.firstOrNull { "older/" + it.name == row.id }?.let { it.waiting > 0 } == true },
                        asks = { row -> unsure.first { "older/" + it.name == row.id }.let { "Give up the ${messages(it.waiting)} waiting under the name ${it.name}? ${given(it.waiting)}" } }) { row ->
                        giveUp(unsure.first { "older/" + it.name == row.id }.name, null, null)
                    })))))
        }
    }

    private fun messagesIn(chats: Int) = "$chats ${if (chats == 1) "chat" else "chats"}"

    /**
     * Ends the pair, or withdraws what was to become one. The question was asked of it as it stood, [paired] or not,
     * and the other manager may have agreed or gone since. So it is read again first, and what no longer stands as
     * it was asked about is left alone: a pair made meanwhile is not ended under a question about an invitation.
     */
    private suspend fun end(id: String, paired: Boolean) {
        val now = heard()
        said = now
        val state = stateOf(now, id)
        if (state != "ended" && (state == "active") != paired) throw IllegalStateException(if (paired) "It is no longer paired. Withdraw it instead." else "It is paired by now. End it instead.")
        settled({ ask("pairs/end", buildJsonObject { put("pair", id) }) }) { now -> if (stateOf(now, id) == "ended") null else "it stands as before. Do that again." }
    }
}
