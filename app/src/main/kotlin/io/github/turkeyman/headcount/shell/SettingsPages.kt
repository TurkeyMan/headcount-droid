// A page of settings, drawn for a phone. The core says what a page holds; this draws any of them the same way:
// a table's row is a card with its facts under its name, what can be done to it opens under it when it is tapped,
// and whatever asks first asks in place, with the way out on the left.
package io.github.turkeyman.headcount.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.settings.FormDraft
import io.github.turkeyman.headcount.core.settings.Unsaved
import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.PageReading
import io.github.turkeyman.headcount.core.settings.Went
import io.github.turkeyman.headcount.core.settings.attempt
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row as Entry
import io.github.turkeyman.headcount.core.settings.RowAction
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Count
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


/** Where the changes of a page's forms are kept until they are saved: with what is typed and not sent, by the page the list opens and the page shown. */
private class Keeping(val workspace: Workspace, val root: String, val page: String) {
    fun key(form: Field.Form) = Unsaved.key(root, page, form.label)
    /** What waits to be saved on the page shown. */
    val waiting get() = workspace.drafts.keys.filter { Unsaved.rootOf(it) == root && Unsaved.pageOf(it) == page }
}

/**
 * One page of settings over the whole screen. Back, or the arrow, returns to where it was opened from, once what was
 * changed on the page is saved or discarded. What is changed and not saved is kept in [workspace], and is in its form
 * again when the page is next opened.
 */
@Composable
fun SettingsPageScreen(first: SettingsPage, workspace: Workspace, onClose: () -> Unit) {
    val c = Hc.colors
    // A thing listed on a page may have a page of its own, opened over it; back returns to the list it was opened from.
    var stack by remember(first) { mutableStateOf(listOf(first)) }
    val page = stack.last()
    val keeping = remember(first, page) { Keeping(workspace, first.id, page.id) }
    val leave = { if (stack.size > 1) stack = stack.dropLast(1) else onClose() }
    // Leaving would lose what is not saved, so that is saved or discarded first.
    var insisting by remember(page) { mutableStateOf(false) }
    val waiting = keeping.waiting
    if (waiting.isEmpty() && insisting) insisting = false
    val back = { if (waiting.isEmpty()) leave() else insisting = true }
    BackHandler(onBack = back)
    // The page is read when it opens and again after anything on it is changed.
    var round by remember(page) { mutableStateOf(0) }
    val reading = remember(page) { PageReading(page) }
    val read by reading.state.collectAsState()
    LaunchedEffect(page, round) { reading.read() }
    // A page with something under way is read again by itself until that is over.
    LaunchedEffect(page, read.reads) { if (read.reads > 0) page.again()?.let { delay(it); round++ } }
    // Where it is not known whether something was done, nothing on the page is asked again until it was read afresh.
    val unknown: () -> Unit = { reading.unknown(); round++ }
    // What the page was about is gone, as a reading after a lost answer found: the page is left, and what was not saved of it with it.
    LaunchedEffect(page, read.gone) { if (read.gone) { for (one in keeping.waiting) workspace.typed(one, ""); leave() } }
    // What a form gave back to be shown once, until the page is left.
    var shown by remember(page) { mutableStateOf<Pair<String, String>?>(null) }

    Column(Modifier.fillMaxSize().background(c.surface)) {
        Row(Modifier.fillMaxWidth().background(c.panel).windowInsetsPadding(WindowInsets.statusBars).height(Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("back", "Back", onTap = back)
            Column(Modifier.weight(1f)) {
                T(page.title, Modifier.semantics { heading() }, Hc.type.strong)
                T(page.scope + " settings", style = Hc.type.tiny, color = c.ink3)
            }
        }
        Line(strong = true)
        // Said above the page, where it is seen however far the page is scrolled.
        if (insisting) Box(Modifier.padding(Dim.pad)) {
            Callout(Tone.Waiting) {
                T("Changes not saved", style = Hc.type.strong)
                T("Save them, or discard them to leave.", style = Hc.type.small, color = c.ink2, lines = 3)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Keep editing", Modifier.weight(1f)) { insisting = false }
                    Button("Discard", Modifier.weight(1f)) { for (one in waiting) workspace.typed(one, ""); leave() }
                }
            }
        }
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(page.about, style = Hc.type.small, color = c.ink2, lines = 6)
            shown?.let { (label, value) ->
                Callout(Tone.Waiting) {
                    T(label.uppercase(), style = Hc.type.heading, color = c.waiting)
                    T("Copy it now. It is not shown again.", style = Hc.type.small, color = c.ink2, lines = 2)
                    SelectionContainer { T(value, Modifier.padding(vertical = 6.dp), Hc.type.mono, lines = 6) }
                    Button("I have copied it") { shown = null }
                }
            }
            val now = read
            when {
                now.reads == 0 -> T("Reading…", color = c.ink3)
                else -> {
                    now.doubt?.let { said -> Callout(Tone.Waiting) { T(said, lines = 6) } }
                    now.failed?.let { why -> Callout(Tone.Failed) { T(why, lines = 6); Button("Try again", Modifier.padding(top = 8.dp), enabled = !now.reading) { round++ } } }
                    for (section in now.sections.orEmpty()) {
                        if (section.title.isNotEmpty()) T(section.title.uppercase(), Modifier.padding(top = 6.dp).semantics { heading() }, Hc.type.heading, c.ink2)
                        if (section.about.isNotEmpty()) T(section.about, style = Hc.type.small, color = c.ink2, lines = 6)
                        for (field in section.fields) when (field) {
                            is Field.Info -> InfoField(field)
                            // What does away with the thing shown leaves its page for the list it stood in, which is read again.
                            // What was not saved of the thing is gone with it.
                            is Field.Action -> ActionField(field, now.locked, unknown) { if (field.leaves) { for (one in waiting) workspace.typed(one, ""); leave() } else round++ }
                            is Field.Table -> TableField(field, keeping, now.locked, unknown, onChanged = { round++ }, onShown = { label, value -> shown = label to value }, onOpen = { stack = stack + it })
                            is Field.Form -> FormField(field, keeping, startOpen = !field.shut, locked = now.locked, onUnknown = unknown, onChanged = { round++ }, onShown = { value -> shown = field.label to value }, onOpen = { stack = stack + it })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoField(field: Field.Info) {
    val c = Hc.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        T(field.label, style = Hc.type.small, color = c.ink3)
        if (field.copy) Handed(field) else T(field.value.ifEmpty { "Not set" }, lines = 8)
        if (field.note.isNotEmpty()) T(field.note, style = Hc.type.tiny, color = c.ink3, lines = 3)
    }
}

/**
 * A text to hand to someone: all of it, to be selected, and a button that copies it. One that is secret is marked so
 * for the phone, which then does not show it where what was copied is shown.
 */
@Composable
private fun Handed(field: Field.Info) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var copied by remember(field.value) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    // A secret is copied by the button alone, which marks it: text selected and copied by hand would not be marked.
    if (field.secret) T(field.value, Modifier.padding(vertical = 4.dp), Hc.type.mono, lines = 12)
    else SelectionContainer { T(field.value, Modifier.padding(vertical = 4.dp), Hc.type.mono, lines = 12) }
    Button(if (copied) "Copied" else "Copy", Modifier.fillMaxWidth()) {
        val clip = android.content.ClipData.newPlainText(field.label, field.value)
        if (field.secret) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
        copied = true
    }
}

/** Runs one change, saying while it is under way and, where it is refused, why. */
private class Doing {
    var busy by mutableStateOf(false)
    var refused by mutableStateOf<String?>(null)
}

/** Something to do at once. One that asks first asks in place, with the way out on the left. */
@Composable
private fun ActionField(action: Field.Action, locked: Boolean, onUnknown: () -> Unit, onChanged: () -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    var asking by remember(action.label) { mutableStateOf(false) }
    val doing = remember { Doing() }
    val run = {
        doing.busy = true; doing.refused = null
        scope.launch {
            when (val went = attempt { action.run() }) {
                Went.Done -> { asking = false; onChanged() }
                is Went.Refused -> doing.refused = went.why
                // The question is put away with the answer open: it is asked afresh of what the page shows once it was read again.
                is Went.Unknown -> { asking = false; onUnknown() }
            }
            doing.busy = false
        }
        Unit
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (action.help.isNotEmpty()) T(action.help, style = Hc.type.small, color = c.ink2, lines = 6)
        doing.refused?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
        if (asking && !locked && (action.confirm != null || action.asks != null)) {
            // A question that depends on how things stand is asked of the company now, and nothing can be confirmed before it is known.
            val question by produceState(if (action.asks == null) action.confirm else null, action.label) { action.asks?.let { value = it() } }
            T(question ?: "Asking…", lines = 4, color = if (question == null) c.ink3 else c.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button("Cancel", Modifier.weight(1f), enabled = !doing.busy) { asking = false; doing.refused = null }
                Button(if (doing.busy) "Working…" else action.label, Modifier.weight(1f), primary = true, enabled = !doing.busy && question != null, onTap = run)
            }
        } else Button(if (doing.busy) "Working…" else action.label, Modifier.fillMaxWidth(), enabled = !doing.busy && !locked) { if (action.confirm != null || action.asks != null) asking = true else run() }
    }
}

@Composable
private fun TableField(table: Field.Table, keeping: Keeping, locked: Boolean, onUnknown: () -> Unit, onChanged: () -> Unit, onShown: (String, String) -> Unit, onOpen: (SettingsPage) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    // The row whose actions are open, and the action of it that is asking first.
    var open by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    val doing = remember { Doing() }
    fun run(action: RowAction, row: Entry) {
        doing.busy = true; doing.refused = null
        scope.launch {
            when (val went = attempt { action.run(row) }) {
                Went.Done -> { open = null; asking = null; onChanged() }
                is Went.Refused -> doing.refused = went.why
                // The row is shut and the page read again: the row may be gone by then.
                is Went.Unknown -> { open = null; asking = null; onUnknown() }
            }
            doing.busy = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(table.label.uppercase(), Modifier.weight(1f).semantics { heading() }, Hc.type.heading, c.ink3)
            Count(table.rows.size, quiet = true)
        }
        if (table.rows.isEmpty()) T(table.empty, color = c.ink3, lines = 3)
        for (row in table.rows) {
            val isOpen = open == row.id
            // What can be done to this row, as not everything is for every row.
            val can = table.can(row)
            Column(Modifier.fillMaxWidth().background(c.raised, Shape).border(Dim.line, if (isOpen) c.lineStrong else c.line, Shape)) {
                // A thing with a page of its own opens it on a tap where nothing else can be done to it; else "Open" stands first among what can be done.
                val own = table.page
                Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).then(
                    if (can.isEmpty()) (if (own == null) Modifier else Modifier.tap(label = "Open") { onOpen(own(row)) })
                    else Modifier.tap(label = if (isOpen) "Hide what can be done" else "Show what can be done") { open = if (isOpen) null else row.id; asking = null; doing.refused = null }
                ).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        T(row.title, style = Hc.type.strong, lines = 3)
                        for (line in row.lines) T(line, style = Hc.type.small, color = c.ink2, lines = 3)
                    }
                    if (can.isNotEmpty() || own != null) Icon(if (isOpen) "down" else "forward", c.ink3, size = 18.dp)
                }
                if (isOpen) Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Line()
                    // The question is of the row as it now stands. One whose action is no longer for the row, after the page was read again, is put away.
                    val ask = table.asked(row, asking)
                    if (asking != null && ask == null) androidx.compose.runtime.SideEffect { asking = null }
                    doing.refused?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
                    val question = ask?.question(row)
                    if (ask != null && question != null) {
                        T(question, lines = 6)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button("Cancel", Modifier.weight(1f), enabled = !doing.busy) { asking = null; doing.refused = null }
                            Button(if (doing.busy) "Working…" else ask.label, Modifier.weight(1f), primary = true, enabled = !doing.busy && !locked) { run(ask, row) }
                        }
                    } else {
                        if (own != null) Button("Open", Modifier.fillMaxWidth()) { onOpen(own(row)) }
                        for (action in can) Button(if (doing.busy) "Working…" else action.label, Modifier.fillMaxWidth(), enabled = !doing.busy && !locked) {
                            if (action.question(row) != null) asking = action.label else run(action, row)
                        }
                    }
                }
            }
        }
        for (form in listOfNotNull(table.add) + table.more) FormField(form, keeping, startOpen = false, locked = locked, onUnknown = onUnknown, onChanged = onChanged, onShown = { value -> onShown(form.label, value) }, onOpen = onOpen)
    }
}

/** Values to fill in and send. One that adds to a table stays shut behind its own button until asked for. */
@Composable
private fun FormField(form: Field.Form, keeping: Keeping, startOpen: Boolean, locked: Boolean, onUnknown: () -> Unit, onChanged: () -> Unit, onShown: (String) -> Unit, onOpen: (SettingsPage) -> Unit) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    val doing = remember { Doing() }
    // What was changed here and not saved before the page was left is in the form again, and the form says so.
    val key = keeping.key(form)
    val draft = remember(form.label) { FormDraft(form, keeping.workspace.drafts[key]) }
    var says by remember(form.label) { mutableStateOf(draft.says) }
    var isOpen by remember(form.label) { mutableStateOf(startOpen || draft.says != null) }
    val shown = remember(form.label) { mutableStateMapOf<String, String>().apply { putAll(draft.values) } }
    // What the form holds is the draft's to say; it is shown, and kept for later, after each thing that changes it.
    val follow = {
        shown.putAll(draft.values)
        says = draft.says
        draft.kept().let { if (keeping.workspace.drafts[key].orEmpty() != it) keeping.workspace.typed(key, it) }
    }
    val values = remember(form.label) { Typed(shown) { input, value -> draft.set(input, value); follow() } }
    // The page was read again: what was not changed here shows what it now gives.
    LaunchedEffect(form) { draft.reload(form); follow() }
    if (!isOpen) { Button(form.label, Modifier.fillMaxWidth()) { isOpen = true }; return }
    Column(Modifier.fillMaxWidth().background(c.panel, Shape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(form.label, Modifier.semantics { heading() }, Hc.type.strong)
        if (form.about.isNotEmpty()) T(form.about, style = Hc.type.small, color = c.ink2, lines = 4)
        FormBody(form, values)
        says?.let { Callout(Tone.Waiting) { T(it, lines = 4) } }
        doing.refused?.let { Callout(Tone.Failed) { T(it, lines = 6) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!startOpen) Button("Cancel", Modifier.weight(1f), enabled = !doing.busy) { isOpen = false; doing.refused = null; draft.reset(); follow() }
            Button(if (doing.busy) "Working…" else form.submit, Modifier.weight(1f), primary = true, enabled = !doing.busy && !locked) {
                doing.busy = true; doing.refused = null
                scope.launch {
                    try {
                        // What is typed while this is under way stays a change of its own, and keeps a form that adds open.
                        val sent = draft.sending()
                        val given = form.run(sent)
                        if (draft.saved() && !startOpen) { isOpen = false; draft.reset() }
                        follow()
                        if (given != null) onShown(given)
                        onChanged()
                        // What was made has a page of its own, which is opened to be filled in.
                        form.opens?.let { onOpen(it(sent)) }
                    } catch (e: CancellationException) { draft.notSaved(refused = false); throw e } catch (e: Exception) {
                        // Where nothing tells whether it was done, that is said over the page and not as a refusal. What was
                        // typed stays, and nothing is sent again until the page was read afresh, which tells.
                        val went = attempt { throw e }
                        doing.refused = (went as? Went.Refused)?.why
                        // Where nothing tells whether it was saved, the page is read again, which does.
                        val known = went is Went.Refused
                        draft.notSaved(known)
                        follow()
                        if (!known) onUnknown()
                    }
                    doing.busy = false
                }
            }
        }
    }
}

/** What a form shows, where each thing typed into it is first told to [onTyped]. */
private class Typed(private val shown: MutableMap<String, String>, private val onTyped: (String, String) -> Unit) : MutableMap<String, String> by shown {
    override fun put(key: String, value: String): String? { val before = shown[key]; onTyped(key, value); return before }
}

/** What a form begins with: each input's own value, by its key. */
internal fun startOf(form: Field.Form) = mutableStateMapOf<String, String>().apply { for (input in form.all) put(input.key, input.start) }

/** The inputs of a form, then what it keeps folded, each fold behind a line that opens it. */
@Composable
internal fun FormBody(form: Field.Form, values: MutableMap<String, String>) {
    val c = Hc.colors
    FormInputs(form.inputs, values)
    for (fold in form.folds) {
        var isOpen by remember(form, fold.title) { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap(label = if (isOpen) "Fold" else "Unfold") { isOpen = !isOpen }, verticalAlignment = Alignment.CenterVertically) {
            T(fold.title.uppercase(), Modifier.weight(1f).semantics { heading() }, Hc.type.heading, c.ink2)
            Icon(if (isOpen) "down" else "forward", c.ink3, size = 18.dp)
        }
        if (isOpen) FormInputs(fold.inputs, values)
    }
}

/** The most choices that are all shown at once. */
private const val MOST_CHOICES = 4

@Composable
internal fun FormInputs(inputs: List<Input>, values: MutableMap<String, String>) {
    val c = Hc.colors
    for (input in inputs) when (input) {
        is Input.Text -> {
            io.github.turkeyman.headcount.ui.Field(values[input.key].orEmpty(), { values[input.key] = if (input.max > 0) it.take(input.max) else it }, input.label, lines = if (input.long) 6 else 1,
                keyboard = if (input.secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                visual = if (input.secret) PasswordVisualTransformation() else VisualTransformation.None)
            if (input.help.isNotEmpty()) T(input.help, style = Hc.type.tiny, color = c.ink3, lines = 6)
        }
        is Input.Choice -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(input.label.uppercase(), style = Hc.type.heading, color = c.ink3)
            // A long list would push the rest of the form off the screen, so it shows only what is chosen until it is tapped.
            val long = input.options.size > MOST_CHOICES
            var isOpen by remember(input) { mutableStateOf(false) }
            if (long && !isOpen) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap(label = "Choose") { isOpen = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                T(input.options.firstOrNull { it.first == values[input.key] }?.second ?: values[input.key].orEmpty(), Modifier.weight(1f), lines = 2)
                Icon("down", c.ink3, size = 18.dp)
            }
            else for ((value, words) in input.options) {
                val on = values[input.key] == value
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).background(if (on) c.selected else c.raised, Shape).border(Dim.line, c.line, Shape).tap { values[input.key] = value; isOpen = false }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(words, Modifier.weight(1f), color = if (on) c.selectedInk else c.ink, lines = 2)
                    if (on) Icon("check", c.selectedInk, size = 18.dp)
                }
            }
            if (input.help.isNotEmpty()) T(input.help, style = Hc.type.tiny, color = c.ink3, lines = 6)
        }
        is Input.Many -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val picked = values[input.key].orEmpty().split(',').filter { it.isNotEmpty() }
            // As with one of several: a long list shows only who is chosen until it is tapped, and is put away again
            // when done, from either end of it.
            val long = input.options.size > MOST_CHOICES
            var isOpen by remember(input) { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(input.label.uppercase(), Modifier.weight(1f), style = Hc.type.heading, color = c.ink3)
                if (long && isOpen) T("Done", Modifier.tap(label = "Done choosing ${input.label}") { isOpen = false }.padding(horizontal = 12.dp, vertical = 10.dp), style = Hc.type.small.copy(fontWeight = FontWeight.Bold), color = c.accent)
            }
            if (long && !isOpen) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).background(c.raised, Shape).border(Dim.line, c.lineStrong, Shape).tap(label = "Choose") { isOpen = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                T(if (picked.isEmpty()) "Nobody yet" else input.options.filter { it.first in picked }.joinToString(", ") { it.second.substringBefore(" (") }, Modifier.weight(1f), color = if (picked.isEmpty()) c.ink3 else c.ink, lines = 3)
                Icon("down", c.ink3, size = 18.dp)
            }
            else {
                if (input.options.isEmpty()) T("There is nobody else to choose.", color = c.ink3, lines = 2)
                for ((value, words) in input.options) {
                    val on = value in picked
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap { values[input.key] = (if (on) picked - value else picked + value).joinToString(",") }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).border(Dim.line, c.lineStrong, Shape).background(if (on) c.selected else c.raised, Shape), contentAlignment = Alignment.Center) { if (on) Icon("check", c.selectedInk, size = 16.dp) }
                        T(words, Modifier.weight(1f).padding(start = 12.dp), lines = 2)
                    }
                }
                if (long) Button("Done choosing", Modifier.fillMaxWidth()) { isOpen = false }
            }
            if (input.help.isNotEmpty()) T(input.help, style = Hc.type.tiny, color = c.ink3, lines = 6)
        }
        is Input.Toggle -> {
            val on = values[input.key] == "true"
            Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap { values[input.key] = (!on).toString() }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).border(Dim.line, c.lineStrong, Shape).background(if (on) c.selected else c.raised, Shape), contentAlignment = Alignment.Center) { if (on) Icon("check", c.selectedInk, size = 16.dp) }
                Column(Modifier.padding(start = 12.dp)) {
                    T(input.label, lines = 2)
                    if (input.help.isNotEmpty()) T(input.help, style = Hc.type.tiny, color = c.ink3, lines = 6)
                }
            }
        }
    }
}
/** The pages there are, by whose they are, for the settings sheet. */
@Composable
fun SettingsIndex(pages: List<SettingsPage>, onOpen: (SettingsPage) -> Unit) {
    val c = Hc.colors
    for ((scope, of) in pages.groupBy { it.scope }) {
        io.github.turkeyman.headcount.ui.SectionTitle(scope)
        for (page in of) androidx.compose.runtime.key(page.id) {
            // What the page has to tell without being opened stands under its name, with a mark.
            val news = page.news?.says?.let { says -> says.collectAsStateWithLifecycle().value }
            Row(Modifier.fillMaxWidth().heightIn(min = Dim.row).tap { onOpen(page) }.padding(horizontal = Dim.pad), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(page.title, style = Hc.type.strong)
                    if (news != null) T(news, style = Hc.type.small, color = c.ink2, lines = 2)
                }
                if (news != null) Box(Modifier.padding(end = 8.dp).size(7.dp).background(c.accent))
                Icon("forward", c.ink3, size = 18.dp)
            }
        }
    }
}
