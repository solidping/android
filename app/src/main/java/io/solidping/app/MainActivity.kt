package io.solidping.app

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.solidping.app.databinding.ActivityMainBinding
import io.solidping.app.push.RegistrationWorker
import io.solidping.app.push.StatusNotification
import io.solidping.app.widget.RefreshWorker

/** The SolidPing dashboard in a web view, plus the first-run choice of a server. */
class MainActivity : AppCompatActivity() {
    private lateinit var ui: ActivityMainBinding
    private lateinit var store: Store
    private var pendingFiles: ValueCallback<Array<Uri>>? = null
    private var failed = false
    private val showSettingsButton = Runnable { ui.appSettings.isVisible = true }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pendingFiles?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(it.resultCode, it.data))
        pendingFiles = null
    }

    private val goBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = ui.web.goBack()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        store = Store(this)
        ViewCompat.setOnApplyWindowInsetsListener(ui.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        onBackPressedDispatcher.addCallback(this, goBack)
        setUpWeb()
        setUpButtons()

        val server = store.server
        if (server != null) listenToMenu(server)
        when {
            server == null -> showSetup()
            savedInstanceState != null && ui.web.restoreState(savedInstanceState) != null -> Unit
            !handle(intent) -> ui.web.loadUrl(ServerUrl.dashboard(server))
        }
        // Push services ask for a registration at each start: a subscription can change silently.
        if (store.session != null && store.alertsWanted) RegistrationWorker.sync(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        // The settings screen may have changed the server.
        if (store.server == null && !ui.setup.isVisible) showSetup()
        updateOffer()
        checkWebView()
    }

    override fun onPause() {
        super.onPause()
        readSession()
        CookieManager.getInstance().flush()
        if (store.session != null) RefreshWorker.now(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (store.server != null) ui.web.saveState(outState)
    }

    override fun onDestroy() {
        ui.root.removeCallbacks(showSettingsButton)
        ui.web.destroy()
        super.onDestroy()
    }

    /** Opens what a notification, a widget or the browser asked for. */
    private fun handle(intent: Intent): Boolean {
        val server = store.server ?: return false
        // First: a widget's intent has a page, and an address of Glance's own that is no sign-in.
        if (!intent.hasExtra(PAGE)) return intent.dataString?.let { finishSignIn(server, it) } ?: false
        val url = ServerUrl.page(server, intent.getStringExtra(PAGE))
        // The tap of a widget on the page already shown must not reload it.
        if (ui.web.url != url) ui.web.loadUrl(url)
        return true
    }

    /** Opens a provider's login in the browser, unless this server would leave the user signed in there. */
    private fun signIn(server: String, url: String) {
        ui.progress.isVisible = true
        App.background.execute {
            val version = Api.version(server)
            runOnUiThread {
                ui.progress.isVisible = false
                when {
                    isFinishing || isDestroyed -> Unit
                    version != null && !SignIn.isSupportedBy(version) -> explainOldServer(version)
                    else -> {
                        val verifier = Pkce.newVerifier()
                        store.pendingVerifier = verifier
                        openInBrowser(SignIn.browserUrl(url, Pkce.challenge(verifier)))
                    }
                }
            }
        }
    }

    private fun explainOldServer(version: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.sign_in_old_server_title)
            .setMessage(getString(R.string.sign_in_old_server, version, SignIn.MIN_SERVER))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun finishSignIn(server: String, address: String): Boolean {
        val result = SignIn.parseReturn(address) ?: return false
        // Without a sign-in of ours under way, the link comes from someone else.
        val verifier = store.pendingVerifier ?: return false
        store.pendingVerifier = null
        when (result) {
            is SignIn.Result.Code -> ui.web.loadUrl(SignIn.completeUrl(server, result, verifier))
            is SignIn.Result.Failed -> {
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                if (ui.web.url == null) return false
            }
        }
        return true
    }

    // The page is the user's own SolidPing, and its scripts reach nothing but listenToMenu.
    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWeb() {
        ui.web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            userAgentString += " SolidPingAndroid/${BuildConfig.VERSION_NAME}"
        }
        ui.web.webViewClient = Client()
        ui.web.webChromeClient = Chrome()
        ui.web.setDownloadListener { url, _, _, _, _ -> if (url.startsWith("http")) openInBrowser(url) }
    }

    /**
     * The dashboard's menu has an entry for the settings of this app, once it finds the object to
     * tell it to. Only [server] gets that object, from the next page load on.
     */
    private fun listenToMenu(server: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.removeWebMessageListener(ui.web, MenuMessage.JS_OBJECT)
        WebViewCompat.addWebMessageListener(
            ui.web,
            MenuMessage.JS_OBJECT,
            setOf(server),
        ) { _, message, _, isMainFrame, _ ->
            if (isMainFrame && message.type == WebMessageCompat.TYPE_STRING) onMenu(MenuMessage.parse(message.data))
        }
    }

    private fun onMenu(message: MenuMessage?) {
        when (message) {
            MenuMessage.SHOWN -> {
                ui.root.removeCallbacks(showSettingsButton)
                ui.appSettings.isVisible = false
            }
            MenuMessage.HIDDEN -> menuIsGone()
            MenuMessage.OPEN_SETTINGS -> openSettings()
            null -> Unit
        }
    }

    /** The login pages and older servers have no such entry: the app then shows a button of its own. */
    private fun menuIsGone() {
        ui.root.removeCallbacks(showSettingsButton)
        // Leaves the next page the time to show its menu.
        ui.root.postDelayed(showSettingsButton, MENU_DELAY_MS)
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun setUpButtons() {
        ui.appSettings.setOnClickListener { openSettings() }
        ui.retry.setOnClickListener { ui.web.reload() }
        ui.changeServer.setOnClickListener { showSetup() }
        ui.connect.setOnClickListener { connect() }
        ui.server.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_GO).also { if (it) connect() }
        }
        ui.alertsLater.setOnClickListener {
            store.alertsOffered = true
            updateOffer()
        }
        ui.alertsSetUp.setOnClickListener {
            store.alertsOffered = true
            openSettings()
        }
    }

    /** Says how to update a web view too old for the dashboard, instead of a blank page. */
    private fun checkWebView() {
        val webView = WebView.getCurrentWebViewPackage()
        val outdated = WebViewVersion.isOutdated(webView?.versionName)
        ui.outdated.isVisible = outdated
        if (webView == null || !outdated) return
        ui.outdatedDetail.text = getString(R.string.outdated_detail, webView.versionName)
        ui.outdatedUpdate.setOnClickListener {
            openExternal("https://play.google.com/store/apps/details?id=${webView.packageName}".toUri())
        }
    }

    private fun openExternal(address: Uri) = try {
        startActivity(Intent(Intent.ACTION_VIEW, address))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, address.toString(), Toast.LENGTH_LONG).show()
    }

    private fun showSetup() {
        ui.server.setText(store.server ?: ServerUrl.DEFAULT)
        ui.serverField.error = null
        ui.offline.isVisible = false
        ui.setup.isVisible = true
    }

    private fun connect() {
        val server = ServerUrl.normalize(ui.server.text.toString())
        if (server == null) {
            ui.serverField.error = getString(R.string.server_invalid)
            return
        }
        ui.serverField.error = null
        ui.connect.isEnabled = false
        App.background.execute {
            val found = Api.version(server) != null
            runOnUiThread {
                ui.connect.isEnabled = true
                if (found) open(server) else ui.serverField.error = getString(R.string.server_unreachable, server)
            }
        }
    }

    private fun open(server: String) {
        if (store.server != server) forgetServer(this)
        store.server = server
        ui.setup.isVisible = false
        listenToMenu(server)
        ui.web.loadUrl(ServerUrl.dashboard(server))
        ui.web.clearHistory()
    }

    private fun updateOffer() {
        ui.alertsOffer.isVisible = store.session != null && !store.alertsOffered && !store.alertsWanted
    }

    /** Follows the sign-ins, sign-outs and organization switches made in the page. */
    private fun readSession() {
        val server = store.server ?: return
        val page = ui.web.url.orEmpty()
        if (!ServerUrl.isSameOrigin(server, page) || failed) return
        ui.web.evaluateJavascript(Session.READ_SCRIPT) { answer ->
            // The server may have been changed while the page answered.
            if (store.server == server) onSession(Session.parse(answer, page))
        }
    }

    private fun onSession(read: Session.Read) {
        val old = store.session
        when (read) {
            Session.Read.Unknown -> return
            Session.Read.SignedOut -> {
                if (old == null) return
                store.session = null
            }
            is Session.Read.SignedIn -> {
                if (old == read.session) return
                store.session = read.session
                // Only a renewed access token: nothing else follows from it.
                if (old?.org == read.session.org && old.refreshToken == read.session.refreshToken) return
            }
        }
        if (store.alertsWanted) RegistrationWorker.sync(this)
        // Gone at once after a sign-out, even offline.
        StatusNotification.update(this)
        RefreshWorker.now(this)
        updateOffer()
    }

    private fun openInBrowser(url: String) {
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url.toUri())
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val server = store.server
            val url = request.url.toString()
            if (server == null || !request.isForMainFrame) return false
            when {
                SignIn.isProviderLogin(server, url) -> signIn(server, url)
                ServerUrl.isSameOrigin(server, url) -> return false
                request.url.scheme == "https" || request.url.scheme == "http" -> openInBrowser(url)
                request.url.scheme == "mailto" || request.url.scheme == "tel" -> openExternal(request.url)
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            failed = false
            ui.progress.isVisible = true
            menuIsGone()
        }

        override fun onPageFinished(view: WebView, url: String) {
            ui.progress.isVisible = false
            if (!failed) ui.offline.isVisible = false
            readSession()
        }

        // The dashboard changes page without loading one.
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            goBack.isEnabled = view.canGoBack()
            readSession()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) showOffline(error.description.toString())
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame && response.statusCode >= HTTP_SERVER_ERROR) {
                showOffline("HTTP ${response.statusCode}")
            }
        }

        // The page crashed or Android reclaimed its memory: without this the whole app would die.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            recreate()
            return true
        }

        private fun showOffline(reason: String) {
            failed = true
            ui.offlineDetail.text = listOfNotNull(store.server, reason).joinToString("\n")
            ui.offline.isVisible = true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, progress: Int) {
            ui.progress.progress = progress
        }

        override fun onShowFileChooser(
            view: WebView,
            files: ValueCallback<Array<Uri>>,
            params: FileChooserParams,
        ): Boolean {
            pendingFiles?.onReceiveValue(null)
            pendingFiles = files
            try {
                pickFiles.launch(params.createIntent())
            } catch (_: ActivityNotFoundException) {
                pendingFiles = null
                return false
            }
            return true
        }
    }

    companion object {
        private const val PAGE = "page"
        private const val HTTP_SERVER_ERROR = 500
        private const val MENU_DELAY_MS = 3_000L

        /** Opens the app on a page of the server: a path, or a full address ([ServerUrl.page]). */
        fun open(context: Context, page: String?): Intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(PAGE, page)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Signs out of the current server on this phone. The alerts go with the session. */
        fun forgetServer(context: Context) {
            val store = Store(context)
            val hadAlerts = store.subscription != null
            store.server = null
            store.session = null
            store.snapshot = null
            store.pendingVerifier = null
            store.alertsWanted = false
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies(null)
            if (hadAlerts) RegistrationWorker.sync(context)
            StatusNotification.update(context)
            RefreshWorker.now(context)
        }
    }
}
