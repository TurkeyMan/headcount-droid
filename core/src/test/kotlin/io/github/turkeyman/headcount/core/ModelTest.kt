package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.AccountOptions
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Change
import io.github.turkeyman.headcount.core.model.ModelOption
import io.github.turkeyman.headcount.core.model.RecordEntry
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.Step
import io.github.turkeyman.headcount.core.model.TextPart
import io.github.turkeyman.headcount.core.model.Warmth
import io.github.turkeyman.headcount.core.model.effortNote
import io.github.turkeyman.headcount.core.model.gathered
import io.github.turkeyman.headcount.core.model.modelStrength
import io.github.turkeyman.headcount.core.model.splitReferences
import io.github.turkeyman.headcount.core.sample.SampleCompany
import io.github.turkeyman.headcount.core.serve.ServeAddress
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private val company = SampleCompany()
    private val now get() = company.snapshot.value

    @Test fun `references in text become addresses`() {
        assertEquals(listOf(TextPart("Waiting on "), TextPart("D-14", Address.decision("D-14")), TextPart("; "), TextPart("@morgan", Address.chatWith("morgan")),
            TextPart(" knows. See "), TextPart("kb:deploy-process", Address.article("deploy-process")), TextPart(" and "), TextPart("#186", Address.pull("186")), TextPart(".")),
            splitReferences("Waiting on D-14; @morgan knows. See kb:deploy-process and #186."))
        // An address inside a URL or an email is not a reference.
        assertEquals(1, splitReferences("mail me@example.com or see https://x.test/T-1").size)
        assertNull(Address.ofRef("T-"))
    }

    @Test fun `an address is described from the snapshot and a missing one is not thrown on`() {
        assertEquals("Riley", now.describe(Address.chatWith("riley")).title)
        assertEquals("T-425", now.describe(Address.ticket("T-425")).short)
        assertEquals("#186", now.describe(Address.pull("186")).short)
        assertNull(now.describe(Address("ticket/T-9999")).kind)
    }

    @Test fun `the team is a tree under the reader`() {
        assertEquals(listOf("morgan", "sasha"), now.reportsTo("manu").map { it.handle })
        assertEquals(now.people.size - 1, now.everyoneUnder("manu").size)
        assertEquals(2, now.waitingFrom("riley").size)
    }

    @Test fun `warmth follows the state unless the company says otherwise`() {
        assertEquals(Warmth.Warm, now.warmthOf(now.person("morgan")!!))
        assertEquals(Warmth.Cold, now.warmthOf(now.person("quinn")!!))
        assertNull(now.warmthOf(now.person("sasha")!!))
        assertEquals(100, now.runsOn(now.person("quinn")!!)?.used)
    }

    @Test fun `answering a decision takes it off what waits`() = runBlocking {
        company.answer("D-14", 1, "")
        assertTrue(now.decisions.isEmpty())
        assertTrue(now.attention.none { it.kind == AttentionKind.Decision })
    }

    @Test fun `a posted message joins the conversation`() = runBlocking {
        val address = Address.chatWith("riley")
        val before = company.messages(address).first().size
        company.post(address, "Everything since the last seen event.")
        assertEquals(before + 1, company.messages(address).first().size)
    }

    @Test fun `search finds across kinds`() {
        assertEquals(listOf("People"), now.search("ril", "manu").map { it.title })
        assertEquals(listOf("Tickets"), now.search("stream", "manu").map { it.title })
        assertTrue(now.search("  ", "manu").isEmpty())
    }

    @Test fun `a Serve address is an origin, over https unless it is this machine`() {
        assertEquals("https://serve.example", ServeAddress.parse(" serve.example/ "))
        assertEquals("https://serve.example:8443", ServeAddress.parse("https://serve.example:8443"))
        assertEquals("http://localhost:4780", ServeAddress.parse("localhost:4780"))
        assertEquals("http://localhost:4780", ServeAddress.parse("http://localhost:4780"))
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("http://serve.example") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("http://10.0.2.2:4780") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("https://serve.example/c/x/") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("") }
    }

    @Test fun `a result joins the latest unanswered call of its tool, and words end a stretch of steps`() {
        val parts = gathered(listOf(
            RecordEntry(1, "call", null, "Read", "a"), RecordEntry(2, "call", null, "Read", "b"), RecordEntry(3, "result", null, "Read", "B"),
            RecordEntry(4, "result", null, "Bash", "stray"), RecordEntry(5, "text", "assistant", null, "So"), RecordEntry(6, "call", null, "Bash", """{"command":"ls\n pwd"}"""),
            RecordEntry(7, "call", null, "Grep", """{"pattern":"x","glob":["*.kt"]}""")))
        assertEquals(listOf(
            SessionPart.Steps(1, listOf(Step(1, "Read", "a", null), Step(2, "Read", "b", "B"), Step(4, "Bash", "", "stray"))),
            SessionPart.Said(5, "So"), SessionPart.Steps(6, listOf(Step(6, "Bash", "ls\n pwd", null), Step(7, "Grep", "pattern: x\nglob: [\"*.kt\"]", null)))), parts)
        assertEquals("Read ×2, Bash", (parts[0] as SessionPart.Steps).names)
    }

    @Test fun `a choice of model says how it would be carried out, and an effort where it stands against the default`() {
        val opus = ModelOption("opus", "Opus", "", false, listOf("low", "medium", "high"), "medium")
        val live = Running("S-1", "main", "opus", null, listOf(AccountOptions("main", "Anthropic", 40, listOf(opus))), keepsContext = setOf("twin"))
        assertEquals(Change.Kind.None, live.change("main", "opus", null).kind)
        assertEquals("Applies on the next turn in this session. Nothing is lost.", live.change("main", "opus", "high").says)
        assertEquals("Applies on the next turn in this session. Conversation context is kept.", live.change("twin", "opus", null).says)
        assertEquals(Change.Kind.Choose, live.change("other", "opus", null).kind)
        assertEquals("Saved. It applies from its next session.", live.copy(session = null).change("other", "opus", null).says)
        assertEquals("The default for Opus", effortNote(opus, null))
        assertEquals("1 above the default for Opus (medium)", effortNote(opus, "high"))
        assertEquals("1 below the default for Opus (medium)", effortNote(opus, "low"))
        assertEquals("Left to Opus, whose default is not known here", effortNote(opus.copy(usual = null), null))
        assertEquals(listOf("claude-fable-5", "claude-opus-5", "gpt-5", "claude-haiku-5"), listOf("claude-haiku-5", "gpt-5", "claude-fable-5", "claude-opus-5").sortedByDescending(::modelStrength))
    }
}
