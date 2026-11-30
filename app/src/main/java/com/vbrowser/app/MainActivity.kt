package com.vbrowser.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var container: ViewGroup
    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabsButton: android.widget.Button
    private lateinit var bookmarkButton: ImageButton

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTab = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        container = findViewById(R.id.web_container)
        addressBar = findViewById(R.id.address_bar)
        progressBar = findViewById(R.id.progress_bar)
        tabsButton = findViewById(R.id.button_tabs)
        bookmarkButton = findViewById(R.id.button_bookmark)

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

        findViewById<ImageButton>(R.id.button_back).setOnClickListener {
            currentTabOrNull()?.webView?.let { if (it.canGoBack()) it.goBack() }
        }
        findViewById<ImageButton>(R.id.button_forward).setOnClickListener {
            currentTabOrNull()?.webView?.let { if (it.canGoForward()) it.goForward() }
        }
        findViewById<ImageButton>(R.id.button_reload).setOnClickListener {
            currentTabOrNull()?.webView?.reload()
        }
        findViewById<ImageButton>(R.id.button_home).setOnClickListener {
            loadInCurrent(getString(R.string.home_url))
        }
        findViewById<ImageButton>(R.id.button_vpn).setOnClickListener {
            startActivity(Intent(this, VpnActivity::class.java))
        }
        bookmarkButton.setOnClickListener { toggleBookmark() }
        tabsButton.setOnClickListener { showTabsDialog() }
        findViewById<ImageButton>(R.id.button_menu).setOnClickListener { view ->
            showMenu(view)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val webView = currentTabOrNull()?.webView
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
    }

    private class BrowserTab(val id: Long, val webView: WebView) {
        var title: String = ""
    }

    private fun currentTabOrNull(): BrowserTab? = tabs.getOrNull(currentTab)

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val webView = WebView(this)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
        }
        webView.isFocusableInTouchMode = true
        return webView
    }

    private fun newTab(url: String = getString(R.string.home_url)) {
        val webView = createWebView()
        val tab = BrowserTab(nextTabId++, webView)
        webView.webViewClient = TabWebViewClient(tab)
        webView.webChromeClient = TabWebChromeClient(tab)
        webView.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, _ ->
            enqueueDownload(downloadUrl, userAgent, contentDisposition, mimetype)
        }
        tabs.add(tab)
        switchToTab(tabs.size - 1)
        if (url.isNotEmpty()) webView.loadUrl(url)
    }

    private fun switchToTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        container.removeAllViews()
        container.addView(tab.webView)
        currentTab = index
        addressBar.setText(tab.webView.url ?: "")
        bookmarkButton.setImageResource(
            if (tab.webView.url != null && BrowserStore.isBookmarked(this, tab.webView.url!!)) {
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

    private fun loadInCurrent(url: String) {
        currentTabOrNull()?.webView?.loadUrl(url)
    }

    private fun openAddress(input: String) {
        val url = normalizeAddress(input)
        addressBar.setText(url)
        loadInCurrent(url)
    }

    private fun normalizeAddress(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.')
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            "https://duckduckgo.com/?q=" + URLEncoder.encode(trimmed, "UTF-8")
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
        popup.menu.add(0, MENU_BOOKMARKS, 1, R.string.menu_bookmarks)
        popup.menu.add(0, MENU_HISTORY, 2, R.string.menu_history)
        popup.menu.add(0, MENU_VPN, 3, R.string.menu_vpn)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_NEW_TAB -> {
                    newTab()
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
                MENU_VPN -> {
                    startActivity(Intent(this, VpnActivity::class.java))
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showTabsDialog() {
        val titles = tabs.mapIndexed { index, tab ->
            val title = tab.title.ifBlank { tab.webView.url ?: getString(R.string.tab_empty_title) }
            "${index + 1}. $title"
        }
        val listView = ListView(this)
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, titles)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.menu_tabs)
            .setView(listView)
            .setPositiveButton(R.string.menu_new_tab) { _, _ -> newTab() }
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
                addressBar.setText(finalUrl)
                bookmarkButton.setImageResource(
                    if (BrowserStore.isBookmarked(this@MainActivity, finalUrl)) {
                        R.drawable.ic_star_filled
                    } else {
                        R.drawable.ic_star
                    }
                )
            }
            if (finalUrl.startsWith("http")) {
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
        private const val MENU_BOOKMARKS = 2
        private const val MENU_HISTORY = 3
        private const val MENU_VPN = 4
        private var nextTabId = 1L
    }
}
