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
    private fun pair(n: Int, expires: String = "2099-01-01T00:00:00Z") =
        """{"token":"hc_sess_$n","expires_at":"$expires","refresh_token":"hc_ref_$n","refresh_expires_at":"2099-02-01T00:00:00Z"}"""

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
        session().signIn("manu", "secret", remember = true)
        assertEquals("hc_ref_1", store.load(origin)?.refreshToken)
        assertTrue(session().signedIn)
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
    @Test fun `a throttled sign-in says how long to wait`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30").setBody("""{"error":"Too many attempts"}"""))
        val failure = assertThrows(SignInFailed::class.java) { runBlocking { session().signIn("manu", "wrong", false) } }
        assertEquals("Too many attempts", failure.message)
        assertEquals(30L, failure.retryAfterSeconds)
    }

    @Test fun `a refused request renews once and is repeated with the new token`() = runBlocking {
        store.save(origin, json.decodeFromString(pair(1)))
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
        store.save(origin, json.decodeFromString(pair(1)))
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
        store.save(origin, json.decodeFromString(pair(1, expires = "2030-01-01T00:00:30Z")))
        server.enqueue(ok(pair(2)))
        server.enqueue(ok("{}"))
        session(now = { java.time.Instant.parse("2030-01-01T00:00:00Z").toEpochMilli() }).call("/api/state")
        assertEquals("/api/auth/refresh", server.takeRequest().path)
        assertEquals("Bearer hc_sess_2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun `requests refused together renew only once`() = runBlocking {
        store.save(origin, json.decodeFromString(pair(1)))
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
        store.save(origin, json.decodeFromString(pair(1)))
        val session = session()
        server.shutdown()
        session.signOut()
        assertFalse(session.signedIn)
        assertNull(store.load(origin))
    }

    @Test fun `the client marks reads with the signed-in account`() = runBlocking {
        store.save(origin, json.decodeFromString(pair(1)))
        server.enqueue(ok("""{"id":7}"""))
        server.enqueue(ok("""{"companies":[{"id":"headcount","name":"Headcount development"}]}"""))
        val companies = ServeClient(session()).companies()
        assertEquals(listOf(CompanyEntry("headcount", "Headcount development")), companies)
        server.takeRequest()
        val registry = server.takeRequest()
        assertEquals("/api/company-registry", registry.path)
        assertEquals("7", registry.getHeader("X-Headcount-User"))
    }
}
