// The form that adds an agent with a job of its own, over the whole screen.
package io.github.turkeyman.headcount.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.HireForm
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Field
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.launch

/** What the workspace says to a reader whose company has no agent yet. */
const val FIRST_AGENT = "Add your first agent"
const val FIRST_AGENT_ABOUT = "Agents do the work here. You talk to one in a chat, and it works on the computer the server runs on."

/**
 * Asks what to call the agent, what it does and what it runs on. [onAdded] is given its handle once it is there;
 * [onClose] gives the form up.
 */
@Composable
fun HireScreen(form: HireForm, onAdded: (String) -> Unit, onClose: () -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val state by form.state.collectAsState()
    // Leaving while it is being added would lose what comes of that asking.
    val leave = { if (!state.busy) onClose() }
    BackHandler(onBack = leave)
    // What it can run on is read as the form opens; one that was never read is read then.
    LaunchedEffect(form) { for (one in form.begin()) launch { form.check(one) } }

    // A tap beside what can be tapped stays here, and does not reach what the form lies over.
    Column(Modifier.fillMaxSize().background(c.surface).pointerInput(Unit) { detectTapGestures { } }) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("close", "Cancel", onTap = leave)
            T(if (form.first) FIRST_AGENT else "Add an agent", Modifier.weight(1f).semantics { heading() }, Hc.type.strong)
        }
        Line(strong = true)
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (form.first) T(FIRST_AGENT_ABOUT, style = Hc.type.small, color = c.ink2, lines = 4)
            Field(state.name, { form.name(it.take(80)) }, "Name", hint = "e.g. Ada")
            Field(state.job, { form.job(it.take(200)) }, "Job", hint = "e.g. Assistant")
            // The jobs there are, to join one without typing its name.
            if (state.jobs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (title in state.jobs) Box(Modifier.height(36.dp).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap(label = "Join $title", enabled = !state.busy) { form.job(title) }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center) { T(title, style = Hc.type.small) }
            }
            // A job there is already has its own choice of what it runs on.
            if (state.joins == null && state.offered.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("RUNS ON", style = Hc.type.heading, color = c.ink3)
                for (one in state.offered) {
                    val on = one.key == state.chosen
                    val reading = one.key in state.checking
                    Column(Modifier.fillMaxWidth().heightIn(min = Dim.touch).background(if (on) c.accentSoft else c.raised, Shape).border(Dim.line, if (on) c.accent else c.lineStrong, Shape)
                        .tap(enabled = !state.busy) { if (form.choose(one)) scope.launch { form.check(one) } }.semantics { selected = on }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        T(one.title, style = Hc.type.strong)
                        T(if (reading) "Checking…" else one.says, style = Hc.type.small, color = if (one.ready == false && !reading) c.failed else c.ink2, lines = 3)
                    }
                    if (on) state.help?.let { help ->
                        T(help, style = Hc.type.small, color = c.ink2, lines = 6)
                        Button("Check again", Modifier.fillMaxWidth(), enabled = !state.busy) { scope.launch { form.check(one) } }
                    }
                }
            }
            if (state.said.isNotEmpty()) T(state.said, style = Hc.type.small, color = c.ink2, lines = 6)
            state.refused?.let { Callout(Tone.Failed) { T(it, lines = 8) } }
            state.lost?.let { Callout(Tone.Waiting) { T(it, lines = 8) } }
            Button(state.go, Modifier.fillMaxWidth(), primary = true, enabled = state.may) { scope.launch { form.add()?.let(onAdded) } }
        }
    }
}
