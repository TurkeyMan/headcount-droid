package io.github.turkeyman.headcount.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * That a provider moved an agent to another model by itself. [by] and [reason] are the server's words for who did it
 * and why, [text] says it in the server's own words, and [detail] is what the provider said of it, if anything. The
 * server does not always know which model it was moved [from]. [turn] marks an answer by another model for one turn,
 * which changes nothing after it.
 */
data class Moved(val from: String?, val to: String, val by: String? = null, val reason: String? = null, val text: String = "", val detail: String? = null, val turn: Boolean = false) {
    /**
     * It in one line. A reason not known here is said in the server's own words, if it gave any. Where the model it
     * was moved from is not known, only the one it is on now is named.
     */
    val says: String get() {
        val who = when (by) { "claude" -> "Claude"; "codex" -> "Codex"; else -> "The provider" }
        val was = from ?: "the model chosen"
        val why = when (reason) {
            "safeguards" -> "$who's safeguards flagged a request"
            "overload" -> "$was was overloaded"
            "error" -> "$who had an error on its side"
            "not_found" -> "$was is not offered any more"
            "no_access" -> "the account may not use $was"
            "credits" -> "$was needs usage credits"
            else -> null
        }
        if (why == null && text.isNotEmpty()) return text
        val moved = if (turn) "Answered by $to" + (if (from == null) "" else " in place of $from") + " for one turn"
            else "Moved" + (if (from == null) "" else " from $from") + " to $to"
        return if (why == null) moved else "$moved: $why"
    }
}

/**
 * What Serve tells of such a move, on an agent and in the record of its session: { from, to, by, reason, text, detail,
 * lasts }. Null where it is not one: no model it was moved to, a model it was moved from that is not text, or the
 * same model on both sides.
 */
fun movedOf(given: JsonElement?): Moved? {
    val told = given as? JsonObject ?: return null
    fun words(key: String): String? = (told[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
    val to = words("to") ?: return null
    val from = told["from"]
    if (from != null && from !is JsonNull && (from as? JsonPrimitive)?.isString != true) return null
    if (words("from") == to) return null
    return Moved(words("from"), to, words("by"), words("reason"), words("text").orEmpty(), words("detail"), words("lasts") == "turn")
}
