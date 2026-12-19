package io.github.turkeyman.headcount.core.serve

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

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
}
