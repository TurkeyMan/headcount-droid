package io.github.turkeyman.headcount.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.Step
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Markdown
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.flow.Flow

private fun oneLine(text: String): String = text.trim().lineSequence().firstOrNull().orEmpty().let { if (it.length > 140) it.take(140) + "…" else it }
/** The name that leads a line of what a tool was given, as in "command: ls". The folded line shows only the value. */
private val NAMED = Regex("^\\w+: ")
private fun clipped(text: String, most: Int = 6000): String = if (text.length > most) text.take(most) + "\n… ${text.length - most} more characters" else text

/**
 * An agent's session as it ran: what it was told, what it said, and the steps between, folded so the words lead.
 * A stretch of steps is one line naming the tools called; unfolded it lists them, and each unfolds to what it was
 * given and what came back. What was unfolded stays unfolded as the session grows.
 */
@Composable
fun SessionFace(source: Flow<SessionRecord?>, open: (Address) -> Unit, modifier: Modifier) {
    val c = Hc.colors
    val loaded by remember(source) { source.collectAsLoaded() }.collectAsStateWithLifecycle(null)
    var unfolded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val fold: (String) -> Unit = { key -> unfolded = if (key in unfolded) unfolded - key else unfolded + key }
    val list = rememberLazyListState()
    val session = loaded?.value
    // The newest is kept in view while the reader is at the end; one who has scrolled back is left where they are.
    LaunchedEffect(session?.parts?.size) { if (session != null && session.parts.isNotEmpty() && !list.canScrollForward) list.scrollToItem(session.parts.size) }
    LaunchedEffect(session?.id) { if (session != null && session.parts.isNotEmpty()) list.scrollToItem(session.parts.size) }
    LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(vertical = 8.dp)) {
        if (loaded == null) item { T("Loading…", Modifier.padding(Dim.pad), color = c.ink3) }
        else if (session == null) item { T("This agent has not run a session yet.", Modifier.padding(Dim.pad), color = c.ink3, lines = 2) }
        else {
            item {
                Row(Modifier.padding(horizontal = Dim.pad, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    T(session.id, style = Hc.type.strong)
                    if (session.total > session.shown) T("The last ${session.shown} of ${session.total} entries.", style = Hc.type.small, color = c.ink3)
                }
            }
            if (session.parts.isEmpty()) item { T("Nothing is recorded for this session yet.", Modifier.padding(Dim.pad), color = c.ink3, lines = 2) }
            items(session.parts, key = { it.n }) { part ->
                when (part) {
                    is SessionPart.Said -> Markdown(part.text, open, Modifier.padding(horizontal = Dim.pad, vertical = 6.dp))
                    is SessionPart.Told -> Column(Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 6.dp).background(c.panel, Shape).padding(10.dp)) {
                        T("TOLD", style = Hc.type.heading, color = c.accent)
                        val key = "told:${part.n}"
                        if (part.text.length <= 500) T(part.text, Modifier.padding(top = 2.dp), Hc.type.small, lines = Int.MAX_VALUE)
                        else {
                            Folded(key in unfolded, { fold(key) }) { T(oneLine(part.text), Modifier.weight(1f), Hc.type.small, c.ink2) }
                            if (key in unfolded) T(clipped(part.text), style = Hc.type.small, lines = Int.MAX_VALUE)
                        }
                    }
                    is SessionPart.Steps -> Column(Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 2.dp)) {
                        val key = "steps:${part.n}"
                        Folded(key in unfolded, { fold(key) }) {
                            T("${part.steps.size} ${if (part.steps.size == 1) "step" else "steps"}", Modifier.padding(end = 8.dp), Hc.type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), c.ink2)
                            T(part.names, Modifier.weight(1f), Hc.type.small, c.ink3)
                        }
                        if (key in unfolded) for (step in part.steps) StepRow(step, "step:${step.n}" in unfolded) { fold("step:${step.n}") }
                    }
                }
            }
        }
    }
}

/** The line of something folded: a mark that turns when it is unfolded, then what it is. The whole line is the button. */
@Composable
private fun Folded(isOpen: Boolean, onFold: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).tap(label = if (isOpen) "Fold" else "Unfold", onTap = onFold), verticalAlignment = Alignment.CenterVertically) {
        Icon("down", Hc.colors.ink3, Modifier.padding(end = 4.dp).rotate(if (isOpen) 0f else -90f), 16.dp)
        content()
    }
}

@Composable
private fun StepRow(step: Step, isOpen: Boolean, onFold: () -> Unit) {
    val c = Hc.colors
    Column(Modifier.fillMaxWidth().padding(start = 12.dp)) {
        Folded(isOpen, onFold) {
            T(step.name, Modifier.padding(end = 8.dp), Hc.type.mono.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            T(oneLine(step.input).replace(NAMED, ""), Modifier.weight(1f), Hc.type.mono, c.ink3)
        }
        if (isOpen) {
            if (step.input.isNotEmpty()) T(clipped(step.input), Modifier.fillMaxWidth().padding(bottom = 4.dp).background(c.panel, Shape).padding(8.dp), Hc.type.mono, c.ink, lines = Int.MAX_VALUE)
            val output = step.output
            if (output == null) T("No result yet.", Modifier.padding(bottom = 6.dp), Hc.type.small, c.ink3)
            else T(clipped(output), Modifier.fillMaxWidth().padding(bottom = 6.dp).background(c.raised, Shape).padding(8.dp), Hc.type.mono, c.ink2, lines = Int.MAX_VALUE)
        }
    }
}

/** What a flow last gave, wrapped so that a null it gave differs from nothing given yet. */
private class Loaded<T>(val value: T)
private fun <T> Flow<T>.collectAsLoaded(): Flow<Loaded<T>> = kotlinx.coroutines.flow.flow { collect { emit(Loaded(it)) } }
