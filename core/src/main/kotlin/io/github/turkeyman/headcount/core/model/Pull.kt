package io.github.turkeyman.headcount.core.model

/**
 * A pull request as the lists tell of it. [id] is what it is known by here (see [pullId]), [label] what the server calls
 * it, and [state] one of draft, open, failed, merged, closed and unknown. [read] says how long ago GitHub was last read
 * of its state, where that is known. [titled] is set once GitHub itself gave the title, which then stays over one a
 * ticket noted.
 */
data class Pull(val id: String, val url: String?, val label: String, val title: String, val state: String, val ticket: String? = null, val read: String? = null, val titled: Boolean = false) {
    /** Its repository as "owner/name", where its name says one. */
    val repo: String? get() = pullName(id)?.first
    /** Its number in that repository. */
    val number: String? get() = pullName(id)?.second ?: id.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
}

private val PULL_ADDRESS = Regex("^https://github\\.com/([^/\\s]+)/([^/\\s]+)/pull/(\\d+)/?$")
private val PULL_NAME = Regex("^([^/\\s]+/[^/\\s#]+)#(\\d+)$")

/**
 * What a pull request is known by here, from its address: "owner/name#12". Two of the same number in two repositories
 * are two pull requests. An address that is no pull request's is its own name.
 */
fun pullId(url: String): String = PULL_ADDRESS.find(url)?.let { "${it.groupValues[1]}/${it.groupValues[2]}#${it.groupValues[3]}" } ?: url

/** The repository and number in such a name, as "owner/name" and "12"; null for any other name. */
fun pullName(id: String): Pair<String, String>? = PULL_NAME.find(id)?.let { it.groupValues[1] to it.groupValues[2] }

/** What to call it where the server gave no name: the repository's own name and the number. */
fun pullLabel(id: String): String = pullName(id)?.let { (repo, number) -> "${repo.substringAfter('/')}#$number" } ?: if (id.all(Char::isDigit) && id.isNotEmpty()) "#$id" else id

/** One that no list has told of, as in a view kept from an earlier day: its name says its repository and number, and so where it is. Null for a name that says neither. */
fun pullNamed(id: String): Pull? = pullName(id)?.let { (repo, number) -> Pull(id, "https://github.com/$repo/pull/$number", pullLabel(id), "", "unknown") }

/** The state of a pull request in a word. "Not read": GitHub has not been read of late. */
fun pullWord(state: String): String = when (state) { "draft" -> "Draft"; "open" -> "Open"; "failed" -> "Checks failed"; "merged" -> "Merged"; "closed" -> "Closed"; "unknown" -> "Not read"; else -> state }
val Pull.tone: Tone get() = pullTone(state)
fun pullTone(state: String): Tone = when (state) { "open" -> Tone.Waiting; "failed" -> Tone.Failed; "merged" -> Tone.Working; else -> Tone.None }

/**
 * What the server tells of a pull request beyond its state, when its view asks. A part is null where nothing was told of
 * it, and [refused] then says why, or holds nothing for it where the server cannot tell such a thing at all. Every word
 * in it is GitHub's: it names nobody and nothing of this company. Times are said as how long ago they were.
 */
data class PullTold(val state: String?, val about: PullAbout?, val checks: List<PullCheck>?, val talk: PullTalk?, val refused: PullRefused = PullRefused(), val read: String? = null)

/** Why each part could not be read, in the server's words. */
data class PullRefused(val about: String? = null, val checks: String? = null, val talk: String? = null)

/** What a pull request says of itself. [conflicts] is null where GitHub has not said; the counts are null where it gave none. */
data class PullAbout(val title: String, val by: String, val body: String, val branch: String, val base: String, val conflicts: Boolean?, val commits: Int?, val files: Int?, val added: Int?, val removed: Int?,
    val labels: List<String>, val reviewers: List<String>, val merged: String? = null, val mergedBy: String = "")

/** One run of checks. [state]: passed, failed, running, waiting, or GitHub's own word for anything else. [url] is set only for an https address. */
data class PullCheck(val name: String, val state: String, val url: String?) {
    val tone: Tone get() = when (state) { "passed" -> Tone.Working; "failed" -> Tone.Failed; "running", "waiting", "waits for someone" -> Tone.Waiting; else -> Tone.None }
}

/** What someone said of it on GitHub: a review with its [verdict], or a comment, on a line [where] that is named and [settled] where its thread is. [ours] was posted from this company. */
data class PullSaid(val by: String, val says: String, val at: String?, val url: String?, val ours: Boolean, val verdict: String? = null, val where: String? = null, val settled: Boolean? = null) {
    val tone: Tone get() = when (verdict) { "approved" -> Tone.Working; "asked for changes" -> Tone.Failed; else -> Tone.None }
}

data class PullTalk(val reviews: List<PullSaid>, val comments: List<PullSaid>)

private fun pullCount(n: Int, one: String) = "%,d %s".format(java.util.Locale.ROOT, n, if (n == 1) one else one + "s")

/** Where it stands, in a sentence, from what GitHub says of it now; null where that says nothing worth a line. */
fun PullTold.standing(state: String): String? = when (state) {
    "merged" -> about?.merged?.let { "Merged $it" + (if (about.mergedBy.isEmpty()) "" else " by ${about.mergedBy}") + "." } ?: "Merged."
    "closed" -> "Closed without being merged."
    else -> {
        val base = about?.base?.ifEmpty { null } ?: "its base"
        val conflicts = when (about?.conflicts) { null -> null; true -> "It conflicts with $base, and cannot be merged until that is resolved."; false -> "No conflicts with $base." }
        listOfNotNull("A draft, not yet offered for review.".takeIf { state == "draft" }, conflicts).joinToString(" ").ifEmpty { null }
    }
}

/** How much there is to it, each part where GitHub told it: its branches, commits, files and lines. */
val PullAbout.measures: List<String> get() = listOfNotNull(
    if (branch.isNotEmpty() && base.isNotEmpty()) "$branch into $base" else null, commits?.let { pullCount(it, "commit") }, files?.let { pullCount(it, "file") },
    if (added != null && removed != null) "+%,d −%,d".format(java.util.Locale.ROOT, added, removed) else null)

/** What to say in place of a description the server did not read, and did not refuse to. */
val PullTold.untold: String get() = if (checks != null || talk != null || refused.checks != null || refused.talk != null) "This server does not read the title and description of a pull request. They are on GitHub."
    else "This server tells no more of a pull request than its state. The rest is on GitHub."
