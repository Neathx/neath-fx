package ca.neathx.fx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Every currency gets its own banknote: an ink colour, the denominations people
 * actually carry, and an engraved line pattern generated from its code.
 */
object Notes {
    private val GREEN = hex("#2F7350")
    private val BLUE = hex("#2B559C")
    private val RED = hex("#B3262E")
    private val PURPLE = hex("#6B3FA0")
    private val BROWN = hex("#80552F")
    private val ORANGE = hex("#B8621B")
    private val TEAL = hex("#12727A")
    private val PINK = hex("#A83370")
    private val GOLD = hex("#8F7016")
    private val SLATE = hex("#566274")
    private val INKS = listOf(PURPLE, TEAL, RED, BLUE, ORANGE, GREEN, PINK, BROWN, GOLD)

    private fun hex(s: String) = Color.parseColor(s)

    private val HOME_INK = mapOf(
        "THB" to PURPLE, "CAD" to RED, "USD" to GREEN, "EUR" to ORANGE, "JPY" to BLUE, "GBP" to TEAL,
        "AUD" to GOLD, "NZD" to PINK, "KRW" to GREEN, "CNY" to RED, "HKD" to GOLD, "TWD" to BLUE,
        "SGD" to PURPLE, "MYR" to TEAL, "IDR" to PINK, "VND" to TEAL, "PHP" to ORANGE, "KHR" to RED,
        "LAK" to GREEN, "INR" to ORANGE, "CHF" to RED, "MXN" to PINK,
    )

    fun ink(code: String): Int = HOME_INK[code] ?: INKS[(hash(code) % INKS.size).toInt()]

    /** Inks for a pair, making sure the two notes never look the same. */
    fun inks(from: String, to: String): Pair<Int, Int> {
        val a = ink(from)
        val b = ink(to)
        return if (a != b) a to b else a to INKS[(INKS.indexOf(b) + 1) % INKS.size]
    }

    class Denomination(val value: Double, val ink: Int)

    private fun set(vararg d: Pair<Int, Int>) = d.map { Denomination(it.first.toDouble(), it.second) }

    // Up to five per currency. Colours follow the real notes where given.
    private val DENOMINATIONS = mapOf(
        "THB" to set(20 to GREEN, 50 to BLUE, 100 to RED, 500 to PURPLE, 1000 to BROWN),
        "CAD" to set(5 to BLUE, 10 to PURPLE, 20 to GREEN, 50 to RED, 100 to BROWN),
        "EUR" to set(5 to SLATE, 10 to RED, 20 to BLUE, 50 to ORANGE, 100 to GREEN),
        "GBP" to set(5 to TEAL, 10 to ORANGE, 20 to PURPLE, 50 to RED),
        "AUD" to set(5 to PINK, 10 to BLUE, 20 to RED, 50 to GOLD, 100 to GREEN),
        "JPY" to set(100 to SLATE, 500 to GOLD, 1000 to BLUE, 5000 to PURPLE, 10000 to BROWN),
        "USD" to set(1 to GREEN, 5 to GREEN, 20 to GREEN, 50 to GREEN, 100 to GREEN),
    )
    private val DENOMINATION_VALUES = mapOf(
        "KRW" to listOf(1000, 5000, 10000, 50000),
        "VND" to listOf(20000, 50000, 100000, 200000, 500000),
        "IDR" to listOf(5000, 10000, 20000, 50000, 100000),
        "CNY" to listOf(5, 10, 20, 50, 100),
        "HKD" to listOf(20, 50, 100, 500, 1000),
        "SGD" to listOf(2, 5, 10, 50, 100),
        "MYR" to listOf(5, 10, 20, 50, 100),
        "PHP" to listOf(50, 100, 200, 500, 1000),
        "TWD" to listOf(100, 500, 1000),
        "INR" to listOf(20, 50, 100, 200, 500),
        "CHF" to listOf(10, 20, 50, 100, 200),
        "NZD" to listOf(5, 10, 20, 50, 100),
        "MXN" to listOf(20, 50, 100, 200, 500),
    )

    /** Notes to tap on the widget. Unlisted currencies get round amounts worth about $1 to $60. */
    fun denominations(s: Fx.State): List<Denomination> {
        DENOMINATIONS[s.from]?.let { return it }
        val base = ink(s.from)
        DENOMINATION_VALUES[s.from]?.let { values -> return values.map { Denomination(it.toDouble(), base) } }
        val perUsd = s.rates[s.from] ?: 1.0
        val scale = 10.0.pow(max(0.0, floor(log10(12.0 * perUsd))))
        return listOf(1.0, 2.0, 5.0, 10.0, 50.0).map { Denomination(it * scale, base) }
    }

    /** The amount shown before you've entered anything: a note worth roughly dinner. */
    fun defaultAmount(s: Fx.State): Double {
        val d = denominations(s)
        val perUsd = s.rates[s.from] ?: return d.last().value
        return (d.lastOrNull { it.value / perUsd <= 35 } ?: d.first()).value
    }

    // ---- Engraving ----

    private fun hash(code: String): Long {
        var x = 2166136261L
        for (ch in code) x = ((x xor ch.code.toLong()) * 16777619L) and 0xffffffffL
        x = x xor (x shr 15)
        x = (x * 0x2c1b3c6dL) and 0xffffffffL
        return x xor (x shr 12)
    }

    /**
     * Draws the security-print pattern for [code]: two rosettes and a woven band,
     * the way real notes are engraved. The same code always gives the same pattern.
     */
    fun engrave(canvas: Canvas, code: String, w: Float, h: Float, color: Int, stroke: Float) {
        val s = hash(code)
        val petals = 5 + (s % 7).toInt()
        val depth = .17f + ((s shr 8) % 12) / 50f
        val innerPetals = 4 + ((s shr 4) % 6).toInt()
        val waves = 1.4f + ((s shr 12) % 8) / 4f
        val weave = waves * 2 + ((s shr 16) % 3) / 2f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            this.color = color
            alpha = 92
        }
        val path = Path()

        fun rosette(cx: Float, cy: Float, r: Float, amp: Float, n: Int, count: Int, turn: Double) {
            for (j in 0 until count) {
                val phase = 2 * PI * j / count + turn
                path.rewind()
                for (i in 0..STEPS) {
                    val t = 2 * PI * i / STEPS
                    val rr = r + amp * sin(n * t + phase)
                    val x = cx + (rr * cos(t)).toFloat()
                    val y = cy + (rr * sin(t)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        val cx = w - h * .78f
        val cy = h * .5f
        val r = h * .56f
        rosette(cx, cy, r, r * depth, petals, 14, 0.0)
        rosette(cx, cy, r * .42f, r * .42f * (depth + .25f), innerPetals, 10, .4)

        for (j in 0 until 16) {
            val phase = j / 16.0 * PI
            path.rewind()
            for (i in 0..STEPS) {
                val x = i / STEPS.toDouble()
                val y = h * .5 + h * .36 * sin(2 * PI * waves * x + phase) * cos(PI * weave * x * .5 + phase * 2)
                if (i == 0) path.moveTo(0f, y.toFloat()) else path.lineTo((x * w).toFloat(), y.toFloat())
            }
            canvas.drawPath(path, paint)
        }
    }

    private const val STEPS = 240

    /** White-line engraving on transparent, ready to be tinted. */
    fun engraving(code: String, w: Int, h: Int, stroke: Float): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            engrave(Canvas(it), code, w.toFloat(), h.toFloat(), Color.WHITE, stroke)
        }
}
