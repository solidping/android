package io.solidping.app.push

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.solidping.app.Api
import io.solidping.app.ApiException
import io.solidping.app.App
import io.solidping.app.R
import io.solidping.app.Session
import io.solidping.app.Store
import org.unifiedpush.android.connector.UnifiedPush
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Brings the push registration in line with what the user asked for. Two steps: ask the push service
 * for a subscription ([sync]), then, once [AlertPushService] has it, add it to the user's
 * notification contacts ([publish]).
 */
class RegistrationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val store = Store(context)
    private val api = Api(store)

    override fun doWork(): Result {
        val session = store.session
        return try {
            when {
                session == null || !store.alertsWanted -> withdraw(session)
                inputData.getBoolean(SUBSCRIBE, false) -> subscribe()
                else -> publishContact(session)
            }
            Result.success()
        } catch (e: ApiException) {
            Log.w(App.TAG, "push registration: ${e.status}", e)
            store.alertsError = e.message
            if (e.status >= HTTP_SERVER_ERROR) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Log.w(App.TAG, "push registration", e)
            store.alertsError = e.message
            Result.retry()
        }
    }

    private fun subscribe() {
        val distributors = UnifiedPush.getDistributors(applicationContext)
        // This app's own package is the built-in distributor, over Google's push service. It is only
        // listed where Play services exist; elsewhere a UnifiedPush app such as ntfy takes its place.
        val distributor = distributors.firstOrNull { it == applicationContext.packageName } ?: distributors.firstOrNull()
        if (distributor == null) {
            store.alertsError = applicationContext.getString(R.string.alerts_no_service)
            return
        }
        // The server signs its pushes with this key, and the push service accepts no other sender.
        val key = api.vapidPublicKey()
        UnifiedPush.saveDistributor(applicationContext, distributor)
        try {
            UnifiedPush.register(applicationContext, vapid = key)
        } catch (e: UnifiedPush.VapidNotValidException) {
            throw IOException("invalid server key", e)
        }
    }

    private fun publishContact(session: Session) {
        val subscription = store.subscription ?: return
        val known = store.contacts[session.org]
        if (known?.subscription == subscription) return
        val added = api.addContact(session.org, subscription, "${Build.MANUFACTURER} ${Build.MODEL}")
        store.contacts += session.org to added
        store.alertsError = null
        if (known != null) api.deleteContact(session.org, known.contactUid)
    }

    private fun withdraw(session: Session?) {
        if (session != null) {
            store.contacts.forEach { (org, contact) ->
                try {
                    api.deleteContact(org, contact.contactUid)
                } catch (e: ApiException) {
                    Log.w(App.TAG, "contact of $org not deleted: ${e.status}")
                }
            }
        }
        // A contact left behind (signed out, or no longer a member) does no harm: the
        // subscription dies here, and the server drops the contact when its next push is refused.
        store.contacts = emptyMap()
        store.subscription = null
        store.alertsError = null
        UnifiedPush.unregister(applicationContext)
    }

    companion object {
        private const val NAME = "push-registration"
        private const val SUBSCRIBE = "subscribe"
        private const val HTTP_SERVER_ERROR = 500

        /** After a change of session or of the user's choice, and at each start of the app. */
        fun sync(context: Context) = enqueue(context, subscribe = true)

        fun publish(context: Context) = enqueue(context, subscribe = false)

        private fun enqueue(context: Context, subscribe: Boolean) {
            val request = OneTimeWorkRequestBuilder<RegistrationWorker>()
                .setInputData(workDataOf(SUBSCRIBE to subscribe))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
