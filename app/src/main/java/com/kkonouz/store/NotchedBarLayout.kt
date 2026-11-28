package com.kkonouz.store

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bottom bar background: a full-width navy bar with rounded top corners and a broad, smooth round hump in the
 * middle top edge that holds the search button, which has a royal-blue ring around it.
 *
 * Geometry (dp): the view is 64dp tall and the bar fills all of it. The hump is a circle of radius 27dp centred
 * 8dp BELOW the top edge, so it rises 19dp above it, joined to the flat edge by two long gentle curves. The 34dp
 * button is centred on the same point and the 3dp ring sits just outside it. The hump is drawn above the view's
 * bounds, so every parent must have clipChildren="false". The shape is symmetric, so it needs no special handling
 * for right-to-left layouts. The tab row (a transparent BottomNavigationView) is drawn on top.
 */
class NotchedBarLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.nav_bar)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * d
        color = ContextCompat.getColor(context, R.color.nav_royal)
    }
    private val path = Path()
    private var cx = 0f
    private var ringY = 0f

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        build(w.toFloat(), h.toFloat())
    }

    private fun build(width: Float, height: Float) {
        val corner = 18f * d
        val humpR = 27f * d
        val humpCy = 8f * d               // hump circle centre, below the top edge
        val shoulder = 30f * d            // long smoothing curve on each side of the hump
        val joinDeg = 220.0               // where the smoothing curve meets the circle

        cx = width / 2f
        ringY = humpCy

        val half = sqrt(humpR * humpR - humpCy * humpCy)   // where the circle crosses y = 0
        val jlx = cx + humpR * cos(Math.toRadians(joinDeg)).toFloat()
        val jly = humpCy + humpR * sin(Math.toRadians(joinDeg)).toFloat()

        path.reset()
        path.moveTo(0f, height)
        path.lineTo(0f, corner)
        path.arcTo(RectF(0f, 0f, 2 * corner, 2 * corner), 180f, 90f, false)
        path.lineTo(cx - half - shoulder, 0f)
        path.quadTo(cx - half, 0f, jlx, jly)
        // Over the top of the circle, clockwise from 220 to 320 degrees.
        path.arcTo(RectF(cx - humpR, humpCy - humpR, cx + humpR, humpCy + humpR), joinDeg.toFloat(), 100f, false)
        path.quadTo(cx + half, 0f, cx + half + shoulder, 0f)
        path.lineTo(width - corner, 0f)
        path.arcTo(RectF(width - 2 * corner, 0f, width, 2 * corner), 270f, 90f, false)
        path.lineTo(width, height)
        path.close()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(path, fill)
        // Ring around the 34dp search button, under it: visible from radius 17 to 20dp.
        canvas.drawCircle(cx, ringY, 18.5f * d, ring)
    }
}
