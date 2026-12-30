// What was typed and not sent, and the pictures chosen to go with it, kept on the device so that they are there again
// after the app was closed.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.serve.Notebook
import io.github.turkeyman.headcount.core.serve.ServeRefused
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A picture waiting to be sent: its name, and what its data is kept under. */
data class Waiting(val name: String, val at: String)

/**
 * Where the data of pictures waiting to be sent is kept, each under a name of its own. A picture is too large to keep
 * with the text. Any thread may use it.
 */
interface Shelf {
    fun read(at: String): String?
    fun write(at: String, data: String)
    fun remove(at: String)
    /** What each thing kept is under. */
    fun all(): List<String>
}

/**
 * A shelf that keeps each thing as a file of [folder], which is made when the first is kept. A file is written under
 * another name and given its own only once it is whole, so that one the device had no room for is never taken for
 * the picture. [writing] puts text into a file.
 */
class FolderShelf(private val folder: File, private val writing: (File, String) -> Unit = { file, data -> file.writeText(data) }) : Shelf {
    override fun read(at: String) = File(folder, at).takeIf { it.isFile }?.readText()
    override fun write(at: String, data: String) {
        folder.mkdirs()
        val part = File(folder, "$at.part")
        try { writing(part, data); if (!part.renameTo(File(folder, at))) throw IOException("The picture could not be kept.") } catch (e: Exception) { part.delete(); throw e }
    }
    override fun remove(at: String) { File(folder, at).delete() }
    override fun all() = folder.list()?.toList().orEmpty()
}

/** Pictures that waited to go with a message could not be read, so nothing was sent. [gone] are those; they wait no longer. */
class PicturesGone(val gone: List<Waiting>) : Exception(if (gone.size == 1) "A picture that waited here could not be read. Add it again." else "${gone.size} pictures that waited here could not be read. Add them again.")

/**
 * The unsent text of one person in one company, by what it was typed for: a chat, a session, an answer to a decision;
 * and the pictures waiting to go with it. [notes] is where it is kept, and [shelf] where the pictures' data is; they
 * are read once, when this is made. With neither, all is kept only as long as this is.
 *
 * Something may be on its way when the app goes, or its reply may be lost. Nothing tells then whether it arrived, so
 * it is given back as unsent text with a warning to check first: see [send] and [doubts].
 */
class Unsent(private val notes: Notebook? = null, private val shelf: Shelf? = null) {
    /** One thing on its way. [whole] is true of what is not prose that more can be put after, such as a choice with its note. */
    private class Going(val key: String, val text: String, val says: String, val whole: Boolean, val pictures: List<Waiting> = emptyList())

    private val typed = LinkedHashMap<String, String>()
    private val waiting = LinkedHashMap<String, List<Waiting>>()
    /** The data of pictures the device would not keep, or has nowhere to: there while the app stays open. */
    private val loose = ConcurrentHashMap<String, String>()
    private val going = LinkedHashMap<Int, Going>()
    private val doubted = LinkedHashMap<String, String>()
    private var last = 0
    private var written: String? = null

    /** What is typed and unsent, by what it was typed for. */
    val drafts: Map<String, String> get() = typed.toMap()

    /** The pictures waiting to be sent, by the chat they were chosen for, in the order they will go. */
    val pictures: Map<String, List<Waiting>> get() = waiting.toMap()

    /** The warning that stands with what may have been sent already, until its text is sent or emptied and none of its pictures wait. */
    val doubts: Map<String, String> get() = doubted.toMap()

    init {
        val kept = try { notes?.read()?.let { Json.parseToJsonElement(it) as? JsonObject } } catch (_: Exception) { null }
        fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun texts(of: String) = (kept?.get(of) as? JsonObject).orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content } }
        // A picture whose data is no longer there still waits, so that whoever shows it or sends it finds that out and
        // can say so: see [picture] and [post].
        fun pictures(of: Any?) = (of as? JsonArray).orEmpty().mapNotNull { one -> (one as? JsonObject)?.let { told -> Waiting(told.word("name") ?: return@mapNotNull null, told.word("at") ?: return@mapNotNull null) } }
        typed += texts("drafts").filter { it.second.isNotBlank() }
        for ((key, listed) in (kept?.get("pictures") as? JsonObject).orEmpty()) pictures(listed).let { if (it.isNotEmpty()) waiting[key] = it }
        doubted += texts("doubts").filter { it.first in typed || it.first in waiting }
        // What was on its way when the app went is unsent text again, and in doubt. The last sent is taken first, so
        // that several for one thing stand in the order they were sent.
        val were = (kept?.get("going") as? JsonArray).orEmpty().mapNotNull { one ->
            val told = one as? JsonObject ?: return@mapNotNull null
            val with = pictures(told["pictures"])
            Going(told.word("key") ?: return@mapNotNull null, told.word("text")?.takeIf { it.isNotBlank() || with.isNotEmpty() } ?: return@mapNotNull null, told.word("says").orEmpty(), (told["whole"] as? JsonPrimitive)?.content == "true", with)
        }
        for (one in were.asReversed()) doubt(one)
        // Data that no picture waiting stands for is of no use to anyone; nor is a file that was never written whole.
        val held = waiting.values.flatten().map { it.at }.toSet()
        for (at in try { shelf?.all().orEmpty() } catch (_: Exception) { emptyList() }) if (at !in held) try { shelf?.remove(at) } catch (_: Exception) {}
        write()
    }

    /** [text] is what is now typed for [key]. Emptied, it is no longer kept, and its doubt goes with it unless pictures wait there. */
    fun typed(key: String, text: String) {
        if (text.isEmpty()) { typed.remove(key); if (key !in waiting) doubted.remove(key) } else typed[key] = text
        write()
    }

    /**
     * Keeps the data of [picture] and gives what it waits as. It waits for nothing until [pictured] says for what; left
     * at that, its data is cleared away at the next start. Any thread may call this, and [picture].
     */
    fun shelve(picture: Picture): Waiting {
        val at = UUID.randomUUID().toString()
        // What the device has no room for is still there while the app stays open.
        try { if (shelf == null) loose[at] = picture.data else shelf.write(at, picture.data) } catch (_: Exception) { loose[at] = picture.data }
        return Waiting(picture.name, at)
    }

    /** The picture that [of] stands for, or null where its data is no longer there. */
    fun picture(of: Waiting): Picture? = (loose[of.at] ?: try { shelf?.read(of.at) } catch (_: Exception) { null })?.let { Picture(of.name, it) }

    /** [pictures] are what now waits for [key]. The data of one that waited there and no longer does is not kept. */
    fun pictured(key: String, pictures: List<Waiting>) {
        for (gone in waiting[key].orEmpty() - pictures.toSet()) drop(gone)
        if (pictures.isEmpty()) { waiting.remove(key); if (key !in typed) doubted.remove(key) } else waiting[key] = pictures
        write()
    }

    private fun drop(one: Waiting) { loose.remove(one.at); try { shelf?.remove(one.at) } catch (_: Exception) {} }

    /**
     * Sends [text], typed for [key], by [act], and gives what that gives or throws what it throws. While it is on its
     * way it is no longer unsent text. Each sending is kept apart, so one that ends does not settle another for the
     * same thing.
     *
     * Where it is known not to have arrived, see [refused], [text] is typed again, unless something else was typed for
     * the same thing meanwhile, which then stays. A warning that stood with it comes back with it: the refusal tells
     * of this sending only, and what was sent before it may still have arrived. Where nothing tells whether it arrived, as when the reply is lost or
     * the app goes first, it comes back with the warning [says]: before whatever was typed since, or, where it is
     * [whole], only if nothing was, since two answers cannot be made into one.
     */
    suspend fun <T> send(key: String, text: String, says: String, whole: Boolean = false, act: suspend () -> T): T = sent(key, text, says, whole, emptyList(), { null }) { act() }

    /**
     * Sends [text] with every picture that waits for [key], as [send] does; [act] is given the pictures. They are on
     * their way with the text before their data is read by [read], which may take a while: nothing of them is left
     * meanwhile to be sent a second time, or without the rest.
     *
     * Where the data of one is gone nothing is sent and [PicturesGone] is thrown. The text is then typed again as if it
     * had been refused, and the other pictures wait again. So they do, before any chosen since, when the message was
     * refused or nothing tells whether it arrived: more may then wait than one message takes.
     */
    suspend fun <T> post(key: String, text: String, says: String, read: suspend (Waiting) -> Picture? = { picture(it) }, act: suspend (List<Picture>) -> T): T =
        sent(key, text, says, false, waiting[key].orEmpty(), read, act)

    private suspend fun <T> sent(key: String, text: String, says: String, whole: Boolean, with: List<Waiting>, read: suspend (Waiting) -> Picture?, act: suspend (List<Picture>) -> T): T {
        val mine = ++last
        typed.remove(key)
        val before = doubted.remove(key)
        if (with.isNotEmpty()) waiting.remove(key)
        going[mine] = Going(key, text, says, whole, with)
        write()
        try {
            val data = with.map { it to read(it) }
            data.filter { it.second == null }.map { it.first }.let { if (it.isNotEmpty()) throw PicturesGone(it) }
            val got = act(data.mapNotNull { it.second })
            going.remove(mine)?.pictures?.forEach(::drop)
            write()
            return got
        } catch (e: Throwable) {
            val one = going.remove(mine)
            if (one != null) {
                // Pictures that could not be read were not sent, which is known as surely as a refusal is.
                val gone = (e as? PicturesGone)?.gone.orEmpty()
                gone.forEach(::drop)
                val left = if (gone.isEmpty()) one else Going(one.key, one.text, one.says, one.whole, one.pictures - gone.toSet())
                if (!refused(e) && e !is PicturesGone) doubt(left) else {
                    val again = typed[key].isNullOrEmpty()
                    if (again && text.isNotEmpty()) typed[key] = text
                    back(left)
                    if (before != null && (again || left.pictures.isNotEmpty()) && (key in typed || key in waiting)) doubted[key] = before
                }
            }
            write()
            throw e
        }
    }

    /** [one] may or may not have arrived: its text is unsent again and its pictures wait again, with its warning. */
    private fun doubt(one: Going) {
        val since = typed[one.key].orEmpty()
        val now = if (one.whole && since.isNotBlank()) since else listOf(one.text, since).filter { it.isNotBlank() }.joinToString("\n\n")
        if (now.isEmpty()) typed.remove(one.key) else typed[one.key] = now
        back(one)
        doubted[one.key] = one.says
    }

    /** The pictures of [one] wait again, before any chosen since. */
    private fun back(one: Going) { if (one.pictures.isNotEmpty()) waiting[one.key] = one.pictures + waiting[one.key].orEmpty() }

    private fun write() {
        fun listed(pictures: List<Waiting>) = buildJsonArray { for (one in pictures) add(buildJsonObject { put("name", one.name); put("at", one.at) }) }
        val now = buildJsonObject {
            put("drafts", buildJsonObject { for ((key, text) in typed) put(key, text) })
            put("pictures", buildJsonObject { for ((key, pictures) in waiting) put(key, listed(pictures)) })
            put("going", buildJsonArray { for (one in going.values) add(buildJsonObject { put("key", one.key); put("text", one.text); put("says", one.says); put("whole", one.whole); put("pictures", listed(one.pictures)) }) })
            put("doubts", buildJsonObject { for ((key, says) in doubted) put(key, says) })
        }.toString()
        // Text that cannot be kept is still there while the app stays open.
        if (now != written) { written = now; try { notes?.write(now) } catch (_: Exception) {} }
    }

    companion object {
        /**
         * Whether [failure] says that what was sent did not arrive: the company said no. Anything else leaves it open,
         * as a reply that never came does, or a server that failed while it was at it.
         */
        fun refused(failure: Throwable): Boolean = failure is ServeRefused && failure.status < 500
    }
}
