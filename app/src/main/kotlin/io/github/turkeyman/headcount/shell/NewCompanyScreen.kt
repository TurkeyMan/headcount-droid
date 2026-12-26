// The form that adds a company to the server, over the whole screen.
package io.github.turkeyman.headcount.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.serve.NewCompany
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.T
import kotlinx.coroutines.launch

/**
 * Asks for the new company's name and what the person is to be called in it. [onMade] is given the company to open,
 * made here or found after a lost answer; [onClose] gives the form up.
 */
@Composable
fun NewCompanyScreen(form: NewCompany, onMade: (NewCompany.Made) -> Unit, onClose: () -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val state by form.state.collectAsState()
    val values = remember(form) { mutableStateMapOf("name" to "", "handle" to form.handle) }
    val inputs = remember(form) { listOf(
        Input.Text("name", "Name", max = NewCompany.NAME_MOST),
        Input.Text("handle", "Your handle", "What its agents call you, as @${form.handle} here.", form.handle, max = NewCompany.HANDLE_MOST)) }
    val leave = { if (!state.busy) onClose() }
    BackHandler(onBack = leave)

    // A tap beside what can be tapped stays here, and does not reach what the form lies over.
    Column(Modifier.fillMaxSize().background(c.surface).pointerInput(Unit) { detectTapGestures { } }) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("close", "Cancel", onTap = leave)
            T(NewCompany.TITLE, Modifier.weight(1f).semantics { heading() }, Hc.type.strong)
        }
        Line(strong = true)
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T(NewCompany.ABOUT, style = Hc.type.small, color = c.ink2, lines = 4)
            FormInputs(inputs, values)
            state.refused?.let { Callout(Tone.Failed) { T(it, lines = 8) } }
            state.lost?.let { said ->
                // What was found meanwhile is opened in place of asking again; asking again is only done by its own button.
                // Neither while it is being asked again: leaving then would lose what comes of that asking.
                Callout(Tone.Waiting) {
                    T(said, lines = 6)
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((label, found) in state.found) Button(label, Modifier.fillMaxWidth(), primary = true, enabled = !state.busy) { form.choose(found)?.let(onMade) }
                        Button("${NewCompany.GO} again", Modifier.fillMaxWidth(), enabled = !state.busy) { scope.launch { form.again()?.let(onMade) } }
                    }
                }
            }
            Button(if (state.busy) "Working…" else NewCompany.GO, Modifier.fillMaxWidth(), primary = state.lost == null, enabled = !state.busy && state.lost == null) {
                val name = values["name"].orEmpty()
                val handle = values["handle"].orEmpty()
                scope.launch { form.add(name, handle)?.let(onMade) }
            }
        }
    }
}
