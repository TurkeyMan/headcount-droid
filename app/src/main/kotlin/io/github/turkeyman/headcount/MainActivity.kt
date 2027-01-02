package io.github.turkeyman.headcount

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.turkeyman.headcount.connect.ConnectScreen
import io.github.turkeyman.headcount.shell.Shell
import io.github.turkeyman.headcount.theme.HeadcountTheme
import io.github.turkeyman.headcount.theme.Midnight
import io.github.turkeyman.headcount.theme.Slate

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val dark = when (model.theme) { "slate" -> false; "midnight" -> true; else -> isSystemInDarkTheme() }
            // The app draws under the system bars. The status bar sits on the panel, so its icons follow the scheme;
            // the navigation bar sits on the dark bar in every scheme.
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                )
            }
            HeadcountTheme(if (dark) Midnight else Slate) {
                val company = model.company
                if (company == null) ConnectScreen(model)
                else {
                    // What was typed and not sent the last time the app was open is there again.
                    val unsent = model.unsent
                    val workspace = rememberSaveable(company, saver = Workspace.saver(unsent)) { Workspace(unsent = unsent) }
                    Shell(company, workspace, model.theme, model::chooseTheme, model.doors, { door -> lifecycleScope.launch { model.goTo(door) } }, model::signInAgain, model.error,
                        server = model.serverName, onServer = if (company.isSample) null else model::forgetServe, newCompany = if (model.mayAddCompany) model::newCompany else null, onMade = { made -> lifecycleScope.launch { model.openMade(made) } }, onLeave = model::leaveCompany)
                }
            }
        }
    }
}
