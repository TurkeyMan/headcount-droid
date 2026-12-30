package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Moved
import io.github.turkeyman.headcount.core.model.RecordEntry
import io.github.turkeyman.headcount.core.model.movedOf
import kotlinx.serialization.json.Json
import io.github.turkeyman.headcount.core.model.Arriving
import io.github.turkeyman.headcount.core.model.Drawn
import io.github.turkeyman.headcount.core.model.Found
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.Step
import io.github.turkeyman.headcount.core.model.Told
import io.github.turkeyman.headcount.core.model.arrivingDrawn
import io.github.turkeyman.headcount.core.model.drawn
import io.github.turkeyman.headcount.core.model.foundIn
import io.github.turkeyman.headcount.core.model.StepField
import io.github.turkeyman.headcount.core.model.StepIs
import io.github.turkeyman.headcount.core.model.ToldItem
import io.github.turkeyman.headcount.core.model.UnreadChat
import io.github.turkeyman.headcount.core.model.gathered
import io.github.turkeyman.headcount.core.model.noticeOf
import io.github.turkeyman.headcount.core.model.shellTokens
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

    @Test fun `an action taken through its group reads as the action itself`() {
        val given = """"ticket":"T-1","message":"Words","conversation":"C-7""""
        val groups = """
            ticket: list>ticket_list create>ticket_create issue_file note>ticket_note item_add item_set sign_off>ticket_sign_off link>link_add code_ref_add code_ref_update code_ref_remove record_command command_result>command_result_view templates>template_list template_define finalisation_get>finalisation_metadata_get finalisation_artifact>finalisation_artifact_record finalisation_plan>finalisation_plan_record finalisation_observation>finalisation_observation_record
            review: request>review_request get>review_get submit>review_submit rebase>review_rebase land_review land_assert_rebase land_request land_status
            forge: pr_create pr_get pr_update pr_comments pr_comment pr_thread_resolve pr_close pr_merge ci_runs>forge_ci_runs ci_artifacts>forge_ci_artifacts releases>forge_releases download>forge_artifact_download read_status>forge_artifact_status op_status>forge_op_status issues>forge_issues issue_get>forge_issue_get issue_comment>forge_issue_comment issue_close>forge_issue_close connection_get>forge_connection_get connection_set>forge_connection_set account_stage>forge_account_stage connection_clear>forge_connection_clear project_repository_set>forge_project_repository_set ci_policy_set>forge_ci_policy_set pr_policy_set
            worktree: create>worktree_create push>worktree_push fetch>worktree_fetch status>worktree_status remove>worktree_remove request>worktree_request
            conversation: open>conv_open list>conv_list invite>conv_invite edit>conv_edit conclude>conv_conclude image>attachment_view
            ask: decision>ask_decision assistance>ask_assistance escalate answer>decision_answer list>decision_list get>decision_get revise>decision_revise withdraw>decision_withdraw
            notices: inbox subscribe subscriptions unsubscribe events>events_recent broadcast>broadcast_notice broadcast_wake
            kb: write>kb_write history>kb_history archive>kb_archive tags>tags_list query>knowledge_query
            memory: get>context_get set>context_set delete>context_delete
            vault: store>vault_store search>vault_search fetch>vault_fetch
            project: list>project_list status>project_status define>project_define milestone>milestone_set
            staff: who_knows list>staff_list org_chart expertise>expertise_set accounts>account_list worker_spawn retire>staff_retire restore>staff_restore hire>staff_hire set>staff_set pause>staff_pause delete>staff_delete seat>seat_assign position_define position_clone position_delete account_define account_delete guidance_set>startup_guidance_set guidance_backfill>startup_homes_backfill
            session: record_read record_query list>sessions_list summary>sessions_summary stoppages handover_give handover>session_handover staff_handover effort>session_effort switch>session_switch interrupt>session_interrupt input>session_input host_pause host_restart""".trim().lines().map { it.trim().split(": ") }
        for ((group, actions) in groups) for (one in actions.split(" ")) {
            val action = one.substringBefore('>')
            val tool = one.substringAfter('>')
            val plain = stepOf("mcp__harness__$tool", "{$given}")
            // What the action is given comes in `args`, beside the action, or in `args` as text; and the action may go by its own name.
            val asText = "{$given}".replace("\"", "\\\"")
            for (input in listOf("""{"action":"$action","args":{$given}}""", """{"action":"$action",$given}""", """{"action":"$action","args":"$asText"}""", """{"action":"$tool","args":{$given}}"""))
                assertEquals("$group $input", plain, stepOf("mcp__headcount__$group", input))
            assertEquals("$group without its server", plain, stepOf(group, """{"action":"$action","args":{$given}}"""))
        }
        assertEquals(StepIs.Said("riley", "Hello"), stepOf("mcp__headcount__conversation", """{"action":"open","args":{"members":["riley"],"message":"Hello"}}"""))
        assertEquals(StepIs.Status("T-3", "Running tests"), stepOf("mcp__headcount__session", """{"action":"status_update","args":{"text":"Running tests","ticket":"T-3"}}"""))
        for (args in listOf("""{"action":"pr_get"}""", """"{\"action\":\"pr_get\"}""""))
            assertEquals("forge pr_get", (stepOf("mcp__headcount__forge", """{"action":"help","args":$args}""") as StepIs.Headcount).subject)
        val help = stepOf("mcp__headcount__forge", """{"action":"help"}""") as StepIs.Headcount
        assertEquals(listOf("Look up how to use", "forge"), listOf(help.label, help.subject))
        // One this app has not heard of, or a call that names none, is still read.
        for (step in listOf(stepOf("mcp__headcount__forge", """{"action":"wiki_page","args":{"name":"Home"}}"""), stepOf("mcp__headcount__forge", """{"args":{}}"""),
            stepOf("mcp__headcount__vault", """{"action":"toString"}"""))) assertTrue(step is StepIs.Headcount)
        // A tool of another server that happens to share a group's name is not Headcount's.
        assertTrue(stepOf("mcp__other__memory", """{"action":"get"}""") is StepIs.Tool)
    }

    @Test fun `an action is said in plain words, and what is listed is several`() {
        // Each is said as a person would say it, also where its name alone would not.
        val words = """
            ticket: list=List tickets | create=Create ticket | issue_file=File issue | note=Note on ticket | item_add=Add ticket item | item_set=Set ticket item | sign_off=Sign off ticket | link=Add link | code_ref_add=Add code reference | code_ref_update=Update code reference | code_ref_remove=Remove code reference | record_command=Record command output | command_result=Read command result | templates=List templates | template_define=Define template | finalisation_get=Read finalisation records | finalisation_artifact=Declare finalisation artifact | finalisation_plan=Propose finalisation plan | finalisation_observation=Record finalisation observation
            review: request=Request review | get=Read review | submit=Submit review | rebase=Carry review over a rebase | land_review=Land review | land_assert_rebase=Vouch for a clean rebase | land_request=Request landing | land_status=Check landing
            forge: pr_create=Create pull request | pr_get=Read pull request | pr_update=Update pull request | pr_comments=Read comments on pull request | pr_comment=Comment on pull request | pr_thread_resolve=Resolve pull request thread | pr_close=Close pull request | pr_merge=Merge pull request | ci_runs=Read CI runs | ci_artifacts=List CI artifacts | releases=List releases | download=Download from GitHub | read_status=Check GitHub read | op_status=Check GitHub operation | issues=List GitHub issues | issue_get=Read GitHub issue | issue_comment=Comment on GitHub issue | issue_close=Close GitHub issue | connection_get=Read GitHub connection | connection_set=Connect GitHub account | account_stage=Enroll GitHub account | connection_clear=Disconnect GitHub account | project_repository_set=Link repository to project | ci_policy_set=Set required CI checks | pr_policy_set=Set pull request policy
            worktree: create=Create worktree | push=Push worktree | fetch=Fetch worktree | status=Check worktree | remove=Remove worktree | request=Request worktree
            conversation: open=Open chat | list=List chats | invite=Invite to chat | edit=Edit chat | conclude=Conclude chat | image=Look at image
            ask: decision=Ask for a decision | assistance=Ask for help | escalate=Escalate | answer=Answer decision | list=List requests | get=Read decision | revise=Revise decision | withdraw=Withdraw decision
            notices: inbox=Read inbox | subscribe=Follow | subscriptions=List what is followed | unsubscribe=Stop following | events=Read recent events | broadcast=Announce | broadcast_wake=Set waking by announcements
            kb: write=Write article | history=Read history of article | archive=Archive article | tags=List tags | query=Query knowledge
            memory: get=Read memory | set=Set memory | delete=Delete memory
            vault: store=Store vault item | search=Search the vault | fetch=Fetch vault item
            project: list=List projects | status=Read project status | define=Define project | milestone=Set milestone
            staff: who_knows=Ask who knows | list=List the team | org_chart=Read the org chart | expertise=Set expertise | accounts=List accounts | worker_spawn=Spawn worker | retire=Retire worker | restore=Restore worker | hire=Hire worker | set=Set worker | pause=Pause worker | delete=Delete worker | seat=Assign seat | position_define=Define role | position_clone=Clone role | position_delete=Delete role | account_define=Define account | account_delete=Delete account | guidance_set=Set guidance | guidance_backfill=Write guidance into homes
            session: record_read=Read record | record_query=Search records | list=List sessions | summary=Summarise sessions | stoppages=List stoppages | handover_give=Hand over | handover=Ask for a handover | staff_handover=Hand over an agent's work | effort=Set effort | switch=Switch session | interrupt=Interrupt session | input=Type into session | host_pause=Pause or resume all agents | host_restart=Restart the host
        """.trimIndent().lines().associate { it.substringBefore(": ") to it.substringAfter(": ").split(" | ").map { one -> one.substringBefore('=') to one.substringAfter('=') } }
        for ((group, actions) in words) for ((action, label) in actions)
            assertEquals("$group $action", label, (stepOf("mcp__headcount__$group", """{"action":"$action","args":{}}""") as StepIs.Headcount).label)
        // One that stands alone is said the same; a word that already says several takes no s.
        assertEquals(listOf("List tickets", "List tags", "List sessions", "Read CI runs"),
            listOf("ticket_list", "tags_list", "sessions_list", "forge_ci_runs").map { (stepOf("mcp__harness__$it", "{}") as StepIs.Headcount).label })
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

    @Test fun `an entry of a kind not known here is a step called by its kind, and a step with no name is still read`() {
        val parts = gathered(listOf(
            call(1, "Bash", """{"command":"ls"}"""),
            // Of another kind, with no name and with the name of the call that is open: neither is taken for its result.
            RecordEntry("2", "compaction", null, null, "Earlier turns were summed up."),
            RecordEntry("3", "note", null, "Bash", "Kept for later."),
            RecordEntry("4", "", null, null, "Nothing says what this is."),
            result(5, "Bash", "a.txt"),
            // A call and a result that carry no name are a step all the same, and are joined.
            RecordEntry("6", "call", null, null, """{"path":"a.txt"}"""),
            RecordEntry("7", "result", null, "", "read"),
            RecordEntry("8", "result", null, null, "nobody asked")))
        val steps = (parts.single() as SessionPart.Steps).steps
        assertEquals(listOf("Bash" to "a.txt", "compaction" to "Earlier turns were summed up.", "note" to "Kept for later.", "entry" to "Nothing says what this is.", "tool" to "read", "tool" to "nobody asked"),
            steps.map { it.name to it.output })
        assertEquals(listOf(StepIs.Tool("compaction", "compaction", "", null), StepIs.Tool("note", "note", "", null), StepIs.Tool("entry", "entry", "", null)), steps.subList(1, 4).map { it.about })
        assertEquals("shell, compaction, note, entry, tool ×2", (parts.single() as SessionPart.Steps).names)
        // One still coming in is marked as the rest of what is.
        assertTrue(gathered(listOf(RecordEntry("live:1", "compaction", null, null, "Summing up…", live = true))).single().live)
        // A tool that is itself called "tool" is not one with no name: each result goes to its own call, in either order.
        val named = call(1, "tool", "named")
        val nameless = RecordEntry("2", "call", null, null, "nameless")
        for (first in listOf(true, false)) {
            val results = listOf(RecordEntry("3", "result", null, null, "for the nameless"), result(4, "tool", "for the named"))
            val both = (gathered(listOf(named, nameless) + if (first) results else results.reversed()).single() as SessionPart.Steps).steps
            assertEquals(listOf(Triple("tool", "named", "for the named"), Triple("tool", "nameless", "for the nameless")), both.map { Triple(it.name, it.input, it.output) })
        }
        // With only one of the two results in, the other call still waits.
        val waiting = (gathered(listOf(named, nameless, RecordEntry("3", "result", null, "", "for the nameless"))).single() as SessionPart.Steps).steps
        assertEquals(listOf("named" to null, "nameless" to "for the nameless"), waiting.map { it.input to it.output })
        val other = (gathered(listOf(named, nameless, result(3, "tool", "for the named"))).single() as SessionPart.Steps).steps
        assertEquals(listOf("named" to "for the named", "nameless" to null), other.map { it.input to it.output })
    }

    @Test fun `a move to another model by the provider is said in one line, in the server's words where the reason is not known`() {
        val moved = Moved("Opus 5.5", "Sonnet 5.5", "claude", "safeguards")
        assertEquals("Moved from Opus 5.5 to Sonnet 5.5: Claude's safeguards flagged a request", moved.says)
        assertEquals(listOf("Opus 5.5 was overloaded", "Codex had an error on its side", "Opus 5.5 is not offered any more", "the account may not use Opus 5.5", "Opus 5.5 needs usage credits"),
            listOf("overload", "error", "not_found", "no_access", "credits").map { moved.copy(by = "codex", reason = it).says.substringAfter(": ") })
        // Who did it and from which model are not always known.
        assertEquals("Moved to Sonnet 5.5: The provider's safeguards flagged a request", moved.copy(from = null, by = "other").says)
        assertEquals("Moved to Sonnet 5.5: the model chosen was overloaded", moved.copy(from = null, reason = "overload").says)
        // An answer by another model for one turn.
        assertEquals("Answered by Sonnet 5.5 in place of Opus 5.5 for one turn: Opus 5.5 was overloaded", moved.copy(reason = "overload", turn = true).says)
        assertEquals("Answered by Sonnet 5.5 for one turn", moved.copy(from = null, reason = null, turn = true).says)
        // A reason not known here is said in the server's words where it gave any, and left out where it gave none.
        assertEquals("The provider chose another model.", moved.copy(reason = "whim", text = "The provider chose another model.").says)
        assertEquals("Moved from Opus 5.5 to Sonnet 5.5", moved.copy(reason = "whim").says)
        assertEquals("Moved from Opus 5.5 to Sonnet 5.5: Claude's safeguards flagged a request", moved.copy(text = "Server words").says)
    }

    @Test fun `what the server tells of a move is one only with a model it was moved to and none other than text it was moved from`() {
        fun read(json: String) = movedOf(Json.parseToJsonElement(json))
        assertEquals(Moved("a", "b", "claude", "overload", "Said so", "529", turn = true), read("""{"from":"a","to":"b","by":"claude","reason":"overload","text":"Said so","detail":"529","lasts":"turn"}"""))
        assertEquals(Moved(null, "b"), read("""{"from":null,"to":"b","lasts":"session"}"""))
        assertEquals(Moved(null, "b"), read("""{"to":"b","from":"","by":7,"reason":null,"text":false,"detail":{},"lasts":"ever"}"""))
        for (odd in listOf("""{"from":"a"}""", """{"from":"a","to":""}""", """{"from":"a","to":null}""", """{"from":"a","to":5}""", """{"from":3,"to":"b"}""", """{"from":{},"to":"b"}""", """{"from":"b","to":"b"}""", """"b"""", "[]", "null"))
            assertNull(odd, read(odd))
        assertNull(movedOf(null))
    }

    @Test fun `a move to another model stands in the session where it happened, apart from the steps around it`() {
        val moved = Moved("Opus 5.5", "Sonnet 5.5", "claude", "safeguards")
        val parts = gathered(listOf(call(1, "Bash", """{"command":"ls"}"""), RecordEntry("2", "model_moved", "host", "Bash", "", moved = moved), result(3, "Bash", "a.txt"), call(4, "Read", """{"file_path":"a"}"""),
            RecordEntry("live:5", "model_moved", "host", null, "", live = true, moved = moved.copy(turn = true))))
        assertEquals(listOf("Steps", "Moved", "Steps", "Moved"), parts.map { it::class.simpleName })
        // It is no call's result, and the call it stands after still gets its own.
        assertEquals(listOf("a.txt"), (parts[0] as SessionPart.Steps).steps.map { it.output })
        assertEquals(listOf(SessionPart.Moved("2", moved), SessionPart.Moved("live:5", moved.copy(turn = true), live = true)), listOf(parts[1], parts[3]))
    }

    @Test fun `what a script ran is counted on it and marked as of it`() {
        val parts = gathered(listOf(call(1, "exec", "run()"), call(2, "Bash", """{"command":"ls"}"""), result(3, "Bash", "a"), result(4, "exec", "done"), call(5, "Bash", """{"command":"pwd"}""")))
        val steps = (parts.single() as SessionPart.Steps).steps
        assertEquals(listOf(1, null, null), steps.map { it.ran })
        assertEquals(listOf(false, true, false), steps.map { it.ofScript })
    }

    @Test fun `a notice marked as sent at once is read as one sent as urgent`() {
        fun read(mark: String) = toldOf("[Harness notices: 2 new]\n1. $mark@morgan in C-5:77 \"Forms\": Stop.\n2. ${mark}T-7 \"Form\" reopened\n\nThese are automated notices from the harness, not a person speaking in this session.")!!.items
        fun urgent(items: List<ToldItem>) = items.map { (it as? ToldItem.Heard)?.urgent ?: (it as? ToldItem.Notice)?.urgent ?: false }
        assertEquals(listOf(true, true), urgent(read("(sent at once) ")))
        // The mark is taken off before the notice is read, so who posted and where is known as with the earlier wording.
        assertEquals(read("(URGENT) "), read("(sent at once) "))
        assertEquals(listOf(false, false), urgent(read("")))
        assertEquals(read("").map { it::class }, read("(sent at once) ").map { it::class })
        // Words of the same kind that are not the mark are part of the notice.
        assertEquals(listOf(false, false), urgent(read("(sent later) ")))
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

    @Test fun `words looked for in a session are found where they are drawn, behind the folds that hide them`() {
        val steps = SessionPart.Steps("3", listOf(
            Step("3", "Bash", "{}", "tab one\ntab two", StepIs.Shell("List", "ls tab")),
            Step("4", "Read", "{}", "", StepIs.File("Read", listOf("a/tab.txt"))),
            Step("5", "other", "tab in", null, StepIs.Tool("tool", "Other", "tab", null)),
            Step("8", "ticket_note", "{}", "ok", StepIs.Headcount("tickets", "Note", "T-3", "tab", listOf(StepField("ticket", "T-3"), StepField("text", "a tab"))))))
        val parts = listOf(
            SessionPart.Said("1", "A **tab** and `tab`"),
            SessionPart.Told("2", "typed tab", null),
            steps,
            SessionPart.Act(Step("6", "conv_post", "{}", "ok", StepIs.Said("C-5", "tab **tab**"))),
            SessionPart.Act(Step("7", "status_update", "{}", "ok", StepIs.Status("T-3", "tab"))))
        val rows = parts.map { "s/${it.n}" to it.drawn("s/") }
        assertEquals(listOf(Drawn("said", "A **tab** and `tab`", markdown = true)), rows[0].second)
        assertEquals(listOf(Drawn("typed", "typed tab", markdown = true)), rows[1].second)
        fun folds(step: String) = listOf("steps:s/3", "step:s/$step")
        assertEquals(listOf(
            Drawn("3:in", "ls tab", folds("3")), Drawn("3:out", "tab one\ntab two", folds("3")),
            Drawn("4:path:0", "a/tab.txt", folds("4")),
            Drawn("5:in", "tab in", folds("5")),
            Drawn("8:field:0", "T-3", folds("8")), Drawn("8:field:1", "a tab", folds("8")), Drawn("8:out", "ok", folds("8"))), rows[2].second)
        assertEquals(listOf(Drawn("status", "tab  T-3")), rows[4].second)

        // Each match is a place of its own, counted through its stretch; the marks of Markdown hold none.
        val all = foundIn(rows, "TAB")
        assertEquals(listOf("s/1" to "said", "s/1" to "said", "s/2" to "typed", "s/3" to "3:in", "s/3" to "3:out", "s/3" to "3:out", "s/3" to "4:path:0", "s/3" to "5:in", "s/3" to "8:field:1",
            "s/6" to "sent", "s/6" to "sent", "s/7" to "status"), all.map { it.row to it.key })
        assertEquals(listOf(0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0), all.map { it.nth })
        assertEquals(Found("s/3", "3:out", 1, folds("3")), all[5])
        assertEquals(emptyList<Found>(), foundIn(rows, "**"))
        assertEquals(emptyList<Found>(), foundIn(rows, " "))
        // What is cut short is not drawn, and so is not found.
        val cut = SessionPart.Steps("1", listOf(Step("1", "Bash", "{}", "x".repeat(6000) + "tab", StepIs.Shell("", "ls"))))
        assertEquals(emptyList<Found>(), foundIn(listOf("r" to cut.drawn("")), "tab"))
    }

    @Test fun `what an agent was told is found item by item, long words and notices behind their folds`() {
        val long = "tab ".repeat(400)
        val told = Told(listOf(
            ToldItem.Heard("@a", "C-5", "7", "Forms", "short tab", before = listOf("@b: tab")),
            ToldItem.Notice("tickets", "T-7 tab", "more tab"),
            ToldItem.Typed("@manu", long),
            ToldItem.Unread(listOf(UnreadChat("C-9", "Tab talk", 2))),
            ToldItem.Handover("taken", from = "S-1", text = "brief tab", waiting = "waiting tab")), "raw tab")
        val drawn = SessionPart.Told("2", "not drawn", told).drawn("s/")
        // The notices stand together where the first of them came, with the whole as it was sent after them.
        assertEquals(listOf(
            Drawn("0:before:0", "@b: tab", listOf("before:s/2:0")), Drawn("0:heard", "short tab", markdown = true),
            Drawn("1:notice", "T-7 tab", listOf("notices:s/2")), Drawn("1:more", "more tab", listOf("notices:s/2", "notice:s/2:1")),
            Drawn("3:unread:0", "Tab talk", listOf("notices:s/2")), Drawn("raw", "raw tab", listOf("notices:s/2", "raw:s/2")),
            Drawn("2:typed", long, listOf("typed:s/2:2"), true),
            Drawn("4:handover", "brief tab", markdown = true), Drawn("4:waiting", "waiting tab", listOf("handover:s/2:4:waiting"), true)), drawn)
        assertEquals(408, foundIn(listOf("s/2" to drawn), "tab").size)

        // What has not reached the record: what was taken, then what waits, the rest of those behind one fold.
        val session = SessionRecord("S-2", "working", 1, 0, 0, emptyList(), arriving = listOf(
            Arriving("w1", ToldItem.Typed(null, "tab"), true), Arriving("t1", ToldItem.Notice("tickets", "tab", ""), false), Arriving("w2", ToldItem.Typed(null, "tab"), true)))
        assertEquals(listOf(Drawn("t1:notice", "tab"), Drawn("w1:typed", "tab", markdown = true), Drawn("w2:typed", "tab", listOf("arriving:S-2/rest"), true)), session.arrivingDrawn(1))
    }

    @Test fun `a command is cut up for colouring and nothing is lost`() {
        fun kinds(text: String, language: String = "bash") = shellTokens(text, language).filter { it.text.isNotBlank() }.map { "${it.part.name.lowercase()}:${it.text}" }
        assertEquals(listOf("command:cd", "plain:ui", "operator:&&", "command:git", "plain:log", "flag:--oneline", "plain:-3", "text:\"a b\"", "operator:|", "command:head", "variable:\$N", "comment:# last"),
            kinds("cd ui && git log --oneline -3 \"a b\" | head \$N # last"))
        assertEquals(listOf("plain:FOO=1", "command:npm", "plain:test", "operator:>", "plain:out.log", "operator:2>&1"), kinds("FOO=1 npm test > out.log 2>&1"))
        assertEquals(listOf("command:Get-ChildItem", "flag:-Recurse", "variable:\$env", "plain::TEMP"), kinds("Get-ChildItem -Recurse \$env:TEMP", "powershell"))
        // A new line starts a new program, unless the line before goes on into it.
        assertEquals(listOf("command:ls", "command:pwd"), kinds("ls\npwd"))
        assertEquals(listOf("command:ls", "plain:\\", "plain:pwd"), kinds("ls \\\n  pwd"))
        for (text in listOf("echo \"unclosed", "a 'b\nc' d\n  e", "x=\$(ls | wc -l); echo \${x}#y", "ls \n", ""))
            assertEquals(text, shellTokens(text).joinToString("") { it.text })
        // The shell a command was written for is read from the tool, or from the program it was handed to.
        assertEquals(StepIs.Shell("", "Get-ChildItem", "powershell"), stepOf("PowerShell", """{"command":"Get-ChildItem"}"""))
        assertEquals(StepIs.Shell("", "ls", "powershell"), stepOf("shell", """{"command":["pwsh","-Command","ls"]}"""))
        assertEquals("bash", (stepOf("Bash", """{"command":"ls"}""") as StepIs.Shell).language)
    }
}
