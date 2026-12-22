package io.solidping.app

import org.json.JSONException
import org.json.JSONObject

/**
 * The dashboard's session, read from the web view's local storage (web/dash0 of solidping). The web
 * view owns it: the user signs in and out there. The refresh token does not rotate, so the widgets
 * and the push registration renew an access token of their own without disturbing the web page.
 */
data class Session(
    val accessToken: String,
    val refreshToken: String?,
    val org: String,
) {
    companion object {
        /** Evaluated in the page: the session as a JSON object. */
        const val READ_SCRIPT =
            "(function(){try{return {" +
                "accessToken:localStorage.getItem('solidping_session_token')," +
                "refreshToken:localStorage.getItem('solidping_refresh_token')," +
                "org:localStorage.getItem('solidping_org')}}catch(e){return null}})()"

        /**
         * What [READ_SCRIPT] returned on [page], or [Read.Unknown] when the page has no usable answer.
         * The login page already holds a session while it asks which organization to open: wait.
         */
        fun parse(result: String?, page: String): Read {
            val json = try {
                JSONObject(result.orEmpty())
            } catch (_: JSONException) {
                return Read.Unknown
            }
            val access = json.text("accessToken") ?: return Read.SignedOut
            if (page.substringBefore("#").substringBefore("?").endsWith("/login")) return Read.Unknown
            val org = json.text("org") ?: return Read.Unknown
            return Read.SignedIn(Session(access, json.text("refreshToken"), org))
        }
    }

    sealed interface Read {
        data class SignedIn(val session: Session) : Read
        data object SignedOut : Read
        data object Unknown : Read
    }
}

/** A string property, or null when it is absent, null or empty (org.json gives "null" for a null). */
fun JSONObject.text(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }
