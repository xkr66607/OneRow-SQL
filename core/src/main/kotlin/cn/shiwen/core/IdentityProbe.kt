package cn.shiwen.core

import java.math.BigInteger

private data class Rational(val a: BigInteger, val b: BigInteger = BigInteger.ONE) {
    init {
        if (b.signum() == 0) throw ArithmeticException("分母为零")
        require(a.toString().length <= 96 && b.toString().length <= 96)
    }

    fun combine(op: Char, q: Rational) =
        when (op) {
            '*' -> Rational(a * q.a, b * q.b)
            '/' -> Rational(a * q.b, b * q.a)
            '+' -> Rational(a * q.b + b * q.a, b * q.b)
            else -> Rational(a * q.b - b * q.a, b * q.b)
        }

    fun pow(n: Int): Rational {
        if (n == 0 && a.signum() == 0) throw ArithmeticException("零的零次方")
        return Rational(a.pow(n), b.pow(n))
    }

    fun same(q: Rational) = a * q.b == b * q.a

    fun display(): String {
        val divisor = a.gcd(b) * b.signum().toBigInteger()
        return (a / divisor).toString() + if (b == divisor) "" else "/" + (b / divisor).toString()
    }
}

private typealias Expression = (BigInteger) -> Rational

private class Parser(expr: String) {
    private val t = expr.replace(Regex("""(?<=[0-9)])(?=x|\()"""), "*").replace("x(", "x*(")
    private var at = 0

    private fun peek() = t.getOrNull(at) ?: ' '

    private fun sum(): Expression {
        var value = product()
        while (peek() == '+' || peek() == '-') {
            val left = value
            val op = t[at++]
            val right = product()
            value = { x -> left(x).combine(op, right(x)) }
        }
        return value
    }

    private fun product(): Expression {
        var value = unit()
        while (peek() == '*' || peek() == '/') {
            val left = value
            val op = t[at++]
            val right = unit()
            value = { x -> left(x).combine(op, right(x)) }
        }
        return value
    }

    private fun unit(): Expression {
        val sign = peek()
        if (sign == '-' || sign == '+') at++
        val base: Expression
        when (peek()) {
            '(' -> {
                at++
                base = sum()
                require(peek() == ')')
                at++
            }
            'x' -> {
                at++
                base = { x -> Rational(x) }
            }
            else -> {
                val raw =
                    requireNotNull(Regex("""^\d{1,8}(?:\.\d{1,5})?""").find(t.substring(at))).value
                at += raw.length
                val r =
                    Rational(
                        raw.replace(".", "").toBigInteger(),
                        BigInteger.TEN.pow(raw.substringAfter('.', "").length),
                    )
                base = { r }
            }
        }
        val power =
            if (peek() == '^') {
                at++
                require(peek() in '0'..'6')
                t[at++] - '0'
            } else 1
        return { x ->
            val v = base(x).pow(power)
            if (sign == '-') Rational(-v.a, v.b) else v
        }
    }

    fun parse(): Expression {
        val run = sum()
        require(at == t.length)
        return run
    }
}

data class ProbeResult(val title: String, val detail: String)

object IdentityProbe {
    private val error = ProbeResult("暂不能检验", "请输入一行等式，只用整数、小数、x、括号、+ − × ÷ 和 0 到 6 次幂。每个分母用括号标清。")

    private fun read(f: Expression, x: BigInteger) =
        try {
            f(x)
        } catch (_: ArithmeticException) {
            null
        }

    fun inspect(raw: String): ProbeResult {
        if (raw.length > 100) return error
        val input =
            Handbook.nfkc(raw.replace("²", "^2").replace("³", "^3"))
                .lowercase()
                .replace("×", "*")
                .replace("·", "*")
                .replace("÷", "/")
        if (input.length > 100 || Regex("""\d\s+\d""").containsMatchIn(input)) return error
        val sides = input.replace(Regex("""\s"""), "").split("=")
        if (sides.size != 2) return error
        return try {
            val (l, r) = sides.map { Parser(it).parse() }
            val variable = 'x' in input
            var hole = ""
            var miss = ""
            var count = 0
            for (n in if (variable) listOf(0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5) else listOf(0)) {
                val a = read(l, n.toBigInteger())
                val b = read(r, n.toBigInteger())
                val where = if (variable) "代入 x = $n，" else ""
                if (a == null || b == null) {
                    if (hole.isEmpty())
                        hole =
                            where +
                                (if (a == null && b == null) "两边"
                                else if (a == null) "左边" else "右边") +
                                "无定义。"
                    continue
                }
                count++
                if (!a.same(b) && miss.isEmpty())
                    miss = where + "左边为 " + a.display() + "，右边为 " + b.display() + "。"
            }
            when {
                miss.isNotEmpty() -> ProbeResult(if (variable) "找到一处不相等" else "计算不相等", miss + hole)
                hole.isNotEmpty() -> ProbeResult("先限定取值范围", hole + "请核对原式的限制，不要把这一步当作恒等证明。")
                !variable -> ProbeResult("这一步数值相等", "两边都等于 " + l(BigInteger.ZERO).display() + "。")
                else -> ProbeResult("本次试算未见差异", "检查了 $count 个整数。有限次试算不能证明恒等，也没有排除其他取值无定义。")
            }
        } catch (_: IllegalArgumentException) {
            error
        }
    }
}
