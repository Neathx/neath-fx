package ca.neathx.fx

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

/** Two banknotes and a keypad: type on either note and the other converts live. */
class CalculatorActivity : Activity() {

    private lateinit var skin: Skin
    private lateinit var state: Fx.State
    private lateinit var top: NoteView
    private lateinit var bottom: NoteView
    private lateinit var rateText: TextView
    private lateinit var statusText: TextView
    private lateinit var trendText: TextView
    private lateinit var chart: RateChart
    private lateinit var trendRow: View
    private lateinit var recents: LinearLayout
    private lateinit var tipChip: TextView
    private lateinit var splitChip: TextView
    private lateinit var feeChip: TextView

    private val host get() = this
    private val sum = Sum()
    private var typingOnTop = true
    private var tip = 0
    private var people = 1
    private var swapping = false
    private var history: List<Fx.Day> = emptyList()

    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        skin = Skin.current(this)
        setTheme(if (skin.dark) R.style.Theme_NeathFX_Dark else R.style.Theme_NeathFX_Light)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calculator)
        state = Fx.load(this)

        top = findViewById(R.id.note_from)
        bottom = findViewById(R.id.note_to)
        rateText = findViewById(R.id.txt_rate)
        statusText = findViewById(R.id.txt_status)
        trendText = findViewById(R.id.txt_trend)
        trendRow = findViewById(R.id.trend_row)
        chart = findViewById(R.id.chart)
        recents = findViewById(R.id.recents)
        tipChip = findViewById(R.id.chip_tip)
        splitChip = findViewById(R.id.chip_split)
        feeChip = findViewById(R.id.chip_fee)

        dress()
        buildKeypad(findViewById(R.id.keypad))

        top.setOnClickListener { typeOn(top = true) }
        bottom.setOnClickListener { typeOn(top = false) }
        top.flagButton.setOnClickListener { pickCurrency(forFrom = true) }
        bottom.flagButton.setOnClickListener { pickCurrency(forFrom = false) }
        top.clear.setOnClickListener { clearOn(top = true) }
        bottom.clear.setOnClickListener { clearOn(top = false) }
        findViewById<View>(R.id.btn_swap).setOnClickListener { swap() }
        findViewById<View>(R.id.btn_settings).setOnClickListener { showSettings() }
        statusText.setOnClickListener { refresh(showErrors = true) }
        tipChip.setOnClickListener { pickTip() }
        splitChip.setOnClickListener { pickSplit() }
        feeChip.setOnClickListener { pickFee() }
        chart.onScrub = { day -> showTrend(day) }

        if (savedInstanceState != null) {
            sum.set(savedInstanceState.getString("sum", ""), savedInstanceState.getBoolean("fresh"))
            typingOnTop = savedInstanceState.getBoolean("top", true)
            tip = savedInstanceState.getInt("tip")
            people = savedInstanceState.getInt("people", 1)
        } else {
            startWith(intent)
        }
        render()
        refreshIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        state = Fx.load(this)
        startWith(intent)
        render()
        refreshIfStale()
    }

    override fun onResume() {
        super.onResume()
        // The widget may have swapped the pair while the app was in the background.
        val now = Fx.load(this)
        if (now.from != state.from || now.to != state.to || now.fetchedAt != state.fetchedAt) render()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("sum", sum.text)
        out.putBoolean("fresh", sum.fresh)
        out.putBoolean("top", typingOnTop)
        out.putInt("tip", tip)
        out.putInt("people", people)
    }

    /** Opens on the amount tapped on the widget, or a sensible starting amount. */
    private fun startWith(intent: Intent) {
        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
        typingOnTop = true
        sum.set(Sum.plain(if (amount > 0) amount else Notes.defaultAmount(state)), fresh = true)
    }

    // ---- Looks ----

    private fun dress() {
        val root = findViewById<View>(R.id.root)
        root.setBackgroundColor(skin.bg)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        val pad = dp(16)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(pad + bars.left, bars.top, pad + bars.right, bars.bottom)
            }
            insets
        }
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = skin.bg
            @Suppress("DEPRECATION")
            window.navigationBarColor = skin.bg
        }

        fun style(v: TextView, color: Int, weight: Int) {
            v.setTextColor(color)
            v.typeface = Type.at(this, 100, weight)
        }
        style(rateText, skin.text, 600)
        style(statusText, skin.dim, 500)
        style(trendText, skin.dim, 500)
        getDrawable(R.drawable.ic_refresh)?.mutate()?.let {
            it.setTint(skin.dim)
            it.setBounds(0, 0, dp(15), dp(15))
            statusText.setCompoundDrawablesRelative(null, null, it, null)
        }
        statusText.background = Sheet.pressable(Color.TRANSPARENT, skin, 10 * d)

        findViewById<ImageButton>(R.id.btn_settings).apply {
            setColorFilter(skin.dim)
            background = Sheet.pressable(Color.TRANSPARENT, skin, 22 * d)
        }
        findViewById<ImageButton>(R.id.btn_swap).apply {
            setColorFilter(skin.onAccent)
            background = Sheet.pressable(skin.accent, skin, 24 * d)
            elevation = 0f
        }
    }

    private fun chip(v: TextView, label: String, on: Boolean) {
        v.text = label
        v.typeface = Type.at(this, 96, 600)
        v.setTextColor(if (on) skin.onAccent else skin.text)
        v.background = Sheet.pressable(if (on) skin.accent else skin.surface, skin, 10 * d)
    }

    private fun buildKeypad(pad: LinearLayout) {
        val rows = listOf("789/", "456*", "123-", ".0<+")
        for (row in rows) {
            val line = LinearLayout(this)
            for (key in row) line.addView(keyView(key), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            pad.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    private fun keyView(key: Char): View {
        val view: View = if (key == '<') {
            ImageView(this).apply {
                setImageResource(R.drawable.ic_backspace)
                setColorFilter(skin.text)
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = "Delete"
                setOnLongClickListener {
                    sum.clear()
                    showAmounts()
                    true
                }
            }
        } else {
            val isOp = key in "+-*/"
            TextView(this).apply {
                text = when {
                    key == '.' -> Fx.decimalSeparator.toString()
                    isOp -> Sum.symbol(key).toString()
                    else -> key.toString()
                }
                textSize = 27f
                gravity = Gravity.CENTER
                typeface = Type.at(context, 108, if (isOp) 500 else 560)
                setTextColor(if (isOp) skin.accent else skin.text)
                contentDescription = when (key) {
                    '+' -> "Plus"
                    '-' -> "Minus"
                    '*' -> "Times"
                    '/' -> "Divided by"
                    '.' -> "Decimal point"
                    else -> key.toString()
                }
            }
        }
        view.background = Sheet.pressable(Color.TRANSPARENT, skin, 14 * d)
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (key == '<') sum.backspace() else sum.press(key)
            showAmounts()
        }
        return view
    }

    // ---- Showing the numbers ----

    private fun render() {
        state = Fx.load(this)
        history = Fx.history(this, state.from, state.to)
        val (inkFrom, inkTo) = Notes.inks(state.from, state.to)
        top.setCurrency(state.from, inkFrom, skin, active = typingOnTop)
        bottom.setCurrency(state.to, inkTo, skin, active = !typingOnTop)
        rateText.text = Fx.rateText(state) ?: "No rates yet"
        statusText.text = statusLine(state)
        showTrend(null)
        chart.show(history, skin)
        showRecents()
        showAmounts()
    }

    /** Narrow phones get the short version, so the rate beside it always fits. */
    private fun statusLine(s: Fx.State) =
        if (resources.configuration.screenWidthDp < 390) Fx.shortStatus(this, s) else Fx.status(s)

    /** What the "to" amount is multiplied by: tip, card fee and splitting the bill. */
    private fun extras() = (1 + tip / 100.0) * (1 + Fx.cardFee(this) / 100) / people

    private fun showAmounts() {
        val rate = Fx.rate(state)
        val typed = sum.value()
        val typedNote = if (typingOnTop) top else bottom
        val otherNote = if (typingOnTop) bottom else top
        val typedCode = if (typingOnTop) state.from else state.to
        val otherCode = if (typingOnTop) state.to else state.from

        typedNote.amount.show(sum.display().ifEmpty { "0" })
        val other = if (typed == null || rate == null) null
        else if (typingOnTop) typed * rate * extras() else typed / (rate * extras())
        otherNote.amount.show(
            when {
                rate == null -> "–"
                other == null -> "0"
                else -> Fx.money(other, otherCode)
            }
        )

        val total = if (sum.isSum && typed != null) "= ${Fx.money(typed, typedCode)}" else ""
        val fee = Fx.cardFee(this)
        val included = listOfNotNull(if (tip > 0) "tip" else null, if (fee > 0) "card fee" else null)
            .joinToString(" and ")
        val extrasLine = when {
            people > 1 && included.isNotEmpty() -> "Each of $people, $included included"
            people > 1 -> "Each of $people"
            included.isNotEmpty() -> "${included.replaceFirstChar { it.uppercase() }} included"
            else -> ""
        }
        // Extras always belong to the bottom note; a running total to the note being typed on.
        top.setDetail(if (typingOnTop) total else "")
        bottom.setDetail(if (typingOnTop) extrasLine else listOf(total, extrasLine).filter { it.isNotEmpty() }.joinToString("  "))

        typedNote.clear.visibility = if (sum.text.isEmpty()) View.INVISIBLE else View.VISIBLE
        otherNote.clear.visibility = View.INVISIBLE

        chip(tipChip, if (tip > 0) "Tip $tip%" else "Tip", tip > 0)
        chip(splitChip, if (people > 1) "Split by $people" else "Split", people > 1)
        chip(feeChip, if (fee > 0) "Card fee ${Fx.fmtAmount(fee)}%" else "Card fee", fee > 0)
    }

    private fun showTrend(day: Fx.Day?) {
        // Small phones need the height for the notes and keypad.
        val short = resources.configuration.screenHeightDp < 660
        trendRow.visibility = if (short || history.size < 2) View.GONE else View.VISIBLE
        trendText.text = if (day == null) {
            Fx.trendText(state.from, history)
        } else {
            val date = day.date.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
            val rate = if (day.rate >= 1) "1 ${state.from} = ${Fx.money(day.rate, state.to, precise = true)} ${state.to}"
            else "1 ${state.to} = ${Fx.money(1 / day.rate, state.from, precise = true)} ${state.from}"
            "$date: $rate"
        }
    }

    private fun showRecents() {
        recents.removeAllViews()
        val pairs = Fx.recentPairs(this)
        if (pairs.size < 2) {
            recents.addView(TextView(this).apply {
                text = getString(R.string.app_name)
                textSize = 19f
                typeface = Type.at(context, 112, 680)
                setTextColor(skin.text)
            })
            return
        }
        for ((from, to) in pairs) {
            val current = from == state.from && to == state.to
            recents.addView(TextView(this).apply {
                text = "$from to $to"
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = Type.at(context, 92, 600)
                setTextColor(if (current) skin.text else skin.dim)
                setPadding(dp(12), 0, dp(12), 0)
                background = Sheet.pressable(if (current) skin.surface else Color.TRANSPARENT, skin, 10 * d)
                setOnClickListener { if (!current) setPair(from, to) }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { marginEnd = dp(4) })
        }
    }

    // ---- Actions ----

    /** Moves typing to one of the notes, starting from the amount already on it. */
    private fun typeOn(top: Boolean) {
        if (typingOnTop == top) return
        val rate = Fx.rate(state)
        val typed = sum.value()
        val moved = if (rate == null || typed == null) null
        else if (top) typed / (rate * extras()) else typed * rate * extras()
        typingOnTop = top
        sum.set(if (moved == null) "" else Sum.plain(moved), fresh = true)
        render()
    }

    private fun clearOn(top: Boolean) {
        if (typingOnTop != top) typeOn(top)
        sum.clear()
        showAmounts()
    }

    /** The notes trade places, then the number you typed carries on in the new currency. */
    private fun swap() {
        if (swapping) return
        swapping = true
        val typed = sum.text
        val distance = (bottom.top - top.top).toFloat()
        val ease = PathInterpolator(.3f, 0f, .1f, 1f)
        findViewById<View>(R.id.btn_swap).animate().rotationBy(180f).setDuration(380).setInterpolator(ease).start()
        top.amount.animate().alpha(0f).setDuration(120).start()
        bottom.amount.animate().alpha(0f).setDuration(120).start()
        top.translationZ = 2 * d
        top.animate().translationY(distance).setDuration(380).setInterpolator(ease).start()
        bottom.animate().translationY(-distance).scaleX(.94f).scaleY(.94f).setDuration(380).setInterpolator(ease)
            .withEndAction {
                Fx.swap(this)
                sum.set(typed, fresh = true)
                typingOnTop = true
                for (note in listOf(top, bottom)) {
                    note.animate().cancel()
                    note.translationY = 0f
                    note.translationZ = 0f
                    note.scaleX = 1f
                    note.scaleY = 1f
                    note.amount.animate().alpha(1f).setDuration(140).start()
                }
                swapping = false
                render()
                FxWidgetProvider.updateAll(this)
            }.start()
    }

    private fun setPair(from: String, to: String) {
        Fx.setPair(this, from, to)
        render()
        FxWidgetProvider.updateAll(this)
        refreshIfStale()
    }

    private fun refreshIfStale() {
        if (Fx.isStale(state)) refresh(showErrors = false)
        else if (Fx.historyStale(this, state.from, state.to)) loadHistory()
    }

    private fun loadHistory() {
        val app = applicationContext
        val (from, to) = state.from to state.to
        Thread {
            if (Fx.fetchHistory(app, from, to)) runOnUiThread { if (!isDestroyed && !swapping) render() }
        }.start()
    }

    private fun refresh(showErrors: Boolean) {
        val app = applicationContext
        val (from, to) = state.from to state.to
        Fx.setLoading(app, true)
        statusText.text = statusLine(Fx.load(app))
        Thread {
            val ok = Fx.fetch(app)
            if (ok) Fx.fetchHistory(app, from, to)
            Fx.setLoading(app, false)
            FxWidgetProvider.updateAll(app)
            runOnUiThread {
                if (!isDestroyed) {
                    if (!swapping) render()
                    if (!ok && showErrors) {
                        Toast.makeText(this, "Can't reach the rate service. Using saved rates.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    // ---- Sheets ----

    private fun pickTip() = Sheet(this, skin, "Add a tip").run {
        for (t in listOf(0, 5, 10, 15, 18, 20)) {
            option(if (t == 0) "No tip" else "$t%", t == tip) {
                tip = t
                showAmounts()
            }
        }
        show()
    }

    private fun pickSplit() = Sheet(this, skin, "Split between").run {
        for (n in 1..8) {
            option(if (n == 1) "Just me" else "$n people", n == people) {
                people = n
                showAmounts()
            }
        }
        show()
    }

    private fun pickFee() = Sheet(this, skin, "Card foreign transaction fee").run {
        body.addView(text("Adds what your card charges for paying in another currency. Stays on until you turn it off.", 14f, 450, skin.dim)
            .apply { setPadding(0, 0, 0, dp(8)) })
        val current = Fx.cardFee(host)
        for (f in listOf(0.0, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5)) {
            option(if (f == 0.0) "No fee" else "${Fx.fmtAmount(f)}%", f == current) {
                Fx.setCardFee(host, f)
                showAmounts()
            }
        }
        show()
    }

    private fun showSettings() = Sheet(this, skin, "Settings").run {
        val mode = Fx.mode(host)
        val style = Fx.darkStyle(host)
        fun choose(m: Fx.Mode, s: Fx.DarkStyle) {
            Fx.setTheme(host, m, s)
            FxWidgetProvider.updateAll(host)
            recreate()
        }
        label("Theme for the app and widget")
        for (m in Fx.Mode.values()) option(m.label, m == mode) { choose(m, style) }
        label("Dark style")
        val swatches = LinearLayout(host)
        for (s in Fx.DarkStyle.values()) {
            val look = Skin.dark(s)
            val note = look.note(Notes.ink("THB"))
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(10))
                background = filled(look.bg, 12 * d).apply {
                    setStroke(dp(2), if (s == style) skin.accent else Skin.mix(skin.surface, skin.dim, .35f))
                }
                contentDescription = s.label + if (s == style) ", selected" else ""
                setOnClickListener {
                    dialog.dismiss()
                    choose(mode, s)
                }
                addView(FrameLayout(host).apply {
                    background = NoteDrawable("THB", note, d)
                    addView(View(host).apply { background = filled(look.accent, 4 * d) },
                        FrameLayout.LayoutParams(dp(30), dp(8), Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(10), 0, 0, dp(10)) })
                }, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)))
                addView(text(s.label, 15f, 600, look.text).apply { setPadding(0, dp(8), 0, 0) })
            }
            swatches.addView(card, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                if (s.ordinal > 0) marginStart = dp(10)
            })
        }
        body.addView(swatches)

        val widgets = AppWidgetManager.getInstance(host)
        if (widgets.isRequestPinAppWidgetSupported) {
            label("Widget")
            option("Add the widget to your home screen", false) {
                widgets.requestPinAppWidget(ComponentName(host, FxWidgetProvider::class.java), null, null)
            }
        }
        body.addView(text(getString(R.string.attribution), 12f, 450, skin.dim).apply { setPadding(0, dp(16), 0, 0) })
        show()
    }

    private fun pickCurrency(forFrom: Boolean) {
        val codes: Set<String> = state.rates.keys.ifEmpty {
            Currency.getAvailableCurrencies().map { it.currencyCode }.toSet()
        }
        val used = Fx.recentPairs(this).flatMap { listOf(it.first, it.second) }
        val first = (used + listOf("THB", "CAD", "USD", "EUR", "JPY", "GBP")).distinct().filter { it in codes }
        val all = first + (codes - first.toSet()).sortedBy { Fx.name(it) }

        val sheet = Sheet(this, skin, if (forFrom) "Convert from" else "Convert to", scroll = false)
        val search = EditText(this).apply {
            hint = "Search by name or code"
            setSingleLine()
            textSize = 16f
            typeface = Type.at(context, 100, 500)
            setTextColor(skin.text)
            setHintTextColor(skin.dim)
            background = filled(skin.bg, 10 * d)
            setPadding(dp(14), 0, dp(14), 0)
        }
        val list = ListView(this).apply {
            divider = null
            isVerticalScrollBarEnabled = false
        }
        val empty = sheet.text("No currency matches that.", 15f, 500, skin.dim).apply { setPadding(0, dp(20), 0, 0) }
        sheet.body.addView(search, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)))
        sheet.body.addView(UpToHeight(this, dp(420)).apply {
            addView(list)
            addView(empty)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        list.emptyView = empty

        val adapter = CurrencyAdapter(all)
        list.adapter = adapter
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty().trim()
                adapter.show(all.filter { it.contains(q, ignoreCase = true) || Fx.name(it).contains(q, ignoreCase = true) })
            }
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val code = adapter.getItem(position)
            sheet.dialog.dismiss()
            if (forFrom) setPair(code, if (code == state.to) state.from else state.to)
            else setPair(if (code == state.from) state.to else state.from, code)
        }
        sheet.show()
    }

    /** Currency list rows: flag, code, full name. */
    private inner class CurrencyAdapter(private var items: List<String>) : BaseAdapter() {
        fun show(newItems: List<String>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: LayoutInflater.from(this@CalculatorActivity)
                .inflate(R.layout.item_currency, parent, false)
            val code = items[position]
            row.findViewById<View>(R.id.item_flag_box).clipToOutline = true
            row.findViewById<ImageView>(R.id.item_flag).setImageResource(Fx.flagRes(this@CalculatorActivity, code))
            row.findViewById<TextView>(R.id.item_code).apply {
                text = code
                typeface = Type.at(context, 100, 650)
                setTextColor(skin.text)
            }
            row.findViewById<TextView>(R.id.item_name).apply {
                text = Fx.name(code)
                typeface = Type.at(context, 100, 480)
                setTextColor(skin.dim)
            }
            return row
        }
    }

    companion object {
        const val EXTRA_AMOUNT = "ca.neathx.fx.extra.AMOUNT"
    }
}
