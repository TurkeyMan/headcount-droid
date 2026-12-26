// Adding an agent that has a job of its own: what to call it, what it does, and which sign-in it runs on.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.HireNotKnown
import io.github.turkeyman.headcount.core.Hires
import io.github.turkeyman.headcount.core.Job
import io.github.turkeyman.headcount.core.SignIn
import io.github.turkeyman.headcount.core.SignIns
import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.model.modelStrength
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/** The handle a name suggests: lower-case ASCII letters, digits, "-" and "_", at most 40 of them. Empty where the name has none. */
fun handleFromName(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKD).replace(Regex("[\\u0300-\\u036f]"), "").lowercase()
    .replace(Regex("[^a-z0-9_-]+"), "-").replace(Regex("^[-_]+"), "").take(40).replace(Regex("[-_]+$"), "")

/**
 * Adds an agent with a job of its own to [company], for the person [me]. The job becomes a role that answers to the
 * person's own and is told what it runs on, so whoever joins it later runs on the same. A job there is already is
 * joined as it is.
 */
class Hiring(private val client: ServeClient, private val company: String?, private val me: String) : Hires {
    // The roles and the person's own, as last read here: what the company shows all the time does not tell a role
    // from another made in its place.
    private var roles: List<JsonObject> = emptyList()
    private var mine: List<String> = emptyList()

    private fun JsonObject.said(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
    private fun JsonObject.given(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
    private fun JsonObject.each(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun unread(what: String) = ServeUnavailable("$what could not be read.")

    /**
     * A list the company gives, whole: one that cannot be made out is not passed off as a shorter one. The server gives
     * some lists bare and some under [key], and either is taken.
     */
    private suspend fun listed(path: String, key: String, what: String): List<JsonObject> =
        client.read(company, path).let { told -> told as? JsonArray ?: (told as? JsonObject)?.get(key) as? JsonArray ?: throw unread(what) }.map { it as? JsonObject ?: throw unread(what) }

    private suspend fun readRoles() {
        val all = listed("positions", "positions", "The roles")
        if (all.any { it.said("slug").isBlank() || it.said("id").toLongOrNull() == null }) throw unread("The roles")
        val own = (client.read(company, "staff/$me") as? JsonObject)?.get("positions") as? JsonArray ?: throw unread("Your own roles")
        val held = own.map { (it as? JsonObject)?.said("slug")?.ifBlank { null } ?: throw unread("Your own roles") }
        // A list of roles without one the person holds is not the whole list.
        if (held.any { slug -> all.none { it.said("slug") == slug } }) throw unread("The roles")
        roles = all
        mine = held
    }

    private fun signIn(one: JsonObject): SignIn {
        val usage = one["usage"] as? JsonObject
        val given = usage?.each("models").orEmpty()
        val models = given.filter { !it.given("alias_of") }
        // A model that was chosen for it, or is its maker's own choice, counts only while it is among those it offers.
        val model = listOf(one.said("default_model"), usage?.said("default_model").orEmpty()).firstOrNull { id -> id.isNotEmpty() && given.any { it.said("id") == id } }
            ?: models.firstOrNull { it.said("default") == "true" }?.said("id")
            ?: models.sortedWith(compareByDescending<JsonObject> { modelStrength(it.said("id")) }.thenByDescending { it.said("id") }).firstOrNull()?.said("id")
        val ready = if (usage == null) null else usage.said("ok") == "true" && !model.isNullOrEmpty()
        val used = usage?.each("windows").orEmpty().mapNotNull { it.said("used_pct").toDoubleOrNull() }.maxOrNull()
        val name = one.said("name")
        val maker = one.said("provider")
        return SignIn(one.said("id").toLongOrNull(), name, maker, if (name == maker) MAKERS[maker] ?: name else name, ready, model = model?.takeIf { ready == true },
            says = when (ready) {
                null -> "Not read yet"
                false -> usage?.said("error")?.ifEmpty { null } ?: "It offers no models"
                true -> listOfNotNull(given.firstOrNull { it.said("id") == model }?.said("name")?.ifEmpty { null } ?: model, used?.let { "${it.roundToInt()}% used" }).joinToString(" · ")
            }, command = one.said("sign_in").ifEmpty { null })
    }

    override suspend fun read(): SignIns {
        val all = listed("accounts", "accounts", "The accounts")
        if (all.any { it.said("name").isBlank() }) throw unread("The accounts")
        readRoles()
        val usable = all.filter { it.said("runnable") != "false" && it.said("disabled").let { off -> off != "true" && off != "1" } && !it.given("parent_account") }
        return SignIns(usable.map(::signIn), MAKERS.filter { (maker) -> all.none { it.said("provider") == maker } }
            .map { (maker, title) -> SignIn(null, null, maker, title, null, "Uses the sign-in of the computer the server runs on", null, null) })
    }

    override suspend fun check(one: SignIn): SignIns {
        val name = one.name ?: ((client.run(company, "account_define", buildJsonObject { put("name", one.maker); put("provider", one.maker); put("kind", "default") }) as? JsonObject)?.said("name")?.ifEmpty { null } ?: one.maker)
        val failed = try { client.post(company, "accounts/refresh", buildJsonObject { put("name", name) }); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e }
        val read = read()
        // Why there is no reading is kept with the account; only what is not is said here.
        if (failed != null && read.accounts.firstOrNull { it.name == name }?.ready != false) throw failed
        return read
    }

    // Serve tells roles apart by the name made from the title, so "Release-Scribe" is the job "Release Scribe".
    private fun jobNamed(job: String): JsonObject? = roles.firstOrNull { it.said("title").equals(job, ignoreCase = true) } ?: handleFromName(job).let { slug -> roles.firstOrNull { it.said("slug") == slug } }
    private fun jobOf(role: JsonObject) = Job(role.said("id").toLong(), role.said("slug"), role.said("title").ifEmpty { role.said("slug") })

    override fun jobs(): List<String> = roles.filter { it.said("slug") !in mine }.map { jobOf(it).title }

    override fun joins(job: String): Job? = jobNamed(job.trim())?.takeIf { it.said("slug") !in mine }?.let(::jobOf)

    override suspend fun add(name: String, job: String, joins: Job?, account: SignIn?): String {
        val called = name.trim()
        val does = job.trim()
        val handle = handleFromName(called)
        val slug = handleFromName(does)
        if (handle.isEmpty()) throw IllegalArgumentException("The name needs a letter or a digit to make a handle from.")
        if (slug.isEmpty()) throw IllegalArgumentException("The job needs a letter or a digit in it.")
        // Both are looked at before anything is made, as a job made for an agent that is then refused would be left over.
        readRoles()
        val taken = there(handle) ?: throw ServeUnavailable("Whether @$handle is taken could not be read.")
        val role = jobNamed(does)
        if (role != null && role.said("slug") in mine) throw IllegalStateException("${jobOf(role).title} is your own job. Give the agent another.")
        if (role?.let(::jobOf)?.id != joins?.id) throw IllegalStateException(
            if (role != null) "The job ${jobOf(role).title} has been made in the meantime. Add $called again to join it." else "The job $does is no longer there. Choose what $called runs on to make it.")
        if (taken) throw IllegalStateException("@$handle is taken. Choose another name.")
        if (role == null) {
            val on = account?.takeIf { it.ready == true && it.id != null && it.model != null } ?: throw IllegalStateException("Choose what $called runs on.")
            try {
                client.run(company, "position_define", buildJsonObject {
                    put("slug", slug); put("title", does); put("kind", "standing")
                    mine.firstOrNull()?.let { put("reports_to", it) }
                    put("worker_model_pairs", buildJsonArray { add(buildJsonObject { put("account_id", on.id); put("model", on.model) }) })
                    // One made between that look and this is not given other models: the company is told that there
                    // is to be none of this name yet. A server that does not look at this makes the job as before.
                    put("expected_model_choices_version", "")
                })
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (e is ServeRefused && e.code == "VERSION_CHANGED") {
                    try { readRoles() } catch (c: CancellationException) { throw c } catch (_: Exception) {}
                    throw IllegalStateException("The job $does has been made in the meantime. Add $called again to join it.")
                }
                if (Unsent.refused(e)) throw e
                // The company does not say which role it made, so one that is there now is not taken for this one's.
                val now = try { readRoles(); jobNamed(does) != null } catch (c: CancellationException) { throw c } catch (_: Exception) { null }
                throw when (now) {
                    true -> IllegalStateException("The answer was lost. There is a job $does now: add $called again to join it.")
                    false -> IllegalStateException("The answer was lost, and the job $does was not made. Nothing was added.")
                    null -> HireNotKnown("The answer was lost, so it is not known whether the job $does was made. Look at the roles before adding $called again.")
                }
            }
        }
        try {
            client.run(company, "staff_hire", buildJsonObject { put("handle", handle); put("name", called); put("kind", "agent"); put("position", role?.said("slug") ?: slug) })
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // The new job stays: the company does not say which role it made, so another's could be deleted in its place.
            val left = if (role == null) " The job $does had been made for $called by then." else ""
            if (Unsent.refused(e)) {
                try { readRoles() } catch (c: CancellationException) { throw c } catch (_: Exception) {}
                throw if (role != null) e else IllegalStateException((e.message ?: "The company refused it.") + left)
            }
            when (try { there(handle) } catch (c: CancellationException) { throw c } catch (_: Exception) { null }) {
                true -> {}
                false -> throw IllegalStateException("The answer was lost, and $called was not added.$left")
                null -> throw HireNotKnown("The answer was lost, so it is not known whether $called was added. Look at the team before adding again.$left")
            }
        }
        return handle
    }

    /**
     * Whether the company has someone called [handle]: null where it fails to say. Only its saying that there is none
     * makes it none, and only its giving that very person makes it one: any other answer says nothing of them.
     */
    private suspend fun there(handle: String): Boolean? = try {
        val given = ((client.read(company, "staff/$handle") as? JsonObject)?.get("handle") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (given?.removePrefix("@") == handle) true else null
    } catch (e: ServeRefused) { if (e.status == 404) false else if (e.status >= 500) null else throw e } catch (_: SerializationException) { null }

    private companion object {
        /** Whose models agents can run on, and what each is called. */
        val MAKERS = linkedMapOf("claude" to "Claude", "codex" to "Codex", "gemini" to "Gemini")
    }
}
