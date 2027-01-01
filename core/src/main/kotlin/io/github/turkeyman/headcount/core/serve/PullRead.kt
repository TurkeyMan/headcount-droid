package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.model.PullAbout
import io.github.turkeyman.headcount.core.model.PullCheck
import io.github.turkeyman.headcount.core.model.PullRefused
import io.github.turkeyman.headcount.core.model.PullSaid
import io.github.turkeyman.headcount.core.model.PullTalk
import io.github.turkeyman.headcount.core.model.PullTold
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// A pull request as the server tells of it. Every word in its answers comes from GitHub: names and bodies are kept as
// text, and an address is kept only where it is an https one.

/** One of the server's answers about a pull request: what it gave, or why it gave nothing. */
sealed interface PullAnswer {
    data class Value(val value: JsonElement) : PullAnswer
    data class Refused(val why: String) : PullAnswer
}

private fun JsonObject.word(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
private fun JsonObject.number(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
private fun JsonObject.yes(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()
private fun JsonObject.given(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
private fun JsonObject.each(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.names(key: String): List<String> = (this[key] as? JsonArray).orEmpty().map { one ->
    when (one) { is JsonPrimitive -> one.takeIf { it.isString }?.content.orEmpty(); is JsonObject -> one.word("name").ifEmpty { one.word("login") }; else -> "" } }.filter { it.isNotEmpty() }
private fun https(address: String): String? = address.takeIf { it.startsWith("https://") }

/** Whether an answer is a server saying it has no such thing to ask, as one from before it had. */
fun lacksPulls(error: Throwable): Boolean = Regex("^No such tool\\b", RegexOption.IGNORE_CASE).containsMatchIn(error.message.orEmpty())

/**
 * A read of GitHub, followed to its end. The server does not keep the phone waiting: it answers with a status of
 * pending and the number of a read it has begun, and [how] asks how that one went. It is asked about once a second, for
 * a minute and a half at most: the server gives a read half a minute, and it may first wait behind others. After that
 * the last answer stands, still pending.
 */
suspend fun followed(first: JsonElement, every: Long = 1000, within: Long = 90_000, wait: suspend (Long) -> Unit = { delay(it) }, now: () -> Long = System::currentTimeMillis, how: suspend (Int) -> JsonElement): JsonElement {
    var value = first
    val operation = (first as? JsonObject)?.number("operation") ?: return first
    val until = now() + within
    var asked = 0
    while ((value as? JsonObject)?.word("status") == "pending" && now() < until) {
        wait(if (asked++ > 0) every else every / 2)
        value = how(operation)
    }
    return value
}

/** One of the server's answers as [pullTold] takes it. A read of GitHub that failed, or that never finished, comes as an answer too, with a status saying so: neither tells anything. */
fun answered(value: JsonElement): PullAnswer = when ((value as? JsonObject)?.word("status")) {
    "failed" -> PullAnswer.Refused((value as JsonObject).word("error").ifEmpty { "GitHub did not answer." })
    "pending" -> PullAnswer.Refused("GitHub took too long to answer. Read again in a moment.")
    else -> PullAnswer.Value(value)
}

/** The state a pull request is in, from what GitHub says of it now. */
private fun stateOf(pull: JsonObject?, checks: List<PullCheck>?): String? {
    if (pull == null) return null
    val state = pull.word("state").lowercase()
    return when {
        pull.given("merged_at") || pull.yes("merged") == true || state == "merged" -> "merged"
        state == "closed" -> "closed"
        state != "open" -> null
        pull.yes("draft") == true -> "draft"
        checks?.any { it.state == "failed" } == true -> "failed"
        else -> "open"
    }
}

private val CONCLUDED = mapOf("success" to "passed", "failure" to "failed", "timed_out" to "failed", "startup_failure" to "failed", "cancelled" to "cancelled", "skipped" to "skipped", "neutral" to "neutral",
    "action_required" to "waits for someone", "stale" to "out of date")
private fun checkOf(run: JsonObject): PullCheck {
    val status = run.word("status")
    val concluded = run.word("conclusion")
    return PullCheck(run.word("workflow").ifEmpty { run.word("name") }.ifEmpty { "Checks" },
        if (status == "completed" || concluded.isNotEmpty()) CONCLUDED[concluded] ?: concluded.replace('_', ' ').ifEmpty { "done" } else if (status == "in_progress") "running" else "waiting",
        https(run.word("url")))
}

private val REVIEWED = mapOf("APPROVED" to "approved", "CHANGES_REQUESTED" to "asked for changes", "COMMENTED" to "commented", "DISMISSED" to "dismissed")

/**
 * What a pull request's view shows, from the server's three answers: what GitHub says of it ([about]), the runs of
 * checks on its head ([checks]) and the reviews and comments the server has kept ([talk]). Each is null where the
 * server has no such thing to ask. [ago] says a time as how long ago it was.
 */
fun pullTold(about: PullAnswer?, checks: PullAnswer?, talk: PullAnswer?, ago: (String) -> String): PullTold {
    fun given(answer: PullAnswer?) = (answer as? PullAnswer.Value)?.value as? JsonObject
    fun refused(answer: PullAnswer?) = (answer as? PullAnswer.Refused)?.why
    fun time(at: String) = at.ifEmpty { null }?.let(ago)
    val pull = given(about)?.get("pull_request") as? JsonObject
    val ran = (given(checks)?.get("runs") as? JsonArray)?.filterIsInstance<JsonObject>()?.map(::checkOf)
    val heard = given(talk)
    val threads = heard?.each("threads").orEmpty().flatMap { thread -> (thread["comment_ids"] as? JsonArray).orEmpty().map { it.toString() to thread } }.toMap()
    fun said(item: JsonObject, verdict: String? = null, where: String? = null, settled: Boolean? = null) =
        item.word("created_at") to PullSaid(item.word("author").ifEmpty { "someone" }, item.word("body"), time(item.word("created_at")), https(item.word("url")), item.yes("posted_by_headcount") == true, verdict, where, settled)
    return PullTold(
        state = stateOf(pull, ran) ?: stateOf(given(checks)?.get("pull_request") as? JsonObject, ran),
        about = pull?.let {
            PullAbout(it.word("title"), it.word("author"), it.word("body"), it.word("head_branch"), it.word("base"), it.yes("mergeable")?.not(),
                it.number("commits"), it.number("changed_files"), it.number("additions"), it.number("deletions"), it.names("labels"), it.names("requested_reviewers"),
                time(it.word("merged_at")), it.word("merged_by"))
        },
        checks = ran,
        talk = heard?.let {
            PullTalk(
                // An empty "commented" review only wraps comments on lines, which are listed themselves; a pending one is its writer's draft.
                reviews = it.each("reviews").filter { review -> REVIEWED.containsKey(review.word("state")) && (review.word("state") != "COMMENTED" || review.word("body").isNotBlank()) }
                    .map { review -> said(review, verdict = REVIEWED[review.word("state")]).second },
                comments = (it.each("conversation").map { comment -> said(comment) } + it.each("inline").map { comment ->
                    said(comment, where = comment.word("path").ifEmpty { null }?.let { path -> path + (comment.number("line")?.takeIf { line -> line != 0 }?.let { line -> ":$line" } ?: "") },
                        settled = threads[comment["comment_id"].toString()]?.yes("is_resolved"))
                }).sortedBy { (at) -> at }.map { (_, one) -> one })
        },
        refused = PullRefused(refused(about), refused(checks), refused(talk)),
    )
}
