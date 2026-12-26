package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.serve.Notebook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnsavedTest {
    private fun form(prompt: String = "Be brief.", model: String = "opus", models: List<String> = listOf("opus", "sonnet"), paused: Boolean = false, extra: Boolean = true) = Field.Form("Role", listOfNotNull(
        Input.Text("prompt", "Prompt", value = prompt, long = true),
        Input.Choice("model", "Model", models.map { it to it }, model),
        Input.Toggle("paused", "Paused", value = paused),
        Input.Text("password", "Password", secret = true)),
        folds = listOfNotNull(if (extra) Fold("More", listOf(Input.Many("tools", "Tools", listOf("read" to "Read", "write" to "Write"), value = "read"))) else null)) { null }
    private fun starts(form: Field.Form) = form.all.associate { it.key to it.start }
    /** What saving would send as changed: what differs from what the form as last read shows. */
    private fun toSave(draft: FormDraft) = draft.form.changed(draft.values)
    /** A filling in which the prompt, the model and the pause were changed, as it is kept. */
    private val kept = FormDraft(form()).apply { set("prompt", "Be brief and kind."); set("model", "sonnet"); set("paused", "true") }.kept()

    @Test fun `only what was changed is kept, with what it was, and never what is typed in secret`() {
        val draft = FormDraft(form())
        assertEquals("", draft.kept())
        assertEquals(starts(form()), draft.values)
        draft.set("password", "hunter2 hunter2")
        assertEquals("", draft.kept())
        assertEquals("hunter2 hunter2", draft.values["password"])
        draft.set("prompt", "Be brief and kind."); draft.set("tools", "read,write"); draft.set("nothing of the form", "x")
        assertEquals("""{"was":{"prompt":"Be brief.","tools":"read"},"now":{"prompt":"Be brief and kind.","tools":"read,write"}}""", draft.kept())
        // What is changed here and now needs no saying.
        assertNull(draft.says)
        // Changed back, nothing is kept any more.
        draft.set("prompt", "Be brief."); draft.set("tools", "read")
        assertEquals("", draft.kept())
        // Given up, the form holds what it shows.
        draft.set("prompt", "Something else")
        draft.reset()
        assertEquals(starts(form()), draft.values)
        assertEquals("", draft.kept())
    }

    @Test fun `what was kept is put back into the form as it is now, and says whether the same was changed meanwhile`() {
        assertEquals("""{"was":{"prompt":"Be brief.","model":"opus","paused":"false"},"now":{"prompt":"Be brief and kind.","model":"sonnet","paused":"true"}}""", kept)
        // Nothing else changed: the form holds what was typed, and the rest as it stands.
        val back = FormDraft(form(), kept)
        assertEquals(mapOf("prompt" to "Be brief and kind.", "model" to "sonnet", "paused" to "true", "password" to "", "tools" to "read"), back.values)
        assertEquals("Your changes are still here, not saved yet.", back.says)
        // Something that was not touched here changed meanwhile: it shows as it now stands, and nothing is said of it.
        val beside = FormDraft(form(extra = false), kept)
        assertEquals(setOf("prompt", "model", "paused", "password"), beside.values.keys)
        assertEquals(Unsaved.STILL_HERE, beside.says)
        // Somebody changed the same meanwhile: what was typed here still stands in the form, and saving is said to put it in place.
        val meanwhile = FormDraft(form(prompt = "Be thorough."), kept)
        assertEquals("Be brief and kind.", meanwhile.values["prompt"])
        assertEquals("Your changes are still here. Somebody changed the same meanwhile; saving puts yours in its place.", meanwhile.says)
        // The same was saved from elsewhere: nothing waits any more.
        val done = FormDraft(form(prompt = "Be brief and kind.", model = "sonnet", paused = true), kept)
        assertNull(done.says)
        assertEquals("", done.kept())
        // Part of it was: the rest still waits.
        val part = FormDraft(form(prompt = "Be brief and kind."), kept)
        assertEquals(Unsaved.STILL_HERE, part.says)
        assertEquals(mapOf("model" to "sonnet", "paused" to "true"), toSave(part))
    }

    @Test fun `what the form no longer takes is left out, and what cannot be read is taken for nothing`() {
        val first = FormDraft(form()).apply { set("model", "sonnet"); set("tools", "read,write"); set("paused", "true") }.kept()
        // A choice that is no longer offered is not put back; the rest is.
        val fewer = FormDraft(form(models = listOf("opus", "haiku")), first)
        assertEquals("opus", fewer.values["model"])
        assertEquals("read,write", fewer.values["tools"])
        assertNull(FormDraft(form(models = listOf("opus"), extra = false, paused = true), first).says)
        for (odd in listOf(null, "", "not json", "[1]", """{"now":[1]}""", """{"now":{"prompt":7,"paused":"perhaps","tools":"read,delete","gone":"x"}}""", """{"now":{"password":"hunter2 hunter2"}}""")) {
            val draft = FormDraft(form(), odd)
            assertNull(odd, draft.says)
            assertEquals(odd, starts(form()), draft.values)
            assertEquals(odd, "", draft.kept())
        }
        // Kept without what it was, it is put back and taken as changed meanwhile, which is the careful reading.
        assertEquals(Unsaved.CHANGED_MEANWHILE, FormDraft(form(), """{"now":{"prompt":"New"}}""").says)
    }

    @Test fun `a change that somebody else changed under is still said to be one when the page is opened again without saving`() {
        val first = FormDraft(form(prompt = "Be thorough."), kept)
        assertEquals(Unsaved.CHANGED_MEANWHILE, first.says)
        // Nothing is touched: what is kept still holds what the prompt was when it was changed here, not what it is now.
        assertEquals(kept, first.kept())
        val second = FormDraft(form(prompt = "Be thorough."), first.kept())
        assertEquals(Unsaved.CHANGED_MEANWHILE, second.says)
        assertEquals(kept, second.kept())
        // Another change elsewhere in the form does not make it look settled either.
        second.set("tools", "read,write")
        assertEquals(Unsaved.CHANGED_MEANWHILE, FormDraft(form(prompt = "Be thorough."), second.kept()).says)
        // Taking what is there now ends it for that input; the rest still waits.
        second.set("prompt", "Be thorough.")
        assertEquals(Unsaved.STILL_HERE, second.says)
        assertEquals(mapOf("model" to "sonnet", "paused" to "true", "tools" to "read,write"), toSave(second))
    }

    @Test fun `a page read again brings what was not touched up to date and leaves what was changed alone`() {
        val draft = FormDraft(form())
        draft.set("prompt", "Mine.")
        // Somebody changed the model meanwhile. It was not touched here, so it shows theirs and is not sent back as a change.
        draft.reload(form(model = "sonnet"))
        assertEquals("sonnet", draft.values["model"])
        assertEquals("Mine.", draft.values["prompt"])
        assertEquals(mapOf("prompt" to "Mine."), toSave(draft))
        assertEquals("""{"was":{"prompt":"Be brief."},"now":{"prompt":"Mine."}}""", draft.kept())
        assertNull(draft.says)
        // Then they change the prompt too: what was typed here stays, it is said, and what is kept still knows what it was.
        draft.reload(form(prompt = "Theirs.", model = "sonnet"))
        assertEquals("Mine.", draft.values["prompt"])
        assertEquals(Unsaved.CHANGED_MEANWHILE, draft.says)
        assertEquals("""{"was":{"prompt":"Be brief."},"now":{"prompt":"Mine."}}""", draft.kept())
        // Once the form shows what was typed here, nothing waits.
        draft.reload(form(prompt = "Mine.", model = "sonnet"))
        assertNull(draft.says)
        assertEquals("", draft.kept())
        assertEquals(emptyMap<String, String>(), toSave(draft))

        // A choice made here that is no longer offered gives way to what is; what is typed in secret stays in the form.
        val other = FormDraft(form())
        other.set("model", "sonnet"); other.set("password", "hunter2 hunter2")
        other.reload(form(models = listOf("opus", "haiku")))
        assertEquals("opus", other.values["model"])
        assertEquals("hunter2 hunter2", other.values["password"])
        assertEquals("", other.kept())
    }

    @Test fun `what is typed while a save is under way is not lost when it ends`() {
        val draft = FormDraft(form())
        draft.set("prompt", "Mine. ")
        // Saving begins with what the form holds, and takes a while. Meanwhile something else is changed.
        assertEquals("Mine. ", draft.sending()["prompt"])
        draft.set("paused", "true")
        // Something waits still, so the form is not done with.
        assertEquals(false, draft.saved())
        // What was sent stands as it was sent until the page is read again, and only the later change still waits.
        assertEquals("Mine. ", draft.values["prompt"])
        assertEquals("true", draft.values["paused"])
        assertEquals("""{"was":{"paused":"false"},"now":{"paused":"true"}}""", draft.kept())
        // The page is read again: the company kept the prompt without its last space, and the later change is still there to save.
        draft.reload(form(prompt = "Mine."))
        assertEquals("Mine.", draft.values["prompt"])
        assertEquals(mapOf("paused" to "true"), toSave(draft))
        assertNull(draft.says)
        // Saved with nothing typed meanwhile, the form is done with.
        draft.sending()
        assertEquals(true, draft.saved())
        assertEquals("", draft.kept())

        // The same input is typed further while it is being saved: it stays a change, from what was sent.
        val same = FormDraft(form())
        same.set("prompt", "Mine.")
        same.sending()
        same.set("prompt", "Mine, and more.")
        assertEquals(false, same.saved())
        assertEquals("Mine, and more.", same.values["prompt"])
        assertEquals("""{"was":{"prompt":"Mine."},"now":{"prompt":"Mine, and more."}}""", same.kept())
        same.reload(form(prompt = "Mine."))
        assertEquals(mapOf("prompt" to "Mine, and more."), toSave(same))
        assertNull(same.says)
    }

    @Test fun `what is typed back to what it was while the change is being saved still stands afterwards`() {
        // The prompt reads A, is changed to B and sent, and is typed back to A before the answer comes.
        fun begun() = FormDraft(form(prompt = "A")).apply { set("prompt", "B"); assertEquals("B", sending()["prompt"]); set("prompt", "A") }
        // Saved: the company now holds B, and A is the change that waits, as the page read again shows.
        val saved = begun()
        assertEquals(false, saved.saved())
        assertEquals("A", saved.values["prompt"])
        saved.reload(form(prompt = "B"))
        assertEquals("A", saved.values["prompt"])
        assertEquals(mapOf("prompt" to "A"), toSave(saved))
        assertEquals("""{"was":{"prompt":"B"},"now":{"prompt":"A"}}""", saved.kept())
        assertNull(saved.says)
        // The page is read again by itself before the answer comes, and still gives A. A stays the change that waits
        // once B is saved, and the page read after that shows B under it.
        val reread = begun()
        reread.reload(form(prompt = "A"))
        assertEquals("A", reread.values["prompt"])
        assertEquals(false, reread.saved())
        reread.reload(form(prompt = "B"))
        assertEquals("A", reread.values["prompt"])
        assertEquals(mapOf("prompt" to "A"), toSave(reread))
        assertEquals("""{"was":{"prompt":"B"},"now":{"prompt":"A"}}""", reread.kept())
        // Read again before a refusal, nothing waits: the company holds A, which is what was typed.
        val rereadRefused = begun()
        rereadRefused.reload(form(prompt = "A"))
        rereadRefused.notSaved(refused = true)
        assertEquals("", rereadRefused.kept())
        // Read again where the save has already landed, before its answer: A waits over B all the same.
        val early = begun()
        early.reload(form(prompt = "B"))
        assertEquals(false, early.saved())
        assertEquals(mapOf("prompt" to "A"), toSave(early))
        // Refused: the company still holds A, which is what the form reads, so nothing waits.
        val refused = begun()
        refused.notSaved(refused = true)
        assertEquals("A", refused.values["prompt"])
        assertEquals("", refused.kept())
        // No answer: it is not known which holds. A stays typed, and the page read again tells: with B saved it is a change, with A still there it is none.
        for (landed in listOf(true, false)) {
            val unknown = begun()
            unknown.notSaved(refused = false)
            assertEquals("A", unknown.values["prompt"])
            unknown.reload(form(prompt = if (landed) "B" else "A"))
            assertEquals("A", unknown.values["prompt"])
            assertEquals(if (landed) mapOf("prompt" to "A") else emptyMap(), toSave(unknown))
            assertEquals(landed, unknown.kept().isNotEmpty())
        }
        // A save that is refused with nothing typed meanwhile leaves everything waiting as it was.
        val plain = FormDraft(form(prompt = "A")).apply { set("prompt", "B"); sending(); notSaved(refused = true) }
        assertEquals("""{"was":{"prompt":"A"},"now":{"prompt":"B"}}""", plain.kept())
    }

    @Test fun `a form that adds something stays open with what was typed while it was adding`() {
        // A form that adds opens empty; what it adds is sent, and more is typed for the next one before the answer comes.
        val add = FormDraft(form(prompt = ""))
        add.set("prompt", "First")
        add.sending()
        add.set("prompt", "Second")
        add.set("password", "hunter2 hunter2")
        // It is not done with: closing and emptying it now would lose that.
        assertEquals(false, add.saved())
        assertEquals("Second", add.values["prompt"])
        assertEquals("hunter2 hunter2", add.values["password"])
        // With nothing typed meanwhile it is done with, and emptied it opens as it began.
        val plain = FormDraft(form(prompt = ""))
        plain.set("prompt", "First")
        plain.sending()
        assertEquals(true, plain.saved())
        plain.reset()
        assertEquals("", plain.values["prompt"])
        assertEquals("", plain.kept())
    }

    @Test fun `changes are kept with what is typed and not sent, by the page they were made on, across a new start`() {
        var device: String? = null
        val notes = object : Notebook { override fun read() = device; override fun write(text: String) { device = text } }
        val key = Unsaved.key("roles", "roles/coder", form().label)
        assertEquals("roles", Unsaved.rootOf(key))
        assertEquals("roles/coder", Unsaved.pageOf(key))
        assertNull(Unsaved.rootOf("chat/C-5"))
        assertNull(Unsaved.pageOf("answer:D-7"))
        val unsent = Unsent(notes)
        unsent.typed("chat/C-5", "Half a thought")
        unsent.typed(key, kept)
        val again = Unsent(notes)
        assertEquals(listOf("roles"), again.drafts.keys.mapNotNull(Unsaved::rootOf))
        val draft = FormDraft(form(), again.drafts[key])
        assertEquals("Be brief and kind.", draft.values["prompt"])
        // Saved, nothing is kept, and nothing leads back to the page.
        draft.sending()
        draft.saved()
        again.typed(key, draft.kept())
        assertEquals(emptyList<String>(), Unsent(notes).drafts.keys.mapNotNull(Unsaved::rootOf))
    }
}
