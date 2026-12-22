package io.solidping.app

import java.net.URI
import java.net.URISyntaxException

/** The address of a SolidPing server, and what belongs to it. */
object ServerUrl {
    const val DEFAULT = "https://solidping.io"

    /**
     * The origin of what the user typed, or null when it is not an address. https unless they typed
     * http://, and only the origin: the dashboard, the API and the sign-in all live under it.
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val uri = try {
            URI(if ("://" in text) text else "https://$text")
        } catch (_: URISyntaxException) {
            return null
        }
        return origin(uri)
    }

    /** True when [url] is on [server], the only site the web view shows. */
    fun isSameOrigin(server: String, url: String): Boolean = try {
        origin(URI(url)) == server
    } catch (_: URISyntaxException) {
        false
    }

    /**
     * Where a notification may send the web view. A push names a page of its own server, as a path or
     * a full address; anything else opens the dashboard, never a page of the sender's choosing.
     */
    fun page(server: String, target: String?): String = when {
        target.isNullOrBlank() -> dashboard(server)
        target.startsWith("/") && !target.startsWith("//") && isSameOrigin(server, server + target) -> server + target
        isSameOrigin(server, target) -> target
        else -> dashboard(server)
    }

    fun dashboard(server: String) = "$server/d/"

    private fun origin(uri: URI): String? {
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        // A user part ("https://solidping.io@acme.com") only serves to mislead.
        if (host.isNullOrEmpty() || uri.userInfo != null) return null
        val defaultPort = when (scheme) {
            "https" -> 443
            "http" -> 80
            else -> return null
        }
        return if (uri.port == -1 || uri.port == defaultPort) "$scheme://$host" else "$scheme://$host:${uri.port}"
    }
}
