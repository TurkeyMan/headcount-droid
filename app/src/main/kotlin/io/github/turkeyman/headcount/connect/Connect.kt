// Before a company is open: where is Serve, then who are you. Or the sample company, which needs neither.
package io.github.turkeyman.headcount.connect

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

        when {
            // Signed in: live company data is the next piece of work, and the screen says so where it would be.
            serve is AppModel.Serve.SignedIn -> {
                T("SIGNED IN", style = Hc.type.heading, color = c.ink3)
                T(serve.origin, style = Hc.type.mono)
                Callout(Tone.Working) {
                    T(if (serve.companies.isEmpty()) "This Serve has one company." else "Companies you can open: " + serve.companies.joinToString(", ") { it.name }, lines = 4)
                    T("Account ${serve.user}", style = Hc.type.small, color = c.ink2)
                }
                Callout(Tone.Waiting) { T("Live company data is not built into this app yet. Sign-in, renewal and the company list work; the screens still run on the sample company.", lines = 5) }
                Button("Sign out", Modifier.fillMaxWidth(), enabled = !model.busy) { scope.launch { model.signOut() } }
            }
            // Serve found: who are you.
            serve is AppModel.Serve.Found -> {
                T("SIGN IN", style = Hc.type.heading, color = c.ink3)
                Row(Modifier.fillMaxWidth().tap(label = "Change address") { model.forgetServe() }, verticalAlignment = Alignment.CenterVertically) {
                    T(serve.origin, Modifier.weight(1f), Hc.type.mono)
                    T("Change", style = Hc.type.small, color = c.accent)
                }
                if (!serve.bootstrapped) Callout(Tone.Waiting) { T("This Serve has no user yet. Create the first one in a browser on the Serve itself.", lines = 3) }
                Field(login, { login = it }, "Username or email", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
                Field(password, { password = it }, "Password", keyboard = KeyboardOptions(keyboardType = KeyboardType.Password), visual = PasswordVisualTransformation())
                if (serve.rememberAllowed) Row(Modifier.fillMaxWidth().heightIn(min = Dim.touch).tap { remember = !remember }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp).border(Dim.line, c.lineStrong, Shape).background(if (remember) c.selected else c.raised, Shape), contentAlignment = Alignment.Center) {
                        if (remember) Icon("check", c.selectedInk, size = 16.dp)
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        T("Remember me on this phone")
                        T("Kept in the phone's keystore until you sign out", style = Hc.type.small, color = c.ink2)
                    }
                }
                Button(if (model.busy) "Signing in…" else "Sign in", Modifier.fillMaxWidth(), primary = true, enabled = !model.busy && login.isNotBlank() && password.isNotEmpty()) {
                    scope.launch { if (model.signIn(login.trim(), password, remember)) password = "" }
                }
            }
            // Where is Serve.
            else -> {
                T("YOUR SERVE", style = Hc.type.heading, color = c.ink3)
                Field(address, { address = it }, "Address", hint = "serve.example.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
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
