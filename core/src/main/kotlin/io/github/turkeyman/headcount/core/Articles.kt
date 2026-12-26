// Writing an article of the company's knowledge, changing one and putting it away.
package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.ArticleChange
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
 * sent. [made] is called with the name of a new article. An article that is not archived can be archived from the
 * form that changes it.
 *
 * Nothing is written over unseen. An article that somebody else changed or archived while it was being rewritten
 * here is not saved at once: that is said, with what was written still in the form, and saving again then is meant.
 */
suspend fun articleForm(company: Company, slug: String? = null, made: (String) -> Unit = {}): Field.Form {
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
    form = Field.Form(if (article == null) "New article" else "Change the article",
        listOfNotNull(
            Input.Text("title", "Title", value = article?.summary?.title.orEmpty(), max = TITLE_MOST),
            Input.Text("body", "Text", "Plain text. # makes a heading, - a list, ** strong words. T-12, @someone and kb:an-article become links.", article?.body.orEmpty(), long = true, max = TEXT_MOST),
            Input.Text("tags", "Tags", "With commas between them.", article?.summary?.tags.orEmpty().joinToString(", ")),
            if (article == null) null else Input.Text("note", "What changed", "A line for its history.", max = NOTE_MOST)),
        if (article == null) "Publish" else "Save",
        about = if (article == null) "What others will need to know again: how something works, or what was decided. Short, and about one thing." else "",
        other = article?.takeIf { !it.archived }?.let {
            Field.Action("Archive", danger = true, confirm = "Archive “${it.summary.title}”? It no longer turns up in lists and searches. Links to it still work, and changing it brings it back.") { company.archiveArticle(it.summary.slug) }
        }) { values ->
        if (values["title"].orEmpty().isBlank()) throw IllegalArgumentException("An article needs a title.")
        if (values["body"].orEmpty().isBlank()) throw IllegalArgumentException("An article needs its text.")
        val changed = if (article == null) values else form.changed(values)
        val change = ArticleChange(changed["title"]?.trim(), changed["body"], changed["tags"]?.let(::tagsOf), changed["note"]?.trim()?.ifEmpty { null })
        if (slug == null) made(company.writeArticle(null, change, null))
        else if (changed.isNotEmpty()) {
            look(slug)
            // Without the version it is at, the company could not be told what this change was written over, and would take it over anything.
            val at = from ?: throw IllegalStateException("The company did not say which version of this article it is at, so it cannot be changed from here.")
            // The company looks once more as it saves, so nothing slips in between.
            try { company.writeArticle(slug, change, at) } catch (e: ServeRefused) { if (e.code == VERSION_CHANGED) look(slug); throw e }
        }
        null
    }
    return form
}
