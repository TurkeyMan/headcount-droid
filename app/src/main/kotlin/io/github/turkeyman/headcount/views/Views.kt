// A view is one open thing: a conversation, a ticket, a decision, an article, a pull request.
// Each is laid out in three depths: its bar (what it is), its first screen (what is true now, without scrolling),
// then sections, with history and raw detail last and folded.
package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.Decision
import io.github.turkeyman.headcount.core.model.ItemKind
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.TicketDetail
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.model.tone
import io.github.turkeyman.headcount.core.model.words
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Avatar
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Field
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.IconButton
import kotlinx.coroutines.flow.Flow
import io.github.turkeyman.headcount.core.model.LogEntry
import androidx.compose.ui.draw.rotate
import io.github.turkeyman.headcount.ui.Sheet
import androidx.compose.ui.graphics.Color
import io.github.turkeyman.headcount.core.model.Block
import io.github.turkeyman.headcount.core.model.parseMarkdown
import io.github.turkeyman.headcount.ui.ImageViewer
import io.github.turkeyman.headcount.ui.Viewed
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Markdown
import io.github.turkeyman.headcount.ui.ModelBadge
import io.github.turkeyman.headcount.ui.NotYet
import io.github.turkeyman.headcount.ui.Pill
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.RefText
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.statusTone
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.launch

/** The view at [address], under its bar: back, what it is, the open views, close. */
@Composable
fun ViewScreen(company: Company, now: Snapshot, address: Address, workspace: Workspace, onViews: () -> Unit) {
    val c = Hc.colors
    val described = now.describe(address)
    val open: (Address) -> Unit = { workspace.show(it) }
    Column(Modifier.fillMaxSize().background(c.surface)) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("back", "Back") { workspace.back() }
            Column(Modifier.weight(1f)) {
                // A decision that has been answered is no longer in the company's picture; its view says so rather than "not found".
                val answered = described.kind == null && address.kind == Address.Kind.Decision
                T(if (answered) address.id else if (described.kind == Address.Kind.Chat) described.title else described.short, Modifier.semantics { heading() }, Hc.type.strong)
                (if (answered) "Answered" else described.subtitle)?.let { T(it, style = Hc.type.tiny, color = c.ink3) }
            }
            // The open views, with how many there are: the way to the others without going through the navigator.
            Row(Modifier.height(Dim.touch).tap(label = "Open views", onTap = onViews).padding(horizontal = 10.dp).semantics { contentDescription = "${workspace.open.size} open views" },
                verticalAlignment = Alignment.CenterVertically) {
                Icon("views", c.ink, size = 22.dp)
                T(workspace.open.size.toString(), Modifier.padding(start = 4.dp), Hc.type.mono.copy(fontWeight = FontWeight.Bold))
            }
            IconButton("close", "Close this view") { workspace.close(address) }
        }
        Line(strong = true)
        Box(Modifier.weight(1f)) {
            when (described.kind) {
                Address.Kind.Chat -> ChatView(company, now, address, described.person, workspace, open)
                Address.Kind.Ticket -> TicketView(company, address.id, open)
                Address.Kind.Decision -> now.decisions.firstOrNull { it.id == address.id }?.let { DecisionView(company, now, it, open) }
                Address.Kind.Article -> ArticleView(company, address.id, open)
                Address.Kind.Pull -> PullView(now, address.id, open)
                null -> Missing(address)
            }
        }
    }
}

@Composable
private fun Missing(address: Address) {
    Column(Modifier.fillMaxSize().padding(Dim.pad).windowInsetsPadding(WindowInsets.navigationBars), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (address.kind == Address.Kind.Decision) T("This decision has been answered.", style = Hc.type.strong)
        else { T("Not found", style = Hc.type.strong); T("Nothing in this company is named ${address.key}.", color = Hc.colors.ink2, lines = 3) }
    }
}

// ---------------------------------------------------------------------------------------------------- conversation

/**
 * A conversation with one person or with a group. An agent's carries its context above the messages: its state,
 * what it runs on, what it has in hand and what it waits on, each a reference that opens like any other.
 */
@Composable
private fun ChatView(company: Company, now: Snapshot, address: Address, person: Person?, workspace: Workspace, open: (Address) -> Unit) {
    val c = Hc.colors
    var face by rememberSaveable(address.key) { mutableStateOf("chat") }
    val messages by remember(address) { company.messages(address) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex) }

    var choosing by rememberSaveable(address.key) { mutableStateOf(false) }
    // Every image attached in this conversation, in order, for the viewer to turn through.
    var viewing by rememberSaveable(address.key) { mutableStateOf<String?>(null) }
    val images = remember(messages) { messages.flatMap { parseMarkdown(it.text).filterIsInstance<Block.Image>() }.map { Viewed(it.id, it.name) }.distinctBy { it.id } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
        if (person != null && person.kind == PersonKind.Agent) {
            AgentHeader(now, person, open) { choosing = true }
            ActivityStrip(remember(address) { company.activity(person.handle) }, open)
            Segments(listOf(Choice("chat", "Chat"), Choice("live", "Session"), Choice("context", "Context")), face) { face = it }
            Line()
        }
        when (face) {
            "live" -> {
                SessionFace(remember(address) { company.session(person!!.handle) }, open, Modifier.weight(1f))
                // What is written here is typed into the session itself, where a message would wait for the agent to read it.
                var refused by remember { mutableStateOf<String?>(null) }
                refused?.let { Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) { Callout(Tone.Failed) { T(it, lines = 4) } } }
                Composer(draft = workspace.drafts["tell:" + address.key].orEmpty(), onDraft = { workspace.drafts["tell:" + address.key] = it }, hint = "Type into the session") { text ->
                    workspace.drafts.remove("tell:" + address.key); refused = null
                    scope.launch { try { company.tell(person!!.handle, text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { refused = "Not typed in: " + (e.message ?: "no answer") } }
                }
            }
            "context" -> ContextFace(company, now, person!!, open, Modifier.weight(1f))
            else -> {
                LazyColumn(Modifier.weight(1f), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                    if (messages.isEmpty()) item { T("No messages yet.", Modifier.padding(Dim.pad), color = c.ink3) }
                    items(messages, key = { it.id }) { message ->
                        val from = now.person(message.from)
                        val mine = message.from == company.me.handle
                        Row(Modifier.fillMaxWidth().background(if (mine) c.panel else c.surface).padding(horizontal = Dim.pad, vertical = 8.dp)) {
                            if (from != null) Avatar(from, size = 26.dp)
                            Column(Modifier.padding(start = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    T(if (mine) "You" else from?.name ?: message.from, style = Hc.type.small.copy(fontWeight = FontWeight.Bold))
                                    T(message.at, Modifier.padding(start = 8.dp), Hc.type.tiny, c.ink3)
                                }
                                Markdown(message.text, open, Modifier.padding(top = 2.dp), image = company::image, onImage = { viewing = it })
                            }
                        }
                    }
                }
                Composer(draft = workspace.drafts[address.key].orEmpty(), onDraft = { workspace.drafts[address.key] = it }, hint = "Message " + (person?.name ?: "the group")) { text ->
                    workspace.drafts.remove(address.key)
                    scope.launch { company.post(address, text) }
                }
            }
        }
    }
    viewing?.let { id -> if (images.isNotEmpty()) ImageViewer(images, id, company::image) { viewing = null } }
    if (choosing && person != null) Sheet("Model for ${person.name}", { choosing = false }) { ModelPicker(company, person) { choosing = false } }
    }
}

/**
 * What an agent has just done. One line shows, the newest; a tap unfolds the rest under it, newest first, and
 * another folds them away. Nothing shows for an agent with nothing recorded.
 */
@Composable
private fun ActivityStrip(source: Flow<List<LogEntry>>, open: (Address) -> Unit) {
    val c = Hc.colors
    val lines by source.collectAsStateWithLifecycle(emptyList())
    var unfolded by rememberSaveable { mutableStateOf(false) }
    val newest = lines.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().background(c.panel)) {
        Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (unfolded) "Fold recent activity" else "Unfold recent activity", enabled = lines.size > 1) { unfolded = !unfolded }
            .padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
            T(newest.at, Modifier.padding(end = 8.dp), Hc.type.tiny, c.ink3)
            T(newest.text, Modifier.weight(1f), Hc.type.small, c.ink2)
            if (lines.size > 1) {
                if (!unfolded) T("${lines.size - 1} more", Modifier.padding(start = 8.dp), Hc.type.tiny, c.ink3)
                Icon("down", c.ink3, Modifier.padding(start = 4.dp).rotate(if (unfolded) 180f else 0f), 16.dp)
            }
        }
        if (unfolded) Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(start = Dim.pad, end = Dim.pad, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (line in lines.drop(1)) Row {
                T(line.at, Modifier.padding(end = 8.dp, top = 2.dp), Hc.type.tiny, c.ink3)
                RefText(line.text, open, Modifier.weight(1f), Hc.type.small, c.ink2)
            }
        }
    }
    Line()
}

@Composable
private fun AgentHeader(now: Snapshot, person: Person, open: (Address) -> Unit, onRunsOn: () -> Unit) {
    val c = Hc.colors
    val runs = now.runsOn(person)
    Column(Modifier.fillMaxWidth().background(c.panel).padding(horizontal = Dim.pad, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(person.state.words, person.state.tone)
            // What it runs on is a button: it opens the choice of model, account and effort.
            Row(Modifier.weight(1f).heightIn(min = Dim.touch).tap(label = "Change what ${person.name} runs on", onTap = onRunsOn), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (runs != null) ModelBadge(runs, working = person.state == io.github.turkeyman.headcount.core.model.AgentState.Working, size = 20.dp)
                T(if (runs != null) listOfNotNull(runs.name, runs.effortName, runs.account).joinToString(" · ") else "Choose a model", Modifier.weight(1f), Hc.type.small, c.ink2)
                Icon("down", c.ink3, size = 16.dp)
            }
        }
        person.doing?.let { T(it, style = Hc.type.body, color = if (person.state.tone == Tone.None) c.ink else c.tone(person.state.tone), lines = 2) }
        val hand = person.tickets.map { it to Address.ticket(it) } + person.prs.map { "#$it" to Address.pull(it) }
        if (hand.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((text, address) in hand) RefChip(text, large = true) { open(address) }
        }
        // What this agent waits on the reader for is answered from here, without a trip to the attention list.
        for (item in now.waitingFrom(person.handle).filter { it.address.handle != person.handle }) {
            Callout(Tone.Waiting, onTap = { open(item.address) }) {
                T(item.kind.words.uppercase(), style = Hc.type.heading, color = c.waiting)
                T(item.title, lines = 2)
            }
        }
    }
    Line()
}

/**
 * Where a message is written. Enter starts a new line, as it must with an on-screen keyboard that corrects words on
 * Enter; only the button sends. The draft belongs to the view and is kept when the view is left.
 */
@Composable
private fun Composer(draft: String, onDraft: (String) -> Unit, hint: String, onSend: (String) -> Unit) {
    val c = Hc.colors
    Line(strong = true)
    Row(Modifier.fillMaxWidth().background(c.panel).padding(8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(draft, onDraft, Modifier.weight(1f).semantics { contentDescription = hint }, textStyle = Hc.type.body.copy(color = c.ink), maxLines = 6, cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = Dim.touch).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) T(hint, color = c.ink3)
                    inner()
                }
            })
        val ready = draft.isNotBlank()
        Box(Modifier.size(Dim.touch).background(if (ready) c.accent else c.line, Shape).tap(enabled = ready) { onSend(draft.trim()) }.semantics { contentDescription = "Send" }, contentAlignment = Alignment.Center) {
            Icon("send", if (ready) c.accentInk else c.ink3, size = 22.dp)
        }
    }
}

// -------------------------------------------------------------------------------------------------------- decision

/**
 * A decision someone is blocked on. The question and the choices come first and are answered in place; the context
 * is folded under them. A choice is picked and then confirmed, because an answer is acted on and a thumb slips.
 */
@Composable
private fun DecisionView(company: Company, now: Snapshot, decision: Decision, open: (Address) -> Unit) {
    val c = Hc.colors
    var chosen by rememberSaveable(decision.id) { mutableStateOf(-1) }
    var note by rememberSaveable(decision.id) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Blocked ${decision.blocked}", Tone.Waiting)
            RefChip("@${decision.from}") { open(Address.chatWith(decision.from)) }
            decision.ticket?.let { RefChip(it) { open(Address.ticket(it)) } }
        }
        T(decision.question, style = Hc.type.large, lines = 8)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            decision.choices.forEachIndexed { index, choice ->
                val on = index == chosen
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(if (on) c.selected else c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap { chosen = index }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(('a' + index) + ")", Modifier.width(26.dp), Hc.type.mono.copy(fontWeight = FontWeight.Bold), if (on) c.selectedInk else c.ink3)
                    T(choice, Modifier.weight(1f), Hc.type.strong, if (on) c.selectedInk else c.ink, lines = 4)
                    if (on) Icon("check", c.selectedInk)
                }
            }
        }
        Field(note, { note = it }, "Note (optional)", hint = "Anything ${now.person(decision.from)?.name ?: "they"} should know", lines = 4)
        Button(if (chosen < 0) "Pick an answer" else "Answer ${'a' + chosen})", Modifier.fillMaxWidth(), primary = true, enabled = chosen >= 0) {
            scope.launch { company.answer(decision.id, chosen, note) }
        }
        if (decision.context.isNotEmpty()) Section("Context", startOpen = false) { Markdown(decision.context, open, color = c.ink2) }
    }
}

// ---------------------------------------------------------------------------------------------------------- ticket

/** A part of a view that folds. Its heading says how much is inside, so it need not be opened to know. */
@Composable
private fun Section(title: String, startOpen: Boolean, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = Hc.colors
    var isOpen by rememberSaveable(title) { mutableStateOf(startOpen) }
    Column {
        Line()
        Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (isOpen) "Fold" else "Unfold") { isOpen = !isOpen }, verticalAlignment = Alignment.CenterVertically) {
            T(title.uppercase(), Modifier.weight(1f).semantics { heading() }, Hc.type.heading, c.ink2)
            if (note != null) T(note, Modifier.padding(end = 8.dp), Hc.type.mono, c.ink3)
            Icon(if (isOpen) "down" else "forward", c.ink3, size = 18.dp)
        }
        if (isOpen) Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun Fact(name: String, content: @Composable () -> Unit) {
    Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, Modifier.width(96.dp), Hc.type.small, Hc.colors.ink3)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

@Composable
private fun TicketView(company: Company, id: String, open: (Address) -> Unit) {
    val c = Hc.colors
    val loaded by produceState<TicketDetail?>(null, id) { value = company.ticket(id) }
    val ticket = loaded ?: return
    val t = ticket.summary
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // What is true now.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(t.id, style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = c.ink2)
            Pill(t.status, statusTone(t.status))
            if (ticket.priority != "normal") Pill(ticket.priority + " priority")
        }
        T(t.title, style = Hc.type.large, lines = 4)
        Callout(Tone.None) {
            T("NOW", style = Hc.type.heading, color = c.ink3)
            RefText(t.now, open)
        }
        ticket.waiting?.let { (address, text) ->
            Callout(Tone.Waiting, onTap = { open(address) }) {
                T("WAITING", style = Hc.type.heading, color = c.waiting)
                T(text, lines = 3)
            }
        }
        Column {
            Fact("Assignee") { t.assignee?.let { RefChip("@$it", large = true) { open(Address.chatWith(it)) } } ?: T("Nobody", color = c.ink3) }
            ticket.owner?.let { owner -> Fact("Owner") { RefChip("@$owner", large = true) { open(Address.chatWith(owner)) } } }
            Fact("Project") { T(t.project + ticket.tags.joinToString("") { "  #$it" }, style = Hc.type.small, color = c.ink2) }
            if (ticket.prs.isNotEmpty()) Fact("Pull requests") { for (pr in ticket.prs) RefChip("#$pr", large = true) { open(Address.pull(pr)) } }
            if (ticket.dependsOn.isNotEmpty()) Fact("Depends on") { for (other in ticket.dependsOn) RefChip(other, large = true) { open(Address.ticket(other)) } }
        }

        // Then sections; history last and folded.
        Section("Brief", startOpen = true) { Markdown(ticket.brief, open) }
        for (kind in ItemKind.entries) {
            val items = ticket.items.filter { it.kind == kind }
            if (items.isEmpty()) continue
            val live = items.filter { it.state != ItemState.Struck }
            Section(kind.words, startOpen = kind == ItemKind.Check, note = "${live.count { it.state == ItemState.Done }}/${live.size}") {
                for (item in items) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 2.dp).size(18.dp).border(Dim.line, c.lineStrong, Shape).background(if (item.state == ItemState.Done) c.selected else c.raised, Shape), contentAlignment = Alignment.Center) {
                        if (item.state == ItemState.Done) Icon("check", c.selectedInk, size = 14.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        T(item.text, style = Hc.type.body.copy(textDecoration = if (item.state == ItemState.Struck) TextDecoration.LineThrough else null),
                            color = if (item.state == ItemState.Struck) c.ink3 else c.ink, lines = 4)
                        item.outcome?.let { T(it, style = Hc.type.small, color = c.ink2, lines = 4) }
                    }
                }
            }
        }
        ticket.result?.let { Section("Result", startOpen = true) { Markdown(it, open) } }
        Section("History", startOpen = false, note = ticket.log.size.toString()) {
            for (entry in ticket.log) Column {
                T("${entry.at} · @${entry.who}", style = Hc.type.tiny, color = c.ink3)
                Markdown(entry.text, open, style = Hc.type.small)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ----------------------------------------------------------------------------------------------- article and pull

@Composable
private fun ArticleView(company: Company, slug: String, open: (Address) -> Unit) {
    val c = Hc.colors
    val loaded by produceState<Article?>(null, slug) { value = company.article(slug) }
    val article = loaded ?: return
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("kb:" + article.summary.slug, style = Hc.type.mono, color = c.ink3)
        T(article.summary.title, style = Hc.type.large, lines = 4)
        T(article.summary.tags.joinToString("  ") { "#$it" } + "  ·  updated " + article.summary.updated, style = Hc.type.small, color = c.ink2)
        Line()
        Markdown(article.body, open)
    }
}

@Composable
private fun PullView(now: Snapshot, id: String, open: (Address) -> Unit) {
    val c = Hc.colors
    val pull = now.pulls.firstOrNull { it.id == id } ?: return
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("#${pull.id}", style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = c.ink2)
            Pill(pull.state, when (pull.state) { "merged" -> Tone.Working; "in review" -> Tone.Waiting; else -> Tone.None })
        }
        T(pull.title, style = Hc.type.large, lines = 4)
        Column {
            Fact("Author") { RefChip("@${pull.author}", large = true) { open(Address.chatWith(pull.author)) } }
            pull.ticket?.let { ticket -> Fact("Ticket") { RefChip(ticket, large = true) { open(Address.ticket(ticket)) } } }
        }
        Line()
        NotYet("Checks, reviews and landing state")
    }
}
