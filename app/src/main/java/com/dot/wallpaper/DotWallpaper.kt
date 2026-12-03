package com.dot.wallpaper

import android.service.wallpaper.WallpaperService
import android.app.KeyguardManager
import android.graphics.*
import android.os.*
import android.content.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.*
import android.text.TextUtils
import android.net.*
import android.provider.Settings
import android.view.*
import java.text.SimpleDateFormat
import java.util.*

class DotWallpaper: WallpaperService() {
    override fun onCreateEngine(): Engine  =  DotEngine()
    inner class DotEngine: Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs by lazy { getSharedPreferences("dot", 0) }
        private val data by lazy { DashboardData.shared(this@DotWallpaper) }
        private val renderer by lazy { DotRenderer(this@DotWallpaper, data) }
        private fun shown(key: String) = prefs.getBoolean("show_$key", true)
        private var visible = false
        private var dashboard = false
        private var w = 1
        private var h = 1
        private var touchesEnabled = false
        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
        private var trackingTap = false
        private val interactionListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "interactive" || key == null) {
                handler.post { syncTouchSetting() }
            }
        }
        private var pendingUnlock = false
        private var registered = false
        private val unlockReceiver = object: BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        pendingUnlock = true
                        handler.removeCallbacks(tick)
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        pendingUnlock = true
                        if (visible) draw()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        if (pendingUnlock && visible) draw()
                    }
                }
            }
        }
        private fun beginBoot() {
            pendingUnlock = false
            if (prefs.getBoolean("boot_animation", true)) renderer.replayInitialization()
        }
        private fun unlocked() = !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        private val tick = Runnable {
            draw()
        }
        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            data.acquire()
            prefs.registerOnSharedPreferenceChangeListener(interactionListener)
            syncTouchSetting()
            dashboard = getSharedPreferences("dot", 0).getBoolean("dashboard", false)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT>=33) registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(unlockReceiver, filter)
            registered = true
            pendingUnlock = true
        }
        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacks(tick)
            if (v) {
                data.startSteps()
                data.refresh()
                draw()
            }
        }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            w = width
            h = height
            draw()
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacks(tick)
            super.onSurfaceDestroyed(holder)
        }
        override fun onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(interactionListener)
            data.release()
            handler.removeCallbacks(tick)
            if (registered) {
                unregisterReceiver(unlockReceiver)
                registered = false
            }
            super.onDestroy()
        }
        private fun draw() {
            handler.removeCallbacks(tick)
            syncTouchSetting()
            val awake = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            val ready = visible && unlocked() && awake
            renderer.update(ready)
            dashboard = prefs.getBoolean("dashboard", false)
            var canvas: Canvas? = null
            try {
                canvas = surfaceHolder.lockCanvas()
                if (canvas != null) {
                    if (ready && pendingUnlock) beginBoot()
                    renderer.draw(canvas, w.toFloat(), h.toFloat(), unlocked())
                }
            } catch (error: Exception) {
                android.util.Log.w("DOT", "Wallpaper frame failed", error)
            } finally {
                canvas?.let {
                    try { surfaceHolder.unlockCanvasAndPost(it) } catch (_: Exception) {}
                }
            }
            if (visible && awake) {
                handler.postDelayed(tick, if (pendingUnlock) 100L else if (renderer.animating()) 16L else 1000L)
            }
        }

        private fun syncTouchSetting() {
            val enabled = prefs.getBoolean("interactive", false) && !isPreview
            if (enabled != touchesEnabled) {
                touchesEnabled = enabled
                trackingTap = false
                setTouchEventsEnabled(enabled)
            }
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!touchesEnabled || !prefs.getBoolean("interactive", false) || !visible || !unlocked()) {
                trackingTap = false
                super.onTouchEvent(event)
                return
            }
            val x = event.x * 420f / w.coerceAtLeast(1)
            val y = event.y * 900f / h.coerceAtLeast(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = x
                    downY = y
                    downTime = SystemClock.uptimeMillis()
                    trackingTap = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(x - downX) > 12f || kotlin.math.abs(y - downY) > 12f) {
                        trackingTap = false
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> trackingTap = false
                MotionEvent.ACTION_UP -> {
                    val tap = trackingTap && SystemClock.uptimeMillis() - downTime < 500L &&
                        kotlin.math.abs(x - downX) <= 12f && kotlin.math.abs(y - downY) <= 12f
                    trackingTap = false
                    if (tap) handleTap(x, y)
                }
            }
            super.onTouchEvent(event)
        }

        private fun handleTap(x: Float, y: Float) {
            if (prefs.getBoolean("tap_apps", true)) {
                val pkg = renderer.packageAt(x, y)
                if (pkg != null && renderer.packageAt(downX, downY) == pkg) {
                    try {
                        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    } catch (error: Exception) {
                        android.util.Log.w("DOT", "Unable to launch showcased app", error)
                    }
                    return
                }
            }
            if (!shown("clock") || !prefs.getBoolean("tap_clock", true)) return
            val scale = prefs.getInt("rail_scale", 90).coerceIn(55, 100) / 100f
            val localX = (x - prefs.getInt("rail_x", 0) - 20f) / scale + 20f
            val localY = (y - prefs.getInt("rail_y", 0) - 42f) / scale + 42f
            if (localX in 15f..140f && localY in 85f..284f) {
                prefs.edit().putBoolean("dashboard", !dashboard).apply()
                draw()
            }
        }
    }
}
