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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What roles and agents may reach, on the pages of a role and of an agent, against a company that answers as Serve does. */
class ReachPagesTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    // What the company holds of the role of coder and of the agent Ada, as it says them.
    @Volatile private var coder = """"codex_sandbox":"confined","codex_sandbox_editable":true,"codex_sandbox_default":"full","network":false,"network_applies":true"""
    @Volatile private var ada = """"runtime":{"provider":"codex"},"codex_sandbox":"full","codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":false,"network_default":true,"network_effective":false"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/positions" -> ok("""{"positions":[{"id":4,"slug":"coder","title":"Coder","reports_to":"","occupants":["@ada"],$coder}]}""")
                    path == "/api/company/acme/state" -> ok("""{"staff":[{"handle":"ada","name":"Ada","status":"active"},{"handle":"old","name":"Old","status":"active"},{"handle":"manu","name":"Manu","status":"active"}]}""")
                    path == "/api/company/acme/staff/ada" -> ok("""{"handle":"ada","name":"Ada","kind":"agent","positions":[{"slug":"coder","title":"Coder"}],"expertise":[],$ada}""")
                    // An agent as a server that keeps these for roles alone describes it, and a person.
                    path == "/api/company/acme/staff/old" -> ok("""{"handle":"old","name":"Old","kind":"agent","positions":[{"slug":"coder","title":"Coder"}],"expertise":[]}""")
                    path == "/api/company/acme/staff/manu" -> ok("""{"handle":"manu","name":"Manu","kind":"human","positions":[],"expertise":[],"codex_sandbox_editable":true}""")
                    path.startsWith("/api/company/acme/tool/") -> {
                        posted += path.substringAfterLast('/') to request.body.readUtf8()
                        ok("""{"ok":true,"result":"Done"}""")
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
    private suspend fun opened(list: String, table: String, row: Row) = pages().first { it.id == list }.load().flatMap { it.fields }.filterIsInstance<Field.Table>().first { it.label == table }.page!!(row)
    private fun reach(sections: List<Section>, title: String) = sections.singleOrNull { it.title == title }
    private fun form(section: Section) = section.fields.filterIsInstance<Field.Form>().single()
    private suspend fun save(form: Field.Form, vararg typed: Pair<String, String>) { form.run(form.all.associate { it.key to it.start } + typed) }

    @Test fun `a role's page reads what its holders may reach, and saves a change to the role by its name`() = runBlocking {
        val page = opened("roles", "Roles", Row("coder", "Coder"))
        val form = form(reach(page.load(), "What its holders may reach")!!)
        assertEquals(listOf("shell" to "confined", "network" to "false"), form.all.map { it.key to it.start })
        save(form)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // Back to what the server is set to, and the internet on again: each is sent as no choice of the role's own.
        save(form, "shell" to "", "network" to "true")
        save(form, "shell" to "full")
        assertEquals(listOf("position_define" to """{"slug":"coder","codex_sandbox":null,"network":null}""", "position_define" to """{"slug":"coder","codex_sandbox":"full"}"""), posted.toList())
        // What the reader may not change, and the server cannot hold agents to, is read as it stands, with nothing to save.
        coder = """"codex_sandbox":null,"codex_sandbox_editable":false,"codex_sandbox_default":"confined","network":null,"network_applies":false"""
        assertEquals(listOf(Field.Info("Shell access", "As the server is set: confined", "Changed by a person who manages"), Field.Info("Internet access", "On", "This server cannot hold agents to it")),
            reach(page.load(), "What its holders may reach")!!.fields)
    }

    @Test fun `a role's page says what happens when its account runs out, and sends a change of it by itself`() = runBlocking {
        val page = opened("roles", "Roles", Row("coder", "Coder"))
        fun runOut(sections: List<Section>) = sections.single { it.title == "What its holders run on" }.fields.filterIsInstance<Field.Form>().single { it.label == "When its account runs out" }
        // A role that says nothing of it waits for the account.
        val form = runOut(page.load())
        assertEquals(listOf("off" to "Wait for the account", "swap" to "Move the session to another of these", "handover" to "Start afresh on another, from a brief"), (form.all.single() as Input.Choice).options)
        assertEquals("off", form.all.single().start)
        form.run(emptyMap())
        form.run(mapOf("exhaustion_migration" to "off"))
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        form.run(mapOf("exhaustion_migration" to "handover"))
        assertEquals(listOf("position_define" to """{"slug":"coder","exhaustion_migration":"handover"}"""), posted.toList())
        // What the company holds is what the form opens with, also where it is a way this app does not know.
        coder += ""","exhaustion_migration":"swap""""
        assertEquals("swap", runOut(page.load()).all.single().start)
        coder = coder.replace("swap", "later")
        assertEquals("later" to "later", runOut(page.load()).let { (it.all.single() as Input.Choice).options.last().also { last -> assertEquals(last.first, it.all.single().start) } })
    }

    @Test fun `an agent's page reads its own over its role's, and saves a change to the agent by its handle`() = runBlocking {
        val page = opened("people", "People", Row("ada", "Ada"))
        val form = form(reach(page.load(), "What it may reach")!!)
        assertEquals(listOf("shell" to "full", "network" to "off"), form.all.map { it.key to it.start })
        assertTrue(form.all[1].help, form.all[1].help.startsWith("With this off, a Codex agent is cut off"))
        save(form)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // Back to its role for both: each is sent as no choice of its own.
        save(form, "shell" to "", "network" to "")
        save(form, "network" to "on")
        assertEquals(listOf("staff_set" to """{"handle":"ada","codex_sandbox":null,"network":null}""", "staff_set" to """{"handle":"ada","network":true}"""), posted.toList())
        // Read again, it shows what the company then says, with why its next turn gets other than what is set.
        ada = """"runtime":{"provider":"claude"},"codex_sandbox":null,"codex_sandbox_editable":true,"codex_sandbox_default":"confined","network_own":null,"network_default":true,"network_effective":false"""
        val again = form(reach(page.load(), "What it may reach")!!)
        assertEquals(listOf("", ""), again.all.map { it.start })
        assertTrue(again.all[1].help, again.all[1].help.endsWith("Off all the same: whoever runs the server turned it off for everyone."))
    }

    @Test fun `the page of an agent the server tells nothing of this for, and of a person, leaves it out`() = runBlocking {
        for (handle in listOf("old", "manu")) {
            val sections = opened("people", "People", Row(handle, handle)).load()
            assertTrue(handle, sections.isNotEmpty())
            assertEquals(handle, null, reach(sections, "What it may reach"))
        }
    }
}
