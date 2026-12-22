package io.solidping.app.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.solidping.app.Api
import io.solidping.app.App
import io.solidping.app.Store
import io.solidping.app.widget.RefreshWorker
import java.io.IOException

/** The Acknowledge button of a notification. */
class AckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tag = intent.getStringExtra(TAG) ?: return
        val org = intent.getStringExtra(ORG) ?: return
        val incident = intent.getStringExtra(INCIDENT) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        App.background.execute {
            try {
                val done = try {
                    Api(Store(app)).acknowledge(org, incident)
                    true
                } catch (e: IOException) {
                    Log.w(App.TAG, "acknowledge failed", e)
                    false
                }
                Notifier.showAcknowledged(
                    app,
                    tag,
                    intent.getStringExtra(TITLE).orEmpty(),
                    intent.getStringExtra(URL),
                    done,
                )
                if (done) RefreshWorker.now(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val TAG = "tag"
        const val TITLE = "title"
        const val URL = "url"
        const val ORG = "org"
        const val INCIDENT = "incident"
    }
}
