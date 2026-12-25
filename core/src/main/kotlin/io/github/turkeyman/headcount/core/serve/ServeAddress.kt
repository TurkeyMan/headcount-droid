package io.github.turkeyman.headcount.core.serve

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Where a Serve is, as a person types it. The result is an origin alone: scheme, host and port, no path.
 *
 * A Serve is reached over HTTPS. Plain HTTP is taken only for this device itself, which is how a development Serve
 * bound to loopback is reached: `adb reverse tcp:PORT tcp:PORT` makes the computer's port the device's own. Serve
 * answers only to the host names it is bound to, so the emulator's 10.0.2.2 would be refused anyway. Nothing else is
 * ever sent in the clear, because sign-in sends a password.
 */
object ServeAddress {
    /** Hosts a development Serve is reached at without TLS. */
    val CLEARTEXT_HOSTS = setOf("localhost", "127.0.0.1")

    class Invalid(message: String) : Exception(message)

    /** Throws [Invalid] with words fit to show the person. */
    fun parse(typed: String): String {
        val text = typed.trim().trimEnd('/')
        if (text.isEmpty()) throw Invalid("Enter the address of your Serve.")
        val host = text.substringAfter("://").substringBefore('/').substringBefore(':')
        val withScheme = if ("://" in text) text else (if (host in CLEARTEXT_HOSTS) "http://" else "https://") + text
        val url = withScheme.toHttpUrlOrNull() ?: throw Invalid("That is not an address.")
        if (url.encodedPath != "/" || url.query != null || url.username.isNotEmpty()) throw Invalid("Enter the address alone, without a path.")
        if (!url.isHttps && url.host !in CLEARTEXT_HOSTS) throw Invalid("Serve must be reached over https.")
        val defaultPort = if (url.isHttps) 443 else 80
        return "${url.scheme}://${url.host}" + if (url.port == defaultPort) "" else ":${url.port}"
    }

    /**
     * The Serve that was found. [published] says its address was given by the name typed and is not what the person
     * typed. [elsewhere] says it came of a bare name on the network, whether the name published an address or is itself
     * the Serve: such a Serve may never turn out to be this device, and is reached through [ServeAddress.elsewhere].
     * It is false only for an address the person typed in full, or one that names this device.
     */
    data class Found(val origin: String, val published: Boolean, val elsewhere: Boolean)

    /**
     * The Serve a person means by what they typed. A Serve open to the internet answers on a port of its own, beside the
     * web client that people know the name of. The web client says where its Serve is, in a small file beside its pages,
     * so the name alone is enough: a bare name is asked for that file through [published], and the address it gives is
     * the Serve.
     *
     * Only a bare name is asked. An address typed with a scheme or a port says where to go, and is kept as typed even
     * where its port is the usual one; so is one on this device. Where the name publishes nothing, or does not answer,
     * the name itself is the Serve: one behind a proxy on the usual port is reached so.
     *
     * What is published must be an https address elsewhere than this device, or it is not believed: a name on the network
     * may never lead a sign-in to the device's own loopback or into the clear. Here that is checked of the address as
     * written. A name can also be made to resolve to this device, which only shows when it is connected to: whoever
     * connects to what a bare name led to, the name itself included, uses [elsewhere], which refuses it then.
     */
    suspend fun find(typed: String, published: suspend (origin: String) -> String?): Found {
        val origin = parse(typed)
        if (!isBareName(typed)) return Found(origin, published = false, elsewhere = false)
        // From here on a name on the network was typed and nothing more. Whatever it leads to, it may not be this device.
        val itself = Found(origin, published = false, elsewhere = true)
        val said = try { published(origin) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } ?: return itself
        val found = try { parse(said) } catch (_: Invalid) { return itself }
        val host = found.toHttpUrlOrNull()?.host ?: return itself
        return if (found.startsWith("https://") && !namesThisDevice(host)) Found(found, published = true, elsewhere = true) else itself
    }

    /** Whether what was typed is a name and nothing more: no scheme and no port. A name of this device is not one to ask. */
    private fun isBareName(typed: String): Boolean {
        val text = typed.trim().trimEnd('/')
        if ("://" in text) return false
        val authority = text.substringBefore('/')
        return !PORT.containsMatchIn(authority) && !namesThisDevice(authority)
    }
    private val PORT = Regex(":\\d*$")
    private val LITERAL = Regex("^[0-9.]+$|:")

    /** Whether a host, as written, is this device: its name, or an address of its loopback or of no interface in particular. */
    private fun namesThisDevice(host: String): Boolean {
        val name = host.lowercase().trim('[', ']').trimEnd('.')
        if (name == "localhost" || name.endsWith(".localhost")) return true
        // An address written out is read without asking the network anything.
        return LITERAL.containsMatchIn(name) && try { isThisDevice(java.net.InetAddress.getByName(name)) } catch (_: Exception) { true }
    }

    /** Whether an address is this device's own loopback, or stands for every interface of it. */
    fun isThisDevice(address: java.net.InetAddress): Boolean = address.isLoopbackAddress || address.isAnyLocalAddress

    /**
     * The client to reach a found Serve with. For one that came of a bare name on the network, whether the name
     * published its address or is itself the Serve, names are resolved through a check that refuses any that leads to
     * this device, so the sign-in is not sent there whatever the name was made to resolve to. An address the person
     * typed in full is reached as it is, this device included.
     */
    fun elsewhere(http: OkHttpClient, found: Found): OkHttpClient = if (found.elsewhere) http.newBuilder().dns(NotThisDevice(http.dns)).build() else http

    /** Resolves names as [resolve] does, and refuses one with any address on this device. */
    class NotThisDevice(private val resolve: okhttp3.Dns) : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
            val addresses = resolve.lookup(hostname)
            if (addresses.any { isThisDevice(it) }) throw java.net.UnknownHostException("$hostname leads to this device, which a published address may not")
            return addresses
        }
    }
    /** How long a name is given to say where its Serve is. */
    private const val PUBLISHED_SECONDS = 8L

    /**
     * Reads what a name publishes about its Serve: the "address" in `/app/server.json`. It sends no credential, follows
     * no redirect and gives up after a few seconds. Null where there is no such file, or nothing of the kind in it.
     */
    fun reader(http: OkHttpClient): suspend (String) -> String? {
        val plain = http.newBuilder().followRedirects(false).followSslRedirects(false).callTimeout(PUBLISHED_SECONDS, TimeUnit.SECONDS).build()
        return { origin ->
            val reply = plain.newCall(Request.Builder().url("$origin/app/server.json").build()).await()
            if (!reply.ok) null else ((json.parseToJsonElement(reply.body) as? JsonObject)?.get("address") as? JsonPrimitive)?.takeIf { it.isString }?.content
        }
    }
}
