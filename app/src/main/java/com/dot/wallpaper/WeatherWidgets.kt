package com.dot.wallpaper

import android.graphics.*
import org.json.JSONObject
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.*

/** Inline sunrise/sunset indicator drawn in dashboard coordinates. */
internal object WeatherWidgets {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dim = Color.rgb(64, 64, 64)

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

    private fun dot(c: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawCircle(x, y, radius, paint)
    }

    /** Inline seven-by-seven condition glyph, with no separate tile background. */
    fun conditionIcon(c: Canvas, details: JSONObject?, code: Int, x: Float, y: Float, color: Int) {
        val now = localNow(details)
        val index = dayIndex(details, now)
        val rise = solarTime(details, "sunrise", index)
        val set = solarTime(details, "sunset", index)
        val night = now != null && rise != null && set != null &&
            (now.toLocalTime() < rise || now.toLocalTime() >= set)
        val rows = when (code) {
            0, 1 -> if (night) listOf("0011000","0110000","1110000","1110000","1111001","0111110","0011100")
                else listOf("1001001","0101010","0011100","1111111","0011100","0101010","1001001")
            2 -> listOf("0010010","0111000","0010100","0011110","0111111","1111111","0111110")
            3 -> listOf("0011100","0111110","1111111","1111111","0111110","0000000","0000000")
            45, 48 -> listOf("0000000","0111110","0000000","1111111","0000000","0111110","0000000")
            51,53,55,56,57,61,63,65,66,67,80,81,82 -> listOf("0011100","0111110","1111111","1111111","0000000","0101010","1010100")
            71,73,75,77,85,86 -> listOf("1001001","0101010","0011100","1111111","0011100","0101010","1001001")
            95,96,99 -> listOf("0011100","0111110","1111111","1111111","0011000","0001100","0010000")
            else -> listOf("0111110","0000010","0000100","0001000","0001000","0000000","0001000")
        }
        rows.forEachIndexed { row, line ->
            line.forEachIndexed { column, bit ->
                if (bit == '1') dot(c, x + 1.5f + column * 3f, y + 1.5f + row * 3f, 1.05f, color)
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
        val now = localNow(details)
        val index = dayIndex(details, now)
        val rise = solarTime(details, "sunrise", index)
        val set = solarTime(details, "sunset", index)
        label(c, "SUNRISE", x, y + 12f, 7f, cyan)
        label(c, "SUNSET", x + w, y + 12f, 7f, cyan, true)
        label(c, rise?.toString()?.take(5) ?: "--:--", x, y + 24f, 11f, white)
        label(c, set?.toString()?.take(5) ?: "--:--", x + w, y + 24f, 11f, white, true)
        val left = x + 4f
        val span = w - 8f
        val horizon = y + 49f
        for (i in 0..28) dot(c, left + i * span / 28f, horizon, .65f, dim)
        if (rise == null || set == null || now == null) return
        val r = minutes(rise)
        val s = minutes(set)
        if (s <= r || s - r >= 1440f) return
        val t = minutes(now.toLocalTime())
        for (i in 0..36) {
            val m = i * 1440f / 36f
            dot(c, left + span * m / 1440f, horizon - elevation(m, r, s) * 15f,
                1.15f, if (m in r..s) white else dim)
        }
        dot(c, left + span * t / 1440f, horizon - elevation(t, r, s) * 15f, 3.8f, red)
    }

}
