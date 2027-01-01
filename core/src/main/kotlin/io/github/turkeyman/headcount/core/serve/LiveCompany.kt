package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.HireForm
import io.github.turkeyman.headcount.core.model.Account
import io.github.turkeyman.headcount.core.model.Changing
import io.github.turkeyman.headcount.core.model.DEFAULT_MODEL
import io.github.turkeyman.headcount.core.model.Effort
import io.github.turkeyman.headcount.core.model.Until
import io.github.turkeyman.headcount.core.model.wakesOn
import io.github.turkeyman.headcount.core.model.AccountOptions
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AgentContext
import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.ArticleChange
import io.github.turkeyman.headcount.core.model.ArticleVersion
import io.github.turkeyman.headcount.core.model.ArticleSummary
import io.github.turkeyman.headcount.core.model.AttentionItem
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Change
import io.github.turkeyman.headcount.core.model.Chat
import io.github.turkeyman.headcount.core.model.Decision
import io.github.turkeyman.headcount.core.model.ItemKind
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.LimitPart
import io.github.turkeyman.headcount.core.model.LimitWindow
import io.github.turkeyman.headcount.core.model.LogEntry
import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.MemoryOwner
import io.github.turkeyman.headcount.core.model.MemoryText
import io.github.turkeyman.headcount.core.model.Message
import io.github.turkeyman.headcount.core.model.ModelOption
import io.github.turkeyman.headcount.core.model.ModelInfo
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.Arriving
import io.github.turkeyman.headcount.core.model.RecordEntry
import io.github.turkeyman.headcount.core.model.movedOf
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.core.model.ReviewRound
import io.github.turkeyman.headcount.core.model.TicketLink
import io.github.turkeyman.headcount.core.model.CodeRef
import io.github.turkeyman.headcount.core.model.Linked
import io.github.turkeyman.headcount.core.model.ProofRun
import io.github.turkeyman.headcount.core.model.SignOff
import io.github.turkeyman.headcount.core.model.Spend
import io.github.turkeyman.headcount.core.TicketWork
import io.github.turkeyman.headcount.core.ChatPage
import io.github.turkeyman.headcount.core.ChatWork
import io.github.turkeyman.headcount.core.model.ChatAbout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.turkeyman.headcount.core.tagsOf
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.Turn
import io.github.turkeyman.headcount.core.model.Pool
import io.github.turkeyman.headcount.core.model.BlockedTicket
import io.github.turkeyman.headcount.core.model.ReasonCount
import io.github.turkeyman.headcount.core.model.SilentAgent
import io.github.turkeyman.headcount.core.model.StopWeek
import io.github.turkeyman.headcount.core.model.Stoppages
import io.github.turkeyman.headcount.core.model.Cost
import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.model.Fullness
import io.github.turkeyman.headcount.core.TeamWork
import io.github.turkeyman.headcount.core.model.SessionRef
import io.github.turkeyman.headcount.core.model.ToldItem
import io.github.turkeyman.headcount.core.model.noticeOf
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.gathered
import io.github.turkeyman.headcount.core.model.promptParts
import io.github.turkeyman.headcount.core.model.modelStrength
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.stopOf
import io.github.turkeyman.headcount.core.model.Pull
import io.github.turkeyman.headcount.core.model.PullTold
import io.github.turkeyman.headcount.core.model.pullId
import io.github.turkeyman.headcount.core.model.pullLabel
import io.github.turkeyman.headcount.core.model.pullNamed
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.TicketDetail
import io.github.turkeyman.headcount.core.model.TicketItem
import io.github.turkeyman.headcount.core.model.TicketSummary
import io.github.turkeyman.headcount.core.model.Warmth
import io.github.turkeyman.headcount.core.Further
import io.github.turkeyman.headcount.core.Written
import io.github.turkeyman.headcount.core.WrittenBatch
import io.github.turkeyman.headcount.core.lookFurther
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A few lines of text kept on the device for one person in one company, between runs of the app. */
interface Notebook {
    fun read(): String?
    fun write(text: String)
}

/**
 * A company on a Serve, read for the signed-in person.
 *
 * The picture is asked for again every few seconds while something is drawing it, and not at all otherwise.
 * When a round fails the last picture stays and [trouble] says why it is no longer current.
 *
 * Serve records a conversation as read when its messages are fetched, so opening a chat here marks it read, as it
 * does in the web client. Serve lists no unread count per conversation, so it is counted here: how many posts a chat
 * has now, less how many it had when it was last being read. Where the app gives it a notebook, what was read is
 * kept between runs; a chat met for the first time counts as read.
 *
 * What is kept between rounds is in `kept`, which the first read fills before anything draws.
 */
class LiveCompany private constructor(
    private val client: ServeClient,
    private val id: String?,
    override val name: String,
    override val me: Person,
    first: Snapshot,
    private val kept: Kept,
    scope: CoroutineScope,
    private val now: () -> Instant,
    private val zone: ZoneId,
) : Company {
    override val isSample = false

    private val problem = MutableStateFlow<String?>(null)
    override val trouble: StateFlow<String?> get() = problem

    private val images = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > 24 }

    override val snapshot: StateFlow<Snapshot> = flow {
        while (true) {
            delay(REFRESH_MS)
            try { emit(load()); problem.value = null }
            catch (e: CancellationException) { throw e }
            catch (e: SignInRequired) { problem.value = "Signed out. Sign in again." }
            catch (e: Exception) { problem.value = "Not current: " + (e.message ?: "Serve did not answer") }
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), first)

    private suspend fun load(): Snapshot {
        val state = client.read(id, "state").obj()
        // The plan of an account is told with the accounts and not with the state. It is asked for only where a bar could
        // be divided by it, and seldom. Where it cannot be read the bar is drawn whole: a plan read earlier may not be
        // the plan now, so it does not stand in for one that could not be read.
        if (state.list("accounts").any { fablePair(it.list("windows")) != null } && now().toEpochMilli() - (kept.plansAt ?: Long.MIN_VALUE / 2) >= PLANS_MS) {
            kept.plansAt = now().toEpochMilli()
            try {
                val told = client.read(id, "accounts")
                kept.plans = ((told as? JsonObject)?.list("accounts") ?: (told as? JsonArray).orEmpty().filterIsInstance<JsonObject>())
                    .associate { it.text("name") to ((it["usage"] as? JsonObject)?.get("plan") as? JsonPrimitive)?.takeIf { plan -> plan.isString }?.content }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { kept.plans = emptyMap() }
        }
        val accounts = state.list("accounts").map(::account)
        val decisions = state.list("decisions").filter { it.text("status") == "open" }
        kept.cards = decisions.associate { it.text("id") to it.text("card") }
        kept.admin = state.flag("server_admin")
        kept.hires = (state["worker_controls"] as? JsonPrimitive)?.content != "false"
        // Whether the company can be paired with others is asked as it opens, and again once the settings were asked for without it.
        if (kept.asksPairs && !pairs.offered) { kept.asksPairs = false; pairs.look() }
        // Articles change seldom, so they are asked for on the first round and every twelfth after.
        if (kept.round++ % 12 == 0) kept.articles = client.query(id, "search", buildJsonObject { put("in", buildJsonArray { add(JsonPrimitive("kb")) }); put("limit", 200) }).obj()
            .list("articles").map { ArticleSummary(it.text("ref").removePrefix("kb:"), it.text("title"), it.strings("tags"), it.text("updated_at")) }
        // What is there the first time starts as read, and so does an older chat that comes into the list later. A chat
        // made since has a higher number than any known before and starts unread; that of a decision does not, as the
        // decision itself waits on the reader.
        val newest = if (kept.seen.containsKey(STARTED)) kept.seen.keys.maxOf(::numberOf) else Int.MAX_VALUE
        val chats = client.read(id, "conversation-page?mode=mine&status=open&limit=100").obj().list("rows").map {
            val posts = it.int("messages")
            // One being read, or one that has lost posts, is read up to where it stands.
            val seen = kept.seen[it.text("id")] ?: if (numberOf(it.text("id")) > newest && it.text("kind") != "decision") 0 else posts
            kept.seen[it.text("id")] = if (seen > posts || it.text("id") in kept.reading) posts else seen
            if (it.text("id") in kept.reading) kept.readAt[it.text("id")] = now().toEpochMilli()
            Chat(it.text("id"), it.text("title"), it.strings("members").map { m -> m.removePrefix("@") },
                listOf(count(posts, "message"), ago(it.text("updated_at"))).joinToString(" · "), unread = posts - (kept.seen[it.text("id")] ?: posts), peer = it.flag("cross_company"))
        }
        // What is unread from a person is what is unread in the chat the two of them share.
        val mine = state.text("me")
        val direct = chats.filter { it.members.size == 2 && mine in it.members && !it.peer }.associate { chat -> chat.members.first { it != mine } to chat.unread }
        val tickets = (client.read(id, "tickets") as? JsonArray).orEmpty().map { summary(it.obj()) }
        // What a person has in hand is the ticket their session is on, then the tickets given to them that are under way.
        // A session that was not started from a ticket is on none, so without the second its holder would seem idle.
        val people = waking(state, people(state, accounts), accounts).map { p -> p.copy(unread = direct[p.handle] ?: 0, tickets = (p.tickets + tickets.filter { it.assignee == p.handle && it.status in UNDER_WAY }.map { it.id }).distinct()) }
        kept.seen.putIfAbsent(STARTED, 0)
        val inbox = (client.read(id, "inbox") as? JsonArray).orEmpty().map { it.obj() }.filter { it.int("read") == 0 }
        kept.keep()
        return Snapshot(
            me = mine,
            people = people,
            full = fullOf(state),
            stopped = state.value("stopped")?.content?.toIntOrNull(),
            unreadNotices = state.value("unread")?.content?.toIntOrNull(),
            roles = state.list("org").map { Pool(it.text("slug"), it.textOrNull("title") ?: it.text("slug")) },
            pools = state.list("org").filter { it.text("kind") == "worker" }.map { Pool(it.text("slug"), it.textOrNull("title") ?: it.text("slug")) },
            attention = decisions.map(::asked) + stopped(state, people) + notices(inbox),
            decisions = decisions.map { Decision(it.text("id"), it.text("from").removePrefix("@"), it.textOrNull("ticket"), it.text("question"), it.strings("options"),
                "for " + span(it.text("asked_at")), listOfNotNull(it.textOrNull("why_yours"), it.textOrNull("context")).joinToString("\n\n")) },
            chats = chats,
            met = kept.met.values.filter { one -> chats.none { it.id == one.id } },
            tickets = tickets,
            articles = kept.articles,
            // Each with how long ago GitHub was last read of its state, which is kept as the moment it was.
            pulls = synchronized(kept.pulls) { kept.pulls.values.toList() }.map { it.copy(read = it.read?.let(::ago)) },
            accounts = accounts,
            retired = state.list("staff").filter { it.text("status") == "retired" && it.text("kind") != "human" }
                .sortedWith(compareByDescending<JsonObject> { it.text("finished_at") }.thenByDescending { it.text("handle") })
                .map { s -> Person(s.text("handle"), s.textOrNull("display") ?: s.text("name"), s.list("positions").joinToString(", ") { it.text("title") }, PersonKind.Agent, AgentState.Retired, null,
                    doing = listOfNotNull(if (s.flag("admin_retired")) "Retired by a person" else "Finished", s.textOrNull("finished_at")?.let(::ago)).joinToString(" ")) },
            models = people.mapNotNull { p -> p.model?.let { (accounts.firstOrNull { a -> a.name == p.account }?.maker ?: "").let { maker -> ModelInfo(it, sign(it, maker), maker) } } }.distinctBy { it.name },
        )
    }

    // ----- the team -----

    /**
     * A change of model that waits for an agent's next turn, as Serve tells it with the agent's model. In a turn the
     * agent runs on what it has, and is shown so, with what it changes to beside it. At any other time it is shown as
     * it will wake, with what it has until then. Older servers tell none, and all is as it was.
     */
    private fun waking(state: JsonObject, people: List<Person>, accounts: List<Account>): List<Person> {
        val told = state.list("staff").associateBy { it.text("handle") }
        return people.map { p ->
            val staff = told[p.handle]?.takeIf { p.kind == PersonKind.Agent } ?: return@map p
            val next = wakesOn((staff["model"] as? JsonObject)?.get("pending")) ?: return@map p
            if (staff.text("state") in IN_A_TURN) p.copy(changing = Changing(next.name, next.account))
            // What it has until then is on the account the server names for it, where it names one: the first account of its
            // maker need not be the one.
            // Whose it is comes from the account it goes to, or else from what the server says runs it: that account may be
            // left to a default, or not be among those known here. It is kept with this agent, as a model left to a default
            // has one name whoever makes it.
            else (next.name ?: DEFAULT_MODEL).let { name ->
                val maker = accounts.firstOrNull { it.name == next.account }?.maker ?: next.runtime?.let { MAKERS[it] }.orEmpty()
                p.copy(model = name, account = next.account, effort = next.effort?.let { told -> Effort.entries.firstOrNull { it.name.equals(told, ignoreCase = true) } },
                    until = Until(p.model, staff.textOrNull("account") ?: p.account, staff.textOrNull("effort")), wakes = ModelInfo(name, sign(name, maker), maker))
            }
        }
    }

    /** How many agents work, in words, while the server can run no more. A server that runs no agents, or an older one, does not say how many it can run. */
    private fun fullOf(state: JsonObject): String? = (state["places"] as? JsonObject)?.takeIf { it.value("of") != null && it.int("taken") >= it.int("of") }?.let { "${it.int("taken")} of ${it.int("of")} agents working" }

    private fun people(state: JsonObject, accounts: List<Account>): List<Person> {
        val full = fullOf(state)
        val staff = state.list("staff").filter { it.text("status") != "retired" }
        val mine = state.text("me")
        val above = state.list("org").associate { it.text("slug") to it.textOrNull("reports_to") }
        val holders = staff.flatMap { s -> s.list("positions").map { it.text("slug") to s.text("handle") } }.groupBy({ it.first }, { it.second })
        val providers = state.list("accounts").associate { it.text("name") to it.text("provider") }
        // The session of one its provider stopped is told on the agent or among what waits on the reader.
        val stops = state.list("provider_stops").associate { it.text("staff").removePrefix("@") to stopOf(it) }

        // Whoever holds the nearest position above that anyone holds. Someone with nobody above is put under the
        // reader, so that everyone in the company can be found in the reader's team.
        fun manager(person: JsonObject): String? {
            val handle = person.text("handle")
            var slug = person.list("positions").firstOrNull()?.text("slug")?.let { above[it] }
            repeat(above.size + 1) {
                val at = slug ?: return@repeat
                holders[at]?.firstOrNull { it != handle }?.let { return it }
                slug = above[at]
            }
            return mine.takeIf { it != handle }
        }

        return staff.map { s ->
            val human = s.text("kind") == "human"
            val model = (s["model"] as? JsonObject)
            val runtime = model?.textOrNull("runtime")
            val stop = if (human || s.text("state") != "flagged") null
                else stopOf(s["provider_stop"]).let { told -> told.copy(session = told.session ?: stops[s.text("handle")]?.session, since = told.at?.let(::ago)) }
            Person(
                handle = s.text("handle"),
                name = s.textOrNull("display") ?: s.text("name"),
                role = s.list("positions").joinToString(", ") { it.text("title") },
                kind = if (human) PersonKind.Human else PersonKind.Agent,
                state = if (human) AgentState.Human else when (s.text("state")) {
                    "queued" -> if (full == null) AgentState.Working else AgentState.Crowded
                    "working" -> AgentState.Working
                    "needs_input" -> AgentState.NeedsInput
                    "failed" -> AgentState.Failed
                    "flagged" -> AgentState.Flagged
                    "paused", "pausing", "held" -> AgentState.Paused
                    "stopped" -> AgentState.Stopped
                    else -> AgentState.Sleeping
                },
                pool = s.list("positions").firstOrNull { it.text("kind") == "worker" }?.text("slug"),
                live = s.flag("live"),
                pausing = s.text("state") == "pausing",
                held = s.text("state") == "held",
                stop = stop,
                reportsTo = manager(s),
                account = accounts.firstOrNull { providers[it.name] == runtime }?.name,
                model = model?.textOrNull("name"),
                doing = (s["start_error"] as? JsonObject)?.textOrNull("reason") ?: stop?.says ?: full?.takeIf { !human && s.text("state") == "queued" }?.let { "Waiting for a free place ($it)" } ?: s.textOrNull("now") ?: s.textOrNull("ticket_title"),
                tickets = listOfNotNull(s.textOrNull("ticket")),
                prs = s.list("pr_links").map { link ->
                    pullFrom(link.textOrNull("url"), link.text("number"), link.textOrNull("label"), null, if (link.flag("stale")) "unknown" else link.textOrNull("state"), s.textOrNull("ticket"), link.value("age_seconds")?.content?.toDoubleOrNull())
                },
                warmth = (s["warmth"] as? JsonObject)?.let {
                    when (it.text("state")) { "warm" -> Warmth.Warm; "cold" -> Warmth.Cold; "none" -> Warmth.None; "unknown" -> Warmth.Unknown; else -> Warmth.Unsure }
                },
                // An answer by another model for one turn changes nothing after it: it is told in the record, not of the agent.
                moved = if (human) null else movedOf(s["model_moved"])?.takeUnless { it.turn },
            )
        }
    }

    /** The two limits of an account that one bar can show together, where it has both and they reset together: the week's and Fable's. */
    private fun fablePair(windows: List<JsonObject>): Pair<JsonObject, JsonObject>? {
        fun told(w: JsonObject) = (w["used_pct"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull() != null
        val week = windows.firstOrNull { it.text("key") == "claude:seven_day" }?.takeIf(::told) ?: return null
        val fable = windows.firstOrNull { FABLE_KEY.containsMatchIn(it.text("key")) }?.takeIf(::told) ?: return null
        val ends = instant(week.text("resets_at")) ?: return null
        val other = instant(fable.text("resets_at")) ?: return null
        return (week to fable).takeIf { kotlin.math.abs(Duration.between(ends, other).toMillis()) <= RESET_TOGETHER_MS }
    }

    /**
     * How much of the weekly limit Fable used, in points of that limit and never more than was used of it. Null where
     * that cannot be worked out: where the two limits are not both told and resetting together, or on any plan but the
     * one Serve tells as "max". A plan told by another name, be it one of Max, is not known to keep the half.
     */
    private fun fableOfWeek(windows: List<JsonObject>, plan: String?): Double? {
        val (week, fable) = (if (plan == "max") fablePair(windows) else null) ?: return null
        return (fable.double("used_pct") * FABLE_OF_WEEK).coerceAtMost(week.double("used_pct")).coerceAtLeast(0.0)
    }

    private fun account(a: JsonObject): Account = limitsOf(a, fableOfWeek(a.list("windows"), kept.plans[a.text("name")]))

    private fun limitsOf(a: JsonObject, fable: Double?): Account = Account(a.text("name"), MAKERS[a.text("provider")] ?: a.text("provider"), a.list("windows").map { w ->
        val left = try { Duration.between(now(), OffsetDateTime.parse(w.text("resets_at")).toInstant()) } catch (_: Exception) { null }
        val whole = w.long("duration_ms")
        // Serve gives a length only to a limit that runs with time.
        val elapsed = if (left == null || whole <= 0) null else (100 - left.toMillis() * 100 / whole).toInt().coerceIn(0, 100)
        val label = w.text("label")
        val used = Math.round(w.double("used_pct")).toInt()
        LimitWindow(label, label.replace("-hour", "h").replace("Weekly", "wk").replace("weekly", "wk"), used, elapsed, left?.let(::words) ?: "",
            if (fable != null && w.text("key") == "claude:seven_day") LimitPart("Fable", minOf(used, Math.round(fable).toInt()), fable) else null)
    })

    /** The sign drawn for a model: its family where the name gives one, otherwise its maker's usual one. */
    private fun sign(model: String, maker: String): String =
        SIGNS.firstOrNull { model.contains(it, ignoreCase = true) } ?: when (maker) { "OpenAI" -> "sol"; "Google" -> "carbon"; else -> "sonnet" }

    // ----- what waits on the reader -----

    /** Those a provider stopped who answer to the reader: each waits for a person, and leads to the agent's chat. */
    private fun stopped(state: JsonObject, people: List<Person>): List<AttentionItem> = state.list("provider_stops").mapNotNull { one ->
        val who = (one["staff"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.removePrefix("@")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val stop = stopOf(one)
        who to AttentionItem(AttentionKind.Stop, Address.chatWith(who), who, "${people.firstOrNull { it.handle == who }?.name ?: who} was stopped by ${stop.provider ?: "its provider"}",
            listOfNotNull(stop.doing, stop.at?.let(::ago)).joinToString(" · ").ifEmpty { "This may be a false alarm" })
    }.toMap().values.toList()

    private fun asked(d: JsonObject) = AttentionItem(if (d.text("kind") == "assistance") AttentionKind.Help else AttentionKind.Decision, Address.decision(d.text("id")),
        d.text("from").removePrefix("@"), d.text("question"), listOfNotNull("Asked ${ago(d.text("asked_at"))}", d.textOrNull("ticket")).joinToString(" · "))

    /**
     * Unread notices, newest first, one row for each thing they are about. A notice names what it is about in its
     * text; one that names nothing has nowhere to lead and is left to the web client's inbox.
     */
    private fun notices(unread: List<JsonObject>): List<AttentionItem> {
        class Row(val kind: AttentionKind, val address: Address, val who: String, val title: String, val at: String, var count: Int = 1)
        val rows = LinkedHashMap<String, Row>()
        for (n in unread) {
            val body = n.text("body")
            val posted = POSTED.find(body)
            // Serve keeps a notice of a post until all notices are cleared at once, so one for a chat read since is left out here.
            if (posted != null && (instant(n.text("created_at"))?.toEpochMilli() ?: Long.MAX_VALUE) <= (kept.readAt[posted.groupValues[2]] ?: 0L)) continue
            val row = if (posted != null) Row(AttentionKind.Chat, Address.chat(posted.groupValues[2]), posted.groupValues[1], posted.groupValues[3].ifEmpty { posted.groupValues[2] }, n.text("created_at"))
            else {
                val address = REFERENCE.find(body)?.let { Address.ofRef(it.value) } ?: continue
                Row(AttentionKind.Notice, address, ACTOR.find(body)?.groupValues?.get(1).orEmpty(), body.lineSequence().first().take(140), n.text("created_at"))
            }
            rows[row.address.key + row.kind]?.let { it.count++ } ?: rows.put(row.address.key + row.kind, row)
        }
        return rows.values.map { AttentionItem(it.kind, it.address, it.who, it.title, (if (it.kind == AttentionKind.Chat) count(it.count, "new message") else if (it.count > 1) "${it.count} notices" else "Notice") + " · " + ago(it.at)) }
    }

    // ----- conversations -----

    /** The conversation an address names. A chat with a person is the one the two of them share, if there is one. */
    private suspend fun conversation(address: Address): String? =
        address.handle?.let { client.read(id, "staff/$it").obj().textOrNull("dm") } ?: address.id.takeIf { address.handle == null }

    /** Posts as Serve gives them. One from another company names its author company first, "@design:alex". */
    private fun posts(conversation: JsonObject): List<Message> = conversation.list("messages").map {
        Message(it.long("id"), it.text("author").removePrefix("@"), clock(it.text("at")), it.text("body"), afar = ':' in it.text("author"))
    }

    override fun talk(address: Address): Flow<Talk> = flow {
        var reading: String? = null
        try {
            emitAll(watching {
                val chat = conversation(address.whole) ?: return@watching Talk()
                val first = reading == null
                if (first) { reading = chat; kept.reading += chat }
                kept.readAt[chat] = now().toEpochMilli()
                // Opening a chat is written down at once; what is read after that is written with the next round.
                if (first) kept.keep()
                val read = client.read(id, "conversation/$chat").obj()
                val members = read.strings("members").map { it.removePrefix("@") }
                // A chat that is not among the open ones the reader is in is known by its name once it has been read.
                kept.met[chat] = Chat(chat, read.text("title"), members, "", peer = read.flag("cross_company"))
                // Each thing said of sending to another company is taken only in the shape it is sent in; anything else is as if unsaid.
                val said = { key: String -> (read[key] as? JsonPrimitive)?.takeIf { it !is JsonNull } }
                Talk(posts(read), read.flag("cross_company"), read.textOrNull("delivery"),
                    ChatAbout(read.text("title"), read.text("agenda"), read.strings("tags"), members, read.text("status") == "concluded", read.text("summary")),
                    sending = said("sending")?.takeIf { it.isString }?.content?.takeIf { it in SENDING },
                    refused = said("refused")?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() },
                    waiting = said("waiting")?.takeIf { !it.isString }?.content?.toIntOrNull()?.takeIf { it >= 0 },
                    certain = said("certain")?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull())
            })
        } finally { reading?.let { kept.reading -= it } }
    }

    override suspend fun talkAround(address: Address, post: String): List<Message> {
        val chat = conversation(address.whole) ?: throw ServeRefused("There is no chat with them yet.", 404)
        return posts(client.read(id, "conversation/$chat?around_id=$post&before=8&after=8").obj())
    }

    /** Asks again every few seconds while collected, and gives what was read only when it differs. */
    private fun <T> watching(every: Long = MESSAGES_MS, read: suspend () -> T): Flow<T> = flow {
        var given = false
        var last: T? = null
        while (true) {
            try { read().let { if (!given || it != last) { emit(it); last = it; given = true } } }
            catch (e: CancellationException) { throw e } catch (_: Exception) { /* The next round asks again; what is shown stays. */ }
            delay(every)
        }
    }

    override fun session(handle: String, chosen: String?): Flow<SessionRecord?> = watching {
        val person = client.read(id, "staff/$handle").obj()
        val rows = person.list("sessions")
        val active = (person["active"] as? JsonObject)?.textOrNull("session")
        val row = rows.firstOrNull { it.text("id") == chosen } ?: rows.firstOrNull { it.text("id") == active } ?: rows.firstOrNull() ?: return@watching null
        val record = client.read(id, "session/${row.text("id")}/record?tail=300").obj()
        // A Serve from before notices could be listed has none to give; the session reads the same without them.
        val notices = try { client.read(id, "session/${row.text("id")}/notices?limit=50") as? JsonObject } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        recordOf(row, rows, record, notices)
    }

    override suspend fun sessionRead(handle: String, id: String): SessionRecord {
        val rows = client.read(this.id, "staff/$handle").obj().list("sessions")
        val row = rows.firstOrNull { it.text("id") == id } ?: throw ServeRefused("That session is no longer listed.", 404)
        return recordOf(row, rows, client.read(this.id, "session/$id/record?tail=300").obj(), null)
    }

    /** The move to another model that an entry of a record tells of, where it is one that does. One that is not well formed is left to be read as any entry of a kind not known. */
    private fun moveIn(entry: JsonObject) = if (entry.text("kind") == "model_moved") movedOf(entry) else null

    private fun recordOf(row: JsonObject, rows: List<JsonObject>, record: JsonObject, notices: JsonObject?): SessionRecord {
        val status = { one: JsonObject -> one.text("status").let { if (it == "running") "working" else it } }
        val saved = record.list("entries").map { RecordEntry(it.text("n"), it.text("kind"), it.textOrNull("role"), it.textOrNull("name"), it.text("text"), moved = moveIn(it)) }
        // A turn still running is read apart from what is saved, and follows it: its entries are known by their own keys.
        val live = record["live"] as? JsonObject
        val running = live?.list("entries").orEmpty().map { RecordEntry("live:" + it.text("key"), it.text("kind"), it.textOrNull("role"), it.textOrNull("name"), it.text("text"), live = true, cut = it.flag("truncated"), moved = moveIn(it)) }
        // What the record does not show yet: a notice still waiting for the agent, and one it has taken that is not
        // written down yet. Some programs never say where a notice landed; one taken long ago is in the record already.
        val arriving = notices?.list("notices").orEmpty().filter { one ->
            one.text("state") == "waiting" || (one.value("entry") == null && one.value("live_key") == null && !one.flag("compacted")
                && (instant(one.text("received_at"))?.let { Duration.between(it, now()).toMillis() < 120_000 } ?: false))
        }.map { one ->
            val typed = one.text("kind") == "typed"
            Arriving(one.text("id"), if (typed) ToldItem.Typed(one.textOrNull("from"), one.text("text")) else noticeOf((if (one.flag("urgent")) "(URGENT) " else "") + one.text("text")), one.text("state") == "waiting")
        }
        return SessionRecord(
            row.text("id"), status(row), row.int("turns"), record.int("total"), saved.size, gathered(saved + running),
            cost = row.double("cost_usd").takeIf { it > 0 }?.let { "$" + String.format(java.util.Locale.ROOT, "%.2f", it) }, ticket = row.textOrNull("ticket"), model = row.textOrNull("model"),
            began = row.textOrNull("created_at")?.let(::ago), underWay = live?.int("omitted"), arriving = arriving, arrivingMore = notices?.flag("more") ?: false,
            others = rows.map { one -> SessionRef(one.text("id"), listOfNotNull(one.text("id"), status(one), one.textOrNull("ticket"), "imported".takeIf { one.flag("imported") }).joinToString(" · ")) },
        )
    }

    override fun activity(handle: String): Flow<List<LogEntry>> = watching {
        client.read(id, "staff/$handle/activity").obj().list("events").map { LogEntry(clock(it.text("at")), "", it.text("summary")) }
    }

    override fun context(handle: String): Flow<AgentContext> = watching(CONTEXT_MS) {
        val person = client.read(id, "staff/$handle").obj()
        val held = person["context"] as? JsonObject
        fun notes(owner: JsonObject, key: String, scope: String, from: String) = owner.list(key).map { Memory(scope, from, it.text("key"), it.text("summary")) }
        AgentContext(promptParts(person.text("system_prompt")), held?.let {
            notes(it, "personal", "Personal", "@$handle") +
                it.list("positions").flatMap { p -> notes(p, "notes", "Role: " + p.text("title"), p.text("slug")) } +
                it.list("projects").flatMap { p -> notes(p, "notes", "Project: " + p.text("name"), "P:" + p.text("slug")) }
        }.orEmpty(), held?.let {
            listOf(MemoryOwner("Personal", "@$handle")) + it.list("positions").map { p -> MemoryOwner("Role: " + p.text("title"), p.text("slug")) } +
                it.list("projects").map { p -> MemoryOwner("Project: " + p.text("name"), "P:" + p.text("slug")) }
        }.orEmpty())
    }

    override suspend fun memoryNames(owner: String): List<String> = client.read(id, "memory?scope=${escaped(owner)}").obj().list("entries").map { it.text("key") }

    override suspend fun remember(owner: String, key: String, text: String, summary: String, was: String?) {
        client.run(id, "context_set", buildJsonObject { put("scope", owner); put("key", key); put("value", text); put("summary", summary); put("expected_updated_at", was.orEmpty()) })
    }

    override suspend fun forget(memory: Memory) { client.run(id, "context_delete", buildJsonObject { put("scope", memory.from); put("key", memory.key) }) }

    override suspend fun memory(memory: Memory): MemoryText {
        val read = client.read(id, "memory?scope=${escaped(memory.from)}&key=${escaped(memory.key)}").obj()
        return MemoryText(read.text("value"), ago(read.text("updated_at")), read.text("updated_by").removePrefix("@"), read.text("updated_at"), read.text("summary"))
    }

    override suspend fun tell(handle: String, text: String) {
        val session = (client.read(id, "staff/$handle").obj()["active"] as? JsonObject)?.textOrNull("session") ?: throw ServeRefused("There is no live session to type into.", 409)
        client.run(id, "session_input", buildJsonObject { put("session", session); put("text", text) })
    }

    override suspend fun image(id: String): ByteArray? = synchronized(images) { images[id] } ?: try {
        client.file(this.id, "attachment/$id").also { synchronized(images) { images[id] = it } }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    override suspend fun running(handle: String): Running {
        val detail = client.read(id, "staff/$handle").obj()
        val options = client.read(id, "model-options").obj()
        // What each account's maker says of its models, for the default effort of each; only a manager may read it.
        val catalogue = try { client.read(id, "accounts").obj().list("accounts") } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        val active = detail["active"] as? JsonObject
        val resolved = detail["resolved"] as? JsonObject
        val effortNow = active?.get("effort") as? JsonObject
        // One whose session failed when its provider stopped it has none alive to change: another model goes with the ask to
        // go on. What is chosen is told apart from what that session ran on, which need not be what is saved for the agent.
        val stop = snapshot.value.person(handle)?.stop
        val failed = if (active != null) null else stop?.session
        val ran = failed?.let { session -> detail.list("sessions").firstOrNull { it.text("id") == session } }?.takeIf { it.textOrNull("model") != null }
        val account = if (active != null) active.textOrNull("account") else if (ran != null) ran.textOrNull("account") else resolved?.textOrNull("account")
        val model = if (active != null) active.textOrNull("model") else if (ran != null) ran.textOrNull("model") else resolved?.textOrNull("model")
        val effort = if (active != null) effortNow?.textOrNull("value") else if (ran != null) (ran["effort"] as? JsonObject)?.textOrNull("value") else detail.textOrNull("effort")
        val usualOf = { on: String, id: String ->
            catalogue.firstOrNull { it.text("name") == on }?.let { it["usage"] as? JsonObject }?.list("models")?.firstOrNull { it.text("id") == id }?.textOrNull("default_effort")
                ?: effortNow?.textOrNull("default_effort").takeIf { on == account && id == model }
        }
        val known = snapshot.value.accounts.associateBy { it.name }
        val models = options.list("models")
        val names = (known.keys + models.flatMap { it.strings("accounts") }).distinct().filter { name -> models.any { name in it.strings("accounts") } }
        val switching = detail.list("sessions").firstOrNull { it.text("id") == active?.textOrNull("session") }?.get("switching") as? JsonObject
        val target = { to: JsonObject -> (to.textOrNull("model") ?: "its default model") + (to.textOrNull("account")?.let { " on $it" } ?: "") }
        // A live session of one that was stopped is changed only where the server names that very session as the stopped one.
        return Running(
            active?.textOrNull("session")?.takeIf { stop == null || it == stop.session }, account, model, effort,
            names.map { name ->
                val offered = models.filter { name in it.strings("accounts") }
                AccountOptions(name, known[name]?.maker ?: MAKERS[offered.first().text("provider")] ?: offered.first().text("provider"), known[name]?.fullest?.used,
                    offered.sortedWith(compareByDescending<JsonObject> { modelStrength(it.text("id")) }.thenByDescending { it.text("id") }).map { m ->
                        val uses = m.int("uses"); val current = name == account && m.text("id") == model
                        ModelOption(m.text("id"), m.textOrNull("name") ?: m.text("id"), if (uses > 0) "$uses ${if (uses == 1) "turn" else "turns"} this week" else "", uses == 0 && !current,
                            (m["effort_by_account"] as? JsonObject)?.strings(name).orEmpty(), usualOf(name, m.text("id")))
                    })
            },
            (switching?.get("pending") as? JsonObject)?.let { "A swap to ${target(it)} is queued for its next turn." }
                ?: (switching?.get("handover") as? JsonObject)?.let { "A handover to ${target(it)} is waiting for the agent's brief." },
            (options["agy_same_sign_in"] as? JsonObject)?.strings(account.orEmpty()).orEmpty().toSet(),
            stopped = stop != null, goesOn = failed,
        )
    }

    override suspend fun runOn(handle: String, from: Running, account: String, model: String, effort: String?, handover: Boolean) {
        val session = from.session
        val goesOn = from.goesOn
        // One that was stopped has nothing to go on with where the server names no session as stopped, or one other than
        // the one alive. Its saved choice is not what was asked for, and a session not known to be the stopped one is left alone.
        if (from.stopped && session == null && goesOn == null) throw ServeRefused(UNNAMED_STOP, 409)
        if (goesOn != null) client.post(id, "session/${escaped(goesOn)}/continue", buildJsonObject { put("model", model); put("account", account); if (effort != null) put("effort", effort) })
        else if (session == null) client.run(id, "staff_set", buildJsonObject { put("handle", handle); put("model", model); put("account", account); put("effort", effort) })
        else if (account == from.account && model == from.model) client.run(id, "session_effort", buildJsonObject {
            put("session", session); put("effort", effort); putJsonObject("expected") { put("model", from.model); put("account", from.account) }
        })
        else client.run(id, if (handover && from.change(account, model, effort).kind == Change.Kind.Choose) "session_handover" else "session_switch",
            buildJsonObject { put("session", session); put("model", model); put("account", account); if (effort != null) put("effort", effort) })
    }

    override suspend fun cancelQueued(handle: String) {
        val session = (client.read(id, "staff/$handle").obj()["active"] as? JsonObject)?.textOrNull("session") ?: return
        client.run(id, "session_switch", buildJsonObject { put("session", session); put("cancel", true) })
    }

    /** One at a time for each person: a first message opens their chat, and a second sent before that is known would open another. */
    private val firsts = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    override suspend fun post(address: Address, text: String, pictures: List<Picture>) {
        val images = buildJsonArray { for (one in pictures) add(buildJsonObject { put("name", one.name); put("data", one.data) }) }
        suspend fun send() {
            val conversation = conversation(address.whole)
            if (conversation != null) client.run(id, "conv_post", buildJsonObject { put("conversation", conversation); put("message", text); if (pictures.isNotEmpty()) put("images", images) })
            else client.run(id, "conv_open", buildJsonObject {
                put("members", buildJsonArray { add(JsonPrimitive(address.handle ?: throw ServeRefused("No such conversation.", 404))) }); put("message", text); if (pictures.isNotEmpty()) put("images", images)
            })
        }
        address.whole.handle?.let { firsts.getOrPut(it) { Mutex() }.withLock { send() } } ?: send()
    }

    override val chatWork = object : ChatWork {
        private fun names(values: List<String>) = buildJsonArray { for (one in values) add(JsonPrimitive(one)) }

        override suspend fun open(members: List<String>, title: String, message: String, agenda: String, tags: List<String>): String? {
            val said = client.run(id, "conv_open", buildJsonObject {
                put("members", names(members))
                if (title.isNotEmpty()) put("title", title); if (message.isNotEmpty()) put("message", message); if (agenda.isNotEmpty()) put("agenda", agenda); if (tags.isNotEmpty()) put("tags", names(tags))
            })
            return (said as? JsonPrimitive)?.content?.let { Regex("C-\\d+").find(it)?.value }
        }

        override suspend fun add(chat: String, people: List<String>) { client.run(id, "conv_invite", buildJsonObject { put("conversation", chat); put("members", names(people)) }) }

        override suspend fun edit(chat: String, title: String?, agenda: String?, tags: List<String>?) {
            client.run(id, "conv_edit", buildJsonObject { put("conversation", chat); title?.let { put("title", it) }; agenda?.let { put("agenda", it) }; tags?.let { put("tags", names(it)) } })
        }

        override suspend fun conclude(chat: String, summary: String) { client.run(id, "conv_conclude", buildJsonObject { put("conversation", chat); put("summary", summary) }) }
    }

    override suspend fun concluded(after: String?): ChatPage {
        val page = client.read(id, "conversation-page?mode=mine&status=concluded&limit=40" + (after?.let { "&cursor=" + escaped(it) } ?: "")).obj()
        return ChatPage(page.list("rows").map { Chat(it.text("id"), it.text("title"), it.strings("members").map { m -> m.removePrefix("@") }, it.text("summary"), peer = it.flag("cross_company")) },
            page.textOrNull("nextCursor")?.takeIf { page.flag("hasMore") })
    }

    override fun hire(first: Boolean): HireForm? = if (kept.hires) HireForm(Hiring(client, id, me.handle), first) else null
    /** The page on other companies, which only a server that pairs companies has, and only for who manages this one. */
    private val pairs: Pairs get() = kept.pairs ?: Pairs({ client.read(id, "pairs") }, { path, body -> client.post(id, path, body) }, id, { now().toEpochMilli() }, zone).also { kept.pairs = it }

    override fun settings(): List<SettingsPage> {
        val pages = liveSettings(client, id, name, kept.admin, now, zone)
        if (!pairs.offered) { kept.asksPairs = true; return pages }
        // It stands last among the company's own pages, before the server's.
        val after = pages.indexOfLast { it.scope == "Company" } + 1
        return pages.take(after) + pairs.page + pages.drop(after)
    }
    override suspend fun mayRaise(): Boolean = kept.admin && mayRaiseLimit { path, body -> client.ask(path, body) }

    override suspend fun stoppages(): Stoppages {
        val given = client.read(id, "stoppages").obj()
        // The reasons Serve knows, in the order a chart draws them; one that is not known here goes by the name Serve gives it.
        val known = given.list("categories").map { it.text("category") }
        val order = REASONS.keys.filter { it in known } + known.filter { it !in REASONS }
        fun words(category: String) = REASONS[category] ?: category
        fun tally(row: JsonObject?, reason: String) = ReasonCount(reason, row?.int("week") ?: 0, row?.int("total") ?: 0)
        // A week in which nobody stopped is not among those given, and stands as an empty one.
        val weeks = given.list("weekly").mapNotNull { week -> try { java.time.LocalDate.parse(week.text("week")) } catch (_: Exception) { null }?.let { it to week.list("counts") } }.toMap()
        val last = weeks.keys.maxOrNull()
        val first = last?.let { maxOf(weeks.keys.min(), it.minusWeeks(STOP_WEEKS - 1L)) }
        return Stoppages(
            blocked = given.list("blocked").map { BlockedTicket(it.text("ticket"), it.text("title"), it.textOrNull("reason") ?: it.textOrNull("now"), it.textOrNull("resolve"), it.textOrNull("assignee")?.removePrefix("@"), ago(it.text("since"))) },
            silent = given.list("silent").map { SilentAgent(it.text("who").removePrefix("@"), it.textOrNull("ticket"), it.textOrNull("title"), it.textOrNull("owner")?.removePrefix("@"), ago(it.text("since"))) },
            reasons = order.map { category -> tally(given.list("counts").firstOrNull { it.text("category") == category }, words(category)) },
            others = given.list("otherReasons").map { tally(it, it.text("reason")) },
            weeks = if (first == null || last == null) emptyList() else generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.map { at ->
                StopWeek(at.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)), weeks[at].orEmpty().filter { it.int("count") > 0 }.associate { words(it.text("category")) to it.int("count") })
            }.toList(),
            asked = tally(given["nudges"] as? JsonObject, ""), unanswered = tally(given["silents"] as? JsonObject, ""))
    }

    // An answer that is no list is not an empty list: it is not understood, and what was listed before stays.
    override suspend fun notices(): List<Notice> = (client.read(id, "inbox") as? JsonArray ?: throw ServeUnavailable("Serve sent something this app does not understand.")).filterIsInstance<JsonObject>().map { one ->
        Notice(one.text("id"), one.text("body"), ago(one.text("created_at")), clock(one.text("created_at")), one.flag("read"), one.flag("urgent"), one.text("type") == "notice.broadcast", one.flag("cross_company"),
            (one["origin"] as? JsonObject)?.takeIf { it.text("type") == "conversation" }?.let { "C-" + it.text("id") })
    }

    override suspend fun readNotices() { client.post(id, "inbox/read") }

    override suspend fun announce(message: String, recipients: List<String>, delivery: String, ticket: String?) {
        client.run(id, "broadcast_notice", buildJsonObject { put("message", message); put("recipients", buildJsonArray { recipients.forEach { add(JsonPrimitive(it)) } }); put("delivery", delivery); if (ticket != null) put("ticket", ticket) })
    }

    override suspend fun cost(of: String, span: String): Cost = costOf(client.read(id, burnPath(of, span)).obj(), zone)

    override suspend fun fullness(account: String): Fullness =
        fullnessOf(client.read(id, "accounts/" + java.net.URLEncoder.encode(account, "UTF-8").replace("+", "%20") + "/history").obj(), now(), zone)

    override suspend fun goneAccounts(): List<Fullness> = (client.read(id, "usage-history") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map { fullnessOf(it, now(), zone) }

    override val teamWork = object : TeamWork {
        override suspend fun models(): List<Triple<String, String, String>> = client.read(id, "model-options").obj().list("models")
            .sortedWith(compareByDescending<JsonObject> { modelStrength(it.text("id")) }.thenByDescending { it.text("id") })
            .flatMap { model -> model.strings("accounts").map { Triple(it, model.text("id"), model.textOrNull("name") ?: model.text("id")) } }

        override suspend fun handOver(handle: String, to: String, note: String) {
            client.run(id, "staff_handover", buildJsonObject { put("handle", handle); put("to", to); if (note.isNotEmpty()) put("note", note) })
        }

        override suspend fun start(position: String, ticket: String?, brief: String, account: String?, model: String?, effort: String?): String? {
            val said = client.run(id, "worker_spawn", buildJsonObject {
                put("position", position)
                ticket?.let { put("ticket", it) }; if (brief.isNotEmpty()) put("brief", brief)
                if (account != null && model != null) { put("account", account); put("model", model) }
                effort?.let { put("effort", it) }
            })
            return (said as? JsonObject)?.textOrNull("worker")?.removePrefix("@")
        }
    }

    override fun turn(handle: String): Flow<Turn?> = watching {
        val detail = client.read(id, "staff/$handle").obj()
        val live = (detail["active"] as? JsonObject)?.textOrNull("session")
        detail.list("sessions").firstOrNull { live != null && it.text("id") == live && it.text("status") == "running" }
            ?.let { Turn("$live:${it.int("turns")}", handle, live!!, it.int("turns"), it.flag("interrupting")) }
    }

    // The turns asked to stop from here: one request for a turn, however many views ask and however long Serve takes
    // to say that the turn is stopping. Each holds how its request came out, and one who asks while it is still on
    // its way gets that same outcome, not a word that it was taken up. A turn's key is never another's, so one that
    // was taken up is kept; one that was refused, or whose answer never came, is let go and can be asked again.
    private val stops = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    override suspend fun stop(turn: Turn) {
        val mine = CompletableDeferred<Unit>()
        stops.putIfAbsent(turn.key, mine)?.let { return it.await() }
        try {
            client.run(id, "session_interrupt", buildJsonObject { put("session", turn.session); put("expected_turns", turn.turns) })
            mine.complete(Unit)
        } catch (e: Exception) {
            stops.remove(turn.key, mine)
            // The one who asked first may have left; to the others that is an answer that never came.
            mine.completeExceptionally(if (e is CancellationException) ServeUnavailable("The one who asked for the stop left before the answer came.") else e)
            throw e
        }
    }

    override fun isStopping(turn: Turn): Boolean = turn.stopping || stops[turn.key]?.let { it.isCompleted && !it.isCancelled } == true

    override suspend fun goOn(handle: String): String {
        // Only the session the server names as the stopped one is asked: any other of the agent's may have nothing to do with it.
        val session = snapshot.value.person(handle)?.stop?.session ?: throw ServeRefused(UNNAMED_STOP, 409)
        return ((client.post(id, "session/${escaped(session)}/continue") as? JsonObject)?.get("told") as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    }

    override suspend fun pause(handle: String, paused: Boolean, now: Boolean) {
        client.run(id, "staff_pause", buildJsonObject { put("handle", handle); put("paused", paused); if (now) put("now", true) })
    }

    override suspend fun retire(handle: String) { client.run(id, "staff_retire", buildJsonObject { put("handle", handle) }) }

    override suspend fun restore(handle: String) { client.run(id, "staff_restore", buildJsonObject { put("handle", handle) }) }

    override suspend fun remove(handle: String): List<String> {
        val done = client.run(id, "staff_delete", buildJsonObject { put("handle", handle) }) as? JsonObject ?: return emptyList()
        return done.strings("files_failed") + done.strings("native_unresolved")
    }

    override suspend fun answer(decision: String, choice: Int, note: String) {
        client.run(id, "decision_answer", buildJsonObject {
            put("request", decision); put("choice", ('a' + choice).toString())
            if (note.isNotBlank()) put("answer", note)
            put("expected_card", kept.cards[decision] ?: throw ServeRefused("This decision changed. Read it again before answering.", 409))
        })
    }

    /** Nothing to do: Serve marked the conversation read when its messages were fetched. */
    override suspend fun markRead(address: Address) {}

    // ----- tickets and articles -----

    private fun summary(t: JsonObject) = TicketSummary(t.text("ref"), t.text("title"), t.text("status").replace('_', ' '), t.textOrNull("assignee")?.removePrefix("@"),
        t.textOrNull("project")?.removePrefix("P:") ?: t.strings("tags").firstOrNull().orEmpty(), t.textOrNull("now").orEmpty())

    private fun link(t: JsonObject) = TicketLink(t.text("ref"), t.text("title"), t.text("status").replace('_', ' '))

    /**
     * What holds a ticket up: what the one it is assigned to waits on, while that ticket is the one they have in hand.
     * Gives where to go about it and the words for it; null where they wait on nothing, or cannot be read.
     */
    private suspend fun waitingOn(ticket: String, assignee: String?): Pair<Address, String>? {
        if (assignee == null) return null
        val holder = try { client.read(id, "state").obj().list("staff").firstOrNull { it.text("handle") == assignee && it.text("ticket") == ticket } } catch (_: ServeRefused) { null } ?: return null
        val wait = holder.list("waiting").firstOrNull() ?: return null
        val address = Address.ofRef(wait.textOrNull("chat") ?: wait.text("ref")) ?: return null
        val why = mapOf("decision" to "to decide", "assistance" to "to help with", "review" to "reviewing", "signoff" to "to sign off", "worker" to "working on", "question" to "to reply in")[wait.text("why")].orEmpty()
        return address to listOf("@$assignee is waiting on", wait.text("who"), why, wait.text("ref") + (wait.textOrNull("title")?.let { ": $it" } ?: "")).filter { it.isNotBlank() }.joinToString(" ")
    }
    /**
     * Notes a pull request the server named, and gives what it is known by here. What that place did not tell of it
     * stays as it was known before, and a title GitHub itself gave stays over one a ticket noted. A server from before
     * it told the address names it by [number] alone. [age] is how many seconds ago GitHub was read of its state.
     */
    private fun pullFrom(url: String?, number: String, label: String?, title: String?, state: String?, ticket: String?, age: Double?): String = synchronized(kept.pulls) {
        val id = url?.let(::pullId) ?: number
        val before = kept.pulls[id]
        kept.pulls[id] = Pull(id, url ?: before?.url, label ?: before?.label ?: pullLabel(id), if (before?.titled == true) before.title else title ?: before?.title.orEmpty(), state ?: before?.state ?: "unknown",
            ticket ?: before?.ticket, if (age == null) before?.read else now().minusMillis((age * 1000).toLong()).toString(), before?.titled ?: false)
        id
    }

    override suspend fun readPull(id: String, again: Boolean): PullTold {
        val known = synchronized(kept.pulls) { kept.pulls[id] ?: (pullNamed(id) ?: throw ServeUnavailable("This pull request is not known here.")).also { kept.pulls[id] = it } }
        // One opened while another still waits for GitHub waits with it, and is told what that one was.
        val (told, at) = synchronized(kept.pullsAsked) { kept.pullsAsked.getOrPut(id) { Mutex() } }.withLock {
            val last = synchronized(kept.pullsRead) { kept.pullsRead[id] }
            if (last != null && !again && now().toEpochMilli() - last.second < PULL_MS) last
            else (askPull(known) to now().toEpochMilli()).also { synchronized(kept.pullsRead) { kept.pullsRead[id] = it } }
        }
        return told.copy(read = if (told.state != null) ago(Instant.ofEpochMilli(at).toString()) else synchronized(kept.pulls) { kept.pulls[id]?.read }?.let(::ago))
    }

    private suspend fun askPull(known: Pull): PullTold {
        val url = known.url ?: throw ServeUnavailable("The server did not say where this pull request is.")
        val pr = buildJsonObject { put("pr", url) }
        // A server from before it could be asked such a thing has no answer to give: that is nothing told, not a refusal.
        suspend fun part(ask: suspend () -> JsonElement): PullAnswer? = try { answered(ask()) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (lacksPulls(e)) null else PullAnswer.Refused(e.message ?: "no answer") }
        suspend fun github(tool: String, args: JsonObject) = part { followed(client.query(id, tool, args)) { operation -> client.query(id, "forge_artifact_status", buildJsonObject { put("operation", operation) }) } }
        val told = coroutineScope {
            val about = async { github("pr_get", pr) }
            val checks = async { github("forge_ci_runs", buildJsonObject { put("url", url) }) }
            val talk = async { part { client.query(id, "pr_comments", pr) } }
            pullTold(about.await(), checks.await(), talk.await(), ::ago)
        }
        // Where GitHub's own title was not told, the ticket it belongs to may have noted one.
        val noted = if (told.about?.title.isNullOrEmpty() && known.title.isEmpty() && known.ticket != null)
            try { ticket(known.ticket)?.code?.firstOrNull { it.pull?.let(::pullId) == known.id }?.title } catch (e: CancellationException) { throw e } catch (_: Exception) { null } else null
        synchronized(kept.pulls) {
            val before = kept.pulls[known.id] ?: known
            val title = told.about?.title?.ifEmpty { null }
            kept.pulls[known.id] = before.copy(title = title ?: before.title.ifEmpty { noted.orEmpty() }, titled = title != null || before.titled, state = told.state ?: before.state, read = if (told.state != null) now().toString() else before.read)
        }
        return told
    }

    override suspend fun ticket(id: String): TicketDetail? {
        val t = try { client.read(this.id, "ticket/$id").obj() } catch (e: ServeRefused) { return null }
        return TicketDetail(
            summary = summary(t),
            priority = t.text("priority"),
            owner = t.textOrNull("owner")?.removePrefix("@"),
            tags = t.strings("tags"),
            brief = t.textOrNull("brief").orEmpty(),
            items = t.list("items").mapNotNull { item ->
                val kind = when (item.text("kind")) { "scope" -> ItemKind.Scope; "risk" -> ItemKind.Risk; "consideration" -> ItemKind.Consideration; "check" -> ItemKind.Check; else -> return@mapNotNull null }
                TicketItem(kind, item.text("text"), when (item.text("state")) { "done" -> ItemState.Done; "struck" -> ItemState.Struck; else -> ItemState.Open }, item.textOrNull("outcome"), item.text("id"))
            },
            code = t.list("code_refs").map { CodeRef(it.text("id"), it.int("version"), it.textOrNull("repo_url"), it.textOrNull("local_path"), it.textOrNull("branch"), it.textOrNull("base_ref"), it.textOrNull("pr_url"), it.textOrNull("title")) },
            mayCode = t.flag("can_edit_code_refs"),
            kind = t.textOrNull("kind")?.takeIf { it != "task" }, due = t.textOrNull("due_at")?.take(10), milestone = t.textOrNull("milestone"), label = t.textOrNull("label"),
            created = t.textOrNull("created_at")?.let(::ago).orEmpty(), updated = t.textOrNull("updated_at")?.let(::ago).orEmpty(),
            from = (t["origin"] as? JsonObject)?.let(::link), folders = t.strings("workdirs"), spend = spendOf(t["spend"] as? JsonObject),
            issue = (t["forge_issue"] as? JsonObject)?.textOrNull("issue_url")?.let { it to it.removePrefix("https://github.com/").replace("/issues/", "#") },
            // What a run left in the vault is linked as well, and stands with the run already.
            links = t.list("links").filter { !RUN_LINK.matches(it.text("note")) }.map { Linked(it.text("ref"), it.text("title"), it.textOrNull("note")) },
            signedOff = (t["sign_off"] as? JsonObject)?.let { s -> SignOff(s.text("by").removePrefix("@"), ago(s.text("at")), s.text("mode") != "author", s.textOrNull("reason"), s.list("heads").map { it.text("pr") to it.text("head") }) },
            runs = t.list("command_results").map { run ->
                ProofRun(run.text("id"), run.text("command"), run.int("exit_code"), run.text("cwd"), run.text("by").removePrefix("@"), ago(run.text("ended_at")),
                    instant(run.text("started_at"))?.let { began -> instant(run.text("ended_at"))?.let { Duration.between(began, it).seconds } } ?: 0,
                    t.list("items").firstOrNull { it.text("id") == run.text("item_id") && run.textOrNull("item_id") != null }?.text("text"), run.textOrNull("note"), run.text("tail"),
                    run.long("original_bytes") > run.text("tail").length, run.textOrNull("screenshot_mime") != null)
            },
            prs = t.list("code_refs").mapNotNull { code -> code.textOrNull("pr_url")?.let { pullFrom(it, "", code.textOrNull("pr_label"), code.textOrNull("title"), null, t.textOrNull("ref"), null) } },
            dependsOn = t.list("depends_on").map { it.text("ref") },
            waiting = waitingOn(t.text("ref"), t.textOrNull("assignee")?.removePrefix("@")),
            result = t.textOrNull("result"),
            log = (t["log"] as? JsonObject)?.list("entries").orEmpty().map { LogEntry(clock(it.text("at")), it.text("by").removePrefix("@"), it.text("body")) },
            parent = (t["parent"] as? JsonObject)?.let(::link),
            subs = t.list("items").mapNotNull { (it["sub"] as? JsonObject)?.let(::link) },
            review = (t["review"] as? JsonObject)?.let { review ->
                val result = review["result"] as? JsonObject
                ReviewRound(review.int("round"), review.text("reviewer").removePrefix("@"),
                    when (result?.text("verdict")) { "pass" -> "approved"; "changes_requested" -> "changes"; else -> "pending" },
                    review.textOrNull("submitted_at")?.let(::ago).orEmpty(), result?.textOrNull("summary") ?: "With the reviewer.",
                    result?.list("findings").orEmpty().map { "${it.text("priority")} · ${it.text("location")}: ${it.text("change")}" },
                    review.list("criteria").map { "${it.text("id")}: ${it.text("text")}" })
            },
        )
    }

    override suspend fun proofLog(run: String): String = client.file(id, "command-result/$run/log").toString(Charsets.UTF_8)

    override suspend fun proofPicture(run: String): ByteArray? = try { client.file(id, "command-result/$run/screenshot") } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** A sum of turns as Serve gives it, in words. Some programs report money for each turn, others only tokens; what is missing is said. Null where nothing was spent yet. */
    private fun spendOf(sum: JsonObject?): Spend? {
        val turns = sum?.int("turns") ?: 0
        if (sum == null || turns == 0) return null
        val unpriced = sum.int("unpriced"); val uncounted = sum.int("uncounted"); val guess = sum["api_estimate"] as? JsonObject
        val tokens = if (turns > uncounted) "${count(sum.long("tokens_in"))} tokens in, ${count(sum.long("tokens_out"))} out" else null
        val turnWords = count(turns, "turn")
        return Spend(
            (if (sum.flag("estimate")) "≈ " else "") + (if (turns > unpriced) money(sum.double("cost_usd")) else tokens ?: turnWords),
            listOfNotNull(turnWords, tokens?.let { "$it, ${count(sum.long("cache_read") + sum.long("cache_write"))} from or to the cache" },
                "A turn that several chats woke is shared evenly between them".takeIf { sum.flag("estimate") },
                if (unpriced > 0) "$unpriced of them told no price" + (guess?.value("usd")?.let { "; at API prices, ${guess.int("covered_turns")} of those would come to about ${money(guess.double("usd"))}" } ?: "") else null,
                if (uncounted > 0) "$uncounted of them told no tokens" else null).joinToString(".\n") + ".")
    }

    override val ticketWork = object : TicketWork {
        /** A number where the company numbers a thing, so it is sent as one. */
        private fun named(id: String): JsonPrimitive = id.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(id)
        private fun sent(given: Map<String, String?>) = buildJsonObject {
            for ((key, value) in given) if (key == "tags") put(key, buildJsonArray { for (tag in tagsOf(value.orEmpty())) add(JsonPrimitive(tag)) }) else put(key, value)
        }

        override suspend fun projects(): List<Pair<String, String>> = client.read(id, "projects").let { (it as? JsonObject)?.list("projects") ?: (it as? JsonArray).orEmpty().filterIsInstance<JsonObject>() }
            .map { it.text("slug") to it.text("name") }

        override suspend fun read(id: String): Map<String, String> {
            val t = client.read(this@LiveCompany.id, "ticket/$id").obj()
            return listOf("title", "now", "status", "priority", "brief", "result", "label", "kind", "due_at").associateWith { t.text(it) } + mapOf(
                "assignee" to t.text("assignee").removePrefix("@"), "owner" to t.text("owner").removePrefix("@"), "project" to t.text("project").removePrefix("P:"),
                "tags" to t.strings("tags").joinToString(", "), "issue_url" to (t["forge_issue"] as? JsonObject)?.text("issue_url").orEmpty(), "may_code" to t.flag("can_edit_code_refs").toString())
        }

        override suspend fun create(fields: Map<String, String>, items: List<Pair<String, String>>): String? {
            val said = client.run(id, "ticket_create", JsonObject(sent(fields) + ("items" to buildJsonArray { for ((kind, text) in items) add(buildJsonObject { put("kind", kind); put("text", text) }) })))
            return (said as? JsonPrimitive)?.content?.let { Regex("^T-\\d+").find(it)?.value }
        }

        override suspend fun change(id: String, fields: Map<String, String>) { client.run(this@LiveCompany.id, "ticket_update", JsonObject(mapOf("ticket" to JsonPrimitive(id)) + sent(fields))) }

        override suspend fun addItem(ticket: String, kind: String, text: String, reason: String) {
            client.run(id, "item_add", buildJsonObject { put("on", ticket); put("kind", kind); put("text", text); if (reason.isNotEmpty()) put("reason", reason) })
        }

        override suspend fun setItem(ticket: String, item: String, changes: Map<String, String>) { client.run(id, "item_set", JsonObject(mapOf("item" to named(item)) + sent(changes))) }

        override suspend fun saveCode(ticket: String, code: CodeRef?, fields: Map<String, String?>) {
            if (code == null) client.run(id, "code_ref_add", JsonObject(mapOf("ticket" to JsonPrimitive(ticket)) + sent(fields)))
            else client.run(id, "code_ref_update", JsonObject(mapOf("ticket" to JsonPrimitive(ticket), "reference" to named(code.id), "version" to JsonPrimitive(code.version)) + sent(fields)))
        }

        override suspend fun removeCode(ticket: String, code: CodeRef) {
            client.run(id, "code_ref_remove", buildJsonObject { put("ticket", ticket); put("reference", named(code.id)); put("version", code.version) })
        }
    }

    override fun search(text: String): Flow<Further> = lookFurther(text, { query, tags, continuation ->
        val batch = client.query(id, "knowledge_query", buildJsonObject {
            query?.let { put("query", it) }
            put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
            put("types", buildJsonArray {})
            continuation?.let { put("continuation", it) }
        }).obj()
        // An answer that does not say whether it is the last cannot be followed.
        if (batch.value("complete") == null) throw ServeUnavailable("Serve sent something this app does not understand.")
        fun rows(kind: String) = batch.list(kind).map { Written(it.text("ref"), it.text("title"), it.strings("tags"), it.text("snippet")) }
        WrittenBatch(rows("articles"), rows("conversations"), rows("tickets"), batch.flag("complete"), batch.textOrNull("continuation"))
    }, { query ->
        client.read(id, "conversation-page?mode=discover&query=${escaped(query)}&limit=40").obj().list("rows").map { Written(it.text("id"), it.text("title"), snippet = it.text("summary")) }
    })

    override suspend fun article(slug: String, version: Int?): Article? {
        // Only the company saying that it has no such article makes it none. One it will not show, or fails to read, is not that.
        val a = try { client.query(id, "kb_read", buildJsonObject { put("slug", "kb:$slug"); version?.let { put("version", it) } }).obj() } catch (e: ServeRefused) { if (e.status == 200 && e.message.orEmpty().startsWith(NO_ARTICLE)) return null else throw e }
        // An answer without the article's words is not the article, and one at another version is not the version asked for:
        // shown as that, it would be read, and brought back, as something it is not.
        if (listOf("title", "body").any { (a[it] as? JsonPrimitive)?.isString != true }) throw ServeUnavailable("The company's answer does not hold the article.")
        val at = a.text("version").toIntOrNull()
        if (version != null && at != version) throw ServeUnavailable("The company's answer is not version $version.")
        return Article(ArticleSummary(slug, a.text("title"), a.strings("tags"), ago(a.text("updated_at"))), a.text("body"),
            at, a.text("updated_by").removePrefix("@"), a.flag("archived"))
    }

    override suspend fun articleVersions(slug: String): List<ArticleVersion> {
        val all = client.query(id, "kb_history", buildJsonObject { put("slug", "kb:$slug") }) as? JsonArray ?: throw ServeUnavailable("The company's answer could not be read.")
        // One without a number could not be asked for, and a list that leaves one out would pass for the whole of it.
        return all.map { one ->
            val v = one.obj()
            ArticleVersion(v.text("version").toIntOrNull() ?: throw ServeUnavailable("The company's answer could not be read."), v.text("author").removePrefix("@"), ago(v.text("created_at")), v.text("note"))
        }.sortedByDescending { it.version }
    }

    override suspend fun writeArticle(slug: String?, change: ArticleChange, expected: Int?): String {
        // The list of articles is read again on the next round, whatever comes of this.
        kept.round = 0
        val written = client.run(id, "kb_write", buildJsonObject {
            slug?.let { put("slug", "kb:$it") }
            change.title?.let { put("title", it) }; change.body?.let { put("body", it) }
            change.tags?.let { tags -> put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } }) }
            change.note?.let { put("note", it) }
            if (slug != null && expected != null) put("expected_version", expected)
        })
        return (written as? JsonObject)?.text("slug")?.removePrefix("kb:")?.ifEmpty { null } ?: slug ?: throw ServeUnavailable("The company did not name the article it wrote.")
    }

    override suspend fun archiveArticle(slug: String) {
        kept.round = 0
        client.run(id, "kb_archive", buildJsonObject { put("slug", "kb:$slug") })
    }

    // ----- words for times -----

    private fun instant(at: String): Instant? = try { OffsetDateTime.parse(at).toInstant() } catch (_: Exception) { null }
    private fun span(at: String): String = instant(at)?.let { words(Duration.between(it, now())) } ?: at
    private fun ago(at: String): String = instant(at)?.let { if (Duration.between(it, now()).toMinutes() < 1) "just now" else words(Duration.between(it, now())) + " ago" } ?: at
    private fun clock(at: String): String = instant(at)?.atZone(zone)?.let { (if (it.toLocalDate() == now().atZone(zone).toLocalDate()) TIME else DAY_TIME).format(it) } ?: at

    private class Kept(private val notes: Notebook?) {
        /** The pull requests the server has named, by what each is known by here. [Pull.read] holds the moment GitHub was last read of its state. */
        val pulls = LinkedHashMap<String, Pull>()
        /** What was last told of each when its view asked, and when that was, in the clock's milliseconds. */
        val pullsRead = HashMap<String, Pair<PullTold, Long>>()
        val pullsAsked = HashMap<String, Mutex>()
        /** The card of each open decision: Serve refuses an answer to a version the reader did not see. */
        var cards = emptyMap<String, String>()
        var articles = emptyList<ArticleSummary>()
        var round = 0
        /** The plan of each account by its name, as last read, and when that was last asked for in the clock's milliseconds. */
        var plans = emptyMap<String, String?>()
        var plansAt: Long? = null
        /** Whether the reader administers the server, as Serve last said. */
        var admin = false
        /** Whether the reader may add agents here, as Serve last said: it is so unless Serve says it is not. */
        var hires = false
        /** The page on other companies, and whether the server is yet to be asked if it has one. */
        var pairs: Pairs? = null
        var asksPairs = true
        /** How many posts each chat had when it was last being read. */
        val seen = java.util.concurrent.ConcurrentHashMap<String, Int>()
        /** When each chat was last being read, in the clock's milliseconds: a notice of a post from before then has been seen. */
        val readAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
        /** The chats read here, by their ids, as they were when last read. Kept while the app is open. */
        val met = java.util.concurrent.ConcurrentHashMap<String, Chat>()
        /** The chats being read now; one read in two places is here twice. */
        val reading = java.util.concurrent.CopyOnWriteArrayList<String>()
        private var written = ""

        init {
            // What was read is kept between runs where there is somewhere to keep it. What cannot be made sense of is as nothing kept.
            try {
                val was = notes?.read()?.let { json.parseToJsonElement(it) as? JsonObject }
                (was?.get("seen") as? JsonObject)?.forEach { (chat, n) -> (n as? JsonPrimitive)?.content?.toIntOrNull()?.let { seen[chat] = it } }
                (was?.get("read_at") as? JsonObject)?.forEach { (chat, at) -> (at as? JsonPrimitive)?.content?.toLongOrNull()?.let { readAt[chat] = it } }
            } catch (_: Exception) {}
        }

        /** Writes down what was read, if it has changed since it was last written. */
        fun keep() {
            if (notes == null) return
            val now = buildJsonObject {
                put("seen", buildJsonObject { for ((chat, n) in seen.toSortedMap()) put(chat, n) })
                put("read_at", buildJsonObject { for ((chat, at) in readAt.toSortedMap()) put(chat, at) })
            }.toString()
            if (now != written) { written = now; try { notes.write(now) } catch (_: Exception) {} }
        }
    }

    companion object {
        private const val REFRESH_MS = 5_000L
        private val UNDER_WAY = setOf("in progress", "review", "blocked")
        private const val UNNAMED_STOP = "The server does not say which session was stopped, so nothing was asked of it."
        private val SENDING = setOf("open", "apart", "closed")
        private const val MESSAGES_MS = 3_000L

private const val STOP_WEEKS = 26
private val REASONS = linkedMapOf("waiting" to "Waiting on someone", "blocked" to "Blocked", "done" to "Nothing left to do", "needs-human" to "Needs a person", "other" to "Something else")
        /** A prompt and the memories under it change seldom. */
        private const val CONTEXT_MS = 15_000L
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")
        private val DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm")
        private val MAKERS = mapOf("claude" to "Anthropic", "codex" to "OpenAI", "gemini" to "Google", "agy" to "Google")
        private val SIGNS = listOf("fable", "opus", "sonnet", "haiku", "astra", "sol", "terra", "luna", "carbon", "neon", "hydrogen")
        private val POSTED = Regex("""^@([\w-]+) in (C-\d+)(?::\d+)?(?: "([^"]*)")?""")
        private val ACTOR = Regex("""^@([\w-]+)""")
        private val REFERENCE = Regex("""(?<![\w/])(T-\d+|C-\d+|D-\d+|kb:[\w-]+)""")
        /**
         * Opens [entry] on the Serve [client] is signed in to; null is a Serve with one unregistered company.
         * Throws what [ServeClient] throws when the first picture cannot be read. [notes] is where what the reader has
         * read is kept between runs; without it, every chat starts each run as read.
         */
        suspend fun open(client: ServeClient, entry: CompanyEntry?, scope: CoroutineScope, now: () -> Instant = Instant::now, zone: ZoneId = ZoneId.systemDefault(), notes: Notebook? = null): LiveCompany {
            val handle = client.read(entry?.id, "state").obj().text("me")
            val blank = Person(handle, handle, "", PersonKind.Human, AgentState.Human, null)
            val kept = Kept(notes)
            val first = LiveCompany(client, entry?.id, entry?.name ?: "Headcount", blank, Snapshot(), kept, scope, now, zone).load()
            return LiveCompany(client, entry?.id, entry?.name ?: "Headcount", first.person(handle) ?: blank, first, kept, scope, now, zone)
        }

        // Claude tells what Fable used against a limit of Fable's own. On a Max plan that limit is half the weekly one and is
        // taken from it, so each point of Fable's is half a point of the week. Anthropic does not send this with the figures.
        private const val FABLE_OF_WEEK = 0.5
        // The two limits reset at one moment, yet the times told for it have been seen about a second apart. Up to a
        // minute apart they are taken as one moment; further apart they are two.
        private const val RESET_TOGETHER_MS = 60_000L
        private const val PLANS_MS = 600_000L
        private val FABLE_KEY = Regex("^claude:model:.*fable", RegexOption.IGNORE_CASE)
        /** The states in which an agent is in a turn, and so runs on what it has. */
        private val IN_A_TURN = setOf("working", "pausing")

        /** How the company begins its answer where it has no article of the name asked for. */
        private const val NO_ARTICLE = "No such knowledge base article"

        internal fun words(d: Duration): String {
            val m = d.toMinutes().coerceAtLeast(0)
            return when { m < 60 -> "$m min"; m < 48 * 60 -> "${m / 60} h" + (if (m < 600 && m % 60 > 0) " ${m % 60} m" else ""); else -> "${m / 1440} d" }
        }

        private fun count(n: Int, what: String) = "$n $what" + if (n == 1) "" else "s"
        /** No chat has this number: once it is among what was read, counting has begun, and a chat with a higher number than any known is new. */
        private const val STARTED = "C-0"
        /** How long what a pull request's view was told stands before GitHub is asked again unbidden. */
        private const val PULL_MS = 120_000L
        private fun numberOf(chat: String) = chat.removePrefix("C-").toIntOrNull() ?: 0
        private val RUN_LINK = Regex("^Command result R-\\d+$")

        /** A number of tokens, short: "1.2M", "45k". */
        internal fun count(n: Long): String = if (n >= 1_000_000) String.format(java.util.Locale.ROOT, "%.1fM", n / 1e6) else if (n >= 1_000) "${Math.round(n / 1e3)}k" else n.toString()
        internal fun money(n: Double): String = "$" + String.format(java.util.Locale.ROOT, if (n > 0 && n < 0.1) "%.4f" else "%.2f", n)
    }
}

private fun escaped(text: String): String = java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")
private fun JsonElement.obj(): JsonObject = this as? JsonObject ?: throw ServeUnavailable("Serve sent something this app does not understand.")
private fun JsonObject.value(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }
private fun JsonObject.textOrNull(key: String): String? = value(key)?.content?.takeIf { it.isNotEmpty() }
private fun JsonObject.text(key: String): String = value(key)?.content.orEmpty()
private fun JsonObject.flag(key: String): Boolean = value(key)?.content.let { it == "true" || it == "1" }
private fun JsonObject.int(key: String): Int = value(key)?.content?.toDoubleOrNull()?.toInt() ?: 0
private fun JsonObject.long(key: String): Long = value(key)?.content?.toDoubleOrNull()?.toLong() ?: 0
private fun JsonObject.double(key: String): Double = value(key)?.content?.toDoubleOrNull() ?: 0.0
private fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
