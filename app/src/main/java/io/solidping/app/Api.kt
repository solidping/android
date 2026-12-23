package io.solidping.app

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** An answer other than 2xx. */
class ApiException(val status: Int, message: String) : IOException(message)

/** The few calls the native parts make to the REST API, blocking: never on the main thread. */
class Api(private val store: Store) {
    private val server: String get() = store.server ?: throw IOException("no server")
    private val session: Session get() = store.session ?: throw ApiException(HttpURLConnection.HTTP_UNAUTHORIZED, "signed out")

    fun vapidPublicKey(): String =
        get("webpush/vapid-public-key").getJSONObject("data").getString("publicKey")

    /** Registers this phone as a contact of the user. The server creates its route at the same time. */
    fun addContact(org: String, subscription: String, label: String): Contact {
        val body = JSONObject().put("type", "webpush").put("value", subscription).put("label", label)
        val route = call("POST", orgPath(org, "users/me/notification-contacts"), body)
        return Contact(route.getJSONObject("contact").getString("uid"), route.getString("uid"), subscription)
    }

    fun deleteContact(org: String, contactUid: String) {
        try {
            call("DELETE", orgPath(org, "users/me/notification-contacts/${encode(contactUid)}"))
        } catch (e: ApiException) {
            // Already gone, by hand or because the push service dropped the subscription.
            if (e.status != HttpURLConnection.HTTP_NOT_FOUND) throw e
        }
    }

    fun testRoute(org: String, routeUid: String) {
        call("POST", orgPath(org, "users/me/notification-routes/${encode(routeUid)}/test"))
    }

    fun checkStats(): JSONObject = get("checks/stats?with=counts")

    fun openIncidents(): JSONObject = get("incidents?state=active&with=check&size=20")

    /** The checks behind the counts of [checkStats] that are not up. */
    fun failingChecks(): JSONObject = get("checks?status=down,degraded,warning&limit=20")

    fun acknowledge(org: String, incidentUid: String) {
        call("POST", orgPath(org, "incidents/${encode(incidentUid)}/ack"), JSONObject())
    }

    private fun get(path: String) = call("GET", orgPath(session.org, path))

    private fun orgPath(org: String, path: String) = "/api/v1/orgs/${encode(org)}/$path"

    /** Calls the API, renewing the access token once when the server says it expired. */
    private fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        val used = session
        return try {
            request(server, method, path, body, used.accessToken)
        } catch (e: ApiException) {
            if (e.status != HttpURLConnection.HTTP_UNAUTHORIZED || used.refreshToken == null) throw e
            request(server, method, path, body, refresh(used, used.refreshToken))
        }
    }

    private fun refresh(old: Session, refreshToken: String): String = synchronized(LOCK) {
        // Another call renewed it meanwhile, or the user signed out or switched.
        val current = session
        if (current != old) return current.accessToken
        val answer = request(server, "POST", "/api/v1/auth/refresh", JSONObject().put("refreshToken", refreshToken), null)
        val renewed = current.copy(accessToken = answer.getString("accessToken"))
        store.session = renewed
        renewed.accessToken
    }

    companion object {
        private const val TIMEOUT_MS = 15_000
        private val LOCK = Any()

        /** The version of the SolidPing server at [server], or null when none answers. */
        fun version(server: String): String? = try {
            request(server, "GET", "/api/mgmt/version", null, null).optString("version").ifEmpty { null }
        } catch (_: IOException) {
            null
        }

        private fun encode(segment: String) = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

        private fun request(server: String, method: String, path: String, body: JSONObject?, token: String?): JSONObject {
            val http = URL(server + path).openConnection() as HttpURLConnection
            try {
                http.requestMethod = method
                http.connectTimeout = TIMEOUT_MS
                http.readTimeout = TIMEOUT_MS
                // A redirect to another host would carry the token along.
                http.instanceFollowRedirects = false
                http.setRequestProperty("Accept", "application/json")
                http.setRequestProperty("User-Agent", "SolidPing-Android/${BuildConfig.VERSION_NAME}")
                if (token != null) http.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    http.doOutput = true
                    http.setRequestProperty("Content-Type", "application/json")
                    http.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val status = http.responseCode
                val text = (if (status < 400) http.inputStream else http.errorStream)
                    ?.use { it.readBytes().decodeToString() }.orEmpty()
                if (status !in 200..299) throw ApiException(status, errorMessage(text) ?: "HTTP $status")
                return try {
                    if (text.isBlank()) JSONObject() else JSONObject(text)
                } catch (e: JSONException) {
                    throw IOException("not a SolidPing answer", e)
                }
            } finally {
                http.disconnect()
            }
        }

        private fun errorMessage(text: String): String? = try {
            JSONObject(text).run { text("detail") ?: text("title") }
        } catch (_: JSONException) {
            null
        }
    }
}
