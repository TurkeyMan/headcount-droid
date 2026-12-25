package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.SearchGroup
import io.github.turkeyman.headcount.core.model.SearchHit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FindingTest {
    // What the company was asked: the words, the tags and where to go on from.
    private val asked = mutableListOf<Triple<String?, List<String>, String?>>()
    private val spoken = mutableListOf<String>()
    private fun article(slug: String, title: String, vararg tags: String, text: String = "") = Written("kb:$slug", title, tags.toList(), text)

    @Test fun `a word is found in articles, in what others said and in tickets, as the company finds them`() = runBlocking {
        val told = lookFurther(" walrus ", { query, tags, continuation ->
            asked += Triple(query, tags, continuation)
            if (continuation == null) WrittenBatch(listOf(article("errors", "How errors are written", "words", text = "Say what to do.\n A walrus  never blames the reader.")), complete = false, continuation = "next")
            else WrittenBatch(conversations = listOf(Written("C-4", "Footer")), tickets = listOf(Written("T-9", "Old footer", snippet = "The walrus goes.")))
        }, { query -> spoken += query; listOf(Written("C-4", "Footer", snippet = "said"), Written("C-7", "Between the two of them", snippet = "Is the walrus still in the footer?")) }).toList()

        assertEquals(listOf(Triple<String?, List<String>, String?>("walrus", emptyList(), null), Triple("walrus", emptyList(), "next")), asked)
        assertEquals(listOf("walrus"), spoken)
        // It says it is looking before anything is found, and only the last word is that it is done.
        assertEquals(Further(busy = true), told.first())
        assertEquals(listOf(false), told.map { it.busy }.distinct().takeLast(1))
        assertTrue(told.dropLast(1).all { it.busy })
        assertFalse(told.last().failed)
        // A chat found by its own text and by what was said in it is listed once, as the company's own search gave it.
        assertEquals(listOf(
            SearchGroup("Knowledge", listOf(SearchHit(Address.article("errors"), "How errors are written", "words", "Say what to do. A walrus never blames the reader."))),
            SearchGroup("Chats", listOf(SearchHit(Address.chat("C-4"), "Footer", "C-4"), SearchHit(Address.chat("C-7"), "Between the two of them", "C-7", "Is the walrus still in the footer?"))),
            SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9", "The walrus goes.")))), told.last().groups)
    }

    @Test fun `a word that starts with a hash is a tag, and what was said is not asked for with one`() = runBlocking {
        val told = lookFurther("#looks  #words colour", { query, tags, continuation -> asked += Triple(query, tags, continuation); WrittenBatch(listOf(article("colours", "Colours", "looks", "words"))) },
            { query -> spoken += query; emptyList() }).toList()
        assertEquals(listOf(Triple<String?, List<String>, String?>("colour", listOf("looks", "words"), null)), asked)
        assertEquals(emptyList<String>(), spoken)
        assertEquals(listOf(SearchGroup("Knowledge", listOf(SearchHit(Address.article("colours"), "Colours", "looks, words")))), told.last().groups)
        // Tags alone are asked about with no words at all.
        asked.clear()
        lookFurther("#looks", { query, tags, continuation -> asked += Triple(query, tags, continuation); WrittenBatch() }, { emptyList() }).toList()
        assertEquals(listOf(Triple<String?, List<String>, String?>(null, listOf("looks"), null)), asked)
    }

    @Test fun `too little to look for asks the company nothing`() = runBlocking {
        for (text in listOf("", " ", "w", " w ", "#")) assertEquals(text, listOf(Further()), lookFurther(text, { _, _, _ -> error("asked") }, { error("asked") }).toList())
    }

    @Test fun `a company that stops answering leaves what was found, and says that it is not all`() = runBlocking {
        val told = lookFurther("walrus", { _, _, continuation -> if (continuation == null) WrittenBatch(tickets = listOf(Written("T-9", "Old footer")), complete = false, continuation = "next") else error("gone") },
            { listOf(Written("C-7", "Between the two of them")) }).toList()
        assertEquals(Further(listOf(SearchGroup("Chats", listOf(SearchHit(Address.chat("C-7"), "Between the two of them", "C-7"))), SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9")))), failed = true), told.last())
    }

    @Test fun `a company that says more is to come and not from where is not taken to have finished, nor asked for ever`() = runBlocking {
        val found = listOf(SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9"))))
        // No place to go on from, an empty one, and one that was given before: each ends the looking with what was found, and says it is not all.
        for (next in listOf<(Int) -> String?>({ null }, { " " }, { "same" }, { n -> if (n % 2 == 0) "one" else "other" })) {
            var batches = 0
            val told = lookFurther("walrus", { _, _, _ -> WrittenBatch(tickets = if (batches == 0) listOf(Written("T-9", "Old footer")) else emptyList(), complete = false, continuation = next(batches++)) }, { emptyList() }).toList()
            assertEquals(Further(found, failed = true), told.last())
            assertTrue("$batches batches", batches <= 3)
        }
    }

    @Test fun `what was said that cannot be read leaves what was found and says it is not all, and what is slow is waited for`() = runBlocking {
        val failing = lookFurther("walrus", { _, _, _ -> WrittenBatch(tickets = listOf(Written("T-9", "Old footer"))) }, { error("gone") }).toList()
        assertEquals(Further(listOf(SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9")))), failed = true), failing.last())
        assertFalse(failing.last().busy)
        // The company's own search is done first here: it is still looking until what was said has come too.
        val gate = CompletableDeferred<Unit>()
        val written = CompletableDeferred<Unit>()
        val slow = lookFurther("walrus", { _, _, _ -> WrittenBatch().also { written.complete(Unit) } }, { written.await(); gate.complete(Unit); listOf(Written("C-7", "Between the two of them")) }).toList()
        assertTrue(gate.isCompleted)
        assertEquals(listOf(true, false), slow.takeLast(2).map { it.busy })
        assertEquals(listOf("Between the two of them"), slow.last().groups.single().hits.map { it.title })
    }

    @Test fun `no more is listed than the most, and a reference that leads nowhere is left out`() = runBlocking {
        val told = lookFurther("walrus", { _, _, _ -> WrittenBatch((1..150).map { article("a$it", "Article $it") } + Written("what", "No such thing"), tickets = (1..150).map { Written("T-$it", "Ticket $it") }) }, { emptyList() }).toList().last()
        assertEquals(listOf(150, 50), told.groups.map { it.hits.size })
        assertEquals("Ticket 50", told.groups[1].hits.last().title)
    }

    @Test fun `what is known here comes first, and is not listed twice`() {
        val here = listOf(SearchGroup("People", listOf(SearchHit(Address.chatWith("ada"), "Ada", "Coder"))), SearchGroup("Knowledge", listOf(SearchHit(Address.article("colours"), "Colours", "looks"))))
        val further = listOf(SearchGroup("Knowledge", listOf(SearchHit(Address.article("colours"), "Colours", "looks", "Few."), SearchHit(Address.article("errors"), "How errors are written", "words", "Say what to do."))),
            SearchGroup("Tickets", listOf(SearchHit(Address.ticket("T-9"), "Old footer", "T-9"))))
        assertEquals(listOf(here[0], SearchGroup("Knowledge", listOf(here[1].hits[0], further[0].hits[1])), further[1]), found(here, further))
        assertEquals(here, found(here, listOf(SearchGroup("Knowledge", listOf(further[0].hits[0])))))
        assertEquals(further, found(emptyList(), further))
    }
}
