package io.github.turkeyman.headcount.core.settings

import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FillingTest {
    // What reached the company, in order. The first of each kind is taken and its answer lost.
    private val sent = mutableListOf<String>()
    private fun once(what: String) { sent += what; if (sent.count { it.substringBefore(' ') == what.substringBefore(' ') } == 1) throw ServeUnavailable("Could not reach Serve.") }
    private val form = Field.Form("Where the code is", listOf(Input.Text("branch", "Branch", value = "main")), "Save",
        other = Field.Action("Remove it", confirm = "Remove it?") { once("remove") }) { values -> once("save " + values["branch"]); null }

    @Test fun `a save whose answer was lost is sent again only when asked, and then as it was first sent`() = runBlocking {
        val filling = Filling(form)
        val values = mutableMapOf("branch" to "one")
        assertFalse(filling.save(values))
        assertEquals(Filling.State(unknown = "Save"), filling.state.value)
        // What is written after that does not change what doing it again sends, and nothing else is sent meanwhile.
        values["branch"] = "two"
        assertFalse(filling.save(values))
        assertFalse(filling.other())
        assertEquals(listOf("save one"), sent)
        assertTrue(filling.again())
        assertEquals(listOf("save one", "save one"), sent)
        assertEquals(Filling.State(), filling.state.value)
        // Once that is settled the form sends what it holds again.
        assertTrue(filling.save(values))
        assertEquals("save two", sent.last())
    }

    @Test fun `a removal whose answer was lost is not repeated by asking for it anew`() = runBlocking {
        val filling = Filling(form)
        assertFalse(filling.other())
        assertEquals(Filling.State(unknown = "Remove it"), filling.state.value)
        assertFalse(filling.other())
        assertEquals(listOf("remove"), sent)
        assertTrue(filling.again())
        assertEquals(listOf("remove", "remove"), sent)
        assertFalse(filling.again())
    }

    @Test fun `a refusal is said in the company's words and the form can be sent again`() = runBlocking {
        val refusing = Filling(Field.Form("New ticket", emptyList()) { values -> if (values["title"].isNullOrEmpty()) throw IllegalArgumentException("A ticket needs a title.") else null })
        assertFalse(refusing.save(emptyMap()))
        assertEquals(Filling.State(refused = "A ticket needs a title."), refusing.state.value)
        assertTrue(refusing.save(mapOf("title" to "Ship it")))
    }
}
