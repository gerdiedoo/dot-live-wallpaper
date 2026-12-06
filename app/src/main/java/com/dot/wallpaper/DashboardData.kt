package com.dot.wallpaper

import android.content.*
import android.hardware.*
import android.os.*
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class DashboardData(private val context: Context): SensorEventListener {
    companion object {
        private var instance: DashboardData? = null

        fun shared(context: Context): DashboardData =
            instance ?: DashboardData(context.applicationContext).also { instance = it }
    }

    private var consumers = 0

    // Both the wallpaper and the editor use one sensor listener and weather cache.
    fun acquire() {
        consumers++
        startSteps()
    }

    fun release() {
        consumers = (consumers - 1).coerceAtLeast(0)
        if (consumers == 0) close()
    }

    fun cachedSteps(): Long? = steps()

    private val prefs = context.getSharedPreferences("dot", 0)
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private var listening = false
    private var lastAttempt = 0L
    @Volatile private var busy = false
    private fun day() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    fun startSteps() {
        if (!listening && sensor!=null) try {
            listening = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }  catch (_: SecurityException) {
        }
    }
    fun close() {
        sm.unregisterListener(this)
        listening = false
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    }
    override fun onSensorChanged(event: SensorEvent) {
        val raw = event.values[0].toLong()
        val old = prefs.getLong("step_raw", -1)
        val same = prefs.getString("step_day","")==day()
        val count = if (same) prefs.getLong("step_count", 0)+(if (old>=0 && raw>=old) raw-old else 0) else 0
        prefs.edit().putLong("step_raw", raw).putLong("step_count", count).putString("step_day", day()).apply()
    }
    fun steps(): Long? = if (sensor==null || !listening) null else if (prefs.getString("step_day","")==day()) prefs.getLong("step_count", 0) else 0
    fun weather(): String = if (prefs.getString("weather_city","")==prefs.getString("city","") && System.currentTimeMillis()-prefs.getLong("weather_time", 0)<10800000) prefs.getString("weather_temp","--") ?:"--" else"--"
    fun sunset(): String = if (weather()=="--")"--" else prefs.getString("weather_sunset","--") ?:"--"
    fun weatherDetails(): JSONObject? {
        if (weather() == "--" || !prefs.contains("weather_details")) return null
        return try { JSONObject(prefs.getString("weather_details", "{}") ?: "{}") } catch (_: Exception) { null }
    }

    fun refresh() {
        val city = prefs.getString("city","")?.trim().orEmpty()
        if (city.isEmpty() || busy) return
        val now = System.currentTimeMillis()
        if (now-lastAttempt<60000 || (prefs.getString("weather_city","")==city && now-prefs.getLong("weather_time", 0)<1800000 && prefs.getInt("weather_schema", 0) == 2)) return
        lastAttempt = now
        busy = true
        Thread {
            try {
                fun get(url: String): JSONObject {
                    val c = URL(url).openConnection()
                    c.connectTimeout = 10000
                    c.readTimeout = 10000
                    return c.getInputStream().bufferedReader().use {
                        JSONObject(it.readText())
                    }
                }
                val q = java.net.URLEncoder.encode(city,"UTF-8")
                val place = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=en").getJSONArray("results").getJSONObject(0)
                val lat = place.getDouble("latitude")
                val lon = place.getDouble("longitude")
                val data = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,cloud_cover,surface_pressure,wind_speed_10m,wind_direction_10m,is_day&daily=temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max,sunrise,sunset&timezone=auto&forecast_days=3")
                val current = data.getJSONObject("current")
                val daily = data.getJSONObject("daily")
                val temp = current.getDouble("temperature_2m")
                val sunset = daily.getJSONArray("sunset").getString(0).substringAfter("T")
                val details = JSONObject().put("place", place.optString("name", city))
                    .put("current", current).put("daily", daily)
                    .put("timezone", data.optString("timezone", "UTC"))
                // An independent service: failure must not suppress the weather forecast.
                try {
                    val aq = get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi")
                        .optJSONObject("current")?.optDouble("us_aqi", Double.NaN) ?: Double.NaN
                    if (aq.isFinite()) details.put("us_aqi", aq)
                } catch (_: Exception) {}
                if (prefs.getString("city", "")?.trim() == city) {
                    prefs.edit().putString("weather_city", city)
                        .putString("weather_temp", String.format(Locale.US,"%.0f°C", temp))
                        .putString("weather_sunset", sunset)
                        .putString("weather_details", details.toString())
                        .putInt("weather_schema", 2)
                        .putLong("weather_time", System.currentTimeMillis()).apply()
                }
            }  catch (_: Exception) {
            }  finally {
                busy = false
            }
        }.start()
    }
}
