package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Linking a repository to a project from the page of the connection that reaches it, against a company that answers as Serve does. */
class RepositoryLinkTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    @Volatile private var projects = """{"slug":"web","name":"Web"},{"slug":"app","name":"App"},{"slug":"ops","name":"Ops"}"""
    @Volatile private var state = "connected"
    // How the company answers for the links of App: as they are, with nothing, or with something that holds no list of them.
    @Volatile private var app = "links"

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/forge/accounts" -> ok("""{"can_use_token":true,"accounts":[
                        {"id":3,"provider":"github_pat","label":"Work","github_login":"ada","state":"$state","access":"read_write","generation":2,
                         "repositories":[{"id":"r1","name":"acme/site","base":"main"},{"id":"r2","name":"acme/tools","base":"trunk"}]},
                        {"id":4,"provider":"github_pat","label":"Bare","github_login":"bob","state":"connected","access":"read_only","generation":1,"repositories":[]}]}""")
                    path == "/api/company/acme/projects" -> ok("""{"projects":[$projects]}""")
                    // The site is linked to Web through this connection, and to App through another. The links of Ops are not this person's to read.
                    path == "/api/company/acme/project/web/forge" -> ok("""{"repositories":[{"account_id":3,"repo_id":"r1","name":"acme/site","base":"main","access":"read_write"}],"accounts":[]}""")
                    path == "/api/company/acme/project/app/forge" && app == "dropped" -> MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START)
                    path == "/api/company/acme/project/app/forge" && app != "links" -> ok(app)
                    path == "/api/company/acme/project/app/forge" -> ok("""{"repositories":[{"account_id":9,"repo_id":"r1","name":"acme/site","base":"main","access":"read_only"}],"accounts":[]}""")
                    path == "/api/company/acme/project/ops/forge" -> MockResponse().setResponseCode(403).setBody("""{"error":"Managers only."}""")
                    path.startsWith("/api/company/acme/tool/") -> {
                        posted += path.substringAfterLast('/') to request.body.readUtf8()
                        if ("\"ops\"" in posted.last().second) ok("""{"ok":false,"error":"Only a manager links a repository."}""") else ok("""{"ok":true,"result":"Linked"}""")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private suspend fun connection(id: String): SettingsPage {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        val list = peoplePages(ServeClient(session), "acme").first { it.id == "github" }.load().flatMap { it.fields }.filterIsInstance<Field.Table>().single()
        return list.page!!(list.rows.first { it.id == id })
    }
    private fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed

    @Test fun `a connection lists what it reaches with the project each is for, and links one to a project`() = runBlocking {
        val sections = connection("3").load()
        val table = sections.first { it.title == "Repositories" }.fields.filterIsInstance<Field.Table>().single()
        assertEquals("A ticket's agents work on the repositories of its project.", sections.first { it.title == "Repositories" }.about)
        // Only a link through this connection counts, and a project whose links cannot be read is named as such.
        assertEquals(listOf(Row("r1", "acme/site", listOf("Project: Web · could not read Ops")), Row("r2", "acme/tools", listOf("Project: could not read Ops"))), table.rows)
        // The repositories are no longer strung out under how many there are.
        assertEquals("", sections.flatMap { it.fields }.filterIsInstance<Field.Info>().first { it.label == "Reaches" }.note)

        val link = table.add!!
        assertEquals(listOf("Link to a project", "Link"), listOf(link.label, link.submit))
        assertEquals(listOf("Repository", "Project", "Base branch", "Agents may"), link.all.map { it.label })
        assertEquals(listOf("r1" to "acme/site", "r2" to "acme/tools"), (link.all[0] as Input.Choice).options)
        assertEquals(listOf("web" to "Web", "app" to "App", "ops" to "Ops"), (link.all[1] as Input.Choice).options)
        // As the form opens it links the first to the first, on the repository's own base branch, for agents to push.
        assertNull(link.run(filled(link)))
        // Another repository takes its own base branch unless one is typed.
        link.run(filled(link, "which" to "r2", "project" to "app"))
        link.run(filled(link, "which" to "r2", "project" to "app", "base" to " release ", "access" to "read_only"))
        assertEquals(listOf(
            "forge_project_repository_set" to """{"project":"web","account_id":3,"repository_id":"r1","base":"main","access":"read_write"}""",
            "forge_project_repository_set" to """{"project":"app","account_id":3,"repository_id":"r2","base":"trunk","access":"read_write"}""",
            "forge_project_repository_set" to """{"project":"app","account_id":3,"repository_id":"r2","base":"release","access":"read_only"}"""), posted.toList())
        // What the company refuses is said as it says it.
        assertEquals("Only a manager links a repository.", assertThrows(ServeRefused::class.java) { runBlocking { link.run(filled(link, "project" to "ops")) } }.message)
    }

    @Test fun `a project whose links are not answered or cannot be used is named as unread, and the rest still shows`() = runBlocking {
        for (answer in listOf("dropped", """{"accounts":[]}""", """{"repositories":"none"}""", """[]""", "not json")) {
            app = answer
            val table = connection("3").load().first { it.title == "Repositories" }.fields.filterIsInstance<Field.Table>().single()
            assertEquals(answer, listOf(Row("r1", "acme/site", listOf("Project: Web · could not read App, Ops")), Row("r2", "acme/tools", listOf("Project: could not read App, Ops"))), table.rows)
            // Linking is still offered, also to the project that could not be read.
            assertEquals(answer, listOf("web", "app", "ops"), (table.add!!.all[1] as Input.Choice).options.map { it.first })
        }
    }

    @Test fun `with no project there is nothing to link to, and a connection that reaches nothing or is cut off lists nothing`() = runBlocking {
        projects = ""
        val fields = connection("3").load().first { it.title == "Repositories" }.fields
        assertNull(fields.filterIsInstance<Field.Table>().single().add)
        assertEquals(listOf(Row("r1", "acme/site", listOf("Project: none yet")), Row("r2", "acme/tools", listOf("Project: none yet"))), fields.filterIsInstance<Field.Table>().single().rows)
        assertEquals("To link one, make a project first, under Projects.", fields.filterIsInstance<Field.Info>().single().value)
        assertTrue(connection("4").load().none { it.title == "Repositories" })
        state = "disconnected"
        assertTrue(connection("3").load().none { it.title == "Repositories" })
    }
}
