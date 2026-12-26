// The settings page of what the server is run with. The server keeps it in a file, says of each setting what it does,
// where its value comes from and when a change of it counts, and takes most changes up while it runs. What it lets
// nobody change from afar, as it names programs and folders of its computer, is shown apart.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val PATH = "/api/serve/settings"
internal const val RESTART = "/api/serve/restart"
/** A server that still answers as before this long after it was asked to restart is not doing it, whatever it said. */
internal const val UNDONE_MS = 60_000L

/**
 * What the settings are called here and what they do, in the order they are shown. The server's own words are for
 * whoever writes the file; they stand where this page has none. One it has not heard of is called by its key.
 */
private val GROUPS = listOf(
    "Agents" to linkedMapOf(
        "max_agents" to ("Agents working at once" to "In all companies together. Those beyond it wait for a free place."),
        "paused" to ("Start with all agents paused" to "Nobody works after a start until someone resumes them."),
        "account" to ("Usual account" to "What an agent runs on where nothing names an account."),
        "model" to ("Usual Claude model" to "What Claude agents run on where nothing names a model."),
        "codex_model" to ("Usual Codex model" to "What Codex agents run on where nothing names a model."),
        "codex_network" to ("Network for Codex agents" to "Whether they may reach the network."),
        "codex_windows_sandbox" to ("Codex sandbox on Windows" to "How Codex confines its agents there.")),
    "Reaching the server" to linkedMapOf(
        "port" to ("Port" to "Where the server answers on its computer."),
        "web_port" to ("Port of the web client" to "With one, the web pages have a port of their own, and the other port shows none."),
        "public_origin" to ("Public address" to "The https address people reach the server by from elsewhere. With one, the server shows no pages itself and answers only those who sign in."),
        "allowed_origins" to ("Other pages that may connect" to "The exact addresses of pages kept elsewhere, with commas between them."),
        "remember_days" to ("A sign-in is remembered for" to "Holds for those who sign in from then on.")),
    "Finding out what is slow" to linkedMapOf(
        "log_requests" to ("Report every request" to "The server's log then says what each one cost."),
        "slow_sql_ms" to ("Report slow database statements" to "The log then names those that take this long or longer.")))
private val FILE_ONLY = mapOf("serve_home" to "Home of the server", "web_dir" to "Folder of the web client", "auth_db" to "Sign-in database", "forge_token_store" to "Store of GitHub tokens",
    "mirror_root" to "Repository mirrors", "worker_workdirs" to "Folders every agent may write in", "codex_bin" to "Codex program", "agy_bin" to "Antigravity program", "codex_sandbox" to "Codex sandbox",
    "agent_isolation" to "Agents kept to their own folders", "agent_readable" to "Folders every agent may read")
private val KNOWN: Map<String, Pair<String, String>> = GROUPS.flatMap { it.second.entries }.associate { it.key to it.value } + FILE_ONLY.mapValues { it.value to "" }
private val UNITS = mapOf("slow_sql_ms" to "ms", "remember_days" to "days")
private val FROM = mapOf("file" to "From the settings file", "environment" to "From the environment", "command line" to "From the command line", "default" to "Default")
private val TAKES = mapOf("now" to "A change counts at once.", "turn" to "A change counts from each agent's next turn.", "restart" to "A change counts after a restart.")
/** Once one of these was changed, the server is found elsewhere. */
private val PLACES = setOf("port", "web_port", "public_origin")
private val ON = Regex("^(?:true|yes|on|1)$", RegexOption.IGNORE_CASE)
private val KEY = Regex("\"(\\w+)\"|\\b(\\w+_\\w+)\\b")

private fun JsonObject.told(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.yes(key: String): Boolean = told(key) == "true"
private fun labelOf(key: String): String = KNOWN[key]?.first ?: key.replace('_', ' ').replaceFirstChar(Char::uppercase)
private fun ended(text: String): String = if (text.isEmpty() || text.last() in ".!?") text else "$text."
private fun isOn(text: String?): Boolean = text != null && ON.matches(text)
private fun listed(names: List<String>): String = if (names.size < 2) names.joinToString("") else names.dropLast(1).joinToString(", ") + " and " + names.last()

/** Whether a request failed because nobody was there to answer, as while the server restarts. */
internal fun gone(error: Exception): Boolean = error !is ServeRefused || error.status in 502..504

/** The server names a setting by its key, in quotes or as it is; a person knows it by what this page calls it. */
internal fun settingsNamed(message: String): String = KEY.replace(message) { found ->
    val key = found.groupValues[1].ifEmpty { found.groupValues[2] }
    if (key in KNOWN) "\"${labelOf(key)}\"" else found.value
}

/** What a restart would stop as things stand now, as a question. Where the server does not say, the question names no number. */
internal suspend fun restartQuestion(ask: suspend (String, JsonObject) -> JsonElement): String {
    val working = try { ((ask(RESTART, buildJsonObject { put("dry_run", true) }) as? JsonObject)?.get("interrupted") as? JsonArray)?.size } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    return when (working) {
        null -> "Restart now? Agents that are working will be stopped and started again."
        0 -> "Restart now? No agent is working."
        1 -> "Restart now? 1 agent is working, and will be stopped and started again."
        else -> "Restart now? $working agents are working, and will be stopped and started again."
    }
}

/** How often it is asked again whether the limit can be changed, while that is shown. */
const val RAISE_AGAIN_MS = 60_000L

/**
 * Whether the limit of agents working at once can be changed from here, as the server asked through [ask] says now.
 * It can stop being so, as when the settings file gets an error, and become so again; false where the server did not say.
 */
suspend fun mayRaiseLimit(ask: suspend (String, JsonObject) -> JsonElement): Boolean = try {
    val said = ask(PATH, JsonObject(emptyMap())) as? JsonObject
    said != null && said.told("fault") == null && (said["settings"] as? JsonArray).orEmpty().any { it is JsonObject && it.told("key") == "max_agents" && it.yes("editable") }
} catch (e: CancellationException) { throw e } catch (_: Exception) { false }

/**
 * The page "How it runs". [ask] asks the server with a POST of a body at a path, and gives its answer or throws as
 * [ServeClient.ask] does. A server that cannot change its settings while it runs answers with the options it was
 * started with, and [started] draws those instead.
 */
class ServerSettings(private val ask: suspend (String, JsonObject) -> JsonElement, private val clock: () -> Long = System::currentTimeMillis,
    private val started: suspend (JsonElement?) -> List<Section> = { emptyList() }) {
    /** The restart that is under way: when it was asked for, whether the server answers elsewhere after it, and whether it has gone quiet. */
    private class Restarting(val since: Long, val moves: Boolean, var silent: Boolean = false)

    private var now: JsonObject? = null
    private var next: Restarting? = null
    private var failed: String? = null

    val page = SettingsPage("running", "Server", "How it runs", "What the server is run with, for every company on it.") { load() }

    private fun settings(of: JsonObject): List<JsonObject> = (of["settings"] as JsonArray).mapNotNull { it as? JsonObject }
    private fun fault(of: JsonObject): String? = of.told("fault")
    /** Whether the file says something the server has not started with yet. It may have been changed there by hand. */
    private fun waiting(of: JsonObject): List<JsonObject> = if (fault(of) != null) emptyList() else settings(of).filter { it.yes("restart_needed") }
    /** What a control shows: what is set, or nothing where the server goes by something else. A switch has no such place, and shows what holds. */
    private fun shown(one: JsonObject): String = if (one.told("kind") == "toggle") isOn(one.told("saved") ?: one.told("value") ?: one.told("default")).toString() else one.told("saved").orEmpty()

    /** What the server told, where it did. One that cannot be read says as little as none, and is taken as if none came. */
    private fun read(said: JsonElement): JsonObject = (said as? JsonObject)?.takeIf { it["settings"] is JsonArray } ?: throw ServeUnavailable("The server's answer could not be read.")

    private suspend fun load(): List<Section> {
        val said = try {
            val answer = try { ask(PATH, JsonObject(emptyMap())) } catch (e: ServeRefused) {
                // A server without the question at all still tells how it was started, with a company's reads.
                if (e.status == 404 && next == null) return started(null) else throw e
            }
            if (next == null && (answer as? JsonObject)?.let { it["settings"] == null && it["rows"] is JsonArray } == true) return started(answer)
            read(answer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val going = next
            if (going == null || !gone(e)) throw e
            going.silent = true
            return restarting(going)
        }
        now = said
        next?.let { going ->
            going.silent = false
            if (!said.yes("restart_needed")) next = null
            else if (clock() - going.since > UNDONE_MS) { next = null; failed = "The server has not restarted." }
        }
        next?.let { return restarting(it) }
        return sections(said)
    }

    /** Asks for the restart. An answer may be lost with the server that gives it, which is no refusal. */
    private suspend fun restart(moves: Boolean) {
        val mine = Restarting(clock(), moves)
        next = mine
        failed = null
        try { ask(RESTART, buildJsonObject { put("dry_run", false) }) } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gone(e)) return
            if (next === mine) next = null
            throw e
        }
    }

    /** Saves what was changed of [given]. An emptied field takes the setting out of the file, so that the server goes by its default again. */
    private suspend fun save(given: Map<String, String>) {
        val before = settings(now ?: return).associateBy { it.told("key").orEmpty() }
        val changes = buildJsonObject {
            for ((key, value) in given) {
                val one = before[key] ?: continue
                if (value == shown(one)) continue
                // A switch put back to the default the server still runs with is taken out of the file, so nothing waits for a restart.
                val undone = one.told("kind") == "toggle" && one.told("from") == "default" && value.toBoolean() == isOn(one.told("default"))
                if (value.isEmpty() || undone) put(key, JsonNull) else put(key, value.trim())
            }
        }
        if (changes.isEmpty()) return
        try {
            now = read(ask(PATH, buildJsonObject { put("changes", changes) }))
            failed = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gone(e)) throw ServeUnavailable("No clear answer came, so this may have been saved. Saving again does no harm.", e)
            throw ServeRefused(settingsNamed(e.message.orEmpty()), (e as ServeRefused).status)
        }
    }

    private fun restarting(going: Restarting): List<Section> {
        val minutes = (clock() - going.since) / 60_000
        return listOf(Section(fields = listOf(
            Field.Info("The server restarts", "Restarting…", when {
                going.moves -> "It answers at another address once it is back. Sign in to it there."
                going.silent && minutes >= 2 -> "No answer for $minutes minutes. It may still be starting."
                else -> "Nothing else works until it is back. You can close this and come back."
            }),
            Field.Action("Look again", "Asks the server whether it is back.") {})))
    }

    /** What is said of one setting: what it does, when a change counts, where what holds comes from, and what an empty field stands for. */
    private fun sections(said: JsonObject): List<Section> {
        val broken = fault(said)
        val left = LinkedHashMap(settings(said).associateBy { it.told("key").orEmpty() })
        fun waits(one: JsonObject) = one.yes("restart_needed")
        fun inWords(one: JsonObject): String {
            val value = one.told("value")
            val rest = value ?: one.told("default")
            // What the command line says may not be told; then the default is not what holds.
            return if (one.told("from") == "command line" && value == null) "Not told" else if (rest == null) "Not set" else if (one.told("kind") == "toggle") (if (isOn(rest)) "On" else "Off") else rest
        }
        fun does(one: JsonObject): String = KNOWN[one.told("key")]?.second?.ifEmpty { null } ?: ended(one.told("about").orEmpty().replaceFirstChar(Char::uppercase))
        fun from(one: JsonObject): String? = if (one.told("value") == null && one.told("default") == null && one.told("saved") == null) null else one.told("from")?.let { FROM[it] ?: it }

        fun info(one: JsonObject): Field.Info {
            val why = one.told("why_not").takeIf { one.told("from") == "command line" }
            val source = if (waits(one)) "After a restart: ${one.told("saved") ?: one.told("default") ?: "not set"}" else from(one)
            return Field.Info(labelOf(one.told("key").orEmpty()), inWords(one), listOfNotNull(does(one).ifEmpty { null }, why, source?.let(::ended)).joinToString(" "))
        }
        fun input(one: JsonObject): Input {
            val key = one.told("key").orEmpty()
            val kind = one.told("kind")
            val value = one.told("value")
            val saved = one.told("saved")
            val rest = value ?: one.told("default")
            val inUse = "In use now: ${if (rest == null) "none" else inWords(one)}."
            val source = if (waits(one)) "Waits for a restart. $inUse" else if (saved != null && saved != value) "Not taken up. $inUse" else from(one)?.let(::ended)
            // What an empty field or the first choice stands for: what the environment says, or the default.
            val usual = (if (one.told("from") == "environment") value else one.told("default"))
            val least = one.told("least")
            val most = one.told("most")
            val empty = when {
                kind == "toggle" || kind == "choice" -> null
                usual != null -> "Left empty, it is $usual."
                else -> "Left empty, it is not set."
            }
            val help = listOfNotNull(does(one).ifEmpty { null }, TAKES[one.told("takes")], if (kind == "number" && least != null && most != null) "From $least to $most." else null, source, empty).joinToString(" ")
            val label = labelOf(key) + (UNITS[key]?.let { ", in $it" } ?: "")
            return when (kind) {
                "toggle" -> Input.Toggle(key, label, help, shown(one).toBoolean())
                "choice" -> Input.Choice(key, label, listOf("" to "${usual ?: "none"} (${if (one.told("from") == "environment") "from the environment" else "default"})") +
                    (one["choices"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.map { it to it }, shown(one), help)
                else -> Input.Text(key, label, help, shown(one))
            }
        }
        /** Those of [keys] the server told of, each drawn once: what can be changed as one form, the rest to read. */
        fun take(title: String, keys: List<String>): List<Field> {
            val ones = keys.mapNotNull { left.remove(it) }
            val (open, shut) = ones.partition { it.yes("editable") && broken == null }
            return listOfNotNull(if (open.isEmpty()) null else Field.Form(title, open.map(::input)) { given -> save(given); null }) + shut.map(::info)
        }

        val top = buildList {
            failed?.let { add(Field.Info("Went wrong", it)) }
            broken?.let { add(Field.Info("The settings file has an error", "${ended(it)} Nothing can be changed here until that is put right in the file.")) }
            val held = waiting(said)
            if (held.isNotEmpty()) {
                val moves = held.any { it.told("key") in PLACES }
                add(Field.Action("Restart the server", listed(held.map { "“${labelOf(it.told("key").orEmpty())}”" }) + (if (held.size == 1) " waits" else " wait") + " for a restart. " +
                    (if (moves) "The server answers at another address then, so you will have to sign in to it there." else "Everyone is without the server for a moment."),
                    danger = true, confirm = "Restart now?", asks = { restartQuestion(ask) }) { restart(moves) })
            }
        }
        // A form says its own name, so a part that begins with one needs no heading over it.
        fun part(title: String, fields: List<Field>) = Section(if (fields.first() is Field.Form) "" else title, fields = fields)
        val groups = GROUPS.mapNotNull { (title, known) -> take(title, known.keys.toList()).takeIf { it.isNotEmpty() }?.let { part(title, it) } }
        val fileOnly = left.values.filter { !it.yes("editable") }.map { it.told("key").orEmpty() }.let { keys -> keys.mapNotNull { left.remove(it) }.map(::info) }
        val others = take("More", left.keys.toList())
        return listOfNotNull(
            top.takeIf { it.isNotEmpty() }?.let { Section(fields = it) }) + groups +
            listOfNotNull(others.takeIf { it.isNotEmpty() }?.let { part("More", it) },
                fileOnly.takeIf { it.isNotEmpty() }?.let { Section("Changed on the server's computer only", "These name programs and folders there, or keep agents from them. They are changed in the settings file" +
                    (said.told("file")?.let { ", $it." } ?: "."), it) })
    }
}
