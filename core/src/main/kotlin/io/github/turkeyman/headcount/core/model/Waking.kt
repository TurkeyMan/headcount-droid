package io.github.turkeyman.headcount.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What stands for the model where a change that waits leaves it to the account it goes to. */
const val DEFAULT_MODEL = "Default model"

/**
 * What Serve tells of a change of model that waits for an agent's next turn: what it will really run on, each null
 * where it is left to a default.
 */
data class WakesOn(val name: String?, val runtime: String?, val account: String?, val effort: String?)

/** Reads what Serve tells with an agent's model as `pending`: { name, runtime, account, effort }. Null where nothing waits. */
fun wakesOn(given: JsonElement?): WakesOn? {
    val told = given as? JsonObject ?: return null
    fun word(key: String): String? = (told[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
    return WakesOn(word("name"), word("runtime"), word("account"), word("effort"))
}

/** What an agent has until its next turn, where it is shown with the model it will wake on. */
data class Until(val model: String?, val account: String?, val effort: String?) {
    /** That what is shown comes with the next turn, and what it runs on until then. */
    val says: String get() = "From its next turn. Until then: " + listOfNotNull(model ?: "its default model", effort).joinToString(" · ") + (account?.let { " on $it" } ?: "")
}

/** What an agent in a turn changes to once the turn has ended. */
data class Changing(val model: String?, val account: String?) {
    val says: String get() = "Changes to ${model ?: "its default model"}${account?.let { " on $it" } ?: ""} at its next turn"
}
