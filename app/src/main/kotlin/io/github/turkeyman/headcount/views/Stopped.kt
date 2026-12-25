// Where work is stopped now, and why agents stopped: tickets that are blocked and who can help, agents who stopped
// without a word, and how often each reason was given.
package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.Reread
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.ReasonCount
import io.github.turkeyman.headcount.core.model.Stoppages
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.RefText
import io.github.turkeyman.headcount.ui.T

private const val SHOWN = 20          // reasons in their own words, before the rest
private const val MOST_WEEKS = 12     // weeks drawn, the latest: as many as stand side by side on a phone
private val CHART = 120.dp
private const val AGAIN_MS = 15_000L

private fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

@Composable
fun StoppedView(company: Company, open: (Address) -> Unit) {
    val c = Hc.colors
    // Read again every so often while the view is shown.
    val reading = remember(company) { Reread { company.stoppages() } }
    LaunchedEffect(reading) { reading.keep(AGAIN_MS) }
    val read by reading.state.collectAsStateWithLifecycle()
    val now = read.value
    val failed = read.failed
    var all by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (now == null) { T(failed?.let { "This could not be read: $it" } ?: "Reading…", color = if (failed == null) c.ink3 else c.failed, lines = 4); return@Column }
        failed?.let { Callout(Tone.Failed) { T("Not up to date: $it", lines = 4) } }
        T(count(now.blocked.size, "ticket", "tickets") + " blocked · " + count(now.silent.size, "agent", "agents") + " silent", style = Hc.type.small, color = c.ink2)

        Title("Blocked tickets")
        if (now.blocked.isEmpty()) T("No ticket is blocked.", color = c.ink3)
        for (one in now.blocked) StoppedRow(one.since) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RefChip(one.ticket) { open(Address.ticket(one.ticket)) }
                T(one.title, Modifier.weight(1f), style = Hc.type.strong, lines = 2)
            }
            if (one.why != null) RefText(one.why!!, open, style = Hc.type.small) else T("No reason was given.", style = Hc.type.small, color = c.ink3)
            val settles = listOfNotNull(one.asks?.let { "Can be settled by $it" }, one.assignee?.let { "Held by @$it" })
            if (settles.isNotEmpty()) RefText(settles.joinToString(" · "), open, style = Hc.type.small, color = c.ink2)
        }

        Title("Stopped without a word")
        if (now.silent.isEmpty()) T("Every agent who stopped with work in hand has said why.", color = c.ink3, lines = 3)
        for (one in now.silent) StoppedRow(one.since) {
            RefText("@${one.who}" + (one.ticket?.let { " on $it ${one.title.orEmpty()}" } ?: ""), open, style = Hc.type.strong)
            RefText(one.told?.let { "@$it was told" } ?: "Their manager was told", open, style = Hc.type.small, color = c.ink2)
        }

        Title("Why agents stopped")
        if (!now.counted && !now.charted) T("No agent has left a note on stopping yet.", color = c.ink3, lines = 2)
        else {
            if (now.charted) Weeks(now)
            Counts("Reason", now.reasons) { T(it, Modifier.weight(1f), lines = 2) }
        }
        T("Agents who stopped with work in hand were asked why ${"%,d".format(now.asked.total)} times, ${"%,d".format(now.asked.week)} of them in the last 7 days. " +
            "${"%,d".format(now.unanswered.total)} did not answer, ${"%,d".format(now.unanswered.week)} of them in the last 7 days.", style = Hc.type.small, color = c.ink2, lines = 6)

        if (now.others.isNotEmpty()) {
            Title("In their own words")
            Counts("Something else", if (all) now.others else now.others.take(SHOWN)) { RefText(it, open, Modifier.weight(1f)) }
            if (!all && now.others.size > SHOWN) Button("Show all ${now.others.size}", Modifier.fillMaxWidth()) { all = true }
        }
    }
}

@Composable
private fun Title(text: String) = T(text.uppercase(), Modifier.padding(top = 8.dp).semantics { heading() }, Hc.type.heading, Hc.colors.ink3)

/** One thing that is stopped: for how long, then what is said of it. */
@Composable
private fun StoppedRow(since: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        T(since, Modifier.width(72.dp), Hc.type.tiny, Hc.colors.ink3, lines = 2)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

/** The colour a reason is drawn in, by where it stands among the reasons. */
@Composable
private fun reasonColour(at: Int): Color = Hc.colors.let { listOf(it.accent, it.waiting, it.working, it.failed, it.idle, it.ink3) }.let { it[at % it.size] }

/** How often each reason was given, week by week: a column a week, the latest last, each reason a band in it. */
@Composable
private fun Weeks(now: Stoppages) {
    val c = Hc.colors
    val weeks = now.weeks.takeLast(MOST_WEEKS)
    val most = weeks.maxOf { it.counts.values.sum() }.coerceAtLeast(1)
    // What each reason's colour stands for.
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        now.reasons.forEachIndexed { at, reason ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(10.dp).background(reasonColour(at)))
                T(reason.reason, style = Hc.type.tiny, color = c.ink2)
            }
        }
    }
    Row(Modifier.fillMaxWidth().height(CHART), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        for (week in weeks) {
            val said = "Week of ${week.label}: " + (now.reasons.mapNotNull { r -> week.counts[r.reason]?.let { "$it ${r.reason}" } }.joinToString(", ").ifEmpty { "nobody stopped" })
            Column(Modifier.weight(1f).height(CHART).semantics { contentDescription = said }, verticalArrangement = Arrangement.Bottom) {
                now.reasons.forEachIndexed { at, reason ->
                    val n = week.counts[reason.reason] ?: 0
                    if (n > 0) Box(Modifier.fillMaxWidth().height(CHART * n / most).background(reasonColour(at)))
                }
            }
        }
    }
    Line()
    Row(Modifier.fillMaxWidth()) {
        T(weeks.first().label, Modifier.weight(1f), Hc.type.tiny, c.ink3)
        if (weeks.size > 1) T(weeks.last().label, style = Hc.type.tiny, color = c.ink3)
    }
}

/** A table of reasons with how often each was given: in the last 7 days, and in all. */
@Composable
private fun Counts(first: String, rows: List<ReasonCount>, reason: @Composable androidx.compose.foundation.layout.RowScope.(String) -> Unit) {
    val c = Hc.colors
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            T(first, Modifier.weight(1f), Hc.type.tiny.copy(fontWeight = FontWeight.Bold), c.ink3)
            T("7 days", Modifier.width(56.dp), Hc.type.tiny.copy(fontWeight = FontWeight.Bold), c.ink3)
            T("In all", Modifier.width(56.dp), Hc.type.tiny.copy(fontWeight = FontWeight.Bold), c.ink3)
        }
        Line()
        for (row in rows) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            reason(row.reason)
            T("%,d".format(row.week), Modifier.width(56.dp), Hc.type.small)
            T("%,d".format(row.total), Modifier.width(56.dp), Hc.type.small)
        }
    }
}
