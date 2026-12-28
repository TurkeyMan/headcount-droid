package io.github.turkeyman.headcount.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * That a provider's safeguards stopped an agent's session, which then waits for a person. [kind] is the server's word
 * for what was flagged, [message] is what the provider said, in its own words and never more than plain text, and
 * [link] is where it says more, kept only where it is an https address. [at] is when, as the server wrote it, and
 * [since] the same as time gone by. [doing] is what the agent was working on and [session] the session that stopped.
 */
data class ProviderStop(val provider: String? = null, val kind: String? = null, val message: String? = null, val link: String? = null, val at: String? = null,
    val doing: String? = null, val session: String? = null, val since: String? = null) {
    /** Who stopped it, in a few words. A provider that is not named is not made up. */
    val says: String get() = "Stopped by " + (provider ?: "its provider")
}

/**
 * What Serve tells of such a stop, on an agent and among what waits on the reader: { provider, kind, message, link,
 * at, doing, session }. Each is taken only as text that says something; what is missing or of another kind is left out.
 */
fun stopOf(given: JsonElement?): ProviderStop {
    val told = given as? JsonObject ?: return ProviderStop()
    fun word(from: JsonObject, key: String): String? = (from[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
    val doing = told["doing"]
    return ProviderStop(word(told, "provider"), word(told, "kind"), word(told, "message"), word(told, "link")?.takeIf(::isHttps), word(told, "at"),
        word(told, "doing") ?: (doing as? JsonObject)?.let { listOfNotNull(word(it, "ticket"), word(it, "title")).joinToString(" ").takeIf { said -> said.isNotEmpty() } }, word(told, "session"))
}

private fun isHttps(address: String): Boolean = try { java.net.URI(address).let { it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrEmpty() } } catch (_: Exception) { false }
