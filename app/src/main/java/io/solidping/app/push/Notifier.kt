package io.solidping.app.push

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.solidping.app.MainActivity
import io.solidping.app.R

/** Turns an [Alert] into an Android notification. */
object Notifier {
    private const val ID = 1

    // Without the permission notify() does nothing, and the settings screen says so.
    @SuppressLint("MissingPermission")
    fun show(context: Context, alert: Alert) {
        val tag = alert.incidentUid ?: alert.url ?: alert.title
        val critical = alert.level == Alert.Level.CRITICAL
        val notification = NotificationCompat.Builder(context, Channels.of(alert.level))
            .setSmallIcon(R.drawable.ic_alert)
            .setColor(context.getColor(if (critical) R.color.down else R.color.brand))
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            // Readable on the lock screen without unlocking, which is the point of a page.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, tag, alert.url))
            .apply {
                if (alert.canAcknowledge) {
                    addAction(0, context.getString(R.string.acknowledge), acknowledgeIntent(context, tag, alert))
                }
            }
            .build()
        // One notification per incident: an update replaces the alert it is about.
        NotificationManagerCompat.from(context).notify(tag, ID, notification)
    }

    /** Replaces the notification of [tag] with the outcome of its Acknowledge button. */
    @SuppressLint("MissingPermission")
    fun showAcknowledged(context: Context, tag: String, title: String, url: String?, done: Boolean) {
        val notification = NotificationCompat.Builder(context, Channels.of(Alert.Level.UPDATE))
            .setSmallIcon(R.drawable.ic_alert)
            .setContentTitle(title)
            .setContentText(context.getString(if (done) R.string.acknowledged else R.string.acknowledge_failed))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, tag, url))
            .build()
        NotificationManagerCompat.from(context).notify(tag, ID, notification)
    }

    private fun openIntent(context: Context, tag: String, url: String?) = PendingIntent.getActivity(
        context,
        tag.hashCode(),
        MainActivity.open(context, url),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun acknowledgeIntent(context: Context, tag: String, alert: Alert) = PendingIntent.getBroadcast(
        context,
        tag.hashCode(),
        Intent(context, AckReceiver::class.java)
            .putExtra(AckReceiver.TAG, tag)
            .putExtra(AckReceiver.TITLE, alert.title)
            .putExtra(AckReceiver.URL, alert.url)
            .putExtra(AckReceiver.ORG, alert.org)
            .putExtra(AckReceiver.INCIDENT, alert.incidentUid),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
