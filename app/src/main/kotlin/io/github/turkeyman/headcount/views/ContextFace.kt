package io.github.turkeyman.headcount.views

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.memoryForm
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AgentContext
import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.MemoryText
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Markdown
import io.github.turkeyman.headcount.ui.RefChip
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.CancellationException

/**
 * What shapes an agent: everything attached to it, then how it is prompted and what it can remember. A part of the
 * prompt and a memory each show one line; a tap unfolds the whole. A memory is read when first unfolded, once.
 */
@Composable
fun ContextFace(company: Company, now: Snapshot, person: Person, workspace: Workspace, open: (Address) -> Unit, modifier: Modifier) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    // Read again, and every memory with it, once a form has added, changed or deleted one.
    val context by remember(person.handle, workspace.changes) { company.context(person.handle) }.collectAsStateWithLifecycle(null as AgentContext?)
    var unfolded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val read = remember(person.handle, workspace.changes) { mutableStateMapOf<String, Result<MemoryText>>() }
    val fold: (String) -> Unit = { key -> unfolded = if (key in unfolded) unfolded - key else unfolded + key }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Title("ATTACHED", null)
        val reports = now.people.filter { it.reportsTo == person.handle }
        val runs = now.runsOn(person)
        Fact("Reports to", listOfNotNull(person.reportsTo).map { "@$it" to Address.chatWith(it) }, open)
        Fact("Tickets", person.tickets.map { it to Address.ticket(it) }, open)
        Fact("Pull requests", person.prs.map { now.pullCalled(it) to Address.pull(it) }, open)
        Fact("Sub-agents", reports.map { "@${it.handle}" to Address.chatWith(it.handle) }, open)
        if (runs != null) Row(Modifier.padding(horizontal = Dim.pad, vertical = 6.dp)) {
            T("Runs on", Modifier.width(LABEL), Hc.type.small, c.ink3)
            T(listOfNotNull(runs.name, runs.effortName, runs.account).joinToString(" · "), style = Hc.type.small, lines = 2)
        }
        Line()

        val held = context
        if (held == null) T("Loading…", Modifier.padding(Dim.pad), color = c.ink3)
        else {
            Title("HOW IT IS PROMPTED", if (held.prompt.size > 1) "in the order it reads them" else null)
            if (held.prompt.isEmpty()) T("Nothing to show.", Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), color = c.ink3)
            for (part in held.prompt) {
                val key = "prompt:" + part.title
                FoldLine(key in unfolded, { fold(key) }) {
                    T(part.title, Modifier.weight(1f, fill = false), Hc.type.small.copy(fontWeight = FontWeight.SemiBold))
                    T(part.note, Modifier.padding(start = 8.dp), Hc.type.tiny, c.ink3)
                }
                if (key in unfolded && part.text.isNotEmpty()) Markdown(part.text, open, Modifier.padding(start = Dim.pad + 20.dp, end = Dim.pad, bottom = 10.dp), style = Hc.type.small)
            }
            Line()

            Title("MEMORIES IT CAN READ", held.memories.size.toString())
            if (held.memories.isEmpty()) T("None.", Modifier.padding(horizontal = Dim.pad, vertical = 6.dp), color = c.ink3)
            // Each whose memories it reads, also one that has none yet, so that it can be given its first.
            for (owner in held.owners) {
                Row(Modifier.padding(start = Dim.pad, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(owner.label, Modifier.weight(1f), Hc.type.tiny.copy(fontWeight = FontWeight.Bold), c.ink3)
                    IconButton("plus", "Add a memory, ${owner.label}", c.ink3) { workspace.fill(scope, "A memory cannot be added now") { memoryForm(company, owner) } }
                }
                for (memory in held.memories.filter { it.from == owner.from }) {
                    val key = "memory:${owner.label}:${memory.key}"
                    FoldLine(key in unfolded, { fold(key) }) {
                        T(memory.key, Modifier.padding(end = 8.dp), Hc.type.mono.copy(fontWeight = FontWeight.Bold))
                        T(memory.summary, Modifier.weight(1f), Hc.type.small, c.ink2)
                    }
                    if (key in unfolded) Column(Modifier.padding(start = Dim.pad + 20.dp, end = Dim.pad, bottom = 10.dp)) {
                        Whole(company, memory, key, read, open)
                        Button("Change or delete…", Modifier.padding(top = 8.dp)) { workspace.fill(scope, "${memory.key} cannot be changed now") { memoryForm(company, owner, memory) } }
                    }
                }
            }
        }
    }
}

private val LABEL = 112.dp

@Composable
private fun Title(title: String, note: String?) {
    Row(Modifier.padding(start = Dim.pad, end = Dim.pad, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, style = Hc.type.heading, color = Hc.colors.ink3)
        if (note != null) T(" · $note", style = Hc.type.tiny, color = Hc.colors.ink3)
    }
}

/** One named fact about an agent whose values each open what they name; "None" where there are none. */
@Composable
private fun Fact(name: String, values: List<Pair<String, Address>>, open: (Address) -> Unit) {
    Row(Modifier.padding(horizontal = Dim.pad, vertical = 4.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, Modifier.width(LABEL), Hc.type.small, Hc.colors.ink3)
        if (values.isEmpty()) T("None", style = Hc.type.small, color = Hc.colors.ink3)
        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((text, address) in values) RefChip(text) { open(address) } }
    }
}

@Composable
private fun FoldLine(isOpen: Boolean, onFold: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).tap(label = if (isOpen) "Fold" else "Unfold", onTap = onFold).padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
        Icon("down", Hc.colors.ink3, Modifier.padding(end = 4.dp).rotate(if (isOpen) 0f else -90f), 16.dp)
        content()
    }
}

/** The whole of a memory, read when this is first shown and kept in [read] for as long as the view is open. */
@Composable
private fun ColumnScope.Whole(company: Company, memory: Memory, key: String, read: MutableMap<String, Result<MemoryText>>, open: (Address) -> Unit) {
    val c = Hc.colors
    val got by produceState(read[key], key) {
        if (value == null) value = (try { Result.success(company.memory(memory)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }).also { if (it.isSuccess) read[key] = it }
    }
    val result = got
    if (result == null) T("Loading…", style = Hc.type.small, color = c.ink3)
    else result.fold({ whole ->
        Markdown(whole.text, open, style = Hc.type.small)
        if (whole.updated.isNotEmpty()) T("Updated ${whole.updated}" + if (whole.by.isNotEmpty()) " by @${whole.by}" else "", Modifier.padding(top = 4.dp), Hc.type.tiny, c.ink3)
    }, { T("Could not read it: " + (it.message ?: "no answer"), style = Hc.type.small, color = c.failed, lines = 3) })
}
