// Before a company is open: where is Serve, then who are you. Or the sample company, which needs neither.
package io.github.turkeyman.headcount.connect

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.model.Tone
import io.github.turkeyman.headcount.AppModel
import io.github.turkeyman.headcount.core.serve.NewCompany
import io.github.turkeyman.headcount.Workspace
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.shell.NewCompanyScreen
import io.github.turkeyman.headcount.shell.SettingsIndex
import io.github.turkeyman.headcount.shell.SettingsPageScreen
import io.github.turkeyman.headcount.ui.IconButton
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Button
import io.github.turkeyman.headcount.ui.Callout
import io.github.turkeyman.headcount.ui.Field
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Line
import io.github.turkeyman.headcount.ui.Mark
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.T
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.launch

@Composable
fun ConnectScreen(model: AppModel) {
    val c = Hc.colors
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(model.lastAddress) }
    var login by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(false) }
    val serve = model.serve
    // The form that adds a first company stands in place of this screen while it is open.
    var adding by remember { mutableStateOf<NewCompany?>(null) }
    adding?.let { form ->
        NewCompanyScreen(form, onMade = { made -> adding = null; scope.launch { model.openMade(made) } }) { adding = null }
        return
    }

    // So do the pages of who may sign in and what each may open. Closing them looks for a company again.
    var access by remember { mutableStateOf<List<SettingsPage>?>(null) }
    val unsaved = remember { Workspace() }
    access?.let { pages ->
        AccessScreen(pages, unsaved) { access = null; scope.launch { model.tryAgain() } }
        return
    }

    Column(Modifier.fillMaxSize().background(c.panel).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime)).verticalScroll(rememberScrollState()).padding(Dim.pad),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.padding(top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark("H", size = 48.dp)
            Column(Modifier.padding(start = 14.dp)) {
                T("HEADCOUNT", style = Hc.type.large.copy(letterSpacing = Hc.type.title.letterSpacing))
                T("Your organisation of people and agents", style = Hc.type.small, color = c.ink2)
            }
        }
        Line(strong = true)

        model.error?.let { Callout(Tone.Failed) { T(it, lines = 4) } }
        model.note?.let { Callout(Tone.Waiting) { T(it, lines = 4) } }

        when {
            // Signed in: which company.
            serve is AppModel.Serve.SignedIn -> {
                T("SIGNED IN", style = Hc.type.heading, color = c.ink3)
                T(serve.origin, style = Hc.type.mono)
                T("Account ${serve.user}", style = Hc.type.small, color = c.ink2)
                // No company of this server is theirs: they are told so, and not shown into a workspace with nothing in it.
                if (serve.companies.isEmpty()) {
                    T(NewCompany.NONE, style = Hc.type.strong)
                    T(NewCompany.none(serve.origin, serve.mayAdd, serve.admin), style = Hc.type.small, color = c.ink2, lines = 8)
                    if (serve.mayAdd) Button("Add a company", Modifier.fillMaxWidth(), primary = true, enabled = !model.busy) { adding = model.firstCompany() }
                    // An administrator of the server can give themselves a company that is there: who may open what is theirs to say.
                    if (serve.admin) Button("Users and access", Modifier.fillMaxWidth(), primary = !serve.mayAdd, enabled = !model.busy) { access = model.serverAccess() }
                    Button(if (model.busy) "Looking…" else "Try again", Modifier.fillMaxWidth(), primary = !serve.admin, enabled = !model.busy) { scope.launch { model.tryAgain() } }
                }
                serve.companies.forEach { entry -> Button("Open ${entry.name}", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.openCompany(entry) } } }
                Button("Sign out", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.signOut() } }
                // Going to another Serve leaves this sign-in as it is, to come back to.
                Button("Use another Serve", Modifier.fillMaxWidth(), enabled = !model.busy) { model.forgetServe() }
            }
            // Serve found: who are you.
            serve is AppModel.Serve.Found -> {
                T("SIGN IN", style = Hc.type.heading, color = c.ink3)
                Row(Modifier.fillMaxWidth().tap(label = "Change address") { model.forgetServe() }, verticalAlignment = Alignment.CenterVertically) {
                    T(serve.origin, Modifier.weight(1f), Hc.type.mono)
                    T("Change", style = Hc.type.small, color = c.accent)
                }
                Field(login, { login = it }, "Username or email", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
                Field(password, { password = it }, "Password", keyboard = KeyboardOptions(keyboardType = KeyboardType.Password), visual = PasswordVisualTransformation())
                Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap { remember = !remember }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp).border(Dim.line, c.lineStrong, Shape).background(if (remember) c.selected else c.raised, Shape), contentAlignment = Alignment.Center) {
                        if (remember) Icon("check", c.selectedInk, size = 16.dp)
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        T("Remember me on this phone")
                        T("Kept in the phone's keystore until you sign out", style = Hc.type.small, color = c.ink2)
                    }
                }
                // After too many wrong passwords a Serve says how long to wait, and answers nothing sooner: the button waits with it.
                var clock by remember { mutableStateOf(System.currentTimeMillis()) }
                val wait = ((model.signInFrom - clock + 999) / 1000).coerceAtLeast(0)
                LaunchedEffect(model.signInFrom) { while (System.currentTimeMillis() < model.signInFrom) { clock = System.currentTimeMillis(); delay(500) }; clock = System.currentTimeMillis() }
                Button(if (model.busy) "Signing in…" else if (wait > 0) "Try again in ${if (wait >= 120) "${(wait + 59) / 60} min" else "$wait s"}" else "Sign in", Modifier.fillMaxWidth(), primary = true,
                    enabled = !model.busy && wait == 0L && login.isNotBlank() && password.isNotEmpty()) {
                    scope.launch { if (model.signIn(login.trim(), password, remember)) password = "" }
                }
            }
            // Where is Serve.
            else -> {
                T("YOUR SERVE", style = Hc.type.heading, color = c.ink3)
                Field(address, { address = it }, "Address", hint = "headcount.example.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
                T("For a Serve on your computer, run adb reverse tcp:4780 tcp:4780 and enter localhost:4780.", style = Hc.type.small, color = c.ink2, lines = 3)
                Button(if (model.busy) "Looking…" else "Continue", Modifier.fillMaxWidth(), primary = true, enabled = !model.busy && address.isNotBlank()) { scope.launch { model.findServe(address) } }
            }
        }

        Line()
        T("OR LOOK AROUND", style = Hc.type.heading, color = c.ink3)
        T("A made-up company with a full team, so every screen has something in it. Nothing is saved.", style = Hc.type.small, color = c.ink2, lines = 3)
        Button("Open the sample company", Modifier.fillMaxWidth()) { model.openSample() }
    }
}

/**
 * Who may sign in to the server and what each may open, for an administrator of it who works in no company and so has
 * no settings to find them in. The pages are those the settings of a company show. What is typed on one and not saved
 * is kept in [unsaved] while this screen is open.
 */
@Composable
private fun AccessScreen(pages: List<SettingsPage>, unsaved: Workspace, onClose: () -> Unit) {
    val c = Hc.colors
    var open by remember { mutableStateOf<String?>(null) }
    pages.firstOrNull { it.id == open }?.let { page ->
        SettingsPageScreen(page, unsaved) { open = null }
        return
    }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.systemBars)) {
        Row(Modifier.fillMaxWidth().background(c.panel).heightIn(min = Dim.bar), verticalAlignment = Alignment.CenterVertically) {
            IconButton("back", "Back", onTap = onClose)
            T("Users and access", style = Hc.type.strong)
        }
        Line(strong = true)
        Column(Modifier.verticalScroll(rememberScrollState())) { SettingsIndex(pages) { open = it.id } }
    }
}
