// An agent's standing in the company: retiring it, bringing it back, deleting it with its records. Each asks first
// and says what it does, with the way out first; where the company refuses, why is shown in place.
package io.github.turkeyman.headcount.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.pauseWays
import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class Act(val id: String, val title: String, val asks: String, val does: String, val run: suspend () -> List<String>)

/**
 * What can be done about [person]'s standing, for the inside of a sheet. [onDone] is called when the sheet should be
 * put away; `gone` is true where the agent was deleted and its view has nothing left to show.
 */
@Composable
fun Standing(company: Company, person: Person, onHandOver: (() -> Unit)? = null, onCost: (() -> Unit)? = null, onDone: (gone: Boolean) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val retired = person.state == AgentState.Retired
    var asking by remember { mutableStateOf<Act?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    // What a deletion could not remove or find, to be dealt with by hand.
    var left by remember { mutableStateOf<List<String>?>(null) }

    val acts = listOfNotNull(
        Act("retire", "Retire", "Retire ${person.name}?", "It stops for good and leaves the team. Its records are kept, and it can be brought back. The company refuses while it has work in hand.") { company.retire(person.handle); emptyList() }.takeIf { !retired },
        Act("restore", "Bring back", "Bring ${person.name} back?", "It returns to its pool as it was. No turn is started.") { company.restore(person.handle); emptyList() }.takeIf { retired },
        Act("delete", "Delete with its records", "Delete ${person.name} and its records?", (if (retired) "" else "It is retired first. ") + "Its sessions, memories and files are removed. This cannot be undone.") { company.remove(person.handle) },
    )

    Column(Modifier.verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val leftover = left
        val ask = asking
        when {
            leftover != null -> {
                T("${person.name} is deleted.", style = Hc.type.strong)
                T("These could not be removed or found, and are left for you to deal with:", style = Hc.type.small, color = c.ink2, lines = 3)
                for (one in leftover) T(one, style = Hc.type.mono, lines = 4)
                Button("Done", Modifier.fillMaxWidth()) { onDone(true) }
            }
            ask != null -> {
                T(ask.asks, style = Hc.type.strong, lines = 2)
                T(ask.does, color = c.ink2, lines = 6)
                refused?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Cancel", Modifier.weight(1f), enabled = !busy) { asking = null; refused = null }
                    Button(if (busy) "Working…" else ask.title, Modifier.weight(1f), primary = true, enabled = !busy) {
                        busy = true; refused = null
                        scope.launch {
                            try {
                                val remains = ask.run()
                                if (remains.isNotEmpty()) left = remains else onDone(ask.id == "delete")
                            } catch (e: CancellationException) { throw e } catch (e: Exception) { refused = e.message ?: "The company did not answer." }
                            busy = false
                        }
                    }
                }
            }
            else -> {
                T(if (retired) "${person.name} has retired. ${person.doing.orEmpty()}" else "${person.name} is on the team.", style = Hc.type.small, color = c.ink2, lines = 2)
                refused?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
                // Pausing is undone as easily as it is done, so it is not asked about first.
                for (way in pauseWays(company, person)) Button(if (busy) "Working…" else way.label, Modifier.fillMaxWidth(), enabled = !busy) {
                    busy = true; refused = null
                    scope.launch {
                        refused = way.attempt(); if (refused == null) onDone(false)
                        busy = false
                    }
                }
                if (onHandOver != null) Button("Hand over their work…", Modifier.fillMaxWidth(), enabled = !busy, onTap = onHandOver)
                if (onCost != null) Button("What their work has cost", Modifier.fillMaxWidth(), enabled = !busy, onTap = onCost)
                for (act in acts) Button(act.title, Modifier.fillMaxWidth()) { asking = act }
            }
        }
    }
}
