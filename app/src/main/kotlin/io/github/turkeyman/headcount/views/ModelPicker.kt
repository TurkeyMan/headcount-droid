package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.model.Change
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.model.effortNote
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Choice
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Segments
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val HOW = listOf(
    Triple("swap", "Direct swap", "Keeps this session. Its history is carried into the new model."),
    Triple("handover", "Hand over", "The agent writes a brief, then a fresh session starts from it."),
)

/**
 * Choosing what an agent runs on: the account, the model and the effort. Accounts fold, so many fit; each says how
 * much of its limits is used. Models that are not the usual choice are behind a button. The default effort of a
 * model is not a choice of its own: it is a mark on the level that happens to be the default, and choosing the
 * chosen level again leaves the effort to the model. Nothing changes until Apply, and the sheet stays open and
 * says why when a change is refused.
 */
@Composable
fun ColumnScope.ModelPicker(company: Company, person: Person, onDone: () -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    var round by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf<Running?>(null) }
    var refused by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf<String?>(null) }
    var effort by remember { mutableStateOf<String?>(null) }
    var how by remember { mutableStateOf("swap") }
    var unfolded by remember { mutableStateOf<String?>(null) }
    var showingRest by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(person.handle, round) {
        try { company.running(person.handle).let { running = it; account = it.account; model = it.model; effort = it.effort; unfolded = it.account } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { refused = "Could not read what can be chosen: " + (e.message ?: "no answer") }
    }
    val during: (suspend () -> Unit) -> Unit = { act ->
        busy = true; refused = null
        scope.launch {
            try { act() } catch (e: CancellationException) { throw e } catch (e: Exception) { refused = e.message ?: "The change was not made." } finally { busy = false }
        }
    }
    val now = running
    val option = now?.option(account, model)
    val change = now?.change(account, model, effort) ?: Change(Change.Kind.None)

    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        if (now == null && refused == null) T("Loading…", Modifier.padding(Dim.pad), color = c.ink3)
        now?.queued?.let { queued ->
            Box(Modifier.padding(Dim.pad, 10.dp, Dim.pad, 2.dp)) {
                Callout(Tone.Waiting) {
                    T(queued, lines = 4)
                    Button("Cancel it", Modifier.padding(top = 8.dp), enabled = !busy) { during { company.cancelQueued(person.handle); round++ } }
                }
            }
        }
        for (one in now?.accounts.orEmpty()) {
            val isOpen = unfolded == one.name
            Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = (if (isOpen) "Fold " else "Unfold ") + one.name) { unfolded = if (isOpen) null else one.name }.padding(horizontal = Dim.pad),
                verticalAlignment = Alignment.CenterVertically) {
                Icon("down", c.ink3, Modifier.rotate(if (isOpen) 0f else -90f), 16.dp)
                T(one.name, Modifier.padding(start = 6.dp), Hc.type.strong)
                T(one.maker, Modifier.weight(1f).padding(start = 8.dp), Hc.type.tiny, c.ink3)
                one.fullest?.let { T(if (it >= 100) "limit reached" else "$it% used", style = Hc.type.small, color = if (it >= 90) c.failed else if (it >= 70) c.waiting else c.ink3) }
            }
            if (isOpen) {
                val rest = one.models.filter { it.rest }
                val withRest = one.name in showingRest || rest.size == one.models.size || rest.any { account == one.name && model == it.id }
                for (m in one.models) if (withRest || !m.rest) {
                    val chosen = account == one.name && model == m.id
                    Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).background(if (chosen) c.selected else Color.Transparent).tap(label = "Choose ${m.title}") {
                        account = one.name; model = m.id
                        if (effort != null && effort !in m.efforts) effort = null   // an effort the model does not offer falls back to its default
                    }.padding(start = Dim.pad + 22.dp, end = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                        T(m.title, Modifier.weight(1f), if (chosen) Hc.type.strong else Hc.type.body, if (chosen) c.selectedInk else c.ink)
                        val note = if (one.name == now?.account && m.id == now.model) "now" else m.note
                        if (note.isNotEmpty()) T(note, Modifier.padding(start = 8.dp), Hc.type.tiny, if (chosen) c.selectedInk else c.ink3)
                    }
                }
                if (rest.isNotEmpty() && !withRest) T("More models (${rest.size})", Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap { showingRest = showingRest + one.name }
                    .padding(start = Dim.pad + 22.dp, top = 12.dp), Hc.type.small.copy(fontWeight = FontWeight.SemiBold), c.accent)
            }
            Line()
        }
    }
    if (option != null && option.efforts.isNotEmpty()) {
        T("EFFORT", Modifier.padding(start = Dim.pad, top = 10.dp), Hc.type.heading, c.ink3)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Dim.pad, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (level in option.efforts) {
                val on = level == (effort ?: option.usual)
                Column(Modifier.heightIn(min = Dim.touch).background(if (on) c.selected else c.raised, Shape).border(Dim.line, if (on) c.selected else if (level == option.usual) c.lineStrong else c.line, Shape)
                    .tap(label = "Effort $level") { effort = if (level == effort) null else level }.padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    T(level, style = Hc.type.small.copy(fontWeight = FontWeight.SemiBold), color = if (on) c.selectedInk else c.ink)
                    if (level == option.usual) T("default", style = Hc.type.tiny, color = if (on) c.selectedInk else c.ink3)
                }
            }
        }
        T(effortNote(option, effort), Modifier.padding(horizontal = Dim.pad), Hc.type.small, c.ink2, lines = 2)
    }
    if (change.kind == Change.Kind.Kept) T(change.says, Modifier.padding(Dim.pad, 8.dp, Dim.pad, 0.dp), Hc.type.small, c.ink2, lines = 3)
    if (change.kind == Change.Kind.Choose) {
        Segments(HOW.map { Choice(it.first, it.second) }, how) { how = it }
        T(HOW.first { it.first == how }.third, Modifier.padding(horizontal = Dim.pad), Hc.type.small, c.ink2, lines = 3)
    }
    refused?.let { Box(Modifier.padding(Dim.pad, 8.dp, Dim.pad, 0.dp)) { Callout(Tone.Failed) { T(it, lines = 5) } } }
    Box(Modifier.padding(Dim.pad)) {
        Button(if (busy) "Asking…" else "Apply", Modifier.fillMaxWidth(), primary = true, enabled = change.kind != Change.Kind.None && !busy) {
            val from = now ?: return@Button
            val (toAccount, toModel) = (account ?: return@Button) to (model ?: return@Button)
            during { company.runOn(person.handle, from, toAccount, toModel, effort, handover = how == "handover"); onDone() }
        }
    }
}
