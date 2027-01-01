// The navigator's lists: what can be opened, one list per mode. Every row names an address: a tap shows it, a held
// press opens it behind what is showing. Rows are kept to one or two lines so the lists stay usable in a large company.
package io.github.turkeyman.headcount.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import io.github.turkeyman.headcount.core.ConcludedChats
import io.github.turkeyman.headcount.core.Company
import kotlinx.coroutines.launch
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.model.tone
import io.github.turkeyman.headcount.Mode
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Avatar
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Count
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.ModelBadge
import io.github.turkeyman.headcount.ui.Waking
import io.github.turkeyman.headcount.ui.Pill
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.SectionTitle
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.statusTone
import io.github.turkeyman.headcount.ui.tap

/** The tickets and pull requests named on a person's row before "+n". */
/** Those who have retired, listed before "Show all". */
private const val SHOWN_RETIRED = 30
private const val SHOWN_IN_HAND = 2
/** A reporting line is indented this far for each level, and no further than [MAX_DEPTH] levels, so a deep tree keeps room for names. */
private val INDENT = 14.dp
private const val MAX_DEPTH = 4

/**
 * One row for one thing, on one line or two. [lead] stands before the text and [trailing] after it.
 * A view that is open is marked with a bar at the row's edge, so the lists show what is already in hand.
 */
@Composable
fun ListRow(address: Address, title: String, workspace: Workspace, detail: String? = null, detailTone: Tone = Tone.None, lead: (@Composable () -> Unit)? = null,
            startPad: androidx.compose.ui.unit.Dp = Dim.pad, titleExtra: (@Composable RowScope.() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val c = Hc.colors
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().heightIn(min = if (detail == null) Dim.row else Dim.rowTall)
        .tap(onHold = { workspace.openBehind(address); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }) { workspace.show(address) },
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).heightIn(min = 28.dp).background(if (address in workspace.open) c.accent else androidx.compose.ui.graphics.Color.Transparent))
        Spacer(Modifier.width(startPad - 4.dp))
        if (lead != null) { lead(); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T(title, Modifier.weight(1f, fill = false), Hc.type.strong)
                titleExtra?.invoke(this)
            }
            if (detail != null) T(detail, style = Hc.type.small, color = if (detailTone == Tone.None) c.ink2 else c.tone(detailTone))
        }
        if (trailing != null) Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = trailing)
        Spacer(Modifier.width(Dim.pad))
    }
}

/** The square that says what kind of thing waits. */
@Composable
private fun KindSquare(kind: AttentionKind) {
    val c = Hc.colors
    val (icon, ground, ink) = when (kind) {
        AttentionKind.Decision -> Triple("decision", c.waitingSoft, c.waiting)
        AttentionKind.Help -> Triple("attention", c.waitingSoft, c.waiting)
        AttentionKind.Chat -> Triple("chats", c.accentSoft, c.accent)
        AttentionKind.Failure -> Triple("session", c.failedSoft, c.failed)
        AttentionKind.Stop -> Triple("shield", c.waitingSoft, c.waiting)
        AttentionKind.Notice -> Triple("tickets", c.line.copy(alpha = 0.5f), c.ink2)
    }
    Box(Modifier.size(30.dp).background(ground, Shape).semantics { contentDescription = kind.words }, contentAlignment = Alignment.Center) { Icon(icon, ink, size = 18.dp) }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(Dim.pad, 32.dp), contentAlignment = Alignment.Center) { T(text, color = Hc.colors.ink3, lines = 3) }
}

private val LIST_END = PaddingValues(bottom = 12.dp)

/** What a company with no agent offers in place of work: adding the first. */
@Composable
private fun FirstAgent(onAdd: () -> Unit) {
    Callout(Tone.None, Modifier.padding(Dim.pad)) {
        T(FIRST_AGENT, Modifier.semantics { heading() }, Hc.type.strong)
        T(FIRST_AGENT_ABOUT, Modifier.padding(top = 4.dp, bottom = 10.dp), Hc.type.small, Hc.colors.ink2, lines = 4)
        Button("$FIRST_AGENT…", Modifier.fillMaxWidth(), primary = true, onTap = onAdd)
    }
}

/**
 * Opens the form that adds an agent, where the company offers it: null where it does not. A company with no agent
 * is greeted by it.
 */
private fun hiring(company: Company, now: Snapshot, workspace: Workspace): Pair<Boolean, () -> Unit>? {
    val first = now.people.none { it.kind == PersonKind.Agent }
    return if (company.hire() == null) null else first to { workspace.hiring = company.hire(first) }
}

@Composable
fun AttentionList(now: Snapshot, workspace: Workspace, hire: Pair<Boolean, () -> Unit>? = null) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = LIST_END) {
        // A company with no agent has nothing that could wait on anyone, so it offers to add the first.
        hire?.takeIf { it.first }?.let { (_, add) -> item { FirstAgent(add) } }
        item { SectionTitle("Waiting on you", now.attention.size) }
        if (now.attention.isEmpty()) item { Empty("Nothing waits on you.") }
        items(now.attention, key = { it.address.key + it.kind }) { item ->
            ListRow(item.address, item.title, workspace, detail = item.detail, lead = { KindSquare(item.kind) })
        }
        // Where work is stopped is not the reader's to answer, so it stands after what is, with how much of it there is.
        // What was sent to the reader is listed whole in a view of its own, read or not.
        now.unreadNotices?.let { unread ->
            item { SectionTitle("Sent to you") }
            item {
                ListRow(Address.notices, "Notices", workspace, detail = if (unread == 0) "All read" else "Messages you were named in, changes to what is yours, and announcements",
                    lead = { Box(Modifier.size(30.dp).background(Hc.colors.line.copy(alpha = 0.5f), Shape), contentAlignment = Alignment.Center) { Icon("attention", Hc.colors.ink2, size = 18.dp) } },
                    trailing = { Count(unread, quiet = true) })
            }
        }
        item { SectionTitle("Across the company") }
        now.stopped?.let { stopped ->
            item {
                ListRow(Address.stopped, "Stopped work", workspace, detail = if (stopped == 0) "Nothing is stopped" else "Blocked tickets and agents who stopped without a word",
                    lead = { Box(Modifier.size(30.dp).background(Hc.colors.line.copy(alpha = 0.5f), Shape), contentAlignment = Alignment.Center) { Icon("rest", Hc.colors.ink2, size = 18.dp) } },
                    trailing = { Count(stopped, quiet = true) })
            }
        }
        // What the work has cost, and how the limits of the accounts were used: neither waits on anyone.
        for ((address, title, says) in listOf(Triple(Address.cost(), "Cost", "What the work has cost, in money and in tokens"), Triple(Address.limits, "Limits over time", "How full each limit was when it reset"))) item {
            ListRow(address, title, workspace, detail = says,
                lead = { Box(Modifier.size(30.dp).background(Hc.colors.line.copy(alpha = 0.5f), Shape), contentAlignment = Alignment.Center) { Icon(kindIcon(address.kind), Hc.colors.ink2, size = 18.dp) } })
        }
    }
}

private class TeamFilter(val id: String, val title: String, val keeps: (Person) -> Boolean)
private val TEAM_FILTERS = listOf(
    TeamFilter("all", "All") { true },
    TeamFilter("needs", "Needs you") { it.state == AgentState.NeedsInput || it.state == AgentState.Flagged || it.state == AgentState.Failed },
    TeamFilter("working", "Working") { it.state == AgentState.Working },
    TeamFilter("idle", "Idle") { it.kind == PersonKind.Agent && it.state !in setOf(AgentState.NeedsInput, AgentState.Flagged, AgentState.Failed, AgentState.Working) },
)

private class TeamRow(val person: Person, val depth: Int, val reports: Int)

@Composable
fun TeamList(now: Snapshot, me: String, workspace: Workspace, hire: Pair<Boolean, () -> Unit>? = null) {
    var filter by rememberSaveable { mutableStateOf("all") }
    var folded by rememberSaveable { mutableStateOf(listOf<String>()) }
    var retiredOpen by rememberSaveable { mutableStateOf(false) }
    var retiredAll by rememberSaveable { mutableStateOf(false) }
    val everyone = now.everyoneUnder(me)
    val keeps = TEAM_FILTERS.first { it.id == filter }.keeps

    // Narrowed, the team is a plain list; whole, it is drawn as who reports to whom.
    fun tree(handle: String, depth: Int): List<TeamRow> = now.reportsTo(handle).flatMap { p ->
        listOf(TeamRow(p, depth, now.everyoneUnder(p.handle).size)) + if (p.handle in folded) emptyList() else tree(p.handle, depth + 1)
    }
    val rows = if (filter == "all") tree(me, 0) else everyone.filter(keeps).map { TeamRow(it, 0, 0) }

    Column(Modifier.fillMaxSize()) {
        Segments(TEAM_FILTERS.map { f -> Choice(f.id, f.title, everyone.count(f.keeps)) }, filter) { filter = it }
        Line()
        LazyColumn(Modifier.weight(1f), contentPadding = LIST_END) {
            hire?.takeIf { it.first }?.let { (_, add) -> item(key = "first-agent") { FirstAgent(add) } }
            if (rows.isEmpty() && hire?.first != true) item { Empty("Nobody here.") }
            items(rows, key = { it.person.handle }) { row ->
                PersonRow(now, row, workspace, isFolded = row.person.handle in folded) {
                    folded = if (row.person.handle in folded) folded - row.person.handle else folded + row.person.handle
                }
            }
            if (filter == "all") hire?.takeIf { !it.first }?.let { (_, add) ->
                item(key = "add-agent") { Button("Add an agent…", Modifier.fillMaxWidth().padding(Dim.pad, 10.dp), onTap = add) }
            }
            // Those who have retired are kept out of the way under a heading of their own, shut until asked for. A
            // company that has run for long has retired hundreds: the latest are shown, the rest on asking.
            if (filter == "all" && now.retired.isNotEmpty()) {
                item(key = "retired") {
                    Line()
                    Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).tap(label = if (retiredOpen) "Hide those who have retired" else "Show those who have retired") { retiredOpen = !retiredOpen }.padding(horizontal = Dim.pad),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (retiredOpen) "down" else "forward", Hc.colors.ink3, size = 18.dp)
                        T("RETIRED", Modifier.weight(1f), Hc.type.heading, Hc.colors.ink2)
                        Count(now.retired.size, quiet = true)
                    }
                }
                if (retiredOpen) {
                    items(if (retiredAll) now.retired else now.retired.take(SHOWN_RETIRED), key = { "retired:" + it.handle }) { p -> PersonRow(now, TeamRow(p, 1, 0), workspace, isFolded = false) {} }
                    if (!retiredAll && now.retired.size > SHOWN_RETIRED) item(key = "retired-all") {
                        Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).tap { retiredAll = true }.padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) { T("Show all ${now.retired.size}", color = Hc.colors.accent) }
                    }
                }
            }
        }
    }
}

/**
 * A person's row, in two lines. The first: who, the model badge, and what they have in hand. The second: what they
 * are doing or why they are not. What is in hand opens on its own; the rest of the row opens the chat.
 */
@Composable
private fun PersonRow(now: Snapshot, row: TeamRow, workspace: Workspace, isFolded: Boolean, onFold: () -> Unit) {
    val p = row.person
    val c = Hc.colors
    val waiting = now.waitingFrom(p.handle)
    val hand = p.tickets.map { it to Address.ticket(it) } + p.prs.map { now.pullCalled(it) to Address.pull(it) }
    ListRow(Address.chatWith(p.handle), p.name, workspace, detail = p.doing ?: p.role, detailTone = p.state.tone,
        startPad = Dim.pad + INDENT * minOf(row.depth, MAX_DEPTH),
        lead = { Avatar(p, now.warmthOf(p)) },
        titleExtra = {
            now.runsOn(p)?.let { runs ->
                p.until?.let { Waking(it) }
                ModelBadge(runs, working = p.state == AgentState.Working, size = 20.dp)
            }
            for ((text, address) in hand.take(SHOWN_IN_HAND)) RefChip(text) { workspace.show(address) }
            if (hand.size > SHOWN_IN_HAND) T("+${hand.size - SHOWN_IN_HAND}", style = Hc.type.tiny, color = c.ink3)
        },
        trailing = {
            // How much waits on the reader from this person, as a count that goes there.
            if (waiting.isNotEmpty()) Count(waiting.size, modifier = Modifier.tap(label = "${waiting.size} waiting on you from ${p.name}") { workspace.show(waiting.first().address) })
            if (row.reports > 0) Row(Modifier.size(36.dp, Dim.touch).tap(label = (if (isFolded) "Show" else "Hide") + " the ${row.reports} under ${p.name}", onTap = onFold),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (isFolded) T("+${row.reports}", style = Hc.type.tiny.copy(fontWeight = FontWeight.Bold), color = c.ink2) else Icon("down", c.ink3, size = 18.dp)
            }
        })
}

@Composable
fun ChatsList(company: Company, now: Snapshot, workspace: Workspace) {
    val c = Hc.colors
    val me = company.me.handle
    val scope = rememberCoroutineScope()
    // The chats that were concluded are read while their fold is open, some at a time, and read anew whenever the
    // open chats change: one that was concluded comes in, and one that was written in goes out.
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val concluded = remember(company) { ConcludedChats(company) }
    val ended by concluded.state.collectAsState()
    val open = now.chats.map { it.id }.toSet()
    LaunchedEffect(concluded, isOpen, open) { if (isOpen) concluded.follow(open) }
    val chatIcon: @Composable () -> Unit = { Box(Modifier.size(30.dp).background(c.line.copy(alpha = 0.5f), Shape), contentAlignment = Alignment.Center) { Icon("chats", c.ink2, size = 18.dp) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = LIST_END) {
        // A chat of two stands with the person under People, so it is not listed twice.
        val groups = now.chats.filter { now.withWhom(it) == null }
        if (groups.isNotEmpty()) item { SectionTitle("Groups", groups.size) }
        items(groups, key = { it.id }) { chat ->
            ListRow(Address.chat(chat.id), chat.title, workspace, detail = if (chat.peer) "Another company · " + chat.last else chat.last, lead = chatIcon, trailing = { Count(chat.unread) })
        }
        item {
            Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (isOpen) "Hide the concluded chats" else "Show the concluded chats") { isOpen = !isOpen }.padding(end = Dim.pad),
                verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Concluded", modifier = Modifier.weight(1f))
                Icon(if (isOpen) "down" else "forward", c.ink3, size = 18.dp)
            }
        }
        if (isOpen) {
            val rows = ended.rows.filter { it.id !in open }
            val failed = ended.failed
            items(rows, key = { "ended " + it.id }) { chat ->
                ListRow(Address.chat(chat.id), chat.title, workspace, detail = chat.last.ifEmpty { chat.members.joinToString(" ") { "@$it" } }, lead = chatIcon)
            }
            if (ended.read && rows.isEmpty() && failed == null) item { Empty("No chat of yours has been concluded.") }
            failed?.let { why -> item { T(why, Modifier.padding(Dim.pad, 8.dp), color = c.failed, lines = 4) } }
            if (ended.reading) item { T("Reading…", Modifier.padding(Dim.pad, 8.dp), color = c.ink3) }
            else if (failed != null || ended.next != null) item { Box(Modifier.padding(Dim.pad, 8.dp)) { io.github.turkeyman.headcount.ui.Button(if (failed != null) "Try again" else "Show more", Modifier.fillMaxWidth()) { scope.launch { if (failed != null) concluded.again() else concluded.more() } } } }
        }
        item { SectionTitle("People") }
        items(now.people.filter { it.handle != me }, key = { it.handle }) { p ->
            ListRow(Address.chatWith(p.handle), p.name, workspace, detail = p.role, lead = { Avatar(p, now.warmthOf(p)) }, trailing = { Count(p.unread) })
        }
    }
}

private class TicketFilter(val id: String, val title: String, val keeps: (io.github.turkeyman.headcount.core.model.TicketSummary, String) -> Boolean)
private val TICKET_FILTERS = listOf(
    TicketFilter("open", "Open") { t, _ -> t.status != "done" },
    TicketFilter("mine", "Mine") { t, me -> t.assignee == me },
    TicketFilter("all", "All") { _, _ -> true },
)

@Composable
fun TicketsList(now: Snapshot, me: String, workspace: Workspace) {
    var filter by rememberSaveable { mutableStateOf("open") }
    val keeps = TICKET_FILTERS.first { it.id == filter }.keeps
    val shown = now.tickets.filter { keeps(it, me) }
    Column(Modifier.fillMaxSize()) {
        Segments(TICKET_FILTERS.map { f -> Choice(f.id, f.title, now.tickets.count { f.keeps(it, me) }) }, filter) { filter = it }
        Line()
        LazyColumn(Modifier.weight(1f), contentPadding = LIST_END) {
            if (shown.isEmpty()) item { Empty("No tickets here.") }
            items(shown, key = { it.id }) { t ->
                ListRow(Address.ticket(t.id), t.title, workspace, detail = listOfNotNull(t.id, t.assignee?.let { "@$it" }, t.project.ifEmpty { null }).joinToString(" · "),
                    trailing = { Pill(t.status, statusTone(t.status)) })
            }
        }
    }
}

@Composable
fun KnowledgeList(now: Snapshot, workspace: Workspace) {
    val c = Hc.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = LIST_END) {
        item { SectionTitle("Articles", now.articles.size) }
        items(now.articles, key = { it.slug }) { a ->
            ListRow(Address.article(a.slug), a.title, workspace, detail = a.tags.joinToString(", ") + " · " + a.updated,
                lead = { Box(Modifier.size(30.dp).background(c.line.copy(alpha = 0.5f), Shape), contentAlignment = Alignment.Center) { Icon("knowledge", c.ink2, size = 18.dp) } })
        }
    }
}

@Composable
fun ModeList(mode: Mode, company: Company, now: Snapshot, workspace: Workspace) {
    val me = company.me.handle
    when (mode) {
    Mode.Attention -> AttentionList(now, workspace, hiring(company, now, workspace))
    Mode.Team -> TeamList(now, me, workspace, hiring(company, now, workspace))
    Mode.Chats -> ChatsList(company, now, workspace)
    Mode.Tickets -> TicketsList(now, me, workspace)
    Mode.Knowledge -> KnowledgeList(now, workspace)
    }
}
