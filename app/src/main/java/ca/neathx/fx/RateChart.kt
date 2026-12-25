package ca.neathx.fx

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** The last 30 days as a line. Drag along it to read any day's rate. */
class RateChart @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    /** Called with the day under the finger, or null when it lifts. */
    var onScrub: (Fx.Day?) -> Unit = {}

    private var days: List<Fx.Day> = emptyList()
    private var picked = -1
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val guide = Paint().apply { strokeWidth = d }
    private val path = Path()

    fun show(days: List<Fx.Day>, skin: Skin) {
        this.days = days
        picked = -1
        line.color = skin.accent
        dot.color = skin.accent
        guide.color = Skin.mix(skin.bg, skin.dim, .5f)
        invalidate()
    }

    private fun x(i: Int): Float {
        val pad = 5 * d
        val first = days.first().date.toEpochDay()
        val span = maxOf(1L, days.last().date.toEpochDay() - first)
        return pad + (width - 2 * pad) * (days[i].date.toEpochDay() - first) / span
    }

    private fun y(i: Int): Float {
        val pad = 6 * d
        val lo = days.minOf { it.rate }
        val hi = days.maxOf { it.rate }
        if (hi == lo) return height / 2f
        return (pad + (height - 2 * pad) * (hi - days[i].rate) / (hi - lo)).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        if (days.size < 2) return
        path.rewind()
        for (i in days.indices) if (i == 0) path.moveTo(x(0), y(0)) else path.lineTo(x(i), y(i))
        val i = if (picked in days.indices) picked else days.lastIndex
        if (picked >= 0) canvas.drawLine(x(i), 0f, x(i), height.toFloat(), guide)
        canvas.drawPath(path, line)
        canvas.drawCircle(x(i), y(i), 4 * d, dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (days.size < 2) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent.requestDisallowInterceptTouchEvent(true)
                val i = days.indices.minByOrNull { kotlin.math.abs(x(it) - e.x) } ?: return false
                if (i != picked) {
                    picked = i
                    onScrub(days[i])
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                picked = -1
                onScrub(null)
                invalidate()
            }
        }
        return true
    }
}
