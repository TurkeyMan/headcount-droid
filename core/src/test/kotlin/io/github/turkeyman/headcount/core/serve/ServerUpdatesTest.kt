package io.github.turkeyman.headcount.core.serve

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
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference

/** The settings page that brings the server to another version, against a server played here as one run by its service. */
class ServerUpdatesTest {
    private val start = Instant.parse("2026-12-26T10:00:00Z").toEpochMilli()
    private var clock = start
    private fun iso(at: Long) = Instant.ofEpochMilli(at).toString()

    // The server, as the page sees it: what it says, what was asked of it, and whether it is there at all.
    private val said = LinkedHashMap<String, JsonElement>()
    private var up = true
    private var garbled = false
    private var working = 2
    private var refusal: String? = null
    /** What is taken in and never answered. */
    private val unanswered = mutableSetOf<String>()
    private val asked = mutableListOf<Pair<String, String>>()
    private fun times(what: String) = asked.count { it.first == what && "\"dry_run\":true" !in it.second }

    private fun say(vararg now: Pair<String, Any?>) {
        for ((key, value) in now) said[key] = when (value) { null -> JsonNull; is JsonElement -> value; is Boolean -> JsonPrimitive(value); else -> JsonPrimitive(value.toString()) }
    }
    private fun idle(vararg more: Pair<String, Any?>) {
        said.clear()
        say("service" to true, "version" to "0.1.0", "trying" to false, "staged" to null, "previous" to null, "rejected" to null, "doing" to null, "error" to null, "checked_at" to null, "latest" to null, *more)
    }
    private fun out(version: String, published: String? = null) = buildJsonObject { put("version", version); put("newer", true); published?.let { put("published_at", it) } }
    init { idle() }

    private fun ask(path: String, body: JsonObject): JsonElement {
        if (!up) throw ServeUnavailable("Could not reach Serve.")
        val what = path.removePrefix("/api/serve/")
        if (what != "update") {
            asked += what to body.toString()
            refusal?.let { throw ServeRefused(it, 400) }
            if (what == "restart") return buildJsonObject { put("interrupted", buildJsonArray { repeat(working) { add(JsonObject(emptyMap())) } }) }
            when (what) {
                "update/check" -> say("doing" to "Looking for a new version")
                "update/install" -> say("doing" to "Fetching version " + (body["version"] as JsonPrimitive).content)
                "update/back" -> say("staged" to said["previous"], "previous" to null)
                "update/automatic" -> {
                    val mode = (body["mode"] as JsonPrimitive).content
                    say("automatic" to mode, "restart" to if (mode == "install" && said["staged"] != JsonNull) buildJsonObject { put("version", said.getValue("staged")); put("at_latest", iso(clock + 3_600_000)) } else null)
                }
            }
            if (what in unanswered) throw ServeUnavailable("No answer came in time.")
        }
        return if (garbled) JsonPrimitive("<p>Welcome</p>") else JsonObject(said.toMap())
    }

    private var updates = ServerUpdates(::ask, { clock }, ZoneOffset.UTC)
    private fun load(): List<Section> = runBlocking { updates.page.load() }
    private fun again() = updates.page.again()
    private fun List<Section>.infos() = flatMap { it.fields }.filterIsInstance<Field.Info>()
    private fun List<Section>.actions() = flatMap { it.fields }.filterIsInstance<Field.Action>()
    private fun List<Section>.info(label: String) = infos().single { it.label == label }
    private fun List<Section>.action(label: String) = actions().single { it.label == label }
    private fun List<Section>.form() = flatMap { it.fields }.filterIsInstance<Field.Form>().single()
    private fun run(action: Field.Action) = runBlocking { action.run() }
    private fun question(action: Field.Action) = runBlocking { action.asks!!() }
    private fun save(form: Field.Form, mode: String) = runBlocking { form.run(mapOf("automatic" to mode)) }
    private val trialWords = " It is on trial for a minute then, and if it fails the version before it comes back by itself."

    private fun look() = runBlocking { updates.page.news!!.look() }
    private fun told() = updates.page.news!!.says.value

    @Test fun `a version that waits is told without the page being opened`() {
        assertEquals(600_000L, updates.page.news!!.every)
        assertNull(told())
        // Looking reads what the server says, and asks nothing of it.
        look()
        assertNull(told())
        idle("checked_at" to iso(clock), "latest" to out("0.2.0"))
        look()
        assertEquals("Version 0.2.0 of the server is out", told())
        say("staged" to "0.2.0")
        look()
        assertEquals("Version 0.2.0 of the server is ready", told())
        // One the server will restart into by itself: as it was told to do, or as it says it plans.
        say("automatic" to "install")
        look()
        assertEquals("The server will restart into version 0.2.0", told())
        say("automatic" to "tell", "restart" to buildJsonObject { put("version", "0.2.0") })
        look()
        assertEquals("The server will restart into version 0.2.0", told())
        // On trial there is nothing for a person to do, and once it is kept and the latest there is nothing to tell.
        say("version" to "0.2.0", "staged" to null, "restart" to null, "trying" to true)
        look()
        assertNull(told())
        say("trying" to false, "latest" to buildJsonObject { put("version", "0.2.0"); put("newer", false) })
        look()
        assertNull(told())
        assertEquals(emptyList<Pair<String, String>>(), asked)
    }

    @Test fun `an answer that is lost or cannot be read leaves what was told, and a server that cannot update itself tells nothing`() {
        idle("checked_at" to iso(clock), "latest" to out("0.2.0"))
        look()
        up = false
        look()
        assertEquals("Version 0.2.0 of the server is out", told())
        up = true
        garbled = true
        look()
        assertEquals("Version 0.2.0 of the server is out", told())
        garbled = false
        say("service" to false)
        look()
        assertNull(told())
    }

    @Test fun `nothing is told while the server restarts or does not answer`() {
        idle("checked_at" to iso(clock), "staged" to "0.2.0", "latest" to out("0.2.0"))
        val page = load()
        assertEquals("Version 0.2.0 of the server is ready", told())
        run(page.action("Restart the server"))
        assertNull(told())
        idle("version" to "0.2.0", "checked_at" to iso(clock), "latest" to out("0.3.0"))
        load()
        assertEquals("Version 0.3.0 of the server is out", told())
        // A server that was to restart by itself and says nothing is taken to be doing that.
        say("staged" to "0.3.0", "automatic" to "install")
        load()
        assertEquals("The server will restart into version 0.3.0", told())
        up = false
        load()
        assertNull(told())
        up = true
        look()
        assertEquals("The server will restart into version 0.3.0", told())
    }

    @Test fun `a restart asked for on the page and then left is followed to its end with the page shut`() {
        idle("checked_at" to iso(clock), "staged" to "0.2.0", "latest" to out("0.2.0"))
        run(load().action("Restart the server"))
        assertNull(told())
        // The page is shut from here. The server goes quiet, which is the restart and nothing to tell.
        up = false
        look()
        assertNull(told())
        // It is back on the version it was to become: the restart is over, and what is out since is told again.
        up = true
        idle("version" to "0.2.0", "checked_at" to iso(clock), "latest" to out("0.3.0"))
        look()
        assertEquals("Version 0.3.0 of the server is out", told())
        assertEquals("It has passed its trial and is kept · Looked for a newer one just now", load().info("Running").note)

        // One that never restarted is given up after a minute, and what still waits is told again.
        idle("version" to "0.2.0", "checked_at" to iso(clock), "staged" to "0.3.0", "latest" to out("0.3.0"))
        run(load().action("Restart the server"))
        look()
        assertNull(told())
        clock += 61_000
        look()
        assertEquals("Version 0.3.0 of the server is ready", told())
        assertEquals("The server has not restarted. It still runs version 0.2.0.", load().info("Went wrong").value)
    }

    @Test fun `a server that was to restart by itself and goes quiet tells nothing with the page shut, and tells again once it is back`() {
        idle("checked_at" to iso(clock), "staged" to "0.2.0", "automatic" to "install", "latest" to out("0.2.0"))
        look()
        assertEquals("The server will restart into version 0.2.0", told())
        // It answers with something that cannot be read. It is there, so that is no restart, and the line stays.
        garbled = true
        look()
        assertEquals("The server will restart into version 0.2.0", told())
        // The page takes no restart from it either: opened then, it still waits for the one that was planned.
        garbled = false
        assertEquals("The server restarts into it by itself as soon as no agent is working.$trialWords", load()[1].about)
        // Nor does the open page put the line away over such an answer, though it waits it out.
        garbled = true
        assertEquals(listOf("Was running", "The server does not answer"), load().infos().map { it.label })
        assertEquals("The server will restart into version 0.2.0", told())
        garbled = false
        look()
        assertEquals("The server will restart into version 0.2.0", told())
        // It says nothing: it is taken to be restarting, as the page takes it, and the line is put away.
        up = false
        look()
        assertNull(told())
        look()
        assertNull(told())
        // Back on the new version, with another out since.
        up = true
        idle("version" to "0.2.0", "checked_at" to iso(clock), "automatic" to "install", "latest" to out("0.3.0"))
        look()
        assertEquals("Version 0.3.0 of the server is out", told())
        // A server that was to do nothing and says nothing keeps its line: that is an answer lost, not a restart.
        up = false
        look()
        assertEquals("Version 0.3.0 of the server is out", told())
        up = true
        garbled = true
        look()
        assertEquals("Version 0.3.0 of the server is out", told())
    }

    @Test fun `a body that is no JSON from a server that was to restart keeps the line, until the server is gone`() {
        // The page asks as it does in the app: through the client, of a server that answers over the wire.
        val answers = AtomicReference("state")
        val state = AtomicReference("")
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/login" -> MockResponse().setBody("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                request.path == "/api/auth/me" -> MockResponse().setBody("""{"id":7}""")
                answers.get() == "gone" -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                answers.get() == "page" -> MockResponse().setBody("<p>Welcome</p>")
                request.path == "/api/serve/update" -> MockResponse().setBody(state.get())
                else -> MockResponse().setResponseCode(404).setBody("""{"error":"No such thing"}""")
            }
        }
        server.start()
        try {
            val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
            runBlocking { session.signIn("manu", "secret", remember = false) }
            val client = ServeClient(session)
            updates = ServerUpdates({ path, body -> client.ask(path, body) }, { clock }, ZoneOffset.UTC)
            idle("checked_at" to iso(clock), "staged" to "0.2.0", "automatic" to "install", "latest" to out("0.2.0"))
            state.set(JsonObject(said.toMap()).toString())
            look()
            assertEquals("The server will restart into version 0.2.0", told())
            // It answers well, with a page that is no JSON. That is no restart: the line stays, shut and open.
            answers.set("page")
            look()
            assertEquals("The server will restart into version 0.2.0", told())
            assertEquals(listOf("Was running", "The server does not answer"), load().infos().map { it.label })
            assertEquals("The server will restart into version 0.2.0", told())
            // Then it is gone, which is the restart, and the line is put away.
            answers.set("gone")
            look()
            assertNull(told())
            answers.set("state")
            look()
            assertEquals("The server will restart into version 0.2.0", told())
        } finally { server.shutdown() }
    }

    @Test fun `opened, it looks for a newer version by itself once, and says what runs and what is out`() {
        var page = load()
        assertEquals(listOf("update/check" to "{}"), asked)
        assertEquals(listOf(Field.Info("Running", "Version 0.1.0"), Field.Info("Looking for a new version", "Working…")), page.infos())
        // Nothing else can be asked for while the server is at it, and the page reads itself again meanwhile.
        assertEquals(emptyList<Field.Action>(), page.actions())
        assertEquals(1000L, again())

        idle("checked_at" to iso(clock), "latest" to out("0.2.0", "2026-12-20T10:00:00Z"))
        page = load()
        assertEquals(listOf(Field.Info("Running", "Version 0.1.0", "Looked for a newer one just now")), page.infos())
        assertEquals(listOf("Look for a newer version", "Install version 0.2.0"), page.actions().map { it.label })
        assertEquals("Released 20 Dec 2026 · Nothing stops until you restart the server", page.action("Install version 0.2.0").help)
        // A server that does not know of doing it by itself is not offered to, and has nothing to go back to.
        assertEquals(1, page.size)
        assertNull(again())
        // It is not asked to look again each time the page is read: after an hour, and then by the server's own word of when it looked.
        clock += 30 * 60_000
        assertEquals("Looked for a newer one 30 min ago", load().info("Running").note)
        assertEquals(1, times("update/check"))
        clock += 31 * 60_000
        load()
        assertEquals(2, times("update/check"))
        say("doing" to null, "checked_at" to iso(clock), "latest" to buildJsonObject { put("version", "0.1.0"); put("newer", false) })
        assertEquals("It is the latest · Looked for a newer one just now", load().info("Running").note)
        // Looking is asked for by hand as well.
        run(load().action("Look for a newer version"))
        assertEquals(3, times("update/check"))
    }

    @Test fun `a version is installed, restarted into when the person says, and kept after its trial`() {
        idle("checked_at" to iso(clock), "latest" to out("0.2.0"))
        // Installing puts it in place and stops nothing.
        run(load().action("Install version 0.2.0"))
        assertEquals("update/install" to """{"version":"0.2.0"}""", asked.last())
        var page = load()
        assertEquals(Field.Info("Fetching version 0.2.0", "Working…"), page.infos().last())
        assertEquals(emptyList<Field.Action>(), page.actions())
        say("doing" to null, "staged" to "0.2.0")
        page = load()
        assertEquals(listOf("", "Version 0.2.0 is ready"), page.map { it.title })
        assertEquals("It runs once the server is restarted.$trialWords", page[1].about)
        assertEquals(listOf("Look for a newer version", "Restart the server"), page.actions().map { it.label })
        assertEquals(0, asked.count { it.first == "restart" })

        // Restarting is asked for apart, and the question says what it interrupts at that moment.
        val restart = page.action("Restart the server")
        assertEquals("Restart now? 2 agents are working, and will be stopped and started again.", question(restart))
        working = 0
        assertEquals("Restart now? No agent is working.", question(restart))
        assertEquals(0, times("restart"))
        run(restart)
        assertEquals("restart" to """{"dry_run":false}""", asked.last())
        page = load()
        assertEquals(Field.Info("Restarting into version 0.2.0", "Restarting…", "Nothing else works until it is back. You can close this and come back."), page.infos().last())
        assertEquals(emptyList<Field.Action>(), page.actions())
        assertEquals(2000L, again())

        // The server is away for a while, which is not a failure of the page.
        up = false
        assertEquals("Restarting…", load().infos().last().value)
        clock += 3 * 60_000
        assertEquals("No answer for 3 minutes. It may still be bringing its databases up to date.", load().infos().last().note)
        // Then the version is on trial, and kept.
        say("version" to "0.2.0", "staged" to null, "trying" to true, "previous" to "0.1.0", "latest" to null)
        up = true
        page = load()
        assertEquals(Field.Info("Running", "Version 0.2.0", "It is on trial, and kept once it has answered for a minute. If it fails, version 0.1.0 comes back."), page.info("Running"))
        // Nothing is changed while a version is on trial; looking for another does no harm.
        assertEquals(listOf("Look for a newer version"), page.actions().map { it.label })
        assertEquals(3000L, again())
        say("trying" to false)
        page = load()
        assertEquals("It has passed its trial and is kept · Looked for a newer one 3 min ago", page.info("Running").note)
        assertEquals(listOf("Look for a newer version", "Go back to version 0.1.0"), page.actions().map { it.label })
        assertNull(again())
    }

    @Test fun `going back is an update like any other, and a version that fails its trial is said to be given up`() {
        idle("version" to "0.2.0", "previous" to "0.1.0", "checked_at" to iso(clock))
        val back = load().action("Go back to version 0.1.0")
        assertEquals("Go back to version 0.1.0?", back.confirm)
        run(back)
        var page = load()
        assertEquals("Version 0.1.0 is ready", page[1].title)
        run(page.action("Restart the server"))
        assertEquals("Restarting into version 0.1.0", load().infos().last().label)
        say("staged" to null, "rejected" to "0.1.0")
        page = load()
        assertEquals(Field.Info("Given up", "Version 0.1.0", "It did not work when it was tried, so version 0.2.0 came back."), page.info("Given up"))
        assertEquals(listOf("Look for a newer version"), page.actions().map { it.label })
        assertNull(again())
    }

    @Test fun `a change that is refused is said and can be asked for again, and one left unanswered is not called refused`() {
        idle("checked_at" to iso(clock), "latest" to out("0.3.0"))
        refusal = "Version 0.3.0 is still being tried."
        run(load().action("Install version 0.3.0"))
        var page = load()
        assertEquals(Field.Info("Went wrong", "Version 0.3.0 is still being tried."), page.info("Went wrong"))
        assertTrue(page.actions().any { it.label == "Install version 0.3.0" })
        // The server took it in and its answer never came. What it says next is what tells.
        refusal = null
        unanswered += "update/install"
        run(page.action("Install version 0.3.0"))
        assertEquals(Field.Info("Fetching version 0.3.0", "Working…"), load().infos().last())
        say("doing" to null, "staged" to "0.3.0")
        page = load()
        assertEquals("No answer came, so the server may or may not have taken this up.", page.info("Went wrong").value)
        assertEquals("Version 0.3.0 is ready", page[1].title)
        assertEquals(2, times("update/install"))

        // A restart that is refused leaves the server as it was, and can be asked for again.
        refusal = "Only an administrator may restart the server."
        val refused = assertThrows(ServeRefused::class.java) { run(page.action("Restart the server")) }
        assertEquals("Only an administrator may restart the server.", refused.message)
        refusal = null
        page = load()
        assertEquals(listOf("Running"), page.infos().map { it.label })
        assertTrue(page.actions().any { it.label == "Restart the server" })
        assertNull(again())
    }

    @Test fun `a server that says it restarts and does not is said not to have, after a minute`() {
        idle("checked_at" to iso(clock), "staged" to "0.2.0")
        run(load().action("Restart the server"))
        clock += 59_000
        assertEquals("Restarting into version 0.2.0", load().infos().last().label)
        clock += 2_000
        val page = load()
        assertEquals(Field.Info("Went wrong", "The server has not restarted. It still runs version 0.1.0."), page.info("Went wrong"))
        assertTrue(page.actions().any { it.label == "Restart the server" })
        assertNull(again())
    }

    @Test fun `a server that comes back as it was, with nothing left to restart into, is not waited for without end`() {
        idle("checked_at" to iso(clock), "staged" to "0.2.0")
        run(load().action("Restart the server"))
        // Somebody else took the version out meanwhile: the server answers, runs what it ran, and has nothing in place.
        say("staged" to null)
        assertEquals("Restarting into version 0.2.0", load().infos().last().label)
        assertEquals(2000L, again())
        clock += 61_000
        val page = load()
        assertEquals(Field.Info("Went wrong", "The server did not change to version 0.2.0. It runs version 0.1.0."), page.info("Went wrong"))
        assertEquals(listOf("Look for a newer version"), page.actions().map { it.label })
        assertEquals(1, page.size)
        assertNull(again())
    }

    @Test fun `an answer that does not say what runs is not taken for the state of the server`() {
        idle("checked_at" to iso(clock), "latest" to out("0.2.0"))
        run(load().action("Install version 0.2.0"))
        assertEquals("Fetching version 0.2.0", load().infos().last().label)
        // While the update is followed, the server answers with nothing in it, with no word of its service, and with no version.
        val whole = said.toMap()
        for (part in listOf<Map<String, JsonElement>>(emptyMap(), whole - "service", whole - "version", whole + ("version" to JsonPrimitive(" ")), whole + ("version" to JsonNull), whole + ("service" to JsonPrimitive("perhaps")))) {
            said.clear(); said.putAll(part)
            val page = load()
            // What was last known stands, nothing is offered on the strength of it, and the page goes on asking.
            assertEquals("$part", listOf("Was running", "The server does not answer"), page.infos().map { it.label })
            assertEquals("$part", "Version 0.1.0", page.info("Was running").value)
            assertEquals("$part", emptyList<Field.Action>(), page.actions())
            assertEquals("$part", 2000L, again())
        }
        // Then it answers in full, and the update is followed on from there.
        said.clear(); said.putAll(whole)
        say("doing" to null, "staged" to "0.2.0")
        val page = load()
        assertEquals(listOf("Running"), page.infos().map { it.label })
        assertEquals("Version 0.2.0 is ready", page[1].title)
        // With nothing under way, such an answer is a failure to read, and what the page showed stays under the warning.
        said.clear()
        assertEquals("The server's answer could not be read.", assertThrows(ServeUnavailable::class.java) { load() }.message)
        said.putAll(whole)
        assertEquals("Version 0.1.0", load().info("Running").value)
    }

    @Test fun `the server updates by itself if asked to, says by when, and can be held back`() {
        idle("checked_at" to iso(clock), "staged" to "0.4.0", "automatic" to "tell", "restart" to null)
        var page = load()
        assertEquals(Input.Choice("automatic", "When a new version is out", listOf("install" to "Install it and restart", "tell" to "Say so here", "off" to "Do not look for one"), "tell",
            "The server looks every few hours. To change over it restarts, when no agent is working, or after a while if one always is. A version that fails is taken out again and not tried twice."), page.form().all.single())
        assertEquals("By itself", page.form().label)
        assertEquals("It runs once the server is restarted.$trialWords", page[1].about)
        // What was not changed is not sent.
        save(page.form(), "tell")
        assertEquals(emptyList<Pair<String, String>>(), asked)
        save(page.form(), "install")
        assertEquals(listOf("update/automatic" to """{"mode":"install"}"""), asked)
        page = load()
        assertEquals("The server restarts into it by itself as soon as no agent is working, and at 11:00 at the latest.$trialWords", page[1].about)
        assertEquals(listOf("Restart the server now", "Do not restart by itself"), page[1].fields.map { (it as Field.Action).label })
        assertEquals("install", (page.form().all.single() as Input.Choice).value)
        // What it plans is watched, as it restarts the moment no agent is working.
        assertEquals(5000L, again())
        say("restart" to buildJsonObject { put("version", "0.4.0"); put("at_latest", "2026-12-27T09:05:00Z") })
        assertEquals("The server restarts into it by itself as soon as no agent is working, and on 27 Dec at 09:05 at the latest.$trialWords", load()[1].about)
        // With no agent at work the server restarts as soon as it plans to, so it may never say when.
        say("restart" to null)
        assertEquals("The server restarts into it by itself as soon as no agent is working.$trialWords", load()[1].about)
        assertEquals(5000L, again())

        // Going back to a person's hand calls the restart off.
        run(load().action("Do not restart by itself"))
        assertEquals("update/automatic" to """{"mode":"tell"}""", asked.last())
        page = load()
        assertEquals("It runs once the server is restarted.$trialWords", page[1].about)
        assertEquals(listOf("Restart the server"), page[1].fields.map { (it as Field.Action).label })
        assertNull(again())

        // A refusal is said where the choice was made, and so is an answer that never came, which is no refusal.
        refusal = "Only an administrator may change this."
        assertEquals("Only an administrator may change this.", assertThrows(ServeRefused::class.java) { save(page.form(), "off") }.message)
        assertEquals("tell", (load().form().all.single() as Input.Choice).value)
        refusal = null
        unanswered += "update/automatic"
        assertEquals("No clear answer came, so this may have been changed. Changing it again does no harm.", assertThrows(ServeUnavailable::class.java) { save(page.form(), "off") }.message)
        assertEquals("off", (load().form().all.single() as Input.Choice).value)
        // A way of doing it that this app has not heard of is shown as the server names it.
        say("automatic" to "weekly")
        assertEquals("weekly" to "weekly", (load().form().all.single() as Input.Choice).let { it.options.last().also { _ -> assertEquals("weekly", it.value) } })
    }

    @Test fun `while a restart the server planned is under way it is said to be away, and what it runs is said once it is back`() {
        for (works in listOf(true, false)) {
            updates = ServerUpdates(::ask, { clock }, ZoneOffset.UTC)
            up = true
            idle("version" to "0.4.0", "checked_at" to iso(clock), "staged" to "0.5.0", "automatic" to "install", "restart" to buildJsonObject { put("version", "0.5.0"); put("at_latest", iso(clock + 3_600_000)) })
            assertTrue(load().actions().any { it.label == "Do not restart by itself" })
            // It restarts when it had planned to, and nobody here asked. Nothing old can be pressed meanwhile.
            up = false
            var page = load()
            assertEquals(listOf(Field.Info("Was running", "Version 0.4.0", "Looked for a newer one just now"),
                Field.Info("The server does not answer", "Waiting…", "It was to restart into version 0.5.0, and may be doing that · This goes on by itself once it is back")), page.infos())
            assertEquals(1, page.size)
            assertEquals(emptyList<Field.Action>(), page.actions())
            assertEquals(2000L, again())
            clock += 2 * 60_000
            assertEquals("It was to restart into version 0.5.0, and may be doing that · No answer for 2 minutes · This goes on by itself once it is back", load().info("The server does not answer").note)

            if (works) say("version" to "0.5.0", "staged" to null, "restart" to null, "trying" to true, "previous" to "0.4.0") else say("staged" to null, "restart" to null, "rejected" to "0.5.0")
            up = true
            page = load()
            assertTrue(page.infos().none { it.label == "The server does not answer" })
            if (works) {
                assertTrue(page.info("Running").note, page.info("Running").note.startsWith("It is on trial"))
                say("trying" to false)
                assertTrue(load().info("Running").note.startsWith("It has passed its trial and is kept"))
            } else {
                assertEquals("Version 0.5.0", page.info("Given up").value)
                assertTrue(page.info("Running").note, "passed its trial" !in page.info("Running").note)
            }
            assertNull(again())
        }
        // A restart nobody announced, and too quick for the server to be missed, is noticed too.
        updates = ServerUpdates(::ask, { clock }, ZoneOffset.UTC)
        idle("version" to "0.5.0", "checked_at" to iso(clock), "staged" to "0.6.0", "automatic" to "install", "restart" to null)
        load()
        say("version" to "0.6.0", "staged" to null, "trying" to true, "previous" to "0.5.0")
        assertTrue(load().info("Running").note.startsWith("It is on trial"))
        say("trying" to false)
        assertTrue(load().info("Running").note.startsWith("It has passed its trial and is kept"))
    }

    @Test fun `a server that cannot be read says so, and one not run by its service is not asked to change`() {
        // Nothing is known yet, and nothing was under way: the page says it could not be read.
        up = false
        assertThrows(ServeUnavailable::class.java) { load() }
        up = true
        garbled = true
        assertEquals("The server's answer could not be read.", assertThrows(ServeUnavailable::class.java) { load() }.message)
        garbled = false
        idle("checked_at" to iso(clock))
        assertEquals(listOf("Running"), load().infos().map { it.label })
        // A server that goes quiet with nothing under way has failed to answer, and is not taken to be restarting.
        up = false
        assertThrows(ServeUnavailable::class.java) { load() }
        assertNull(again())
        up = true
        assertEquals(listOf("Running"), load().infos().map { it.label })

        // Only a server run by its service can change its version: it is told so, and asked for nothing.
        updates = ServerUpdates(::ask, { clock }, ZoneOffset.UTC)
        said.clear()
        say("version" to "0.1.0", "service" to false)
        val page = load()
        assertEquals(listOf(Field.Info("Running", "Version 0.1.0"), Field.Info("This server", "Cannot update itself", "It is not installed as a service.")), page.infos())
        assertEquals(emptyList<Field.Action>(), page.actions())
        assertEquals(emptyList<Pair<String, String>>(), asked)
        assertNull(again())
    }
}
