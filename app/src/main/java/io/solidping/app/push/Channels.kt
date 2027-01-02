package io.solidping.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import io.solidping.app.R

/** The Android notification channels: one per [Alert.Level], and the one of [StatusNotification]. */
object Channels {
    const val CRITICAL = "critical"
    const val STATUS = "status"
    private const val INCIDENTS = "incidents"
    private const val UPDATES = "updates"

    private val ALARM_VIBRATION = longArrayOf(0, 600, 300, 600, 300, 600)

    fun of(level: Alert.Level) = when (level) {
        Alert.Level.CRITICAL -> CRITICAL
        Alert.Level.INCIDENT -> INCIDENTS
        Alert.Level.UPDATE -> UPDATES
    }

    /**
     * Creates the channels. Safe to repeat, and to be repeated once the user grants Do Not Disturb
     * access: Android ignores the bypass flag of an app without that access, and takes it from an app
     * that has it as long as the user has not edited the channel themselves.
     */
    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val alarm = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CRITICAL,
                    context.getString(R.string.channel_critical),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_critical_description)
                    // The alarm volume, not the ringer's: a phone on silent still rings.
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarm)
                    enableVibration(true)
                    vibrationPattern = ALARM_VIBRATION
                    setBypassDnd(manager.isNotificationPolicyAccessGranted)
                },
                NotificationChannel(
                    INCIDENTS,
                    context.getString(R.string.channel_incidents),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.channel_incidents_description) },
                NotificationChannel(
                    UPDATES,
                    context.getString(R.string.channel_updates),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.channel_updates_description) },
                // Not a low importance, which phones can keep off the lock screen: a default one without its sound.
                NotificationChannel(
                    STATUS,
                    context.getString(R.string.channel_status),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_status_description)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            ),
        )
    }

    /** True when an outage rings through Do Not Disturb. */
    fun criticalBypassesDnd(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(CRITICAL)?.canBypassDnd() == true
}
