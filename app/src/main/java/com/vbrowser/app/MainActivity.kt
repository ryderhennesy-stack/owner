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
import android.database.Cursor
import android.graphics.Bitmap
import android.print.PrintAttributes
import android.print.PrintManager
import android.speech.RecognizerIntent
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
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
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
    private var homeOverlay: ScrollView? = null
    private lateinit var voiceLauncher: ActivityResultLauncher<Intent>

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
        voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                openAddress(text)
            }
        }
        pullRefresh.setOnRefreshListener {
            haptic()
            if (homeOverlay?.isVisible == true) {
                homeOverlay?.let { rebuildHomeContent(it) }
                pullRefresh.isRefreshing = false
            } else {
                activeWebView()?.reload()
            }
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
        findViewById<ImageButton>(R.id.button_voice).setOnClickListener {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.address_bar_hint))
                }
                voiceLauncher.launch(intent)
            } catch (_: Exception) {
                Toast.makeText(this, R.string.voice_search_failed, Toast.LENGTH_SHORT).show()
            }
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
                if (homeOverlay?.isVisible == true) {
                    val webView = activeWebView()
                    if (webView != null && webView.canGoBack()) {
                        currentTabOrNull()?.atHome = false
                        homeOverlay?.isVisible = false
                    } else if (tabs.size > 1) {
                        closeTab(currentTab)
                    } else {
                        finish()
                    }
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
            if (homeOverlay?.isVisible == true) {
                homeOverlay?.let { rebuildHomeContent(it) }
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
        var atHome: Boolean = false
        var lastErrorUrl: String? = null
        var lastScrollY: Int = 0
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
        tab.atHome = true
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
            safeBrowsingEnabled = true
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
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            if (tab !== currentTabOrNull() || fullscreenView != null) return@setOnScrollChangeListener
            if (findBar.isVisible || homeOverlay?.isVisible == true) return@setOnScrollChangeListener
            val delta = scrollY - tab.lastScrollY
            tab.lastScrollY = scrollY
            if (scrollY < 100) {
                bottomBar.isVisible = true
            } else if (delta > 14) {
                bottomBar.isVisible = false
            } else if (delta < -14) {
                bottomBar.isVisible = true
            }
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
        homeOverlay?.let { container.addView(it) }
        homeOverlay?.isVisible = tab.atHome
        currentTab = index
        if (this::suggestionsPanel.isInitialized) suggestionsPanel.isVisible = false
        val url = tab.webView.url
        addressBar.setText(if (tab.atHome) "" else (url ?: ""))
        bookmarkButton.setImageResource(
            if (!tab.atHome && url != null && BrowserStore.isBookmarked(this, url)) {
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
        showHomeOverlay()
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

    private fun ensureHomeOverlay(): ScrollView {
        homeOverlay?.let { return it }
        val overlay = ScrollView(this)
        overlay.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        homeOverlay = overlay
        container.addView(overlay)
        return overlay
    }

    private fun showHomeOverlay() {
        val tab = currentTabOrNull() ?: return
        tab.atHome = true
        val overlay = ensureHomeOverlay()
        rebuildHomeContent(overlay)
        overlay.isVisible = true
        addressBar.setText("")
        bookmarkButton.setImageResource(R.drawable.ic_star)
        hideKeyboard()
    }

    private fun rebuildHomeContent(overlay: ScrollView) {
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(28))
        }
        column.addView(buildHomeHeader(dp))
        column.addView(buildHomeSearch(dp))
        column.addView(buildHomeQuickActions(dp))
        column.addView(buildHomeDial(dp))
        column.addView(buildHomeRecent(dp))
        overlay.removeAllViews()
        overlay.addView(column)
    }

    private fun greetingTextRes(): Int =
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..17 -> R.string.home_greeting_afternoon
            in 18..22 -> R.string.home_greeting_evening
            else -> R.string.home_greeting_night
        }

    private fun buildHomeHeader(dp: (Int) -> Int): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_home_header)
            setPadding(dp(22), dp(24), dp(22), dp(24))
        }
        val clock = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = 40f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val date = TextView(this).apply {
            text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
            textSize = 13f
            setTextColor(Color.WHITE)
            alpha = 0.85f
        }
        val greeting = TextView(this).apply {
            setText(greetingTextRes())
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(14), 0, 0)
        }
        header.addView(clock)
        header.addView(date)
        header.addView(greeting)
        return header
    }

    private fun buildHomeSearch(dp: (Int) -> Int): LinearLayout {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_url_pill)
            foreground = rippleDrawable()
            setPadding(dp(16), dp(4), dp(16), dp(4))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(16), 0, 0) }
            setOnClickListener {
                addressBar.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(addressBar, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val hint = TextView(this).apply {
            setText(R.string.address_bar_hint)
            textSize = 15f
            alpha = 0.55f
            setPadding(dp(12), 0, 0, 0)
        }
        pill.addView(icon)
        pill.addView(hint)
        return pill
    }

    private fun buildHomeQuickActions(dp: (Int) -> Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(10), dp(4), dp(2))
        }
        val actions = listOf(
            SheetTile(R.string.menu_vpn_short, R.drawable.ic_vpn, false) {
                startActivity(Intent(this@MainActivity, VpnActivity::class.java))
            },
            SheetTile(R.string.menu_downloads, R.drawable.ic_download, false) {
                showDownloadsDialog()
            },
            SheetTile(R.string.menu_bookmarks, R.drawable.ic_star, false) {
                showBookmarksDialog()
            },
            SheetTile(R.string.menu_history, R.drawable.ic_history, false) {
                showHistoryDialog()
            }
        )
        actions.forEach { tile ->
            row.addView(createMenuTile(tile, dp) { tile.action() })
        }
        return row
    }

    private fun sectionLabel(labelRes: Int, dp: (Int) -> Int): TextView {
        return TextView(this).apply {
            text = getString(labelRes).uppercase()
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            alpha = 0.5f
            setPadding(dp(4), dp(16), dp(4), dp(8))
        }
    }

    private fun homeHintText(labelRes: Int, dp: (Int) -> Int): TextView {
        return TextView(this).apply {
            setText(labelRes)
            textSize = 14f
            alpha = 0.55f
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
    }

    private fun buildHomeDial(dp: (Int) -> Int): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(sectionLabel(R.string.home_dial_section, dp))
        val sites = if (settings.homeTiles) topSites().take(8) else emptyList()
        if (sites.isEmpty()) {
            column.addView(homeHintText(R.string.home_dial_empty, dp))
            return column
        }
        val grid = GridLayout(this).apply {
            columnCount = 4
        }
        sites.forEach { site ->
            grid.addView(homeDialTile(site, dp))
        }
        column.addView(grid)
        return column
    }

    private fun homeDialTile(site: StoredLink, dp: (Int) -> Int): LinearLayout {
        val host = Uri.parse(site.url).host.orEmpty()
        val seed = host.ifBlank { "v" }
        val letter = seed.removePrefix("www.").firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            setPadding(dp(4), dp(8), dp(4), dp(8))
            isClickable = true
            isFocusable = true
            background = rippleDrawable()
        }
        val avatar = TextView(this).apply {
            text = letter
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            background = avatarDrawable(seed, dp(16))
            setTextColor(Color.WHITE)
        }
        val label = TextView(this).apply {
            text = host.removePrefix("www.")
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER
            alpha = 0.8f
            setPadding(0, dp(7), 0, 0)
        }
        tile.addView(avatar)
        tile.addView(label)
        tile.setOnClickListener {
            haptic()
            openAddress(site.url)
        }
        return tile
    }

    private fun buildHomeRecent(dp: (Int) -> Int): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val recent = BrowserStore.history(this).take(4)
        if (recent.isEmpty()) {
            column.addView(sectionLabel(R.string.home_recent_section, dp))
            column.addView(homeHintText(R.string.home_recent_empty, dp))
            return column
        }
        column.addView(sectionLabel(R.string.home_recent_section, dp))
        recent.forEach { entry ->
            column.addView(homeRecentRow(entry, dp))
        }
        return column
    }

    private fun homeRecentRow(entry: StoredLink, dp: (Int) -> Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            background = rippleDrawable()
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_history)
            setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        val title = TextView(this).apply {
            text = entry.title.ifBlank { entry.url }
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val url = TextView(this).apply {
            text = entry.url
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            alpha = 0.55f
        }
        column.addView(title)
        column.addView(url)
        row.addView(icon)
        row.addView(column)
        row.setOnClickListener {
            haptic()
            openAddress(entry.url)
        }
        return row
    }

    private fun showDownloadsDialog() {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        data class DownloadItem(val id: Long, val title: String, val subtitle: String, val uri: String?, val done: Boolean)
        val items = ArrayList<DownloadItem>()
        try {
            val cursor: Cursor? = dm.query(DownloadManager.Query())
            cursor?.use { c ->
                val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val iTitle = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
                val iStatus = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                val iDone = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val iTotal = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val iUri = c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
                while (c.moveToNext()) {
                    val status = c.getInt(iStatus)
                    val isDone = status == DownloadManager.STATUS_SUCCESSFUL
                    val doneBytes = c.getLong(iDone)
                    val total = c.getLong(iTotal)
                    val subtitle = when {
                        status == DownloadManager.STATUS_FAILED -> getString(R.string.download_failed)
                        isDone -> DeviceMonitor.formatBytes(total)
                        total > 0 -> "${doneBytes * 100 / total}%"
                        else -> DeviceMonitor.formatBytes(doneBytes)
                    }
                    items.add(
                        DownloadItem(
                            c.getLong(iId),
                            c.getString(iTitle) ?: c.getString(iUri) ?: "?",
                            subtitle,
                            if (c.getString(iUri) != null) c.getString(iUri) else null,
                            isDone
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        if (items.isEmpty()) {
            Toast.makeText(this, R.string.downloads_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val scroll = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        lateinit var dialog: AlertDialog
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                background = rippleDrawable()
            }
            val icon = ImageView(this).apply {
                setImageResource(R.drawable.ic_download)
                setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            }
            val textColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(dp(12), 0, 0, 0)
            }
            val title = TextView(this).apply {
                text = item.title
                textSize = 14f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val subtitle = TextView(this).apply {
                text = item.subtitle
                textSize = 12f
                alpha = 0.55f
            }
            textColumn.addView(title)
            textColumn.addView(subtitle)
            row.addView(icon)
            row.addView(textColumn)
            row.setOnClickListener {
                if (!item.done) {
                    Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                try {
                    val uri = Uri.parse(item.uri)
                    startActivity(Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, dm.getMimeTypeForDownloadedFile(item.id))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    })
                    dialog.dismiss()
                } catch (_: Exception) {
                    Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
                }
            }
            row.setOnLongClickListener {
                try {
                    dm.remove(item.id)
                    Toast.makeText(this, R.string.downloads_removed, Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    showDownloadsDialog()
                } catch (_: Exception) {
                }
                true
            }
            column.addView(row)
        }
        scroll.addView(column)
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.menu_downloads)
            .setView(scroll)
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun savePageAsPdf() {
        val tab = currentTabOrNull() ?: return
        val title = tab.title.ifBlank { getString(R.string.app_name) }
        val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
        printManager.print(
            title,
            tab.webView.createPrintDocumentAdapter(title),
            PrintAttributes.Builder().build()
        )
    }

    private fun buildErrorHtml(failedUrl: String): String {
        val title = escapeHtml(getString(R.string.error_page_title))
        val hint = escapeHtml(getString(R.string.error_page_hint))
        val retry = escapeHtml(getString(R.string.error_page_retry))
        val jsUrl = failedUrl.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\x3c").replace(">", "\\x3e")
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              * { box-sizing: border-box; }
              body { margin: 0; min-height: 100vh; font-family: sans-serif;
                     display: flex; flex-direction: column; align-items: center;
                     justify-content: center; padding: 32px; text-align: center; }
              .badge { width: 88px; height: 88px; border-radius: 30px;
                       background: linear-gradient(135deg, #7C4DFF, #4C6FFF);
                       color: #fff; font-size: 44px; font-weight: 700;
                       display: flex; align-items: center; justify-content: center;
                       box-shadow: 0 14px 34px rgba(76,111,255,0.35); }
              h1 { font-size: 21px; margin: 24px 0 8px; }
              p { font-size: 14px; opacity: 0.6; margin: 0 0 28px; }
              button { border: 0; border-radius: 26px; padding: 13px 34px;
                       background: linear-gradient(135deg, #7C4DFF, #4C6FFF);
                       color: #fff; font-size: 15px; font-weight: 600; cursor: pointer; }
              @media (prefers-color-scheme: dark) { body { background: #0E111B; color: #ECEEF8; } }
              @media (prefers-color-scheme: light) { body { background: #FAFBFF; color: #1C1B22; } }
            </style></head><body>
            <div class="badge">!</div>
            <h1>$title</h1>
            <p>$hint</p>
            <button onclick="retry()">$retry</button>
            <script>
              function retry() { location.href = "$jsUrl"; }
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
        currentTabOrNull()?.atHome = false
        homeOverlay?.isVisible = false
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
        currentTabOrNull()?.atHome = false
        homeOverlay?.isVisible = false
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
            },
            SheetTile(R.string.menu_theme_short, R.drawable.ic_moon, false) {
                val next = when (settings.theme) {
                    BrowserSettings.THEME_SYSTEM -> BrowserSettings.THEME_LIGHT
                    BrowserSettings.THEME_LIGHT -> BrowserSettings.THEME_DARK
                    else -> BrowserSettings.THEME_SYSTEM
                }
                settings = settings.copy(theme = next)
                SettingsStore.save(this, settings)
                AppTheme.apply(next)
            }
        )
        val tileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(6), dp(6), dp(4))
        }
        tiles.forEach { tile ->
            tileRow.addView(createMenuTile(tile, dp) {
                dialog.dismiss()
                tile.action()
            })
        }
        sheet.addView(tileRow)
        sheet.addView(dividerView(dp))
        val rows = listOf(
            SheetRow(R.string.home_description, R.drawable.ic_home) { loadHome() },
            SheetRow(R.string.menu_downloads, R.drawable.ic_download) { showDownloadsDialog() },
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
            SheetRow(R.string.menu_save_pdf, R.drawable.ic_doc) { savePageAsPdf() },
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

    private fun createMenuTile(tile: SheetTile, dp: (Int) -> Int, onClick: () -> Unit): LinearLayout {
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
            haptic()
            onClick()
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
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            tab.lastErrorUrl = null
            tab.atHome = false
            if (tab === currentTabOrNull()) {
                homeOverlay?.isVisible = false
                bottomBar.isVisible = true
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (!request.isForMainFrame) return
            val failed = request.url.toString()
            tab.lastErrorUrl = failed
            view.loadDataWithBaseURL(failed, buildErrorHtml(failed), "text/html", "UTF-8", null)
        }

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
            if (!tab.incognito && finalUrl.startsWith("http") &&
                finalUrl != SettingsStore.HOME_BASE_URL && tab.lastErrorUrl == null
            ) {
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
