// What work has cost and how full the limits of an account were, as a chart of columns and the tables under it.
package io.github.turkeyman.headcount.core.model

/** One thing a chart of columns counts, drawn as a band of each column: its name, its sum in words, and what to know of that sum. */
data class Band(val key: String, val label: String, val whole: String? = null, val note: String? = null)

/**
 * One column of a chart: a stretch of time, named in full and in short. A band that is not among [values] did not run
 * in it; one that is there without a number ran and told nothing. [says] is each band's value in words.
 */
data class Bar(val label: String, val short: String, val note: String?, val values: Map<String, Double?>, val says: Map<String, String>) {
    /** How tall the column is: what is known of it, added up. */
    val height: Double get() = values.values.sumOf { it ?: 0.0 }
}

/** A sum with what it is made of, over time. [untold] says what is missing from it, where something is. */
data class Measured(val whole: String, val about: String, val bands: List<Band>, val bars: List<Bar>, val untold: String?)

/** One row of what work cost, by project, person or ticket. [cost] opens the cost of that row alone. */
data class CostRow(val name: String, val cost: Address?, val money: String, val more: String?, val tokens: String, val turns: Int)

/** The rows of one kind; [each] is what a row is. [cut] says that only those which used the most are given. */
data class CostTable(val title: String, val each: String, val rows: List<CostRow>, val cut: String?)

/**
 * What work has cost in a stretch of time: of the whole company where [of] is null, else of the project, person,
 * ticket or session named. [opens] leads to the thing itself. Money and tokens are two readings of the same turns.
 */
data class Cost(val of: String?, val turns: Int, val opens: Pair<Address, String>?, val money: Measured, val tokens: Measured, val tables: List<CostTable>, val notes: List<String>)

/**
 * One limit of an account over time. Each of [bars] is one time it reset, the oldest first, and how full it was just
 * before. [rows] are those resets as a table, the latest first: when, used by then, turns, cost, tokens. [months] are
 * month, used on average, times.
 */
data class LimitPast(val label: String, val now: String?, val usual: String?, val bars: List<Bar>, val rows: List<List<String>>, val months: List<List<String>>, val more: String?)

/**
 * What a view of limits over time shows of the account chosen, and why it is not up to date, if it is not. [of] is the
 * account's name, or "gone:" and the name of one that was deleted. Those deleted are read together, in [gone], and
 * [goneFailed] is why their latest reading failed; [live] and [liveFailed] are the same of the one account that was
 * asked for, [liveOf]. What was read of another account is not shown as this one's.
 */
fun limitsShown(of: String, gone: List<Fullness>?, goneFailed: String?, live: Fullness?, liveOf: String?, liveFailed: String?): Pair<Fullness?, String?> =
    if (of.startsWith("gone:")) gone?.firstOrNull { "gone:" + it.name == of } to goneFailed else live?.takeIf { liveOf == of } to liveFailed

/** How full the limits of one account were each time they reset. One that is [gone] was deleted, and is known by its name alone. */
data class Fullness(val name: String, val gone: Boolean, val plan: String?, val limits: List<LimitPast>)
