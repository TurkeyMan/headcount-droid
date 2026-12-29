package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.PageReading
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.Went
import io.github.turkeyman.headcount.core.settings.attempt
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

/** Deleting a model account from the settings, against a company that answers as Serve does. */
class AccountSettingsTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    // Whether the company still lists the spare account, how it answers being asked to delete it, and whether that answer arrives.
    @Volatile private var listed = true
    @Volatile private var refuses: String? = null
    @Volatile private var lost = false
    // What the company answers in place of its list of accounts, where it is not to be the list.
    @Volatile private var instead: String? = null
    // What the company says of the main account's limits, how it refuses a check of them, and what it says of them once it has.
    @Volatile private var limits = ""
    @Volatile private var checkRefused: String? = null
    @Volatile private var limitsThen: String? = null

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/accounts" && instead != null -> ok(instead!!)
                    path == "/api/company/acme/accounts" -> ok("""{"accounts":[{"name":"main","provider":"claude","kind":"default"$limits}${if (listed) """,{"name":"spare","provider":"codex","kind":"config_dir","value":"D:/profiles/spare"}""" else ""}]}""")
                    path == "/api/company/acme/accounts/refresh" -> {
                        posted += "refresh" to request.body.readUtf8()
                        limitsThen?.let { limits = it }
                        checkRefused?.let { MockResponse().setResponseCode(400).setBody("""{"ok":false,"error":"$it"}""") } ?: ok("""{"ok":true}""")
                    }
                    path == "/api/company/acme/tool/account_delete" -> {
                        posted += "account_delete" to request.body.readUtf8()
                        refuses?.let { return ok("""{"ok":false,"error":"$it"}""") }
                        listed = false
                        if (lost) MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok("""{"ok":true,"result":"Deleted"}""")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private fun accounts() = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        companyPages(ServeClient(session), "acme", "Acme", admin = false, ago = { it }, zone = java.time.ZoneOffset.UTC).first { it.id == "accounts" }
    }
    private fun account(name: String) = runBlocking {
        accounts().load().flatMap { it.fields }.filterIsInstance<Field.Table>().first { it.label == "Accounts" }.page!!(Row(name, name))
    }
    private suspend fun deleting(name: String) = account(name).load().flatMap { it.fields }.filterIsInstance<Field.Action>().first { it.label == "Delete this account" }

    @Test fun `an account is deleted after being asked, and its page is then left`() = runBlocking {
        val delete = deleting("spare")
        assertEquals(listOf("Delete spare?", "true", "true", "Its folder and its sign-in stay on the computer. Roles that name it keep doing so until they are changed."),
            listOf(delete.confirm, delete.leaves.toString(), delete.danger.toString(), delete.help))
        // What the company refuses is said as it says it, and the account stays.
        refuses = "Only a manager may delete an account."
        assertEquals(Went.Refused("Only a manager may delete an account."), attempt { delete.run() })
        assertTrue(listed)
        refuses = null
        assertEquals(Went.Done, attempt { delete.run() })
        assertEquals(List(2) { "account_delete" to """{"name":"spare"}""" }, posted.toList())
    }

    private fun good(at: String, more: String = "") = ""","usage":{"ok":true,"checked_at":"2026-01-01T$at:00Z","windows":[{"used_pct":40}]$more}"""
    private fun failedAt(at: String, why: String = "Not signed in") = """"failed_probe":{"at":"2026-01-01T$at:00Z","error":"$why"}"""
    private suspend fun shown(page: io.github.turkeyman.headcount.core.settings.SettingsPage) = page.load().flatMap { it.fields }.filterIsInstance<Field.Info>().filter { it.label != "Maker" && it.label != "Signs in with" }.map { listOf(it.label, it.value, it.note) }

    @Test fun `a check of the limits that failed after a good one is told beside the older figures, with its own time`() = runBlocking {
        val figures = listOf("Limits", "fullest limit 40% used", "Checked 2026-01-01T10:16:00Z")
        val told = listOf("Last check failed", "Not signed in", "Tried 2026-01-01T10:22:00Z. The limits above are older.")
        // The figures stand under the time they were read, not that of a later try. The server keeps the failure within the reading, or on the account.
        limits = ""","checked_at":"2026-01-01T10:26:00Z"""" + good("10:16", "," + failedAt("10:22"))
        assertEquals(listOf(figures, told), shown(account("main")))
        limits = good("10:16") + "," + failedAt("10:22")
        assertEquals(listOf(figures, told), shown(account("main")))
        assertEquals(listOf("claude", "fullest limit 40% used", "last check failed"), accounts().load().flatMap { it.fields }.filterIsInstance<Field.Table>().first().rows.first().lines)
        // A failure from before the figures is not told, nor one with no words, nor any where the reading itself failed.
        for (none in listOf(good("10:30", "," + failedAt("10:22")), good("10:16", ""","failed_probe":{"at":"2026-01-01T10:22:00Z","error":7}"""), ""","usage":{"ok":false,"error":"Not signed in","checked_at":"2026-01-01T10:16:00Z"},""" + failedAt("10:22"))) {
            limits = none
            assertEquals(none, 1, shown(account("main")).size)
        }
    }

    @Test fun `a refused check is told from what the server kept of it, and where it kept nothing its refusal stays`() = runBlocking {
        suspend fun check(page: io.github.turkeyman.headcount.core.settings.SettingsPage) = attempt { page.load().flatMap { it.fields }.filterIsInstance<Field.Action>().first { it.label == "Check now" }.run() }
        limits = good("10:16")
        // A check that went through is done.
        assertEquals(Went.Done, check(account("main")))
        // The server kept the failure: the page is read again to tell it, and nothing stays beside the button.
        checkRefused = "The usage of claude could not be read: Not signed in. What is shown was read at 2026-01-01T10:16:00Z."
        limitsThen = good("10:16", "," + failedAt("10:22"))
        val page = account("main")
        assertEquals(Went.Done, check(page))
        // What told of the failure is what the page shows next, whatever comes of reading the accounts again.
        instead = """{"accounts":"none"}"""
        assertEquals(listOf(listOf("Limits", "fullest limit 40% used", "Checked 2026-01-01T10:16:00Z"), listOf("Last check failed", "Not signed in", "Tried 2026-01-01T10:22:00Z. The limits above are older.")), shown(page))
        assertTrue(attempt { shown(page) } is Went.Unknown)
        instead = null
        assertEquals("Last check failed", shown(page)[1][0])
        // A second failure is newer than the first, and is told the same way.
        limitsThen = good("10:16", "," + failedAt("10:40"))
        assertEquals(Went.Done, check(page))
        // The server kept nothing new: its refusal is shown, with the moment it names as the clock here has it.
        limitsThen = null
        assertEquals(Went.Refused("The usage of claude could not be read: Not signed in. What is shown was read at 1 Jan 2026 10:16."), check(page))
        // Nor can the account be read to learn how the check went: the refusal is kept.
        val asked = page.load().flatMap { it.fields }.filterIsInstance<Field.Action>().first { it.label == "Check now" }
        instead = """{"accounts":"none"}"""
        assertTrue(attempt { asked.run() } is Went.Refused)
        instead = null
        // A reading that itself failed and was kept is told by the page's own line, so nothing stays beside the button either.
        limits = ""
        limitsThen = ""","usage":{"ok":false,"error":"Not signed in","checked_at":"2026-01-01T10:50:00Z"}"""
        assertEquals(Went.Done, check(account("main")))
        assertEquals(listOf("Limits", "Not signed in", "Checked 2026-01-01T10:50:00Z"), shown(account("main")).single())
    }

    @Test fun `a deletion whose answer is lost is not called refused, and the page read again is gone with the account`() = runBlocking {
        val page = account("spare")
        val reading = PageReading(page)
        reading.read()
        val delete = reading.state.value.sections!!.flatMap { it.fields }.filterIsInstance<Field.Action>().first { it.label == "Delete this account" }
        lost = true
        assertTrue(attempt { delete.run() } is Went.Unknown)
        reading.unknown()
        assertTrue(reading.state.value.locked)
        // An answer that is not the list, or not all of it, says nothing of the account: the page stays, and stays locked.
        for (odd in listOf("""{}""", """{"accounts":{"main":{}}}""", """[]""", """{"accounts":[{"name":"main","provider":"claude"},{"provider":"codex"}]}""", """{"accounts":[{"name":"main"},"spare"]}""",
            """{"accounts":[{"name":true}]}""", """{"accounts":[{"name":7}]}""", """{"accounts":[{"name":"main"},{"name":"  "}]}""", """{"accounts":[{"name":null}]}""")) {
            instead = odd
            reading.read()
            assertEquals(odd, listOf(false, true, "The list of accounts could not be read."), reading.state.value.let { listOf(it.gone, it.locked, it.failed) })
        }
        // The list as it is, without the account: there is no page of it to stay on.
        instead = null
        reading.read()
        assertTrue(reading.state.value.gone)
        assertEquals(1, posted.size)
    }
}
