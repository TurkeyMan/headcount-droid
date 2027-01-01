// The signed-in session with one Serve: connecting, signing in, staying signed in and signing out.
//
// A native client signs in in token mode: Serve returns a session token that is sent as a bearer credential and is
// never put in a URL. Without "remember me" the token is held in memory only and ends with the process. With it,
// the token and its refresh credential go to the CredentialStore, which the app backs with the device's keystore.
// Either way they are forgotten on sign-out and whenever Serve refuses them.
//
// A server says which server it is when it issues credentials, or is too old to. A sign-in is given up when what
// answers for it says otherwise than the server signed in to did: an address alone does not say that the server at
// it is still the same one.
package io.github.turkeyman.headcount.core.serve

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Nobody is signed in, or Serve has ended the session. */
class SignInRequired : Exception("Sign in required.")

/** Serve refused a sign-in. [retryAfterSeconds] is set when sign-in is throttled. */
class SignInFailed(message: String, val status: Int, val retryAfterSeconds: Long? = null) : Exception(message)

/** Serve could not be reached, or answered with something other than what was asked for. */
open class ServeUnavailable(message: String, cause: Throwable? = null) : Exception(message, cause)

@Serializable
data class Credentials(
    val token: String,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String? = null,
    /** Which server issued them, as it says itself: an ID it keeps wherever it is reached. Null from a server too old to say. */
    @SerialName("server_id") val serverId: String? = null,
    /** The person they were issued for, by the ID the server gave for them when it was first asked who is signed in. This app notes it; no server says it here. */
    @SerialName("held_for") val heldFor: String? = null,
)


/** Where a remembered sign-in is kept between runs, one entry per Serve origin. It must be storage only this app can read. */
interface CredentialStore {
    fun load(origin: String): Credentials?
    fun save(origin: String, credentials: Credentials)
    fun clear(origin: String)
}

/** Keeps nothing past the process; for tests and for a device with no safe storage. */
class MemoryCredentialStore : CredentialStore {
    private val held = mutableMapOf<String, Credentials>()
    override fun load(origin: String) = held[origin]
    override fun save(origin: String, credentials: Credentials) { held[origin] = credentials }
    override fun clear(origin: String) { held.remove(origin) }
}

/**
 * Keeps in [kept] only a sign-in with a server that said which server it is, and takes up only such a one. For a
 * server beside the first: what is sent to its address the next time the app runs can then be held to that server,
 * and is given up when another answers. A sign-in with one too old to say lasts for this run.
 */
class NamedOnly(private val kept: CredentialStore) : CredentialStore {
    override fun load(origin: String) = kept.load(origin)?.takeIf { it.serverId != null }
    override fun save(origin: String, credentials: Credentials) { if (credentials.serverId != null) kept.save(origin, credentials) else kept.clear(origin) }
    override fun clear(origin: String) = kept.clear(origin)
}

class ServeReply(val status: Int, val bytes: ByteArray, private val headers: Map<String, String>) {
    val body: String by lazy { bytes.decodeToString() }
    val ok get() = status in 200..299
    fun header(name: String) = headers[name.lowercase()]
}

/** Refresh this long before the session token expires, so a request in flight does not meet the expiry. */
private const val REFRESH_MARGIN_MS = 60_000L
private val JSON_TYPE = "application/json".toMediaType()
internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

/**
 * [origin]: the Serve address from [ServeAddress.parse]. [onSignedOut] runs once each time Serve ends the session or
 * the person signs out.
 */
class ServeSession(
    val origin: String,
    private val http: OkHttpClient,
    private val remembered: CredentialStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val onSignedOut: () -> Unit = {},
) {
    private val found: Credentials? = remembered.load(origin)

    /**
     * A sign-in was kept here that does not say whom it was for, as one kept by an earlier version of the app. Whom the
     * server names for it now cannot be held against anything, so it is not taken up and nothing is sent with it: the
     * person signs in once more.
     */
    val unheld: Boolean = found != null && found.heldFor == null

    @Volatile private var credentials: Credentials? = found?.takeIf { it.heldFor != null }

    init { if (unheld) remembered.clear(origin) }

    /** The session ended because another server answered than the one signed in to. */
    @Volatile var strayed = false; private set

    /** Which server the sign-in is with, as it said when it issued it; null with no sign-in, or one from a server too old to say. */
    val serverId: String? get() = credentials?.serverId
    // One renewal at a time: Serve revokes the device when a spent refresh credential is used again.
    private val refreshing = Mutex()

    val signedIn: Boolean get() = credentials != null

    /** Whether the sign-in held will outlast the app: a Serve that remembers no one signs in all the same, for this run only. */
    val isRemembered: Boolean get() = credentials?.refreshToken != null

    /**
     * What answers at this address says it is another server than the one signed in to. The sign-in is given up at
     * once: nothing more is sent with it.
     */
    fun notThisServer() { strayed = true; drop() }

    /**
     * Lets go of the credentials without asking Serve, for signing in afresh. A Serve open to the internet stays
     * silent to a credential it no longer knows, so there may be no refusal to act on.
     */
    fun forget() { credentials = null; remembered.clear(origin) }

    /** Signs in. Throws [SignInFailed] with Serve's reason. */
    suspend fun signIn(login: String, password: String, remember: Boolean) {
        val body = buildJsonObject { put("login", login); put("password", password); put("remember", remember); put("mode", "token") }
        val reply = anonymous("/api/auth/login", body.toString())
        if (!reply.ok) throw SignInFailed(errorText(reply), reply.status, reply.header("retry-after")?.toLongOrNull().takeIf { reply.status == 429 })
        val issued = try { json.decodeFromString<Credentials>(reply.body) } catch (e: Exception) { throw ServeUnavailable("Serve did not return a session.", e) }
        refreshing.withLock { keep(issued.copy(heldFor = null)) }
    }

    /**
     * Holds the sign-in to [user], whom the server names as signed in. The first one named is the person it was made
     * for, and stays so when it is renewed and kept. Where the server names another later, the sign-in is given up
     * and this gives false: what one person had open is not for whoever the server names now.
     */
    suspend fun isFor(user: String): Boolean = refreshing.withLock {
        val held = credentials ?: return@withLock false
        if (held.heldFor == null) keep(held.copy(heldFor = user)) else if (held.heldFor != user) { drop(); return@withLock false }
        true
    }

    /** Ends the session on Serve and forgets the credential. It is forgotten even when Serve cannot be reached. */
    suspend fun signOut() {
        try { call("/api/auth/logout", "POST", "{}") } catch (_: IOException) {} catch (_: ServeUnavailable) {}
        drop()
    }

    /**
     * A request to the Serve API; [path] starts with "/api/". It carries the credential, renews it when it is about to
     * expire, and after a refused request renews once and repeats the request. A refused request was not carried out,
     * so repeating it is safe. A reply of 401 that comes back from here means the session has ended.
     */
    suspend fun call(path: String, method: String = "GET", body: String? = null, headers: Map<String, String> = emptyMap()): ServeReply {
        // Renewing early is a convenience: when it fails for a passing reason the request still goes with the held token.
        if (expiresSoon()) try { refresh(credentials) } catch (_: Exception) {}
        val first = credentials
        // With no credential the request still goes, bare, so the caller gets Serve's own refusal.
        val reply = send(path, method, body, headers, first)
        if (first == null || reply.status != 401) return reply
        val current = credentials ?: return reply
        if (current.token != first.token) return send(path, method, body, headers, current)   // renewed by another request meanwhile
        if (current.refreshToken == null) { drop(); return reply }
        try { refresh(first) } catch (_: SignInRequired) { return reply }
        return credentials?.let { send(path, method, body, headers, it) } ?: reply
    }

    /** Trades the refresh credential for a new pair, unless [spent] has already been replaced by another caller. */
    private suspend fun refresh(spent: Credentials?) = refreshing.withLock {
        val held = credentials ?: throw SignInRequired()
        if (spent != null && held.token != spent.token) return@withLock
        val refreshToken = held.refreshToken ?: throw SignInRequired()
        val reply = anonymous("/api/auth/refresh", buildJsonObject { put("refresh_token", refreshToken) }.toString())
        if (reply.status == 401 || reply.status == 403) { drop(); throw SignInRequired() }
        if (!reply.ok) throw ServeUnavailable("Could not renew the session: " + errorText(reply))
        val next = json.decodeFromString<Credentials>(reply.body)
        // Another server answered the renewal, or one that no longer says which it is. What it issued is not used.
        // Nor is what one issues that says which it is where the sign-in was with one that did not: a server ends
        // every sign-in when it first takes an ID, so the one signed in to would have refused.
        if (next.serverId != held.serverId) { strayed = true; drop(); throw SignInRequired() }
        keep(next.copy(heldFor = held.heldFor))
    }

    private fun expiresSoon(): Boolean {
        val held = credentials ?: return false
        if (held.refreshToken == null) return false
        val at = try { Instant.parse(held.expiresAt).toEpochMilli() } catch (_: Exception) { return false }
        return at - now() < REFRESH_MARGIN_MS
    }

    private fun keep(next: Credentials) {
        credentials = next
        strayed = false
        // Only a remembered sign-in carries a refresh credential, and only that is written down, once the server has named whom it is for.
        if (next.refreshToken != null && next.heldFor != null) remembered.save(origin, next) else remembered.clear(origin)
    }

    private fun drop() {
        if (credentials == null) return
        credentials = null
        remembered.clear(origin)
        onSignedOut()
    }

    /** A request that carries no credential of any kind: sign-in and refresh. */
    private suspend fun anonymous(path: String, body: String?) = send(path, if (body == null) "GET" else "POST", body, emptyMap(), null)

    private suspend fun send(path: String, method: String, body: String?, headers: Map<String, String>, held: Credentials?): ServeReply {
        val request = Request.Builder().url(origin + path).method(method, if (method == "POST") Once((body ?: "").toRequestBody(JSON_TYPE)) else body?.toRequestBody(JSON_TYPE))
        for ((name, value) in headers) request.header(name, value)
        if (held != null) request.header("Authorization", "Bearer " + held.token)
        val reply = try { http.newCall(request.build()).await() } catch (e: IOException) { throw ServeUnavailable("Could not reach Serve at $origin.", e) }
        // A Serve open to the internet is silent to whoever it does not know. Reached without the proxy that closes
        // the connection for it, that silence is an empty "not found" of no kind, which is no answer either. A real
        // "not found" from Serve says so in words.
        if (reply.status == 404 && reply.bytes.isEmpty() && reply.header("content-type") == null) throw ServeUnavailable("Serve at $origin gave no answer.")
        // Behind a proxy the same silence comes as the proxy's own word that the server says nothing, with a page of
        // the proxy's; from 520 on they are Cloudflare's. What Serve itself answers with such a status says why in its own way.
        if (reply.status in PROXY_SILENCE && !saysWhy(reply)) throw ServeUnavailable("Serve at $origin gave no answer.")
        return reply
    }

    /** Whether a refusal is in Serve's own words: an object that names an error. */
    private fun saysWhy(reply: ServeReply): Boolean = try { ((json.parseToJsonElement(reply.body) as? JsonObject)?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.content.isNullOrBlank().not() } catch (_: Exception) { false }

    private fun errorText(reply: ServeReply): String =
        try { (json.parseToJsonElement(reply.body) as JsonObject)["error"]!!.jsonPrimitive.content } catch (_: Exception) { "HTTP ${reply.status}" }
}

/** The statuses by which a proxy says that the server behind it gave no answer. */
private val PROXY_SILENCE = setOf(502, 503, 504, 520, 521, 522, 523, 524)

/**
 * What is posted, written once. Left to itself the client sends a request again when the connection fails under it,
 * or when the answer asks for another try, and either would make a change twice that Serve had already taken. A body
 * that can be written only once is never sent again.
 */
private class Once(private val body: okhttp3.RequestBody) : okhttp3.RequestBody() {
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun writeTo(sink: okio.BufferedSink) = body.writeTo(sink)
    override fun isOneShot() = true
}

internal suspend fun Call.await(): ServeReply = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (!continuation.isCancelled) continuation.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) {
            try {
                val reply = response.use { ServeReply(it.code, it.body?.bytes() ?: ByteArray(0), it.headers.toMultimap().entries.associate { (k, v) -> k.lowercase() to v.last() }) }
                continuation.resume(reply)
            } catch (e: IOException) { continuation.resumeWithException(e) }
        }
    })
}
