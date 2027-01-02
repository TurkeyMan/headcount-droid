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

/** Access between the company and others from the settings, against a company that answers as a Serve that keeps such access does. */
class AccessTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    private val start = Instant.parse("2026-12-30T10:00:00Z").toEpochMilli()
    @Volatile private var clock = start
    private val here = "5de8d453-here"
    private val far = "ddba403a-far"

    // What the company holds: its requests by their ID, and how much its people wrote to each other company.
    @Volatile private var requests = mapOf("r-1" to req("r-1", "asked", "active", far, "c-linux", "headcount", "Headcount", name = "linux", identity = "checked"))
    @Volatile private var chats = listOf(written("linux", far, "c-linux", true, 6, 0), written("openwatt", here, "c-watt", false, 3, 2), written("studio", null, null, false, 1, 1, certain = false))
    // The companies of the server that the person can open.
    @Volatile private var companies = """[{"id":"acme","name":"Acme","uid":"c-acme"},{"id":"watt","name":"Openwatt","uid":"c-watt"},{"id":"old","name":"Old"}]"""
    // How it takes a change: refusing in these words, or doing it and losing its answer.
    @Volatile private var refuses = emptyMap<String, String>()
    @Volatile private var loses = emptySet<String>()
    // Whether the person manages the company Openwatt too, which then answers them as it answers its managers; how much
    // written there waits for this company, how much a request made here says waits for it, and whether a request is
    // said to have been there already.
    @Volatile private var manages = false
    @Volatile private var thereWaits = 0
    @Volatile private var asksWaiting = 0
    @Volatile private var again = false
    // What it answers in place of what it holds, where that is not to be read.
    @Volatile private var instead = emptyMap<String, MockResponse>()

    private fun req(id: String, direction: String, state: String, server: String, company: String, short: String = "", title: String = "", local: Boolean = false, name: String = "",
        terms: String = "t-1", missing: List<String> = emptyList(), identity: String = "claimed", more: String = "") =
        """{"request":"$id","direction":"$direction","state":"$state","name":"$name","local":$local,"peer":{"server":"$server","company":"$company","id":"$short","title":"$title","address":""},""" +
            """"identity":"$identity","permissions":{"ours":["chat"],"theirs":["chat"]},"missing":[${missing.joinToString(",") { "\"$it\"" }}],"terms":"$terms","waiting":0$more}"""
    private fun written(name: String, server: String?, company: String?, paired: Boolean, chats: Int, waiting: Int, certain: Boolean = true) =
        """{"name":"$name","server":${server?.let { "\"$it\"" }},"company":${company?.let { "\"$it\"" }},"paired":$paired,"chats":$chats,"waiting":$waiting,"since":${if (waiting > 0) "\"2026-12-28T10:00:00Z\"" else "null"},"certain":$certain}"""
    private fun word(body: String, key: String) = Regex("\"$key\":\"([^\"]*)\"").find(body)?.groupValues?.get(1)
    /** A request between this company and Openwatt as Openwatt is told it. */
    private fun mirrored(request: String) = request.replace("\"direction\":\"asked\"", "\"direction\":\"received\"").replace("\"company\":\"c-watt\"", "\"company\":\"c-acme\"").replace(Regex("\"waiting\":\\d+"), "\"waiting\":$thereWaits")
    private fun becomes(id: String, was: String, now: String) { requests = requests + (id to requests.getValue(id).replace(was, now)) }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                if (request.path == "/api/auth/login") return ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                if (request.path == "/api/auth/me") return ok("""{"id":7}""")
                if (request.path == "/api/company-registry") return ok("""{"companies":$companies}""")
                val beside = request.path.orEmpty().removePrefix("/api/company/watt/")
                if (manages && beside == "access") return ok("""{"server":"$here","company":"c-watt","address":"","operations":["chat"],"access":[${requests.values.filter { word(it, "company") == "c-watt" }.joinToString(",") { mirrored(it) }}],"chats":[${written("acme", here, "c-acme", false, 1, thereWaits)}]}""")
                if (manages && beside == "access/grant") {
                    val granted = request.body.readUtf8()
                    posted += "watt:access/grant" to granted
                    val id = word(granted, "request").orEmpty()
                    becomes(id, "\"state\":\"asked\"", "\"state\":\"active\"")
                    return ok("""{"access":${mirrored(requests.getValue(id))}}""")
                }
                val path = request.path.orEmpty().removePrefix("/api/company/acme/")
                instead[path]?.let { return it }
                if (path == "access") return ok("""{"server":"$here","company":"c-acme","address":"","operations":["chat"],"access":[${requests.values.joinToString(",")}],"chats":[${chats.joinToString(",")}]}""")
                if (!path.startsWith("access/")) return MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                val body = request.body.readUtf8()
                posted += path to body
                refuses[path]?.let { return MockResponse().setResponseCode(400).setBody("""{"error":"$it"}""") }
                val id = word(body, "request").orEmpty()
                // A grant or a check names the request as it was shown: one that changed since is refused as that.
                if (path in setOf("access/grant", "access/check") && word(body, "terms") != word(requests[id].orEmpty(), "terms"))
                    return MockResponse().setResponseCode(409).setBody("""{"error":"The request changed since it was shown.","code":"changed"}""")
                val answer = when (path) {
                    "access/ask" -> {
                        val to = word(body, "server").orEmpty()
                        requests = requests + ("r-2" to req("r-2", "asked", "asked", to, word(body, "company").orEmpty(), local = to == here, name = word(body, "name").orEmpty(), missing = if (to == here) listOf("grant") else listOf("grant", "check"),
                            more = ""","deadline":"2027-01-13T10:00:00Z"""").replace("\"waiting\":0", "\"waiting\":$asksWaiting"))
                        """{"access":${requests.getValue("r-2")},"again":$again}"""
                    }
                    "access/grant" -> { becomes(id, "\"state\":\"asked\"", "\"state\":\"active\""); """{"access":${requests.getValue(id)}}""" }
                    "access/check" -> { becomes(id, "\"identity\":\"claimed\"", "\"identity\":\"checked\""); becomes(id, "\"check\"", "\"their_check\""); """{"access":${requests.getValue(id)}}""" }
                    "access/end" -> { becomes(id, Regex("\"state\":\"[a-z]+\"").find(requests.getValue(id))!!.value, "\"state\":\"ended\""); """{"access":${requests.getValue(id)}}""" }
                    "access/text" -> """{"text":"hc_access_r-2_text"}"""
                    "access/open" -> {
                        requests = requests + ("r-9" to req("r-9", "received", "asked", far, "c-design", "design", "Design studio", missing = listOf("grant", "check")))
                        """{"access":${requests.getValue("r-9")}}"""
                    }
                    "access/drop" -> { chats = chats.map { if (word(it, "name") == word(body, "name")) it.replace(Regex("\"waiting\":\\d+"), "\"waiting\":0") else it }; """{"dropped":1}""" }
                    else -> return MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
                return if (path in loses) MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok(answer)
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private fun opened(): Access = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        val client = ServeClient(session)
        Access({ path -> client.read("acme", path) }, { path, body -> client.post("acme", path, body) }, "acme", "this server", { client.companies() },
            { to -> Access.Side({ path -> client.read(to.id, path) }, { path, body -> client.post(to.id, path, body) }) }, { clock }, ZoneOffset.UTC)
    }
    private val page by lazy { opened() }
    private fun load(): List<Section> = runBlocking { page.page.load() }
    private fun List<Section>.titled(title: String) = single { it.title == title }
    private fun List<Section>.has(title: String) = any { it.title == title }
    private fun Section.info(label: String) = fields.filterIsInstance<Field.Info>().single { it.label == label }
    private fun Section.table() = fields.filterIsInstance<Field.Table>().single()
    private fun Section.form(label: String) = fields.filterIsInstance<Field.Form>().single { it.label == label }
    private fun Section.action(label: String) = fields.filterIsInstance<Field.Action>().single { it.label == label }
    private fun Section.labels() = fields.map { when (it) { is Field.Info -> it.label; is Field.Form -> it.label; is Field.Action -> it.label; is Field.Table -> it.label } }
    private fun Field.Table.row(id: String) = rows.single { it.id == id }
    private fun Field.Table.offered(row: Row) = actions.filter { it.only(row) }.map { it.label }
    private fun went(what: suspend () -> Unit): Went = runBlocking { attempt(what) }
    private fun send(form: Field.Form, vararg typed: Pair<String, String>) = went { form.run(mapOf(*typed)) }
    private fun act(table: Field.Table, label: String, id: String) = went { table.actions.single { it.label == label }.run(table.row(id)) }
    private fun listed() = load().titled("Companies with access").table()
    private val changed = "The request is no longer what you were shown. It is shown anew below: look at it again."

    @Test fun `the page says which companies have access, the company's own IDs, and how much waits for each company`() {
        val now = load()
        assertEquals(listOf("Companies with access", "To be asked by its IDs", "Chats with other companies", "Older chats with no company to ask"), now.map { it.title })
        val table = now.titled("Companies with access").table()
        assertEquals(listOf(Row("r-1", "linux", listOf("Headcount (headcount)", "Company ID c-linux", "Server ID $far", "On another server", "In use"))), table.rows)
        assertEquals(listOf("Open", "End"), table.offered(table.rows.single()))
        // A company of this server that the person can open is chosen from a list; one without a lasting ID, and this company itself, are not in it.
        assertEquals(listOf("Ask a company", "Ask a company by its IDs", "Open a request given as text"), listOf(table.add!!.label) + table.more.map { it.label })
        assertEquals(listOf("c-watt" to "Openwatt · this server"), (table.add!!.inputs.first() as io.github.turkeyman.headcount.core.settings.Input.Choice).options)
        // The two IDs are no secret, and are there to hand over.
        assertEquals(listOf(Field.Info("Company ID", "c-acme", copy = true), Field.Info("Server ID", here, copy = true)), now.titled("To be asked by its IDs").fields.take(2))
        val chatted = now.titled("Chats with other companies").table()
        assertEquals(listOf(Row("$far/c-linux", "linux", listOf("6 chats", "Nothing waiting", "Has access")), Row("$here/c-watt", "openwatt", listOf("3 chats", "2 messages waiting, since 28 Dec", "No access"))), chatted.rows)
        assertEquals(listOf(emptyList(), listOf("Ask", "Give up what waits")), chatted.rows.map { chatted.offered(it) })
        val older = now.titled("Older chats with no company to ask").table()
        assertEquals("Give up the 1 message waiting under the name studio? It is never sent, and whoever wrote it is told.", older.actions.single().question(older.rows.single()))
        // Access in use is read again every so often, as their server may go away. Nothing was asked of the server but to read.
        assertEquals(15_000L, page.page.again())
        assertEquals(emptyList<Pair<String, String>>(), posted)
    }

    @Test fun `a company of this server is asked only once the person has seen what is asked and of whom`() {
        assertEquals(Went.Done, send(listed().add!!, "to" to "c-watt", "name" to "watt"))
        val shown = load()
        val asking = shown.first()
        assertEquals("Ask Openwatt for access", asking.title)
        assertEquals(listOf("Openwatt (watt)", "this server, as yours", "acme, on this server", "watt"), listOf("Their company", "On", "Your company", "You call it").map { asking.info(it).value })
        assertEquals("Chat, both ways: the people of each company can write to those of the other.", asking.info("Asked for").value)
        // Nothing is sent until they say so, and leaving it sends nothing.
        assertEquals(emptyList<Pair<String, String>>(), posted)
        assertEquals(Went.Done, went { asking.action("Not now").run() })
        assertFalse(load().has("Ask Openwatt for access"))
        assertEquals(emptyList<Pair<String, String>>(), posted)
        // Asked, it names the company by both IDs, and the request is then shown in full.
        assertEquals(Went.Done, send(listed().add!!, "to" to "c-watt", "name" to "watt"))
        assertEquals(Went.Done, went { load().first().action("Ask").run() })
        assertEquals(listOf("access/ask" to """{"to":{"server":"$here","company":"c-watt"},"permissions":{"ours":["chat"],"theirs":["chat"]},"name":"watt"}"""), posted.toList())
        val after = load()
        val request = after.first()
        assertEquals("Your request to watt", request.title)
        assertEquals(listOf("A company of this server", "Asked. Waiting for a manager of theirs to grant it."), listOf(request.info("Who it is").value, request.info("State").value))
        // On one server nothing is handed over by hand, and no code is asked for.
        assertEquals(listOf("Company", "On", "Who it is", "Asked for", "State", "Withdraw", "Close"), request.labels())
        // A request under way is read again soon; one asked already is no longer offered to be asked.
        assertEquals(3_000L, page.page.again())
        assertEquals("Ask a company by its IDs", listed().add!!.label)
        assertEquals(Went.Done, went { request.action("Close").run() })
        assertFalse(load().has("Your request to watt"))
    }

    @Test fun `who manages both companies gives them access with one yes, once both say what was shown`() {
        manages = true; asksWaiting = 2; thereWaits = 1
        assertEquals(Went.Done, send(listed().add!!, "to" to "c-watt", "name" to "watt"))
        val giving = load().first()
        assertEquals("Give Openwatt and your company access to each other", giving.title)
        assertEquals(listOf("Openwatt (watt)", "this server, as yours", "acme, on this server", "2 messages written in your company wait for Openwatt, and 1 message written in Openwatt waits for yours. Giving access sends them at once.", "watt"),
            listOf("Their company", "On", "Your company", "On giving", "You call it").map { giving.info(it).value })
        assertEquals(listOf("Company ID c-watt", "Company ID c-acme"), listOf(giving.info("Their company").note, giving.info("Your company").note))
        // Both companies were read for that, and nothing was sent.
        assertEquals(emptyList<Pair<String, String>>(), posted)
        // Something changes before the yes: nothing is sent, and the person is shown what is said now.
        thereWaits = 3
        assertEquals(Went.Done, went { giving.action("Give access").run() })
        val anew = load()
        assertEquals("Something is no longer as you were shown, and nothing was sent. It is shown anew below: look at it again.", anew.first().info("Mind").value)
        assertTrue(anew[1].info("On giving").value.contains("3 messages written in Openwatt wait for yours"))
        assertEquals(emptyList<Pair<String, String>>(), posted)
        // Their yes to that asks as this company and grants as the other, naming the request as the other was told it.
        assertEquals(Went.Done, went { anew[1].action("Give access").run() })
        assertEquals(listOf("access/ask" to """{"to":{"server":"$here","company":"c-watt"},"permissions":{"ours":["chat"],"theirs":["chat"]},"name":"watt"}""",
            "watt:access/grant" to """{"request":"r-2","terms":"t-1"}"""), posted.toList())
        val given = load()
        assertFalse(given.any { it.title.startsWith("Give ") })
        assertFalse(given.first().fields.any { it is Field.Info && it.label == "Mind" })
        assertEquals("In use", given.titled("Your request to watt").info("State").value)
    }

    @Test fun `a step that does not come out as shown ends the giving, and what was made by then stays a request to decide about`() {
        asksWaiting = 2
        // Whoever does not manage the other company is asked as before.
        assertEquals(Went.Done, send(listed().add!!, "to" to "c-watt", "name" to ""))
        val asking = load().first()
        assertEquals("Ask Openwatt for access", asking.title)
        assertEquals(Went.Done, went { asking.action("Not now").run() })
        manages = true
        assertEquals(Went.Done, send(listed().add!!, "to" to "c-watt", "name" to ""))
        // The server says the request was there already: it is not this yes that made it, so it is not granted with it.
        again = true
        assertEquals(Went.Done, went { load().first().action("Give access").run() })
        assertEquals(listOf("access/ask"), posted.map { it.first })
        val now = load()
        assertEquals("There was a request between the two already, or the server made another than was asked for. It went no further. A request that was made by then is one like any other: " +
            "what stands is shown below, for you to decide about.", now.first().info("Mind").value)
        assertEquals(listOf(false, "Asked. Waiting for a manager of theirs to grant it."), listOf(now.any { it.title.startsWith("Give ") }, now[1].info("State").value))
        // Something stands between the two now, so giving both at once is no longer offered.
        assertEquals("Ask a company by its IDs", listed().add!!.label)
    }

    @Test fun `a request that waits here is shown in full, and a grant names what was shown`() {
        requests = requests + ("r-5" to req("r-5", "received", "asked", here, "c-watt", "watt", "Openwatt", local = true, missing = listOf("grant"), more = ""","waiting":2""").replace(""","waiting":0""", ""))
        val request = load().first()
        assertEquals("Openwatt asks for access", request.title)
        assertEquals(listOf("Openwatt (watt)", "Asks for access. Not answered yet.", "2 messages written here wait for it, and are sent at once when access begins."),
            listOf(request.info("Company").value, request.info("State").value, request.info("On granting").value))
        val grant = request.form("Grant")
        assertEquals(listOf("watt", "It begins at once."), listOf((grant.inputs.single() as io.github.turkeyman.headcount.core.settings.Input.Text).value, grant.about))
        // The request changes before the person answers: what they were shown is not what is granted.
        becomes("r-5", "\"terms\":\"t-1\"", "\"terms\":\"t-2\"")
        assertEquals(Went.Done, send(grant, "name" to "watt"))
        assertEquals(listOf("access/grant" to """{"request":"r-5","terms":"t-1","name":"watt"}"""), posted.toList())
        val anew = load()
        assertEquals(changed, anew.first().info("Mind").value)
        assertEquals("Asks for access. Not answered yet.", anew.titled("Openwatt asks for access").info("State").value)
        // Shown anew, it is granted as it now is.
        assertEquals(Went.Done, send(anew.titled("Openwatt asks for access").form("Grant"), "name" to ""))
        assertEquals("access/grant" to """{"request":"r-5","terms":"t-2"}""", posted.last())
        val granted = load()
        assertFalse(granted.has("Openwatt asks for access"))
        assertFalse(granted.first().fields.any { it is Field.Info && it.label == "Mind" })
        assertTrue("In use" in listed().row("r-5").lines)
    }

    @Test fun `ending is asked about as the request stands, and one that has come to something else meanwhile is left alone`() {
        requests = requests + ("r-5" to req("r-5", "received", "asked", here, "c-watt", "watt", "Openwatt", local = true, missing = listOf("grant")))
        val table = listed()
        assertEquals(listOf(listOf("Open", "End"), listOf("Open", "Refuse")), table.rows.map { table.offered(it) })
        assertEquals("Refuse Openwatt? It is final: they would have to ask again.", table.actions.single { it.label == "Refuse" }.question(table.row("r-5")))
        assertEquals("End the access between Headcount and your company? Nothing more is sent either way until one asks again and the other grants it. Their chats stay to be read.",
            table.actions.single { it.label == "End" }.question(table.row("r-1")))
        // Another manager grants it while this one is asked whether to refuse: access that began is not ended under that question.
        becomes("r-5", "\"state\":\"asked\"", "\"state\":\"active\"")
        assertEquals(Went.Refused("It is no longer as it was when you were asked. Look at it again."), act(table, "Refuse", "r-5"))
        assertEquals(emptyList<Pair<String, String>>(), posted)
        // Asked about as it stands, it ends, and is then among what is no longer in use.
        val now = listed()
        assertEquals(Went.Done, act(now, "End", "r-5"))
        assertEquals(listOf("access/end" to """{"request":"r-5"}"""), posted.toList())
        val over = load()
        assertEquals(listOf("r-1"), over.titled("Companies with access").table().rows.map { it.id })
        assertEquals(listOf(Row("r-5", "Openwatt", listOf("Openwatt (watt)", "Company ID c-watt", "Ended"))), over.titled("No longer in use").table().rows)
        // One that is over already is not ended again.
        assertEquals(Went.Done, act(now, "End", "r-5"))
        assertEquals(1, posted.size)
    }

    @Test fun `a company of another server is asked by its IDs, handed the request as a text, and checked by the code its manager tells`() {
        assertEquals(Went.Done, send(listed().more.single { it.label == "Ask a company by its IDs" }, "company" to " c-design ", "server" to far, "name" to "design"))
        val asking = load().first()
        assertEquals("Ask a company for access", asking.title)
        assertEquals(listOf("c-design", far), listOf(asking.info("Their company ID").value, asking.info("Their server ID").value))
        assertTrue(asking.info("How it gets there").value.contains("as a text"))
        assertEquals(Went.Done, went { asking.action("Ask").run() })
        assertEquals(listOf("access/ask" to """{"to":{"server":"$far","company":"c-design"},"permissions":{"ours":["chat"],"theirs":["chat"]},"name":"design"}"""), posted.toList())
        val request = load().titled("Your request to design")
        assertEquals("It is on another server, and what is said of it here is only its word until a manager of yours has checked it.", request.about)
        assertEquals(listOf("Not known yet", "Not checked", "Asked. Their company is not checked yet."), listOf("Company", "Who it is", "State").map { request.info(it).value })
        // Nothing is granted there yet, so no code can be entered; the request goes over as a text that holds no secret.
        assertEquals(listOf("Company", "On", "Who it is", "Asked for", "State", "Show it as text", "Withdraw", "Close"), request.labels())
        assertEquals(Went.Done, went { request.action("Show it as text").run() })
        assertEquals(Field.Info("As text", "hc_access_r-2_text", "Give it to a manager of theirs, who opens it on this page of their company. It holds no secret, and allows nothing by itself.", copy = true),
            load().titled("Your request to design").info("As text"))
        // Their manager grants it, which starts the hour of the codes: this page shows its own, as a secret, and takes theirs.
        requests = requests + ("r-2" to req("r-2", "asked", "granted", far, "c-design", "design", "Design studio", name = "design", missing = listOf("check", "their_check"),
            more = ""","code":"ABCD-EFGH-JKLM-NPQR","code_until":"2026-12-30T11:00:00Z""""))
        posted.clear()
        val coded = load().titled("Your request to Design studio")
        assertEquals(Field.Info("Your code", "ABCD-EFGH-JKLM-NPQR", "Tell it to their manager yourself, by a way you trust. They enter it on their page by 11:00.", copy = true, secret = true), coded.info("Your code"))
        assertEquals("Granted there. It begins once you have checked their company.", coded.info("State").value)
        val theirs = coded.form("Their code")
        assertTrue((theirs.inputs.single() as io.github.turkeyman.headcount.core.settings.Input.Text).secret)
        assertEquals(Went.Done, send(theirs, "code" to " WXYZ-1234 "))
        assertEquals(listOf("access/check" to """{"request":"r-2","terms":"t-1","code":"WXYZ-1234"}"""), posted.toList())
        val checked = load().titled("Your request to Design studio")
        assertEquals(listOf("Checked by a manager of yours", "Granted there. Waiting for their manager to check your company."), listOf(checked.info("Who it is").value, checked.info("State").value))
        assertFalse(checked.fields.any { it is Field.Form })
    }

    @Test fun `a request given as text is opened and shown in full, and is granted though not checked only with the codes to follow`() {
        assertEquals(Went.Done, send(listed().more.single { it.label == "Open a request given as text" }, "text" to " hc_access_text "))
        assertEquals(listOf("access/open" to """{"text":"hc_access_text"}"""), posted.toList())
        val request = load().titled("Design studio asks for access")
        assertEquals(listOf("Design studio (design)", "Not checked"), listOf(request.info("Company").value, request.info("Who it is").value))
        assertEquals("Company ID c-design · Server ID $far", request.info("Company").note)
        val grant = request.form("Grant, though not checked")
        assertEquals("Nothing passes yet. It starts an hour in which each manager tells the other the code their page shows, and it begins when both have.", grant.about)
        // The name it is called by defaults to its short name there, unless that is this company's own or taken.
        assertEquals("design", (grant.inputs.single() as io.github.turkeyman.headcount.core.settings.Input.Text).value)
    }

    @Test fun `a change whose answer never came is not made again, what stands is shown, and the person is told to look`() {
        requests = requests + ("r-5" to req("r-5", "received", "asked", here, "c-watt", "watt", "Openwatt", local = true, missing = listOf("grant")))
        loses = setOf("access/grant")
        assertEquals(Went.Done, send(load().first().form("Grant"), "name" to "watt"))
        assertEquals(1, posted.size)
        val now = load()
        assertEquals("No answer came to that. What stands is shown below: look before you do it again.", now.first().info("Mind").value)
        assertEquals("In use", now.titled("Companies with access").table().row("r-5").lines.last())
        // What the server refuses is said in its words, and nothing is noted of it.
        refuses = mapOf("access/drop" to "Nothing waits for that company.")
        val chatted = load().titled("Chats with other companies").table()
        assertEquals(Went.Refused("Nothing waits for that company."), act(chatted, "Give up what waits", "$here/c-watt"))
        refuses = emptyMap()
        assertEquals(Went.Done, act(chatted, "Give up what waits", "$here/c-watt"))
        assertEquals("access/drop" to """{"name":"openwatt","server":"$here","company":"c-watt"}""", posted.last())
        assertEquals("Nothing waiting", load().titled("Chats with other companies").table().row("$here/c-watt").lines[1])
    }

    @Test fun `an answer that cannot be made out is not read as no requests, and a server that keeps no access offers no page`() {
        for (odd in listOf("""{"server":"$here","company":"c-acme","access":null,"chats":[]}""", """{"server":"$here","company":"c-acme","access":[{"request":"r-1"}],"chats":[]}""",
            """{"server":"$here","access":[],"chats":[]}""", """{"server":"$here","company":"c-acme","access":[]}""", "<html>Bad gateway</html>", "[]")) {
            instead = mapOf("access" to MockResponse().setBody(odd))
            val fresh = opened()
            runBlocking { fresh.look() }
            assertFalse(odd, fresh.offered)
            assertEquals(odd, Went.Unknown::class.java, runBlocking { attempt { fresh.page.load() } }.javaClass)
        }
        instead = mapOf("access" to MockResponse().setResponseCode(404).setBody("""{"error":"Not found"}"""))
        val none = opened()
        runBlocking { none.look() }
        assertFalse(none.offered)
        assertNull(none.page.again())
        instead = emptyMap()
        runBlocking { none.look() }
        assertTrue(none.offered)
    }
}
