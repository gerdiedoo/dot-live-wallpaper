package com.dot.wallpaper

import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.os.SystemClock
import java.util.Locale
import kotlin.math.sin

/** Configurable notification row. Never reads notification contents. */
class ShowcaseRenderer(private val context: Context, private val preview: Boolean = false) {
    private val prefs = context.getSharedPreferences("dot", 0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val icons = mutableMapOf<String, Bitmap>()
    private val dottedIcons = mutableMapOf<String, Bitmap>()
    private val seen = mutableMapOf<String, Long>()
    private val started = mutableMapOf<String, Long>()
    private var testToken = prefs.getLong("test_animation", 0)
    private var testStarted = 0L
    private var testPending = !preview && testToken > 0L && SystemClock.elapsedRealtime() - testToken in 0L..60000L

    private fun packages() = prefs.getString("showcase", "").orEmpty()
        .split(",").filter { it.isNotBlank() }.take(5)

    private fun duration() = prefs.getInt("notification_ms", 2400).coerceIn(400, 6000).toLong()

    fun previewTest() {
        val now = SystemClock.elapsedRealtime()
        testStarted = now
        packages().forEach { started[it] = now }
    }

    fun update(visible: Boolean) {
        if (!visible) return
        val now = SystemClock.elapsedRealtime()
        val token = prefs.getLong("test_animation", 0)
        if (!preview && token != testToken) {
            testToken = token
            testPending = true
        }
        if (testPending) {
            testPending = false
            testStarted = now
            packages().forEach { started[it] = now }
        }
        for (pkg in packages()) {
            val event = DotNotificationListener.pulses[pkg] ?: continue
            if (event != seen[pkg]) {
                seen[pkg] = event
                if (now - event in 0L..60000L) started[pkg] = now
            }
        }
        started.entries.removeAll { now - it.value > duration() }
    }

    fun animating(): Boolean = prefs.getBoolean("notification_animation", true) &&
        prefs.getBoolean("show_apps", true) && started.isNotEmpty()

    private fun label(pkg: String) = try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0))
            .toString()
    } catch (_: Exception) { pkg.substringAfterLast('.') }

    private fun icon(pkg: String): Bitmap? {
        icons[pkg]?.let { return it }
        return try {
            val original = context.packageManager.getApplicationIcon(pkg)
            val drawable = (if (original is AdaptiveIconDrawable) {
                if (Build.VERSION.SDK_INT >= 33) original.monochrome ?: original.foreground
                else original.foreground
            } else original) ?: original
            val result = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 72, 72)
            drawable.draw(Canvas(result))
            icons[pkg] = result
            result
        } catch (_: Exception) { null }
    }

    private fun text(c: Canvas, value: String, x: Float, baseline: Float, size: Float, color: Int) {
        paint.color = color
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = size
        if (prefs.getBoolean("pixel_font", true) && DotMatrixFont.supports(value)) {
            DotMatrixFont.draw(c, paint, value, x - DotMatrixFont.width(value, size) / 2, baseline, size)
        } else c.drawText(value, x, baseline, paint)
    }

    // Clean silhouettes of common messaging icons; no launcher background masks.
    private fun symbol(c: Canvas, pkg: String, x: Float, y: Float, size: Float, color: Int) {
        c.save()
        c.translate(x - size / 2, y - size / 2)
        c.scale(size / 32, size / 32)
        paint.color = color
        paint.style = Paint.Style.FILL
        val path = Path()
        when (pkg) {
            "com.google.android.gm" -> {
                path.moveTo(1f, 28f); path.lineTo(1f, 4f); path.lineTo(7f, 4f)
                path.lineTo(16f, 13f); path.lineTo(25f, 4f); path.lineTo(31f, 4f)
                path.lineTo(31f, 28f); path.lineTo(25f, 28f); path.lineTo(25f, 13f)
                path.lineTo(16f, 21f); path.lineTo(7f, 13f); path.lineTo(7f, 28f)
                path.close(); c.drawPath(path, paint)
            }
            "com.facebook.orca" -> {
                c.drawOval(1f, 1f, 31f, 29f, paint)
                path.moveTo(7f, 23f); path.lineTo(7f, 31f); path.lineTo(15f, 26f)
                path.close(); c.drawPath(path, paint)
                paint.color = Color.BLACK
                path.reset(); path.moveTo(6f, 20f); path.lineTo(14f, 11f)
                path.lineTo(19f, 15f); path.lineTo(26f, 11f); path.lineTo(18f, 22f)
                path.lineTo(13f, 17f); path.close(); c.drawPath(path, paint)
            }
            "com.whatsapp", "com.whatsapp.w4b" -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.5f
                c.drawCircle(16f, 15f, 13f, paint)
                paint.style = Paint.Style.FILL
                path.moveTo(5f, 22f); path.lineTo(2f, 31f); path.lineTo(13f, 27f)
                path.close(); c.drawPath(path, paint)
                handset(c, color, 8f, 7f, 16f)
            }
            "com.google.android.dialer", "com.android.dialer", "com.android.phone" -> {
                c.drawCircle(16f, 16f, 15f, paint)
                handset(c, Color.BLACK, 6f, 6f, 20f)
            }
            "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" -> {
                c.drawRoundRect(1f, 3f, 31f, 26f, 6f, 6f, paint)
                path.moveTo(6f, 22f); path.lineTo(6f, 31f); path.lineTo(17f, 23f)
                path.close(); c.drawPath(path, paint)
                paint.color = Color.BLACK
                c.drawRect(7f, 10f, 25f, 12f, paint)
                c.drawRect(7f, 16f, 22f, 18f, paint)
            }
            "com.discord" -> {
                path.moveTo(6f, 8f); path.lineTo(12f, 5f); path.lineTo(13f, 8f)
                path.lineTo(19f, 8f); path.lineTo(20f, 5f); path.lineTo(26f, 8f)
                path.quadTo(31f, 15f, 31f, 25f); path.lineTo(23f, 29f)
                path.lineTo(20f, 25f); path.quadTo(16f, 27f, 12f, 25f)
                path.lineTo(9f, 29f); path.lineTo(1f, 25f)
                path.quadTo(1f, 15f, 6f, 8f); path.close()
                c.drawPath(path, paint)
                paint.color = Color.BLACK
                c.drawOval(8f, 14f, 13f, 20f, paint)
                c.drawOval(19f, 14f, 24f, 20f, paint)
            }
            "com.instagram.android" -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
                c.drawRoundRect(2f, 2f, 30f, 30f, 7f, 7f, paint)
                c.drawCircle(16f, 16f, 7f, paint)
                paint.style = Paint.Style.FILL; c.drawCircle(24f, 8f, 2f, paint)
            }
            else -> {
                val bitmap = icon(pkg)
                if (bitmap != null) {
                    paint.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                    c.drawBitmap(bitmap, null, RectF(0f, 0f, 32f, 32f), paint)
                    paint.colorFilter = null
                } else text(c, label(pkg).take(1).uppercase(Locale.US), 16f, 25f, 27f, color)
            }
        }
        paint.style = Paint.Style.FILL
        c.restore()
    }

    // Preserve the original 16 x 16 dotted launcher icon style.
    private fun dottedSymbol(c: Canvas, pkg: String, x: Float, y: Float, size: Float, color: Int) {
        val bitmap = dottedIcons[pkg] ?: try {
            val drawable = context.packageManager.getApplicationIcon(pkg)
            Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0, 0, 16, 16)
                drawable.draw(Canvas(it))
                dottedIcons[pkg] = it
            }
        } catch (_: Exception) { null }
        if (bitmap == null) {
            symbol(c, pkg, x, y, size, color)
            return
        }
        val pitch = size / 16f
        paint.style = Paint.Style.FILL
        for (row in 0 until 16) {
            for (col in 0 until 16) {
                val pixel = bitmap.getPixel(col, row)
                val light = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
                if (Color.alpha(pixel) < 96 || light < 45) continue
                paint.color = Color.rgb(
                    Color.red(color) * light / 255,
                    Color.green(color) * light / 255,
                    Color.blue(color) * light / 255
                )
                val left = x - size / 2 + col * pitch
                val top = y - size / 2 + row * pitch
                c.drawRect(left, top, left + pitch * .76f, top + pitch * .76f, paint)
            }
        }
    }

    private fun drawIcon(c: Canvas, pkg: String, x: Float, y: Float, size: Float, color: Int) {
        if (prefs.getString("icon_style", "Dotted") == "Dotted") {
            dottedSymbol(c, pkg, x, y, size, color)
        } else symbol(c, pkg, x, y, size, color)
    }

    // Hit testing uses the same coordinates as the visible row.
    fun packageAt(x: Float, y: Float): String? {
        if (!prefs.getBoolean("show_apps", true)) return null
        val items = packages()
        if (items.isEmpty()) return null
        val width = prefs.getInt("showcase_width", 390).coerceIn(180, 400).toFloat()
        val top = prefs.getInt("showcase_y", 762).coerceIn(550, 800).toFloat()
        val left = (420f - width) / 2
        if (x < left || x >= left + width || y !in top..(top + 76f)) return null
        val slot = width / items.size
        return items.getOrNull(((x - left) / slot).toInt())
    }

    private fun handset(c: Canvas, color: Int, x: Float, y: Float, size: Float) {
        c.save(); c.translate(x, y); c.scale(size / 20, size / 20)
        paint.color = color
        val path = Path().apply {
            moveTo(3f, 0f); lineTo(8f, 5f); lineTo(6f, 8f)
            quadTo(9f, 13f, 13f, 14f); lineTo(16f, 11f); lineTo(20f, 16f)
            quadTo(18f, 21f, 13f, 19f); quadTo(2f, 14f, 0f, 5f); close()
        }
        c.drawPath(path, paint); c.restore()
    }

    fun draw(c: Canvas, unlocked: Boolean, white: Int, accent: Int) {
        if (!prefs.getBoolean("show_apps", true)) return
        val packages = packages()
        if (packages.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val width = prefs.getInt("showcase_width", 390).coerceIn(180, 400).toFloat()
        val top = prefs.getInt("showcase_y", 762).coerceIn(550, 800).toFloat()
        val size = prefs.getInt("icon_size", 31).coerceIn(18, 42).toFloat()
        val slot = width / packages.size
        val left = (420f - width) / 2
        val enabled = prefs.getBoolean("notification_animation", true)
        val mode = prefs.getString("notification_style", "Sweep")
        val countVisible = prefs.getBoolean("show_counts", true)
        packages.forEachIndexed { i, pkg ->
            val x = left + slot * (i + .5f)
            val y = top + 31f
            val elapsed = now - (started[pkg] ?: -100000L)
            val active = unlocked && enabled && elapsed in 0L..duration()
            val progress = (elapsed.toFloat() / duration()).coerceIn(0f, 1f)
            val testing = unlocked && testStarted > 0 && now - testStarted < duration()
            val count = if (unlocked) maxOf(DotNotificationListener.counts[pkg] ?: 0, if (testing) 1 else 0) else 0
            val pulse = if (active) ((sin(progress * Math.PI * 6) + 1) / 2).toFloat() else 0f
            val indicator = count > 0 || active
            paint.style = Paint.Style.FILL
            if (indicator && prefs.getBoolean("show_dots", true)) {
                paint.color = white
                c.drawCircle(x, top + 5f, 4f + pulse * 2, paint)
            }
            drawIcon(c, pkg, x, y, size.coerceAtMost(slot * .65f), white)
            if (active && mode == "Pulse") {
                paint.color = accent
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f
                c.drawCircle(x, y, size * .55f + progress * 8, paint)
                paint.style = Paint.Style.FILL
            }
            if (active && mode == "Sweep") {
                c.save()
                c.clipRect(x - size, y - size / 2, x + size, y - size / 2 + size * ((progress * 3) % 1))
                drawIcon(c, pkg, x, y, size.coerceAtMost(slot * .65f), accent)
                c.restore()
            }
            if (countVisible) {
                val caption = if (pkg.contains("dialer") || pkg == "com.android.phone") "MISSED" else "UNREAD"
                text(c, if (prefs.getBoolean("app_names", false)) label(pkg).take(9).uppercase(Locale.US) else caption,
                    x, top + 59f, 9f.coerceAtMost(slot / 7f), if (indicator) accent else white)
                val bar = (slot - 12f).coerceAtMost(65f)
                if (indicator && (prefs.getBoolean("count_bar", true) || active && mode == "Bar")) {
                    paint.color = accent
                    val fill = if (active) (progress * 3).coerceAtMost(1f) else 1f
                    c.drawRect(x - bar / 2, top + 63f, x - bar / 2 + bar * fill, top + 75f, paint)
                }
                text(c, if (count > 99) "99+" else count.toString(), x, top + 73f, 10f, white)
            }
        }
    }
}
