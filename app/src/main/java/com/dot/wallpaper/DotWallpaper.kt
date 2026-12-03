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
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val red = Color.rgb(190, 62, 67)
        private val cyan = Color.rgb(90, 174, 194)
        private val white = Color.rgb(220, 220, 220)
        private val dim = Color.rgb(53, 53, 53)
        private var visible = false
        private var dashboard = false
        private var w = 1
        private var h = 1
        private val data by lazy {
            DashboardData(this@DotWallpaper)
        }
        private val codeFont by lazy {
            try {
                Typeface.createFromAsset(assets,"fonts/JetBrainsMono-Regular.ttf")
            }  catch (_: Exception) {
                Typeface.MONOSPACE
            }
        }
        private var bootStart = 0L
        private var switchStart = 0L
        private fun phase(delay: Float, duration: Float): Float {
            val t = if (switchStart>0L) (SystemClock.uptimeMillis()-switchStart).toFloat() else bootElapsed().toFloat()
            val x = ((t-delay)/duration).coerceIn(0f, 1f)
            return x*x*(3-2*x)
        }
        private var pendingUnlock = false
        private var registered = false
        private val unlockReceiver = object: BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        pendingUnlock = true
                        bootStart = 0L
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
            bootStart = SystemClock.uptimeMillis()
        }
        private fun bootElapsed() = if (bootStart==0L) 2200L else (SystemClock.uptimeMillis()-bootStart).coerceAtLeast(0L)
        private fun unlocked() = !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        private val tick = Runnable {
            draw()
        }
        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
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
            handler.removeCallbacks(tick)
            if (v) {
                if (pendingUnlock && unlocked()) bootStart = 0L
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
            data.close()
            handler.removeCallbacks(tick)
            if (registered) {
                unregisterReceiver(unlockReceiver)
                registered = false
            }
            super.onDestroy()
        }
        // Compact left-hand rail, leaving the launcher area unobstructed.
        private fun text(
            c: Canvas, s: String, x: Float, y: Float,
            size: Float = 12f, color: Int = white, right: Boolean = false
        ) {
            p.color = color
            p.style = Paint.Style.FILL
            p.typeface = codeFont
            p.textSize = size
            p.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            c.drawText(s, x, y, p)
        }

        private fun dots(
            c: Canvas, y: Float, value: Int, color: Int, rows: Int = 1
        ) {
            val progress = phase(400f + y * 1.1f, 650f)
            val columns = 25
            val count = columns * rows
            for (i in 0 until count) {
                val x = 20f + (i % columns) * 4.8f
                val top = y + (i / columns) * 5f
                p.style = Paint.Style.FILL
                p.color = if (i < value.coerceIn(0, 100) * count * progress / 100) color else dim
                c.drawRect(x, top, x + 3.5f, top + 3.5f, p)
            }
        }

        private fun metric(
            c: Canvas, label: String, value: String, y: Float,
            percent: Int, color: Int = cyan, rows: Int = 1
        ) {
            text(c, label, 20f, y, 12f)
            text(c, value, 20f, y + 14f, 11f, color)
            dots(c, y + 20f, percent, color, rows)
        }

        private val glyphs = arrayOf(
            "111101101101111", "010110010010111", "111001111100111",
            "111001111001111", "101101111001001", "111100111001111",
            "111100111101111", "111001001001001", "111101111101111",
            "111101111001111"
        )

        // Draw the complete grid as outlines, then illuminate the active cells.
        private fun digits(c: Canvas, s: String, y: Float, color: Int) {
            val progress = phase(100f + y * 2f, 900f)
            s.forEachIndexed { n, ch ->
                val g = glyphs[ch.digitToInt()]
                for (i in g.indices) {
                    val x = 20f + n * 55f + (i % 3) * 15f
                    val top = y + (i / 3) * 12f
                    val filled = g[i] == '1' && progress > (n * 15 + i) / 30f
                    p.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
                    p.strokeWidth = 0.8f
                    p.color = if (filled) color else Color.rgb(88, 88, 98)
                    c.drawRect(x, top, x + 11f, top + 9f, p)
                }
            }
            p.style = Paint.Style.FILL
        }

        private fun fmt(s: String) = SimpleDateFormat(s, Locale.US).format(Date())
        private fun draw() {
            handler.removeCallbacks(tick)
            val selectedLayout = getSharedPreferences("dot", 0).getBoolean("dashboard", false)
            if (selectedLayout != dashboard) {
                dashboard = selectedLayout
                switchStart = SystemClock.uptimeMillis()
            }
            if (switchStart>0L && SystemClock.uptimeMillis()-switchStart>=2200L) switchStart = 0L
            var c: Canvas? = null
            try {
                c = surfaceHolder.lockCanvas()
                if (c!=null) {
                    if (visible && pendingUnlock && unlocked() && (getSystemService(POWER_SERVICE) as PowerManager).isInteractive) beginBoot()
                    c.drawColor(Color.BLACK)
                    c.save()
                    c.scale(w/420f, h/900f)
                    render(c)
                    c.restore()
                }
            }  catch (_: Exception) {
            }  finally {
                if (c!=null) try {
                    surfaceHolder.unlockCanvasAndPost(c)
                }  catch (_: Exception) {
                }
            }
            if (visible) handler.postDelayed(tick, if (pendingUnlock) 100L else if (bootElapsed()<2200L || switchStart>0L || showcaseAnimating()) 16L else 1000L)
        }
        private fun section(c: Canvas, delay: Float, top: Float, bottom: Float, block:()->Unit) {
            val f = phase(delay, 420f)
            if (f<=0f)return
            c.save()
            c.clipRect(0f, top, 420f, top+(bottom-top)*f)
            block()
            c.restore()
        }
        private fun media(): MediaController?  =  try {
            val sessions = (getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(ComponentName(this@DotWallpaper, DotNotificationListener::class.java))
            sessions.firstOrNull {
                it.playbackState?.state==PlaybackState.STATE_PLAYING
            }
            ?: sessions.firstOrNull {
                it.metadata!=null
            }
        }  catch (_: SecurityException) {
            null
        }
        private fun musicLine(c: Canvas, s: String, y: Float, size: Float, color: Int) {
            p.typeface = codeFont
            p.textSize = size
            text(c, TextUtils.ellipsize(s, android.text.TextPaint(p), 125f, TextUtils.TruncateAt.END).toString(), 20f, y, size, color, false)
        }
        private fun render(c: Canvas) {
            val batteryManager = getSystemService(BATTERY_SERVICE) as BatteryManager
            val battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                .coerceIn(0, 100)
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            val volume = 100 * audio.getStreamVolume(AudioManager.STREAM_MUSIC) /
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val brightness = Settings.System.getInt(
                contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0
            ) * 100 / 255
            val connectivity = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            val wifi = net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val cellular = net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

            section(c, 0f, 42f, 90f) {
                text(c, "SYSTEM / " + if (dashboard) "02" else "01", 20f, 57f, 10f)
                text(c, fmt("EEE dd MMM").uppercase(), 20f, 72f, 10f, cyan)
            }

            if (!dashboard) {
                digits(c, fmt("HH"), 91f, white)
                digits(c, fmt("mm"), 157f, white)
                digits(c, fmt("ss"), 223f, red)
            } else {
                section(c, 180f, 85f, 284f) {
                    text(c, fmt("HH:mm:ss"), 20f, 100f, 17f)
                    metric(c, "BRIGHTNESS", "$brightness%", 126f, brightness, red)
                    metric(c, "VOLUME", "$volume%", 164f, volume, red)
                    metric(c, "WIFI", if (wifi) "CONNECTED" else "OFFLINE", 202f, if (wifi) 100 else 0)
                    metric(c, "CELLULAR", if (cellular) "ACTIVE" else "INACTIVE", 240f, if (cellular) 100 else 0)
                }
            }

            section(c, 600f, 284f, 390f) {
                text(c, "ALARM", 20f, 300f)
                val alarm = (getSystemService(ALARM_SERVICE) as android.app.AlarmManager).nextAlarmClock
                val alarmTime = alarm?.let {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it.triggerTime))
                } ?: "NOT SET"
                text(c, alarmTime, 20f, 314f, 11f, cyan)
                metric(c, "BATTERY", "$battery%", 337f, battery, cyan, 5)
            }

            section(c, 850f, 390f, 490f) {
                text(c, "SYSTEM", 20f, 405f)
                metric(c, "BRIGHTNESS", "$brightness%", 421f, brightness, red)
                metric(c, "VOLUME", "$volume%", 459f, volume, red)
            }

            data.refresh()
            section(c, 1050f, 490f, 575f) {
                text(c, "CONNECTION", 20f, 505f)
                text(c, if (wifi) "WIFI / ONLINE" else "WIFI / OFF", 20f, 520f, 10f, cyan)
                text(c, if (cellular) "CELL / ONLINE" else "CELL / OFF", 20f, 535f, 10f, red)
                dots(c, 543f, if (wifi || cellular) 100 else 0, white)
                text(c, "WEATHER " + data.weather(), 20f, 565f, 11f, cyan)
            }

            data.startSteps()
            val steps = data.steps()
            section(c, 1300f, 575f, 682f) {
                text(c, "SUNSET " + data.sunset(), 20f, 588f, 11f, cyan)
                text(c, "STEPS", 20f, 610f)
                text(c, steps?.let { "$it / 10000" } ?: "NO SENSOR / ACCESS", 20f, 624f, 10f, cyan)
                dots(c, 631f, ((steps ?: 0L) / 100).coerceIn(0, 100).toInt(), white, 3)
                text(c, fmt("dd/MM/yyyy"), 20f, 670f, 11f, red)
            }

            val controller = media()
            val metadata = controller?.metadata
            val playing = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
            section(c, 1550f, 685f, 780f) {
                text(c, if (playing) "MUSIC / PLAYING" else "MUSIC / IDLE", 20f, 703f, 10f, red)
                val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "NO ACTIVE TRACK"
                val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                musicLine(c, title, 720f, 11f, white)
                musicLine(c, artist, 734f, 10f, cyan)
            }

            section(c, 1750f, 780f, 820f) {
                text(c, if (dashboard) "SECONDARY" else "PRIMARY", 20f, 800f, 15f)
            }
            section(c, 1800f, 821f, 900f) { drawShowcase(c) }
        }

        private val iconCache = mutableMapOf<String, Bitmap>()

        private fun showcasePackages(): List<String> =
            getSharedPreferences("dot", 0).getString("showcase", "").orEmpty()
                .split(",").filter { it.isNotBlank() }.take(5)

        private fun showcaseAnimating(): Boolean =
            unlocked() && showcasePackages().any {
                val timestamp = DotNotificationListener.pulses[it] ?: return@any false
                SystemClock.elapsedRealtime() - timestamp in 0L..2400L
            }

        // Sample the installed app icon into a small monochrome pixel grid.
        private fun pixelIcon(pkg: String): Bitmap? {
            iconCache[pkg]?.let { return it }
            return try {
                val drawable = packageManager.getApplicationIcon(pkg)
                val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, 16, 16)
                drawable.draw(Canvas(bitmap))
                iconCache[pkg] = bitmap
                bitmap
            } catch (_: Exception) {
                null
            }
        }

        private fun drawShowcase(c: Canvas) {
            val packages = showcasePackages()
            if (packages.isEmpty()) return
            val now = SystemClock.elapsedRealtime()
            packages.forEachIndexed { index, pkg ->
                val x = 20f + index * 76f
                val y = 837f
                val count = if (unlocked()) DotNotificationListener.counts[pkg] ?: 0 else 0
                val elapsed = now - (DotNotificationListener.pulses[pkg] ?: -10000L)
                val active = unlocked() && elapsed in 0L..2400L
                val wave = if (active) (kotlin.math.sin(elapsed / 100.0) + 1.0) / 2.0 else 0.0
                val bitmap = pixelIcon(pkg)
                if (bitmap != null) {
                    for (row in 0 until 16) {
                        for (col in 0 until 16) {
                            val pixel = bitmap.getPixel(col, row)
                            val light = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
                            if (Color.alpha(pixel) < 96 || light < 45) continue
                            p.style = Paint.Style.FILL
                            p.color = if (active && row <= elapsed % 600L / 38L) red
                                else Color.rgb(light, light, light)
                            val left = x + col * 2.1f
                            val top = y + row * 2.1f
                            c.drawRect(left, top, left + 1.6f, top + 1.6f, p)
                        }
                    }
                }
                if (active || count > 0) {
                    p.color = red
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 1f
                    val spread = (wave * 5).toFloat()
                    c.drawRect(x - 3 - spread, y - 3 - spread, x + 36 + spread, y + 36 + spread, p)
                    p.style = Paint.Style.FILL
                    text(c, if (count > 99) "99+" else count.toString(), x + 45f, y + 8f, 10f, red)
                }
                val label = try {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) { pkg.substringAfterLast('.') }
                text(c, label.take(10).uppercase(Locale.US), x, y + 47f, 8f)
            }
        }
    }
}
