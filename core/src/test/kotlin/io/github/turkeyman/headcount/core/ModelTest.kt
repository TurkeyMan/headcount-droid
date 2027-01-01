package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.AccountOptions
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.AttentionKind
import io.github.turkeyman.headcount.core.model.Change
import io.github.turkeyman.headcount.core.model.ModelOption
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.deliverySays
import io.github.turkeyman.headcount.core.model.shut
import io.github.turkeyman.headcount.core.model.TextPart
import io.github.turkeyman.headcount.core.model.Warmth
import io.github.turkeyman.headcount.core.model.effortNote
import io.github.turkeyman.headcount.core.model.modelStrength
import io.github.turkeyman.headcount.core.model.splitReferences
import io.github.turkeyman.headcount.core.model.standing
import io.github.turkeyman.headcount.core.sample.SampleCompany
import io.github.turkeyman.headcount.core.model.AgentState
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
        // A link may name one post of a chat; the chat is the thing opened and the post is what it points at.
        val post = splitReferences("See C-88:412.")[1].address!!
        assertEquals(listOf("chat/C-88:412", "412", "chat/C-88", null), listOf(post.key, post.post, post.whole.key, post.whole.post))
        // Someone of another company is one name and opens nothing; neither half is taken for a person here.
        assertEquals(listOf(TextPart("Ask @design:alex or "), TextPart("@morgan", Address.chatWith("morgan"))), splitReferences("Ask @design:alex or @morgan"))
    }

    @Test fun `an address is described from the snapshot and a missing one is not thrown on`() {
        assertEquals("Riley", now.describe(Address.chatWith("riley")).title)
        assertEquals("T-425", now.describe(Address.ticket("T-425")).short)
        assertEquals("#186", now.describe(Address.pull("186")).short)
        assertNull(now.describe(Address("ticket/T-9999")).kind)
    }

    @Test fun `the sample company tells of a pull request as a server would`() = kotlinx.coroutines.runBlocking {
        val company = SampleCompany()
        val now = company.snapshot.value
        // Written as "#186" in text it is the one pull request of that number; one in hand is called as the server calls it.
        assertEquals("northwind/headcount#186", now.pullOf("186")?.id)
        assertEquals(listOf("#186"), now.person("ada")!!.prs.map(now::pullCalled))
        assertEquals(listOf("northwind/headcount#186"), company.ticket("T-431")!!.prs)
        val open = company.readPull("northwind/headcount#186")
        assertEquals(listOf("open", "No conflicts with main.", "asked for changes"), listOf(open.state, open.standing("open"), open.talk!!.reviews.single().verdict))
        assertEquals("Merged 3 h ago by riley-example.", company.readPull("northwind/headcount#7").standing("merged"))
    }

    @Test fun `the sample company takes an agent from the form, into a new job or one there is, and refuses a name that is taken`() = kotlinx.coroutines.runBlocking {
        val company = SampleCompany()
        fun of(handle: String) = company.snapshot.value.person(handle)!!
        val form = company.hire()
        form.begin()
        assertEquals(listOf("Claude Max · work", "ChatGPT Pro", "Gemini Ultra"), form.state.value.offered.map { it.name })
        // A new job, on what was chosen.
        form.name("Zed"); form.job("Archivist"); form.choose(form.state.value.offered[1])
        assertNull(form.state.value.joins)
        assertEquals("zed", form.add())
        assertEquals(listOf("Zed", "Archivist", "ChatGPT Pro", "Sol", AgentState.Sleeping), of("zed").let { listOf(it.name, it.role, it.account, it.model, it.state) })
        // A job there is already is joined, and runs on what it runs on.
        val again = company.hire()
        again.begin()
        again.name("Yan"); again.job("archivist")
        assertEquals("There is a job Archivist already. Yan joins it, and runs on what it runs on.", again.state.value.said)
        assertEquals("yan", again.add())
        assertEquals(listOf("Archivist", "ChatGPT Pro", "Sol"), of("yan").let { listOf(it.role, it.account, it.model) })
        // A name that is taken is refused, and nobody is added.
        val people = company.snapshot.value.people.size
        again.name("Zed")
        assertNull(again.add())
        assertEquals("@zed is taken. Choose another name.", again.state.value.refused)
        assertEquals(people, company.snapshot.value.people.size)
    }

    @Test fun `a worker started on a full server waits for a free place, and takes the next that comes free`() = kotlinx.coroutines.runBlocking {
        val company = SampleCompany()
        fun of(handle: String) = company.snapshot.value.person(handle)!!
        // There is room for one more.
        val first = company.teamWork.start("coder", null, "Look at the build", null, null, null)!!
        assertEquals(AgentState.Working to null, of(first).state to company.snapshot.value.full)
        val second = company.teamWork.start("coder", null, "Look at the tests", null, null, null)!!
        assertEquals(AgentState.Crowded, of(second).state)
        assertEquals("Look at the tests · waiting for a free place", of(second).doing)
        assertTrue(company.snapshot.value.full!!.endsWith("agents working"))
        // The first is paused, and its place goes to the one that waits.
        company.pause(first, true)
        assertEquals(listOf(AgentState.Working, "Look at the tests", null), listOf(of(second).state, of(second).doing, company.snapshot.value.full))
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
        // A change of model waits for her next turn: the badge is of what she will wake on, and what she has until then is kept.
        val quinn = now.person("quinn")!!
        assertEquals(listOf("Opus 5.5", "Claude Max · work", 71), now.runsOn(quinn)!!.let { listOf(it.name, it.account, it.used) })
        assertEquals(io.github.turkeyman.headcount.core.model.Until("Sol", "ChatGPT Pro", "high"), quinn.until)
        assertEquals(100, now.accounts.first { it.name == "ChatGPT Pro" }.fullest?.used)
    }

    @Test fun `answering a decision takes it off what waits`() = runBlocking {
        company.answer("D-14", 1, "")
        assertTrue(now.decisions.isEmpty())
        assertTrue(now.attention.none { it.kind == AttentionKind.Decision })
    }

    @Test fun `a posted message joins the conversation`() = runBlocking {
        val address = Address.chatWith("riley")
        val before = company.talk(address).first().messages.size
        company.post(address, "Everything since the last seen event.")
        assertEquals(before + 1, company.talk(address).first().messages.size)
    }

    @Test fun `search finds across kinds`() {
        assertEquals(listOf("People"), now.search("ril", "manu").map { it.title })
        assertEquals(listOf("Tickets"), now.search("stream", "manu").map { it.title })
        assertTrue(now.search("  ", "manu").isEmpty())
    }

    @Test fun `a Serve address is an origin, over https unless it is this machine`() {
        assertEquals("https://serve.example", ServeAddress.parse(" serve.example/ "))
        assertEquals("https://serve.example:8443", ServeAddress.parse("https://serve.example:8443"))
        // A Serve open to the internet answers on a port of its own beside the web client's, and the port is kept however it is typed.
        for (typed in listOf("https://headcount.example.com:4780", "headcount.example.com:4780", " https://headcount.example.com:4780/ ", "HTTPS://Headcount.Example.com:4780"))
            assertEquals("https://headcount.example.com:4780", ServeAddress.parse(typed))
        assertEquals("https://headcount.example.com", ServeAddress.parse("https://headcount.example.com:443"))
        assertEquals("http://localhost:4780", ServeAddress.parse("localhost:4780"))
        assertEquals("http://localhost:4780", ServeAddress.parse("http://localhost:4780"))
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("http://serve.example") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("http://10.0.2.2:4780") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("https://serve.example/c/x/") }
        assertThrows(ServeAddress.Invalid::class.java) { ServeAddress.parse("") }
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

    @Test fun `a chat with another company says what waits and why nothing more is taken, the reason once`() {
        // An own chat, or one the server says nothing of, says nothing and stays open.
        assertEquals(listOf<String?>(null, null), Talk().let { listOf(it.deliverySays, it.shut) })
        // One message waits while the companies are apart. A count that is missing or nought is still the one last sent.
        val one = "Your last message waits here: the two companies are not paired at present. It is sent by itself once a manager of each has agreed."
        assertEquals(listOf(one, one, one), listOf(1, 0, null).map { Talk(delivery = "held", sending = "apart", waiting = it).deliverySays })
        // Apart with nothing waiting shuts the field all the same, and open again takes more.
        assertEquals("Nothing more can be sent until a manager of each company has agreed to pair them.", Talk(sending = "apart").shut)
        assertNull(Talk(sending = "open", delivery = "queued").shut)
        // Refused without a reason, and with one that is said beside the field where nothing stands under the messages.
        assertEquals("Not delivered. Their company did not accept this chat.", Talk(delivery = "refused", sending = "closed").deliverySays)
        assertEquals("This chat takes no more messages. They ended the pairing.", Talk(sending = "closed", refused = "They ended the pairing.").shut)
        assertEquals("This chat takes no more messages.", Talk(sending = "closed").shut)
        // A chat whose company cannot be told is over unless the server opened it, and what waits in a closed one is not promised.
        assertEquals("This chat takes no more messages. It can no longer be told for certain which company this chat was with.", Talk(certain = false).shut)
        assertNull(Talk(certain = false, sending = "open").shut)
        assertEquals("Your last 3 messages wait here, and pairing the companies will not send them. Gone.", Talk(delivery = "held", sending = "closed", refused = "Gone.", waiting = 3).deliverySays)
    }
}
