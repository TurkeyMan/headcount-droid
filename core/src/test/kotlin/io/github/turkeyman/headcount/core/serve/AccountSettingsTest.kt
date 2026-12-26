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

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/accounts" && instead != null -> ok(instead!!)
                    path == "/api/company/acme/accounts" -> ok("""{"accounts":[{"name":"main","provider":"claude","kind":"default"}${if (listed) """,{"name":"spare","provider":"codex","kind":"config_dir","value":"D:/profiles/spare"}""" else ""}]}""")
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

    private fun account(name: String) = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        val accounts = companyPages(ServeClient(session), "acme", "Acme", admin = false, ago = { it }).first { it.id == "accounts" }
        accounts.load().flatMap { it.fields }.filterIsInstance<Field.Table>().first { it.label == "Accounts" }.page!!(Row(name, name))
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
