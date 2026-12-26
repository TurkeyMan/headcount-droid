package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.HireForm
import io.github.turkeyman.headcount.core.HireNotKnown
import io.github.turkeyman.headcount.core.Job
import io.github.turkeyman.headcount.core.SignIn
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

/** Adding an agent with a job of its own, against a company that answers as Serve does. */
class HiringTest {
    private val server = MockWebServer()
    private val posted = mutableListOf<Pair<String, String>>()
    // What the company holds: its accounts, its roles beside the reader's own, and who is in it beside the reader.
    @Volatile private var accounts = """{"id":3,"name":"claude","provider":"claude","usage":{"ok":true,"default_model":"claude-sonnet-5","models":[{"id":"claude-sonnet-5","name":"Sonnet 5"},{"id":"claude-opus-5","name":"Opus 5"}],"windows":[{"used_pct":12.4},{"used_pct":40.6}]}}"""
    @Volatile private var roles = """{"id":9,"slug":"scribe","title":"Release Scribe"}"""
    @Volatile private var staff = setOf("grace")
    // Whether the roles come as a bare list, as the server gives them, or under a name.
    @Volatile private var bare = true
    // How the company takes being asked to make a role or add someone: as asked, refusing in these words, or doing it and losing its answer.
    @Volatile private var refuses = emptyMap<String, String>()
    @Volatile private var loses = emptySet<String>()
    // What it answers in place of a list, where that is not to be the list.
    @Volatile private var instead = emptyMap<String, MockResponse>()
    // What it says of anyone beside the reader, once it has been asked to add someone.
    @Volatile private var onceAsked: MockResponse? = null

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fun ok(body: String) = MockResponse().setBody(body)
                val path = request.path.orEmpty().removePrefix("/api/company/acme/")
                instead[path]?.let { return it }
                if (path.startsWith("staff/") && path != "staff/manu" && posted.any { it.first == "staff_hire" }) onceAsked?.let { return it }
                return when {
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "accounts" -> ok("""{"accounts":[$accounts]}""")
                    path == "positions" -> ok("""[{"id":1,"slug":"owner","title":"Owner"}${if (roles.isEmpty()) "" else ",$roles"}]""".let { if (bare) it else """{"positions":$it}""" })
                    path == "staff/manu" -> ok("""{"handle":"manu","positions":[{"slug":"owner","title":"Owner"}]}""")
                    path.startsWith("staff/") -> if (path.removePrefix("staff/") in staff) ok("""{"handle":"${path.removePrefix("staff/")}","positions":[]}""") else MockResponse().setResponseCode(404).setBody("""{"error":"No such person."}""")
                    path == "accounts/refresh" -> { posted += "refresh" to request.body.readUtf8(); refuses["refresh"]?.let { MockResponse().setResponseCode(400).setBody("""{"error":"$it"}""") } ?: ok("""{"ok":true}""") }
                    path.startsWith("tool/") -> {
                        val tool = path.removePrefix("tool/")
                        val body = request.body.readUtf8()
                        posted += tool to body
                        refuses[tool]?.let { return ok("""{"ok":false,"error":"$it"}""") }
                        if (tool == "position_define") roles += (if (roles.isEmpty()) "" else ",") + """{"id":20,"slug":"${Regex("\"slug\":\"([^\"]+)\"").find(body)!!.groupValues[1]}","title":"${Regex("\"title\":\"([^\"]+)\"").find(body)!!.groupValues[1]}"}"""
                        if (tool == "staff_hire") staff = staff + Regex("\"handle\":\"([^\"]+)\"").find(body)!!.groupValues[1]
                        if (tool == "account_define") accounts += """,{"id":5,"name":"codex","provider":"codex"}"""
                        if (tool in loses) MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok(if (tool == "account_define") """{"ok":true,"result":{"name":"codex"}}""" else """{"ok":true,"result":"Done"}""")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"No $path"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private fun hiring(): Hiring = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        Hiring(ServeClient(session), "acme", "manu")
    }
    private fun made() = posted.filter { it.first != "refresh" }

    @Test fun `a handle is made from a name as the company makes one`() {
        assertEquals(listOf("ada", "release-scribe", "zoe-b", "a_b", "", "x".repeat(40)),
            listOf("Ada", " Release Scribe ", "Zoë B.", "--a_b--", "!!!", "x".repeat(50)).map(::handleFromName))
    }

    @Test fun `what an agent can run on is read with the makers the company has no sign-in with`() = runBlocking {
        accounts += """,{"id":4,"name":"work","provider":"codex","sign_in":"codex login","usage":{"ok":false,"error":"Not signed in"}},{"id":6,"name":"spare","provider":"codex"},{"id":7,"name":"off","provider":"codex","disabled":true},{"id":8,"name":"sub","provider":"codex","parent_account":"work"}"""
        val hiring = hiring()
        val read = hiring.read()
        assertEquals(listOf(
            SignIn(3, "claude", "claude", "Claude", true, "Sonnet 5 · 41% used", null, "claude-sonnet-5"),
            SignIn(4, "work", "codex", "work", false, "Not signed in", "codex login", null),
            SignIn(6, "spare", "codex", "spare", null, "Not read yet", null, null)), read.accounts)
        assertEquals(listOf(SignIn(null, null, "gemini", "Gemini", null, "Uses the sign-in of the computer the server runs on", null, null)), read.makers)
        assertEquals(listOf("claude", "work", "spare", "maker:gemini"), (read.accounts + read.makers).map { it.key })
        // The jobs there are, without the reader's own; one is joined by its title however it is written, or by the name made from it.
        assertEquals(listOf("Release Scribe"), hiring.jobs())
        assertEquals(Job(9, "scribe", "Release Scribe"), hiring.joins(" release scribe "))
        assertEquals(Job(9, "scribe", "Release Scribe"), hiring.joins("Scribe"))
        assertNull(hiring.joins("Owner"))
        assertNull(hiring.joins("Assistant"))
    }

    @Test fun `a list that cannot be made out is not read as a shorter one`() = runBlocking {
        val hiring = hiring()
        for ((path, odd) in listOf("accounts" to """{}""", "accounts" to """{"accounts":[{"provider":"claude"}]}""", "positions" to """[]""", "positions" to """{"positions":[{"slug":"scribe","title":"Scribe"}]}""", "staff/manu" to """{"handle":"manu"}""")) {
            instead = mapOf(path to MockResponse().setBody(odd))
            assertThrows("$path $odd", ServeUnavailable::class.java) { runBlocking { hiring.read() } }
        }
        // The roles are the same list whether the server gives them bare, as it does, or under a name.
        instead = emptyMap()
        for (shape in listOf(true, false)) {
            bare = shape
            hiring.read()
            assertEquals("$shape", Job(9, "scribe", "Release Scribe"), hiring.joins("Scribe"))
        }
    }

    @Test fun `a new job is made answering to the reader's own and told what it runs on, and the agent is added to it`() = runBlocking {
        val hiring = hiring()
        val on = hiring.read().accounts.single()
        assertEquals("ada", hiring.add(" Ada ", " Assistant ", hiring.joins("Assistant"), on))
        assertEquals(listOf(
            "position_define" to """{"slug":"assistant","title":"Assistant","kind":"standing","reports_to":"owner","worker_model_pairs":[{"account_id":3,"model":"claude-sonnet-5"}],"expected_model_choices_version":""}""",
            "staff_hire" to """{"handle":"ada","name":"Ada","kind":"agent","position":"assistant"}"""), made())
        // A job there is already is joined as it is, and nothing is made of it.
        posted.clear()
        assertEquals("linus", hiring.add("Linus", "release scribe", hiring.joins("release scribe"), null))
        assertEquals(listOf("staff_hire" to """{"handle":"linus","name":"Linus","kind":"agent","position":"scribe"}"""), made())
    }

    @Test fun `nothing is made where the name or the job will not do, or it no longer stands as the person was shown`() = runBlocking {
        val hiring = hiring()
        val on = hiring.read().accounts.single()
        fun said(name: String, job: String, joins: Job?, account: SignIn? = on) = try { runBlocking { hiring.add(name, job, joins, account) }; "added" } catch (e: Exception) { e.message }
        assertEquals("The name needs a letter or a digit to make a handle from.", said("!!", "Assistant", null))
        assertEquals("The job needs a letter or a digit in it.", said("Ada", "--", null))
        assertEquals("Owner is your own job. Give the agent another.", said("Ada", "owner", null))
        assertEquals("@grace is taken. Choose another name.", said("Grace", "Assistant", null))
        assertEquals("Choose what Ada runs on.", said("Ada", "Assistant", null, null))
        assertEquals("Choose what Ada runs on.", said("Ada", "Assistant", null, on.copy(ready = false)))
        // Shown as new, and made by someone else since; shown as there, and gone since.
        assertEquals("The job Release Scribe has been made in the meantime. Add Ada again to join it.", said("Ada", "Release Scribe", null))
        val shown = hiring.joins("Release Scribe")
        roles = ""
        assertEquals("The job Release Scribe is no longer there. Choose what Ada runs on to make it.", said("Ada", "Release Scribe", shown))
        // Another role that has come to have its name is not the one that was shown.
        roles = """{"id":31,"slug":"scribe","title":"Release Scribe"}"""
        assertEquals("The job Release Scribe has been made in the meantime. Add Ada again to join it.", said("Ada", "Release Scribe", shown))
        assertEquals(emptyList<Pair<String, String>>(), made())
        // Whether the name is taken has to be known first.
        instead = mapOf("staff/ada" to MockResponse().setResponseCode(500).setBody("""{"error":"The database is locked."}"""))
        assertEquals("Whether @ada is taken could not be read.", said("Ada", "Assistant", null))
        assertEquals(emptyList<Pair<String, String>>(), made())
    }

    @Test fun `what the company refuses is said as it says it, with the job that was made for the agent by then`() = runBlocking {
        val hiring = hiring()
        val on = hiring.read().accounts.single()
        refuses = mapOf("position_define" to "Only a manager may make a role.")
        assertEquals("Only a manager may make a role.", assertThrows(ServeRefused::class.java) { runBlocking { hiring.add("Ada", "Assistant", null, on) } }.message)
        assertEquals(listOf("position_define"), made().map { it.first })
        refuses = mapOf("staff_hire" to "The company is full.")
        assertEquals("The company is full. The job Assistant had been made for Ada by then.", assertThrows(IllegalStateException::class.java) { runBlocking { hiring.add("Ada", "Assistant", null, on) } }.message)
        // The job is there now, and is what the person is shown next.
        assertEquals("Assistant", hiring.joins("Assistant")?.title)
        assertEquals("The company is full.", assertThrows(ServeRefused::class.java) { runBlocking { hiring.add("Ada", "Assistant", hiring.joins("Assistant"), null) } }.message)
    }

    @Test fun `a job somebody else made in the same moment is not given other models, and is there to be joined`() = runBlocking {
        val hiring = hiring()
        val on = hiring.read().accounts.single()
        // The job is not there when it is looked for, and is by the time the company is asked to make it: the company says so.
        instead = mapOf("tool/position_define" to MockResponse().setBody("""{"ok":false,"error":"There is a role assistant already.","code":"VERSION_CHANGED"}"""))
        val theirs = """{"id":21,"slug":"assistant","title":"Assistant"}"""
        server.dispatcher = object : Dispatcher() {
            private val inner = server.dispatcher
            override fun dispatch(request: RecordedRequest): MockResponse {
                val answer = inner.dispatch(request)
                if (request.path.orEmpty().endsWith("/tool/position_define") && theirs !in roles) roles += ",$theirs"
                return answer
            }
        }
        assertEquals("The job Assistant has been made in the meantime. Add Ada again to join it.", assertThrows(IllegalStateException::class.java) { runBlocking { hiring.add("Ada", "Assistant", null, on) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), made())
        // What was read since is what the person is shown, and joining it makes no job.
        assertEquals(Job(21, "assistant", "Assistant"), hiring.joins("Assistant"))
        assertEquals("ada", hiring.add("Ada", "Assistant", hiring.joins("Assistant"), null))
        assertEquals(listOf("staff_hire"), made().map { it.first })
    }

    @Test fun `a lost answer is not a refusal, and what came of it is read`() = runBlocking {
        val hiring = hiring()
        val on = hiring.read().accounts.single()
        // The agent was added and the answer lost: it is there, so it was added.
        loses = setOf("staff_hire")
        assertEquals("ada", hiring.add("Ada", "Release Scribe", hiring.joins("Release Scribe"), null))
        assertEquals(1, made().size)
        // The job was made and the answer lost: it is not taken for this one's, and the person is shown it to join.
        posted.clear(); loses = setOf("position_define")
        assertEquals("The answer was lost. There is a job Assistant now: add Bea again to join it.", assertThrows(IllegalStateException::class.java) { runBlocking { hiring.add("Bea", "Assistant", null, on) } }.message)
        assertEquals(listOf("position_define"), made().map { it.first })
        // Nothing can be read of what came of it: that is said, and it is not called refused.
        posted.clear(); loses = setOf("staff_hire")
        instead = emptyMap()
        val shown = hiring.joins("Assistant")
        val gate = MockResponse().setResponseCode(503).setBody("""{"error":"Busy."}""")
        // The name is free when it is looked at first, and cannot be read once the answer is lost.
        var looks = 0
        server.dispatcher = object : Dispatcher() {
            private val inner = server.dispatcher
            override fun dispatch(request: RecordedRequest): MockResponse = if (request.path.orEmpty().endsWith("/staff/cy") && looks++ > 0) gate else inner.dispatch(request)
        }
        assertEquals("The answer was lost, so it is not known whether Cy was added. Look at the team before adding again.", assertThrows(HireNotKnown::class.java) { runBlocking { hiring.add("Cy", "Assistant", shown, null) } }.message)
        assertEquals(1, made().size)
    }

    @Test fun `a sign-in is read again, and one of a maker the company has none with is set up first`() = runBlocking {
        val hiring = hiring()
        val read = hiring.read()
        val codex = read.makers.first { it.maker == "codex" }
        val after = hiring.check(codex)
        assertEquals(listOf("account_define" to """{"name":"codex","provider":"codex","kind":"default"}""", "refresh" to """{"name":"codex"}"""), posted.toList())
        assertEquals(listOf("claude", "codex"), after.accounts.map { it.name })
        assertEquals(listOf("gemini"), after.makers.map { it.maker })
        // A reading that fails is said, unless the account itself now says why it is not ready.
        refuses = mapOf("refresh" to "The maker does not answer.")
        assertEquals("The maker does not answer.", assertThrows(ServeRefused::class.java) { runBlocking { hiring.check(after.accounts.first()) } }.message)
        accounts = """{"id":3,"name":"claude","provider":"claude","sign_in":"claude login","usage":{"ok":false,"error":"Not signed in"}}"""
        assertEquals(SignIn(3, "claude", "claude", "Claude", false, "Not signed in", "claude login", null), hiring.check(after.accounts.first()).accounts.single())
    }

    @Test fun `the form says what a job joins, offers what the agent can run on, and adds it as it stands`() = runBlocking {
        val form = HireForm(hiring(), first = true)
        assertEquals(listOf("Assistant", "Add agent", "false"), form.state.value.let { listOf(it.job, it.go, it.may.toString()) })
        // What it can run on is read, and the one that is ready is chosen.
        assertEquals(emptyList<SignIn>(), form.begin())
        assertEquals(listOf("claude", "claude", "", "Release Scribe"), form.state.value.let { listOf(it.offered.single().name, it.chosen, it.said, it.jobs.single()) })
        form.name(" Ada ")
        assertEquals("Add Ada" to true, form.state.value.let { it.go to it.may })
        // A job there is already is joined, which is said first, and needs no choice of what it runs on.
        form.job("release scribe")
        assertEquals("There is a job Release Scribe already. Ada joins it, and runs on what it runs on.", form.state.value.said)
        form.job("Assistant")
        assertEquals("", form.state.value.said)
        assertEquals("ada", form.add())
        assertEquals(listOf("position_define", "staff_hire"), made().map { it.first })
        // Asked again as it stands, the job is there by then: that is said, and it is there to join, which the name being taken refuses.
        assertNull(form.add())
        assertEquals("The job Assistant has been made in the meantime. Add Ada again to join it.", form.state.value.refused)
        assertEquals("Assistant", form.state.value.joins?.title)
        assertNull(form.add())
        assertEquals("@ada is taken. Choose another name.", form.state.value.refused)
        assertEquals(2, made().size)
    }

    @Test fun `a company with no sign-in is offered each maker, and one that is not ready says what to run`() = runBlocking {
        accounts = ""
        instead = mapOf("accounts" to MockResponse().setBody("""{"accounts":[]}"""))
        val form = HireForm(hiring())
        assertEquals(emptyList<SignIn>(), form.begin())
        assertEquals(listOf("maker:claude", "maker:codex", "maker:gemini") to null, form.state.value.let { it.offered.map { one -> one.key } to it.chosen })
        form.name("Ada"); form.job("Assistant")
        assertEquals(false, form.state.value.may)
        // Choosing one that was never read asks for it to be read; that sets it up, and it is chosen as the account it became.
        val codex = form.state.value.offered[1]
        assertEquals(true, form.choose(codex))
        instead = mapOf("tool/account_define" to MockResponse().setBody("""{"ok":true,"result":{"name":"codex"}}"""))
        accounts = """{"id":5,"name":"codex","provider":"codex","sign_in":"codex login","usage":{"ok":false,"error":"Not signed in"}}"""
        form.check(codex)
        val now = form.state.value
        assertEquals(listOf("codex", "false", "On the computer the server runs on, run codex login and sign in. If it is not found, install Codex first."), listOf(now.chosen, now.may.toString(), now.help))
        // The makers stay on offer beside it, as the company had none to begin with.
        assertEquals(listOf("maker:claude", "codex", "maker:gemini"), now.offered.map { it.key })
        assertEquals(emptySet<String>(), now.checking)
        // Signed in since, and checked again: it is ready, and the agent can be added.
        accounts = """{"id":5,"name":"codex","provider":"codex","usage":{"ok":true,"models":[{"id":"gpt-5-codex","name":"GPT-5 Codex","default":true}]}}"""
        form.check(form.state.value.now!!)
        assertEquals(listOf("true", "GPT-5 Codex", null), form.state.value.let { listOf(it.may.toString(), it.now!!.says, it.help) })
    }

    @Test fun `an answer that is not that very person says nothing of them, before adding or after a lost answer`() = runBlocking {
        // Answered well, and with a list, a word, nobody, somebody else, a name that is no text, or no JSON at all.
        val odd = listOf("[]", "\"cy\"", "{}", """{"handle":"grace","positions":[]}""", """{"handle":7}""", "<p>Welcome</p>")
        val hiring = hiring()
        hiring.read()
        val shown = hiring.joins("Release Scribe")
        // Before anything is made, whether the name is taken is not known, so nothing is asked for.
        for (answer in odd) {
            instead = mapOf("staff/cy" to MockResponse().setBody(answer))
            assertEquals(answer, "Whether @cy is taken could not be read.", assertThrows(ServeUnavailable::class.java) { runBlocking { hiring.add("Cy", "Release Scribe", shown, null) } }.message)
            assertEquals(answer, "Whether @cy is taken could not be read.", assertThrows(ServeUnavailable::class.java) { runBlocking { hiring.add("Cy", "Assistant", null, hiring.read().accounts.single()) } }.message)
        }
        assertEquals(emptyList<Pair<String, String>>(), made())
        // After a lost answer it is not known whether the agent was added: the form says so, and asks for nothing more.
        instead = emptyMap()
        for (answer in odd) {
            posted.clear(); staff = setOf("grace"); loses = setOf("staff_hire")
            val form = HireForm(hiring())
            form.begin()
            form.name("Cy"); form.job("Release Scribe")
            onceAsked = MockResponse().setBody(answer)
            assertNull(answer, form.add())
            val now = form.state.value
            assertEquals(answer, listOf("The answer was lost, so it is not known whether Cy was added. Look at the team before adding again.", null, "false"), listOf(now.lost, now.refused, now.may.toString()))
            assertNull(answer, form.add())
            assertEquals(answer, listOf("staff_hire"), made().map { it.first })
            onceAsked = null
        }
    }

    @Test fun `where it is not known whether the agent was added, the form says so and adds nothing more`() = runBlocking {
        val form = HireForm(hiring())
        form.begin()
        form.name("Cy"); form.job("Release Scribe")
        loses = setOf("staff_hire")
        var looks = 0
        server.dispatcher = object : Dispatcher() {
            private val inner = server.dispatcher
            override fun dispatch(request: RecordedRequest): MockResponse = if (request.path.orEmpty().endsWith("/staff/cy") && looks++ > 0) MockResponse().setResponseCode(503).setBody("""{"error":"Busy."}""") else inner.dispatch(request)
        }
        assertNull(form.add())
        val now = form.state.value
        assertEquals(listOf("The answer was lost, so it is not known whether Cy was added. Look at the team before adding again.", null, "false", "false"), listOf(now.lost, now.refused, now.busy.toString(), now.may.toString()))
        assertNull(form.add())
        assertEquals(1, made().size)
        // What could not be read to begin with is said, and nothing is offered.
        instead = mapOf("accounts" to MockResponse().setBody("""{}"""))
        val unread = HireForm(hiring())
        assertEquals(emptyList<SignIn>(), unread.begin())
        assertEquals("Could not read what it can run on: The accounts could not be read.", unread.state.value.said)
    }
}
