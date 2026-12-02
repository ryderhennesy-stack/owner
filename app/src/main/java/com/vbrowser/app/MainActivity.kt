package com.vbrowser.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import android.graphics.Color
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var root: ViewGroup
    private lateinit var bottomBar: View
    private lateinit var container: FrameLayout
    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabsButton: TextView
    private lateinit var incognitoBadge: TextView
    private lateinit var bookmarkButton: ImageButton
    private lateinit var findBar: View
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private lateinit var suggestionsPanel: LinearLayout
    private lateinit var pullRefresh: SwipeRefreshLayout

    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTab = -1
    private var settings = BrowserSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = SettingsStore.load(this)
        AppTheme.apply(settings.theme)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        root = findViewById(R.id.main_root)
        bottomBar = findViewById(R.id.bottom_bar)
        container = findViewById(R.id.web_container)
        addressBar = findViewById(R.id.address_bar)
        progressBar = findViewById(R.id.progress_bar)
        tabsButton = findViewById(R.id.button_tabs)
        incognitoBadge = findViewById(R.id.incognito_badge)
        bookmarkButton = findViewById(R.id.button_bookmark)
        findBar = findViewById(R.id.find_bar)
        findInput = findViewById(R.id.find_input)
        findCount = findViewById(R.id.find_count)
        suggestionsPanel = findViewById(R.id.suggestions_panel)
        pullRefresh = findViewById(R.id.pull_refresh)
        pullRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.primary))
        pullRefresh.setOnRefreshListener {
            haptic()
            activeWebView()?.reload()
        }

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
        addressBar.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                updateSuggestions()
            }
        })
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
        findViewById<ImageView>(R.id.address_icon).setOnClickListener {
            addressBar.requestFocus()
        }
        bookmarkButton.setOnClickListener { toggleBookmark() }
        tabsButton.setOnClickListener { showTabsSheet() }
        findViewById<ImageButton>(R.id.button_menu).setOnClickListener {
            showMenuSheet()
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
                if (fullscreenView != null) {
                    exitFullscreen()
                    return
                }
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
            pullRefresh.setPadding(bars.left, bars.top, bars.right, 0)
            bottomBar.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }
        updateSystemBarAppearance()
    }

    private fun isDarkTheme(): Boolean = when (settings.theme) {
        BrowserSettings.THEME_LIGHT -> false
        BrowserSettings.THEME_DARK -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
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
            loadsImagesAutomatically = !settings.dataSaver
            userAgentString = desktopUserAgentOrDefault(tab.desktopMode)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, isDarkTheme())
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
        webView.setOnLongClickListener {
            val result = webView.hitTestResult
            val extra = result.extra
            val isLink = result.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
            if (extra != null && isLink) {
                showLinkMenu(extra)
                true
            } else {
                false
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
        if (this::suggestionsPanel.isInitialized) suggestionsPanel.isVisible = false
        val url = tab.webView.url
        addressBar.setText(if (url == SettingsStore.HOME_BASE_URL) "" else (url ?: ""))
        bookmarkButton.setImageResource(
            if (url != null && BrowserStore.isBookmarked(this, url)) {
                R.drawable.ic_star_filled
            } else {
                R.drawable.ic_star
            }
        )
        incognitoBadge.isVisible = tab.incognito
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
            val host = Uri.parse(site.url).host.orEmpty().removePrefix("www.")
            val letter = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: "#"
            val hue = (host.hashCode() % 360 + 360) % 360
            val label = escapeHtml(host)
            """<a class="tile" href="${escapeHtml(site.url)}">
                <span class="avatar" style="background:hsl($hue,58%,52%)">$letter</span>
                <span class="label">$label</span>
            </a>"""
        }
        val searchPrefix = escapeHtml(SettingsStore.searchPrefix(settings.searchEngine))
        val dialTitle = escapeHtml(getString(R.string.home_title))
        val hint = escapeHtml(getString(R.string.home_hint))
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              * { box-sizing: border-box; }
              body { margin: 0; min-height: 100vh; font-family: sans-serif;
                     display: flex; flex-direction: column; align-items: center;
                     padding: 9vh 20px 40px; }
              .logo { width: 84px; height: 84px; border-radius: 26px; display: flex;
                      align-items: center; justify-content: center; margin-bottom: 10px;
                      background: linear-gradient(135deg, #7C4DFF, #4C6FFF);
                      color: #fff; font-size: 44px; font-weight: 700;
                      box-shadow: 0 14px 34px rgba(76,111,255,0.4); }
              .brand { font-size: 22px; font-weight: 700; letter-spacing: 0.5px;
                       margin: 16px 0 6px; }
              .greet { font-size: 13px; opacity: 0.5; margin: 0 0 26px; }
              .search { width: 100%; max-width: 560px; display: flex; align-items: center;
                        border-radius: 30px; padding: 4px 8px 4px 20px; margin-bottom: 42px;
                        background: rgba(128,128,128,0.12);
                        border: 1px solid rgba(128,128,128,0.14); }
              .search input { flex: 1; border: 0; outline: 0; background: transparent;
                              font-size: 16px; padding: 13px 8px; color: inherit; }
              .search button { border: 0; border-radius: 26px; padding: 11px 24px;
                               background: linear-gradient(135deg, #7C4DFF, #4C6FFF);
                               color: #fff; font-size: 15px; font-weight: 600;
                               cursor: pointer; }
              .dial-title { align-self: flex-start; max-width: 560px; width: 100%;
                            font-size: 12px; font-weight: 700; letter-spacing: 1.6px;
                            text-transform: uppercase; opacity: 0.45; margin: 0 0 18px; }
              .grid { width: 100%; max-width: 560px; display: grid;
                      grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
                      gap: 26px 10px; }
              .tile { display: flex; flex-direction: column; align-items: center;
                      text-decoration: none; color: inherit; }
              .avatar { width: 64px; height: 64px; border-radius: 22px; display: flex;
                        align-items: center; justify-content: center; color: #fff;
                        font-size: 26px; font-weight: 700;
                        box-shadow: 0 8px 18px rgba(0,0,0,0.18);
                        transition: transform 0.15s ease; }
              .tile:active .avatar { transform: scale(0.93); }
              .label { font-size: 12px; margin-top: 9px; max-width: 96px;
                       overflow: hidden; text-overflow: ellipsis; white-space: nowrap; opacity: 0.85; }
              @media (prefers-color-scheme: dark) {
                body { background: radial-gradient(120% 80% at 50% 0%, #232B4D 0%, #0E111B 62%);
                       color: #ECEEF8; }
                .search { background: rgba(255,255,255,0.08);
                          border-color: rgba(255,255,255,0.08); }
              }
              @media (prefers-color-scheme: light) {
                body { background: radial-gradient(120% 80% at 50% 0%, #E8EDFF 0%, #FAFBFF 62%);
                       color: #1C1B22; }
              }
            </style></head><body>
            <div class="logo">V</div>
            <div class="brand">VBrowser</div>
            <div class="greet">$hint</div>
            <form class="search" onsubmit="return go()">
              <input id="q" type="text" autocomplete="off" autofocus placeholder="$dialTitle">
              <button type="submit">&#8594;</button>
            </form>
            <div class="dial-title">$dialTitle</div>
            <div class="grid">$tiles</div>
            <script>
              var PREFIX = "$searchPrefix";
              function go() {
                var q = document.getElementById('q').value.trim();
                if (!q) return false;
                location.href = PREFIX + encodeURIComponent(q);
                return false;
              }
            </script>
            </body></html>
        """.trimIndent()
    }

    private fun escapeHtml(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun enterFullscreen(view: View?, callback: WebChromeClient.CustomViewCallback?) {
        val custom = view ?: return
        if (fullscreenView != null) {
            callback?.onCustomViewHidden()
            return
        }
        fullscreenView = custom
        fullscreenCallback = callback
        findBar.isVisible = false
        suggestionsPanel.isVisible = false
        bottomBar.isVisible = false
        pullRefresh.isVisible = false
        root.addView(
            custom,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        haptic()
    }

    private fun exitFullscreen() {
        val custom = fullscreenView ?: return
        fullscreenView = null
        fullscreenCallback = null
        root.removeView(custom)
        bottomBar.isVisible = true
        pullRefresh.isVisible = true
        haptic()
    }

    private fun haptic() {
        root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun openAddress(input: String) {
        val url = normalizeAddress(input)
        suggestionsPanel.isVisible = false
        addressBar.setText(url)
        activeWebView()?.loadUrl(url)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(addressBar.windowToken, 0)
    }

    private fun updateSuggestions() {
        val query = addressBar.text.toString().trim()
        if (query.isEmpty()) {
            suggestionsPanel.isVisible = false
            return
        }
        val seen = HashSet<String>()
        val matches = (BrowserStore.bookmarks(this) + BrowserStore.history(this))
            .filter { it.url.contains(query, true) || it.title.contains(query, true) }
            .filter { seen.add(it.url) }
            .take(SUGGESTIONS_COUNT)
        if (matches.isEmpty()) {
            suggestionsPanel.isVisible = false
            return
        }
        suggestionsPanel.removeAllViews()
        matches.forEach { entry ->
            suggestionsPanel.addView(buildSuggestionRow(entry))
        }
        suggestionsPanel.isVisible = true
    }

    private fun buildSuggestionRow(entry: StoredLink): LinearLayout {
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(dp(12), dp(8), dp(12), dp(8))
        row.isClickable = true
        row.background = rippleDrawable()
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        val title = TextView(this)
        title.text = entry.title.ifBlank { entry.url }
        title.textSize = 15f
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        title.maxLines = 1
        val url = TextView(this)
        url.text = entry.url
        url.textSize = 13f
        url.maxLines = 1
        row.addView(title)
        row.addView(url)
        row.setOnClickListener {
            openAddress(entry.url)
        }
        return row
    }

    private fun showLinkMenu(url: String) {
        val items = resources.getStringArray(R.array.link_menu_items)
        AlertDialog.Builder(this)
            .setTitle(Uri.parse(url).host ?: url)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> openLinkInNewTab(url, incognito = false)
                    1 -> openLinkInNewTab(url, incognito = true)
                    2 -> copyToClipboard(url)
                    3 -> shareLink(url)
                }
            }
            .show()
    }

    private fun openLinkInNewTab(url: String, incognito: Boolean) {
        newTab(incognito = incognito)
        activeWebView()?.loadUrl(url)
        if (incognito) {
            Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("url", text))
        Toast.makeText(this, R.string.toast_link_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareLink(url: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.menu_share)))
    }

    private fun showDeviceDialog() {
        val info = DeviceMonitor.deviceInfo(this)
        val rows = listOf(
            R.string.device_manufacturer to info.manufacturer,
            R.string.device_model to info.model,
            R.string.device_android to "${info.androidVersion} (API ${info.sdk})",
            R.string.device_patch to info.securityPatch,
            R.string.device_build to info.buildId,
            R.string.device_kernel to info.kernel,
            R.string.device_screen to info.screen,
            R.string.device_cpu to "${info.cpu}, ${info.cores}",
            R.string.device_webview to info.webviewVersion
        )
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val scroll = ScrollView(this)
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(20), dp(12), dp(20), dp(12))
        rows.forEach { (labelRes, value) ->
            val label = TextView(this)
            label.text = getString(labelRes)
            label.textSize = 13f
            label.setTextColor(Color.parseColor("#5F6368"))
            val valueView = TextView(this)
            valueView.text = value
            valueView.textSize = 15f
            valueView.setTextIsSelectable(true)
            valueView.setPadding(0, 0, 0, dp(10))
            column.addView(label)
            column.addView(valueView)
        }
        scroll.addView(column)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_device_section)
            .setView(scroll)
            .setPositiveButton(R.string.cancel, null)
            .show()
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

    private class SheetTile(
        val labelRes: Int,
        val iconRes: Int,
        val isActive: Boolean,
        val action: () -> Unit
    )

    private class SheetRow(
        val labelRes: Int,
        val iconRes: Int,
        val action: () -> Unit
    )

    private fun avatarColor(seed: String): Int {
        val hue = ((seed.hashCode() % 360) + 360) % 360
        return ColorUtils.HSLToColor(floatArrayOf(hue / 360f, 0.55f, 0.5f))
    }

    private fun avatarDrawable(seed: String, radiusPx: Int): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(avatarColor(seed))
        }
    }

    private fun siteHeader(): LinearLayout? {
        val tab = currentTabOrNull() ?: return null
        val url = tab.webView.url ?: return null
        if (url == SettingsStore.HOME_BASE_URL) return null
        val host = Uri.parse(url).host ?: return null
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(14))
        }
        val avatar = TextView(this).apply {
            text = host.removePrefix("www.").firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = avatarDrawable(host, dp(12))
            setTextColor(Color.WHITE)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        val title = TextView(this).apply {
            text = tab.title.ifBlank { host }
            textSize = 15f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val hostView = TextView(this).apply {
            text = host
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            alpha = 0.6f
        }
        column.addView(title)
        column.addView(hostView)
        header.addView(avatar)
        header.addView(column)
        return header
    }

    private fun dividerView(dp: (Int) -> Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { setMargins(dp(14), dp(2), dp(14), dp(2)) }
            alpha = 0.15f
            setBackgroundColor(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface)
            )
        }
    }

    private fun showMenuSheet() {
        val dialog = BottomSheetDialog(this)
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(10), dp(6), dp(24))
        }
        siteHeader()?.let {
            sheet.addView(it)
            sheet.addView(dividerView(dp))
        }
        val tiles = listOf(
            SheetTile(R.string.menu_new_tab, R.drawable.ic_plus, false) {
                newTab()
                loadHome()
            },
            SheetTile(R.string.menu_new_incognito, R.drawable.ic_incognito, false) {
                newTab(incognito = true)
                Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
            },
            SheetTile(R.string.menu_find, R.drawable.ic_search, false) {
                showFindBar()
            },
            SheetTile(R.string.menu_desktop, R.drawable.ic_desktop, currentTabOrNull()?.desktopMode == true) {
                currentTabOrNull()?.let { tab ->
                    tab.desktopMode = !tab.desktopMode
                    applyDesktopMode(tab)
                }
            }
        )
        val tileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(6), dp(6), dp(4))
        }
        tiles.forEach { tile -> tileRow.addView(createMenuTile(dialog, tile, dp)) }
        sheet.addView(tileRow)
        sheet.addView(dividerView(dp))
        val rows = listOf(
            SheetRow(R.string.home_description, R.drawable.ic_home) { loadHome() },
            SheetRow(R.string.menu_bookmarks, R.drawable.ic_star) { showBookmarksDialog() },
            SheetRow(R.string.menu_history, R.drawable.ic_history) { showHistoryDialog() },
            SheetRow(R.string.menu_share, R.drawable.ic_share) {
                val tab = currentTabOrNull()
                val url = tab?.webView?.url
                if (!url.isNullOrBlank()) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                        putExtra(Intent.EXTRA_SUBJECT, tab.title)
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.menu_share)))
                }
            },
            SheetRow(R.string.menu_copy_link, R.drawable.ic_copy) {
                val url = currentTabOrNull()?.webView?.url
                if (!url.isNullOrBlank()) {
                    copyToClipboard(url)
                }
            },
            SheetRow(R.string.menu_vpn_short, R.drawable.ic_vpn) {
                startActivity(Intent(this, VpnActivity::class.java))
            },
            SheetRow(R.string.settings_device_section, R.drawable.ic_phone) {
                showDeviceDialog()
            },
            SheetRow(R.string.menu_settings, R.drawable.ic_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        )
        rows.forEach { row -> sheet.addView(createMenuRow(dialog, row, dp)) }
        dialog.setContentView(sheet)
        dialog.show()
    }

    private fun createMenuTile(dialog: BottomSheetDialog, tile: SheetTile, dp: (Int) -> Int): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(2), dp(8), dp(2), dp(8))
            isClickable = true
            isFocusable = true
            background = rippleDrawable()
        }
        val icon = ImageView(this).apply {
            setImageResource(tile.iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            background = ContextCompat.getDrawable(context, R.drawable.bg_menu_circle)
            scaleType = ImageView.ScaleType.CENTER
            setColorFilter(
                MaterialColors.getColor(
                    this,
                    if (tile.isActive) com.google.android.material.R.attr.colorPrimary
                    else com.google.android.material.R.attr.colorOnSurfaceVariant
                )
            )
        }
        val label = TextView(this).apply {
            setText(tile.labelRes)
            textSize = 11f
            maxLines = 1
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
            if (tile.isActive) {
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            }
        }
        cell.addView(icon)
        cell.addView(label)
        cell.setOnClickListener {
            dialog.dismiss()
            haptic()
            tile.action()
        }
        return cell
    }

    private fun createMenuRow(dialog: BottomSheetDialog, row: SheetRow, dp: (Int) -> Int): LinearLayout {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            isClickable = true
            isFocusable = true
            background = rippleDrawable()
        }
        val icon = ImageView(this).apply {
            setImageResource(row.iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            background = ContextCompat.getDrawable(context, R.drawable.bg_menu_square)
            scaleType = ImageView.ScaleType.CENTER
            setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        }
        val label = TextView(this).apply {
            setText(row.labelRes)
            textSize = 15f
            maxLines = 1
            setPadding(dp(14), 0, 0, 0)
        }
        item.addView(icon)
        item.addView(label)
        item.setOnClickListener {
            dialog.dismiss()
            haptic()
            row.action()
        }
        return item
    }

    private fun rippleDrawable(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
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

    private fun showTabsSheet() {
        val dialog = BottomSheetDialog(this)
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(20))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.tabs_sheet_title) + " \u00b7 " + tabs.size
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(title)
        header.addView(sheetTextButton(R.string.tabs_close_all) {
            dialog.dismiss()
            closeAllTabs()
        })
        sheet.addView(header)
        val grid = GridLayout(this).apply {
            columnCount = 2
            setPadding(0, dp(12), 0, dp(8))
        }
        val cardWidth = (resources.displayMetrics.widthPixels - dp(32) - dp(8)) / 2
        tabs.forEachIndexed { index, tab ->
            grid.addView(createTabCard(dialog, index, tab, cardWidth, dp))
        }
        val scroll = ScrollView(this)
        scroll.addView(grid)
        sheet.addView(scroll)
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        footer.addView(sheetTextButton(R.string.menu_new_tab) {
            dialog.dismiss()
            newTab()
            loadHome()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(sheetTextButton(R.string.menu_new_incognito) {
            dialog.dismiss()
            newTab(incognito = true)
            Toast.makeText(this, R.string.incognito_started, Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        sheet.addView(footer)
        dialog.setContentView(sheet)
        dialog.show()
    }

    private fun createTabCard(
        dialog: BottomSheetDialog,
        index: Int,
        tab: BrowserTab,
        cardWidth: Int,
        dp: (Int) -> Int
    ): LinearLayout {
        val selected = index == currentTab
        val host = Uri.parse(tab.webView.url.orEmpty()).host.orEmpty()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(
                context,
                if (selected) R.drawable.bg_tab_card_selected else R.drawable.bg_tab_card
            )
            setPadding(dp(12), dp(12), dp(8), dp(14))
            layoutParams = GridLayout.LayoutParams().apply {
                width = cardWidth
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            isClickable = true
            isFocusable = true
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val seed = host.ifBlank { "v" }
        val letter = seed.removePrefix("www.").firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
        val avatar = TextView(this).apply {
            text = letter
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = avatarDrawable(seed, dp(12))
            setTextColor(Color.WHITE)
        }
        val close = ImageButton(this).apply {
            setImageResource(R.drawable.ic_close)
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        }
        row.addView(avatar)
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(close)
        card.addView(row)
        val prefix = if (tab.incognito) getString(R.string.tab_incognito_prefix) else ""
        val title = TextView(this).apply {
            text = prefix + tab.title.ifBlank { tab.webView.url ?: getString(R.string.tab_empty_title) }
            textSize = 14f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        }
        card.addView(title)
        val hostView = TextView(this).apply {
            text = host
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            alpha = 0.6f
            setPadding(0, dp(2), 0, 0)
        }
        card.addView(hostView)
        card.setOnClickListener {
            dialog.dismiss()
            switchToTab(index)
        }
        close.setOnClickListener {
            dialog.dismiss()
            closeTab(index)
        }
        return card
    }

    private fun sheetTextButton(labelRes: Int, onClick: () -> Unit): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            setText(labelRes)
            textSize = 15f
            gravity = android.view.Gravity.CENTER
            setPadding(0, (14 * density).toInt(), 0, (14 * density).toInt())
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            isClickable = true
            isFocusable = true
            background = rippleDrawable()
            setOnClickListener { onClick() }
        }
    }

    private fun closeAllTabs() {
        while (tabs.size > 1) {
            closeTab(tabs.size - 1)
        }
        currentTabOrNull()?.webView?.stopLoading()
        loadHome()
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
            if (fullscreenView != null) {
                exitFullscreen()
                return true
            }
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
            if (tab === currentTabOrNull()) {
                pullRefresh.isRefreshing = false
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

        override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
            val req = request ?: return
            if (settings.sitePermissions) {
                req.grant(req.resources)
            } else {
                req.deny()
            }
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: android.webkit.GeolocationPermissions.Callback?
        ) {
            callback?.invoke(origin, settings.sitePermissions, false)
        }

        override fun onShowCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
            enterFullscreen(view, callback)
        }

        override fun onHideCustomView() {
            exitFullscreen()
        }
    }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64; rv:115.0) Gecko/20100101 Firefox/115.0"
        private const val HOME_TILES_COUNT = 12
        private const val SUGGESTIONS_COUNT = 6
        private var nextTabId = 1L
    }
}
