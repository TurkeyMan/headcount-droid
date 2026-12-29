package io.github.turkeyman.headcount.core.model

// What an agent was told, read for what it holds. Most of it is notices from the company: a numbered list under a
// heading, with a standing paragraph after it. Each notice is told apart: a message someone posted in a chat, a
// mention in a chat the agent is not in, or anything else (a ticket assigned, a review asked for). The company also
// adds notes of its own in square brackets, such as which group chats hold posts not yet read.

/** One thing an agent was told. [urgent] is true where it was sent as urgent. */
sealed interface ToldItem {
    val urgent: Boolean

    /**
     * A post in a chat: from whom, in which chat and which post of it. [title] is empty for a chat between the two
     * of them. For a mention in a chat the agent is not in, [before] holds the posts before it.
     */
    data class Heard(val from: String, val chat: String, val post: String, val title: String, val text: String,
        val mention: Boolean = false, val before: List<String> = emptyList(), override val urgent: Boolean = false) : ToldItem

    /** Words a person typed into the session itself; [from] is null where nobody is named. */
    data class Typed(val from: String?, val text: String) : ToldItem { override val urgent get() = false }

    /** Any other notice: its first line, the rest, and what it is about ("tickets", "pull", "decision", "chats" or "attention"). */
    data class Notice(val about: String, val text: String, val more: String, override val urgent: Boolean = false) : ToldItem

    /** Group chats holding posts not yet read. */
    data class Unread(val chats: List<UnreadChat>) : ToldItem { override val urgent get() = false }

    /**
     * A handover, which is an act of the company and not words someone said. [what] is "asked" of the agent by [by],
     * to a model or another agent [to], [text] being their note; "cancelled" by [by]; "taken" up from the session
     * [from], [text] being its brief and [waiting] what was waiting for it; or "given" by the agent [from] at the
     * asking of [by], [text] being the brief.
     */
    data class Handover(val what: String, val by: String? = null, val from: String? = null, val to: String? = null, val text: String = "",
        val waiting: String = "", override val urgent: Boolean = false) : ToldItem
}

data class UnreadChat(val chat: String, val title: String, val unread: Int)

/** What was told, in its items, and the whole of it as it was sent. */
data class Told(val items: List<ToldItem>, val raw: String)

private const val HANDLE = "@[a-z0-9][a-z0-9_-]*"
private val HEAD = Regex("^\\[Harness notices(?: arriving while you work)?: \\d+ new]\\s*\\n")
private val TYPED = Regex("^\\[($HANDLE), typing in this session]\\s*\\n")
private val STANDING = Regex("\\n\\s*(?:These are automated notices from the harness|This is how Claude Code surfaces messages)")
// Who posted may be of another company, written with the company first: "@design:alex".
private val POSTED = Regex("^($HANDLE(?::[a-z0-9][a-z0-9_-]*)?) in (C-\\d+):(\\d+) \"([^\"\\n]*)\":\\s*")
private val MENTIONED = Regex("^($HANDLE) mentioned you in (C-\\d+):(\\d+) \"([^\"\\n]*)\"[^\\n]*\\n")
private val SAID = Regex("^($HANDLE): ([\\s\\S]*?)(?=\\nYou may answer once|$)")
private val ARROW = Regex("^→ ", RegexOption.MULTILINE)
private val BEFORE_HEAD = Regex("^The \\d+ messages? before it:\\s*\\n")
private val BEFORE_SPLIT = Regex("\\n(?=\\s*$HANDLE: )")

private val ASKED = Regex("^\\[Handover requested by ($HANDLE)] Hand (?:all )?your work over to ([\\s\\S]*?)\\. (?:Note: ([\\s\\S]*?)\\n)?Write a brief for ")
private val CALLED_OFF = Regex("^\\[Handover cancelled by ($HANDLE)]")
private val TAKEN = Regex("^\\[Handover] You are taking over from your own previous session \\((S-\\d+)\\)[\\s\\S]*?Carry on from where it stands\\.\\s*")
private val GIVEN = Regex("^\\[Handover to you from ($HANDLE), requested by ($HANDLE)]\\s*")
private val WAITING = Regex("\\n\\n\\[Waiting for you when the handover happened]\\n")

private val UNREAD = Regex("(?:^|\\n)\\s*\\[Unread in group chats, not addressed to you: ([\\s\\S]*?)\\. Read them only if they bear on your work[^]]*]")
private val UNREAD_CHAT = Regex("C-(\\d+) \"([\\s\\S]*?)\" \\((\\d+)\\)(?=, C-\\d+ \"|$)")
private val ASIDE = Regex("(?:^|\\n)\\s*\\[((?:Project, worker and session write folders|There are unread announcements|Your session (?:now runs|was moved)|Account \\S+ now signs in|Host])[^]]*)]")
private val NEXT = Regex("\\n\\[(?:Harness notices|$HANDLE, typing in this session)")
private val NUMBERED = Regex("\\n(?=\\d+\\. )")
private val NUMBER = Regex("^\\d+\\. ")

/** The chat a title names when it is between two people, as the other one sees it: "@manu ↔ @steve" from @manu is "". */
private fun titleOf(title: String, from: String): String = if (" ↔ " in title && from in title.split(" ↔ ")) "" else title

private fun handoverOf(text: String): ToldItem.Handover? {
    ASKED.find(text)?.let { asked ->
        val to = asked.groupValues[2].removePrefix("a fresh session of yourself on ").replace(Regex(" \\([^)]*\\)$"), "")
        return ToldItem.Handover("asked", by = asked.groupValues[1], to = to, text = asked.groupValues[3].trim())
    }
    CALLED_OFF.find(text)?.let { return ToldItem.Handover("cancelled", by = it.groupValues[1]) }
    TAKEN.find(text)?.let { taken ->
        val parts = text.substring(taken.value.length).split(WAITING, limit = 2)
        return ToldItem.Handover("taken", from = taken.groupValues[1], text = parts[0].trim(), waiting = parts.getOrElse(1) { "" }.trim())
    }
    GIVEN.find(text)?.let { return ToldItem.Handover("given", from = it.groupValues[1], by = it.groupValues[2], text = text.substring(it.value.length).trim()) }
    return null
}

private val URGENT_MARKS = listOf("(URGENT) ", "(sent at once) ")

/** One notice as the company words it for the agent, with no heading around it. */
fun noticeOf(text: String): ToldItem {
    // The company marks a notice sent as urgent before its words. The mark has had two wordings, and both are read.
    val mark = URGENT_MARKS.firstOrNull { text.startsWith(it) } ?: return worded(text)
    return when (val item = worded(text.removePrefix(mark))) {
        is ToldItem.Heard -> item.copy(urgent = true)
        is ToldItem.Notice -> item.copy(urgent = true)
        is ToldItem.Handover -> item.copy(urgent = true)
        else -> item
    }
}

private fun worded(text: String): ToldItem {
    handoverOf(text)?.let { return it }
    POSTED.find(text)?.let { posted ->
        val (from, chat, post, title) = posted.destructured
        return ToldItem.Heard(from, chat, post, titleOf(title, from), text.substring(posted.value.length).trim())
    }
    MENTIONED.find(text)?.let { mentioned ->
        // The post that mentions the agent is marked with an arrow; those before it are given for what it answers.
        val rest = text.substring(mentioned.value.length)
        val at = ARROW.find(rest)?.range?.first ?: -1
        val said = if (at < 0) null else SAID.find(rest.substring(at + 2))
        if (said != null) return ToldItem.Heard(said.groupValues[1], mentioned.groupValues[2], mentioned.groupValues[3], mentioned.groupValues[4], said.groupValues[2].trim(), mention = true,
            before = rest.substring(0, at).replace(BEFORE_HEAD, "").split(BEFORE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() })
    }
    return notice(text)
}

/** A notice that is not a post: its first line to list it by, the rest behind it, and what it is about for its mark. */
private fun notice(text: String): ToldItem.Notice {
    val lines = text.trim().split("\n")
    val first = lines[0]
    val about = when {
        Regex("\\bPR\\b|/pull/\\d+|pull request", RegexOption.IGNORE_CASE).containsMatchIn(first) -> "pull"
        Regex("\\bT-\\d+\\b|ticket", RegexOption.IGNORE_CASE).containsMatchIn(first) -> "tickets"
        Regex("\\bD-\\d+\\b|decision", RegexOption.IGNORE_CASE).containsMatchIn(first) -> "decision"
        Regex("\\bC-\\d+\\b").containsMatchIn(first) -> "chats"
        else -> "attention"
    }
    return ToldItem.Notice(about, first.trim(), lines.drop(1).joinToString("\n").trim())
}

/**
 * Reads what an agent was told. Gives null where it is not something known, to be shown as it was written. Words
 * with no author, where the company's notes stood beside them, are a [ToldItem.Typed] from nobody.
 */
fun toldOf(raw: String): Told? {
    // The company's own bracketed notes are taken out of what was told, and kept as items.
    var text = raw
    val asides = mutableListOf<ToldItem>()
    UNREAD.find(text)?.let { unread ->
        text = text.replace(unread.value, "")
        asides += ToldItem.Unread(UNREAD_CHAT.findAll(unread.groupValues[1]).map { UnreadChat("C-" + it.groupValues[1], it.groupValues[2], it.groupValues[3].toInt()) }.toList())
    }
    while (true) { val aside = ASIDE.find(text) ?: break; text = text.replace(aside.value, ""); asides += notice(aside.groupValues[1]) }

    val start = text.trimStart()
    handoverOf(start)?.let { return Told(listOf<ToldItem>(it) + asides, raw) }
    TYPED.find(start)?.let { return Told(listOf<ToldItem>(ToldItem.Typed(it.groupValues[1], start.substring(it.value.length).trim())) + asides, raw) }

    // What was told can hold several lists, where more arrived while the first was being read.
    val items = mutableListOf<ToldItem>()
    var rest = text
    var found = false
    while (true) {
        val head = HEAD.find(rest.trimStart()) ?: break
        found = true
        rest = rest.trimStart().substring(head.value.length)
        val end = STANDING.find(rest)
        val list = if (end != null) rest.substring(0, end.range.first) else rest
        rest = if (end != null) rest.substring(end.range.first) else ""
        for (one in list.split(NUMBERED)) { val body = one.replace(NUMBER, ""); if (body.isNotBlank()) items += noticeOf(body) }
        // After the standing paragraph there may be another list, or a person's words.
        val next = NEXT.find(rest) ?: break
        rest = rest.substring(next.range.first + 1)
        val then = TYPED.find(rest)
        if (then != null) { items += ToldItem.Typed(then.groupValues[1], rest.substring(then.value.length).trim()); break }
    }
    if (found) return Told(items + asides, raw)
    if (asides.isEmpty()) return null
    return Told((if (text.isNotBlank()) listOf<ToldItem>(ToldItem.Typed(null, text.trim())) else emptyList()) + asides, raw)
}
