// What agents may reach: the shell on the server's computer, and the internet. Set for a role, and for one agent over it.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Section
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun JsonObject.said(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.given(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
/** Whether what the company holds under [key] turns the internet off. Nothing held leaves it on. */
private fun JsonObject.off(key: String): Boolean = said(key).let { it == "false" || it == "0" }

/**
 * How far each kind of agent is held to what is set differs, and is said: all of it for a role, and for an agent
 * what counts for the kind it is.
 */
private class Reach(val label: String, val what: String, val codex: String, val gemini: String, val claude: String) {
    fun help(maker: String?): String = (listOf(what) + when (maker) { "codex" -> listOf(codex); "gemini" -> listOf(gemini); "claude" -> listOf(claude); else -> listOf(codex, claude, gemini) }).filter { it.isNotEmpty() }.joinToString(" ")
}
private val SHELL = Reach("Shell access", "What commands may touch on the server's computer.",
    "Confined, a Codex agent writes only in its own folders; with full access it can do all that the server's own account can.",
    "A Gemini agent runs commands only where full access is chosen for it or its role.", "A Claude agent is not held back by this.")
private val NETWORK = Reach("Internet access", "", "With this off, a Codex agent is cut off, but only while its shell access is confined.",
    "A Gemini agent is not held back by this.", "With this off, a Claude agent loses its web tools, but its commands still reach the internet.")
private val SHELLS = listOf("confined" to "Confined", "full" to "Full access")
private fun shellSays(value: String) = if (value == "full") "full access" else "confined"
private const val NOT_YOURS = "Changed by a person who manages"

/**
 * What the holders of [role] may reach, as the company lists the role. [save] is given what to change of the role.
 * What this person may not change, or this server cannot hold agents to, is shown as it stands.
 */
internal fun roleReach(role: JsonObject, save: suspend (JsonObject) -> Unit): Section {
    val shells = listOf("" to "As the server is set: " + shellSays(role.said("codex_sandbox_default"))) + SHELLS
    val mayShell = role.said("codex_sandbox_editable") == "true"
    // A choice this app does not know is shown as none made, and is not sent back.
    val shell = role.said("codex_sandbox").takeIf { own -> SHELLS.any { it.first == own } }.orEmpty()
    // Only a server that says it cannot hold agents to it is taken at that; one that says nothing is one that can.
    val holds = role.said("network_applies") != "false"
    val inputs = listOfNotNull(
        if (mayShell) Input.Choice("shell", SHELL.label, shells, shell, SHELL.help(null)) else null,
        if (holds) Input.Toggle("network", NETWORK.label, NETWORK.help(null), !role.off("network")) else null)
    return Section("What its holders may reach", "A change holds from their next turn on.", listOfNotNull(
        if (mayShell) null else Field.Info(SHELL.label, shells.first { it.first == shell }.second, NOT_YOURS),
        if (holds) null else Field.Info(NETWORK.label, if (role.off("network")) "Off" else "On", "This server cannot hold agents to it"),
        if (inputs.isEmpty()) null else Field.Form("Shell and internet", inputs) { made ->
            val newShell = made["shell"]?.takeIf { mayShell && it != shell }
            val network = made["network"]?.takeIf { holds && (it == "true") == role.off("network") }
            if (newShell != null || network != null) save(buildJsonObject {
                // No choice of its own leaves the role to what the server is set to; on is what a role has unless it is turned off.
                newShell?.let { if (it.isEmpty()) put("codex_sandbox", JsonNull) else put("codex_sandbox", it) }
                network?.let { if (it == "true") put("network", JsonNull) else put("network", false) }
            })
            null
        }))
}

/** What an agent has of its own for the internet: "" where it follows its role. */
private fun ownNetwork(person: JsonObject): String = if (!person.given("network_own")) "" else if (person.off("network_own")) "off" else "on"

/** Where an agent's next turn gets other than what is set, why. */
private fun networkInstead(person: JsonObject): String? {
    if (!person.given("network_effective")) return null
    val given = person.off("network_effective")
    val set = if (person.given("network_own")) person.off("network_own") else person.off("network_default")
    return if (given == set) null else if (given) "Off all the same: whoever runs the server turned it off for everyone" else "On all the same: with full shell access it cannot be held back"
}

/**
 * What one agent may reach, over what its role gives it, as the company describes the agent. [save] is given what to
 * change of the agent. Null for a person, and where the server keeps these for roles alone and so tells nothing of
 * them for an agent.
 */
internal fun agentReach(person: JsonObject, save: suspend (JsonObject) -> Unit): Section? {
    if (person.said("kind") != "agent" || !person.given("codex_sandbox_editable")) return null
    val may = person.said("codex_sandbox_editable") == "true"
    val maker = (person["runtime"] as? JsonObject)?.said("provider")?.ifEmpty { null }
    val shells = listOf("" to "As its role: " + shellSays(person.said("codex_sandbox_default"))) + SHELLS
    val networks = listOf("" to "As its role: " + (if (person.off("network_default")) "off" else "on"), "on" to "On", "off" to "Off")
    val shell = person.said("codex_sandbox").takeIf { own -> SHELLS.any { it.first == own } }.orEmpty()
    val network = ownNetwork(person)
    val instead = networkInstead(person)
    return Section("What it may reach", "Follows its role until something else is chosen here. A change holds from its next turn on.",
        if (!may) listOf(
            Field.Info(SHELL.label, shells.first { it.first == shell }.second, NOT_YOURS),
            Field.Info(NETWORK.label, networks.first { it.first == network }.second, instead ?: NOT_YOURS))
        else listOf(Field.Form("Shell and internet", listOf(
            Input.Choice("shell", SHELL.label, shells, shell, SHELL.help(maker)),
            Input.Choice("network", NETWORK.label, networks, network, listOfNotNull(NETWORK.help(maker), instead?.let { "$it." }).joinToString(" ")))) { made ->
            val newShell = made["shell"]?.takeIf { it != shell }
            val newNetwork = made["network"]?.takeIf { it != network }
            if (newShell != null || newNetwork != null) save(buildJsonObject {
                newShell?.let { if (it.isEmpty()) put("codex_sandbox", JsonNull) else put("codex_sandbox", it) }
                newNetwork?.let { if (it.isEmpty()) put("network", JsonNull) else put("network", it == "on") }
            })
            null
        }))
}
