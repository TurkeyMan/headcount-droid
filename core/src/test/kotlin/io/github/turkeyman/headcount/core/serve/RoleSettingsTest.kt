package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.NOT_KNOWN
import io.github.turkeyman.headcount.core.settings.PageReading
import io.github.turkeyman.headcount.core.settings.Went
import io.github.turkeyman.headcount.core.settings.attempt
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.SettingsPage
import java.time.ZoneOffset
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Giving, taking away, copying and deleting roles from the settings, against a company that answers as Serve does. */
class RoleSettingsTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    // Who holds the role of coder, as the company lists it.
    @Volatile private var coders = """"@ada""""
    // Whether the company finds something in the way of deleting a role that the list does not show.
    @Volatile private var busy = false
    // Whether the company does what it is asked and its answer never arrives, and what it holds of the spare role.
    @Volatile private var lost = false
    // Whether somebody else has made a role of the name asked for since the roles were listed, as the company then says.
    @Volatile private var taken = false
    @Volatile private var spare: String? = """{"id":6,"slug":"spare","title":"Spare","reports_to":"","occupants":[]}"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/positions" -> ok("""{"positions":[
                        {"id":4,"slug":"coder","title":"Coder","reports_to":"lead","occupants":[$coders]},
                        {"id":5,"slug":"lead","title":"Lead","reports_to":"","occupants":[]}${spare?.let { ",$it" }.orEmpty()}]}""")
                    path == "/api/company/acme/state" -> ok("""{"staff":[{"handle":"ada","name":"Ada","status":"active"},{"handle":"manu","name":"Manu","display":"Manu D","status":"active"},{"handle":"old","name":"Old","status":"retired"}]}""")
                    path == "/api/company/acme/staff/ada" -> ok("""{"handle":"ada","name":"Ada","kind":"human","positions":[{"slug":"coder","title":"Coder"}],"expertise":[]}""")
                    path.startsWith("/api/company/acme/tool/") -> {
                        posted += path.substringAfterLast('/') to request.body.readUtf8()
                        if (lost) {
                            val (tool, body) = posted.last()
                            if (tool == "position_delete") spare = null
                            if (tool == "seat_assign" && "\"remove\":true" in body) coders = ""
                            if (tool == "position_clone") spare = """{"id":7,"slug":"night-coder","title":"Night coder","reports_to":"lead","occupants":[]}"""
                            return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        }
                        if (taken && posted.last().first == "position_define") return ok("""{"ok":false,"error":"There is a role night-coder already.","code":"VERSION_CHANGED"}""")
                        if (busy && posted.last().first == "position_delete") ok("""{"ok":false,"error":"An agent of it still has work waiting."}""") else ok("""{"ok":true,"result":"Done"}""")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    // The settings are read where the day ends ten hours before it does in London.
    private fun pages(): List<SettingsPage> = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        peoplePages(ServeClient(session), "acme", ZoneOffset.ofHours(10))
    }
    private suspend fun table(page: SettingsPage, label: String) = page.load().flatMap { it.fields }.filterIsInstance<Field.Table>().first { it.label == label }
    private suspend fun role(slug: String, title: String) = table(pages().first { it.id == "roles" }, "Roles").page!!(Row(slug, title))
    private suspend fun fields(page: SettingsPage) = page.load().flatMap { it.fields }
    private fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed

    @Test fun `a role is given to someone who does not hold it, for good or until a day, and taken away`() = runBlocking {
        val held = table(role("coder", "Coder"), "Held by")
        assertEquals(listOf(Row("ada", "@ada")), held.rows)
        // Only those who do not hold it are offered, and nobody who has left.
        val give = held.add!!
        assertEquals(listOf("Give it to someone", "Give"), listOf(give.label, give.submit))
        assertEquals(listOf("manu" to "Manu D (@manu)"), (give.all[0] as io.github.turkeyman.headcount.core.settings.Input.Choice).options)
        assertNull(give.run(filled(give)))
        // A day is held to its end where the phone is.
        give.run(filled(give, "until" to " 2027-01-31 "))
        assertEquals(listOf("seat_assign" to """{"handle":"manu","position":"coder"}""", "seat_assign" to """{"handle":"manu","position":"coder","until":"2027-01-31T13:59:59Z"}"""), posted.toList())
        // What is not a day is said, and nothing is sent.
        posted.clear()
        assertEquals("Give the day as 2027-01-31, or leave it empty.", assertThrows(IllegalArgumentException::class.java) { runBlocking { give.run(filled(give, "until" to "next week")) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // Taking it away asks first.
        val take = held.actions.single()
        assertEquals(listOf("Take away", "Take this role from them?"), listOf(take.label, take.confirm))
        take.run(held.rows[0])
        assertEquals(listOf("seat_assign" to """{"handle":"ada","position":"coder","remove":true}"""), posted.toList())
        // A new person can still be added to it.
        assertEquals(listOf("Add a person"), held.more.map { it.label })

        // Where everyone holds it there is no one to give it to, and that is said.
        coders = """"@ada","@manu""""
        val page = role("coder", "Coder")
        assertNull(table(page, "Held by").add)
        assertEquals("Everyone has this role.", fields(page).filterIsInstance<Field.Info>().first { it.label == "Give it to someone" }.value)
    }

    @Test fun `a person is given a role they do not have, and one of theirs is taken away`() = runBlocking {
        val person = table(pages().first { it.id == "people" }, "People").page!!(Row("ada", "Ada"))
        val roles = table(person, "Roles")
        assertEquals(listOf(Row("coder", "Coder")), roles.rows)
        val give = roles.add!!
        assertEquals(listOf("lead" to "Lead", "spare" to "Spare"), (give.all[0] as io.github.turkeyman.headcount.core.settings.Input.Choice).options)
        give.run(filled(give, "position" to "spare", "until" to "2027-02-01"))
        roles.actions.single().run(roles.rows[0])
        assertEquals(listOf("seat_assign" to """{"handle":"ada","position":"spare","until":"2027-02-01T13:59:59Z"}""", "seat_assign" to """{"handle":"ada","position":"coder","remove":true}"""), posted.toList())
    }

    @Test fun `a new role is made only where there is none of its name, also where one was made since the roles were listed`() = runBlocking {
        val make = table(pages().first { it.id == "roles" }, "Roles").add!!
        assertNull(make.run(mapOf("name" to " Night coder ", "reports_to" to "lead")))
        assertEquals(listOf("position_define" to """{"slug":"night-coder","title":"Night coder","kind":"standing","reports_to":"lead","expected_model_choices_version":""}"""), posted.toList())
        posted.clear()
        // A name that is listed already would change that role, so nothing is sent.
        val already = "There is a role called that already."
        assertEquals(already, assertThrows(IllegalStateException::class.java) { runBlocking { make.run(mapOf("name" to "CODER")) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // One made by somebody else since is refused by the company, which is said in the same words.
        taken = true
        assertEquals(already, assertThrows(IllegalStateException::class.java) { runBlocking { make.run(mapOf("name" to "Night coder", "kind" to "worker")) } }.message)
        assertEquals(1, posted.size)
    }

    @Test fun `a role is copied under a new title, and the copy is what opens`() = runBlocking {
        val copy = fields(role("coder", "Coder")).filterIsInstance<Field.Form>().first { it.label == "Copy this role" }
        assertTrue(copy.shut)
        assertEquals(mapOf("name" to "Coder (copy)"), filled(copy))
        val sent = filled(copy, "name" to " Night coder ")
        assertNull(copy.run(sent))
        assertEquals(listOf("position_clone" to """{"source":"coder","slug":"night-coder","title":"Night coder"}"""), posted.toList())
        assertEquals(listOf("role:night-coder", "Night coder"), copy.opens!!(sent).let { listOf(it.id, it.title) })
        // A title with nothing to name the copy by is refused before anything is sent.
        posted.clear()
        assertThrows(IllegalArgumentException::class.java) { runBlocking { copy.run(filled(copy, "name" to " - ")) } }
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
    }

    @Test fun `a role that nobody holds and nobody answers to is deleted, and another says what stands in the way`() = runBlocking {
        suspend fun deleting(slug: String, title: String) = fields(role(slug, title)).first { (it as? Field.Info)?.label == "Delete this role" || (it as? Field.Action)?.label == "Delete this role" }
        assertEquals("First take it from everyone who holds it: @ada.", (deleting("coder", "Coder") as Field.Info).value)
        assertEquals("First let Coder answer to another role.", (deleting("lead", "Lead") as Field.Info).value)
        // The one that is free is deleted after being asked, as the role that was shown, and its page is then left.
        val delete = deleting("spare", "Spare") as Field.Action
        assertEquals(listOf("Delete Spare for good?", "true", "true"), listOf(delete.confirm, delete.leaves.toString(), delete.danger.toString()))
        delete.run()
        assertEquals(listOf("position_delete" to """{"slug":"spare","expected_position_id":6}"""), posted.toList())
        // What the company finds in the way that the list does not show is said as it says it.
        busy = true
        assertEquals("An agent of it still has work waiting.", assertThrows(ServeRefused::class.java) { runBlocking { delete.run() } }.message)
        Unit
    }

    @Test fun `a role the company does not number is not offered to be deleted`() = runBlocking {
        for (unnumbered in listOf("""{"slug":"spare","title":"Spare","reports_to":"","occupants":[]}""", """{"id":"six","slug":"spare","title":"Spare","reports_to":"","occupants":[]}""",
            """{"id":0,"slug":"spare","title":"Spare","reports_to":"","occupants":[]}""", """{"id":null,"slug":"spare","title":"Spare","reports_to":"","occupants":[]}""")) {
            spare = unnumbered
            val all = fields(role("spare", "Spare"))
            assertTrue(unnumbered, all.none { it is Field.Action && it.label == "Delete this role" })
            assertEquals(listOf("Not from here", "This server does not say which role this is, so it cannot be told from another of its name"), all.filterIsInstance<Field.Info>().first { it.label == "Delete this role" }.let { listOf(it.value, it.note) })
        }
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
    }

    @Test fun `a change whose answer is lost is not called refused, and the page read again shows what came of it`() = runBlocking {
        lost = true
        // Deleted, with the answer lost: that is said as not known, and the role is gone from the list and has no page.
        val page = role("spare", "Spare")
        val delete = fields(page).filterIsInstance<Field.Action>().first { it.label == "Delete this role" }
        assertEquals(Went.Unknown(NOT_KNOWN), attempt { delete.run() })
        assertEquals("That role is no longer listed.", assertThrows(ServeRefused::class.java) { runBlocking { page.load() } }.message)
        assertEquals(listOf("coder", "lead"), table(pages().first { it.id == "roles" }, "Roles").rows.map { it.id })
        // The page as it is kept while open: it showed the role, the delete went unanswered, and the reading after finds the role gone.
        spare = """{"id":6,"slug":"spare","title":"Spare","reports_to":"","occupants":[]}"""
        val open = PageReading(role("spare", "Spare"))
        open.read()
        val shown = open.state.value.sections!!.flatMap { it.fields }.filterIsInstance<Field.Action>().first { it.label == "Delete this role" }
        assertEquals(Went.Unknown(NOT_KNOWN), attempt { shown.run() })
        open.unknown()
        assertEquals(listOf(true, false), open.state.value.let { listOf(it.locked, it.gone) })
        open.read()
        assertEquals(listOf(true, true, "That role is no longer listed."), open.state.value.let { listOf(it.locked, it.gone, it.failed) })
        posted.removeAt(posted.lastIndex)
        // Taken away, with the answer lost: the holder is gone from the page read again, and there is nobody left to take it from.
        val coder = role("coder", "Coder")
        val held = table(coder, "Held by")
        assertEquals(Went.Unknown(NOT_KNOWN), attempt { held.actions.single().run(held.rows[0]) })
        assertEquals(emptyList<Row>(), table(coder, "Held by").rows)
        // Copied, with the answer lost: the copy is in the list read again, to be opened from there and not made twice.
        val copy = fields(coder).filterIsInstance<Field.Form>().first { it.label == "Copy this role" }
        assertEquals(Went.Unknown(NOT_KNOWN), attempt { copy.run(filled(copy, "name" to "Night coder")) })
        assertEquals(listOf("coder", "lead", "night-coder"), table(pages().first { it.id == "roles" }, "Roles").rows.map { it.id })
        assertEquals(3, posted.size)
        // What the company says no to is a refusal and no more; a failure of the server while it was at it is not one.
        lost = false; busy = true; spare = """{"id":6,"slug":"spare","title":"Spare","reports_to":"","occupants":[]}"""
        val again = fields(role("spare", "Spare")).filterIsInstance<Field.Action>().first { it.label == "Delete this role" }
        assertEquals(Went.Refused("An agent of it still has work waiting."), attempt { again.run() })
        assertEquals(Went.Unknown(NOT_KNOWN), attempt { throw ServeRefused("Internal error", 500) })
        assertEquals(Went.Refused("Give the day as 2027-01-31, or leave it empty."), attempt { lasting("soon", ZoneOffset.UTC) })
        assertEquals(Went.Done, attempt { })
    }

    @Test fun `no day is for good, and a day ends where the phone is`() {
        assertNull(lasting("  ", ZoneOffset.UTC))
        assertNull(lasting(null, ZoneOffset.UTC))
        assertEquals("2027-01-31T23:59:59Z", lasting("2027-01-31", ZoneOffset.UTC))
        assertEquals("2027-02-01T04:59:59Z", lasting("2027-01-31", ZoneOffset.ofHours(-5)))
    }
}
