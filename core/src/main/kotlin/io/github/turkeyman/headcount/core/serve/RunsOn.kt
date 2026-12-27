// The models the holders of a role may use, each on one account, and changing that list.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.EFFORTS
import io.github.turkeyman.headcount.core.model.modelStrength
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.RowAction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

private fun JsonObject.said(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.given(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
/** The text held under [key], where it is text and not empty. */
private fun JsonObject.words(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifBlank { null }

/** How many models a role may list. */
private const val MOST = 50
private const val LISTED = "worker_model_pairs"
private const val VERSION = "model_choices_version"
private val HOW_HARD = listOf("" to "The model's default") + EFFORTS.map { it to it }

/** One model on one account that a role may use, as it is sent back: [effort] is null for the model's own. */
private data class ModelChoice(val account: Long, val model: String, val effort: String?, val on: String) {
    val key: String get() = "$account|$model"
}

/** The accounts of the company as it lists them, whole. A list that cannot be made out is not read as a shorter one. */
internal fun offeredAccounts(told: JsonElement): List<JsonObject> {
    fun unread() = ServeUnavailable("The accounts could not be read.")
    return ((told as? JsonObject)?.get("accounts") as? JsonArray ?: throw unread()).map { (it as? JsonObject)?.takeIf { one -> one.said("id").toLongOrNull() != null && one.said("name").isNotBlank() } ?: throw unread() }
}

/**
 * The models the holders of [role] may use, as the company lists the role, and the ways to change them. [accounts]
 * are the company's accounts, which say which models there are, or null where they could not be read: no model can
 * be added then. [save] is given what to change of the role.
 *
 * The company takes the list whole, so it is changed only where the company can refuse a list that is no longer
 * the one that was read: it says so by giving the role a version of its choices, which is sent back with the
 * change. A server that gives none is shown the list and nothing to change it with.
 *
 * What is written back is every entry as it was read. So where the list can be changed, an entry with anything in
 * it that cannot be sent back as it stands stops the page from being read.
 */
internal fun roleModels(role: JsonObject, accounts: List<JsonObject>?, save: suspend (JsonObject) -> Unit): List<Field> {
    val version = role.words(VERSION)
    if (version == null) return listOf(
        Field.Table("Models it may use", ((role[LISTED] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()).map {
            Row(it.said("account_id") + "|" + it.said("model"), it.said("model"), listOfNotNull("On " + it.said("account"), it.said("effort").ifEmpty { null }?.let { e -> "Effort $e" })) },
            empty = "None listed: each account offers its usual model."),
        Field.Info("Changing the models", "Not from here", "This server cannot tell a change made from an old reading, so they are changed in the desk client"))

    fun unread(): Nothing = throw ServeUnavailable("What this role runs on could not be read.")
    val held = role[LISTED].let { if (it == null || it is JsonNull) JsonArray(emptyList()) else it as? JsonArray ?: unread() }
    val pairs = held.map { one ->
        val pair = one as? JsonObject ?: unread()
        val account = (pair["account_id"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it > 0 } ?: unread()
        val effort = pair["effort"].let { if (it == null || it is JsonNull) null else pair.words("effort") ?: unread() }
        ModelChoice(account, pair.words("model") ?: unread(), effort, pair.words("account") ?: accounts?.firstOrNull { it.said("id") == account.toString() }?.said("name") ?: "account $account")
    }
    // Every model of every account in use, the strongest first: its key, its name, and what it is called.
    val offered = accounts?.filter { it.said("disabled").let { off -> off != "true" && off != "1" } }?.flatMap { account ->
        ((account["usage"] as? JsonObject)?.get("models") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { !it.given("alias_of") && it.said("id").isNotBlank() }
            .map { Triple(account.said("id") + "|" + it.said("id"), it.said("id"), "${it.said("name").ifEmpty { it.said("id") }} on ${account.said("name")}") }
    }?.sortedWith(compareByDescending<Triple<String, String, String>> { modelStrength(it.second) }.thenByDescending { it.second })
    val free = offered?.filter { one -> pairs.none { it.key == one.first } }

    /**
     * Writes the list as [next]. The company refuses it where the role's choices are no longer those that were read.
     * The effort of each is said outright, also where it is the model's own: the company keeps the effort a model
     * had where none is said, so leaving it out would not take one away.
     */
    suspend fun write(next: List<ModelChoice>) {
        try {
            save(buildJsonObject {
                put(LISTED, buildJsonArray { for (one in next) add(buildJsonObject { put("account_id", one.account); put("model", one.model); put("effort", one.effort) }) })
                put("expected_$VERSION", version)
            })
        } catch (e: ServeRefused) {
            if (e.code != "VERSION_CHANGED") throw e
            throw ServeRefused((e.message ?: "What this role runs on has changed since it was read.") + " Nothing was changed. Read the page again to see how it stands.", e.status, e.code)
        }
    }
    /** Which of the listed a row is: its place, as the same model may be listed twice. */
    fun place(id: String): Int = id.substringBefore(':').toIntOrNull()?.takeIf { it in pairs.indices } ?: throw IllegalStateException("That model is no longer listed.")

    val rows = pairs.mapIndexed { at, pair ->
        Row("$at:${pair.key}", pair.model, listOfNotNull("On ${pair.on}", pair.effort?.let { "Effort $it" }, "Not offered now".takeIf { offered != null && offered.none { it.first == pair.key } }))
    }
    val add = if (pairs.size >= MOST || free.isNullOrEmpty()) null else Field.Form("Add a model", listOf(
        Input.Choice("pair", "Model, and the account it runs on", free.map { it.first to it.third }, free.first().first), Input.Choice("effort", "Effort", HOW_HARD, "")), submit = "Add") { made ->
        val chosen = made["pair"].orEmpty().ifEmpty { free.first().first }
        if (free.none { it.first == chosen }) throw IllegalStateException("That model is not offered.")
        write(pairs + ModelChoice(chosen.substringBefore('|').toLong(), chosen.substringAfter('|'), made["effort"].orEmpty().ifEmpty { null }, ""))
        null
    }
    val effort = if (pairs.isEmpty()) null else Field.Form("Change an effort", listOf(
        Input.Choice("which", "Model", rows.mapIndexed { at, row -> row.id to "${row.title} on ${pairs[at].on}" }, rows.first().id), Input.Choice("effort", "Effort", HOW_HARD, pairs.first().effort.orEmpty())), submit = "Change", shut = true) { made ->
        val at = place(made["which"].orEmpty().ifEmpty { rows.first().id })
        val to = (made["effort"] ?: pairs.first().effort.orEmpty()).ifEmpty { null }
        write(pairs.mapIndexed { i, pair -> if (i == at) pair.copy(effort = to) else pair })
        null
    }
    return listOfNotNull(
        Field.Table("Models it may use", rows, empty = "None listed: each account offers its usual model.", add = add,
            actions = listOf(RowAction("Remove", danger = true, confirm = "Take this model from the role?") { row -> place(row.id).let { at -> write(pairs.filterIndexed { i, _ -> i != at }) } })),
        // Why no model can be added is said in place of the form.
        when {
            add != null -> null
            pairs.size >= MOST -> Field.Info("Add a model", "No more", "A role lists $MOST at the most.")
            free == null -> Field.Info("Add a model", "Not now", "The accounts could not be read.")
            offered.isNullOrEmpty() -> Field.Info("Add a model", "None to add", "No account has told its models yet. They are read under Model accounts.")
            else -> Field.Info("Add a model", "None left", "Every model the accounts offer is listed.")
        },
        effort)
}
