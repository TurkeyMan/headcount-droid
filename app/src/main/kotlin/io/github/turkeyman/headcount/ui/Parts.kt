// Small parts drawn the same way everywhere: text, a person's mark, a reference to a thing, a state, a limit.
package io.github.turkeyman.headcount.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.LimitWindow
import io.github.turkeyman.headcount.core.model.partSays
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.RunsOn
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.core.model.Warmth
import io.github.turkeyman.headcount.core.model.splitReferences
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.theme.Stripes

val Shape = RoundedCornerShape(Dim.radius)

/**
 * Text. One line unless [lines] says more; what does not fit ends in an ellipsis. A view that counts what it finds
 * gives the words looked for as [find], and as [gone] which match here is the one gone to, if one is.
 */
@Composable
fun T(text: String, modifier: Modifier = Modifier, style: TextStyle = Hc.type.body, color: Color = Hc.colors.ink, lines: Int = 1, find: String? = null, gone: Int = -1) {
    // Words being looked for in the view are marked here as in any other text.
    val sought = find ?: LocalFind.current?.query.orEmpty()
    if (sought.isBlank() || !text.contains(sought, ignoreCase = true)) BasicText(text, modifier, style.copy(color = color), maxLines = lines, overflow = TextOverflow.Ellipsis)
    else Sought(Shown(marked(AnnotatedString(text), sought, SpanStyle(background = Hc.colors.waiting.copy(alpha = 0.45f)), gone, SpanStyle(background = Hc.colors.accent.copy(alpha = 0.55f))), placeOf(text, sought, gone)), modifier, style.copy(color = color), lines = lines)
}

/** Text of any length in which every reference (T-1, @handle, C-1, D-1, kb:slug, #1) opens what it names. [find] and [gone] are as for [T]. */
@Composable
fun RefText(text: String, onOpen: (Address) -> Unit, modifier: Modifier = Modifier, style: TextStyle = Hc.type.body, color: Color = Hc.colors.ink, find: String? = null, gone: Int = -1) {
    val link = TextLinkStyles(SpanStyle(color = Hc.colors.accent, fontWeight = FontWeight.SemiBold))
    val annotated = remember(text, link) {
        buildAnnotatedString {
            for (part in splitReferences(text)) {
                val address = part.address
                if (address == null) append(part.text)
                else withLink(LinkAnnotation.Clickable(address.key, link) { onOpen(address) }) { append(part.text) }
            }
        }
    }
    val sought = find ?: LocalFind.current?.query.orEmpty()
    Sought(Shown(marked(annotated, sought, SpanStyle(background = Hc.colors.waiting.copy(alpha = 0.45f)), gone, SpanStyle(background = Hc.colors.accent.copy(alpha = 0.55f))), placeOf(annotated.text, sought, gone)), modifier, style.copy(color = color))
}

/** Makes something tappable, with a held press for the second action where there is one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tap(label: String? = null, onHold: (() -> Unit)? = null, enabled: Boolean = true, onTap: () -> Unit): Modifier =
    if (onHold == null) clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onTap)
    else combinedClickable(enabled = enabled, onClickLabel = label, onLongClickLabel = "Open behind", role = Role.Button, onLongClick = onHold, onClick = onTap)

@Composable
fun IconButton(icon: String, label: String, tint: Color = Hc.colors.ink, modifier: Modifier = Modifier, onTap: () -> Unit) {
    Box(modifier.size(Dim.touch).tap(onTap = onTap).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Icon(icon, tint, size = 22.dp) }
}

@Composable
fun Line(strong: Boolean = false) {
    Box(Modifier.fillMaxWidth().height(Dim.line).background(if (strong) Hc.colors.lineStrong else Hc.colors.line))
}

/** The mark of the app or of a company: a letter over the four stripes, on ink. */
@Composable
fun Mark(letter: String, size: Dp = 32.dp) {
    Column(Modifier.size(size).background(Hc.colors.barGround), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            T(letter, style = TextStyle(fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Black), color = Color.White)
        }
        for (stripe in Stripes) Box(Modifier.fillMaxWidth().height(size / 16).background(stripe))
    }
}

/** A person's initial on a square. An agent's carries its cache warmth as a dot: green warm, red cold, amber unsure, hollow when not known. */
@Composable
fun Avatar(person: Person, warmth: Warmth? = null, size: Dp = 30.dp) {
    val c = Hc.colors
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape), contentAlignment = Alignment.Center) {
            T(person.name.take(1), style = TextStyle(fontSize = (size.value * 0.46f).sp, fontWeight = FontWeight.Bold))
        }
        val dot = when (warmth) { Warmth.Warm -> c.working; Warmth.Cold -> c.failed; Warmth.Unsure -> c.waiting; Warmth.Unknown -> Color.Transparent; else -> null }
        if (dot != null && warmth != null) Box(Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(10.dp).background(c.panel, CircleShape).padding(1.5.dp)
            .background(dot, CircleShape).border(1.dp, if (warmth == Warmth.Unknown) c.ink3 else dot, CircleShape).semantics { contentDescription = warmth.words })
    }
}

/**
 * What an agent runs on, as a badge read at a glance: the colour is the maker and the sign is the model, the badge
 * fills from the bottom with the effort, an older model is faint, and a mark at the corner warns that the account in
 * use is near or at its limit. One the provider moved the agent to by itself is ringed, unless [ring] is off because
 * what stands around it says so already. Its description says all of it in words.
 */
@Composable
fun ModelBadge(runs: RunsOn, working: Boolean = false, size: Dp = 22.dp, ring: Boolean = true) {
    val c = Hc.colors
    val maker = c.maker(runs.maker).let { if (runs.old) it.copy(alpha = 0.55f) else it }
    val words = "${runs.name}, ${runs.effortName ?: "default"} effort" + (if (working) ", working" else "") +
        when { runs.used >= 100 -> ", account at its limit"; runs.used >= 90 -> ", account near its limit"; else -> "" } + (runs.moved?.let { ". " + it.says } ?: "")
    val ringed = if (runs.moved == null || !ring) Modifier else Modifier.drawBehind {
        val out = 3.dp.toPx()
        drawRect(c.waiting, Offset(-out, -out), Size(this.size.width + 2 * out, this.size.height + 2 * out), style = Stroke(1.5.dp.toPx()))
    }
    Box(Modifier.size(size).then(ringed).semantics { contentDescription = words }) {
        Box(Modifier.fillMaxSize().border(1.5.dp, maker, Shape).clip(Shape), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(runs.effort / 4f).background(maker.copy(alpha = 0.26f)))
            Icon(runs.key, maker, Modifier.align(Alignment.Center), size = size - 6.dp)
        }
        if (runs.used >= 90) Box(Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp).size(8.dp).background(if (runs.used >= 100) c.failed else c.waiting).border(1.dp, c.panel))
    }
}

/**
 * One limit as a bar: how much is used, and a marker for how far through its period it is. Use ahead of the marker
 * is burning faster than the period allows and is coloured as a warning; near the end it is coloured as failed.
 * Where it is known how much of it one model used, that part stands first in the bar, in a second tone of its colour.
 */
@Composable
fun Meter(window: LimitWindow, modifier: Modifier = Modifier, label: String? = window.short, labelWidth: Dp = 56.dp) {
    val c = Hc.colors
    val tone = c.tone(window.tone)
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "${window.label}: ${window.used}% used" +
        (window.elapsed?.let { ", $it% of the period gone" } ?: "") + (if (window.resets.isEmpty()) "" else ", resets in ${window.resets}") + (window.partSays?.let { ", $it" } ?: "") },
        verticalAlignment = Alignment.CenterVertically) {
        if (label != null) T(label, Modifier.width(labelWidth), Hc.type.tiny, c.ink2)
        Box(Modifier.weight(1f).height(12.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(c.line))
            Box(Modifier.fillMaxWidth(window.used.coerceIn(0, 100) / 100f).height(6.dp).background(tone))
            // The part one model used: the bar's own colour drawn towards the ink, with a line of the ground between the two.
            window.part?.let { part ->
                val width = minOf(100.0, window.used.toDouble(), part.width).coerceAtLeast(0.0).toFloat() / 100f
                if (width > 0f) Row(Modifier.fillMaxWidth(width).height(6.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(androidx.compose.ui.graphics.lerp(c.ink, tone, 0.58f)))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.surface))
                }
            }
            // The mark is where the period has got to, so a limit without a period has none.
            window.elapsed?.let { elapsed ->
                Row(Modifier.fillMaxSize()) {
                    if (elapsed > 0) Spacer(Modifier.weight(elapsed.coerceIn(1, 100).toFloat()))
                    Box(Modifier.width(2.dp).fillMaxHeight().background(c.ink))
                    if (elapsed < 100) Spacer(Modifier.weight((100 - elapsed).coerceIn(1, 100).toFloat()))
                }
            }
        }
        T("${window.used}%", Modifier.width(40.dp).padding(start = 6.dp), Hc.type.tiny.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
            if (window.tone == Tone.Failed) c.failed else c.ink)
    }
}

/**
 * Stands before the badge of the model an agent will wake on, a change that waits for its next turn: an arrow leads
 * to the badge, as what comes. It says so in words, with what the agent runs on until then.
 */
@Composable
fun Waking(until: io.github.turkeyman.headcount.core.model.Until) {
    val says = until.says
    BasicText("→", Modifier.semantics { contentDescription = says }, Hc.type.tiny.copy(color = Hc.colors.ink2, fontWeight = FontWeight.Bold))
}

/** A reference to a thing, as a chip that opens it. */
@Composable
fun RefChip(text: String, modifier: Modifier = Modifier, large: Boolean = false, onTap: () -> Unit) {
    val c = Hc.colors
    Box(modifier.heightIn(min = if (large) 36.dp else 24.dp).background(c.raised, Shape).border(Dim.line, c.line, Shape).tap(onTap = onTap)
        .padding(horizontal = if (large) 10.dp else 6.dp), contentAlignment = Alignment.Center) {
        T(text, style = Hc.type.mono, color = c.ink)
    }
}

/** How many of something. Loud, it is the accent; quiet, it is a plain grey. */
@Composable
fun Count(n: Int, quiet: Boolean = false, modifier: Modifier = Modifier) {
    if (n <= 0) return
    val c = Hc.colors
    Box(modifier.widthIn(min = 22.dp).height(22.dp).background(if (quiet) c.line else c.accent, Shape).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        T(n.toString(), style = Hc.type.tiny.copy(fontWeight = FontWeight.Bold), color = if (quiet) c.ink2 else c.accentInk)
    }
}

/** A state or a status in words, coloured by what it means. */
@Composable
fun Pill(text: String, tone: Tone = Tone.None) {
    val c = Hc.colors
    val (ground, ink) = when (tone) {
        Tone.Working -> c.working.copy(alpha = 0.16f) to c.working
        Tone.Waiting -> c.waitingSoft to c.waiting
        Tone.Failed -> c.failedSoft to c.failed
        Tone.None -> c.line.copy(alpha = 0.6f) to c.ink2
    }
    Box(Modifier.background(ground, Shape).padding(horizontal = 7.dp, vertical = 3.dp)) { T(text.uppercase(), style = Hc.type.tiny.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp), color = ink) }
}

/** The tone of a ticket's status. */
fun statusTone(status: String): Tone = when (status) { "in progress" -> Tone.Working; "review" -> Tone.Waiting; "blocked" -> Tone.Failed; else -> Tone.None }

@Composable
fun SectionTitle(title: String, count: Int = 0, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = Dim.pad, end = Dim.pad, top = 14.dp, bottom = 6.dp).semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        T(title.uppercase(), Modifier.weight(1f), Hc.type.heading, Hc.colors.ink3)
        Count(count, quiet = true)
    }
}

data class Choice(val id: String, val title: String, val count: Int? = null)

/** Ways to narrow a list, or the faces of one thing. What is chosen is shown in reverse. */
@Composable
fun Segments(choices: List<Choice>, chosen: String, modifier: Modifier = Modifier, onChoose: (String) -> Unit) {
    val c = Hc.colors
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Dim.pad, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (choice in choices) {
            val on = choice.id == chosen
            Row(Modifier.height(36.dp).background(if (on) c.selected else c.raised, Shape).border(Dim.line, if (on) c.selected else c.line, Shape)
                .tap { onChoose(choice.id) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T(choice.title, style = Hc.type.small.copy(fontWeight = FontWeight.SemiBold), color = if (on) c.selectedInk else c.ink)
                if (choice.count != null) T(choice.count.toString(), Modifier.padding(start = 6.dp), Hc.type.tiny.copy(fontFamily = FontFamily.Monospace), if (on) c.selectedInk else c.ink3)
            }
        }
    }
}

/** A button. The primary one of a screen is the accent, with a hard shadow under it. */
@Composable
fun Button(text: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onTap: () -> Unit) {
    val c = Hc.colors
    val ground = if (!enabled) c.line else if (primary) c.accent else c.raised
    Box(modifier.height(Dim.touch).background(ground, Shape).border(Dim.line, if (enabled) c.lineStrong else c.line, Shape).tap(enabled = enabled, onTap = onTap).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center) {
        T(text, style = Hc.type.strong, color = if (!enabled) c.ink3 else if (primary) c.accentInk else c.ink)
    }
}

/** A box to type in, with its name above it. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String = "", lines: Int = 1,
          keyboard: KeyboardOptions = KeyboardOptions.Default, visual: VisualTransformation = VisualTransformation.None) {
    val c = Hc.colors
    Column(modifier) {
        if (label.isNotEmpty()) T(label.uppercase(), Modifier.padding(bottom = 4.dp), Hc.type.heading, c.ink3)
        BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, textStyle = Hc.type.body.copy(color = c.ink), singleLine = lines == 1, maxLines = lines,
            keyboardOptions = keyboard, visualTransformation = visual, cursorBrush = SolidColor(c.accent),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = Dim.touch).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) T(hint, color = c.ink3)
                    inner()
                }
            })
    }
}

/** A note set apart from what surrounds it, with a bar of its tone down the side. Tappable when it leads somewhere. */
@Composable
fun Callout(tone: Tone, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = Hc.colors
    val ground = when (tone) { Tone.Waiting -> c.waitingSoft; Tone.Failed -> c.failedSoft; Tone.Working -> c.working.copy(alpha = 0.12f); Tone.None -> c.surface }
    val bar = if (tone == Tone.None) c.accent else c.tone(tone)
    Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).background(ground, Shape).then(if (onTap != null) Modifier.tap(onTap = onTap) else Modifier)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(bar))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp), content = content)
        if (onTap != null) Icon("forward", c.ink2, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
    }
}

/** Stands in for detail that is not built yet, and says so. */
@Composable
fun NotYet(what: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("$what is not built yet.", color = Hc.colors.ink3, lines = 3)
        for (width in listOf(0.9f, 0.7f, 0.8f, 0.5f)) Box(Modifier.fillMaxWidth(width).height(10.dp).background(Hc.colors.line.copy(alpha = 0.6f)))
    }
}

/**
 * A sheet that rises from the bottom over whatever is showing. Back, or a tap outside it, puts it away.
 * It is for things never needed beside a conversation: limits, the open views, settings.
 */
@Composable
fun BoxScope.Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Hc.colors
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(c.scrim).clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onDismiss))
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.86f), verticalArrangement = Arrangement.Bottom) {
        Column(Modifier.fillMaxWidth().background(c.surface).clickable(remember { MutableInteractionSource() }, indication = null) {}
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(c.lineStrong))
            Row(Modifier.fillMaxWidth().padding(start = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                T(title.uppercase(), Modifier.weight(1f).semantics { heading() }, Hc.type.title)
                IconButton("close", "Close", onTap = onDismiss)
            }
            Line()
            content()
        }
    }
}
