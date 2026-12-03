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
        private val prefs by lazy { getSharedPreferences("dot", 0) }
        private val showcase by lazy { ShowcaseRenderer(this@DotWallpaper) }
        private val red get() = prefs.getInt("accent_color", Color.rgb(190, 62, 67))
        private val cyan get() = prefs.getInt("secondary_color", Color.rgb(90, 174, 194))
        private val white get() = prefs.getInt("text_color", Color.rgb(235, 235, 235))
        private val dim = Color.rgb(53, 53, 53)
        private fun shown(key: String) = prefs.getBoolean("show_$key", true)
        private fun bootDuration() = prefs.getInt("boot_ms", 2400).coerceIn(400, 6000).toLong()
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
            if (!prefs.getBoolean("boot_animation", true)) return 1f
            val x = ((t * 2400f / bootDuration() - delay) / duration).coerceIn(0f, 1f)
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
        private fun bootElapsed() = if (bootStart==0L) bootDuration() else (SystemClock.uptimeMillis()-bootStart).coerceAtLeast(0L)
        private fun unlocked() = !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        private val tick = Runnable {
            draw()
        }
        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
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
            prefs.unregisterOnSharedPreferenceChangeListener(interactionListener)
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
            val scaled = size * prefs.getInt("font_size", 100).coerceIn(75, 125) / 100f
            p.textSize = scaled
            p.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            if (prefs.getBoolean("pixel_font", true) && DotMatrixFont.supports(s)) {
                val left = if (right) x - DotMatrixFont.width(s, scaled) else x
                DotMatrixFont.draw(c, p, s, left, y, scaled)
            } else c.drawText(s, x, y, p)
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
                if (prefs.getBoolean("round_dots", true)) c.drawCircle(x + 1.7f, top + 1.7f, 1.7f, p)
                else c.drawRect(x, top, x + 3.5f, top + 3.5f, p)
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
            c.save()
            val scale = prefs.getInt("clock_size", 100).coerceIn(60, 110) / 100f
            c.scale(scale, scale, 20f, y)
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
                    if (!filled && !prefs.getBoolean("clock_outlines", true)) continue
                    if (prefs.getBoolean("round_clock", false)) c.drawCircle(x + 5f, top + 4.5f, 4.2f, p)
                    else c.drawRect(x, top, x + 11f, top + 9f, p)
                }
            }
            p.style = Paint.Style.FILL
            c.restore()
        }

        private fun fmt(s: String) = SimpleDateFormat(s, Locale.US).format(Date())
        private fun draw() {
            handler.removeCallbacks(tick)
            syncTouchSetting()
            showcase.update(visible && unlocked())
            val selectedLayout = getSharedPreferences("dot", 0).getBoolean("dashboard", false)
            if (selectedLayout != dashboard) {
                dashboard = selectedLayout
                switchStart = SystemClock.uptimeMillis()
            }
            if (switchStart>0L && SystemClock.uptimeMillis()-switchStart>=bootDuration()) switchStart = 0L
            var c: Canvas? = null
            try {
                c = surfaceHolder.lockCanvas()
                if (c!=null) {
                    if (visible && pendingUnlock && unlocked() && (getSystemService(POWER_SERVICE) as PowerManager).isInteractive) beginBoot()
                    c.drawColor(Color.BLACK)
                    c.save()
                    c.scale(w/420f, h/900f)
                    c.save()
                    c.translate(prefs.getInt("rail_x", 0).toFloat(), prefs.getInt("rail_y", 0).toFloat())
                    val railScale = prefs.getInt("rail_scale", 90).coerceIn(55, 100) / 100f
                    c.scale(railScale, railScale, 20f, 42f)
                    render(c)
                    c.restore()
                    section(c, 1800f, 0f, 900f) {
                        showcase.draw(c, unlocked(), white, red)
                    }
                    if (shown("footer")) section(c, 1980f, 0f, 900f) {
                        val y = prefs.getInt("showcase_y", 762).coerceIn(550, 780) + 88f
                        val days = SystemClock.elapsedRealtime() / 86400000L
                        text(c, "UPTIME: $days DAYS", 20f, y, 10f, cyan)
                        text(c, Build.MODEL.uppercase(Locale.US), 20f, y + 13f, 10f)
                    }
                    c.restore()
                }
            }  catch (_: Exception) {
            }  finally {
                if (c!=null) try {
                    surfaceHolder.unlockCanvasAndPost(c)
                }  catch (_: Exception) {
                }
            }
            if (visible) handler.postDelayed(tick, if (pendingUnlock) 100L else if ((prefs.getBoolean("boot_animation", true) && (bootElapsed() < bootDuration() || switchStart > 0L)) || showcase.animating()) 16L else 1000L)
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
                if (shown("date")) text(c, fmt("EEE dd MMM").uppercase(), 20f, 72f, 10f, cyan)
            }

            if (shown("clock") && !dashboard) {
                digits(c, fmt("HH"), 91f, white)
                digits(c, fmt("mm"), 157f, white)
                digits(c, fmt("ss"), 223f, red)
            } else if (shown("clock")) {
                section(c, 180f, 85f, 284f) {
                    text(c, fmt("HH:mm:ss"), 20f, 100f, 17f)
                    if (shown("system")) {
                        metric(c, "BRIGHTNESS", "$brightness%", 126f, brightness, red)
                        metric(c, "VOLUME", "$volume%", 164f, volume, red)
                    }
                    if (shown("connection")) {
                        metric(c, "WIFI", if (wifi) "CONNECTED" else "OFFLINE", 202f, if (wifi) 100 else 0)
                        metric(c, "CELLULAR", if (cellular) "ACTIVE" else "INACTIVE", 240f, if (cellular) 100 else 0)
                    }
                }
            }

            section(c, 600f, 284f, 390f) {
                if (shown("alarm")) {
                text(c, "ALARM", 20f, 300f)
                val alarm = (getSystemService(ALARM_SERVICE) as android.app.AlarmManager).nextAlarmClock
                val alarmTime = alarm?.let {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it.triggerTime))
                } ?: "NOT SET"
                text(c, alarmTime, 20f, 314f, 11f, cyan)
                }
                if (shown("battery")) metric(c, "BATTERY", "$battery%", 337f, battery, cyan, 5)
            }

            if (shown("system")) section(c, 850f, 390f, 490f) {
                val alarmVolume = 100 * audio.getStreamVolume(AudioManager.STREAM_ALARM) / audio.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
                val ring = 100 * audio.getStreamVolume(AudioManager.STREAM_RING) / audio.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
                val mode = when (audio.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "SILENT"; AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"; else -> "NORMAL" }
                text(c, "MODE $mode", 20f, 402f)
                text(c, "RING $ring", 20f, 414f, 11f, cyan); dots(c, 418f, ring, white)
                text(c, "ALARM $alarmVolume", 20f, 434f, 11f, red); dots(c, 438f, alarmVolume, white)
                text(c, "MEDIA $volume", 20f, 454f, 11f, red); dots(c, 458f, volume, white)
                text(c, "SCREEN $brightness", 20f, 474f, 11f, cyan); dots(c, 478f, brightness, white)
            }

            data.refresh()
            section(c, 1050f, 490f, 575f) {
                if (shown("connection")) {
                text(c, "CONNECTION", 20f, 505f)
                text(c, if (wifi) "WIFI / ONLINE" else "WIFI / OFF", 20f, 520f, 10f, cyan)
                text(c, if (cellular) "CELL / ONLINE" else "CELL / OFF", 20f, 535f, 10f, red)
                dots(c, 543f, if (wifi || cellular) 100 else 0, white)
                }
                if (shown("weather")) text(c, "WEATHER " + data.weather(), 20f, 565f, 11f, cyan)
            }

            data.startSteps()
            val steps = data.steps()
            section(c, 1300f, 575f, 682f) {
                if (shown("weather")) text(c, "SUNSET " + data.sunset(), 20f, 588f, 11f, cyan)
                if (shown("steps")) {
                text(c, "STEPS", 20f, 610f)
                val goal = prefs.getInt("step_goal", 10000).coerceAtLeast(1000)
                text(c, steps?.let { "$it / $goal" } ?: "NO SENSOR / ACCESS", 20f, 624f, 10f, cyan)
                dots(c, 631f, ((steps ?: 0L) * 100 / goal).coerceIn(0, 100).toInt(), white, 3)
                }
                if (shown("date")) text(c, fmt("dd/MM/yyyy"), 20f, 670f, 11f, red)
            }

            val controller = media()
            val metadata = controller?.metadata
            val playing = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
            if (shown("music")) section(c, 1550f, 685f, 780f) {
                text(c, if (playing) "MUSIC / PLAYING" else "MUSIC / IDLE", 20f, 703f, 10f, red)
                val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "NO ACTIVE TRACK"
                val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                musicLine(c, title, 720f, 11f, white)
                musicLine(c, artist, 734f, 10f, cyan)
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
                val pkg = showcase.packageAt(x, y)
                if (pkg != null && showcase.packageAt(downX, downY) == pkg) {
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
