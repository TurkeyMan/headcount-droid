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
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Bringing what Claude Code remembers into a project from the project's page, against a company that answers as Serve does. */
class ClaudeMemoriesTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    @Volatile private var may = true
    @Volatile private var accounts = """[{"name":"openai","provider":"codex","runtime":"Codex"},{"name":"studio","provider":"claude","runtime":"Claude Code"}]"""
    @Volatile private var folders = """{"folders":[{"folder":"D--Code-site","count":4,"path":"D:\\Code\\site","why":"project folder"},{"folder":"D--Notes","count":1,"path":null,"why":null}]}"""
    // What the project holds already of what the folder remembers, which the company tells apart: the style as it is, and another deploy.
    private val same = java.util.concurrent.CopyOnWriteArraySet(listOf("code-style"))
    // How the list of what was found is answered: as it is, or with this in its place.
    @Volatile private var rows: String? = null
    // How importing is answered: "ok", "lost" once it was done, "dropped" before it was, "garbled", "refused" or "broken".
    @Volatile private var importing = "ok"
    // Whether the folder can be read again after an import that was not answered.
    @Volatile private var readable = true
    @Volatile private var imports = 0

    private fun found(): String {
        fun status(key: String, otherwise: String) = if (key in same) "same" else otherwise
        return """{"folder":"D--Code-site","scope":"P:web","rows":[
            {"file":"style.md","key":"code-style","summary":"Tabs, not spaces","chars":14,"type":"feedback","status":"${status("code-style", "new")}"},
            {"file":"deploy.md","key":"deploy","summary":"","chars":31,"type":null,"status":"${status("deploy", "update")}"},
            {"file":"a,b.md","key":"a,b","summary":"A name with a comma","chars":3,"type":null,"status":"${status("a,b", "new")}"},
            {"file":"empty.md","key":null,"summary":"","chars":0,"type":null,"status":"skip","reason":"empty body"}]}"""
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                fun no(status: Int, why: String) = MockResponse().setResponseCode(status).setBody("""{"error":"$why"}""")
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/projects" -> ok("""{"projects":[{"slug":"web","name":"Web","status":"active","health":"green"}]}""")
                    path == "/api/company/acme/state" -> ok("""{"can_import_session":$may,"staff":[]}""")
                    path == "/api/company/acme/session-import/accounts" -> if (accounts == "refused") no(403, "Only a person brings a session in.") else ok(accounts)
                    path.startsWith("/api/company/acme/claude-memories/") -> {
                        val what = path.substringAfterLast('/')
                        val body = request.body.readUtf8()
                        posted += what to body
                        when (what) {
                            "folders" -> ok(folders)
                            "preview" -> if (imports > 0 && !readable) no(503, "Busy.") else ok(rows ?: found())
                            else -> {
                                imports++
                                val keys = Regex(""""keys":\[(.*?)]""").find(body)!!.groupValues[1].split("\",\"").map { it.trim('"') }
                                if (importing in listOf("ok", "lost", "garbled") || importing.startsWith("{") || importing == "[]") same += keys
                                when (importing) {
                                    "ok" -> ok("""{"folder":"D--Code-site","scope":"P:web","added":${keys.filter { it != "deploy" }.map { "\"$it\"" }},"updated":${keys.filter { it == "deploy" }.map { "\"$it\"" }},"unchanged":[]}""")
                                    "garbled" -> ok("""{"added":2}""")
                                    "refused" -> no(400, "Preview the memories before importing them.")
                                    "broken" -> no(500, "The disk is full.")
                                    "lost", "dropped" -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                                    // Brings in one of them and answers for that one alone.
                                    "half" -> { same += "deploy"; ok("""{"added":[],"updated":["deploy"],"unchanged":[]}""") }
                                    // Answers so and brings nothing in.
                                    else -> ok(importing.removePrefix("unmade:"))
                                }
                            }
                        }
                    }
                    else -> no(404, "No $path")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    /** The page of the Web project, opened from the list of projects as the phone opens it. */
    private val page: SettingsPage by lazy {
        runBlocking {
            val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
            session.signIn("manu", "secret", remember = false)
            val list = companyPages(ServeClient(session), "acme", "Acme", false, { it }).first { it.id == "projects" }.load().flatMap { it.fields }.filterIsInstance<Field.Table>().single()
            list.page!!(list.rows.single())
        }
    }
    private suspend fun part(): Section? = page.load().firstOrNull { it.title == "Memories from Claude Code" }
    private suspend fun form(label: String): Field.Form = part()!!.fields.filterIsInstance<Field.Form>().first { it.label == label }
    private suspend fun says(label: String): String? = part()!!.fields.filterIsInstance<Field.Info>().firstOrNull { it.label == label }?.value
    private fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
    private suspend fun actions(): List<String> = part()!!.fields.filterIsInstance<Field.Action>().map { it.label }
    private suspend fun cancel() = part()!!.fields.filterIsInstance<Field.Action>().single { it.label == "Cancel" }.run()
    private suspend fun look() { val first = form("Import from Claude Code…"); first.run(filled(first)) }
    private fun <T : Throwable> thrown(kind: Class<T>, what: suspend () -> Unit): String? = assertThrows(kind) { runBlocking { what() } }.message

    @Test fun `it is offered where a session may be brought in and a Claude account can be read`() = runBlocking {
        val first = form("Import from Claude Code…")
        assertEquals(listOf("Look for folders", true, listOf("studio" to "studio"), "studio"),
            listOf(first.submit, first.shut, (first.all.single() as Input.Choice).options, first.all.single().start))
        assertEquals("Claude Code keeps memories for each folder it works in, on the computer the server runs on. They are copied, and stay there as well.", part()!!.about)
        // Not where the company says no session may be brought in, where no account is Claude's, or where this person may not read them.
        may = false
        assertNull(part())
        may = true
        accounts = """[{"name":"openai","provider":"codex","runtime":"Codex"}]"""
        assertNull(part())
        accounts = "refused"
        assertNull(part())
        // An answer that cannot be made out is not an answer of no accounts.
        for (odd in listOf("not json", """{"accounts":[]}""", """[{"name":"studio"}]""", """[{"name":7,"provider":"claude"}]""", """["studio"]""")) {
            accounts = odd
            assertEquals(odd, "What Claude Code remembers could not be read.", thrown(ServeUnavailable::class.java) { part() })
        }
    }

    @Test fun `the folder the project works in is read by itself, and only what was chosen is brought in`() = runBlocking {
        same.clear()
        look()
        assertEquals("""{"account":"studio","project":"web"}""", posted[0].second)
        assertEquals("""{"account":"studio","folder":"D--Code-site","scope":"P:web"}""", posted[1].second)
        assertEquals(listOf("studio", "D:\\Code\\site", "2 new, 1 changed, 1 left out"), listOf(says("Account"), says("Folder"), says("Found")))
        val import = form("Import memories into Web")
        val picks = import.all.single() as Input.Many
        // Only the new and the changed can be chosen, and all of them are at first. What is there already and what is left out stand apart.
        assertEquals(listOf("code-style" to "code-style · Tabs, not spaces", "deploy" to "deploy · replaces the one that is there", "a%2Cb" to "a,b · A name with a comma"), picks.options)
        assertEquals(listOf("Import", "code-style,deploy,a%2Cb", listOf("Cancel")), listOf(import.submit, picks.value, actions()))
        assertEquals(listOf(Row("0", "empty.md", listOf("Left out: empty body"))), part()!!.fields.filterIsInstance<Field.Table>().single().rows)
        assertEquals("Choose at least one memory.", thrown(IllegalArgumentException::class.java) { import.run(filled(import, "keys" to "")) })
        assertNull(import.run(filled(import, "keys" to "deploy,a%2Cb,deploy,gone")))
        assertEquals("1 added, 1 changed.", says("Last import"))
        assertEquals("""{"account":"studio","folder":"D--Code-site","scope":"P:web","keys":["deploy","a,b"]}""", posted.last().second)
        // Once they are in, it stands as it did before anything was chosen.
        assertEquals("Import from Claude Code…", part()!!.fields.filterIsInstance<Field.Form>().single().label)
        // What is all there already has nothing to choose.
        same += listOf("code-style", "deploy", "a,b")
        look()
        // How the last one went is said until another is begun.
        assertNull(says("Last import"))
        assertEquals(listOf("3 already there, 1 left out", emptyList<String>(), listOf("Done")),
            listOf(says("Found"), part()!!.fields.filterIsInstance<Field.Form>().map { it.label }, part()!!.fields.filterIsInstance<Field.Action>().map { it.label }))
        assertEquals(listOf("Already there", "Left out: empty body"), part()!!.fields.filterIsInstance<Field.Table>().single().rows.map { it.lines.last() }.distinct())
        part()!!.fields.filterIsInstance<Field.Action>().single().run()
        assertEquals("Import from Claude Code…", part()!!.fields.filterIsInstance<Field.Form>().single().label)
    }

    @Test fun `a folder is chosen where the project works in none or several, and it can be given up`() = runBlocking {
        folders = """{"folders":[{"folder":"D--Code-site","count":4},{"folder":"D--Notes","count":1,"path":null}]}"""
        look()
        val choose = form("Folder")
        assertEquals(listOf("D--Code-site" to "D--Code-site · 4 memories", "D--Notes" to "D--Notes · 1 memory"), (choose.all.single() as Input.Choice).options)
        assertEquals(listOf("Read the memories", "D--Code-site", listOf("Cancel")), listOf(choose.submit, choose.all.single().start, actions()))
        assertEquals("Choose a folder.", thrown(IllegalArgumentException::class.java) { choose.run(filled(choose, "folder" to "elsewhere")) })
        assertNull(choose.run(filled(choose, "folder" to "D--Notes")))
        assertEquals("""{"account":"studio","folder":"D--Notes","scope":"P:web"}""", posted.last().second)
        assertEquals(listOf("D--Notes", ""), part()!!.fields.filterIsInstance<Field.Info>().first { it.label == "Folder" }.let { listOf(it.value, it.note) })
        cancel()
        assertEquals("Import from Claude Code…", part()!!.fields.filterIsInstance<Field.Form>().single().label)
        // Two the project works in: neither is taken for the one meant, and they stand first.
        folders = """{"folders":[{"folder":"D--Notes","count":1},{"folder":"D--Code-site","count":4,"path":"D:\\Code\\site"},{"folder":"D--Code-old","count":2,"path":"D:\\Code\\old"}]}"""
        look()
        assertEquals(listOf("D:\\Code\\site · 4 memories · this project works here", "D:\\Code\\old · 2 memories · this project works here", "D--Notes · 1 memory"),
            (form("Folder").all.single() as Input.Choice).options.map { it.second })
        cancel()
        // An account that remembers nothing says so.
        folders = """{"folders":[]}"""
        look()
        assertEquals(listOf("Claude Code remembers nothing on this account.", listOf("Done")), listOf(says("Folders"), part()!!.fields.filterIsInstance<Field.Action>().map { it.label }))
    }

    @Test fun `an import with no answer is settled by what the folder then shows`() = runBlocking {
        fun writes() = posted.count { it.first == "import" }
        // Done, and its answer lost or not one that accounts for what was sent: they are there, so it goes on.
        for (how in listOf("lost", "garbled", """{"added":[7],"updated":[],"unchanged":[]}""", """{"added":["elsewhere"],"updated":[],"unchanged":[]}""",
            """{"added":["deploy"],"updated":["deploy"],"unchanged":[]}""", """{"added":["deploy"],"updated":[]}""", "[]")) {
            same.clear()
            importing = how
            look()
            val import = form("Import memories into Web")
            assertNull(how, import.run(filled(import)))
            assertEquals(how, "They are all there.", says("Last import"))
            assertEquals(how, "Import from Claude Code…", part()!!.fields.filterIsInstance<Field.Form>().single().label)
        }
        // An answer that leaves out what was sent says nothing of it, even one that names nothing at all. What the folder
        // then shows decides, and what is not there stays offered and chosen.
        for ((how, told, left) in listOf(
            Triple("""unmade:{"added":[],"updated":[],"unchanged":[]}""", "No answer came, and none of them are there. Import again.", "code-style,deploy,a%2Cb"),
            Triple("half", "No answer came, and not all of them are there. Import again.", "code-style,a%2Cb"))) {
            same.clear()
            importing = how
            look()
            val import = form("Import memories into Web")
            assertNull(how, import.run(filled(import)))
            assertEquals(how, listOf(told, left), listOf(says("Last import"), form("Import memories into Web").all.single().start))
            cancel()
        }
        // Not done: it is said, and they all stand there chosen still. The form as it was drawn before sends nothing more.
        for (how in listOf("dropped", "broken")) {
            same.clear()
            importing = how
            look()
            val import = form("Import memories into Web")
            assertNull(how, import.run(filled(import)))
            assertEquals(how, "No answer came, and none of them are there. Import again.", says("Last import"))
            assertEquals(how, "code-style,deploy,a%2Cb", form("Import memories into Web").all.single().start)
            val before = writes()
            assertEquals(how, "The memories were read again since. Choose again.", thrown(IllegalStateException::class.java) { import.run(filled(import)) })
            assertEquals(how, before, writes())
            cancel()
        }
        // Some of them there by then: the rest stands to choose, what was chosen of it chosen still, and the next import sends just that.
        same.clear()
        importing = "dropped"
        look()
        val all = form("Import memories into Web")
        same += "deploy"
        assertNull(all.run(filled(all, "keys" to "code-style,deploy")))
        assertEquals("No answer came, and not all of them are there. Import again.", says("Last import"))
        val rest = form("Import memories into Web")
        assertEquals(listOf(listOf("code-style", "a%2Cb"), "code-style"), listOf((rest.all.single() as Input.Many).options.map { it.first }, rest.all.single().start))
        importing = "ok"
        assertNull(rest.run(filled(rest)))
        assertEquals("""{"account":"studio","folder":"D--Code-site","scope":"P:web","keys":["code-style"]}""", posted.last().second)
        assertEquals("1 added.", says("Last import"))

        // Neither the answer nor the folder after it can be read: the outcome is not known, and is not called a refusal.
        // Whatever else answers, the page is not shown until the folder was read, and nothing is sent meanwhile.
        same.clear()
        importing = "lost"
        look()
        val sent = form("Import memories into Web")
        readable = false
        assertThrows(ServeUnavailable::class.java) { runBlocking { sent.run(filled(sent)) } }
        val once = writes()
        assertThrows(Exception::class.java) { runBlocking { page.load() } }
        assertThrows(Exception::class.java) { runBlocking { sent.run(filled(sent)) } }
        assertEquals(once, writes())
        // Once the folder can be read it is settled, here as done.
        readable = true
        assertEquals("They are all there.", says("Last import"))
        assertEquals(once, writes())
        // Not done, and settled by the form drawn before being sent again: that reads the folder and sends nothing.
        same.clear()
        importing = "dropped"
        look()
        val again = form("Import memories into Web")
        readable = false
        assertThrows(ServeUnavailable::class.java) { runBlocking { again.run(filled(again)) } }
        readable = true
        val then = writes()
        assertNull(again.run(filled(again)))
        assertEquals(listOf(then, "No answer came, and none of them are there. Import again."), listOf(writes(), says("Last import")))
        // What the company refuses is said in its words, and the choice stays.
        importing = "refused"
        val last = form("Import memories into Web")
        assertEquals("Preview the memories before importing them.", thrown(ServeRefused::class.java) { last.run(filled(last)) })
        assertEquals("Import memories into Web", part()!!.fields.filterIsInstance<Field.Form>().single().label)
    }

    @Test fun `folders and memories that cannot be made out are unread, never none`() = runBlocking {
        val unread = "What Claude Code remembers could not be read."
        for (odd in listOf("not json", "[]", """{"folders":"none"}""", """{"folders":["D--Notes"]}""", """{"folders":[{"folder":"D--Notes"}]}""", """{"folders":[{"folder":"","count":1}]}""",
            """{"folders":[{"folder":"D--Notes","count":"1"}]}""", """{"folders":[{"folder":"D--Notes","count":1,"path":7}]}""")) {
            folders = odd
            assertEquals(odd, unread, thrown(ServeUnavailable::class.java) { look() })
            assertEquals(odd, "Import from Claude Code…", part()!!.fields.filterIsInstance<Field.Form>().single().label)
        }
        folders = """{"folders":[{"folder":"D--Notes","count":1}]}"""
        look()
        val choose = form("Folder")
        for (odd in listOf("not json", "[]", """{"rows":"none"}""", """{"rows":["a"]}""", """{"rows":[{"file":"a.md","key":"a"}]}""", """{"rows":[{"file":"a.md","key":null,"status":"new"}]}""",
            """{"rows":[{"file":"a.md","key":7,"status":"new"}]}""", """{"rows":[{"key":null,"status":"skip"}]}""", """{"rows":[{"file":"a.md","key":"a","summary":"One","status":"held"}]}""",
            """{"rows":[{"file":"a.md","key":"a","status":"new"},{"file":"b.md","key":"a","status":"same"}]}""")) {
            rows = odd
            assertEquals(odd, unread, thrown(ServeUnavailable::class.java) { choose.run(filled(choose)) })
            assertEquals(odd, "Folder", part()!!.fields.filterIsInstance<Field.Form>().single().label)
        }
        // A folder with nothing in it says so.
        rows = """{"rows":[]}"""
        choose.run(filled(choose))
        assertEquals("Nothing is remembered there.", says("Found"))
    }
}
