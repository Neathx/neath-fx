package ca.neathx.fx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView

/** Archivo at any width (62 condensed to 125 expanded) and weight. */
object Type {
    private val cache = HashMap<Int, Typeface>()

    fun at(c: Context, width: Int, weight: Int): Typeface = cache.getOrPut(width * 1000 + weight) {
        val paint = Paint()
        paint.typeface = c.resources.getFont(R.font.archivo)
        paint.fontVariationSettings = "'wdth' $width, 'wght' $weight"
        paint.typeface
    }
}

/**
 * An amount that always fills its note: short numbers are set wide, and the
 * letterforms narrow as you type more digits. It only shrinks once they can't
 * get any narrower.
 */
class AmountView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : TextView(c, a) {
    /** Largest text size in pixels; the note lowers it when it's short on height. */
    var fullSize = textSize
        set(value) {
            if (field == value) return
            field = value
            fit(width)
        }
    private val measure = Paint()

    init {
        maxLines = 1
        includeFontPadding = false
    }

    fun show(value: String) {
        if (text.toString() != value) text = value
        fit(width)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) post { fit(w) }
    }

    private fun fit(w: Int) {
        val room = (w - paddingLeft - paddingRight).toFloat()
        if (room <= 0) return
        measure.textSize = fullSize
        var size = fullSize
        var face = typeface
        for (width in 125 downTo 62 step 7) {
            face = Type.at(context, width, 640)
            measure.typeface = face
            val needed = measure.measureText(text.toString())
            size = fullSize * minOf(1f, room / maxOf(needed, 1f))
            if (needed <= room) break
        }
        if (typeface !== face) typeface = face
        if (textSize != size) setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    }
}

/** Note paper with the currency's engraving, drawn once per size and reused. */
class NoteDrawable(
    private val code: String,
    private val colors: Skin.NoteColors,
    private val density: Float,
) : Drawable() {
    var border: Int = Color.TRANSPARENT
        set(value) {
            field = value
            invalidateSelf()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var art: Bitmap? = null
    private val radius = 9 * density

    override fun onBoundsChange(b: android.graphics.Rect) {
        art = if (b.isEmpty) null else Notes.engraving(code, b.width(), b.height(), .7f * density)
    }

    override fun draw(canvas: Canvas) {
        rect.set(bounds)
        paint.style = Paint.Style.FILL
        paint.color = colors.paper
        canvas.drawRoundRect(rect, radius, radius, paint)
        art?.let {
            paint.colorFilter = PorterDuffColorFilter(colors.line, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(it, rect.left, rect.top, paint)
            paint.colorFilter = null
        }
        if (border != Color.TRANSPARENT) {
            val s = 2 * density
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s
            paint.color = border
            rect.inset(s / 2, s / 2)
            canvas.drawRoundRect(rect, radius - s / 2, radius - s / 2, paint)
        }
    }

    override fun getOutline(o: android.graphics.Outline) = o.setRoundRect(bounds, radius)
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** One currency as a banknote: flag button, name, amount and clear button. */
class NoteView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : FrameLayout(c, a) {
    val flagButton: View
    val clear: ImageButton
    val amount: AmountView
    private val flag: ImageView
    private val code: TextView
    private val name: TextView
    private val detail: TextView

    init {
        LayoutInflater.from(c).inflate(R.layout.view_note, this, true)
        flagButton = findViewById(R.id.note_flag_button)
        flag = findViewById(R.id.note_flag)
        code = findViewById(R.id.note_code)
        name = findViewById(R.id.note_name)
        detail = findViewById(R.id.note_detail)
        amount = findViewById(R.id.note_amount)
        clear = findViewById(R.id.note_clear)
        flagButton.clipToOutline = true
        clipToOutline = true
    }

    fun setCurrency(currency: String, ink: Int, skin: Skin, active: Boolean) {
        val colors = skin.note(ink)
        val drawable = NoteDrawable(currency, colors, resources.displayMetrics.density)
        drawable.border = if (active) skin.accent else Color.TRANSPARENT
        background = drawable
        flag.setImageResource(Fx.flagRes(context, currency))
        code.text = currency
        name.text = Fx.name(currency)
        name.setTextColor(colors.text)
        detail.setTextColor(colors.sub)
        amount.setTextColor(colors.text)
        clear.setColorFilter(colors.sub)
        flagButton.contentDescription = "${Fx.name(currency)}. Change currency"
    }

    /** On small phones the note is short, so everything on it tightens up. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h == oldh) return
        val d = resources.displayMetrics.density
        val roomy = h >= 126 * d
        val edge = ((if (roomy) 14 else 9) * d).toInt()
        val row = ((if (roomy) 44 else 36) * d).toInt()
        post {
            for (v in listOf(flagButton, name.parent as View)) {
                v.layoutParams = (v.layoutParams as LayoutParams).apply {
                    height = row
                    topMargin = edge
                }
            }
            amount.layoutParams = (amount.layoutParams as LayoutParams).apply {
                bottomMargin = ((if (roomy) 12 else 7) * d).toInt()
            }
            amount.fullSize = minOf(46 * resources.displayMetrics.scaledDensity, (h - row - 2.4f * edge) * .82f)
        }
    }

    fun setDetail(text: String) {
        detail.text = text
        detail.visibility = if (text.isEmpty()) GONE else VISIBLE
    }
}

/** A plain filled shape, for chips and buttons built in code. */
fun filled(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
}
