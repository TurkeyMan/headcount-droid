package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.model.Pull
import io.github.turkeyman.headcount.core.model.PullAbout
import io.github.turkeyman.headcount.core.model.PullCheck
import io.github.turkeyman.headcount.core.model.PullRefused
import io.github.turkeyman.headcount.core.model.PullSaid
import io.github.turkeyman.headcount.core.model.PullTalk
import io.github.turkeyman.headcount.core.model.PullTold
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.measures
import io.github.turkeyman.headcount.core.model.pullId
import io.github.turkeyman.headcount.core.model.pullLabel
import io.github.turkeyman.headcount.core.model.pullName
import io.github.turkeyman.headcount.core.model.pullNamed
import io.github.turkeyman.headcount.core.model.pullWord
import io.github.turkeyman.headcount.core.model.standing
import io.github.turkeyman.headcount.core.model.untold
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** A pull request as the phone knows it: its name by repository, and what the server's three answers come to. */
class PullReadTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun value(text: String) = PullAnswer.Value(json(text))
    private fun about(pull: String) = value("""{"pull_request":$pull}""")
    private fun runs(vararg list: String) = value("""{"runs":[${list.joinToString(",")}]}""")
    private fun run(status: String?, conclusion: String? = null) = """{"workflow":"CI","status":${status?.let { "\"$it\"" }},"conclusion":${conclusion?.let { "\"$it\"" }},"url":"https://github.com/acme/app/actions/runs/1"}"""
    private fun told(about: PullAnswer? = null, checks: PullAnswer? = null, talk: PullAnswer? = null) = pullTold(about, checks, talk) { it }

    @Test fun `two pull requests of one number in two repositories are two, and each is called by its repository`() {
        assertEquals("acme/app#7", pullId("https://github.com/acme/app/pull/7"))
        assertEquals("acme/app#7", pullId("https://github.com/acme/app/pull/7/"))
        assertNotEquals(pullId("https://github.com/acme/app/pull/7"), pullId("https://github.com/acme/site/pull/7"))
        assertNotEquals(pullId("https://github.com/acme/app/pull/7"), pullId("https://github.com/other/app/pull/7"))
        // What is no pull request's address is its own name, and has no repository.
        for (odd in listOf("https://github.com/acme/app/issues/7", "https://example.com/acme/app/pull/7", "https://github.com/acme/app/pull/x", "http://github.com/acme/app/pull/7", "https://github.com/acme/app/pull/7/files")) {
            assertEquals(odd, pullId(odd))
            assertNull(pullName(pullId(odd)))
            assertEquals(odd, pullLabel(pullId(odd)))
            assertNull(pullNamed(pullId(odd)))
        }
        assertEquals("acme/app" to "7", pullName("acme/app#7"))
        assertEquals("app#7", pullLabel("acme/app#7"))
        // One named by its number alone, as a server from before it told the address names it.
        assertEquals("#7", pullLabel("7"))
        // One that no list has told of is where its name says, and has not been read.
        assertEquals(Pull("acme/app#7", "https://github.com/acme/app/pull/7", "app#7", "", "unknown"), pullNamed("acme/app#7"))
        assertEquals(listOf("acme/app", "7"), pullNamed("acme/app#7")!!.let { listOf(it.repo, it.number) })
        assertEquals(listOf("Draft", "Open", "Checks failed", "Merged", "Closed", "Not read", "odd"), listOf("draft", "open", "failed", "merged", "closed", "unknown", "odd").map(::pullWord))
    }

    @Test fun `a pull request is found by its name, and by a bare number where only one has it`() {
        val now = Snapshot(pulls = listOf(Pull("acme/app#7", null, "#7", "One", "open"), Pull("acme/site#7", null, "site#7", "Two", "merged"), Pull("acme/app#8", null, "#8", "", "unknown"), Pull("9", null, "#9", "Old", "open")))
        assertEquals("Two", now.pullOf("acme/site#7")?.title)
        assertNull(now.pullOf("7"))
        assertEquals("acme/app#8", now.pullOf("8")?.id)
        assertEquals("Old", now.pullOf("9")?.title)
        assertEquals(listOf("site#7", "#8", "other#3", "#4"), listOf("acme/site#7", "8", "acme/other#3", "4").map(now::pullCalled))
        // A view shows one by its title where it has one, and says where it stands.
        assertEquals(listOf("Two", "site#7", "Merged"), now.describe(Address.pull("acme/site#7")).let { listOf(it.title, it.short, it.subtitle) })
        assertEquals(listOf("#8", "#8", "Not read"), now.describe(Address.pull("8")).let { listOf(it.title, it.short, it.subtitle) })
        // One no list tells of is still described, from its name; a bare number that names none is not found.
        assertEquals(listOf(Address.Kind.Pull, "other#3", "Not read"), now.describe(Address.pull("acme/other#3")).let { listOf(it.kind, it.short, it.subtitle) })
        assertNull(now.describe(Address.pull("7")).kind)
    }

    @Test fun `a server from before it read pull requests says so, and any other refusal is a refusal`() {
        assertEquals(listOf(true, true), listOf("No such tool: pr_get", "no such tool: forge_ci_runs").map { lacksPulls(Exception(it)) })
        for (other in listOf("No such toolbox", "GitHub rate limited this read. Try again later.", "This pull request is not linked to a live ticket", "")) assertEquals(other, false, lacksPulls(Exception(other)))
        assertEquals(false, lacksPulls(Exception()))
    }

    @Test fun `a read of GitHub that failed or was not finished tells nothing, and is said as a refusal`() {
        assertEquals(value("""{"runs":[]}"""), answered(json("""{"runs":[]}""")))
        assertEquals(value("""{"status":"ready","pull_request":{}}"""), answered(json("""{"status":"ready","pull_request":{}}""")))
        assertEquals(PullAnswer.Refused("GitHub rate limited this read. Try again later."), answered(json("""{"status":"failed","error":"GitHub rate limited this read. Try again later."}""")))
        assertEquals(PullAnswer.Refused("GitHub did not answer."), answered(json("""{"status":"failed"}""")))
        assertEquals(PullAnswer.Refused("GitHub took too long to answer. Read again in a moment."), answered(json("""{"status":"pending","operation":7}""")))
        assertEquals(value("null"), answered(json("null")))
    }

    @Test fun `a read of GitHub is followed by its number until the server says how it went`() = runBlocking {
        var at = 0L
        val waits = mutableListOf<Long>()
        val asked = mutableListOf<Int>()
        suspend fun follow(first: String, answers: List<String>): JsonElement {
            val left = answers.toMutableList()
            return followed(json(first), wait = { waits += it; at += it }, now = { at }) { operation -> asked += operation; json(left.removeAt(0)) }
        }
        val begun = """{"repository":"acme/app","operation":12,"status":"pending","next":"Words for an agent."}"""
        // An answer that is whole already is the answer: nothing more is asked.
        assertEquals(json("""{"runs":[]}"""), follow("""{"runs":[]}""", emptyList()))
        assertEquals(listOf(emptyList<Int>(), emptyList<Long>()), listOf(asked, waits))
        // Pending, pending, ready: asked by the number first given, soon at first and then each second.
        assertEquals(json("""{"status":"ready","pull_request":{"title":"T"}}"""), follow(begun, listOf("""{"status":"pending","operation":12}""", """{"status":"pending"}""", """{"status":"ready","pull_request":{"title":"T"}}""")))
        assertEquals(listOf(listOf(12, 12, 12), listOf(500L, 1000L, 1000L)), listOf(asked.toList(), waits.toList()))
        // A read that failed ends it, and is said in the server's words.
        assertEquals(PullAnswer.Refused("GitHub rate limited this read. Try again later."), answered(follow(begun, listOf("""{"status":"failed","error":"GitHub rate limited this read. Try again later."}"""))))
        // One that never ends is given up after a minute and a half, and said to have taken too long.
        at = 0; waits.clear(); asked.clear()
        assertEquals(PullAnswer.Refused("GitHub took too long to answer. Read again in a moment."), answered(follow(begun, List(200) { """{"status":"pending"}""" })))
        assertEquals(listOf(91L, 90_500L), listOf(asked.size.toLong(), at))
        // No number to ask by: nothing can be followed. What the server refuses while asked is thrown as it was.
        asked.clear()
        assertEquals(json("""{"status":"pending"}"""), follow("""{"status":"pending"}""", emptyList()))
        assertEquals(emptyList<Int>(), asked)
        assertEquals("This repository is not linked to a project.", assertThrows(ServeRefused::class.java) {
            runBlocking { followed(json(begun), wait = {}, now = { 0L }) { throw ServeRefused("This repository is not linked to a project.", 200) } }
        }.message)
    }

    @Test fun `what was not told is left out, and a refusal is kept in the server's words`() {
        assertEquals(PullTold(null, null, null, null, PullRefused(null, null, null)), told())
        assertEquals(PullRefused("GitHub rate limited this read. Try again later.", null, "Not linked to a live ticket"),
            told(PullAnswer.Refused("GitHub rate limited this read. Try again later."), null, PullAnswer.Refused("Not linked to a live ticket")).refused)
        // What to say where the description was neither read nor refused: the server reads none, or reads nothing at all.
        assertEquals("This server tells no more of a pull request than its state. The rest is on GitHub.", told().untold)
        assertEquals("This server does not read the title and description of a pull request. They are on GitHub.", told(checks = runs()).untold)
        assertEquals("This server does not read the title and description of a pull request. They are on GitHub.", told(talk = PullAnswer.Refused("No.")).untold)
    }

    @Test fun `the state of a pull request is what GitHub says of it now`() {
        val failure = run("completed", "failure")
        val none = emptyList<String>()
        val states = listOf(
            Triple("""{"state":"open","draft":false}""", none, "open"),
            Triple("""{"state":"open","draft":true}""", listOf(failure), "draft"),
            Triple("""{"state":"open","draft":false}""", listOf(run("completed", "success"), failure), "failed"),
            Triple("""{"state":"open","draft":false}""", listOf(run("completed", "timed_out")), "failed"),
            Triple("""{"state":"open","draft":false}""", listOf(run("in_progress")), "open"),
            Triple("""{"state":"OPEN","draft":false}""", none, "open"),
            Triple("""{"state":"closed"}""", listOf(failure), "closed"),
            Triple("""{"state":"closed","merged_at":"2026-12-30T10:00:00Z"}""", none, "merged"),
            Triple("""{"state":"merged"}""", none, "merged"),
            Triple("""{"state":"open","merged":true}""", none, "merged"),
            Triple("""{"state":"something else"}""", none, null),
            Triple("""{}""", none, null))
        for ((pull, checks, state) in states) assertEquals(pull, state, told(about(pull), runs(*checks.toTypedArray())).state)
        // Without the first answer, the second one's own word of the pull request counts.
        assertEquals("draft", told(checks = value("""{"runs":[],"pull_request":{"state":"open","draft":true}}""")).state)
        assertEquals("failed", told(checks = value("""{"runs":[$failure],"pull_request":{"state":"open","draft":false}}""")).state)
        assertNull(told(checks = runs()).state)
    }

    @Test fun `each run of checks is said in one word`() {
        val words = listOf(Triple("completed", "success", "passed"), Triple("completed", "failure", "failed"), Triple("completed", "timed_out", "failed"), Triple("completed", "startup_failure", "failed"),
            Triple("completed", "cancelled", "cancelled"), Triple("completed", "skipped", "skipped"), Triple("completed", "neutral", "neutral"), Triple("completed", "action_required", "waits for someone"),
            Triple("completed", "stale", "out of date"), Triple("completed", "made_up_word", "made up word"), Triple("completed", null, "done"), Triple("in_progress", null, "running"), Triple("queued", null, "waiting"),
            Triple("pending", null, "waiting"), Triple("waiting", null, "waiting"), Triple("requested", null, "waiting"), Triple(null, null, "waiting"))
        for ((status, conclusion, state) in words) assertEquals("$status $conclusion", state, told(checks = runs(run(status, conclusion))).checks!![0].state)
        assertEquals(listOf(PullCheck("CI", "passed", "https://github.com/acme/app/actions/runs/1")), told(checks = runs(run("completed", "success"))).checks)
        // A run with no name is still a run; an address that is no https address is not followed.
        assertEquals(listOf(PullCheck("Checks", "passed", null)), told(checks = runs("""{"status":"completed","conclusion":"success","url":"javascript:alert(1)"}""")).checks)
        assertEquals(emptyList<PullCheck>(), told(checks = runs()).checks)
        assertNull(told(checks = value("""{"runs":"none"}""")).checks)
    }

    @Test fun `what a pull request says of itself is kept as text, and what is missing is left empty`() {
        val whole = told(about("""{"title":"Add <b>bold</b>","author":"ada","body":"Body with <script>alert(1)</script>","state":"open","draft":false,"head_branch":"ada/change","base":"main","mergeable":false,
            "commits":2,"changed_files":3,"additions":1040,"deletions":0,"labels":["client",{"name":"bug"},7],"requested_reviewers":["quinn",{"login":"riley"}],"created_at":"2026-12-30T09:00:00Z"}"""))
        assertEquals(PullAbout("Add <b>bold</b>", "ada", "Body with <script>alert(1)</script>", "ada/change", "main", true, 2, 3, 1040, 0, listOf("client", "bug"), listOf("quinn", "riley")), whole.about)
        assertEquals(listOf("ada/change into main", "2 commits", "3 files", "+1,040 −0"), whole.about!!.measures)
        assertEquals("It conflicts with main, and cannot be merged until that is resolved.", whole.standing("open"))
        // Whether it conflicts: yes, no, or not known yet. Nothing but true and false counts as an answer.
        for ((mergeable, conflicts) in listOf("true" to false, "false" to true, "null" to null, "\"true\"" to null, "0" to null)) assertEquals(mergeable, conflicts, told(about("""{"state":"open","mergeable":$mergeable}""")).about!!.conflicts)
        assertNull(told(about("""{"state":"open"}""")).about!!.conflicts)
        // What is missing or of the wrong kind is left empty, never invented.
        val bare = told(about("""{"state":"open","title":5,"commits":"2","labels":"none"}"""))
        assertEquals(PullAbout("", "", "", "", "", null, null, null, null, null, emptyList(), emptyList()), bare.about)
        assertEquals(emptyList<String>(), bare.about!!.measures)
        assertNull(bare.standing("open"))
        assertEquals(listOf("2026-12-31T10:00:00Z", "riley"), told(about("""{"state":"closed","merged_at":"2026-12-31T10:00:00Z","merged_by":"riley"}""")).about!!.let { listOf(it.merged, it.mergedBy) })
        assertNull(told(value("{}")).about)
    }

    @Test fun `where a pull request stands is said in a sentence`() {
        fun stands(state: String, pull: String) = told(about(pull)).standing(state)
        assertEquals("Merged 3 h ago by riley.", pullTold(about("""{"state":"closed","merged_at":"x","merged_by":"riley"}"""), null, null) { "3 h ago" }.standing("merged"))
        assertEquals("Merged x.", stands("merged", """{"state":"closed","merged_at":"x"}"""))
        assertEquals("Merged.", told().standing("merged"))
        assertEquals("Closed without being merged.", stands("closed", """{"state":"closed","mergeable":false}"""))
        assertEquals("A draft, not yet offered for review. No conflicts with main.", stands("draft", """{"state":"open","draft":true,"mergeable":true,"base":"main"}"""))
        assertEquals("A draft, not yet offered for review.", stands("draft", """{"state":"open","draft":true}"""))
        assertEquals("No conflicts with its base.", stands("open", """{"state":"open","mergeable":true}"""))
        assertEquals(listOf("1 commit", "1 file"), told(about("""{"commits":1,"changed_files":1,"additions":4}""")).about!!.measures)
    }

    @Test fun `reviews and comments are listed as they were made, each where it was said`() {
        fun item(more: String, at: String = "2026-12-30T10:00:00Z", url: String = "https://github.com/acme/app/pull/7#x") = """{"author":"quinn","body":"Words","created_at":"$at","url":"$url",$more}"""
        val talk = told(talk = value("""{"observed_at":"2026-12-30T12:00:00Z",
            "reviews":[${item(""""review_id":1,"state":"APPROVED"""")},${item(""""review_id":2,"state":"CHANGES_REQUESTED"""", at = "2026-12-30T09:00:00Z")},${item(""""review_id":3,"state":"COMMENTED","body":"  """")},
                ${item(""""review_id":4,"state":"COMMENTED","body":"A word"""")},${item(""""review_id":5,"state":"PENDING"""")},${item(""""review_id":6,"state":"DISMISSED"""")},${item(""""review_id":7,"state":"MADE_UP"""")}],
            "conversation":[${item(""""comment_id":10,"posted_by_headcount":true""", at = "2026-12-30T11:00:00Z")}],
            "inline":[${item(""""comment_id":11,"path":"src/a.js","line":4""", at = "2026-12-30T08:00:00Z")},${item(""""comment_id":12,"path":"src/b.js","line":null""")},${item(""""comment_id":13""", url = "javascript:alert(1)")}],
            "threads":[{"is_resolved":true,"comment_ids":[11]},{"is_resolved":false,"comment_ids":[12]}]}""")).talk!!
        // An empty comment, a draft and an unknown state are left out.
        assertEquals(listOf("approved", "asked for changes", "commented", "dismissed"), talk.reviews.map { it.verdict })
        assertEquals(PullSaid("quinn", "Words", "2026-12-30T10:00:00Z", "https://github.com/acme/app/pull/7#x", false, verdict = "approved"), talk.reviews[0])
        // Comments on lines and on the whole, in the order they were made.
        assertEquals(listOf(
            listOf("2026-12-30T08:00:00Z", "src/a.js:4", true, false, "https://github.com/acme/app/pull/7#x"),
            listOf("2026-12-30T10:00:00Z", "src/b.js", false, false, "https://github.com/acme/app/pull/7#x"),
            listOf("2026-12-30T10:00:00Z", null, null, false, null),
            listOf("2026-12-30T11:00:00Z", null, null, true, "https://github.com/acme/app/pull/7#x")), talk.comments.map { listOf(it.at, it.where, it.settled, it.ours, it.url) })
        assertEquals(PullTalk(emptyList(), emptyList()), told(talk = value("""{"reviews":"none"}""")).talk)
        assertEquals(listOf("someone", null), told(talk = value("""{"reviews":[{"state":"APPROVED"}]}""")).talk!!.reviews[0].let { listOf(it.by, it.at) })
    }
}
