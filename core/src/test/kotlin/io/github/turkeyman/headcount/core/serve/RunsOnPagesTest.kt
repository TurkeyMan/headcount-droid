package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** The models a role may use, on the role's page, against a company that answers as Serve does. */
class RunsOnPagesTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    // What the company holds of the role of coder, and its accounts, as it says them.
    private val two = """"worker_model_pairs":[{"account_id":3,"account":"main","model":"claude-sonnet-5","effort":"high"},{"account_id":9,"account":"old","model":"gpt-4"}]"""
    @Volatile private var coder = """"model_choices_version":"v7",""" + two
    @Volatile private var accounts: String? = """{"accounts":[
        {"id":3,"name":"main","provider":"claude","usage":{"models":[{"id":"claude-sonnet-5","name":"Sonnet 5"},{"id":"claude-opus-5","name":"Opus 5"},{"id":"opus","alias_of":"claude-opus-5"}]}},
        {"id":4,"name":"work","provider":"codex","usage":{"models":[{"id":"gpt-5-codex"}]}},
        {"id":5,"name":"off","provider":"codex","disabled":true,"usage":{"models":[{"id":"gpt-5"}]}},
        {"id":6,"name":"unread","provider":"gemini"}]}"""
    // The version of the role's choices the company holds now: a change that names another is refused, and nothing of it is kept.
    @Volatile private var holds = "v7"
    // Whether the company takes a list it is sent as Serve does: an effort that is left out stays what that model had, and
    // one that is said to be none is taken away. The role's choices are then at another version.
    @Volatile private var keeps = false
    private fun take(body: String) {
        val had = Regex(""""account_id":(\d+),[^}]*?"model":"([^"]+)","effort":"([^"]+)"""").findAll(coder).associate { it.groupValues[1] + "|" + it.groupValues[2] to it.groupValues[3] }
        val list = (kotlinx.serialization.json.Json.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject).getValue("worker_model_pairs") as kotlinx.serialization.json.JsonArray
        holds = "v" + (holds.drop(1).toInt() + 1)
        coder = """"model_choices_version":"$holds","worker_model_pairs":[""" + list.joinToString(",") { one ->
            val pair = one as kotlinx.serialization.json.JsonObject
            val id = pair.getValue("account_id").toString()
            val model = (pair.getValue("model") as kotlinx.serialization.json.JsonPrimitive).content
            val effort = if ("effort" in pair) pair.getValue("effort").takeIf { it !is kotlinx.serialization.json.JsonNull }?.let { (it as kotlinx.serialization.json.JsonPrimitive).content } else had["$id|$model"]
            """{"account_id":$id,"model":"$model"""" + (effort?.let { ""","effort":"$it"""" } ?: "") + "}"
        } + "]"
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/positions" -> ok("""{"positions":[{"id":4,"slug":"coder","title":"Coder","reports_to":"","occupants":[],$coder}]}""")
                    path == "/api/company/acme/state" -> ok("""{"staff":[]}""")
                    path == "/api/company/acme/accounts" -> accounts?.let(::ok) ?: MockResponse().setResponseCode(403).setBody("""{"error":"Not yours to read."}""")
                    path.startsWith("/api/company/acme/tool/") -> {
                        val body = request.body.readUtf8()
                        posted += path.substringAfterLast('/') to body
                        if (""""expected_model_choices_version":"$holds"""" in body || "expected_model_choices_version" !in body) { if (keeps) take(body); ok("""{"ok":true,"result":"Done"}""") }
                        else ok("""{"ok":false,"error":"The models of coder have changed since they were read.","code":"VERSION_CHANGED"}""")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private fun pages(): List<SettingsPage> = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        peoplePages(ServeClient(session), "acme")
    }
    private suspend fun page() = pages().first { it.id == "roles" }.load().flatMap { it.fields }.filterIsInstance<Field.Table>().first { it.label == "Roles" }.page!!(Row("coder", "Coder"))
    private suspend fun runsOn(page: SettingsPage): Section = page.load().single { it.title == "What its holders run on" }
    private fun table(section: Section) = section.fields.filterIsInstance<Field.Table>().single()
    private fun forms(section: Section) = section.fields.filterIsInstance<Field.Form>().map { it.label }
    private fun form(section: Section, label: String) = section.fields.filterIsInstance<Field.Form>().single { it.label == label }
    private fun info(section: Section) = section.fields.filterIsInstance<Field.Info>().singleOrNull()
    private fun sent() = posted.toList().also { posted.clear() }
    private val sonnet = """{"account_id":3,"model":"claude-sonnet-5","effort":"high"}"""
    private val old = """{"account_id":9,"model":"gpt-4","effort":null}"""
    private fun wrote(list: String) = "position_define" to """{"slug":"coder","worker_model_pairs":[""" + list + """],"expected_model_choices_version":"v7"}"""

    @Test fun `a role's page lists what its holders run on, and offers every other model of the accounts in use`() = runBlocking {
        val section = runsOn(page())
        // One no account offers any longer is said to be so, and stays listed.
        assertEquals(listOf(Row("0:3|claude-sonnet-5", "claude-sonnet-5", listOf("On main", "Effort high")), Row("1:9|gpt-4", "gpt-4", listOf("On old", "Not offered now"))), table(section).rows)
        // The strongest first, without what is listed, another name for a model, and the models of an account that is off.
        val add = table(section).add!!
        assertEquals(listOf("3|claude-opus-5" to "Opus 5 on main", "4|gpt-5-codex" to "gpt-5-codex on work"), (add.all[0] as Input.Choice).options)
        assertEquals(listOf("3|claude-opus-5", ""), add.all.map { it.start })
        assertNull(info(section))
        assertEquals(listOf("Change an effort", "When its account runs out"), forms(section))
    }

    @Test fun `adding, removing and changing an effort each write the whole list with the version that was read`() = runBlocking {
        val section = runsOn(page())
        // Added as the form opens: the first on offer, at the model's own effort.
        table(section).add!!.run(emptyMap())
        assertEquals(listOf(wrote("""$sonnet,$old,{"account_id":3,"model":"claude-opus-5","effort":null}""")), sent())
        table(section).add!!.run(mapOf("pair" to "4|gpt-5-codex", "effort" to "low"))
        assertEquals(listOf(wrote("""$sonnet,$old,{"account_id":4,"model":"gpt-5-codex","effort":"low"}""")), sent())
        assertEquals("That model is not offered.", assertThrows(IllegalStateException::class.java) { runBlocking { table(section).add!!.run(mapOf("pair" to "5|gpt-5")) } }.message)
        // Removed by its place in the list.
        table(section).actions.single().run(table(section).rows[0])
        assertEquals(listOf(wrote(old)), sent())
        // An effort is changed for one of them, and taken away by choosing the model's own. The others go back as they were read.
        val effort = form(section, "Change an effort")
        assertEquals(listOf("0:3|claude-sonnet-5" to "claude-sonnet-5 on main", "1:9|gpt-4" to "gpt-4 on old"), (effort.all[0] as Input.Choice).options)
        assertEquals(listOf("0:3|claude-sonnet-5", "high"), effort.all.map { it.start })
        effort.run(mapOf("which" to "1:9|gpt-4", "effort" to "max"))
        effort.run(mapOf("effort" to ""))
        assertEquals(listOf(wrote("""$sonnet,{"account_id":9,"model":"gpt-4","effort":"max"}"""), wrote("""{"account_id":3,"model":"claude-sonnet-5","effort":null},$old""")), sent())
    }

    @Test fun `an effort taken away is said outright, as the company keeps one that is left out, and the page then shows the model's own`() = runBlocking {
        keeps = true
        val page = page()
        form(runsOn(page), "Change an effort").run(mapOf("which" to "0:3|claude-sonnet-5", "effort" to ""))
        assertEquals(listOf(wrote("""{"account_id":3,"model":"claude-sonnet-5","effort":null},$old""")), sent())
        // Read again from what the company then holds: no effort is listed for it, and the form opens at the model's own.
        val after = runsOn(page)
        assertEquals(listOf(Row("0:3|claude-sonnet-5", "claude-sonnet-5", listOf("On main")), Row("1:9|gpt-4", "gpt-4", listOf("On account 9", "Not offered now"))), table(after).rows)
        assertEquals("", form(after, "Change an effort").all[1].start)
        // Given one again, and another left as it is, it is the first alone that changes.
        form(after, "Change an effort").run(mapOf("which" to "1:9|gpt-4", "effort" to "low"))
        assertEquals(listOf(listOf("On main"), listOf("On account 9", "Effort low", "Not offered now")), table(runsOn(page)).rows.map { it.lines })
    }

    @Test fun `a list changed elsewhere between the reading and the change is refused by the company, and that is said`() = runBlocking {
        val section = runsOn(page())
        // Somebody else changes the role's models after this page was read.
        holds = "v8"
        val said = "The models of coder have changed since they were read. Nothing was changed. Read the page again to see how it stands."
        for (change in listOf<suspend () -> Unit>({ table(section).add!!.run(emptyMap()) }, { table(section).actions.single().run(table(section).rows[1]) }, { form(section, "Change an effort").run(mapOf("effort" to "low")) })) {
            val refused = assertThrows(ServeRefused::class.java) { runBlocking { change() } }
            assertEquals(said to "VERSION_CHANGED", refused.message to refused.code)
        }
        // Each was asked with the version that was read, which is what let the company refuse it.
        assertEquals(listOf("v7", "v7", "v7"), sent().map { Regex(""""expected_model_choices_version":"([^"]*)"""").find(it.second)!!.groupValues[1] })
        // Read again, the page asks with the version the company holds now.
        coder = """"model_choices_version":"v8","worker_model_pairs":[]"""
        val again = runsOn(page())
        assertEquals(listOf("When its account runs out"), forms(again))
        table(again).add!!.run(emptyMap())
        assertEquals(listOf("position_define" to """{"slug":"coder","worker_model_pairs":[{"account_id":3,"model":"claude-opus-5","effort":null}],"expected_model_choices_version":"v8"}"""), sent())
    }

    @Test fun `a server that gives no version of the choices is shown the list and nothing to change it with`() = runBlocking {
        for (none in listOf("", """"model_choices_version":null,""", """"model_choices_version":"",""", """"model_choices_version":7,""")) {
            coder = none + two
            val section = runsOn(page())
            assertEquals(none, listOf(Row("3|claude-sonnet-5", "claude-sonnet-5", listOf("On main", "Effort high")), Row("9|gpt-4", "gpt-4", listOf("On old"))), table(section).rows)
            assertEquals(none, listOf<Any?>(null, 0), listOf(table(section).add, table(section).actions.size))
            assertEquals(none, Field.Info("Changing the models", "Not from here", "This server cannot tell a change made from an old reading, so they are changed in the desk client"), info(section))
            assertEquals(none, listOf("When its account runs out"), forms(section))
        }
    }

    @Test fun `where the list can be changed, an entry that cannot be sent back as it stands stops the page from being read`() = runBlocking {
        val page = page()
        val good = """{"account_id":3,"model":"claude-sonnet-5"}"""
        for (odd in listOf("3", """[3]""", """[{"model":"gpt-4"}]""", """[{"account_id":"3","model":"gpt-4"}]""", """[{"account_id":0,"model":"gpt-4"}]""", """[{"account_id":3.5,"model":"gpt-4"}]""",
            """[{"account_id":3,"model":""}]""", """[{"account_id":3,"model":4}]""", """[{"account_id":3,"model":true}]""",
            """[{"account_id":3,"model":"gpt-4","effort":{"level":"high"}}]""", """[{"account_id":3,"model":"gpt-4","effort":3}]""", """[{"account_id":3,"model":"gpt-4","effort":""}]""")) {
            // Beside one that is sound, so no change of that one can drop or alter the other.
            coder = """"model_choices_version":"v7","worker_model_pairs":""" + (if (odd.startsWith("[")) "[" + good + "," + odd.drop(1) else odd)
            assertEquals(odd, "What this role runs on could not be read.", assertThrows(ServeUnavailable::class.java) { runBlocking { page.load() } }.message)
        }
        // A role that says nothing of a list, or has no effort for a model, lists what there is.
        coder = """"model_choices_version":"v7""""
        assertEquals(emptyList<Row>(), table(runsOn(page)).rows)
        coder = """"model_choices_version":"v7","worker_model_pairs":[{"account_id":3,"model":"claude-sonnet-5","effort":null}]"""
        // Without the accounts, or with a list of them that cannot be made out, what is listed is shown and can be removed, and nothing can be added.
        for (lost in listOf(null, """{"accounts":[{"name":"main"}]}""", """[]""")) {
            accounts = lost
            val section = runsOn(page)
            assertEquals(listOf(Row("0:3|claude-sonnet-5", "claude-sonnet-5", listOf("On account 3"))), table(section).rows)
            assertNull(table(section).add)
            assertEquals(Field.Info("Add a model", "Not now", "The accounts could not be read."), info(section))
        }
        table(runsOn(page)).actions.single().run(Row("0:3|claude-sonnet-5", "claude-sonnet-5"))
        assertEquals(listOf(wrote("")), sent())
        // Accounts that have not told their models have none to add, and where they are read is said.
        accounts = """{"accounts":[{"id":3,"name":"main"},{"id":4,"name":"work","usage":{"models":[]}}]}"""
        assertEquals(Field.Info("Add a model", "None to add", "No account has told its models yet. They are read under Model accounts."), info(runsOn(page)))
        accounts = """{"accounts":[{"id":3,"name":"main","usage":{"models":[{"id":"claude-sonnet-5"}]}}]}"""
        assertEquals(Field.Info("Add a model", "None left", "Every model the accounts offer is listed."), info(runsOn(page)))
        coder = """"model_choices_version":"v7","worker_model_pairs":[""" + (1..50).joinToString(",") { """{"account_id":3,"model":"m$it"}""" } + "]"
        assertEquals(Field.Info("Add a model", "No more", "A role lists 50 at the most."), info(runsOn(page)))
    }
}
