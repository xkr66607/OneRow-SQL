package cn.shiwen.core

import java.text.Normalizer

/** Keep the preflight in sync with server/learning/evidence.mjs. A guess is not evidence. */
object EvidenceGap {
    const val message = "缺少实际金额。下标、期次和循环次数不能当作金额。请选入带金额和单位的原句，或改问计算方法。"
    private val asks =
        Regex(
            """(?:多少|几)(?:万|亿)?(?:元|块(?:钱)?|角钱|毛钱|分钱|美元|人民币)|多少钱|(?:总价|金额|价钱|费用|车费|运费|单价|花费|开销|总共花[了费]?|一共花[了费]?|相差|贵了|便宜了)(?:是|为|有|大概|约|差|了){0,2}多少""",
        )
    private val method =
        Regex(
            """如何|怎样|怎么|表达式|公式|写[出个段]|编程|伪代码|算法|哪些数据|哪些条件|缺少|还[需缺]|能否|能算|可否|是否|可不可以|有没有|为什么|为何|意思|翻译|提问|举例|需要什么""",
        )
    private val explicit =
        Regex(
            """(?:[¥$￥]\s*[0-9零〇一二两三四五六七八九十百千]|[0-9零〇一二两三四五六七八九十百千](?:万|亿)?\s*(?:元|块钱|美元|角钱|毛钱|分钱|人民币)|免费|免单|不收[取费]|无偿|半价|[0-9]\s*折)""",
        )
    private val quantityOnly =
        Regex(
            """定积分|导数|正半轴|负半轴|三角形|件数|册数|个数|身高|速度|速度计|角度|摄氏度|温度|海拔|位移|路程|数量|距离|米每秒|千克|公斤|公里|小时|分钟|人数|人数占比|每小时|百分比""",
        )
    private val cash =
        Regex(
            """单价|总价|[¥$￥]|[价费款钱]|售价|金额|应付|实付|合计|元(?:钱|[/每])|人民币|支付|成本|支出|收入|折扣|余额|工资|薪水|时薪|报酬|price|fare|cost|paid|cny|rmb|usd""",
            RegexOption.IGNORE_CASE,
        )
    private val structural =
        Regex(
            """(?:\bfor\s*\([^()]*\)|\[\s*\d+\s*\]|(?:^|[^\w])(?:int|long|double|float)?\s*[a-z_]\w*\s*=\s*0(?![\d.])|(?:第|共|每|过去|前|后)?\s*\d+\s*(?:个)?(?:周|星期|年|月|日|天|次|轮|项|笔|期|行|列|组|个|号|页|时|分秒|分钟|秒|学期)|第\s*\d+|[Ss]\d+\b)""",
            RegexOption.IGNORE_CASE,
        )
    private val possible =
        Regex(
            """[0-9]|[一二两三四五六七八九十百千][百千万亿]|(?:是|为|花|付|价|[、,=])\s*[零〇一二两三四五六七八九十](?![周月天日轮次项年笔期个])""",
        )

    fun missingAmount(request: Request): Boolean {
        if (request.mode !in setOf("diagnose", "explain", "hint", "transfer")) return false
        val question = Normalizer.normalize(request.question, Normalizer.Form.NFKC)
        if (!asks.containsMatchIn(question) || method.containsMatchIn(question)) return false
        val source =
            Normalizer.normalize(
                request.sources.joinToString("\n") { it.text },
                Normalizer.Form.NFKC,
            )
        val rest = question.replaceFirst(asks, " ")
        val input = rest + "\n" + source
        if (
            explicit.containsMatchIn(input) ||
                possible.containsMatchIn(rest.replace(structural, " "))
        )
            return false
        return !possible.containsMatchIn(source.replace(structural, " ")) ||
            (quantityOnly.containsMatchIn(source) && !cash.containsMatchIn(source))
    }
}
