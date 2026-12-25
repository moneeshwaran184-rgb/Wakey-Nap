package com.wakestop.ui

import android.graphics.*
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

class RangeOverlay(private val destination: Boolean) : Overlay() {
    var center = GeoPoint(0.0, 0.0)
    var meters = 0f
    private val point = Point()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradient = LinearGradient(0f, 0f, 1f, 0f, 0x53E66BA1, 0x33970747, Shader.TileMode.CLAMP)
    private val matrix = Matrix()
    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow || meters <= 0) return
        val projection = map.projection
        projection.toPixels(center, point)
        val radius = projection.metersToPixels(meters, center.latitude, map.zoomLevelDouble)
        val x = point.x.toFloat()
        val y = point.y.toFloat()
        paint.style = Paint.Style.FILL
        paint.color = 0x24B32262
        if (destination) {
            matrix.setScale(radius * 2, 1f)
            matrix.postTranslate(x-radius, 0f)
            gradient.setLocalMatrix(matrix)
            paint.color = Color.WHITE
            paint.shader = gradient
        }
        canvas.drawCircle(x,y,radius,paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = map.resources.displayMetrics.density * (if (destination) 2f else 1f)
        paint.color = if (destination) 0xFF970747.toInt() else 0xAA770438.toInt()
        canvas.drawCircle(x,y,radius,paint)
    }
}
