package io.solidping.app.push

import android.util.Log
import io.solidping.app.App
import io.solidping.app.Store
import io.solidping.app.widget.RefreshWorker
import org.json.JSONObject
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/** Receives this phone's Web Push subscription, then the pushes. */
class AlertPushService : PushService() {
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        val keys = endpoint.pubKeySet
        val store = Store(this)
        if (keys == null) {
            store.alertsError = "no encryption key"
            return
        }
        // The shape of a browser's PushSubscription, which is what the server stores.
        store.subscription = JSONObject()
            .put("endpoint", endpoint.url)
            .put("keys", JSONObject().put("p256dh", keys.pubKey).put("auth", keys.auth))
            .toString()
        store.alertsError = null
        RegistrationWorker.publish(this)
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (!message.decrypted) {
            // Not encrypted for this subscription: not our server.
            Log.w(App.TAG, "dropped a push that does not decrypt")
            return
        }
        val alert = Alert.parse(message.content.decodeToString()) ?: return
        Notifier.show(this, alert)
        RefreshWorker.now(this)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Log.w(App.TAG, "push registration failed: $reason")
        Store(this).alertsError = reason.name.lowercase().replace('_', ' ')
    }

    override fun onUnregistered(instance: String) {
        Store(this).subscription = null
    }
}
