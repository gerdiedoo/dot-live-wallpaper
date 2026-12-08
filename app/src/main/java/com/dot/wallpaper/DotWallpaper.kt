package com.dot.wallpaper

import android.service.wallpaper.WallpaperService
import android.app.KeyguardManager
import android.graphics.*
import android.os.*
import android.content.*
import android.app.WallpaperManager
import android.view.*

class DotWallpaper: WallpaperService() {
    override fun onCreateEngine(): Engine  =  DotEngine()
    inner class DotEngine: Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs by lazy { getSharedPreferences("dot", 0) }
        private val data by lazy { DashboardData.shared(this@DotWallpaper) }
        private val renderer by lazy { DotRenderer(this@DotWallpaper, data) }
        private val lockRenderer by lazy { DotRenderer(this@DotWallpaper, data, lockScreen = true) }
        private fun shown(key: String) = prefs.getBoolean("show_$key", true)
        private var visible = false
        private var dashboard = false
        private var w = 1
        private var h = 1
        private var wallpaperZoom = 0f
        private var interactionBlockedUntil = 0L
        private var lastTap = -1000L
        private var pendingUnlock = false
        private var registered = false
        private val unlockReceiver = object: BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        pendingUnlock = true
                        interactionBlockedUntil = SystemClock.uptimeMillis() + 250L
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
        private fun lockDestination(): Boolean {
            if (isPreview) return false
            if (Build.VERSION.SDK_INT >= 34) {
                val flags = wallpaperFlags
                if (flags and WallpaperManager.FLAG_LOCK != 0 && flags and WallpaperManager.FLAG_SYSTEM == 0) return true
            }
            return !unlocked()
        }

        override fun onWallpaperFlagsChanged(which: Int) {
            super.onWallpaperFlagsChanged(which)
            if (visible) handler.post { draw() }
        }

        private val tick = Runnable {
            draw()
        }
        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            data.acquire()
            // Raw touch events also arrive while the wallpaper is behind Overview.
            // Accept only explicit taps sent by the launcher workspace instead.
            setTouchEventsEnabled(false)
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
            interactionBlockedUntil = SystemClock.uptimeMillis() + 200L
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
            val awake = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            val lockedProfile = lockDestination()
            val activeRenderer = if (lockedProfile) lockRenderer else renderer
            val ready = visible && awake && !lockedProfile && unlocked()
            activeRenderer.update(visible && awake)
            dashboard = prefs.getBoolean("dashboard", false)
            var canvas: Canvas? = null
            try {
                canvas = surfaceHolder.lockCanvas()
                if (canvas != null) {
                    if (ready && pendingUnlock) beginBoot()
                    activeRenderer.draw(canvas, w.toFloat(), h.toFloat(), !lockedProfile && unlocked())
                }
            } catch (error: Exception) {
                android.util.Log.w("DOT", "Wallpaper frame failed", error)
            } finally {
                canvas?.let {
                    try { surfaceHolder.unlockCanvasAndPost(it) } catch (_: Exception) {}
                }
            }
            if (visible && awake) {
                handler.postDelayed(tick, if (lockedProfile) 250L else if (pendingUnlock) 100L else if (activeRenderer.animating()) 16L else activeRenderer.idleFrameDelay())
            }
        }

        override fun onZoomChanged(zoom: Float) {
            super.onZoomChanged(zoom)
            wallpaperZoom = zoom
            // Suppress input until the launcher has settled after a zoom transition.
            interactionBlockedUntil = SystemClock.uptimeMillis() + 200L
        }

        private fun canInteract(): Boolean {
            val awake = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            return prefs.getBoolean("interactive", false) &&
                !isPreview && visible && awake && unlocked() && !lockDestination() &&
                wallpaperZoom <= 0.01f &&
                SystemClock.uptimeMillis() >= interactionBlockedUntil
        }

        override fun onCommand(
            action: String?,
            x: Int,
            y: Int,
            z: Int,
            extras: Bundle?,
            resultRequested: Boolean
        ): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP && canInteract()) {
                val now = SystemClock.uptimeMillis()
                if (now - lastTap >= 350L) {
                    lastTap = now
                    handleTap(
                        x * 420f / w.coerceAtLeast(1),
                        y * 900f / h.coerceAtLeast(1)
                    )
                }
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        private fun handleTap(x: Float, y: Float) {
            if (!canInteract()) return
            if (prefs.getBoolean("tap_apps", true)) {
                val pkg = renderer.packageAt(x, y)
                if (pkg != null) {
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
            // Weather is its own page; clock toggles information within Primary.
            if (prefs.getBoolean("tap_weather", true) && renderer.weatherAt(x, y)) {
                prefs.edit().putBoolean("dashboard", !prefs.getBoolean("dashboard", false)).apply()
                draw()
                return
            }
            if (prefs.getBoolean("tap_clock", true) && renderer.clockAt(x, y)) {
                prefs.edit().putBoolean("clock_info", !prefs.getBoolean("clock_info", false)).apply()
                draw()
            }
        }
    }
}
