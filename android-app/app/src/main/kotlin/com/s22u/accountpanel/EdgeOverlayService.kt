package com.s22u.accountpanel

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlin.math.abs

class EdgeOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var handleView: View? = null
    private var handleParams: WindowManager.LayoutParams? = null

    private var panelContainer: FrameLayout? = null
    private var panelWebView: WebView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundWithNotification()
        showEdgeHandle()
    }

    override fun onDestroy() {
        isRunning = false
        removePanel()
        handleView?.let { runCatching { windowManager.removeView(it) } }
        handleView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotification() {
        val channelId = "account_panel_edge"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Edge Account Handle",
                NotificationManager.IMPORTANCE_MIN
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setContentTitle("Account Panel active")
            .setContentText("Swipe the right edge handle to open")
            .setSmallIcon(android.R.drawable.ic_input_add)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        startForeground(4201, notification)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun showEdgeHandle() {
        val wrapper = FrameLayout(this)
        val pill = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(6).toFloat()
                setColor(Color.argb(175, 226, 232, 240))
                setStroke(dp(1), Color.argb(110, 96, 130, 228))
            }
        }
        val pillLp = FrameLayout.LayoutParams(dp(6), dp(112)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            marginEnd = dp(2)
        }
        wrapper.addView(pill, pillLp)

        val lp = WindowManager.LayoutParams(
            dp(22),
            dp(128),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = (resources.displayMetrics.heightPixels * 0.28f).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var startY = 0
        var movedVertically = false

        wrapper.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startY = lp.y
                    movedVertically = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = downRawX - event.rawX
                    val dy = event.rawY - downRawY
                    if (dx > dp(24) && abs(dx) > abs(dy)) {
                        expandPanel()
                        return@setOnTouchListener true
                    }
                    if (abs(dy) > dp(10)) {
                        movedVertically = true
                        lp.y = (startY + dy.toInt()).coerceIn(dp(40), resources.displayMetrics.heightPixels - dp(180))
                        runCatching { windowManager.updateViewLayout(wrapper, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = downRawX - event.rawX
                    val dy = abs(event.rawY - downRawY)
                    if (!movedVertically && (dx > dp(10) || (abs(dx) < dp(12) && dy < dp(12)))) {
                        expandPanel()
                    }
                    true
                }
                else -> false
            }
        }

        handleView = wrapper
        handleParams = lp
        windowManager.addView(wrapper, lp)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun expandPanel() {
        if (isExpanded) return
        isExpanded = true

        val container = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    collapsePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(170, 6, 8, 13))
            setOnClickListener { collapsePanel() }
        }

        val webView = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(
                AccountBridge(
                    context = this@EdgeOverlayService,
                    onCloseRequested = { collapsePanel() }
                ),
                "AndroidBridge"
            )
            loadUrl("file:///android_asset/web/index.html")
        }

        val cardLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.84f).toInt()
        ).apply {
            gravity = Gravity.CENTER
            leftMargin = dp(6)
            rightMargin = dp(6)
        }
        container.addView(webView, cardLp)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            dimAmount = 0.45f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        panelContainer = container
        panelWebView = webView
        panelParams = lp
        handleView?.visibility = View.GONE
        windowManager.addView(container, lp)
    }

    private fun collapsePanel() {
        if (!isExpanded) return
        removePanel()
        handleView?.visibility = View.VISIBLE
    }

    private fun removePanel() {
        isExpanded = false
        panelWebView?.destroy()
        panelWebView = null
        panelContainer?.let { runCatching { windowManager.removeView(it) } }
        panelContainer = null
        panelParams = null
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
    }
}
