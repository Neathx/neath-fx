package ca.neathx.fx

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import kotlin.math.roundToInt

/** The colours of one theme. Banknotes bring their own ink; see [Notes]. */
class Skin(
    val dark: Boolean,
    val bg: Int,
    val surface: Int,
    val text: Int,
    val dim: Int,
    val accent: Int,
    val onAccent: Int,
) {
    /** How a banknote printed in [ink] looks in this theme. */
    fun note(ink: Int): NoteColors = if (dark) {
        NoteColors(
            paper = mix(ink, bg, .32f),
            line = mix(ink, Color.WHITE, .50f),
            text = Color.WHITE,
            sub = mix(ink, Color.WHITE, .78f),
        )
    } else {
        NoteColors(
            paper = mix(ink, Color.WHITE, .82f),
            line = ink,
            text = mix(ink, Color.BLACK, .62f),
            sub = mix(ink, Color.BLACK, .38f),
        )
    }

    class NoteColors(val paper: Int, val line: Int, val text: Int, val sub: Int)

    companion object {
        val GRAPHITE = Skin(true, c("#15181E"), c("#242932"), c("#FFFFFF"), c("#A9B0BB"), c("#FFC94D"), c("#231A00"))
        val MIDNIGHT = Skin(true, c("#0B1430"), c("#1A274F"), c("#F2F6FF"), c("#A3B0D6"), c("#5EEAD4"), c("#00201B"))
        val LIGHT = Skin(false, c("#E6EAEE"), c("#F8FAFB"), c("#1A1C20"), c("#565D68"), c("#A84A08"), c("#FFFFFF"))

        private fun c(hex: String) = Color.parseColor(hex)

        fun dark(style: Fx.DarkStyle) = if (style == Fx.DarkStyle.MIDNIGHT) MIDNIGHT else GRAPHITE

        fun isNight(c: Context) =
            c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        /** The theme to use when the phone is in light mode, and when it's in dark mode. */
        fun dayNight(c: Context): Pair<Skin, Skin> {
            val dark = dark(Fx.darkStyle(c))
            return when (Fx.mode(c)) {
                Fx.Mode.AUTO -> LIGHT to dark
                Fx.Mode.DARK -> dark to dark
                Fx.Mode.LIGHT -> LIGHT to LIGHT
            }
        }

        fun current(c: Context): Skin = dayNight(c).let { if (isNight(c)) it.second else it.first }

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(x: Int, y: Int) = (x + (y - x) * t).roundToInt()
            return Color.rgb(
                ch(Color.red(a), Color.red(b)),
                ch(Color.green(a), Color.green(b)),
                ch(Color.blue(a), Color.blue(b)),
            )
        }
    }
}
