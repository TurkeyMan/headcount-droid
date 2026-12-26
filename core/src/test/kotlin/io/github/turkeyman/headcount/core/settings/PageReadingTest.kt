package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A page of settings as it is kept while open, against a company played here: what it holds, and how it answers a reading. */
class PageReadingTest {
    // What the company holds, and how it answers the next reading: at once, when let go, or not at all.
    private var holds = "Coder"
    private var answer: suspend () -> Unit = {}
    private val page = SettingsPage("role:coder", "Company", "Coder", "A role.") { answer(); listOf(Section(fields = listOf(Field.Info("Title", holds)))) }
    private fun title(of: PageReading) = (of.state.value.sections?.single()?.fields?.single() as? Field.Info)?.value

    @Test fun `a page is read, and a reading that fails leaves what was read with why, and locks nothing`() = runBlocking {
        val open = PageReading(page)
        assertEquals(PageReading.State(), open.state.value)
        open.read()
        assertEquals(listOf("Coder", 1, false, null, null), open.state.value.let { listOf(title(open), it.reads, it.locked, it.doubt, it.failed) })
        answer = { throw ServeUnavailable("Could not reach Serve.") }
        holds = "Changed"
        open.read()
        assertEquals(listOf("Coder", 2, false, null, "Could not reach Serve.", false), open.state.value.let { listOf(title(open), it.reads, it.locked, it.doubt, it.failed, it.gone) })
        // Not there, with nothing in doubt, is a reading that failed and no more.
        answer = { throw ServeRefused("That role is no longer listed.", 404) }
        open.read()
        assertEquals(listOf(false, false), open.state.value.let { listOf(it.gone, it.locked) })
        answer = {}
        open.read()
        assertEquals(listOf("Changed", null), listOf(title(open), open.state.value.failed))
    }

    @Test fun `after a lost answer the page stays locked while it is read again, and opens with what the company then holds`() = runBlocking {
        val open = PageReading(page)
        open.read()
        // The change was made and its answer lost. The reading that follows is held back by the company.
        holds = "Night coder"
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await() }
        open.unknown()
        assertEquals(listOf(true, PageReading.READING, "Coder"), open.state.value.let { listOf(it.locked, it.doubt, title(open)) })
        val reading = async(Dispatchers.Default) { open.read() }
        while (!open.state.value.reading) delay(5)
        // While it is being read the old page is still what shows, and it is still locked.
        assertEquals(listOf(true, PageReading.READING, "Coder", true), open.state.value.let { listOf(it.locked, it.doubt, title(open), it.reading) })
        gate.complete(Unit)
        reading.await()
        assertEquals(listOf(false, PageReading.READ, "Night coder", false), open.state.value.let { listOf(it.locked, it.doubt, title(open), it.reading) })
        // What was said of the lost answer goes with the next reading.
        answer = {}
        open.read()
        assertNull(open.state.value.doubt)
    }

    @Test fun `after a lost answer a reading that fails keeps the page locked until one succeeds`() = runBlocking {
        val open = PageReading(page)
        open.read()
        holds = "Night coder"
        answer = { throw ServeUnavailable("Could not reach Serve.") }
        open.unknown()
        open.read()
        assertEquals(listOf(true, PageReading.UNREAD, "Coder", "Could not reach Serve.", false), open.state.value.let { listOf(it.locked, it.doubt, title(open), it.failed, it.gone) })
        // A server that fails is not a page that is gone.
        answer = { throw ServeRefused("Internal error", 500) }
        open.read()
        assertEquals(listOf(true, PageReading.UNREAD, false), open.state.value.let { listOf(it.locked, it.doubt, it.gone) })
        // Trying again reads it, and only then can anything be changed.
        answer = {}
        open.read()
        assertEquals(listOf(false, PageReading.READ, "Night coder", null), open.state.value.let { listOf(it.locked, it.doubt, title(open), it.failed) })
    }

    @Test fun `after a lost answer a reading that finds the thing no longer there says the page is gone`() = runBlocking {
        val open = PageReading(page)
        open.read()
        answer = { throw ServeRefused("That role is no longer listed.", 404) }
        open.unknown()
        open.read()
        assertEquals(listOf(true, true, "That role is no longer listed."), open.state.value.let { listOf(it.locked, it.gone, it.failed) })
    }

    @Test fun `a reading that began before the answer was lost settles nothing`() = runBlocking {
        val open = PageReading(page)
        open.read()
        // A reading is under way, and has what the company held before the change.
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await() }
        val early = async(Dispatchers.Default) { open.read() }
        while (!open.state.value.reading) delay(5)
        open.unknown()
        gate.complete(Unit)
        early.await()
        assertEquals(listOf(true, PageReading.READING), open.state.value.let { listOf(it.locked, it.doubt) })
        // So does one that failed, even as not there.
        val second = CompletableDeferred<Unit>()
        answer = { second.await(); throw ServeRefused("That role is no longer listed.", 404) }
        val failing = async(Dispatchers.Default) { open.read() }
        while (!open.state.value.reading) delay(5)
        open.unknown()
        second.complete(Unit)
        failing.await()
        assertEquals(listOf(true, false, PageReading.READING), open.state.value.let { listOf(it.locked, it.gone, it.doubt) })
        // A reading that is given up leaves it locked as well.
        answer = { CompletableDeferred<Unit>().await() }
        val given = launch(Dispatchers.Default) { open.read() }
        while (!open.state.value.reading) delay(5)
        given.cancelAndJoin()
        assertEquals(listOf(true, false), open.state.value.let { listOf(it.locked, it.reading) })
        // The one that begins after reads what holds, and opens the page.
        answer = {}
        holds = "Night coder"
        open.read()
        assertEquals(listOf(false, PageReading.READ, "Night coder"), open.state.value.let { listOf(it.locked, it.doubt, title(open)) })
    }
}
