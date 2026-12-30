package io.github.turkeyman.headcount.core.model

// Finding words in a session. A session is drawn in rows of many kinds, most of them behind folds, so what can be
// found is listed here: the words of the record, each stretch as it is drawn and in the order drawn. The view draws
// its words from this list, so what is counted and what is marked are the same. The view's own labels and the lines
// that stand for something folded are not in it, and are not found.

/** Words longer than this are folded to their first line. */
const val LONG_WORDS = 1500

/** [text], cut short after [most] characters with a line that says how much was left out. */
fun clipped(text: String, most: Int = 6000): String = if (text.length > most) text.take(most) + "\n… ${text.length - most} more characters" else text

/**
 * One stretch of a row's words as drawn. [key] tells it apart from the others of its row, [folds] are what must be
 * unfolded for it to be seen, outermost first, and [markdown] says it is drawn as Markdown and not as written.
 */
data class Drawn(val key: String, val text: String, val folds: List<String> = emptyList(), val markdown: Boolean = false) {
    private val said: List<String> by lazy { if (markdown) stretches(parseMarkdown(text)) else listOf(text) }
    /** How often [sought] stands in it as drawn. */
    fun holds(sought: String): Int = said.sumOf { occurrences(it, sought) }
}

/** A place where the words looked for stand: match number [nth] of the stretch [key] in the row [row], seen once [folds] are unfolded. */
data class Found(val row: String, val key: String, val nth: Int, val folds: List<String>)

/** Every place [sought] stands in [rows], each a row's name and its words, in the order drawn. */
fun foundIn(rows: List<Pair<String, List<Drawn>>>, sought: String): List<Found> =
    if (sought.isBlank()) emptyList() else rows.flatMap { (row, words) -> words.flatMap { one -> List(one.holds(sought)) { Found(row, one.key, it, one.folds) } } }

/** Words that may be long: whole where short, and behind [fold] where not. */
private fun words(key: String, text: String, fold: String, within: List<String>): Drawn =
    if (text.length <= LONG_WORDS) Drawn(key, text, within, true) else Drawn(key, clipped(text, 20000), within + fold, true)

/** The words of one part of a session. [prefix] goes before the part's number in the name of every fold, as the view names them. */
fun SessionPart.drawn(prefix: String): List<Drawn> = when (this) {
    is SessionPart.Said -> listOf(Drawn("said", text, markdown = true))
    is SessionPart.Told -> read.let { read -> if (read == null) listOf(words("typed", text, "told:$prefix$n", emptyList())) else read.drawn(prefix + n) }
    is SessionPart.Moved -> listOfNotNull(Drawn("moved", moved.says), moved.detail?.let { Drawn("detail", it) })
    is SessionPart.Act -> when (val about = step.about) {
        is StepIs.Said -> listOf(Drawn("sent", about.text, markdown = true))
        is StepIs.Status -> listOf(Drawn("status", about.text + if (about.why.isNotEmpty()) "  ${about.why}" else ""))
        is StepIs.Rest -> if (about.text.isEmpty()) emptyList() else listOf(Drawn("rest", about.text))
        else -> step.drawn(prefix, emptyList())
    }
    is SessionPart.Steps -> steps.flatMap { it.drawn(prefix, listOf("steps:$prefix$n")) }
}

/** What was told: posts and typed words where they stand, and every other notice in one folded list where the first of them came, with the whole as it was sent after them. */
private fun Told.drawn(n: String): List<Drawn> = buildList {
    val rows = items.withIndex().filter { it.value is ToldItem.Notice || it.value is ToldItem.Unread }
    val notices = listOf("notices:$n")
    items.forEachIndexed { at, item ->
        when (item) {
            is ToldItem.Handover -> addAll(item.drawn("$at", "handover:$n:$at", emptyList()))
            is ToldItem.Heard -> addAll(item.drawn("$at", "$n:$at", emptyList()))
            is ToldItem.Typed -> addAll(item.drawn("$at", "typed:$n:$at", emptyList()))
            else -> if (at == rows.first().index) {
                for ((index, row) in rows) addAll(row.drawn("$index", "notice:$n:$index", notices))
                add(Drawn("raw", clipped(raw), notices + "raw:$n"))
            }
        }
    }
}

/** The words of one thing told. [id] goes before the name of each stretch, and [fold] is what the view names its folds by. */
private fun ToldItem.drawn(id: String, fold: String, within: List<String>): List<Drawn> = when (this) {
    is ToldItem.Typed -> listOf(words("$id:typed", text, fold, within))
    is ToldItem.Heard -> before.mapIndexed { i, line -> Drawn("$id:before:$i", line, within + "before:$fold") } + words("$id:heard", text, "heard:$fold", within)
    is ToldItem.Handover -> listOfNotNull(
        if (text.isEmpty()) null else words("$id:handover", text, fold, within),
        if (waiting.isEmpty()) null else Drawn("$id:waiting", clipped(waiting, 20000), within + "$fold:waiting", true))
    is ToldItem.Notice -> listOfNotNull(Drawn("$id:notice", text, within), if (more.isEmpty()) null else Drawn("$id:more", clipped(more, 4000), within + fold))
    is ToldItem.Unread -> chats.mapIndexed { i, chat -> Drawn("$id:unread:$i", chat.title, within) }
}

/** What a step was given and what came back, both behind the step's own fold. */
private fun Step.drawn(prefix: String, within: List<String>): List<Drawn> = buildList {
    val folds = within + "step:$prefix$n"
    fun block(key: String, text: String) { add(Drawn("$n:$key", clipped(text), folds)) }
    fun fields(fields: List<StepField>) = fields.forEachIndexed { i, field -> add(Drawn("$n:field:$i", clipped(field.value, 3000), folds)) }
    when (val about = about) {
        is StepIs.Shell -> block("in", about.command)
        is StepIs.File -> { about.paths.forEachIndexed { i, path -> add(Drawn("$n:path:$i", path, folds)) }; if (about.patch.isNotEmpty()) block("in", about.patch) }
        is StepIs.Headcount -> fields(about.fields)
        is StepIs.Script -> block("in", about.code)
        is StepIs.Said -> block("in", about.text)
        is StepIs.Rest -> block("in", about.text)
        is StepIs.Status -> block("in", about.text)
        is StepIs.Tool -> { val named = about.fields; if (!named.isNullOrEmpty()) fields(named) else if (input.isNotEmpty()) block("in", input) }
    }
    output?.takeIf { it.isNotEmpty() }?.let { block("out", it) }
}

/**
 * The words of what has not reached the record: what was taken first, then what waits. The first [shown] of those
 * waiting stand in sight and the rest are behind one fold.
 */
fun SessionRecord.arrivingDrawn(shown: Int): List<Drawn> {
    val (waiting, taken) = arriving.partition { it.waiting }
    fun of(one: Arriving, within: List<String>) = if (one.item is ToldItem.Unread) emptyList() else one.item.drawn(one.id, "arriving:$id/${one.id}", within)
    return taken.flatMap { of(it, emptyList()) } + waiting.take(shown).flatMap { of(it, emptyList()) } + waiting.drop(shown).flatMap { of(it, listOf("arriving:$id/rest")) }
}
