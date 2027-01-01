package io.github.turkeyman.headcount.core.serve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServersTest {
    private class Page(var text: String? = null) : Notebook {
        override fun read() = text
        override fun write(text: String) { this.text = text }
    }

    private val pc = "https://pc.example:4780"
    private val linux = "http://localhost:4790"
    private val acme = CompanyEntry("acme", "Acme", "u-1")
    private val bolt = CompanyEntry("bolt", "Bolt", "u-2")

    @Test fun `two servers with the same account and company IDs are kept apart, and are there again after a restart`() {
        val page = Page()
        val servers = Servers(page)
        servers.found(ServeAddress.Found(pc, published = true, elsewhere = true))
        servers.found(ServeAddress.Found(linux, published = false, elsewhere = false))
        servers.signedIn(pc, ServerSaid("s-1", "PC"), "7", listOf(acme, bolt))
        // The other has a company called the same, with the same ID, and the same account number.
        val twin = CompanyEntry("acme", "Acme", "u-9")
        servers.signedIn(linux, ServerSaid("s-2", "Linux"), "7", listOf(twin))

        val again = Servers(page)
        assertEquals(servers.all, again.all)
        assertEquals(listOf(SavedServer(pc, true, true, "s-1", "PC", "7", listOf(acme, bolt), original = true, named = true), SavedServer(linux, false, false, "s-2", "Linux", "7", listOf(twin), named = true)), again.all)
        assertEquals(ServeAddress.Found(pc, published = true, elsewhere = true), again.of(pc)?.found)
        // No credential is among what is kept.
        assertFalse(page.text!!.contains("token"))

        // From Acme on the PC: its other company first, then the other server's, which says where it is.
        val doors = again.doors(pc, "acme")
        assertEquals(listOf(Door(pc, "PC", bolt, here = true, several = true), Door(linux, "Linux", twin, several = true)), doors)
        assertEquals(listOf("Switch to Bolt on PC", "Switch to Acme on Linux"), doors.map { it.says })
        // From the other server, the same company ID there is the one left out.
        assertEquals(listOf(Door(pc, "PC", acme, several = true), Door(pc, "PC", bolt, several = true)), again.doors(linux, "acme"))
        // With no company open, every company of every server is a door.
        assertEquals(3, again.doors(null, null).size)
    }

    @Test fun `signing out of one server leaves the other as it was, and the one left stays known to sign in to again`() {
        val servers = Servers(Page())
        servers.signedIn(pc, ServerSaid("s-1", "PC"), "7", listOf(acme))
        servers.signedIn(linux, ServerSaid("s-2", "Linux"), "7", listOf(bolt))
        servers.signedOut(linux)
        assertEquals(SavedServer(pc, serverId = "s-1", name = "PC", user = "7", companies = listOf(acme), original = true, named = true), servers.of(pc))
        assertEquals(SavedServer(linux, serverId = "s-2", name = "Linux", named = true), servers.of(linux))
        assertEquals(listOf(Door(linux, "Linux", null, several = true)), servers.doors(pc, "acme"))
        assertEquals("Sign in to Linux", servers.doors(pc, "acme").single().says)
        // The server whose company is open offers signing in again by itself, so it has no door of its own.
        assertEquals(listOf(Door(pc, "PC", acme, several = true)), servers.doors(linux, null))
        // One the person is signed in to and has no company on keeps a door, to what it says of that.
        servers.signedIn(linux, ServerSaid("s-2", "Linux"), "7", emptyList())
        assertEquals(listOf(Door(linux, "Linux", null, several = true, signedIn = true)), servers.doors(pc, "acme"))
        assertEquals("Go to Linux", servers.doors(pc, "acme").single().says)
        assertEquals(listOf(Door(pc, "PC", acme, several = true)), servers.doors(linux, null))
        servers.signedOut(linux)
        // Companies given or taken away meanwhile are those of whoever is signed in, and of nobody where nobody is.
        servers.companies(pc, listOf(acme, bolt))
        servers.companies(linux, listOf(bolt))
        assertEquals(listOf(2, 0), listOf(servers.of(pc)!!.companies.size, servers.of(linux)!!.companies.size))
        servers.remove(linux)
        assertNull(servers.of(linux))
        assertEquals(1, servers.all.size)
        // With one server nothing needs saying of it.
        assertEquals(listOf("Switch to Bolt"), servers.doors(pc, "acme").map { it.says })
    }

    @Test fun `a server is called by its name, by its address where it has none, and by both where two are called the same`() {
        val servers = Servers(Page())
        servers.signedIn(pc, ServerSaid("s-1", "Work"), "7", listOf(acme))
        servers.signedIn(linux, ServerSaid("s-2", "Work"), "7", listOf(bolt))
        servers.signedIn("https://old.example", null, "3", listOf(CompanyEntry("acme", "Acme")))
        assertEquals(listOf("pc.example:4780", "localhost:4790", "old.example"), servers.all.map(servers::said))
        // Signing in at an address again takes what the server there says now: it may be another one.
        servers.signedIn(pc, ServerSaid("s-3"), "7", emptyList())
        assertEquals(SavedServer(pc, serverId = "s-3", user = "7", original = true, named = true), servers.of(pc))
        assertEquals(listOf("pc.example:4780", "Work", "old.example"), servers.all.map(servers::said))
        // Looking for a server at a known address keeps what is known of it.
        servers.found(ServeAddress.Found(linux, published = false, elsewhere = true))
        assertEquals(SavedServer(linux, false, true, "s-2", "Work", "7", listOf(bolt), named = true), servers.of(linux))
    }

    @Test fun `only the server the device was set up with is remembered without saying which it is, and no other takes its place`() {
        val page = Page()
        val store = MemoryCredentialStore()
        val old = Credentials("hc_sess_1", refreshToken = "hc_ref_1")
        val named = old.copy(serverId = "s-2")
        fun kept(servers: Servers, origin: String, credentials: Credentials): Credentials? { servers.keeps(origin, store).save(origin, credentials); return servers.keeps(origin, store).load(origin) }
        val servers = Servers(page)
        servers.found(ServeAddress.Found(pc, published = false, elsewhere = false))
        servers.found(ServeAddress.Found(linux, published = false, elsewhere = false))
        assertEquals(listOf(true, false), servers.all.map { it.original })
        // The original is remembered as it always was; one added beside it only where it says which server it is.
        assertEquals(listOf(old, null, named), listOf(kept(servers, pc, old), kept(servers, linux, old), kept(servers, linux, named)))
        // Going to the other, signing in and out, and a restart change nothing of which is which.
        servers.signedIn(linux, null, "7", listOf(acme))
        servers.signedOut(pc)
        servers.found(ServeAddress.Found(linux, published = false, elsewhere = true))
        assertEquals(listOf(true, false), Servers(page).all.map { it.original })
        // The original is forgotten. The one left is not taken for it, now or after a restart, nor is one added then.
        servers.remove(pc)
        for (now in listOf(servers, Servers(page))) {
            assertEquals(listOf(false), now.all.map { it.original })
            assertNull(kept(now, linux, old))
            // A sign-in left in the storage for its address without saying which server it was with is not taken up either.
            store.save(linux, old)
            assertNull(now.keeps(linux, store).load(linux))
            assertEquals(named, kept(now, linux, named))
        }
        val third = "https://third.example"
        servers.signedIn(third, null, "7", emptyList())
        servers.found(ServeAddress.Found(pc, published = false, elsewhere = false))
        assertEquals(listOf(false, false, false), Servers(page).all.map { it.original })
        assertEquals(listOf(null, null), listOf(kept(servers, third, old), kept(servers, pc, old)))
        // An address the device does not know is no original.
        assertNull(kept(servers, "https://alias.example", old))
        // Only a device that knows no server at all is set up anew by the next one.
        for (one in servers.all) servers.remove(one.origin)
        servers.found(ServeAddress.Found(third, published = false, elsewhere = false))
        assertEquals(listOf(SavedServer(third, original = true)), Servers(page).all)
    }

    @Test fun `the original is remembered without saying which server it is only until something at its address has, and a sign-in that strayed is warned of until the next`() {
        val page = Page()
        val store = MemoryCredentialStore()
        val old = Credentials("hc_sess_1", refreshToken = "hc_ref_1")
        val named = old.copy(serverId = "s-1")
        val servers = Servers(page)
        servers.found(ServeAddress.Found(pc, published = false, elsewhere = false))
        // The session of a server keeps what it was given to keep with for as long as the app runs.
        val kept = servers.keeps(pc, store)
        servers.signedIn(pc, null, "7", listOf(acme))
        kept.save(pc, old)
        assertEquals(old, kept.load(pc))
        // The server takes an ID: the sign-in ends, the next one says which server it is, and is kept as that.
        servers.strayed(pc)
        assertEquals(SavedServer(pc, original = true, named = true, strayed = true), Servers(page).of(pc))
        servers.signedIn(pc, ServerSaid("s-1", "PC"), "7", listOf(acme))
        assertEquals(listOf(true, false), Servers(page).of(pc)!!.let { listOf(it.named, it.strayed) })
        kept.save(pc, named)
        assertEquals(named, kept.load(pc))
        // What answers there later without saying which it is is not the server the phone was set up with: the
        // sign-in ends, the warning stands after a restart, and a sign-in to it is not kept, by the same session or a new one.
        servers.strayed(pc)
        for (now in listOf(kept, Servers(page).keeps(pc, store))) {
            store.save(pc, old)
            assertNull(now.load(pc))
            now.save(pc, old)
            assertNull(store.load(pc))
        }
        servers.signedIn(pc, null, "7", listOf(acme))
        assertEquals(SavedServer(pc, user = "7", companies = listOf(acme), original = true, named = true), Servers(page).of(pc))
        // One that strays before it ever said which it is counts the same: what answered did say.
        val other = Servers(Page())
        other.signedIn(pc, null, "7", listOf(acme))
        val held = other.keeps(pc, store)
        held.save(pc, old)
        assertEquals(old, held.load(pc))
        other.strayed(pc)
        assertNull(held.load(pc))
        // Clearing reaches what is kept whichever rule holds.
        store.save(pc, old)
        held.clear(pc)
        assertNull(store.load(pc))
    }

    @Test fun `a company is the one it was by what it is known by for good, and by its ID where either does not say`() {
        assertTrue(CompanyEntry("acme-ltd", "Acme Ltd", "u-1").isStill(acme))
        // Another company that took the ID is not it.
        assertFalse(CompanyEntry("acme", "Acme", "u-9").isStill(acme))
        assertTrue(CompanyEntry("acme", "Acme").isStill(acme))
        assertTrue(acme.isStill(CompanyEntry("acme", "")))
        assertFalse(CompanyEntry("bolt", "Acme").isStill(acme))
    }

    @Test fun `a list that cannot be read is no list, and one address is listed once`() {
        for (odd in listOf(null, "", "not json", "{}", """[{"name":"PC"}]""")) assertEquals("$odd", emptyList<SavedServer>(), Servers(Page(odd)).all)
        val twice = Servers(Page("""[{"origin":"$pc","name":"One"},{"origin":"$pc","name":"Two"},{"origin":"$linux","more":1}]"""))
        assertEquals(listOf(SavedServer(pc, name = "One"), SavedServer(linux)), twice.all)
    }
}
