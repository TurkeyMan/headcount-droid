// Writing down, changing and deleting what an agent, a role or a project remembers.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.MemoryOwner
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input

/** The most letters the company takes for the name, the one line and the text of a memory. */
private const val NAME_MOST = 60
private const val LINE_MOST = 160
private const val TEXT_MOST = 32768

/** What the company answers with where a memory is no longer as it was read. */
private const val VERSION_CHANGED = "VERSION_CHANGED"

/**
 * The form that adds a memory for [owner], or changes [memory] of it, which it first reads in full. A memory keeps
 * its name: that is what it is found by. One that is being changed can be deleted from the same form.
 *
 * Nothing is written over unseen. A new memory does not take the place of one that has its name already. One that
 * somebody else changed or deleted while it was being rewritten here is not saved at once: that is said, with what
 * was written still in the form, and saving again then is meant.
 */
suspend fun memoryForm(company: Company, owner: MemoryOwner, memory: Memory? = null): Field.Form {
    val before = memory?.let { company.memory(it) }
    // When the memory was last changed, as it was last read here; null where there is none.
    var known = before?.at
    suspend fun held(name: String) = name in company.memoryNames(owner.from)
    /** Reads the memory again, and throws with what happened to it where it is no longer as it was last read here. */
    suspend fun look(memory: Memory) {
        val now = if (held(memory.key)) company.memory(memory) else null
        if (now?.at == known) return
        known = now?.at
        throw IllegalStateException(if (now != null) "@${now.by} changed this memory while you were writing. Save again to put yours in its place." else "This memory was deleted while you were writing. Save again to put it back.")
    }
    lateinit var form: Field.Form
    form = Field.Form(if (memory == null) "Add a memory" else "Change “${memory.key}”",
        listOfNotNull(
            if (memory == null) Input.Text("key", "Name", "A few words. No two in one place share a name.", max = NAME_MOST) else null,
            Input.Text("summary", "In a line", "All that is seen until the memory is opened, so it says when that is worth doing. Left empty, its first line stands there.", before?.summary.orEmpty(), max = LINE_MOST),
            Input.Text("value", "Text", value = before?.text.orEmpty(), long = true, max = TEXT_MOST)),
        if (memory == null) "Add it" else "Save",
        about = if (memory == null) "${owner.label}. Something to know in every session: how a thing is done here, or what was learned the hard way." else owner.label,
        other = memory?.let { Field.Action("Delete", danger = true, confirm = "Delete “${it.key}”? It cannot be brought back.") { company.forget(it) } }) { values ->
        val text = values["value"].orEmpty()
        val line = values["summary"].orEmpty().trim()
        if (text.isBlank()) throw IllegalArgumentException("A memory needs its text.")
        if (memory == null) {
            val name = values["key"].orEmpty().trim()
            if (name.isEmpty()) throw IllegalArgumentException("A memory needs a name.")
            if (held(name)) throw IllegalArgumentException("There is a memory called “$name” there already. Change that one, or choose another name.")
            // The company looks once more as it saves, and refuses where one of that name has come to be meanwhile.
            company.remember(owner.from, name, text, line, null)
        } else if (form.changed(values).isNotEmpty()) {
            look(memory)
            // The company looks once more as it saves, so nothing slips in between.
            try { company.remember(owner.from, memory.key, text, line, known) } catch (e: ServeRefused) { if (e.code == VERSION_CHANGED) look(memory); throw e }
        }
        null
    }
    return form
}
