// A made-up company, the same one the web client's sample shows. Nothing here comes from a server and nothing is saved:
// changes are kept in memory so the interface can be tried, and are gone when the app closes.
package io.github.turkeyman.headcount.core.sample

import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.HireForm
import io.github.turkeyman.headcount.core.Hires
import io.github.turkeyman.headcount.core.Job
import io.github.turkeyman.headcount.core.SignIn
import io.github.turkeyman.headcount.core.SignIns
import io.github.turkeyman.headcount.core.TicketWork
import io.github.turkeyman.headcount.core.ChatPage
import io.github.turkeyman.headcount.core.ChatWork
import io.github.turkeyman.headcount.core.model.ChatAbout
import kotlinx.coroutines.flow.combine
import io.github.turkeyman.headcount.core.Further
import io.github.turkeyman.headcount.core.Written
import io.github.turkeyman.headcount.core.WrittenBatch
import io.github.turkeyman.headcount.core.lookFurther
import io.github.turkeyman.headcount.core.tagsOf
import io.github.turkeyman.headcount.core.model.CodeRef
import io.github.turkeyman.headcount.core.model.Linked
import io.github.turkeyman.headcount.core.model.ProofRun
import io.github.turkeyman.headcount.core.model.SignOff
import io.github.turkeyman.headcount.core.model.Spend
import io.github.turkeyman.headcount.core.model.TicketLink
import io.github.turkeyman.headcount.core.model.Account
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.ArticleChange
import io.github.turkeyman.headcount.core.model.ArticleVersion
import io.github.turkeyman.headcount.core.model.ArticleSummary
import io.github.turkeyman.headcount.core.model.AttentionItem
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Chat
import io.github.turkeyman.headcount.core.model.Decision
import io.github.turkeyman.headcount.core.model.Effort
import io.github.turkeyman.headcount.core.model.ItemKind
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.LimitPart
import io.github.turkeyman.headcount.core.model.LimitWindow
import io.github.turkeyman.headcount.core.model.LogEntry
import io.github.turkeyman.headcount.core.model.ModelOption
import io.github.turkeyman.headcount.core.model.AgentContext
import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.MemoryOwner
import io.github.turkeyman.headcount.core.model.MemoryText
import io.github.turkeyman.headcount.core.model.promptParts
import io.github.turkeyman.headcount.core.model.AccountOptions
import io.github.turkeyman.headcount.core.model.Arriving
import io.github.turkeyman.headcount.core.model.RecordEntry
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.RowAction
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.Turn
import io.github.turkeyman.headcount.core.model.Pool
import io.github.turkeyman.headcount.core.model.BlockedTicket
import io.github.turkeyman.headcount.core.model.ReasonCount
import io.github.turkeyman.headcount.core.model.SilentAgent
import io.github.turkeyman.headcount.core.model.StopWeek
import io.github.turkeyman.headcount.core.model.Stoppages
import io.github.turkeyman.headcount.core.model.Band
import io.github.turkeyman.headcount.core.model.Bar
import io.github.turkeyman.headcount.core.model.Cost
import io.github.turkeyman.headcount.core.model.CostRow
import io.github.turkeyman.headcount.core.model.CostTable
import io.github.turkeyman.headcount.core.model.Fullness
import io.github.turkeyman.headcount.core.model.LimitPast
import io.github.turkeyman.headcount.core.model.Measured
import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.TeamWork
import io.github.turkeyman.headcount.core.model.SessionRef
import io.github.turkeyman.headcount.core.model.noticeOf
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.gathered
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.Message
import io.github.turkeyman.headcount.core.model.ModelInfo
import io.github.turkeyman.headcount.core.model.Moved
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.ProviderStop
import io.github.turkeyman.headcount.core.model.Pull
import io.github.turkeyman.headcount.core.model.PullAbout
import io.github.turkeyman.headcount.core.model.PullCheck
import io.github.turkeyman.headcount.core.model.PullSaid
import io.github.turkeyman.headcount.core.model.PullTalk
import io.github.turkeyman.headcount.core.model.PullTold
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.TicketDetail
import io.github.turkeyman.headcount.core.model.TicketItem
import io.github.turkeyman.headcount.core.model.TicketSummary
import io.github.turkeyman.headcount.core.model.Until
import io.github.turkeyman.headcount.core.model.Warmth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import io.github.turkeyman.headcount.core.serve.Pairs
import io.github.turkeyman.headcount.core.serve.ClaudeMemories
import io.github.turkeyman.headcount.core.serve.ServerSettings
import io.github.turkeyman.headcount.core.serve.handleFromName
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import io.github.turkeyman.headcount.core.serve.mayRaiseLimit
import io.github.turkeyman.headcount.core.serve.ServerUpdates
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SampleCompany : Company {
    override val name = "Northwind Robotics"
    override val isSample = true
    override val me = Person("manu", "Manu", "Director", PersonKind.Human, AgentState.Human, null)

    private val state = MutableStateFlow(Snapshot(people(), ATTENTION, DECISIONS, CHATS, tickets(), ARTICLES, pulls(), ACCOUNTS, MODELS, me = "manu", stopped = 4, unreadNotices = 3, roles = listOf(Pool("manager", "Manager"), Pool("coder", "Coder"), Pool("reviewer", "Reviewer")), pools = listOf(Pool("coder", "Coder"), Pool("reviewer", "Reviewer")),
        retired = listOf(Person("wren", "Wren", "Coder", PersonKind.Agent, AgentState.Retired, null, doing = "Finished 3 d ago"), Person("ezra", "Ezra", "Reviewer", PersonKind.Agent, AgentState.Retired, null, doing = "Retired by a person last week"))))
    override val snapshot: StateFlow<Snapshot> = state.asStateFlow()
    override val trouble: StateFlow<String?> = MutableStateFlow(null)

    private val conversations = MutableStateFlow(CONVERSATIONS)
    private var nextMessage = 1000L

    /** The chats that were concluded, each with what came of it in place of its last words, and what the others are for and found by. */
    private val ended = MutableStateFlow(listOf(Chat("C-61", "Pick the release name", listOf("manu", "morgan", "steve"), "Aurora. Morgan tells the team on Monday.")))
    private val purposes = MutableStateFlow(mapOf("C-88" to ("What ships on Friday" to listOf("release"))))
    init { state.update { it.copy(met = ended.value) } }

    override fun talk(address: Address): Flow<Talk> = combine(conversations, state, ended, purposes) { all, now, over, why ->
        val id = address.whole.id
        val chat = (now.chats.firstOrNull { it.id == id } ?: over.firstOrNull { it.id == id })?.takeIf { address.whole.handle == null }
        val concluded = over.any { it.id == id }
        Talk(all[address.whole.key].orEmpty(), peer = address.whole.key == PEER, delivery = "queued".takeIf { address.whole.key == PEER },
            about = chat?.let { ChatAbout(it.title, why[id]?.first.orEmpty(), why[id]?.second.orEmpty(), it.members, concluded, if (concluded) it.last else "") })
    }.distinctUntilChanged()

    override val chatWork = object : ChatWork {
        private fun change(chat: String, how: (Chat) -> Chat) {
            state.update { now -> now.copy(chats = now.chats.map { if (it.id == chat) how(it) else it }) }
            ended.update { all -> all.map { if (it.id == chat) how(it) else it } }
            state.update { it.copy(met = ended.value) }
        }

        override suspend fun open(members: List<String>, title: String, message: String, agenda: String, tags: List<String>): String {
            val id = "C-" + ((state.value.chats + ended.value).maxOf { it.id.removePrefix("C-").toInt() } + 1)
            state.update { it.copy(chats = listOf(Chat(id, title.ifEmpty { members.joinToString(", ") { one -> "@$one" } }, listOf(me.handle) + members, message.ifEmpty { "No messages yet" })) + it.chats) }
            purposes.update { it + (id to (agenda to tags)) }
            if (message.isNotEmpty()) conversations.update { it + ("chat/$id" to listOf(Message(nextMessage++, me.handle, "now", message))) }
            return id
        }

        override suspend fun add(chat: String, people: List<String>) = change(chat) { it.copy(members = (it.members + people).distinct()) }

        override suspend fun edit(chat: String, title: String?, agenda: String?, tags: List<String>?) {
            if (title != null) change(chat) { it.copy(title = title) }
            purposes.update { all -> all + (chat to ((agenda ?: all[chat]?.first.orEmpty()) to (tags ?: all[chat]?.second.orEmpty()))) }
        }

        override suspend fun conclude(chat: String, summary: String) {
            val open = state.value.chats.firstOrNull { it.id == chat }
            if (open == null) change(chat) { it.copy(last = summary) }
            else { ended.update { listOf(open.copy(last = summary, unread = 0)) + it }; state.update { it.copy(chats = it.chats - open, met = ended.value) } }
        }
    }

    override suspend fun concluded(after: String?) = ChatPage(ended.value, null)

    /** The sample keeps every post in hand, so one that is asked for is among them or nowhere. */
    override suspend fun talkAround(address: Address, post: String): List<Message> = conversations.value[address.whole.key].orEmpty()

    override fun session(handle: String, chosen: String?): Flow<SessionRecord?> = flowOf(sampleSession(handle, chosen ?: "S-2"))

    override suspend fun sessionRead(handle: String, id: String): SessionRecord = sampleSession(handle, id)

    private fun sampleSession(handle: String, id: String): SessionRecord {
        val ticket = state.value.person(handle)?.tickets?.firstOrNull() ?: "T-425"
        val entries = if (id == "S-1") listOf(
            RecordEntry("1", "text", "user", null, "Start on $ticket."),
            RecordEntry("2", "text", "assistant", null, "Read the ticket. The stream has no reconnect path yet; I'll write that first."),
            RecordEntry("3", "call", null, "Edit", """{"file_path":"src/server/events/stream.ts"}"""),
            RecordEntry("4", "result", null, "Edit", "ok"),
        ) else listOf(
            RecordEntry("1", "text", "user", null, "[Handover] You are taking over from your own previous session (S-1). Carry on from where it stands.\n\nThe reconnect path is written. Its tests are next."),
            RecordEntry("2", "text", "user", null, "[Harness notices: 2 new]\n1. @morgan in C-3:41 \"@morgan ↔ @$handle\": How is the stream coming along?\n2. $ticket was moved to in progress.\n\n[Unread in group chats, not addressed to you: C-88 \"Release planning\" (3). Read them only if they bear on your work.]\n\nThese are automated notices from the harness, not a person speaking in this session."),
            RecordEntry("3", "text", "assistant", null, "The failing case is the reconnect path. I'll read the stream code first."),
            RecordEntry("4", "call", null, "Read", """{"file_path":"src/server/events/stream.ts"}"""),
            RecordEntry("5", "result", null, "Read", "export function stream(url) {\n  // reconnects after a drop\n}"),
        ) + listOfNotNull(state.value.person(handle)?.moved?.let { RecordEntry("5.5", "model_moved", "host", null, "", moved = it) }) + listOf(
            RecordEntry("6", "call", null, "Bash", """{"command":"npm test -- stream --bail 2>&1 | grep -c 'failed' # how many fail","description":"Run the stream tests"}"""),
            RecordEntry("7", "result", null, "Bash", "14 passed, 2 failed\n  replay depth: expected 50, got 0"),
            RecordEntry("8", "call", null, "mcp__harness__ticket_update", """{"ticket":"$ticket","now":"Two tests fail on replay depth"}"""),
            RecordEntry("9", "result", null, "mcp__harness__ticket_update", "ok"),
            RecordEntry("10", "call", null, "mcp__harness__conv_post", """{"conversation":"C-3","message":"Nearly there. Two tests fail on **replay depth**, which needs a decision."}"""),
            RecordEntry("11", "result", null, "mcp__harness__conv_post", "Posted"),
            RecordEntry("12", "call", null, "mcp__harness__status_update", """{"text":"Waiting on the replay depth","ticket":"$ticket"}"""),
            RecordEntry("13", "result", null, "mcp__harness__status_update", "ok"),
            RecordEntry("14", "call", null, "mcp__harness__rest_note", """{"category":"waiting","on":"D-14"}"""),
            RecordEntry("15", "result", null, "mcp__harness__rest_note", "Recorded"),
        )
        return SessionRecord(id, if (id == "S-1") "done" else "waiting", if (id == "S-1") 1 else 3, entries.size, entries.size, gathered(entries), cost = "$1.20", ticket = ticket,
            model = state.value.person(handle)?.model, began = if (id == "S-1") "yesterday" else "2 h ago",
            arriving = if (id == "S-1") emptyList() else listOf(Arriving("n1", noticeOf("D-14 was answered: keep 50 events."), waiting = true)),
            others = listOf(SessionRef("S-2", "S-2 · waiting · $ticket"), SessionRef("S-1", "S-1 · done · $ticket")))
    }

    override fun activity(handle: String): Flow<List<LogEntry>> = flowOf(listOf(
        LogEntry("09:06", "", "Stopped: waiting on D-14 — Blocked until the replay depth is decided."),
        LogEntry("08:40", "", "T-425: reconnect path written, tests added"),
        LogEntry("Yesterday", "", "Started T-425"),
    ))

    override fun context(handle: String): Flow<AgentContext> = flowOf(AgentContext(
        promptParts("You are ${state.value.person(handle)?.name ?: handle}, working in the sample company.\n\n## Work through Headcount\n\nRead the ticket before working and keep its `now` current.\n\n## Role guidance\n\nWrite the smallest change that does the job, and say what you checked."),
        listOf(MemoryOwner("Personal", "@$handle"), MemoryOwner("Role: Coder", "coder"), MemoryOwner("Project: Web", "P:web")).flatMap { owner -> notesOf(owner.from).map { (name, note) -> Memory(owner.label, owner.from, name, note.first) } },
        listOf(MemoryOwner("Personal", "@$handle"), MemoryOwner("Role: Coder", "coder"), MemoryOwner("Project: Web", "P:web")),
    ))

    // What is remembered in the sample, by its owner and then its name: the one line and the whole, each change counted.
    private val notes = mutableMapOf<String, LinkedHashMap<String, Pair<String, MemoryText>>>()
    private var written = 0
    private fun sampleNote(summary: String) = summary to MemoryText("**$summary.** This is a sample memory; a real one holds what the agent wrote down for later.", "2 days ago", "morgan", "0", summary)
    private fun notesOf(owner: String) = notes.getOrPut(owner) {
        when { owner.startsWith("@") -> linkedMapOf("failing-check" to sampleNote("The check to rerun after the stream change")); owner == "coder" -> linkedMapOf("migrations" to sampleNote("Extra checks for a migration")); else -> linkedMapOf() }
    }

    override suspend fun memory(memory: Memory): MemoryText = notesOf(memory.from)[memory.key]?.second ?: throw ServeRefused("No memory ${memory.key}.", 404)

    override suspend fun memoryNames(owner: String): List<String> = notesOf(owner).keys.toList()

    override suspend fun remember(owner: String, key: String, text: String, summary: String, was: String?) {
        if (notesOf(owner)[key]?.second?.at != was) throw ServeRefused("The memory is no longer as it was read.", 200, "VERSION_CHANGED")
        val line = summary.ifEmpty { text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(160) }
        notesOf(owner)[key] = line to MemoryText(text, "just now", me.handle, (++written).toString(), line)
    }

    override suspend fun forget(memory: Memory) { notesOf(memory.from).remove(memory.key) }

    override suspend fun tell(handle: String, text: String) {}

    override suspend fun image(id: String): ByteArray? = null

    override suspend fun running(handle: String): Running {
        val person = state.value.person(handle)
        val efforts = Effort.entries.map { it.name.lowercase() }
        return Running("S-1".takeIf { person?.state != AgentState.Failed }, person?.account, person?.model, person?.effort?.name?.lowercase(),
            ACCOUNTS.map { account -> AccountOptions(account.name, account.maker, account.fullest?.used,
                MODELS.filter { it.maker == account.maker }.map { ModelOption(it.name, it.name, "", it.old && it.name != person?.model, efforts, "medium") }) },
            queued = "Moves to Opus 5.5 from its next turn.".takeIf { handle in queuedFor }, stopped = person?.stop != null)
    }

    /** Those with a change of model waiting for their next turn. */
    private val queuedFor = mutableSetOf("steve")

    override suspend fun runOn(handle: String, from: Running, account: String, model: String, effort: String?, handover: Boolean) {
        state.update { now -> now.copy(people = now.people.map { p ->
            if (p.handle == handle) p.copy(model = model, account = account, effort = Effort.entries.firstOrNull { it.name.equals(effort, ignoreCase = true) }) else p
        }) }
        if (from.stopped) goOn(handle)
    }

    override suspend fun goOn(handle: String): String {
        state.update { now -> now.copy(people = now.people.map { p -> if (p.handle == handle && p.stop != null) p.copy(state = AgentState.Working, doing = "Carrying on from where it was stopped", stop = null, live = true) else p },
            attention = now.attention.filterNot { it.kind == AttentionKind.Stop && it.who == handle }) }
        return "Going on from where it was stopped."
    }

    override suspend fun cancelQueued(handle: String) { queuedFor -= handle }

    /** The tickets that were changed here, as they were left; the rest are made up when they are read. */
    private val changed = mutableMapOf<String, TicketDetail>()
    private var nextPart = 100

    override suspend fun ticket(id: String): TicketDetail? = state.value.tickets.firstOrNull { it.id == id }?.let { changed[id]?.copy(summary = it) ?: detailOf(it) }

    override suspend fun proofLog(run: String) = (1..40).joinToString("\n") { "test $it ... ok" } + "\n\n40 passed, 0 failed"

    /** The sample keeps no pictures. */
    override suspend fun proofPicture(run: String): ByteArray? = null

    override val ticketWork = object : TicketWork {
        private suspend fun held(id: String) = ticket(id) ?: throw IllegalArgumentException("There is no $id.")
        private fun keep(detail: TicketDetail) {
            changed[detail.summary.id] = detail
            state.update { now -> now.copy(tickets = if (now.tickets.any { it.id == detail.summary.id }) now.tickets.map { if (it.id == detail.summary.id) detail.summary else it } else listOf(detail.summary) + now.tickets) }
        }
        private fun TicketDetail.with(fields: Map<String, String>) = copy(
            summary = summary.copy(title = fields["title"] ?: summary.title, status = fields["status"]?.replace('_', ' ') ?: summary.status, now = fields["now"] ?: summary.now,
                assignee = if ("assignee" in fields) fields["assignee"]?.ifEmpty { null } else summary.assignee, project = fields["project"]?.let { slug -> PROJECTS.firstOrNull { it.first == slug }?.second ?: slug } ?: summary.project),
            priority = fields["priority"] ?: priority, owner = fields["owner"] ?: owner, tags = fields["tags"]?.let(::tagsOf) ?: tags, brief = fields["brief"] ?: brief, result = if ("result" in fields) fields["result"]?.ifEmpty { null } else result)

        override suspend fun projects() = PROJECTS

        override suspend fun read(id: String): Map<String, String> = held(id).let { t ->
            mapOf("title" to t.summary.title, "now" to t.summary.now, "status" to t.summary.status.replace(' ', '_'), "assignee" to t.summary.assignee.orEmpty(), "priority" to t.priority,
                "project" to (PROJECTS.firstOrNull { it.second == t.summary.project }?.first ?: t.summary.project), "brief" to t.brief, "result" to t.result.orEmpty(), "kind" to "task", "owner" to t.owner.orEmpty(),
                "tags" to t.tags.joinToString(", "), "may_code" to "true")
        }

        override suspend fun create(fields: Map<String, String>, items: List<Pair<String, String>>): String {
            val id = "T-" + (state.value.tickets.maxOf { it.id.removePrefix("T-").toInt() } + 1)
            keep(TicketDetail(TicketSummary(id, "", "open", null, "", ""), "normal", me.handle, emptyList(), "", items.map { (kind, text) -> TicketItem(kindOf(kind), text, id = (nextPart++).toString()) }, emptyList(), emptyList(), null, null,
                listOf(LogEntry("just now", me.handle, "Created."))).with(fields))
            return id
        }

        override suspend fun change(id: String, fields: Map<String, String>) = keep(held(id).with(fields))

        override suspend fun addItem(ticket: String, kind: String, text: String, reason: String) = held(ticket).let { keep(it.copy(items = it.items + TicketItem(kindOf(kind), text, id = (nextPart++).toString()))) }

        override suspend fun setItem(ticket: String, item: String, changes: Map<String, String>) = held(ticket).let { t ->
            keep(t.copy(items = t.items.map { one ->
                if (one.id != item) one else one.copy(text = changes["text"] ?: one.text, outcome = if ("outcome" in changes) changes["outcome"]?.ifEmpty { null } else one.outcome,
                    state = when (changes["state"]) { "done" -> ItemState.Done; "struck" -> ItemState.Struck; "open" -> ItemState.Open; else -> one.state })
            }))
        }

        override suspend fun saveCode(ticket: String, code: CodeRef?, fields: Map<String, String?>) = held(ticket).let { t ->
            fun CodeRef.with() = copy(version = version + 1, repo = if ("repo_url" in fields) fields["repo_url"] else repo, folder = if ("local_path" in fields) fields["local_path"] else folder,
                branch = if ("branch" in fields) fields["branch"] else branch, base = if ("base_ref" in fields) fields["base_ref"] else base, pull = if ("pr_url" in fields) fields["pr_url"] else pull, title = if ("title" in fields) fields["title"] else title)
            val made = (code ?: CodeRef((nextPart++).toString(), 0)).with()
            if (made.pull == null && made.repo == null && made.folder == null) throw IllegalArgumentException("Give a pull request, a repository or a folder.")
            keep(t.copy(code = if (code == null) t.code + made else t.code.map { if (it.id == code.id) made else it }))
        }

        override suspend fun removeCode(ticket: String, code: CodeRef) = held(ticket).let { t -> keep(t.copy(code = t.code.filter { it.id != code.id })) }
    }

    // The sample looks through what it holds: the text of its articles, the briefs of its tickets and what was said in its chats.
    // As a company does, it gives the start of the text with each.
    override fun search(text: String): Flow<Further> = lookFurther(text, { query, tags, _ ->
        val now = state.value
        fun line(vararg texts: String): String? = if (query == null) texts.first() else texts.firstOrNull { it.contains(query, ignoreCase = true) }
        WrittenBatch(
            now.articles.filter { one -> tags.all { it in one.tags } }.mapNotNull { one -> line(one.title, article(one.slug)?.body.orEmpty())?.let { Written("kb:" + one.slug, one.title, one.tags, if (it == one.title) "" else it.take(160)) } },
            if (tags.isNotEmpty()) emptyList() else now.chats.mapNotNull { one -> line(one.title)?.let { Written(one.id, one.title) } },
            if (tags.isNotEmpty()) emptyList() else now.tickets.mapNotNull { one -> line(one.title, ticket(one.id)?.brief.orEmpty())?.let { Written(one.id, one.title, snippet = if (it == one.title) "" else it.take(160)) } })
    }, { query ->
        val now = state.value
        conversations.value.mapNotNull { (key, posts) ->
            val chat = now.chats.firstOrNull { Address.chat(it.id).key == key } ?: return@mapNotNull null
            posts.firstOrNull { it.text.contains(query, ignoreCase = true) }?.let { Written(chat.id, chat.title, snippet = it.text.take(160)) }
        }
    })

    // What was rewritten in the sample, by its name; an article that was not is made up as it is read.
    private val rewritten = mutableMapOf<String, Article>()
    // How each read before it was rewritten, oldest first.
    private val earlier = mutableMapOf<String, List<Article>>()

    override suspend fun writeArticle(slug: String?, change: ArticleChange, expected: Int?): String {
        val was = slug?.let { article(it) }
        if (was != null && expected != null && was.version != expected) throw ServeRefused("The article is no longer at that version.", 409, "VERSION_CHANGED")
        val name = slug ?: change.title.orEmpty().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "article" }
        val summary = ArticleSummary(name, change.title ?: was?.summary?.title.orEmpty(), change.tags ?: was?.summary?.tags.orEmpty(), "just now")
        if (was != null) earlier[name] = earlier[name].orEmpty() + was
        rewritten[name] = Article(summary, change.body ?: was?.body.orEmpty(), (was?.version ?: 0) + 1, me.handle)
        lines[name] = lines[name].orEmpty() + ((was?.version ?: 0) + 1 to change.note.orEmpty())
        state.update { now -> now.copy(articles = listOf(summary) + now.articles.filter { it.slug != name }) }
        return name
    }

    override suspend fun archiveArticle(slug: String) {
        article(slug)?.let { rewritten[slug] = it.copy(archived = true) }
        state.update { now -> now.copy(articles = now.articles.filter { it.slug != slug }) }
    }

    // The line left with each version written here, by the article's name and the version's number.
    private val lines = mutableMapOf<String, Map<Int, String>>()

    override suspend fun articleVersions(slug: String): List<ArticleVersion> {
        val now = article(slug) ?: throw ServeRefused("No such article.", 200)
        return (earlier[slug].orEmpty() + now).map { ArticleVersion(it.version ?: 1, it.by, it.summary.updated, it.version?.let { v -> lines[slug]?.get(v) }.orEmpty()) }.sortedByDescending { it.version }
    }

    /** What a server tells of a pull request when its view opens, made up. */
    override suspend fun readPull(id: String, again: Boolean): PullTold {
        val pull = state.value.pullOf(id) ?: throw IllegalArgumentException("This pull request is not known here.")
        val merged = pull.state == "merged"
        val site = "https://github.com/northwind/headcount"
        return PullTold(pull.state,
            PullAbout(pull.title, "ada-example", "Makes the sample change.\n\n- The first part of it\n- The second part, with `code` in it\n\nNothing here is real.", "ada/sample-change", "main", if (merged) null else false,
                2, 14, 320, 1180, listOf("client"), if (merged) emptyList() else listOf("quinn-example"), "3 h ago".takeIf { merged }, if (merged) "riley-example" else ""),
            listOf(PullCheck("CI", "passed", "$site/actions/runs/1"), PullCheck("Installers", if (merged) "passed" else "running", "$site/actions/runs/2")),
            PullTalk(listOf(PullSaid("quinn-example", if (merged) "Good to go." else "One thing before this goes in, on the line I marked.", "5 h ago", pull.url, false, verdict = if (merged) "approved" else "asked for changes")),
                listOf(PullSaid("quinn-example", "This name says what it was, not what it is.", "5 h ago", pull.url, false, where = "src/app/main.js:42", settled = true),
                    PullSaid("ada-example", "Rebased over main.", "4 h ago", pull.url, true))),
            read = "just now")
    }

    override suspend fun article(slug: String, version: Int?): Article? = if (version != null) (earlier[slug].orEmpty() + listOfNotNull(latest(slug))).firstOrNull { it.version == version } else latest(slug)

    private fun latest(slug: String): Article? = rewritten[slug] ?: state.value.articles.firstOrNull { it.slug == slug }?.let {
        Article(it, listOf("## Summary", "A sample article. The real one is read from the company's knowledge base.",
            "## Related", "See T-428 for the redesign and ask @steve about the client core.",
            "- **Core**: everything that is not interface\n- *Interface*: what is drawn, and `nothing else`",
            "| Part | Holds |\n|---|---|\n| core | model, session |\n| app | screens |").joinToString("\n\n"), 1, "steve")
    }

    /** The sample keeps no pictures; each is named in the post, as a company names one it could not show. */
    override suspend fun post(address: Address, text: String, pictures: List<Picture>) {
        val said = (listOf(text).filter { it.isNotEmpty() } + pictures.map { "(picture: ${it.name})" }).joinToString("\n\n")
        conversations.update { all -> all + (address.whole.key to all[address.whole.key].orEmpty() + Message(nextMessage++, me.handle, "now", said)) }
    }

    // The sample's settings are kept in memory like the rest of it, so each page can be tried.
    private val browsers = MutableStateFlow(listOf(Row("1", "This phone (this one)", listOf("Signed in 2 Dec 2026", "Last used just now", "Remembered until 1 Jan 2027")),
        Row("2", "Desktop app on WORKSTATION", listOf("Signed in 20 Nov 2026", "Last used 3 h ago")), Row("3", "A browser", listOf("Signed in 1 Nov 2026", "Last used 9 d ago"))))
    private val watches = MutableStateFlow(listOf(Row("1", "T-428", listOf("a ticket")), Row("2", "ticket.created", listOf("a kind of event", "Only Web, not yet assigned"))))
    private val tokens = MutableStateFlow(listOf(Row("1", "Nightly report", listOf("May read in every company you can open", "Starts hc_pat_4f2a…", "Expires 1 Mar 2027 · last used 6 h ago"))))

    // What the sample's server runs with, kept as a server keeps it: what its file says, and what holds. A change that
    // counts after a restart waits for one, and the restart takes it up.
    private class Kept(val key: String, val about: String, val kind: String, val takes: String, val default: String? = null, var saved: String? = null, var value: String? = saved, val origin: String? = null,
        val fixed: Boolean = false, val choices: List<String> = emptyList(), val least: Int? = null, val most: Int? = null) {
        val waits get() = !fixed && takes == "restart" && saved != value
    }
    private val runs = listOf(
        Kept("max_agents", "the most agent turns run at once", "number", "now", "100", "12", least = 1, most = 1000),
        Kept("paused", "true starts with all agents paused until someone resumes them", "toggle", "restart", "false"),
        Kept("model", "the Claude model sessions use when nothing names one", "text", "turn"),
        Kept("codex_network", "off removes network access from Codex agents", "choice", "turn", "on", choices = listOf("on", "off")),
        Kept("port", "the port answered on", "number", "restart", "4780", least = 0, most = 65535),
        Kept("allowed_origins", "other origins whose pages may call the API, comma-separated and exact", "text", "now", value = "http://127.0.0.1:8765", origin = "environment"),
        Kept("serve_home", "the folder holding companies.json and the sign-in database", "text", "restart", value = "D:\\Companies", origin = "command line", fixed = true),
        Kept("codex_sandbox", "the sandbox Codex agents run in", "choice", "turn", "confined", fixed = true, choices = listOf("confined", "full")))
    // Until when the sample's server is away, restarting.
    private var away = 0L
    private fun askServer(path: String, body: JsonObject): JsonElement {
        if (System.currentTimeMillis() < away) throw ServeUnavailable("Could not reach Serve.")
        if (path.endsWith("/restart")) {
            if ((body["dry_run"] as? JsonPrimitive)?.content == "false") {
                away = System.currentTimeMillis() + 6_000
                for (one in runs) if (one.waits) one.value = one.saved
                // A version that was put in place runs from here on, on trial for a while after the server is back.
                staged?.let { previous = version; version = it; staged = null; trial = away + 8_000 }
            }
            return buildJsonObject { put("interrupted", buildJsonArray { repeat(state.value.people.count { it.state == AgentState.Working }) { add(JsonObject(emptyMap())) } }) }
        }
        for ((key, to) in (body["changes"] as? JsonObject).orEmpty()) {
            val one = runs.first { it.key == key }
            val saved = (to as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            if (saved != null && one.kind == "number" && saved.toIntOrNull()?.let { it >= one.least!! && it <= one.most!! } != true)
                throw ServeRefused("\"$key\" must be a whole number from ${one.least} to ${one.most}, not \"$saved\".", 400)
            one.saved = saved
            if (one.takes != "restart") one.value = saved
        }
        return buildJsonObject {
            put("file", "D:\\Headcount\\headcount.conf")
            put("restart_needed", runs.any { it.waits })
            put("settings", buildJsonArray { for (one in runs) add(buildJsonObject {
                put("key", one.key); put("about", one.about); put("kind", one.kind); put("takes", one.takes); put("value", one.value); put("saved", one.saved); put("default", one.default)
                put("from", one.origin ?: if (one.saved != null) "file" else "default"); put("editable", !one.fixed); put("restart_needed", one.waits)
                put("choices", buildJsonArray { one.choices.forEach { add(JsonPrimitive(it)) } }); one.least?.let { put("least", it) }; one.most?.let { put("most", it) }
            }) })
        }
    }
    private val running = ServerSettings({ path, body -> askServer(path, body) })

    // The version the sample's server runs and what it knows of others, played as a server run by its service: fetching
    // a version takes a moment, a restart changes over to it, and it is on trial for a while then.
    private var version = "0.4.0"
    private var staged: String? = null
    private var previous: String? = "0.3.2"
    private var automatic = "tell"
    private var fetching: Pair<String, Long>? = null
    private var trial = 0L
    private var checked = System.currentTimeMillis() - 20 * 60_000
    private fun askUpdates(path: String, body: JsonObject): JsonElement {
        val at = System.currentTimeMillis()
        if (path.endsWith("/restart")) return askServer(path, body)
        if (at < away) throw ServeUnavailable("Could not reach Serve.")
        fetching?.takeIf { at >= it.second }?.let { staged = it.first; fetching = null }
        when (path.substringAfterLast('/')) {
            "check" -> checked = at
            "install" -> fetching = ((body["version"] as? JsonPrimitive)?.content ?: "0.5.0") to at + 4_000
            "back" -> { staged = previous; previous = null }
            "automatic" -> automatic = (body["mode"] as? JsonPrimitive)?.content ?: automatic
        }
        return buildJsonObject {
            put("service", true); put("version", version); put("trying", at < trial); put("staged", staged); put("previous", previous); put("doing", fetching?.let { "Fetching version ${it.first}" })
            put("checked_at", java.time.Instant.ofEpochMilli(checked).toString()); put("automatic", automatic)
            put("latest", buildJsonObject { put("version", "0.5.0"); put("newer", version != "0.5.0"); put("published_at", "2026-12-20T10:00:00Z") })
            if (automatic == "install" && staged != null) put("restart", buildJsonObject { put("version", staged); put("at_latest", java.time.Instant.ofEpochMilli(at + 3_600_000).toString()) })
        }
    }
    private val updates = ServerUpdates({ path, body -> askUpdates(path, body) })

    // Other companies, as a server that pairs them tells of them: one on another server in use, one next door that
    // chats and is not paired, and an older chat that cannot be tied to a company.
    private val ownServer = "5de8d453-e25d-4862-97b4-84ab461c1441"
    private val farServer = "ddba403a-1c24-4324-8303-58633f8a97f7"
    private fun peerOf(server: String, company: String, id: String, title: String) = buildJsonObject { put("server", server); put("company", company); put("id", id); put("title", title) }
    private fun pairOf(pair: String, name: String, state: String, peer: JsonObject, local: Boolean, code: String? = null) =
        buildJsonObject { put("pair", pair); put("name", name); put("state", state); put("peer", peer); put("local", local); code?.let { put("code", it) } }
    private fun writtenTo(name: String, server: String?, company: String?, paired: Boolean, chats: Int, waiting: Int, since: String?, certain: Boolean) =
        buildJsonObject { put("name", name); put("server", server); put("company", company); put("paired", paired); put("chats", chats); put("waiting", waiting); put("since", since); put("certain", certain) }
    private var paired = listOf(pairOf("p-1", "linux", "active", peerOf(farServer, "9f7c7747-4a46-4517-abd7-0bf4b88e3f6a", "headcount", "Headcount"), local = false))
    private var invited = 1
    private var waits = mapOf("openwatt" to 2, "studio" to 1)
    private fun readPairs(): JsonElement = buildJsonObject {
        put("server", ownServer); put("company", "b33e71a1-892b-43dd-b6fe-42da4f2f36db")
        put("pairs", buildJsonArray { for (one in paired) add(one) })
        put("chats", buildJsonArray {
            add(writtenTo("linux", farServer, "9f7c7747-4a46-4517-abd7-0bf4b88e3f6a", paired.any { (it["pair"] as JsonPrimitive).content == "p-1" }, 6, 0, null, true))
            add(writtenTo("openwatt", ownServer, "0c1d2e3f-aaaa-4bbb-8ccc-123456789abc", false, 3, waits["openwatt"] ?: 0, "2026-12-28T10:00:00.000Z", true))
            add(writtenTo("studio", null, null, false, 1, waits["studio"] ?: 0, "2026-12-02T10:00:00.000Z", false))
        })
    }
    private fun askPairs(path: String, body: JsonObject): JsonElement {
        fun given(key: String) = (body[key] as? JsonPrimitive)?.content
        val design = peerOf(farServer, "77777777-4a46-4517-abd7-0bf4b88e3f6a", "design", "Design studio")
        when (path) {
            "pairs/invite" -> {
                val pair = "p-" + ++invited
                val server = given("server") ?: ownServer
                paired = paired + pairOf(pair, given("name") ?: "theirs", "invited", peerOf(server, given("company").orEmpty(), "", ""), local = server == ownServer)
                return buildJsonObject { put("pair", pair); put("invitation", "hc_pair_sample-of-an-invitation-that-is-handed-to-the-other-manager"); put("until", java.time.Instant.now().plusSeconds(900).toString()) }
            }
            "pairs/read" -> return buildJsonObject { put("invitation", buildJsonObject {
                put("pair", "p-design"); put("from", design); put("address", "https://design.example"); put("until", java.time.Instant.now().plusSeconds(600).toString()); put("local", false) }) }
            "pairs/accept" -> if (paired.none { (it["pair"] as JsonPrimitive).content == "p-design" }) paired = paired + pairOf("p-design", given("name") ?: "design", "unconfirmed", design, local = false, code = "ABCD-EFGH-JKLM")
            "pairs/confirm" -> throw ServeRefused("That is not the code the other company's manager is shown.", 400)
            "pairs/end" -> paired = paired.filter { (it["pair"] as JsonPrimitive).content != given("pair") }
            "pairs/drop" -> waits = waits - given("name").orEmpty()
        }
        return JsonObject(emptyMap())
    }
    private val pairs = Pairs({ readPairs() }, { path, body -> askPairs(path, body) }, "northwind")

    // What Claude Code remembers in the sample, by folder: the name, the one line and the whole of each. The Web project works in the first.
    private val claudeFolders = linkedMapOf(
        "D--Code-web" to listOf(Triple("code-style", "Tabs, not spaces", "Use **tabs**."), Triple("deploy", "Deploy with the release script", "Deploy with the release script, never by hand.")),
        "D--Notes" to listOf(Triple("reading-list", "Papers to read before the redesign", "Three papers on sync, in the shared folder.")))
    private fun askClaude(path: String, body: JsonObject): JsonElement {
        fun said(key: String) = (body[key] as? JsonPrimitive)?.content.orEmpty()
        val held = notesOf(said("scope"))
        val there = claudeFolders[said("folder")].orEmpty()
        return when (path) {
            "claude-memories/folders" -> buildJsonObject { put("folders", buildJsonArray { for ((folder, holds) in claudeFolders) add(buildJsonObject {
                put("folder", folder); put("count", holds.size + 1); if (folder == "D--Code-web" && said("project") == "web") put("path", "D:\\Code\\web") }) }) }
            "claude-memories/preview" -> buildJsonObject { put("rows", buildJsonArray {
                for ((key, line, text) in there) add(buildJsonObject { put("file", "$key.md"); put("key", key); put("summary", line)
                    put("status", held[key].let { if (it == null) "new" else if (it.first == line && it.second.text == text) "same" else "update" }) })
                add(buildJsonObject { put("file", "empty.md"); put("key", JsonNull); put("status", "skip"); put("reason", "empty body") }) }) }
            "claude-memories/import" -> {
                val keys = (body["keys"] as? kotlinx.serialization.json.JsonArray).orEmpty().map { (it as JsonPrimitive).content }
                val wanted = there.filter { it.first in keys }
                val (changed, added) = wanted.filter { held[it.first].let { now -> now == null || now.first != it.second || now.second.text != it.third } }.partition { it.first in held }
                for ((key, line, text) in changed + added) held[key] = line to MemoryText(text, "just now", me.handle, (++written).toString(), line)
                buildJsonObject { for ((name, those) in listOf("added" to added, "updated" to changed, "unchanged" to wanted - changed.toSet() - added.toSet())) put(name, buildJsonArray { for (one in those) add(JsonPrimitive(one.first)) }) }
            }
            else -> throw ServeRefused("No $path.", 404)
        }
    }
    override suspend fun mayRaise(): Boolean = mayRaiseLimit { path, body -> askServer(path, body) }

    override fun settings(): List<SettingsPage> = listOf(
        SettingsPage("browsers", "Personal", "Signed-in browsers and apps", "Everywhere you are signed in. Signing one out ends it there at once.") {
            listOf(Section(fields = listOf(Field.Table("Browsers and apps", browsers.value, listOf(RowAction("Sign out", danger = true, confirm = "Sign this one out?") { row -> browsers.update { it - row } })))))
        },
        SettingsPage("following", "Personal", "Following", "You are told about your own tickets and chats without asking. These are what you follow besides.") {
            listOf(Section(fields = listOf(Field.Table("What you follow", watches.value, listOf(RowAction("Stop following") { row -> watches.update { it - row } }),
                add = Field.Form("Follow something", listOf(Input.Choice("target_type", "Kind", listOf("ticket" to "a ticket", "conversation" to "a chat", "staff" to "a person"), "ticket"),
                    Input.Text("target", "What", "A ticket as T-12, a chat as C-5, a person as @handle.")), submit = "Follow") { made ->
                    val what = made["target"].orEmpty().trim()
                    if (what.isEmpty()) throw IllegalArgumentException("Say what to follow.")
                    watches.update { it + Row("w${it.size + 1}", what, listOf("a " + made["target_type"].orEmpty())) }
                    null
                }, empty = "You follow nothing besides your own."))))
        },
        SettingsPage("tokens", "Personal", "Access tokens", "A token lets a script act as you. It is shown once, when it is made, and cannot be read again.") {
            listOf(Section(fields = listOf(Field.Table("Your tokens", tokens.value, listOf(RowAction("Revoke", danger = true, confirm = "Revoke this token? Whatever uses it stops working.") { row -> tokens.update { it - row } }),
                add = Field.Form("New token", listOf(Input.Text("label", "Name"), Input.Choice("scope", "May", listOf("read" to "read", "read_write" to "read and write"), "read"),
                    Input.Choice("days", "Expires", listOf("30" to "in 30 days", "90" to "in 90 days", "" to "never"), "30")), submit = "Make the token", about = "Copy the token when it is shown. It is not shown again.") { made ->
                    val label = made["label"].orEmpty().ifBlank { throw IllegalArgumentException("Give the token a name.") }
                    tokens.update { it + Row("t${it.size + 1}", label, listOf("May " + (if (made["scope"] == "read") "read" else "read and write") + " in every company you can open", "Starts hc_pat_sample…", "Never used")) }
                    "hc_pat_sample_0000000000000000"
                }, empty = "You have no tokens."))))
        },
        SettingsPage("projects", "Company", "Projects", "What the company is building and who leads each.") {
            listOf(Section(fields = listOf(Field.Table("Projects", PROJECTS.map { Row(it.first, it.second) }, page = { row ->
                val claude = ClaudeMemories("P:" + row.id, row.title, { buildJsonArray { add(buildJsonObject { put("name", "anthropic"); put("provider", "claude") }) } }, { path, body -> askClaude(path, body) })
                SettingsPage("project:" + row.id, "Company", row.title, "A project: what it is called, who leads it and where it stands.") { listOfNotNull(claude.section()) }
            }))))
        },
        pairs.page,
        updates.page,
        running.page,
    )

    override suspend fun stoppages(): Stoppages = state.value.let { now ->
        Stoppages(
            blocked = now.tickets.filter { it.status == "blocked" }.take(3).mapIndexed { at, it -> BlockedTicket(it.id, it.title, listOf("Waiting on D-14: the replay depth is not decided.", "The staging Serve has no test account.", null)[at % 3], listOf("D-14", "@manu", null)[at % 3], it.assignee, listOf("2 h", "40 min", "1 d")[at % 3] + " ago") },
            silent = listOf(SilentAgent("hugo", "T-446", "Rework the inbox", "steve", "3 h ago")),
            reasons = listOf(ReasonCount("Waiting on someone", 14, 212), ReasonCount("Blocked", 3, 41), ReasonCount("Nothing left to do", 22, 380), ReasonCount("Needs a person", 2, 19), ReasonCount("Something else", 4, 57)),
            others = listOf(ReasonCount("Waiting for the merge train to pass T-412", 2, 9), ReasonCount("Out of context; handed over", 1, 6), ReasonCount("The reviewer asked for a rest", 1, 2)),
            weeks = listOf("1 Dec" to listOf(9, 2, 15, 1, 3), "8 Dec" to listOf(12, 4, 19, 0, 2), "15 Dec" to listOf(11, 1, 24, 3, 5), "22 Dec" to listOf(14, 3, 22, 2, 4)).map { (label, counts) ->
                StopWeek(label, listOf("Waiting on someone", "Blocked", "Nothing left to do", "Needs a person", "Something else").zip(counts).filter { it.second > 0 }.toMap()) },
            asked = ReasonCount("", 6, 88), unanswered = ReasonCount("", 1, 7))
    }

    private val sent = MutableStateFlow(listOf(
        Notice("5", "T-431 passed review round 1.", "1 h ago", "09:02", false),
        Notice("4", "@riley in C-3:41 \"Release planning\": The replay depth is the last open point.", "2 h ago", "08:10", false, chat = "C-3"),
        Notice("3", "The staging Serve restarts at noon. Save what you have open.", "3 h ago", "07:15", false, urgent = true, announced = true),
        Notice("2", "T-412 was assigned to @morgan.", "1 d ago", "Yesterday 16:40", true),
        Notice("1", "@design:alex in C-9:2 \"Icons\": The new set is in T-88 on our side.", "2 d ago", "Mon 11:05", true, afar = true, chat = "C-9")))

    override suspend fun notices(): List<Notice> = sent.value

    override suspend fun readNotices() { sent.update { all -> all.map { it.copy(read = true) } }; state.update { it.copy(unreadNotices = 0) } }

    override suspend fun announce(message: String, recipients: List<String>, delivery: String, ticket: String?) {
        // Whoever announces is not told their own announcement; it is listed here so that there is something to see.
        sent.update { all -> listOf(Notice((all.size + 1).toString(), message, "just now", "now", true, announced = true)) + all }
    }

    // What a made-up company cost: the same shape whatever is asked, a little less the narrower the question.
    override suspend fun cost(of: String, span: String): Cost {
        val (count, each) = when (span) { "1h" -> 12 to "min"; "24h" -> 24 to "h"; "7d" -> 7 to "d"; "30d" -> 30 to "d"; else -> 12 to "wk" }
        val share = if (of == "all") 1.0 else 0.3
        val bars = (0 until count).map { at -> val wave = 1 + ((at * 7) % 5) * share; Triple(at, wave * 2.1, wave * 0.6) }
        fun money(v: Double) = "$" + String.format(java.util.Locale.US, "%.2f", v)
        val now = state.value
        val name = if (of == "all") null else if (of.startsWith("@")) now.person(of.drop(1))?.name ?: of else of.removePrefix("P:")
        return Cost(name, (count * 9 * share).toInt(), Address.ofRef(of)?.let { it to if (of.startsWith("@")) "Open the chat" else "Open the ticket" },
            Measured("≈ " + money(bars.sumOf { it.second + it.third }), "A mixed total: covered by a plan, estimated at API prices",
                listOf(Band("claude", "Claude", money(bars.sumOf { it.second }), "Covered by a plan"), Band("codex", "Codex", "≈ " + money(bars.sumOf { it.third }), "At API prices")),
                bars.map { (at, claude, codex) -> Bar("${count - at} $each ago", "${count - at} $each", "9 turns", mapOf("claude" to claude, "codex" to codex), mapOf("claude" to money(claude), "codex" to "≈ " + money(codex))) }, null),
            Measured("${count * 3}M", "tokens", listOf(Band("input", "Input", "${count}M"), Band("output", "Output", "${count / 2 + 1}M"), Band("cache_read", "From the cache", "${count}M"), Band("cache_write", "To the cache", "${count / 2}M")),
                bars.map { (at, claude, _) -> Bar("${count - at} $each ago", "${count - at} $each", "9 turns", mapOf("input" to claude * 4e5, "output" to claude * 2e5, "cache_read" to claude * 4e5, "cache_write" to claude * 1e5),
                    mapOf("input" to "${(claude * 400).toInt()}k", "output" to "${(claude * 200).toInt()}k", "cache_read" to "${(claude * 400).toInt()}k", "cache_write" to "${(claude * 100).toInt()}k")) }, null),
            if (of != "all") emptyList() else listOf(
                CostTable("By person", "Person", now.people.filter { it.kind == PersonKind.Agent }.take(6).mapIndexed { at, it -> CostRow(it.name, Address.cost("@" + it.handle), money(41.0 / (at + 1)), null, "${40 / (at + 1)}M", 300 / (at + 1)) }, null),
                CostTable("By ticket", "Ticket", now.tickets.take(5).mapIndexed { at, it -> CostRow(it.id + " " + it.title, Address.cost(it.id), money(22.0 / (at + 1)), null, "${20 / (at + 1)}M", 120 / (at + 1)) }, null)),
            listOf("The total adds up money that was spent, that a plan covered and that is estimated, so it is no bill.", "A turn is counted when it ends. Days are those of UTC."))
    }

    override suspend fun fullness(account: String): Fullness {
        val limits = state.value.accounts.firstOrNull { it.name == account }?.windows.orEmpty()
        return Fullness(account, false, null, limits.mapIndexed { n, window ->
            val used = (0 until 10).map { at -> ((at * 37 + n * 23 + account.length * 11) % 70 + 30).toDouble() }
            LimitPast(window.label, "${window.used}% used now, resets in ${window.resets}", "${used.average().toInt()}% used on average when it reset, over 10 times.",
                used.mapIndexed { at, v -> Bar("${10 - at} resets ago", "${10 - at} ago", null, mapOf("used" to v), mapOf("used" to "${v.toInt()}%")) },
                used.reversed().mapIndexed { at, v -> listOf("${at + 1} resets ago", "${v.toInt()}%", "${120 + at * 7}", "$" + (30 + at) + ".00", "${12 + at}M") },
                emptyList(), null)
        })
    }

    override suspend fun goneAccounts(): List<Fullness> = emptyList()

    // An agent is added here as in a company, and is there at once: a job is no more than what the agent is said to do.
    override fun hire(first: Boolean): HireForm = HireForm(object : Hires {
        private val runsOn = listOf(Triple(WORK, "claude", "Opus 5.5"), Triple(GPT, "codex", "Sol"), Triple(GEMINI, "gemini", "Neon"))
        private fun titles() = state.value.people.filter { it.kind == PersonKind.Agent && it.pool == null }.map { it.role }.distinct()

        override suspend fun read() = SignIns(runsOn.mapIndexed { at, (name, maker, model) ->
            SignIn(at + 1L, name, maker, name, true, "$model · ${ACCOUNTS.first { it.name == name }.fullest?.used ?: 0}% used", null, model)
        }, emptyList())
        override suspend fun check(one: SignIn) = read()
        override fun jobs() = titles()
        override fun joins(job: String): Job? = titles().indexOfFirst { it.equals(job.trim(), ignoreCase = true) }.takeIf { it >= 0 }?.let { Job(it.toLong(), handleFromName(titles()[it]), titles()[it]) }

        override suspend fun add(name: String, job: String, joins: Job?, account: SignIn?): String {
            val called = name.trim()
            val handle = handleFromName(called)
            if (handle.isEmpty()) throw IllegalArgumentException("The name needs a letter or a digit to make a handle from.")
            if (state.value.person(handle) != null) throw IllegalStateException("@$handle is taken. Choose another name.")
            // One who joins a job runs on what the others in it run on.
            val like = joins?.let { joined -> state.value.people.firstOrNull { it.role == joined.title } }
            val on = runsOn.firstOrNull { it.first == (like?.account ?: account?.name) } ?: runsOn.first()
            state.update { now -> now.copy(people = now.people + agent(handle, called, joins?.title ?: job.trim(), AgentState.Sleeping, now.me, on.first, like?.model ?: on.third, like?.effort ?: Effort.High, "Added just now, and yet to be spoken to")) }
            return handle
        }
    }, first)

    override val teamWork = object : TeamWork {
        override suspend fun models(): List<Triple<String, String, String>> = listOf(Triple("Claude Max · work", "opus-5-5", "Opus 5.5"), Triple("Claude Max · work", "sonnet-5", "Sonnet 5"), Triple("ChatGPT Pro", "gpt-sol", "Sol"))

        // The work goes along at once here, where a company waits for the brief to arrive.
        override suspend fun handOver(handle: String, to: String, note: String) {
            val from = state.value.people.firstOrNull { it.handle == handle } ?: return
            become(to) { it.copy(tickets = (it.tickets + from.tickets).distinct()) }
            become(handle) { it.copy(tickets = emptyList()) }
            retire(handle)
        }

        override suspend fun start(position: String, ticket: String?, brief: String, account: String?, model: String?, effort: String?): String? {
            val handle = "worker-" + (state.value.people.count { it.pool != null } + 1)
            val doing = ticket?.let { id -> state.value.tickets.firstOrNull { it.id == id }?.title } ?: brief.lineSequence().first()
            state.update { now ->
                seated(now.copy(people = now.people + Person(handle, handle.replaceFirstChar(Char::uppercase), now.pools.firstOrNull { it.id == position }?.title ?: position, PersonKind.Agent, AgentState.Crowded, now.me,
                    doing = doing, tickets = listOfNotNull(ticket), pool = position, live = true),
                    tickets = now.tickets.map { if (it.id == ticket) it.copy(assignee = handle, status = "in progress") else it }))
            }
            return handle
        }
    }

    override fun turn(handle: String): Flow<Turn?> = state.map { now -> now.people.firstOrNull { it.handle == handle && it.state == AgentState.Working }?.let { Turn(handle, handle) } }

    override suspend fun stop(turn: Turn) = become(turn.of) { it.copy(state = AgentState.Stopped, doing = "Stopped: its turn was stopped") }

    override fun isStopping(turn: Turn): Boolean = false

    override suspend fun pause(handle: String, paused: Boolean, now: Boolean) = become(handle) {
        if (paused) it.copy(state = AgentState.Paused, doing = "Paused") else it.copy(state = AgentState.Stopped, doing = "Stopped: nothing assigned")
    }

    private fun become(handle: String, how: (Person) -> Person) = state.update { now -> seated(now.copy(people = now.people.map { if (it.handle == handle) how(it) else it })) }

    // This server has room for one more agent than worked when it was opened. One that is to start takes a free place
    // if there is one, the longest waiting first; the rest wait, and the team is told that there is no place.
    private val places = state.value.people.count { it.state == AgentState.Working } + 1

    private fun seated(now: Snapshot): Snapshot {
        var free = places - now.people.count { it.state == AgentState.Working }
        val people = now.people.map { if (it.state == AgentState.Crowded && free-- > 0) it.copy(state = AgentState.Working, doing = it.doing?.substringBefore(WAITS)) else it }
        val waits = people.any { it.state == AgentState.Crowded }
        return now.copy(people = people.map { if (it.state == AgentState.Crowded && it.doing?.contains(WAITS) != true) it.copy(doing = it.doing.orEmpty() + WAITS) else it }, full = "$places of $places agents working".takeIf { waits })
    }

    override suspend fun retire(handle: String) {
        val person = state.value.people.firstOrNull { it.handle == handle } ?: return
        if (person.tickets.isNotEmpty()) throw IllegalStateException("@$handle still holds ${person.tickets.joinToString(", ")}. Reassign or finish it first.")
        // Those who reported to them report to whoever they reported to.
        state.update { now -> now.copy(people = now.people.filter { it.handle != handle }.map { if (it.reportsTo == handle) it.copy(reportsTo = person.reportsTo) else it },
            retired = listOf(person.copy(state = AgentState.Retired, reportsTo = null, doing = "Retired by a person just now", unread = 0, warmth = null)) + now.retired) }
    }

    override suspend fun restore(handle: String) {
        val person = state.value.retired.firstOrNull { it.handle == handle } ?: return
        state.update { now -> now.copy(retired = now.retired - person, people = now.people + person.copy(state = AgentState.Stopped, reportsTo = "morgan", doing = "Stopped: nothing assigned")) }
    }

    override suspend fun remove(handle: String): List<String> {
        if (state.value.retired.none { it.handle == handle }) retire(handle)
        state.update { now -> now.copy(retired = now.retired.filter { it.handle != handle }) }
        return emptyList()
    }

    override suspend fun answer(decision: String, choice: Int, note: String) {
        val address = Address.decision(decision)
        state.update { it.copy(decisions = it.decisions.filter { d -> d.id != decision }, attention = it.attention.filter { a -> a.address != address }) }
    }

    override suspend fun markRead(address: Address) {
        state.update { now ->
            now.copy(
                people = now.people.map { if (it.handle == address.handle) it.copy(unread = 0) else it },
                chats = now.chats.map { if (it.id == address.id) it.copy(unread = 0) else it },
                attention = now.attention.filterNot { it.kind == AttentionKind.Chat && it.address == address },
            )
        }
    }
}

private fun agent(handle: String, name: String, role: String, state: AgentState, reportsTo: String, account: String, model: String, effort: Effort, doing: String,
                  tickets: List<String> = emptyList(), prs: List<String> = emptyList(), unread: Int = 0, warmth: Warmth? = null) =
    // Coders and reviewers are workers from a pool; the rest hold standing roles. Those at work have a live session.
    Person(handle, name, role, PersonKind.Agent, state, reportsTo, unread, account, model, effort, doing, tickets, prs.map(::pullOfSample), warmth,
        pool = role.lowercase().takeIf { it == "coder" || it == "reviewer" }, live = state == AgentState.Working || state == AgentState.NeedsInput)

private const val WORK = "Claude Max · work"
private const val SPARE = "Claude Max · spare"
private const val GPT = "ChatGPT Pro"
private const val GEMINI = "Gemini Ultra"

private fun people(): List<Person> = listOf(
    Person("manu", "Manu", "Director", PersonKind.Human, AgentState.Human, null),
    agent("morgan", "Morgan", "Engineering manager", AgentState.Working, "manu", WORK, "Opus 5.5", Effort.High, "Running the merge train", listOf("T-412"), listOf("186", "7")),
    agent("riley", "Riley", "Server maintainer", AgentState.NeedsInput, "morgan", WORK, "Fable 5.2", Effort.Max, "Needs a decision: replay depth", listOf("T-425"), unread = 2),
    agent("steve", "Steve", "Epic lead", AgentState.Working, "morgan", SPARE, "Fable 5.2", Effort.High, "Building the workspace frame", listOf("T-428", "T-437"), listOf("9")),
    agent("ada", "Ada", "Coder", AgentState.NeedsInput, "steve", WORK, "Sonnet 5.5", Effort.Medium, "Asked for help: a staging test account", listOf("T-431"), listOf("186"), unread = 1)
        .copy(moved = Moved("Opus 5.5", "Sonnet 5.5", "claude", "safeguards", detail = "The request was flagged by a safety classifier and answered by another model.")),
    agent("quinn", "Quinn", "Reviewer", AgentState.Paused, "morgan", GPT, "Sol", Effort.High, "Paused: weekly limit reached, resumes in 3 h", warmth = Warmth.Cold),
    agent("jules", "Jules", "Coder", AgentState.Failed, "steve", SPARE, "Haiku 4.5", Effort.Low, "Could not start: no account available", listOf("T-433")),
    agent("pax", "Pax", "Coder", AgentState.Flagged, "steve", GPT, "Astra", Effort.High, "Stopped by OpenAI", listOf("T-433"))
        .copy(stop = ProviderStop("OpenAI", "cyber", "This content was flagged for possible cybersecurity risk. If this seems wrong, try rephrasing your request.",
            "https://example.com/why-flagged", "sample", "T-433 Narrow layout for phones", "S-7", "12 min ago")),
    Person("sasha", "Sasha", "Designer", PersonKind.Human, AgentState.Human, "manu"),
).map(::waking) + crowd()

/** One of them has a change of model waiting for its next turn: what it will wake on is what is shown, and what it has till then is kept beside. */
private fun waking(p: Person): Person = if (p.handle != "quinn") p else p.copy(account = WORK, model = "Opus 5.5", until = Until(p.model, p.account, p.effort?.name?.lowercase()))

private val CROWD = listOf("Nora", "Felix", "Iris", "Otto", "Lena", "Hugo", "Mira", "Theo", "Zoe", "Ravi", "Elsa", "Jonas", "Kira", "Milo", "Tess", "Abel", "Vera", "Luca")

private const val WAITS = " · waiting for a free place"

/** More agents, so the team is as full as a busy company's. Each is made the same way from its place in the list. */
private fun crowd(): List<Person> {
    val leads = listOf("ada", "steve", "riley", "morgan", "quinn")
    val runs = listOf(WORK to "Sonnet 5.5", SPARE to "Haiku 5.5", GPT to "Terra", GEMINI to "Hydrogen", WORK to "Opus 5.5", GEMINI to "Carbon", GPT to "Luna")
    val states = listOf(AgentState.Working to "Writing the change", AgentState.Working to "Running the tests", AgentState.Stopped to "Stopped: nothing assigned",
        AgentState.Working to "Reading the review", AgentState.NeedsInput to "Asked for help: access to the repository", AgentState.Sleeping to "Asleep until its review returns",
        AgentState.Paused to "Paused by its manager")
    return CROWD.mapIndexed { i, name ->
        val (account, model) = runs[i % runs.size]
        val (state, doing) = states[i % states.size]
        val busy = state == AgentState.Working || state == AgentState.NeedsInput
        agent(name.lowercase(), name, if (i % 3 == 0) "Reviewer" else "Coder", state, leads[i % leads.size], account, model, Effort.entries[i % 4], doing,
            if (busy) listOf("T-${441 + i}") else emptyList(), if (i % 4 == 1) listOf("${190 + i}") else emptyList(), if (i % 6 == 4) 1 else 0, if (i == 9) Warmth.None else null)
    }
}

/** What a pull request of the sample company is known by, from its number. */
private fun pullOfSample(number: String) = "northwind/headcount#$number"
private fun pull(number: String, title: String, ticket: String, state: String) = Pull(pullOfSample(number), "https://github.com/northwind/headcount/pull/$number", "#$number", title, state, ticket)
private fun pulls(): List<Pull> = (0 until 18).filter { it % 4 == 1 }.map { pull("${190 + it}", "Sample change ${it + 1}", "T-${441 + it}", "open") } + listOf(
    pull("186", "Sign in from a separately hosted client", "T-431", "open"),
    pull("7", "Complete the client core", "T-428", "merged"),
    pull("9", "Frame of the new interface", "T-428", "draft"),
)

private val MODELS = listOf(
    ModelInfo("Fable 5.2", "fable", "Anthropic", "Most capable"), ModelInfo("Opus 5.5", "opus", "Anthropic", "Deep work"),
    ModelInfo("Sonnet 5.5", "sonnet", "Anthropic", "Everyday"), ModelInfo("Haiku 5.5", "haiku", "Anthropic", "Fast and light"),
    ModelInfo("Haiku 4.5", "haiku", "Anthropic", "Older", old = true),
    ModelInfo("Astra", "astra", "OpenAI", "Most capable"), ModelInfo("Sol", "sol", "OpenAI", "Deep work"),
    ModelInfo("Terra", "terra", "OpenAI", "Everyday"), ModelInfo("Luna", "luna", "OpenAI", "Fast and light"),
    ModelInfo("Carbon", "carbon", "Google", "Most capable"), ModelInfo("Neon", "neon", "Google", "Everyday"), ModelInfo("Hydrogen", "hydrogen", "Google", "Fast and light"),
)

private val ACCOUNTS = listOf(
    Account(WORK, "Anthropic", listOf(LimitWindow("5 hours", "5h", 71, 66, "1 h 40 m"), LimitWindow("Week", "wk", 38, 57, "3 d", LimitPart("Fable", 16, 16.0)), LimitWindow("Week, Opus", "wk Opus", 64, 57, "3 d"), LimitWindow("Fable", "Fable", 32, null, "3 d"))),
    Account(SPARE, "Anthropic", listOf(LimitWindow("5 hours", "5h", 4, 3, "4 h 50 m"), LimitWindow("Week", "wk", 92, 86, "1 d"))),
    Account(GPT, "OpenAI", listOf(LimitWindow("5 hours", "5h", 12, 20, "4 h"), LimitWindow("Week", "wk", 100, 98, "3 h"))),
    Account(GEMINI, "Google", listOf(LimitWindow("Week", "wk", 51, 29, "5 d"))),
)

private fun tickets(): List<TicketSummary> {
    val verbs = listOf("Tighten", "Document", "Test", "Rework", "Speed up", "Fix")
    val things = listOf("the session picker", "account rotation", "the cost report", "ticket filters", "the review packet", "forge sync", "the inbox")
    val statuses = listOf("in progress", "open", "review", "open", "blocked", "done")
    return (0 until 30).map { i ->
        TicketSummary("T-${441 + i}", "${verbs[i % 6]} ${things[i % 7]}", statuses[i % 6], CROWD.getOrNull(i)?.lowercase(), if (i % 2 == 1) "Web" else "Server", "Sample ticket")
    } + listOf(
        TicketSummary("T-412", "Run the merge train for this week", "in progress", "morgan", "Server", "Three PRs queued, one waiting on CI"),
        TicketSummary("T-425", "Event stream for live state", "blocked", "riley", "Server", "Waiting on a decision about replay depth"),
        TicketSummary("T-428", "Redesign the web client", "in progress", "steve", "Web", "Scaffold of the workspace frame"),
        TicketSummary("T-431", "Sign in from a separately hosted client", "review", "ada", "Server", "Round 2 with the reviewer"),
        TicketSummary("T-433", "Narrow layout for phones", "open", "jules", "Web", "Could not start: no account available"),
        TicketSummary("T-437", "Cost view by project", "open", null, "Web", "Not started"),
    )
}

/** The sample's chat with someone of another company. */
private const val PEER = "chat/C-95"

private val CHATS = listOf(
    Chat("C-88", "Release planning", listOf("manu", "morgan", "riley", "steve"), "Morgan: Friday still looks right if the stream lands.", 3),
    Chat("C-91", "Client redesign", listOf("manu", "steve", "sasha"), "Sasha: The rail feels right at this width."),
    Chat("C-93", "Flaky browser test", listOf("ada", "quinn", "steve"), "Quinn: Passes alone, fails under load."),
    Chat("C-95", "@manu ↔ @design:alex", listOf("manu", "design:alex"), "Alex: Our T-12 has the new marks.", peer = true),
)

private val ARTICLES = listOf(
    ArticleSummary("deploy-process", "How we deploy", listOf("process", "server"), "2 days ago"),
    ArticleSummary("review-criteria", "What a review checks", listOf("process"), "last week"),
    ArticleSummary("client-architecture", "Web client: core and interface", listOf("web", "architecture"), "today"),
    ArticleSummary("forge-setup", "Connecting a GitHub repository", listOf("integrations"), "3 weeks ago"),
)

/** What waits on the person, most costly to leave first. */
private val ATTENTION = listOf(
    AttentionItem(AttentionKind.Decision, Address.decision("D-14"), "riley", "How far back should the event stream replay?", "Blocked for 2 h · T-425"),
    AttentionItem(AttentionKind.Help, Address.chatWith("ada"), "ada", "Needs a test account on the staging Serve", "Asked 40 min ago · T-431"),
    AttentionItem(AttentionKind.Chat, Address.chat("C-88"), "morgan", "Release planning", "3 new messages"),
    AttentionItem(AttentionKind.Chat, Address.chatWith("riley"), "riley", "Riley", "2 new messages"),
    AttentionItem(AttentionKind.Stop, Address.chatWith("pax"), "pax", "Pax was stopped by OpenAI", "T-433 Narrow layout for phones · 12 min ago"),
    AttentionItem(AttentionKind.Failure, Address.chatWith("jules"), "jules", "Jules could not start", "No account available · T-433"),
    AttentionItem(AttentionKind.Notice, Address.ticket("T-431"), "quinn", "T-431 passed review round 1", "1 h ago"),
)

private val DECISIONS = listOf(
    Decision("D-14", "riley", "T-425", "How far back should the event stream replay after a reconnect?",
        listOf("Last 100 events", "Everything since the last seen event", "Nothing; the client reads state again"), "2 h",
        "A client that reconnects has missed some events. Replaying everything is exact but unbounded; replaying nothing is simple but costs a full read of state. See T-425 and kb:client-architecture."),
)

private val CONVERSATIONS: Map<String, List<Message>> = mapOf(
    "chat/@riley" to listOf(
        Message(1, "manu", "09:12", "How is the event stream going?"),
        Message(2, "riley", "09:14", "The stream itself works on T-425. What is open is how far back it replays after a reconnect."),
        Message(3, "riley", "09:15", "I filed D-14 for that. I am blocked until it is answered; @morgan knows."),
        Message(4, "riley", "11:02", "Still waiting on D-14. Everything else for #186 is ready."),
    ),
    "chat/@ada" to listOf(
        Message(5, "ada", "10:31", "Round 2 on T-431 wants CI evidence for the revised head."),
        Message(6, "ada", "10:34", "The browser test needs a test account on the staging Serve. Could you make one, or tell me who can?"),
    ),
    "chat/@jules" to listOf(Message(7, "jules", "08:50", "I could not start on T-433: no account was available for Haiku 4.5.")),
    "chat/@steve" to listOf(
        Message(8, "steve", "yesterday", "The core is merged in #7. I am building the frame on top of it in #9."),
        Message(9, "manu", "yesterday", "Good. Keep the visual part replaceable."),
        Message(10, "steve", "09:40", "It is: nothing under the interface folder is imported by the core. See kb:client-architecture."),
    ),
    "chat/C-88" to listOf(
        Message(11, "morgan", "09:00", "Release planning for Friday. Three PRs are queued."),
        Message(12, "riley", "09:05", "T-425 has to land first, and it waits on D-14."),
        Message(13, "steve", "09:20", "The web side is independent of that."),
        Message(14, "morgan", "09:31", "Friday still looks right if the stream lands."),
    ),
    "chat/C-91" to listOf(Message(15, "steve", "yesterday", "The rail is 44 wide now."), Message(16, "sasha", "yesterday", "The rail feels right at this width.")),
    "chat/C-93" to listOf(Message(17, "ada", "2 days ago", "The sign-in test fails one run in ten."), Message(18, "quinn", "2 days ago", "Passes alone, fails under load."), Message(19, "steve", "yesterday", "Riley said why in C-88:12.")),
    PEER to listOf(Message(20, "manu", "yesterday", "Could you send the new marks?"), Message(21, "design:alex", "09:10", "Our T-12 has the new marks. Ask @sam if one is missing.", afar = true)),
)

private val PROJECTS = listOf("web" to "Web", "server" to "Server")
private fun kindOf(kind: String) = when (kind) { "risk" -> ItemKind.Risk; "consideration" -> ItemKind.Consideration; "check" -> ItemKind.Check; else -> ItemKind.Scope }

/** A detail made the same way for every ticket; the few the sample talks about say more. */
private fun detailOf(t: TicketSummary): TicketDetail {
    val known = t.now != "Sample ticket"
    return TicketDetail(
        mayCode = true,
        kind = "epic".takeIf { t.id == "T-428" }, due = when (t.id) { "T-431" -> "2026-01-09"; "T-428" -> "2027-03-01"; else -> null }, milestone = "M-2".takeIf { known }, created = "6 d ago", updated = "40 min ago",
        from = TicketLink("T-412", "Run the merge train for this week", "in progress").takeIf { t.id == "T-437" },
        folders = if (t.id == "T-431") listOf("D:/work/headcount") else emptyList(),
        spend = if (t.status == "open") null else Spend("$4.20", "12 turns.\n310k tokens in, 42k out, 2.1M from or to the cache."),
        issue = ("https://github.com/northwind/headcount/issues/52" to "northwind/headcount#52").takeIf { t.id == "T-433" },
        links = if (t.id == "T-431") listOf(Linked("kb:deploy-process", "Deploy process", "How it reaches staging"), Linked("C-88", "Client sign-in", null)) else emptyList(),
        signedOff = SignOff("quinn", "2 d ago", true, "Both rounds answered; CI green on the final head.", listOf("https://github.com/northwind/headcount/pull/186" to "4f2a9c01d3e7b5a6")).takeIf { t.status == "done" },
        runs = if (t.status in setOf("review", "done")) listOf(
            ProofRun("R-9", "npm test", 0, "D:/work/headcount", t.assignee ?: "morgan", "1 h ago", 94, "Full suite passes on the final head", null, "test 39 ... ok\ntest 40 ... ok\n\n40 passed, 0 failed", true, false),
            ProofRun("R-8", "npm run lint", 1, "D:/work/headcount", t.assignee ?: "morgan", "3 h ago", 12, null, "Before the fix.", "src/a.ts:3 unused variable\n1 problem", false, false)) else emptyList(),
        code = when (t.id) { "T-431" -> listOf("186"); "T-428" -> listOf("7", "9"); else -> emptyList() }.map { CodeRef(it, 1, pull = "https://github.com/northwind/headcount/pull/$it") },
        summary = t,
        priority = if (t.id in setOf("T-431", "T-428", "T-425")) "high" else "normal",
        owner = "morgan",
        tags = listOf(t.project.lowercase()),
        brief = listOf("## Problem", if (known) "${t.title}: this is what the sample company is working on." else "A sample ticket with a plain brief.",
            "## Desired outcome", "The work is done, reviewed and landed, and the result is written here.",
            "## Constraints", "Other work in flight is left alone.").joinToString("\n\n"),
        items = listOf(
            TicketItem(ItemKind.Scope, "The change itself", if (t.status == "open") ItemState.Open else ItemState.Done, "Written and pushed.".takeIf { t.status != "open" }),
            TicketItem(ItemKind.Scope, "Tests for the change", if (t.status in setOf("review", "done")) ItemState.Done else ItemState.Open),
            TicketItem(ItemKind.Risk, "Touches code another ticket is changing"),
            TicketItem(ItemKind.Check, "Full suite passes on the final head", if (t.status == "done") ItemState.Done else ItemState.Open),
            TicketItem(ItemKind.Check, "CI passes on the pull request", if (t.status == "done") ItemState.Done else ItemState.Open),
        ).mapIndexed { at, item -> item.copy(id = (at + 1).toString()) },
        prs = when (t.id) { "T-431" -> listOf("186"); "T-428" -> listOf("7", "9"); else -> emptyList() }.map(::pullOfSample),
        dependsOn = when (t.id) { "T-431" -> listOf("T-425"); "T-433" -> listOf("T-428"); else -> emptyList() },
        waiting = when (t.id) {
            "T-425" -> Address.decision("D-14") to "Riley is waiting on your decision about replay depth."
            "T-431" -> Address.chatWith("ada") to "Ada asked for a test account on the staging Serve 40 min ago."
            else -> null
        },
        result = "Landed.".takeIf { t.status == "done" },
        log = listOfNotNull(
            LogEntry("40 min ago", t.assignee ?: "morgan", t.now),
            LogEntry("2 days ago", "quinn", "Review round 1: changes requested.").takeIf { t.status == "review" },
            LogEntry("6 days ago", "morgan", "Created" + (t.assignee?.let { " and assigned to @$it." } ?: ".")),
        ),
        parent = io.github.turkeyman.headcount.core.model.TicketLink("T-428", "Redesign the web client", "in progress").takeIf { t.id in setOf("T-431", "T-433", "T-437") },
        subs = if (t.id == "T-428") listOf("T-431" to "review", "T-433" to "open", "T-437" to "open").map { (id, status) ->
            io.github.turkeyman.headcount.core.model.TicketLink(id, mapOf("T-431" to "Sign in from a separately hosted client", "T-433" to "Narrow layout for phones", "T-437" to "Cost view by project").getValue(id), status) } else emptyList(),
        review = io.github.turkeyman.headcount.core.model.ReviewRound(2, "quinn", "changes", "1 h ago", "The fix is right. The revised head has no CI run.",
            listOf("high · the pull request: Supply CI evidence for the revised head."), listOf("minimal-pr: The fewest patches that capture the distinct movements.", "clear-text: Each message states the movement, then explains it plainly."))
            .takeIf { t.status == "review" },
    )
}
