package ca.neathx.fx

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.ceil

/**
 * The home-screen widget. Tapping the banknotes along the bottom adds them up,
 * so you can count cash or price something without opening the app.
 */
class FxWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
        if (Fx.isStale(Fx.load(context))) refreshAsync(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // Android 12+ picks between the sizes by itself.
        if (Build.VERSION.SDK_INT < 31) updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_SWAP -> Fx.swap(context)
            ACTION_ADD -> Fx.addToCount(context, intent.getDoubleExtra(EXTRA_VALUE, 0.0))
            ACTION_CLEAR -> Fx.clearCount(context)
            ACTION_REFRESH -> return refreshAsync(context)
            else -> return
        }
        updateAll(context)
    }

    private fun refreshAsync(context: Context) {
        val pending = goAsync()
        val app = context.applicationContext
        Fx.setLoading(app, true)
        updateAll(app)
        Thread {
            try {
                val s = Fx.load(app)
                if (Fx.fetch(app) && Fx.historyStale(app, s.from, s.to)) Fx.fetchHistory(app, s.from, s.to)
            } finally {
                Fx.setLoading(app, false)
                updateAll(app)
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_SWAP = "ca.neathx.fx.action.SWAP"
        const val ACTION_REFRESH = "ca.neathx.fx.action.REFRESH"
        const val ACTION_ADD = "ca.neathx.fx.action.ADD"
        const val ACTION_CLEAR = "ca.neathx.fx.action.CLEAR"
        const val EXTRA_VALUE = "value"

        private val CELLS = intArrayOf(R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4, R.id.cell5)
        private val PAPERS = intArrayOf(R.id.paper1, R.id.paper2, R.id.paper3, R.id.paper4, R.id.paper5)
        private val AMOUNTS = intArrayOf(R.id.amt1, R.id.amt2, R.id.amt3, R.id.amt4, R.id.amt5)
        private val VALUES = intArrayOf(R.id.val1, R.id.val2, R.id.val3, R.id.val4, R.id.val5)

        // Smallest size in dp at which each layout fits.
        private const val WIDE = 250f
        private const val ROOMY = 310f
        private const val MEDIUM_HEIGHT = 118f
        private const val LARGE_HEIGHT = 200f

        @Volatile
        private var lastLettering: Pair<String, Bitmap>? = null

        /** Redraws every placed widget from the saved state. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FxWidgetProvider::class.java))
            if (ids.isEmpty()) return
            if (Build.VERSION.SDK_INT >= 31) {
                manager.updateAppWidget(ids, responsive(context))
            } else {
                for (id in ids) {
                    val o = manager.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 210)
                    val layout = when {
                        w < WIDE || h < MEDIUM_HEIGHT -> R.layout.widget_small
                        h < LARGE_HEIGHT -> R.layout.widget_medium
                        else -> R.layout.widget_large
                    }
                    val views = build(context, layout, art(context))
                    if (w < ROOMY) views.setViewVisibility(R.id.status_box, View.GONE)
                    manager.updateAppWidget(id, views)
                }
            }
        }

        private fun responsive(context: Context): RemoteViews {
            val art = art(context)
            val sizes = mutableMapOf(
                SizeF(100f, 40f) to build(context, R.layout.widget_small, art),
                SizeF(WIDE, MEDIUM_HEIGHT) to build(context, R.layout.widget_medium, art),
            )
            // The taller the widget, the bigger the converted amount. 0 means "use what's left".
            for ((height, lettering) in listOf(LARGE_HEIGHT to 0f, 226f to 38f, 270f to 56f)) {
                for (width in listOf(WIDE, ROOMY)) {
                    sizes[SizeF(width, height)] = build(context, R.layout.widget_large, art).apply {
                        if (lettering > 0) setViewLayoutHeight(R.id.result, lettering, TypedValue.COMPLEX_UNIT_DIP)
                        if (width < ROOMY) setViewVisibility(R.id.status_box, View.GONE)
                    }
                }
            }
            return RemoteViews(sizes)
        }

        fun art(context: Context): Bitmap = Notes.engraving(Fx.load(context).to, 720, 270, 1.3f)

        /**
         * The converted amount in the app's own lettering. Launchers can't load an
         * app's fonts, so it goes over as a white picture that gets tinted and scaled.
         */
        private fun lettering(context: Context, text: String): Bitmap {
            // Every size of the widget shows the same words, so they share one picture.
            lastLettering?.let { (words, picture) -> if (words == text) return picture }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 130f
                typeface = Type.at(context, if (text.length > 13) 90 else 112, 680)
            }
            val width = ceil(paint.measureText(text)).toInt() + 4
            return Bitmap.createBitmap(width, 128, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawText(text, 0f, 104f, paint)
                lastLettering = text to it
            }
        }

        /** All three layouts share view ids, so one function fills in whichever is given. */
        fun build(context: Context, layout: Int, art: Bitmap): RemoteViews {
            val s = Fx.load(context)
            val v = RemoteViews(context.packageName, layout)
            val (day, night) = Skin.dayNight(context)
            val isNight = Skin.isNight(context)

            // On Android 12+ the launcher switches between these itself when dark mode changes.
            fun paint(id: Int, method: String, pick: (Skin) -> Int) {
                if (Build.VERSION.SDK_INT >= 31) v.setColorInt(id, method, pick(day), pick(night))
                else v.setInt(id, method, pick(if (isNight) night else day))
            }
            fun tint(id: Int, pick: (Skin) -> Int) = paint(id, "setColorFilter", pick)
            fun color(id: Int, pick: (Skin) -> Int) = paint(id, "setTextColor", pick)

            val (inkFrom, inkTo) = Notes.inks(s.from, s.to)
            tint(R.id.bg) { it.bg }
            tint(R.id.hero_paper) { it.note(inkTo).paper }
            tint(R.id.hero_art) { it.note(inkTo).line }
            v.setImageViewBitmap(R.id.hero_art, art)
            color(R.id.amount) { it.note(inkTo).sub }
            tint(R.id.result) { it.note(inkTo).text }
            color(R.id.hint) { it.note(inkTo).sub }
            tint(R.id.btn_clear) { it.note(inkTo).sub }
            tint(R.id.swap_bg) { it.accent }
            tint(R.id.btn_swap) { it.onAccent }
            tint(R.id.btn_refresh) { it.dim }
            color(R.id.status) { it.dim }
            color(R.id.trend) { it.dim }

            v.setImageViewResource(R.id.flag_from, Fx.flagRes(context, s.from))
            v.setImageViewResource(R.id.flag_to, Fx.flagRes(context, s.to))
            v.setTextViewText(R.id.code_from, s.from)
            v.setTextViewText(R.id.code_to, s.to)

            val rate = Fx.rate(s)
            val counted = Fx.count(context)
            val amount = if (counted > 0) counted else Notes.defaultAmount(s)
            v.setTextViewText(R.id.amount, "${Fx.fmtAmount(amount)} ${s.from}")
            val result = if (rate == null) "No rates yet" else "${Fx.money(amount * rate, s.to)} ${s.to}"
            v.setImageViewBitmap(R.id.result, lettering(context, result))
            v.setContentDescription(R.id.result, result)
            v.setTextViewText(
                R.id.hint,
                if (counted > 0 || rate == null) Fx.rateText(s).orEmpty() else "Tap notes to add them up",
            )
            v.setViewVisibility(R.id.btn_clear, if (counted > 0) View.VISIBLE else View.GONE)

            val notes = Notes.denominations(s)
            for (i in CELLS.indices) {
                val note = notes.getOrNull(i)
                v.setViewVisibility(CELLS[i], if (note == null) View.GONE else View.VISIBLE)
                if (note == null) continue
                // Notes that share the from-currency's ink follow it if the pair needed a different one.
                val ink = if (note.ink == Notes.ink(s.from)) inkFrom else note.ink
                tint(PAPERS[i]) { it.note(ink).paper }
                color(AMOUNTS[i]) { it.note(ink).text }
                color(VALUES[i]) { it.note(ink).sub }
                v.setTextViewText(AMOUNTS[i], Fx.compact(note.value))
                v.setTextViewText(VALUES[i], if (rate == null) "" else Fx.compactMoney(note.value * rate, s.to))
                v.setContentDescription(CELLS[i], "Add ${Fx.fmtAmount(note.value)} ${s.from}")
                v.setOnClickPendingIntent(CELLS[i], broadcast(context, ACTION_ADD, 10 + i, note.value))
            }

            v.setTextViewText(R.id.status, Fx.shortStatus(context, s))
            v.setTextViewText(R.id.trend, Fx.shortTrend(Fx.history(context, s.from, s.to)).orEmpty())

            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, CalculatorActivity::class.java)
                    .putExtra(CalculatorActivity.EXTRA_AMOUNT, amount)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                FLAGS,
            )
            v.setOnClickPendingIntent(android.R.id.background, open)
            v.setOnClickPendingIntent(R.id.hero, open)
            v.setOnClickPendingIntent(R.id.btn_swap, broadcast(context, ACTION_SWAP, 1))
            v.setOnClickPendingIntent(R.id.btn_refresh, broadcast(context, ACTION_REFRESH, 2))
            v.setOnClickPendingIntent(R.id.btn_clear, broadcast(context, ACTION_CLEAR, 3))
            return v
        }

        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        private fun broadcast(context: Context, action: String, code: Int, value: Double = 0.0) =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, FxWidgetProvider::class.java).setAction(action).putExtra(EXTRA_VALUE, value),
                FLAGS,
            )
    }
}
