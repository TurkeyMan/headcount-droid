// What work has cost, and how full the limits of the model accounts were each time they reset. Both are a chart of
// columns over time with the numbers under it. A column is touched to read it, as nothing hovers on a phone.
package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.Reread
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Band
import io.github.turkeyman.headcount.core.model.Bar
import io.github.turkeyman.headcount.core.model.Cost
import io.github.turkeyman.headcount.core.model.Fullness
import io.github.turkeyman.headcount.core.model.limitsShown
import io.github.turkeyman.headcount.core.model.partTold
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap

private val SPANS = listOf("1h" to "Hour", "24h" to "Day", "7d" to "Week", "30d" to "30 days", "all" to "All")
private val CHART = 140.dp
// How far back was last looked, at what, and at which account: the next view opened starts the same.
private var lastSpan = "7d"
private var lastShows = "Cost"
private var lastAccount: String? = null

/** What was read last, what it was asked of, and why the latest reading failed. */
private class Read<T>(val value: T?, val of: Any?, val failed: String?)

/**
 * Reads [read] now and every [every] ms, and again at once whenever [of] changes. What was read before stays until the
 * new has come, and [Read.of] says which it is.
 */
@Composable
private fun <T : Any> reading(company: Company, of: Any?, every: Long, read: suspend () -> T): Read<T> {
    val asked = rememberUpdatedState(of to read)
    val reading = remember(company) { Reread { asked.value.let { (of, read) -> of to read() } } }
    LaunchedEffect(reading, of) { reading.keep(every) }
    val now by reading.state.collectAsStateWithLifecycle()
    return Read(now.value?.second, now.value?.first, now.failed)
}

@Composable
private fun Title(text: String) = T(text.uppercase(), Modifier.padding(top = 8.dp).semantics { heading() }, Hc.type.heading, Hc.colors.ink3)

/** The colour a band is drawn in, by where it stands among the bands. */
@Composable
private fun bandColour(at: Int): Color = Hc.colors.let { listOf(it.accent, it.working, it.waiting, it.idle, it.failed, it.ink3) }.let { it[at % it.size] }

/**
 * Columns over time, the oldest first, each band a part of its column. [top] is what the tallest stands for; left out,
 * it is the tallest there is. Touching a column says what is in it under the chart.
 */
@Composable
private fun Columns(bands: List<Band>, bars: List<Bar>, top: Double? = null) {
    val c = Hc.colors
    val most = (top ?: bars.maxOfOrNull { it.height } ?: 0.0).takeIf { it > 0 } ?: 1.0
    var chosen by remember(bars.size, bars.firstOrNull()?.label) { mutableStateOf<Int?>(null) }
    fun said(bar: Bar) = bands.mapNotNull { band -> bar.says[band.key]?.let { if (bands.size > 1) "${band.label} $it" else it } }.joinToString(", ").ifEmpty { "nothing" }
    Row(Modifier.fillMaxWidth().height(CHART), horizontalArrangement = Arrangement.spacedBy(if (bars.size > 40) 1.dp else 3.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { at, bar ->
            Column(Modifier.weight(1f).height(CHART).background(if (chosen == at) c.pressed else Color.Transparent).tap(label = "Read") { chosen = if (chosen == at) null else at }
                .semantics { contentDescription = "${bar.label}: ${said(bar)}" }, verticalArrangement = Arrangement.Bottom) {
                bands.forEachIndexed { n, band ->
                    val v = bar.values[band.key] ?: 0.0
                    if (v > 0) Box(Modifier.fillMaxWidth().height(CHART * (v / most).coerceAtMost(1.0).toFloat()).background(bandColour(n)))
                }
            }
        }
    }
    Line()
    Row(Modifier.fillMaxWidth()) {
        T(bars.first().short, Modifier.weight(1f), Hc.type.tiny, c.ink3)
        if (bars.size > 1) T(bars.last().short, style = Hc.type.tiny, color = c.ink3)
    }
    val shown = chosen?.let(bars::getOrNull)
    if (shown == null) T("Touch a column to read it.", style = Hc.type.tiny, color = c.ink3)
    else Callout(Tone.None) {
        T(shown.label, style = Hc.type.strong, lines = 2)
        T(said(shown), style = Hc.type.small, lines = 4)
        shown.note?.let { T(it, style = Hc.type.tiny, color = c.ink3, lines = 2) }
    }
}

/** Something more that is put away until it is asked for. */
@Composable
private fun Fold(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (open) "Put away" else "Show") { open = !open }, verticalAlignment = Alignment.CenterVertically) {
        T((if (open) "▾ " else "▸ ") + title, style = Hc.type.small.copy(fontWeight = FontWeight.SemiBold), color = Hc.colors.ink2)
    }
    if (open) content()
}

/** A table whose first column takes the room that is left; it is moved sideways where it is wider than the phone. */
@Composable
private fun Table(heads: List<String>, rows: List<List<String>>, onRow: ((Int) -> Unit)? = null, tappable: (Int) -> Boolean = { false }) {
    val c = Hc.colors
    val bold = Hc.type.tiny.copy(fontWeight = FontWeight.Bold)
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        @Composable fun cells(row: List<String>, head: Boolean, link: Boolean) = row.forEachIndexed { at, cell ->
            T(cell, Modifier.width(if (at == 0) 170.dp else 92.dp).padding(end = 8.dp), if (head) bold else Hc.type.small, if (head) c.ink3 else if (link && at == 0) c.accent else c.ink, lines = 3)
        }
        Row(Modifier.padding(vertical = 4.dp)) { cells(heads, true, false) }
        Line()
        rows.forEachIndexed { at, row ->
            val link = onRow != null && tappable(at)
            Row((if (link) Modifier.tap(label = "Open its cost") { onRow!!(at) } else Modifier).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { cells(row, false, link) }
        }
    }
}

@Composable
fun CostView(company: Company, of: String, open: (Address) -> Unit) {
    val c = Hc.colors
    var span by rememberSaveable { mutableStateOf(lastSpan) }
    var shows by rememberSaveable { mutableStateOf(lastShows) }
    val read = reading(company, of to span, 30_000) { company.cost(of, span) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        Segments(SPANS.map { Choice(it.first, it.second) }, span) { span = it; lastSpan = it }
        Segments(listOf(Choice("Cost", "Cost"), Choice("Tokens", "Tokens")), shows) { shows = it; lastShows = it }
        Line()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val now = read.value
            if (now == null) { T(read.failed?.let { "This could not be read: $it" } ?: "Reading…", color = if (read.failed == null) c.ink3 else c.failed, lines = 4); return@Column }
            read.failed?.let { Callout(Tone.Failed) { T("Not up to date: $it", lines = 4) } }
            // While another stretch of time is read, what was shown stays, faded, so the page does not jump.
            val late = read.of != (of to span)
            Column(Modifier.alpha(if (late) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { CostBody(now, of, shows == "Cost", if (late) SPANS.first { it.first == (read.of as Pair<*, *>).second }.first else span, open) }
        }
    }
}

@Composable
private fun CostBody(now: Cost, of: String, money: Boolean, span: String, open: (Address) -> Unit) {
    val c = Hc.colors
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        T("%,d ".format(now.turns) + if (now.turns == 1) "turn" else "turns", style = Hc.type.small, color = c.ink2)
        now.opens?.let { (to, says) -> T(says, Modifier.tap { open(to) }, Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent) }
        if (of != "all") T("The whole company", Modifier.tap { open(Address.cost()) }, Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent)
    }
    if (now.turns == 0) { T(if (span == "all") "No turn has ended yet." else "No turn ended in this time.", color = c.ink3); return }
    val shown = if (money) now.money else now.tokens
    T(shown.whole, style = Hc.type.title)
    T(shown.about, style = Hc.type.small, color = c.ink2, lines = 4)
    shown.bands.forEachIndexed { at, band ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).background(bandColour(at)))
            Column(Modifier.weight(1f)) {
                T(band.label, style = Hc.type.small, color = c.ink2)
                band.note?.let { T(it, style = Hc.type.tiny, color = c.ink3, lines = 3) }
            }
            band.whole?.let { T(it, style = Hc.type.strong) }
        }
    }
    shown.untold?.let { T(it, style = Hc.type.small, color = c.ink2, lines = 4) }
    if (shown.bands.isNotEmpty() && shown.bars.isNotEmpty()) {
        Columns(shown.bands, shown.bars)
        Fold("The numbers") { Table(listOf("When") + shown.bands.map { it.label }, shown.bars.reversed().map { bar -> listOf(bar.label) + shown.bands.map { bar.says[it.key] ?: "" } }) }
    }
    for (table in now.tables) {
        Title(table.title)
        Table(listOf(table.each, "Cost", "Tokens", "Turns"), table.rows.map { listOf(it.name, it.money + (it.more?.let { more -> "\n$more" } ?: ""), it.tokens, "%,d".format(it.turns)) },
            onRow = { at -> table.rows[at].cost?.let(open) }, tappable = { at -> table.rows[at].cost != null })
        table.cut?.let { T(it, style = Hc.type.tiny, color = c.ink3) }
    }
    Fold("How this is worked out") { for (note in now.notes) T(note, style = Hc.type.small, color = c.ink2, lines = 8) }
}

@Composable
fun LimitsView(company: Company, now: Snapshot) {
    val c = Hc.colors
    val past = reading(company, "gone", 60_000) { company.goneAccounts() }
    val gone = past.value.orEmpty()
    // An account that was deleted is known by its name alone, and another may have that name by now.
    val offered = now.accounts.map { it.name to it.name } + gone.map { "gone:" + it.name to it.name + " (deleted)" }
    var chosen by rememberSaveable { mutableStateOf(lastAccount) }
    val of = chosen?.takeIf { id -> offered.any { it.first == id } } ?: offered.firstOrNull()?.first
    val read = reading(company, of, 60_000) { if (of == null || of.startsWith("gone:")) Fullness("", false, null, emptyList()) else company.fullness(of) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        if (offered.size > 1) { Segments(offered.map { Choice(it.first, it.second) }, of.orEmpty()) { chosen = it; lastAccount = it }; Line() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("How much of each limit was used by the time it reset", style = Hc.type.small, color = c.ink2, lines = 2)
            if (of == null) { T("There is no model account yet. They are added in the settings.", color = c.ink3, lines = 3); return@Column }
            val (shown, failed) = limitsShown(of, past.value, past.failed, read.value, read.of as? String, read.failed)
            if (shown == null) { T(failed?.let { "This could not be read: $it" } ?: "Reading…", color = if (failed == null) c.ink3 else c.failed, lines = 4); return@Column }
            failed?.let { Callout(Tone.Failed) { T("Not up to date: $it", lines = 4) } }
            shown.plan?.let { T(it, style = Hc.type.small, color = c.ink2, lines = 3) }
            if (shown.limits.isEmpty()) T("Nothing is known of its limits yet.", color = c.ink3)
            val used = listOf(Band("used", "Used"))
            for (one in shown.limits) {
                Title(one.label)
                // Where the bar of this limit shows the part one model used, it is said here in words.
                val part = one.now?.let { now.accounts.firstOrNull { it.name == of }?.windows?.firstOrNull { it.label == one.label }?.partTold }
                T(listOfNotNull(one.now?.let { "$it." }, part, one.usual ?: "It has not been seen to reset yet.").joinToString(" "), style = Hc.type.small, color = c.ink2, lines = 5)
                if (one.bars.isNotEmpty()) {
                    Columns(used, one.bars, top = 100.0)
                    Fold("The numbers of ${one.label}") {
                        if (one.months.size > 1) Table(listOf("Month", "Used on average", "Times"), one.months)
                        Table(listOf("Reset", "Used by then", "Turns", "Cost", "Tokens"), one.rows)
                        one.more?.let { T(it, style = Hc.type.tiny, color = c.ink3) }
                    }
                }
            }
            if (shown.limits.any { it.bars.isNotEmpty() }) T("Each column is how full the limit was at the last look before it reset; what was used after that look is not in it. ≈ is before money that is estimated and not told. The limits of an account cover the same turns.",
                style = Hc.type.tiny, color = c.ink3, lines = 6)
        }
    }
}
