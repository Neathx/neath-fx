package ca.neathx.fx

/** The amount being typed. Handles sums like 350+120×2, worked out as you type. */
class Sum(text: String = "") {
    /** Digits, '.', and + - * / only. */
    var text: String = text
        private set

    /** When true, the next digit replaces what's there instead of adding to it. */
    var fresh = false

    fun set(value: String, fresh: Boolean) {
        text = value
        this.fresh = fresh
    }

    fun clear() = set("", false)

    fun press(key: Char) {
        when (key) {
            in '0'..'9' -> {
                if (fresh) text = ""
                val number = lastNumber()
                if (number.count { it.isDigit() } >= 12) return
                if (number == "0") text = text.dropLast(1)
                text += key
            }
            '.' -> {
                if (fresh) text = ""
                val number = lastNumber()
                if ('.' in number) return
                text += if (number.isEmpty()) "0." else "."
            }
            in OPS -> {
                if (text.isEmpty()) return
                if (text.last() in OPS || text.last() == '.') text = text.dropLast(1)
                if (text.length < 40) text += key
            }
        }
        fresh = false
    }

    fun backspace() {
        text = if (fresh) "" else text.dropLast(1)
        fresh = false
    }

    private fun lastNumber() = text.takeLastWhile { it !in OPS }

    val isSum: Boolean get() = text.any { it in OPS }

    /** The result, or null when nothing usable has been typed. × and ÷ go before + and −. */
    fun value(): Double? {
        val clean = text.trimEnd('+', '-', '*', '/', '.')
        if (clean.isEmpty()) return null
        var total = 0.0
        var term = 0.0
        var sign = 1
        var op = '+'
        var i = 0
        while (i <= clean.length) {
            val end = (i until clean.length).firstOrNull { clean[it] in OPS } ?: clean.length
            val n = clean.substring(i, end).toDoubleOrNull() ?: return null
            when (op) {
                '*' -> term *= n
                '/' -> term = if (n == 0.0) return null else term / n
                else -> {
                    total += sign * term
                    sign = if (op == '-') -1 else 1
                    term = n
                }
            }
            if (end == clean.length) break
            op = clean[end]
            i = end + 1
        }
        return (total + sign * term).takeIf { it.isFinite() }
    }

    /** With grouping and proper signs: "1,250 + 300". */
    fun display(): String {
        val out = StringBuilder()
        var number = StringBuilder()
        fun flush() {
            if (number.isEmpty()) return
            val parts = number.toString().split(".")
            out.append(Fx.fmtAmount(parts[0].toDoubleOrNull() ?: 0.0))
            if (parts.size > 1) out.append(Fx.decimalSeparator).append(parts[1])
            number = StringBuilder()
        }
        for (ch in text) {
            if (ch in OPS) {
                flush()
                out.append(' ').append(symbol(ch)).append(' ')
            } else {
                number.append(ch)
            }
        }
        flush()
        return out.toString()
    }

    companion object {
        private const val OPS = "+-*/"

        fun symbol(op: Char) = when (op) {
            '-' -> '−'
            '*' -> '×'
            '/' -> '÷'
            else -> op
        }

        /** A plain number as the keypad would have typed it. */
        fun plain(v: Double): String =
            java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}
