// Bringing what Claude Code remembers into a project. Claude Code keeps memories for each folder it works in, on the
// computer the server runs on. One of its accounts is chosen, then a folder, and then which of the memories found
// there to copy: only new ones and ones that differ from what the project holds can be, and all of those are at first.
//
// What was chosen so far is held here between readings of the page, and dropped once the memories are in or the
// person gives up.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.Section
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

private const val ABOUT = "Claude Code keeps memories for each folder it works in, on the computer the server runs on. They are copied, and stay there as well."
/** How each kind of memory found is counted, in the order they are said. */
private val COUNTED = listOf("new" to "new", "update" to "changed", "same" to "already there", "skip" to "left out")
private val STATUSES = COUNTED.map { it.first }.toSet()

private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun many(count: Int) = if (count == 1) "1 memory" else "$count memories"

/**
 * What Claude Code remembers, to be brought into [scope], a project as "P:" and its short name, which is called [into].
 * [read] and [ask] reach the company on Serve, by a path within it.
 */
class ClaudeMemories(private val scope: String, private val into: String, private val read: suspend (String) -> JsonElement, private val ask: suspend (String, JsonObject) -> JsonElement) {
    /** A folder Claude Code remembers something of; [path] where the project works in it. */
    private data class Folder(val id: String, val path: String?, val count: Int) {
        val name get() = path ?: id
    }
    /** One memory found: its [key], or none where it is left out for [reason]. */
    private data class Line(val key: String?, val file: String, val summary: String, val status: String, val reason: String) {
        val picked get() = key != null && (status == "new" || status == "update")
    }
    private data class Found(val account: String, val folders: List<Folder>)
    /** What a folder was found to hold. [chosen] are the ones still to bring in after an import that did not bring them all, or null where all that can be are. */
    private data class Shown(val account: String, val folder: Folder, val lines: List<Line>, val chosen: Set<String>? = null)
    /** An import that was sent and whose outcome is not known: neither its answer nor the folder after it could be read. */
    private class Pending(val from: Shown, val keys: List<String>)

    private var found: Found? = null
    private var shown: Shown? = null
    private var pending: Pending? = null
    /** How the last import went, said until another is begun or it is given up. */
    private var went: String? = null

    private fun unread(cause: Throwable? = null) = ServeUnavailable("What Claude Code remembers could not be read.", cause)

    /** An answer that is an object. One that is something else, or no JSON at all, is unread: it is not an answer of nothing. */
    private suspend fun heard(path: String, body: JsonObject): JsonObject = try { ask(path, body) as? JsonObject ?: throw unread() } catch (e: SerializationException) { throw unread(e) }

    /** The Claude accounts whose memories this person may read. */
    private suspend fun accounts(): List<String> {
        val told = try { read("session-import/accounts") as? JsonArray ?: throw unread() } catch (e: SerializationException) { throw unread(e) }
        return told.map { it as? JsonObject ?: throw unread() }.filter { (it.word("provider") ?: throw unread()) == "claude" }.map { it.word("name")?.ifBlank { null } ?: throw unread() }
    }

    private suspend fun find(account: String) {
        val told = heard("claude-memories/folders", buildJsonObject { put("account", account); put("project", scope.removePrefix("P:")) })["folders"] as? JsonArray ?: throw unread()
        val folders = told.map { one ->
            val given = one as? JsonObject ?: throw unread()
            val path = given["path"]
            Folder(given.word("folder")?.ifBlank { null } ?: throw unread(), if (path == null || path is JsonNull) null else given.word("path") ?: throw unread(),
                (given["count"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: throw unread())
        }
        // Those the project works in come first.
        found = Found(account, folders.sortedBy { it.path == null })
        shown = null
        went = null
        // Where the project works in just one of them, that is the one meant.
        folders.singleOrNull { it.path != null }?.let { show(account, it) }
    }

    private suspend fun lines(account: String, folder: Folder): List<Line> {
        val told = heard("claude-memories/preview", buildJsonObject { put("account", account); put("folder", folder.id); put("scope", scope) })["rows"] as? JsonArray ?: throw unread()
        val lines = told.map { one ->
            val given = one as? JsonObject ?: throw unread()
            // A kind of memory this app does not know cannot be told from one to bring in, so the list is not one to go by.
            val status = given.word("status")?.takeIf { it in STATUSES } ?: throw unread()
            val key = given["key"].let { if (it == null || it is JsonNull) null else given.word("key")?.ifBlank { null } ?: throw unread() }
            // Only one that is left out goes without a key.
            if (key == null && status != "skip") throw unread()
            Line(key, given.word("file") ?: key ?: throw unread(), given.word("summary").orEmpty(), status, given.word("reason").orEmpty())
        }
        // A memory is told by its key, so two of one key cannot be told apart.
        if (lines.mapNotNull { it.key }.let { it.size != it.toSet().size }) throw unread()
        return lines
    }

    private suspend fun show(account: String, folder: Folder) { shown = Shown(account, folder, lines(account, folder)) }

    private fun forget() { found = null; shown = null; went = null }

    /** What became of an import of [keys] that was not answered, by what the folder shows [now]: those there are in, and the rest stay chosen to import again. */
    private fun settle(from: Shown, keys: List<String>, now: List<Line>) {
        val left = keys.filter { key -> now.none { it.key == key && it.status == "same" } }
        if (left.isEmpty()) { forget(); went = "They are all there."; return }
        shown = from.copy(lines = now, chosen = left.toSet())
        went = "No answer came, and ${if (left.size == keys.size) "none" else "not all"} of them are there. Import again."
    }

    /** Settles an import whose outcome is not known, by reading its folder again. Throws where that cannot be read, and the outcome stays unknown. Says whether there was one. */
    private suspend fun settled(): Boolean {
        val open = pending ?: return false
        val now = lines(open.from.account, open.from.folder)
        pending = null
        settle(open.from, open.keys, now)
        return true
    }

    /**
     * Copies [chosen] of what is shown, and keeps how many were added and changed to be said. Where no answer comes,
     * or one that does not account for what was sent, the folder is read again: what is there by then is in, and the
     * rest stays chosen to import again. Where that cannot be read either the outcome is not known. It is thrown as
     * it came, and nothing more is sent until the folder was read: not from the page, which is not shown before then,
     * and not from a form drawn earlier.
     */
    private suspend fun take(from: Shown, chosen: List<Line>) {
        if (settled()) return
        if (shown !== from) throw IllegalStateException("The memories were read again since. Choose again.")
        val keys = chosen.mapNotNull { it.key }
        val odd = SerializationException("Not an answer to importing these.")
        fun named(told: JsonObject, list: String) = (told[list] as? JsonArray ?: throw odd).map { (it as? JsonPrimitive)?.takeIf { one -> one.isString }?.content ?: throw odd }
        val said = try {
            val told = ask("claude-memories/import", buildJsonObject { put("account", from.account); put("folder", from.folder.id); put("scope", scope); put("keys", buildJsonArray { for (key in keys) add(JsonPrimitive(key)) }) }) as? JsonObject ?: throw odd
            val added = named(told, "added"); val updated = named(told, "updated")
            // It accounts for each one that was sent, once, and for nothing else. One that leaves any out says nothing of those.
            if ((added + updated + named(told, "unchanged")).sorted() != keys.sorted()) throw odd
            listOf(added.size to "added", updated.size to "changed").filter { it.first > 0 }.joinToString(", ") { "${it.first} ${it.second}" }.ifEmpty { "They were there already" } + "."
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (Unsent.refused(e) || !(e is ServeRefused || e is ServeUnavailable || e is SerializationException)) throw e
            val now = try { lines(from.account, from.folder) } catch (c: CancellationException) { throw c } catch (_: Exception) { null }
            if (now == null) {
                pending = Pending(from, keys)
                throw if (e is SerializationException) ServeUnavailable("The server's answer could not be read.", e) else e
            }
            settle(from, keys, now)
            return
        }
        forget()
        went = said
    }

    /**
     * The part of a project's page that brings them in, or null where there is nothing to bring them from: no Claude
     * account that can be read, or a person who may not read one.
     */
    suspend fun section(): Section? {
        // An import whose outcome is not known is settled first. Where it cannot be, the part is not shown at all.
        settled()
        val accounts = try { accounts() } catch (e: ServeRefused) { if (Unsent.refused(e)) return null else throw e }
        if (accounts.isEmpty()) return null
        val cancel = Field.Action("Cancel", "Nothing is brought in.") { forget() }
        val at = shown
        val from = found
        return Section("Memories from Claude Code", ABOUT, when {
            at != null -> {
                val picks = at.lines.filter { it.picked }
                val rest = at.lines.filter { !it.picked }
                val counts = COUNTED.map { (status, says) -> at.lines.count { it.status == status } to says }.filter { it.first > 0 }.joinToString(", ") { "${it.first} ${it.second}" }
                // A memory is told by its key, written so that a comma in it does not part it from itself.
                fun coded(key: String) = key.replace("%", "%25").replace(",", "%2C")
                val byCode = picks.associateBy { coded(it.key.orEmpty()) }
                buildList {
                    went?.let { add(Field.Info("Last import", it)) }
                    add(Field.Info("Account", at.account))
                    add(Field.Info("Folder", at.folder.name, if (at.folder.path != null) "This project works here." else ""))
                    add(Field.Info("Found", counts.ifEmpty { "Nothing is remembered there." }))
                    if (picks.isNotEmpty()) add(Field.Form("Import memories into $into", listOf(Input.Many("keys", "Memories",
                        picks.map { one -> coded(one.key.orEmpty()) to one.key + (if (one.summary.isEmpty()) "" else " · " + one.summary) + if (one.status == "update") " · replaces the one that is there" else "" },
                        value = picks.filter { at.chosen == null || it.key in at.chosen }.joinToString(",") { coded(it.key.orEmpty()) })), submit = "Import") { made ->
                        val chosen = made["keys"].orEmpty().split(',').mapNotNull { byCode[it] }.distinct()
                        if (chosen.isEmpty()) throw IllegalArgumentException("Choose at least one memory.")
                        take(at, chosen)
                        null
                    })
                    if (rest.isNotEmpty()) add(Field.Table("Not brought in", rest.mapIndexed { index, one ->
                        Row(index.toString(), one.key ?: one.file, listOfNotNull(one.summary.ifEmpty { null },
                            if (one.status == "same") "Already there" else "Left out: " + one.reason.ifEmpty { "it cannot be read as a memory" }))
                    }))
                    add(if (picks.isEmpty()) Field.Action("Done") { forget() } else cancel)
                }
            }
            from != null -> listOf(Field.Info("Account", from.account)) +
                if (from.folders.isEmpty()) listOf(Field.Info("Folders", "Claude Code remembers nothing on this account."), Field.Action("Done") { forget() })
                else listOf(Field.Form("Folder", listOf(Input.Choice("folder", "Folder",
                    from.folders.map { it.id to "${it.name} · ${many(it.count)}" + if (it.path != null) " · this project works here" else "" }, from.folders.first().id)),
                    submit = "Read the memories") { made ->
                    show(from.account, from.folders.firstOrNull { it.id == made["folder"] } ?: throw IllegalArgumentException("Choose a folder."))
                    null
                }, cancel)
            else -> listOfNotNull(went?.let { Field.Info("Last import", it) }) + listOf(Field.Form("Import from Claude Code…", listOf(Input.Choice("account", "Account", accounts.map { it to it }, accounts.first())), submit = "Look for folders", shut = true) { made ->
                find(made["account"].orEmpty().ifEmpty { accounts.first() }.takeIf { it in accounts } ?: throw IllegalArgumentException("Choose an account."))
                null
            })
        })
    }
}
