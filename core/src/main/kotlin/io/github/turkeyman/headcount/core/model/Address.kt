package io.github.turkeyman.headcount.core.model

/**
 * The name of one thing that can be opened: "chat/@riley", "chat/C-88", "ticket/T-425", "pr/acme/app#186", "kb/deploy-process",
 * "decision/D-14". It is a plain string so it can be saved, sent in a deep link, and shared with the web client,
 * which uses the same addresses.
 */
@JvmInline
value class Address(val key: String) {
    enum class Kind(val prefix: String) { Chat("chat"), Ticket("ticket"), Pull("pr"), Article("kb"), Decision("decision"), Stopped("stopped"), Cost("cost"), Limits("limits"), Notices("notices") }

    val kind: Kind? get() = Kind.entries.firstOrNull { key.startsWith(it.prefix + "/") }

    /** What follows the kind: "@riley", "T-425", "deploy-process". */
    val id: String get() = key.substringAfter('/', "")

    /** The handle of the person a direct chat is with, or null for anything else. */
    val handle: String? get() = if (kind == Kind.Chat && id.startsWith("@")) id.drop(1) else null

    /** The post of a chat a link names, as in "chat/C-88:412"; null for an address that names the whole of a thing. */
    val post: String? get() = POST.find(id)?.groupValues?.get(1)

    /** The thing itself, without the post a link named in it. */
    val whole: Address get() = if (post == null) this else Address(key.substringBeforeLast(':'))

    override fun toString() = key

    companion object {
        fun chatWith(handle: String) = Address("chat/@$handle")
        fun chat(id: String) = Address("chat/$id")
        fun ticket(id: String) = Address("ticket/$id")
        /** A pull request by what it is known by here, "acme/app#186"; a bare number is the one pull request of that number. */
        fun pull(id: String) = Address("pr/$id")
        fun article(slug: String) = Address("kb/$slug")
        fun decision(id: String) = Address("decision/$id")

        /** Where work is stopped and why agents stopped: one view for the whole company. */
        val stopped = Address("stopped/all")

        /** What work has cost: of "all" the company, a project "P:web", a person "@riley", a ticket "T-12" or a session "S-7". */
        fun cost(of: String = "all") = Address("cost/$of")

        /** How full the limits of the model accounts were each time they reset. */
        val limits = Address("limits/all")

        /** What was sent to the reader. */
        val notices = Address("notices/all")

        /** The address a reference written in text opens: "T-425", "@riley", "C-88", "D-14", "kb:slug" or "#186". Null when it is none of these. */
        fun ofRef(ref: String): Address? = when {
            Regex("@[\\w-]+").matches(ref) -> Address("chat/$ref")
            Regex("T-\\d+").matches(ref) -> ticket(ref)
            Regex("C-\\d+(:\\d+)?").matches(ref) -> chat(ref)
            Regex("D-\\d+").matches(ref) -> decision(ref)
            Regex("kb:[\\w-]+").matches(ref) -> article(ref.drop(3))
            Regex("#\\d+").matches(ref) -> pull(ref.drop(1))
            else -> null
        }
    }
}

/** A stretch of text that is either plain or a reference to something that opens. */
data class TextPart(val text: String, val address: Address? = null)

private val POST = Regex("^C-\\d+:(\\d+)$")

// Someone of another company is written with the company first, "@design:alex". That is one name, and it is no
// reference, since no one here answers to it; it is matched first so that neither half is taken for a local name.
private val REFERENCE = Regex("(?<![\\w/@])(@[a-z0-9][\\w-]*:[a-z0-9][\\w-]*|T-\\d+|C-\\d+:\\d+|C-\\d+|D-\\d+|kb:[\\w-]+|@[a-z][\\w-]*|#\\d+)")

/** Splits text at the references in it, so an interface can make each one something to tap. */
fun splitReferences(text: String): List<TextPart> {
    val parts = mutableListOf<TextPart>()
    var from = 0
    for (match in REFERENCE.findAll(text)) {
        // What is matched but opens nothing stays in the words around it, whole.
        val address = Address.ofRef(match.value) ?: continue
        if (match.range.first > from) parts += TextPart(text.substring(from, match.range.first))
        parts += TextPart(match.value, address)
        from = match.range.last + 1
    }
    if (from < text.length) parts += TextPart(text.substring(from))
    return parts
}
