// What was sent to the reader, the newest first. Looking at the list marks nothing as read; a button does that.
package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.NoticeList
import io.github.turkeyman.headcount.core.announceForm
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.noticesListed
import io.github.turkeyman.headcount.core.noticesWaiting
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Pill
import io.github.turkeyman.headcount.ui.RefText
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.launch

private const val AGAIN_MS = 15_000L

@Composable
fun NoticesView(company: Company, now: Snapshot, workspace: Workspace, open: (Address) -> Unit, onPage: (String) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val list = remember(company) { NoticeList(company) }
    LaunchedEffect(list) { list.keep(AGAIN_MS) }
    LaunchedEffect(list, now.unreadNotices) { list.counts(now.unreadNotices) }
    val read by list.state.collectAsStateWithLifecycle()
    var shown by rememberSaveable { mutableStateOf("all") }
    val (waiting, facts) = noticesWaiting(read.rows, now.unreadNotices)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        Segments(listOf(Choice("all", "All"), Choice("unread", "Not read")), shown) { shown = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = Dim.pad).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(if (read.busy) "Marking…" else "Mark all as read", Modifier.weight(1f), enabled = waiting > 0 && !read.busy) { scope.launch { list.markRead() } }
            Button("Announce…", Modifier.weight(1f)) { workspace.fill(scope, "Nothing can be announced now") { announceForm(company) } }
        }
        Line()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            read.refused?.let { Callout(Tone.Failed) { T(it, lines = 4) } }
            val rows = read.rows
            if (rows == null) { T(read.failed?.let { "These could not be read: $it" } ?: "Reading…", color = if (read.failed == null) c.ink3 else c.failed, lines = 4); return@Column }
            read.failed?.let { Callout(Tone.Failed) { T("Not up to date: $it", lines = 4) } }
            facts?.let { T(it, style = Hc.type.small, color = c.ink2) }
            val (some, says) = noticesListed(rows, now.unreadNotices, shown == "unread")
            // A request for access is among the settings of the company, which are opened at it.
            for (one in some) NoticeRow(one, open) { request -> company.asked(request)?.let(onPage) }
            says?.let { T(it, color = c.ink3, lines = 3) }
        }
    }
}

@Composable
private fun NoticeRow(one: Notice, open: (Address) -> Unit, onRequest: (String) -> Unit) {
    val c = Hc.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(72.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(one.whenAgo, Modifier.semantics { contentDescription = one.at }, Hc.type.tiny, c.ink3, lines = 2)
            if (!one.read) Box(Modifier.size(8.dp).background(c.accent, CircleShape).semantics { contentDescription = "Not read" })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (one.urgent || one.announced) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (one.urgent) Pill("Urgent", Tone.Failed)
                if (one.announced) Pill("Announcement")
            }
            val style = if (one.read) Hc.type.body else Hc.type.body.copy(fontWeight = FontWeight.SemiBold)
            // What came from another company names its own people and tickets, which are not ours to open.
            if (one.afar) T(one.text, style = style, lines = 40) else RefText(one.text, open, style = style)
            // The chat it came out of is one of ours even then, as the company names it from its own records.
            one.opens?.let { chat -> T("Open the chat", Modifier.tap { open(chat) }, Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent) }
            one.access?.let { request -> T("Open the request", Modifier.tap { onRequest(request) }, Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent) }
        }
    }
}
