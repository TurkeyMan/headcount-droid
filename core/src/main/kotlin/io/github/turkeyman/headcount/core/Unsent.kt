// What was typed and not sent, kept on the device so that it is there again after the app was closed.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.serve.Notebook
import io.github.turkeyman.headcount.core.serve.ServeRefused
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The unsent text of one person in one company, by what it was typed for: a chat, a session, an answer to a decision.
 * [notes] is where it is kept; it is read once, when this is made. With none it is kept only as long as this is.
 *
 * Something may be on its way when the app goes, or its reply may be lost. Nothing tells then whether it arrived, so
 * it is given back as unsent text with a warning to check first: see [send] and [doubts].
 */
class Unsent(private val notes: Notebook? = null) {
    /** One thing on its way. [whole] is true of what is not prose that more can be put after, such as a choice with its note. */
    private class Going(val key: String, val text: String, val says: String, val whole: Boolean)

    private val typed = LinkedHashMap<String, String>()
    private val going = LinkedHashMap<Int, Going>()
    private val doubted = LinkedHashMap<String, String>()
    private var last = 0
    private var written: String? = null

    /** What is typed and unsent, by what it was typed for. */
    val drafts: Map<String, String> get() = typed.toMap()

    /** The warning that stands with a text that may have been sent already, until that text is sent or emptied. */
    val doubts: Map<String, String> get() = doubted.toMap()

    init {
        val kept = try { notes?.read()?.let { Json.parseToJsonElement(it) as? JsonObject } } catch (_: Exception) { null }
        fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun texts(of: String) = (kept?.get(of) as? JsonObject).orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content } }
        typed += texts("drafts").filter { it.second.isNotBlank() }
        doubted += texts("doubts").filter { it.first in typed }
        // What was on its way when the app went is unsent text again, and in doubt. The last sent is taken first, so
        // that several for one thing stand in the order they were sent.
        val were = (kept?.get("going") as? JsonArray).orEmpty().mapNotNull { one ->
            val told = one as? JsonObject ?: return@mapNotNull null
            Going(told.word("key") ?: return@mapNotNull null, told.word("text")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null, told.word("says").orEmpty(), (told["whole"] as? JsonPrimitive)?.content == "true")
        }
        for (one in were.asReversed()) doubt(one)
        write()
    }

    /** [text] is what is now typed for [key]. Emptied, it is no longer kept, and its doubt goes with it. */
    fun typed(key: String, text: String) {
        if (text.isEmpty()) { typed.remove(key); doubted.remove(key) } else typed[key] = text
        write()
    }

    /**
     * Sends [text], typed for [key], by [act], and gives what that gives or throws what it throws. While it is on its
     * way it is no longer unsent text. Each sending is kept apart, so one that ends does not settle another for the
     * same thing.
     *
     * Where it is known not to have arrived, see [refused], [text] is typed again, unless something else was typed for
     * the same thing meanwhile, which then stays. A warning that stood with it comes back with it: the refusal tells
     * of this sending only, and what was sent before it may still have arrived. Where nothing tells whether it arrived, as when the reply is lost or
     * the app goes first, it comes back with the warning [says]: before whatever was typed since, or, where it is
     * [whole], only if nothing was, since two answers cannot be made into one.
     */
    suspend fun <T> send(key: String, text: String, says: String, whole: Boolean = false, act: suspend () -> T): T {
        val mine = ++last
        typed.remove(key)
        val before = doubted.remove(key)
        going[mine] = Going(key, text, says, whole)
        write()
        try {
            val got = act()
            going.remove(mine)
            write()
            return got
        } catch (e: Throwable) {
            val one = going.remove(mine)
            if (one != null) { if (!refused(e)) doubt(one) else if (typed[key].isNullOrEmpty()) { typed[key] = text; before?.let { doubted[key] = it } } }
            write()
            throw e
        }
    }

    /** [one] may or may not have arrived: its text is unsent again, with its warning. */
    private fun doubt(one: Going) {
        val since = typed[one.key].orEmpty()
        typed[one.key] = if (one.whole && since.isNotBlank()) since else listOf(one.text, since).filter { it.isNotBlank() }.joinToString("\n\n")
        doubted[one.key] = one.says
    }

    private fun write() {
        val now = buildJsonObject {
            put("drafts", buildJsonObject { for ((key, text) in typed) put(key, text) })
            put("going", buildJsonArray { for (one in going.values) add(buildJsonObject { put("key", one.key); put("text", one.text); put("says", one.says); put("whole", one.whole) }) })
            put("doubts", buildJsonObject { for ((key, says) in doubted) put(key, says) })
        }.toString()
        // Text that cannot be kept is still there while the app stays open.
        if (now != written) { written = now; try { notes?.write(now) } catch (_: Exception) {} }
    }

    companion object {
        /**
         * Whether [failure] says that what was sent did not arrive: the company said no. Anything else leaves it open,
         * as a reply that never came does, or a server that failed while it was at it.
         */
        fun refused(failure: Throwable): Boolean = failure is ServeRefused && failure.status < 500
    }
}
