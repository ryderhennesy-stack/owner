package com.vbrowser.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var root: View
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private lateinit var container: FrameLayout
    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabsButton: android.widget.Button
    private lateinit var bookmarkButton: ImageButton
    private lateinit var findBar: View
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTab = -1
    private var settings = BrowserSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = SettingsStore.load(this)
        AppTheme.apply(settings.theme)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        root = findViewById(R.id.main_root)
        topBar = findViewById(R.id.top_bar)
        bottomBar = findViewById(R.id.bottom_bar)
        container = findViewById(R.id.web_container)
        addressBar = findViewById(R.id.address_bar)
        progressBar = findViewById(R.id.progress_bar)
        tabsButton = findViewById(R.id.button_tabs)
        bookmarkButton = findViewById(R.id.button_bookmark)
        findBar = findViewById(R.id.find_bar)
        findInput = findViewById(R.id.find_input)
        findCount = findViewById(R.id.find_count)

        setupEdgeToEdge()

        addressBar.setOnEditorActionListener { _, actionId, event ->
            val confirmed = actionId == EditorInfo.IME_ACTION_GO ||
                event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (confirmed) {
                openAddress(addressBar.text.toString())
                true
            } else {
                false
            }
        }
        findInput.setOnEditorActionListener { _, actionId, event ->
            val confirmed = actionId == EditorInfo.IME_ACTION_SEARCH ||
                event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (confirmed) {
                activeWebView()?.findAllAsync(findInput.text.toString())
                true
            } else {
                false
            }
        }

        findViewById<ImageButton>(R.id.button_back).setOnClickListener {
            activeWebView()?.let { if (it.canGoBack()) it.goBack() }
        }
        findViewById<ImageButton>(R.id.button_forward).setOnClickListener {
            activeWebView()?.let { if (it.canGoForward()) it.goForward() }
        }
        findViewById<ImageButton>(R.id.button_reload).setOnClickListener {
            activeWebView()?.reload()
        }
        findViewById<ImageButton>(R.id.button_home).setOnClickListener {
            loadHome()
        }
        findViewById<ImageButton>(R.id.button_vpn).setOnClickListener {
            startActivity(Intent(this, VpnActivity::class.java))
        }
        bookmarkButton.setOnClickListener { toggleBookmark() }
        tabsButton.setOnClickListener { showTabsDialog() }
        findViewById<ImageButton>(R.id.button_menu).setOnClickListener { view ->
            showMenu(view)
        }
        findViewById<ImageButton>(R.id.find_next).setOnClickListener {
            activeWebView()?.findNext(true)
        }
        findViewById<ImageButton>(R.id.find_prev).setOnClickListener {
            activeWebView()?.findNext(false)
        }
        findViewById<ImageButton>(R.id.find_close).setOnClickListener {
            hideFindBar()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (findBar.isVisible) {
                    hideFindBar()
                    return
                }
                val webView = activeWebView()
                if (webView != null && webView.canGoBack()) {
                    webView.goBack()
                } else if (tabs.size > 1) {
                    closeTab(currentTab)
                } else {
                    finish()
                }
            }
        })

        newTab()
        loadHome()
    }

    override fun onResume() {
        super.onResume()
        val fresh = SettingsStore.load(this)
        if (fresh != settings) {
            settings = fresh
            AppTheme.apply(settings.theme)
            tabs.forEach { configureWebView(it) }
            if (activeWebView()?.url == SettingsStore.HOME_BASE_URL) {
                loadHome()
            }
        }
    }

    private class BrowserTab(
        val id: Long,
        val webView: WebView,
        val incognito: Boolean
    ) {
        var title: String = ""
        var desktopMode: Boolean = false
    }

    private fun currentTabOrNull(): BrowserTab? = tabs.getOrNull(currentTab)

    private fun activeWebView(): WebView? = currentTabOrNull()?.webView

    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setStatusBarColor(Color.TRANSPARENT)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topBar.setPadding(bars.left, bars.top, bars.right, 0)
            bottomBar.setPadding(bars.left, 0, bars.right, bars.bottom)
            findBar.setPadding(bars.left, 0, bars.right, 0)
            insets
        }
        updateSystemBarAppearance()
    }

    private fun updateSystemBarAppearance() {
        val lightBars = when (settings.theme) {
            BrowserSettings.THEME_LIGHT -> true
            BrowserSettings.THEME_DARK -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                Configuration.UI_MODE_NIGHT_YES
        }
        val controller = WindowInsetsControllerCompat(window, root)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
    }

    private fun newTab(incognito: Boolean = false) {
        val tab = BrowserTab(nextTabId++, WebView(this), incognito)
        configureWebView(tab)
        tabs.add(tab)
        switchToTab(tabs.size - 1)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(tab: BrowserTab) {
        val webView = tab.webView
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.settings.apply {
            javaScriptEnabled = settings.javaScript
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            textZoom = settings.textZoom
            userAgentString = desktopUserAgentOrDefault(tab.desktopMode)
        }
        webView.isFocusableInTouchMode = true
        webView.webViewClient = TabWebViewClient(tab)
        webView.webChromeClient = TabWebChromeClient(tab)
        webView.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, _ ->
            enqueueDownload(downloadUrl, userAgent, contentDisposition, mimetype)
        }
        webView.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            if (tab !== currentTabOrNull()) return@setFindListener
            findCount.text = if (numberOfMatches > 0) {
                getString(R.string.find_count, activeMatchOrdinal + 1, numberOfMatches)
            } else {
                ""
            }
        }
    }

    private fun desktopUserAgentOrDefault(desktop: Boolean): String =
        if (desktop) {
            DESKTOP_USER_AGENT
        } else {
            WebSettings.getDefaultUserAgent(this)
        }

    private fun applyDesktopMode(tab: BrowserTab) {
        tab.webView.settings.userAgentString = desktopUserAgentOrDefault(tab.desktopMode)
        tab.webView.reload()
    }

    private fun switchToTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        container.removeAllViews()
        container.addView(tab.webView)
        currentTab = index
        val url = tab.webView.url
        addressBar.setText(if (url == SettingsStore.HOME_BASE_URL) "" else (url ?: ""))
        bookmarkButton.setImageResource(
            if (url != null && BrowserStore.isBookmarked(this, url)) {
                R.drawable.ic_star_filled
            } else {
                R.drawable.ic_star
            }
        )
        tabsButton.text = tabs.size.toString()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val closingCurrent = index == currentTab
        val tab = tabs.removeAt(index)
        if (closingCurrent) container.removeAllViews()
        tab.webView.stopLoading()
        tab.webView.destroy()
        if (tabs.isEmpty()) {
            finish()
            return
        }
        if (closingCurrent) {
            switchToTab(index.coerceAtMost(tabs.size - 1))
        } else {
            if (index < currentTab) currentTab--
            tabsButton.text = tabs.size.toString()
        }
    }

    private fun loadHome() {
        settings = SettingsStore.load(this)
        updateSystemBarAppearance()
        val webView = activeWebView() ?: return
        val sites = if (settings.homeTiles) topSites() else emptyList()
        if (sites.isEmpty()) {
            webView.loadUrl(SettingsStore.engineHome(settings.searchEngine))
        } else {
            webView.loadDataWithBaseURL(
                SettingsStore.HOME_BASE_URL,
                buildHomeHtml(sites),
                "text/html",
                "UTF-8",
                null
            )
        }
    }

    private fun topSites(): List<StoredLink> {
        val byHost = LinkedHashMap<String, StoredLink>()
        for (entry in BrowserStore.history(this)) {
            val host = Uri.parse(entry.url).host ?: continue
            if (!byHost.containsKey(host)) {
                byHost[host] = entry
            }
        }
        return byHost.values.take(HOME_TILES_COUNT)
    }

    private fun buildHomeHtml(sites: List<StoredLink>): String {
        val tiles = sites.joinToString("") { site ->
            val title = escapeHtml(site.title.ifBlank { site.url })
            "<a class=\"tile\" href=\"${escapeHtml(site.url)}\"><span>$title</span></a>"
        }
        val hint = escapeHtml(getString(R.string.home_hint))
        val title = escapeHtml(getString(R.string.home_title))
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { font-family: sans-serif; margin: 0; padding: 24px 16px; }
              h1 { font-size: 20px; margin: 0 0 4px; }
              p { opacity: 0.6; font-size: 13px; margin: 0 0 20px; }
              .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 12px; }
              .tile { display: block; padding: 16px; border-radius: 12px; text-decoration: none;
                      font-size: 14px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
                      background: rgba(128,128,128,0.14); color: inherit; }
              @media (prefers-color-scheme: dark) { body { background: #121212; color: #eee; } }
              @media (prefers-color-scheme: light) { body { background: #fafafa; color: #222; } }
            </style></head><body>
            <h1>$title</h1><p>$hint</p><div class="grid">$tiles</div></body></html>
        """.trimIndent()
    }

    private fun escapeHtml(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun openAddress(input: String) {
        val url = normalizeAddress(input)
        addressBar.setText(url)
        activeWebView()?.loadUrl(url)
    }

    private fun normalizeAddress(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.')
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            SettingsStore.searchUrl(settings.searchEngine, trimmed)
        }
    }

    private fun toggleBookmark() {
        val tab = currentTabOrNull() ?: return
        val url = tab.webView.url ?: return
        if (BrowserStore.isBookmarked(this, url)) {
            BrowserStore.removeBookmark(this, url)
            Toast.makeText(this, R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
            bookmarkButton.setImageResource(R.drawable.ic_star)
        } else {
            BrowserStore.addBookmark(this, url, tab.title.ifBlank { url })
            Toast.makeText(this, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
            bookmarkButton.setImageResource(R.drawable.ic_star_filled)
        }
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, MENU_NEW_TAB, 0, R.string.menu_new_tab)
        popup.menu.add(0, MENU_INCOGNITO, 1, R.string.menu_new_incognito)
        popup.menu.add(0, MENU_BOOKMARKS, 2, R.string.menu_bookmarks)
        popup.menu.add(0, MENU_HISTORY, 3, R.string.menu_history)
        popup.menu.add(0, MENU_FIND, 4, R.string.menu_find)
        val desktopItem = popup.menu.add(0, MENU_DESKTOP, 5, R.string.menu_desktop)
        desktopItem.isCheckable = true
        desktopItem.isChecked = currentTabOrNull()?.desktopMode == true
        popup.menu.add(0, MENU_SETTINGS, 6, R.string.menu_settings)
        popup.menu.add(0, MENU_VPN, 7, R.string.menu_vpn)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_NEW_TAB -> {
                    newTab()
                    loadHome()
                    true
                }
                MENU_INCOGNITO -> {
                    newTab(incognito = true)
                    Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
                    true
                }
                MENU_BOOKMARKS -> {
                    showBookmarksDialog()
                    true
                }
                MENU_HISTORY -> {
                    showHistoryDialog()
                    true
                }
                MENU_FIND -> {
                    showFindBar()
                    true
                }
                MENU_DESKTOP -> {
                    currentTabOrNull()?.let { tab ->
                        tab.desktopMode = !tab.desktopMode
                        applyDesktopMode(tab)
                    }
                    true
                }
                MENU_SETTINGS -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                MENU_VPN -> {
                    startActivity(Intent(this, VpnActivity::class.java))
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showFindBar() {
        findBar.visibility = View.VISIBLE
        findInput.requestFocus()
        val text = findInput.text.toString()
        if (text.isNotEmpty()) {
            activeWebView()?.findAllAsync(text)
        }
    }

    private fun hideFindBar() {
        findBar.visibility = View.GONE
        activeWebView()?.findAllAsync("")
        findCount.text = ""
        hideKeyboard()
    }

    private fun hideKeyboard() {
        currentFocus?.let { focus ->
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(focus.windowToken, 0)
        }
    }

    private fun showTabsDialog() {
        val titles = tabs.mapIndexed { index, tab ->
            val base = tab.title.ifBlank { tab.webView.url ?: getString(R.string.tab_empty_title) }
            val prefix = if (tab.incognito) getString(R.string.tab_incognito_prefix) else ""
            "${index + 1}. $prefix$base"
        }
        val listView = ListView(this)
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, titles)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.menu_tabs)
            .setView(listView)
            .setPositiveButton(R.string.menu_new_tab) { _, _ ->
                newTab()
                loadHome()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        listView.setOnItemClickListener { _, _, which, _ ->
            dialog.dismiss()
            switchToTab(which)
        }
        listView.setOnItemLongClickListener { _, _, which, _ ->
            dialog.dismiss()
            closeTab(which)
            true
        }
        dialog.show()
    }

    private fun showBookmarksDialog() {
        val bookmarks = BrowserStore.bookmarks(this)
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, R.string.bookmarks_empty, Toast.LENGTH_SHORT).show()
            return
        }
        showStoredListDialog(
            titleRes = R.string.menu_bookmarks,
            items = bookmarks.map { it.title.ifBlank { it.url } },
            onSelect = { position -> openAddress(bookmarks[position].url) },
            onLongPress = { position ->
                BrowserStore.removeBookmark(this, bookmarks[position].url)
                Toast.makeText(this, R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showHistoryDialog() {
        val history = BrowserStore.history(this)
        if (history.isEmpty()) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show()
            return
        }
        showStoredListDialog(
            titleRes = R.string.menu_history,
            items = history.map { it.title.ifBlank { it.url } },
            onSelect = { position -> openAddress(history[position].url) },
            onLongPress = null,
            neutralAction = getString(R.string.clear_history) to { _ ->
                BrowserStore.clearHistory(this)
                Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showStoredListDialog(
        titleRes: Int,
        items: List<String>,
        onSelect: (Int) -> Unit,
        onLongPress: ((Int) -> Unit)? = null,
        neutralAction: Pair<String, (Int) -> Unit>? = null
    ) {
        val listView = ListView(this)
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
        val builder = AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setView(listView)
            .setNegativeButton(R.string.cancel, null)
        if (neutralAction != null) {
            builder.setNeutralButton(neutralAction.first) { _, _ -> neutralAction.second(0) }
        }
        val dialog = builder.create()
        listView.setOnItemClickListener { _, _, which, _ ->
            dialog.dismiss()
            onSelect(which)
        }
        if (onLongPress != null) {
            listView.setOnItemLongClickListener { _, _, which, _ ->
                onLongPress(which)
                true
            }
        }
        dialog.show()
    }

    private fun enqueueDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimetype: String?
    ) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimetype)
            val cookies = CookieManager.getInstance().getCookie(url)
            if (!cookies.isNullOrBlank()) {
                request.addRequestHeader("cookie", cookies)
            }
            if (!userAgent.isNullOrBlank()) {
                request.addRequestHeader("User-Agent", userAgent)
            }
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(this, getString(R.string.download_started, fileName), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private inner class TabWebViewClient(private val tab: BrowserTab) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (url.scheme == "http" || url.scheme == "https") return false
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url))
            } catch (_: Exception) {
            }
            return true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            val finalUrl = url ?: view?.url ?: return
            tab.title = view?.title ?: ""
            if (tab === currentTabOrNull()) {
                addressBar.setText(if (finalUrl == SettingsStore.HOME_BASE_URL) "" else finalUrl)
                bookmarkButton.setImageResource(
                    if (BrowserStore.isBookmarked(this@MainActivity, finalUrl)) {
                        R.drawable.ic_star_filled
                    } else {
                        R.drawable.ic_star
                    }
                )
            }
            if (!tab.incognito && finalUrl.startsWith("http") && finalUrl != SettingsStore.HOME_BASE_URL) {
                BrowserStore.addHistory(this@MainActivity, finalUrl, tab.title)
            }
        }
    }

    private inner class TabWebChromeClient(private val tab: BrowserTab) : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            if (tab !== currentTabOrNull()) return
            progressBar.progress = newProgress
            progressBar.isVisible = newProgress < 100
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            tab.title = title ?: tab.title
        }
    }

    companion object {
        private const val MENU_NEW_TAB = 1
        private const val MENU_INCOGNITO = 2
        private const val MENU_BOOKMARKS = 3
        private const val MENU_HISTORY = 4
        private const val MENU_FIND = 5
        private const val MENU_DESKTOP = 6
        private const val MENU_SETTINGS = 7
        private const val MENU_VPN = 8
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64; rv:115.0) Gecko/20100101 Firefox/115.0"
        private const val HOME_TILES_COUNT = 8
        private var nextTabId = 1L
    }
}
