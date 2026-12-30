package com.tikoverlay.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONArray

class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.tikoverlay.app.START"
        const val ACTION_SHOW = "com.tikoverlay.app.SHOW"
        const val ACTION_HIDE = "com.tikoverlay.app.HIDE"
        const val ACTION_STOP = "com.tikoverlay.app.STOP"
        private const val CHANNEL_ID = "tikoverlay_channel"
        private const val NOTIF_ID = 1
    }

    private lateinit var windowManager: WindowManager
    private var container: FrameLayout? = null
    private val webViews = mutableListOf<WebView>()

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> container?.visibility = View.GONE
            ACTION_SHOW -> container?.visibility = View.VISIBLE
            ACTION_STOP -> {
                removeOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                startForeground(NOTIF_ID, buildNotification())
                setupOverlay()
            }
        }
        return START_STICKY
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupOverlay() {
        removeOverlay()

        val prefs = getSharedPreferences("tikoverlay_prefs", MODE_PRIVATE)
        val requestedAlpha = prefs.getInt("alpha_percent", 80) / 100f
        val safeAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val inputManager = getSystemService(InputManager::class.java)
            minOf(requestedAlpha, inputManager.maximumObscuringOpacityForTouch)
        } else {
            requestedAlpha
        }

        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }

        val sources = JSONArray(prefs.getString("sources_json", "[]") ?: "[]")
        for (i in 0 until sources.length()) {
            val obj = sources.getJSONObject(i)
            if (!obj.optBoolean("enabled", false)) continue
            val url = obj.optString("url", "")
            if (!url.startsWith("https://")) continue

            val webView = WebView(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = false
                isFocusable = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                webViewClient = WebViewClient()
                loadUrl(url)
            }
            webViews.add(webView)
            frame.addView(
                webView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = safeAlpha
        }

        container = frame
        windowManager.addView(frame, params)
    }

    private fun removeOverlay() {
        webViews.forEach {
            it.stopLoading()
            it.destroy()
        }
        webViews.clear()
        container?.let {
            if (it.isAttachedToWindow) windowManager.removeView(it)
        }
        container = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Control de TikOverlay",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun actionPendingIntent(action: String, code: Int): PendingIntent {
        val intent = Intent(this, OverlayService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("TikOverlay activo")
            .setContentText("Capa sin toques encima de la pantalla")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null, "Mostrar", actionPendingIntent(ACTION_SHOW, 1)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    null, "Ocultar", actionPendingIntent(ACTION_HIDE, 2)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    null, "Detener", actionPendingIntent(ACTION_STOP, 3)
                ).build()
            )
            .build()
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
