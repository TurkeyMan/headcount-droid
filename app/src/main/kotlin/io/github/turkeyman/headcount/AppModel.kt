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
import io.github.turkeyman.headcount.core.serve.Door
import io.github.turkeyman.headcount.core.serve.SavedServer
import io.github.turkeyman.headcount.core.serve.Servers
import io.github.turkeyman.headcount.core.serve.isStill
import io.github.turkeyman.headcount.core.serve.KeptFor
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
        data class Found(val origin: String) : Serve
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
    private val servers = Servers(object : Notebook {
        override fun read() = preferences.getString("servers", null)
        override fun write(text: String) { preferences.edit().putString("servers", text).apply() }
    })
    /** The servers this phone knows, with what each said when last signed in to. */
    var known by mutableStateOf(servers.all); private set
    private fun learn(change: Servers.() -> Unit) { servers.change(); known = servers.all }

    // One session for each server gone to in this run, so that a sign-in lasts as long as the app does wherever the
    // person goes meanwhile. Only the server whose company is open is asked anything.
    private val sessions = mutableMapOf<String, Pair<ServeAddress.Found, ServeSession>>()
    private fun sessionAt(found: ServeAddress.Found): ServeSession {
        sessions[found.origin]?.takeIf { it.first == found }?.let { return it.second }
        val origin = found.origin
        // The sign-in to the server this phone was set up with is kept between runs as it was when that was the only
        // one. One to a server added beside it is kept only where the server says which server it is.
        val kept = servers.keeps(origin, credentials)
        return ServeSession(origin, ServeAddress.elsewhere(http, found), kept) { viewModelScope.launch { ended(origin) } }.also {
            sessions[origin] = found to it
            // A sign-in kept before the app noted whom one is for is not taken up. That is no word about the server: it is said once, as what it is.
            if (it.unheld) { learn { signedOut(origin) }; note = "This version keeps a sign-in for the person it was made for, which the one kept on this phone does not say. Sign in once more." }
        }
    }

    // The server the person is at: the one whose company is open, or whose sign-in or list of companies shows.
    private var session: ServeSession? = null
    private var client: ServeClient? = null
    private var live: CoroutineScope? = null
    /** The company to open once signed in to its server: one the person chose where they were not signed in. */
    private var wanted: Door? = null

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
        // A phone that knew one server before it could know several knows that one.
        if (known.isEmpty() && lastAddress.isNotEmpty()) learn { found(ServeAddress.Found(lastAddress, preferences.getBoolean("published", false), preferences.getBoolean("elsewhere", false))) }
        // A sign-in to a server beside the original that does not say which server it is ended with the last run.
        for (one in known) if (!one.original && one.user != null && one.serverId == null) learn { signedOut(one.origin) }
        if (lastAddress.isNotEmpty()) viewModelScope.launch { findServe(lastAddress) }
    }

    fun chooseTheme(name: String) { theme = name; preferences.edit().putString("theme", name).apply() }

    fun openSample() { leaveCompany(); unsent = unsentAt("unsent:sample"); company = SampleCompany(); preferences.edit().putBoolean("sample", true).apply() }

    fun leaveCompany() { close(); preferences.edit().putBoolean("sample", false).remove("company").apply() }

    /** The company that is open is open no longer. What the phone comes back to after a restart is left as it is. */
    private fun close() { mayAddCompany = false; company = null; live?.cancel(); live = null; openId = null }

    /** Opens a company of the Serve signed in to. */
    suspend fun openCompany(entry: CompanyEntry) = attempt { open(entry) }

    /** The id of the company of a Serve that is open, to tell it from the others. */
    private var openId by mutableStateOf<String?>(null)

    /**
     * Where the person can go from the company that is open without signing out: its server's other companies, then
     * those of the other servers this phone knows, and the sign-in of each of those nobody is signed in to.
     */
    val doors: List<Door> get() = if (company?.isSample != false) emptyList() else known.let { servers.doors(session?.origin, openId) }

    /** Every company of every server this phone knows, and the sign-in of each nobody is signed in to: for before a company is open. */
    fun doorsOf(server: SavedServer): List<Door> = servers.doors(null, null).filter { it.origin == server.origin }

    /** What the server of the open company is called among those this phone knows. With only one, nothing needs saying. */
    val serverName: String? get() = if (company?.isSample != false || known.size < 2) null else session?.origin?.let { at -> known.firstOrNull { it.origin == at }?.let(servers::said) }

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
        (serve as? Serve.SignedIn)?.let { serve = it.copy(companies = made.companies); learn { companies(it.origin, made.companies) } }
        attempt { val was = live; open(made.open); was?.cancel() }
    }

    /**
     * Goes through [door]: to another company, on this server or another this phone knows. The company that is open
     * stays open until the other has been read, so a failure leaves things as they were. Where nobody is signed in to
     * the other server, the company is left for that server's sign-in, and the one chosen opens once signed in. The
     * sign-in left behind stays, to come back to.
     */
    suspend fun goTo(door: Door) = attempt {
        val entry = door.company
        val saved = servers.of(door.origin) ?: return@attempt
        val held = if (door.origin == session?.origin) session ?: return@attempt else sessionAt(saved.found)
        if (entry != null && held.signedIn && company != null) {
            // What the person may open there is read again first: it may have changed since it was listed.
            val of = if (held === session) client ?: ServeClient(held) else ServeClient(held)
            val signed = try { signedIn(held, of) } catch (_: SignInRequired) { null }
            if (signed != null) {
                val target = signed.companies.firstOrNull { it.isStill(entry) }
                if (target == null) { error = "You can no longer open ${entry.name} on ${door.server}." } else {
                    val was = live
                    open(target, held, of)
                    serve = signed
                    was?.cancel()
                }
                return@attempt
            }
        }
        close()
        session = held; client = null
        wanted = door.takeIf { entry != null }
        serve = Serve.Found(held.origin)
        if (held.signedIn) { try { arrive(held) } catch (_: SignInRequired) {} }
        else if (entry != null) { note = "Sign in to ${door.server} to open ${entry.name}." }
    }

    /** Signs out of a server this phone knows and forgets it. Nothing else this phone keeps for it is touched. */
    suspend fun forget(server: SavedServer) = attempt {
        val held = sessionAt(server.found)
        if (held.signedIn) held.signOut()
        // Nothing kept for its address outlasts it, whatever it was kept by.
        credentials.clear(server.origin)
        sessions.remove(server.origin)
        learn { remove(server.origin) }
        if (lastAddress == server.origin) preferences.edit().remove("address").remove("published").remove("elsewhere").remove("company").remove("companyAt").apply()
        if (session === held) forgetServe()
    }

    /** Opens [entry] on the server [held] is with, as [of] asks it; they are then where the person is. */
    private suspend fun open(entry: CompanyEntry, held: ServeSession = session ?: throw SignInRequired(), of: ServeClient = client ?: throw SignInRequired()) {
        // What the reader has read is kept apart for each server, account and company.
        val whose = KeptFor.key(held.origin, of.server()?.id, of.user(), entry)
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        val key = "read:$whose"
        val notes = object : Notebook {
            override fun read() = preferences.getString(key, null)
            override fun write(text: String) { preferences.edit().putString(key, text).apply() }
        }
        val typed = "unsent:$whose"
        val opened = try { LiveCompany.open(of, entry, scope, notes = notes) } catch (e: Exception) { scope.cancel(); throw e }
        // Unsent text is kept apart in the same way, and is read before the company shows.
        unsent = unsentAt(typed)
        company = opened
        live = scope
        openId = entry.id
        session = held; client = of
        // Whether another company can be added is asked as one opens, so that the settings know when they are opened.
        // An answer that comes after the person has gone elsewhere says nothing of where they are now.
        mayAddCompany = false
        scope.launch { val may = companies(of).mayAdd(); if (live === scope) mayAddCompany = may }
        // The server and company that are open are the ones to come back to.
        val at = sessions[held.origin]?.first
        preferences.edit().putBoolean("sample", false).putString("company", entry.id).putString("companyAt", held.origin).putString("address", held.origin)
            .putBoolean("published", at?.published ?: false).putBoolean("elsewhere", at?.elsewhere ?: false).apply()
    }

    /** Leaves the server the person is at for the list of those this phone knows and the address of another. Its sign-in stays. */
    fun forgetServe() { session = null; client = null; wanted = null; serve = Serve.None; error = null; if (company?.isSample == false) leaveCompany() }

    /**
     * Takes what was typed as the address of a Serve and offers sign-in there. A name typed without a port is first
     * asked where its Serve is, as the web client at that name publishes it. Nothing is asked of the Serve itself: one
     * open to the internet answers nobody but a sign-in, so the sign-in is what finds it. A remembered sign-in for it
     * is taken up at once; if the Serve cannot be reached, the sign-in form stays to try again.
     */
    suspend fun findServe(typed: String) = attempt {
        // A Serve that came of a bare name before still did: it is found again as it was, and reached with the same check.
        val was = preferences.getString("address", null)
        val located = if (typed == was && preferences.getBoolean("elsewhere", false)) ServeAddress.Found(ServeAddress.parse(typed), preferences.getBoolean("published", false), elsewhere = true) else ServeAddress.find(typed, ServeAddress.reader(http))
        val origin = located.origin
        learn { found(located) }
        val found = sessionAt(located)
        session = found; client = null; wanted = null
        preferences.edit().putString("address", origin).putBoolean("published", located.published).putBoolean("elsewhere", located.elsewhere).apply()
        serve = Serve.Found(origin)
        if (found.signedIn) try { arrive(found) } catch (_: SignInRequired) {}
    }

    /** True when signed in. */
    suspend fun signIn(login: String, password: String, remember: Boolean): Boolean = attempt {
        val held = session ?: return@attempt
        val was = servers.of(held.origin)?.serverId
        held.signIn(login, password, remember)
        // Asking to be remembered is not refused where a Serve remembers no one: the sign-in just lasts for this run.
        note = when {
            // Nothing told which server would answer before the sign-in was sent; it is said once it is known.
            was != null && held.serverId != null && was != held.serverId -> "This is another server than the one that was at this address before. What the phone kept for that one is not shown here."
            !remember -> null
            servers.of(held.origin)?.original != true && held.serverId == null -> "This server is too old to say which server it is, so the sign-in to it is not kept. You stay signed in here until the app is closed."
            !held.isRemembered -> "This Serve does not remember sign-ins. You stay signed in until the app is closed."
            else -> null
        }
        arrive(held)
    }

    /** Reads who is signed in and what they may open. The company that was open comes back with the sign-in. */
    private suspend fun arrive(held: ServeSession) {
        val of = ServeClient(held)
        val signed = signedIn(held, of)
        // An answer that comes after the person has gone to another server says nothing of where they are now.
        if (session !== held) return
        client = of
        serve = signed
        // The company chosen on the way here opens; failing that, the one that was open on this server.
        val chosen = wanted?.takeIf { it.origin == held.origin }?.company
        wanted = null
        val was = preferences.getString("company", null)?.takeIf { preferences.getString("companyAt", held.origin) == held.origin }
        if (company == null) (signed.companies.firstOrNull { chosen != null && it.isStill(chosen) } ?: signed.companies.firstOrNull { chosen == null && it.id == was })?.let { open(it, held, of) }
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
        // One that ended because another server answered is warned of where its sign-in shows, until someone signs in there again.
        if (sessions[origin]?.second?.strayed == true) learn { strayed(origin) } else learn { signedOut(origin) }
        // A server the person is not at has only its sign-in to lose: where they are stays as it is.
        if (session?.origin != origin) return
        close(); client = null
        serve = Serve.Found(origin)
        error = if (session?.strayed == true) null else "This sign-in has ended. Sign in again."
    }
    fun signInAgain() {
        val held = session ?: return
        close()
        held.forget(); client = null; error = null
        learn { signedOut(held.origin) }
        serve = Serve.Found(held.origin)
    }

    /** Signs out of the server the person is at. The others this phone knows stay signed in. */
    suspend fun signOut() = attempt {
        session?.let { held -> held.signOut(); learn { signedOut(held.origin) } }
        forgetServe()
    }

    /** Reads who is signed in with [session] and what they may open, as [client] asks it, and notes it for the list of servers. */
    private suspend fun signedIn(session: ServeSession, client: ServeClient): Serve.SignedIn {
        val user = client.user()
        val may = client.companies()
        val server = client.server()
        learn { signedIn(session.origin, server, user, may) }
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
