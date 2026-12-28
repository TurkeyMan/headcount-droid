package io.github.turkeyman.headcount.core.model

// An agent's session as it ran, gathered to be read as a talk with it: what was typed to it and what it said, what
// it heard and sent in chats, and the steps between, grouped so the words lead.

/**
 * One entry of a session's record as kept: words ([kind] "text", said by [role]), a tool "call" or its "result".
 * A newer server may keep an entry of another kind.
 * [n] tells it apart from every other entry shown. [live] marks an entry of a turn still running, and [cut] one
 * whose text was cut short.
 */
data class RecordEntry(val n: String, val kind: String, val role: String?, val name: String?, val text: String, val live: Boolean = false, val cut: Boolean = false,
    /** Set on an entry that tells of a move to another model by the provider. */
    val moved: Moved? = null)

/**
 * A tool an agent called: what it gave it and what came back. [output] is null until it has. [ofScript] marks a
 * step a script ran, and [ran] counts the steps a script ran, null for a step that is not a script.
 */
data class Step(val n: String, val name: String, val input: String, val output: String?, val about: StepIs, val live: Boolean = false, val cut: Boolean = false,
    val ofScript: Boolean = false, val ran: Int? = null) {
    /** Whether what came back says the step did not do what was asked. */
    val failed: Boolean get() = output != null && (FAILED_END.containsMatchIn(output) || FAILED_START.containsMatchIn(output))
}
private val FAILED_END = Regex("\\[error]\\s*$")
private val FAILED_START = Regex("^(?:error|refused)\\b", RegexOption.IGNORE_CASE)

sealed interface SessionPart {
    val n: String
    val live: Boolean

    /** What the agent was told. [read] is what it holds where the company wrote it; null for words to show as written. */
    data class Told(override val n: String, val text: String, val read: io.github.turkeyman.headcount.core.model.Told?, override val live: Boolean = false) : SessionPart
    /** What the agent said in the session. */
    data class Said(override val n: String, val text: String, override val live: Boolean = false) : SessionPart
    /** That the provider moved the agent to another model, where it happened. */
    data class Moved(override val n: String, val moved: io.github.turkeyman.headcount.core.model.Moved, override val live: Boolean = false) : SessionPart
    /** A step that stands on its own where it was taken: words sent to someone, a line on where the work stands, or the note left on stopping. */
    data class Act(val step: Step) : SessionPart { override val n get() = step.n; override val live get() = step.live }
    /** A stretch of steps, shown as one line until unfolded. */
    data class Steps(override val n: String, val steps: List<Step>, override val live: Boolean = false) : SessionPart {
        /** What the steps were, each kind once with how often, in the order first met: "Read ×3, shell". */
        val names: String get() = steps.groupingBy { it.about.group }.eachCount().entries.joinToString(", ") { (name, times) -> if (times > 1) "$name ×$times" else name }
    }
}

/** Something that has not reached the record: taken by the agent but not yet written down, or still [waiting] for it. */
data class Arriving(val id: String, val item: ToldItem, val waiting: Boolean)

/** Another of an agent's sessions, with a line that says which. */
data class SessionRef(val id: String, val says: String)

/**
 * An agent's session. [total] counts every entry kept, of which [parts] holds the last [shown]. [underWay] is how
 * many earlier entries of a turn still running are left out, or null where no turn is running. [others] lists every
 * session of the agent, the newest first, this one among them.
 */
data class SessionRecord(
    val id: String, val status: String, val turns: Int, val total: Int, val shown: Int, val parts: List<SessionPart>,
    val cost: String? = null, val ticket: String? = null, val model: String? = null, val began: String? = null,
    val underWay: Int? = null, val arriving: List<Arriving> = emptyList(), val arrivingMore: Boolean = false, val others: List<SessionRef> = emptyList(),
) {
    /** The session that came before [id] among those listed, or null where there is none. */
    fun before(id: String): SessionRef? = others.getOrNull(others.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1) ?: -1)
}

/**
 * Entries gathered for reading. Each call is joined to its result and described; words sent to someone, a line on
 * where the work stands and the note left on stopping stand on their own where they were written, unless they
 * failed, as does a move to another model by the provider; each other stretch of steps becomes one group.
 */
fun gathered(entries: List<RecordEntry>): List<SessionPart> {
    // In the order met: an entry of words, or the place of a step among `steps`.
    val order = mutableListOf<Any>()
    val steps = mutableListOf<Step>()
    // The name each step was recorded under, which is none where the record gave none. A result is joined to its call
    // by this, so one with no name is never taken for the result of a tool that is itself called "tool".
    val recorded = mutableListOf<String>()
    for (entry in entries) {
        if (entry.kind == "text" || entry.moved != null) { order += entry; continue }
        // An entry of a kind not known here is a step of its own, called by its kind, with what it says. It is no
        // call's result, whatever name it carries.
        if (entry.kind != "call" && entry.kind != "result") {
            val kind = entry.kind.ifBlank { "entry" }
            order += steps.size
            steps += Step(entry.n, kind, "", entry.text, StepIs.Tool(kind, kind, "", null), entry.live)
            recorded += ""
            continue
        }
        // A record may hold a step with no name, which is shown as "tool".
        val given = entry.name.orEmpty().ifBlank { "" }
        val name = given.ifEmpty { "tool" }
        if (entry.kind == "call") {
            // What a script ran is recorded between the script and its result, so a step met while one is open is of it.
            val script = steps.indexOfLast { it.name == "exec" && it.output == null && it.ran != null }
            if (script >= 0) steps[script] = steps[script].copy(ran = steps[script].ran!! + 1)
            val about = stepOf(name, entry.text)
            order += steps.size
            steps += Step(entry.n, name, entry.text, null, about, entry.live, entry.cut, ofScript = script >= 0, ran = if (name == "exec") 0 else null)
            recorded += given
            continue
        }
        val call = steps.indices.lastOrNull { steps[it].output == null && recorded[it] == given }
        if (call != null) steps[call] = steps[call].copy(output = entry.text)
        else { order += steps.size; steps += Step(entry.n, name, "", entry.text, stepOf(name, ""), entry.live); recorded += given }
    }
    val out = mutableListOf<SessionPart>()
    for (one in order) {
        if (one is RecordEntry) {
            if (one.moved != null) { out += SessionPart.Moved(one.n, one.moved, one.live); continue }
            out += if (one.role == "assistant") SessionPart.Said(one.n, one.text, one.live) else SessionPart.Told(one.n, one.text, toldOf(one.text), one.live)
            continue
        }
        val step = steps[one as Int]
        val apart = step.about is StepIs.Said || step.about is StepIs.Rest || step.about is StepIs.Status
        if (apart && !step.failed) { out += SessionPart.Act(step); continue }
        val last = out.lastOrNull() as? SessionPart.Steps
        if (last != null && last.live == step.live) out[out.lastIndex] = last.copy(steps = last.steps + step)
        else out += SessionPart.Steps(step.n, listOf(step), step.live)
    }
    return out
}
