// A form over the whole screen: a title, what to fill in, and the one thing it does. What was typed outlives a
// refusal and is not lost to a stray Back: leaving it unsaved is asked about first.
package io.github.turkeyman.headcount.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.model.Tone
import androidx.compose.runtime.collectAsState
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Filling
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.T
import kotlinx.coroutines.launch

/**
 * Shows [form] until it has done what it does or is given up. [onDone] is told whether anything was done.
 *
 * Where the company's answer was lost, the change may have been made: that is said, and from then on only a button
 * that says so does it again.
 */
@Composable
fun FormScreen(form: Field.Form, onDone: (Boolean) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val values = remember(form) { startOf(form) }
    val filling = remember(form) { Filling(form) }
    val state by filling.state.collectAsState()
    val busy = state.busy
    val unknown = state.unknown
    var leaving by remember(form) { mutableStateOf(false) }
    var removing by remember(form) { mutableStateOf(false) }

    // Asking whether to leave, or whether to remove, ends when something is sent: neither question is left standing to be answered twice.
    fun act(what: suspend Filling.() -> Boolean) {
        leaving = false; removing = false
        scope.launch { if (filling.what()) onDone(true) }
    }
    val leave = { if (!busy) { if (form.changed(values).isEmpty()) onDone(false) else leaving = true } }
    BackHandler(onBack = leave)

    // A tap beside what can be tapped stays here, and does not reach what the form lies over.
    Column(Modifier.fillMaxSize().background(c.surface).pointerInput(Unit) { detectTapGestures { } }) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("close", "Cancel", onTap = leave)
            T(form.label, Modifier.weight(1f).semantics { heading() }, Hc.type.strong)
        }
        Line(strong = true)
        // Asked under the bar, where the way out is, so it is in sight however far the form was scrolled.
        if (leaving) Callout(Tone.Waiting) {
            T("What you wrote here is not saved.", lines = 2)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button("Keep writing", Modifier.weight(1f)) { leaving = false }
                Button("Discard it", Modifier.weight(1f)) { onDone(false) }
            }
        }
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (form.about.isNotEmpty()) T(form.about, style = Hc.type.small, color = c.ink2, lines = 4)
            FormBody(form, values)
            state.refused?.let { Callout(Tone.Failed) { T(it, lines = 8) } }
            unknown?.let { name ->
                Callout(Tone.Waiting) {
                    T("The answer was lost, so this may have been done. Look before you do it again.", lines = 4)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button("Close", Modifier.weight(1f)) { onDone(true) }
                        Button("$name again", Modifier.weight(1f)) { act { again() } }
                    }
                }
            }

            val other = form.other
            if (removing && other != null) {
                T(other.confirm ?: "${other.label}?", lines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Cancel", Modifier.weight(1f), enabled = !busy) { removing = false }
                    Button(if (busy) "Working…" else other.label, Modifier.weight(1f), primary = true, enabled = !busy && unknown == null) { act { other() } }
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (other != null) Button(other.label, Modifier.weight(1f), enabled = !busy && unknown == null) { removing = true }
                Button(if (busy) "Working…" else form.submit, Modifier.weight(1f), primary = true, enabled = !busy && unknown == null) { val written = values.toMap(); act { save(written) } }
            }
        }
    }
}
