package com.secura.unitcalc.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.*

/**
 * Unitto-inspired safe recursive-descent scientific expression engine.
 * Supports trig (DEG/RAD), inverse/hyperbolic functions, factorials,
 * implicit multiplication, simple fractions, and Indian/Western/Space grouping.
 */
object MathEngine {

    enum class AngleMode { DEG, RAD }
    enum class GroupingMode { WESTERN, INDIAN, SPACE, NONE }

    sealed class EvalResult {
        data class Success(val value: Double, val fraction: String?) : EvalResult()
        data class Failure(val error: String) : EvalResult()
    }

    private sealed class Token {
        data class Num(val value: Double) : Token()
        data class Const(val name: String) : Token()
        data class Func(val name: String) : Token()
        data class Op(val ch: Char) : Token()
    }

    private val FUNCTIONS = setOf(
        "sin", "cos", "tan",
        "asin", "acos", "atan",
        "sinh", "cosh", "tanh",
        "sqrt", "cbrt", "ln", "log",
        "abs", "exp", "floor", "ceil", "round"
    )

    fun factorial(n: Double): Double {
        if (!n.isFinite() || n < 0 || floor(n) != n) {
            throw IllegalArgumentException("Factorial requires non-negative integer")
        }
        if (n > 170) throw IllegalArgumentException("Overflow")
        var acc = 1.0
        for (i in 2..n.toInt()) acc *= i
        return acc
    }

    private fun tokenize(raw: String): List<Token> {
        val s = raw.replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("√", "sqrt")
            .replace(",", "")
            .replace(" ", "")

        val rawTokens = mutableListOf<Token>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch.isDigit() || ch == '.' -> {
                    val sb = StringBuilder()
                    var dots = 0
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) {
                        if (s[i] == '.') dots++
                        if (dots > 1) throw IllegalArgumentException("Invalid number")
                        sb.append(s[i++])
                    }
                    if (i < s.length && (s[i] == 'e' || s[i] == 'E') &&
                        i + 1 < s.length && (s[i + 1].isDigit() || s[i + 1] == '+' || s[i + 1] == '-')
                    ) {
                        sb.append(s[i++])
                        if (s[i] == '+' || s[i] == '-') sb.append(s[i++])
                        while (i < s.length && s[i].isDigit()) sb.append(s[i++])
                    }
                    rawTokens.add(Token.Num(sb.toString().toDouble()))
                }

                ch == 'π' -> {
                    rawTokens.add(Token.Const("π"))
                    i++
                }

                ch.isLetter() -> {
                    val sb = StringBuilder()
                    while (i < s.length && s[i].isLetter()) sb.append(s[i++])
                    val lower = sb.toString().lowercase()
                    when {
                        lower in FUNCTIONS -> rawTokens.add(Token.Func(lower))
                        lower == "pi" || lower == "e" -> rawTokens.add(Token.Const(lower))
                        else -> throw IllegalArgumentException("Unknown symbol: $lower")
                    }
                }

                ch in "+-*/^()%!" -> {
                    rawTokens.add(Token.Op(ch))
                    i++
                }

                else -> throw IllegalArgumentException("Unexpected char: $ch")
            }
        }

        val expanded = mutableListOf<Token>()
        for (curr in rawTokens) {
            val prev = expanded.lastOrNull()
            if (prev != null) {
                val prevEnds = prev is Token.Num || prev is Token.Const ||
                    (prev is Token.Op && (prev.ch == ')' || prev.ch == '!' || prev.ch == '%'))
                val currStarts = curr is Token.Num || curr is Token.Const || curr is Token.Func ||
                    (curr is Token.Op && curr.ch == '(')
                if (prevEnds && currStarts) expanded.add(Token.Op('*'))
            }
            expanded.add(curr)
        }
        return expanded
    }

    fun evaluate(raw: String, angleMode: AngleMode = AngleMode.DEG, autoCloseParens: Boolean = true): EvalResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return EvalResult.Failure("")
        var expr = trimmed
        if (autoCloseParens) {
            val openCount = expr.count { it == '(' } - expr.count { it == ')' }
            if (openCount > 0) expr += ")".repeat(openCount)
        }

        return try {
            val tokens = tokenize(expr)
            if (tokens.isEmpty()) return EvalResult.Failure("")
            var pos = 0

            fun peek(): Token? = tokens.getOrNull(pos)
            fun consume(): Token = tokens[pos++]

            lateinit var parseExpr: () -> Double
            lateinit var parseUnary: () -> Double

            fun parsePrimary(): Double {
                return when (val tok = peek()) {
                    null -> throw IllegalArgumentException("Incomplete expression")
                    is Token.Num -> { consume(); tok.value }
                    is Token.Const -> {
                        consume()
                        if (tok.name == "e") E else PI
                    }
                    is Token.Func -> {
                        val fn = (consume() as Token.Func).name
                        val arg = if ((peek() as? Token.Op)?.ch == '(') {
                            consume()
                            val inner = parseExpr()
                            if ((peek() as? Token.Op)?.ch != ')') throw IllegalArgumentException("Missing ')'")
                            consume()
                            inner
                        } else {
                            parseUnary()
                        }
                        applyFunc(fn, arg, angleMode)
                    }
                    is Token.Op -> {
                        if (tok.ch == '(') {
                            consume()
                            val inner = parseExpr()
                            if ((peek() as? Token.Op)?.ch != ')') throw IllegalArgumentException("Missing ')'")
                            consume()
                            inner
                        } else {
                            throw IllegalArgumentException("Syntax error")
                        }
                    }
                }
            }

            fun parsePostfix(): Double {
                var value = parsePrimary()
                while (true) {
                    val op = (peek() as? Token.Op)?.ch
                    if (op == '!') {
                        consume()
                        value = factorial(value)
                    } else if (op == '%') {
                        consume()
                        value /= 100.0
                    } else break
                }
                return value
            }

            parseUnary = {
                val op = (peek() as? Token.Op)?.ch
                if (op == '+' || op == '-') {
                    consume()
                    val v = parseUnary()
                    if (op == '-') -v else v
                } else {
                    parsePostfix()
                }
            }

            fun parsePower(): Double {
                val base = parseUnary()
                if ((peek() as? Token.Op)?.ch == '^') {
                    consume()
                    return base.pow(parsePower())
                }
                return base
            }

            fun parseTerm(): Double {
                var left = parsePower()
                while (true) {
                    val op = (peek() as? Token.Op)?.ch
                    if (op == '*' || op == '/') {
                        consume()
                        val right = parsePower()
                        if (op == '/') {
                            if (right == 0.0) throw IllegalArgumentException("Division by zero")
                            left /= right
                        } else {
                            left *= right
                        }
                    } else break
                }
                return left
            }

            parseExpr = {
                var left = parseTerm()
                while (true) {
                    val op = (peek() as? Token.Op)?.ch
                    if (op == '+' || op == '-') {
                        consume()
                        val right = parseTerm()
                        left = if (op == '+') left + right else left - right
                    } else break
                }
                left
            }

            val result = parseExpr()
            if (pos < tokens.size) throw IllegalArgumentException("Unexpected token")
            if (!result.isFinite()) throw IllegalArgumentException("Math error")

            val clean = if (abs(result) < 1e-13) 0.0 else {
                BigDecimal.valueOf(result).round(java.math.MathContext(14)).toDouble()
            }
            EvalResult.Success(clean, toSimpleFraction(clean))
        } catch (e: Exception) {
            EvalResult.Failure(e.message ?: "Error")
        }
    }

    private fun applyFunc(fn: String, arg: Double, angleMode: AngleMode): Double {
        val isDeg = angleMode == AngleMode.DEG
        fun toRad(d: Double) = Math.toRadians(d)
        fun fromRad(r: Double) = Math.toDegrees(r)
        return when (fn) {
            "sin" -> sin(if (isDeg) toRad(arg) else arg)
            "cos" -> cos(if (isDeg) toRad(arg) else arg)
            "tan" -> {
                if (isDeg && abs(((arg % 180.0) + 180.0) % 180.0 - 90.0) < 1e-12) {
                    throw IllegalArgumentException("Undefined")
                }
                tan(if (isDeg) toRad(arg) else arg)
            }
            "asin" -> {
                if (arg !in -1.0..1.0) throw IllegalArgumentException("Domain error")
                asin(arg).let { if (isDeg) fromRad(it) else it }
            }
            "acos" -> {
                if (arg !in -1.0..1.0) throw IllegalArgumentException("Domain error")
                acos(arg).let { if (isDeg) fromRad(it) else it }
            }
            "atan" -> atan(arg).let { if (isDeg) fromRad(it) else it }
            "sinh" -> sinh(arg)
            "cosh" -> cosh(arg)
            "tanh" -> tanh(arg)
            "sqrt" -> if (arg < 0) throw IllegalArgumentException("Domain error") else sqrt(arg)
            "cbrt" -> cbrt(arg)
            "ln" -> if (arg <= 0) throw IllegalArgumentException("Domain error") else ln(arg)
            "log" -> if (arg <= 0) throw IllegalArgumentException("Domain error") else log10(arg)
            "abs" -> abs(arg)
            "exp" -> exp(arg)
            "floor" -> floor(arg)
            "ceil" -> ceil(arg)
            "round" -> round(arg)
            else -> throw IllegalArgumentException("Unsupported function")
        }
    }

    fun toSimpleFraction(value: Double, maxDenom: Long = 10_000): String? {
        if (!value.isFinite() || floor(value) == value || abs(value) > 10_000) return null
        val sign = if (value < 0) -1 else 1
        val x = abs(value)
        var h1 = 1L; var h2 = 0L
        var k1 = 0L; var k2 = 1L
        var b = x
        repeat(18) {
            val a = floor(b).toLong()
            val auxH = a * h1 + h2
            val auxK = a * k1 + k2
            if (auxK > maxDenom) return@repeat
            h2 = h1; h1 = auxH
            k2 = k1; k1 = auxK
            if (abs(x - h1.toDouble() / k1) < 1e-10) return@repeat
            val rem = b - a
            if (rem < 1e-12) return@repeat
            b = 1.0 / rem
        }
        if (k1 <= 1 || abs(x - h1.toDouble() / k1) > 1e-9) return null
        return "${if (sign < 0) "-" else ""}$h1/$k1"
    }

    fun formatNumber(value: Double, grouping: GroupingMode = GroupingMode.WESTERN, precision: Int = 10): String {
        if (!value.isFinite()) return "Error"
        if (value == 0.0) return "0"
        val absVal = abs(value)
        if (absVal >= 1e12 || (absVal > 0 && absVal < 1e-8)) {
            return "%.${minOf(precision, 8)}e".format(value).replace(Regex("\\.?0+e"), "e")
        }
        val bd = BigDecimal.valueOf(value).setScale(precision, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = bd.toPlainString()
        val parts = plain.split(".")
        val sign = if (parts[0].startsWith("-")) "-" else ""
        val digits = parts[0].removePrefix("-")
        val grouped = when (grouping) {
            GroupingMode.INDIAN -> {
                if (digits.length <= 3) digits
                else {
                    val last3 = digits.takeLast(3)
                    val rest = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
                    "$rest,$last3"
                }
            }
            GroupingMode.SPACE -> digits.reversed().chunked(3).joinToString(" ").reversed()
            GroupingMode.WESTERN -> digits.reversed().chunked(3).joinToString(",").reversed()
            GroupingMode.NONE -> digits
        }
        return if (parts.size > 1) "$sign$grouped.${parts[1]}" else "$sign$grouped"
    }
}
