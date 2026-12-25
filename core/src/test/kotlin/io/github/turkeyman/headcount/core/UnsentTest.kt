package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.serve.Notebook
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class UnsentTest {
    // The device, which outlives the app: each new Unsent over it is a new start of the app.
    private class Device(var text: String? = null, var full: Boolean = false) : Notebook {
        override fun read() = text
        override fun write(text: String) { if (full) throw IllegalStateException("No room") else this.text = text }
    }
    private val device = Device()
    private val doubt = "This may not have been sent. Check the chat before sending it again."

    @Test fun `what was typed is there again after a new start, and what was emptied is not`() {
        val first = Unsent(device)
        assertEquals(emptyMap<String, String>(), first.drafts)
        first.typed("chat/C-5", "Half a thought"); first.typed("tell:chat/@ada", "ls"); first.typed("chat/C-6", "  ")
        assertEquals(mapOf("chat/C-5" to "Half a thought", "tell:chat/@ada" to "ls"), Unsent(device).drafts)
        first.typed("chat/C-5", "Half a thought, finished"); first.typed("tell:chat/@ada", "")
        val second = Unsent(device)
        assertEquals(mapOf("chat/C-5" to "Half a thought, finished"), second.drafts)
        assertEquals(emptyMap<String, String>(), second.doubts)
        // Another person or company keeps its own.
        assertEquals(emptyMap<String, String>(), Unsent(Device()).drafts)
    }

    /** Something being sent whose end the test decides: [arrive], [fail], or neither, which is the app going first. */
    private inner class Sending(scope: CoroutineScope, unsent: Unsent, key: String, text: String, says: String = doubt, whole: Boolean = false) {
        private val end = CompletableDeferred<Unit>()
        var failed: Throwable? = null
        private val job = scope.launch(start = CoroutineStart.UNDISPATCHED) { try { unsent.send(key, text, says, whole) { end.await() } } catch (e: Exception) { failed = e } }
        suspend fun arrive() { end.complete(Unit); job.join() }
        suspend fun fail(why: Exception) { end.completeExceptionally(why); job.join() }
        suspend fun leave() = job.cancelAndJoin()
    }

    @Test fun `a message sent and settled is not given back`() = runBlocking {
        val first = Unsent(device)
        first.typed("chat/C-5", "Done."); first.typed("chat/C-6", "Later")
        val sending = Sending(this, first, "chat/C-5", "Done.")
        assertEquals(mapOf("chat/C-6" to "Later"), first.drafts)
        sending.arrive()
        val second = Unsent(device)
        assertEquals(mapOf("chat/C-6" to "Later"), second.drafts)
        assertEquals(emptyMap<String, String>(), second.doubts)
        // What sending gives is given on.
        assertEquals(7, first.send("chat/C-5", "Again", doubt) { 7 })
    }

    @Test fun `a message on its way as the app went is given back in doubt, until it is sent or emptied`() = runBlocking {
        val first = Unsent(device)
        val lost = Sending(this, first, "chat/C-5", "Done.")
        // More was typed for the same chat before the app went.
        first.typed("chat/C-5", "And another thing")
        val second = Unsent(device)
        assertEquals(mapOf("chat/C-5" to "Done.\n\nAnd another thing"), second.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), second.doubts)
        lost.leave()
        // The doubt stays with the text through another start, and while it is changed.
        second.typed("chat/C-5", "Done. And another thing")
        val third = Unsent(device)
        assertEquals(mapOf("chat/C-5" to "Done. And another thing"), third.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), third.doubts)
        // Sending it, or emptying it, ends the doubt.
        val again = Sending(this, third, "chat/C-5", "Done. And another thing")
        assertEquals(emptyMap<String, String>(), third.doubts)
        again.arrive()
        assertEquals(emptyMap<String, String>(), Unsent(device).doubts)

        val emptied = Unsent(Device(text = """{"going":[{"key":"chat/C-5","text":"Done.","says":"$doubt"}]}"""))
        assertEquals(mapOf("chat/C-5" to doubt), emptied.doubts)
        emptied.typed("chat/C-5", "")
        assertEquals(emptyMap<String, String>(), emptied.doubts)
        assertEquals(emptyMap<String, String>(), emptied.drafts)
    }

    @Test fun `two messages on their way to one chat are kept apart, and the end of one does not settle the other`() = runBlocking {
        val first = Unsent(device)
        val one = Sending(this, first, "chat/C-5", "First")
        val two = Sending(this, first, "chat/C-5", "Second")
        one.arrive()
        // The second is still on its way as the app goes: it alone comes back, with its warning.
        val second = Unsent(device)
        assertEquals(mapOf("chat/C-5" to "Second"), second.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), second.doubts)
        two.leave()

        // The other way about, the first comes back. Both on their way come back in the order they were sent.
        val other = Device()
        val third = Unsent(other)
        val a = Sending(this, third, "chat/C-5", "First")
        val b = Sending(this, third, "chat/C-5", "Second")
        assertEquals(mapOf("chat/C-5" to "First\n\nSecond"), Unsent(other).drafts)
        b.arrive()
        assertEquals(mapOf("chat/C-5" to "First"), Unsent(other).drafts)
        assertEquals(mapOf("chat/C-5" to doubt), Unsent(other).doubts)
        // One refused while the other is on its way is typed again, and the other still comes back before it in doubt.
        val c = Sending(this, third, "chat/C-5", "Third")
        a.fail(ServeRefused("The chat is closed.", 200))
        assertEquals(mapOf("chat/C-5" to "First"), third.drafts)
        assertEquals(emptyMap<String, String>(), third.doubts)
        assertEquals(mapOf("chat/C-5" to "Third\n\nFirst"), Unsent(other).drafts)
        c.arrive()
        assertEquals(mapOf("chat/C-5" to "First"), Unsent(other).drafts)
        assertEquals(emptyMap<String, String>(), Unsent(other).doubts)
    }

    @Test fun `an answer on its way comes back whole, and one chosen since stays as it is with the warning`() = runBlocking {
        val says = "This may not have been answered. Check before answering again."
        // A choice and its note, as the view of a decision keeps them: the number of the choice, then the note.
        val first = Unsent(device)
        val lost = Sending(this, first, "answer:D-7", "0\nShip it", says, whole = true)
        val second = Unsent(device)
        assertEquals(mapOf("answer:D-7" to "0\nShip it"), second.drafts)
        assertEquals(mapOf("answer:D-7" to says), second.doubts)
        lost.leave()

        // Another choice and note were made while the answer was on its way: they are what is there afterwards, not a mix of the two.
        val other = Device()
        val third = Unsent(other)
        val gone = Sending(this, third, "answer:D-7", "0\nShip it", says, whole = true)
        third.typed("answer:D-7", "2\nWait for the audit")
        val fourth = Unsent(other)
        assertEquals(mapOf("answer:D-7" to "2\nWait for the audit"), fourth.drafts)
        assertEquals(mapOf("answer:D-7" to says), fourth.doubts)
        // The same holds where the reply is lost while the app stays open.
        gone.fail(ServeUnavailable("Could not reach Serve."))
        assertEquals(mapOf("answer:D-7" to "2\nWait for the audit"), third.drafts)
        assertEquals(mapOf("answer:D-7" to says), third.doubts)
    }

    @Test fun `a message that was refused is typed again, unless something else was typed meanwhile`() = runBlocking {
        val unsent = Unsent(device)
        for (refusal in listOf(ServeRefused("The chat is closed.", 200), ServeRefused("Not yours.", 403))) {
            val sending = Sending(this, unsent, "chat/C-5", "Done.")
            sending.fail(refusal)
            // Whoever sent it is told why.
            assertEquals(refusal, sending.failed)
            assertEquals(mapOf("chat/C-5" to "Done."), unsent.drafts)
            // It is known not to have arrived, so nothing is in doubt, now or after a new start.
            assertEquals(emptyMap<String, String>(), unsent.doubts)
            assertEquals(mapOf("chat/C-5" to "Done."), Unsent(device).drafts)
            assertEquals(emptyMap<String, String>(), Unsent(device).doubts)
        }
        val sending = Sending(this, unsent, "chat/C-5", "Done.")
        unsent.typed("chat/C-5", "Something new")
        sending.fail(ServeRefused("The chat is closed.", 200))
        assertEquals(mapOf("chat/C-5" to "Something new"), unsent.drafts)
        // With nowhere to keep it, it is kept as long as the app is open.
        val loose = Unsent()
        loose.typed("chat/C-5", "Half a thought")
        assertEquals(mapOf("chat/C-5" to "Half a thought"), loose.drafts)
    }

    @Test fun `a message whose reply never came is not called refused, and comes back with the warning to check first`() = runBlocking {
        // No reply, a server that failed while it was at it, a reply that cannot be read, and a screen left before the reply.
        val open = listOf(ServeUnavailable("Could not reach Serve."), ServeRefused("Internal error", 500), IllegalArgumentException("Unexpected JSON token"), null)
        for (failure in open) {
            val kept = Device()
            val unsent = Unsent(kept)
            val sending = Sending(this, unsent, "chat/C-5", "Done.")
            unsent.typed("chat/C-5", "And another thing")
            if (failure == null) sending.leave() else sending.fail(failure)
            assertEquals("$failure", mapOf("chat/C-5" to "Done.\n\nAnd another thing"), unsent.drafts)
            assertEquals("$failure", mapOf("chat/C-5" to doubt), unsent.doubts)
            // It is not given back a second time by the next start, and the warning is still there.
            assertEquals("$failure", mapOf("chat/C-5" to "Done.\n\nAnd another thing"), Unsent(kept).drafts)
            assertEquals("$failure", mapOf("chat/C-5" to doubt), Unsent(kept).doubts)
        }
        // The text that came back is sent again, and that is refused. The refusal tells of the second sending only: the
        // first may still have arrived, so the warning is back with the text, now and after a new start.
        val kept = Device()
        val unsent = Unsent(kept)
        Sending(this, unsent, "chat/C-5", "Done.").fail(ServeUnavailable("Could not reach Serve."))
        assertEquals(mapOf("chat/C-5" to doubt), unsent.doubts)
        val again = Sending(this, unsent, "chat/C-5", "Done.", "Another warning")
        assertEquals(emptyMap<String, String>(), unsent.doubts)
        again.fail(ServeRefused("The chat is closed.", 200))
        assertEquals(mapOf("chat/C-5" to "Done."), unsent.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), unsent.doubts)
        assertEquals(mapOf("chat/C-5" to "Done."), Unsent(kept).drafts)
        assertEquals(mapOf("chat/C-5" to doubt), Unsent(kept).doubts)
        // The same holds for what came back with a new start, and it ends once the text does arrive.
        val restarted = Unsent(kept)
        Sending(this, restarted, "chat/C-5", "Done.").fail(ServeRefused("Not yours.", 403))
        assertEquals(mapOf("chat/C-5" to doubt), Unsent(kept).doubts)
        Sending(this, restarted, "chat/C-5", "Done.").arrive()
        assertEquals(emptyMap<String, String>(), Unsent(kept).drafts)
        assertEquals(emptyMap<String, String>(), Unsent(kept).doubts)
        assertEquals(listOf(true, true, false, false, false), listOf(ServeRefused("No", 200), ServeRefused("No", 404), ServeRefused("Busy", 503), ServeUnavailable("Gone"), IllegalStateException("Odd")).map(Unsent::refused))
    }

    @Test fun `what is kept and cannot be read is taken for nothing, and a device with no room loses nothing while the app is open`() {
        for (odd in listOf("not json", "[1]", """{"drafts":[1],"going":[1,{"text":"x"},{"key":"a","text":7},{"key":"b","text":" "}],"doubts":"x"}""", """{"drafts":{"a":1,"b":null}}""", """{"going":{"a":{"text":"x","says":"y"}}}"""))
            assertEquals(odd, emptyMap<String, String>(), Unsent(Device(odd)).drafts)
        val full = Device(full = true)
        val unsent = Unsent(full)
        unsent.typed("chat/C-5", "Half a thought")
        assertEquals(mapOf("chat/C-5" to "Half a thought"), unsent.drafts)
        assertEquals(emptyMap<String, String>(), Unsent(full).drafts)
    }
}
