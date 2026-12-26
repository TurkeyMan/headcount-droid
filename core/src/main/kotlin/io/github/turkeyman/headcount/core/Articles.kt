// Writing an article of the company's knowledge, changing one and putting it away.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.ArticleChange
import io.github.turkeyman.headcount.core.model.ArticleVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input

/** The most letters the company takes for the title, the text and the line on what changed. */
private const val TITLE_MOST = 160
private const val TEXT_MOST = 8000
private const val NOTE_MOST = 200

/** What the company answers with where an article is no longer at the version it was read at. */
private const val VERSION_CHANGED = "VERSION_CHANGED"

/**
 * The form that writes an article or, with [slug], changes that one, which it first reads. Only what was changed is
 * sent. [made] is called with the name of a new article, and of one that an earlier version was brought back to. An article that is not archived can be archived from the
 * form that changes it.
 *
 * [earlier] is a version of it to bring back: the form begins with how it read then, and saving writes that as the
 * newest version, touched or not.
 *
 * Nothing is written over unseen. An article that somebody else changed or archived while it was being rewritten
 * here is not saved at once: that is said, with what was written still in the form, and saving again then is meant.
 */
suspend fun articleForm(company: Company, slug: String? = null, earlier: Article? = null, made: (String) -> Unit = {}): Field.Form {
    val article = slug?.let { company.article(it) ?: throw IllegalStateException("This article can no longer be read.") }
    // The version it was last read at here, and whether it was archived then.
    var from = article?.version
    var away = article?.archived == true
    /** Reads the article again, and throws with what happened to it where it is no longer as it was last read here. */
    suspend fun look(slug: String) {
        val now = company.article(slug) ?: throw IllegalStateException("This article can no longer be read.")
        val archived = now.archived && !away
        if (now.version == from && !archived) return
        from = now.version; away = now.archived
        throw IllegalStateException(if (archived) "This article was archived while you were writing. Save again to bring it back with your text."
            else "@${now.by} changed this article while you were writing. Save again to put yours in its place; theirs stays among its earlier versions.")
    }
    lateinit var form: Field.Form
    val back = earlier?.takeIf { article != null }
    form = Field.Form(if (back != null) "Bring back version ${back.version}" else if (article == null) "New article" else "Change the article",
        listOfNotNull(
            Input.Text("title", "Title", value = (back ?: article)?.summary?.title.orEmpty(), max = TITLE_MOST),
            Input.Text("body", "Text", "Plain text. # makes a heading, - a list, ** strong words. T-12, @someone and kb:an-article become links.", (back ?: article)?.body.orEmpty(), long = true, max = TEXT_MOST),
            Input.Text("tags", "Tags", "With commas between them.", article?.summary?.tags.orEmpty().joinToString(", ")),
            if (article == null) null else Input.Text("note", "What changed", "A line for its history.", if (back != null) "Back to version ${back.version}" else "", max = NOTE_MOST)),
        if (article == null) "Publish" else "Save",
        about = if (article == null) "What others will need to know again: how something works, or what was decided. Short, and about one thing." else "",
        other = article?.takeIf { !it.archived && back == null }?.let {
            Field.Action("Archive", danger = true, confirm = "Archive “${it.summary.title}”? It no longer turns up in lists and searches. Links to it still work, and changing it brings it back.") { company.archiveArticle(it.summary.slug) }
        }) { values ->
        if (values["title"].orEmpty().isBlank()) throw IllegalArgumentException("An article needs a title.")
        if (values["body"].orEmpty().isBlank()) throw IllegalArgumentException("An article needs its text.")
        // What is brought back is written whole, as it stands in the form: it is what the form began with, so untouched it would pass for unchanged.
        val changed = if (article == null) values else if (back != null) form.changed(values) + listOf("title", "body", "note").associateWith { values[it] ?: form.all.first { input -> input.key == it }.start } else form.changed(values)
        val change = ArticleChange(changed["title"]?.trim(), changed["body"], changed["tags"]?.let(::tagsOf), changed["note"]?.trim()?.ifEmpty { null })
        if (slug == null) made(company.writeArticle(null, change, null))
        else if (changed.isNotEmpty()) {
            look(slug)
            // Without the version it is at, the company could not be told what this change was written over, and would take it over anything.
            val at = from ?: throw IllegalStateException("The company did not say which version of this article it is at, so it cannot be changed from here.")
            // The company looks once more as it saves, so nothing slips in between.
            try { company.writeArticle(slug, change, at) } catch (e: ServeRefused) { if (e.code == VERSION_CHANGED) look(slug); throw e }
            if (back != null) made(slug)
        }
        null
    }
    return form
}

/** How a version is named in the list of them, and what is said under that. The newest is the article as it is now. */
fun ArticleVersion.named(newest: Boolean): Pair<String, String> =
    ("Version $version" + if (newest) " · as it is now" else "") to listOf(if (by.isEmpty()) "" else "@$by", at, note).filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * An article as it is read in its view: as it is now, or as it read at an earlier version that was chosen, which
 * stays until the reader goes back to the latest.
 */
class ArticleReading(private val company: Company, val slug: String) {
    /**
     * [read] is whether a reading of it has come back. [now] is the article as it is, null where the company has
     * none of that name; where a reading failed, [failed] says why and [now] stays as it was read last. [wanted] is
     * the earlier version asked for and [old] how it read, once that is read. [says] is why one could not be read.
     */
    data class State(val read: Boolean = false, val now: Article? = null, val failed: String? = null, val wanted: Int? = null, val old: Article? = null, val says: String? = null) {
        /** What is to be read: the earlier version where one is wanted, else the article as it is. */
        val shown: Article? get() = if (wanted != null) old else now
        /** Whether there is an earlier version to read. */
        val earlier: Boolean get() = (now?.version ?: 0) > 1
    }

    private val kept = MutableStateFlow(State())
    val state: StateFlow<State> get() = kept

    /** Reads the article as it is now. */
    suspend fun read() {
        val (got, failed) = try { company.article(slug) to null } catch (e: CancellationException) { throw e } catch (e: Exception) { kept.value.now to (e.message ?: "The company does not answer.") }
        kept.update { it.copy(read = true, now = got, failed = failed) }
    }

    /** Shows the article as it read at [version], or as it is now where that is null. The one asked for last is the one shown. */
    suspend fun look(version: Int?) {
        kept.update { it.copy(wanted = version, old = null, says = null) }
        if (version == null) return
        val (got, why) = try { company.article(slug, version).let { it to if (it == null) "the company has no such version." else null } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { null to (e.message ?: "no answer.") }
        kept.update { if (it.wanted != version) it else if (got != null) it.copy(old = got) else it.copy(wanted = null, says = "Version $version could not be read: $why") }
    }

    /** Its versions, newest first, each as [named]. */
    suspend fun versions(): List<Pair<Int?, Pair<String, String>>> = company.articleVersions(slug).mapIndexed { at, one -> (if (at == 0) null else one.version) to one.named(at == 0) }
}
