package io.solidping.app

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Sign-in through a provider (Google, GitHub, an SSO...). Google refuses web views, so the login page
 * opens in the browser and comes back through [RETURN_URL]. The server's half is
 * handlers/auth/app_sign_in.go in solidping.
 */
object SignIn {
    const val RETURN_URL = "io.solidping.app://auth"

    /** The first server that sends a provider sign-in back to the app. */
    const val MIN_SERVER = "0.74.0"

    private val PROVIDER_LOGIN = Regex("^/api/v1/auth/[^/]+/login$")

    private val VERSION = Regex("^v?(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})")

    /** The outcome carried by [RETURN_URL]. */
    sealed interface Result {
        /** [membershipPending] names the organization whose admins must still accept the user. */
        data class Code(val code: String, val membershipPending: String? = null) : Result
        data class Failed(val message: String) : Result
    }

    /** True for the dashboard's link to a provider's login. */
    fun isProviderLogin(server: String, url: String): Boolean =
        ServerUrl.isSameOrigin(server, url) && PROVIDER_LOGIN.matches(path(url).orEmpty())

    /**
     * True when a server of that [version] can finish the sign-in in the app. An unreadable version is a
     * development build, which gets the benefit of the doubt.
     */
    fun isSupportedBy(version: String): Boolean {
        val found = VERSION.find(version)?.destructured?.toList()?.map { it.toInt() } ?: return true
        val needed = MIN_SERVER.split(".").map { it.toInt() }
        return found.zip(needed).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: true
    }

    /** The same login, returning to the app with a code that only [challenge]'s verifier can use. */
    fun browserUrl(url: String, challenge: String): String {
        val kept = rawQuery(url).split("&").filter { it.isNotEmpty() && it.substringBefore("=") != "redirect_uri" }
        val redirect = "redirect_uri=" + encode("/d/auth/app?client=android&challenge=$challenge")
        return url.substringBefore("#").substringBefore("?") + "?" + (kept + redirect).joinToString("&")
    }

    /** Reads the address the browser came back with, or null when it is not a sign-in's end. */
    fun parseReturn(url: String): Result? {
        if (url.substringBefore("?").substringBefore("#") != RETURN_URL) return null
        val query = rawQuery(url).split("&").filter { "=" in it }
            .associate { it.substringBefore("=") to decode(it.substringAfter("=")) }
        query["code"]?.takeIf { it.isNotEmpty() }?.let { return Result.Code(it, query["membershipPending"]) }
        val error = query["error"]?.takeIf { it.isNotEmpty() } ?: return null
        return Result.Failed(query["error_description"]?.takeIf { it.isNotEmpty() } ?: error)
    }

    /**
     * The dashboard page that trades the code for a session. The verifier is in the fragment, which
     * never leaves the phone in the page request.
     */
    fun completeUrl(server: String, result: Result.Code, verifier: String): String {
        val pending = result.membershipPending?.let { "&membershipPending=${encode(it)}" }.orEmpty()
        return "$server/d/auth/complete?code=${encode(result.code)}$pending#verifier=$verifier"
    }

    private fun path(url: String): String? = try {
        URI(url).path
    } catch (_: URISyntaxException) {
        null
    }

    private fun rawQuery(url: String) = url.substringBefore("#").substringAfter("?", "")
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")
    private fun decode(text: String) = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (_: IllegalArgumentException) {
        text
    }
}
