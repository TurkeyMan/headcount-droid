package io.github.turkeyman.headcount.core.serve

/** A server that has no users yet. Nobody can sign in to it, so that is said in place of asking who they are, with what to do about it. */
object NoUsers {
    const val TITLE = "This server has no users yet"

    /**
     * What to do about the server at [origin]. [setup] is what it says of being set up from here: null from a server
     * from before any could be, which says nothing of it. A new server has its first user made only on its own
     * computer; one asked there that still refuses has a company already, and no sign-in to it. A phone reaches a
     * server on the computer it is plugged into as its own, and makes no first user itself: so one that offers to be set
     * up is said where to be set up, as one reached from elsewhere is.
     */
    fun says(origin: String, setup: Boolean?): String {
        if (setup == null) return "It is too old to make its first one here. Update the server."
        val at = try { java.net.URI(origin) } catch (_: Exception) { null }
        if (!setup && at?.host in OWN) return "It has a company already, so its first user is made from a terminal on its computer. Stop the server, then run: headcount auth-bootstrap"
        val port = at?.port?.takeIf { it > 0 }
        return "Its first user is made on the computer it runs on. Open " + if (port != null) "http://127.0.0.1:$port/app/ there." else "its page there, at http://127.0.0.1 and the port it runs on."
    }

    private val OWN = listOf("localhost", "127.0.0.1", "[::1]")
}
