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
import io.github.turkeyman.headcount.shell.NewCompanyScreen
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
                model.known.firstOrNull { it.origin == serve.origin }?.name?.let { T(it, style = Hc.type.strong) }
                T(serve.origin, style = Hc.type.mono)
                T("Account ${serve.user}", style = Hc.type.small, color = c.ink2)
                // No company of this server is theirs: they are told so, and not shown into a workspace with nothing in it.
                if (serve.companies.isEmpty()) {
                    T(NewCompany.NONE, style = Hc.type.strong)
                    T(NewCompany.none(serve.origin, serve.mayAdd), style = Hc.type.small, color = c.ink2, lines = 8)
                    if (serve.mayAdd) Button("Add a company", Modifier.fillMaxWidth(), primary = true, enabled = !model.busy) { adding = model.firstCompany() }
                    Button(if (model.busy) "Looking…" else "Try again", Modifier.fillMaxWidth(), primary = !serve.mayAdd, enabled = !model.busy) { scope.launch { model.tryAgain() } }
                }
                serve.companies.forEach { entry -> Button("Open ${entry.name}", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.openCompany(entry) } } }
                Button("Sign out", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.signOut() } }
                // Going to another server leaves this sign-in as it is, to come back to.
                Button("Another server", Modifier.fillMaxWidth(), enabled = !model.busy) { model.forgetServe() }
            }
            // Serve found: who are you.
            serve is AppModel.Serve.Found -> {
                T("SIGN IN", style = Hc.type.heading, color = c.ink3)
                Row(Modifier.fillMaxWidth().tap(label = "Change address") { model.forgetServe() }, verticalAlignment = Alignment.CenterVertically) {
                    T(serve.origin, Modifier.weight(1f), Hc.type.mono)
                    T("Change", style = Hc.type.small, color = c.accent)
                }
                // The last sign-in here ended because another server answered for it. It is said until someone signs in again, also after a restart.
                // No password is taken for it until the person says they found out that it is the server they mean.
                var foundOut by remember(serve.origin) { mutableStateOf(false) }
                val strayed = model.known.firstOrNull { it.origin == serve.origin }?.strayed == true
                if (strayed) Callout(Tone.Failed) { T("The server at this address was not the one you signed in to. Find out from whoever runs it what changed before you sign in again.", lines = 6) }
                if (strayed && !foundOut) Button("I found out: it is the server I mean", Modifier.fillMaxWidth(), enabled = !model.busy) { foundOut = true }
                else {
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
            }
            // Where is Serve.
            else -> {
                // The servers this phone knows, each with the companies to open there or its sign-in.
                if (model.known.isNotEmpty()) {
                    T("YOUR SERVERS", style = Hc.type.heading, color = c.ink3)
                    for (one in model.known) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T(one.label, style = Hc.type.strong)
                                T(if (one.user == null) "${one.host} · not signed in" else one.host, style = Hc.type.small, color = c.ink2)
                            }
                            T("Forget", Modifier.heightIn(min = Dim.touch).tap(label = "Forget ${one.label}") { if (!model.busy) scope.launch { model.forget(one) } }.padding(start = 12.dp), Hc.type.small, c.accent)
                        }
                        // Signed in with no company there: its page says so, and what can be done about it.
                        for (door in model.doorsOf(one)) Button(door.company?.let { "Open ${it.name}" } ?: if (door.signedIn) "Look again" else "Sign in", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.goTo(door) } }
                    }
                    Line()
                }
                T(if (model.known.isEmpty()) "YOUR SERVE" else "ANOTHER SERVER", style = Hc.type.heading, color = c.ink3)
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
