// An agent's session as it ran, read as a talk with it: what was typed to it and what it said, as in any program one
// talks to a model in; what it heard and sent in chats; and the steps between, folded so the words lead. What was
// heard and sent in each chat is marked as one thread, so several can be followed at once.
package io.github.turkeyman.headcount.views

import io.github.turkeyman.headcount.ui.LocalFind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Arriving
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.Step
import io.github.turkeyman.headcount.core.model.StepField
import io.github.turkeyman.headcount.core.model.StepIs
import io.github.turkeyman.headcount.core.model.ToldItem
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Markdown
import io.github.turkeyman.headcount.ui.Pill
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.RefText
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private fun oneLine(text: String): String = text.trim().lineSequence().firstOrNull().orEmpty().let { if (it.length > 140) it.take(140) + "…" else it }
private fun clipped(text: String, most: Int = 6000): String = if (text.length > most) text.take(most) + "\n… ${text.length - most} more characters" else text
private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
/** Words longer than this are folded to their first line. */
private const val LONG = 1500
/** Each chat heard from or sent to keeps one of this many lanes, taken as it first appears, and one tone with it. */
private const val LANES = 4
/** How many of what waits for an agent stand in sight; an agent that is not running can have a great many. */
private const val WAITING_SHOWN = 5
private val CHAT = Regex("^C-\\d+$")
private val HANDLES = Regex("^[a-z0-9][a-z0-9_-]*(, [a-z0-9][a-z0-9_-]*)*$")

/** What every part of the session is drawn with: what is unfolded, which thread is picked out, and where references go. */
private class Reading(val unfolded: List<String>, val fold: (String) -> Unit, val open: (Address) -> Unit, val lanes: Map<String, Int>, val held: String?, val hold: (String) -> Unit,
    val forWhom: (String) -> String) {
    fun isOpen(key: String) = key in unfolded
}

/**
 * The session face of an agent's view. It follows the session in progress, or the latest; where the agent has run
 * more than once another is chosen from the line at the top, and the session before the earliest shown is put above
 * it on asking. What was unfolded stays unfolded as the session grows.
 */
@Composable
fun SessionFace(company: Company, handle: String, open: (Address) -> Unit, modifier: Modifier) {
    val c = Hc.colors
    var chosen by rememberSaveable(handle) { mutableStateOf<String?>(null) }
    val loaded by remember(handle, chosen) { company.session(handle, chosen).collectAsLoaded() }.collectAsStateWithLifecycle(null)
    val session = loaded?.value
    var unfolded by rememberSaveable(handle) { mutableStateOf(emptyList<String>()) }
    var held by rememberSaveable(handle) { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    // The sessions before the one read, oldest first. They have ended, so each is read once.
    var earlier by remember(handle, session?.id) { mutableStateOf(emptyList<SessionRecord>()) }
    var fetching by remember(handle, session?.id) { mutableStateOf(false) }
    var unread by remember(handle, session?.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()

    val all = if (session == null) emptyList() else earlier + session
    val older = session?.before(all.first().id)
    val lanes = remember(all) {
        val taken = LinkedHashMap<String, Int>()
        for (one in all) for (part in one.parts) when (part) {
            is SessionPart.Told -> part.read?.items.orEmpty().forEach { if (it is ToldItem.Heard) taken.getOrPut(it.chat) { taken.size % LANES } }
            is SessionPart.Act -> (part.step.about as? StepIs.Said)?.let { taken.getOrPut(it.to) { taken.size % LANES } }
            else -> {}
        }
        taken as Map<String, Int>
    }
    // Whom a post sent to a chat was for: those heard in it here.
    val heardIn = remember(all) {
        val heard = HashMap<String, LinkedHashSet<String>>()
        for (one in all) for (part in one.parts) if (part is SessionPart.Told) part.read?.items.orEmpty().forEach { if (it is ToldItem.Heard) heard.getOrPut(it.chat) { LinkedHashSet() }.add(it.from) }
        heard
    }
    val reading = Reading(unfolded, { key -> unfolded = if (key in unfolded) unfolded - key else unfolded + key }, open, lanes, held, { key -> held = if (held == key) null else key },
        { chat -> heardIn[chat].orEmpty().joinToString(", ") })

    // Looking for words: the parts that hold them, in order, each known by the key of its row. Going to one unfolds
    // what holds the words, so a step folded away is found and shown.
    val find = LocalFind.current
    val rows = remember(all, older) {
        buildList {
            if (older != null) add("older")
            for (one in all) {
                if (all.size > 1 || older != null) add("start:${one.id}")
                if (one.total > one.shown) add("cut:${one.id}")
                if (one.parts.isEmpty()) add("empty:${one.id}")
                for (part in one.parts) add("${one.id}/${part.n}")
                if (one.arriving.isNotEmpty()) add("arriving:${one.id}")
            }
        }
    }
    val hits = remember(all, find?.query) {
        val q = find?.query?.takeIf { it.isNotBlank() } ?: return@remember emptyList()
        all.flatMap { one -> one.parts.filter { it.holds(q) }.map { one.id to it } }
    }
    val foundPart = if (hits.isEmpty() || find == null) null else hits[Math.floorMod(find.at, hits.size)]
    val foundKey = foundPart?.let { "${it.first}/${it.second.n}" }
    LaunchedEffect(find, hits.size) { find?.count = hits.size }
    LaunchedEffect(foundKey, find?.at) {
        val (id, part) = foundPart ?: return@LaunchedEffect
        val q = find?.query.orEmpty()
        val opened = when (part) {
            is SessionPart.Steps -> listOf("steps:$id/${part.n}") + part.steps.filter { it.holds(q) }.map { "step:$id/${it.n}" }
            is SessionPart.Told -> if (part.read == null) emptyList() else listOf("notices:$id/${part.n}")
            else -> emptyList()
        }
        unfolded = (unfolded + opened).distinct()
        rows.indexOf(foundKey).takeIf { it >= 0 }?.let { list.scrollToItem(it) }
    }

    // The newest is kept in view while the reader is at the end; one who has scrolled back is left where they are.
    LaunchedEffect(session?.parts?.size, session?.arriving?.size) { if (session != null && !list.canScrollForward && foundKey == null) list.scrollToItem(END) }
    LaunchedEffect(session?.id) { if (session != null) list.scrollToItem(END) }

    Column(modifier.fillMaxWidth()) {
        if (session != null) {
            val many = session.others.size > 1
            Row(Modifier.fillMaxWidth().background(c.panel).heightIn(min = 40.dp).then(if (many) Modifier.tap(label = "Choose a session") { picking = !picking } else Modifier).padding(horizontal = Dim.pad),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(session.id, style = Hc.type.strong)
                if (many) Icon("down", c.ink3, Modifier.rotate(if (picking) 180f else 0f), 16.dp)
                Facts(session, open)
            }
            if (picking) Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).background(c.raised).verticalScroll(rememberScrollState())) {
                for (other in session.others) Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).background(if (other.id == session.id) c.accentSoft else Color.Transparent)
                    .tap { picking = false; if (other.id != session.id) { unfolded = emptyList(); held = null; chosen = other.id } }.padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                    T(other.says, style = Hc.type.small)
                }
            }
            Box(Modifier.fillMaxWidth().height(Dim.line).background(c.line))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(vertical = 8.dp)) {
            if (loaded == null) item { T("Loading…", Modifier.padding(Dim.pad), color = c.ink3) }
            else if (session == null) item { T("This agent has not run a session yet.", Modifier.padding(Dim.pad), color = c.ink3, lines = 2) }
            else {
                if (older != null) item(key = "older") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 4.dp).heightIn(min = Dim.touch).border(Dim.line, c.line, Shape).tap(enabled = !fetching) {
                        fetching = true; unread = null
                        scope.launch {
                            try { val read = company.sessionRead(handle, older.id); earlier = listOf(read) + earlier }
                            catch (e: CancellationException) { throw e } catch (e: Exception) { unread = e.message ?: "no answer" }
                            fetching = false
                        }
                    }.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                        T(if (fetching) "Reading ${older.id}…" else unread?.let { "Could not read ${older.id}: $it. Try again" } ?: "Show the session before this: ${older.says}", style = Hc.type.small, color = c.ink2, lines = 2)
                    }
                }
                all.forEachIndexed { index, one ->
                    // Each session opens under a line that names it, so where one ends and the next begins is plain.
                    if (all.size > 1 || older != null) item(key = "start:${one.id}") {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).background(c.panel).padding(horizontal = Dim.pad, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            T(one.id, style = Hc.type.strong)
                            T(if (index == 0 && older == null) "The first session" else "A new session", style = Hc.type.small, color = c.ink2)
                            one.model?.let { Pill(it) }
                            one.began?.let { T(it, Modifier.weight(1f), Hc.type.small, c.ink3) }
                        }
                    }
                    if (one.total > one.shown) item(key = "cut:${one.id}") { T("The last ${one.shown} of ${one.total} entries.", Modifier.padding(horizontal = Dim.pad, vertical = 4.dp), Hc.type.small, c.ink3) }
                    // Some programs hand a turn over only once it ends, so a session in its first turn has nothing to show yet.
                    if (one.parts.isEmpty()) item(key = "empty:${one.id}") {
                        T(if (one.status == "working") "It is working on its first turn. With some programs, what a turn did shows here only once the turn ends." else "Nothing is recorded for this session yet.",
                            Modifier.padding(Dim.pad), color = c.ink3, lines = 4)
                    }
                    val firstLive = one.parts.firstOrNull { it.live }?.n
                    items(one.parts, key = { "${one.id}/${it.n}" }) { part ->
                        Column(Modifier.fillMaxWidth().then(if ("${one.id}/${part.n}" == foundKey) Modifier.border(2.dp, c.accent) else Modifier).padding(horizontal = Dim.pad, vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (part.n == firstLive) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T("This turn is under way.", style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = c.working)
                                one.underWay?.takeIf { it > 0 }?.let { T("${plural(it, "earlier entry", "earlier entries")} of it not shown", style = Hc.type.small, color = c.ink3) }
                            }
                            PartView(part, "${one.id}/", reading)
                        }
                    }
                    if (one.arriving.isNotEmpty()) item(key = "arriving:${one.id}") { ArrivingView(one, reading) }
                }
            }
        }
    }
}

private const val END = 1_000_000

/** Whether a step, or a part of the session, holds the words looked for, in what it was given or what came back. */
private fun Step.holds(q: String): Boolean = input.contains(q, ignoreCase = true) || output?.contains(q, ignoreCase = true) == true || name.contains(q, ignoreCase = true)
private fun SessionPart.holds(q: String): Boolean = when (this) {
    is SessionPart.Said -> text.contains(q, ignoreCase = true)
    is SessionPart.Told -> text.contains(q, ignoreCase = true)
    is SessionPart.Act -> step.holds(q)
    is SessionPart.Moved -> moved.says.contains(q, ignoreCase = true) || moved.detail?.contains(q, ignoreCase = true) == true
    is SessionPart.Steps -> steps.any { it.holds(q) }
}

@Composable
private fun RowScope.Facts(session: SessionRecord, open: (Address) -> Unit) {
    val c = Hc.colors
    Pill(session.status, when (session.status) { "working" -> Tone.Working; "waiting", "queued" -> Tone.Waiting; "failed" -> Tone.Failed; else -> Tone.None })
    T(plural(session.turns, "turn", "turns"), style = Hc.type.small, color = c.ink2)
    session.cost?.let { T(it, Modifier.tap(label = "What it has cost") { open(Address.cost(session.id)) }, Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent) }
    session.ticket?.let { ticket -> RefChip(ticket) { open(Address.ticket(ticket)) } }
}

/** The line of something folded: a mark that turns when it is unfolded, then what it is. The whole line is the button. */
@Composable
private fun Folded(isOpen: Boolean, onFold: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).tap(label = if (isOpen) "Fold" else "Unfold", onTap = onFold), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon("down", Hc.colors.ink3, Modifier.rotate(if (isOpen) 0f else -90f), 16.dp)
        content()
    }
}

/** Words that may be long: as written when short, behind their first line when not. */
@Composable
private fun Words(key: String, text: String, says: String?, r: Reading, most: Int = 20000) {
    if (text.length <= LONG) { Markdown(text, r.open); return }
    Folded(r.isOpen(key), { r.fold(key) }) { T(says ?: oneLine(text), Modifier.weight(1f), Hc.type.small, Hc.colors.ink2) }
    if (r.isOpen(key)) Markdown(clipped(text, most), r.open)
}

@Composable
private fun Block(text: String, ground: Color = Hc.colors.panel, ink: Color = Hc.colors.ink) {
    val sought = LocalFind.current?.query.orEmpty()
    androidx.compose.foundation.text.BasicText(io.github.turkeyman.headcount.ui.marked(androidx.compose.ui.text.AnnotatedString(clipped(text)), sought, androidx.compose.ui.text.SpanStyle(background = Hc.colors.waiting.copy(alpha = 0.45f))),
        Modifier.fillMaxWidth().background(ground, Shape).padding(8.dp), Hc.type.mono.copy(color = ink))
}

/**
 * A post heard from or sent to a chat. A bar of its thread's tone runs down its edge; a tap on the thread's name picks
 * the thread out, and the rest of the talk goes faint until it is tapped again.
 */
@Composable
private fun Threaded(thread: String, sent: Boolean, label: String, chip: String?, urgent: Boolean, r: Reading, body: @Composable () -> Unit) {
    val c = Hc.colors
    val tone = listOf(c.accent, c.working, c.waiting, c.ink2)[r.lanes[thread] ?: 0]
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(if (r.held != null && r.held != thread) 0.35f else 1f).background(tone.copy(alpha = if (sent) 0.18f else 0.08f), Shape)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(tone))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon("chats", c.ink2, size = 14.dp)
                RefText(label, r.open, Modifier.weight(1f, fill = false), Hc.type.small, c.ink2)
                if (chip != null) Box(Modifier.heightIn(min = 24.dp).border(Dim.line, tone, Shape).background(if (r.held == thread) tone.copy(alpha = 0.3f) else Color.Transparent, Shape)
                    .tap(label = "Pick out this thread") { r.hold(thread) }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { T(chip, style = Hc.type.tiny, color = c.ink) }
                if (urgent) Pill("urgent", Tone.Failed)
            }
            body()
        }
    }
}

@Composable
private fun HeardView(item: ToldItem.Heard, key: String, r: Reading) {
    Threaded(item.chat, false, "← ${item.from} ${if (item.mention) "mentioned it in" else "in"} ${item.chat}:${item.post}", item.title.ifEmpty { "thread" }, item.urgent, r) {
        if (item.before.isNotEmpty()) {
            Folded(r.isOpen("before:$key"), { r.fold("before:$key") }) { T("${plural(item.before.size, "post", "posts")} before it", style = Hc.type.small, color = Hc.colors.ink2) }
            if (r.isOpen("before:$key")) for (line in item.before) RefText(line, r.open, style = Hc.type.small, color = Hc.colors.ink2)
        }
        Words("heard:$key", item.text, null, r)
    }
}

/**
 * What is typed into the session is the other side of what the agent says in it: it stands across from it, as the
 * person's turn does wherever one talks to a model. Who typed it is named where that is known.
 */
@Composable
private fun TypedView(key: String, from: String?, text: String, r: Reading) {
    val c = Hc.colors
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        val shape = RoundedCornerShape(12.dp, 12.dp, 2.dp, 12.dp)
        Column(Modifier.fillMaxWidth(0.88f).background(c.raised, shape).border(Dim.line, c.line, shape).padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (from != null) RefText(from, r.open, style = Hc.type.small, color = c.ink3)
            Words(key, text, null, r)
        }
    }
}

/** A handover is an act, not words said in the session: a row of its own kind, with the brief or note under it. */
@Composable
private fun HandoverView(item: ToldItem.Handover, key: String, r: Reading) {
    val c = Hc.colors
    val says = when (item.what) {
        "asked" -> "Handover asked by ${item.by}" + if (item.to.isNullOrEmpty()) "" else " to ${item.to}"
        "cancelled" -> "Handover called off by ${item.by}"
        "taken" -> "Taken over from ${item.from}"
        else -> "Handover from ${item.from} asked by ${item.by}"
    }
    Column(Modifier.fillMaxWidth().background(c.panel, Shape).border(Dim.line, c.lineStrong, Shape).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon("handover", c.accent, size = 16.dp)
            RefText(says, r.open, Modifier.weight(1f), Hc.type.small.copy(textDecoration = if (item.what == "cancelled") TextDecoration.LineThrough else null), c.ink2)
            if (item.urgent) Pill("urgent", Tone.Failed)
        }
        if (item.text.isNotEmpty()) Words(key, item.text, if (item.what == "asked") "Their note" else "The brief", r)
        if (item.waiting.isNotEmpty()) {
            Folded(r.isOpen("$key:waiting"), { r.fold("$key:waiting") }) { T("What was waiting for it", style = Hc.type.small, color = c.ink2) }
            if (r.isOpen("$key:waiting")) Markdown(clipped(item.waiting, 20000), r.open)
        }
    }
}

/** A notice that is not a post: its first line, and the rest behind it where there is more. */
@Composable
private fun NoticeRow(item: ToldItem.Notice, key: String, r: Reading) {
    val c = Hc.colors
    val line: @Composable RowScope.() -> Unit = {
        Icon(item.about, c.ink2, size = 16.dp)
        if (item.urgent) Pill("urgent", Tone.Failed)
        RefText(item.text, r.open, Modifier.weight(1f), Hc.type.small)
    }
    if (item.more.isEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = line)
    else {
        Folded(r.isOpen(key), { r.fold(key) }, line)
        if (r.isOpen(key)) RefText(clipped(item.more, 4000), r.open, Modifier.padding(start = 22.dp, bottom = 4.dp), Hc.type.small, c.ink2)
    }
}

/**
 * What the agent was told, where the company wrote it: posts heard and words typed stand in the session, and every
 * other notice is a row of one folded list, which stands where its first notice came.
 */
@Composable
private fun ToldView(part: SessionPart.Told, prefix: String, r: Reading) {
    val c = Hc.colors
    val read = part.read
    val n = prefix + part.n
    if (read == null) { TypedView("told:$n", null, part.text, r); return }
    val rows = read.items.withIndex().filter { it.value is ToldItem.Notice || it.value is ToldItem.Unread }
    val count = rows.sumOf { (it.value as? ToldItem.Unread)?.chats?.size ?: 1 }
    read.items.forEachIndexed { at, item ->
        when (item) {
            is ToldItem.Handover -> HandoverView(item, "handover:$n:$at", r)
            is ToldItem.Heard -> HeardView(item, "$n:$at", r)
            is ToldItem.Typed -> TypedView("typed:$n:$at", item.from, item.text, r)
            else -> if (at == rows.first().index) Column(Modifier.fillMaxWidth().background(c.panel, Shape).padding(horizontal = 8.dp)) {
                val key = "notices:$n"
                Folded(r.isOpen(key), { r.fold(key) }) {
                    Icon("attention", c.ink2, size = 16.dp)
                    T("Notifications", style = Hc.type.small.copy(fontWeight = FontWeight.Bold))
                    T(count.toString(), style = Hc.type.small, color = c.ink3)
                }
                if (r.isOpen(key)) {
                    for ((index, row) in rows) when (row) {
                        is ToldItem.Notice -> NoticeRow(row, "notice:$n:$index", r)
                        is ToldItem.Unread -> for (chat in row.chats) Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon("chats", c.ink2, size = 16.dp)
                            RefText(chat.chat, r.open, style = Hc.type.small)
                            T(chat.title, Modifier.weight(1f), Hc.type.small)
                            T("${chat.unread} unread", style = Hc.type.small, color = c.ink3)
                        }
                        else -> {}
                    }
                    Folded(r.isOpen("raw:$n"), { r.fold("raw:$n") }) { T("As it was sent", style = Hc.type.small, color = c.ink3) }
                    if (r.isOpen("raw:$n")) Block(read.raw, c.raised, c.ink2)
                }
            }
        }
    }
}

@Composable
private fun PartView(part: SessionPart, prefix: String, r: Reading) {
    val c = Hc.colors
    when (part) {
        is SessionPart.Said -> Markdown(part.text, r.open)
        is SessionPart.Told -> ToldView(part, prefix, r)
        // What the provider said of the move may be long: it stands under the line.
        is SessionPart.Moved -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(c.waiting))
            Icon("handover", c.waiting, Modifier.padding(top = 2.dp), 14.dp)
            Column(Modifier.weight(1f)) {
                RefText(part.moved.says, r.open, style = Hc.type.small)
                part.moved.detail?.let { RefText(it, r.open, style = Hc.type.small, color = c.ink2) }
            }
        }
        is SessionPart.Act -> when (val about = part.step.about) {
            is StepIs.Said -> {
                val chat = CHAT.matches(about.to)
                val whom = if (chat) r.forWhom(about.to) else ""
                val to = if (HANDLES.matches(about.to)) about.to.split(", ").joinToString(", ") { "@$it" } else about.to
                Threaded(about.to, true, "→ " + (if (whom.isNotEmpty()) "$whom in " else "") + to, "thread".takeIf { chat }, false, r) { Markdown(about.text, r.open) }
            }
            is StepIs.Status -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(c.working))
                Icon("gauge", c.working, Modifier.padding(top = 2.dp), 14.dp)
                RefText(about.text + if (about.why.isNotEmpty()) "  ${about.why}" else "", r.open, Modifier.weight(1f), Hc.type.small, c.ink2)
            }
            is StepIs.Rest -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(c.panel, Shape)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(c.idle))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon("rest", c.ink2, size = 14.dp)
                        RefText("Rested" + if (about.why.isNotEmpty()) ": ${about.why}" else "", r.open, style = Hc.type.small, color = c.ink2)
                    }
                    if (about.text.isNotEmpty()) RefText(about.text, r.open, style = Hc.type.small)
                }
            }
            else -> StepRow(part.step, prefix, r)
        }
        is SessionPart.Steps -> Column(Modifier.fillMaxWidth()) {
            val key = "steps:$prefix${part.n}"
            Folded(r.isOpen(key), { r.fold(key) }) {
                Icon("session", c.ink2, size = 16.dp)
                T("Actions", style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = if (part.steps.any { it.failed }) c.failed else c.ink)
                T(part.steps.size.toString(), style = Hc.type.small, color = c.ink3)
                T(part.names, Modifier.weight(1f), Hc.type.small, c.ink3)
            }
            if (r.isOpen(key)) for (step in part.steps) StepRow(step, prefix, r)
        }
    }
}

@Composable
private fun Result(step: Step) {
    val c = Hc.colors
    val output = step.output
    if (output == null) T("No result yet.", Modifier.padding(bottom = 6.dp), Hc.type.small, c.ink3)
    else if (output.isNotEmpty()) Block(output, c.raised, if (step.failed) c.failed else c.ink2)
}

@Composable
private fun Fields(fields: List<StepField>) {
    for (field in fields) Column {
        T(field.name, style = Hc.type.tiny, color = Hc.colors.ink3)
        T(clipped(field.value, 3000), style = Hc.type.mono, lines = Int.MAX_VALUE)
    }
}

/** A path a step read or wrote. A tap copies it, and says so for a moment. */
@Composable
private fun PathLine(path: String) {
    val c = Hc.colors
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember(path) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1200); copied = false } }
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).tap(label = "Copy the path") { clipboard.setText(androidx.compose.ui.text.AnnotatedString(path)); copied = true },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(path, Modifier.weight(1f), Hc.type.mono, c.ink2, lines = 3)
        T(if (copied) "Copied" else "Copy", style = Hc.type.tiny, color = if (copied) c.working else c.accent)
    }
}
/** One step, said for what it was. It unfolds to what it was given and what came back. A step a script ran is set in under it. */
@Composable
private fun StepRow(step: Step, prefix: String, r: Reading) {
    val c = Hc.colors
    val key = "step:$prefix${step.n}"
    val bold = Hc.type.small.copy(fontWeight = FontWeight.Bold)
    val ink = if (step.failed) c.failed else c.ink
    val about = step.about
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = if (step.ofScript) 26.dp else 10.dp)) {
        if (step.ofScript) Box(Modifier.width(2.dp).fillMaxHeight().background(c.lineStrong))
        Column(Modifier.weight(1f).padding(start = if (step.ofScript) 6.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Folded(r.isOpen(key), { r.fold(key) }) {
                when (about) {
                    is StepIs.Shell -> { Icon("session", c.ink2, size = 14.dp); if (about.label.isNotEmpty()) T(about.label, Modifier.weight(1f, fill = false), bold, ink); T(oneLine(about.command), Modifier.weight(1f), Hc.type.mono, c.ink3) }
                    is StepIs.File -> { Icon("file", c.ink2, size = 14.dp); T(about.label, style = bold, color = ink)
                        T(about.paths.first().substringAfterLast('/').substringAfterLast('\\') + if (about.paths.size > 1) " and ${about.paths.size - 1} more" else "", Modifier.weight(1f), Hc.type.mono, c.ink3) }
                    is StepIs.Headcount -> { Icon(about.icon, c.ink2, size = 14.dp); T(about.label, Modifier.weight(1f, fill = false), bold, ink)
                        if (about.subject.isNotEmpty()) T(about.subject, style = Hc.type.mono, color = c.accent); T(about.gist, Modifier.weight(1f), Hc.type.small, c.ink3) }
                    is StepIs.Script -> { Icon("session", c.ink2, size = 14.dp); T("Script", style = bold, color = ink)
                        // A script with none after it is not said to have run nothing: one that pauses has its actions recorded later.
                        T(step.ran?.takeIf { it > 0 }?.let { "ran ${plural(it, "action", "actions")}, shown after it" } ?: if (step.output == null) "running" else oneLine(about.code), Modifier.weight(1f), Hc.type.small, c.ink3) }
                    // Words that could not be sent, or a note that was refused, are steps like any other.
                    is StepIs.Said -> { Icon("chats", c.ink2, size = 14.dp); T("Not sent", style = bold, color = ink); T(oneLine(about.text), Modifier.weight(1f), Hc.type.small, c.ink3) }
                    is StepIs.Rest -> { Icon("rest", c.ink2, size = 14.dp); T("Note refused", style = bold, color = ink); T(oneLine(about.text), Modifier.weight(1f), Hc.type.small, c.ink3) }
                    is StepIs.Status -> { Icon("gauge", c.ink2, size = 14.dp); T("Status refused", style = bold, color = ink); T(oneLine(about.text), Modifier.weight(1f), Hc.type.small, c.ink3) }
                    is StepIs.Tool -> { T(about.label, Modifier.weight(1f, fill = false), bold, ink); T(oneLine(about.gist), Modifier.weight(1f), Hc.type.mono, c.ink3) }
                }
                if (step.cut) T("cut", style = Hc.type.tiny, color = c.ink3)
            }
            if (r.isOpen(key)) {
                when (about) {
                    is StepIs.Shell -> Block(about.command)
                    is StepIs.File -> { for (path in about.paths) PathLine(path); if (about.patch.isNotEmpty()) Block(about.patch) }
                    is StepIs.Headcount -> Fields(about.fields)
                    is StepIs.Script -> Block(about.code)
                    is StepIs.Said -> Block(about.text)
                    is StepIs.Rest -> Block(about.text)
                    is StepIs.Status -> Block(about.text)
                    is StepIs.Tool -> about.fields?.takeIf { it.isNotEmpty() }?.let { Fields(it) } ?: if (step.input.isNotEmpty()) Block(step.input) else Unit
                }
                Result(step)
            }
        }
    }
}

/**
 * What has not reached the record stands after it: in full once taken, faint while it waits for the agent. The
 * first few of those waiting stand and the rest go behind a fold.
 */
@Composable
private fun ArrivingView(session: SessionRecord, r: Reading) {
    val c = Hc.colors
    val shown: @Composable (Arriving) -> Unit = { one ->
        val key = "arriving:${session.id}/${one.id}"
        Box(Modifier.alpha(if (one.waiting) 0.5f else 1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (val item = one.item) {
                    is ToldItem.Typed -> TypedView(key, item.from, item.text, r)
                    is ToldItem.Handover -> HandoverView(item, key, r)
                    is ToldItem.Heard -> HeardView(item, key, r)
                    is ToldItem.Notice -> NoticeRow(item, key, r)
                    is ToldItem.Unread -> {}
                }
            }
        }
    }
    val waiting = session.arriving.filter { it.waiting }
    Column(Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (one in session.arriving.filter { !it.waiting }) shown(one)
        if (waiting.isNotEmpty()) T(if (waiting.size == 1) "One waits for the agent to take it in." else "${waiting.size}${if (session.arrivingMore) " or more" else ""} wait for the agent to take them in.",
            style = Hc.type.small, color = c.ink3, lines = 2)
        for (one in waiting.take(WAITING_SHOWN)) shown(one)
        val rest = waiting.drop(WAITING_SHOWN)
        if (rest.isNotEmpty()) {
            val key = "arriving:${session.id}/rest"
            Folded(r.isOpen(key), { r.fold(key) }) { T("${rest.size} more waiting", style = Hc.type.small, color = c.ink2) }
            if (r.isOpen(key)) for (one in rest) shown(one)
        }
    }
}

/** What a flow last gave, wrapped so that a null it gave differs from nothing given yet. */
private class Loaded<T>(val value: T)
private fun <T> Flow<T>.collectAsLoaded(): Flow<Loaded<T>> = kotlinx.coroutines.flow.flow { collect { emit(Loaded(it)) } }
