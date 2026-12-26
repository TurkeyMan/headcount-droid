package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What roles and agents may reach, from what the company says of a role and of an agent. */
class ReachSettingsTest {
    private val saved = mutableListOf<String>()
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject
    private fun role(text: String) = roleReach(json(text)) { saved += it.toString() }
    private fun agent(text: String) = agentReach(json(text)) { saved += it.toString() }
    private fun form(fields: List<Field>) = fields.filterIsInstance<Field.Form>().single()
    private fun save(form: Field.Form, vararg typed: Pair<String, String>) = runBlocking { form.run(form.all.associate { it.key to it.start } + typed) }

    @Test fun `a role's shell and internet access are chosen, and only what was changed is sent`() {
        val reach = role("""{"slug":"coder","codex_sandbox":null,"codex_sandbox_editable":true,"codex_sandbox_default":"full","network":null,"network_applies":true}""")
        assertEquals("What its holders may reach" to "A change holds from their next turn on.", reach.title to reach.about)
        val form = form(reach.fields)
        val shell = form.all[0] as Input.Choice
        assertEquals(listOf("" to "As the server is set: full access", "confined" to "Confined", "full" to "Full access"), shell.options)
        assertEquals("", shell.value)
        // For a role all of it is said: what each kind of agent makes of the setting.
        assertTrue(shell.help, shell.help.startsWith("What commands may touch on the server's computer. Confined, a Codex agent") && shell.help.endsWith("chosen for it or its role."))
        assertEquals(true, (form.all[1] as Input.Toggle).value)
        // Nothing changed sends nothing.
        save(form)
        assertEquals(emptyList<String>(), saved.toList())
        save(form, "shell" to "confined")
        save(form, "network" to "false")
        assertEquals(listOf("""{"codex_sandbox":"confined"}""", """{"network":false}"""), saved.toList())
        // Going back to what the server is set to, and turning the internet on again, send that there is no choice of its own.
        saved.clear()
        val set = form(role("""{"codex_sandbox":"confined","codex_sandbox_editable":true,"codex_sandbox_default":"confined","network":false}""").fields)
        assertEquals(listOf("confined", "false"), set.all.map { it.start })
        save(set, "shell" to "", "network" to "true")
        assertEquals(listOf("""{"codex_sandbox":null,"network":null}"""), saved.toList())
    }

    @Test fun `what a person may not change of a role, or the server cannot hold agents to, is shown as it stands`() {
        val reach = role("""{"codex_sandbox":"full","codex_sandbox_editable":false,"codex_sandbox_default":"confined","network":0,"network_applies":false}""")
        assertEquals(listOf(Field.Info("Shell access", "Full access", "Changed by a person who manages"), Field.Info("Internet access", "Off", "This server cannot hold agents to it")), reach.fields)
        // One of the two can still be open to change.
        val half = role("""{"codex_sandbox":null,"codex_sandbox_editable":false,"codex_sandbox_default":"confined","network":true}""")
        assertEquals(Field.Info("Shell access", "As the server is set: confined", "Changed by a person who manages"), half.fields.first())
        assertEquals(listOf("network"), form(half.fields).all.map { it.key })
        save(form(half.fields), "network" to "false", "shell" to "full")
        assertEquals(listOf("""{"network":false}"""), saved.toList())
    }

    @Test fun `an agent follows its role until something else is chosen, and can go back to it`() {
        val reach = agent("""{"kind":"agent","runtime":{"provider":"codex"},"codex_sandbox":null,"codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":null,"network_default":false,"network_effective":false}""")!!
        assertEquals("What it may reach" to "Follows its role until something else is chosen here. A change holds from its next turn on.", reach.title to reach.about)
        val form = form(reach.fields)
        val (shell, network) = form.all.map { it as Input.Choice }
        assertEquals(listOf("" to "As its role: confined", "confined" to "Confined", "full" to "Full access"), shell.options)
        assertEquals(listOf("" to "As its role: off", "on" to "On", "off" to "Off"), network.options)
        assertEquals(listOf("", ""), listOf(shell.value, network.value))
        // Only what counts for the kind of agent it is, is said.
        assertEquals("What commands may touch on the server's computer. Confined, a Codex agent writes only in its own folders; with full access it can do all that the server's own account can.", shell.help)
        assertEquals("With this off, a Codex agent is cut off, but only while its shell access is confined.", network.help)
        save(form)
        save(form, "shell" to "full", "network" to "on")
        assertEquals(listOf("""{"codex_sandbox":"full","network":true}"""), saved.toList())
        saved.clear()
        val own = form(agent("""{"kind":"agent","runtime":{"provider":"claude"},"codex_sandbox":"full","codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":false,"network_default":true}""")!!.fields)
        assertEquals(listOf("full", "off"), own.all.map { it.start })
        assertEquals("With this off, a Claude agent loses its web tools, but its commands still reach the internet.", own.all[1].help)
        save(own, "shell" to "", "network" to "")
        save(own, "network" to "on")
        assertEquals(listOf("""{"codex_sandbox":null,"network":null}""", """{"network":true}"""), saved.toList())
    }

    @Test fun `an agent's page says why its next turn gets other than what is set, and leaves all of it out where the server tells nothing`() {
        val held = form(agent("""{"kind":"agent","runtime":{"provider":"codex"},"codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":true,"network_default":true,"network_effective":false}""")!!.fields)
        assertTrue(held.all[1].help, held.all[1].help.endsWith("Off all the same: whoever runs the server turned it off for everyone."))
        val free = form(agent("""{"kind":"agent","codex_sandbox":"full","codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":false,"network_default":true,"network_effective":true}""")!!.fields)
        assertTrue(free.all[1].help, free.all[1].help.endsWith("On all the same: with full shell access it cannot be held back."))
        // An agent of no known maker is told what each kind makes of it.
        assertTrue(free.all[0].help, "Codex" in free.all[0].help && "Claude" in free.all[0].help && "Gemini" in free.all[0].help)
        // One who may not change it sees how it stands.
        val shown = agent("""{"kind":"agent","codex_sandbox":"confined","codex_sandbox_editable":false,"codex_sandbox_default":"full","network_own":null,"network_default":true,"network_effective":false}""")!!
        assertEquals(listOf(Field.Info("Shell access", "Confined", "Changed by a person who manages"), Field.Info("Internet access", "As its role: on", "Off all the same: whoever runs the server turned it off for everyone")), shown.fields)
        // A person has none of this, nor has an agent of a server that keeps it for roles alone.
        assertNull(agent("""{"kind":"human","codex_sandbox_editable":true}"""))
        assertNull(agent("""{"kind":"agent","name":"Ada"}"""))
    }
}
