package io.solidping.app

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * What the app remembers, in its private storage (never backed up: allowBackup is off, and the
 * session tokens must not leave the phone).
 */
class Store(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("solidping", Context.MODE_PRIVATE)

    /** Null until the first run picks a server. */
    var server: String? by text("server")

    var session: Session?
        get() {
            val access = prefs.getString("accessToken", null) ?: return null
            val org = prefs.getString("org", null) ?: return null
            return Session(access, prefs.getString("refreshToken", null), org)
        }
        set(value) = prefs.edit {
            putString("accessToken", value?.accessToken)
            putString("refreshToken", value?.refreshToken)
            putString("org", value?.org)
        }

    /** The verifier of the provider sign-in open in the browser, if any. */
    var pendingVerifier: String? by text("pendingVerifier")

    /** The user asked for alerts on this phone. */
    var alertsWanted: Boolean
        get() = prefs.getBoolean("alertsWanted", false)
        set(value) = prefs.edit { putBoolean("alertsWanted", value) }

    /** The user answered the first offer of alerts, either way. */
    var alertsOffered: Boolean
        get() = prefs.getBoolean("alertsOffered", false)
        set(value) = prefs.edit { putBoolean("alertsOffered", value) }

    var alertsError: String? by text("alertsError")

    /** The Web Push subscription of this phone, as the server stores it. */
    var subscription: String? by text("subscription")

    /** Where [subscription] is registered: the contact of each organization, `org` to its uids. */
    var contacts: Map<String, Contact>
        get() = Contact.decode(prefs.getString("contacts", null))
        set(value) = prefs.edit { putString("contacts", Contact.encode(value)) }

    /** The user asked for the notification that always shows the status. */
    var statusWanted: Boolean
        get() = prefs.getBoolean("statusWanted", false)
        set(value) = prefs.edit { putBoolean("statusWanted", value) }

    /** That notification names the failing checks. */
    var statusNames: Boolean
        get() = prefs.getBoolean("statusNames", true)
        set(value) = prefs.edit { putBoolean("statusNames", value) }

    /** The last answer of the server, for the widgets and the status notification. */
    var snapshot: String? by text("snapshot")

    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unlisten(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private fun text(key: String) = object : ReadWriteProperty<Any?, String?> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getString(key, null)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String?) =
            prefs.edit { putString(key, value) }
    }
}
