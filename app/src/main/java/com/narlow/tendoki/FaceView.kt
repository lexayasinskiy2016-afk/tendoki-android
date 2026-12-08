package com.narlow.tendoki

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/** Лицо TENDOKI: рисуется на экране 128×64 «пикселей», как на настоящем OLED. */
class FaceView(context: Context) : View(context) {

    enum class Mood { IDLE, LISTEN, THINK, TALK, DANCE, HUH, HAPPY }

    var mood: Mood = Mood.IDLE
        set(value) {
            field = value
            moodStart = SystemClock.uptimeMillis()
        }

    private var moodStart = SystemClock.uptimeMillis()
    private var look = 0
    private var lookAt = 0L
    private var blinkAt = 1500L
    private var blinking = false

    private val cyan = Color.rgb(90, 220, 255)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cyan; style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cyan; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cyan; isFakeBoldText = true }

    private val lx = 40f
    private val rx = 88f
    private val ey = 28f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w / 2)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        val s = width / 128f
        canvas.save()
        canvas.scale(s, s)
        val now = SystemClock.uptimeMillis()
        val t = now - moodStart
        when (mood) {
            Mood.IDLE -> idle(canvas, t, now)
            Mood.LISTEN -> listen(canvas, t)
            Mood.THINK -> think(canvas, t)
            Mood.TALK -> talk(canvas, t)
            Mood.DANCE -> dance(canvas, t)
            Mood.HUH -> huh(canvas, t)
            Mood.HAPPY -> happy(canvas)
        }
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun rr(c: Canvas, cx: Float, cy: Float, w: Float, h: Float, r: Float) {
        c.drawRoundRect(RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), r, r, fill)
    }

    private fun arc(c: Canvas, cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float, w: Float) {
        stroke.strokeWidth = w
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), startDeg, sweepDeg, false, stroke)
    }

    private fun idle(c: Canvas, t: Long, now: Long) {
        if (t > blinkAt) {
            blinking = true
            if (t > blinkAt + 140) {
                blinking = false
                blinkAt = t + 1800 + (Math.random() * 2500).toLong()
            }
        }
        if (now > lookAt) {
            look = listOf(0, 0, -1, 1).random()
            lookAt = now + 1300 + (Math.random() * 1500).toLong()
        }
        val h = if (blinking) 4f else 26f
        val r = if (blinking) 2f else 8f
        rr(c, lx + look * 12, ey, 22f, h, r)
        rr(c, rx + look * 12, ey, 22f, h, r)
    }

    private fun listen(c: Canvas, t: Long) {
        rr(c, lx, ey, 20f, 26f, 8f)
        rr(c, rx, ey, 20f, 26f, 8f)
        val k = ((t / 250) % 3).toInt()
        for (i in 0..k) {
            val r = 6f + i * 6
            arc(c, 18f, ey, r, 126f, 108f, 2f)
            arc(c, 110f, ey, r, -54f, 108f, 2f)
        }
    }

    private fun think(c: Canvas, t: Long) {
        rr(c, lx + 6, ey - 4, 18f, 24f, 8f)
        rr(c, rx + 6, ey - 4, 18f, 10f, 4f)
        val n = ((t / 300) % 4).toInt()
        for (i in 0 until n) c.drawCircle(102f + i * 8, 54f - i * 2, 2f, fill)
    }

    private fun talk(c: Canvas, t: Long) {
        rr(c, lx, ey - 2, 22f, 24f, 8f)
        rr(c, rx, ey - 2, 22f, 24f, 8f)
        val h = 2f + abs(sin(t / 90.0)).toFloat() * 4f
        c.drawOval(RectF(55f, 52f - h, 73f, 52f + h), fill)
    }

    private fun dance(c: Canvas, t: Long) {
        val ph = t / 220.0
        val dx = (sin(ph) * 10).toFloat()
        val dy = (-abs(sin(ph)) * 5).toFloat()
        c.save()
        c.translate(dx, dy)
        c.rotate((sin(ph) * 7).toFloat(), 64f, 32f)
        arc(c, lx, ey + 6, 12f, 197f, 146f, 4f)
        arc(c, rx, ey + 6, 12f, 197f, 146f, 4f)
        c.drawArc(RectF(55f, 35f, 73f, 53f), 0f, 180f, true, fill)
        c.restore()
        text.textSize = 14f
        val k = (t / 20) % 64
        c.drawText("♪", 4f, 60f - k, text)
        c.drawText("♫", 112f, 60f - ((k + 32) % 64), text)
    }

    private fun huh(c: Canvas, t: Long) {
        c.save()
        c.rotate(7f, 64f, 32f)
        rr(c, lx, ey + 2, 22f, 26f, 8f)
        rr(c, rx, ey + 4, 14f, 16f, 5f)
        c.restore()
        text.textSize = 20f
        c.drawText("?", 106f, 22f + (sin(t / 160.0) * 2).toFloat(), text)
        stroke.strokeWidth = 2f
        c.drawLine(54f, 54f, 60f, 51f, stroke)
        c.drawLine(60f, 51f, 66f, 55f, stroke)
        c.drawLine(66f, 55f, 74f, 52f, stroke)
    }

    private fun happy(c: Canvas) {
        arc(c, lx, ey + 6, 12f, 197f, 146f, 5f)
        arc(c, rx, ey + 6, 12f, 197f, 146f, 5f)
        arc(c, 64f, 33f, 9f, 17f, 146f, 3f)
    }

}
