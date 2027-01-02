package io.github.turkeyman.headcount.core.serve

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ServeSessionTest {
    private val server = MockWebServer()
    private val store = MemoryCredentialStore()
    private var signedOut = 0
    private lateinit var origin: String

    @Before fun start() { server.start(); origin = server.url("/").toString().trimEnd('/') }
    @After fun stop() { server.shutdown() }

    private fun session(now: () -> Long = { 0 }) = ServeSession(origin, OkHttpClient(), store, now) { signedOut++ }
    private fun ok(body: String) = MockResponse().setBody(body)
    private fun pair(n: Int, expires: String = "2099-01-01T00:00:00Z", of: String? = "s-1") =
        """{${of?.let { "\"server_id\":\"$it\"," }.orEmpty()}"token":"hc_sess_$n","expires_at":"$expires","refresh_token":"hc_ref_$n","refresh_expires_at":"2099-02-01T00:00:00Z"}"""
    /** What the device kept of [pair] once the server had named whom it is for. */
    private fun kept(n: Int, expires: String = "2099-01-01T00:00:00Z", of: String? = "s-1") = json.decodeFromString<Credentials>(pair(n, expires, of)).copy(heldFor = "7")
    /** The signed-in account, as the server that issued [pair] tells it. */
    private val me = """{"id":7,"server":{"id":"s-1","name":"PC"}}"""

    @Test fun `sign-in asks for a token and sends no credential`() = runBlocking {
        server.enqueue(ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}"""))
        server.enqueue(ok("""{"id":7}"""))
        val session = session()
        session.signIn("manu", "secret", remember = false)

        val login = server.takeRequest()
        assertEquals("/api/auth/login", login.path)
        assertNull(login.getHeader("Authorization"))
        assertNull(login.getHeader("Cookie"))
        assertEquals("""{"login":"manu","password":"secret","remember":false,"mode":"token"}""", login.body.readUtf8())

        session.call("/api/auth/me")
        assertEquals("Bearer hc_sess_1", server.takeRequest().getHeader("Authorization"))
        assertTrue(session.signedIn)
        // A sign-in that was not to be remembered is never written down.
        assertNull(store.load(origin))
    }

    @Test fun `a remembered sign-in is stored and picked up by the next run`() = runBlocking {
        server.enqueue(ok(pair(1)))
        val first = session()
        first.signIn("manu", "secret", remember = true)
        // It is written down once the server has named whom it is for.
        assertNull(store.load(origin))
        assertTrue(first.isFor("7"))
        assertEquals("hc_ref_1", store.load(origin)?.refreshToken)
        assertTrue(session().signedIn)
    }

    @Test fun `a sign-in from a server too old to say which it is is kept as before, and ends when what answers for it says which server it is`() = runBlocking {
        server.enqueue(ok(pair(1, of = null)))
        val session = session()
        session.signIn("manu", "secret", remember = true)
        session.isFor("7")
        assertEquals(listOf(true, true, null), listOf(session.signedIn, session.isRemembered, session.serverId))
        assertEquals("hc_ref_1", store.load(origin)?.refreshToken)
        // Its renewal is taken from one that still does not say, as it always was.
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(ok(pair(2, of = null)))
        server.enqueue(ok("{}"))
        assertEquals(200, session().call("/api/state").status)
        assertEquals(listOf("hc_ref_2", null), listOf(store.load(origin)?.refreshToken, store.load(origin)?.serverId))
        // A server ends every sign-in when it first takes an ID. One that renews this one and says which it is is not
        // the server signed in to, and neither is one that tells the account so.
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(ok(pair(3)))
        val renewed = session()
        assertEquals(401, renewed.call("/api/state").status)
        assertEquals(listOf(false, true, null), listOf(renewed.signedIn, renewed.strayed, store.load(origin)))
        store.save(origin, kept(4, of = null))
        server.enqueue(ok(me))
        val told = session()
        assertTrue(try { ServeClient(told).user(); false } catch (_: SignInRequired) { true })
        assertEquals(listOf(false, true, null), listOf(told.signedIn, told.strayed, store.load(origin)))
    }

    @Test fun `a renewal answered by another server ends the sign-in, and what it issued is not used`() {
        // One that no longer says which it is is not the one that did.
        for (other in listOf("s-2", null)) runBlocking {
            val before = server.requestCount
            store.save(origin, kept(1))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(ok(pair(2, of = other)))
            val session = session()
            assertEquals("s-1", session.serverId)
            assertEquals("$other", 401, session.call("/api/state").status)
            assertEquals("$other", listOf(false, true, null), listOf(session.signedIn, session.strayed, session.serverId))
            assertNull(store.load(origin))
            // The request was not repeated with the other server's token.
            assertEquals(2, server.requestCount - before)
            server.takeRequest(); server.takeRequest()
            // Signing in afresh is with whichever server answers, and is kept as that.
            server.enqueue(ok(pair(3, of = other)))
            session.signIn("manu", "secret", remember = true)
            session.isFor("7")
            assertEquals(listOf(true, false, other), listOf(session.signedIn, session.strayed, store.load(origin)?.serverId))
            server.takeRequest()
        }
        assertEquals(2, signedOut)
    }

    @Test fun `an account told by another server than the one signed in to ends the sign-in before anything else is asked`() = runBlocking {
        for (odd in listOf("""{"id":7,"server":{"id":"s-2","name":"PC"}}""", """{"id":7}""", """{"id":7,"server":{"name":"PC"}}""")) {
            val before = server.requestCount
            store.save(origin, kept(1))
            server.enqueue(ok(odd))
            val session = session()
            val refused = try { ServeClient(session).companies(); null } catch (e: SignInRequired) { e }
            assertTrue(odd, refused != null)
            assertEquals(odd, listOf(false, true, 1), listOf(session.signedIn, session.strayed, server.requestCount - before))
            assertNull(store.load(origin))
        }
        // The one signed in to says which it is and what it is called; a company says what it is known by for good.
        store.save(origin, kept(1))
        server.enqueue(ok(me))
        server.enqueue(ok("""{"companies":[{"id":"acme","name":"Acme","uid":"u-1"},{"id":"old","name":"Old"}]}"""))
        val client = ServeClient(session())
        assertEquals(ServerSaid("s-1", "PC"), client.server())
        assertEquals(listOf(CompanyEntry("acme", "Acme", "u-1"), CompanyEntry("old", "Old")), client.companies())
        // One too old to say is not asked to: the sign-in with it names no server either.
        store.clear(origin)
        server.enqueue(ok(pair(4, of = null)))
        server.enqueue(ok("""{"id":7}"""))
        val old = session()
        old.signIn("manu", "secret", remember = false)
        assertNull(ServeClient(old).server())
        assertTrue(old.signedIn)
    }

    @Test fun `a sign-in is held to the person it was made for, also when renewed, and ends where the server names another`() = runBlocking {
        // One kept by a version that did not note whom it was for is not taken up: it is let go of, and nothing is sent with it.
        store.save(origin, json.decodeFromString<Credentials>(pair(9)))
        val legacy = session()
        assertEquals(listOf(false, true, null), listOf(legacy.signedIn, legacy.unheld, store.load(origin)))
        server.enqueue(MockResponse().setResponseCode(401))
        legacy.call("/api/company-registry")
        assertNull(server.takeRequest().getHeader("Authorization"))
        assertEquals(0, signedOut)
        // Signed in anew, it is kept once the server has named the person, and taken up by the next run as theirs.
        server.enqueue(ok(pair(1)))
        server.enqueue(ok(me))
        val first = session()
        first.signIn("manu", "secret", remember = true)
        assertEquals(listOf(false, null), listOf(first.unheld, store.load(origin)))
        assertEquals("7", ServeClient(first).user())
        assertEquals("7", store.load(origin)?.heldFor)
        assertEquals(listOf(true, false), session().let { listOf(it.signedIn, it.unheld) })
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(ok(pair(2)))
        server.enqueue(ok("{}"))
        first.call("/api/company-registry")
        assertEquals(listOf("hc_ref_2", "7"), store.load(origin)?.let { listOf(it.refreshToken, it.heldFor) })
        // Started again, the same server names somebody else for it. The server is the same, so it is not said to be another.
        server.enqueue(ok("""{"id":8,"server":{"id":"s-1","name":"PC"}}"""))
        val next = session()
        val before = signedOut to server.requestCount
        val refused = try { ServeClient(next).companies(); null } catch (e: SignInRequired) { e }
        assertTrue(refused != null)
        assertEquals(listOf(false, false, null, before.first + 1, before.second + 1), listOf(next.signedIn, next.strayed, store.load(origin), signedOut, server.requestCount))
    }

    @Test fun `what the device keeps is named by server, person and company, and by address only where the server cannot say`() {
        val here = "https://one.example"
        val acme = CompanyEntry("acme", "Acme", "u-1")
        // Two servers with the same account and company IDs are two places; the same server at another address is one.
        assertEquals("server:s-1:7:u-1", KeptFor.key(here, "s-1", "7", acme))
        assertEquals(KeptFor.key(here, "s-1", "7", acme), KeptFor.key("https://alias.example:4780", "s-1", "7", acme))
        val places = listOf(KeptFor.key(here, "s-1", "7", acme), KeptFor.key(here, "s-2", "7", acme), KeptFor.key(here, "s-1", "8", acme), KeptFor.key(here, "s-1", "7", CompanyEntry("acme", "Acme", "u-2")))
        assertEquals(4, places.toSet().size)
        // A company renamed, or given another ID, is still the same one.
        assertEquals(places[0], KeptFor.key(here, "s-1", "7", CompanyEntry("acme-ltd", "Acme Ltd", "u-1")))
        // A server too old to say is named as before. What was kept so is not what is kept once it says which it is.
        val old = KeptFor.key(here, null, "7", CompanyEntry("acme", "Acme"))
        assertEquals("https://one.example:7:acme", old)
        assertEquals(old, KeptFor.key(here, "s-1", "7", CompanyEntry("acme", "Acme")))
        assertEquals(old, KeptFor.key(here, null, "7", acme))
        assertFalse(old in places)
    }

    @Test fun `a server beside the first is remembered only where it says which server it is`() = runBlocking {
        val beside = { ServeSession(origin, OkHttpClient(), NamedOnly(store), { 0 }) { signedOut++ } }
        // One that says so is kept, and taken up by the next run.
        server.enqueue(ok(pair(1)))
        beside().let { it.signIn("manu", "secret", remember = true); it.isFor("7") }
        assertEquals("s-1", store.load(origin)?.serverId)
        assertEquals(listOf(true, "s-1"), beside().let { listOf(it.signedIn, it.serverId) })
        // One too old to say is signed in to for this run, and nothing of it is written down, nor left from before.
        server.enqueue(ok(pair(2, of = null)))
        val old = beside()
        old.signIn("manu", "secret", remember = true)
        assertTrue(old.signedIn)
        assertNull(store.load(origin))
        assertFalse(beside().signedIn)
        // A sign-in kept for the address without saying which server it was with is not taken up, so nothing of it is sent.
        store.save(origin, kept(3, of = null))
        val next = beside()
        assertFalse(next.signedIn)
        server.enqueue(MockResponse().setResponseCode(401))
        val before = server.requestCount
        next.call("/api/state")
        repeat(before) { server.takeRequest() }
        assertNull(server.takeRequest().getHeader("Authorization"))
        assertEquals(1, server.requestCount - before)
    }

    @Test fun `asking to be remembered where no one is still signs in, for this run only, and a sign-in can be let go of unasked`() = runBlocking {
        server.enqueue(ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}"""))
        val session = session()
        session.signIn("manu", "secret", remember = true)
        assertTrue(server.takeRequest().body.readUtf8().contains(""""remember":true"""))
        assertEquals(listOf(true, false), listOf(session.signedIn, session.isRemembered))
        assertNull(store.load(origin))
        // Letting go asks nothing of Serve, which may be silent, and does not count as Serve ending the session.
        session.forget()
        assertEquals(listOf(false, 0, 1), listOf(session.signedIn, signedOut, server.requestCount))
    }
    @Test fun `an empty not-found of no kind is no answer, and one that says so in words is an answer`() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertThrows(ServeUnavailable::class.java) { runBlocking { session().signIn("manu", "secret", false) } }
        server.enqueue(MockResponse().setResponseCode(404).setHeader("Content-Type", "application/json").setBody("""{"error":"Not found"}"""))
        assertEquals(404, runBlocking { session().call("/api/ticket/T-9") }.status)
    }
    @Test fun `a proxy's own word that the server says nothing is no answer, and what Serve says with the same status is an answer`() {
        // One behind a proxy that says so for it, with a page of its own; from 520 on they are Cloudflare's.
        for (status in listOf(502, 503, 504, 520, 521, 522, 523, 524)) {
            server.enqueue(MockResponse().setResponseCode(status).setHeader("Content-Type", "text/html").setBody("<!doctype html><title>error</title>"))
            val none = assertThrows(ServeUnavailable::class.java) { runBlocking { session().signIn("manu", "secret", false) } }
            assertEquals("$status", "Serve at ${session().origin} gave no answer.", none.message)
            server.enqueue(MockResponse().setResponseCode(status))
            assertThrows(ServeUnavailable::class.java) { runBlocking { session().call("/api/state") } }
        }
        // An answer that names no reason in words is no more Serve's than a page is.
        for (said in listOf("""{"error":null}""", """{"error":"  "}""", """{"error":{"code":503}}""", """{"error":503}""", """{"message":"Busy"}""", """["error"]""")) {
            server.enqueue(MockResponse().setResponseCode(503).setBody(said))
            assertThrows(said, ServeUnavailable::class.java) { runBlocking { session().call("/api/state") } }
        }
        // Serve's own refusal with such a status is told as it is, and so is any other failure with a page.
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"Busy"}"""))
        assertEquals(503, runBlocking { session().call("/api/state") }.status)
        server.enqueue(MockResponse().setResponseCode(500).setHeader("Content-Type", "text/html").setBody("<p>Oops</p>"))
        assertEquals(500, runBlocking { session().call("/api/state") }.status)
    }
    @Test fun `a bare name leads to the Serve it publishes, and an address with a scheme or a port is kept as typed`() = runBlocking {
        val asked = mutableListOf<String>()
        suspend fun find(typed: String, says: String?) = ServeAddress.find(typed) { origin -> asked += origin; says }
        val there = "https://headcount.example.com:4780"
        // The web client at the name says where its Serve is.
        assertEquals(ServeAddress.Found(there, published = true, elsewhere = true), find("headcount.example.com", there))
        assertEquals(ServeAddress.Found(there, published = true, elsewhere = true), find(" headcount.example.com/ ", "$there/"))
        // Where it says nothing, the name itself is the Serve, and still one that may not turn out to be this device.
        val itself = ServeAddress.Found("https://headcount.example.com", published = false, elsewhere = true)
        assertEquals(itself, find("headcount.example.com", null))
        assertEquals(List(3) { "https://headcount.example.com" }, asked)
        // What is published is not believed where it is written as this device, leads into the clear, or is no address.
        for (bad in listOf("http://localhost:4780", "https://localhost:4780", "https://LOCALHOST.:4780", "https://app.localhost:4780", "https://127.0.0.1:4780", "https://127.9.9.9:4780",
            "https://[::1]:4780", "https://0.0.0.0:4780", "http://elsewhere.example:4780", "not an address", ""))
            assertEquals(bad, itself, find("headcount.example.com", bad))
        // An address typed with a scheme or a port says where to go: it is kept, the usual port included, and nothing is asked.
        asked.clear()
        for ((typed, kept) in listOf("https://headcount.example.com" to "https://headcount.example.com", "https://headcount.example.com:443" to "https://headcount.example.com",
            "headcount.example.com:443" to "https://headcount.example.com", "headcount.example.com:4780" to there, "https://headcount.example.com:4780/" to there,
            "localhost:4780" to "http://localhost:4780", "localhost" to "http://localhost", "127.0.0.1" to "http://127.0.0.1"))
            assertEquals(typed, ServeAddress.Found(kept, published = false, elsewhere = false), find(typed, "https://other.example:1"))
        assertTrue(asked.isEmpty())
        // A name that fails to answer is still the Serve; a mistyped address is still refused.
        assertEquals(itself, ServeAddress.find("headcount.example.com") { throw java.io.IOException("no answer") })
        assertThrows(ServeAddress.Invalid::class.java) { runBlocking { find("http://headcount.example.com", null) } }
        Unit
    }

    /** Resolves every name to one address, as a name on the network can be made to. */
    private fun always(address: java.net.InetAddress) = object : okhttp3.Dns { override fun lookup(hostname: String) = listOf(address) }

    @Test fun `a published address that resolves to this device is refused when it is connected to, and no sign-in is sent`() {
        // The fixture stands for something listening on this device's loopback; the published name is made to resolve to it.
        val port = server.port
        val published = ServeAddress.Found("https://headcount.example.com:$port", published = true, elsewhere = true)
        // So is a bare name that published nothing and is itself taken for the Serve: found through the real rule, as the app finds it.
        val itself = runBlocking { ServeAddress.find("headcount.example.com") { null } }
        assertEquals(ServeAddress.Found("https://headcount.example.com", published = false, elsewhere = true), itself)
        val unanswered = runBlocking { ServeAddress.find("headcount.example.com") { throw java.io.IOException("no answer") } }
        val unusable = runBlocking { ServeAddress.find("headcount.example.com") { "http://localhost:$port" } }
        for (found in listOf(published, itself, unanswered, unusable)) for (here in listOf("127.0.0.1", "127.8.8.8", "::1", "0.0.0.0")) {
            // The name is made to resolve to this device, where the fixture listens; a fallback is asked for on the fixture's port so a sent request would arrive.
            val origin = if (found.published) found.origin else found.origin + ":$port"
            val http = ServeAddress.elsewhere(OkHttpClient.Builder().dns(always(java.net.InetAddress.getByName(here))).build(), found)
            val refused = assertThrows(ServeUnavailable::class.java) { runBlocking { ServeSession(origin, http, MemoryCredentialStore()).signIn("manu", "secret", true) } }
            assertTrue("$found $here", refused.cause is java.net.UnknownHostException)
        }
        assertEquals(0, server.requestCount)
        // The same address typed by the person is theirs to choose: it is reached as it is, this device included.
        val typed = runBlocking { ServeAddress.find("localhost:$port") { "https://other.example:1" } }
        assertEquals(ServeAddress.Found("http://localhost:$port", published = false, elsewhere = false), typed)
        val plain = OkHttpClient()
        assertTrue(ServeAddress.elsewhere(plain, typed) === plain)
        server.enqueue(ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}"""))
        runBlocking { ServeSession(typed.origin, ServeAddress.elsewhere(plain, typed), MemoryCredentialStore()).signIn("manu", "secret", false) }
        assertEquals(1, server.requestCount)
    }

    @Test fun `a bare name is followed over https to the Serve it publishes, and the sign-in arrives there`() = runBlocking {
        // Two https servers on an address of this machine that is not its loopback: the web client at the name, and the Serve.
        val found: java.net.InetAddress? = java.net.NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is java.net.Inet4Address && !ServeAddress.isThisDevice(it) && !it.isLinkLocalAddress }
        org.junit.Assume.assumeTrue("needs a network address other than loopback", found != null)
        val lan = found!!
        val certificate = okhttp3.tls.HeldCertificate.Builder().addSubjectAlternativeName("headcount.example.com").build()
        val trusted = okhttp3.tls.HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val served = okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val pages = MockWebServer().apply { useHttps(served.sslSocketFactory(), false); start(lan, 0) }
        val serve = MockWebServer().apply { useHttps(served.sslSocketFactory(), false); start(lan, 0) }
        try {
            // The app's own client settings, with names resolved to the fixture and its certificate trusted.
            val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).dns(always(lan)).sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager).build()
            pages.enqueue(ok("""{"address":"https://headcount.example.com:${serve.port}"}"""))
            serve.enqueue(ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}"""))
            // The name is typed with the pages' port only because a test cannot take 443; what decides is asked of find's own rule below.
            val located = ServeAddress.find("headcount.example.com") { ServeAddress.reader(http)("https://headcount.example.com:${pages.port}") }
            assertEquals(ServeAddress.Found("https://headcount.example.com:${serve.port}", published = true, elsewhere = true), located)
            val session = ServeSession(located.origin, ServeAddress.elsewhere(http, located), MemoryCredentialStore())
            session.signIn("manu", "secret", remember = false)
            assertTrue(session.signedIn)
            assertEquals("/app/server.json", pages.takeRequest().path)
            val login = serve.takeRequest()
            assertEquals("/api/auth/login", login.path)
            assertTrue(login.body.readUtf8().contains(""""login":"manu""""))
        } finally { pages.shutdown(); serve.shutdown() }
    }
    @Test fun `what a name publishes is read without a credential or a redirect, and nothing is made of an answer that is not one`() = runBlocking {
        val read = ServeAddress.reader(OkHttpClient())
        server.enqueue(ok("""{"address":"https://headcount.example.com:4780"}"""))
        assertEquals("https://headcount.example.com:4780", read(origin))
        val request = server.takeRequest()
        assertEquals("/app/server.json", request.path)
        assertNull(request.getHeader("Authorization"))
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(read(origin))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://elsewhere.example/app/server.json"))
        assertNull(read(origin))
        server.enqueue(ok("""{"address":4780}"""))
        assertNull(read(origin))
        assertEquals(4, server.requestCount)
    }
    @Test fun `a throttled sign-in says how long to wait`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30").setBody("""{"error":"Too many attempts"}"""))
        val failure = assertThrows(SignInFailed::class.java) { runBlocking { session().signIn("manu", "wrong", false) } }
        assertEquals("Too many attempts", failure.message)
        assertEquals(30L, failure.retryAfterSeconds)
    }

    @Test fun `a refused request renews once and is repeated with the new token`() = runBlocking {
        store.save(origin, kept(1))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(ok(pair(2)))
        server.enqueue(ok("""{"id":7}"""))
        val reply = session().call("/api/auth/me")

        assertEquals(200, reply.status)
        assertEquals("Bearer hc_sess_1", server.takeRequest().getHeader("Authorization"))
        val refresh = server.takeRequest()
        assertEquals("/api/auth/refresh", refresh.path)
        assertNull(refresh.getHeader("Authorization"))
        assertEquals("""{"refresh_token":"hc_ref_1"}""", refresh.body.readUtf8())
        assertEquals("Bearer hc_sess_2", server.takeRequest().getHeader("Authorization"))
        assertEquals("hc_ref_2", store.load(origin)?.refreshToken)
    }

    @Test fun `a refused renewal signs out and forgets the device`() = runBlocking {
        store.save(origin, kept(1))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        val session = session()
        assertEquals(401, session.call("/api/auth/me").status)
        assertFalse(session.signedIn)
        assertNull(store.load(origin))
        assertEquals(1, signedOut)
    }

    @Test fun `a session without a refresh credential ends at the first refusal`() = runBlocking {
        server.enqueue(ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}"""))
        server.enqueue(MockResponse().setResponseCode(401))
        val session = session()
        session.signIn("manu", "secret", false)
        assertEquals(401, session.call("/api/auth/me").status)
        assertFalse(session.signedIn)
        assertEquals(1, signedOut)
    }

    @Test fun `a token about to expire is renewed before the request`() = runBlocking {
        store.save(origin, kept(1, expires = "2030-01-01T00:00:30Z"))
        server.enqueue(ok(pair(2)))
        server.enqueue(ok("{}"))
        session(now = { java.time.Instant.parse("2030-01-01T00:00:00Z").toEpochMilli() }).call("/api/state")
        assertEquals("/api/auth/refresh", server.takeRequest().path)
        assertEquals("Bearer hc_sess_2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun `requests refused together renew only once`() = runBlocking {
        store.save(origin, kept(1))
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/refresh" -> { refreshes.incrementAndGet(); ok(pair(2)) }
                request.getHeader("Authorization") == "Bearer hc_sess_2" -> ok("{}")
                else -> MockResponse().setResponseCode(401)
            }
        }
        val session = session()
        val replies = (1..8).map { async { session.call("/api/state") } }.awaitAll()
        assertTrue(replies.all { it.status == 200 })
        assertEquals(1, refreshes.get())
    }

    @Test fun `sign-out forgets the credential even when Serve is gone`() = runBlocking {
        store.save(origin, kept(1))
        val session = session()
        server.shutdown()
        session.signOut()
        assertFalse(session.signedIn)
        assertNull(store.load(origin))
    }

    @Test fun `the client marks reads with the signed-in account`() = runBlocking {
        store.save(origin, kept(1))
        server.enqueue(ok(me))
        server.enqueue(ok("""{"companies":[{"id":"headcount","name":"Headcount development"}]}"""))
        val companies = ServeClient(session()).companies()
        assertEquals(listOf(CompanyEntry("headcount", "Headcount development")), companies)
        server.takeRequest()
        val registry = server.takeRequest()
        assertEquals("/api/company-registry", registry.path)
        assertEquals("7", registry.getHeader("X-Headcount-User"))
    }

    @Test fun `no company is an answer, and a list the server did not give is not read as none`() = runBlocking {
        store.save(origin, kept(1))
        val client = ServeClient(session())
        server.enqueue(ok(me))
        server.enqueue(ok("""{"companies":[]}"""))
        assertEquals(emptyList<CompanyEntry>(), client.companies())
        for (odd in listOf("""{}""", """{"companies":null}""", """{"companies":"none"}""", """{"companies":[{"id":"a"}]}""", """[]""", "<html>Bad gateway</html>")) {
            server.enqueue(ok(odd))
            val failed = try { client.companies(); null } catch (e: ServeUnavailable) { e }
            assertEquals(odd, "The server did not say which companies you may open.", failed?.message)
        }
        // What they sign in with is offered as their handle in a first company; a server that does not say offers nothing.
        server.enqueue(ok("""{"id":7,"username":"grace"}"""))
        assertEquals("grace", client.username())
        for (odd in listOf("""{"id":7}""", """{"id":7,"username":7}""", "not json")) { server.enqueue(ok(odd)); assertEquals(odd, "", client.username()) }
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals("", client.username())
    }
}
