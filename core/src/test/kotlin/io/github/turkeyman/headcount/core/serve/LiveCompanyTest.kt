package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.ConcludedChats
import io.github.turkeyman.headcount.core.TurnStop
import io.github.turkeyman.headcount.core.Reread
import io.github.turkeyman.headcount.core.NoticeList
import io.github.turkeyman.headcount.core.MOST_UNREAD
import io.github.turkeyman.headcount.core.NOTICES
import io.github.turkeyman.headcount.core.announceForm
import io.github.turkeyman.headcount.core.noticesListed
import io.github.turkeyman.headcount.core.noticesWaiting
import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.model.Stoppages
import io.github.turkeyman.headcount.core.handOverForm
import io.github.turkeyman.headcount.core.handsOver
import io.github.turkeyman.headcount.core.isFree
import io.github.turkeyman.headcount.core.workerForm
import io.github.turkeyman.headcount.core.model.Pool
import io.github.turkeyman.headcount.core.model.PullCheck
import io.github.turkeyman.headcount.core.model.PullRefused
import io.github.turkeyman.headcount.core.model.PullTalk
import io.github.turkeyman.headcount.core.model.measures
import io.github.turkeyman.headcount.core.model.standing
import io.github.turkeyman.headcount.core.model.untold
import io.github.turkeyman.headcount.core.model.ProviderStop
import io.github.turkeyman.headcount.core.model.Change
import io.github.turkeyman.headcount.core.model.stateWords
import io.github.turkeyman.headcount.core.model.stopOf
import io.github.turkeyman.headcount.core.GoesOn
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.ArticleSummary
import io.github.turkeyman.headcount.core.model.BlockedTicket
import io.github.turkeyman.headcount.core.model.ReasonCount
import io.github.turkeyman.headcount.core.model.SilentAgent
import io.github.turkeyman.headcount.core.model.StopWeek
import io.github.turkeyman.headcount.core.model.Band
import io.github.turkeyman.headcount.core.model.Changing
import io.github.turkeyman.headcount.core.model.Until
import io.github.turkeyman.headcount.core.model.RunsOn
import io.github.turkeyman.headcount.core.model.WakesOn
import io.github.turkeyman.headcount.core.model.wakesOn
import io.github.turkeyman.headcount.core.model.Bar
import io.github.turkeyman.headcount.core.model.CostRow
import io.github.turkeyman.headcount.core.model.CostTable
import io.github.turkeyman.headcount.core.model.limitsShown
import io.github.turkeyman.headcount.core.model.LimitPart
import io.github.turkeyman.headcount.core.model.partSays
import io.github.turkeyman.headcount.core.model.partTold
import io.github.turkeyman.headcount.core.model.TicketSummary
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.deliverySays
import io.github.turkeyman.headcount.core.model.shut
import io.github.turkeyman.headcount.core.pauseWays
import io.github.turkeyman.headcount.core.model.Turn
import io.github.turkeyman.headcount.core.addPeopleForm
import io.github.turkeyman.headcount.core.concludeForm
import io.github.turkeyman.headcount.core.nameChatForm
import io.github.turkeyman.headcount.core.newChatForm
import io.github.turkeyman.headcount.core.codeForm
import io.github.turkeyman.headcount.core.finishForm
import io.github.turkeyman.headcount.core.itemForm
import io.github.turkeyman.headcount.core.moveTicket
import io.github.turkeyman.headcount.core.ArticleReading
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.TicketWork
import io.github.turkeyman.headcount.core.othersWork
import io.github.turkeyman.headcount.core.statusChoices
import io.github.turkeyman.headcount.core.ticketForm
import io.github.turkeyman.headcount.core.model.ItemState
import io.github.turkeyman.headcount.core.model.Linked
import io.github.turkeyman.headcount.core.model.ProofRun
import io.github.turkeyman.headcount.core.model.SignOff
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.Moved
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.memoryForm
import io.github.turkeyman.headcount.core.articleForm
import io.github.turkeyman.headcount.core.model.MemoryOwner
import io.github.turkeyman.headcount.core.model.MemoryText
import io.github.turkeyman.headcount.core.model.ModelOption
import io.github.turkeyman.headcount.core.model.PromptPart
import io.github.turkeyman.headcount.core.model.Arriving
import io.github.turkeyman.headcount.core.model.SessionPart
import io.github.turkeyman.headcount.core.model.SessionRef
import io.github.turkeyman.headcount.core.model.StepIs
import io.github.turkeyman.headcount.core.model.ToldItem
import io.github.turkeyman.headcount.core.model.Step
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AgentState
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Tone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import io.github.turkeyman.headcount.core.Further
import io.github.turkeyman.headcount.core.model.SearchGroup
import io.github.turkeyman.headcount.core.model.SearchHit
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class LiveCompanyTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val posted = mutableListOf<Pair<String, String>>()
    // A chat that is made while the app is in use: it is not there at first.
    @Volatile private var later = ""
    @Volatile private var noWeeks = false
    // The limits Claude tells of an account, where it tells the week's and Fable's, and the plan told with the accounts; null leaves both as they are.
    @Volatile private var fable: Pair<String, String?>? = null
    @Volatile private var plansFail = false
    private val plansAsked = java.util.concurrent.atomic.AtomicInteger()
    private val limitsAsked = java.util.concurrent.atomic.AtomicInteger()
    // The article on deploying as the company holds it now: its version, who wrote that, and whether it is archived.
    @Volatile private var deploy = Triple(3, "@morgan", false)
    // What the company answers when asked for that article's versions.
    @Volatile private var history = """{"ok":true,"result":[{"version":2,"author":"@riley","note":"","created_at":"2026-01-01T09:00:00Z"},{"version":3,"author":"@morgan","note":"Waiting added","created_at":"2026-01-01T10:00:00Z"},{"version":1,"author":"@ada","note":"First","created_at":"2025-12-31T12:00:00Z"}]}"""
    // The role's memory as the company holds it now; null once it is deleted.
    private val ROLE_NOTE = """{"key":"k2","value":"All of two","summary":"Two","updated_at":"2026-01-01T10:00:00Z","updated_by":"@morgan"}"""
    @Volatile private var k2: String? = ROLE_NOTE
    // Whether the notices were marked as read, whether the answer to that is lost, and whether they cannot be listed.
    @Volatile private var marked = false
    @Volatile private var apart = ""
    @Volatile private var markLost = false
    @Volatile private var inboxFails = false
    @Volatile private var inboxOdd = false
    // A change of model that waits, told with Morgan's model and Ada's; the state Morgan is in while it waits. Null tells none.
    @Volatile private var pendingIn: String? = null
    // The change that waits for Morgan, and whether the server names a second account of the same maker as the one Morgan is on.
    @Volatile private var pendingAs = """{"name":"gpt-sol","runtime":"codex","account":"other","effort":"high"}"""
    @Volatile private var onSecondAccount = false
    // The change that waits for Ada, and whether Ada is between turns in place of working.
    @Volatile private var pendingAda = """{"name":null,"runtime":7,"account":" main ","effort":""}"""
    @Volatile private var adaBetweenTurns = false
    @Volatile private var searchOdd = false
    /** What the server answers when asked of a pull request, by the tool and what it was sent; null for a server that is not asked in a test. */
    @Volatile private var pulls: ((String, String) -> String)? = null
    @Volatile private var held: Pair<java.util.concurrent.CountDownLatch, Boolean>? = null
    // A chat that was concluded while the app is in use: it is not among them at first.
    @Volatile private var ended = ""
    @Volatile private var endedFails = false
    // Whether the server tells of agents their providers stopped: Morgan, whose session failed, and Ada, whose session is alive.
    // [goesOn] is how it answers when asked to let one go on: "told", "refused", "failed" or "lost".
    @Volatile private var stops = false
    // Whether it leaves out which of Morgan's sessions was stopped.
    @Volatile private var stopUnnamed = false
    // Which session it names as the stopped one of Ada, whose live session is S-9; null where it names none.
    @Volatile private var adaStopped: String? = "S-9"
    private val adaSession get() = adaStopped?.let { ",\"session\":\"$it\"" } ?: ""
    @Volatile private var goesOn = "told"
    private val STOP = """{"provider":"OpenAI","kind":"cyber","message":" Flagged <b>here</b>. See T-3. ","link":"https://example.test/why","at":"2026-01-01T11:48:00Z","doing":{"ticket":"T-3","title":"Build it"}"""

    // Whether the server runs as many agents as it can, so that one who is to start has to wait.
    @Volatile private var crowded = false
    // Whether the server tells of models the provider moved agents to: Morgan in full, Ada with one that is no move, and the reader, who is no agent.
    @Volatile private var moved = false
    // Whether the move it tells of on Morgan was for one turn only.
    @Volatile private var movedForATurn = false
    private val MOVED = """{"from":"claude-fable-5","to":"claude-opus-5","by":"claude","reason":"safeguards","text":"Moved by Claude","detail":"Flagged by a classifier","lasts":"session"}"""
    // Whether the company says that its agents are not the reader's to add or manage.
    @Volatile private var noWorkers = false
    // Whether the server pairs companies, and so tells whoever manages this one of its pairs.
    @Volatile private var pairing = false
    private val state = """{"me":"manu","stopped":2,"unread":3,
      "decisions":[{"id":"D-7","kind":"decision","from":"@riley","ticket":"T-3","question":"Which way?","options":["Left","Right"],"status":"open","asked_at":"2026-01-01T10:00:00Z","card":"card-1","why_yours":"You own it","context":null}],
      "accounts":[{"name":"main","provider":"claude","windows":[{"key":"k","duration_ms":18000000,"label":"5-hour","used_pct":16.4,"resets_at":"2026-01-01T13:00:00+00:00"},{"key":"f","label":"Fable","used_pct":95,"resets_at":"2026-01-03T12:00:00+00:00"},{"key":"g","label":"Credit","used_pct":40,"resets_at":null}]}],
      "org":[{"slug":"principal","reports_to":null},{"slug":"manager","reports_to":"principal"},{"slug":"vacant","reports_to":"manager"},{"slug":"coder","title":"Coder","kind":"worker","reports_to":"vacant"}],
      "staff":[
        {"handle":"manu","name":"Manu","display":"Manu","kind":"human","status":"active","positions":[{"slug":"principal","title":"Principal"}],"state":"human","model":null,"pr_links":[]},
        {"handle":"morgan","name":"Morgan","display":"Morgan","kind":"agent","status":"active","positions":[{"slug":"manager","title":"Manager"}],"live":true,"state":"sleeping","model":{"name":"claude-opus-5","runtime":"claude"},"now":"","ticket":null,"warmth":{"state":"cold"},"pr_links":[]},
        {"handle":"ada","name":"Coder long name","display":"Ada","kind":"agent","status":"active","positions":[{"slug":"coder","title":"Coder","kind":"worker"}],"live":true,"state":"working","session":"S-9","model":{"name":"gpt-sol","runtime":"codex"},"now":"Writing tests","ticket":"T-3","waiting":[{"who":"@manu","why":"decision","ref":"D-7","title":"Which way?"}],"warmth":null,"pr_links":[{"number":12,"state":"open","label":"#12"}]},
        {"handle":"loose","name":"Loose","display":"Loose","kind":"agent","status":"active","positions":[],"state":"needs_input","model":null,"pr_links":[]},
        {"handle":"gone","name":"Gone","display":"Gone","kind":"agent","status":"retired","admin_retired":true,"finished_at":"2026-01-01T10:00:00Z","positions":[{"slug":"coder","title":"Coder"}],"state":"retired","model":null,"pr_links":[]}]}"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                fun ok(body: String) = MockResponse().setBody(body)
                return when {
                    Regex("/api/company/acme/session/[^/]+/continue").matches(path) -> {
                        posted += path.removePrefix("/api/company/acme/") to request.body.readUtf8()
                        when (goesOn) {
                            "refused" -> MockResponse().setResponseCode(409).setBody("""{"ok":false,"error":"a newer session has taken its place"}""")
                            "failed" -> MockResponse().setResponseCode(500).setBody("""{"error":"Busy"}""")
                            "lost" -> MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                            "silent" -> ok("{}")
                            else -> ok("""{"told":"It goes on."}""")
                        }
                    }
                    path == "/api/company/acme/state" && stops -> ok(state.replace("\"state\":\"sleeping\"", "\"state\":\"flagged\",\"provider_stop\":$STOP,\"session\":null}")
                        .replace("\"state\":\"working\"", "\"state\":\"flagged\",\"provider_stop\":{\"provider\":null,\"kind\":7,\"message\":\"  \",\"link\":\"javascript:alert(1)\"$adaSession}")
                        .replace("\"state\":\"human\"", "\"state\":\"flagged\",\"provider_stop\":$STOP}")
                        .replace("{\"me\":", "{\"provider_stops\":[$STOP,\"staff\":\"@morgan\"${if (stopUnnamed) "" else ",\"session\":\"S-4\""}},{\"staff\":\"@ada\"$adaSession},{\"staff\":\"\",\"provider\":\"X\"},{\"staff\":7},{\"provider\":\"Y\"}],\"me\":"))
                    path == "/api/company/acme/staff/morgan" && stops -> ok("""{"handle":"morgan","dm":"C-5","effort":null,"resolved":{"account":"main","model":"claude-opus-5"},"active":null,
                        "sessions":[{"id":"S-5","status":"done","model":"claude-opus-5"},{"id":"S-4","status":"failed","model":"gpt-sol","account":"spare","effort":{"value":"low"}}]}""")
                    path == "/api/auth/login" -> ok("""{"token":"hc_sess_1","expires_at":"2099-01-01T00:00:00Z"}""")
                    path == "/api/company/acme/state" && fable != null -> { limitsAsked.incrementAndGet(); ok(state.replace(Regex("\"windows\":\\[.*?\\]\\}\\]"), "\"windows\":[${fable!!.first}]}]")) }
                    path == "/api/company/acme/accounts" && fable != null -> { plansAsked.incrementAndGet()
                        if (plansFail) MockResponse().setResponseCode(403).setBody("""{"error":"Managers only"}""") else ok("""{"accounts":[{"name":"other","usage":{"plan":"max"}},{"name":"main","usage":{"plan":PLAN}}]}""".replace("PLAN", fable!!.second?.let { "\"$it\"" } ?: "null")) }
                    path == "/api/auth/me" -> ok("""{"id":7}""")
                    path == "/api/company/acme/state" && pendingIn != null -> ok(state.replace("\"state\":\"sleeping\"", "\"state\":\"${pendingIn}\",\"effort\":\"low\"" + if (onSecondAccount) ",\"account\":\"spare\"" else "")
                        .let { if (onSecondAccount) it.replace("\"resets_at\":null}]}],", "\"resets_at\":null}]},{\"name\":\"spare\",\"provider\":\"claude\",\"windows\":[]}],") else it }
                        .replace("""{"name":"claude-opus-5","runtime":"claude"}""", """{"name":"claude-opus-5","runtime":"claude","pending":$pendingAs}""")
                        .replace("""{"name":"gpt-sol","runtime":"codex"}""", """{"name":"gpt-sol","runtime":"codex","pending":$pendingAda}""")
                        .let { if (adaBetweenTurns) it.replace("\"state\":\"working\"", "\"state\":\"needs_input\"") else it }
                        .replace(""""state":"human","model":null""", """"state":"human","model":{"name":"x","pending":{"name":"gpt-sol"}}"""))
                    path == "/api/company/acme/conversation-page?mode=discover&query=the%20walrus&limit=40" -> { posted += "discover" to path; ok("""{"rows":[{"id":"C-7","title":"Between the two of them","summary":"Is the walrus still in the footer?"}],"hasMore":false}""") }
                    path == "/api/company/acme/state" -> ok(state.replace("{\"me\":", "{\"places\":{\"taken\":${if (crowded) 3 else 1},\"of\":3},\"me\":").let { if (crowded) it.replace("\"state\":\"sleeping\"", "\"state\":\"queued\"") else it }
                        .let { if (!moved) it else it.replace("\"warmth\":{\"state\":\"cold\"}", "\"warmth\":{\"state\":\"cold\"},\"model_moved\":${if (movedForATurn) MOVED.replace("\"lasts\":\"session\"", "\"lasts\":\"turn\"") else MOVED}").replace("\"warmth\":null", "\"warmth\":null,\"model_moved\":{\"from\":\"gpt-sol\",\"to\":\"gpt-sol\"}")
                            .replace("\"state\":\"human\"", "\"state\":\"human\",\"model_moved\":$MOVED") }
                        .let { if (noWorkers) it.replace("{\"places\":", "{\"worker_controls\":false,\"places\":") else it })
                    path == "/api/company/acme/burn?scope=company&window=7d" -> ok("""{"bucket_s":86400,"scope":{"kind":"company","ref":null,"label":"Acme"},
                        "totals":{"turns":1210,"unpriced_turns":3,"claude":{"turns":900,"api_key":{"turns":100,"usd":12.5},"signin":{"turns":800,"usd":230.25},"unknown":{"turns":0,"usd":null}},
                          "codex_estimate":{"turns":300,"covered_turns":290,"usd":41},"agy_estimate":{"turns":7,"estimated_turns":0,"usd":null},"other_reported":[{"runtime":"aider","usd":0.004}],
                          "tokens":{"input":1500000,"output":250000,"cache_read":34000000,"cache_write":900,"counted_turns":1200}},
                        "series":[{"t":"2025-12-30T00:00:00Z","turns":0,"tokens":{},"unpriced_turns":0},
                          {"t":"2025-12-30T12:00:00Z","turns":2,"tokens":{"input":0,"output":null},"unpriced_turns":0},
                          {"t":"2025-12-30T18:00:00Z","turns":1,"unpriced_turns":0},
                          {"t":"2025-12-31T00:00:00Z","turns":40,"unpriced_turns":2,"tokens":{"input":1000,"output":200,"cache_read":0,"cache_write":0},"claude_api_key_usd":1.5,"claude_signin_usd":2,"claude_unknown_usd":null,"codex_turns":3,"codex_estimate_usd":null,"agy_turns":0,"other_reported_usd":null}],
                        "breakdowns":[{"by":"staff","rows":[{"ref":"@ada","label":"Ada","turns":700,"tokens":20000000,"claude_sdk_usd":180,"codex_turns":2,"codex_estimate_usd":0.5,"agy_turns":0},{"ref":null,"label":"Someone gone","turns":3,"tokens":900,"claude_sdk_usd":null,"codex_turns":3,"codex_estimate_usd":null,"agy_turns":0}]},{"by":"ticket","rows":[]}],
                        "unavailable":[{"account":"old-key"}]}""")
                    path == "/api/company/acme/burn?scope=ticket&window=1h&id=T-3" -> ok("""{"bucket_s":300,"scope":{"kind":"ticket","ref":"T-3","label":"T-3 Build it"},
                        "totals":{"turns":1,"unpriced_turns":0,"claude":{"turns":1,"api_key":{"turns":0,"usd":null},"signin":{"turns":1,"usd":0.5},"unknown":{"turns":0,"usd":null}},"codex_estimate":{"turns":0,"covered_turns":0,"usd":null},"other_reported":[],
                          "tokens":{"input":10,"output":5,"cache_read":0,"cache_write":0,"counted_turns":1}},
                        "series":[{"t":"2026-01-01T11:55:00Z","turns":1,"unpriced_turns":0,"tokens":{"input":10,"output":5,"cache_read":0,"cache_write":0},"claude_signin_usd":0.5}],"breakdowns":[],"unavailable":[]}""")
                    path == "/api/company/acme/accounts/Max%20work/history" -> ok("""{"account":"Max work","plan_estimate":{"30d":{"estimated_turns":4,"usd":120}},
                        "windows":[{"label":"5 hours","used_pct":41.4,"resets_at":"2026-01-01T14:30:00Z","periods":3,"waste_pct":40,
                          "months":[{"month":"2025-12","periods":2,"waste_pct":50},{"month":"2026-01","periods":1,"waste_pct":20}],
                          "resets":[{"detected_at":"2026-01-01T09:30:00Z","previous_used_pct":80,"timing":"due","spend":{"turns":120,"cost_usd":30,"unknown_cost_turns":5,"api_estimate":{"usd":2,"covered_turns":3},"tokens_in":1000,"tokens_out":500,"cache_read":0,"cache_write":0}},
                            {"detected_at":"2025-12-31T20:00:00Z","previous_used_pct":12.6,"timing":"early","spend":{"turns":0}}]},
                          {"label":"Week","used_pct":null,"resets_at":"2026-01-02T08:00:00Z","periods":0,"waste_pct":null,"months":[],"resets":[]}]}""")
                    path == "/api/company/acme/usage-history" -> ok("""[{"account":"Old key","archived":true,"windows":[{"label":"Week","used_pct":90,"resets_at":null,"periods":1,"waste_pct":10,"months":[],"resets":[{"detected_at":"2025-11-03T00:00:00Z","previous_used_pct":90,"timing":"due"}]}]}]""")
                    path == "/api/company/acme/stoppages" -> ok("""{"blocked":[{"ticket":"T-3","title":"Build it","assignee":"@ada","owner":"@morgan","since":"2026-01-01T10:00:00Z","reason":"Waiting on D-7","resolve":"@manu","now":"Half done"},{"ticket":"T-4","title":"Ship it","assignee":null,"owner":"@morgan","since":"2026-01-01T11:00:00Z","reason":null,"resolve":null,"now":"Stuck"}],
                      "silent":[{"who":"@ada","session":"S-9","ticket":"T-3","title":"Build it","owner":"@morgan","since":"2026-01-01T11:30:00Z"},{"who":"@loose","session":"S-2","ticket":null,"title":null,"owner":null,"since":"2026-01-01T09:00:00Z"}],
                      "categories":[{"category":"waiting","help":""},{"category":"blocked","help":""},{"category":"napping","help":""},{"category":"other","help":""}],
                      "counts":[{"category":"waiting","week":3,"total":40},{"category":"blocked","week":0,"total":5},{"category":"napping","week":1,"total":1},{"category":"other","week":2,"total":9}],
                      "weekly":[{"week":"2025-12-08","counts":[{"category":"waiting","count":4},{"category":"blocked","count":0}]},{"week":"2025-12-22","counts":[{"category":"waiting","count":2},{"category":"napping","count":1}]}],
                      "otherReasons":[{"category":"other","reason":"Out of context","week":2,"total":9}],"nudges":{"week":1,"total":12},"silents":{"week":0,"total":3}}""".let { if (noWeeks) it.replace(Regex("\"weekly\":\\[.*\\}\\]\\}\\],"), "\"weekly\":[],") else it })
                    path == "/api/company/acme/conversation-page?mode=mine&status=concluded&limit=40" -> if (endedFails) MockResponse().setResponseCode(500).setBody("""{"error":"Busy"}""") else ok("""{"rows":[$ended{"id":"C-2","title":"Naming","summary":"It is called Headcount.","members":["@manu","@ada","@morgan"]}],"hasMore":true,"nextCursor":"c 2"}""")
                    path == "/api/company/acme/conversation-page?mode=mine&status=concluded&limit=40&cursor=c%202" -> ok("""{"rows":[{"id":"C-1","title":"Old","summary":"","members":["@manu"]}],"hasMore":false,"nextCursor":null}""")
                    path == "/api/company/acme/conversation-page?mode=mine&status=open&limit=100" -> ok("""{"rows":[$later{"id":"C-5","title":"Planning","messages":3,"updated_at":"2026-01-01T11:30:00Z","members":["@manu","@morgan"]},{"id":"C-6","title":"@manu ↔ @design:alex","messages":2,"updated_at":"2026-01-01T11:30:00Z","members":["@manu","@design:alex"],"cross_company":true}]}""")
                    path == "/api/company/acme/tickets" -> ok("""[{"ref":"T-3","title":"Build it","status":"in_progress","assignee":"@ada","now":"Half done","tags":["web"]}]""")
                    path == "/api/company/acme/inbox/read" -> { posted += "inbox/read" to request.body.readUtf8(); marked = true; if (markLost) MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok("""{"ok":true}""") }
                    path == "/api/company/acme/inbox" && inboxOdd -> ok("""{"ok":true}""")
                    path == "/api/company/acme/inbox" && inboxFails -> MockResponse().setResponseCode(500).setBody("""{"error":"Busy"}""")
                    path == "/api/company/acme/inbox" -> ok(("""[
                        {"id":3,"body":"@ada in C-5:91 \"Planning\": done","created_at":"2026-01-01T11:59:30Z","read":0,"type":"message.posted"},
                        {"id":2,"body":"@ada in C-5:90 \"Planning\": nearly","created_at":"2026-01-01T11:50:00Z","read":0,"type":"message.posted"},
                        {"id":1,"body":"@morgan signed off T-3","created_at":"2026-01-01T09:00:00Z","read":0,"type":"ticket.signed_off"},
                        {"id":0,"body":"@ada in C-9:1 \"Old\": seen","created_at":"2026-01-01T08:00:00Z","read":1,"type":"message.posted"},
                        {"id":-1,"body":"Our T-3 is yours to look at.","created_at":"2025-12-31T08:00:00Z","read":1,"urgent":1,"type":"notice.broadcast","cross_company":1,"origin":{"type":"conversation","id":9}}]""").let { if (marked) it.replace("\"read\":0", "\"read\":1") else it })
                    path == "/api/company/acme/staff/morgan" -> ok("""{"handle":"morgan","dm":"C-5"}""")
                    path == "/api/company/acme/staff/ada" -> ok("""{"handle":"ada","dm":null,"system_prompt":"You are Ada.\n\n## Rules\n\nBe brief and kind.","context":{"personal":[{"key":"k1","summary":"One"}],"positions":[{"slug":"coder","title":"Coder","notes":[{"key":"k2","summary":"Two"}]}],"projects":[{"slug":"web","name":"Web","notes":[]}]},"effort":null,"resolved":{"account":"main","model":"claude-opus-5"},"sessions":[{"id":"S-9","status":"running","turns":4,"cost_usd":1.5,"ticket":"T-3","model":"gpt-sol","created_at":"2026-01-01T10:00:00Z","switching":{"pending":{"model":"gpt-sol","account":"other"},"handover":null}},{"id":"S-8","status":"done","turns":2,"ticket":null,"imported":true}],"active":{"session":"S-9","account":"spare","model":"gpt-sol","effort":{"value":"high","levels":["low","high"],"default_effort":"low","override":"high"}}}""")
                    path == "/api/company/acme/memory?scope=coder&key=k2" -> ok(k2 ?: return MockResponse().setResponseCode(404).setBody("""{"error":"No memory k2."}"""))
                    path == "/api/company/acme/memory?scope=coder" -> ok("""{"entries":[${if (k2 == null) "" else """{"key":"k2","summary":"Two"}"""}]}""")
                    path == "/api/company/acme/memory?scope=P%3Aweb" -> ok("""{"entries":[{"key":"taken","summary":"Here already"}]}""")
                    path == "/api/company/acme/accounts" -> ok("""{"accounts":[{"name":"main","usage":{"models":[{"id":"claude-opus-5","default_effort":"high"}]}}]}""")
                    path == "/api/company/acme/model-options" -> ok("""{"models":[{"id":"claude-opus-5","name":"Opus 5","provider":"claude","accounts":["main"],"effort_by_account":{"main":["low","high"]}},{"id":"gpt-sol","name":"gpt-sol","provider":"codex","accounts":["spare","other"],"uses":3},{"id":"gpt-sol-mini","name":"gpt-sol-mini","provider":"codex","accounts":["spare"]}]}""")
                    path == "/api/company/acme/conversation/C-6" -> ok("""{"id":"C-6","cross_company":true,"delivery":"queued","messages":[{"id":95,"author":"@design:alex","at":"2026-01-01T11:50:00Z","body":"Our T-3"}]}""".let { if (apart.isEmpty()) it else it.replace(""""delivery":"queued"""", apart) })
                    path == "/api/company/acme/conversation/C-5?around_id=40&before=8&after=8" -> ok("""{"id":"C-5","messages":[{"id":40,"author":"@ada","at":"2026-01-01T08:00:00Z","body":"early"}]}""")
                    path == "/api/company/acme/conversation/C-2" -> ok("""{"id":"C-2","title":"Naming","agenda":"What to call it","tags":["name"],"members":["@manu","@ada","@morgan"],"status":"concluded","summary":"It is called Headcount.","messages":[]}""")
                    path == "/api/company/acme/conversation/C-5" -> ok("""{"id":"C-5","title":"Planning","members":["@manu","@morgan"],"status":"open","messages":[{"id":90,"author":"@ada","at":"2026-01-01T11:50:00Z","body":"nearly"}]}""")
                    path == "/api/company/acme/ticket/T-3" -> ok("""{"ref":"T-3","title":"Build it","status":"in_progress","assignee":"@ada","owner":"@morgan","priority":"high","now":"Half done","tags":["web"],"project":"P:web",
                        "brief":"## Problem\nIt is missing.\n\nBuild it.","result":null,"parent":{"ref":"T-1","title":"Epic","status":"in_progress"},"review":{"round":2,"reviewer":"@morgan","submitted_at":null,"criteria":[{"id":"clear-text","text":"Plain words"}],"result":{"verdict":"changes_requested","summary":"One thing","findings":[{"priority":"high","location":"a.kt:3","change":"Rename it"}]}},"items":[{"kind":"scope","text":"Sub","state":"open","outcome":null,"sub":{"ref":"T-4","title":"Part","status":"open"}},{"id":31,"kind":"scope","text":"The thing","state":"done","outcome":"Built"},{"id":32,"kind":"check","text":"Tests pass","state":"open","outcome":null}],"kind":"task","label":"build","due_at":"2026-02-01T00:00:00Z","can_edit_code_refs":true,"forge_issue":{"issue_url":"https://github.com/o/r/issues/5"},
                        "milestone":"M-2","created_at":"2026-01-01T06:00:00Z","updated_at":"2026-01-01T11:00:00Z","origin":{"ref":"T-2","title":"Before","status":"done"},"workdirs":["D:/work/r"],
                        "spend":{"turns":12,"unpriced":2,"uncounted":0,"cost_usd":4.2,"tokens_in":310000,"tokens_out":42100,"cache_read":2000000,"cache_write":100000,"estimate":true,"api_estimate":{"usd":0.05,"covered_turns":2}},
                        "links":[{"ref":"kb:deploy","title":"Deploying","note":"How it ships"},{"ref":"V-4","title":null,"note":"Command result R-7"}],
                        "sign_off":{"by":"@morgan","at":"2026-01-01T11:00:00Z","mode":"review","reason":"Both rounds answered.","heads":[{"pr":"https://github.com/o/r/pull/12","head":"4f2a9c01d3e7b5a6"}]},
                        "command_results":[{"id":7,"command":"npm test","exit_code":1,"cwd":"D:/work/r","by":"@ada","started_at":"2026-01-01T10:00:00Z","ended_at":"2026-01-01T10:02:10Z","item_id":32,"note":"","tail":"1 failed","original_bytes":9000,"screenshot_mime":"image/png"}],
                        "depends_on":[{"ref":"T-2"}],"code_refs":[{"id":4,"version":2,"pr_url":"https://github.com/o/r/pull/12","branch":"refs/heads/build","title":null}],"log":{"total":1,"entries":[{"at":"2026-01-01T09:00:00Z","by":"@ada","body":"started"}]}}""")
                    path == "/api/company/acme/session/S-9/record?tail=300" -> ok("""{"total":9,"entries":[{"n":5,"kind":"text","role":"user","name":null,"text":"Go on"},{"n":6,"kind":"call","role":null,"name":"Bash","text":"{\"command\":\"npm test\"}"},{"n":7,"kind":"result","role":null,"name":"Bash","text":"ok"},{"n":8,"kind":"text","role":"assistant","name":null,"text":"Done"}],"live":{"omitted":2,"entries":[{"key":"k1","kind":"call","name":"Read","text":"a.kt","truncated":true}]}}""")
                    path == "/api/company/acme/session/S-9/notices?limit=50" -> ok("""{"more":true,"notices":[{"id":31,"kind":"notice","text":"T-3 was moved.","urgent":true,"state":"waiting","received_at":"2026-01-01T09:00:00Z"},{"id":30,"kind":"typed","from":"@manu","text":"Stop","state":"taken","entry":null,"live_key":null,"received_at":"2026-01-01T11:59:00Z"},{"id":29,"kind":"notice","text":"Old","state":"taken","entry":4,"received_at":"2026-01-01T11:59:00Z"}]}""")
                    path == "/api/company/acme/session/S-8/record?tail=300" && moved -> ok("""{"total":3,"entries":[{"n":1,"kind":"text","role":"assistant","name":null,"text":"Earlier"},
                        {"n":2,"kind":"model_moved","role":"host","name":null,"text":"Fell back","from":null,"to":"claude-sonnet-5","by":"claude","reason":"overload","detail":"529 overloaded","lasts":"turn"},
                        {"n":3,"kind":"model_moved","role":"host","name":null,"text":"Nothing to tell","to":""}],
                        "live":{"entries":[{"key":"k2","kind":"model_moved","role":"host","name":null,"text":"Moved by Claude","from":"claude-fable-5","to":"claude-opus-5","lasts":"session"}]}}""")
                    path == "/api/company/acme/session/S-8/record?tail=300" -> ok("""{"total":1,"entries":[{"n":1,"kind":"text","role":"assistant","name":null,"text":"Earlier"}]}""")
                    path == "/api/company/acme/staff/ada/activity" -> ok("""{"member":"ada","events":[{"id":2,"at":"2026-01-01T11:30:00Z","summary":"T-3: half done","refs":["T-3"]},{"id":1,"at":"2026-01-01T09:00:00Z","summary":"Started T-3","refs":["T-3"]}],"older":null}""")
                    path == "/api/company/acme/attachment/A-4" -> MockResponse().setBody(okio.Buffer().write(byteArrayOf(-119, 80, 78, 71, 0, -1)))
                    path == "/api/company/acme/command-result/7/log" -> ok("all of it\n1 failed")
                    path == "/api/company/acme/command-result/7/screenshot" -> MockResponse().setBody(okio.Buffer().write(byteArrayOf(-119, 80, 78, 71)))
                    path == "/api/company/acme/ticket/T-99" -> MockResponse().setResponseCode(400).setBody("""{"error":"No such ticket"}""")
                    path == "/api/company/acme/projects" -> ok("""{"projects":[{"slug":"web","name":"Web","status":"active","health":"green","now":"Going well","lead":"@morgan"}]}""")
                    path == "/api/company/acme/pr-policy" -> ok("""{"company":5}""")
                    path == "/api/company/acme/pr-policy?project=web" -> ok("""{"company":5,"override":null}""")
                    path == "/api/company/acme/project/web/forge" -> MockResponse().setResponseCode(403).setBody("""{"error":"Only a manager"}""")
                    path == "/api/company/acme/settings" -> MockResponse().setResponseCode(404).setBody("""{"error":"Not found"}""")
                    path == "/api/serve/settings" -> ok("""{"rows":[{"key":"Loopback port","observed":"4780"}]}""")
                    path == "/api/serve/admin" -> ok("""{"users":[{"id":1,"username":"manu","display_name":"Manu","is_server_admin":true,"disabled_at":null}],"grants":[{"user_id":1,"company_id":"acme","staff_id":1}],"companies":[{"id":"acme","name":"Acme"}]}""")
                    path == "/api/serve/admin/users/disabled" -> { posted += path to request.body.readUtf8(); ok("""{"ok":true}""") }
                    path == "/api/auth/sessions" -> ok("""{"current":7,"sessions":[{"id":7,"device":"Headcount for Android on Pixel","created_at":"2026-01-01T09:00:00Z","last_seen_at":"2026-01-01T11:58:00Z","remembered":true,"expires_at":"2026-01-31T09:00:00Z"},{"id":5,"device":"","created_at":"2025-12-30T09:00:00Z","last_seen_at":"2025-12-30T10:00:00Z","remembered":false}]}""")
                    path == "/api/auth/sessions/revoke" || path == "/api/auth/tokens/revoke" -> { posted += path to request.body.readUtf8(); ok("""{"ok":true}""") }
                    path == "/api/auth/tokens" && request.method == "POST" -> { posted += path to request.body.readUtf8(); ok("""{"token":"hc_pat_new"}""") }
                    path == "/api/auth/tokens" -> ok("""{"tokens":[{"id":3,"label":"Report","scope":"read","prefix":"hc_pat_ab","company_ids":["acme"],"expires_at":null,"last_used_at":null,"revoked_at":null},{"id":2,"label":"Old","scope":"read","prefix":"x","revoked_at":"2025-01-01T00:00:00Z"}],"companies":[{"id":"acme","name":"Acme"}]}""")
                    path.startsWith("/api/company/acme/tool/") -> {
                        val tool = path.substringAfterLast('/')
                        posted += tool to request.body.readUtf8()
                        // The company looks through what it has written a batch at a time; the second batch may be one it cannot give.
                        if (tool == "knowledge_query") return if ("\"continuation\"" !in posted.last().second) ok("""{"ok":true,"result":{"articles":[{"ref":"kb:errors","title":"How errors are written","tags":["words"],"snippet":"Say what to do."}],"conversations":[],"tickets":[],
                            "counts":{"articles":1,"conversations":0,"tickets":0},"tags":[],"complete":false,"continuation":"abc.def"}}""")
                        else if (searchOdd) ok("""{"ok":true,"result":"Looked."}""")
                        else ok("""{"ok":true,"result":{"articles":[],"conversations":[{"ref":"C-4","title":"Footer","tags":[],"snippet":null,"status":"open"}],"tickets":[{"ref":"T-9","title":"Old footer","tags":[],"snippet":"The walrus goes.","status":"cancelled"}],
                            "counts":{"articles":0,"conversations":1,"tickets":1},"tags":[],"complete":true,"continuation":null}}""")
                        // Serve holds its answer to this one back, and then refuses it or never answers.
                        if (tool == "session_interrupt") held?.let { (gate, lost) ->
                            gate.await()
                            return if (lost) MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST) else ok("""{"ok":false,"error":"That turn is over."}""")
                        }
                        // Serve takes this one and answers that it is too busy, which invites another try.
                        if (tool == "ticket_update" && "\"cancelled\"" in posted.last().second) return MockResponse().setResponseCode(503).setHeader("Retry-After", "0").setBody("""{"error":"Busy"}""")
                        // Serve takes this one and its answer never arrives.
                        if (tool == "ticket_update" && "\"blocked\"" in posted.last().second) return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        // An article is read as it stands, and written unless it is at another version than the one named.
                        if (tool == "kb_read" && "kb:broken" in posted.last().second) return MockResponse().setResponseCode(500).setBody("""{"error":"The database is locked."}""")
                        if (tool == "kb_read" && "kb:private" in posted.last().second) return MockResponse().setResponseCode(403).setBody("""{"error":"Not yours to read."}""")
                        if (tool == "kb_read" && "kb:odd" in posted.last().second) return ok("""{"ok":false,"error":"The knowledge base is being moved."}""")
                        if (tool == "kb_read" && "kb:unnumbered" in posted.last().second) return ok("""{"ok":true,"result":{"slug":"kb:unnumbered","title":"Unnumbered","body":"Text.","tags":[],"updated_at":"2026-01-01T10:00:00Z","updated_by":"@morgan","version":"three"}}""")
                        if (tool == "kb_read" && "\"version\":2" in posted.last().second) return ok("""{"ok":true,"result":{"slug":"kb:deploy","title":"Deploying, before","body":"Push, then hope.","tags":["ops","ship"],"updated_at":"2026-01-01T10:00:00Z","updated_by":"${deploy.second}","version":2,"latest_version":${deploy.first},"archived":${deploy.third}}}""")
                        if (tool == "kb_read" && "\"version\":1" in posted.last().second) return ok("""{"ok":false,"error":"kb:deploy has no version 1"}""")
                        if (tool == "kb_read" && "\"version\":9" in posted.last().second) return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        // Answers that are not the version asked for: the article as it is now, nothing at all, and one without its text.
                        if (tool == "kb_read" && "\"version\":5" in posted.last().second) return ok("""{"ok":true,"result":{"slug":"kb:deploy","title":"Deploying","body":"Push, then wait.","tags":[],"updated_at":"2026-01-01T10:00:00Z","updated_by":"@morgan","version":${deploy.first}}}""")
                        if (tool == "kb_read" && "\"version\":6" in posted.last().second) return ok("""{"ok":true,"result":{}}""")
                        if (tool == "kb_read" && "\"version\":7" in posted.last().second) return ok("""{"ok":true,"result":{"slug":"kb:deploy","title":"Deploying","version":7}}""")
                        if (tool in listOf("pr_get", "forge_ci_runs", "forge_artifact_status", "pr_comments")) pulls?.let { return ok(it(tool, posted.last().second)) }
                        if (tool == "kb_history") return ok(history)
                        if (tool == "kb_read") return if ("kb:gone" in posted.last().second) ok("""{"ok":false,"error":"No such knowledge base article: kb:gone"}""")
                            else ok("""{"ok":true,"result":{"slug":"kb:deploy","title":"Deploying","body":"Push, then wait.","tags":["ops","ship"],"updated_at":"2026-01-01T10:00:00Z","updated_by":"${deploy.second}","version":${deploy.first},"archived":${deploy.third}}}""")
                        if (tool == "kb_write" && "\"lost\"" in posted.last().second) return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        if (tool == "kb_write" && "\"locked\"" in posted.last().second) return ok("""{"ok":false,"error":"Only its author may change it."}""")
                        if (tool == "kb_write" && "\"raced\"" in posted.last().second) { deploy = Triple(5, "@riley", false); return MockResponse().setResponseCode(409).setBody("""{"error":"The article changed since it was read.","code":"VERSION_CHANGED"}""") }
                        if (tool == "kb_write") return ok(if ("\"slug\"" in posted.last().second) """{"ok":true,"result":{"slug":"kb:deploy","version":${deploy.first + 1}}}""" else """{"ok":true,"result":{"slug":"kb:how-we-ship"}}""")
                        // Serve refuses to write this memory down, and takes another in without its answer ever arriving.
                        if (tool == "context_set" && "\"locked\"" in posted.last().second) return ok("""{"ok":false,"error":"Only a manager may change a role's memories."}""")
                        // Serve finds this memory changed since it was read, as somebody writes it at that moment. It says so
                        // as a conflict; an older one said it in an answer that was otherwise in order.
                        if (tool == "context_set" && "\"raced\"" in posted.last().second) { k2 = ROLE_NOTE.replace("10:00:00Z", "12:00:00Z").replace("@morgan", "@riley"); return MockResponse().setResponseCode(409).setBody("""{"error":"The memory changed since it was read.","code":"VERSION_CHANGED"}""") }
                        if (tool == "context_set" && "\"clashed\"" in posted.last().second) { k2 = ROLE_NOTE.replace("10:00:00Z", "13:00:00Z").replace("@morgan", "@quinn"); return ok("""{"ok":false,"error":"The memory changed since it was read.","code":"VERSION_CHANGED"}""") }
                        if (tool.startsWith("context_") && "\"lost\"" in posted.last().second) return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        // Serve takes this message in and its answer never arrives.
                        if (tool == "conv_post" && "never answered" in posted.last().second) return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        ok(if (tool == "worker_spawn") """{"ok":true,"result":{"worker":"@w1","session":"S-12"}}""" else if (tool == "ticket_create") """{"ok":true,"result":"T-9 created and assigned to @ada."}""" else if (tool == "conv_open" && "\"title\"" in posted.last().second) """{"ok":true,"result":"Opened C-12 with @ada, @morgan."}""" else if (tool == "item_set" && "\"reason\"" !in posted.last().second) """{"ok":false,"error":"Say why: @ada works on this."}""" else if (tool == "subscriptions") """{"ok":true,"result":[{"id":4,"target_type":"ticket","target":"T-3","project":null,"unassigned_only":0}]}""" else if (tool == "staff_delete") """{"ok":true,"result":{"files_failed":["D:/homes/gone/notes.md"],"native_unresolved":["thread 7"],"tombstone":1}}""" else if (tool == "search") """{"ok":true,"result":{"articles":[{"ref":"kb:deploy","title":"Deploying","tags":["process"],"updated_at":"2026-01-01"}]}}""" else """{"ok":true,"result":"Posted"}""")
                    }
                    path == "/api/company/acme/pairs" && pairing -> ok("""{"server":"s-1","company":"c-1","pairs":[],"chats":[]}""")
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"Not found"}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() { scope.cancel(); server.shutdown() }

    @Test fun `everything written is looked through a batch at a time, with what was said in chats beside it`() = runBlocking {
        val company = open()
        val told = company.search("the walrus").toList().last()
        assertEquals(Further(listOf(
            SearchGroup("Knowledge", listOf(SearchHit(Address.article("errors"), "How errors are written", "words", "Say what to do."))),
            SearchGroup("Chats", listOf(SearchHit(Address.chat("C-4"), "Footer", "C-4"), SearchHit(Address.chat("C-7"), "Between the two of them", "C-7", "Is the walrus still in the footer?"))),
            SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9", "The walrus goes."))))), told)
        assertEquals(listOf("""{"query":"the walrus","tags":[],"types":[]}""", """{"query":"the walrus","tags":[],"types":[],"continuation":"abc.def"}"""), posted.filter { it.first == "knowledge_query" }.map { it.second })
        assertEquals(1, posted.count { it.first == "discover" })

        // An answer that does not say whether more is to come is not taken for the end: what was found stays, and it is said not to be all.
        searchOdd = true
        val odd = company.search("the walrus").toList().last()
        assertTrue(odd.failed)
        assertEquals(listOf("Knowledge", "Chats"), odd.groups.map { it.title })
    }

    @Test fun `the page on other companies is listed only where the server tells of the company's pairs`() {
        // One that pairs companies: the page stands last among the company's own, before the server's.
        pairing = true
        val pages = open().settings()
        val at = pages.indexOfFirst { it.id == "pairs" }
        assertEquals(listOf("Company", "Other companies"), pages[at].let { listOf(it.scope, it.title) })
        assertEquals(listOf(true, false), listOf(pages[at - 1].scope == "Company", pages.drop(at + 1).any { it.scope == "Company" }))
        // One that does not is not shown the page. It is asked again once the settings were opened without it, and shows it from then.
        pairing = false
        val company = open()
        assertEquals(false, company.settings().any { it.id == "pairs" })
        pairing = true
        // The company is read again only while it is watched, as it is on the screen.
        runBlocking {
            val watching = launch(kotlinx.coroutines.Dispatchers.Default) { company.snapshot.collect {} }
            try { kotlinx.coroutines.withTimeout(20_000) { while (company.settings().none { it.id == "pairs" }) kotlinx.coroutines.delay(100) } }
            finally { watching.cancel() }
        }
        assertTrue(company.settings().any { it.id == "pairs" })
    }

    @Test fun `adding an agent is offered unless the company says its agents are not the reader's to manage`() {
        assertEquals(listOf(false, true), listOf(open().hire()!!.first, open().hire(first = true)!!.first))
        noWorkers = true
        assertEquals(null, open().hire())
    }

    private fun open(notes: Notebook? = null, clock: () -> Instant = { Instant.parse("2026-01-01T12:00:00Z") }): LiveCompany = runBlocking {
        val session = ServeSession(server.url("/").toString().trimEnd('/'), OkHttpClient(), MemoryCredentialStore(), { 0 }) {}
        session.signIn("manu", "secret", remember = false)
        LiveCompany.open(ServeClient(session), CompanyEntry("acme", "Acme"), scope, clock, ZoneOffset.UTC, notes)
    }

    @Test fun `what was read is kept between runs, and a chat read since its notice no longer waits`() = runBlocking {
        var kept: String? = null
        val notes = object : Notebook { override fun read() = kept; override fun write(text: String) { kept = text } }
        val before = open(notes)
        assertTrue(before.snapshot.value.attention.any { it.address.key == "chat/C-5" })
        before.talk(Address.chat("C-5")).first()
        assertTrue(kept!!.contains(""""C-5":3"""))
        // The next run starts from what was written: the chat is read up to where it stood, and its notices are seen.
        val after = open(notes).snapshot.value
        assertTrue(after.attention.none { it.address.key == "chat/C-5" })
        assertEquals(0, after.chats.first { it.id == "C-5" }.unread)
        // What was kept and cannot be read counts as nothing kept.
        kept = "not json"
        assertTrue(open(notes).snapshot.value.attention.any { it.address.key == "chat/C-5" })
    }

    @Test fun `the team is drawn from positions and retired workers are left out`() {
        val company = open()
        val now = company.snapshot.value
        assertEquals("manu", company.me.handle)
        assertEquals(listOf("manu", "morgan", "ada", "loose"), now.people.map { it.handle })
        assertNull(now.person("manu")!!.reportsTo)
        assertEquals("manu", now.person("morgan")!!.reportsTo)
        // The position above Ada's is held by nobody, so she reports to whoever holds the next one up.
        assertEquals("morgan", now.person("ada")!!.reportsTo)
        // Someone with no position is still found under the reader.
        assertEquals("manu", now.person("loose")!!.reportsTo)
        assertEquals(AgentState.Working, now.person("ada")!!.state)
        assertEquals("Writing tests", now.person("ada")!!.doing)
        assertEquals(listOf("T-3"), now.person("ada")!!.tickets)
        assertEquals(listOf("12"), now.person("ada")!!.prs)
        assertEquals("main", now.person("morgan")!!.account)
        assertNull(now.person("ada")!!.account)
    }

    @Test fun `an agent with a change of model waiting is shown as it will wake unless it is in a turn, and says what it has or changes to`() {
        assertEquals(listOf(null, null, null, null), open().snapshot.value.let { now -> listOf(now.person("morgan")!!.until, now.person("morgan")!!.changing, now.person("ada")!!.until, now.person("ada")!!.changing) })
        // Not in a turn: the model and account it will wake on are shown, and what it has until then is kept.
        pendingIn = "sleeping"
        val now = open().snapshot.value
        val morgan = now.person("morgan")!!
        assertEquals(listOf("gpt-sol", "other", Until("claude-opus-5", "main", "low"), null), listOf(morgan.model, morgan.account, morgan.until, morgan.changing))
        assertEquals("From its next turn. Until then: claude-opus-5 · low on main", morgan.until!!.says)
        // Its badge is of what it will wake on, with that effort, though the account is not among those whose limits are known here.
        assertEquals(RunsOn("gpt-sol", "sol", "openai", false, 3, "high", "other", 0), now.runsOn(morgan))
        // An account and a model left to their defaults are drawn too, by what runs them.
        pendingAs = """{"name":null,"runtime":"codex","account":null,"effort":null}"""
        assertEquals(RunsOn("Default model", "sol", "openai", false, 0, null, null, 0), open().snapshot.value.let { it.runsOn(it.person("morgan")!!) })
        // One that goes to an account known here is drawn with how full that is.
        pendingAs = """{"name":"claude-fable-5","runtime":"claude","account":"main"}"""
        assertEquals(RunsOn("claude-fable-5", "fable", "anthropic", false, 0, null, "main", 95), open().snapshot.value.let { it.runsOn(it.person("morgan")!!) })
        // Two that wake on a model left to its default, by different makers, are each drawn by their own.
        pendingAs = """{"name":null,"runtime":"codex","account":null}"""
        pendingAda = """{"name":null,"runtime":"claude","account":null}"""
        adaBetweenTurns = true
        val both = open().snapshot.value
        assertEquals(listOf(RunsOn("Default model", "sol", "openai", false, 0, null, null, 0), RunsOn("Default model", "sonnet", "anthropic", false, 0, null, null, 0)),
            listOf("morgan", "ada").map { both.runsOn(both.person(it)!!) })
        adaBetweenTurns = false
        pendingAda = """{"name":null,"runtime":7,"account":" main ","effort":""}"""
        // What it has until then is on the account the server names for it, not the first of that maker.
        onSecondAccount = true
        assertEquals(Until("claude-opus-5", "spare", "low"), open().snapshot.value.person("morgan")!!.until)
        onSecondAccount = false
        pendingAs = """{"name":"gpt-sol","runtime":"codex","account":"other","effort":"high"}"""
        // In a turn: what it runs on is shown, and what it changes to is said. A model left to the account is its default.
        val ada = now.person("ada")!!
        assertEquals(listOf("gpt-sol", null, Changing(null, "main")), listOf(ada.model, ada.until, ada.changing))
        assertEquals("Changes to its default model on main at its next turn", ada.changing!!.says)
        // The reader is no agent.
        assertEquals(listOf("x", null, null), now.person("manu")!!.let { listOf(it.model, it.until, it.changing) })
        // One whose last turn still ends is in a turn.
        pendingIn = "pausing"
        val turning = open().snapshot.value
        assertEquals(listOf("claude-opus-5", "main", null, Changing("gpt-sol", "other")), turning.person("morgan")!!.let { listOf(it.model, it.account, it.until, it.changing) })
        assertEquals(RunsOn("claude-opus-5", "opus", "anthropic", false, 0, null, "main", 95), turning.runsOn(turning.person("morgan")!!))
        assertEquals("Changes to gpt-sol on other at its next turn", Changing("gpt-sol", "other").says)
        // What waits is read as text that says something; what is left to a default is null, and what is no change is none.
        fun read(json: String) = wakesOn(kotlinx.serialization.json.Json.parseToJsonElement(json))
        assertEquals(WakesOn("a", "claude", "main", "high"), read("""{"name":"a","runtime":"claude","account":"main","effort":"high"}"""))
        assertEquals(WakesOn(null, null, null, null), read("""{"name":7,"runtime":null,"account":"  "}"""))
        assertEquals(listOf(null, null, null, null), listOf("null", """"gpt-sol"""", "[]", "true").map(::read))
        assertNull(wakesOn(null))
        assertEquals(listOf("From its next turn. Until then: its default model", "From its next turn. Until then: a · high", "Changes to its default model at its next turn"),
            listOf(Until(null, null, null).says, Until("a", null, "high").says, Changing(null, null).says))
    }

    @Test fun `a limit shows how much is used, how far through it is and when it ends`() {
        val windows = open().snapshot.value.accounts.single().windows
        val window = windows[0]
        // A limit Serve gives no length is an allowance: it has no place in a period, and its use alone colours it.
        assertNull(windows[1].elapsed)
        assertEquals("2 d", windows[1].resets)
        assertEquals(Tone.Failed, windows[1].tone)
        assertNull(windows[2].elapsed)
        assertEquals("", windows[2].resets)
        assertEquals(Tone.Working, windows[2].tone)
        assertEquals(16, window.used)
        assertEquals(80, window.elapsed)
        assertEquals("1 h", window.resets)
        assertEquals("Anthropic", open().snapshot.value.accounts.single().maker)
    }

    @Test fun `Fable's part of the week stands in the weekly limit only on a plan told as max, where both limits are told and reset together`() {
        fun limits(fableUsed: String = "30", fableEnds: String = "2026-01-03T12:00:01Z", weekUsed: String = "40.4", fableKey: String = "claude:model:claude-fable-5") =
            """{"key":"claude:seven_day","duration_ms":604800000,"label":"Weekly","used_pct":$weekUsed,"resets_at":"2026-01-03T12:00:00Z"},{"key":"$fableKey","label":"Fable","used_pct":$fableUsed,"resets_at":"$fableEnds"}"""
        fun week(told: String, plan: String? = "max") = run { fable = told to plan; open().snapshot.value.accounts.single().windows.first { it.label == "Weekly" } }
        // Half of Fable's figure is its part of the week, said as about; the limit of Fable's own stands beside it as before.
        val shown = week(limits())
        assertEquals(LimitPart("Fable", 15, 15.0), shown.part)
        assertEquals(listOf(40, "about 15% by Fable, 25% by other models", "Fable used about 15% of the limit, other models 25%."), listOf(shown.used, shown.partSays, shown.partTold))
        assertEquals(listOf(null, 30), open().snapshot.value.accounts.single().windows.first { it.label == "Fable" }.let { listOf(it.part, it.used) })
        // It is never more than was used of the week, and its whole number never more than the week's.
        assertEquals(LimitPart("Fable", 40, 40.4), week(limits(fableUsed = "95")).part)
        assertEquals(LimitPart("Fable", 0, 0.0), week(limits(fableUsed = "-3")).part)
        // A plan told by another name, or not told, is not known to keep the half.
        for (plan in listOf("max_20x", "pro", "MAX", null)) assertNull(plan, week(limits(), plan).part)
        // Up to a minute apart the two reset together; further apart they are two limits, and so are ones whose time is not told.
        assertEquals(15, week(limits(fableEnds = "2026-01-03T12:01:00Z")).part?.used)
        assertEquals(15, week(limits(fableEnds = "2026-01-03T11:59:00Z")).part?.used)
        for (ends in listOf("2026-01-03T12:01:01Z", "2026-01-04T12:00:00Z", "soon")) assertNull(ends, week(limits(fableEnds = ends)).part)
        // A figure that is not told, or not as a number, and a limit that is not Fable's give no part.
        for (odd in listOf(limits(fableUsed = "null"), limits(fableUsed = "\"30\""), limits(weekUsed = "null"), limits(fableKey = "claude:model:claude-opus-5"), limits(fableKey = "codex:model:fable")))
            assertNull(odd, week(odd).part)
        assertEquals(15, week(limits(fableKey = "claude:model:Claude-FABLE-5-2")).part?.used)
    }

    @Test fun `the plan of an account is asked for only where a bar could be divided, seldom, and the bar is whole where it cannot be read`() {
        // No account tells both limits: the plan is not asked for, and no bar is divided.
        fable = """{"key":"claude:seven_day","label":"Weekly","used_pct":40,"resets_at":"2026-01-03T12:00:00Z"}""" to "max"
        assertNull(open().snapshot.value.accounts.single().windows.single().part)
        assertEquals(0, plansAsked.get())
        // Where it cannot be read the bar is drawn whole.
        fable = """{"key":"claude:seven_day","label":"Weekly","used_pct":40,"resets_at":"2026-01-03T12:00:00Z"},{"key":"claude:model:fable","label":"Fable","used_pct":30,"resets_at":"2026-01-03T12:00:00Z"}""" to "max"
        plansFail = true
        assertNull(open().snapshot.value.accounts.single().windows.first().part)
        assertEquals(1, plansAsked.get())
        plansFail = false
        assertEquals(15, open().snapshot.value.accounts.single().windows.first().part?.used)
    }

    @Test fun `a plan is read again only after a while, and one that cannot be read again no longer divides the bar`() = runBlocking {
        fable = """{"key":"claude:seven_day","label":"Weekly","used_pct":40,"resets_at":"2026-01-03T12:00:00Z"},{"key":"claude:model:fable","label":"Fable","used_pct":30,"resets_at":"2026-01-03T12:00:00Z"}""" to "max"
        val at = java.util.concurrent.atomic.AtomicReference(Instant.parse("2026-01-01T12:00:00Z"))
        val company = open(clock = { at.get() })
        fun part() = company.snapshot.value.accounts.single().windows.first().part
        assertEquals(listOf(15, 1), listOf(part()?.used, plansAsked.get()))
        // The company is read again by itself while someone looks at it.
        val looking = scope.launch { company.snapshot.collect {} }
        suspend fun round() { val before = limitsAsked.get(); kotlinx.coroutines.withTimeout(20_000) { while (limitsAsked.get() == before) kotlinx.coroutines.delay(20) }; kotlinx.coroutines.delay(500) }
        try {
            // Soon after, the plan is not asked for again, though it could not be read: what was read stands.
            plansFail = true
            at.set(Instant.parse("2026-01-01T12:09:00Z"))
            round()
            assertEquals(listOf(15, 1), listOf(part()?.used, plansAsked.get()))
            // After a while it is asked for again. It cannot be read, so the plan read before no longer stands and the bar is whole.
            at.set(Instant.parse("2026-01-01T12:11:00Z"))
            kotlinx.coroutines.withTimeout(20_000) { while (part() != null) kotlinx.coroutines.delay(20) }
            assertEquals(2, plansAsked.get())
        } finally { looking.cancel() }
    }

    @Test fun `decisions come first, then one row for each thing unread notices are about`() {
        val attention = open().snapshot.value.attention
        assertEquals(listOf(AttentionKind.Decision, AttentionKind.Chat, AttentionKind.Notice), attention.map { it.kind })
        assertEquals(listOf("decision/D-7", "chat/C-5", "ticket/T-3"), attention.map { it.address.key })
        assertEquals("Planning", attention[1].title)
        assertEquals("2 new messages · just now", attention[1].detail)
        assertEquals("Asked 2 h ago · T-3", attention[0].detail)
    }

    @Test fun `lists carry chats, tickets and articles`() {
        val now = open().snapshot.value
        assertEquals("3 messages · 30 min ago", now.chats.first().last)
        assertEquals(listOf("manu", "morgan"), now.chats.first().members)
        // A chat is read up to where it stood when first met, so nothing in it is unread yet.
        assertEquals(listOf(0, 0), now.chats.map { it.unread })
        assertEquals(listOf(false, true), now.chats.map { it.peer })
        assertEquals("With @design:alex, of another company", now.describe(Address.chat("C-6")).subtitle)
        assertEquals("in progress", now.tickets.single().status)
        assertEquals("deploy", now.articles.single().slug)
    }

    @Test fun `a chat with another company tells what is held or refused, and takes only what is said in the shape it is sent in`() = runBlocking {
        val company = open()
        suspend fun read(said: String): Talk { apart = said; return company.talk(Address.chat("C-6")).first() }
        val held = read(""""delivery":"held","sending":"apart","waiting":2,"certain":true""")
        assertEquals(listOf("held", "apart", null, 2, true), listOf(held.delivery, held.sending, held.refused, held.waiting, held.certain))
        assertEquals("Your last 2 messages wait here: the two companies are not paired at present. They are sent by themselves once a manager of each has agreed.", held.deliverySays)
        assertEquals("Nothing more can be sent until a manager of each company has agreed to pair them.", held.shut)
        val refused = read(""""delivery":"refused","sending":"closed","refused":"They ended the pairing.","waiting":0""")
        assertEquals("Not delivered. Their company did not accept this chat: They ended the pairing.", refused.deliverySays)
        assertEquals("This chat takes no more messages.", refused.shut)
        // A chat from before pairs: the server marks it, and nothing is promised of what waits in it.
        val old = read(""""delivery":"held","sending":"apart","waiting":1,"certain":false""")
        assertEquals("Your last message waits here, and pairing the companies will not send it. It can no longer be told for certain which company this chat was with.", old.deliverySays)
        assertEquals("This chat takes no more messages.", old.shut)
        // Said in another shape, each is as if it was not said, and the chat stays open.
        val odd = read(""""delivery":"queued","sending":"shut","refused":7,"waiting":"3","certain":"false"""")
        assertEquals(listOf<Any?>(null, null, null, null, null), listOf(odd.sending, odd.refused, odd.waiting, odd.certain, odd.shut))
        assertEquals("Your last message is on its way to their company.", odd.deliverySays)
    }

    @Test fun `a chat with another company marks what they wrote, and a post from further back is read with those around it`() = runBlocking {
        val company = open()
        val talk = company.talk(Address.chat("C-6")).first()
        assertEquals(listOf(true, "queued", listOf("design:alex" to true)), listOf(talk.peer, talk.delivery, talk.messages.map { it.from to it.afar }))
        val own = company.talk(Address("chat/C-5:40")).first()
        assertEquals(listOf(false, null, listOf("ada" to false)), listOf(own.peer, own.delivery, own.messages.map { it.from to it.afar }))
        assertEquals(listOf(40L), company.talkAround(Address("chat/C-5:40"), "40").map { it.id })
    }

    @Test fun `a pull request's view is told what GitHub says of it, and the lists show its title and state after`() = runBlocking {
        val time = java.util.concurrent.atomic.AtomicReference(Instant.parse("2026-01-01T12:00:00Z"))
        val company = open(clock = { time.get() })
        fun asked(tool: String) = synchronized(posted) { posted.filter { it.first == tool }.map { it.second } }
        // A server from before it told the address names one by its number alone; a ticket names it by its address.
        assertEquals(listOf("12" to "#12"), company.snapshot.value.person("ada")!!.prs.map { it to company.snapshot.value.pullCalled(it) })
        assertEquals(listOf("o/r#12"), company.ticket("T-3")!!.prs)
        // GitHub is not waited for: the server answers with the number of a read it has begun, and is asked how that went.
        pulls = { tool, said ->
            when (tool) {
                "pr_get" -> """{"ok":true,"result":{"status":"pending","operation":5}}"""
                "forge_artifact_status" -> if ("\"operation\":5" in said) """{"ok":true,"result":{"status":"ready","pull_request":{"title":"Build it","author":"ada-gh","body":"Does it.","state":"open","draft":false,
                    "head_branch":"build","base":"main","mergeable":true,"commits":1,"changed_files":2,"additions":3,"deletions":4}}}""" else """{"ok":false,"error":"No such read."}"""
                "forge_ci_runs" -> """{"ok":true,"result":{"runs":[{"workflow":"CI","status":"completed","conclusion":"failure","url":"https://github.com/o/r/actions/runs/1"}]}}"""
                else -> """{"ok":false,"error":"This pull request is not linked to a live ticket"}"""
            }
        }
        val told = company.readPull("o/r#12")
        assertEquals(listOf("failed", "Build it", "ada-gh", "just now"), listOf(told.state, told.about?.title, told.about?.by, told.read))
        assertEquals(listOf(PullCheck("CI", "failed", "https://github.com/o/r/actions/runs/1")), told.checks)
        // What the server refuses is said in its own words, part by part.
        assertEquals(listOf(null, PullRefused(talk = "This pull request is not linked to a live ticket")), listOf(told.talk, told.refused))
        assertEquals(listOf("No conflicts with main.", listOf("build into main", "1 commit", "2 files", "+3 −4")), listOf(told.standing("failed"), told.about!!.measures))
        assertEquals(listOf(listOf("""{"pr":"https://github.com/o/r/pull/12"}"""), listOf("""{"url":"https://github.com/o/r/pull/12"}"""), listOf("""{"operation":5}"""), listOf("""{"pr":"https://github.com/o/r/pull/12"}""")),
            listOf("pr_get", "forge_ci_runs", "forge_artifact_status", "pr_comments").map(::asked))
        // Opened again within two minutes it is told what it was, and how long ago that was. GitHub is asked anew when the reader asks, and once that time is over.
        time.set(time.get().plusSeconds(90))
        assertEquals(listOf<Any?>("1 min ago", 1), listOf(company.readPull("o/r#12").read, asked("pr_get").size))
        company.readPull("o/r#12", again = true)
        assertEquals(2, asked("pr_get").size)
        time.set(time.get().plusSeconds(121))
        company.readPull("o/r#12")
        assertEquals(3, asked("pr_get").size)
        // What it said of the title and state is kept, so the lists show it too, under the name its repository gives it.
        val later = kotlinx.coroutines.withTimeout(20_000) { company.snapshot.first { it.pullOf("o/r#12")?.title == "Build it" } }
        assertEquals(listOf("failed", "r#12", "T-3", "just now"), later.pullOf("o/r#12")!!.let { listOf(it.state, it.label, it.ticket, it.read) })
        assertEquals(listOf("Build it", "r#12", "Checks failed"), later.describe(Address.pull("o/r#12")).let { listOf(it.title, it.short, it.subtitle) })
        // A read GitHub failed is a refusal of that part, in the server's words.
        pulls = { tool, _ -> if (tool == "pr_get") """{"ok":true,"result":{"status":"failed","error":"GitHub rate limited this read. Try again later."}}""" else """{"ok":true,"result":{"runs":[],"reviews":[]}}""" }
        val limited = company.readPull("o/r#12", again = true)
        assertEquals(listOf(null, null, PullRefused(about = "GitHub rate limited this read. Try again later."), emptyList<PullCheck>(), PullTalk(emptyList(), emptyList())), listOf(limited.state, limited.about, limited.refused, limited.checks, limited.talk))
        // A server from before it could be asked of a pull request tells nothing, and that is no refusal.
        pulls = { tool, _ -> """{"ok":false,"error":"No such tool: $tool"}""" }
        val old = company.readPull("o/r#12", again = true)
        assertEquals(listOf(null, null, null, null, PullRefused()), listOf(old.state, old.about, old.checks, old.talk, old.refused))
        assertEquals("This server tells no more of a pull request than its state. The rest is on GitHub.", old.untold)
        // One the server gave no address of cannot be asked for, and a name that is no pull request's is not known.
        assertEquals(listOf("The server did not say where this pull request is.", "This pull request is not known here."),
            listOf("12", "not one").map { name -> assertThrows(ServeUnavailable::class.java) { runBlocking { company.readPull(name) } }.message })
    }

    @Test fun `a ticket is read in full and one that is not there is null`() = runBlocking {
        val company = open()
        val ticket = company.ticket("T-3")!!
        assertEquals("## Problem\nIt is missing.\n\nBuild it.", ticket.brief)
        assertEquals(listOf("o/r#12"), ticket.prs)
        assertEquals(listOf("T-2"), ticket.dependsOn)
        // What the one it is assigned to waits on is said on the ticket, with where to go about it.
        assertEquals(Address.decision("D-7") to "@ada is waiting on @manu to decide D-7: Which way?", ticket.waiting)
        assertEquals(3, ticket.items.size)
        assertEquals("web", ticket.summary.project)
        // What it is part of, what is part of it, and where its review stands.
        assertEquals(listOf("T-1" to "in progress", "T-4" to "open"), (listOfNotNull(ticket.parent) + ticket.subs).map { it.id to it.status })
        assertEquals(listOf(2, "morgan", "changes", "One thing", listOf("high · a.kt:3: Rename it"), listOf("clear-text: Plain words")),
            ticket.review!!.let { listOf(it.round, it.reviewer, it.verdict, it.note, it.findings, it.criteria) })
        assertEquals("1 Jan 09:00", ticket.log.single().at.let { if (it.length == 5) "1 Jan $it" else it })
        assertNull(company.ticket("T-99"))
    }

    @Test fun `a ticket says what it cost, what proves it and who signed it off`() = runBlocking {
        val company = open()
        val ticket = company.ticket("T-3")!!
        assertEquals(listOf(null, "2026-02-01", "M-2", "build", "6 h ago", "1 h ago"), ticket.run { listOf(kind, due, milestone, label, created, updated) })
        assertEquals(listOf(false, true), listOf(ticket.late("2026-02-01"), ticket.late("2026-02-02")))
        assertEquals(listOf("T-2", listOf("D:/work/r"), "https://github.com/o/r/issues/5" to "o/r#5"), listOf(ticket.from?.id, ticket.folders, ticket.issue))
        assertEquals("≈ $4.20", ticket.spend!!.says)
        assertEquals("12 turns.\n310k tokens in, 42k out, 2.1M from or to the cache.\nA turn that several chats woke is shared evenly between them.\n2 of them told no price; at API prices, 2 of those would come to about $0.0500.", ticket.spend!!.more)
        // What a run left in the vault stands with the run, not among the links.
        assertEquals(listOf(Linked("kb:deploy", "Deploying", "How it ships")), ticket.links)
        assertEquals(SignOff("morgan", "1 h ago", true, "Both rounds answered.", listOf("https://github.com/o/r/pull/12" to "4f2a9c01d3e7b5a6")), ticket.signedOff)
        assertEquals(ProofRun("7", "npm test", 1, "D:/work/r", "ada", "1 h 57 m ago", 130, "Tests pass", null, "1 failed", true, true), ticket.runs.single())
        assertEquals("2 min", ticket.runs.single().lasted)
        assertEquals("all of it\n1 failed", company.proofLog("7"))
        assertEquals(4, company.proofPicture("7")!!.size)
        assertNull(company.proofPicture("8"))
    }

    @Test fun `a ticket is made and changed through forms that send only what was changed`() = runBlocking {
        val company = open()
        fun sent(tool: String) = posted.last { it.first == tool }.second

        var made = ""
        val fresh = ticketForm(company, null) { made = it }
        assertEquals(listOf("New ticket", "Make the ticket"), listOf(fresh.label, fresh.submit))
        assertEquals(listOf("Items", "More"), fresh.folds.map { it.title })
        assertEquals("A ticket needs a title.", assertThrows(IllegalArgumentException::class.java) { runBlocking { fresh.run(fresh.all.associate { it.key to it.start }) } }.message)
        fresh.run(fresh.all.associate { it.key to it.start } + mapOf("title" to "Ship it", "assignee" to "ada", "tags" to "#Web, phone web", "items:scope" to "One\n\n Two ", "items:check" to "It runs"))
        assertEquals("T-9", made)
        assertEquals("""{"title":"Ship it","assignee":"ada","tags":["web","phone"],"items":[{"kind":"scope","text":"One"},{"kind":"scope","text":"Two"},{"kind":"check","text":"It runs"}]}""", sent("ticket_create"))

        val change = ticketForm(company, "T-3")
        val began = change.all.associate { it.key to it.start }
        assertEquals(listOf("Build it", "in_progress", "ada", "web", "morgan", "2026-02-01", "web", "https://github.com/o/r/issues/5"), listOf("title", "status", "assignee", "project", "owner", "due_at", "tags", "issue_url").map(began::getValue))
        assertEquals("" to "Nobody", (change.inputs.first { it.key == "assignee" } as Input.Choice).options.first())
        val before = posted.size
        change.run(began)
        assertEquals("nothing is sent where nothing was changed", before, posted.size)
        assertEquals("Write the day it is due as 2026-12-31.", assertThrows(IllegalArgumentException::class.java) { runBlocking { change.run(began + ("due_at" to "soon")) } }.message)
        change.run(began + mapOf("now" to "Nearly", "assignee" to "", "due_at" to ""))
        assertEquals("""{"ticket":"T-3","now":"Nearly","assignee":"","due_at":""}""", sent("ticket_update"))

        val finish = finishForm(company, "T-3")
        finish.run(mapOf("result" to "Built and landed."))
        assertEquals("""{"ticket":"T-3","status":"done","result":"Built and landed."}""", sent("ticket_update"))
        assertEquals(listOf("backlog" to "Backlog", "open" to "Open", "blocked" to "Blocked", "review" to "In review", "done" to "Done…", "cancelled" to "Cancelled"), statusChoices("in progress"))
    }

    @Test fun `a change of status that is refused leaves the ticket as it was, and one whose answer is lost is not said to have failed`() = runBlocking {
        val company = open()
        posted.clear()
        assertNull(moveTicket(company, "T-3", "review", "in progress"))
        val lost = moveTicket(company, "T-3", "blocked", "in progress")!!
        assertEquals("T-3 may have changed", lost.first)
        assertTrue(lost.second, "may be blocked now or still in progress" in lost.second)
        assertEquals("T-3 is still in progress" to "Busy", moveTicket(company, "T-3", "cancelled", "in progress"))
        // Each was sent once: Serve has it, and it is not sent again unasked.
        assertEquals(listOf("""{"ticket":"T-3","status":"review"}""", """{"ticket":"T-3","status":"blocked"}""", """{"ticket":"T-3","status":"cancelled"}"""), posted.filter { it.first == "ticket_update" }.map { it.second })
        val refusing = object : Company by company { override val ticketWork = object : TicketWork by company.ticketWork { override suspend fun change(id: String, fields: Map<String, String>) = throw IllegalStateException("Open items remain.") } }
        assertEquals("T-3 is still in progress" to "Open items remain.", moveTicket(refusing, "T-3", "done", "in progress"))
    }

    @Test fun `an item is added, settled and struck, and where the code is is said, changed and removed`() = runBlocking {
        val company = open()
        fun sent(tool: String) = posted.last { it.first == tool }.second
        val ticket = company.ticket("T-3")!!
        assertTrue(ticket.othersWork("manu"))
        assertEquals(listOf("", "31", "32"), ticket.items.map { it.id })

        val add = itemForm(company, "T-3", null, others = true)
        assertEquals("Say why, for the one who works on this ticket.", assertThrows(IllegalArgumentException::class.java) { runBlocking { add.run(mapOf("kind" to "risk", "text" to "It may break")) } }.message)
        add.run(mapOf("kind" to "risk", "text" to " It may break ", "reason" to "Seen in review"))
        assertEquals("""{"on":"T-3","kind":"risk","text":"It may break","reason":"Seen in review"}""", sent("item_add"))

        val check = ticket.items.last()
        val settle = itemForm(company, "T-3", check, others = false, becomes = ItemState.Done)
        assertEquals("done", settle.inputs.first { it.key == "state" }.start)
        assertEquals("Say what shows that this check is met.", assertThrows(IllegalArgumentException::class.java) { runBlocking { settle.run(mapOf("state" to "done", "outcome" to "", "text" to check.text)) } }.message)
        // What the company refuses is thrown with its own words.
        assertEquals("Say why: @ada works on this.", assertThrows(ServeRefused::class.java) { runBlocking { settle.run(mapOf("state" to "done", "outcome" to "53 pass", "text" to check.text)) } }.message)
        assertEquals("""{"item":32,"state":"done","outcome":"53 pass"}""", sent("item_set"))
        val strike = itemForm(company, "T-3", check, others = true, becomes = ItemState.Struck)
        assertEquals("Say why it was struck, so nobody takes it up again.", assertThrows(IllegalArgumentException::class.java) { runBlocking { strike.run(mapOf("state" to "struck", "outcome" to " ", "text" to check.text, "reason" to "x")) } }.message)
        strike.run(mapOf("state" to "struck", "outcome" to "Not wanted", "text" to "Tests all pass", "reason" to "Dropped"))
        assertEquals("""{"item":32,"state":"struck","outcome":"Not wanted","text":"Tests all pass","reason":"Dropped"}""", sent("item_set"))

        val code = ticket.code.single()
        assertEquals(listOf(true, "#12 · build"), listOf(ticket.mayCode, code.words))
        val place = codeForm(company, "T-3", code)
        place.run(place.all.associate { it.key to it.start } + mapOf("branch" to " ", "base_ref" to "master"))
        assertEquals("""{"ticket":"T-3","reference":4,"version":2,"branch":null,"base_ref":"master"}""", sent("code_ref_update"))
        place.other!!.run()
        assertEquals("""{"ticket":"T-3","reference":4,"version":2}""", sent("code_ref_remove"))
        val fresh = codeForm(company, "T-3")
        assertNull(fresh.other)
        fresh.run(fresh.all.associate { it.key to it.start } + ("pr_url" to "https://github.com/o/r/pull/14"))
        assertEquals("""{"ticket":"T-3","pr_url":"https://github.com/o/r/pull/14"}""", sent("code_ref_add"))
    }

    @Test fun `those who have retired stand apart, and an agent is retired, brought back or deleted by name`() = runBlocking {
        val company = open()
        val now = company.snapshot.value
        assertEquals(listOf("gone" to "Retired by a person 2 h ago"), now.retired.map { it.handle to it.doing })
        assertEquals(AgentState.Retired, now.person("gone")!!.state)
        assertTrue(now.people.none { it.handle == "gone" })
        posted.clear()
        company.retire("ada"); company.restore("gone")
        assertEquals(listOf("D:/homes/gone/notes.md", "thread 7"), company.remove("gone"))
        assertEquals(listOf("staff_retire" to """{"handle":"ada"}""", "staff_restore" to """{"handle":"gone"}""", "staff_delete" to """{"handle":"gone"}"""), posted.toList())
    }

    @Test fun `settings pages read what they show and send what is asked of them`() = runBlocking {
        val pages = open().settings().associateBy { it.id }
        fun table(sections: List<io.github.turkeyman.headcount.core.settings.Section>) = sections.single().fields.single() as io.github.turkeyman.headcount.core.settings.Field.Table
        val browsers = table(pages.getValue("browsers").load())
        assertEquals(listOf("Headcount for Android on Pixel (this one)" to listOf("Signed in 1 Jan 2026", "Last used 2 min ago", "Remembered until 31 Jan 2026"), "A browser" to listOf("Signed in 30 Dec 2025", "Last used 2 d ago")),
            browsers.rows.map { it.title to it.lines })
        val following = table(pages.getValue("following").load())
        assertEquals(listOf("T-3" to listOf("a ticket")), following.rows.map { it.title to it.lines })
        val tokens = table(pages.getValue("tokens").load())
        // A token that was revoked is no longer listed.
        assertEquals(listOf("Report" to "May read in Acme"), tokens.rows.map { it.title to it.lines.first() })
        posted.clear()
        browsers.actions.single().run(browsers.rows[1])
        following.actions.single().run(following.rows.single())
        following.add!!.run(mapOf("target_type" to "staff", "target" to " @ada "))
        // What a new token is is given back to be shown once.
        assertEquals("hc_pat_new", tokens.add!!.run(mapOf("label" to "Phone", "scope" to "read_write", "where" to "acme", "days" to "30")))
        assertEquals(listOf("/api/auth/sessions/revoke" to """{"session_id":5}""", "unsubscribe" to """{"id":4}""", "subscribe" to """{"target_type":"staff","target":"@ada"}""",
            "/api/auth/tokens" to """{"label":"Phone","scope":"read_write","company_ids":["acme"],"expires_at":"2026-01-31T12:00:00Z"}"""), posted.toList())
    }

    @Test fun `the company and server pages read what they show, open a thing listed on its own page, and send only what is asked`() = runBlocking {
        val pages = open().settings().associateBy { it.id }
        fun fields(page: io.github.turkeyman.headcount.core.settings.SettingsPage) = runBlocking { page.load() }.flatMap { it.fields }
        // One who does not administer the server is not offered what is the server's own; the fake Serve says nothing, which is no.
        assertEquals(listOf("browsers", "following", "tokens", "general", "accounts", "pulls", "projects", "roles", "people", "github", "guidance", "review", "host"), pages.keys.toList())
        val projects = fields(pages.getValue("projects")).single() as io.github.turkeyman.headcount.core.settings.Field.Table
        assertEquals(listOf("Web" to listOf("active · Going well")), projects.rows.map { it.title to it.lines })
        // A project's own page shows what can be read of it: the repositories are a manager's, and are left out where refused.
        val project = fields(projects.page!!(projects.rows.single()))
        assertEquals(listOf("About it", "Reminding to rebase"), project.map { (it as io.github.turkeyman.headcount.core.settings.Field.Form).label })
        posted.clear()
        (project[0] as io.github.turkeyman.headcount.core.settings.Field.Form).run(mapOf("name" to "Web", "lead" to "ada", "status" to "paused", "health" to "amber", "now" to "Held"))
        (project[1] as io.github.turkeyman.headcount.core.settings.Field.Form).run(mapOf("behind" to ""))
        projects.add!!.run(mapOf("name" to " New Thing! "))
        (fields(pages.getValue("pulls")).single() as io.github.turkeyman.headcount.core.settings.Field.Form).run(mapOf("behind" to "8"))
        assertEquals(listOf("project_define" to """{"slug":"web","name":"Web","lead":"ada","status":"paused","health":"amber","now":"Held"}""", "pr_policy_set" to """{"project":"web","behind_limit":null}""",
            "project_define" to """{"slug":"new-thing","name":"New Thing!"}""", "pr_policy_set" to """{"behind_limit":8}"""), posted.toList())
        // The options a server was started with are read from wherever that server keeps them.
        assertEquals(listOf("Loopback port" to "4780"), fields(pages.getValue("host")).map { (it as io.github.turkeyman.headcount.core.settings.Field.Info).let { info -> info.label to info.value } })
    }

    @Test fun `review criteria survive being edited as text, over several lines and with colons of their own`() {
        val text = "minimal-pr: The fewest patches.\nclear-text: State the movement.\nNo \"Co-Authored-By: someone\" lines.\n\nAnd no ticket ids."
        assertEquals("""[{"id":"minimal-pr","text":"The fewest patches."},{"id":"clear-text","text":"State the movement.\nNo \"Co-Authored-By: someone\" lines.\n\nAnd no ticket ids."}]""", criteriaOf(text).toString())
        assertEquals("[]", criteriaOf("  \n").toString())
        assertThrows(IllegalArgumentException::class.java) { criteriaOf("Something with no name") }
        assertThrows(IllegalArgumentException::class.java) { criteriaOf("empty-one:\nnext-one: has words") }
    }
    @Test fun `a message the company took in and never answered comes back as unsent text to check first, not as one refused`() = runBlocking {
        val company = open()
        posted.clear()
        val unsent = io.github.turkeyman.headcount.core.Unsent()
        val says = "This may not have been sent. Check the chat before sending it again."
        val failure = try { unsent.send("chat/C-5", "never answered", says) { company.post(Address.chat("C-5"), "never answered") }; null } catch (e: Exception) { e }
        assertTrue("$failure", failure is ServeUnavailable)
        assertFalse(io.github.turkeyman.headcount.core.Unsent.refused(failure!!))
        // The company has the message, which is why it must not be sent again unseen.
        assertEquals(listOf("conv_post" to """{"conversation":"C-5","message":"never answered"}"""), posted.toList())
        assertEquals(mapOf("chat/C-5" to "never answered"), unsent.drafts)
        assertEquals(mapOf("chat/C-5" to says), unsent.doubts)
    }
    @Test fun `a message goes to the conversation shared with a person, or opens one`() = runBlocking {
        val company = open()
        posted.clear()
        company.post(Address.chatWith("morgan"), "hello")
        company.post(Address.chatWith("ada"), "hi")
        company.post(Address.chat("C-5"), "", listOf(io.github.turkeyman.headcount.core.model.Picture("a.png", "AAAA")))
        assertEquals(listOf("conv_post", "conv_open", "conv_post"), posted.map { it.first })
        assertEquals("""{"conversation":"C-5","message":"","images":[{"name":"a.png","data":"AAAA"}]}""", posted[2].second)
        assertEquals("""{"conversation":"C-5","message":"hello"}""", posted[0].second)
        assertEquals("""{"members":["ada"],"message":"hi"}""", posted[1].second)
    }

    @Test fun `a chat with several people is started, added to, renamed and concluded through forms`() = runBlocking {
        val company = open()
        fun sent(tool: String) = posted.last { it.first == tool }.second

        var made = ""
        val fresh = newChatForm(company) { made = it }
        // Anyone but the reader can be chosen, by name.
        assertEquals(listOf("ada", "loose", "morgan"), (fresh.inputs.first() as Input.Many).options.map { it.first })
        assertEquals("Choose who it is with.", assertThrows(IllegalArgumentException::class.java) { runBlocking { fresh.run(fresh.all.associate { it.key to it.start }) } }.message)
        fresh.run(fresh.all.associate { it.key to it.start } + mapOf("members" to "ada,morgan", "title" to " Release ", "message" to "Shall we?", "tags" to "#Ship, web"))
        assertEquals("C-12", made)
        assertEquals("""{"members":["ada","morgan"],"title":"Release","message":"Shall we?","tags":["ship","web"]}""", sent("conv_open"))

        val about = company.talk(Address.chat("C-5")).first().about!!
        assertEquals(listOf("Planning", listOf("manu", "morgan"), false), listOf(about.title, about.members, about.concluded))
        // Those already in it are not offered again.
        val add = addPeopleForm(company, "C-5", about)
        assertEquals(listOf("ada", "loose"), (add.inputs.single() as Input.Many).options.map { it.first })
        add.run(mapOf("people" to "ada"))
        assertEquals("""{"conversation":"C-5","members":["ada"]}""", sent("conv_invite"))

        val name = nameChatForm(company, "C-5", about)
        val before = posted.size
        name.run(name.all.associate { it.key to it.start })
        assertEquals(before, posted.size)
        name.run(name.all.associate { it.key to it.start } + ("tags" to "plan"))
        assertEquals("""{"conversation":"C-5","tags":["plan"]}""", sent("conv_edit"))

        val end = concludeForm(company, "C-5", about)
        assertEquals("Say what came of it.", assertThrows(IllegalArgumentException::class.java) { runBlocking { end.run(mapOf("summary" to " ")) } }.message)
        end.run(mapOf("summary" to "Friday it is."))
        assertEquals("""{"conversation":"C-5","summary":"Friday it is."}""", sent("conv_conclude"))
    }

    @Test fun `concluded chats are read some at a time, and one that is opened says what came of it and is known by its name`() = runBlocking {
        val company = open()
        val first = company.concluded()
        assertEquals(listOf("C-2" to "It is called Headcount."), first.rows.map { it.id to it.last })
        assertEquals(listOf("ada", "manu", "morgan"), first.rows.single().members.sorted())
        val rest = company.concluded(first.next)
        assertEquals(listOf(listOf("C-1"), null), listOf(rest.rows.map { it.id }, rest.next))
        val about = company.talk(Address.chat("C-2")).first().about!!
        assertEquals(listOf(true, "It is called Headcount.", "What to call it", listOf("name")), listOf(about.concluded, about.summary, about.agenda, about.tags))
    }

    @Test fun `the list of concluded chats takes in one that is concluded and lets go of one that is written in again`() = runBlocking {
        val company = open()
        val list = ConcludedChats(company)
        assertFalse(list.state.value.read)
        list.follow(setOf("C-5", "C-6"))
        assertEquals(listOf("C-2"), list.state.value.rows.map { it.id })
        list.more()
        assertEquals(listOf(listOf("C-2", "C-1"), null), listOf(list.state.value.rows.map { it.id }, list.state.value.next))
        // C-5 is concluded: it leaves the open chats, and is among the concluded without being asked for.
        ended = """{"id":"C-5","title":"Planning","summary":"Friday it is.","members":["@manu","@morgan"]},"""
        list.follow(setOf("C-6"))
        assertEquals(listOf("C-5" to "Friday it is.", "C-2" to "It is called Headcount."), list.state.value.rows.map { it.id to it.last })
        // A reading that fails after a chat is concluded is made again for the chats open now, not for those open before.
        ended = """{"id":"C-6","title":"With Alex","summary":"Agreed.","members":["@manu","@design:alex"]},""" + ended
        endedFails = true
        list.follow(emptySet())
        assertEquals(listOf("They could not be read: Busy", listOf("C-5", "C-2")), listOf(list.state.value.failed, list.state.value.rows.map { it.id }))
        endedFails = false
        list.again()
        assertEquals(listOf(null, listOf("C-6", "C-5", "C-2")), listOf(list.state.value.failed, list.state.value.rows.map { it.id }))
        ended = """{"id":"C-5","title":"Planning","summary":"Friday it is.","members":["@manu","@morgan"]},"""
        list.follow(setOf("C-6"))
        // Someone writes in it: it is open again, and is gone from the concluded even before Serve says so.
        list.follow(setOf("C-5", "C-6"))
        assertEquals(listOf("C-2"), list.state.value.rows.map { it.id })
        ended = ""
        list.follow(setOf("C-5", "C-6", "C-9"))
        assertEquals(listOf("C-2"), list.state.value.rows.map { it.id })
        // The same open chats ask for nothing more.
        val asked = server.requestCount
        list.follow(setOf("C-5", "C-6", "C-9"))
        assertEquals(asked, server.requestCount)
    }

    @Test fun `a chat made since the last look starts unread, and that of a decision does not`() = runBlocking {
        var kept: String? = null
        val notes = object : Notebook { override fun read() = kept; override fun write(text: String) { kept = text } }
        open(notes)
        // Two come into the list: a new one, and an older one the reader was only now brought into.
        later = """{"id":"C-9","title":"New","messages":2,"updated_at":"2026-01-01T11:30:00Z","members":["@manu","@ada","@morgan"]},{"id":"C-10","kind":"decision","title":"D-7","messages":1,"updated_at":"2026-01-01T11:30:00Z","members":["@manu","@ada","@morgan"]},{"id":"C-3","title":"Older","messages":4,"updated_at":"2026-01-01T11:30:00Z","members":["@manu","@ada","@morgan"]},"""
        val after = open(notes).snapshot.value
        assertEquals(mapOf("C-9" to 2, "C-10" to 0, "C-3" to 0, "C-5" to 0, "C-6" to 0), after.chats.associate { it.id to it.unread })
    }

    @Test fun `the turn an agent is in is stopped once, and no more is said of it than that it has ended`() = runBlocking {
        val company = open()
        posted.clear()
        assertNull(company.turn("morgan").first())
        val turn = company.turn("ada").first()!!
        val next = turn.copy(key = "S-9:5", turns = 5)
        assertEquals(Turn("S-9:4", "ada", "S-9", 4), turn)
        val stopper = TurnStop(company)
        stopper.seen(turn)
        assertFalse(stopper.waiting(turn))
        stopper.stop(turn)
        assertEquals(listOf("session_interrupt" to """{"session":"S-9","expected_turns":4}"""), posted.toList())
        // It waits on that turn, and says nothing until the agent is in another or in none.
        assertEquals(TurnStop.State(asked = "S-9:4"), stopper.state.value)
        assertTrue(stopper.waiting(turn))
        assertFalse(stopper.waiting(next))
        stopper.seen(null)
        assertEquals(TurnStop.State("That turn has ended. It carries on with your next message."), stopper.state.value)
        // Serve took the stop up and still shows the same turn: another view of the agent waits on it and sends nothing more.
        val other = TurnStop(company)
        other.seen(turn)
        assertTrue(other.waiting(turn))
        other.stop(turn)
        assertEquals(1, posted.size)
        other.seen(next)
        assertEquals("That turn has ended. It is in another now.", other.state.value.note)
        // One that someone else is stopping waits too.
        assertTrue(stopper.waiting(next.copy(stopping = true)))

        // A refusal is said, and so is an answer that never came; after either the turn can be asked about again.
        fun failing(with: Exception) = TurnStop(object : Company by company { override suspend fun stop(turn: Turn) = throw with; override fun isStopping(turn: Turn) = false })
        val refused = failing(IllegalStateException("That turn is over."))
        refused.stop(turn)
        assertEquals(TurnStop.State("Not stopped: That turn is over."), refused.state.value)
        assertFalse(refused.waiting(turn))
        val lost = failing(ServeUnavailable("Could not reach Serve."))
        lost.stop(turn)
        lost.seen(null)
        assertEquals(TurnStop.State("It is not known whether the turn was stopped."), lost.state.value)
    }

    @Test fun `a turn that ends before the company answers the stop is said to have ended when the answer comes, once`() = runBlocking {
        val company = open()
        val turn = company.turn("ada").first()!!
        val answer = kotlinx.coroutines.CompletableDeferred<Unit>()
        val stopper = TurnStop(object : Company by company { override suspend fun stop(turn: Turn) = answer.await(); override fun isStopping(turn: Turn) = false })
        stopper.seen(turn)
        val asking = launch { stopper.stop(turn) }
        while (stopper.state.value.asked == null) kotlinx.coroutines.yield()
        // The turn ends first: nothing is said yet, as the company has not taken the stop up.
        stopper.seen(null)
        assertEquals(TurnStop.State(asked = turn.key), stopper.state.value)
        answer.complete(Unit)
        asking.join()
        assertEquals(TurnStop.State("That turn has ended. It carries on with your next message."), stopper.state.value)
        // It is said once: what is seen afterwards changes nothing.
        stopper.seen(turn.copy(key = "S-9:5", turns = 5))
        stopper.seen(null)
        assertEquals(TurnStop.State("That turn has ended. It carries on with your next message."), stopper.state.value)
    }

    @Test fun `one who asks to stop a turn while another's request is on its way gets what came of that request`() = runBlocking {
        val company = open()
        val shown = company.turn("ada").first()!!
        fun stops() = posted.count { it.first == "session_interrupt" }
        for (lost in listOf(false, true)) {
            // Each round has a turn of its own, as the first round's is stopped by its end.
            val turn = if (lost) shown.copy(key = "S-9:5", turns = 5) else shown
            posted.clear()
            val gate = java.util.concurrent.CountDownLatch(1)
            held = gate to lost
            val first = TurnStop(company).also { it.seen(turn) }
            val second = TurnStop(company).also { it.seen(turn) }
            val one = scope.launch { first.stop(turn) }
            while (stops() == 0) kotlinx.coroutines.delay(10)
            val two = scope.launch { second.stop(turn) }
            while (second.state.value.asked == null) kotlinx.coroutines.delay(10)
            kotlinx.coroutines.delay(200)
            // Nothing has come of it yet: neither is told the stop was taken up, and the turn ending says nothing.
            assertFalse(two.isCompleted)
            second.seen(null); second.seen(turn)
            assertEquals(TurnStop.State(asked = turn.key), second.state.value)
            gate.countDown()
            one.join(); two.join()
            val said = if (lost) "It is not known whether the turn was stopped." else "Not stopped: That turn is over."
            assertEquals(listOf(TurnStop.State(said), TurnStop.State(said)), listOf(first.state.value, second.state.value))
            assertEquals(1, stops())
            // The turn still runs, and the one who joined can ask again.
            assertFalse(second.waiting(turn))
            held = null
            second.stop(turn)
            assertEquals(2, stops())
            assertTrue(second.waiting(turn))
            // That one was taken up; let it go, so the next round starts from nothing.
            second.seen(null)
            assertEquals("That turn has ended. It carries on with your next message.", second.state.value.note)
        }
    }

    @Test fun `an agent is paused, resumed, and stopped at once while its last turn still ends`() = runBlocking {
        val company = open()
        posted.clear()
        val ada = company.snapshot.value.person("ada")!!
        assertEquals(listOf("Pause Ada"), pauseWays(company, ada).map { it.label })
        pauseWays(company, ada).single().run()
        val pausing = pauseWays(company, ada.copy(state = AgentState.Paused, pausing = true))
        assertEquals(listOf("Resume Ada", "Stop Ada now"), pausing.map { it.label })
        pausing.forEach { it.run() }
        assertEquals(listOf("""{"handle":"ada","paused":true}""", """{"handle":"ada","paused":false}""", """{"handle":"ada","paused":true,"now":true}"""), posted.map { it.second })
        // A refusal is said in the company's words; an answer that never came is not called a failure.
        fun failing(with: Exception) = pauseWays(object : Company by company { override suspend fun pause(handle: String, paused: Boolean, now: Boolean) = throw with }, ada).single()
        assertNull(pauseWays(company, ada).single().attempt())
        assertEquals("Ada was not paused: It is retiring.", failing(IllegalStateException("It is retiring.")).attempt())
        assertEquals("The answer was lost, so it is not known whether that was done. Look before you do it again.", failing(ServeUnavailable("Could not reach Serve.")).attempt())

        // Nothing is offered for the reader, a person, one who has retired, or one the company holds back.
        assertEquals(0, listOf(company.snapshot.value.person("manu")!!, ada.copy(state = AgentState.Retired), ada.copy(state = AgentState.Paused, held = true)).sumOf { pauseWays(company, it).size })
    }

    @Test fun `a worker is started on a ticket, on what is written or on both, and one from a pool hands its work to another at work`() = runBlocking {
        val company = open()
        val now = company.snapshot.value
        fun sent(tool: String) = posted.last { it.first == tool }.second
        assertEquals(listOf(Pool("coder", "Coder")), now.pools)
        val ada = now.person("ada")!!
        assertEquals(listOf("coder", true), listOf(ada.pool, ada.live))
        // Only one from a pool hands over so; a standing role is given to another in the settings.
        assertEquals(listOf(true, false), listOf(handsOver(company, ada), handsOver(company, now.person("morgan")!!)))
        val over = handOverForm(company, ada)
        assertEquals(listOf("morgan" to "Morgan · Manager"), (over.inputs.first() as Input.Choice).options)
        over.run(over.all.associate { it.key to it.start } + ("note" to " Tests first "))
        assertEquals("""{"handle":"ada","to":"morgan","note":"Tests first"}""", sent("staff_handover"))
        assertEquals("Another agent has to be at work to take it in, and none is.", assertThrows(IllegalStateException::class.java) { handOverForm(object : Company by company { override val snapshot = kotlinx.coroutines.flow.MutableStateFlow(now.copy(people = listOf(ada))) }, ada) }.message)

        assertEquals(listOf(true, false, false, false), listOf(isFree(null, "open"), isFree("ada", "open"), isFree(null, "signed_off"), isFree("", "done")))
        var made = ""
        val form = workerForm(company, ticket = TicketSummary("T-7", "Loose end", "open", null, "", "")) { made = it }
        val start = form.all.associate { it.key to it.start }
        assertEquals(listOf("coder", "T-7"), listOf(start["position"], start["ticket"]))
        // The ticket it was opened on is offered though the company does not list it; one that is someone's is not.
        assertEquals(listOf("", "T-7"), (form.inputs[1] as Input.Choice).options.map { it.first })
        assertEquals("Choose a ticket, or write what the worker is to do.", assertThrows(IllegalArgumentException::class.java) { runBlocking { form.run(start + ("ticket" to "")) } }.message)
        form.run(start)
        assertEquals("""{"position":"coder","ticket":"T-7"}""", sent("worker_spawn"))
        assertEquals("w1", made)
        val model = (form.folds.single().inputs.first() as Input.Choice).options.first { it.second == "gpt-sol on other" }.first
        form.run(start + mapOf("ticket" to "", "brief" to " Mind the tests ", "model" to model, "effort" to "high"))
        assertEquals("""{"position":"coder","brief":"Mind the tests","account":"other","model":"gpt-sol","effort":"high"}""", sent("worker_spawn"))
    }

    @Test fun `an agent who is to start waits for a free place only while the server says it runs all it can`() {
        val roomy = open().snapshot.value
        assertNull(roomy.full)
        crowded = true
        val full = open().snapshot.value
        assertEquals("3 of 3 agents working", full.full)
        val morgan = full.person("morgan")!!
        assertEquals(listOf(AgentState.Crowded, "Waiting for a free place (3 of 3 agents working)"), listOf(morgan.state, morgan.doing))
        assertEquals(AgentState.Working, full.person("ada")!!.state)
    }

    @Test fun `what was sent to the reader is listed read or not, and is marked as read only when that is asked for`() = runBlocking {
        val company = open()
        posted.clear()
        assertEquals(3, company.snapshot.value.unreadNotices)
        assertEquals("Notices", company.snapshot.value.describe(Address.notices).title)
        val list = NoticeList(company)
        assertEquals(NoticeList.State(), list.state.value)
        list.once()
        val rows = list.state.value.rows!!
        assertEquals(Notice("3", "@ada in C-5:91 \"Planning\": done", "just now", "11:59", false), rows.first())
        // One that was announced to many, as urgent, from another company, out of a chat.
        assertEquals(Notice("-1", "Our T-3 is yours to look at.", "28 h ago", "31 Dec 08:00", true, urgent = true, announced = true, afar = true, chat = "C-9"), rows.last())
        // Its words name what is another company's, and open nothing; the chat it came out of is this company's own, and opens.
        assertEquals(listOf(true, Address.chat("C-9")), rows.last().let { listOf(it.afar, it.opens) })
        assertNull(rows.first().opens)
        assertEquals(listOf(false, false, false, true, true), rows.map { it.read })
        assertTrue(posted.isEmpty())
        assertEquals(3 to "3 not read", noticesWaiting(rows, 3))
        // The company counts older ones than it lists, and counts no further than it does.
        assertEquals(7 to "7 not read", noticesWaiting(rows, 7))
        assertEquals(MOST_UNREAD to "50 or more not read", noticesWaiting(rows, MOST_UNREAD))
        assertEquals(0 to null, noticesWaiting(null, null))
        assertEquals(rows.take(3) to null, noticesListed(rows, 3, unreadOnly = true))
        assertEquals(rows to null, noticesListed(rows, 3, unreadOnly = false))

        // A reading that fails leaves the list in place and says so; the count changing reads it again.
        inboxFails = true
        list.counts(3)
        list.counts(4)
        assertEquals(NoticeList.State(rows, "Busy"), list.state.value)
        inboxFails = false
        list.counts(4)
        assertEquals("nothing is read again while the count stays", "Busy", list.state.value.failed)
        list.counts(3)
        assertEquals(NoticeList.State(rows), list.state.value)

        // An answer that is no list is not taken for an empty one: the rows stay, and it is said that they are not up to date.
        inboxOdd = true
        list.once()
        assertEquals(NoticeList.State(rows, "Serve sent something this app does not understand."), list.state.value)
        inboxOdd = false
        list.once()
        assertEquals(NoticeList.State(rows), list.state.value)

        // Marking them is sent once, and the list is read again. An answer that is lost is not called a refusal, and the list shows what came of it.
        markLost = true
        list.markRead()
        assertEquals(listOf("inbox/read" to "{}"), posted.toList())
        val after = list.state.value
        assertEquals("The answer was lost, so it is not known whether they were marked as read.", after.refused)
        assertEquals(listOf(false, emptyList<Boolean>()), listOf(after.busy, after.rows!!.filter { !it.read }.map { it.read }))
        markLost = false
        list.markRead()
        assertEquals(listOf(2, null), listOf(posted.size, list.state.value.refused))
        assertEquals(0 to "All read", noticesWaiting(after.rows, 0))
        assertEquals(emptyList<Notice>() to "You have read them all.", noticesListed(after.rows!!, 0, unreadOnly = true))
        assertEquals("You have read the latest 5. Older ones are not read yet, and are not listed here.", noticesListed(after.rows!!, 2, unreadOnly = true).second)
        assertEquals("Nothing was sent to you yet.", noticesListed(emptyList(), 0, unreadOnly = false).second)
        assertEquals("The latest 60.", noticesListed(List(NOTICES) { rows.last() }, 0, unreadOnly = false).second)
    }

    @Test fun `an announcement goes to those chosen, and to a ticket's followers only where a ticket is chosen`() = runBlocking {
        val company = open()
        posted.clear()
        val form = announceForm(company)
        // Every role can be told at once, and everyone but the one who announces.
        val to = form.inputs.filterIsInstance<Input.Many>().single().options
        assertEquals(listOf("@[principal]" to "Everyone who is principal", "@[manager]" to "Everyone who is manager", "@[vacant]" to "Everyone who is vacant", "@[coder]" to "Everyone who is Coder"), to.take(4))
        assertTrue(to.none { it.first == "@manu" } && to.any { it.first == "@ada" })
        fun refused(values: Map<String, String>) = try { runBlocking { form.run(values) }; null } catch (e: IllegalArgumentException) { e.message }
        assertEquals("Say what is to be announced.", refused(mapOf("message" to " ", "to" to "@ada")))
        assertEquals("Choose who is to be told.", refused(mapOf("message" to "Lunch", "to" to "")))
        assertEquals("Choose the ticket whose followers are to be told.", refused(mapOf("message" to "Lunch", "to" to "@ada", "followers" to "yes")))
        assertTrue(posted.isEmpty())
        form.run(mapOf("message" to " The build is red. ", "to" to "@[coder],@ada", "delivery" to "wake_all_idle", "ticket" to "T-3", "followers" to "yes"))
        form.run(mapOf("message" to "Lunch", "to" to "", "ticket" to "T-3", "followers" to "yes"))
        assertEquals(listOf("broadcast_notice" to """{"message":"The build is red.","recipients":["@[coder]","@ada","#T-3"],"delivery":"wake_all_idle","ticket":"T-3"}""",
            "broadcast_notice" to """{"message":"Lunch","recipients":["#T-3"],"delivery":"next_turn","ticket":"T-3"}"""), posted.toList())
    }

    @Test fun `what work cost keeps money that was told apart from money that is estimated, and says what is missing`() = runBlocking {
        val company = open()
        val cost = company.cost("all", "7d")
        assertEquals(listOf(null, 1210, null), listOf(cost.of, cost.turns, cost.opens))
        // Three makers and one more: what is estimated is marked, and a sum that has an estimate in it is marked too.
        assertEquals("≈ $284", cost.money.whole)
        assertEquals("A mixed total: spent on an API key, covered by a plan, estimated at API prices, told by aider", cost.money.about)
        assertEquals(listOf(Band("claude", "Claude", "$243", "$12.50 on an API key, $230 covered by a plan"), Band("codex", "Codex", "≈ $41.00", "At API prices, for 290 of 300 turns"),
            Band("agy", "Antigravity", "unknown", "Its share of the plan, for 0 of 7 turns"), Band("other", "aider", "<$0.01", "As it told it")), cost.money.bands)
        assertEquals("3 of 1,210 turns told no price and could not be estimated, so it cost more than this.", cost.money.untold)
        // A day in which nothing ran is an empty column. One that ran and told no price is there without a number; one that did not run is left out.
        assertEquals(listOf(Bar("30 Dec", "30 Dec", "0 turns", emptyMap(), emptyMap()), Bar("30 Dec", "30 Dec", "2 turns", emptyMap(), emptyMap()), Bar("30 Dec", "30 Dec", "1 turn", emptyMap(), emptyMap()),
            Bar("31 Dec", "31 Dec", "40 turns, 2 told no price", mapOf("claude" to 3.5, "codex" to null), mapOf("claude" to "$3.50", "codex" to "unknown"))), cost.money.bars)
        assertEquals(3.5, cost.money.bars[3].height, 0.0)
        assertEquals(listOf("36M", "tokens", "10 of 1,210 turns told no tokens, so there were more than this."), listOf(cost.tokens.whole, cost.tokens.about, cost.tokens.untold))
        assertEquals(listOf("1.5M", "250k", "34M", "900"), cost.tokens.bands.map { it.whole })
        // Turns that told no tokens are not known to have used none: a zero that was told is zero, and what was not told is unknown.
        assertEquals(listOf(emptyMap(), mapOf("input" to 0.0, "output" to null, "cache_read" to null, "cache_write" to null), mapOf("input" to null, "output" to null, "cache_read" to null, "cache_write" to null),
            mapOf("input" to 1000.0, "output" to 200.0, "cache_read" to 0.0, "cache_write" to 0.0)), cost.tokens.bars.map { it.values })
        assertEquals(listOf(emptyMap(), mapOf("input" to "0", "output" to "unknown", "cache_read" to "unknown", "cache_write" to "unknown"), mapOf("input" to "unknown", "output" to "unknown", "cache_read" to "unknown", "cache_write" to "unknown"),
            mapOf("input" to "1.0k", "output" to "200", "cache_read" to "0", "cache_write" to "0")), cost.tokens.bars.map { it.says })
        // A table with no rows is left out; a row leads to its own cost where the company can tell whose it is.
        assertEquals(listOf(CostTable("By person", "Person", listOf(CostRow("Ada", Address.cost("@ada"), "$180 + ≈ $0.50", "Claude $180 · Codex ≈ $0.50", "20M", 700),
            CostRow("Someone gone", null, "unknown", null, "900", 3)), null)), cost.tables)
        assertEquals("Nothing is known of what these accounts cost: old-key.", cost.notes.last())

        // Of one ticket, in stretches shorter than a day, which are named by the reader's clock.
        val one = company.cost("T-3", "1h")
        assertEquals(listOf("T-3 Build it", Address.ticket("T-3") to "Open the ticket", "$0.50", "covered by a plan"), listOf(one.of, one.opens, one.money.whole, one.money.about))
        assertEquals(listOf("1 Jan, 11:55 to 12:00" to "11:55"), one.money.bars.map { it.label to it.short })
        assertEquals("Cost of Ada" to "Cost", company.snapshot.value.let { it.describe(Address.cost("@ada")).title to it.describe(Address.cost()).title })
    }

    @Test fun `how full a limit was each time it reset is given the oldest first, with what ran by then`() = runBlocking {
        val company = open()
        val full = company.fullness("Max work")
        assertEquals(listOf("Max work", false, "About $120 of its plan was used in the last 30 days, as far as that could be worked out."), listOf(full.name, full.gone, full.plan))
        val five = full.limits[0]
        assertEquals(listOf("41% used now, resets at 14:30", "60% used on average when it reset, over 3 times.", "The latest 2 of 3 are shown."), listOf(five.now, five.usual, five.more))
        assertEquals(listOf(Bar("31 Dec, 20:00", "31 Dec", "It reset before its time", mapOf("used" to 12.6), mapOf("used" to "13%")), Bar("1 Jan, 09:30", "1 Jan", null, mapOf("used" to 80.0), mapOf("used" to "80%"))), five.bars)
        // Money told and money estimated stand side by side, and the turns neither covers are counted.
        assertEquals(listOf(listOf("1 Jan 2026, 09:30", "80%", "120", "$30.00 + ≈ $2.00, 2 turns unknown", "1.5k"), listOf("31 Dec 2025, 20:00, before its time", "13%", "0", "", "")), five.rows)
        assertEquals(listOf(listOf("January 2026", "80%", "1"), listOf("December 2025", "50%", "2")), five.months)
        // One that has not reset yet, and whose use is not known.
        assertEquals(listOf("unknown used now, resets tomorrow at 08:00", null, emptyList<Bar>()), full.limits[1].let { listOf(it.now, it.usual, it.bars) })
        // An account that was deleted: what ran in it is no longer known, and nothing is said of now.
        val gone = company.goneAccounts().single()
        assertEquals(listOf("Old key", true, null, listOf("3 Nov 2025, 00:00", "90%", "unknown", "unknown", "unknown")), listOf(gone.name, gone.gone, gone.limits[0].now, gone.limits[0].rows[0]))
        assertEquals("90% used the one time it reset.", gone.limits[0].usual)

        // A deleted account that is chosen keeps its rows when a later reading fails, says that it is not up to date, and stops saying so when one succeeds.
        var fails: Exception? = null
        val past = Reread { fails?.let { throw it }; company.goneAccounts() }
        fun shown() = past.state.value.let { limitsShown("gone:Old key", it.value, it.failed, full, "Max work", "the live one failed") }
        assertEquals(null to null, shown())
        past.once()
        assertEquals(gone to null, shown())
        fails = ServeUnavailable("Could not reach Serve.")
        past.once()
        assertEquals(gone to "Could not reach Serve.", shown())
        fails = null
        past.once()
        assertEquals(gone to null, shown())
        // An account that is there is shown from its own reading, and never from what was read of another.
        assertEquals(full to "late", limitsShown("Max work", null, "gone failed", full, "Max work", "late"))
        assertEquals(null to null, limitsShown("Spare", null, null, full, "Max work", null))
    }

    @Test fun `reasons counted in all are given where no week has any`() = runBlocking {
        noWeeks = true
        val stopped = open().stoppages()
        assertEquals(emptyList<StopWeek>(), stopped.weeks)
        assertEquals(ReasonCount("Waiting on someone", 3, 40), stopped.reasons.first())
        // There is nothing to draw, and there are counts to show.
        assertEquals(false to true, stopped.charted to stopped.counted)
        // Where nothing was ever counted, there are none.
        assertEquals(false to false, stopped.copy(reasons = stopped.reasons.map { it.copy(week = 0, total = 0) }).let { it.charted to it.counted })
    }

    @Test fun `what is read again keeps what it had when a reading fails, says so, and stops saying so when one succeeds`() = runBlocking {
        val company = open()
        var fails: Exception? = null
        val reading = Reread { fails?.let { throw it }; company.stoppages() }
        assertEquals(Reread.State<Stoppages>(), reading.state.value)
        reading.once()
        val read = reading.state.value.value!!
        assertEquals(listOf(2, 2, null), listOf(read.blocked.size, read.silent.size, reading.state.value.failed))
        fails = ServeUnavailable("Could not reach Serve.")
        reading.once()
        assertEquals(Reread.State(read, "Could not reach Serve."), reading.state.value)
        fails = null
        reading.once()
        assertEquals(Reread.State(read, null), reading.state.value)
        // One that has never been read has nothing to keep, and says why.
        val never = Reread<Stoppages> { throw IllegalStateException("Not yours to read.") }
        never.once()
        assertEquals(Reread.State<Stoppages>(null, "Not yours to read."), never.state.value)
        // It is read again as time passes, until whoever shows it goes away.
        var times = 0
        val kept = launch { Reread { ++times }.keep(5) }
        while (times < 3) kotlinx.coroutines.delay(5)
        kept.cancel()
    }

    @Test fun `where work is stopped says why and who can settle it, and counts the reasons week by week`() = runBlocking {
        val company = open()
        // How much is stopped is known before the view of it is opened.
        assertEquals(listOf(2, "Stopped work", "2 stopped"), company.snapshot.value.let { now -> listOf(now.stopped, now.describe(Address.stopped).title, now.describe(Address.stopped).subtitle) })
        val stopped = company.stoppages()
        assertEquals(listOf(BlockedTicket("T-3", "Build it", "Waiting on D-7", "@manu", "ada", "2 h ago"), BlockedTicket("T-4", "Ship it", "Stuck", null, null, "1 h ago")), stopped.blocked)
        assertEquals(listOf(SilentAgent("ada", "T-3", "Build it", "morgan", "30 min ago"), SilentAgent("loose", null, null, null, "3 h ago")), stopped.silent)
        // The reasons known here stand first and in their own order; one that is not goes by the name Serve gives it.
        assertEquals(listOf(ReasonCount("Waiting on someone", 3, 40), ReasonCount("Blocked", 0, 5), ReasonCount("Something else", 2, 9), ReasonCount("napping", 1, 1)), stopped.reasons)
        assertEquals(listOf(ReasonCount("Out of context", 2, 9)), stopped.others)
        // A week in which nobody stopped stands as an empty one, and a reason not given in a week is not in it.
        assertEquals(listOf(StopWeek("8 Dec", mapOf("Waiting on someone" to 4)), StopWeek("15 Dec", emptyMap()), StopWeek("22 Dec", mapOf("Waiting on someone" to 2, "napping" to 1))), stopped.weeks)
        assertEquals(listOf(12, 1, 3, 0), listOf(stopped.asked.total, stopped.asked.week, stopped.unanswered.total, stopped.unanswered.week))
    }

    @Test fun `an agent's session is read oldest first and its activity newest first, and an image as its bytes`() = runBlocking {
        val company = open()
        val session = company.session("ada").first()!!
        assertEquals(listOf("S-9", "working", 4, 9, 4, "$1.50", "T-3", "gpt-sol", "2 h ago", 2, true),
            listOf(session.id, session.status, session.turns, session.total, session.shown, session.cost, session.ticket, session.model, session.began, session.underWay, session.arrivingMore))
        assertEquals(listOf("Told" to false, "Steps" to false, "Said" to false, "Steps" to true), session.parts.map { it::class.simpleName to it.live })
        assertEquals(listOf(Step("live:k1", "Read", "a.kt", null, StepIs.File("Read", listOf("a.kt")), live = true, cut = true)), (session.parts[3] as SessionPart.Steps).steps)
        // One still waiting and one just taken that the record does not show yet; one the record holds is left to it.
        assertEquals(listOf(Arriving("31", ToldItem.Notice("tickets", "T-3 was moved.", "", urgent = true), waiting = true), Arriving("30", ToldItem.Typed("@manu", "Stop"), waiting = false)), session.arriving)
        assertEquals(listOf(SessionRef("S-9", "S-9 · working · T-3"), SessionRef("S-8", "S-8 · done · imported")), session.others)
        assertEquals(SessionRef("S-8", "S-8 · done · imported"), session.before("S-9"))
        assertNull(session.before("S-8"))
        // Another of its sessions is read by choosing it, or once to be put above.
        assertEquals("S-8", company.session("ada", "S-8").first()!!.id)
        assertEquals(listOf(SessionPart.Said("1", "Earlier")), company.sessionRead("ada", "S-8").parts)
        assertNull(company.session("morgan").first())
        assertEquals(listOf("11:30" to "T-3: half done", "09:00" to "Started T-3"), company.activity("ada").first().map { it.at to it.text })
        assertEquals(listOf<Byte>(-119, 80, 78, 71, 0, -1), company.image("A-4")!!.toList())
        assertNull(company.image("A-5"))
    }

    @Test fun `a model the provider moved an agent to is told on the agent and in its session, and only where the server tells of one`() = runBlocking {
        assertEquals(listOf(null, null, null), open().snapshot.value.let { now -> listOf("manu", "morgan", "ada").map { now.person(it)!!.moved } })
        moved = true
        val company = open()
        val now = company.snapshot.value
        val told = Moved("claude-fable-5", "claude-opus-5", "claude", "safeguards", "Moved by Claude", "Flagged by a classifier")
        // The same model on both sides is no move, and the reader is no agent.
        assertEquals(listOf(null, told, null), listOf("manu", "morgan", "ada").map { now.person(it)!!.moved })
        assertEquals("Moved from claude-fable-5 to claude-opus-5: Claude's safeguards flagged a request", told.says)
        now.runsOn(now.person("morgan")!!)?.let { assertEquals(told, it.moved) }
        // In the record it stands where it happened. One that names no model is an entry of a kind not known, as any other.
        val parts = company.sessionRead("ada", "S-8").parts
        val turn = Moved(null, "claude-sonnet-5", "claude", "overload", "Fell back", "529 overloaded", turn = true)
        assertEquals(listOf(SessionPart.Said("1", "Earlier"), SessionPart.Moved("2", turn),
            SessionPart.Steps("3", listOf(Step("3", "model_moved", "", "Nothing to tell", StepIs.Tool("model_moved", "model_moved", "", null))))), parts.take(3))
        assertEquals("Answered by claude-sonnet-5 for one turn: the model chosen was overloaded", turn.says)
        // One of a turn still running is read the same way.
        assertEquals(listOf(SessionPart.Moved("live:k2", Moved("claude-fable-5", "claude-opus-5", text = "Moved by Claude"), live = true)), parts.drop(3))
        // One for a single turn changes nothing after it: it is not told of the agent, and still stands in the record.
        movedForATurn = true
        val after = open()
        assertEquals(listOf(null, null, null), listOf("manu", "morgan", "ada").map { after.snapshot.value.person(it)!!.moved })
        assertEquals(SessionPart.Moved("2", turn), after.sessionRead("ada", "S-8").parts[1])
    }

    @Test fun `what an agent runs on is read with what it could, and a change is carried out the way it calls for`() = runBlocking {
        val company = open()
        val running = company.running("ada")
        assertEquals(listOf("S-9", "spare", "gpt-sol", "high"), listOf(running.session, running.account, running.model, running.effort))
        assertEquals("A swap to gpt-sol on other is queued for its next turn.", running.queued)
        assertEquals(listOf("main" to "Anthropic", "spare" to "OpenAI", "other" to "OpenAI"), running.accounts.map { it.name to it.maker })
        assertEquals(ModelOption("claude-opus-5", "Opus 5", "", true, listOf("low", "high"), "high"), running.accounts[0].models.single())
        // The model in use is never behind the button, and takes the default its session reports.
        assertEquals(listOf(ModelOption("gpt-sol", "gpt-sol", "3 turns this week", false, emptyList(), "low"), ModelOption("gpt-sol-mini", "gpt-sol-mini", "", true, emptyList(), null)), running.accounts[1].models)
        // Someone with no session can be read; a choice for them is saved.
        val resting = company.running("morgan")
        assertNull(resting.session)
        posted.clear()
        company.runOn("ada", running, "spare", "gpt-sol", null, handover = false)
        company.runOn("ada", running, "main", "claude-opus-5", "low", handover = false)
        company.runOn("ada", running, "other", "gpt-sol", null, handover = true)
        company.runOn("morgan", resting, "main", "claude-opus-5", null, handover = true)
        company.cancelQueued("ada")
        assertEquals(listOf(
            "session_effort" to """{"session":"S-9","effort":null,"expected":{"model":"gpt-sol","account":"spare"}}""",
            "session_switch" to """{"session":"S-9","model":"claude-opus-5","account":"main","effort":"low"}""",
            "session_handover" to """{"session":"S-9","model":"gpt-sol","account":"other"}""",
            "staff_set" to """{"handle":"morgan","model":"claude-opus-5","account":"main","effort":null}""",
            "session_switch" to """{"session":"S-9","cancel":true}"""), posted)
    }

    @Test fun `one its provider stopped says who stopped it and what was said, and waits on the reader`() {
        assertEquals(listOf(null, null), open().snapshot.value.let { now -> listOf(now.person("morgan")!!.stop, now.person("ada")!!.stop) })
        stops = true
        val now = open().snapshot.value
        val morgan = now.person("morgan")!!
        // What the provider said is kept as it came, but for the space around it. The session is told among what waits on the reader.
        assertEquals(ProviderStop("OpenAI", "cyber", "Flagged <b>here</b>. See T-3.", "https://example.test/why", "2026-01-01T11:48:00Z", "T-3 Build it", "S-4", "12 min ago"), morgan.stop)
        assertEquals(listOf(AgentState.Flagged, "Stopped by OpenAI", "Stopped by OpenAI"), listOf(morgan.state, morgan.stateWords, morgan.doing))
        // A provider that is not named is not made up, a link that is not an https address is left out, and what is not text says nothing.
        val ada = now.person("ada")!!
        assertEquals(ProviderStop(session = "S-9"), ada.stop)
        assertEquals(listOf(AgentState.Flagged, "Stopped by its provider", "Stopped by its provider"), listOf(ada.state, ada.stateWords, ada.doing))
        // The reader is no agent, whatever is told of them.
        assertEquals(listOf(AgentState.Human, null), now.person("manu")!!.let { listOf(it.state, it.stop) })
        // Each waits on the reader and leads to the agent's chat; one that names nobody is left out.
        val waiting = now.attention.filter { it.kind == AttentionKind.Stop }
        assertEquals(listOf(Triple("chat/@morgan", "Morgan was stopped by OpenAI", "T-3 Build it · 12 min ago"), Triple("chat/@ada", "Ada was stopped by its provider", "This may be a false alarm")),
            waiting.map { Triple(it.address.key, it.title, it.detail) })
        assertEquals(listOf(AttentionKind.Decision, AttentionKind.Stop, AttentionKind.Stop, AttentionKind.Chat, AttentionKind.Notice), now.attention.map { it.kind })
        // A link is one only as an https address with somewhere to go.
        fun link(given: String) = stopOf(kotlinx.serialization.json.Json.parseToJsonElement("""{"link":"$given"}""")).link
        assertEquals(listOf("https://example.test/a?b=c", null, null, null, null, null), listOf("https://example.test/a?b=c", "http://example.test/", "https:example", "https://", "intent://x#Intent;end", "not a link").map(::link))
        assertEquals(ProviderStop(), stopOf(kotlinx.serialization.json.Json.parseToJsonElement("[]")))
    }

    @Test fun `one its provider stopped is asked to go on once, a refusal is said, and after an answer that never came it is not asked again`() = runBlocking {
        stops = true
        val company = open()
        posted.clear()
        // The session that stopped is the one asked, with nothing in the ask.
        val told = GoesOn(company, "morgan")
        told.go()
        assertEquals(GoesOn.State(says = "It goes on."), told.state.value)
        assertEquals(listOf("session/S-4/continue" to "{}"), posted)
        goesOn = "silent"
        assertEquals("Asked to go on.", GoesOn(company, "ada").also { it.go() }.state.value.says)
        assertEquals("session/S-9/continue" to "{}", posted.last())
        // A refusal is said in the company's words, and can be asked again.
        goesOn = "refused"
        val refused = GoesOn(company, "morgan")
        refused.go()
        assertEquals(GoesOn.State(says = "Could not go on: a newer session has taken its place"), refused.state.value)
        assertTrue(refused.state.value.may)
        goesOn = "told"
        refused.go()
        assertEquals("It goes on.", refused.state.value.says)
        // Where the company failed over it, or its answer never came, it may have gone on: that is said, and it is not asked again.
        for (how in listOf("failed", "lost")) {
            goesOn = how
            val unknown = GoesOn(company, "morgan")
            unknown.go()
            assertEquals(how, GoesOn.State(says = "It is not known whether it went on.", unknown = true), unknown.state.value)
            assertTrue(how, !unknown.state.value.may)
            val asked = posted.size
            goesOn = "told"
            unknown.go()
            assertEquals(how, asked, posted.size)
        }
        // One with no session at all has nothing to go on with, and nothing is asked.
        stops = false
        val none = GoesOn(open(), "morgan")
        val asked = posted.size
        none.go()
        assertEquals("Could not go on: The server does not say which session was stopped, so nothing was asked of it.", none.state.value.says)
        assertEquals(asked, posted.size)
    }

    @Test fun `another model for one its provider stopped goes with the ask to go on where its session failed, and is a plain change where it is alive`() = runBlocking {
        stops = true
        val company = open()
        // Morgan's session failed: what it ran on is told apart from what is saved for the agent, and any choice goes on.
        val failed = company.running("morgan")
        assertEquals(listOf(null, "spare", "gpt-sol", "low", true, "S-4"), listOf(failed.session, failed.account, failed.model, failed.effort, failed.stopped, failed.goesOn))
        val onward = Change(Change.Kind.Kept, "It goes on from where it was stopped, on this model.")
        assertEquals(listOf(Change(Change.Kind.None), onward, onward), listOf(failed.change("spare", "gpt-sol", "low"), failed.change("spare", "gpt-sol", null), failed.change("main", "claude-opus-5", null)))
        // Ada's is alive: another model is a plain change with no handover to choose, since she cannot write a brief while stopped.
        val alive = company.running("ada")
        assertEquals(listOf("S-9", true, null), listOf(alive.session, alive.stopped, alive.goesOn))
        assertEquals(listOf(Change(Change.Kind.None), Change(Change.Kind.Kept, "Applies on the next turn in this session. Nothing is lost."), onward),
            listOf(alive.change("spare", "gpt-sol", "high"), alive.change("spare", "gpt-sol", null), alive.change("main", "claude-opus-5", null)))
        posted.clear()
        company.runOn("morgan", failed, "main", "claude-opus-5", null, handover = true)
        company.runOn("morgan", failed, "spare", "gpt-sol", "high", handover = false)
        company.runOn("ada", alive, "main", "claude-opus-5", "low", handover = true)
        assertEquals(listOf(
            "session/S-4/continue" to """{"model":"claude-opus-5","account":"main"}""",
            "session/S-4/continue" to """{"model":"gpt-sol","account":"spare","effort":"high"}""",
            "session_switch" to """{"session":"S-9","model":"claude-opus-5","account":"main","effort":"low"}"""), posted)
        // The saved choice of one who is not stopped is as it was.
        stops = false
        assertEquals(listOf(false, null), open().running("morgan").let { listOf(it.stopped, it.goesOn) })
        // Where the server does not say which session was stopped, none of the agent's others is asked in its place, and
        // another model is not saved for the agent either: nothing is sent, and that is said as a refusal.
        stops = true
        stopUnnamed = true
        val unnamed = open()
        val lost = unnamed.running("morgan")
        assertEquals(listOf(null, true, null), listOf(lost.session, lost.stopped, lost.goesOn))
        posted.clear()
        val why = "The server does not say which session was stopped, so nothing was asked of it."
        assertEquals(GoesOn.State(says = "Could not go on: $why"), GoesOn(unnamed, "morgan").also { it.go() }.state.value)
        assertEquals(listOf(why, 409), assertThrows(ServeRefused::class.java) { runBlocking { unnamed.runOn("morgan", lost, "main", "claude-opus-5", null, handover = false) } }.let { listOf(it.message, it.status) })
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // A live session is changed only where the server names that very one as stopped. Where it names none, or
        // another, the live one is left alone: it is not known to be the one that was stopped.
        for (named in listOf(null, "S-7")) {
            adaStopped = named
            val other = open()
            val unsure = other.running("ada")
            assertEquals("$named", listOf(null, true, null), listOf(unsure.session, unsure.stopped, unsure.goesOn))
            posted.clear()
            assertEquals("$named", 409, assertThrows(ServeRefused::class.java) { runBlocking { other.runOn("ada", unsure, "main", "claude-opus-5", "low", handover = false) } }.status)
            assertEquals("$named", emptyList<Pair<String, String>>(), posted.toList())
        }
    }

    @Test fun `a memory is added, changed and deleted for its owner, and one whose answer is lost is not said to have failed`() = runBlocking {
        val company = open()
        val context = company.context("ada").first()
        // All whose memories the agent reads can be given one, also a project that has none yet.
        assertEquals(listOf(MemoryOwner("Personal", "@ada"), MemoryOwner("Role: Coder", "coder"), MemoryOwner("Project: Web", "P:web")), context.owners)
        fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
        posted.clear()

        // A new one needs a name and its text, and is sent whole, as one that is not to take the place of another.
        val add = memoryForm(company, context.owners[2])
        assertEquals(listOf("key", "summary", "value"), add.all.map { it.key })
        assertEquals(listOf("Add a memory", "Add it", "Project: Web. Something to know in every session: how a thing is done here, or what was learned the hard way."), listOf(add.label, add.submit, add.about))
        assertEquals(listOf("Name", "In a line", "Text"), add.all.map { it.label })
        assertNull(add.other)
        assertEquals("A memory needs a name.", assertThrows(IllegalArgumentException::class.java) { runBlocking { add.run(filled(add, "value" to "Something")) } }.message)
        assertEquals("A memory needs its text.", assertThrows(IllegalArgumentException::class.java) { runBlocking { add.run(filled(add, "key" to "build", "value" to " ")) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        assertNull(add.run(filled(add, "key" to " build ", "summary" to " How to build ", "value" to "Run `make`.\n")))
        assertEquals(listOf("context_set" to """{"scope":"P:web","key":"build","value":"Run `make`.\n","summary":"How to build","expected_updated_at":""}"""), posted.toList())
        // One that has the name already is not written over: that is said, and nothing is sent.
        posted.clear()
        assertEquals("There is a memory called “taken” there already. Change that one, or choose another name.", assertThrows(IllegalArgumentException::class.java) { runBlocking { add.run(filled(add, "key" to "taken", "value" to "Mine") ) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())

        // One that is changed opens with all of it, keeps its key, and is sent only if something was changed.
        posted.clear()
        val change = memoryForm(company, context.owners[1], context.memories[1])
        assertEquals(mapOf("summary" to "Two", "value" to "All of two"), filled(change))
        assertEquals(listOf("Change “k2”", "Save", "Role: Coder"), listOf(change.label, change.submit, change.about))
        assertNull(change.run(filled(change)))
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        change.run(filled(change, "value" to "All of two, and more"))
        assertEquals(listOf("context_set" to """{"scope":"coder","key":"k2","value":"All of two, and more","summary":"Two","expected_updated_at":"2026-01-01T10:00:00Z"}"""), posted.toList())
        // What the company refuses is said as it says it, and an answer that never came is not a refusal.
        assertEquals("Only a manager may change a role's memories.", assertThrows(ServeRefused::class.java) { runBlocking { change.run(filled(change, "value" to "locked")) } }.message)
        assertThrows(ServeUnavailable::class.java) { runBlocking { change.run(filled(change, "value" to "lost")) } }
        // The form's filling tells the two apart: after a lost answer it only sends again on a button that says so.
        val filling = io.github.turkeyman.headcount.core.settings.Filling(change)
        assertFalse(filling.save(filled(change, "value" to "lost")))
        assertTrue(filling.state.value.unknown != null && filling.state.value.refused == null)

        // It is deleted from the same form, after being asked.
        posted.clear()
        assertEquals("Delete “k2”? It cannot be brought back.", change.other!!.confirm)
        change.other!!.run()
        assertEquals(listOf("context_delete" to """{"scope":"coder","key":"k2"}"""), posted.toList())
        // One that cannot be read first gives no form to change it with.
        assertThrows(ServeRefused::class.java) { runBlocking { memoryForm(company, context.owners[0], context.memories[0]) } }
        Unit
    }

    @Test fun `an article is written, changed with only what was changed, and archived`() = runBlocking {
        val company = open()
        fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
        posted.clear()

        // A new one needs a title and its text, is sent whole, and what the company calls it is what opens.
        var made: String? = null
        val new = articleForm(company) { made = it }
        assertEquals(listOf("New article", "Publish", "What others will need to know again: how something works, or what was decided. Short, and about one thing."), listOf(new.label, new.submit, new.about))
        assertEquals(listOf("Title", "Text", "Tags"), new.all.map { it.label })
        assertNull(new.other)
        assertEquals("An article needs a title.", assertThrows(IllegalArgumentException::class.java) { runBlocking { new.run(filled(new, "body" to "Text")) } }.message)
        assertEquals("An article needs its text.", assertThrows(IllegalArgumentException::class.java) { runBlocking { new.run(filled(new, "title" to "How we ship", "body" to " ")) } }.message)
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        assertNull(new.run(filled(new, "title" to " How we ship ", "body" to "Push.\n", "tags" to "Ops, #ship")))
        assertEquals(listOf("kb_write" to """{"title":"How we ship","body":"Push.\n","tags":["ops","ship"]}"""), posted.toList())
        assertEquals("how-we-ship", made)

        // One that is changed opens as it reads, and only what was changed is sent, against the version it was read at.
        posted.clear()
        val change = articleForm(company, "deploy")
        assertEquals(mapOf("title" to "Deploying", "body" to "Push, then wait.", "tags" to "ops, ship", "note" to ""), filled(change))
        assertEquals(listOf("Change the article", "Save", ""), listOf(change.label, change.submit, change.about))
        posted.clear()
        assertNull(change.run(filled(change)))
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        change.run(filled(change, "body" to "Push, then watch.", "note" to " Watching, not waiting "))
        assertEquals("kb_write" to """{"slug":"kb:deploy","body":"Push, then watch.","note":"Watching, not waiting","expected_version":3}""", posted.last())
        change.run(filled(change, "tags" to "ops"))
        assertEquals("kb_write" to """{"slug":"kb:deploy","tags":["ops"],"expected_version":3}""", posted.last())
        // What the company refuses is said as it says it, and an answer that never came is not a refusal.
        assertEquals("Only its author may change it.", assertThrows(ServeRefused::class.java) { runBlocking { change.run(filled(change, "body" to "locked")) } }.message)
        val filling = io.github.turkeyman.headcount.core.settings.Filling(change)
        assertFalse(filling.save(filled(change, "body" to "lost")))
        assertTrue(filling.state.value.unknown != null && filling.state.value.refused == null)

        // It is archived from the same form, after being asked; one that is archived already is not offered that.
        posted.clear()
        assertEquals(listOf("Archive", "Archive “Deploying”? It no longer turns up in lists and searches. Links to it still work, and changing it brings it back."), change.other!!.let { listOf(it.label, it.confirm) })
        change.other!!.run()
        assertEquals(listOf("kb_archive" to """{"slug":"kb:deploy"}"""), posted.toList())
        deploy = Triple(3, "@morgan", true)
        assertNull(articleForm(company, "deploy").other)
        assertEquals(Article(ArticleSummary("deploy", "Deploying", listOf("ops", "ship"), "2 h ago"), "Push, then wait.", 3, "morgan", true), company.article("deploy"))
        // One that cannot be read first gives no form to change it with.
        assertEquals("This article can no longer be read.", assertThrows(IllegalStateException::class.java) { runBlocking { articleForm(company, "gone") } }.message)
        // Only one the company says it has not is none. One it will not show, one it refuses another way and one it fails over are not read, and say why.
        assertNull(company.article("gone"))
        for ((slug, why) in listOf("private" to "Not yours to read.", "odd" to "The knowledge base is being moved.", "broken" to "The database is locked."))
            assertEquals(slug, why, assertThrows(ServeRefused::class.java) { runBlocking { company.article(slug) } }.message)
        assertEquals("Not yours to read.", assertThrows(ServeRefused::class.java) { runBlocking { articleForm(company, "private") } }.message)
        // One whose version the company does not give can be read, and is not changed: the change would be taken over anything.
        assertNull(company.article("unnumbered")!!.version)
        val unnumbered = articleForm(company, "unnumbered")
        posted.clear()
        val refused = assertThrows(IllegalStateException::class.java) { runBlocking { unnumbered.run(filled(unnumbered, "body" to "Mine")) } }
        assertEquals("The company did not say which version of this article it is at, so it cannot be changed from here.", refused.message)
        assertEquals(emptyList<String>(), posted.filter { it.first != "kb_read" }.map { it.second })
        Unit
    }

    @Test fun `an article's earlier versions are listed newest first, and one is read in its place until the latest is gone back to`() = runBlocking {
        val company = open()
        val reading = ArticleReading(company, "deploy")
        assertEquals(ArticleReading.State(), reading.state.value)
        reading.read()
        assertEquals(listOf(true, 3, true), reading.state.value.let { listOf(it.read, it.now!!.version, it.earlier) })
        // The company lists them in what order it likes; the newest is the article as it is now, and is asked for as that.
        assertEquals(listOf(null to ("Version 3 · as it is now" to "@morgan · 2 h ago · Waiting added"), 2 to ("Version 2" to "@riley · 3 h ago"), 1 to ("Version 1" to "@ada · 24 h ago · First")), reading.versions())
        posted.clear()
        reading.look(2)
        assertEquals(listOf("kb_read" to """{"slug":"kb:deploy","version":2}"""), posted.toList())
        val old = reading.state.value
        assertEquals(listOf(2, "Deploying, before", "Push, then hope.", null), listOf(old.wanted, old.shown!!.summary.title, old.shown!!.body, old.says))
        // The article as it is now is read again beside it, and the earlier one stays.
        deploy = Triple(4, "@grace", false)
        reading.read()
        assertEquals(listOf(4, 2, "Push, then hope."), reading.state.value.let { listOf(it.now!!.version, it.wanted, it.shown!!.body) })
        // One the company does not have, and one whose answer is lost, are said to be that, and the latest is shown again.
        reading.look(1)
        assertEquals(listOf(null, "Push, then wait.", "Version 1 could not be read: kb:deploy has no version 1"), reading.state.value.let { listOf(it.wanted, it.shown!!.body, it.says) })
        reading.look(9)
        assertEquals(null to true, reading.state.value.let { it.wanted to it.says!!.startsWith("Version 9 could not be read: ") })
        // An answer that is not that version, or holds no article, is not shown as it, and there is nothing of it to bring back.
        for ((asked, why) in listOf(5 to "The company's answer is not version 5.", 6 to "The company's answer does not hold the article.", 7 to "The company's answer does not hold the article."))  {
            reading.look(asked)
            assertEquals(listOf(null, null, "Push, then wait.", "Version $asked could not be read: $why"), reading.state.value.let { listOf(it.wanted, it.old, it.shown!!.body, it.says) })
            assertThrows(ServeUnavailable::class.java) { runBlocking { company.article("deploy", asked) } }
        }
        reading.look(2); reading.look(null)
        assertEquals(listOf(null, null, "Push, then wait.", null), reading.state.value.let { listOf(it.wanted, it.old, it.shown!!.body, it.says) })
        // A reading that fails leaves the article as it was read last, and says so; one the company has not is none.
        val failing = ArticleReading(object : Company by company { override suspend fun article(slug: String, version: Int?): Article? = throw ServeUnavailable("Could not reach Serve.") }, "deploy")
        failing.read()
        assertEquals(ArticleReading.State(read = true, failed = "Could not reach Serve."), failing.state.value)
        val gone = ArticleReading(company, "gone").also { it.read() }
        assertEquals(ArticleReading.State(read = true), gone.state.value)
        assertFalse(gone.state.value.earlier)
        // A list of versions that cannot be made out is not passed off as a shorter one.
        history = """{"ok":true,"result":[{"version":3,"author":"@morgan"},{"author":"@riley"}]}"""
        assertThrows(ServeUnavailable::class.java) { runBlocking { reading.versions() } }
        history = """{"ok":true,"result":{"versions":[]}}"""
        assertThrows(ServeUnavailable::class.java) { runBlocking { reading.versions() } }
        history = """{"ok":false,"error":"No such article."}"""
        assertEquals("No such article.", assertThrows(ServeRefused::class.java) { runBlocking { reading.versions() } }.message)
        Unit
    }

    @Test fun `an earlier version is brought back whole as the newest, over the version the article is at now`() = runBlocking {
        val company = open()
        fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
        val old = company.article("deploy", 2)!!
        var back: String? = null
        val form = articleForm(company, "deploy", old) { back = it }
        assertEquals(listOf("Bring back version 2", "Save"), listOf(form.label, form.submit))
        assertEquals(mapOf("title" to "Deploying, before", "body" to "Push, then hope.", "tags" to "ops, ship", "note" to "Back to version 2"), form.all.associate { it.key to it.start })
        // Archiving is not offered beside bringing a version back.
        assertNull(form.other)
        posted.clear()
        // Untouched, it is still written: how it read then is not how it reads now.
        assertNull(form.run(filled(form)))
        assertEquals("kb_write" to """{"slug":"kb:deploy","title":"Deploying, before","body":"Push, then hope.","note":"Back to version 2","expected_version":3}""", posted.last())
        assertEquals("deploy", back)
        // What was changed in it first is what is written, and a change made meanwhile is said before anything is.
        back = null; posted.clear()
        deploy = Triple(4, "@grace", false)
        val said = assertThrows(IllegalStateException::class.java) { runBlocking { form.run(filled(form, "body" to "Push, then hope again.", "tags" to "ops")) } }
        assertEquals("@grace changed this article while you were writing. Save again to put yours in its place; theirs stays among its earlier versions.", said.message)
        assertEquals(emptyList<String>(), posted.filter { it.first != "kb_read" }.map { it.second })
        assertNull(back)
        assertNull(form.run(filled(form, "body" to "Push, then hope again.", "tags" to "ops")))
        assertEquals("""{"slug":"kb:deploy","title":"Deploying, before","body":"Push, then hope again.","tags":["ops"],"note":"Back to version 2","expected_version":4}""", posted.last().second)
        assertEquals("deploy", back)
    }

    @Test fun `an article that somebody else changed or archived meanwhile is not written over unseen`() = runBlocking {
        val company = open()
        fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
        fun said(form: Field.Form, values: Map<String, String>) = assertThrows(Exception::class.java) { runBlocking { form.run(values) } }.message
        val change = articleForm(company, "deploy")
        val mine = filled(change, "body" to "Mine")
        posted.clear()

        // Another writer changes it while it is rewritten here. That is said and nothing is written; what was typed is still the form's to send.
        deploy = Triple(4, "@grace", false)
        assertEquals("@grace changed this article while you were writing. Save again to put yours in its place; theirs stays among its earlier versions.", said(change, mine))
        assertEquals(emptyList<String>(), posted.filter { it.first != "kb_read" }.map { it.second })
        // Saving again is meant, and goes against the version that was then seen.
        assertNull(change.run(mine))
        assertEquals("""{"slug":"kb:deploy","body":"Mine","expected_version":4}""", posted.last().second)

        // Where it changes between the look and the save the company refuses, as a conflict. The article is read again
        // at once, and the next save goes against what that found.
        assertEquals("@riley changed this article while you were writing. Save again to put yours in its place; theirs stays among its earlier versions.", said(change, filled(change, "body" to "raced")))
        assertNull(change.run(mine))
        assertEquals("""{"slug":"kb:deploy","body":"Mine","expected_version":5}""", posted.last().second)

        // One that was archived meanwhile is brought back only when that is meant.
        posted.clear()
        deploy = Triple(5, "@riley", true)
        assertEquals("This article was archived while you were writing. Save again to bring it back with your text.", said(change, mine))
        assertEquals(emptyList<String>(), posted.filter { it.first != "kb_read" }.map { it.second })
        assertNull(change.run(mine))
        assertEquals("""{"slug":"kb:deploy","body":"Mine","expected_version":5}""", posted.last().second)
        Unit
    }

    @Test fun `a memory that somebody else changed or deleted meanwhile is not written over unseen`() = runBlocking {
        val company = open()
        val context = company.context("ada").first()
        fun filled(form: Field.Form, vararg typed: Pair<String, String>) = form.all.associate { it.key to it.start } + typed
        fun said(form: Field.Form, values: Map<String, String>) = assertThrows(Exception::class.java) { runBlocking { form.run(values) } }.message
        val change = memoryForm(company, context.owners[1], context.memories[1])
        val mine = filled(change, "value" to "Mine")
        posted.clear()

        // Another writer changes it while it is rewritten here. That is said and nothing is sent; what was typed is still the form's to send.
        k2 = ROLE_NOTE.replace("10:00:00Z", "11:00:00Z").replace("@morgan", "@grace")
        assertEquals("@grace changed this memory while you were writing. Save again to put yours in its place.", said(change, mine))
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        // Saving again is meant, and goes against the version that was then seen.
        assertNull(change.run(mine))
        assertEquals(listOf("context_set" to """{"scope":"coder","key":"k2","value":"Mine","summary":"Two","expected_updated_at":"2026-01-01T11:00:00Z"}"""), posted.toList())

        // Where it changes between the look and the save the company refuses. The memory is read again before the
        // next save, which then goes against what that found.
        posted.clear()
        assertEquals("@riley changed this memory while you were writing. Save again to put yours in its place.", said(change, filled(change, "value" to "raced")))
        assertNull(change.run(mine))
        assertEquals(listOf("2026-01-01T11:00:00Z", "2026-01-01T12:00:00Z"), posted.map { it.second.substringAfter("\"expected_updated_at\":\"").removeSuffix("\"}") })
        assertEquals("""{"scope":"coder","key":"k2","value":"Mine","summary":"Two","expected_updated_at":"2026-01-01T12:00:00Z"}""", posted.last().second)
        // The same where the company says it in an answer that is otherwise in order.
        posted.clear()
        assertEquals("@quinn changed this memory while you were writing. Save again to put yours in its place.", said(change, filled(change, "value" to "clashed")))
        assertNull(change.run(mine))
        assertEquals(listOf("2026-01-01T12:00:00Z", "2026-01-01T13:00:00Z"), posted.map { it.second.substringAfter("\"expected_updated_at\":\"").removeSuffix("\"}") })
        // A conflict carries the company's name for it, whichever way it is said.
        assertEquals(listOf(409, "VERSION_CHANGED"), assertThrows(ServeRefused::class.java) { runBlocking { company.remember("coder", "k2", "raced", "Two", "stale") } }.let { listOf(it.status, it.code) })

        // One that was deleted meanwhile is put back only when that is meant: as a new one, that takes no other's place.
        posted.clear()
        k2 = null
        assertEquals("This memory was deleted while you were writing. Save again to put it back.", said(change, mine))
        assertEquals(emptyList<Pair<String, String>>(), posted.toList())
        assertNull(change.run(mine))
        assertEquals(listOf("context_set" to """{"scope":"coder","key":"k2","value":"Mine","summary":"Two","expected_updated_at":""}"""), posted.toList())
        Unit
    }

    @Test fun `an agent's context is its prompt by headings and its memories by owner, and a session can be typed into`() = runBlocking {
        val company = open()
        val context = company.context("ada").first()
        assertEquals(listOf(PromptPart("Opening", "3 words", "You are Ada."), PromptPart("Rules", "4 words", "Be brief and kind.")), context.prompt)
        assertEquals(listOf(Memory("Personal", "@ada", "k1", "One"), Memory("Role: Coder", "coder", "k2", "Two")), context.memories)
        assertEquals(MemoryText("All of two", "2 h ago", "morgan", "2026-01-01T10:00:00Z", "Two"), company.memory(context.memories[1]))
        posted.clear()
        company.tell("ada", "Stop there")
        assertEquals(listOf("session_input" to """{"session":"S-9","text":"Stop there"}"""), posted)
        assertThrows(ServeRefused::class.java) { runBlocking { company.tell("morgan", "Hello") } }
        Unit
    }

    @Test fun `an answer quotes the card that was read, and is refused here without one`() {
        val company = open()
        posted.clear()
        runBlocking { company.answer("D-7", 1, "") }
        assertEquals("""{"request":"D-7","choice":"b","expected_card":"card-1"}""", posted.single().second)
        assertThrows(ServeRefused::class.java) { runBlocking { company.answer("D-8", 0, "") } }
        assertTrue(posted.size == 1)
    }
}
