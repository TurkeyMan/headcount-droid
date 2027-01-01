package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Row
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Adding a company to the server, against a server played here: what it holds, and how it answers the asking. */
class NewCompanyTest {
    private val acme = CompanyEntry("acme", "Acme")
    private val held = mutableListOf(acme)
    private val asked = mutableListOf<Pair<String, String>>()
    // How the server answers when asked to make a company: with what it made, or by throwing.
    private var making: suspend (JsonObject) -> String = { made -> held += CompanyEntry("c2", made.getValue("name").toString().trim('"')); """{"id":"c2"}""" }
    private var admin: suspend () -> String = { """{"adds_companies":true}""" }
    private var listing: suspend () -> List<CompanyEntry> = { held.toList() }

    private fun companies(readMs: Long = 15_000, makeMs: Long = 60_000) = ServerCompanies({ listing() }, { path, body ->
        asked += path to body.toString()
        Json.parseToJsonElement(if (path == "/api/serve/admin") admin() else making(body)) as JsonElement
    }, readMs, makeMs)

    @Test fun `only a server that says it takes another company is offered one`() = runBlocking {
        assertTrue(companies().mayAdd())
        // An older server does not say, one may say it another way, refuse, be out of reach or take too long.
        for (answer in listOf("""{}""", """{"adds_companies":"true"}""", """{"adds_companies":false}""", """[]""")) { admin = { answer }; assertFalse(answer, companies().mayAdd()) }
        admin = { throw ServeRefused("Administrators only.", 403) }; assertFalse(companies().mayAdd())
        admin = { throw ServeUnavailable("Could not reach Serve.") }; assertFalse(companies().mayAdd())
        admin = { awaitCancellation() }; assertFalse(companies(readMs = 50).mayAdd())
    }

    @Test fun `an administrator of the server is known as one whether or not it takes another company`() = runBlocking {
        assertEquals(true, companies().administers())
        // Any answer is an administrator's: the server gives none to anyone else. Only one that says it takes a company is offered one.
        for (answer in listOf("""{}""", """{"adds_companies":"true"}""", """{"adds_companies":false}""", """{"users":[]}""", """[]""")) { admin = { answer }; assertEquals(answer, false, companies().administers()) }
        // One who is refused is none, and where the server is out of reach or takes too long nobody is taken for one.
        admin = { throw ServeRefused("Administrators only.", 403) }; assertNull(companies().administers())
        admin = { throw ServeUnavailable("Could not reach Serve.") }; assertNull(companies().administers())
        admin = { awaitCancellation() }; assertNull(companies(readMs = 50).administers())
        assertEquals(listOf("/api/serve/admin" to "{}"), asked.distinct())
    }

    @Test fun `who may sign in and what each may open are asked of the server itself, with no company`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        val pages = accessPages { path, body ->
            sent += path to body.toString()
            Json.parseToJsonElement("""{"users":[{"id":1,"username":"grace","display_name":"Grace","is_server_admin":true,"disabled_at":null},{"id":2,"username":"sam","display_name":"","disabled_at":"2026-01-01T00:00:00Z"}],
                "grants":[{"user_id":2,"company_id":"acme","staff_id":4}],"companies":[{"id":"acme","name":"Acme"},{"id":"globex","name":"Globex"}]}""")
        }
        assertEquals(listOf("users" to "Users", "grants" to "Company access"), pages.map { it.id to it.title })
        assertEquals(listOf("Server"), pages.map { it.scope }.distinct())
        val users = pages[0].load().single().fields.single() as Field.Table
        assertEquals(listOf(Row("1", "grace", listOf("Grace", "administrator · active")), Row("2", "sam", listOf("disabled"))), users.rows)
        // With no company open, the person of a company is named by number.
        val access = pages[1].load().single().fields.single() as Field.Table
        assertEquals(listOf(Row("2|acme", "sam", listOf("May open Acme", "As person 4 of it"))), access.rows)
        assertEquals(listOf("/api/serve/admin" to "{}"), sent.distinct())
        // An administrator gives themselves a company that is there, as a person of it.
        access.add!!.run(mapOf("user" to "1", "company" to "globex", "handle" to "@grace"))
        assertEquals("/api/serve/admin/grants" to """{"user_id":1,"company_id":"globex","staff_handle":"grace"}""", sent.last())
    }

    @Test fun `a company is added with the person in it, and is among those to open`() = runBlocking {
        val form = NewCompany(companies(), "ada")
        val made = form.add(" Globex ", " @grace ")!!
        assertEquals(listOf("/api/serve/admin/companies" to """{"name":"Globex","handle":"grace"}"""), asked.toList())
        assertEquals(NewCompany.Made(listOf(acme, CompanyEntry("c2", "Globex")), CompanyEntry("c2", "Globex")), made)
        assertEquals(NewCompany.State(), form.state.value)
        // Where the list does not show it yet, it is opened all the same, under the name it was given.
        asked.clear(); held.clear(); held += acme
        making = { """{"id":"c3"}""" }
        assertEquals(NewCompany.Made(listOf(acme, CompanyEntry("c3", "Initech")), CompanyEntry("c3", "Initech")), form.add("Initech", "ada"))
    }

    @Test fun `nothing is asked without a name and a handle, or while the companies cannot be read`() = runBlocking {
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("  ", "ada"))
        assertEquals("Give the company a name.", form.state.value.refused)
        assertNull(form.add("Globex", " @ "))
        assertEquals("Say what you are to be called in it.", form.state.value.refused)
        // With no list of what was there before, nothing could be told of a lost answer afterwards, so nothing is asked.
        listing = { throw ServeUnavailable("Could not reach Serve.") }
        assertNull(form.add("Globex", "ada"))
        assertEquals(NewCompany.State(refused = "The server does not answer. Nothing was added."), form.state.value)
        assertEquals(emptyList<Pair<String, String>>(), asked.toList())
    }

    @Test fun `one who has no company yet is told so, and can add the first`() = runBlocking {
        assertEquals("No company yet", NewCompany.NONE)
        assertEquals("You are signed in to serve.example, but have not been given a company there. Ask an administrator of the server for one.", NewCompany.none("serve.example", mayAdd = false))
        assertEquals("You are signed in to serve.example, but work in none of its companies. Add one of your own, or give yourself access to one that is there.", NewCompany.none("serve.example", mayAdd = true))
        // An administrator of a server that takes no new company can still give themselves one that is there.
        assertEquals("You are signed in to serve.example, but work in none of its companies. As an administrator of the server, you can give yourself access to one.", NewCompany.none("serve.example", mayAdd = false, admin = true))
        assertEquals(NewCompany.none("serve.example", mayAdd = false), NewCompany.none("serve.example", mayAdd = false, admin = false))
        // None is an answer, unlike a list that cannot be read: there is something to tell a lost answer by.
        held.clear()
        val form = NewCompany(companies(), "grace", first = true)
        assertEquals("What its agents call you.", form.handleHelp)
        assertEquals("What its agents call you, as @ada here.", NewCompany(companies(), "ada").handleHelp)
        assertEquals(NewCompany.Made(listOf(CompanyEntry("c2", "Globex")), CompanyEntry("c2", "Globex")), form.add("Globex", "grace"))
        assertEquals(listOf("/api/serve/admin/companies" to """{"name":"Globex","handle":"grace"}"""), asked.toList())
        // A lost answer is told against none: what is there afterwards is the new one.
        held.clear(); asked.clear()
        making = { held += CompanyEntry("c9", "Initech"); throw ServeUnavailable("Could not reach Serve.") }
        val lost = NewCompany(companies(), "grace", first = true)
        assertNull(lost.add("Initech", "grace"))
        assertEquals(listOf("Open Initech" to NewCompany.Made(listOf(CompanyEntry("c9", "Initech")), CompanyEntry("c9", "Initech"))), lost.state.value.found)
        // The list cannot be read after it was made: it is opened all the same.
        held.clear()
        var reads = 0
        listing = { if (reads++ == 0) emptyList() else throw ServeUnavailable("Could not reach Serve.") }
        making = { """{"id":"c4"}""" }
        assertEquals(NewCompany.Made(listOf(CompanyEntry("c4", "Hooli")), CompanyEntry("c4", "Hooli")), NewCompany(companies(), "grace", first = true).add("Hooli", "grace"))
    }

    @Test fun `what the server refuses is said as it says it, and can be asked again`() = runBlocking {
        making = { throw ServeRefused("There is a company of that name already.", 409) }
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("Acme", "ada"))
        assertEquals(NewCompany.State(refused = "There is a company of that name already."), form.state.value)
        making = { """{"id":"c2"}""" }
        assertEquals("c2", form.add("Acme two", "ada")!!.open.id)
    }

    @Test fun `a lost answer is not a refusal, says what is there now, and is not asked again unasked`() = runBlocking {
        // The answer is lost in each of the ways it can be: no answer, an answer from what stands between, one that takes too long, one that names nothing.
        // One that cannot be read, as [ServeClient.ask] throws for it, and one whose name for the company is blank, are no answers either.
        val ways = listOf<suspend (JsonObject) -> String>({ throw ServeUnavailable("Could not reach Serve.") }, { throw ServeRefused("Bad gateway", 502) }, { awaitCancellation() }, { """{"ok":true}""" },
            { "<html>Bad gateway</html>" }, { throw kotlinx.serialization.SerializationException("Unexpected JSON token") }, { """{"id":"  "}""" }, { """{"id":7}""" })
        for ((at, way) in ways.withIndex()) {
            held.clear(); held += acme; asked.clear()
            // The company was made all the same.
            making = { made -> held += CompanyEntry("c9", "Globex"); way(made) }
            val form = NewCompany(companies(makeMs = if (at == 2) 50 else 60_000), "ada")
            assertNull(form.add("Globex", "ada"))
            val all = listOf(acme, CompanyEntry("c9", "Globex"))
            assertEquals("way $at", NewCompany.State(lost = "The answer was lost, so this may have been done. There is a new company of that name now.",
                found = listOf("Open Globex" to NewCompany.Made(all, CompanyEntry("c9", "Globex")))), form.state.value)
            // Filling the form in again asks nothing: only asking again by name does.
            assertNull(form.add("Globex", "ada"))
            assertEquals(1, asked.size)
        }
    }

    @Test fun `after a lost answer with nothing found, asking again asks the same once more`() = runBlocking {
        making = { throw ServeUnavailable("Could not reach Serve.") }
        val form = NewCompany(companies(), "ada")
        assertNull(form.again())
        assertNull(form.add("Globex", "grace"))
        assertEquals(NewCompany.State(lost = "The answer was lost, so this may have been done. Look before you do it again."), form.state.value)
        // A company of that name that was there before is not taken for the new one.
        making = { made -> held += CompanyEntry("c2", "Globex"); """{"id":"c2"}""" }
        assertEquals(CompanyEntry("c2", "Globex"), form.again()!!.open)
        assertEquals(listOf("""{"name":"Globex","handle":"grace"}""", """{"name":"Globex","handle":"grace"}"""), asked.map { it.second })
        assertEquals(NewCompany.State(), form.state.value)
    }

    @Test fun `asking again and failing leaves what was said of the lost answer, and what it found, as they were`() = runBlocking {
        making = { held += CompanyEntry("c9", "Globex"); throw ServeUnavailable("Could not reach Serve.") }
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("Globex", "ada"))
        val open = form.state.value
        assertEquals(listOf("Open Globex"), open.found.map { it.first })
        // The companies cannot be read, so nothing is asked: that is said, beside the warning and the way to open what was found.
        listing = { throw ServeUnavailable("Could not reach Serve.") }
        assertNull(form.again())
        assertEquals(open.copy(refused = "The server does not answer. Nothing was added."), form.state.value)
        assertEquals(1, asked.size)
        // The server refuses the second asking: the first may still have made one.
        listing = { held.toList() }
        making = { throw ServeRefused("There is a company of that name already.", 409) }
        assertNull(form.again())
        assertEquals(open.copy(refused = "There is a company of that name already."), form.state.value)
        // The form filled in afresh still asks nothing.
        assertNull(form.add("Globex", "ada"))
        assertEquals(2, asked.size)
        // Lost a second time, having made another: both are found, the first one too, though it was there before the second asking.
        making = { held += CompanyEntry("c10", "Globex"); throw ServeUnavailable("Could not reach Serve.") }
        assertNull(form.again())
        assertEquals(listOf("Open Globex (c9)", "Open Globex (c10)"), form.state.value.found.map { it.first })
        assertNull(form.state.value.refused)
        // Asked again and made: that settles it.
        making = { held += CompanyEntry("c11", "Globex"); """{"id":"c11"}""" }
        assertEquals("c11", form.again()!!.open.id)
        assertEquals(NewCompany.State(), form.state.value)
    }

    @Test fun `two new companies of the name are both offered, told apart by what the server calls them`() = runBlocking {
        held += CompanyEntry("old", "Globex")
        making = { held += CompanyEntry("c2", "Globex"); held += CompanyEntry("c3", "Globex"); throw ServeUnavailable("Could not reach Serve.") }
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("Globex", "ada"))
        assertEquals("The answer was lost, so this may have been done. There are 2 new companies of that name now.", form.state.value.lost)
        assertEquals(listOf("Open Globex (c2)", "Open Globex (c3)"), form.state.value.found.map { it.first })
        assertEquals(4, form.state.value.found[0].second.companies.size)
    }

    @Test fun `while it is asked again what was found stays shown, and is not opened until the asking is answered`() = runBlocking {
        making = { held += CompanyEntry("c9", "Globex"); throw ServeUnavailable("Could not reach Serve.") }
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("Globex", "ada"))
        val open = form.state.value
        val found = open.found.single().second
        assertEquals("c9", found.open.id)
        // Asked again, and the server takes its time over it.
        val gate = CompletableDeferred<Unit>()
        making = { gate.await(); held += CompanyEntry("c10", "Globex"); """{"id":"c10"}""" }
        val second = async(kotlinx.coroutines.Dispatchers.Default) { form.again() }
        while (!form.state.value.busy) kotlinx.coroutines.delay(5)
        // The warning and what was found are still there to read, but nothing is opened and nothing more is asked.
        assertEquals(open.copy(busy = true), form.state.value)
        assertNull(form.choose(found))
        assertNull(form.again())
        assertNull(form.add("Globex", "ada"))
        assertEquals(2, asked.size)
        gate.complete(Unit)
        // What the asking made is what is opened.
        assertEquals("c10", second.await()!!.open.id)
        assertEquals(NewCompany.State(), form.state.value)
        assertNull(form.choose(found))
    }

    @Test fun `what was found after a lost answer is opened once nothing is being asked`() = runBlocking {
        making = { held += CompanyEntry("c9", "Globex"); throw ServeUnavailable("Could not reach Serve.") }
        val form = NewCompany(companies(), "ada")
        assertNull(form.add("Globex", "ada"))
        val found = form.state.value.found.single().second
        assertEquals(found, form.choose(found))
        // Asked again and refused: it is still there to open.
        making = { throw ServeRefused("There is a company of that name already.", 409) }
        assertNull(form.again())
        assertEquals(found, form.choose(found))
    }

    @Test fun `while a company is being made the form is busy and takes nothing else`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        making = { gate.await(); held += CompanyEntry("c2", "Globex"); """{"id":"c2"}""" }
        val form = NewCompany(companies(), "ada")
        val first = async(kotlinx.coroutines.Dispatchers.Default) { form.add("Globex", "ada") }
        while (!form.state.value.busy) kotlinx.coroutines.delay(5)
        assertNull(form.add("Globex", "ada"))
        gate.complete(Unit)
        assertEquals("c2", first.await()!!.open.id)
        assertEquals(1, asked.size)
        // A server that refuses in the words of a gateway that is not one is still a refusal.
        making = { throw ServeRefused("Not allowed.", 403) }
        assertNull(form.add("Other", "ada"))
        assertEquals("Not allowed.", form.state.value.refused)
        assertThrows(ServeRefused::class.java) { runBlocking { companies().add("Other", "ada") } }
        Unit
    }
}
