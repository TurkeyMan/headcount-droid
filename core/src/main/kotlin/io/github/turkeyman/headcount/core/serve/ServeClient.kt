package io.github.turkeyman.headcount.core.serve

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.long

@Serializable
data class CompanyEntry(val id: String, val name: String)

@Serializable
private data class Registry(val companies: List<CompanyEntry> = emptyList())

/**
 * What a signed-in person asks of a Serve before and while working in a company. Every route is named here once;
 * an interface never writes one itself.
 *
 * This is the start of the named API the web client has in core/api.js. It grows a function at a time as screens
 * come to need them, and a Company built on it replaces the sample one.
 */
class ServeClient(private val session: ServeSession) {
    private var user: String? = null

    /** The signed-in Serve account id. Throws [SignInRequired] when there is no session. */
    suspend fun user(): String {
        user?.let { return it }
        val reply = session.call("/api/auth/me")
        if (reply.status == 401) throw SignInRequired()
        if (!reply.ok) throw ServeUnavailable("Could not load the signed-in account.")
        val id = (json.parseToJsonElement(reply.body) as JsonObject)["id"] as? kotlinx.serialization.json.JsonPrimitive ?: throw ServeUnavailable("Serve returned an invalid account.")
        return id.long.toString().also { user = it }
    }

    /** The companies this person may open. */
    suspend fun companies(): List<CompanyEntry> = json.decodeFromString<Registry>(read("/api/company-registry")).companies

    /** The shared picture of one company, as Serve sends it. [company] is null for a Serve with a single unregistered company. */
    suspend fun state(company: String?): JsonObject = json.parseToJsonElement(read(base(company) + "state")) as JsonObject

    private fun base(company: String?) = if (company == null) "/api/" else "/api/company/$company/"

    /** A GET marked with the account it is made for, so a request made after an account switch fails closed. */
    private suspend fun read(path: String): String {
        val reply = session.call(path, headers = mapOf("X-Headcount-User" to user()))
        if (reply.status == 401) throw SignInRequired()
        if (!reply.ok) throw ServeUnavailable("Serve refused $path (HTTP ${reply.status}).")
        return reply.body
    }
}
