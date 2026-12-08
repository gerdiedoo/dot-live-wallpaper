package com.dot.wallpaper

import android.service.wallpaper.WallpaperService
import android.app.KeyguardManager
import android.graphics.*
import android.os.*
import android.content.*
import android.app.WallpaperManager
import android.view.*

class DotWallpaper: WallpaperService() {
    private enum class Frame { HOME, LOCK, BLACK }
    override fun onCreateEngine(): Engine  =  DotEngine()
    inner class DotEngine: Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs by lazy { getSharedPreferences("dot", 0) }
        private val data by lazy { DashboardData.shared(this@DotWallpaper) }
        private val renderer by lazy { DotRenderer(this@DotWallpaper, data) }
        private val lockRenderer by lazy { DotRenderer(this@DotWallpaper, data, lockScreen = true) }
        private fun shown(key: String) = prefs.getBoolean("show_$key", true)
        private var visible = false
        private var w = 1
        private var h = 1
        private var wallpaperZoom = 0f
        private var interactionBlockedUntil = 0L
        private var lastTap = -1000L
        private var pendingUnlock = false
        private var registered = false
        private val lockPrefs by lazy { ScreenProfile.preferences(this@DotWallpaper, true) }
        private val keyguard by lazy { getSystemService(KEYGUARD_SERVICE) as KeyguardManager }
        private val power by lazy { getSystemService(POWER_SERVICE) as PowerManager }
        private var surfaceReady = false
        private var awaitingUnlock = false
        private var unlockedSince = -1L
        private var userPresent = false
        private var lastFrame: Frame? = null
        private val unlockReceiver = object: BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        awaitingUnlock = true
                        unlockedSince = -1L
                        userPresent = false
                        pendingUnlock = true
                        interactionBlockedUntil = SystemClock.uptimeMillis() + 250L
                        handler.removeCallbacks(tick)
                        // Replace the last home frame before it can be reused at wake-up.
                        if (surfaceReady && !isPreview) draw()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        if (!isPreview) {
                            awaitingUnlock = true
                            unlockedSince = -1L
                            userPresent = false
                            pendingUnlock = true
                        }
                        if (visible) draw()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        userPresent = true
                        if (visible) draw()
                    }
                }
            }
        }

        private fun beginBoot() {
            pendingUnlock = false
            if (prefs.getBoolean("boot_animation", true)) renderer.replayInitialization()
        }

        private fun lockedNow() = keyguard.isKeyguardLocked || keyguard.isDeviceLocked

        // API 34+ distinguishes actual wallpaper destinations. A lock-only engine
        // is never a home engine, even while the device is being unlocked.
        private fun destinationFlags(): Int =
            if (Build.VERSION.SDK_INT >= 34) wallpaperFlags else 0

        private fun lockOnlyDestination(): Boolean {
            val flags = destinationFlags()
            return flags and WallpaperManager.FLAG_LOCK != 0 && flags and WallpaperManager.FLAG_SYSTEM == 0
        }

        private fun frameFor(awake: Boolean): Frame {
            if (isPreview) return Frame.HOME
            val flags = destinationFlags()
            val lockOnly = flags and WallpaperManager.FLAG_LOCK != 0 &&
                flags and WallpaperManager.FLAG_SYSTEM == 0
            val homeOnly = flags and WallpaperManager.FLAG_SYSTEM != 0 &&
                flags and WallpaperManager.FLAG_LOCK == 0
            if (lockOnly) return if (lockPrefs.getBoolean("shared_lock_enabled", false)) Frame.LOCK else Frame.BLACK

            val now = SystemClock.uptimeMillis()
            if (!awake || lockedNow()) {
                awaitingUnlock = true
                unlockedSince = -1L
                userPresent = false
                pendingUnlock = true
            } else if (awaitingUnlock) {
                if (unlockedSince < 0L) unlockedSince = now
                // Confirm the keyguard is gone; fallback covers swipe/no-lock and
                // launchers that do not deliver USER_PRESENT to this engine.
                if (now - unlockedSince >= 900L) {
                    awaitingUnlock = false
                    unlockedSince = -1L
                    userPresent = false
                    interactionBlockedUntil = now + 200L
                }
            }
            if (!awaitingUnlock && awake && !lockedNow()) return Frame.HOME
            // Home-only and shared engines without opt-in never show lock modules
            // or expose home modules while the system is displaying keyguard.
            return if (!homeOnly && lockPrefs.getBoolean("shared_lock_enabled", false))
                Frame.LOCK else Frame.BLACK
        }

        override fun onWallpaperFlagsChanged(which: Int) {
            super.onWallpaperFlagsChanged(which)
            if (surfaceReady) handler.post { if (surfaceReady) draw() }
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
            awaitingUnlock = !isPreview && (!power.isInteractive || lockedNow())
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
            if (!v && surfaceReady && !isPreview && (!power.isInteractive || lockedNow())) draw()
            if (v) {
                data.startSteps()
                data.refresh()
                draw()
            }
        }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            w = width
            h = height
            surfaceReady = true
            draw()
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            surfaceReady = false
            lastFrame = null
            handler.removeCallbacks(tick)
            super.onSurfaceDestroyed(holder)
        }
        override fun onDestroy() {
            surfaceReady = false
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
            if (!surfaceReady) return
            val awake = power.isInteractive
            val frame = frameFor(awake)
            val activeRenderer = when (frame) {
                Frame.HOME -> renderer
                Frame.LOCK -> lockRenderer
                Frame.BLACK -> null
            }
            activeRenderer?.update(visible && awake)
            var canvas: Canvas? = null
            try {
                canvas = surfaceHolder.lockCanvas()
                if (canvas != null) {
                    if (frame == Frame.HOME && visible && awake && !isPreview && pendingUnlock) beginBoot()
                    if (activeRenderer == null) canvas.drawColor(Color.BLACK)
                    else activeRenderer.draw(canvas, w.toFloat(), h.toFloat(), frame == Frame.HOME)
                    lastFrame = frame
                }
            } catch (error: Exception) {
                android.util.Log.w("DOT", "Wallpaper frame failed", error)
            } finally {
                canvas?.let {
                    try { surfaceHolder.unlockCanvasAndPost(it) } catch (_: Exception) {}
                }
            }
            if (visible && awake && !(lockOnlyDestination() && frame == Frame.BLACK)) {
                val delay = when {
                    frame != Frame.HOME && awaitingUnlock && unlockedSince >= 0L -> 100L
                    frame != Frame.HOME -> 100L
                    activeRenderer?.animating() == true -> 16L
                    else -> activeRenderer?.idleFrameDelay() ?: 1000L
                }
                handler.postDelayed(tick, delay)
            }
        }

        override fun onZoomChanged(zoom: Float) {
            super.onZoomChanged(zoom)
            wallpaperZoom = zoom
            // Suppress input until the launcher has settled after a zoom transition.
            interactionBlockedUntil = SystemClock.uptimeMillis() + 200L
        }

        private fun canInteract(): Boolean {
            return prefs.getBoolean("interactive", false) &&
                !isPreview && visible && power.isInteractive && !lockedNow() &&
                !awaitingUnlock && lastFrame == Frame.HOME &&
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
