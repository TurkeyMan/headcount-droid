// What a company is made of, as an interface draws it. Nothing here knows where the values came from.
package io.github.turkeyman.headcount.core.model

enum class PersonKind { Human, Agent }

/** What a person is doing, in the broadest terms. A human is always [Human]. */
enum class AgentState { Working, NeedsInput, Stopped, Sleeping, Failed, Paused, Human }

/** The colour a state is given: nothing for a state that needs none. */
enum class Tone { None, Working, Waiting, Failed }

val AgentState.tone: Tone
    get() = when (this) {
        AgentState.Working -> Tone.Working
        AgentState.NeedsInput, AgentState.Paused -> Tone.Waiting
        AgentState.Failed -> Tone.Failed
        else -> Tone.None
    }

val AgentState.words: String
    get() = when (this) {
        AgentState.Working -> "Working"
        AgentState.NeedsInput -> "Waiting on you"
        AgentState.Stopped -> "Stopped"
        AgentState.Sleeping -> "Asleep"
        AgentState.Failed -> "Could not start"
        AgentState.Paused -> "Paused"
        AgentState.Human -> "Person"
    }

/**
 * How warm an agent's cache is, which is what its next turn will cost. [None] means what it runs on keeps no cache.
 */
enum class Warmth(val words: String) {
    Warm("Cache warm: the next turn is cheap"),
    Cold("Cache cold: the next turn pays in full"),
    Unsure("Cache may have run out"),
    Unknown("Cache state not known"),
    None("No cache"),
}

/** The efforts an agent can be given, least first. */
enum class Effort { Low, Medium, High, Max }

data class Person(
    val handle: String,
    val name: String,
    val role: String,
    val kind: PersonKind,
    val state: AgentState,
    val reportsTo: String?,
    val unread: Int = 0,
    val account: String? = null,
    val model: String? = null,
    val effort: Effort? = null,
    /** What they are doing, or why they are not. */
    val doing: String? = null,
    /** Ticket ids in hand, such as "T-12". */
    val tickets: List<String> = emptyList(),
    /** Pull request numbers in hand, without the "#". */
    val prs: List<String> = emptyList(),
    /** Set where the server says; otherwise it follows from the state (see [Snapshot.warmthOf]). */
    val warmth: Warmth? = null,
)

/** A model there is to run on. [key] names its sign; its colour is its maker's. */
data class ModelInfo(val name: String, val key: String, val maker: String, val note: String = "", val old: Boolean = false)

/**
 * One limit of an account: [used] is the percentage used, [elapsed] the percentage of its period gone by.
 * A limit that is an allowance and not a period has no [elapsed], and [resets] may be empty.
 */
data class LimitWindow(val label: String, val short: String, val used: Int, val elapsed: Int?, val resets: String) {
    /** Use ahead of the period is a warning; near the end it has failed. Without a period there is nothing to be ahead of. */
    val tone: Tone get() = if (used >= 90) Tone.Failed else if (elapsed != null && used > elapsed) Tone.Waiting else Tone.Working
}

data class Account(val name: String, val maker: String, val windows: List<LimitWindow>) {
    /** The limit nearest its end, which is the one that will stop work first. */
    val fullest: LimitWindow? get() = windows.maxByOrNull { it.used }
}

/**
 * A model an account offers. [note] says how much it is used; [rest] marks one kept behind a button because it is
 * neither used nor chosen. [efforts] are the levels it offers, lowest first, and [usual] is the one it takes when
 * the effort is left to it, where that is known.
 */
data class ModelOption(val id: String, val title: String, val note: String, val rest: Boolean, val efforts: List<String>, val usual: String?)

/** An account an agent could run on, with its models strongest first. [fullest] is its fullest limit in percent. */
data class AccountOptions(val name: String, val maker: String, val fullest: Int?, val models: List<ModelOption>)

/** How a choice of account, model and effort would be carried out, and what to say of it. */
data class Change(val kind: Kind, val says: String = "") {
    /** Nothing changes; it is carried out one way; or the person chooses between a direct swap and a handover. */
    enum class Kind { None, Kept, Choose }
}

/**
 * What an agent runs on now, and what it could. [session] is its live session, or null when it has none and a
 * choice is saved for its next one. A null [effort] is left to the model. [queued] says what already waits to
 * happen to the session. Moving to an account in [keepsContext] keeps the conversation without a handover.
 */
data class Running(
    val session: String?, val account: String?, val model: String?, val effort: String?,
    val accounts: List<AccountOptions>, val queued: String? = null, val keepsContext: Set<String> = emptySet(),
) {
    fun option(account: String?, model: String?): ModelOption? = accounts.firstOrNull { it.name == account }?.models?.firstOrNull { it.id == model }

    fun change(account: String?, model: String?, effort: String?): Change {
        val same = account == this.account && model == this.model
        return when {
            same && effort == this.effort -> Change(Change.Kind.None)
            session == null -> Change(Change.Kind.Kept, "Saved. It applies from its next session.")
            same -> Change(Change.Kind.Kept, "Applies on the next turn in this session. Nothing is lost.")
            account in keepsContext -> Change(Change.Kind.Kept, "Applies on the next turn in this session. Conversation context is kept.")
            else -> Change(Change.Kind.Choose)
        }
    }
}

/** Where [effort] stands against the default of the model called [name], in words; a null [effort] is left to the model. */
fun effortNote(option: ModelOption, effort: String?): String {
    val usual = option.usual ?: return if (effort == null) "Left to ${option.title}, whose default is not known here" else "Choose it again to leave the effort to the model"
    val step = option.efforts.indexOf(effort ?: usual) - option.efforts.indexOf(usual)
    return if (step == 0) "The default for ${option.title}" else "${kotlin.math.abs(step)} ${if (step > 0) "above" else "below"} the default for ${option.title} ($usual)"
}

/** How strong a model is among its maker's, by its id: a greater number is listed first. */
fun modelStrength(id: String): Double {
    val name = id.lowercase()
    val last = STRENGTH.indexOfLast { it.containsMatchIn(name) }
    return if (last < 0) 2.5 else (STRENGTH.size - last).toDouble()
}
private val STRENGTH = listOf(Regex("mythos|fable"), Regex("opus|ultra|\\bpro\\b|-pro"), Regex("sonnet|codex|gpt-[\\d.]+$|gemini-[\\d.]+$"), Regex("haiku|flash|mini"), Regex("lite|nano"))

/** What a person runs on, gathered for a badge. [effort] is 1 to 4, or 0 when none is set. */
data class RunsOn(val name: String, val key: String, val maker: String, val old: Boolean, val effort: Int, val effortName: String?, val account: String, val used: Int)

enum class AttentionKind(val words: String) { Decision("Decision"), Help("Help"), Chat("Chat"), Failure("Failure"), Notice("Notice") }

/** Something that waits on the reader. The list of these is ordered by what it costs to leave. */
data class AttentionItem(val kind: AttentionKind, val address: Address, val who: String, val title: String, val detail: String)

data class Decision(val id: String, val from: String, val ticket: String?, val question: String, val choices: List<String>, val blocked: String, val context: String = "")

data class Chat(val id: String, val title: String, val members: List<String>, val last: String, val unread: Int = 0)

data class Message(val id: Long, val from: String, val at: String, val text: String)

data class TicketSummary(val id: String, val title: String, val status: String, val assignee: String?, val project: String, val now: String)

enum class ItemKind(val words: String) { Scope("Scope"), Risk("Risks"), Consideration("Considerations"), Check("Checklist") }
enum class ItemState { Open, Done, Struck }
data class TicketItem(val kind: ItemKind, val text: String, val state: ItemState = ItemState.Open, val outcome: String? = null)
data class LogEntry(val at: String, val who: String, val text: String)

/** One part of the prompt an agent is given, under one of its headings. [note] says how long it is. */
data class PromptPart(val title: String, val note: String, val text: String)

/** A memory an agent can read, by its one line. [scope] says whose it is in words, and [from] names that owner to the company. */
data class Memory(val scope: String, val from: String, val key: String, val summary: String)

/** The whole of a memory, with when it last changed and who changed it. */
data class MemoryText(val text: String, val updated: String, val by: String)

/** What shapes an agent: how it is prompted, in the order it reads the parts, and what it can remember. */
data class AgentContext(val prompt: List<PromptPart>, val memories: List<Memory>)

/** A prompt by its first and second level headings. What comes before the first heading is the "Opening". */
fun promptParts(prompt: String): List<PromptPart> {
    val parts = mutableListOf<Pair<String, MutableList<String>>>()
    for (line in prompt.lines()) {
        val heading = HEADING.find(line)?.groupValues?.get(1)
        if (heading != null || parts.isEmpty()) parts += (heading ?: "Opening") to mutableListOf()
        if (heading == null) parts.last().second += line
    }
    return parts.map { (title, lines) -> title to lines.joinToString("\n").trim() }.filter { (title, text) -> text.isNotEmpty() || title != "Opening" }
        .map { (title, text) -> PromptPart(title, if (text.isEmpty()) "a heading only" else "${text.split(Regex("\\s+")).size} words", text) }
}
private val HEADING = Regex("^#{1,2}\\s+(.+)$")

/** One entry of a session's record as kept: words ([kind] "text", said by [role]), a tool call or its result. */
data class RecordEntry(val n: Int, val kind: String, val role: String?, val name: String?, val text: String)

/** A tool an agent called: what it gave it and what came back. [output] is null until it has. */
data class Step(val n: Int, val name: String, val input: String, val output: String?)

/** A session's record gathered for reading: what the agent was told and said, with each stretch of steps between as one part. */
sealed interface SessionPart {
    val n: Int
    data class Told(override val n: Int, val text: String) : SessionPart
    data class Said(override val n: Int, val text: String) : SessionPart
    data class Steps(override val n: Int, val steps: List<Step>) : SessionPart {
        /** The tools called, each once with how often, in the order first called: "Read ×3, Bash". */
        val names: String get() = steps.groupingBy { it.name }.eachCount().entries.joinToString(", ") { (name, times) -> if (times > 1) "$name ×$times" else name }
    }
}

/** An agent's session as it ran. [total] counts every entry kept, of which [parts] holds the last. */
data class SessionRecord(val id: String, val total: Int, val shown: Int, val parts: List<SessionPart>)

/**
 * What a tool was given, for reading. It is kept as JSON; a lone value is shown as itself and several as lines of
 * "name: value", the first being what the call is about, so a command reads as the command with its line breaks.
 */
private fun readable(input: String): String {
    val given = try { kotlinx.serialization.json.Json.parseToJsonElement(input) as? kotlinx.serialization.json.JsonObject } catch (_: Exception) { null } ?: return input
    val words = given.entries.map { (name, value) -> name to ((value as? kotlinx.serialization.json.JsonPrimitive)?.content ?: value.toString()) }
    return if (words.size == 1) words[0].second else words.joinToString("\n") { (name, value) -> "$name: $value" }
}

fun gathered(entries: List<RecordEntry>): List<SessionPart> {
    val out = mutableListOf<SessionPart>()
    for (entry in entries) {
        if (entry.kind == "text") { out += if (entry.role == "assistant") SessionPart.Said(entry.n, entry.text) else SessionPart.Told(entry.n, entry.text); continue }
        val last = out.lastOrNull() as? SessionPart.Steps
        val steps = last?.steps.orEmpty().toMutableList()
        val name = entry.name.orEmpty()
        val call = if (entry.kind == "call") -1 else steps.indexOfLast { it.output == null && it.name == name }
        if (entry.kind == "call") steps += Step(entry.n, name, readable(entry.text), null)
        else if (call >= 0) steps[call] = steps[call].copy(output = entry.text)
        else steps += Step(entry.n, name, "", entry.text)
        if (last != null) out[out.lastIndex] = last.copy(steps = steps) else out += SessionPart.Steps(entry.n, steps)
    }
    return out
}

data class TicketDetail(
    val summary: TicketSummary,
    val priority: String,
    val owner: String?,
    val tags: List<String>,
    /** Markdown. */
    val brief: String,
    val items: List<TicketItem>,
    val prs: List<String>,
    val dependsOn: List<String>,
    /** What holds it up, if anything, and where to go about it. */
    val waiting: Pair<Address, String>?,
    val result: String?,
    val log: List<LogEntry>,
)

data class ArticleSummary(val slug: String, val title: String, val tags: List<String>, val updated: String)
/** [body] is Markdown. */
data class Article(val summary: ArticleSummary, val body: String)

data class Pull(val id: String, val title: String, val ticket: String?, val state: String, val author: String)

/** What an address stands for, enough to draw a row or a tab for it. */
data class Described(val kind: Address.Kind?, val title: String, val short: String, val subtitle: String? = null, val unread: Int = 0, val person: Person? = null)
