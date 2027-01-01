package io.github.turkeyman.headcount.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Block
import io.github.turkeyman.headcount.core.model.Span
import io.github.turkeyman.headcount.core.model.occurrences
import io.github.turkeyman.headcount.core.model.parseMarkdown
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Markdown as written in messages, tickets and articles. A reference to something in the company opens it here;
 * a web address opens in the browser. Code and tables wider than the screen scroll sideways by themselves.
 * Attached images are drawn small where [image] can fetch them, side by side when several follow one another, and
 * named where it cannot; a tap on one calls [onImage]. A web address [web] does not allow stays as plain words.
 */
@Composable
fun Markdown(text: String, onOpen: (Address) -> Unit, modifier: Modifier = Modifier, style: TextStyle = Hc.type.body, color: Color = Hc.colors.ink,
    image: (suspend (String) -> ByteArray?)? = null, onImage: ((String) -> Unit)? = null, linked: Boolean = true, gone: Int = -1, find: String? = null, web: (String) -> Boolean = { true }) {
    val c = Hc.colors
    val blocks = remember(text) { parseMarkdown(text) }
    val link = TextLinkStyles(SpanStyle(color = c.accent, fontWeight = FontWeight.SemiBold))
    val code = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = style.fontSize * 0.9f, background = c.pressed)
    val inked = style.copy(color = color)

    // Words being looked for in the view are marked wherever they stand. A view that draws only some of its text to be
    // found gives the words itself, as [find].
    val sought = find ?: LocalFind.current?.query.orEmpty()
    val found = SpanStyle(background = c.waiting.copy(alpha = 0.45f))
    // The one gone to stands out from the rest. Matches are counted through the text in the order it is drawn, as the
    // view counted them, so [gone] is found by how many were seen before each stretch.
    val here = SpanStyle(background = c.accent.copy(alpha = 0.55f))
    var seen = 0
    fun shown(text: AnnotatedString): Shown = Shown(marked(text, sought, found, gone - seen, here), placeOf(text.text, sought, gone - seen)).also { seen += occurrences(text.text, sought) }
    fun words(spans: List<Span>): Shown = shown(buildAnnotatedString {
        for (span in spans) {
            val look = SpanStyle(fontWeight = if (span.bold) FontWeight.Bold else null, fontStyle = if (span.italic) FontStyle.Italic else null)
            withStyle(if (span.code) look.merge(code) else look) {
                val address = span.address.takeIf { linked }
                when {
                    address != null -> withLink(LinkAnnotation.Clickable(address.key, link) { onOpen(address) }) { append(span.text) }
                    span.link != null && web(span.link!!) -> withLink(LinkAnnotation.Url(span.link!!, link)) { append(span.text) }
                    else -> append(span.text)
                }
            }
        }
    })

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var index = 0
        while (index < blocks.size) {
            val block = blocks[index++]
            when (block) {
                is Block.Paragraph -> Sought(words(block.text), style = inked)
                is Block.Heading -> Sought(words(block.text), Modifier.padding(top = 4.dp).semantics { heading() },
                    inked.copy(fontWeight = FontWeight.Bold, fontSize = style.fontSize * (if (block.level == 1) 1.25f else if (block.level == 2) 1.12f else 1f), lineHeight = style.lineHeight * 1.15f))
                // The items of one list sit closer together than blocks do.
                is Block.Item -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    var item: Block? = block
                    while (item is Block.Item) {
                        Row(Modifier.padding(start = (item.depth * 16).dp)) {
                            BasicText(item.marker, Modifier.widthIn(min = 18.dp).padding(end = 6.dp), inked.copy(color = c.ink2))
                            Sought(words(item.text), Modifier.weight(1f), inked)
                        }
                        item = blocks.getOrNull(index)?.takeIf { it is Block.Item }?.also { index++ }
                    }
                }
                is Block.Code -> Box(Modifier.fillMaxWidth().background(c.raised).border(Dim.line, c.line).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                    Sought(shown(AnnotatedString(block.text)), style = Hc.type.mono.copy(color = color, fontSize = 13.sp, lineHeight = 18.sp), wrap = false)
                }
                is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(c.lineStrong))
                    Sought(words(block.text), Modifier.padding(start = 10.dp), inked.copy(color = c.ink2))
                }
                is Block.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).border(Dim.line, c.line)) {
                    val columns = block.rows.maxOf { it.size }
                    // Narrow tables share the width; wide ones keep readable columns and scroll.
                    val width = if (columns <= 2) 160.dp else 132.dp
                    block.rows.forEachIndexed { row, cells ->
                        if (row > 0) Box(Modifier.width(width * columns).height(Dim.line).background(c.line))
                        Row(Modifier.background(if (row == 0) c.raised else Color.Transparent)) {
                            for (column in 0 until columns) Sought(words(cells.getOrElse(column) { emptyList() }), Modifier.width(width).padding(horizontal = 8.dp, vertical = 6.dp),
                                inked.copy(fontSize = style.fontSize * 0.9f, lineHeight = style.lineHeight * 0.9f, fontWeight = if (row == 0) FontWeight.Bold else null))
                        }
                    }
                }
                is Block.Image -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    var picture: Block? = block
                    while (picture is Block.Image) {
                        Thumbnail(picture, image, onImage)
                        picture = blocks.getOrNull(index)?.takeIf { it is Block.Image }?.also { index++ }
                    }
                }
                Block.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(Dim.line).background(c.lineStrong))
            }
        }
    }
}

/** Text marked where the words looked for stand, and where in it the match gone to begins, or -1 where that one is not here. */
internal class Shown(val text: AnnotatedString, val at: Int)

/** Where match number [nth] of [sought] begins in [text], or -1 where there is none. Case is not minded. */
internal fun placeOf(text: String, sought: String, nth: Int): Int {
    if (nth < 0 || sought.isBlank()) return -1
    var at = text.indexOf(sought, ignoreCase = true)
    repeat(nth) { if (at >= 0) at = text.indexOf(sought, at + sought.length, ignoreCase = true) }
    return at
}

/**
 * Text in which words are looked for. Where the match gone to stands in it, that match is brought into view: a long
 * post is taller than the screen, and a line of code wider, so going to the post alone can leave the match out of sight.
 * Text kept to a few [lines] ends in an ellipsis where it does not fit.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Sought(shown: Shown, modifier: Modifier = Modifier, style: TextStyle, wrap: Boolean = true, lines: Int = Int.MAX_VALUE) {
    val overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis
    if (shown.at < 0) { BasicText(shown.text, modifier, style, softWrap = wrap, maxLines = lines, overflow = overflow); return }
    val bring = remember { BringIntoViewRequester() }
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Once for each match gone to, so that reading on from there is not undone when the text is laid out again. It
    // waits for the text to be laid out, and a frame more for a list that has just gone to this post to settle.
    LaunchedEffect(shown.at) {
        val layout = snapshotFlow { laid }.filterNotNull().first()
        withFrameNanos { }
        if (shown.at < layout.layoutInput.text.length) bring.bringIntoView(layout.getBoundingBox(shown.at))
    }
    BasicText(shown.text, modifier.bringIntoViewRequester(bring), style, onTextLayout = { laid = it }, softWrap = wrap, maxLines = lines, overflow = overflow)
}

/**
 * The picture behind an attachment, read no larger than [width] pixels across: a screenshot at full size is many
 * times what a phone draws. Null until it arrives, and if it never does.
 */
@Composable
fun rememberPicture(id: String, fetch: (suspend (String) -> ByteArray?)?, width: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, id, fetch, width) {
        value = fetch?.invoke(id)?.let { bytes ->
            withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= width) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }
        }
    }
    return picture
}

/** An attached image, small, in a frame of its own shape. Until it arrives, and if it never does, its name stands in. */
@Composable
private fun Thumbnail(block: Block.Image, fetch: (suspend (String) -> ByteArray?)?, onOpen: ((String) -> Unit)?) {
    val c = Hc.colors
    val label = block.name.ifEmpty { "Image ${block.id}" }
    val picture = rememberPicture(block.id, fetch, 480)
    val tap = if (onOpen != null && picture != null) Modifier.tap(label = "View $label") { onOpen(block.id) } else Modifier
    if (picture != null) Image(picture, label, Modifier.height(THUMBNAIL).aspectRatio((picture.width.toFloat() / picture.height).coerceIn(0.4f, 2.5f)).border(Dim.line, c.lineStrong).then(tap), contentScale = ContentScale.Crop)
    else Box(Modifier.height(THUMBNAIL).widthIn(min = 72.dp, max = 160.dp).background(c.raised).border(Dim.line, c.line).padding(8.dp)) { BasicText(label, style = Hc.type.tiny.copy(color = c.ink3)) }
}

private val THUMBNAIL = 112.dp

/**
 * Words being looked for in the view in use: what is sought, which of what was found is gone to, and how many there
 * are. The view counts what it holds and goes to the one chosen; text marks the words wherever it draws them, and
 * Markdown told which of its matches is gone to marks that one apart.
 */
class Find {
    var query by mutableStateOf("")
    /** Steps forward and back through what was found; the view takes it round the count. */
    var at by mutableStateOf(0)
    /** How many the view found, or null where the view only marks the words and cannot go from one to the next. */
    var count by mutableStateOf<Int?>(null)
}

/** The search of the view being drawn, or null while nothing is sought. */
val LocalFind = compositionLocalOf<Find?> { null }

/** [text] with every stretch that matches [sought] given [look], and the one that is number [gone] of them, counted from 0, given [here]. Case is not minded. */
fun marked(text: AnnotatedString, sought: String, look: SpanStyle, gone: Int = -1, here: SpanStyle = look): AnnotatedString {
    if (sought.isBlank()) return text
    var at = text.text.indexOf(sought, ignoreCase = true)
    if (at < 0) return text
    return buildAnnotatedString {
        append(text)
        var nth = 0
        while (at >= 0) { addStyle(if (nth++ == gone) here else look, at, at + sought.length); at = text.text.indexOf(sought, at + sought.length, ignoreCase = true) }
    }
}