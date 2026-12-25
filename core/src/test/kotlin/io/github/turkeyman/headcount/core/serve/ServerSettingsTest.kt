package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.Reread
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Section
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The settings page of what the server is run with, against a server played here as one that takes its settings up while it runs. */
class ServerSettingsTest {
    // Each setting as the server keeps it: what the file says, and what holds.
    private class Setting(val key: String, val about: String, val kind: String, val takes: String, var value: String? = null, var saved: String? = null, val default: String? = null, var from: String = "default",
        val editable: Boolean = true, val whyNot: String? = null, val choices: List<String> = emptyList(), val least: Int? = null, val most: Int? = null)

    private val kept = listOf(
        Setting("serve_home", "the folder holding companies.json", "text", "restart", value = "D:\\Companies\\home", from = "environment", editable = false, whyNot = "It is changed in the settings file only."),
        Setting("port", "the port answered on", "number", "restart", default = "4780", least = 0, most = 65535),
        Setting("max_agents", "the most agent turns run at once", "number", "now", value = "12", saved = "12", default = "100", from = "file", least = 1, most = 1000),
        Setting("paused", "true starts with all agents paused until someone resumes them", "toggle", "restart", default = "false"),
        Setting("web_port", "serve the web client on this port by itself", "number", "restart", value = "4781", from = "command line", editable = false, whyNot = "It was given on the command line."),
        Setting("remember_days", "how many days a remembered sign-in lasts", "number", "now", default = "30", from = "command line", editable = false),
        Setting("allowed_origins", "other origins whose pages may call the API", "text", "now", value = "https://desk.test", from = "environment"),
        Setting("model", "the Claude model sessions use when nothing names one", "text", "turn"),
        Setting("codex_network", "off removes network access from Codex agents", "choice", "turn", default = "on", choices = listOf("on", "off")),
        Setting("log_requests", "true reports what each request cost", "toggle", "now", default = "false"),
        Setting("later_thing", "something this page has not heard of", "text", "now"))
    private var fault: String? = null
    private var up = true
    private var old = false
    private var garbled = false
    private var stays = false
    private var refusesRestart = false
    private var clock = 0L
    // How many agents are in a turn, and whether the server can say so.
    private var working = 2
    private var dryRunFails = false
    private val asked = mutableListOf<Pair<String, JsonObject>>()
    private val saves get() = asked.mapNotNull { it.second["changes"]?.toString() }

    /** Whether a restart is needed for it, as the server tells: not where the file could not be read, or where it does not count. */
    private fun held(one: Setting) = fault == null && one.takes == "restart" && one.from !in listOf("command line", "environment") && one.saved != one.value

    private fun ask(path: String, body: JsonObject): JsonElement {
        if (!up) throw ServeUnavailable("Could not reach Serve.")
        asked += path to body
        if (path.endsWith("/restart")) {
            val dry = (body["dry_run"] as JsonPrimitive).content == "true"
            if (dry && dryRunFails) throw ServeRefused("Busy", 503)
            if (!dry && refusesRestart) throw ServeRefused("Not an administrator", 403)
            if (!dry && !stays) { up = false; for (one in kept) if (held(one)) { one.value = one.saved; one.from = if (one.saved == null) "default" else "file" } }
            return buildJsonObject { put("interrupted", buildJsonArray { repeat(working) { add(JsonObject(emptyMap())) } }) }
        }
        if (old) return buildJsonObject { put("rows", buildJsonArray {}) }
        val changes = (body["changes"] as? JsonObject).orEmpty()
        if (garbled && changes.isNotEmpty()) return JsonPrimitive("<p>Welcome</p>")
        for ((key, to) in changes) {
            val one = kept.first { it.key == key }
            val value = (to as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            if (one.kind == "number" && value != null && value.toIntOrNull()?.let { it >= one.least!! && it <= one.most!! } != true)
                throw ServeRefused("\"$key\" must be a whole number from ${one.least} to ${one.most}, not \"$value\". See max_agents.", 400)
        }
        for ((key, to) in changes) {
            val one = kept.first { it.key == key }
            one.saved = (to as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            if (one.takes != "restart") { one.value = one.saved; one.from = if (one.saved == null) "default" else "file" }
        }
        return buildJsonObject {
            put("file", "D:\\Headcount\\headcount.conf")
            fault?.let { put("fault", it) }
            put("restart_needed", kept.any(::held))
            put("settings", buildJsonArray { for (one in kept) add(buildJsonObject {
                put("key", one.key); put("about", one.about); put("kind", one.kind); put("takes", one.takes); put("value", one.value); put("saved", one.saved); put("default", one.default)
                put("from", one.from); put("editable", one.editable); put("restart_needed", held(one)); one.whyNot?.let { put("why_not", it) }
                if (one.choices.isNotEmpty()) put("choices", buildJsonArray { one.choices.forEach { add(JsonPrimitive(it)) } })
                one.least?.let { put("least", it) }; one.most?.let { put("most", it) }
            }) })
        }
    }

    private val startedWith = mutableListOf<JsonElement?>()
    private val running = ServerSettings(::ask, { clock }) { told -> startedWith += told; listOf(Section("Started with", fields = emptyList())) }
    private fun load(): List<Section> = runBlocking { running.page.load() }
    /** What a part is called: by its heading, or by the form it begins with, which says its own name. */
    private val Section.name get() = title.ifEmpty { (fields.firstOrNull() as? Field.Form)?.label.orEmpty() }
    private fun List<Section>.form(title: String) = first { it.name == title }.fields.filterIsInstance<Field.Form>().single()
    private fun List<Section>.infos(title: String) = first { it.name == title }.fields.filterIsInstance<Field.Info>()
    private fun List<Section>.restart() = first().fields.filterIsInstance<Field.Action>().single()
    private fun save(form: Field.Form, vararg changed: Pair<String, String>) = runBlocking { form.run(form.all.associate { it.key to it.start } + changed) }

    @Test fun `each setting is said by what it does, where its value comes from and when a change counts`() {
        val page = load()
        assertEquals(listOf("Agents", "Reaching the server", "Finding out what is slow", "More", "Changed on the server's computer only"), page.map { it.name })
        assertEquals(listOf("", "", "", "", "Changed on the server's computer only"), page.map { it.title })
        val agents = page.form("Agents")
        assertEquals(listOf("max_agents", "paused", "model", "codex_network"), agents.all.map { it.key })
        assertEquals(Input.Text("max_agents", "Agents working at once",
            "In all companies together. Those beyond it wait for a free place. A change counts at once. From 1 to 1000. From the settings file. Left empty, it is 100.", "12"), agents.all[0])
        assertEquals(Input.Toggle("paused", "Start with all agents paused", "Nobody works after a start until someone resumes them. A change counts after a restart. Default.", false), agents.all[1])
        // Nothing holds for it and nothing is its default, so nothing is said of where that comes from.
        assertEquals(Input.Text("model", "Usual Claude model", "What Claude agents run on where nothing names a model. A change counts from each agent's next turn. Left empty, it is not set.", ""), agents.all[2])
        assertEquals(Input.Choice("codex_network", "Network for Codex agents", listOf("" to "on (default)", "on" to "on", "off" to "off"), "", "Whether they may reach the network. A change counts from each agent's next turn. Default."), agents.all[3])
        // What the environment gives is what an empty field stands for.
        val reach = page.form("Reaching the server")
        assertEquals(listOf("port", "allowed_origins"), reach.all.map { it.key })
        assertTrue(reach.all[1].help, reach.all[1].help.endsWith("From the environment. Left empty, it is https://desk.test."))
        // What cannot be changed from here is to read, with why where the server says. What the command line gave and did not tell is not made up from the default.
        assertEquals(listOf(
            Field.Info("Port of the web client", "4781", "With one, the web pages have a port of their own, and the other port shows none. It was given on the command line. From the command line."),
            Field.Info("A sign-in is remembered for", "Not told", "Holds for those who sign in from then on. From the command line.")), page.infos("Reaching the server"))
        assertEquals("Report every request", page.form("Finding out what is slow").all.single().label)
        // One this app has not heard of goes by its key and the server's own words.
        assertEquals(Input.Text("later_thing", "Later thing", "Something this page has not heard of. A change counts at once. Left empty, it is not set.", ""), page.form("More").all.single())
        assertEquals("These name programs and folders there, or keep agents from them. They are changed in the settings file, D:\\Headcount\\headcount.conf.", page.last().about)
        assertEquals(listOf(Field.Info("Home of the server", "D:\\Companies\\home", "The folder holding companies.json. From the environment.")), page.infos("Changed on the server's computer only"))
        // Nothing waits, so no restart is offered and none was asked about.
        assertEquals(listOf("/api/serve/settings"), asked.map { it.first })
    }

    @Test fun `a save sends only what was changed, and an emptied field goes back to what the server goes by`() {
        val agents = load().form("Agents")
        assertNull(save(agents))
        assertEquals(emptyList<String>(), saves)
        save(agents, "max_agents" to " 20 ", "codex_network" to "off")
        assertEquals(listOf("""{"max_agents":"20","codex_network":"off"}"""), saves)
        assertEquals("20", kept.first { it.key == "max_agents" }.value)
        // The page is read again after a save; emptying the field then takes the setting out of the file.
        save(load().form("Agents"), "max_agents" to "")
        assertEquals("""{"max_agents":null}""", saves.last())
        assertTrue(load().form("Agents").all[0].help.contains("Default. Left empty, it is 100."))
    }

    @Test fun `what the server refuses is said with the names this page gives the settings`() {
        val agents = load().form("Agents")
        try { save(agents, "max_agents" to "5000"); fail("saved") } catch (e: ServeRefused) {
            assertEquals("\"Agents working at once\" must be a whole number from 1 to 1000, not \"5000\". See \"Agents working at once\".", e.message)
            assertEquals(400, e.status)
        }
        assertEquals("\"later_word\" and some_thing stay; \"Port\" does not", settingsNamed("\"later_word\" and some_thing stay; port does not".replace("port", "\"port\"")))
    }

    @Test fun `a save with no clear answer is said to be perhaps saved`() {
        val agents = load().form("Agents")
        garbled = true
        try { save(agents, "max_agents" to "20"); fail("saved") } catch (e: ServeUnavailable) { assertEquals("No clear answer came, so this may have been saved. Saving again does no harm.", e.message) }
        garbled = false; up = false
        try { save(agents, "max_agents" to "21"); fail("saved") } catch (e: ServeUnavailable) { assertEquals("No clear answer came, so this may have been saved. Saving again does no harm.", e.message) }
    }

    @Test fun `a change that waits for a restart offers one, and the page follows the server through it`() {
        save(load().form("Agents"), "paused" to "true")
        var page = load()
        val restart = page.restart()
        assertEquals("Restart the server", restart.label)
        assertEquals("“Start with all agents paused” waits for a restart. Everyone is without the server for a moment.", restart.help)
        // What a restart would stop is asked when the person is asked, not when the page was read: agents start and stop meanwhile.
        assertEquals(listOf("/api/serve/settings"), asked.takeLast(1).map { it.first })
        assertEquals("Restart now? 2 agents are working, and will be stopped and started again.", runBlocking { restart.asks!!() })
        working = 0
        assertEquals("Restart now? No agent is working.", runBlocking { restart.asks!!() })
        working = 1
        assertEquals("Restart now? 1 agent is working, and will be stopped and started again.", runBlocking { restart.asks!!() })
        dryRunFails = true
        assertEquals("Restart now? Agents that are working will be stopped and started again.", runBlocking { restart.asks!!() })
        dryRunFails = false
        assertTrue(page.form("Agents").all[1].help, page.form("Agents").all[1].help.endsWith("Waits for a restart. In use now: Off."))
        assertEquals(true, (page.form("Agents").all[1] as Input.Toggle).value)
        // Putting the switch back to the default the server still runs with takes it out of the file, so nothing waits.
        save(page.form("Agents"), "paused" to "false")
        assertEquals("""{"paused":null}""", saves.last())
        assertTrue(load().first().fields.none { it is Field.Action })

        save(load().form("Agents"), "paused" to "true")
        save(load().form("Reaching the server"), "port" to "4790")
        page = load()
        assertEquals("“Port” and “Start with all agents paused” wait for a restart. The server answers at another address then, so you will have to sign in to it there.", page.restart().help)
        // The answer to the restart is lost with the server that gives it, which is no refusal.
        runBlocking { page.restart().run() }
        clock += 10_000
        page = load()
        assertEquals(listOf(Field.Info("The server restarts", "Restarting…", "It answers at another address once it is back. Sign in to it there.")), page.single().fields.filterIsInstance<Field.Info>())
        assertEquals("Look again", page.single().fields.filterIsInstance<Field.Action>().single().label)
        up = true
        page = load()
        assertTrue(page.first().fields.none { it is Field.Action })
        assertEquals(true, (page.form("Agents").all[1] as Input.Toggle).value)
        assertTrue(page.form("Agents").all[1].help, page.form("Agents").all[1].help.endsWith("From the settings file."))
    }

    @Test fun `a server that is slow to come back is waited for, and one that never went is said not to have restarted`() {
        save(load().form("Agents"), "paused" to "true")
        runBlocking { load().restart().run() }
        clock += 30_000
        assertEquals("Nothing else works until it is back. You can close this and come back.", (load().single().fields[0] as Field.Info).note)
        clock += 150_000
        assertEquals("No answer for 3 minutes. It may still be starting.", (load().single().fields[0] as Field.Info).note)
        up = true
        assertEquals("Agents", load().first().name)

        // A server that says it restarts and goes on answering as before is believed for a minute.
        stays = true
        save(load().form("Agents"), "paused" to "false")
        runBlocking { load().restart().run() }
        clock += 20_000
        assertEquals("Restarting…", (load().single().fields[0] as Field.Info).value)
        clock += 50_000
        val page = load()
        assertEquals(Field.Info("Went wrong", "The server has not restarted."), page.first().fields[0])
        assertEquals("Restart the server", page.restart().label)
    }

    @Test fun `a refused restart is said, and the page does not wait for one`() {
        save(load().form("Agents"), "paused" to "true")
        val restart = load().restart()
        refusesRestart = true
        try { runBlocking { restart.run() }; fail("restarted") } catch (e: ServeRefused) { assertEquals("Not an administrator", e.message) }
        assertEquals("Restart the server", load().restart().label)
    }

    @Test fun `nothing can be changed while the settings file has an error`() {
        kept.first { it.key == "paused" }.saved = "true"
        fault = "line 3 is not a setting"
        val page = load()
        assertEquals(listOf(Field.Info("The settings file has an error", "line 3 is not a setting. Nothing can be changed here until that is put right in the file.")), page.first().fields)
        assertTrue(page.all { section -> section.fields.all { it is Field.Info } })
        assertEquals(listOf("Agents working at once", "Start with all agents paused", "Usual Claude model", "Network for Codex agents"), page.first { it.title == "Agents" }.fields.map { (it as Field.Info).label })
        assertFalse(runBlocking { mayRaiseLimit(::ask) })
    }

    @Test fun `a server that takes no changes while it runs shows what it was started with`() {
        old = true
        assertEquals(listOf("Started with"), load().map { it.title })
        assertEquals("""{"rows":[]}""", startedWith.single().toString())
        assertFalse(runBlocking { mayRaiseLimit(::ask) })
        // One that does not know the question is asked the way it does know.
        val none = ServerSettings({ _, _ -> throw ServeRefused("Not found", 404) }) { told -> startedWith += told; emptyList() }
        runBlocking { none.page.load() }
        assertNull(startedWith.last())
        // An answer that is neither is no answer.
        val odd = ServerSettings({ _, _ -> JsonPrimitive("<p>Welcome</p>") })
        try { runBlocking { odd.page.load() }; fail("read") } catch (e: ServeUnavailable) { assertEquals("The server's answer could not be read.", e.message) }
    }

    @Test fun `the limit of agents can be raised where the server lets that setting be changed`() {
        assertTrue(runBlocking { mayRaiseLimit(::ask) })
        up = false
        assertFalse(runBlocking { mayRaiseLimit(::ask) })
        assertFalse(runBlocking { mayRaiseLimit { _, _ -> buildJsonObject { put("settings", buildJsonArray { add(buildJsonObject { put("key", "max_agents"); put("editable", false) }) }) } } })
    }

    @Test fun `whether the limit can be raised is asked again while it is shown, and follows the server`() = runBlocking {
        // As the strip that offers it does: read now and again, keeping the last answer.
        val shown = Reread { mayRaiseLimit(::ask) }
        up = false
        shown.once()
        assertEquals(false, shown.state.value.value)
        // The server answers again, and the way to the limit appears without the strip going away.
        up = true
        shown.once()
        assertEquals(true, shown.state.value.value)
        // The settings file gets an error, and the way is no longer offered; it is put right, and it is offered again.
        fault = "line 3 is not a setting"
        shown.once()
        assertEquals(false, shown.state.value.value)
        fault = null
        shown.once()
        assertEquals(true, shown.state.value.value)
    }
}
