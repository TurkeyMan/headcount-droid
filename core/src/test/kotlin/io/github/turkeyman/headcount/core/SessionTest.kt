package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.RecordEntry
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.StepField
import io.github.turkeyman.headcount.core.model.StepIs
import io.github.turkeyman.headcount.core.model.ToldItem
import io.github.turkeyman.headcount.core.model.UnreadChat
import io.github.turkeyman.headcount.core.model.gathered
import io.github.turkeyman.headcount.core.model.noticeOf
import io.github.turkeyman.headcount.core.model.stepOf
import io.github.turkeyman.headcount.core.model.toldOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
    private fun call(n: Int, name: String, input: String, live: Boolean = false) = RecordEntry(n.toString(), "call", null, name, input, live)
    private fun result(n: Int, name: String, output: String) = RecordEntry(n.toString(), "result", null, name, output)

    @Test fun `a step is said for what it was`() {
        assertEquals(StepIs.Shell("Run the tests", "npm test"), stepOf("Bash", """{"command":" npm test ","description":"Run the tests"}"""))
        assertEquals(StepIs.Shell("", "ls -la"), stepOf("shell", """{"command":["bash","-lc","ls -la"]}"""))
        assertEquals(StepIs.File("Read", listOf("src/a.kt")), stepOf("Read", """{"file_path":"src/a.kt"}"""))
        assertEquals(listOf("a.kt", "b.kt"), (stepOf("functions.apply_patch", "*** Begin Patch\n*** Update File: a.kt\n+x\n*** Add File: b.kt\n") as StepIs.File).paths)
        assertEquals(StepIs.Headcount("tickets", "Update ticket", "T-3", "Half done", listOf(StepField("now", "Half done"), StepField("tags", """["web"]"""))),
            stepOf("mcp__harness__ticket_update", """{"ticket":"T-3","now":"Half done","tags":["web"]}"""))
        assertEquals("Read article", (stepOf("kb_read", """{"slug":"native-clients"}""") as StepIs.Headcount).label)
        assertEquals("kb:native-clients", (stepOf("kb_read", """{"slug":"native-clients"}""") as StepIs.Headcount).subject)
        assertEquals(StepIs.Said("C-5", "Done."), stepOf("mcp__harness__conv_post", """{"conversation":"C-5","message":"Done."}"""))
        assertEquals(StepIs.Status("T-3", "Running tests"), stepOf("mcp__harness__status_update", """{"text":"Running tests","ticket":"T-3"}"""))
        assertEquals(StepIs.Rest("waiting on @manu", ""), stepOf("mcp__harness__rest_note", """{"category":"waiting","on":"@manu"}"""))
        assertEquals(StepIs.Script("await run()"), stepOf("exec", "await run()"))
        assertEquals(StepIs.Tool("fetch", "fetch · web", "https://x.test", listOf(StepField("url", "https://x.test"))), stepOf("mcp__web__fetch", """{"url":"https://x.test"}"""))
    }

    @Test fun `steps are grouped, with words to others and notes standing on their own unless they failed`() {
        val parts = gathered(listOf(
            call(1, "Read", """{"file_path":"a"}"""), call(2, "Read", """{"file_path":"b"}"""), result(3, "Read", "B"), result(4, "Bash", "stray"),
            RecordEntry("5", "text", "assistant", null, "So"),
            call(6, "mcp__harness__conv_post", """{"conversation":"C-5","message":"Hello"}"""), result(7, "mcp__harness__conv_post", "Posted"),
            call(8, "mcp__harness__conv_post", """{"conversation":"C-6","message":"Lost"}"""), result(9, "mcp__harness__conv_post", "Refused: not a member"),
            call(10, "Bash", """{"command":"ls"}""", live = true)))
        assertEquals(listOf("Steps", "Said", "Act", "Steps", "Steps"), parts.map { it::class.simpleName })
        val first = parts[0] as SessionPart.Steps
        assertEquals(listOf("1" to null, "2" to "B", "4" to "stray"), first.steps.map { it.n to it.output })
        assertEquals("Read ×2, shell", first.names)
        assertEquals(StepIs.Said("C-5", "Hello"), (parts[2] as SessionPart.Act).step.about)
        assertTrue((parts[3] as SessionPart.Steps).steps.single().failed)
        assertEquals(listOf(false, true), listOf(parts[3].live, parts[4].live))
    }

    @Test fun `what a script ran is counted on it and marked as of it`() {
        val parts = gathered(listOf(call(1, "exec", "run()"), call(2, "Bash", """{"command":"ls"}"""), result(3, "Bash", "a"), result(4, "exec", "done"), call(5, "Bash", """{"command":"pwd"}""")))
        val steps = (parts.single() as SessionPart.Steps).steps
        assertEquals(listOf(1, null, null), steps.map { it.ran })
        assertEquals(listOf(false, true, false), steps.map { it.ofScript })
    }

    @Test fun `notices are told apart, with the standing words and the company's own notes taken out`() {
        val told = toldOf("""[Harness notices: 3 new]
1. @manu in C-9:41 "@manu ↔ @ada": ping
second line
2. (URGENT) T-3 "Build it" was assigned to you.
Read it first.
3. @riley mentioned you in C-7:12 "Planning", a conversation you are not in.
The 1 messages before it:
  @manu: what about ada?
→ @riley: Ask @ada.
You may answer once with conv_post in C-7.

These are automated notices from the harness, not a person speaking in this session.

[Unread in group chats, not addressed to you: C-4 "Gate window" (7), C-5 "Other" (1). Read them only if they bear on your work: conv_read.]""")!!
        assertEquals(listOf(
            ToldItem.Heard("@manu", "C-9", "41", "", "ping\nsecond line"),
            ToldItem.Notice("tickets", "T-3 \"Build it\" was assigned to you.", "Read it first.", urgent = true),
            ToldItem.Heard("@riley", "C-7", "12", "Planning", "Ask @ada.", mention = true, before = listOf("@manu: what about ada?")),
            ToldItem.Unread(listOf(UnreadChat("C-4", "Gate window", 7), UnreadChat("C-5", "Other", 1)))), told.items)
        assertNull(toldOf("Carry on."))
        assertEquals(listOf(ToldItem.Typed("@manu", "Stop there.")), toldOf("[@manu, typing in this session]\nStop there.")!!.items)
    }

    @Test fun `a handover is read as an act`() {
        assertEquals(ToldItem.Handover("taken", from = "S-4", text = "The brief.", waiting = "A notice."),
            toldOf("[Handover] You are taking over from your own previous session (S-4). Read this. Carry on from where it stands.\n\nThe brief.\n\n[Waiting for you when the handover happened]\nA notice.")!!.items.single())
        assertEquals(ToldItem.Handover("asked", by = "@manu", to = "gpt-sol", text = "Keep it short."),
            noticeOf("[Handover requested by @manu] Hand your work over to a fresh session of yourself on gpt-sol (codex). Note: Keep it short.\nWrite a brief for it."))
        assertEquals(ToldItem.Handover("cancelled", by = "@manu"), noticeOf("[Handover cancelled by @manu] Carry on."))
        assertEquals(ToldItem.Handover("given", from = "@ada", by = "@manu", text = "Take T-3."), noticeOf("[Handover to you from @ada, requested by @manu]\nTake T-3."))
    }
}
