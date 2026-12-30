package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Block
import io.github.turkeyman.headcount.core.model.Match
import io.github.turkeyman.headcount.core.model.Span
import io.github.turkeyman.headcount.core.model.matches
import io.github.turkeyman.headcount.core.model.occurrences
import io.github.turkeyman.headcount.core.model.parseInline
import io.github.turkeyman.headcount.core.model.parseMarkdown
import io.github.turkeyman.headcount.core.model.stretches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun plain(spans: List<Span>) = spans.joinToString("") { it.text }

    @Test fun `bold, italic and code are told apart and may nest`() {
        assertEquals(listOf(Span("a "), Span("b", bold = true), Span(" "), Span("c", italic = true), Span(" "), Span("d", code = true)), parseInline("a **b** *c* `d`"))
        assertEquals(listOf(Span("No ", bold = true), Span("code", bold = true, code = true), Span(" here.", bold = true)), parseInline("**No `code` here.**"))
        assertEquals(listOf(Span("x", bold = true, italic = true)), parseInline("***x***"))
    }

    @Test fun `marks that are not emphasis stay as written`() {
        assertEquals(listOf(Span("snake_case_name and 2 * 3 * 4 and a_b")), parseInline("snake_case_name and 2 * 3 * 4 and a_b"))
        assertEquals(listOf(Span("**x*", code = true)), parseInline("`**x*`"))
    }

    @Test fun `references and web addresses become links`() {
        val spans = parseInline("See **T-12** and @riley, [the docs](https://example.com/a) or https://example.com/b.")
        assertEquals(Address.ticket("T-12"), spans.first { it.text == "T-12" }.address)
        assertTrue(spans.first { it.text == "T-12" }.bold)
        assertEquals(Address.chatWith("riley"), spans.first { it.text == "@riley" }.address)
        assertEquals("https://example.com/a", spans.first { it.text == "the docs" }.link)
        assertEquals("https://example.com/b", spans.first { it.text == "https://example.com/b" }.link)
        assertEquals(".", spans.last().text)
    }

    @Test fun `blocks are read in order`() {
        val blocks = parseMarkdown("# Title\n\nFirst line\nsecond line\n\n- one\n  more of one\n  - nested\n1. first\n- [x] done\n- [ ] not\n\n> said\n> twice\n\n---\n\nEnd")
        assertEquals(listOf("Heading", "Paragraph", "Item", "Item", "Item", "Item", "Item", "Quote", "Rule", "Paragraph"), blocks.map { it::class.simpleName })
        assertEquals(1, (blocks[0] as Block.Heading).level)
        assertEquals("First line\nsecond line", plain((blocks[1] as Block.Paragraph).text))
        assertEquals("one\nmore of one", plain((blocks[2] as Block.Item).text))
        assertEquals(1, (blocks[3] as Block.Item).depth)
        assertEquals(listOf("•", "•", "1.", "☑", "☐"), blocks.filterIsInstance<Block.Item>().map { it.marker })
        assertEquals("said\ntwice", plain((blocks[7] as Block.Quote).text))
    }

    @Test fun `code keeps its text exactly, blank lines and marks included`() {
        val blocks = parseMarkdown("Run:\n```sh\nadb reverse tcp:1 tcp:1\n\n# not a heading **x**\n```\nafter")
        assertEquals("adb reverse tcp:1 tcp:1\n\n# not a heading **x**", (blocks[1] as Block.Code).text)
        assertEquals("after", plain((blocks[2] as Block.Paragraph).text))
        // A fence that is never closed takes the rest.
        assertEquals("a\nb", (parseMarkdown("```\na\nb").single() as Block.Code).text)
    }

    @Test fun `an attached image on its own line is an image, and inside a sentence it is text`() {
        val blocks = parseMarkdown("Look:\n[image A-65: team.png]\n[image A-66]\nSee [image A-67: x.png] here")
        assertEquals(listOf(Block.Image("A-65", "team.png"), Block.Image("A-66", "")), blocks.filterIsInstance<Block.Image>())
        assertEquals("See [image A-67: x.png] here", plain((blocks.last() as Block.Paragraph).text))
    }

    @Test fun `a table has a heading row and its cells`() {
        val table = parseMarkdown("| Part | Holds |\n|---|:--|\n| core | **model** |\n| app | screens |\n\nafter").first() as Block.Table
        assertEquals(listOf(listOf("Part", "Holds"), listOf("core", "model"), listOf("app", "screens")), table.rows.map { row -> row.map(::plain) })
        assertTrue(table.rows[1][1].single().bold)
        // A line with a bar and no divider under it is only text.
        assertTrue(parseMarkdown("a | b\nc").single() is Block.Paragraph)
    }

    @Test fun `words looked for are counted where they stand as drawn, match by match`() {
        // Case is not minded, and one match ends before the next begins.
        assertEquals(listOf(3, 2, 0, 0), listOf(occurrences("Tab, tab and TAB", "tab"), occurrences("aaaa", "aa"), occurrences("tab", ""), occurrences("tab", " ")))
        // Each stretch is drawn by itself: a heading, a paragraph, an item without its bullet, a quote, code, and a table cell by cell, a short row filled out.
        val text = "# Tabs\n\nUse **tabs**, not `tabs`.\n\n- one tab\n- [x] two\n\n> a tab\n\n```\ntab\ttab\n```\n\n| tab | b |\n|---|---|\n| c |\n\n[image A-1: tab.png]\n\n---"
        assertEquals(listOf("Tabs", "Use tabs, not tabs.", "one tab", "two", "a tab", "tab\ttab", "tab", "b", "c", ""), stretches(parseMarkdown(text)))
        // The words are looked for in what is drawn: the marks written around them, and the name of an image, are not searched.
        assertEquals(listOf(8, 0, 0), listOf("tab", "**", "image").map { sought -> stretches(parseMarkdown(text)).sumOf { occurrences(it, sought) } })
        // Every match of several texts, text by text: one with none has no place among them.
        assertEquals(listOf(Match(0, 0), Match(0, 1), Match(2, 0)), matches(listOf("tab `tab`", "none", "A **tab**"), "tab"))
        assertEquals(emptyList<Match>(), matches(listOf("tab"), " "))
    }
}
