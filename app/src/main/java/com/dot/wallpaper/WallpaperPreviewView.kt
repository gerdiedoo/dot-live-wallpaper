package com.dot.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** A live, non-interactive preview of the actual wallpaper renderer. */
class WallpaperPreviewView(context: Context, private val lockScreen: Boolean = false) : View(context) {
    private val prefs = ScreenProfile.preferences(context, lockScreen)
    private val data = DashboardData.shared(context)
    private val renderer = DotRenderer(context, data, preview = true, lockScreen = lockScreen)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG)
    private var acquired = false

    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prefs.registerOnSharedPreferenceChangeListener(changes)
        updateSubscription()
    }

    override fun onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        if (acquired) {
            acquired = false
            data.release()
        }
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateSubscription()
        if (visibility == VISIBLE) invalidate()
    }

    private fun updateSubscription() {
        val active = isAttachedToWindow && windowVisibility == VISIBLE
        if (active == acquired) return
        acquired = active
        if (active) {
            data.acquire()
            data.refresh()
        } else data.release()
    }

    fun replayInitialization() {
        renderer.replayInitialization()
        invalidate()
    }

    fun testNotification() {
        renderer.testNotification()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!acquired || width <= 0 || height <= 0) return
        // Use the actual display proportions rather than stretching the preview.
        val metrics = resources.displayMetrics
        val ratio = metrics.widthPixels.toFloat() / metrics.heightPixels.coerceAtLeast(1)
        val inset = 4f * metrics.density
        val availableWidth = (width - 2 * inset).coerceAtLeast(1f)
        val availableHeight = (height - 2 * inset).coerceAtLeast(1f)
        val previewWidth = minOf(availableWidth, availableHeight * ratio)
        val previewHeight = previewWidth / ratio
        val left = (width - previewWidth) / 2f
        val top = (height - previewHeight) / 2f
        val bounds = RectF(left, top, left + previewWidth, top + previewHeight)
        canvas.drawColor(Color.rgb(17, 17, 17))
        canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(left, top)
        try {
            renderer.update(true)
            renderer.draw(canvas, previewWidth, previewHeight, !lockScreen)
        } finally {
            canvas.restore()
        }
        frame.color = Color.rgb(70, 70, 70)
        frame.style = Paint.Style.STROKE
        frame.strokeWidth = metrics.density
        canvas.drawRoundRect(bounds, 5f, 5f, frame)
        if (renderer.animating()) postInvalidateOnAnimation()
        else postInvalidateDelayed(renderer.idleFrameDelay())
    }
}
