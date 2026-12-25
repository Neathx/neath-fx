package ca.neathx.fx

import android.content.Context
import android.text.format.DateUtils
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Rates, settings and formatting shared by the widget and the app.
 *
 * All rates are stored against USD (1 USD = x CUR), so any pair can be
 * computed offline from one saved download, including after a swap or a
 * currency change.
 */
object Fx {
    private const val PREFS = "fx"
    private const val API = "https://open.er-api.com/v6/latest/USD"
    private const val HISTORY_API = "https://api.frankfurter.dev/v2/rates"

    /** Refresh in the background when saved rates are older than this. */
    const val STALE_MS = 3 * 60 * 60 * 1000L
    private const val HISTORY_STALE_MS = 12 * 60 * 60 * 1000L
    private const val LOADING_TIMEOUT_MS = 30_000L
    const val HISTORY_DAYS = 30L

    data class State(
        val from: String,
        val to: String,
        val rates: Map<String, Double>,
        val fetchedAt: Long,
        val lastFetchFailed: Boolean,
        val loading: Boolean,
    )

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): State {
        val p = prefs(c)
        val loadingSince = p.getLong("loadingSince", 0L)
        return State(
            from = p.getString("from", "THB") ?: "THB",
            to = p.getString("to", "CAD") ?: "CAD",
            rates = parseRates(p.getString("rates", null)),
            fetchedAt = p.getLong("fetched", 0L),
            lastFetchFailed = p.getBoolean("failed", false),
            loading = System.currentTimeMillis() - loadingSince < LOADING_TIMEOUT_MS,
        )
    }

    private fun parseRates(s: String?): Map<String, Double> {
        if (s.isNullOrEmpty()) return emptyMap()
        return try {
            val o = JSONObject(s)
            val out = HashMap<String, Double>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = o.getDouble(k)
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    // ---- Currency pair ----

    fun setPair(c: Context, from: String, to: String) {
        val recent = listOf(from to to) + recentPairs(c).filterNot { samePair(it, from to to) }
        prefs(c).edit()
            .putString("from", from).putString("to", to)
            .putString("recent", recent.take(5).joinToString(",") { "${it.first}:${it.second}" })
            .remove("count")
            .apply()
    }

    fun swap(c: Context) {
        val s = load(c)
        setPair(c, s.to, s.from)
    }

    private fun samePair(a: Pair<String, String>, b: Pair<String, String>) =
        a == b || (a.first == b.second && a.second == b.first)

    /** Pairs used lately, newest first. A pair and its reverse count as one. */
    fun recentPairs(c: Context): List<Pair<String, String>> {
        val saved = prefs(c).getString("recent", null).orEmpty().split(",").mapNotNull {
            val parts = it.split(":")
            if (parts.size == 2) parts[0] to parts[1] else null
        }
        if (saved.isNotEmpty()) return saved
        val s = load(c)
        return listOf(s.from to s.to)
    }

    // ---- Cash counted on the widget ----

    fun count(c: Context): Double = prefs(c).getString("count", null)?.toDoubleOrNull() ?: 0.0

    fun addToCount(c: Context, amount: Double) {
        val total = min(count(c) + amount, 1e12)
        prefs(c).edit().putString("count", total.toString()).apply()
    }

    fun clearCount(c: Context) = prefs(c).edit().remove("count").apply()

    // ---- Card fee ----

    /** Foreign transaction fee in percent, 0 when off. */
    fun cardFee(c: Context): Double = prefs(c).getFloat("cardFee", 0f).toDouble()

    fun setCardFee(c: Context, percent: Double) =
        prefs(c).edit().putFloat("cardFee", percent.toFloat()).apply()

    // ---- Downloading ----

    fun setLoading(c: Context, loading: Boolean) {
        prefs(c).edit().putLong("loadingSince", if (loading) System.currentTimeMillis() else 0L).commit()
    }

    fun isStale(s: State) = s.rates.isEmpty() || System.currentTimeMillis() - s.fetchedAt > STALE_MS

    private fun get(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        return try {
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads fresh rates. Blocking: call off the main thread. Returns true on success. */
    fun fetch(c: Context): Boolean {
        val ok = try {
            val json = JSONObject(get(API) ?: "{}")
            if (json.optString("result") == "success") {
                prefs(c).edit()
                    .putString("rates", json.getJSONObject("rates").toString())
                    .putLong("fetched", System.currentTimeMillis())
                    .commit()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
        prefs(c).edit().putBoolean("failed", !ok).commit()
        return ok
    }

    // ---- 30-day history ----

    data class Day(val date: LocalDate, val rate: Double)

    // Saved once per pair, in alphabetical order; the reverse direction is 1/rate.
    private fun historyKey(from: String, to: String) = if (from < to) "hist_${from}_$to" else "hist_${to}_$from"

    /** Saved daily rates for the pair, oldest first. Empty if none were downloaded. */
    fun history(c: Context, from: String, to: String): List<Day> {
        val saved = prefs(c).getString(historyKey(from, to), null) ?: return emptyList()
        return try {
            saved.split(";").map {
                val (d, r) = it.split("=")
                val rate = r.toDouble()
                Day(LocalDate.parse(d), if (from < to) rate else 1 / rate)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun historyStale(c: Context, from: String, to: String): Boolean =
        System.currentTimeMillis() - prefs(c).getLong(historyKey(from, to) + "_at", 0L) > HISTORY_STALE_MS

    /** Blocking. On failure the saved history stays as it was. */
    fun fetchHistory(c: Context, from: String, to: String): Boolean {
        if (from == to) return false
        val (a, b) = if (from < to) from to to else to to from
        return try {
            val since = LocalDate.now().minusDays(HISTORY_DAYS)
            val rows = JSONArray(get("$HISTORY_API?base=$a&quotes=$b&from=$since") ?: return false)
            val days = (0 until rows.length()).map { rows.getJSONObject(it) }
                .filter { it.getString("quote") == b && it.getDouble("rate") > 0 }
                .map { it.getString("date") to it.getDouble("rate") }
                .sortedBy { it.first }
            if (days.size < 2) return false
            val key = historyKey(from, to)
            prefs(c).edit()
                .putString(key, days.joinToString(";") { "${it.first}=${it.second}" })
                .putLong(key + "_at", System.currentTimeMillis())
                .commit()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** How much [from] has moved against [to] over the saved history, in percent. */
    fun trend(days: List<Day>): Double? =
        if (days.size < 2) null else (days.last().rate / days.first().rate - 1) * 100

    /** e.g. "THB up 0.6% in 30 days". */
    fun trendText(code: String, days: List<Day>): String? {
        val t = trend(days) ?: return null
        val pct = String.format(Locale.getDefault(), "%.1f", abs(t))
        val span = days.last().date.toEpochDay() - days.first().date.toEpochDay()
        return when {
            abs(t) < 0.05 -> "$code steady over $span days"
            t > 0 -> "$code up $pct% in $span days"
            else -> "$code down $pct% in $span days"
        }
    }

    /** For the widget: "30 days: +0.6%". */
    fun shortTrend(days: List<Day>): String? {
        val t = trend(days) ?: return null
        val span = days.last().date.toEpochDay() - days.first().date.toEpochDay()
        return "$span days: " + String.format(Locale.getDefault(), "%+.1f%%", t)
    }

    // ---- Conversion ----

    /** How many [to] you get for 1 [from], or null if rates are missing. */
    fun rate(s: State, from: String = s.from, to: String = s.to): Double? {
        val f = s.rates[from] ?: return null
        val t = s.rates[to] ?: return null
        if (f == 0.0) return null
        return t / f
    }

    /** The rate written the way round that is easier to read: "1 CAD = 24.87 THB". */
    fun rateText(s: State): String? {
        val r = rate(s) ?: return null
        return if (r >= 1) "1 ${s.from} = ${money(r, s.to, precise = true)} ${s.to}"
        else "1 ${s.to} = ${money(1 / r, s.from, precise = true)} ${s.from}"
    }

    // ---- Formatting ----

    private fun fractionDigits(code: String): Int = try {
        Currency.getInstance(code).defaultFractionDigits.coerceIn(0, 3)
    } catch (e: Exception) {
        2
    }

    /**
     * An amount as you'd write it in that currency: "1,234.56", "¥"-style whole
     * numbers for yen, and extra decimals when the amount is tiny.
     */
    fun money(v: Double, code: String, precise: Boolean = false): String {
        val a = abs(v)
        var d = fractionDigits(code)
        if (precise) d = max(d, 2)
        if (a > 0 && a < 1) d = max(d, min(8, (-floor(log10(a))).toInt() + 1))
        if (a >= 1_000_000) d = 0
        val nf = NumberFormat.getNumberInstance()
        nf.minimumFractionDigits = d
        nf.maximumFractionDigits = d
        return nf.format(v)
    }

    /** Whole numbers without decimals, e.g. "5,000". */
    fun fmtAmount(v: Double): String {
        val nf = NumberFormat.getNumberInstance()
        nf.maximumFractionDigits = if (v % 1.0 == 0.0) 0 else 2
        return nf.format(v)
    }

    /** Short form for small spaces: "500", "5,000", "20k", "1M". */
    fun compact(v: Double): String = when {
        v >= 1_000_000 -> fmtAmount(v / 1_000_000) + "M"
        v >= 10_000 -> fmtAmount(v / 1_000) + "k"
        else -> fmtAmount(v)
    }

    /** A converted value for small spaces: three or four digits at most. */
    fun compactMoney(v: Double, code: String): String = when {
        v >= 10_000 -> {
            val step = 10.0.pow(floor(log10(v)) - 2)
            compact(floor(v / step + 0.5) * step)
        }
        v >= 100 -> fmtAmount(floor(v + 0.5))
        else -> money(v, code)
    }

    val decimalSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator

    fun name(code: String): String = try {
        Currency.getInstance(code).displayName
    } catch (e: Exception) {
        code
    }

    // ---- Theme ----

    enum class Mode(val key: String, val label: String) {
        AUTO("auto", "Follow phone"),
        DARK("dark", "Always dark"),
        LIGHT("light", "Always light"),
    }

    enum class DarkStyle(val key: String, val label: String) {
        GRAPHITE("graphite", "Graphite"),
        MIDNIGHT("midnight", "Midnight"),
    }

    fun mode(c: Context): Mode {
        val k = prefs(c).getString("themeMode", Mode.AUTO.key)
        return Mode.values().firstOrNull { it.key == k } ?: Mode.AUTO
    }

    fun darkStyle(c: Context): DarkStyle {
        val k = prefs(c).getString("darkStyle", DarkStyle.GRAPHITE.key)
        return DarkStyle.values().firstOrNull { it.key == k } ?: DarkStyle.GRAPHITE
    }

    fun setTheme(c: Context, mode: Mode, dark: DarkStyle) {
        prefs(c).edit().putString("themeMode", mode.key).putString("darkStyle", dark.key).apply()
    }

    // ---- Flags ----

    private val FLAG_OVERRIDES = mapOf("EUR" to "eu", "ANG" to "cw")
    private val flagCache = HashMap<String, Int>()

    /** Flag image for a currency: its country's flag, or a neutral tile for shared currencies. */
    fun flagRes(c: Context, code: String): Int = flagCache.getOrPut(code) {
        val cc = FLAG_OVERRIDES[code]
            ?: if (code.length >= 2 && code[0] != 'X') code.substring(0, 2).lowercase(Locale.ROOT) else null
        val id = if (cc == null) 0 else c.resources.getIdentifier("flag_$cc", "drawable", c.packageName)
        if (id != 0) id else R.drawable.flag_none
    }

    // ---- Status line ----

    fun ago(ms: Long): String {
        val min = (System.currentTimeMillis() - ms) / 60_000
        return when {
            min < 1 -> "just now"
            min < 60 -> "${min}m ago"
            min < 48 * 60 -> "${min / 60}h ago"
            else -> "${min / (24 * 60)}d ago"
        }
    }

    /**
     * For the widget, beside the refresh button. A clock time or date, because
     * the widget isn't redrawn often enough for "5m ago" to stay true.
     */
    fun shortStatus(c: Context, s: State): String = when {
        s.loading -> "Updating…"
        s.rates.isEmpty() -> "Go online"
        s.lastFetchFailed -> "Offline, ${at(c, s.fetchedAt)}"
        else -> at(c, s.fetchedAt)
    }

    private fun at(c: Context, ms: Long): String = DateUtils.formatDateTime(
        c, ms,
        if (DateUtils.isToday(ms)) DateUtils.FORMAT_SHOW_TIME else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL,
    )

    fun status(s: State): String = when {
        s.loading -> "Updating…"
        s.rates.isEmpty() -> "Go online once to load rates"
        s.lastFetchFailed -> "Offline, rates from ${ago(s.fetchedAt)}"
        else -> "Updated ${ago(s.fetchedAt)}"
    }
}
