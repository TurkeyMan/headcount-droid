// What a company is made of, as an interface draws it. Nothing here knows where the values came from.
package io.github.turkeyman.headcount.core.model

enum class PersonKind { Human, Agent }

/** What a person is doing, in the broadest terms. A human is always [Human]. */
/** [Crowded] is one that is to start and waits for a free place, as the server runs only so many agents at a time. */
/** [Flagged] is one whose session its provider's safeguards stopped, and who waits for a person to let it go on. */
enum class AgentState { Working, Crowded, NeedsInput, Stopped, Sleeping, Failed, Flagged, Paused, Human, Retired }

/** The colour a state is given: nothing for a state that needs none. */
enum class Tone { None, Working, Waiting, Failed }

val AgentState.tone: Tone
    get() = when (this) {
        AgentState.Working -> Tone.Working
        AgentState.NeedsInput, AgentState.Paused, AgentState.Crowded, AgentState.Flagged -> Tone.Waiting
        AgentState.Failed -> Tone.Failed
        else -> Tone.None
    }

val AgentState.words: String
    get() = when (this) {
        AgentState.Working -> "Working"
        AgentState.Crowded -> "Waiting for a free place"
        AgentState.NeedsInput -> "Waiting on you"
        AgentState.Stopped -> "Stopped"
        AgentState.Sleeping -> "Asleep"
        AgentState.Failed -> "Could not start"
        AgentState.Flagged -> "Stopped by its provider"
        AgentState.Paused -> "Paused"
        AgentState.Human -> "Person"
        AgentState.Retired -> "Retired"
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
    /** How a [AgentState.Paused] agent came to be so: asked to pause while its last turn still ends, or held by the company and not by anyone's asking. */
    val pausing: Boolean = false,
    val held: Boolean = false,
    /** What is told of the stop of a [AgentState.Flagged] agent. */
    val stop: ProviderStop? = null,
    /** The pool of workers they are one of, by its id; null for one who holds a standing role. */
    val pool: String? = null,
    /**
     * A change of model that waits for an agent's next turn. One not in a turn is shown as it will wake: [model] and
     * [account] are what comes, and [until] holds what it has until then. One in a turn is shown with what it runs
     * on, and [changing] is what it changes to.
     */
    val until: Until? = null,
    val changing: Changing? = null,
    /** What one shown as it will wake goes to, as its badge draws it. It is this agent's own: two may wake on a model of one name by different makers. */
    val wakes: ModelInfo? = null,
    /** Whether they have a session that is live now. */
    val live: Boolean = false,
    /** Set while the provider has moved them to another model than was chosen, which lasts until someone chooses again. */
    val moved: Moved? = null,
)

/** A person's state in words. One whose provider stopped it names the provider, where that is told. */
val Person.stateWords: String get() = stop?.says?.takeIf { state == AgentState.Flagged } ?: state.words

/** A ticket that is blocked: [why], in its holder's words, and [asks], who or what can settle it. */
data class BlockedTicket(val ticket: String, val title: String, val why: String?, val asks: String?, val assignee: String?, val since: String)

/** An agent who stopped with work in hand and did not say why. [told] is who was told of it; null is their manager. */
data class SilentAgent(val who: String, val ticket: String?, val title: String?, val told: String?, val since: String)

/** How often a reason for stopping was given: in the last 7 days, and in all. */
data class ReasonCount(val reason: String, val week: Int, val total: Int)

/** One week of stopping: how often each reason was given in it, by the reason's words; a reason not given is not there. */
data class StopWeek(val label: String, val counts: Map<String, Int>)

/**
 * Where work is stopped now and why agents stopped. [weeks] are consecutive, the latest last, and count the reasons
 * in [reasons], which stand in the order a chart draws them. [others] is what was written in their own words.
 * [asked] counts the times an agent who stopped with work in hand was asked why, and [unanswered] those not answered.
 */
data class Stoppages(val blocked: List<BlockedTicket>, val silent: List<SilentAgent>, val reasons: List<ReasonCount>, val others: List<ReasonCount>,
                     val weeks: List<StopWeek>, val asked: ReasonCount, val unanswered: ReasonCount) {
    /** Whether a reason was ever given. The counts are shown then, whatever the weeks hold: they may reach back further than the weeks do. */
    val counted: Boolean get() = reasons.any { it.total > 0 || it.week > 0 }

    /** Whether any week has something to draw. */
    val charted: Boolean get() = weeks.any { it.counts.isNotEmpty() }
}

/**
 * Something sent to the reader: [whenAgo] is how long ago and [at] the time itself. One that was [announced] went to
 * many at once. One from [afar] came from another company, and names people and tickets that are not ours to open.
 * [chat] is the chat it came out of, where it came out of one. The company names that chat from its own records, so
 * it is always one of this company's, also where the notice is from afar: a chat with another company is kept here too.
 * [access] is the request for access between companies it is about, where it is about one.
 */
data class Notice(val id: String, val text: String, val whenAgo: String, val at: String, val read: Boolean, val urgent: Boolean = false, val announced: Boolean = false, val afar: Boolean = false, val chat: String? = null,
    val access: String? = null) {
    /** The chat to open from the notice, whatever its words may or may not open. */
    val opens: Address? get() = chat?.let(Address::chat)
}

/** A pool that workers are started from: a role any number can hold for as long as their work lasts. */
data class Pool(val id: String, val title: String)

/** The turn an agent is in. [key] is that turn's alone, and [stopping] says someone has already asked for it to stop. */
data class Turn(val key: String, val of: String, val session: String = "", val turns: Int = 0, val stopping: Boolean = false)

/** A model there is to run on. [key] names its sign; its colour is its maker's. */
data class ModelInfo(val name: String, val key: String, val maker: String, val note: String = "", val old: Boolean = false)

/**
 * One limit of an account: [used] is the percentage used, [elapsed] the percentage of its period gone by.
 * A limit that is an allowance and not a period has no [elapsed], and [resets] may be empty. [part] is how much of
 * it one model used, where that is known.
 */
data class LimitWindow(val label: String, val short: String, val used: Int, val elapsed: Int?, val resets: String, val part: LimitPart? = null) {
    /** Use ahead of the period is a warning; near the end it has failed. Without a period there is nothing to be ahead of. */
    val tone: Tone get() = if (used >= 90) Tone.Failed else if (elapsed != null && used > elapsed) Tone.Waiting else Tone.Working
}

/**
 * The part of a limit that the model called [name] used, in points of that limit: [used] as a whole number that is
 * never more than was used of the limit, and [width] as it was worked out, for drawing.
 */
data class LimitPart(val name: String, val used: Int, val width: Double)

/** What is said of the part of a limit one model used. It is worked out and not told, so it is said as about. */
val LimitWindow.partSays: String? get() = part?.let { "about ${it.used}% by ${it.name}, ${used - it.used}% by other models" }

/** The same as a sentence, for where a limit is written about. */
val LimitWindow.partTold: String? get() = part?.let { "${it.name} used about ${it.used}% of the limit, other models ${used - it.used}%." }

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
 * [stopped] is an agent its provider stopped: it goes on by a plain change, since it cannot write the brief a
 * handover waits for. [goesOn] is its session where that one failed and none is alive to change: what is chosen then
 * goes with the ask to go on, and [account], [model] and [effort] are what that session ran on where that is known.
 * For one that was stopped, [session] is its live session only where the server names that very session as the one
 * stopped: where it names none or another, both are null and nothing can be changed from here.
 */
data class Running(
    val session: String?, val account: String?, val model: String?, val effort: String?,
    val accounts: List<AccountOptions>, val queued: String? = null, val keepsContext: Set<String> = emptySet(),
    val stopped: Boolean = false, val goesOn: String? = null,
) {
    fun option(account: String?, model: String?): ModelOption? = accounts.firstOrNull { it.name == account }?.models?.firstOrNull { it.id == model }

    fun change(account: String?, model: String?, effort: String?): Change {
        val same = account == this.account && model == this.model
        return when {
            same && effort == this.effort -> Change(Change.Kind.None)
            goesOn != null || stopped && !same -> Change(Change.Kind.Kept, "It goes on from where it was stopped, on this model.")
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

/**
 * What a person runs on, gathered for a badge. [effort] is 1 to 4, or 0 when none is set. [account] is null where it is
 * left to a default, and [used] is 0 for an account whose limits are not among those known.
 */
data class RunsOn(val name: String, val key: String, val maker: String, val old: Boolean, val effort: Int, val effortName: String?, val account: String?, val used: Int, val moved: Moved? = null)

enum class AttentionKind(val words: String) { Decision("Decision"), Help("Help"), Chat("Chat"), Failure("Failure"), Stop("Stopped"), Notice("Notice") }

/** Something that waits on the reader. The list of these is ordered by what it costs to leave. */
data class AttentionItem(val kind: AttentionKind, val address: Address, val who: String, val title: String, val detail: String)

data class Decision(val id: String, val from: String, val ticket: String?, val question: String, val choices: List<String>, val blocked: String, val context: String = "")

/** A conversation. [peer] marks one with someone of another company, whose member is written company first: "design:alex". */
data class Chat(val id: String, val title: String, val members: List<String>, val last: String, val unread: Int = 0, val peer: Boolean = false)

/**
 * One post. [afar] marks one written in another company: the people, tickets and pictures it names are that
 * company's, so nothing in it is linked or read from this one.
 */
data class Message(val id: Long, val from: String, val at: String, val text: String, val afar: Boolean = false)

/**
 * A conversation as read: its posts, oldest first. For one with another company, [delivery] says how what was last
 * sent to them fares: "queued" on its way, "failed" not arrived yet, null once it has or where there is nothing to say.
 */
/** A picture to send with a post: its file name and its bytes in base64. Serve takes png, jpeg, gif and webp. */
data class Picture(val name: String, val data: String) {
    companion object {
        /** The most Serve takes with one post, and the most bytes in one of them. */
        const val MOST = 4
        const val MOST_BYTES = 5 * 1024 * 1024
        val KINDS = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/gif" to "gif", "image/webp" to "webp")
    }
}

/**
 * A chat as it stands. For one with another company: [delivery] is what became of what was last sent, [sending] whether
 * more can be written ("open", "apart" while the two companies are not paired, "closed" once theirs would not take the
 * chat), [refused] why theirs would not, [waiting] how many messages still wait to go, and [certain] false for a chat
 * from before companies were paired whose company cannot be told any more. Each is null where the server did not say.
 */
data class Talk(val messages: List<Message> = emptyList(), val peer: Boolean = false, val delivery: String? = null, val about: ChatAbout? = null,
    val sending: String? = null, val refused: String? = null, val waiting: Int? = null, val certain: Boolean? = null)

/** What a chat is besides its posts: its name, what it is meant to settle, who is in it, and once it was concluded, what came of it. */
data class ChatAbout(val title: String, val agenda: String, val tags: List<String>, val members: List<String>, val concluded: Boolean, val summary: String)

data class TicketSummary(val id: String, val title: String, val status: String, val assignee: String?, val project: String, val now: String)

enum class ItemKind(val words: String) { Scope("Scope"), Risk("Risks"), Consideration("Considerations"), Check("Checklist") }
enum class ItemState { Open, Done, Struck }
/** [id] names the item to the company, for changing it. */
data class TicketItem(val kind: ItemKind, val text: String, val state: ItemState = ItemState.Open, val outcome: String? = null, val id: String = "")

/**
 * A place the code of a ticket is in: a pull request, a branch of a repository, or a folder on the server.
 * [id] and [version] name it to the company; a change is refused where someone else changed it since it was read.
 */
data class CodeRef(val id: String, val version: Int, val repo: String? = null, val folder: String? = null, val branch: String? = null, val base: String? = null, val pull: String? = null, val title: String? = null) {
    /** What it is, in a line: its title, else where it is. */
    val words: String get() = title ?: listOfNotNull(pull?.let { PULL_PATH.find(it)?.let { m -> "#" + m.groupValues[1] } } ?: (repo?.replace(Regex("^https://(github\\.com/)?"), "") ?: folder),
        branch?.removePrefix("refs/heads/")).joinToString(" · ")
}
private val PULL_PATH = Regex("/pull/(\\d+)")
data class LogEntry(val at: String, val who: String, val text: String)

/** One part of the prompt an agent is given, under one of its headings. [note] says how long it is. */
data class PromptPart(val title: String, val note: String, val text: String)

/** A memory an agent can read, by its one line. [scope] says whose it is in words, and [from] names that owner to the company. */
data class Memory(val scope: String, val from: String, val key: String, val summary: String)

/**
 * The whole of a memory, with when it last changed and who changed it. [at] is that moment as the company tells it,
 * another each time the memory is changed, and [summary] its one line as it then stood.
 */
data class MemoryText(val text: String, val updated: String, val by: String, val at: String = "", val summary: String = "")

/** Whose memories an agent reads: its own, a role's or a project's. [label] says so in words and [from] names the owner to the company, as a [Memory] does. */
data class MemoryOwner(val label: String, val from: String)

/**
 * What shapes an agent: how it is prompted, in the order it reads the parts, and what it can remember. [owners] are
 * all whose memories it reads, also those that have none yet.
 */
data class AgentContext(val prompt: List<PromptPart>, val memories: List<Memory>, val owners: List<MemoryOwner> = memories.map { MemoryOwner(it.scope, it.from) }.distinct())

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
    /** The ticket this one is part of, and the tickets that are part of it, each with its title and status. */
    val parent: TicketLink? = null,
    val subs: List<TicketLink> = emptyList(),
    /** The review round under way or last finished; null where none has been asked for. */
    val review: ReviewRound? = null,
    /** Where its code is, and whether the reader may say so. */
    val code: List<CodeRef> = emptyList(),
    val mayCode: Boolean = false,
    /** Its kind where it is no plain task, the day it is due as 2026-12-31, and the milestone it counts towards. */
    val kind: String? = null,
    val due: String? = null,
    val milestone: String? = null,
    val label: String? = null,
    val created: String = "",
    val updated: String = "",
    /** The ticket that was being done when this one was found. */
    val from: TicketLink? = null,
    /** The folders on the server it gives whoever works on it. */
    val folders: List<String> = emptyList(),
    val spend: Spend? = null,
    /** Its GitHub issue: the address, and its name as "owner/repo#5". */
    val issue: Pair<String, String>? = null,
    val links: List<Linked> = emptyList(),
    val signedOff: SignOff? = null,
    /** What was run to prove it, newest first. */
    val runs: List<ProofRun> = emptyList(),
) {
    /** Whether the day it is due is before [today], given as 2026-12-31, with the work still to do. */
    fun late(today: String): Boolean = due != null && due < today && summary.status !in setOf("done", "cancelled", "signed off")
}

/** What work has cost: [says] in a few words, [more] the whole of it, a fact to a line. */
data class Spend(val says: String, val more: String)

/** Something a ticket is linked to, by its reference such as "C-5" or "kb:deploy", with why in [note]. */
data class Linked(val ref: String, val title: String, val note: String?)

/** Who signed a ticket off, when and why; [reviewed] where that followed an independent review. Each of [heads] is a pull request's address and the commit it stood at. */
data class SignOff(val by: String, val at: String, val reviewed: Boolean, val reason: String?, val heads: List<Pair<String, String>>)

/**
 * A command that was run as proof on a ticket. [code] is how it ended, 0 for well; [took] is in seconds. [tail] is
 * the end of what it wrote, [cut] where more of it was kept; [proves] is the item it shows to be done.
 */
data class ProofRun(val id: String, val command: String, val code: Int, val folder: String, val by: String, val at: String, val took: Long, val proves: String?, val note: String?, val tail: String, val cut: Boolean, val picture: Boolean) {
    val lasted: String get() = if (took < 60) "$took s" else "${(took + 30) / 60} min"
}

/** Another ticket named on a ticket. */
data class TicketLink(val id: String, val title: String, val status: String)

/** One round of review: [verdict] is "approved", "changes" or "pending". Each finding is one line. */
data class ReviewRound(val round: Int, val reviewer: String, val verdict: String, val at: String, val note: String, val findings: List<String>, val criteria: List<String>)

data class ArticleSummary(val slug: String, val title: String, val tags: List<String>, val updated: String)
/**
 * [body] is Markdown. [version] counts its changes, [by] is who made the last, and one that is [archived] no longer
 * turns up in lists and searches. A company that does not count versions gives none.
 */
data class Article(val summary: ArticleSummary, val body: String, val version: Int? = null, val by: String = "", val archived: Boolean = false)

/** One version of an article in its history: who wrote it, when, and the line they left on what changed. */
data class ArticleVersion(val version: Int, val by: String, val at: String, val note: String)

/** What to write of an article: each part that is to change, and null for what stays. [note] is a line for its history. */
data class ArticleChange(val title: String? = null, val body: String? = null, val tags: List<String>? = null, val note: String? = null)

data class Pull(val id: String, val title: String, val ticket: String?, val state: String, val author: String)

/** What an address stands for, enough to draw a row or a tab for it. */
data class Described(val kind: Address.Kind?, val title: String, val short: String, val subtitle: String? = null, val unread: Int = 0, val person: Person? = null)
