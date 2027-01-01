// A view is one open thing: a conversation, a ticket, a decision, an article, a pull request.
// Each is laid out in three depths: its bar (what it is), its first screen (what is true now, without scrolling),
// then sections, with history and raw detail last and folded.
package io.github.turkeyman.headcount.views

import io.github.turkeyman.headcount.ui.Find
import io.github.turkeyman.headcount.ui.LocalFind
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.draw.rotate
import io.github.turkeyman.headcount.core.PicturesGone
import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.model.TicketLink
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.deliverySays
import io.github.turkeyman.headcount.core.model.shut
import io.github.turkeyman.headcount.core.model.Message
import io.github.turkeyman.headcount.core.model.AgentState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.alpha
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
import io.github.turkeyman.headcount.core.TurnStop
import io.github.turkeyman.headcount.core.GoesOn
import io.github.turkeyman.headcount.core.model.ProviderStop
import io.github.turkeyman.headcount.core.model.stateWords
import io.github.turkeyman.headcount.core.handOverForm
import io.github.turkeyman.headcount.core.handsOver
import io.github.turkeyman.headcount.core.isFree
import io.github.turkeyman.headcount.core.workerForm

import io.github.turkeyman.headcount.core.addPeopleForm
import io.github.turkeyman.headcount.core.concludeForm
import io.github.turkeyman.headcount.core.nameChatForm
import io.github.turkeyman.headcount.core.codeForm
import io.github.turkeyman.headcount.core.finishForm
import io.github.turkeyman.headcount.core.itemForm
import io.github.turkeyman.headcount.core.moveTicket
import io.github.turkeyman.headcount.core.othersWork
import io.github.turkeyman.headcount.core.statusChoices
import io.github.turkeyman.headcount.core.ticketForm
import io.github.turkeyman.headcount.core.model.TicketItem
import io.github.turkeyman.headcount.core.model.ProofRun
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.Decision
import io.github.turkeyman.headcount.core.model.ItemKind
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.PullSaid
import io.github.turkeyman.headcount.core.model.PullTold
import io.github.turkeyman.headcount.core.model.measures
import io.github.turkeyman.headcount.core.model.pullId
import io.github.turkeyman.headcount.core.model.pullNamed
import io.github.turkeyman.headcount.core.model.pullTone
import io.github.turkeyman.headcount.core.model.pullWord
import io.github.turkeyman.headcount.core.model.standing
import io.github.turkeyman.headcount.core.model.untold
import io.github.turkeyman.headcount.core.model.PersonKind
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.TicketDetail
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.model.tone
import io.github.turkeyman.headcount.core.model.words
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.core.ArticleReading
import io.github.turkeyman.headcount.core.articleForm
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
import io.github.turkeyman.headcount.core.model.matches
import io.github.turkeyman.headcount.core.model.parseMarkdown
import io.github.turkeyman.headcount.ui.ImageViewer
import io.github.turkeyman.headcount.ui.Viewed
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Markdown
import io.github.turkeyman.headcount.ui.ModelBadge
import io.github.turkeyman.headcount.ui.Pill
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.RefText
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.statusTone
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The view at [address], under its bar: back, what it is, the open views, close. */
@Composable
fun ViewScreen(company: Company, now: Snapshot, address: Address, workspace: Workspace, onViews: () -> Unit) {
    val c = Hc.colors
    val described = now.describe(address)
    val open: (Address) -> Unit = { workspace.show(it) }
    // Looking for words in this view; null while the bar is put away.
    var find by remember(address) { mutableStateOf<Find?>(null) }
    Column(Modifier.fillMaxSize().background(c.surface)) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("back", "Back") { workspace.back() }
            Column(Modifier.weight(1f)) {
                // A decision that has been answered is no longer in the company's picture; its view says so rather than "not found".
                // So is a ticket the company no longer lists, such as one that is done, and an article that is archived.
                val answered = described.kind == null && (address.kind == Address.Kind.Decision || address.kind == Address.Kind.Ticket || address.kind == Address.Kind.Article)
                T(if (answered && address.kind == Address.Kind.Article) "kb:${address.id}" else if (answered) address.id else if (described.kind == Address.Kind.Chat) described.title else described.short, Modifier.semantics { heading() }, Hc.type.strong)
                (if (!answered) described.subtitle else if (address.kind == Address.Kind.Decision) "Answered" else null)?.let { T(it, style = Hc.type.tiny, color = c.ink3) }
            }
            IconButton("search", "Find in this view") { find = if (find == null) Find() else null }
            // The open views, with how many there are: the way to the others without going through the navigator.
            Row(Modifier.height(Dim.touch).tap(label = "Open views", onTap = onViews).padding(horizontal = 10.dp).semantics { contentDescription = "${workspace.open.size} open views" },
                verticalAlignment = Alignment.CenterVertically) {
                Icon("views", c.ink, size = 22.dp)
                T(workspace.open.size.toString(), Modifier.padding(start = 4.dp), Hc.type.mono.copy(fontWeight = FontWeight.Bold))
            }
            IconButton("close", "Close this view") { workspace.close(address) }
        }
        Line(strong = true)
        find?.let { FindBar(it) { find = null } }
        CompositionLocalProvider(LocalFind provides find) {
            Box(Modifier.weight(1f)) {
                // A ticket or an article just made is not in the company's picture until that is next read, and is shown all
                // the same. So is an article that was archived: it is in no list, and can still be read and brought back.
                when (described.kind ?: address.kind.takeIf { it == Address.Kind.Ticket || it == Address.Kind.Article }) {
                    Address.Kind.Chat -> ChatView(company, now, address, described.person, workspace, open)
                    Address.Kind.Ticket -> TicketView(company, address.id, workspace, open)
                    Address.Kind.Decision -> now.decisions.firstOrNull { it.id == address.id }?.let { DecisionView(company, now, it, workspace, open) }
                    Address.Kind.Article -> ArticleView(company, address, workspace, open)
                    Address.Kind.Pull -> PullView(company, now, address.id, open)
                    Address.Kind.Stopped -> StoppedView(company, open)
                    Address.Kind.Cost -> CostView(company, address.id, open)
                    Address.Kind.Limits -> LimitsView(company, now)
                    Address.Kind.Notices -> NoticesView(company, now, workspace, open)
                    null -> Missing(address)
                }
            }
        }
    }
}

/**
 * The bar that looks for words in the view in use. Only what has been read into the view is searched: the latest
 * posts of a chat, the last entries of a session and the earlier sessions already brought above it. Where the view
 * can go from one find to the next, the bar counts them and steps through; elsewhere the words are only marked.
 */
@Composable
private fun FindBar(find: Find, onClose: () -> Unit) {
    val c = Hc.colors
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().background(c.panel).padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(find.query, { find.query = it; find.at = 0 }, "", Modifier.weight(1f).focusRequester(focus), hint = "Find in this view", keyboard = KeyboardOptions(imeAction = ImeAction.Search))
        val count = find.count
        if (find.query.isNotBlank() && count != null) {
            T(if (count == 0) "None" else "${Math.floorMod(find.at, count) + 1} of $count", Modifier.padding(start = 8.dp), Hc.type.mono, if (count == 0) c.failed else c.ink2)
            IconButton("down", "Previous", if (count > 1) c.ink else c.ink3, Modifier.rotate(180f)) { if (count > 1) find.at-- }
            IconButton("down", "Next", if (count > 1) c.ink else c.ink3) { if (count > 1) find.at++ }
        }
        IconButton("close", "Stop finding", onTap = onClose)
    }
    Line()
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
    // A chat and a session count what they find, and mark what they count themselves. Nothing else in the view marks
    // the words by itself, so the count and the marks agree. Where words are only marked, that is turned on again.
    val find = LocalFind.current
    CompositionLocalProvider(LocalFind provides null) { Talking(company, now, address, person, workspace, open, find) }
}

@Composable
private fun Talking(company: Company, now: Snapshot, address: Address, person: Person?, workspace: Workspace, open: (Address) -> Unit, find: Find?) {
    val c = Hc.colors
    // Which face of a person was last read is kept with the workspace, so coming back finds the view as it was left.
    val face = workspace.faces[address.key] ?: "chat"
    val talk by remember(address) { company.talk(address) }.collectAsStateWithLifecycle(Talk())
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // What has been sent and not yet read back from the company stands in the chat at once, marked as on its way.
    // Each is kept with the newest post there was when it was sent: it has arrived once a post of the reader's own follows that.
    var sending by remember(address) { mutableStateOf(emptyList<Pair<Message, Long>>()) }
    var refusedPost by remember(address) { mutableStateOf<String?>(null) }
    // The pictures waiting to be sent are kept with the unsent text. Those of them read so far are held here, to show:
    // one chosen now is read already, and one that waited from before is read as the chat is shown. Sending takes all
    // that wait, read or not.
    val waiting = workspace.pictures[address.key].orEmpty()
    var read by remember(address) { mutableStateOf(emptyList<Picked>()) }
    val pictures = waiting.mapNotNull { one -> read.firstOrNull { it.waiting == one } }
    LaunchedEffect(address, waiting) {
        val have = read.associateBy { it.waiting }
        val now = waiting.map { one -> one to (have[one] ?: withContext(Dispatchers.IO) { workspace.picture(one)?.let { picked(one, it) } }) }
        read = now.mapNotNull { it.second }
        // One whose data is gone cannot be sent. It is said to be gone, and no longer waits.
        if (now.any { it.second == null }) {
            workspace.pictured(address.key, workspace.pictures[address.key].orEmpty() - now.filter { it.second == null }.map { it.first }.toSet())
            refusedPost = "A picture that waited here could not be read. Add it again."
        }
    }
    // Posts read from further back, to show one a link named; they stand before the latest with a line between.
    var back by remember(address) { mutableStateOf(emptyList<Message>()) }
    var pointed by rememberSaveable(address.key) { mutableStateOf<String?>(null) }
    var missing by remember(address) { mutableStateOf<String?>(null) }
    val latest = talk.messages
    val older = back.filter { old -> latest.none { it.id == old.id } }
    val gap = older.isNotEmpty() && older.size == back.size
    val arrived = sending.firstOrNull()?.let { (_, since) -> latest.count { it.from == company.me.handle && it.id > since } } ?: 0
    val messages = older + latest + sending.drop(arrived).map { it.first }
    // What has arrived is let go of, and what is still on its way is counted from where the chat now stands.
    LaunchedEffect(arrived) { if (arrived > 0) sending = sending.drop(arrived).map { it.first to (latest.lastOrNull()?.id ?: 0L) } }
    LaunchedEffect(latest.size, sending.size) { if (messages.isNotEmpty() && workspace.pointed[address.key] == null && pointed == null) list.scrollToItem(messages.size + 2) }
    // Every place the words being looked for stand in the posts, as they are drawn. The post of the one gone to is
    // outlined and brought into sight, and the match itself stands out in it.
    val hits = remember(messages, find?.query) { find?.query?.takeIf { it.isNotBlank() }?.let { q -> matches(messages.map { it.text }, q) }.orEmpty() }
    val gone = if (hits.isEmpty() || find == null || face != "chat") null else hits[Math.floorMod(find.at, hits.size)]
    val foundAt = gone?.item
    // The chat counts here and the session counts for itself. The context only marks the words, so it has no count.
    LaunchedEffect(find, hits.size, face) { find?.count = when (face) { "chat" -> hits.size; "context" -> null; else -> find?.count } }
    // A post out of sight is gone to; the text then brings the match itself into view, as it does in a post already in sight.
    LaunchedEffect(foundAt, find?.at) {
        val row = (foundAt ?: return@LaunchedEffect) + if (talk.peer) 1 else 0
        if (list.layoutInfo.visibleItemsInfo.none { it.index == row }) list.scrollToItem(row)
    }
    // The post a link pointed at is marked and brought into sight, once the chat has been read.
    val wanted = workspace.pointed[address.key]
    LaunchedEffect(wanted, latest.isEmpty()) {
        if (wanted == null || latest.isEmpty()) return@LaunchedEffect
        workspace.pointed.remove(address.key); missing = null
        var at = messages.indexOfFirst { it.id.toString() == wanted }
        if (at < 0) try {
            val read = company.talkAround(address, wanted)
            if (read.none { it.id.toString() == wanted }) missing = "The post that link names is not in this chat."
            else { back = read; at = read.filter { old -> latest.none { it.id == old.id } }.indexOfFirst { it.id.toString() == wanted }.let { if (it < 0) latest.indexOfFirst { m -> m.id.toString() == wanted } else it } }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { missing = "The post that link names could not be read: " + (e.message ?: "no answer") }
        if (at >= 0) { pointed = wanted; list.scrollToItem(at) }
    }

    // One who has retired runs on nothing and takes nothing in: its chat and sessions are there to read.
    val retiredNote = person?.takeIf { it.state == AgentState.Retired }?.let { "${it.name} has retired. Bring it back to write to it." }
    var choosing by rememberSaveable(address.key) { mutableStateOf(false) }
    var standing by rememberSaveable(address.key) { mutableStateOf(false) }
    var changing by rememberSaveable(address.key) { mutableStateOf(false) }
    // While an agent is in a turn, that turn can be stopped from beside Send, over its chat and its session alike.
    val turn by remember(address) { if (person?.kind == PersonKind.Agent) company.turn(person.handle) else kotlinx.coroutines.flow.flowOf(null) }.collectAsStateWithLifecycle(null)
    val stopper = remember(address) { TurnStop(company) }
    val stopped by stopper.state.collectAsStateWithLifecycle()
    val stopNote = stopped.note
    LaunchedEffect(turn) { stopper.seen(turn) }
    // Read again whenever what the stopper holds changes.
    val stopping = stopped.let { stopper.waiting(turn) }
    val onStop: (() -> Unit)? = turn?.let { shown -> { scope.launch { stopper.stop(shown) } } }
    // Every image attached in this conversation, in order, for the viewer to turn through.
    var viewing by rememberSaveable(address.key) { mutableStateOf<String?>(null) }
    val images = remember(latest) { latest.filter { !it.afar }.flatMap { parseMarkdown(it.text).filterIsInstance<Block.Image>() }.map { Viewed(it.id, it.name) }.distinctBy { it.id } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
        if (person != null && person.kind == PersonKind.Agent) {
            // A change of model that waits for the agent's next turn is said in its heading, and withdrawn from there.
            // It is read when the view opens, when the choice of model is put away, and after a withdrawal.
            var asked by remember(address) { mutableStateOf(0) }
            var withdrawing by remember(address) { mutableStateOf<String?>(null) }
            val queued by produceState<String?>(null, person.handle, choosing, asked) {
                if (!choosing) value = try { company.running(person.handle).queued } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            }
            // One its provider stopped is asked to go on from its heading; what came of asking is kept for that stop.
            val goes = remember(person.handle, person.stop?.at, person.stop?.session) { GoesOn(company, person.handle) }
            AgentHeader(now, person, open, queued, withdrawing, goes, onGoOn = { scope.launch { goes.go() } }, onWithdraw = {
                withdrawing = ""
                scope.launch {
                    withdrawing = try { company.cancelQueued(person.handle); null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "Not withdrawn: " + (e.message ?: "no answer") }
                    asked++
                }
            }, onMore = { standing = true }.takeIf { person.handle != company.me.handle }) { choosing = true }
            ActivityStrip(remember(address) { company.activity(person.handle) }, open)
            Segments(listOf(Choice("chat", "Chat"), Choice("live", "Session"), Choice("context", "Context")), face) { workspace.faces[address.key] = it }
            Line()
        }
        // A chat of its own says who is in it and what it is for, and from there it is changed. One with another
        // company is theirs as much as ours, so it is only read and written in.
        val about = talk.about
        if (person == null && about != null) {
            Row(Modifier.fillMaxWidth().background(c.panel).padding(start = Dim.pad, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val others = about.members.filter { it != company.me.handle }
                    T(if (others.isEmpty()) "Only you" else (if (company.me.handle in about.members) "You and " else "") + others.joinToString(" ") { "@$it" }, style = Hc.type.small, color = c.ink2, lines = 3)
                    if (about.agenda.isNotEmpty()) T(about.agenda, style = Hc.type.small, lines = 4)
                    if (about.tags.isNotEmpty()) T(about.tags.joinToString(" ") { "#$it" }, style = Hc.type.tiny, color = c.ink3, lines = 2)
                }
                if (!talk.peer) IconButton("more", "Change this chat") { changing = true } else Spacer(Modifier.width(Dim.pad))
            }
            Line()
            if (about.concluded) Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) {
                Callout(Tone.None) {
                    T("Concluded", style = Hc.type.small.copy(fontWeight = FontWeight.Bold))
                    if (about.summary.isNotEmpty()) Markdown(about.summary, open)
                    T("It opens again when someone writes in it.", style = Hc.type.tiny, color = c.ink3, lines = 2)
                }
            }
        }
        when (face) {
            "live" -> {
                SessionFace(company, person!!.handle, open, Modifier.weight(1f), find)
                // What is written here is typed into the session itself, where a message would wait for the agent to read it.
                var refused by remember { mutableStateOf<String?>(null) }
                refused?.let { Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) { Callout(Tone.Failed) { T(it, lines = 4) } } }
                stopNote?.let { T(it, Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), Hc.type.small, c.ink2, lines = 3) }
                workspace.doubts["tell:" + address.key]?.let { Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) { Callout(Tone.Waiting) { T(it, lines = 4) } } }
                Composer(off = retiredNote, draft = workspace.drafts["tell:" + address.key].orEmpty(), onDraft = { workspace.typed("tell:" + address.key, it) }, hint = "Type into the session", onStop = onStop, stopping = stopping) { text ->
                    refused = null
                    scope.launch {
                        try { workspace.send("tell:" + address.key, text, "This may not have been typed in. Check the session before sending it again.") { company.tell(person!!.handle, text) } }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { refused = (if (Unsent.refused(e)) "Not typed in: " else "No word of whether it was typed in: ") + (e.message ?: "no answer") }
                    }
                }
            }
            "context" -> CompositionLocalProvider(LocalFind provides find) { ContextFace(company, now, person!!, workspace, open, Modifier.weight(1f)) }
            else -> {
                LazyColumn(Modifier.weight(1f), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                    if (talk.peer) item(key = "peer") { T("A chat with another company. The people and tickets they name are theirs, so nothing in what they write is linked.", Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), Hc.type.small, c.ink3, lines = 3) }
                    if (messages.isEmpty()) item { T("No messages yet.", Modifier.padding(Dim.pad), color = c.ink3) }
                    itemsIndexed(messages, key = { _, it -> it.id }) { index, message ->
                        // Someone of another company is known by their whole name, the company first; no one here is looked up for it.
                        val from = if (message.afar) Person(message.from, message.from.substringAfter(':').replaceFirstChar(Char::uppercase), "", PersonKind.Human, AgentState.Human, null) else now.person(message.from)
                        val mine = message.from == company.me.handle
                        val onItsWay = message.id < 0
                        Column {
                            Row(Modifier.fillMaxWidth().alpha(if (onItsWay) 0.55f else 1f).background(if (mine) c.panel else c.surface)
                                .then(if (message.id.toString() == pointed || index == foundAt) Modifier.border(2.dp, c.accent) else Modifier).padding(horizontal = Dim.pad, vertical = 8.dp)) {
                                if (from != null) Avatar(from, size = 26.dp)
                                Column(Modifier.padding(start = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        T(if (mine) "You" else if (message.afar) "@" + message.from else from?.name ?: message.from, style = Hc.type.small.copy(fontWeight = FontWeight.Bold))
                                        T(if (onItsWay) "on its way" else message.at, Modifier.padding(start = 8.dp), Hc.type.tiny, c.ink3)
                                    }
                                    if (message.afar) Markdown(message.text, open, Modifier.padding(top = 2.dp), linked = false, gone = if (index == foundAt) gone?.nth ?: -1 else -1, find = find?.query.orEmpty())
                                    else Markdown(message.text, open, Modifier.padding(top = 2.dp), image = company::image, onImage = { viewing = it }, gone = if (index == foundAt) gone?.nth ?: -1 else -1, find = find?.query.orEmpty())
                                }
                            }
                            if (gap && index == older.lastIndex) T("Posts between these and the latest are not shown.", Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 10.dp), Hc.type.small, c.ink3, lines = 2)
                        }
                    }
                    // What was last sent to another company is said to be on its way, or not to have arrived, until it has.
                    // It is held while the two companies are not paired, and refused for good where theirs would not take it.
                    talk.deliverySays?.let { says -> item(key = "delivery") {
                        T(says, Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), Hc.type.small,
                            when (talk.delivery) { "failed", "refused" -> c.failed; "held" -> c.waiting; else -> c.ink3 }, lines = 6)
                    } }
                    missing?.let { why -> item(key = "missing") { T(why, Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), Hc.type.small, c.ink3, lines = 3) } }
                }
                refusedPost?.let { Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) { Callout(Tone.Failed) { T(it, lines = 4) } } }
                // Pictures chosen wait in a tray until sent. Another company is sent words only.
                val pick = rememberPicturePicker(Picture.MOST - waiting.size, workspace::shelve) { picked, why ->
                    read = read + picked
                    workspace.pictured(address.key, workspace.pictures[address.key].orEmpty() + picked.map { it.waiting })
                    refusedPost = why
                }
                PictureTray(pictures) { workspace.pictured(address.key, workspace.pictures[address.key].orEmpty() - it.waiting) }
                stopNote?.let { T(it, Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), Hc.type.small, c.ink2, lines = 3) }
                workspace.doubts[address.key]?.let { Box(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) { Callout(Tone.Waiting) { T(it, lines = 4) } } }
                Composer(off = retiredNote ?: talk.shut, draft = workspace.drafts[address.key].orEmpty(), onDraft = { workspace.typed(address.key, it) }, hint = "Message " + (person?.name ?: if (talk.peer) "their company" else "the group"),
                    onAttach = pick.takeIf { !talk.peer && waiting.size < Picture.MOST }, withPictures = waiting.isNotEmpty(), onStop = onStop, stopping = stopping) { text ->
                    // More may wait than one message takes, where one came back to others chosen since.
                    if (waiting.size > Picture.MOST) { refusedPost = "Only ${Picture.MOST} pictures go with one message. Take some out."; return@Composer }
                    // The message stands in the chat at once and the field clears. If the company refuses it, it is taken
                    // out and the words and pictures go back to be sent again. Every picture that waits goes with it, those
                    // not yet shown too: they are read as it is sent, and where one cannot be, nothing is sent.
                    val shown = read
                    val sent = Message(-System.nanoTime(), company.me.handle, "", (listOf(text).filter { it.isNotEmpty() } + waiting.map { "(picture: ${it.name})" }).joinToString("\n\n")) to (latest.lastOrNull()?.id ?: 0L)
                    val doubt = "This may not have been sent. Check the chat before sending it again."
                    refusedPost = null; pointed = null
                    sending = sending + sent
                    scope.launch {
                        try {
                            workspace.post(address.key, text, doubt, { one -> shown.firstOrNull { it.waiting == one }?.picture ?: withContext(Dispatchers.IO) { workspace.picture(one) } }) { company.post(address, text, it) }
                        }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: PicturesGone) { sending = sending - sent; refusedPost = "Not sent. " + e.message }
                        catch (e: Exception) {
                            sending = sending - sent
                            refusedPost = (if (Unsent.refused(e)) "Not sent: " else "No word of whether it was sent: ") + (e.message ?: "no answer")
                        }
                    }
                }
            }
        }
    }
    viewing?.let { id -> if (images.isNotEmpty()) ImageViewer(images, id, company::image) { viewing = null } }
    if (standing && person != null) Sheet(person.name, { standing = false }) {
        Standing(company, person, onHandOver = { standing = false; workspace.fill(scope, "${person.name} cannot hand over now") { handOverForm(company, person) } }.takeIf { handsOver(company, person) },
            onCost = { standing = false; open(Address.cost("@" + person.handle)) }.takeIf { person.kind == PersonKind.Agent }) { gone -> standing = false; if (gone) workspace.close(address) }
    }
    if (choosing && person != null) Sheet("Model for ${person.name}", { choosing = false }) { ModelPicker(company, person) { choosing = false } }
    talk.about?.takeIf { changing && person == null }?.let { about ->
        Sheet("This chat", { changing = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val chat = address.whole.id
                fun fill(make: () -> io.github.turkeyman.headcount.core.settings.Field.Form) { changing = false; workspace.fill(scope, "This chat cannot be changed now") { make() } }
                Button("Add people…", Modifier.fillMaxWidth()) { fill { addPeopleForm(company, chat, about) } }
                Button("Name and tags…", Modifier.fillMaxWidth()) { fill { nameChatForm(company, chat, about) } }
                Button(if (about.concluded) "Change what came of it…" else "Conclude…", Modifier.fillMaxWidth()) { fill { concludeForm(company, chat, about) } }
            }
        }
    }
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
private fun AgentHeader(now: Snapshot, person: Person, open: (Address) -> Unit, queued: String?, withdrawing: String?, goes: GoesOn, onGoOn: () -> Unit, onWithdraw: () -> Unit, onMore: (() -> Unit)?, onRunsOn: () -> Unit) {
    val c = Hc.colors
    val runs = now.runsOn(person)
    Column(Modifier.fillMaxWidth().background(c.panel).padding(horizontal = Dim.pad, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(person.stateWords, person.state.tone)
            // What it runs on is a button: it opens the choice of model, account and effort.
            // A model the provider moved the agent to by itself stands out, and says so under it, until someone chooses again.
            val moved = person.moved
            Row(Modifier.weight(1f).heightIn(min = Dim.touch).then(if (moved == null) Modifier else Modifier.background(c.waitingSoft, Shape).border(1.dp, c.waiting, Shape))
                .tap(label = "Change what ${person.name} runs on", enabled = person.state != AgentState.Retired, onTap = onRunsOn).padding(horizontal = if (moved == null) 0.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (runs != null) ModelBadge(runs, working = person.state == io.github.turkeyman.headcount.core.model.AgentState.Working, size = 20.dp, ring = false)
                T(if (runs != null) listOfNotNull(runs.name, runs.effortName, runs.account).joinToString(" · ") else "Choose a model", Modifier.weight(1f), Hc.type.small, if (moved == null) c.ink2 else c.ink)
                Icon("down", c.ink3, size = 16.dp)
            }
            // Its standing in the company: retiring it, bringing it back, deleting it.
            if (onMore != null) IconButton("more", "More for ${person.name}", onTap = onMore)
        }
        // Why the provider moved it, under the choice. What the provider itself said of it is shown for the asking.
        person.moved?.let { moved ->
            var said by remember(moved) { mutableStateOf(false) }
            val detail = moved.detail
            Column(Modifier.fillMaxWidth().then(if (detail == null) Modifier else Modifier.tap(label = if (said) "Hide what the provider said" else "Show what the provider said") { said = !said })) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon("handover", c.waiting, size = 14.dp)
                    T(moved.says, Modifier.weight(1f), Hc.type.small, c.waiting, lines = 3)
                    if (detail != null) Icon("down", c.ink3, Modifier.rotate(if (said) 180f else 0f), 16.dp)
                }
                if (said && detail != null) T(detail, Modifier.padding(start = 20.dp, top = 4.dp), Hc.type.small, c.ink2, lines = 12)
            }
        }
        // [withdrawing] is "" while the withdrawal is on its way, and the reason when it was refused.
        if (queued != null) Row(Modifier.fillMaxWidth().background(c.waitingSoft, Shape).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Serve tells the change with the agent as what it will really run on, which says more than the ask that waits on its session.
            T(person.until?.says ?: person.changing?.says ?: queued, Modifier.weight(1f).padding(vertical = 8.dp), Hc.type.small, lines = 4)
            Box(Modifier.heightIn(min = Dim.touch).tap(label = "Withdraw the change", enabled = withdrawing != "", onTap = onWithdraw).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                T(if (withdrawing == "") "Withdrawing…" else "Withdraw", style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = if (withdrawing == "") c.ink3 else c.accent)
            }
        }
        if (!withdrawing.isNullOrEmpty()) T(withdrawing, style = Hc.type.small, color = c.failed, lines = 3)
        // One not in a turn is shown with the model it will wake on, and says what it has until then; one in a turn says what it changes to.
        if (queued == null) (person.until?.says ?: person.changing?.says)?.let { T(it, style = Hc.type.small, color = c.ink2, lines = 3) }
        person.doing?.let { T(it, style = Hc.type.body, color = if (person.state.tone == Tone.None) c.ink else c.tone(person.state.tone), lines = 2) }
        val hand = person.tickets.map { it to Address.ticket(it) } + person.prs.map { now.pullCalled(it) to Address.pull(it) }
        if (hand.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((text, address) in hand) RefChip(text, large = true) { open(address) }
        }
        person.stop?.takeIf { person.state == AgentState.Flagged }?.let { StopNote(person, it, goes, open, onGoOn, onRunsOn) }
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
 * One its provider stopped says so at the top of its view: who stopped it, what it was doing, what the provider said,
 * and the ways to let it go on. What the provider said is its own words and is shown as plain text, never read as
 * markup or for references. Nothing that was said to the agent is changed here: what to do about it is for the person to say.
 */
@Composable
private fun StopNote(person: Person, stop: ProviderStop, goes: GoesOn, open: (Address) -> Unit, onGoOn: () -> Unit, onRunsOn: () -> Unit) {
    val c = Hc.colors
    val web = androidx.compose.ui.platform.LocalUriHandler.current
    val asked by goes.state.collectAsStateWithLifecycle()
    Callout(Tone.Waiting) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon("shield", c.waiting, size = 16.dp)
            T(stop.says, Modifier.weight(1f), Hc.type.body.copy(fontWeight = FontWeight.Bold), c.waiting, lines = 2)
            stop.since?.let { T(it, style = Hc.type.small, color = c.ink2) }
        }
        RefText((stop.doing?.let { "${person.name} was working on $it. " } ?: "") + "This may be a false alarm, and nothing is lost: try again, switch to another model, or write to go on.",
            open, Modifier.padding(top = 4.dp), Hc.type.small)
        stop.message?.let { said ->
            Box(Modifier.padding(top = 4.dp).heightIn(max = 96.dp).verticalScroll(rememberScrollState())) {
                androidx.compose.foundation.text.BasicText((stop.provider?.let { "$it: " } ?: "") + "“" + said + "”", style = Hc.type.small.copy(color = c.ink2))
            }
        }
        stop.link?.let { link ->
            Box(Modifier.heightIn(min = Dim.touch).tap(label = "Learn more, at $link") { try { web.openUri(link) } catch (_: Exception) {} }, contentAlignment = Alignment.CenterStart) {
                T("Learn more", style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = c.accent)
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(if (asked.busy) "Asking…" else "Try again", primary = true, enabled = asked.may, onTap = onGoOn)
            Button("Switch model", enabled = !asked.busy, onTap = onRunsOn)
        }
        if (asked.says.isNotEmpty()) T(asked.says, Modifier.padding(top = 4.dp), Hc.type.small, c.ink2, lines = 4)
    }
}

/**
 * Where a message is written. Enter starts a new line, as it must with an on-screen keyboard that corrects words on
 * Enter; only the button sends. The draft belongs to the view and is kept when the view is left.
 *
 * With [onStop] there is a turn to stop, and a button beside Send that stops it; while [stopping] it waits for that
 * turn to end.
 */
@Composable
private fun Composer(draft: String, onDraft: (String) -> Unit, hint: String, onAttach: (() -> Unit)? = null, withPictures: Boolean = false, off: String? = null, onStop: (() -> Unit)? = null, stopping: Boolean = false, onSend: (String) -> Unit) {
    val c = Hc.colors
    Line(strong = true)
    // Where nothing can be sent, the field gives way to the reason. What was typed stays, and stands above it to be read.
    if (off != null) {
        Column(Modifier.fillMaxWidth().background(c.panel).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (draft.isNotBlank()) T(draft, style = Hc.type.small, color = c.ink2, lines = 4)
            T(off, style = Hc.type.small, color = c.ink3, lines = 4)
        }
        return
    }
    Row(Modifier.fillMaxWidth().background(c.panel).padding(8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onAttach != null) IconButton("plus", "Add pictures", onTap = onAttach)
        BasicTextField(draft, onDraft, Modifier.weight(1f).semantics { contentDescription = hint }, textStyle = Hc.type.body.copy(color = c.ink), maxLines = 6, cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = Dim.touch).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) T(hint, color = c.ink3)
                    inner()
                }
            })
        if (onStop != null) Box(Modifier.height(Dim.touch).background(c.raised, Shape).border(Dim.line, if (stopping) c.line else c.lineStrong, Shape)
            .tap(label = "Stop the turn it is in at once, maybe midway through a step. It is not paused.", enabled = !stopping, onTap = onStop).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            T(if (stopping) "Stopping…" else "Stop", style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = if (stopping) c.ink3 else c.ink)
        }
        val ready = draft.isNotBlank() || withPictures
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
private fun DecisionView(company: Company, now: Snapshot, decision: Decision, workspace: Workspace, open: (Address) -> Unit) {
    val c = Hc.colors
    // The choice and the note are unsent text like any other, kept as the number of the choice and then the note.
    val key = "answer:" + decision.id
    val kept = workspace.drafts[key]
    val chosen = kept?.substringBefore('\n')?.toIntOrNull() ?: -1
    val note = kept?.substringAfter('\n', "").orEmpty()
    fun keep(choice: Int, words: String) = workspace.typed(key, if (choice < 0 && words.isEmpty()) "" else "$choice\n$words")
    var refused by remember(decision.id) { mutableStateOf<String?>(null) }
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
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(if (on) c.selected else c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap { keep(index, note) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(('a' + index) + ")", Modifier.width(26.dp), Hc.type.mono.copy(fontWeight = FontWeight.Bold), if (on) c.selectedInk else c.ink3)
                    T(choice, Modifier.weight(1f), Hc.type.strong, if (on) c.selectedInk else c.ink, lines = 4)
                    if (on) Icon("check", c.selectedInk)
                }
            }
        }
        Field(note, { keep(chosen, it) }, "Note (optional)", hint = "Anything ${now.person(decision.from)?.name ?: "they"} should know", lines = 4)
        workspace.doubts[key]?.let { Callout(Tone.Waiting) { T(it, lines = 4) } }
        refused?.let { Callout(Tone.Failed) { T(it, lines = 4) } }
        Button(if (chosen < 0) "Pick an answer" else "Answer ${'a' + chosen})", Modifier.fillMaxWidth(), primary = true, enabled = chosen >= 0 && chosen < decision.choices.size) {
            val answer = "$chosen\n$note"
            val choice = chosen
            val words = note
            refused = null
            scope.launch {
                // An answer is a choice with its note, and comes back whole or not at all: never put before another.
                try { workspace.send(key, answer, "This may not have been answered. Check before answering again.", whole = true) { company.answer(decision.id, choice, words) } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { refused = (if (Unsent.refused(e)) "Not answered: " else "No word of whether it was answered: ") + (e.message ?: "no answer") }
            }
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
private fun TicketView(company: Company, id: String, workspace: Workspace, open: (Address) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    // The ticket is read again after anything of it is changed, here or in a form.
    var round by remember(id) { mutableStateOf(0) }
    val loaded by produceState<TicketDetail?>(null, id, round, workspace.changes) { value = company.ticket(id) }
    val ticket = loaded ?: return
    val t = ticket.summary
    val others = ticket.othersWork(company.me.handle)
    // What is being chosen in a sheet over the ticket: its status, or what to do with one of its items.
    var choosing by remember(id) { mutableStateOf(false) }
    var chosen by remember(id) { mutableStateOf<TicketItem?>(null) }
    // The run whose picture is being looked at.
    var looking by remember(id) { mutableStateOf<String?>(null) }
    val web = androidx.compose.ui.platform.LocalUriHandler.current
    val fill: (suspend () -> io.github.turkeyman.headcount.core.settings.Field.Form) -> Unit = { make -> workspace.fill(scope, "$id cannot be changed now", make) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // What is true now. The status is changed where it stands; everything else in a form that has all of it.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(t.id, style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = c.ink2)
            Row(Modifier.heightIn(min = Dim.touch).tap(label = "Change the status") { choosing = true }.semantics { contentDescription = "Status: ${t.status}" }, verticalAlignment = Alignment.CenterVertically) {
                Pill(t.status, statusTone(t.status))
                Icon("down", c.ink3, size = 18.dp)
            }
            if (ticket.priority != "normal") Pill(ticket.priority + " priority")
            Spacer(Modifier.weight(1f))
            Button("Change…") { fill { ticketForm(company, id) } }
        }
        // A ticket that is nobody's can be given to a worker started for it.
        if (company.snapshot.collectAsStateWithLifecycle().value.pools.isNotEmpty() && isFree(t.assignee, t.status)) Button("Start a worker…", Modifier.fillMaxWidth()) {
            workspace.fill(scope, "No worker can be started now") { workerForm(company, ticket = t) { made -> round++; open(Address.chatWith(made)) } }
        }
        T(t.title, style = Hc.type.large, lines = 4)
        if (t.now.isNotEmpty()) Callout(Tone.None) {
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
            if (t.project.isNotEmpty() || ticket.tags.isNotEmpty()) Fact("Project") { T(t.project + ticket.tags.joinToString("") { "  #$it" }, style = Hc.type.small, color = c.ink2) }

            if (ticket.dependsOn.isNotEmpty()) Fact("Depends on") { for (other in ticket.dependsOn) RefChip(other, large = true) { open(Address.ticket(other)) } }
            ticket.kind?.let { Fact("Kind") { T(it, style = Hc.type.small, color = c.ink2) } }
            ticket.due?.let { due -> Fact("Due") { val late = ticket.late(java.time.LocalDate.now().toString()); T(due + if (late) " · late" else "", style = Hc.type.small, color = if (late) c.failed else c.ink2) } }
            ticket.milestone?.let { Fact("Milestone") { T(it, style = Hc.type.small, color = c.ink2) } }
            ticket.issue?.let { (address, name) -> Fact("Issue") { RefChip(name, large = true) { web.openUri(address) } } }
            for (folder in ticket.folders) Fact("Folder") { T(folder, style = Hc.type.mono, color = c.ink2) }
            ticket.label?.let { Fact("Label") { T(it, style = Hc.type.small, color = c.ink2) } }
            if (ticket.created.isNotEmpty()) Fact("Created") { T(ticket.created + if (ticket.updated.isEmpty()) "" else " · changed ${ticket.updated}", style = Hc.type.small, color = c.ink2) }
        }
        // What it has cost, with the whole of it under the sum: what was counted, and what no program told.
        ticket.spend?.let { spend ->
            Callout(Tone.None, onTap = { open(Address.cost(id)) }) {
                T("SPENT", style = Hc.type.heading, color = c.ink3)
                T(spend.says, style = Hc.type.strong)
                T(spend.more, style = Hc.type.tiny, color = c.ink3, lines = 8)
                T("See it over time", style = Hc.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
            }
        }

        // Then sections; history last and folded.
        if (ticket.brief.isNotBlank()) Section("Brief", startOpen = true) { Markdown(ticket.brief, open) }
        for (kind in ItemKind.entries) {
            val items = ticket.items.filter { it.kind == kind }
            if (items.isEmpty()) continue
            val live = items.filter { it.state != ItemState.Struck }
            Section(kind.words, startOpen = kind == ItemKind.Check, note = "${live.count { it.state == ItemState.Done }}/${live.size}") {
                for (item in items) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap(label = "Settle or change this") { chosen = item }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
        Button("Add an item", Modifier.fillMaxWidth()) { fill { itemForm(company, id, null, others) } }
        // Where its code is: a pull request opens, and each place can be changed by whoever may say where the code is.
        if (ticket.code.isNotEmpty() || ticket.mayCode) Section("Code", startOpen = ticket.code.isNotEmpty(), note = if (ticket.code.isEmpty()) "none yet" else ticket.code.size.toString()) {
            for (code in ticket.code) Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val pull = code.pull?.let(::pullId)
                if (pull != null) RefChip(company.snapshot.value.pullCalled(pull), large = true) { open(Address.pull(pull)) } else Icon("file", c.ink3, size = 18.dp)
                T(if (pull != null) code.title ?: code.branch?.removePrefix("refs/heads/").orEmpty() else code.words, Modifier.weight(1f), Hc.type.small, lines = 2)
                if (ticket.mayCode) IconButton("more", "Change where the code is: ${code.words}") { fill { codeForm(company, id, code) } }
            }
            if (ticket.mayCode) Button("Add a branch or pull request", Modifier.fillMaxWidth()) { fill { codeForm(company, id) } }
        }
        // The tickets it is tied to, each with its title and status, so the chain can be followed without opening them.
        val tied = ticket.subs.size + ticket.links.size + listOfNotNull(ticket.parent, ticket.from).size
        if (tied > 0) Section("Tied to", startOpen = true, note = tied.toString()) {
            val row: @Composable (String, TicketLink) -> Unit = { what, one ->
                Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap { open(Address.ticket(one.id)) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(what, Modifier.width(56.dp), Hc.type.tiny, c.ink3)
                    T(one.id, style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = c.accent)
                    T(one.title, Modifier.weight(1f), Hc.type.small)
                    Pill(one.status, statusTone(one.status))
                }
            }
            ticket.parent?.let { row("Part of", it) }
            for (sub in ticket.subs) row("Holds", sub)
            ticket.from?.let { row("Found in", it) }
            for (link in ticket.links) {
                val address = Address.ofRef(link.ref)
                Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).then(if (address == null) Modifier else Modifier.tap { open(address) }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T("Linked", Modifier.width(56.dp), Hc.type.tiny, c.ink3)
                    T(if (link.ref.startsWith("kb:")) "Article" else link.ref, style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = if (address == null) c.ink3 else c.accent)
                    T(link.title.ifEmpty { link.note.orEmpty() }, Modifier.weight(1f), Hc.type.small, lines = 2)
                }
            }
        }
        ticket.review?.let { review ->
            Section("Review", startOpen = review.verdict != "approved", note = "round ${review.round}") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(when (review.verdict) { "approved" -> "approved"; "changes" -> "changes asked"; else -> "with the reviewer" }, when (review.verdict) { "approved" -> Tone.Working; "changes" -> Tone.Failed; else -> Tone.Waiting })
                    RefChip("@${review.reviewer}") { open(Address.chatWith(review.reviewer)) }
                    T(review.at, style = Hc.type.small, color = c.ink3)
                }
                Markdown(review.note, open)
                for (finding in review.findings) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { T("•", color = c.failed); RefText(finding, open, Modifier.weight(1f), Hc.type.small) }
                if (review.criteria.isNotEmpty()) { T("EVERY ROUND CHECKS", Modifier.padding(top = 4.dp), Hc.type.heading, c.ink3); for (criterion in review.criteria) T(criterion, style = Hc.type.small, color = c.ink2, lines = 6) }
            }
        }
        // What was run to prove it: how each run ended, and one step away the end of what it wrote, all that was kept of it, and the picture taken.
        if (ticket.runs.isNotEmpty()) Section("Proof", startOpen = false, note = ticket.runs.count { it.code != 0 }.let { failed -> "${ticket.runs.size}" + if (failed > 0) " · $failed failed" else "" }) {
            for (run in ticket.runs) ProofRow(company, run) { looking = run.id }
        }
        ticket.signedOff?.let { signed ->
            Section("Signed off", startOpen = false, note = if (signed.reviewed) "after review" else "without review") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(if (signed.reviewed) "Approved in an independent review, by" else "Without an independent review, by", Modifier.weight(1f, fill = false), Hc.type.small, lines = 2)
                    RefChip("@${signed.by}") { open(Address.chatWith(signed.by)) }
                    T(signed.at, style = Hc.type.small, color = c.ink3)
                }
                signed.reason?.let { Markdown(it, open) }
                for ((pull, head) in signed.heads) Row(Modifier.heightIn(min = Dim.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RefChip(pull.removePrefix("https://github.com/").replace("/pull/", "#"), large = true) { web.openUri(pull) }
                    T("at " + head.take(10), style = Hc.type.mono, color = c.ink2)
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
    if (choosing) Sheet("Make ${t.id}", { choosing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Done asks for what came of it first.
            for ((status, words) in statusChoices(t.status)) Button(words, Modifier.fillMaxWidth()) {
                choosing = false
                if (status == "done") fill { finishForm(company, id) } else scope.launch {
                    moveTicket(company, id, status, t.status)?.let { workspace.refused = it }
                    // Read again either way: a change whose answer was lost may have been made.
                    round++
                }
            }
        }
    }
    looking?.let { run -> ImageViewer(listOf(Viewed(run, "What it looked like")), run, company::proofPicture) { looking = null } }
    chosen?.let { item ->
        Sheet("An item of ${t.id}", { chosen = null }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(item.text, lines = 4)
                val ways = listOf(ItemState.Open to "Open again…", ItemState.Done to "Done…", ItemState.Struck to "Strike it out…").filter { it.first != item.state } + (item.state to "Change it…")
                for ((state, words) in ways) Button(words, Modifier.fillMaxWidth()) { chosen = null; fill { itemForm(company, id, item, others, state) } }
            }
        }
    }
    }
}

/** A run kept as proof: what was run and how it ended. A tap unfolds who ran it and where, the end of what it wrote, and the ways to the rest. */
@Composable
private fun ProofRow(company: Company, run: ProofRun, onPicture: () -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    var isOpen by rememberSaveable(run.id) { mutableStateOf(false) }
    // All of the log that was kept, once it was asked for; and why it could not be read.
    var whole by remember(run.id) { mutableStateOf<String?>(null) }
    var failed by remember(run.id) { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (isOpen) "Fold" else "Unfold") { isOpen = !isOpen }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (run.code == 0) "passed" else "exit ${run.code}", if (run.code == 0) Tone.Working else Tone.Failed)
            T(run.command, Modifier.weight(1f), Hc.type.mono)
            T(run.at, style = Hc.type.tiny, color = c.ink3)
        }
        run.proves?.let { T("Shows: $it", style = Hc.type.small, color = c.ink2, lines = 3) }
        if (isOpen) Column(Modifier.padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("@${run.by} ran this in ${run.folder}. It took ${run.lasted}.", style = Hc.type.small, color = c.ink2, lines = 4)
            run.note?.let { T(it, lines = 6) }
            if (run.cut && whole == null) Button(if (failed) "The log could not be read. Try again" else "Show all of the log that was kept", Modifier.fillMaxWidth()) {
                scope.launch {
                    try { whole = company.proofLog(run.id); failed = false } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed = true }
                }
            }
            Box(Modifier.fillMaxWidth().background(c.panel, Shape).horizontalScroll(rememberScrollState()).padding(8.dp)) {
                T((whole ?: run.tail).ifEmpty { "It wrote nothing." }, style = Hc.type.mono, color = c.ink2, lines = Int.MAX_VALUE)
            }
            if (run.picture) Button("Look at the picture taken", Modifier.fillMaxWidth(), onTap = onPicture)
        }
    }
}

// ----------------------------------------------------------------------------------------------- article and pull

@Composable
private fun ArticleView(company: Company, address: Address, workspace: Workspace, open: (Address) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val slug = address.id
    val reading = remember(company, slug) { ArticleReading(company, slug) }
    val state by reading.state.collectAsStateWithLifecycle()
    // The article is read again once a form has changed something, so that what was written is what is seen.
    LaunchedEffect(reading, workspace.changes) { reading.read() }
    // Its versions, while they are being chosen from: null until they are read, or why they could not be.
    var choosing by remember(slug) { mutableStateOf(false) }
    var versions by remember(slug) { mutableStateOf<Result<List<Pair<Int?, Pair<String, String>>>>?>(null) }
    val now = state.now ?: run {
        // One that the company does not have is said to be missing, and one that could not be read is said to be that.
        state.failed?.let { Column(Modifier.fillMaxSize().padding(Dim.pad)) { T("Could not read this article: $it", color = c.ink2, lines = 6) } } ?: if (state.read) Missing(address) else Unit
        return
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val article = state.shown
        T("kb:" + now.summary.slug, style = Hc.type.mono, color = c.ink3)
        T((article ?: now).summary.title, style = Hc.type.large, lines = 4)
        T(now.summary.tags.joinToString("  ") { "#$it" } + "  ·  updated " + now.summary.updated + if (now.by.isEmpty()) "" else " by @${now.by}", style = Hc.type.small, color = c.ink2)
        state.failed?.let { Callout(Tone.Failed) { T("Could not read this article again: $it", lines = 6) } }
        state.wanted?.let { wanted ->
            Callout(Tone.Waiting) {
                T("Version $wanted" + (now.version?.let { " of $it" } ?: ""), style = Hc.type.strong)
                T("This is how it read before.", style = Hc.type.small, color = c.ink2)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Back to the latest") { scope.launch { reading.look(null) } }
                    state.old?.let { old -> Button("Bring it back…") { workspace.fill(scope, "This version cannot be brought back now") { articleForm(company, slug, old) { scope.launch { reading.look(null) } } } } }
                }
            }
        }
        if (now.archived) Callout(Tone.Waiting) {
            T("Archived", style = Hc.type.strong)
            T("It no longer turns up in lists and searches. Changing it brings it back.", style = Hc.type.small, color = c.ink2, lines = 3)
        }
        state.says?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Change…") { workspace.fill(scope, "This article cannot be changed now") { articleForm(company, slug) } }
            Button("Earlier versions…", enabled = state.earlier) {
                choosing = true; versions = null
                scope.launch { versions = try { Result.success(reading.versions()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Result.failure(e) } }
            }
        }
        Line()
        if (article != null) Markdown(article.body, open) else T("Reading…", color = c.ink3)
    }
    if (choosing) Sheet("Versions", { choosing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val read = versions
            if (read == null) T("Reading…", color = c.ink3)
            else read.fold({ all ->
                for ((version, named) in all) Column(Modifier.fillMaxWidth().tap(label = "Read ${named.first}") { choosing = false; scope.launch { reading.look(version) } }.padding(vertical = 8.dp)) {
                    T(named.first, style = Hc.type.strong)
                    if (named.second.isNotEmpty()) T(named.second, style = Hc.type.small, color = c.ink2, lines = 3)
                }
            }, { T("These could not be read: " + (it.message ?: "no answer"), color = c.ink2, lines = 6) })
        }
    }
    }
}

/**
 * A pull request: where it stands, what ran on it, what was said of it and what it says of itself. The server is asked
 * when the view opens and when the reader asks again; what it cannot tell is left out. Every word that comes from GitHub
 * is set as text, and names nobody and nothing of this company. An address in it opens only where it is an https one.
 */
@Composable
private fun PullView(company: Company, now: Snapshot, id: String, open: (Address) -> Unit) {
    val c = Hc.colors
    val web = androidx.compose.ui.platform.LocalUriHandler.current
    val outside: (String) -> Unit = { address -> try { web.openUri(address) } catch (_: Exception) {} }
    // One that no list has told of yet is drawn by what its name says, and is still asked for.
    val pull = now.pullOf(id) ?: pullNamed(id) ?: return
    var told by remember(pull.id) { mutableStateOf<PullTold?>(null) }
    var failed by remember(pull.id) { mutableStateOf<String?>(null) }
    var asking by remember(pull.id) { mutableStateOf(true) }
    // How many times the reader asked for it again; the first read is made as the view opens.
    var round by remember(pull.id) { mutableStateOf(0) }
    LaunchedEffect(pull.id, round) {
        asking = true
        try { told = company.readPull(pull.id, again = round > 0); failed = null }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { failed = e.message ?: "no answer" }
        asking = false
    }
    val shown = told
    val about = shown?.about
    val state = shown?.state ?: pull.state
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(about?.title?.ifEmpty { null } ?: pull.title.ifEmpty { pull.label }, style = Hc.type.large, lines = 4)
        pull.repo?.let { T("$it #${pull.number}", style = Hc.type.mono.copy(fontWeight = FontWeight.Bold), color = c.ink2, lines = 2) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(pullWord(state), pullTone(state))
            about?.by?.ifEmpty { null }?.let { T("by $it", Modifier.weight(1f), Hc.type.small, c.ink2, lines = 2) }
        }
        (shown?.read ?: pull.read)?.let { T("Read $it", style = Hc.type.small, color = c.ink3) }
        pull.ticket?.let { ticket -> Fact("Ticket") { RefChip(ticket, large = true) { open(Address.ticket(ticket)) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(if (asking) "Reading…" else "Read again", Modifier.weight(1f), enabled = !asking) { round++ }
            pull.url?.takeIf { it.startsWith("https://") }?.let { address -> Button("Open on GitHub", Modifier.weight(1f)) { outside(address) } }
        }
        failed?.let { T("This could not be read: $it", color = c.failed, lines = 6) }
        if (shown != null) {
            val stands = shown.standing(state)
            val measures = about?.measures.orEmpty()
            if (stands != null) T(stands, lines = 4)
            if (measures.isNotEmpty()) T(measures.joinToString(" · "), style = Hc.type.small, color = c.ink2, lines = 4)
            val checks = shown.checks
            if (checks != null || shown.refused.checks != null) {
                Line()
                PullPart("Checks")
                if (checks == null) PullQuiet("The server could not read this: " + shown.refused.checks)
                else if (checks.isEmpty()) PullQuiet("None have run on it.")
                else for (check in checks) {
                    val address = check.url
                    Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).then(if (address != null) Modifier.tap(label = "Open ${check.name} on GitHub") { outside(address) } else Modifier),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(check.state.replaceFirstChar { it.uppercase() }, check.tone)
                        T(check.name, Modifier.weight(1f), color = if (address != null) c.accent else c.ink, lines = 2)
                    }
                }
            }
            val talk = shown.talk
            if (talk != null || shown.refused.talk != null) {
                Line()
                PullPart("Reviews and comments")
                if (talk == null) PullQuiet("The server could not read this: " + shown.refused.talk)
                else if (talk.reviews.isEmpty() && talk.comments.isEmpty()) PullQuiet("Nobody has reviewed it or commented on it on GitHub.")
                else for (one in talk.reviews + talk.comments) PullSaying(one, open, outside)
            }
            Line()
            if (about != null) {
                PullPart("Description")
                if (about.body.isBlank()) PullQuiet("It has none.") else Markdown(about.body, open, linked = false, web = { it.startsWith("https://") })
                if (about.labels.isNotEmpty()) T("Labels: " + about.labels.joinToString(", "), style = Hc.type.small, color = c.ink2, lines = 4)
                if (about.reviewers.isNotEmpty()) T("Asked to review: " + about.reviewers.joinToString(", "), style = Hc.type.small, color = c.ink2, lines = 4)
            } else if (shown.refused.about != null) {
                PullPart("Description")
                PullQuiet("The server could not read this: " + shown.refused.about)
            } else PullQuiet(shown.untold)
        }
    }
}

@Composable
private fun PullPart(title: String) = T(title.uppercase(), Modifier.semantics { heading() }, Hc.type.heading, Hc.colors.ink3)

@Composable
private fun PullQuiet(text: String) = T(text, color = Hc.colors.ink3, lines = 6)

/** What one person said of a pull request on GitHub. When it was said opens it there, where its address is known. */
@Composable
private fun PullSaying(one: PullSaid, open: (Address) -> Unit, outside: (String) -> Unit) {
    val c = Hc.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(one.by, Modifier.weight(1f, fill = false), Hc.type.strong)
            one.verdict?.let { Pill(it, one.tone) }
            if (one.settled == true) T("settled", style = Hc.type.tiny, color = c.ink3)
        }
        one.where?.let { T(it, style = Hc.type.mono, color = c.ink2, lines = 3) }
        val line = listOfNotNull(one.at, "posted from here".takeIf { one.ours }).joinToString(" · ")
        val address = one.url
        if (line.isNotEmpty() && address != null) Box(Modifier.heightIn(min = Dim.touch).tap(label = "Open this on GitHub, $line") { outside(address) }, contentAlignment = Alignment.CenterStart) {
            T(line, style = Hc.type.small, color = c.accent, lines = 2)
        } else if (line.isNotEmpty()) T(line, style = Hc.type.small, color = c.ink3, lines = 2)
        if (one.says.isNotBlank()) Markdown(one.says, open, linked = false, web = { it.startsWith("https://") })
    }
}
