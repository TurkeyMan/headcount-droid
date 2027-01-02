// The frame of the app: the navigator with its bars, the dock of open views, and whichever view is showing.
//
//   navigator showing                 a view showing
//   ┌──────────────────────┐          ┌──────────────────────┐
//   │ mark  MODE     search│          │ ‹  title      ▣2  ×  │   back, the open views, close
//   │ 6 waiting · first…   │          │                      │
//   │                      │          │   the view           │
//   │   the list           │          │                      │
//   │                      │          │                      │
//   │ limits (Team only)   │          │   composer           │
//   │ OPEN  tab  tab  tab  │  dock    └──────────────────────┘
//   │ ▲    ☺    ▭    ☑   ▤ │  modes
//   └──────────────────────┘
//
// What waits on the person is in sight from every list, and what is open is one tap away from everywhere.
package io.github.turkeyman.headcount.shell

import io.github.turkeyman.headcount.core.settings.Unsaved
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.core.model.Tone
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import io.github.turkeyman.headcount.core.FIND_LEAST
import io.github.turkeyman.headcount.core.FIND_WAIT_MS
import io.github.turkeyman.headcount.core.Further
import io.github.turkeyman.headcount.core.found
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.Reread
import io.github.turkeyman.headcount.core.serve.RAISE_AGAIN_MS
import io.github.turkeyman.headcount.core.ticketForm
import io.github.turkeyman.headcount.core.articleForm
import io.github.turkeyman.headcount.core.newChatForm
import io.github.turkeyman.headcount.core.workerForm
import androidx.compose.runtime.rememberCoroutineScope
import io.github.turkeyman.headcount.core.serve.Door
import io.github.turkeyman.headcount.core.serve.NewCompany
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.Mode
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Count
import io.github.turkeyman.headcount.ui.Field
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Mark
import io.github.turkeyman.headcount.ui.Meter
import io.github.turkeyman.headcount.ui.SectionTitle
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.Sheet
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import io.github.turkeyman.headcount.views.ViewScreen

/** The icon that stands for a kind of thing in a tab or a row. */
fun kindIcon(kind: Address.Kind?): String = when (kind) {
    Address.Kind.Chat -> "chats"; Address.Kind.Ticket -> "tickets"; Address.Kind.Pull -> "pull"
    Address.Kind.Article -> "knowledge"; Address.Kind.Decision -> "decision"; Address.Kind.Stopped -> "rest"; Address.Kind.Cost -> "cost"; Address.Kind.Limits -> "gauge"; Address.Kind.Notices -> "attention"; null -> "more"
}

private enum class Over { None, Search, Limits, Views, Settings }

/**
 * The app once a company is open. [theme] and [onTheme] are the colour scheme choice ("system", "slate", "midnight");
 * [others] are the other companies the person may open, on this server and on the others the phone knows, and
 * [onSwitch] goes to one. [server] is what the server of this company is called, and [onServer] leaves the company
 * for the list of servers and the address of another. [onLeave] leaves the company.
 * Where the person may add a company to the server, [newCompany] gives the form for it and [onMade] opens what it made.
 */
@Composable
fun Shell(company: Company, workspace: Workspace, theme: String, onTheme: (String) -> Unit, others: List<Door>, onSwitch: (Door) -> Unit, onSignInAgain: () -> Unit, failed: String? = null,
    server: String? = null, onServer: (() -> Unit)? = null, newCompany: (() -> NewCompany?)? = null, onMade: (NewCompany.Made) -> Unit = {}, onLeave: () -> Unit) {
    val now by company.snapshot.collectAsStateWithLifecycle()
    var over by rememberSaveable { mutableStateOf(Over.None) }
    val showing = workspace.showing
    // The page of settings that is open, by its id; it lies over everything and closing it returns to the settings sheet.
    val pages = remember(company) { company.settings() }
    // Where changes of the settings were left unsaved as the app was closed, that page opens again with them.
    // The form that adds a company, while it is open.
    var adding by remember(company) { mutableStateOf<NewCompany?>(null) }
    // What a page of settings has to tell without being opened is read as the company opens, and every so often after.
    val telling = remember(pages) { pages.filter { it.news != null } }
    val news = telling.mapNotNull { page ->
        key(page.id) {
            LaunchedEffect(page) { while (true) { page.news!!.look(); delay(page.news!!.every) } }
            page.news!!.says.collectAsStateWithLifecycle().value
        }
    }
    var pageId by rememberSaveable(company) { mutableStateOf(workspace.drafts.keys.firstNotNullOfOrNull(Unsaved::rootOf)?.takeIf { left -> pages.any { it.id == left } }) }

    // Back puts away what is on top first, then retraces through the views, and only then leaves the app.
    BackHandler(enabled = showing != null || workspace.mode != Mode.Attention) {
        if (!workspace.back()) workspace.mode = Mode.Attention
    }

    Box(Modifier.fillMaxSize().background(Hc.colors.panel)) {
        if (showing == null) Navigator(company, now, workspace, failed, news, onSearch = { over = Over.Search }, onLimits = { over = Over.Limits }, onSettings = { over = Over.Settings }, onFull = { pageId = "running" })
        else ViewScreen(company, now, showing, workspace, onViews = { over = Over.Views })

        when (over) {
            Over.None -> {}
            Over.Search -> Search(company, now, onDismiss = { over = Over.None }) { over = Over.None; workspace.show(it) }
            Over.Limits -> Sheet("Usage limits", { over = Over.None }) { LimitsDetail(now) { over = Over.None; workspace.show(Address.limits) } }
            Over.Views -> Sheet("Open", { over = Over.None }) { OpenViews(now, workspace) { over = Over.None } }
            Over.Settings -> Sheet("Settings", { over = Over.None }) { Settings(company, theme, onTheme, others, { over = Over.None; onSwitch(it) }, { over = Over.None; onSignInAgain() }, pages, { pageId = it.id },
                onNewCompany = newCompany?.let { make -> { adding = make() } }, server = server, onServer = onServer?.let { go -> { over = Over.None; go() } }) { over = Over.None; onLeave() } }
        }
        pages.firstOrNull { it.id == pageId }?.let { page -> SettingsPageScreen(page, workspace) { pageId = null } }
        workspace.form?.let { form -> FormScreen(form) { done -> workspace.formDone(done) } }
        // The agent that was added is met in its chat.
        workspace.hiring?.let { form -> HireScreen(form, onAdded = { handle -> workspace.hiring = null; workspace.show(Address.chatWith(handle)) }) { workspace.hiring = null } }
        adding?.let { form -> NewCompanyScreen(form, onMade = { made -> adding = null; over = Over.None; onMade(made) }) { adding = null } }
        workspace.refused?.let { (what, why) ->
            Sheet(what, { workspace.refused = null }) { T(why, Modifier.padding(Dim.pad), lines = 8) }
        }
    }
}

@Composable
private fun Navigator(company: Company, now: Snapshot, workspace: Workspace, failed: String?, news: List<String>, onSearch: () -> Unit, onLimits: () -> Unit, onSettings: () -> Unit, onFull: () -> Unit) {
    val c = Hc.colors
    val mode = workspace.mode
    Column(Modifier.fillMaxSize()) {
        // The top bar: whose company, which list, and the way to anything by name.
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar).padding(start = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.tap(label = "Settings", onTap = onSettings)) { Mark(company.name.take(1)) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                T(mode.title.uppercase(), Modifier.semantics { heading() }, Hc.type.title)
                val trouble by company.trouble.collectAsStateWithLifecycle()
                // What was asked of the app and did not happen, such as going to another company, is said here in place of the name.
                val wrong = failed ?: trouble
                T(wrong ?: (company.name + if (company.isSample) " · sample, nothing is saved" else ""), style = Hc.type.tiny, color = if (wrong == null) c.ink3 else c.failed)
            }
            if (mode == Mode.Team && now.pools.isNotEmpty()) {
                val scope = rememberCoroutineScope()
                IconButton("plus", "Start a worker") { workspace.fill(scope, "No worker can be started now") { workerForm(company) { made -> workspace.show(Address.chatWith(made)) } } }
            }
            if (mode == Mode.Chats) {
                val scope = rememberCoroutineScope()
                IconButton("plus", "New chat") { workspace.fill(scope, "A chat cannot be started now") { newChatForm(company) { made -> workspace.show(Address.chat(made)) } } }
            }
            if (mode == Mode.Knowledge) {
                val scope = rememberCoroutineScope()
                IconButton("plus", "New article") { workspace.fill(scope, "An article cannot be written now") { articleForm(company) { made -> workspace.show(Address.article(made)) } } }
            }
            if (mode == Mode.Tickets) {
                val scope = rememberCoroutineScope()
                IconButton("plus", "New ticket") { workspace.fill(scope, "A ticket cannot be made now") { ticketForm(company, null) { made -> workspace.show(Address.ticket(made)) } } }
            }
            IconButton("search", "Search or jump to", onTap = onSearch)
            // What the settings have to tell is marked on the way to them, and said to whoever cannot see the mark.
            Box {
                IconButton("settings", (listOf("Settings") + news).joinToString(". "), onTap = onSettings)
                if (news.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(7.dp).background(c.accent))
            }
        }
        Line(strong = true)

        // What waits on the person is in sight from every list.
        val first = now.attention.firstOrNull()
        if (mode != Mode.Attention && first != null) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).background(c.waitingSoft).tap { workspace.mode = Mode.Attention }.padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                Icon("attention", c.waiting, size = 18.dp)
                T("${now.attention.size} waiting", Modifier.padding(start = 8.dp), Hc.type.small.copy(fontWeight = FontWeight.Bold))
                T(" · " + first.title, Modifier.weight(1f), Hc.type.small, c.ink2)
            }
            Line()
        }

        Box(Modifier.weight(1f)) { ModeList(mode, company, now, workspace) }

        // How much of each account is used matters when deciding who to put to work, so it stands under the team.
        // That no more agents can start is said where the team is listed: those waiting start as others finish.
        if (mode == Mode.Team) now.full?.let { full ->
            // Whoever may change the limit is offered the way to it. That is asked of the server when the strip appears and
            // again every so often while it shows, as the answer changes and a read can fail.
            val limit = remember(company) { Reread { company.mayRaise() } }
            LaunchedEffect(limit) { limit.keep(RAISE_AGAIN_MS) }
            val raise = limit.state.collectAsStateWithLifecycle().value.value == true
            Line()
            Row(Modifier.fillMaxWidth().background(c.waitingSoft).padding(horizontal = Dim.pad), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(vertical = 8.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("No free place", style = Hc.type.small.copy(fontWeight = FontWeight.Bold))
                    T("· $full", Modifier.weight(1f), Hc.type.small, lines = 2)
                }
                if (raise) T("Change the limit", Modifier.tap(onTap = onFull).padding(vertical = 14.dp), Hc.type.small, c.accent)
            }
        }
        if (mode == Mode.Team && now.accounts.isNotEmpty()) LimitsStrip(now, onLimits)
        if (workspace.open.isNotEmpty()) Dock(now, workspace)
        ModeBar(mode, now.attention.size) { workspace.mode = it }
    }
}

/** The modes, on the dark bar that is the fixed landmark of the screen. */
@Composable
private fun ModeBar(mode: Mode, waiting: Int, onMode: (Mode) -> Unit) {
    val c = Hc.colors
    Row(Modifier.fillMaxWidth().background(c.barGround).windowInsetsPadding(WindowInsets.navigationBars).height(Dim.bar)) {
        for (one in Mode.entries) {
            val on = one == mode
            Column(Modifier.weight(1f).height(Dim.bar).tap { onMode(one) }.semantics { selected = on }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) c.accent else c.barGround))
                Spacer(Modifier.height(7.dp))
                Box {
                    Icon(one.icon, if (on) c.barInkStrong else c.barInk, size = 22.dp)
                    if (one == Mode.Attention && waiting > 0) Box(Modifier.align(Alignment.TopEnd).offset(12.dp, (-5).dp).widthIn(min = 16.dp).height(16.dp).background(c.accent, Shape).padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center) { T(waiting.toString(), style = Hc.type.tiny.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = c.accentInk) }
                }
                T(one.title, Modifier.padding(top = 3.dp), Hc.type.tiny.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal), if (on) c.barInkStrong else c.barInk)
            }
        }
    }
}

/**
 * The dock: the views that are open, as tabs. This is the web client's row of columns, turned to fit a phone:
 * a tap returns to a view exactly as it was left, and a mark shows where something new has arrived.
 */
@Composable
private fun Dock(now: Snapshot, workspace: Workspace) {
    val c = Hc.colors
    Line(strong = true)
    Row(Modifier.fillMaxWidth().background(c.ground).height(Dim.touch), verticalAlignment = Alignment.CenterVertically) {
        T("OPEN", Modifier.padding(start = Dim.pad, end = 8.dp), Hc.type.heading, c.ink2)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = Dim.pad), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (address in workspace.open) {
                val described = now.describe(address)
                Row(Modifier.height(36.dp).widthIn(max = 150.dp).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap(label = "Show ${described.title}") { workspace.show(address) }
                    .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(kindIcon(described.kind), c.ink2, size = 16.dp)
                    T(described.short, Modifier.padding(start = 6.dp).weight(1f, fill = false), Hc.type.small.copy(fontWeight = FontWeight.SemiBold))
                    if (described.unread > 0) Box(Modifier.padding(start = 6.dp).size(8.dp).background(c.accent).semantics { contentDescription = "${described.unread} new" })
                }
            }
        }
    }
}

/** Every account in one line: its fullest limit, which is the one that stops work first. A tap shows them all. */
@Composable
private fun LimitsStrip(now: Snapshot, onLimits: () -> Unit) {
    val c = Hc.colors
    Line()
    Row(Modifier.fillMaxWidth().background(c.surface).heightIn(min = Dim.touch).tap(label = "Usage limits", onTap = onLimits).padding(horizontal = Dim.pad, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (account in now.accounts) {
            val fullest = account.fullest ?: continue
            Column(Modifier.weight(1f)) {
                T(account.name, style = Hc.type.tiny.copy(fontWeight = FontWeight.Bold))
                Meter(fullest, label = null)
            }
        }
    }
}

@Composable
private fun LimitsDetail(now: Snapshot, onPast: () -> Unit) {
    val c = Hc.colors
    Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("The bar is what is used. The mark is how far through the period it is: use ahead of the mark is burning faster than the period allows. A limit with no mark does not run with time, or its period has not begun.", style = Hc.type.small, color = c.ink2, lines = 4)
        for (account in now.accounts) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row { T(account.name, Modifier.weight(1f), Hc.type.strong); T(account.maker, style = Hc.type.small, color = c.ink3) }
                for (window in account.windows) {
                    Meter(window, labelWidth = 72.dp)
                    T(window.label + (if (window.resets.isEmpty()) "" else " · resets in ${window.resets}"), Modifier.padding(start = 72.dp), Hc.type.tiny, c.ink3)
                }
            }
        }
        Button("Limits over time", Modifier.fillMaxWidth(), onTap = onPast)
    }
}

@Composable
private fun OpenViews(now: Snapshot, workspace: Workspace, onDone: () -> Unit) {
    val c = Hc.colors
    LazyColumn {
        items(workspace.open, key = { it.key }) { address ->
            val described = now.describe(address)
            Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).background(if (address == workspace.showing) c.accentSoft else c.surface).tap { workspace.show(address); onDone() }.padding(start = Dim.pad),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon(described.kind), c.ink2)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    T(described.title, style = Hc.type.strong)
                    described.subtitle?.let { T(it, style = Hc.type.small, color = c.ink2) }
                }
                Count(described.unread)
                if (!workspace.drafts[address.key].isNullOrBlank() || !workspace.pictures[address.key].isNullOrEmpty()) T("draft", Modifier.padding(start = 8.dp), Hc.type.tiny, c.ink3)
                IconButton("close", "Close ${described.title}", c.ink2) { workspace.close(address); if (workspace.open.isEmpty()) onDone() }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(Dim.pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button("Navigator", Modifier.weight(1f)) { workspace.home(); onDone() }
                Button("Close all", Modifier.weight(1f)) { workspace.closeAll(); onDone() }
            }
        }
    }
}

@Composable
private fun Settings(company: Company, theme: String, onTheme: (String) -> Unit, others: List<Door>, onSwitch: (Door) -> Unit, onSignInAgain: () -> Unit, pages: List<SettingsPage>, onPage: (SettingsPage) -> Unit, onNewCompany: (() -> Unit)? = null, server: String? = null, onServer: (() -> Unit)? = null, onLeave: () -> Unit) {
    val c = Hc.colors
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SectionTitle("Company")
        Column(Modifier.padding(horizontal = Dim.pad)) {
            T(company.name, style = Hc.type.strong)
            T(if (company.isSample) "A made-up company. Nothing here is real or saved." else "Signed in as @${company.me.handle}" + (server?.let { " on $it" } ?: ""), style = Hc.type.small, color = c.ink2, lines = 2)
        }
        // Another company is one tap away, on this server or another the phone knows; what was open in this one is
        // left behind with it. An administrator of a server that takes another company adds one from here too.
        if (others.isNotEmpty() || onNewCompany != null || onServer != null) Column(Modifier.padding(start = Dim.pad, end = Dim.pad, top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (other in others) Button(other.says, Modifier.fillMaxWidth()) { onSwitch(other) }
            if (onNewCompany != null) Button("New company…", Modifier.fillMaxWidth(), onTap = onNewCompany)
            if (onServer != null) Button("Another server…", Modifier.fillMaxWidth(), onTap = onServer)
        }
        SettingsIndex(pages, onPage)
        SectionTitle("Appearance")
        Segments(listOf(Choice("system", "As the phone"), Choice("slate", "Slate"), Choice("midnight", "Midnight")), theme, onChoose = onTheme)
        // Where the company cannot be read, signing in afresh is offered: a Serve stays silent to a sign-in it has forgotten.
        val trouble by company.trouble.collectAsStateWithLifecycle()
        if (!company.isSample) Column(Modifier.padding(start = Dim.pad, end = Dim.pad, top = Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            trouble?.let { Callout(Tone.Failed) { T(it, lines = 4) } }
            Button("Sign in again", Modifier.fillMaxWidth(), primary = trouble != null, onTap = onSignInAgain)
        }
        Box(Modifier.padding(Dim.pad)) { Button(if (company.isSample) "Leave the sample company" else "Leave this company", Modifier.fillMaxWidth(), onTap = onLeave) }
    }
}

/** Search across everything that has a name. It covers the screen: it is never needed beside a conversation. */
@Composable
private fun Search(company: Company, now: Snapshot, onDismiss: () -> Unit, onOpen: (Address) -> Unit) {
    val c = Hc.colors
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(c.panel).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))) {
        Row(Modifier.fillMaxWidth().padding(end = Dim.pad, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton("back", "Back", onTap = onDismiss)
            Field(query, { query = it }, "", Modifier.weight(1f).focusRequester(focus), hint = "Search people, chats, tickets, articles", keyboard = KeyboardOptions(imeAction = ImeAction.Search))
        }
        Line(strong = true)
        // What the app already lists is found as it is typed. Once the typing stops the company looks through everything
        // written, and what that finds comes under what is known here.
        var further by remember { mutableStateOf(Further()) }
        LaunchedEffect(query) {
            further = Further(busy = query.trim().length >= FIND_LEAST)
            if (!further.busy) return@LaunchedEffect
            delay(FIND_WAIT_MS)
            company.search(query).collect { further = it }
        }
        val groups = found(now.search(query, company.me.handle), further.groups)
        LazyColumn(Modifier.weight(1f)) {
            if (query.isNotBlank() && groups.isEmpty() && !further.busy) item { T("Nothing found.", Modifier.padding(Dim.pad), color = c.ink3) }
            for (group in groups) {
                item(key = group.title) { SectionTitle(group.title, group.hits.size) }
                items(group.hits, key = { it.address.key }) { hit ->
                    Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).tap { onOpen(hit.address) }.padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                        Icon(kindIcon(hit.address.kind), c.ink2)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = if (hit.detail.isEmpty()) 0.dp else 8.dp)) {
                            T(hit.title, style = Hc.type.strong)
                            if (hit.detail.isNotEmpty()) T(hit.detail, style = Hc.type.small, color = c.ink2, lines = 2)
                        }
                        T(hit.hint, Modifier.widthIn(max = 120.dp), Hc.type.small.copy(fontFamily = FontFamily.Monospace), c.ink3)
                    }
                }
            }
            if (further.busy) item(key = " looking") { T("Looking through everything written…", Modifier.padding(Dim.pad), color = c.ink3) }
            else if (further.failed) item(key = " failed") { T("Could not look through everything written, so there may be more than this.", Modifier.padding(Dim.pad), color = c.failed, lines = 3) }
        }
    }
}
