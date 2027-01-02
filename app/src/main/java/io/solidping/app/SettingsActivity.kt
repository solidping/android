package io.solidping.app

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.solidping.app.databinding.ActivitySettingsBinding
import io.solidping.app.push.Channels
import io.solidping.app.push.RegistrationWorker
import io.solidping.app.push.StatusNotification
import io.solidping.app.widget.IncidentsWidgetReceiver
import io.solidping.app.widget.RefreshWorker
import io.solidping.app.widget.StatusWidgetReceiver
import java.io.IOException
import java.net.HttpURLConnection

/** What the dashboard cannot do: this phone's alerts, and which server the app opens. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var ui: ActivitySettingsBinding
    private lateinit var store: Store

    // The registration ends in the background: follow it. Android keeps only a weak reference.
    private val onChange = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> runOnUiThread(::render) }

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        StatusNotification.update(this)
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ui = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(ui.root)
        store = Store(this)
        ViewCompat.setOnApplyWindowInsetsListener(ui.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        ui.alertsEnable.setOnClickListener { enableAlerts() }
        ui.alertsDisable.setOnClickListener { setAlerts(false) }
        ui.alertsAllow.setOnClickListener { openNotificationSettings() }
        ui.alertsTest.setOnClickListener { sendTest() }
        ui.criticalAllow.setOnClickListener { allowInDoNotDisturb() }
        ui.criticalSound.setOnClickListener { openChannelSettings() }
        ui.statusWanted.setOnClickListener { setStatus(ui.statusWanted.isChecked) }
        ui.statusNames.setOnClickListener {
            store.statusNames = ui.statusNames.isChecked
            StatusNotification.update(this)
        }
        ui.statusAllow.setOnClickListener { openNotificationSettings() }
        // Not every launcher can place a widget on request: there, only its own widget list does.
        val widgets = AppWidgetManager.getInstance(this)
        ui.widgets.isVisible = widgets.isRequestPinAppWidgetSupported
        ui.widgetStatus.setOnClickListener {
            widgets.requestPinAppWidget(ComponentName(this, StatusWidgetReceiver::class.java), null, null)
        }
        ui.widgetIncidents.setOnClickListener {
            widgets.requestPinAppWidget(ComponentName(this, IncidentsWidgetReceiver::class.java), null, null)
        }
        ui.serverChange.setOnClickListener { confirmServerChange() }
    }

    override fun onStart() {
        super.onStart()
        store.listen(onChange)
    }

    override fun onStop() {
        store.unlisten(onChange)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Back from Android's Do Not Disturb screen, perhaps with the access.
        Channels.create(this)
        // Or from the notification settings, with the permission.
        StatusNotification.update(this)
        render()
    }

    private fun render() {
        val session = store.session
        val contact = session?.let { store.contacts[it.org] }?.takeIf { it.subscription == store.subscription }
        val wanted = store.alertsWanted
        val allowed = NotificationManagerCompat.from(this).areNotificationsEnabled()
        val error = store.alertsError
        ui.alertsStatus.text = when {
            session == null -> getString(R.string.alerts_sign_in)
            !wanted -> getString(R.string.alerts_off)
            !allowed -> getString(R.string.alerts_blocked)
            contact != null -> getString(R.string.alerts_on, session.org)
            error != null -> getString(R.string.alerts_failed, error)
            else -> getString(R.string.alerts_registering)
        }
        ui.alertsEnable.isVisible = session != null && (!wanted || (contact == null && error != null))
        ui.alertsAllow.isVisible = session != null && wanted && !allowed
        ui.alertsTest.isVisible = wanted && allowed && contact != null
        ui.alertsDisable.isVisible = wanted

        val bypass = Channels.criticalBypassesDnd(this)
        ui.criticalStatus.setText(if (bypass) R.string.critical_on else R.string.critical_hint)
        ui.criticalAllow.isVisible = !bypass
        ui.statusWanted.isChecked = store.statusWanted
        ui.statusNames.isChecked = store.statusNames
        ui.statusNames.isVisible = store.statusWanted
        ui.statusAllow.isVisible = store.statusWanted && !allowed
        ui.statusHint.setText(if (store.statusWanted && !allowed) R.string.status_blocked else R.string.status_hint)
        ui.serverStatus.text = store.server ?: getString(R.string.setup_hint)
        ui.serverChange.isVisible = store.server != null
    }

    private fun enableAlerts() {
        setAlerts(true)
        askForNotifications()
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun setStatus(wanted: Boolean) {
        store.statusWanted = wanted
        StatusNotification.update(this)
        RefreshWorker.sync(this)
        if (wanted) {
            RefreshWorker.now(this)
            askForNotifications()
        }
        render()
    }

    private fun setAlerts(wanted: Boolean) {
        store.alertsWanted = wanted
        store.alertsError = null
        RegistrationWorker.sync(this)
        render()
    }

    private fun sendTest() {
        val org = store.session?.org ?: return
        val contact = store.contacts[org] ?: return
        ui.alertsTest.isEnabled = false
        App.background.execute {
            val message = try {
                Api(store).testRoute(org, contact.routeUid)
                getString(R.string.alerts_test_sent)
            } catch (e: IOException) {
                if (e is ApiException && e.status == HttpURLConnection.HTTP_NOT_FOUND) {
                    // Removed from the dashboard, or dropped by the server: register again.
                    store.contacts -= org
                    RegistrationWorker.sync(this)
                }
                getString(R.string.alerts_failed, e.message)
            }
            runOnUiThread {
                ui.alertsTest.isEnabled = true
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun allowInDoNotDisturb() {
        val manager = getSystemService(NotificationManager::class.java)
        // Access granted, yet no bypass: the user edited the channel, and only they can change it now.
        if (manager.isNotificationPolicyAccessGranted) return openChannelSettings()
        val direct = Intent(ACTION_POLICY_ACCESS_DETAIL, "package:$packageName".toUri())
        try {
            startActivity(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) direct else POLICY_ACCESS_LIST)
        } catch (_: ActivityNotFoundException) {
            startActivity(POLICY_ACCESS_LIST)
        }
    }

    private fun openChannelSettings() = startActivity(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, Channels.CRITICAL),
    )

    private fun openNotificationSettings() = startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    )

    private fun confirmServerChange() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.change_server)
            .setMessage(R.string.server_change_warning)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.change_server) { _, _ ->
                MainActivity.forgetServer(this)
                startActivity(MainActivity.open(this, null))
                finish()
            }
            .show()
    }

    private companion object {
        // This app's own switch instead of the list of every app.
        const val ACTION_POLICY_ACCESS_DETAIL = "android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS"
        val POLICY_ACCESS_LIST = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    }
}
