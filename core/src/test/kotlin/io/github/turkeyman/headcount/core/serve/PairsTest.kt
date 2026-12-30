package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.Went
import io.github.turkeyman.headcount.core.settings.attempt
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Pairing the company with another from the settings, against a company that answers as a Serve that pairs companies does. */
class PairsTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    private val start = Instant.parse("2026-12-30T10:00:00Z").toEpochMilli()
    @Volatile private var clock = start
    private val here = "5de8d453-here"
    private val far = "ddba403a-far"

    // What the company holds: its pairs by their ID, and how much its people wrote to each other company.
    @Volatile private var pairs = mapOf("p-1" to pair("p-1", "linux", "active", far, "c-linux", "headcount", "Headcount"))
    @Volatile private var chats = listOf(written("linux", far, "c-linux", true, 6, 0), written("openwatt", here, "c-watt", false, 3, 2), written("studio", null, null, false, 1, 1, certain = false))
    // How it takes a change: as asked, refusing in these words, doing it and losing its answer, or losing it undone.
    @Volatile private var refuses = emptyMap<String, String>()
    @Volatile private var loses = emptySet<String>()
    @Volatile private var drops = emptySet<String>()
    // Whether another manager invites a company of the same ID on the other server while this one invites.
    @Volatile private var rival = false
    // What it answers in place of what it holds, where that is not to be read.
    @Volatile private var instead = emptyMap<String, MockResponse>()
    // What it gives for an invitation it made, and what it says of one it is shown.
    @Volatile private var invitation = """{"pair":"p-2","invitation":"hc_pair_secret","until":"2026-12-30T10:15:00Z"}"""
    @Volatile private var shown = """{"invitation":{"pair":"p-9","from":{"server":"$far","company":"c-design","id":"design","title":"Design studio"},"address":"https://design.example","until":"2026-12-30T10:10:00Z","local":false}}"""

    private fun pair(id: String, name: String, state: String, server: String, company: String, short: String = "", title: String = "", local: Boolean = false, more: String = "") =
        """{"pair":"$id","name":"$name","state":"$state","peer":{"server":"$server","company":"$company","id":"$short","title":"$title"},"local":$local,"trouble":null,"code":null$more}"""
    private fun written(name: String, server: String?, company: String?, paired: Boolean, chats: Int, waiting: Int, certain: Boolean = true) =
        """{"name":"$name","server":${server?.let { "\"$it\"" }},"company":${company?.let { "\"$it\"" }},"paired":$paired,"chats":$chats,"waiting":$waiting,"since":${if (waiting > 0) "\"2026-12-28T10:00:00Z\"" else "null"},"certain":$certain}"""
    private fun word(body: String, key: String) = Regex("\"$key\":\"([^\"]*)\"").find(body)?.groupValues?.get(1)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty().removePrefix("/api/company/acme/")
                instead[path]?.let { return it }
                if (path == "/api/auth/login") return ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                if (path == "/api/auth/me") return ok("""{"id":7}""")
                if (path == "pairs") return ok("""{"server":"$here","company":"c-acme","operations":["chat"],"pairs":[${pairs.values.joinToString(",")}],"chats":[${chats.joinToString(",")}]}""")
                if (!path.startsWith("pairs/")) return MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                val body = request.body.readUtf8()
                posted += path to body
                refuses[path]?.let { return MockResponse().setResponseCode(400).setBody("""{"error":"$it"}""") }
                if (path == "pairs/invite" && rival) pairs = pairs + ("p-7" to pair("p-7", "theirs", "invited", far, word(body, "company").orEmpty()))
                if (path in drops) return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                val answer = when (path) {
                    "pairs/invite" -> { pairs = pairs + ("p-2" to pair("p-2", word(body, "name") ?: "theirs", "invited", word(body, "server") ?: here, word(body, "company").orEmpty(), local = word(body, "server") == null)); invitation }
                    "pairs/read" -> shown
                    "pairs/accept" -> { pairs = pairs + ("p-9" to pair("p-9", word(body, "name") ?: "design", "unconfirmed", far, "c-design", "design", "Design studio", more = ""","code":"ABCD-EFGH-JKLM"""").replace(""","code":null""", "")); """{"pair":"p-9"}""" }
                    "pairs/confirm" -> { pairs = pairs + ("p-2" to pairs.getValue("p-2").replace("\"accepted\"", "\"active\"")); "{}" }
                    "pairs/end" -> { pairs = pairs - word(body, "pair").orEmpty(); "{}" }
                    "pairs/drop" -> { chats = chats.map { if (word(it, "name") == word(body, "name")) it.replace(Regex("\"waiting\":\\d+"), "\"waiting\":0") else it }; """{"dropped":1}""" }
                    else -> return MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
                return if (path in loses) MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok(answer)
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private fun opened(): Pairs = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        val client = ServeClient(session)
        Pairs({ client.read("acme", "pairs") }, { path, body -> client.post("acme", path, body) }, "acme", { clock }, ZoneOffset.UTC)
    }
    private val page by lazy { opened() }
    private fun load(): List<Section> = runBlocking { page.page.load() }
    private fun List<Section>.titled(title: String) = single { it.title == title }
    private fun List<Section>.has(title: String) = any { it.title == title }
    private fun Section.info(label: String) = fields.filterIsInstance<Field.Info>().single { it.label == label }
    private fun Section.table() = fields.filterIsInstance<Field.Table>().single()
    private fun Section.form() = fields.filterIsInstance<Field.Form>().single()
    private fun Section.action(label: String) = fields.filterIsInstance<Field.Action>().single { it.label == label }
    private fun Field.Table.row(id: String) = rows.single { it.id == id }
    private fun Field.Table.offered(row: Row) = actions.filter { it.only(row) }.map { it.label }
    private fun went(what: suspend () -> Unit): Went = runBlocking { attempt(what) }
    private fun send(form: Field.Form, vararg typed: Pair<String, String>) = went { form.run(mapOf(*typed)) }
    private fun act(table: Field.Table, label: String, id: String) = went { table.actions.single { it.label == label }.run(table.row(id)) }
    private fun invite(vararg typed: Pair<String, String>) = send(load().titled("Paired companies").table().add!!, *typed)
    private val unknown = Went.Unknown::class.java

    @Test fun `the page says who the company is paired with, its own two IDs, and how much waits for each company`() {
        val now = load()
        assertEquals(listOf("Paired companies", "To be invited", "Chats with other companies", "Older chats with no company to pair"), now.map { it.title })
        assertEquals(listOf(Row("p-1", "linux", listOf("Headcount (headcount)", "Company ID c-linux", "Server ID $far", "On another server", "In use"))), now.titled("Paired companies").table().rows)
        // The two IDs are no secret, and are there to hand over.
        assertEquals(listOf(Field.Info("Company ID", "c-acme", copy = true), Field.Info("Server ID", here, copy = true)), now.titled("To be invited").fields)
        val chatted = now.titled("Chats with other companies").table()
        assertEquals(listOf(Row("$far/c-linux", "linux", listOf("6 chats", "Nothing waiting", "Paired")), Row("$here/c-watt", "openwatt", listOf("3 chats", "2 messages waiting, since 28 Dec", "Not paired"))), chatted.rows)
        // A paired company is neither invited nor given up; one that is not is both.
        assertEquals(listOf(emptyList(), listOf("Invite", "Give up what waits")), chatted.rows.map { chatted.offered(it) })
        val older = now.titled("Older chats with no company to pair").table()
        assertEquals(listOf(Row("older/studio", "studio", listOf("1 chat", "1 message waiting, since 28 Dec"))), older.rows)
        assertEquals("Give up the 1 message waiting under the name studio? It is never sent, and whoever wrote it is told.", older.actions.single().question(older.rows.single()))
        // A pair in use is read again every so often, as their server may go away.
        assertEquals(15_000L, page.page.again())
        assertEquals(emptyList<Pair<String, String>>(), posted)
    }

    @Test fun `an invitation is shown once to hand over, and is forgotten when it is handed over, taken up or over`() {
        assertEquals(Went.Done, invite("company" to "c-watt", "server" to "", "name" to "watt"))
        assertEquals(listOf("pairs/invite" to """{"company":"c-watt","name":"watt"}"""), posted)
        var now = load()
        val made = now.titled("Invitation for watt")
        assertEquals("Give it to a manager of that company, by a way you trust: whoever holds it can take it up. It works once, until 10:15, and is not shown again.", made.about)
        assertEquals(Field.Info("Invitation", "hc_pair_secret", copy = true, secret = true), made.info("Invitation"))
        // What waits for that company is sent when they take it up, as it is on this server.
        assertEquals("2 messages written here wait for it, since 28 Dec. They are sent at once when they take it up.", made.info("On pairing").value)
        val table = now.titled("Paired companies").table()
        assertEquals(listOf("watt", "Not known yet", "Company ID c-watt", "On this server", "Invited. Waiting for a manager of theirs to take it up.", "2 messages waiting here"), table.row("p-2").let { listOf(it.title) + it.lines })
        assertEquals(listOf(listOf("End"), listOf("Withdraw")), table.rows.map { table.offered(it) })
        assertEquals("Withdraw this? watt is not paired, and the invitation is over.", table.actions.single { it.label == "Withdraw" }.question(table.row("p-2")))
        // Its company is invited already, so its chats do not offer that again.
        assertEquals(listOf("Give up what waits"), now.titled("Chats with other companies").table().let { it.offered(it.row("$here/c-watt")) })
        // While it is being made the page is read again soon.
        assertEquals(3_000L, page.page.again())
        // Handed over: it is forgotten here, and the pair stands.
        assertEquals(Went.Done, went { made.action("Forget it here").run() })
        assertFalse(load().has("Invitation for watt"))

        // One between two servers says of the code, and is forgotten once it is taken up.
        assertEquals(Went.Done, act(table, "Withdraw", "p-2"))
        assertEquals(Went.Done, invite("company" to "c-far", "server" to far, "name" to ""))
        now = load()
        assertTrue(now.titled("Invitation for the other company").about.endsWith("When they have taken it up, their page shows a code. Ask them for it and enter it here."))
        assertEquals("Nothing written here waits for it.", now.titled("Invitation for the other company").info("On pairing").value)
        pairs = pairs + ("p-2" to pairs.getValue("p-2").replace("\"invited\"", "\"accepted\""))
        assertFalse(load().has("Invitation for the other company"))
        // And one that is over by the clock is forgotten too.
        assertEquals(Went.Done, act(load().titled("Paired companies").table(), "Withdraw", "p-2"))
        assertEquals(Went.Done, invite("company" to "c-far", "server" to far, "name" to "far"))
        assertTrue(load().has("Invitation for far"))
        clock = Instant.parse("2026-12-30T10:15:00Z").toEpochMilli()
        assertFalse(load().has("Invitation for far"))
    }

    @Test fun `an invitation whose answer is lost is told from what the server holds, and is never asked for twice`() {
        // Made, and its text lost: the list says so of it, and nothing is shown to hand over.
        loses = setOf("pairs/invite")
        assertEquals(Went.Done, invite("company" to "c-watt", "server" to "", "name" to "watt"))
        var now = load()
        assertFalse(now.has("Invitation for watt"))
        assertEquals("Invited, but the invitation was lost on its way here and cannot be shown again. Withdraw it and invite once more.", now.titled("Paired companies").table().row("p-2").lines[3])
        assertEquals(1, posted.size)
        // Made, and what came back is no invitation: lost in the same way.
        assertEquals(Went.Done, act(now.titled("Paired companies").table(), "Withdraw", "p-2"))
        loses = emptySet()
        for (odd in listOf("{}", """{"pair":"p-2","invitation":7,"until":"2026-12-30T10:15:00Z"}""", """{"pair":"p-2","invitation":"hc_pair_secret","until":"soon"}""", "[]")) {
            invitation = odd
            assertEquals(odd, Went.Done, invite("company" to "c-watt", "server" to "", "name" to "watt"))
            now = load()
            assertFalse(odd, now.has("Invitation for watt"))
            assertTrue(odd, now.titled("Paired companies").table().row("p-2").lines[3].startsWith("Invited, but the invitation was lost"))
            assertEquals(odd, Went.Done, act(now.titled("Paired companies").table(), "Withdraw", "p-2"))
        }
        // Not made: that is said, with what to do.
        posted.clear(); drops = setOf("pairs/invite")
        assertEquals(Went.Refused("No answer came, and no invitation was made. Invite again."), invite("company" to "c-watt", "server" to "", "name" to "watt"))
        // Nor does the server say what stands: it is not known, and is not called refused.
        instead = mapOf("pairs" to MockResponse().setResponseCode(503).setBody("""{"error":"Busy."}"""))
        val add = now.titled("Paired companies").table().add!!
        assertEquals(unknown, send(add, "company" to "c-watt", "server" to "", "name" to "watt").javaClass)
        instead = mapOf("pairs" to MockResponse().setBody("<p>Welcome</p>"))
        assertEquals(unknown, send(add, "company" to "c-watt", "server" to "", "name" to "watt").javaClass)
        assertEquals(3, posted.size)
        // What the company refuses is said as it says it.
        instead = emptyMap(); drops = emptySet(); refuses = mapOf("pairs/invite" to "Only a manager may pair the company.")
        assertEquals(Went.Refused("Only a manager may pair the company."), invite("company" to "c-watt", "server" to "", "name" to "watt"))
    }

    @Test fun `an invitation is read before it is taken up, and the code is shown only to who took it up`() {
        val take = load().titled("Paired companies").table().more.single()
        assertEquals("Take up an invitation", take.label)
        assertTrue((take.inputs.single() as io.github.turkeyman.headcount.core.settings.Input.Text).secret)
        assertEquals(Went.Done, send(take, "invitation" to " hc_pair_theirs "))
        assertEquals(listOf("pairs/read" to """{"invitation":"hc_pair_theirs"}"""), posted)
        var now = load()
        val from = now.titled("Invitation from Design studio")
        assertEquals("From a company on another server. This is what the invitation says of it: nothing is checked until their manager has entered your code.", from.about)
        assertEquals(listOf("Company" to "Design studio (design)", "Company ID" to "c-design", "Server ID" to far, "Your server connects to" to "https://design.example", "Good until" to "10:10",
            "On pairing" to "Nothing written here waits for it."), from.fields.filterIsInstance<Field.Info>().map { it.label to it.value })
        // The name it goes by is offered to call it, unless that is this company's own or a pair's already.
        assertEquals("design", from.form().inputs.single().start)
        // Left alone, nothing is taken up.
        assertEquals(Went.Done, went { from.action("Not now").run() })
        assertFalse(load().has("Invitation from Design studio"))
        assertEquals(1, posted.size)

        // Taken up: the code stands on the page of who took it up, to tell the other manager.
        send(take, "invitation" to "hc_pair_theirs")
        assertEquals(Went.Done, send(load().titled("Invitation from Design studio").form(), "name" to "design"))
        assertEquals("pairs/accept" to """{"invitation":"hc_pair_theirs","name":"design"}""", posted.last())
        now = load()
        assertFalse(now.has("Invitation from Design studio"))
        assertEquals(Field.Info("Code", "ABCD-EFGH-JKLM", copy = true, secret = true), now.titled("Tell design this code").fields.single())
        assertEquals("Waiting for their manager to enter your code.", now.titled("Paired companies").table().row("p-9").lines.last())

        // A lost answer is settled by what stands: taken up it goes on, and not taken up that is said.
        assertEquals(Went.Done, act(now.titled("Paired companies").table(), "Withdraw", "p-9"))
        send(take, "invitation" to "hc_pair_theirs")
        loses = setOf("pairs/accept")
        assertEquals(Went.Done, send(load().titled("Invitation from Design studio").form(), "name" to "design"))
        assertTrue(load().has("Tell design this code"))
        assertEquals(Went.Done, act(load().titled("Paired companies").table(), "Withdraw", "p-9"))
        send(take, "invitation" to "hc_pair_theirs")
        loses = emptySet(); drops = setOf("pairs/accept")
        assertEquals(Went.Refused("No answer came, and the invitation is not taken up yet. Pair again: it is taken up only once."), send(load().titled("Invitation from Design studio").form(), "name" to "design"))
        // It is still there to be taken up, until its time is over.
        assertTrue(load().has("Invitation from Design studio"))
        clock = Instant.parse("2026-12-30T10:10:00Z").toEpochMilli()
        assertFalse(load().has("Invitation from Design studio"))

        // What the server says of an invitation has to be made out before anything is offered on it.
        for (odd in listOf("{}", """{"invitation":{"pair":"p-9","until":"2026-12-30T10:10:00Z"}}""", """{"invitation":{"pair":"p-9","from":{},"until":"2026-12-30T10:10:00Z","local":false}}""", """{"invitation":{"pair":"p-9","from":{},"address":"https://x.example"}}""")) {
            shown = odd
            assertEquals(odd, unknown, send(take, "invitation" to "hc_pair_theirs").javaClass)
            assertFalse(odd, load().any { it.title.startsWith("Invitation from") })
        }
    }

    @Test fun `the manager who invited enters the other's code, and a pair is ended or withdrawn after a question`() {
        invite("company" to "c-far", "server" to far, "name" to "far")
        pairs = pairs + ("p-2" to pair("p-2", "far", "accepted", far, "c-far", "faraway", "Far Away", more = ""","address":"https://far.example""""))
        chats = chats + written("far", far, "c-far", false, 1, 1)
        var now = load()
        val confirm = now.titled("Confirm far")
        assertTrue(confirm.about.startsWith("A server took up your invitation and says it is Far Away (faraway). That is only its word: another company can go by the same name."))
        assertEquals(listOf("Company ID" to "c-far", "Server ID" to far, "Their server is at" to "https://far.example", "On pairing" to "1 message written here waits for it, since 28 Dec. It is sent at once when you confirm."),
            confirm.fields.filterIsInstance<Field.Info>().map { it.label to it.value })
        assertEquals("Taken up. Waiting for you to enter their code.", now.titled("Paired companies").table().row("p-2").lines[5])
        // What is typed of the code is not kept on the phone.
        assertTrue((confirm.form().inputs.single() as io.github.turkeyman.headcount.core.settings.Input.Text).secret)
        refuses = mapOf("pairs/confirm" to "That is not the code the other company's manager is shown.")
        assertEquals(Went.Refused("That is not the code the other company's manager is shown."), send(confirm.form(), "code" to "WXYZ"))
        // No answer, and the pair is as it was: that is said. No answer, and it is in use: it is done.
        refuses = emptyMap(); drops = setOf("pairs/confirm")
        assertEquals(Went.Refused("No answer came, and the pair is not confirmed. Enter their code again."), send(confirm.form(), "code" to " ABCD-EFGH-JKLM "))
        assertEquals("pairs/confirm" to """{"pair":"p-2","code":"ABCD-EFGH-JKLM"}""", posted.last())
        drops = emptySet(); loses = setOf("pairs/confirm")
        assertEquals(Went.Done, send(confirm.form(), "code" to "ABCD-EFGH-JKLM"))
        loses = emptySet()
        now = load()
        assertFalse(now.has("Confirm far"))
        val table = now.titled("Paired companies").table()
        assertEquals("In use", table.row("p-2").lines[5])

        // Ending asks first, by the name of the pair, and a lost answer is settled by whether the pair still stands.
        assertEquals(listOf("End"), table.offered(table.row("p-2")))
        assertEquals("End the pair with far? Nothing more is sent either way until a manager of each agrees again. Their chats stay to be read.", table.actions.single { it.label == "End" }.question(table.row("p-2")))
        drops = setOf("pairs/end")
        assertEquals(Went.Refused("No answer came, and it stands as before. Do that again."), act(table, "End", "p-2"))
        drops = emptySet(); loses = setOf("pairs/end")
        assertEquals(Went.Done, act(table, "End", "p-2"))
        assertEquals(listOf("p-1"), load().titled("Paired companies").table().rows.map { it.id })
        // A pair whose server cannot be reached says so.
        pairs = mapOf("p-1" to pairs.getValue("p-1").replace(""""trouble":null""", """"trouble":"connection refused""""))
        assertEquals("In use, but their server cannot be reached just now: connection refused", load().titled("Paired companies").table().row("p-1").lines.last())
    }

    @Test fun `what waits for a company is given up after a question, and a company that chats is invited from its line`() {
        var chatted = load().titled("Chats with other companies").table()
        assertEquals("Give up the 2 messages waiting for openwatt? They are never sent, and whoever wrote them is told.", chatted.actions.single { it.label == "Give up what waits" }.question(chatted.row("$here/c-watt")))
        // No answer, and they wait as before: that is said. No answer, and nothing waits: it is done.
        drops = setOf("pairs/drop")
        assertEquals(Went.Refused("No answer came, and they wait as before. Give them up again."), act(chatted, "Give up what waits", "$here/c-watt"))
        assertEquals("pairs/drop" to """{"name":"openwatt","server":"$here","company":"c-watt"}""", posted.last())
        drops = emptySet(); loses = setOf("pairs/drop")
        assertEquals(Went.Done, act(chatted, "Give up what waits", "$here/c-watt"))
        loses = emptySet()
        chatted = load().titled("Chats with other companies").table()
        assertEquals(listOf("3 chats", "Nothing waiting", "Not paired"), chatted.row("$here/c-watt").lines)
        assertEquals(listOf("Invite"), chatted.offered(chatted.row("$here/c-watt")))
        // An older chat is given up by its name alone, as no company can be told for it.
        val older = load().titled("Older chats with no company to pair").table()
        assertEquals(Went.Done, act(older, "Give up what waits", "older/studio"))
        assertEquals("pairs/drop" to """{"name":"studio"}""", posted.last())
        assertEquals(emptyList<String>(), load().titled("Older chats with no company to pair").table().let { it.offered(it.rows.single()) })
        // Inviting from the line of a company that chats sends its two IDs and the name it is written to by.
        assertEquals(Went.Done, act(chatted, "Invite", "$here/c-watt"))
        assertEquals("pairs/invite" to """{"company":"c-watt","server":"$here","name":"openwatt"}""", posted.last())
        // It is on this server, so no code is asked for.
        assertFalse(load().titled("Invitation for openwatt").about.contains("code"))
    }

    @Test fun `an answer that cannot be made out is not read as no pairs, and the page is offered only where the server tells of pairs`() {
        load()
        for (odd in listOf("[]", "{}", """{"server":"$here","company":"c-acme","pairs":{},"chats":[]}""", """{"server":"$here","company":"c-acme","pairs":[],"chats":"none"}""", """{"server":"$here","pairs":[],"chats":[]}""",
            """{"server":"$here","company":"c-acme","pairs":[{"pair":"p-1","name":"linux","state":"active"}],"chats":[]}""", """{"server":"$here","company":"c-acme","pairs":[{"pair":7,"name":"linux","state":"active","peer":{}}],"chats":[]}""",
            """{"server":"$here","company":"c-acme","pairs":["p-1"],"chats":[]}""", """{"server":"$here","company":"c-acme","pairs":[],"chats":[{"name":"linux","waiting":"2"}]}""", "<p>Welcome</p>")) {
            instead = mapOf("pairs" to MockResponse().setBody(odd))
            assertTrue(odd, went { page.page.load() } is Went.Unknown)
            // What was last read stands, so the page goes on reading.
            assertEquals(odd, 15_000L, page.page.again())
        }
        // A server that does not pair companies, or does not for this person, is not offered the page; one that fails to say is asked again.
        val other = opened()
        assertFalse(other.offered)
        assertNull(other.page.again())
        for (no in listOf(MockResponse().setResponseCode(404).setBody("""{"error":"No pairs"}"""), MockResponse().setResponseCode(403).setBody("""{"error":"Only a manager"}"""), MockResponse().setResponseCode(503).setBody("""{"error":"Busy."}"""), MockResponse().setBody("{}"))) {
            instead = mapOf("pairs" to no)
            runBlocking { other.look() }
            assertFalse(other.offered)
        }
        instead = emptyMap()
        runBlocking { other.look() }
        assertTrue(other.offered)
        assertEquals(emptyList<Pair<String, String>>(), posted)
    }

    @Test fun `an invitation made meanwhile to a company of the same ID on another server is not taken for the lost one`() {
        val lost = "Invited, but the invitation was lost on its way here and cannot be shown again. Withdraw it and invite once more."
        fun marked() = load().titled("Paired companies").table().rows.filter { lost in it.lines }.map { it.id }
        // Not made: the other invitation is new and to the same company ID, and is on another server, so nothing is marked.
        rival = true
        drops = setOf("pairs/invite")
        assertEquals(Went.Refused("No answer came, and no invitation was made. Invite again."), invite("company" to "c-watt", "server" to "", "name" to "watt"))
        assertEquals(listOf(listOf("p-1", "p-7"), emptyList<String>()), listOf(load().titled("Paired companies").table().rows.map { it.id }, marked()))
        // Made on this server, with no server named: it is the one marked, and not the other.
        drops = emptySet(); loses = setOf("pairs/invite")
        assertEquals(Went.Done, invite("company" to "c-watt", "server" to "", "name" to "watt"))
        assertEquals(listOf("p-2"), marked())
    }

    @Test fun `a question asked of an invitation is not carried out on the pair it has become`() {
        assertEquals(Went.Done, invite("company" to "c-far", "server" to far, "name" to "far"))
        val asked = load().titled("Paired companies").table()
        assertEquals(listOf("Withdraw", null), listOf(asked.asked(asked.row("p-2"), "Withdraw")?.label, asked.asked(asked.row("p-2"), "End")?.label))
        // The other manager agrees while the question is open. The table read again no longer has the question's action for the row.
        pairs = pairs + ("p-2" to pairs.getValue("p-2").replace("\"invited\"", "\"active\""))
        val now = load().titled("Paired companies").table()
        assertEquals(listOf(null, "End"), listOf(now.asked(now.row("p-2"), "Withdraw")?.label, now.asked(now.row("p-2"), "End")?.label))
        // Sent all the same, from the table as it was: it is read again first, and the pair is left alone.
        val before = posted.size
        assertEquals(Went.Refused("It is paired by now. End it instead."), act(asked, "Withdraw", "p-2"))
        assertEquals(listOf(before, true), listOf(posted.size, "p-2" in pairs))
        // And an end asked of a pair is not carried out on what is no longer one.
        pairs = pairs + ("p-2" to pairs.getValue("p-2").replace("\"active\"", "\"invited\""))
        assertEquals(Went.Refused("It is no longer paired. Withdraw it instead."), act(now, "End", "p-2"))
        assertEquals(listOf(before, true), listOf(posted.size, "p-2" in pairs))
        // Where it cannot be read how it stands, nothing is sent either.
        instead = mapOf("pairs" to MockResponse().setBody("not json"))
        assertEquals(unknown, act(now, "End", "p-2").javaClass)
        assertEquals(before, posted.size)
    }
}
