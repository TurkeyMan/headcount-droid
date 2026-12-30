package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Picture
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
    // Where the device keeps the data of pictures, which outlives the app as the text does.
    private class Rack(var full: Boolean = false) : Shelf {
        val held = LinkedHashMap<String, String>()
        override fun read(at: String) = held[at]
        override fun write(at: String, data: String) { if (full) throw IllegalStateException("No room") else held[at] = data }
        override fun remove(at: String) { held.remove(at) }
        override fun all() = held.keys.toList()
    }
    private val rack = Rack()
    private val cat = Picture("cat.png", "CAT")
    private val dog = Picture("dog.png", "DOG")
    private val owl = Picture("owl.png", "OWL")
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
    private inner class Sending(scope: CoroutineScope, unsent: Unsent, key: String, text: String, says: String = doubt, whole: Boolean = false, post: Boolean = false) {
        private val end = CompletableDeferred<Unit>()
        var failed: Throwable? = null
        private val job = scope.launch(start = CoroutineStart.UNDISPATCHED) { try { if (post) unsent.post(key, text, says) { end.await() } else unsent.send(key, text, says, whole) { end.await() } } catch (e: Exception) { failed = e } }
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

    @Test fun `pictures chosen wait through a new start, and one taken out is no longer kept`() {
        val first = Unsent(device, rack)
        val one = first.shelve(cat); val two = first.shelve(dog)
        first.pictured("chat/C-5", listOf(one, two))
        val second = Unsent(device, rack)
        assertEquals(mapOf("chat/C-5" to listOf(one, two)), second.pictures)
        assertEquals(listOf(cat, dog), second.pictures.getValue("chat/C-5").map(second::picture))
        second.pictured("chat/C-5", listOf(two))
        assertEquals(listOf("DOG"), rack.held.values.toList())
        assertEquals(mapOf("chat/C-5" to listOf(two)), Unsent(device, rack).pictures)
        second.pictured("chat/C-5", emptyList())
        assertEquals(emptyMap<String, String>(), rack.held)
        assertEquals(emptyMap<String, List<Waiting>>(), Unsent(device, rack).pictures)
        // Another person or company keeps its own.
        first.pictured("chat/C-5", listOf(first.shelve(cat)))
        assertEquals(emptyMap<String, List<Waiting>>(), Unsent(Device(), Rack()).pictures)
    }

    @Test fun `a picture kept for nothing is cleared away at the next start, and what cannot be read is taken for nothing`() {
        val first = Unsent(device, rack)
        val stray = first.shelve(cat); val stays = first.shelve(owl)
        first.pictured("chat/C-5", listOf(stays))
        val second = Unsent(device, rack)
        assertEquals(mapOf("chat/C-5" to listOf(stays)), second.pictures)
        assertEquals(listOf("OWL"), rack.held.values.toList())
        assertEquals(null, second.picture(stray))
        for (odd in listOf("""{"pictures":[1]}""", """{"pictures":{"a":7,"b":[1,{"name":"x"},{"at":"y"},{"name":7,"at":"y"}]}}""", """{"going":[{"key":"a","text":"","pictures":"x"},{"key":"b","text":"","pictures":[{"name":"x"}]}]}""")) {
            val read = Unsent(Device(odd), Rack())
            assertEquals(odd, emptyMap<String, List<Waiting>>(), read.pictures)
            assertEquals(odd, emptyMap<String, String>(), read.drafts)
            assertEquals(odd, emptyMap<String, String>(), read.doubts)
        }
    }

    @Test fun `a picture whose data is gone at a new start still waits, is found gone when read, and stops a message from going without it`() = runBlocking {
        val first = Unsent(device, rack)
        val gone = first.shelve(dog); val stays = first.shelve(owl)
        first.pictured("chat/C-5", listOf(gone, stays)); first.typed("chat/C-5", "Look")
        rack.held.remove(gone.at)
        val second = Unsent(device, rack)
        // It is not dropped in silence: whoever shows it finds that it cannot be read.
        assertEquals(mapOf("chat/C-5" to listOf(gone, stays)), second.pictures)
        assertEquals(listOf(null, owl), listOf(gone, stays).map(second::picture))
        var posts = 0
        val failed = try { second.post("chat/C-5", "Look", doubt) { posts++ }; null } catch (e: PicturesGone) { e }
        assertEquals(listOf(gone), failed?.gone)
        assertEquals("A picture that waited here could not be read. Add it again.", failed?.message)
        assertEquals(0, posts)
        // The words are typed again and the other picture waits again; nothing is in doubt, as nothing went.
        assertEquals(mapOf("chat/C-5" to "Look"), second.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(stays)), second.pictures)
        assertEquals(emptyMap<String, String>(), second.doubts)
        assertEquals(mapOf("chat/C-5" to listOf(stays)), Unsent(device, rack).pictures)

        // So with one that was on its way as the app went: it comes back in doubt, and is found gone like any other.
        val third = Unsent(device, rack)
        val lost = Sending(this, third, "chat/C-5", "Look", post = true)
        rack.held.clear()
        val fourth = Unsent(device, rack)
        lost.leave()
        assertEquals(mapOf("chat/C-5" to listOf(stays)), fourth.pictures)
        assertEquals(mapOf("chat/C-5" to doubt), fourth.doubts)
        assertEquals(null, fourth.picture(stays))
        val again = try { fourth.post("chat/C-5", "Look", doubt) { posts++ }; null } catch (e: PicturesGone) { e }
        assertEquals(listOf(stays), again?.gone)
        assertEquals(0, posts)
        assertEquals(emptyMap<String, List<Waiting>>(), fourth.pictures)
        // The warning that stood with the words comes back with them.
        assertEquals(mapOf("chat/C-5" to "Look"), fourth.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), fourth.doubts)
    }

    @Test fun `nothing is left to send while waiting pictures are read, and a message goes with all of them or not at all`() = runBlocking {
        val first = Unsent(device, rack)
        val one = first.shelve(cat); val two = first.shelve(dog)
        first.pictured("chat/C-5", listOf(one, two)); first.typed("chat/C-5", "Look")
        // After a new start the words are there at once and the pictures take a while to read.
        val unsent = Unsent(device, rack)
        val slow = CompletableDeferred<Unit>()
        val went = ArrayList<List<Picture>>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { unsent.post("chat/C-5", "Look", doubt, read = { slow.await(); unsent.picture(it) }) { went += it } }
        // Meanwhile neither the words nor any of the pictures can be sent a second time, or apart.
        assertEquals(emptyMap<String, String>(), unsent.drafts)
        assertEquals(emptyMap<String, List<Waiting>>(), unsent.pictures)
        unsent.post("chat/C-5", "", doubt) { went += it }
        assertEquals(listOf(emptyList<Picture>()), went)
        went.clear()
        slow.complete(Unit); job.join()
        assertEquals(listOf(listOf(cat, dog)), went)
        assertEquals(emptyMap<String, String>(), rack.held)
        assertEquals(emptyMap<String, List<Waiting>>(), Unsent(device, rack).pictures)

        // The app going while they are read leaves it in doubt with all of them.
        val three = unsent.shelve(owl)
        unsent.pictured("chat/C-5", listOf(three)); unsent.typed("chat/C-5", "More")
        val never = launch(start = CoroutineStart.UNDISPATCHED) { unsent.post("chat/C-5", "More", doubt, read = { CompletableDeferred<Picture?>().await() }) { went += it } }
        val next = Unsent(device, rack)
        never.cancelAndJoin()
        assertEquals(mapOf("chat/C-5" to "More"), next.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(three)), next.pictures)
        assertEquals(mapOf("chat/C-5" to doubt), next.doubts)
    }

    @Test fun `pictures go with a message and are kept no longer once it has arrived, and those of another chat stay`() = runBlocking {
        val unsent = Unsent(device, rack)
        val one = unsent.shelve(cat); val two = unsent.shelve(dog); val other = unsent.shelve(owl)
        unsent.pictured("chat/C-5", listOf(one, two)); unsent.typed("chat/C-5", "Look")
        unsent.pictured("chat/C-6", listOf(other))
        val sending = Sending(this, unsent, "chat/C-5", "Look", post = true)
        assertEquals(mapOf("chat/C-6" to listOf(other)), unsent.pictures)
        // Their data is there for as long as they are on their way.
        assertEquals(listOf(cat, dog), listOf(one, two).map(unsent::picture))
        sending.arrive()
        assertEquals(listOf("OWL"), rack.held.values.toList())
        assertEquals(mapOf("chat/C-6" to listOf(other)), Unsent(device, rack).pictures)
        assertEquals(emptyMap<String, String>(), Unsent(device, rack).doubts)
        // Sending without pictures leaves those that wait where they are.
        unsent.send("chat/C-6", "Words only", doubt) { }
        assertEquals(mapOf("chat/C-6" to listOf(other)), unsent.pictures)
    }

    @Test fun `a message on its way as the app went comes back with its pictures, before any chosen since`() = runBlocking {
        val first = Unsent(device, rack)
        val one = first.shelve(cat); val two = first.shelve(dog)
        first.pictured("chat/C-5", listOf(one))
        // It was pictures alone.
        val lost = Sending(this, first, "chat/C-5", "", post = true)
        first.pictured("chat/C-5", listOf(two))
        val second = Unsent(device, rack)
        assertEquals(mapOf("chat/C-5" to listOf(one, two)), second.pictures)
        assertEquals(listOf(cat, dog), listOf(one, two).map(second::picture))
        assertEquals(emptyMap<String, String>(), second.drafts)
        assertEquals(mapOf("chat/C-5" to doubt), second.doubts)
        lost.leave()
        // The doubt stays through another start, and until neither words nor pictures are left.
        second.typed("chat/C-5", "And words"); second.typed("chat/C-5", "")
        assertEquals(mapOf("chat/C-5" to doubt), Unsent(device, rack).doubts)
        second.pictured("chat/C-5", listOf(two))
        assertEquals(mapOf("chat/C-5" to doubt), second.doubts)
        second.pictured("chat/C-5", emptyList())
        assertEquals(emptyMap<String, String>(), second.doubts)
        assertEquals(emptyMap<String, String>(), rack.held)

        // With words typed, emptying the pictures leaves the doubt, and emptying the words then ends it.
        val third = Unsent(device, rack)
        val three = third.shelve(owl)
        third.pictured("chat/C-5", listOf(three)); third.typed("chat/C-5", "Look")
        val again = Sending(this, third, "chat/C-5", "Look", post = true)
        val fourth = Unsent(device, rack)
        again.leave()
        assertEquals(mapOf("chat/C-5" to "Look"), fourth.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(three)), fourth.pictures)
        fourth.pictured("chat/C-5", emptyList())
        assertEquals(mapOf("chat/C-5" to doubt), fourth.doubts)
        fourth.typed("chat/C-5", "")
        assertEquals(emptyMap<String, String>(), fourth.doubts)
    }

    @Test fun `a message refused or left unanswered has its pictures wait again, before any chosen since`() = runBlocking {
        val unsent = Unsent(device, rack)
        val one = unsent.shelve(cat); val two = unsent.shelve(dog); val three = unsent.shelve(owl)
        unsent.pictured("chat/C-5", listOf(one)); unsent.typed("chat/C-5", "Look")
        val refused = Sending(this, unsent, "chat/C-5", "Look", post = true)
        unsent.typed("chat/C-5", "Something else"); unsent.pictured("chat/C-5", listOf(two))
        refused.fail(ServeRefused("No", 400))
        // The words typed since stay as they are, and no picture is lost.
        assertEquals(mapOf("chat/C-5" to "Something else"), unsent.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(one, two)), unsent.pictures)
        assertEquals(emptyMap<String, String>(), unsent.doubts)

        val silent = Sending(this, unsent, "chat/C-5", "Something else", post = true)
        unsent.pictured("chat/C-5", listOf(three))
        silent.fail(ServeUnavailable("Gone"))
        assertEquals(mapOf("chat/C-5" to "Something else"), unsent.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(one, two, three)), unsent.pictures)
        assertEquals(mapOf("chat/C-5" to doubt), unsent.doubts)
        assertEquals(listOf("CAT", "DOG", "OWL"), rack.held.values.toList())

        // Refused, pictures alone come back with the warning that stood with them, and leave no empty text behind.
        unsent.typed("chat/C-5", "")
        val alone = Sending(this, unsent, "chat/C-5", "", post = true)
        assertEquals(emptyMap<String, String>(), unsent.doubts)
        alone.fail(ServeRefused("Too many", 400))
        assertEquals(emptyMap<String, String>(), unsent.drafts)
        assertEquals(mapOf("chat/C-5" to listOf(one, two, three)), unsent.pictures)
        assertEquals(mapOf("chat/C-5" to doubt), Unsent(device, rack).doubts)
    }

    @Test fun `a picture the device has no room for is there while the app is open, and is found gone after`() {
        val full = Rack(full = true)
        val unsent = Unsent(device, full)
        val one = unsent.shelve(cat)
        unsent.pictured("chat/C-5", listOf(one))
        assertEquals(cat, unsent.picture(one))
        val after = Unsent(device, full)
        assertEquals(mapOf("chat/C-5" to listOf(one)), after.pictures)
        assertEquals(null, after.picture(one))
        // So is one where nothing is kept at all, until it is taken out.
        val bare = Unsent()
        val two = bare.shelve(dog)
        bare.pictured("chat/C-5", listOf(two))
        assertEquals(dog, bare.picture(two))
        bare.pictured("chat/C-5", emptyList())
        assertEquals(null, bare.picture(two))
    }

    @Test fun `a folder keeps each picture as a whole file, and never one that was only partly written`() {
        val folder = kotlin.io.path.createTempDirectory("shelf").toFile()
        try {
            val first = Unsent(device, FolderShelf(folder))
            val one = first.shelve(cat)
            first.pictured("chat/C-5", listOf(one))
            assertEquals(listOf(one.at), folder.list()?.toList())
            assertEquals(cat, Unsent(device, FolderShelf(folder)).picture(one))

            // The device runs out of room part of the way through the next.
            val short = Unsent(device, FolderShelf(folder) { file, data -> file.writeText(data.take(1)); throw java.io.IOException("No room") })
            val two = short.shelve(dog)
            short.pictured("chat/C-5", listOf(one, two))
            assertEquals(listOf(one.at), folder.list()?.toList())
            assertEquals(dog, short.picture(two))
            // After a new start it still waits, and is found gone: no part of it is taken for the picture.
            val after = Unsent(device, FolderShelf(folder))
            assertEquals(mapOf("chat/C-5" to listOf(one, two)), after.pictures)
            assertEquals(listOf(cat, null), listOf(one, two).map(after::picture))

            // A part left behind by the app going as it wrote is cleared away at the next start.
            java.io.File(folder, "left.part").writeText("D")
            Unsent(device, FolderShelf(folder))
            assertEquals(listOf(one.at), folder.list()?.toList())
            after.pictured("chat/C-5", emptyList())
            assertEquals(emptyList<String>(), folder.list()?.toList())
        } finally { folder.deleteRecursively() }
    }
}
