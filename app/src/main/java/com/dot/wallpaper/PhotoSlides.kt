package com.dot.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import org.json.JSONArray

/** Photos stay in private app storage; only explicitly selected images are copied. */
internal object PhotoSlides {
    private val executor = Executors.newSingleThreadExecutor()
    private val cache = LruCache<String, Bitmap>(5)
    private val loading = mutableSetOf<String>()

    fun names(prefs: SharedPreferences): List<String> = try {
        val array = JSONArray(prefs.getString("photo_files", "[]"))
        (0 until array.length()).map { array.getString(it) }.filter {
            it.matches(Regex("[a-f0-9-]+[.]jpg"))
        }.take(20)
    } catch (_: Exception) { emptyList() }

    private fun folder(context: Context) = File(context.filesDir, "slides").apply { mkdirs() }

    fun importPhotos(context: Context, uris: List<Uri>, done: (List<String>) -> Unit) {
        val app = context.applicationContext
        executor.execute {
            val result = uris.take(20).mapNotNull { uri ->
                try {
                    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
                        val source = ImageDecoder.createSource(app.contentResolver, uri)
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val scale = (1024f / maxOf(info.size.width, info.size.height)).coerceAtMost(1f)
                        decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1))
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } else {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
                        app.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                        } ?: return@mapNotNull null
                    }
                    val name = UUID.randomUUID().toString() + ".jpg"
                    val file = File(folder(app), name)
                    val saved = try { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) } } finally { bitmap.recycle() }
                    if (saved) name else { file.delete(); null }
                } catch (_: Exception) { null }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(result) }
        }
    }

    fun remove(context: Context, names: List<String>) {
        val app = context.applicationContext
        executor.execute { names.forEach { name ->
            cache.remove(name)
            File(folder(app), name).delete()
        } }
    }

    fun bitmap(context: Context, name: String): Bitmap? {
        cache.get(name)?.let { return it }
        synchronized(loading) { if (!loading.add(name)) return null }
        val app = context.applicationContext
        executor.execute {
            try {
                BitmapFactory.decodeFile(File(folder(app), name).absolutePath)?.let { cache.put(name, it) }
            } finally { synchronized(loading) { loading.remove(name) } }
        }
        return null
    }

    fun draw(context: Context, prefs: SharedPreferences, c: Canvas, accent: Int,
             railOnRight: Boolean, railLeft: Float, railRight: Float, bottom: Float) {
        if (!prefs.getBoolean("photo_enabled", false)) return
        val photos = names(prefs)
        val requestedWidth = prefs.getInt("photo_width", 128).coerceIn(48, 320).toFloat()
        val requestedHeight = prefs.getInt("photo_height", 128).coerceIn(48, 350).toFloat()
        val automatic = prefs.getBoolean("photo_auto_side", true)
        val width: Float
        val height: Float
        val x: Float
        val y: Float
        if (automatic) {
            val left = if (railOnRight) 20f else maxOf(20f, railRight + 12f)
            val right = if (railOnRight) minOf(400f, railLeft - 12f) else 400f
            val available = right - left
            val lowerEdge = bottom.coerceAtMost(880f)
            if (available < 24f || lowerEdge < 64f) return
            val scale = minOf(1f, available / requestedWidth, (lowerEdge - 42f) / requestedHeight)
            width = requestedWidth * scale
            height = requestedHeight * scale
            x = if (railOnRight) left else right - width
            y = prefs.getInt("photo_y", 585).toFloat().coerceIn(42f, lowerEdge - height)
        } else {
            width = requestedWidth
            height = requestedHeight
            x = prefs.getInt("photo_x", 272).toFloat().coerceIn(0f, 420f - width)
            y = prefs.getInt("photo_y", 585).toFloat().coerceIn(0f, 900f - height)
        }
        val rect = RectF(x, y, x + width, y + height)
        val radius = prefs.getInt("photo_radius", 12).coerceIn(0, 40).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.save()
        c.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
        paint.color = Color.rgb(22, 22, 22)
        c.drawRect(rect, paint)
        if (photos.isNotEmpty()) {
            val interval = prefs.getInt("photo_interval", 10).coerceIn(3, 120) * 1000L
            val index = ((SystemClock.elapsedRealtime() / interval) % photos.size).toInt()
            val bitmap = bitmap(context, photos[index])
            if (photos.size > 1) bitmap(context, photos[(index + 1) % photos.size])
            if (bitmap != null) {
                val fit = prefs.getString("photo_fit", "Crop") == "Fit"
                val scale = if (fit) minOf(width / bitmap.width, height / bitmap.height)
                    else maxOf(width / bitmap.width, height / bitmap.height)
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                if (prefs.getBoolean("photo_grayscale", false)) {
                    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                }
                c.drawBitmap(bitmap, null, RectF(rect.centerX() - w / 2, rect.centerY() - h / 2,
                    rect.centerX() + w / 2, rect.centerY() + h / 2), paint)
                paint.colorFilter = null
            }
        } else {
            paint.color = accent
            paint.textSize = 10f
            paint.typeface = Typeface.MONOSPACE
            paint.textAlign = Paint.Align.CENTER
            c.drawText("ADD PHOTOS", rect.centerX(), rect.centerY(), paint)
        }
        c.restore()
        if (prefs.getBoolean("photo_border", true)) {
            paint.color = accent
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            c.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
