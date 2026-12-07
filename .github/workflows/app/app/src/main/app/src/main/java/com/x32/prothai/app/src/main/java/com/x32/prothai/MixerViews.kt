package com.x32.prothai

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.exp
import kotlin.math.hypot

class FaderMeterView(context: Context) : View(context) {
    var faderValue: Float = 0.75f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    var meterLevel: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    var onFaderChanged: ((Float) -> Unit)? = null

    private val bgPaint = Paint().apply { color = Color.parseColor("#1E1E1E") }
    private val trackPaint = Paint().apply { color = Color.parseColor("#111111") }
    private val meterGreen = Paint().apply { color = Color.parseColor("#00E676") }
    private val meterYellow = Paint().apply { color = Color.parseColor("#FFEA00") }
    private val meterRed = Paint().apply { color = Color.parseColor("#FF1744") }
    private val knobPaint = Paint().apply { color = Color.parseColor("#CFD8DC"); isAntiAlias = true }
    private val linePaint = Paint().apply { color = Color.parseColor("#37474F"); strokeWidth = 2f }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 30f
        val usableH = h - pad * 2

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        val zeroDbY = pad + usableH * 0.25f
        canvas.drawLine(8f, zeroDbY, w - 8f, zeroDbY, linePaint)

        val meterTop = pad + usableH * (1f - meterLevel)
        val mPaint = when {
            meterLevel > 0.85f -> meterRed
            meterLevel > 0.65f -> meterYellow
            else -> meterGreen
        }
        canvas.drawRect(w * 0.65f, meterTop, w * 0.80f, h - pad, mPaint)

        val railX = w * 0.35f
        canvas.drawRect(railX - 5f, pad, railX + 5f, h - pad, trackPaint)

        val knobY = pad + usableH * (1f - faderValue)
        canvas.drawRoundRect(railX - 24f, knobY - 18f, railX + 24f, knobY + 18f, 6f, 6f, knobPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val pad = 30f
            val usableH = height - pad * 2
            faderValue = (1f - ((event.y - pad) / usableH)).coerceIn(0f, 1f)
            onFaderChanged?.invoke(faderValue)
            return true
        }
        return super.onTouchEvent(event)
    }
}

class EqGraphView(context: Context) : View(context) {
    val bandFreq = floatArrayOf(0.2f, 0.4f, 0.6f, 0.8f)
    val bandGain = floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f)
    private var selectedBand = -1
    var onBandChanged: ((Int, Float, Float) -> Unit)? = null

    private val gridPaint = Paint().apply { color = Color.parseColor("#2C2C2C"); strokeWidth = 2f }
    private val curvePaint = Paint().apply {
        color = Color.parseColor("#00B0FF")
        strokeWidth = 5f
        style = Paint.Style.STROKE
        isAntiAlias = true
    }
    private val dotPaint = Paint().apply { color = Color.parseColor("#FF9100"); isAntiAlias = true }
    private val textPaint = Paint().apply { color = Color.WHITE; textSize = 28f; isAntiAlias = true }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(Color.parseColor("#121212"))
        canvas.drawLine(0f, h / 2f, w, h / 2f, gridPaint)

        val path = Path()
        for (s in 0..80) {
            val nx = s / 80f
            var totalGainOffset = 0f
            for (b in 0..3) {
                val dx = (nx - bandFreq[b]) * 6f
                totalGainOffset += (bandGain[b] - 0.5f) * exp(-dx * dx)
            }
            val px = nx * w
            val py = (h / 2f) - (totalGainOffset * h * 0.8f)
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, curvePaint)

        for (b in 0..3) {
            val cx = bandFreq[b] * w
            val cy = h * (1f - bandGain[b])
            canvas.drawCircle(cx, cy, 22f, dotPaint)
            canvas.drawText("${b + 1}", cx - 8f, cy + 10f, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                selectedBand = -1
                var minDist = 70f
                for (b in 0..3) {
                    val dist = hypot(event.x - bandFreq[b] * w, event.y - h * (1f - bandGain[b]))
                    if (dist < minDist) {
                        minDist = dist
                        selectedBand = b
                    }
                }
                return selectedBand != -1
            }
            MotionEvent.ACTION_MOVE -> {
                if (selectedBand != -1) {
                    bandFreq[selectedBand] = (event.x / w).coerceIn(0.02f, 0.98f)
                    bandGain[selectedBand] = (1f - event.y / h).coerceIn(0.05f, 0.95f)
                    invalidate()
                    onBandChanged?.invoke(selectedBand, bandFreq[selectedBand], bandGain[selectedBand])
                    return true
                }
            }
            MotionEvent.ACTION_UP -> selectedBand = -1
        }
        return super.onTouchEvent(event)
    }
}
