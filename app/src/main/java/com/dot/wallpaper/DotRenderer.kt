package com.dot.wallpaper

import android.content.Context
import android.content.Context.BATTERY_SERVICE
import android.content.Context.AUDIO_SERVICE
import android.content.Context.CONNECTIVITY_SERVICE
import android.content.Context.MEDIA_SESSION_SERVICE
import android.content.Context.ALARM_SERVICE
import android.content.ComponentName
import android.graphics.*
import android.os.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.*
import android.net.*
import android.provider.Settings
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.*
import com.dot.wallpaper.DashboardLayout.Module

/** Shared canvas renderer for the wallpaper service and the in-app editor. */
class DotRenderer(private val context: Context, private val data: DashboardData, private val preview: Boolean = false, private val lockScreen: Boolean = false) {
    private val prefs = ScreenProfile.preferences(context, lockScreen)
    private val sharedPrefs = ScreenProfile.preferences(context, false)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val showcase = ShowcaseRenderer(context, preview)
    private val red get() = prefs.getInt("accent_color", Color.rgb(190, 62, 67))
    private val cyan get() = prefs.getInt("secondary_color", Color.rgb(90, 174, 194))
    private val white get() = prefs.getInt("text_color", Color.rgb(235, 235, 235))
    private val dim = Color.rgb(53, 53, 53)
    private val weatherEnd = 722f
    private fun shown(key: String) = prefs.getBoolean("show_$key", ScreenProfile.visibleByDefault(key, lockScreen))
    private fun bootDuration() = prefs.getInt("boot_ms", 2400).coerceIn(400, 6000).toLong()

    private val codeFont by lazy {
        try {
            Typeface.createFromAsset(context.assets,"fonts/JetBrainsMono-Regular.ttf")
        }  catch (_: Exception) {
            Typeface.MONOSPACE
        }
    }

    private var animationStart = 0L
    private var dashboard = prefs.getBoolean("dashboard", false)
    private var clockInfo = prefs.getBoolean("clock_info", false)
    private var forceAnimation = false

    fun replayInitialization() {
        if (lockScreen) return
        forceAnimation = true
        animationStart = SystemClock.uptimeMillis()
    }

    fun testNotification() { if (!lockScreen) showcase.previewTest() }

    fun update(active: Boolean) {
        if (!active) return
        val selected = prefs.getBoolean("dashboard", false)
        val info = prefs.getBoolean("clock_info", false)
        if (selected != dashboard || info != clockInfo) {
            dashboard = selected
            clockInfo = info
            animationStart = SystemClock.uptimeMillis()
            forceAnimation = false
        }
        if (!lockScreen) showcase.update(true)
    }

    fun animating(): Boolean =
        !lockScreen && (((forceAnimation || prefs.getBoolean("boot_animation", true)) &&
            animationStart > 0L && SystemClock.uptimeMillis() - animationStart < bootDuration()) ||
            showcase.animating())

    // A gentle condition-icon pulse does not require the full 60 fps animation loop.
    fun idleFrameDelay(): Long =
        if (dashboard && prefs.getBoolean("weather_icon_animation", true)) 200L else 1000L

    private fun phase(delay: Float, duration: Float): Float {
        if (lockScreen || animationStart == 0L || (!forceAnimation && !prefs.getBoolean("boot_animation", true))) return 1f
        val elapsed = SystemClock.uptimeMillis() - animationStart
        val x = ((elapsed * 2400f / bootDuration() - delay) / duration).coerceIn(0f, 1f)
        return x * x * (3 - 2 * x)
    }

    private fun layout() = DashboardLayout.plan(clockInfo, ::shown)

    private fun railScale(): Float {
        if (!dashboard) return prefs.getInt("rail_scale", 90).coerceIn(55, 100) / 100f
        val requested = prefs.getInt("weather_scale", 90).coerceIn(55, 120) / 100f
        val bottom = if (lockScreen) 850f else prefs.getInt("showcase_y", 762).coerceIn(550, 780).toFloat() - 12f
        val end = if (lockScreen && shown("footer")) weatherEnd + 38f else weatherEnd
        return minOf(requested, ((bottom - 42f - railY()) / (end - 42f)).coerceAtLeast(.10f))
    }

    // Both panels use an inward-facing text anchor. Do not mirror the glyphs.
    private fun rightAligned() = if (dashboard) prefs.getString("weather_side", "Right") == "Right"
        else prefs.getString("rail_side", "Left") == "Right"

    // Weather uses the exact width of its 25-column progress grid.
    // The same rail bounds drive text, solar graph, taps and photo avoidance.
    private val dotColumns = 25
    private val dotPitch = 4.8f
    private val dotSize = 3.5f
    private val dotGridWidth get() = (dotColumns - 1) * dotPitch + dotSize
    private fun railRightEdge() = if (dashboard) 20f + dotGridWidth else 180f

    private fun railOffset(): Float = if (dashboard) {
        val anchor = if (rightAligned()) 380f - (railRightEdge() - 20f) * railScale() else 0f
        anchor + prefs.getInt("weather_x", 0)
    } else ScreenProfile.horizontalOffset(prefs, railScale())

    private fun railY() = prefs.getInt(if (dashboard) "weather_y" else "rail_y", ScreenProfile.verticalOffset(lockScreen))

    private fun weatherCondition(code: Int): String = when (code) {
        0 -> "CLEAR SKY"
        1 -> "MAINLY CLEAR"
        2 -> "PARTLY CLOUDY"
        3 -> "OVERCAST"
        45, 48 -> "FOG"
        51, 53, 55, 56, 57 -> "DRIZZLE"
        61, 63, 65, 66, 67 -> "RAIN"
        71, 73, 75, 77, 85, 86 -> "SNOW"
        80, 81, 82 -> "SHOWERS"
        95, 96, 99 -> "THUNDERSTORM"
        else -> "UNAVAILABLE"
    }

    private fun renderWeather(c: Canvas) {
        data.refresh()
        val details = data.weatherDetails()
        val current = details?.optJSONObject("current")
        val daily = details?.optJSONObject("daily")
        val zone = try { ZoneId.of(details?.optString("timezone", "") ?: "") } catch (_: Exception) { null }
        val localNow = zone?.let { ZonedDateTime.now(it) }
        val dates = daily?.optJSONArray("time")
        val today = if (localNow != null && dates != null) {
            (0 until dates.length()).firstOrNull { dates.optString(it) == localNow.toLocalDate().toString() } ?: -1
        } else -1
        val dateFormat = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.US)
        val updated = data.weatherUpdatedAt()?.let { millis -> zone?.let { Instant.ofEpochMilli(millis).atZone(it) } }
        fun stamp(value: ZonedDateTime?) = value?.format(dateFormat)?.uppercase(Locale.US) ?: "--"
        fun number(key: String): Double = current?.optDouble(key, Double.NaN) ?: Double.NaN
        fun dayNumber(key: String, day: Int = 0): Double =
            if (today < 0) Double.NaN else daily?.optJSONArray(key)?.optDouble(today + day, Double.NaN) ?: Double.NaN
        fun fmtNumber(value: Double, suffix: String = "") =
            if (value.isFinite()) String.format(Locale.US, "%.0f%s", value, suffix) else "--"
        fun percent(label: String, value: Double, y: Float) {
            text(c, "$label " + fmtNumber(value, "%"), 20f, y, 12f)
            dots(c, y + 8f, if (value.isFinite()) value.toInt() else 0, white, 5)
        }
        section(c, 0f, 42f, 182f) {
            text(c, "SECONDARY / WEATHER", 20f, 57f, 10f, cyan)
            text(c, (details?.optString("place")?.takeIf { it.isNotBlank() }
                ?: sharedPrefs.getString("city", "").orEmpty().ifBlank { "SET WEATHER CITY" }).uppercase(Locale.US), 20f, 74f, 11f)
            text(c, stamp(localNow), 20f, 90f, 10f, cyan)
            text(c, "UPDATED " + stamp(updated), 20f, 105f, 9f, white)
            text(c, "TEMP " + fmtNumber(number("temperature_2m"), "°C"), 20f, 128f, 17f, white)
            text(c, "FEELS " + fmtNumber(number("apparent_temperature"), "°C"), 20f, 148f, 13f, red)
            text(c, "H " + fmtNumber(dayNumber("temperature_2m_max"), "°C") +
                " / L " + fmtNumber(dayNumber("temperature_2m_min"), "°C"), 20f, 168f, 11f, cyan)
        }
        section(c, 350f, 182f, 302f) {
            val code = number("weather_code").takeIf { it.isFinite() }?.toInt() ?: -1
            val iconWidth = WeatherWidgets.conditionIconSize
            val gap = 7f
            val iconX = if (rightAligned()) 20f else railRightEdge() - iconWidth
            val fontScale = prefs.getInt("font_size", 100).coerceIn(75, 125) / 100f
            // Center the icon across both text lines rather than at the section's top.
            val iconY = (202f - 10f * .84f * fontScale + 220f - iconWidth) / 2f
            val textWidth = railRightEdge() - 20f - iconWidth - gap
            WeatherWidgets.conditionIcon(c, details, code, iconX, iconY, white,
                prefs.getBoolean("weather_icon_animation", true))
            text(c, "CONDITION", 20f, 202f, 10f, cyan, maxWidth = textWidth)
            text(c, weatherCondition(code), 20f, 220f, 11f, maxWidth = textWidth)
            text(c, "3-DAY FORECAST", 20f, 242f, 10f, cyan)
            for (i in 0..2) {
                val label = if (i == 0) "TODAY" else "D+$i"
                val dayCode = dayNumber("weather_code", i).takeIf { it.isFinite() }?.toInt() ?: -1
                text(c, "$label " + weatherCondition(dayCode), 20f, 258f + i * 14f, 9f)
            }
        }
        section(c, 650f, 302f, 463f) {
            percent("RAIN TODAY", dayNumber("precipitation_probability_max"), 318f)
            percent("CLOUD", number("cloud_cover"), 370f)
            percent("HUMID", number("relative_humidity_2m"), 422f)
        }
        section(c, 950f, 463f, 507f) {
            text(c, "PRESSURE", 20f, 478f, 10f, cyan)
            text(c, fmtNumber(number("surface_pressure"), " HPA"), 20f, 493f, 12f)
        }
        section(c, 1150f, 507f, 592f) {
            val speed = number("wind_speed_10m")
            val direction = number("wind_direction_10m")
            val compass = if (direction.isFinite()) {
                val normalized = ((direction % 360.0) + 360.0) % 360.0
                arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[
                    ((normalized + 22.5) / 45.0).toInt() % 8]
            } else "--"
            text(c, "WIND " + fmtNumber(speed, " KM/H"), 20f, 521f, 12f, white)
            text(c, "FROM " + compass + " / " + fmtNumber(direction, "°"), 20f, 537f, 10f, cyan)
            // Absolute speed meter, not a percentage of a local maximum.
            text(c, "METER 0-100 KM/H", 20f, 552f, 9f, cyan)
            dots(c, 560f, if (speed.isFinite()) speed.coerceIn(0.0, 100.0).toInt() else 0, white, 5)
        }
        section(c, 1370f, 596f, 668f) {
            WeatherWidgets.solar(c, details, 20f, 596f, railRightEdge() - 20f, white, cyan, red)
        }
        section(c, 1600f, 672f, weatherEnd) {
            text(c, "OPEN-METEO", 20f, 685f, 8f, white)
            if (details == null) text(c, "WAITING FOR DATA", 20f, 698f, 9f, cyan)
            if (!lockScreen) text(c, "PRIMARY >", 20f, 711f, 10f, white)
        }
    }

    private fun showcaseTop(): Float {
        val base = prefs.getInt("showcase_y", 762).coerceIn(550, 780).toFloat()
        if (dashboard || prefs.getBoolean("pin_app_row", true)) return base
        val removed = DashboardLayout.removedHeight(clockInfo, ::shown)
        return (base - removed * railScale()).coerceAtLeast(42f)
    }

    private fun hasAppRow(): Boolean =
        shown("apps") && prefs.getString("showcase", "").orEmpty().split(",").any { it.isNotBlank() }

    fun draw(c: Canvas, width: Float, height: Float, unlocked: Boolean) {
        c.drawColor(Color.BLACK)
        c.save()
        c.scale(width / 420f, height / 900f)
        c.save()
        val railScale = railScale()
        c.translate(railOffset(), railY().toFloat())
        c.scale(railScale, railScale, 20f, 42f)
        if (dashboard) renderWeather(c) else render(c)
        if (lockScreen && shown("footer")) {
            val y = if (dashboard) weatherEnd + 16f else 42f + DashboardLayout.height(layout()) + 14f
            text(c, "UPTIME: ${SystemClock.elapsedRealtime() / 86400000L} DAYS", 20f, y, 10f, cyan)
            text(c, Build.MODEL.uppercase(Locale.US), 20f, y + 13f, 10f)
        }
        c.restore()
        if ((!lockScreen && unlocked) || lockScreen) {
            val scale = railScale()
            val railLeft = railOffset() + 20f
            val railRight = railLeft + (railRightEdge() - 20f) * scale
            val photoBottom = if (lockScreen) 870f else showcaseTop() - 10f
            PhotoSlides.draw(context, prefs, c, cyan, rightAligned(), railLeft, railRight, photoBottom)
        }
        if (!lockScreen && unlocked) section(c, 1800f, 0f, 900f) {
            showcase.draw(c, unlocked, white, red, showcaseTop())
        }
        if (!lockScreen && unlocked && shown("footer")) section(c, 1980f, 0f, 900f) {
            val y = showcaseTop() + if (hasAppRow()) {
                if (prefs.getBoolean("show_counts", true)) 88f else 65f
            } else 12f
            val days = SystemClock.elapsedRealtime() / 86400000L
            val footerX = if (rightAligned()) 400f else 20f
            text(c, "UPTIME: $days DAYS", footerX, y, 10f, cyan, rightAligned(), alignRail = false)
            text(c, Build.MODEL.uppercase(Locale.US), footerX, y + 13f, 10f, white, rightAligned(), alignRail = false)
        }

        c.restore()
    }

    fun packageAt(x: Float, y: Float) = if (lockScreen) null else showcase.packageAt(x, y, showcaseTop())

    private fun localPoint(x: Float, y: Float): Pair<Float, Float> {
        val scale = railScale()
        return Pair((x - railOffset() - 20f) / scale + 20f,
            (y - railY() - 42f) / scale + 42f)
    }

    fun clockAt(x: Float, y: Float): Boolean {
        if (lockScreen || dashboard || !shown("clock")) return false
        val (localX, localY) = localPoint(x, y)
        val clock = layout().firstOrNull { it.module == Module.CLOCK || it.module == Module.SMALL_CLOCK } ?: return false
        return localX in 15f..(if (rightAligned()) railRightEdge() + 5f else 160f) && localY in clock.top..(clock.top + clock.height)
    }

    fun weatherAt(x: Float, y: Float): Boolean {
        if (lockScreen) return false
        val (localX, localY) = localPoint(x, y)
        if (dashboard) return localX in 15f..(railRightEdge() + 5f) && localY in 42f..weatherEnd
        val weather = layout().firstOrNull { it.module == Module.WEATHER } ?: return false
        return localX in 15f..(if (rightAligned()) railRightEdge() + 5f else 180f) && localY in weather.top..(weather.top + weather.height)
    }

    // Align text to the selected rail edge, preserving the normal reading direction.
    private fun text(
        c: Canvas, s: String, x: Float, y: Float,
        size: Float = 12f, color: Int = white, right: Boolean = false, alignRail: Boolean = true,
        maxWidth: Float = Float.POSITIVE_INFINITY
    ) {
        p.color = color
        p.style = Paint.Style.FILL
        p.typeface = codeFont
        var scaled = size * prefs.getInt("font_size", 100).coerceIn(75, 125) / 100f
        val useRight = right || (alignRail && rightAligned())
        val anchor = if (alignRail && rightAligned()) railRightEdge() else x
        val pixel = prefs.getBoolean("pixel_font", true) && DotMatrixFont.supports(s)
        p.textSize = scaled
        // Keep long forecasts and city labels inside the right-side rail.
        if (alignRail) {
            val width = if (pixel) DotMatrixFont.width(s, scaled) else p.measureText(s)
            val available = minOf(railRightEdge() - 20f, maxWidth)
            if (width > available) scaled *= available / width
            p.textSize = scaled
        }
        p.textAlign = if (useRight) Paint.Align.RIGHT else Paint.Align.LEFT
        if (pixel) {
            val left = if (useRight) anchor - DotMatrixFont.width(s, scaled) else anchor
            DotMatrixFont.draw(c, p, s, left, y, scaled)
        } else c.drawText(s, anchor, y, p)
    }

    private fun dots(
        c: Canvas, y: Float, value: Int, color: Int, rows: Int = 1
    ) {
        val progress = phase(400f + y * 1.1f, 650f)
        val columns = dotColumns
        val count = columns * rows
        for (i in 0 until count) {
            val column = i % columns
            val x = if (rightAligned()) railRightEdge() - dotSize - column * dotPitch
                else 20f + column * dotPitch
            val top = y + (i / columns) * 5f
            p.style = Paint.Style.FILL
            p.color = if (i < value.coerceIn(0, 100) * count * progress / 100) color else dim
            if (prefs.getBoolean("round_dots", true)) c.drawCircle(x + dotSize / 2f, top + dotSize / 2f, dotSize / 2f, p)
            else c.drawRect(x, top, x + dotSize, top + dotSize, p)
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
        if (rightAligned()) c.translate(railRightEdge() - 20f - 96f * scale, 0f)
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

    private fun section(c: Canvas, delay: Float, top: Float, bottom: Float, block:()->Unit) {
        val f = phase(delay, 420f)
        if (f <= 0f) return
        if (f >= 1f) {
            block()
            return
        }
        c.save()
        c.clipRect(0f, top, 420f, top+(bottom-top)*f)
        block()
        c.restore()
    }
    private fun media(): MediaController?  =  try {
        val sessions = (context.getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(ComponentName(context, DotNotificationListener::class.java))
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
        val batteryManager = context.getSystemService(BATTERY_SERVICE) as BatteryManager
        val battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .coerceIn(0, 100)
        val audio = context.getSystemService(AUDIO_SERVICE) as AudioManager
        val volume = 100 * audio.getStreamVolume(AudioManager.STREAM_MUSIC) /
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val brightness = Settings.System.getInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0
        ) * 100 / 255
        val connectivity = context.getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val wifi = net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val cellular = net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

        // Each visible block consumes its own height; hidden blocks are absent
        // from the layout rather than drawn into an empty fixed-size slot.
        layout().forEachIndexed { index, block ->
            val sourceTop = block.module.sourceTop
            c.save()
            c.translate(0f, block.top - sourceTop)
            try {
                section(c, (index * 130f).coerceAtMost(1650f), sourceTop, sourceTop + block.height) {
                    when (block.module) {
                        Module.HEADER -> {
                            text(c, "SYSTEM / " + if (clockInfo) "02" else "01", 20f, 57f, 10f)
                            if (shown("date")) text(c, fmt("EEE dd MMM").uppercase(), 20f, 72f, 10f, cyan)
                        }
                        Module.CLOCK -> {
                            digits(c, fmt("HH"), 91f, white)
                            digits(c, fmt("mm"), 157f, white)
                            digits(c, fmt("ss"), 223f, red)
                        }
                        Module.SMALL_CLOCK -> text(c, fmt("HH:mm:ss"), 20f, 100f, 17f)
                        Module.QUICK_SOUND -> {
                            metric(c, "BRIGHTNESS", "$brightness%", 126f, brightness, red)
                            metric(c, "VOLUME", "$volume%", 164f, volume, red)
                        }
                        Module.QUICK_NETWORK -> {
                            metric(c, "WIFI", if (wifi) "CONNECTED" else "OFFLINE", 202f,
                                if (wifi) 100 else 0)
                            metric(c, "CELLULAR", if (cellular) "ACTIVE" else "INACTIVE", 240f,
                                if (cellular) 100 else 0)
                        }
                        Module.ALARM -> {
                            val alarm = (context.getSystemService(ALARM_SERVICE) as android.app.AlarmManager).nextAlarmClock
                            val alarmTime = alarm?.let {
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it.triggerTime))
                            } ?: "NOT SET"
                            text(c, "ALARM", 20f, 300f)
                            text(c, alarmTime, 20f, 314f, 11f, cyan)
                        }
                        Module.BATTERY -> metric(c, "BATTERY", "$battery%", 337f, battery, cyan, 5)
                        Module.SYSTEM -> {
                            val alarmVolume = 100 * audio.getStreamVolume(AudioManager.STREAM_ALARM) /
                                audio.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
                            val ring = 100 * audio.getStreamVolume(AudioManager.STREAM_RING) /
                                audio.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
                            val mode = when (audio.ringerMode) {
                                AudioManager.RINGER_MODE_SILENT -> "SILENT"
                                AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
                                else -> "NORMAL"
                            }
                            text(c, "MODE $mode", 20f, 402f)
                            text(c, "RING $ring", 20f, 414f, 11f, cyan)
                            dots(c, 418f, ring, white)
                            text(c, "ALARM $alarmVolume", 20f, 434f, 11f, red)
                            dots(c, 438f, alarmVolume, white)
                            text(c, "MEDIA $volume", 20f, 454f, 11f, red)
                            dots(c, 458f, volume, white)
                            text(c, "SCREEN $brightness", 20f, 474f, 11f, cyan)
                            dots(c, 478f, brightness, white)
                        }
                        Module.CONNECTION -> {
                            text(c, "CONNECTION", 20f, 505f)
                            text(c, if (wifi) "WIFI / ONLINE" else "WIFI / OFF", 20f, 520f, 10f, cyan)
                            text(c, if (cellular) "CELL / ONLINE" else "CELL / OFF", 20f, 535f, 10f, red)
                            dots(c, 543f, if (wifi || cellular) 100 else 0, white)
                        }
                        Module.WEATHER -> {
                            data.refresh()
                            text(c, "WEATHER " + data.weather(), 20f, 565f, 11f, cyan)
                            text(c, "SUNSET " + data.sunset(), 20f, 588f, 11f, cyan)
                        }
                        Module.STEPS -> {
                            data.startSteps()
                            val steps = data.steps()
                            val goal = sharedPrefs.getInt("step_goal", 10000).coerceAtLeast(1000)
                            text(c, "STEPS", 20f, 610f)
                            text(c, steps?.let { "$it / $goal" } ?: "NO SENSOR / ACCESS", 20f, 624f, 10f, cyan)
                            dots(c, 631f, ((steps ?: 0L) * 100 / goal).coerceIn(0, 100).toInt(), white, 3)
                        }
                        Module.DATE -> text(c, fmt("dd/MM/yyyy"), 20f, 670f, 11f, red)
                        Module.MUSIC -> {
                            val controller = media()
                            val metadata = controller?.metadata
                            val playing = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
                            text(c, if (playing) "MUSIC / PLAYING" else "MUSIC / IDLE", 20f, 703f, 10f, red)
                            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "NO ACTIVE TRACK"
                            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                            musicLine(c, title, 720f, 11f, white)
                            musicLine(c, artist, 734f, 10f, cyan)
                        }
                    }
                }
            } finally {
                c.restore()
            }
        }
    }
}
