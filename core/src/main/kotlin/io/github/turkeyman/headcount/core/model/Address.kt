package io.github.turkeyman.headcount.core.model

/**
 * The name of one thing that can be opened: "chat/@riley", "chat/C-88", "ticket/T-425", "pr/186", "kb/deploy-process",
 * "decision/D-14". It is a plain string so it can be saved, sent in a deep link, and shared with the web client,
 * which uses the same addresses.
 */
@JvmInline
value class Address(val key: String) {
    enum class Kind(val prefix: String) { Chat("chat"), Ticket("ticket"), Pull("pr"), Article("kb"), Decision("decision") }

    val kind: Kind? get() = Kind.entries.firstOrNull { key.startsWith(it.prefix + "/") }

    /** What follows the kind: "@riley", "T-425", "deploy-process". */
    val id: String get() = key.substringAfter('/', "")

    /** The handle of the person a direct chat is with, or null for anything else. */
    val handle: String? get() = if (kind == Kind.Chat && id.startsWith("@")) id.drop(1) else null

    override fun toString() = key

    companion object {
        fun chatWith(handle: String) = Address("chat/@$handle")
        fun chat(id: String) = Address("chat/$id")
        fun ticket(id: String) = Address("ticket/$id")
        fun pull(number: String) = Address("pr/$number")
        fun article(slug: String) = Address("kb/$slug")
        fun decision(id: String) = Address("decision/$id")

        /** The address a reference written in text opens: "T-425", "@riley", "C-88", "D-14", "kb:slug" or "#186". Null when it is none of these. */
        fun ofRef(ref: String): Address? = when {
            Regex("@[\\w-]+").matches(ref) -> Address("chat/$ref")
            Regex("T-\\d+").matches(ref) -> ticket(ref)
            Regex("C-\\d+").matches(ref) -> chat(ref)
            Regex("D-\\d+").matches(ref) -> decision(ref)
            Regex("kb:[\\w-]+").matches(ref) -> article(ref.drop(3))
            Regex("#\\d+").matches(ref) -> pull(ref.drop(1))
            else -> null
        }
    }
}

/** A stretch of text that is either plain or a reference to something that opens. */
data class TextPart(val text: String, val address: Address? = null)

private val REFERENCE = Regex("(?<![\\w/])(T-\\d+|C-\\d+|D-\\d+|kb:[\\w-]+|@[a-z][\\w-]*|#\\d+)")

/** Splits text at the references in it, so an interface can make each one something to tap. */
fun splitReferences(text: String): List<TextPart> {
    val parts = mutableListOf<TextPart>()
    var from = 0
    for (match in REFERENCE.findAll(text)) {
        val address = Address.ofRef(match.value) ?: continue
        if (match.range.first > from) parts += TextPart(text.substring(from, match.range.first))
        parts += TextPart(match.value, address)
        from = match.range.last + 1
    }
    if (from < text.length) parts += TextPart(text.substring(from))
    return parts
}
