package io.github.turkeyman.headcount

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.sample.SampleCompany
import io.github.turkeyman.headcount.core.serve.CompanyEntry
import io.github.turkeyman.headcount.core.serve.ServeAddress
import io.github.turkeyman.headcount.core.serve.ServeClient
import io.github.turkeyman.headcount.core.serve.ServeSession
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import io.github.turkeyman.headcount.core.serve.SignInFailed
import io.github.turkeyman.headcount.core.serve.SignInRequired
import io.github.turkeyman.headcount.connect.KeystoreCredentialStore
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * What the app is connected to, held across rotation: the company that is open, or how far connecting to a Serve
 * has got. The interface draws from this and calls it; the work itself is the core's.
 */
class AppModel(application: Application) : AndroidViewModel(application) {
    /** How far connecting to a Serve has got. */
    sealed interface Serve {
        data object None : Serve
        data class Found(val origin: String, val bootstrapped: Boolean, val rememberAllowed: Boolean) : Serve
        data class SignedIn(val origin: String, val user: String, val companies: List<CompanyEntry>) : Serve
    }

    private val preferences = application.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val credentials = KeystoreCredentialStore(application)
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private var session: ServeSession? = null

    var company by mutableStateOf<Company?>(null); private set
    var serve by mutableStateOf<Serve>(Serve.None); private set
    var busy by mutableStateOf(false); private set
    /** Why the last thing asked for did not happen, in words for the person. */
    var error by mutableStateOf<String?>(null); private set
    var theme by mutableStateOf(preferences.getString("theme", "system") ?: "system"); private set
    val lastAddress: String get() = preferences.getString("address", "") ?: ""

    init {
        // The sample company comes back if it was what was open; a Serve is asked for again.
        if (preferences.getBoolean("sample", false)) company = SampleCompany()
    }

    fun chooseTheme(name: String) { theme = name; preferences.edit().putString("theme", name).apply() }

    fun openSample() { company = SampleCompany(); preferences.edit().putBoolean("sample", true).apply() }

    fun leaveCompany() { company = null; preferences.edit().putBoolean("sample", false).apply() }

    fun forgetServe() { session = null; serve = Serve.None; error = null }

    /** Looks for a Serve at what was typed. A remembered sign-in for it is taken up at once. */
    suspend fun findServe(typed: String) = attempt {
        val origin = ServeAddress.parse(typed)
        val found = ServeSession(origin, http, credentials) { serve = Serve.None }
        val status = found.status()
        session = found
        preferences.edit().putString("address", origin).apply()
        serve = Serve.Found(origin, status.bootstrapped, status.rememberAllowed)
        if (found.signedIn) try { serve = signedIn(found) } catch (_: SignInRequired) {}
    }

    /** True when signed in. */
    suspend fun signIn(login: String, password: String, remember: Boolean): Boolean = attempt {
        val held = session ?: return@attempt
        held.signIn(login, password, remember)
        serve = signedIn(held)
    }

    suspend fun signOut() = attempt {
        session?.signOut()
        forgetServe()
    }

    private suspend fun signedIn(session: ServeSession): Serve.SignedIn {
        val client = ServeClient(session)
        return Serve.SignedIn(session.origin, client.user(), client.companies())
    }

    /** Runs one thing asked for, showing that it is under way and, if it fails, why. True when it worked. */
    private suspend fun attempt(run: suspend () -> Unit): Boolean {
        if (busy) return false
        busy = true; error = null
        return try { run(); true }
        catch (e: ServeAddress.Invalid) { error = e.message; false }
        catch (e: SignInFailed) { error = e.message + (e.retryAfterSeconds?.let { " Try again in $it s." } ?: ""); false }
        catch (e: ServeUnavailable) { error = e.message; false }
        catch (e: SignInRequired) { error = "Sign in again."; false }
        finally { busy = false }
    }
}
