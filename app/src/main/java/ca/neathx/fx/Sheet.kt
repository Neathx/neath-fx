package ca.neathx.fx

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** A panel that slides up from the bottom. Every choice in the app uses one. */
class Sheet(private val activity: Activity, private val skin: Skin, title: String, scroll: Boolean = true) {
    private val px = activity.resources.displayMetrics.density
    val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val dialog = Dialog(activity, R.style.Sheet)

    init {
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(14))
            background = GradientDrawable().apply {
                setColor(skin.surface)
                val r = 20 * px
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        panel.addView(text(title, 20f, 650, skin.text).apply { setPadding(0, 0, 0, dp(10)) })
        if (scroll) panel.addView(ScrollView(activity).apply { addView(body) })
        else panel.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        dialog.setContentView(panel)
        dialog.window?.apply {
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, WRAP_CONTENT)
            if (Build.VERSION.SDK_INT >= 30) {
                // Run the panel to the bottom edge, and keep its content above the navigation bar and keyboard.
                setDecorFitsSystemWindows(false)
                attributes = attributes.apply { fitInsetsTypes = 0 }
                panel.setOnApplyWindowInsetsListener { v, insets ->
                    val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    v.setPadding(dp(20), dp(22), dp(20), dp(14) + i.bottom)
                    (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                        it.topMargin = i.top + dp(12)
                        v.layoutParams = it
                    }
                    insets
                }
            }
        }
    }

    fun dp(v: Int) = (v * px).toInt()

    fun text(value: String, size: Float, weight: Int, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        typeface = Type.at(activity, 100, weight)
        setTextColor(color)
    }

    fun label(value: String) = body.addView(text(value, 14f, 500, skin.dim).apply { setPadding(0, dp(14), 0, dp(6)) })

    /** A tappable row; the current choice is filled in with the accent colour. */
    fun option(value: String, selected: Boolean, onPick: () -> Unit): View {
        val row = text(value, 17f, if (selected) 650 else 500, if (selected) skin.onAccent else skin.text).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            background = pressable(if (selected) skin.accent else Color.TRANSPARENT, skin, 10 * px)
            isSelected = selected
            setOnClickListener {
                dialog.dismiss()
                onPick()
            }
        }
        body.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return row
    }

    fun show() = dialog.show()

    companion object {
        fun pressable(fill: Int, skin: Skin, radius: Float) = RippleDrawable(
            ColorStateList.valueOf(Color.argb(46, Color.red(skin.text), Color.green(skin.text), Color.blue(skin.text))),
            if (fill == Color.TRANSPARENT) null else filled(fill, radius),
            filled(Color.WHITE, radius),
        )
    }
}

/** Takes [wanted] pixels of height, or whatever is left when the keyboard is up. */
class UpToHeight(c: Context, private val wanted: Int) : FrameLayout(c) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) wanted else MeasureSpec.getSize(heightSpec)
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(minOf(wanted, room), MeasureSpec.EXACTLY))
    }
}
