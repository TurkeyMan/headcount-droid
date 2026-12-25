// Looking through everything a company has written: every article, chat and ticket, and what was said in the chats
// the reader may read. Search first shows what the app already lists; this looks on once the person stops typing.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.SearchGroup
import io.github.turkeyman.headcount.core.model.SearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** How long the person must have stopped typing before the company is asked, and the fewest letters worth asking about. */
const val FIND_WAIT_MS = 250L
const val FIND_LEAST = 2
/** No more than this is shown of what was found. */
const val FIND_MOST = 200

/** Something found: what it is known by as a reference ("kb:slug", "C-5", "T-12"), its title, its tags and a line of its text. */
data class Written(val ref: String, val title: String, val tags: List<String> = emptyList(), val snippet: String = "")

/** One answer of a company looking through what it has written. It is asked again with [continuation] until it is [complete]. */
data class WrittenBatch(val articles: List<Written> = emptyList(), val conversations: List<Written> = emptyList(), val tickets: List<Written> = emptyList(),
    val complete: Boolean = true, val continuation: String? = null)

/**
 * What looking further has found so far, in the groups search lists things in. [busy] while more may come. [failed]
 * where the company stopped answering before it had looked through everything, so that less than all is listed.
 */
data class Further(val groups: List<SearchGroup> = emptyList(), val busy: Boolean = false, val failed: Boolean = false)

/** The words to look for in [text], and the tags: a word that starts with # is a tag. */
internal fun asked(text: String): Pair<String, List<String>> {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.filter { !it.startsWith("#") }.joinToString(" ") to words.filter { it.length > 1 && it.startsWith("#") }.map { it.drop(1) }
}

private fun hit(row: Written): SearchHit? = Address.ofRef(row.ref)?.let { SearchHit(it.whole, row.title, if (row.ref.startsWith("kb:")) row.tags.joinToString(", ") else row.ref, row.snippet.replace(Regex("\\s+"), " ").trim()) }

/**
 * Looks through everything written for [text]. [written] gives one batch of what the company found for the words and
 * tags, from where the last left off; [said] gives the chats in which the words were said, and is asked only where
 * there are words and no tags.
 *
 * What is found is told as it comes. Whatever keeps it from looking through everything leaves what was found and is
 * told as [Further.failed]: a batch that fails, a batch that says more is to come and does not say from where, or says
 * a place it has given before, and what was said that cannot be read.
 */
fun lookFurther(text: String, written: suspend (query: String?, tags: List<String>, continuation: String?) -> WrittenBatch, said: suspend (query: String) -> List<Written>): Flow<Further> {
    val (query, tags) = asked(text)
    if (text.trim().length < FIND_LEAST || query.isEmpty() && tags.isEmpty()) return flowOf(Further())
    return channelFlow {
        var articles = emptyList<Written>()
        var conversations = emptyList<Written>()
        var tickets = emptyList<Written>()
        var spoken = emptyList<Written>()
        var saying = query.isNotEmpty() && tags.isEmpty()
        var running = true
        var failed = false
        suspend fun tell() {
            val had = conversations.map { it.ref }.toSet()
            val groups = listOf("Knowledge" to articles, "Chats" to conversations + spoken.filter { it.ref !in had }, "Tickets" to tickets)
            // The limit is on all that is shown, in the order it is listed.
            var room = FIND_MOST
            send(Further(groups.map { (title, rows) -> SearchGroup(title, rows.mapNotNull(::hit).distinctBy { it.address }.take(room).also { room -= it.size }) }.filter { it.hits.isNotEmpty() },
                running || saying, failed))
        }
        tell()
        if (saying) launch {
            try { spoken = said(query) } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
            saying = false
            tell()
        }
        var continuation: String? = null
        val asked = mutableSetOf<String>()
        try {
            do {
                val batch = written(query.ifEmpty { null }, tags, continuation)
                articles = (articles + batch.articles).take(FIND_MOST)
                conversations = (conversations + batch.conversations).take(FIND_MOST)
                tickets = (tickets + batch.tickets).take(FIND_MOST)
                continuation = batch.continuation
                // More is to come only from a place not asked from before; anything else would end early in silence or never end.
                val onward = !batch.complete && !continuation.isNullOrBlank() && asked.add(continuation)
                if (!batch.complete && !onward) failed = true
                running = onward
                tell()
            } while (running)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            running = false
            failed = true
            tell()
        }
    }
}

/**
 * What search shows: what is known [here], then what looking [further] found that is not among it, each under the
 * group it belongs to. Something known here is never listed twice.
 */
fun found(here: List<SearchGroup>, further: List<SearchGroup>): List<SearchGroup> {
    val known = here.flatMap { it.hits }.map { it.address }.toSet()
    val more = further.map { group -> group.copy(hits = group.hits.filter { it.address !in known }) }.filter { it.hits.isNotEmpty() }
    return here.map { group -> more.firstOrNull { it.title == group.title }?.let { group.copy(hits = group.hits + it.hits) } ?: group } + more.filter { one -> here.none { it.title == one.title } }
}
