// The servers this device knows, each with what was last learnt of it, kept between runs. No credential is kept here.
package io.github.turkeyman.headcount.core.serve

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * A server the person has gone to, by the address they gave for it. [published] and [elsewhere] are how that address
 * was found, see [ServeAddress.Found]. The rest is what the server said when last signed in to: which server it is,
 * what it is called, the account, and the companies that account may open. Signed out, [user] is null and no company
 * is listed.
 *
 * [original] is true of the server the device was set up with: the first it knew, when it knew no other. It stays that
 * one. No other becomes it by being gone to, by where it stands in the list, or by the original being forgotten.
 *
 * [named] is true once the server at the address has said which server it is, or something there has answered as
 * another than the one signed in to; it stays true. [strayed] is true from when a sign-in ended because another server
 * answered for it until someone is signed in there again, so that the warning is there after a restart too.
 */
@Serializable
data class SavedServer(
    val origin: String,
    val published: Boolean = false,
    val elsewhere: Boolean = false,
    @SerialName("server_id") val serverId: String? = null,
    val name: String? = null,
    val user: String? = null,
    val companies: List<CompanyEntry> = emptyList(),
    val original: Boolean = false,
    val named: Boolean = false,
    val strayed: Boolean = false,
) {
    /** The address without its scheme. */
    val host: String get() = origin.substringAfter("://")
    /** What to call it: its own name, or its address where it has none. */
    val label: String get() = name ?: host
    val found: ServeAddress.Found get() = ServeAddress.Found(origin, published, elsewhere)
}

/**
 * Somewhere the person can go from where they are: [company] on the server at [origin], called [server]. With no
 * company it is the server itself: its sign-in, or where [signedIn] its page, which says that the person has no company
 * there. [here] is true of the server whose company is open, and [several] where the device knows more than one server.
 */
data class Door(val origin: String, val server: String, val company: CompanyEntry?, val here: Boolean = false, val several: Boolean = false, val signedIn: Boolean = false) {
    /** What the way there is called, from inside a company. With several servers each company says which one it is on: two may be called the same. */
    val says: String get() = when {
        company == null -> if (signedIn) "Go to $server" else "Sign in to $server"
        several -> "Switch to ${company.name} on $server"
        else -> "Switch to ${company.name}"
    }
}

/** Whether [this] is the company [other] was: by what it is known by for good where both say, and by its ID otherwise. */
fun CompanyEntry.isStill(other: CompanyEntry): Boolean = if (uid != null && other.uid != null) uid == other.uid else id == other.id

/** [notes] is where the list is kept. It is read once, when this is made; what cannot be read is no list. */
class Servers(private val notes: Notebook) {
    private val listed = ListSerializer(SavedServer.serializer())

    var all: List<SavedServer> = (try { notes.read()?.let { json.decodeFromString(listed, it) } } catch (_: Exception) { null }).orEmpty().distinctBy { it.origin }
        private set

    fun of(origin: String): SavedServer? = all.firstOrNull { it.origin == origin }

    /** The person gave an address and a server was looked for there. What is known of one already there is kept. */
    fun found(at: ServeAddress.Found) = put(of(at.origin)?.copy(published = at.published, elsewhere = at.elsewhere) ?: SavedServer(at.origin, at.published, at.elsewhere, original = all.isEmpty()))

    /**
     * Where a sign-in at [origin] is kept between runs, given [kept], the device's safe storage. The server the device
     * was set up with is remembered as it was when it was the only one, whether or not it says which server it is. Any
     * other is remembered only where it says so, see [NamedOnly]; and so is every one once the original is forgotten.
     *
     * The original is remembered without saying so only while nothing at its address ever has. Once it has said which
     * server it is, one there that does not is no longer the server the device was set up with. Which of the two rules
     * holds is asked each time something is kept or taken up, as it can change while the app runs.
     */
    fun keeps(origin: String, kept: CredentialStore): CredentialStore = object : CredentialStore {
        private val named = NamedOnly(kept)
        private fun now() = if (of(origin)?.let { it.original && !it.named } == true) kept else named
        override fun load(origin: String) = now().load(origin)
        override fun save(origin: String, credentials: Credentials) = now().save(origin, credentials)
        override fun clear(origin: String) = kept.clear(origin)
    }

    /**
     * A sign-in at [origin] ended because what answered was not the server signed in to: another, one that no longer
     * says which it is, or one that says so where the server signed in to could not.
     */
    fun strayed(origin: String) { of(origin)?.let { put(it.copy(user = null, companies = emptyList(), named = true, strayed = true)) } }

    /** What the server at [origin] said to someone signed in. */
    fun signedIn(origin: String, server: ServerSaid?, user: String, companies: List<CompanyEntry>) =
        (of(origin) ?: SavedServer(origin, original = all.isEmpty())).let { put(it.copy(serverId = server?.id, name = server?.name, user = user, companies = companies, named = it.named || server != null, strayed = false)) }

    /** The companies the account signed in at [origin] may open have changed. */
    fun companies(origin: String, companies: List<CompanyEntry>) { of(origin)?.takeIf { it.user != null }?.let { put(it.copy(companies = companies)) } }

    /** Nobody is signed in at [origin] any more. The server stays known, to sign in to again. */
    fun signedOut(origin: String) { of(origin)?.let { put(it.copy(user = null, companies = emptyList())) } }

    fun remove(origin: String) { all = all.filter { it.origin != origin }; write() }

    /** What [one] is called among the others: by the name it gives itself where no other goes by the same, else by its address. */
    fun said(one: SavedServer): String = if (all.count { it.label == one.label } > 1) one.host else one.label

    /**
     * Where the person can go. [selected] is the address of the server whose company is open and [open] that company's
     * ID; both are null where none is. The selected server's other companies come first. A server nobody is signed in
     * to, or with no company for the person, has one door, to itself; the selected one has none, since what to do
     * there is offered by itself.
     *
     * The companies are those each server listed when last signed in to. Nothing is asked of a server to list them: a
     * company is opened only after its server, asked then, still has it for the person.
     */
    fun doors(selected: String?, open: String?): List<Door> = all.sortedBy { it.origin != selected }.flatMap { one ->
        val here = one.origin == selected
        val several = all.size > 1
        when {
            one.user != null && one.companies.isNotEmpty() -> one.companies.filter { !here || it.id != open }.map { Door(one.origin, said(one), it, here, several) }
            here -> emptyList()
            else -> listOf(Door(one.origin, said(one), null, several = several, signedIn = one.user != null))
        }
    }

    private fun put(one: SavedServer) {
        all = if (of(one.origin) == null) all + one else all.map { if (it.origin == one.origin) one else it }
        write()
    }

    // A list that cannot be kept is still there while the app stays open.
    private fun write() { try { notes.write(json.encodeToString(listed, all)) } catch (_: Exception) {} }
}
