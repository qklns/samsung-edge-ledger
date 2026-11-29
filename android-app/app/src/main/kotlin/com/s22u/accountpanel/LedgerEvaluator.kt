package com.s22u.accountpanel

import java.text.DecimalFormat
import kotlin.math.roundToLong

object LedgerEvaluator {

    fun evaluate(raw: String): Double? {
        val cleaned = raw
            .replace(",", "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("\\s+".toRegex(), "")

        if (cleaned.isEmpty() || !cleaned.matches(Regex("[0-9+\\-*/().]+"))) {
            return null
        }

        var pos = 0

        fun peek(): Char? = if (pos < cleaned.length) cleaned[pos] else null

        lateinit var parseExpression: () -> Double
        lateinit var parseTerm: () -> Double
        lateinit var parseFactor: () -> Double

        parseExpression = {
            var value = parseTerm()
            while (peek() == '+' || peek() == '-') {
                val op = cleaned[pos++]
                val right = parseTerm()
                value = if (op == '+') value + right else value - right
            }
            value
        }

        parseTerm = {
            var value = parseFactor()
            while (peek() == '*' || peek() == '/') {
                val op = cleaned[pos++]
                val right = parseFactor()
                if (op == '/') {
                    if (right == 0.0) throw IllegalArgumentException("Division by zero")
                    value /= right
                } else {
                    value *= right
                }
            }
            value
        }

        parseFactor = {
            when (peek()) {
                '+' -> {
                    pos++
                    parseFactor()
                }
                '-' -> {
                    pos++
                    -parseFactor()
                }
                '(' -> {
                    pos++
                    val value = parseExpression()
                    if (peek() != ')') throw IllegalArgumentException("Unmatched paren")
                    pos++
                    value
                }
                else -> {
                    val start = pos
                    var dots = 0
                    while (pos < cleaned.length && ((cleaned[pos] in '0'..'9') || cleaned[pos] == '.')) {
                        if (cleaned[pos] == '.') dots++
                        pos++
                    }
                    if (pos == start || dots > 1) throw IllegalArgumentException("Bad number")
                    cleaned.substring(start, pos).toDouble()
                }
            }
        }

        return try {
            val result = parseExpression()
            if (pos != cleaned.length || result.isNaN() || result.isInfinite()) null
            else ((result * 100.0).roundToLong() / 100.0)
        } catch (_: Throwable) {
            null
        }
    }

    fun formatAmount(amount: Double, currency: String): String {
        val sym = currency.ifBlank { "฿" }
        val absVal = kotlin.math.abs(amount)
        val isWhole = kotlin.math.abs(absVal - absVal.toLong()) < 0.005
        val df = if (isWhole) DecimalFormat("#,##0") else DecimalFormat("#,##0.00")
        val formatted = df.format(absVal)
        return if (amount < 0) "-$sym$formatted" else "$sym$formatted"
    }

    fun formatPlainNumber(amount: Double): String {
        val rounded = (amount * 100.0).roundToLong() / 100.0
        val isWhole = kotlin.math.abs(rounded - rounded.toLong()) < 0.005
        return if (isWhole) rounded.toLong().toString() else DecimalFormat("0.##").format(rounded)
    }
}
