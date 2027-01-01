package io.github.turkeyman.headcount

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import io.github.turkeyman.headcount.core.Company
import io.github.turkeyman.headcount.core.FolderShelf
import io.github.turkeyman.headcount.core.Unsent
import io.github.turkeyman.headcount.core.sample.SampleCompany
import io.github.turkeyman.headcount.core.serve.CompanyEntry
import io.github.turkeyman.headcount.core.serve.NewCompany
import io.github.turkeyman.headcount.core.serve.ServerCompanies
import io.github.turkeyman.headcount.core.serve.ServeAddress
import io.github.turkeyman.headcount.core.serve.LiveCompany
import io.github.turkeyman.headcount.core.serve.Notebook
import io.github.turkeyman.headcount.core.serve.ServeClient
import io.github.turkeyman.headcount.core.serve.ServeRefused
import io.github.turkeyman.headcount.core.serve.ServeSession
import io.github.turkeyman.headcount.core.serve.ServeUnavailable
import io.github.turkeyman.headcount.core.serve.SignInFailed
import io.github.turkeyman.headcount.core.serve.SignInRequired
import io.github.turkeyman.headcount.connect.KeystoreCredentialStore
import okhttp3.OkHttpClient
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * What the app is connected to, held across rotation: the company that is open, or how far connecting to a Serve
 * has got. The interface draws from this and calls it; the work itself is the core's.
 */
class AppModel(application: Application) : AndroidViewModel(application) {
    /** How far connecting to a Serve has got. */
    sealed interface Serve {
        data object None : Serve
        /** [noUsers] says what to do where the Serve has no users yet, and so nobody to sign in as. */
        data class Found(val origin: String, val noUsers: String? = null) : Serve
        /**
         * [companies] are those the person may open. With none, [mayAdd] is whether they may add one to the server, and
         * [username] what they sign in with, to be called by in it.
         */
        data class SignedIn(val origin: String, val user: String, val companies: List<CompanyEntry>, val mayAdd: Boolean = false, val username: String = "") : Serve
    }

    private val preferences = application.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val credentials = KeystoreCredentialStore(application)
    // A redirect is refused: a credential is sent only to the Serve that was signed in to, and Serve's API sends none.
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
        // Serve lists where a person is signed in by what the client calls itself, so the app says what it is and on what.
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", "Headcount for Android on ${android.os.Build.MODEL}").build()) }
        .build()
    private var session: ServeSession? = null
    private var client: ServeClient? = null
    private var live: CoroutineScope? = null

    var company by mutableStateOf<Company?>(null); private set
    /**
     * What the reader typed and did not send in the company that is open, kept on this device. The sample company has its
     * own, so that this can be tried there. Pictures waiting to go with it are too large for the preferences: their data
     * is kept as files, in a folder for each place the text is kept apart for.
     */
    var unsent: Unsent = Unsent(); private set
    private val shelves = File(application.filesDir, "unsent")
    private fun unsentAt(key: String) = Unsent(object : Notebook {
        override fun read() = preferences.getString(key, null)
        override fun write(text: String) { preferences.edit().putString(key, text).apply() }
    }, FolderShelf(File(shelves, URLEncoder.encode(key, "UTF-8"))))
    var serve by mutableStateOf<Serve>(Serve.None); private set
    var busy by mutableStateOf(false); private set
    /** Why the last thing asked for did not happen, in words for the person. */
    var error by mutableStateOf<String?>(null); private set
    /** Something to know that is not a failure, such as a sign-in that will not be remembered. */
    var note by mutableStateOf<String?>(null); private set
    /** When sign-in may be tried again, in the clock's milliseconds; a Serve that throttles answers no sooner. */
    var signInFrom by mutableStateOf(0L); private set
    var theme by mutableStateOf(preferences.getString("theme", "system") ?: "system"); private set
    val lastAddress: String get() = preferences.getString("address", "") ?: ""

    init {
        // The sample company comes back if it was what was open; a Serve is asked for again.
        if (preferences.getBoolean("sample", false)) { unsent = unsentAt("unsent:sample"); company = SampleCompany() }
        if (lastAddress.isNotEmpty()) viewModelScope.launch { findServe(lastAddress) }
    }

    fun chooseTheme(name: String) { theme = name; preferences.edit().putString("theme", name).apply() }

    fun openSample() { leaveCompany(); unsent = unsentAt("unsent:sample"); company = SampleCompany(); preferences.edit().putBoolean("sample", true).apply() }

    fun leaveCompany() { mayAddCompany = false; company = null; live?.cancel(); live = null; preferences.edit().putBoolean("sample", false).remove("company").apply() }

    /** Opens a company of the Serve signed in to. */
    suspend fun openCompany(entry: CompanyEntry) = attempt { open(entry) }

    /** The id of the company of a Serve that is open, to tell it from the others. */
    private var openId by mutableStateOf<String?>(null)

    /** The other companies the signed-in person may open, to go to without signing out. */
    val others: List<CompanyEntry> get() = if (company?.isSample != false) emptyList() else (serve as? Serve.SignedIn)?.companies.orEmpty().filter { it.id != openId }

    /** Whether the person may add a company to the Serve whose company is open, as it said when the company was opened. */
    var mayAddCompany by mutableStateOf(false); private set

    private fun companies(of: ServeClient) = ServerCompanies({ of.companies() }, { path, body -> of.ask(path, body) })

    /** The form that adds a company to the Serve, for the person as they are called in the company that is open. */
    fun newCompany(): NewCompany? = client?.let { of -> company?.takeIf { !it.isSample }?.let { NewCompany(companies(of), it.me.handle) } }

    /** The form that adds a company for someone signed in who has none yet, and is its first person. */
    fun firstCompany(): NewCompany? = client?.let { of -> (serve as? Serve.SignedIn)?.let { NewCompany(companies(of), it.username, first = true) } }

    /** Reads again what the signed-in person may open: they may have been given a company meanwhile. */
    suspend fun tryAgain() = attempt { session?.let { arrive(it) } }

    /** Opens a company that was added: it is among those the person may open from now on. */
    suspend fun openMade(made: NewCompany.Made) {
        (serve as? Serve.SignedIn)?.let { serve = it.copy(companies = made.companies) }
        switchTo(made.open)
    }

    /** Leaves the company that is open for another. The one left stays open until the other has been read, so a failure leaves things as they were. */
    suspend fun switchTo(entry: CompanyEntry) = attempt { val was = live; open(entry); was?.cancel() }

    private suspend fun open(entry: CompanyEntry) {
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        val held = session ?: throw SignInRequired()
        // What the reader has read is kept apart for each Serve, account and company.
        val key = "read:${held.origin}:${(serve as? Serve.SignedIn)?.user}:${entry.id}"
        val notes = object : Notebook {
            override fun read() = preferences.getString(key, null)
            override fun write(text: String) { preferences.edit().putString(key, text).apply() }
        }
        val typed = "unsent:${held.origin}:${(serve as? Serve.SignedIn)?.user}:${entry.id}"
        val opened = try { LiveCompany.open(client ?: throw SignInRequired(), entry, scope, notes = notes) } catch (e: Exception) { scope.cancel(); throw e }
        // Unsent text is kept apart in the same way, and is read before the company shows.
        unsent = unsentAt(typed)
        company = opened
        live = scope
        openId = entry.id
        // Whether another company can be added is asked as one opens, so that the settings know when they are opened.
        mayAddCompany = false
        client?.let { of -> scope.launch { mayAddCompany = companies(of).mayAdd() } }
        preferences.edit().putBoolean("sample", false).putString("company", entry.id).apply()
    }

    fun forgetServe() { session = null; client = null; serve = Serve.None; error = null; if (company?.isSample == false) leaveCompany() }

    /**
     * Takes what was typed as the address of a Serve and offers sign-in there. A name typed without a port is first
     * asked where its Serve is, as the web client at that name publishes it. The sign-in form does not wait on the Serve
     * itself: one open to the internet answers nobody but a sign-in, so the sign-in is what finds it. A remembered
     * sign-in for it is taken up at once; if the Serve cannot be reached, the sign-in form stays to try again. A Serve
     * that says meanwhile that it has no users is shown as that in place of the form.
     */
    suspend fun findServe(typed: String) = attempt {
        // A Serve that came of a bare name before still did: it is found again as it was, and reached with the same check.
        val was = preferences.getString("address", null)
        val located = if (typed == was && preferences.getBoolean("elsewhere", false)) ServeAddress.Found(ServeAddress.parse(typed), preferences.getBoolean("published", false), elsewhere = true) else ServeAddress.find(typed, ServeAddress.reader(http))
        val origin = located.origin
        val found = ServeSession(origin, ServeAddress.elsewhere(http, located), credentials) { viewModelScope.launch { ended(origin) } }
        session = found
        preferences.edit().putString("address", origin).putBoolean("published", located.published).putBoolean("elsewhere", located.elsewhere).apply()
        serve = Serve.Found(origin)
        if (found.signedIn) try { arrive(found) } catch (_: SignInRequired) {} else viewModelScope.launch { askUsers(found) }
    }

    /** Asks the Serve whether it has users yet, and says so where it has none and its sign-in form is still what is shown. */
    private suspend fun askUsers(of: ServeSession) {
        val words = of.noUsers()
        if (session === of && (serve as? Serve.Found)?.origin == of.origin) serve = Serve.Found(of.origin, words)
    }

    /** Asks again whether the Serve has its first user by now. */
    suspend fun usersAgain() = attempt { session?.let { askUsers(it) } }

    /** True when signed in. */
    suspend fun signIn(login: String, password: String, remember: Boolean): Boolean = attempt {
        val held = session ?: return@attempt
        held.signIn(login, password, remember)
        // Asking to be remembered is not refused where a Serve remembers no one: the sign-in just lasts for this run.
        note = "This Serve does not remember sign-ins. You stay signed in until the app is closed.".takeIf { remember && !held.isRemembered }
        arrive(held)
    }

    /** Reads who is signed in and what they may open. The company that was open comes back with the sign-in. */
    private suspend fun arrive(held: ServeSession) {
        val signed = signedIn(held)
        serve = signed
        preferences.getString("company", null)?.let { was ->
            if (company == null) signed.companies.firstOrNull { it.id == was }?.let { open(it) }
        }
    }

    /**
     * Leaves the company for the sign-in form of the same Serve, to sign in afresh. For when the company is no longer
     * current and waiting does not help: a Serve stays silent to a sign-in it has forgotten, which reads the same
     * as a Serve that cannot be reached. The company comes back once signed in.
     */
    /**
     * Serve has ended the sign-in: signed out elsewhere, revoked, or run out. The company is left for the sign-in form
     * of the same Serve, which says why, and comes back once signed in.
     */
    private fun ended(origin: String) {
        if (session?.origin != origin) return
        company = null; live?.cancel(); live = null; client = null
        serve = Serve.Found(origin)
        error = "This sign-in has ended. Sign in again."
    }
    fun signInAgain() {
        val held = session ?: return
        company = null; live?.cancel(); live = null
        held.forget(); client = null; error = null
        serve = Serve.Found(held.origin)
    }

    suspend fun signOut() = attempt {
        session?.signOut()
        forgetServe()
    }

    private suspend fun signedIn(session: ServeSession): Serve.SignedIn {
        val client = ServeClient(session)
        this.client = client
        val user = client.user()
        val may = client.companies()
        // One with no company is told so, and whether they may add one: see the connect screen.
        val mayAdd = may.isEmpty() && companies(client).mayAdd()
        return Serve.SignedIn(session.origin, user, may, mayAdd, if (mayAdd) client.username() else "")
    }

    /** Runs one thing asked for, showing that it is under way and, if it fails, why. True when it worked. */
    private suspend fun attempt(run: suspend () -> Unit): Boolean {
        if (busy) return false
        busy = true; error = null; note = null
        return try { run(); true }
        catch (e: ServeAddress.Invalid) { error = e.message; false }
        catch (e: SignInFailed) { e.retryAfterSeconds?.let { signInFrom = System.currentTimeMillis() + it * 1000 }; error = e.message; false }
        catch (e: ServeUnavailable) { error = e.message; false }
        catch (e: ServeRefused) { error = e.message; false }
        catch (e: SignInRequired) { error = "Sign in again."; false }
        finally { busy = false }
    }
}
