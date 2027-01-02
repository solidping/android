package io.solidping.app.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.solidping.app.Api
import io.solidping.app.ApiException
import io.solidping.app.App
import io.solidping.app.Store
import io.solidping.app.push.StatusNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Fetches what the widgets and the status notification show, then redraws them. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = Store(applicationContext)
        val session = store.session
        if (session == null) {
            store.snapshot = null
        } else {
            try {
                val api = Api(store)
                val snapshot = withContext(Dispatchers.IO) {
                    Snapshot.fromApi(
                        session.org, api.checkStats(), api.openIncidents(), failingChecks(api), System.currentTimeMillis(),
                    )
                }
                // The user may have switched organization during the calls.
                if (store.session?.org == session.org) store.snapshot = snapshot.toJson()
            } catch (e: IOException) {
                // The widgets keep the last answer, with its time.
                Log.w(App.TAG, "widget refresh failed", e)
            }
        }
        redraw(applicationContext)
        return Result.success()
    }

    /** The names are a bonus: a server that refuses this filter still gives the counts. */
    private fun failingChecks(api: Api): JSONObject = try {
        api.failingChecks()
    } catch (e: ApiException) {
        Log.w(App.TAG, "failing checks not listed", e)
        JSONObject()
    }

    companion object {
        private const val PERIODIC = "widget-refresh"
        private const val ONCE = "widget-refresh-now"
        // The shortest period Android allows.
        private const val PERIOD_MINUTES = 15L

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Keeps the periodic refresh only while something shows its answer. */
        fun sync(context: Context) =
            if (Store(context).statusWanted || WidgetReceiver.anyPlaced(context)) schedule(context) else cancel(context)

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(PERIOD_MINUTES, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        private fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }

        fun now(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONCE,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(online).build(),
            )
        }

        suspend fun redraw(context: Context) {
            StatusNotification.update(context)
            WidgetState.load(context)
            StatusWidget().updateAll(context)
            IncidentsWidget().updateAll(context)
        }
    }
}
