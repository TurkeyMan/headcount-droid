// The Markdown people and agents write in messages, tickets and articles, read into what an interface draws.
// It covers what is written in practice and nothing else: text that fits no rule here is kept as plain text.
package io.github.turkeyman.headcount.core.model

/** A run of text drawn one way. At most one of [link] (a web address) and [address] (a thing in the company) is set. */
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val link: String? = null, val address: Address? = null)

sealed interface Block {
    data class Heading(val level: Int, val text: List<Span>) : Block
    /** Lines broken where the writer broke them. */
    data class Paragraph(val text: List<Span>) : Block
    /** [marker] is the bullet, the number as written, or a box for a task. [depth] is 0 for an item at the margin. */
    data class Item(val depth: Int, val marker: String, val text: List<Span>) : Block
    data class Code(val text: String) : Block
    data class Quote(val text: List<Span>) : Block
    /** Rows of cells; the first row is the heading. */
    data class Table(val rows: List<List<List<Span>>>) : Block
    /** An image attached to a message, written as "[image A-1: name.png]" on a line of its own. */
    data class Image(val id: String, val name: String) : Block
    data object Rule : Block
}

/** How often [sought] stands in [text]. Case is not minded, and one match ends before the next begins. */
fun occurrences(text: String, sought: String): Int {
    if (sought.isBlank()) return 0
    var count = 0
    var at = text.indexOf(sought, ignoreCase = true)
    while (at >= 0) { count++; at = text.indexOf(sought, at + sought.length, ignoreCase = true) }
    return count
}

/**
 * The stretches of text that [blocks] are drawn as, in the order they are drawn. Each is drawn by itself, so words
 * being looked for are found within one and never across two. A list's bullets and an image's name are not among them.
 */
fun stretches(blocks: List<Block>): List<String> = blocks.flatMap { block ->
    fun said(spans: List<Span>) = spans.joinToString("") { it.text }
    when (block) {
        is Block.Heading -> listOf(said(block.text))
        is Block.Paragraph -> listOf(said(block.text))
        is Block.Item -> listOf(said(block.text))
        is Block.Quote -> listOf(said(block.text))
        is Block.Code -> listOf(block.text)
        // Every row is drawn as wide as the widest, a missing cell as an empty one.
        is Block.Table -> block.rows.maxOfOrNull { it.size }.let { columns -> block.rows.flatMap { cells -> (0 until (columns ?: 0)).map { said(cells.getOrElse(it) { emptyList() }) } } }
        is Block.Image, Block.Rule -> emptyList()
    }
}

/** One place where words being looked for stand: in which of several texts, and which of that text's matches it is, counted from 0. */
data class Match(val item: Int, val nth: Int)

/** Every place [sought] stands in [texts] as they are drawn from Markdown, text by text. */
fun matches(texts: List<String>, sought: String): List<Match> = if (sought.isBlank()) emptyList() else texts.flatMapIndexed { item, text ->
    (0 until stretches(parseMarkdown(text)).sumOf { occurrences(it, sought) }).map { Match(item, it) }
}

private val FENCE = Regex("""^\s*(```|~~~)""")
private val HEADING = Regex("""^(#{1,6})\s+(.*?)\s*#*$""")
private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val ITEM = Regex("""^(\s*)([-*+]|\d+[.)])\s+(.*)$""")
private val TASK = Regex("""^\[([ xX])]\s+(.*)$""")
private val QUOTE = Regex("""^\s*>\s?(.*)$""")
private val IMAGE = Regex("""^\s*\[image (A-\d+)(?::\s*([^\]]*))?]\s*$""")
private val DIVIDER = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$""")

fun parseMarkdown(text: String): List<Block> {
    val lines = text.replace("\r", "").split('\n')
    val blocks = mutableListOf<Block>()
    val paragraph = mutableListOf<String>()
    fun flush() { if (paragraph.isNotEmpty()) { blocks += Block.Paragraph(parseInline(paragraph.joinToString("\n"))); paragraph.clear() } }
    fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { parseInline(it.trim()) }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val fence = FENCE.find(line)
        if (fence != null) {
            flush()
            val end = (i + 1 until lines.size).firstOrNull { lines[it].trim().startsWith(fence.groupValues[1]) } ?: lines.size
            blocks += Block.Code(lines.subList(i + 1, end).joinToString("\n"))
            i = end + 1
            continue
        }
        val item = ITEM.find(line)
        when {
            line.isBlank() -> flush()
            HEADING.matches(line) -> { flush(); HEADING.find(line)!!.let { blocks += Block.Heading(it.groupValues[1].length, parseInline(it.groupValues[2])) } }
            RULE.matches(line) -> { flush(); blocks += Block.Rule }
            IMAGE.matches(line) -> { flush(); IMAGE.find(line)!!.let { blocks += Block.Image(it.groupValues[1], it.groupValues[2]) } }
            line.contains('|') && i + 1 < lines.size && lines[i + 1].contains('-') && DIVIDER.matches(lines[i + 1]) -> {
                flush()
                var end = i + 2
                while (end < lines.size && lines[end].contains('|') && lines[end].isNotBlank()) end++
                blocks += Block.Table(listOf(cells(line)) + lines.subList(i + 2, end).map(::cells))
                i = end
                continue
            }
            item != null -> {
                flush()
                val task = TASK.find(item.groupValues[3])
                val marker = when { task != null -> if (task.groupValues[1] == " ") "☐" else "☑"; item.groupValues[2][0].isDigit() -> item.groupValues[2]; else -> "•" }
                val body = StringBuilder(task?.groupValues?.get(2) ?: item.groupValues[3])
                // Lines set in under an item belong to it.
                while (i + 1 < lines.size && lines[i + 1].isNotBlank() && lines[i + 1].startsWith(" ") && ITEM.find(lines[i + 1]) == null && FENCE.find(lines[i + 1]) == null) body.append('\n').append(lines[++i].trim())
                blocks += Block.Item(item.groupValues[1].replace("\t", "  ").length / 2, marker, parseInline(body.toString()))
            }
            QUOTE.matches(line) -> {
                flush()
                var end = i
                while (end < lines.size && QUOTE.matches(lines[end])) end++
                blocks += Block.Quote(parseInline(lines.subList(i, end).joinToString("\n") { QUOTE.find(it)!!.groupValues[1] }))
                i = end
                continue
            }
            else -> paragraph += line
        }
        i++
    }
    flush()
    return blocks
}

// In order: code, a link with its words, a bare web address, bold italic, bold, italic. An underscore inside a word is never italic.
private val INLINE = Regex(
    """`([^`\n]+)`""" +
        """|\[([^\]\n]+)]\(([^)\s]+)\)""" +
        """|(https?://[^\s<>"]*[^\s<>".,;:!?)\]])""" +
        """|\*\*\*(?!\s)(.+?)(?<!\s)\*\*\*""" +
        """|\*\*(?!\s)(.+?)(?<!\s)\*\*|__(?!\s)(.+?)(?<!\s)__""" +
        """|(?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?![\w*])|(?<![\w_])_(?![\s_])(.+?)(?<![\s_])_(?![\w_])""",
    RegexOption.DOT_MATCHES_ALL,
)

fun parseInline(text: String, bold: Boolean = false, italic: Boolean = false): List<Span> {
    val spans = mutableListOf<Span>()
    fun plain(part: String) { for (piece in splitReferences(part)) if (piece.text.isNotEmpty()) spans += Span(piece.text, bold, italic, address = piece.address) }
    var at = 0
    for (found in INLINE.findAll(text)) {
        if (found.range.first > at) plain(text.substring(at, found.range.first))
        val g = found.groupValues
        when {
            g[1].isNotEmpty() -> spans += Span(g[1], bold, italic, code = true)
            g[2].isNotEmpty() -> spans += Span(g[2], bold, italic, link = g[3])
            g[4].isNotEmpty() -> spans += Span(g[4], bold, italic, link = g[4])
            g[5].isNotEmpty() -> spans += parseInline(g[5], true, true)
            g[6].isNotEmpty() || g[7].isNotEmpty() -> spans += parseInline(g[6] + g[7], true, italic)
            else -> spans += parseInline(g[8] + g[9], bold, true)
        }
        at = found.range.last + 1
    }
    if (at < text.length) plain(text.substring(at))
    return spans
}
