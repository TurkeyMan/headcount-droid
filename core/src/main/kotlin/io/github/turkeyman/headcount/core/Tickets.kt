// Making and changing tickets. A company does the work, through [TicketWork]; the forms here say what is asked of the
// person, the same for any company, and an interface draws them as it draws any form.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.CodeRef
import io.github.turkeyman.headcount.core.model.ItemKind
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.TicketDetail
import io.github.turkeyman.headcount.core.model.TicketItem
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Fold
import io.github.turkeyman.headcount.core.settings.Input
import java.time.LocalDate

/**
 * What a company does to tickets. A ticket's fields go by the company's own names for them: title, now, status,
 * assignee, priority, project, brief, result, label, kind, owner, due_at, tags, issue_url. People go by their
 * handles, a status by the company's word for it ("in_progress"), tags as one text with commas between them.
 *
 * Each change suspends until the company has taken it and throws, with the reason, where it is refused.
 */
interface TicketWork {
    /** The projects a ticket can belong to, each as what the company calls it and its name. */
    suspend fun projects(): List<Pair<String, String>>

    /** The fields of a ticket as they stand, for a form to begin from. */
    suspend fun read(id: String): Map<String, String>

    /** Makes a ticket from [fields], with [items] as a kind and a line each. Gives its id, where the company said it. */
    suspend fun create(fields: Map<String, String>, items: List<Pair<String, String>>): String?

    suspend fun change(id: String, fields: Map<String, String>)

    /** [reason] is told to whoever works on the ticket, where that is someone else. */
    suspend fun addItem(ticket: String, kind: String, text: String, reason: String = "")

    /** [changes] are any of state, outcome, text and reason. */
    suspend fun setItem(ticket: String, item: String, changes: Map<String, String>)

    /** Says where code of a ticket is, or with [code] changes that. [fields] are any of pr_url, branch, repo_url, local_path, base_ref and title; null empties one. */
    suspend fun saveCode(ticket: String, code: CodeRef?, fields: Map<String, String?>)

    suspend fun removeCode(ticket: String, code: CodeRef)
}

private val STATUSES = listOf("backlog" to "Backlog", "open" to "Open", "in_progress" to "In progress", "blocked" to "Blocked", "review" to "In review", "done" to "Done", "cancelled" to "Cancelled")
private val PRIORITIES = listOf("low" to "Low", "normal" to "Normal", "high" to "High", "urgent" to "Urgent")
private val KINDS = listOf("task" to "Task", "epic" to "Epic", "issue" to "Issue")
private val ITEMS = listOf("scope" to "In scope", "risk" to "Risk", "consideration" to "Consideration", "check" to "Check before it is done")

/** The tags in what was typed, with commas or spaces between them: lower case, without "#", each once. */
fun tagsOf(text: String): List<String> = text.split(Regex("[\\s,]+")).map { it.removePrefix("#").lowercase() }.filter { it.isNotEmpty() }.distinct()

/** Everyone who can be chosen, with [kept], who may have left, and under [nobody] a way to choose no one. */
private fun peopleOptions(people: List<Person>, kept: String?, nobody: String? = null): List<Pair<String, String>> {
    val team = people.sortedBy { it.name.lowercase() }.map { it.handle to "${it.name} (@${it.handle})" }
    return listOfNotNull(nobody?.let { "" to it }, kept?.takeIf { it.isNotEmpty() && team.none { one -> one.first == it } }?.let { it to "@$it" }) + team
}

/** Whether someone other than the reader works on a ticket; they are then told why it changes. */
fun TicketDetail.othersWork(me: String): Boolean = summary.assignee != null && summary.assignee != me

/**
 * The form that makes a ticket or, with [id], changes that one. Only what was changed is sent. [made] is called
 * with the id of a new ticket. Throws where what the form begins from cannot be read.
 */
suspend fun ticketForm(company: Company, id: String?, made: (String) -> Unit = {}): Field.Form {
    val work = company.ticketWork
    val now = if (id == null) mapOf("priority" to "normal", "kind" to "task") else work.read(id)
    val projects = work.projects()
    val people = company.snapshot.value.people
    val fresh = id == null
    fun at(key: String) = now[key].orEmpty()
    val main = listOfNotNull(
        Input.Text("title", "Title", value = at("title"), max = 160),
        if (fresh) null else Input.Text("now", "Now", "Where it stands at this moment, in a line.", at("now"), max = 160),
        if (fresh) null else Input.Choice("status", "Status", if (at("status") == "signed_off") STATUSES + ("signed_off" to "Signed off") else STATUSES, at("status")),
        Input.Choice("assignee", "Assignee", peopleOptions(people, at("assignee"), "Nobody"), at("assignee")),
        Input.Choice("priority", "Priority", PRIORITIES, at("priority")),
        Input.Choice("project", "Project", (if (at("project").isEmpty()) listOf("" to "None") else emptyList()) + projects, at("project")),
        Input.Text("brief", "Brief", if (fresh) "What is wanted, and what done looks like." else "", at("brief"), long = true),
        if (fresh) null else Input.Text("result", "Result", value = at("result"), long = true),
    )
    val items = ITEMS.map { (kind, label) -> Input.Text("items:$kind", label, "One on each line.", long = true) }
    val rest = listOfNotNull(
        Input.Text("label", "Short label", "One or two words, shown beside people.", at("label"), max = 24),
        Input.Choice("kind", "Kind", KINDS, at("kind")),
        Input.Choice("owner", "Owner", peopleOptions(people, now["owner"] ?: company.me.handle), now["owner"] ?: company.me.handle),
        Input.Text("due_at", "Due", "A date, as 2026-12-31.", at("due_at").take(10), max = 10),
        Input.Text("tags", "Tags", "With commas between them.", at("tags")),
        if (fresh || at("may_code") == "true") Input.Text("issue_url", "GitHub issue", "Its address.", at("issue_url"), max = 280) else null,
    )
    lateinit var form: Field.Form
    form = Field.Form(if (fresh) "New ticket" else "Change $id", main, if (fresh) "Make the ticket" else "Save", folds = listOfNotNull(if (fresh) Fold("Items", items) else null, Fold("More", rest))) { values ->
        if (values["title"].isNullOrBlank()) throw IllegalArgumentException("A ticket needs a title.")
        val given = form.changed(values).filterKeys { !it.startsWith("items:") }
        given["due_at"]?.takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (_: Exception) { throw IllegalArgumentException("Write the day it is due as 2026-12-31.") } }
        if (id != null) { if (given.isNotEmpty()) work.change(id, given) }
        else work.create(given, ITEMS.flatMap { (kind, _) -> values["items:$kind"].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.map { kind to it } })?.let(made)
        null
    }
    return form
}

/** The form that marks a ticket as done, with what came of it. */
suspend fun finishForm(company: Company, id: String): Field.Form {
    val now = company.ticketWork.read(id)
    lateinit var form: Field.Form
    form = Field.Form("Finish $id", listOf(Input.Text("result", "Result", "What came of it, and where that is.", now["result"].orEmpty(), long = true)), "Mark as done", about = now["title"].orEmpty()) { values ->
        company.ticketWork.change(id, mapOf("status" to "done") + form.changed(values))
        null
    }
    return form
}

/** What a ticket that is [status] can be made, each as the company's word and the words shown. Done asks for the result first, so it ends in "…". */
/**
 * Moves a ticket to [status]. Gives what to tell the reader, as a heading and the rest, where that did not plainly
 * happen: a refusal leaves the ticket as it [was], and a lost answer leaves it not known until the ticket is read again.
 */
suspend fun moveTicket(company: Company, id: String, status: String, was: String): Pair<String, String>? =
    try { company.ticketWork.change(id, mapOf("status" to status)); null }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: io.github.turkeyman.headcount.core.serve.ServeUnavailable) { "$id may have changed" to "The answer was lost, so $id may be ${status.replace('_', ' ')} now or still $was. Look at it before you change it again." }
    catch (e: Exception) { "$id is still $was" to (e.message ?: "The company refused it.") }

fun statusChoices(status: String): List<Pair<String, String>> = STATUSES.filter { it.first.replace('_', ' ') != status.replace('_', ' ') }.map { (value, label) -> value to if (value == "done") "Done…" else label }

/**
 * The form that adds an item to a ticket or, with [item], changes that one, to become [becomes]. [others] says that
 * somebody else works on the ticket, who is told why it changes.
 */
fun itemForm(company: Company, ticket: String, item: TicketItem?, others: Boolean, becomes: ItemState? = item?.state): Field.Form {
    val work = company.ticketWork
    val reason = listOfNotNull(if (others) Input.Text("reason", "Why", "Someone else is working on this ticket, and is told why it changes.", max = 160) else null)
    fun why(values: Map<String, String>) = values["reason"].orEmpty().trim().also { if (others && it.isEmpty()) throw IllegalArgumentException("Say why, for the one who works on this ticket.") }
    if (item == null) return Field.Form("Add to $ticket", listOf(Input.Choice("kind", "As", ITEMS, "scope"), Input.Text("text", "Item", "One line.", max = 160)) + reason, "Add") { values ->
        val text = values["text"].orEmpty().trim().ifEmpty { throw IllegalArgumentException("Say what the item is.") }
        work.addItem(ticket, values["kind"].orEmpty().ifEmpty { "scope" }, text, why(values))
        null
    }
    fun word(state: ItemState?) = when (state) { ItemState.Done -> "done"; ItemState.Struck -> "struck"; else -> "open" }
    return Field.Form("Change an item", listOf(
        Input.Choice("state", "It is", listOf("open" to "Still open", "done" to "Done", "struck" to "Struck: it was wrong, or is not wanted"), word(becomes)),
        Input.Text("outcome", "Outcome", "What shows that it is done, or why it was struck.", item.outcome.orEmpty(), max = 160),
        Input.Text("text", "Item", value = item.text, max = 160)) + reason, "Save") { values ->
        val state = values["state"].orEmpty()
        val outcome = values["outcome"].orEmpty()
        val text = values["text"].orEmpty().trim().ifEmpty { throw IllegalArgumentException("Say what the item is.") }
        if (outcome.isBlank() && state == "struck") throw IllegalArgumentException("Say why it was struck, so nobody takes it up again.")
        if (outcome.isBlank() && state == "done" && item.kind == ItemKind.Check) throw IllegalArgumentException("Say what shows that this check is met.")
        val told = why(values)
        work.setItem(ticket, item.id, buildMap {
            if (state != word(item.state)) put("state", state)
            if (outcome != item.outcome.orEmpty()) put("outcome", outcome)
            if (text != item.text) put("text", text)
            if (told.isNotEmpty()) put("reason", told)
        })
        null
    }
}

/** The form that says where code of a ticket is or, with [code], changes that or removes it. */
fun codeForm(company: Company, ticket: String, code: CodeRef? = null): Field.Form {
    val work = company.ticketWork
    lateinit var form: Field.Form
    form = Field.Form(if (code == null) "Say where the code of $ticket is" else "Change where the code of $ticket is", listOf(
        Input.Text("pr_url", "Pull request", "Its address.", code?.pull.orEmpty()),
        Input.Text("branch", "Branch", value = code?.branch.orEmpty()),
        Input.Text("repo_url", "Repository", "Its https:// address. This or a folder is needed, unless a pull request is given.", code?.repo.orEmpty()),
        Input.Text("local_path", "Folder", "Where it is checked out on the server.", code?.folder.orEmpty()),
        Input.Text("base_ref", "Goes into", "The branch it is to be merged into.", code?.base.orEmpty()),
        Input.Text("title", "Title", value = code?.title.orEmpty())),
        if (code == null) "Add" else "Save",
        other = code?.let { Field.Action("Remove", danger = true, confirm = "Remove this from $ticket?") { work.removeCode(ticket, it) } }) { values ->
        work.saveCode(ticket, code, form.changed(values).mapValues { it.value.trim().ifEmpty { null } })
        null
    }
    return form
}
