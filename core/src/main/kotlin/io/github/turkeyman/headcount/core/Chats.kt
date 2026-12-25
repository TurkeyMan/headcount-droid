// Starting a chat with several people, and changing one: who is in it, what it is called and found by, and what came
// of it. A company does the work, through [ChatWork]; the forms here are the same for any company.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Chat
import io.github.turkeyman.headcount.core.model.ChatAbout
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Fold
import io.github.turkeyman.headcount.core.settings.Input
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What can be done with a chat besides talking in it. Each suspends until the company has taken it, and throws with the reason where it is refused. */
interface ChatWork {
    /** Starts a chat with [members], by their handles. Gives its id, where the company said it. */
    suspend fun open(members: List<String>, title: String = "", message: String = "", agenda: String = "", tags: List<String> = emptyList()): String?

    /** Brings more people into a chat. */
    suspend fun add(chat: String, people: List<String>)

    /** Changes what a chat is called and found by; what is null stays as it is. */
    suspend fun edit(chat: String, title: String? = null, agenda: String? = null, tags: List<String>? = null)

    /** Ends a chat with what came of it, or says that anew. */
    suspend fun conclude(chat: String, summary: String)
}

/** Some of the chats that were concluded, and with [next] where the rest begin. */
data class ChatPage(val rows: List<Chat>, val next: String?)

/**
 * The reader's concluded chats as a list shows them: read some at a time, and read anew from the start whenever the
 * chats that are open change, since one that was concluded has come in and one that was written in has gone out.
 */
class ConcludedChats(private val company: Company) {
    /** [read] is false until a page has been read. [failed] says why the last reading gave nothing. */
    data class State(val rows: List<Chat> = emptyList(), val next: String? = null, val read: Boolean = false, val reading: Boolean = false, val failed: String? = null)

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept
    // The chats that are open, as last told, and as they were when what is shown was read from the start. They differ
    // while a reading is under way and after one that failed, and then what is shown is still to be read anew.
    @Volatile private var open: Set<String> = emptySet()
    private var readFor: Set<String>? = null
    private val one = Mutex()

    /** Told which chats are [open] now. A chat that is open is not shown as concluded, read anew or not. */
    suspend fun follow(open: Set<String>) {
        this.open = open
        if (open == readFor) return
        kept.update { it.copy(rows = it.rows.filter { row -> row.id !in open }) }
        read(null)
    }

    /** Reads the page after those shown. */
    suspend fun more() { kept.value.next?.let { read(it) } }

    /** Reads from the start again, after a reading that failed. */
    suspend fun again() = read(null)

    private suspend fun read(after: String?) = one.withLock {
        kept.update { it.copy(reading = true, failed = null) }
        try {
            val asked = open
            val page = company.concluded(after)
            // Filtered by the chats open now, which may be others than when it was asked for.
            kept.value = State(((if (after == null) emptyList() else kept.value.rows) + page.rows).distinctBy { it.id }.filter { it.id !in open }, page.next, read = true)
            if (after == null) readFor = asked
        } catch (e: CancellationException) {
            kept.update { it.copy(reading = false) }
            throw e
        } catch (e: Exception) {
            kept.update { it.copy(reading = false, failed = "They could not be read: " + (e.message ?: "no answer")) }
        }
    }
}

private const val TAGS = "With commas between them."
private const val AGENDA = "What it is meant to settle, if anything."

private fun chosen(values: Map<String, String>, key: String): List<String> = values[key].orEmpty().split(',').filter { it.isNotEmpty() }.ifEmpty { throw IllegalArgumentException("Choose who it is with.") }
private fun people(company: Company, without: Collection<String>) = company.snapshot.value.people.filter { it.handle !in without }.sortedBy { it.name.lowercase() }.map { it.handle to "${it.name} (@${it.handle})" }

/** The form that starts a chat. [made] is called with its id. */
fun newChatForm(company: Company, made: (String) -> Unit): Field.Form = Field.Form("New chat", listOf(
    Input.Many("members", "With", people(company, listOf(company.me.handle))),
    Input.Text("title", "Title", "Without one it goes by who is in it.", max = 160),
    Input.Text("message", "First message", long = true)),
    "Start the chat", "With several people, or one about a thing of its own. In a chat of more than two, only the agents you name with @ are woken.",
    folds = listOf(Fold("More", listOf(Input.Text("agenda", "Purpose", AGENDA), Input.Text("tags", "Tags", TAGS))))) { values ->
    fun at(key: String) = values[key].orEmpty().trim()
    company.chatWork.open(chosen(values, "members"), at("title"), at("message"), at("agenda"), tagsOf(at("tags")))?.let(made)
    null
}

/** The form that brings more people into a chat. */
fun addPeopleForm(company: Company, chat: String, about: ChatAbout): Field.Form =
    Field.Form("Add people", listOf(Input.Many("people", "Add", people(company, about.members))), "Add", "They see all that was said in it.") { values ->
        company.chatWork.add(chat, chosen(values, "people"))
        null
    }

/** The form that changes what a chat is called and found by. Only what was changed is sent. */
fun nameChatForm(company: Company, chat: String, about: ChatAbout): Field.Form {
    lateinit var form: Field.Form
    form = Field.Form("Name and tags", listOf(Input.Text("title", "Title", value = about.title, max = 160), Input.Text("agenda", "Purpose", AGENDA, about.agenda), Input.Text("tags", "Tags", TAGS, about.tags.joinToString(", "))), "Save") { values ->
        if (values["title"].isNullOrBlank()) throw IllegalArgumentException("A chat needs a title.")
        val changed = form.changed(values)
        if (changed.isNotEmpty()) company.chatWork.edit(chat, changed["title"]?.trim(), changed["agenda"]?.trim(), changed["tags"]?.let(::tagsOf))
        null
    }
    return form
}

/** The form that ends a chat with what came of it, or says that anew. */
fun concludeForm(company: Company, chat: String, about: ChatAbout): Field.Form =
    Field.Form("Conclude the chat", listOf(Input.Text("summary", "What came of it", "What was decided and what follows. This is what people will find later.", about.summary, long = true)), "Conclude",
        "Everyone in it is told. It leaves the list of open chats, and opens again when someone writes in it.") { values ->
        company.chatWork.conclude(chat, values["summary"].orEmpty().trim().ifEmpty { throw IllegalArgumentException("Say what came of it.") })
        null
    }
