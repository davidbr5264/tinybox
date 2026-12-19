package com.example.googlehub

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

data class HubTab(
    val label: String,
    val url: String,
    val icon: ImageVector
)

private val HUB_TABS = listOf(
    HubTab("Maps", "https://maps.google.com", Icons.Default.Map),
    HubTab("Gmail", "https://mail.google.com/mail/mu/", Icons.Default.Email),
    HubTab("Drive", "https://drive.google.com", Icons.Default.Cloud),
    HubTab("Calendar", "https://calendar.google.com", Icons.Default.CalendarMonth)
)

class MainActivity : ComponentActivity() {

    private val webViews = mutableMapOf<Int, WebView>()
    private lateinit var containerLayout: FrameLayout
    private var selectedTab by mutableIntStateOf(0)

    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        pendingGeoCallback?.invoke(pendingGeoOrigin, granted, false)
        pendingGeoOrigin = null
        pendingGeoCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        containerLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val activeWebView = webViews[selectedTab]
                if (activeWebView != null && activeWebView.canGoBack()) {
                    activeWebView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        val initialMapUrl = extractUrlFromIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                GoogleHubScreen(
                    selectedTab = selectedTab,
                    onTabSelected = { index ->
                        selectedTab = index
                        showTab(index)
                    },
                    onReload = { webViews[selectedTab]?.reload() },
                    onShareUrl = { shareCurrentUrl() },
                    onOpenExternalMap = { openInExternalNavApp() },
                    containerLayout = containerLayout,
                    initialMapUrl = initialMapUrl
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val incomingUrl = extractUrlFromIntent(intent) ?: return
        selectedTab = 0
        showTab(0, overrideUrl = incomingUrl)
    }

    private fun shareCurrentUrl() {
        val currentUrl = webViews[selectedTab]?.url ?: return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, currentUrl)
        }
        startActivity(Intent.createChooser(shareIntent, "Share link"))
    }

    private fun openInExternalNavApp() {
        val currentUrl = webViews[0]?.url ?: "https://maps.google.com"
        val coordsMatch = Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)""").find(currentUrl)
        val targetUri = if (coordsMatch != null) {
            val (lat, lng) = coordsMatch.destructured
            Uri.parse("geo:$lat,$lng?q=$lat,$lng")
        } else {
            Uri.parse(currentUrl)
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, targetUri)
        val petalPkg = "com.huawei.maps.app"
        if (packageManager.getLaunchIntentForPackage(petalPkg) != null) {
            viewIntent.setPackage(petalPkg)
        }

        runCatching {
            startActivity(Intent.createChooser(viewIntent, "Navigate with"))
        }.onFailure {
            Toast.makeText(this, "No external map app found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        val data = intent?.data ?: return null
        return when (data.scheme) {
            "geo" -> "https://maps.google.com/maps?q=${Uri.encode(data.schemeSpecificPart)}"
            "http", "https" -> data.toString()
            else -> null
        }
    }

    private fun showTab(index: Int, overrideUrl: String? = null) {
        if (index == 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val webView = webViews.getOrPut(index) {
            createConfiguredWebView(HUB_TABS[index].url).also {
                containerLayout.addView(
                    it,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }

        if (overrideUrl != null) {
            webView.loadUrl(overrideUrl)
        }

        webViews.forEach { (tabIdx, view) ->
            view.visibility = if (tabIdx == index) View.VISIBLE else View.GONE
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(initialUrl: String): WebView {
        return WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setGeolocationEnabled(true)
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false

                userAgentString = userAgentString
                    .replace("; wv", "")
                    .replace(Regex("""Version/\d+\.\d+ """), "")
            }

            val webView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(webView, true)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false
                    if (scheme == "http" || scheme == "https") {
                        return false
                    }
                    return runCatching {
                        val externalIntent = if (scheme == "intent") {
                            Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        } else {
                            Intent(Intent.ACTION_VIEW, uri)
                        }
                        startActivity(externalIntent)
                        true
                    }.getOrDefault(true)
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    val hasFine = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

                    if (hasFine || hasCoarse) {
                        callback?.invoke(origin, true, false)
                    } else {
                        pendingGeoOrigin = origin
                        pendingGeoCallback = callback
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }
            }

            loadUrl(initialUrl)
        }
    }

    override fun onDestroy() {
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoogleHubScreen(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onReload: () -> Unit,
    onShareUrl: () -> Unit,
    onOpenExternalMap: () -> Unit,
    containerLayout: FrameLayout,
    initialMapUrl: String?
) {
    LaunchedEffect(Unit) {
        onTabSelected(selectedTab)
        if (initialMapUrl != null && selectedTab == 0) {
            (containerLayout.getChildAt(0) as? WebView)?.loadUrl(initialMapUrl)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(HUB_TABS[selectedTab].label) },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = onOpenExternalMap) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = "Open in Petal Maps"
                            )
                        }
                    }
                    IconButton(onClick = onShareUrl) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share URL"
                        )
                    }
                    IconButton(onClick = onReload) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                HUB_TABS.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { onTabSelected(index) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AndroidView(
                factory = { containerLayout },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
