package com.dot.wallpaper

import android.graphics.*
import org.json.JSONObject
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.*

/** Small weather tiles drawn in the same 420 x 900 space as the dashboard. */
internal object WeatherWidgets {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panel = Color.rgb(19, 19, 19)
    private val dim = Color.rgb(64, 64, 64)
    private val edge = Color.rgb(48, 48, 48)

    private fun label(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, right: Boolean = false) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = size
        paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        if (DotMatrixFont.supports(value)) {
            DotMatrixFont.draw(c, paint, value, if (right) x - DotMatrixFont.width(value, size) else x, y, size)
        } else c.drawText(value, x, y, paint)
    }

    private fun centered(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) =
        label(c, value, x - DotMatrixFont.width(value, size) / 2f, y, size, color)

    private fun tile(c: Canvas, x: Float, y: Float, w: Float, h: Float, radius: Float) {
        paint.style = Paint.Style.FILL
        paint.color = panel
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .7f
        paint.color = edge
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }

    private fun dot(c: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawCircle(x, y, radius, paint)
    }

    private fun glyph(c: Canvas, rows: List<String>, cx: Float, cy: Float, step: Float, color: Int) {
        rows.forEachIndexed { row, line ->
            line.forEachIndexed { col, bit ->
                if (bit == '1') dot(c, cx + (col - (line.length - 1) / 2f) * step,
                    cy + (row - (rows.size - 1) / 2f) * step, step * .36f, color)
            }
        }
    }

    private fun localNow(details: JSONObject?): ZonedDateTime? = try {
        ZonedDateTime.now(ZoneId.of(details?.optString("timezone", "") ?: ""))
    } catch (_: Exception) { null }

    private fun dayIndex(details: JSONObject?, now: ZonedDateTime?): Int {
        val dates = details?.optJSONObject("daily")?.optJSONArray("time") ?: return -1
        if (now == null) return -1
        return (0 until dates.length()).firstOrNull { dates.optString(it) == now.toLocalDate().toString() } ?: -1
    }

    private fun solarTime(details: JSONObject?, key: String, index: Int): LocalTime? = try {
        if (index < 0) null else LocalTime.parse(details?.optJSONObject("daily")?.optJSONArray(key)?.optString(index)?.substringAfter("T") ?: "")
    } catch (_: Exception) { null }

    private fun minutes(time: LocalTime) = time.toSecondOfDay() / 60f

    // Schematic daylight curve: the horizon crossings are actual sunrise/sunset,
    // not a claim of measured solar elevation.
    private fun elevation(t: Float, rise: Float, set: Float): Float {
        if (t in rise..set) return sin(PI * (t - rise) / (set - rise)).toFloat()
        val night = 1440f - (set - rise)
        val elapsed = if (t >= set) t - set else t + 1440f - set
        return -sin(PI * elapsed / night).toFloat()
    }

    fun solar(c: Canvas, details: JSONObject?, x: Float, y: Float, w: Float, white: Int, cyan: Int, red: Int) {
        tile(c, x, y, w, 72f, 20f)
        val now = localNow(details)
        val index = dayIndex(details, now)
        val rise = solarTime(details, "sunrise", index)
        val set = solarTime(details, "sunset", index)
        label(c, "RISE", x + 12f, y + 12f, 7f, cyan)
        label(c, "SET", x + w - 12f, y + 12f, 7f, cyan, true)
        label(c, rise?.toString()?.take(5) ?: "--:--", x + 12f, y + 24f, 11f, white)
        label(c, set?.toString()?.take(5) ?: "--:--", x + w - 12f, y + 24f, 11f, white, true)
        val left = x + 12f
        val span = w - 24f
        val horizon = y + 49f
        for (i in 0..36) dot(c, left + i * span / 36f, horizon, .65f, dim)
        if (rise == null || set == null || now == null) return
        val r = minutes(rise)
        val s = minutes(set)
        if (s <= r || s - r >= 1440f) return
        val t = minutes(now.toLocalTime())
        for (i in 0..48) {
            val m = i * 1440f / 48f
            dot(c, left + span * m / 1440f, horizon - elevation(m, r, s) * 15f,
                1.15f, if (m in r..s) white else dim)
        }
        dot(c, left + span * t / 1440f, horizon - elevation(t, r, s) * 15f, 3.8f, red)
    }

    fun indicators(c: Canvas, details: JSONObject?, x: Float, y: Float, w: Float, white: Int, cyan: Int, red: Int) {
        val current = details?.optJSONObject("current")
        val now = localNow(details)
        val index = dayIndex(details, now)
        fun number(key: String) = current?.optDouble(key, Double.NaN) ?: Double.NaN
        fun fmt(v: Double, suffix: String = "") = if (v.isFinite()) String.format(Locale.US, "%.0f%s", v, suffix) else "--"
        val gap = 5f
        val cell = (w - 2 * gap) / 3f
        val h = 53f
        fun start(i: Int) = x + i * (cell + gap)
        fun center(i: Int) = start(i) + cell / 2f
        for (i in 0..2) tile(c, start(i), y, cell, h, cell / 2f)
        tile(c, x, y + h + gap, cell, h, cell / 2f)
        tile(c, start(1), y + h + gap, cell * 2 + gap, h, 22f)
        val direction = number("wind_direction_10m")
        if (direction.isFinite()) {
            c.save()
            c.rotate(direction.toFloat(), center(0), y + 18f)
            glyph(c, listOf("00100","01110","10101","00100","00100"), center(0), y + 18f, 3.5f, white)
            c.restore()
        } else centered(c, "--", center(0), y + 22f, 12f, white)
        centered(c, "WIND FROM", center(0), y + 35f, 6f, cyan)
        centered(c, fmt(number("wind_speed_10m"), "KM/H"), center(0), y + 46f, 7f, white)
        centered(c, fmt(number("temperature_2m"), "°"), center(1), y + 29f, 20f, white)
        centered(c, "TEMP", center(1), y + 43f, 7f, cyan)
        glyph(c, listOf("0011100","0111110","1111111","1111111","0000000","0101010","1010100"),
            center(2), y + 19f, 2.7f, white)
        val rain = if (index >= 0) details?.optJSONObject("daily")?.optJSONArray("precipitation_probability_max")?.optDouble(index, Double.NaN) ?: Double.NaN else Double.NaN
        centered(c, fmt(rain, "%"), center(2), y + 38f, 12f, white)
        centered(c, "RAIN MAX", center(2), y + 47f, 6f, cyan)
        val rise = solarTime(details, "sunrise", index)
        val set = solarTime(details, "sunset", index)
        val daylight = if (now != null && rise != null && set != null) now.toLocalTime() >= rise && now.toLocalTime() < set
            else if (current?.has("is_day") == true) current.optInt("is_day") == 1 else null
        val cy = y + h + gap
        if (daylight == true) glyph(c, listOf("1001001","0101010","0011100","1111111","0011100","0101010","1001001"), center(0), cy + 21f, 3f, white)
        else if (daylight == false) glyph(c, listOf("0011000","0110000","1110001","1110010","1111000","0111110","0011100"), center(0), cy + 21f, 3f, white)
        else centered(c, "--", center(0), cy + 25f, 12f, white)
        centered(c, if (daylight == true) "DAY" else if (daylight == false) "NIGHT" else "DAY/NIGHT", center(0), cy + 44f, 8f, cyan)
        val aqi = details?.optDouble("us_aqi", Double.NaN) ?: Double.NaN
        val category = when {
            !aqi.isFinite() -> "NO DATA"
            aqi <= 50 -> "GOOD"
            aqi <= 100 -> "MODERATE"
            aqi <= 150 -> "SENSITIVE"
            aqi <= 200 -> "UNHEALTHY"
            aqi <= 300 -> "VERY POOR"
            else -> "HAZARDOUS"
        }
        val aqX = start(1) + 12f
        for (i in 0 until 25) dot(c, aqX + i % 5 * 3f, cy + 19f + i / 5 * 3f,
            1f, if (aqi.isFinite() && i < (aqi / 500f * 25f).coerceIn(1.0, 25.0)) cyan else dim)
        label(c, "US AQI " + fmt(aqi), start(1) + 31f, cy + 20f, 9f, white)
        label(c, category, start(1) + 31f, cy + 34f, 7f, if (aqi > 100) red else cyan)
        label(c, "CAMS", start(1) + 31f, cy + 44f, 6f, cyan)
    }
}
