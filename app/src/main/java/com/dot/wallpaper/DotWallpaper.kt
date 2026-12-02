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
            setTouchEventsEnabled(true)
            dashboard = getSharedPreferences("dot", 0).getBoolean("dashboard", false)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT>=33) registerReceiver(unlockReceiver, filter, Context.RECEIVER_EXPORTED) else registerReceiver(unlockReceiver, filter)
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
        private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float = 15f, color: Int = white, right: Boolean = true) {
            p.color = color
            p.style = Paint.Style.FILL
            p.typeface = codeFont
            p.textSize = size
            p.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            c.drawText(s, x, y, p)
        }
        private fun dots(c: Canvas, y: Float, value: Int, color: Int, rows: Int = 1) {
            val progress = phase(650f+y*.6f, 650f)
            for (i in 0 until 18*rows) {
                p.style = Paint.Style.FILL
                p.color = if (i<value.coerceIn(0, 100)*18*rows*progress/100) color else dim
                c.drawRect(246f+(i%18)*8f, y+(i/18)*8f, 251f+(i%18)*8f, y+(i/18)*8f+5f, p)
            }
        }
        private fun metric(c: Canvas, label: String, value: String, y: Float, percent: Int, color: Int = cyan, rows: Int = 1) {
            text(c, label, 390f, y, 14f)
            text(c, value, 390f, y+19, 13f, color)
            dots(c, y+28, percent, color, rows)
        }
        private val glyphs = arrayOf("111101101101111","010110010010111","111001111100111","111001111001111","101101111001001","111100111001111","111100111101111","111001001001001","111101111101111","111101111001111")
        private fun digits(c: Canvas, s: String, y: Float, color: Int) {
            val progress = phase(150f+y*1.2f, 850f)
            s.forEachIndexed {
                n, ch -> val g = glyphs[ch.digitToInt()]
                for (i in g.indices) {
                    if (g[i]!='1') continue
                    val x = 246f+n*76+(i%3)*22
                    val yy = y+(i/3)*19
                    val filled = progress>(n*15+i)/30f
                    p.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
                    p.strokeWidth = 1f
                    p.color = if (filled) color else Color.rgb(95, 95, 95)
                    c.drawRect(x, yy, x+16, yy+15, p)
                }
            }
            p.style = Paint.Style.FILL
        }
        private fun fmt(s: String) = SimpleDateFormat(s, Locale.getDefault()).format(Date())
        private fun draw() {
            handler.removeCallbacks(tick)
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
            if (visible) handler.postDelayed(tick, if (pendingUnlock) 100L else if (bootElapsed()<2200L || switchStart>0L) 16L else 1000L)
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
            text(c, TextUtils.ellipsize(s, android.text.TextPaint(p), 220f, TextUtils.TruncateAt.END).toString(), 28f, y, size, color, false)
        }
        private fun render(c: Canvas) {
            val battery = (getSystemService(BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            val volume = 100*audio.getStreamVolume(AudioManager.STREAM_MUSIC)/audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val brightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)*100/255
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.getNetworkCapabilities(cm.activeNetwork)
            section(c, 0f, 30f, 85f) {
                text(c,"DOT // SYSTEM", 28f, 52f, 13f, red, false)
                text(c, if (dashboard)"SECONDARY" else"PRIMARY", 28f, 72f, 10f, Color.GRAY, false)
            }
            section(c, 1250f, 100f, 330f) {
                val icons = listOf("▧","◎","✉","▣")
                icons.forEachIndexed {
                    i, s -> text(c, s, 55f, 145f+i*52, 25f, white, false)
                }
            }
            if (!dashboard) {
                digits(c, fmt("HH"), 48f, white)
                digits(c, fmt("mm"), 146f, red)
                digits(c, fmt("ss"), 244f, white)
            }  else {
                text(c,"HOUR", 390f, 55f)
                text(c, fmt("HH:mm:ss"), 390f, 78f, 20f)
                metric(c,"BRIGHTNESS","$brightness%", 112f, brightness, red)
                metric(c,"VOLUME","$volume%", 165f, volume, red)
                metric(c,"WIFI", if (net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true)"CONNECTED" else"OFFLINE", 218f, if (net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true) 100 else 0, red)
                metric(c,"CELLULAR", if (net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)==true)"ACTIVE" else"INACTIVE", 271f, if (net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)==true) 100 else 0, red)
            }
            section(c, 750f, 350f, 455f) {
                metric(c,"BATTERY","$battery%", 375f, battery, cyan, 3)
            }
            data.refresh()
            section(c, 1000f, 455f, 530f) {
                text(c,"// WEATHER", 390f, 470f)
                text(c, data.weather(), 390f, 492f, 18f, red)
                text(c,"SUNSET "+data.sunset(), 390f, 514f, 12f, Color.GRAY)
            }
            data.startSteps()
            val steps = data.steps()
            section(c, 1200f, 530f, 615f) {
                text(c,"// STEPS", 390f, 550f)
                text(c, steps?.let {
"$it / 10000"
                }
                ?:"SENSOR / ACCESS OFF", 390f, 572f, 12f, Color.GRAY)
                dots(c, 585f, ((steps ?: 0L)/100).coerceIn(0, 100).toInt(), cyan, 2)
            }
            section(c, 1400f, 615f, 690f) {
                text(c,"CALENDAR", 390f, 630f)
                text(c, fmt("dd/MM/yyyy"), 390f, 655f, 18f, red)
                text(c, fmt("EEEE").uppercase(), 390f, 675f, 12f, Color.GRAY)
            }
            val m = media()
            val md = m?.metadata
            val playing = m?.playbackState?.state==PlaybackState.STATE_PLAYING
            section(c, 1600f, 785f, 900f) {
                text(c, if (playing)"MUSIC / PLAYING" else"MUSIC / PAUSED", 28f, 805f, 12f, red, false)
                musicLine(c, md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.description?.title?.toString() ?:"NO ACTIVE TRACK", 828f, 13f, white)
                musicLine(c, md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.description?.subtitle?.toString() ?:"ENABLE MUSIC ACCESS", 847f, 11f, Color.GRAY)
                text(c, fmt("EEE, dd MMM yyyy").uppercase(), 390f, 850f, 11f, red)
                text(c, Build.MODEL, 390f, 870f, 10f, Color.GRAY)
            }
        }
        private fun launch(intent: Intent) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            }  catch (_: Exception) {
            }
        }
        override fun onTouchEvent(e: MotionEvent) {
            if (e.action==MotionEvent.ACTION_UP && unlocked() && bootElapsed()>=2200L) {
                val x = e.x*420/w
                val y = e.y*900/h
                when {
                    x>240 && y<345 -> {
                        dashboard = !dashboard
                        switchStart = SystemClock.uptimeMillis()
                        getSharedPreferences("dot", 0).edit().putBoolean("dashboard", dashboard).apply()
                        draw()
                    }
                }
            }
            super.onTouchEvent(e)
        }
    }
}
