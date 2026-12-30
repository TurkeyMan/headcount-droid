// Settings, described so that an interface can draw any page of them the same way. A page says what it shows; it
// does not say how. The web client lays the same pages out as wide tables on a desk; a phone draws a table's row as
// a card with its facts under its name.
package io.github.turkeyman.headcount.core.settings

import kotlinx.coroutines.flow.StateFlow

/**
 * One page of settings. [scope] says whose they are: "Personal", "Company" or "Server". [load] reads what the page
 * shows; it is asked again after anything on the page is changed, so what Serve made of the change is what is seen.
 * While something on the page is under way, [again] says after how many milliseconds to read it again unasked; null when nothing is.
 * [news] is what the page has to tell without being opened, where it has such a thing.
 */
class SettingsPage(val id: String, val scope: String, val title: String, val about: String, val again: () -> Long? = { null }, val news: News? = null, val load: suspend () -> List<Section>)

/**
 * What a page has to tell without being opened: [says] holds a line, or null while there is nothing to tell. [look]
 * reads it again, and is to be asked as the pages are listed and every [every] milliseconds after.
 */
class News(val every: Long, val says: StateFlow<String?>, val look: suspend () -> Unit)

/** A part of a page under a heading of its own; a page of one part needs no heading. */
data class Section(val title: String = "", val about: String = "", val fields: List<Field>)

sealed interface Field {
    /**
     * Something to read: what it is and what it stands at, with where that comes from in [note]. One to [copy] is a
     * text to hand to someone, shown in full with a way to copy it; where it is [secret] too, whoever holds it can
     * act by it, so it is kept from what the phone shows of what was copied.
     */
    data class Info(val label: String, val value: String, val note: String = "", val copy: Boolean = false, val secret: Boolean = false) : Field

    /**
     * A list of things of one kind. Each [RowAction] is offered for every row, and [add] makes a new one; [more] are
     * other ways to add one. Where a thing has settings of its own, [page] gives the page for it, opened from its row.
     */
    class Table(val label: String, val rows: List<Row>, val actions: List<RowAction> = emptyList(), val add: Form? = null, val empty: String = "None.",
        val page: ((Row) -> SettingsPage)? = null, val more: List<Form> = emptyList()) : Field {
        /** What can be done to [row], as not everything is for every row. */
        fun can(row: Row): List<RowAction> = actions.filter { it.only(row) }

        /**
         * The action called [label] where it can be done to [row] as the table now stands, or null. A question that was
         * open while the table was read again is asked on only where this still gives its action.
         */
        fun asked(row: Row, label: String?): RowAction? = can(row).firstOrNull { it.label == label }
    }

    /**
     * Something to do at once, said by [label]; [help] says what it does. One with [confirm] asks first, in those words.
     * Where what is asked depends on how things stand at that moment, [asks] gives the words when the person is asked,
     * and [confirm] is not shown. One that [leaves] does away with what the page shows, so the page is left once it is done.
     */
    class Action(val label: String, val help: String = "", val danger: Boolean = false, val confirm: String? = null, val asks: (suspend () -> String)? = null, val leaves: Boolean = false, val run: suspend () -> Unit) : Field

    /**
     * Values to fill in and send. [run] is given what was filled in, by the key of each input, and throws with the
     * reason where the change is refused. What it gives back is shown once, in full, until the page is left: for
     * something that cannot be read again, such as a new token. Null where there is nothing to show.
     *
     * What is seldom filled in stands in [folds], each behind a line that unfolds. [other] is something else to do
     * in place of sending the form, such as removing what the form changes.
     *
     * A form that is [shut] makes something new, and stays behind a button of its name until it is asked for, as one
     * that adds to a table does. Where what it makes has a page of its own, [opens] gives that page from what was
     * sent, and it is opened once the thing is made.
     */
    class Form(val label: String, val inputs: List<Input>, val submit: String = "Save", val about: String = "", val folds: List<Fold> = emptyList(), val other: Action? = null,
        val shut: Boolean = false, val opens: ((Map<String, String>) -> SettingsPage)? = null,
        val run: suspend (Map<String, String>) -> String?) : Field {
        /** Every input, folded or not. */
        val all: List<Input> get() = inputs + folds.flatMap { it.inputs }

        /** Those of [values] that are no longer what the form opened with. */
        fun changed(values: Map<String, String>): Map<String, String> = all.filter { (values[it.key] ?: it.start) != it.start }.associate { it.key to values.getValue(it.key) }
    }
}

/** Inputs of a form that stay out of sight until their [title] is tapped. */
class Fold(val title: String, val inputs: List<Input>)

/** One thing in a table: its name, and what else there is to know of it, a fact to a line. */
data class Row(val id: String, val title: String, val lines: List<String> = emptyList())

/**
 * Something to do to a row. One with [confirm] asks first, in those words; where the question names the row, [asks]
 * gives it for that row. One that is not for every row says in [only] which it is offered for.
 */
class RowAction(val label: String, val danger: Boolean = false, val confirm: String? = null, val only: (Row) -> Boolean = { true }, val asks: ((Row) -> String)? = null, val run: suspend (Row) -> Unit) {
    /** What is asked before this is done to [row], or null where it is done at once. */
    fun question(row: Row): String? = asks?.invoke(row) ?: confirm
}

sealed interface Input {
    val key: String
    val label: String
    val help: String

    /** What the input holds when its form opens, as it is sent. */
    val start: String get() = when (this) { is Text -> value; is Choice -> value; is Many -> value; is Toggle -> value.toString() }

    /** Words. [secret] hides them as they are typed; [long] gives room for several lines; where [max] is given, no more letters than that are taken. */
    data class Text(override val key: String, override val label: String, override val help: String = "", val value: String = "", val secret: Boolean = false, val long: Boolean = false, val max: Int = 0) : Input

    /** One of several, each a value and the words shown for it. */
    data class Choice(override val key: String, override val label: String, val options: List<Pair<String, String>>, val value: String = "", override val help: String = "") : Input

    /** Any number of several, each a value and the words shown for it. Sent as the chosen values with commas between them. */
    data class Many(override val key: String, override val label: String, val options: List<Pair<String, String>>, override val help: String = "", val value: String = "") : Input

    /** On or off; sent as "true" or "false". */
    data class Toggle(override val key: String, override val label: String, override val help: String = "", val value: Boolean = false) : Input
}
