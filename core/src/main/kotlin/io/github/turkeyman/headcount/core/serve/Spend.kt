// What Serve says of cost and of the limits of accounts, as the views of them draw it. Some programs tell money for
// each turn and others only tokens; what is missing is said, and never counted as nothing.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Band
import io.github.turkeyman.headcount.core.model.Bar
import io.github.turkeyman.headcount.core.model.Cost
import io.github.turkeyman.headcount.core.model.CostRow
import io.github.turkeyman.headcount.core.model.CostTable
import io.github.turkeyman.headcount.core.model.Fullness
import io.github.turkeyman.headcount.core.model.LimitPast
import io.github.turkeyman.headcount.core.model.Measured
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val NONE = JsonObject(emptyMap())
private fun JsonObject.child(key: String): JsonObject = this[key] as? JsonObject ?: NONE
private fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.toDoubleOrNull()
private fun JsonObject.int(key: String): Int = num(key)?.toInt() ?: 0

private fun grouped(n: Long): String = String.format(Locale.US, "%,d", n)
private fun plural(n: Int, word: String) = "${grouped(n.toLong())} $word${if (n == 1) "" else "s"}"
private fun fixed(v: Double, places: Int): String = String.format(Locale.US, "%.${places}f", v)

/** Money in a few characters: "$0", "<$0.01", "$3.20", "$1,204". What is not known is said to be. */
internal fun usd(v: Double?): String = when {
    v == null -> "unknown"
    v == 0.0 -> "$0"
    abs(v) < 0.01 -> "<$0.01"
    abs(v) < 100 -> "$" + fixed(v, 2)
    else -> "$" + grouped(v.roundToLong())
}

/** A count in a few characters: "950", "1.2k", "34M", "1.5B". */
internal fun compact(v: Double?): String = when {
    v == null -> "unknown"
    v < 1000 -> v.roundToLong().toString()
    v < 1e6 -> fixed(v / 1e3, if (v < 1e4) 1 else 0) + "k"
    v < 1e9 -> fixed(v / 1e6, if (v < 1e7) 1 else 0) + "M"
    else -> fixed(v / 1e9, 1) + "B"
}

private val TOKENS = listOf("input" to "Input", "output" to "Output", "cache_read" to "From the cache", "cache_write" to "To the cache")
private fun tokenSum(of: (String) -> Double?): Double? = TOKENS.map { of(it.first) }.let { all -> if (all.all { it == null }) null else all.sumOf { it ?: 0.0 } }

private fun about(v: Double?) = if (v == null) "unknown" else "≈ " + usd(v)
/** Money told and money estimated, side by side: they are not the same, so they are not added up. */
private fun apart(told: Double?, guess: Double?) = if (guess == null) usd(told) else if (told == null) about(guess) else "${usd(told)} + ${about(guess)}"
private fun known(vararg sums: Double?): Double? = if (sums.all { it == null }) null else sums.sumOf { it ?: 0.0 }

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private fun instant(at: String): Instant? = try { OffsetDateTime.parse(at).toInstant() } catch (_: Exception) { null }

/** The name of a stretch of time in a chart, in full and short. Those of a day or more begin at midnight UTC, and are named by that day. */
private fun stretch(at: Instant, seconds: Long, zone: ZoneId): Pair<String, String> {
    if (seconds >= 86400) {
        val named = at.atZone(ZoneOffset.UTC).format(DAY)
        return (if (seconds == 86400L) named else "${seconds / 86400} days from $named") to named
    }
    val from = at.atZone(zone)
    return "${from.format(DAY)}, ${from.format(TIME)} to ${at.plusSeconds(seconds).atZone(zone).format(TIME)}" to (if (seconds > 3600) from.format(DAY) else from.format(TIME))
}

/** What `burn` is asked for, by what the cost is of: "all" the company, "P:web", "@riley", "T-12" or "S-7". */
internal fun burnPath(of: String, span: String): String {
    fun enc(text: String) = java.net.URLEncoder.encode(text, "UTF-8")
    val (scope, id) = when {
        of == "all" -> "company" to null
        of.startsWith("P:") -> "project" to of.drop(2)
        of.startsWith("@") -> "staff" to of.drop(1)
        of.startsWith("S-") -> "session" to of
        else -> "ticket" to of
    }
    return "burn?scope=$scope&window=${enc(span)}" + (id?.let { "&id=" + enc(it) } ?: "")
}

private val TABLES = mapOf("project" to ("By project" to "Project"), "staff" to ("By person" to "Person"), "ticket" to ("By ticket" to "Ticket"))
private const val SHOWN = 25   // the most rows Serve gives of a kind

/** What Serve's `burn` gives, as the cost view draws it. */
internal fun costOf(burn: JsonObject, zone: ZoneId): Cost {
    val totals = burn.child("totals")
    val seconds = burn.num("bucket_s")?.toLong() ?: 0
    val claude = totals.child("claude"); val codex = totals.child("codex_estimate"); val agy = totals.child("agy_estimate"); val tokens = totals.child("tokens")
    val scope = burn.child("scope")
    val kind = scope.text("kind")
    val others = totals.list("other_reported")
    val runtimes = others.joinToString(", ") { it.text("runtime") }
    val other = known(*others.map { it.num("usd") }.toTypedArray())
    val turns = totals.int("turns")
    fun part(spent: Int, of: Int) = if (spent < of) ", for $spent of ${plural(of, "turn")}" else ""

    // Whose money Claude's was: spent on a key, covered by a plan, or not known.
    val bases = listOf(claude.child("api_key") to "on an API key", claude.child("signin") to "covered by a plan", claude.child("unknown") to "on an account no longer known")
    val claudeUsd = known(*bases.map { it.first.num("usd") }.toTypedArray())
    val basis = bases.filter { it.first.int("turns") > 0 }.let { parts ->
        if (parts.size == 1) parts[0].second else parts.filter { it.first.num("usd") != null }.joinToString(", ") { "${usd(it.first.num("usd"))} ${it.second}" }
    }.replaceFirstChar { it.uppercase() }.ifEmpty { null }

    val money = listOfNotNull(
        Band("claude", "Claude", usd(claudeUsd), basis).takeIf { claude.int("turns") > 0 },
        Band("codex", "Codex", about(codex.num("usd")), "At API prices" + part(codex.int("covered_turns"), codex.int("turns"))).takeIf { codex.int("turns") > 0 },
        Band("agy", "Antigravity", about(agy.num("usd")), "Its share of the plan" + part(agy.int("estimated_turns"), agy.int("turns"))).takeIf { agy.int("turns") > 0 },
        Band("other", runtimes, usd(other), if (others.size == 1) "As it told it" else "As they told it").takeIf { other != null })
    // What the sum is made of. Money spent, covered by a plan and estimated are three things; a sum of several says so.
    val made = (bases.map { it.first.num("usd") to (if (it.second == "on an API key") "spent on an API key" else it.second) } +
        listOf(codex.num("usd") to "estimated at API prices", agy.num("usd") to "estimated from the plan of Antigravity", other to "told by $runtimes")).filter { it.first != null }.map { it.second }
    val guessed = codex.num("usd") != null || agy.num("usd") != null
    val spent = known(claudeUsd, codex.num("usd"), agy.num("usd"), other)
    val uncounted = turns - tokens.int("counted_turns")

    class Point(val label: String, val short: String, val turns: Int, val unpriced: Int, val money: Map<String, Double?>, val tokens: Map<String, Double?>)
    val points = burn.list("series").map { one ->
        val (label, short) = instant(one.text("t"))?.let { stretch(it, seconds, zone) } ?: (one.text("t") to one.text("t"))
        // One that ran and told nothing is not known; one that did not run is left out.
        val paid = buildMap<String, Double?> {
            known(one.num("claude_api_key_usd"), one.num("claude_signin_usd"), one.num("claude_unknown_usd"))?.let { put("claude", it) }
            if (one.int("codex_turns") > 0) put("codex", one.num("codex_estimate_usd"))
            if (one.int("agy_turns") > 0) put("agy", one.num("agy_estimate_usd"))
            one.num("other_reported_usd")?.let { put("other", it) }
        }
        val used = one.child("tokens")
        Point(label, short, one.int("turns"), one.int("unpriced_turns"), paid, // Tokens that were not told are not known, and are no zero; a zero that was told is one.
            if (one.int("turns") > 0) TOKENS.associate { it.first to used.num(it.first) } else emptyMap())
    }
    fun moneySays(key: String, v: Double?) = if (key == "codex" || key == "agy") about(v) else usd(v)

    return Cost(
        of = scope.text("label").takeIf { kind != "company" && it.isNotEmpty() }, turns = turns,
        opens = Address.ofRef(scope.text("ref"))?.let { to -> when (kind) { "ticket" -> to to "Open the ticket"; "staff" -> to to "Open the chat"; else -> null } },
        money = Measured(if (guessed) about(spent) else usd(spent), if (made.size > 1) "A mixed total: " + made.joinToString(", ") else made.firstOrNull() ?: "No price was told", money,
            points.map { p -> Bar(p.label, p.short, plural(p.turns, "turn") + (if (p.unpriced > 0) ", ${p.unpriced} told no price" else ""), p.money, p.money.mapValues { moneySays(it.key, it.value) }) },
            if (totals.int("unpriced_turns") > 0) "${grouped(totals.int("unpriced_turns").toLong())} of ${plural(turns, "turn")} told no price and could not be estimated, so it cost more than this." else null),
        tokens = Measured(compact(tokenSum { tokens.num(it) }), "tokens", TOKENS.map { (key, name) -> Band(key, name, compact(tokens.num(key))) },
            points.map { p -> Bar(p.label, p.short, plural(p.turns, "turn"), p.tokens, p.tokens.mapValues { compact(it.value) }) },
            if (uncounted > 0) "${grouped(uncounted.toLong())} of ${plural(turns, "turn")} told no tokens, so there were more than this." else null),
        tables = burn.list("breakdowns").filter { it.list("rows").isNotEmpty() && it.text("by") in TABLES }.map { one ->
            val (title, each) = TABLES.getValue(one.text("by"))
            val rows = one.list("rows")
            CostTable(title, each, rows.map { row ->
                CostRow(row.text("label"), row.text("ref").takeIf { it.isNotEmpty() }?.let { Address.cost(it) }, apart(row.num("claude_sdk_usd"), known(row.num("codex_estimate_usd"), row.num("agy_estimate_usd"))),
                    listOfNotNull(row.num("claude_sdk_usd")?.let { "Claude ${usd(it)}" }, "Codex ${about(row.num("codex_estimate_usd"))}".takeIf { row.int("codex_turns") > 0 },
                        "Antigravity ${about(row.num("agy_estimate_usd"))}".takeIf { row.int("agy_turns") > 0 }).takeIf { it.size > 1 }?.joinToString(" · "),
                    compact(row.num("tokens")), row.int("turns"))
            }, if (rows.size >= SHOWN) "The $SHOWN that used the most tokens." else null)
        },
        notes = listOfNotNull(
            "The total adds up money that was spent, that a plan covered and that is estimated, so it is no bill. The parts beside it say how much is of each. In the tables, ≈ is before what is estimated.".takeIf { made.size > 1 },
            "What Claude cost is the estimate of its own program, at API prices. On an API key that is money spent; on a sign-in the plan covers it.".takeIf { claude.int("turns") > 0 },
            "Codex tells its tokens and no price. Its figure is what they would come to at API prices; it is not a bill.".takeIf { codex.int("turns") > 0 },
            "Antigravity tells no price either. Its figure is the part of the plan that was used, where that could be worked out.".takeIf { agy.int("turns") > 0 },
            "A turn counts for the ticket it was on, and for the project that ticket is in now. A turn on no ticket is in no project.".takeIf { kind == "company" || kind == "project" },
            "A turn is counted when it ends. Days are those of UTC.",
            burn.list("unavailable").takeIf { it.isNotEmpty() }?.let { gone -> "Nothing is known of what these accounts cost: ${gone.joinToString(", ") { it.text("account") }}." }))
}

private fun percent(n: Double?) = if (n == null) "unknown" else "${n.roundToLong()}%"

/** When a limit resets, in words: "resets at 14:00", "resets tomorrow at 09:00", "resets 3 Jan at 09:00"; "resetting" once that is past. */
internal fun resetsAt(at: String, now: Instant, zone: ZoneId): String {
    val then = instant(at) ?: return ""
    if (!then.isAfter(now)) return "resetting"
    val day = then.atZone(zone).toLocalDate(); val today = now.atZone(zone).toLocalDate(); val time = then.atZone(zone).format(TIME)
    return if (day == today) "resets at $time" else if (day == today.plusDays(1)) "resets tomorrow at $time" else "resets ${then.atZone(zone).format(DAY)} at $time"
}

/** What ran in a period, in words. Several limits of an account cover the same turns, so these are not added up. */
private fun ranIn(spend: JsonObject): List<String> {
    if (spend.int("turns") == 0) return listOf("0", "", "")
    val api = spend.child("api_estimate"); val plan = spend.child("plan_estimate")
    val untold = spend.int("unknown_cost_turns") - (if (api.num("usd") != null) api.int("covered_turns") else if (plan.num("usd") != null) plan.int("estimated_turns") else 0)
    val cost = apart(spend.num("cost_usd"), api.num("usd") ?: plan.num("usd"))
    return listOf(grouped(spend.int("turns").toLong()), if (untold > 0 && cost != "unknown") "$cost, ${plural(untold, "turn")} unknown" else cost,
        compact(tokenSum { spend.num(when (it) { "input" -> "tokens_in"; "output" -> "tokens_out"; else -> it }) }))
}

private val WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)
private val WHEN_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)
private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/** The history of one account as the view of it draws: each time a limit reset, and how full it was just before. */
internal fun fullnessOf(history: JsonObject, now: Instant, zone: ZoneId): Fullness {
    val gone = history.text("archived").let { it == "true" || it == "1" }
    val plan = history.child("plan_estimate").child("30d")
    return Fullness(history.text("account"), gone,
        if (plan.int("estimated_turns") > 0) "About ${usd(plan.num("usd"))} of its plan was used in the last 30 days, as far as that could be worked out." else null,
        history.list("windows").map { one ->
            val resets = one.list("resets"); val periods = one.int("periods")
            val used = percent(one.num("waste_pct")?.let { 100 - it })
            fun at(reset: JsonObject) = instant(reset.text("detected_at"))?.atZone(zone)
            fun early(reset: JsonObject) = reset.text("timing") == "early"
            LimitPast(one.text("label"),
                now = if (gone) null else listOf("${percent(one.num("used_pct"))} used now", resetsAt(one.text("resets_at"), now, zone)).filter { it.isNotEmpty() }.joinToString(", "),
                usual = when (periods) { 0 -> null; 1 -> "$used used the one time it reset."; else -> "$used used on average when it reset, over ${grouped(periods.toLong())} times." },
                bars = resets.reversed().map { reset ->
                    val v = reset.num("previous_used_pct")
                    Bar(at(reset)?.format(WHEN) ?: reset.text("detected_at"), at(reset)?.format(DAY) ?: "", "It reset before its time".takeIf { early(reset) }, mapOf("used" to v), mapOf("used" to percent(v)))
                },
                rows = resets.map { reset ->
                    listOf((at(reset)?.format(WHEN_YEAR) ?: reset.text("detected_at")) + (if (early(reset)) ", before its time" else ""), percent(reset.num("previous_used_pct"))) +
                        (if (gone) listOf("unknown", "unknown", "unknown") else ranIn(reset.child("spend")))
                },
                months = one.list("months").reversed().map { month ->
                    listOf(try { YearMonth.parse(month.text("month")).format(MONTH) } catch (_: Exception) { month.text("month") }, percent(month.num("waste_pct")?.let { 100 - it }), grouped(month.int("periods").toLong()))
                },
                more = if (periods > resets.size) "The latest ${resets.size} of ${grouped(periods.toLong())} are shown." else null)
        })
}
