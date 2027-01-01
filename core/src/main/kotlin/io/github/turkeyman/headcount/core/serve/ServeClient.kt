package io.github.turkeyman.headcount.core.serve

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.long

/**
 * A company of a server. [id] and [name] are what it is called, and may change or be taken by another; [uid] is what
 * it is known by for good, on any server. A server too old to say gives no [uid].
 */
@Serializable
data class CompanyEntry(val id: String, val name: String, val uid: String? = null)

/** Which server this is, as it says itself. [id] it keeps wherever it is reached; [name] is what its people call it, if anything. */
data class ServerSaid(val id: String, val name: String? = null)

/** Serve carried out the request and refused it, with its reason in words. [code] is its name for the reason, where it gives one. */
class ServeRefused(message: String, val status: Int, val code: String? = null) : Exception(message)

/**
 * The requests a signed-in person makes of a Serve, in the four ways the web client's transport has:
 * a read, a read offered only as a tool, a change through a route and a change through a tool.
 * Every request is marked with the account it is made for, so one made after an account switch fails closed.
 *
 * A change is sent once. When its reply is lost the outcome is unknown, and the caller must say so rather than send
 * it again: there is no write journal here yet, as there is in the web client.
 */
class ServeClient(private val session: ServeSession) {
    private var user: String? = null
    private var server: ServerSaid? = null
    val origin: String get() = session.origin

    /** Which server the signed-in person is with, or null where it is too old to say. Throws [SignInRequired] when there is no session. */
    suspend fun server(): ServerSaid? { user(); return server }

    /** The signed-in Serve account id. Throws [SignInRequired] when there is no session. */
    suspend fun user(): String {
        user?.let { return it }
        val reply = session.call("/api/auth/me")
        if (reply.status == 401) throw SignInRequired()
        if (!reply.ok) throw ServeUnavailable("Could not load the signed-in account.")
        val me = json.parseToJsonElement(reply.body) as? JsonObject
        val id = me?.get("id") as? JsonPrimitive ?: throw ServeUnavailable("Serve returned an invalid account.")
        fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        val said = (me?.get("server") as? JsonObject)?.let { told -> told.word("id")?.let { ServerSaid(it, told.word("name")) } }
        // The account is read before anything else is asked: a server that is not the one signed in to is told nothing more.
        if (said?.id != session.serverId) { session.notThisServer(); throw SignInRequired() }
        // Nor is anything asked for another person than the sign-in was made for.
        val named = id.long.toString()
        if (!session.isFor(named)) throw SignInRequired()
        server = said
        return named.also { user = it }
    }

    /**
     * The companies this person may open. None is an answer: they have no company here. Where the server did not give
     * the list, [ServeUnavailable] is thrown: that is not read as none.
     */
    suspend fun companies(): List<CompanyEntry> {
        val said = send("/api/company-registry", null)
        return try { json.decodeFromJsonElement<List<CompanyEntry>>((json.parseToJsonElement(said) as JsonObject).getValue("companies") as JsonArray) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { throw ServeUnavailable("The server did not say which companies you may open.") }
    }

    /** What this person signs in with, or "" where the server does not say. */
    suspend fun username(): String = try {
        session.call("/api/auth/me").takeIf { it.ok }?.let { ((json.parseToJsonElement(it.body) as? JsonObject)?.get("username") as? JsonPrimitive)?.takeIf { name -> name.isString }?.content }.orEmpty()
    } catch (e: CancellationException) { throw e } catch (_: Exception) { "" }

    /**
     * Asks Serve itself, for what belongs to the person or to the server and not to one company: a GET of [path]
     * such as "/api/auth/sessions", or with [body] a POST. What Serve refuses is thrown with its own words.
     */
    suspend fun ask(path: String, body: JsonObject? = null): JsonElement = send(path, body?.toString()).let { if (it.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(it) }

    /** The API prefix of one company; null is a Serve with a single unregistered company. */
    fun base(company: String?) = if (company == null) "/api/" else "/api/company/$company/"

    /** A GET of [path] under a company, such as "state" or "ticket/T-1". */
    suspend fun read(company: String?, path: String): JsonElement = json.parseToJsonElement(send(base(company) + path, null))

    /** A GET of a file under a company, such as "attachment/A-1". */
    suspend fun file(company: String?, path: String): ByteArray = reply(base(company) + path, null).bytes

    /** A change made through a plain route under a company, such as "accounts/refresh". Sent once; see the class note. */
    suspend fun post(company: String?, path: String, body: JsonObject = JsonObject(emptyMap())): JsonElement = send(base(company) + path, body.toString()).let { if (it.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(it) }

    /** A read offered only as a tool, such as "decision_list". Gives the tool's result. */
    suspend fun query(company: String?, tool: String, args: JsonObject = JsonObject(emptyMap())): JsonElement = run(company, tool, args)

    /** A change made through a tool, such as "conv_post". Gives the tool's result. Sent once; see the class note. */
    suspend fun run(company: String?, tool: String, args: JsonObject): JsonElement {
        val reply = json.parseToJsonElement(send(base(company) + "tool/" + tool, args.toString())) as? JsonObject
        if ((reply?.get("ok") as? JsonPrimitive)?.content != "true") throw ServeRefused((reply?.get("error") as? JsonPrimitive)?.content ?: "Serve refused $tool.", 200, (reply?.get("code") as? JsonPrimitive)?.takeIf { it.isString }?.content)
        return reply?.get("result") ?: JsonObject(emptyMap())
    }

    private suspend fun send(path: String, body: String?): String = reply(path, body).body

    private suspend fun reply(path: String, body: String?): ServeReply {
        val reply = session.call(path, if (body == null) "GET" else "POST", body, mapOf("X-Headcount-User" to user()))
        if (reply.status == 401) throw SignInRequired()
        if (!reply.ok) {
            val said = try { json.parseToJsonElement(reply.body) as? JsonObject } catch (_: Exception) { null }
            throw ServeRefused((said?.get("error") as? JsonPrimitive)?.content ?: "HTTP ${reply.status}", reply.status, (said?.get("code") as? JsonPrimitive)?.takeIf { it.isString }?.content)
        }
        return reply
    }
}
