// Changes made in a form of the settings that wait to be saved. They are kept with the rest of what is typed and not
// sent, so that leaving the page or closing the app does not lose them, such as a prompt being rewritten. [Unsaved]
// says where they are kept, and [FormDraft] what a form holds meanwhile.
package io.github.turkeyman.headcount.core.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object Unsaved {
    private const val MARK = "settings:"
    const val STILL_HERE = "Your changes are still here, not saved yet."
    const val CHANGED_MEANWHILE = "Your changes are still here. Somebody changed the same meanwhile; saving puts yours in its place."

    /**
     * What the changes of [form] are kept under. [root] is the page the settings list opens, and [page] the one the
     * form is on: the same, or the page of one thing that was opened from it.
     */
    fun key(root: String, page: String, form: String): String = "$MARK$root\n$page\n$form"

    /** The page the settings list opens to reach what [key] keeps; null where it keeps something else. */
    fun rootOf(key: String): String? = key.takeIf { it.startsWith(MARK) }?.removePrefix(MARK)?.substringBefore('\n')

    /** The page the form of what [key] keeps is on; null where it keeps something else. */
    fun pageOf(key: String): String? = key.takeIf { it.startsWith(MARK) }?.split('\n')?.getOrNull(1)

    /** Whether [input] can hold [value] as it is now: a choice has to be offered still, and what is typed in secret is never put back. */
    internal fun fits(input: Input, value: String): Boolean = when (input) {
        is Input.Text -> !input.secret
        is Input.Choice -> input.options.any { it.first == value }
        is Input.Many -> value.split(',').filter { it.isNotEmpty() }.all { chosen -> input.options.any { it.first == chosen } }
        is Input.Toggle -> value == "true" || value == "false"
    }

    /**
     * What was [kept] that [form] can still take and that differs from what it now opens with: what each input was
     * when it was changed, where that was kept, and what it was changed to. Null where there is nothing of the kind.
     */
    internal fun read(form: Field.Form, kept: String?): Pair<Map<String, String>, Map<String, String>>? {
        val read = try { kept?.takeIf { it.isNotEmpty() }?.let { Json.parseToJsonElement(it) as? JsonObject } } catch (_: Exception) { null } ?: return null
        fun texts(of: String) = (read[of] as? JsonObject).orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content } }.toMap()
        val inputs = form.all.associateBy { it.key }
        val now = texts("now").filter { (key, value) -> inputs[key]?.let { fits(it, value) && value != it.start } == true }
        return if (now.isEmpty()) null else texts("was") to now
    }
}

/**
 * What one form of the settings holds while it is filled in, from when its page is opened until it is left. It tells
 * what was changed here from what the form merely shows, so that a page read again brings what was not touched up to
 * date and leaves what was changed alone, and so that only what was changed here waits to be saved.
 *
 * [kept] is what was kept of an earlier filling, see [kept]. It is put back as far as the form still takes it: what
 * it no longer asks for is left out, and so is a choice that is no longer offered, and what it now shows anyway, as
 * when the same was saved from elsewhere.
 */
class FormDraft(form: Field.Form, kept: String? = null) {
    /** The form as the page last gave it. */
    var form: Field.Form = form
        private set
    /** What was changed here, by the key of its input: what the input held when it was changed, where that is known. */
    private val changed = LinkedHashMap<String, String?>()
    private val typed = HashMap<String, String>()
    /** What was saved and is not read back yet. It is shown as it was sent until the page is read again. */
    private val settled = HashMap<String, String>()
    private var putBack = false
    /** What is being saved, from when the saving begins until it is known how it went. */
    private var sending: Map<String, String>? = null

    init {
        Unsaved.read(form, kept)?.let { (was, now) -> for ((key, value) in now) { typed[key] = value; changed[key] = was[key] } }
        putBack = changed.isNotEmpty()
    }

    private fun input(key: String) = form.all.firstOrNull { it.key == key }
    private fun shown(input: Input) = settled[input.key] ?: input.start
    private fun kept(input: Input) = !(input is Input.Text && input.secret)

    /** What each input holds now: what was changed here, and for the rest what the form shows. */
    val values: Map<String, String> get() = form.all.associate { it.key to (if (it.key in changed) typed.getValue(it.key) else shown(it)) }

    /**
     * What to say of changes that were put back, or that somebody else has changed under: null where there is nothing
     * to say. An input changed here whose own value is no longer what it was when the change was made has been
     * changed by somebody else meanwhile.
     */
    val says: String? get() {
        val open = form.all.filter { it.key in changed && kept(it) }
        return when {
            open.isEmpty() -> null
            open.any { changed[it.key] != it.start } -> Unsaved.CHANGED_MEANWHILE
            putBack -> Unsaved.STILL_HERE
            else -> null
        }
    }

    /**
     * [value] is what the input [key] now holds. Put back to what the form shows, it is no longer a change. While a
     * save is under way it stays one all the same: what the form shows is about to be replaced by what was sent, and
     * what is typed now is meant to stand after that.
     */
    fun set(key: String, value: String) {
        val input = input(key) ?: return
        if (value == shown(input) && sending == null) { changed.remove(key); typed.remove(key) }
        else { if (key !in changed) changed[key] = shown(input); typed[key] = value }
        if (changed.isEmpty()) putBack = false
    }

    /**
     * The page was read again and gives [now]. What was not changed here shows what it gives. What was changed here
     * stays, with what it was when it was changed, unless the form no longer takes it or now shows the same.
     *
     * While a save is under way, what was typed since it began stays a change even where the form shows the same:
     * what the form shows may be what the save is about to replace, and only how the save ends tells.
     */
    fun reload(now: Field.Form) {
        form = now
        settled.clear()
        val sent = sending
        for (key in changed.keys.toList()) {
            val input = input(key)
            val since = sent != null && key in sent && typed[key] != sent[key]
            if (input == null || (typed[key] == input.start && !since) || (kept(input) && !Unsaved.fits(input, typed.getValue(key)))) { changed.remove(key); typed.remove(key) }
        }
        if (changed.isEmpty()) putBack = false
    }

    /** Saving begins. Gives what to send: what the form holds now. It ends with [saved] or [notSaved]. */
    fun sending(): Map<String, String> = values.also { sending = it }

    /**
     * What was sent was saved. What still stands as it was sent is no longer a change. What was typed while it was
     * being saved stays one, from what was sent. True where nothing of the kind is left, so that the form is done with.
     */
    fun saved(): Boolean {
        val sent = sending.orEmpty()
        sending = null
        for (key in changed.keys.toList()) {
            val value = sent[key] ?: continue
            if (typed[key] == value) { changed.remove(key); typed.remove(key); settled[key] = value } else changed[key] = value
        }
        if (changed.isEmpty()) putBack = false
        return changed.isEmpty()
    }

    /**
     * What was sent was not saved, or nothing tells whether it was. Where it is [refused], the form shows what holds,
     * and what was typed back to that meanwhile is no change. Where it is not known, that waits until the page is
     * read again, which tells.
     */
    fun notSaved(refused: Boolean) {
        sending = null
        if (refused) for (key in changed.keys.toList()) if (typed[key] == input(key)?.let(::shown)) { changed.remove(key); typed.remove(key) }
        if (changed.isEmpty()) putBack = false
    }

    /** Gives up what was changed here. */
    fun reset() { changed.clear(); typed.clear(); settled.clear(); putBack = false }

    /**
     * What to keep so that this can be made again later: what was changed, and what each input was when it was
     * changed. Empty where nothing was. What is typed in secret, such as a password, is never kept.
     */
    fun kept(): String {
        val open = form.all.filter { it.key in changed && kept(it) }
        if (open.isEmpty()) return ""
        return buildJsonObject {
            put("was", buildJsonObject { for (input in open) changed[input.key]?.let { put(input.key, it) } })
            put("now", buildJsonObject { for (input in open) put(input.key, typed.getValue(input.key)) })
        }.toString()
    }
}
