package com.s22u.accountpanel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private var pendingStartOverlay = false

    private val overlayPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Settings.canDrawOverlays(this)) {
                startEdgeHandleService()
            } else {
                Toast.makeText(this, "Overlay permission needed for floating Edge Handle", Toast.LENGTH_LONG).show()
            }
            notifyEdgeState()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (pendingStartOverlay) {
                pendingStartOverlay = false
                proceedEnableEdgeHandle()
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.parseColor("#0B0D13")
        window.navigationBarColor = Color.parseColor("#0B0D13")

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0D13"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    notifyEdgeState()
                }
            }
            addJavascriptInterface(
                AccountBridge(
                    context = this@MainActivity,
                    onOverlayToggleRequested = { toggleEdgeHandle() }
                ),
                "AndroidBridge"
            )
            loadUrl("file:///android_asset/web/index.html")
        }

        ViewCompat.setOnApplyWindowInsetsListener(webView) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setContentView(webView)
        SamsungEdgeProvider.refreshAll(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.evaluateJavascript("if (window.reloadFromAndroid) window.reloadFromAndroid();", null)
            notifyEdgeState()
        }
    }

    private fun toggleEdgeHandle() {
        if (EdgeOverlayService.isRunning) {
            stopService(Intent(this, EdgeOverlayService::class.java))
            notifyEdgeState()
            Toast.makeText(this, "Edge Handle turned off", Toast.LENGTH_SHORT).show()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartOverlay = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        proceedEnableEdgeHandle()
    }

    private fun proceedEnableEdgeHandle() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            Toast.makeText(this, "Allow 'Appear on top' for Account Panel", Toast.LENGTH_LONG).show()
            overlayPermissionLauncher.launch(intent)
            return
        }
        startEdgeHandleService()
    }

    private fun startEdgeHandleService() {
        ContextCompat.startForegroundService(this, Intent(this, EdgeOverlayService::class.java))
        notifyEdgeState()
        Toast.makeText(this, "Edge Handle active on right edge!", Toast.LENGTH_SHORT).show()
    }

    private fun notifyEdgeState() {
        if (!::webView.isInitialized) return
        val active = EdgeOverlayService.isRunning
        webView.post {
            webView.evaluateJavascript("if (window.onEdgeHandleStateChanged) window.onEdgeHandleStateChanged($active);", null)
        }
    }
}
