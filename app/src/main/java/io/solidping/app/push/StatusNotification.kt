package io.solidping.app.push

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.solidping.app.MainActivity
import io.solidping.app.R
import io.solidping.app.Store
import io.solidping.app.widget.Snapshot
import io.solidping.app.widget.color
import io.solidping.app.widget.headline

/**
 * The status widget as a notification that stays: many phones keep the widgets of other apps off their
 * lock screen, all of them show notifications there.
 */
object StatusNotification {
    private const val ID = 2

    /** Shows the last answer of the server, or nothing: turned off, signed out or not fetched yet. */
    // Without the permission notify() does nothing, and the settings screen says so.
    @SuppressLint("MissingPermission")
    fun update(context: Context) {
        val store = Store(context)
        val manager = NotificationManagerCompat.from(context)
        val org = store.session?.org
        val snapshot = Snapshot.fromJson(store.snapshot)?.takeIf { it.org == org }
        if (!store.statusWanted || snapshot == null) return manager.cancel(ID)

        val names = if (store.statusNames) snapshot.failingNames else ""
        val text = names.ifEmpty { context.getString(R.string.status_up, snapshot.up) }
        val notification = NotificationCompat.Builder(context, Channels.STATUS)
            .setSmallIcon(R.drawable.ic_alert)
            .setColor(context.getColor(snapshot.level.color))
            .setContentTitle(headline(context, snapshot))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // Readable without unlocking: what it is for. The names have their own setting.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // A group of its own: Android folds the loose notifications of an app into one line, and the status with them.
            .setGroup(Channels.STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // The age of the answer: an old one must not pass for the present.
            .setWhen(snapshot.fetchedAt)
            .setShowWhen(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    ID,
                    MainActivity.open(context, snapshot.page),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        manager.notify(ID, notification)
    }
}
