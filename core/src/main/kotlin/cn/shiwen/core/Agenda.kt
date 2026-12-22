package cn.shiwen.core

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data class Basis(
    val type: String = "文字",
    val body: String = "",
    val from: String = "",
    val version: String = "",
    val at: Long = now(),
)

@Serializable
data class Previous(
    val date: String,
    val time: String,
    val place: String,
    val title: String,
    val at: Long,
)

@Serializable data class SmallStep(val name: String, val done: Boolean = false)

@Serializable
data class Todo(
    val title: String,
    val course: String,
    val kind: String,
    val date: String,
    val time: String = "",
    val place: String = "",
    val person: String = "",
    val minutes: Int = 30,
    val prereq: String = "",
    val series: String = "",
    val basis: List<Basis>,
    val id: String = uid(),
    val history: List<Previous> = emptyList(),
    val parts: List<SmallStep> = emptyList(),
    val done: Long = 0,
    val closed: Boolean = false,
    val alert: Boolean = true,
    val quiet: Long = 0,
    val updated: Long = now(),
) {
    init {
        require(
            title.isNotBlank() &&
                course.isNotBlank() &&
                minutes in 1..1440 &&
                Agenda.validDay(date) &&
                Agenda.validClock(time),
        )
        require(basis.size in 1..40 && history.size <= 120 && parts.size <= 60)
    }

    fun describe() = date + " " + Agenda.weekday(date) + " " + time.ifBlank { "全天" }

    fun due(zone: ZoneId = ZoneId.systemDefault()) =
        LocalDate.parse(date)
            .atTime(LocalTime.parse(time.ifEmpty { "23:59" }))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    fun edit() = NoticeItem(title, kind, date, time, place, person, minutes.toString())

    fun revise(x: NoticeItem, at: Long = now()): Todo {
        require(x.valid())
        val changed =
            copy(
                title = x.title.trim(),
                date = x.date,
                time = x.time,
                place = x.place,
                minutes = x.minutes.toInt(),
                person = x.person,
            )
        if (changed == this) return this
        return changed.copy(
            quiet = 0,
            updated = at,
            history = (listOf(Previous(date, time, place, title, at)) + history).take(120),
        )
    }
}

@Serializable
data class ClockRun(
    val target: String,
    val length: Long,
    val started: Long = now(),
    val spent: Long = 0,
    val note: String = "",
    val id: String = uid(),
) {
    init {
        require(length in 60000..10800000 && spent in 0..length && target.isNotBlank())
    }

    fun elapsed(t: Long = now()) =
        minOf(length, spent + if (started > 0) maxOf(0, t - started) else 0)

    fun pause(t: Long = now()) = copy(started = 0, spent = elapsed(t))
}

@Serializable
data class SessionLog(
    val id: String,
    val at: Long,
    val target: String,
    val spent: Long,
    val result: String,
    val onTrack: Boolean,
)

@Serializable
data class Term(
    val tasks: List<Todo> = emptyList(),
    val blocked: List<String> = emptyList(),
    val focus: ClockRun? = null,
    val memory: Boolean = false,
    val sessions: List<SessionLog> = emptyList(),
    val nag: Boolean = true,
    val alarms: Boolean = true,
    val hush: String = "",
    val draft: String = "",
    val course: String = "",
    val effective: List<EffectiveRule> = emptyList(),
) {
    init {
        require(effective.size <= 48 && effective.distinctBy { it.id }.size == effective.size)
    }

    fun set(x: Todo) = copy(tasks = listOf(x) + tasks.filterNot { it.id == x.id })

    fun remove(id: String) =
        copy(
            tasks =
                tasks
                    .filterNot { it.id == id }
                    .map { if (it.prereq == id) it.copy(prereq = "") else it },
            blocked = (blocked + id).distinct(),
        )

    fun ordered() =
        tasks
            .filter { !it.closed && it.done == 0L }
            .sortedWith(
                compareBy<Todo> { it.date }
                    .thenBy { it.time.ifEmpty { "23:59" } }
                    .thenBy { it.updated },
            )

    fun alarms(t: Long = now(), today: String = LocalDate.now().toString()) =
        if (!alarms || hush == today) emptyList()
        else ordered().filter { it.alert && t >= it.quiet && it.due() <= t + 86400000 }

    fun finish(onTrack: Boolean, t: Long = now()): Term {
        val f = focus ?: return this
        val row = SessionLog(f.id, t, f.target, f.elapsed(t), f.note, onTrack)
        return copy(
            focus = null,
            sessions =
                if (memory && row.spent > 0) (listOf(row) + sessions).take(1000) else sessions,
        )
    }

    fun choices(course: String, c: NoticeItem) = tasks.filter {
        !it.closed && it.kind == c.kind && Agenda.key(it.course) == Agenda.key(course)
    }

    fun suggest(
        body: String,
        course: String,
        today: String = LocalDate.now().toString(),
    ): List<NoticeItem> {
        return Agenda.proposals(body, today)
            .filterNot { Agenda.unchanged(it.raw) }
            .mapIndexed { i, r ->
                val names =
                    choices(course, r).filter { Agenda.key(it.title) == Agenda.key(r.title) }
                val onDate = names.filter { it.date == r.date }
                val one =
                    if (r.repeat != "1") null
                    else if (onDate.isEmpty()) names.singleOrNull() else onDate.singleOrNull()
                val keepTime =
                    !one?.time.isNullOrEmpty() &&
                        r.time.isEmpty() &&
                        Regex("提前至|提前到|改到|改至|延期至|推迟到").containsMatchIn(r.raw) &&
                        !Regex("全天|取消时刻").containsMatchIn(r.raw)
                r.copy(
                    update = one?.id.orEmpty(),
                    link = i > 0 && r.kind == "展示",
                    minutes = one?.minutes?.toString() ?: r.minutes,
                    place = r.place.ifBlank { one?.place.orEmpty() },
                    person = r.person.ifBlank { one?.person.orEmpty() },
                    time = if (keepTime) requireNotNull(one).time else r.time,
                    reason = if (keepTime) r.reason.replace("暂按全天", "沿用原时刻，请核对") else r.reason,
                )
            }
    }

    fun conflicts(x: NoticeItem, id: String = ""): List<Todo> {
        if (!Agenda.validDay(x.date) || x.time == "" || !Agenda.validClock(x.time))
            return emptyList()
        val at =
            LocalDate.parse(x.date)
                .atTime(LocalTime.parse(x.time))
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        val end = at + (x.minutes.toLongOrNull() ?: 0L) * 60000L
        return tasks.filter { t ->
            !t.closed &&
                t.done == 0L &&
                t.id != id &&
                t.time != "" &&
                t.due() < end &&
                at < t.due() + t.minutes * 60000
        }
    }

    fun reschedule(id: String, y: NoticeItem, whole: Boolean, at: Long = now()): Term {
        val x = tasks.first { it.id == id }
        val moved = x.revise(y, at)
        if (!whole || x.series.isEmpty()) return set(moved)
        val shift = LocalDate.parse(y.date).toEpochDay() - LocalDate.parse(x.date).toEpochDay()
        return copy(
            tasks =
                tasks.map { v ->
                    when {
                        v.id == x.id -> moved
                        v.series != x.series || v.done != 0L || v.date < x.date || v.closed -> v
                        else ->
                            v.revise(
                                v.edit()
                                    .copy(
                                        date = LocalDate.parse(v.date).plusDays(shift).toString(),
                                        time = y.time,
                                        place = y.place,
                                        minutes = y.minutes,
                                    ),
                                at,
                            )
                    }
                },
        )
    }

    fun accept(
        course: String,
        rows: List<NoticeItem>,
        source: Basis = Basis(),
        at: Long = now(),
    ): Accepted {
        val chosen = rows.filter { it.checked }
        require(chosen.isNotEmpty() && Agenda.key(course).isNotEmpty())
        var out = this
        var prior = ""
        var added = 0
        var merged = 0
        var changed = 0
        val touched = mutableSetOf<String>()
        chosen.forEach { r ->
            require(r.valid() && (r.repeat == "1" || r.update.isBlank()))
            val series = if (r.repeat.toInt() > 1) uid() else ""
            repeat(r.repeat.toInt()) { i ->
                val date = LocalDate.parse(r.date).plusWeeks(i.toLong()).toString()
                val exact =
                    out.choices(course, r).find {
                        Agenda.key(it.title) == Agenda.key(r.title) &&
                            it.date == date &&
                            it.time == r.time
                    }
                val old =
                    if (r.update.isNotBlank()) out.choices(course, r).single { it.id == r.update }
                    else exact
                require(exact == null || old?.id == exact.id)
                val id = old?.id ?: uid()
                require(touched.add(id) || r.update.isBlank())
                val evidence = source.copy(body = if (source.from.isBlank()) r.raw else "", at = at)
                val task =
                    if (old == null) {
                        added++
                        Todo(
                            r.title.trim(),
                            course.trim(),
                            r.kind,
                            date,
                            r.time,
                            r.place,
                            r.person,
                            r.minutes.toInt(),
                            if (r.link && prior != id) prior else "",
                            series,
                            listOf(evidence),
                            id,
                            updated = at,
                        )
                    } else {
                        val v =
                            if (r.update.isBlank()) old
                            else
                                old.revise(
                                    r.copy(
                                        date = date,
                                        place = r.place.ifBlank { old.place },
                                        person = r.person.ifBlank { old.person },
                                    ),
                                    at,
                                )
                        if (v == old) merged++ else changed++
                        if (v.basis.any { it.copy(at = at) == evidence }) v
                        else v.copy(updated = at, basis = listOf(evidence) + v.basis)
                    }
                if (task != old) out = out.set(task)
                if (i == 0) prior = id
            }
        }
        val remaining =
            if (source.from.isBlank()) rows.filter { !it.checked }.joinToString("\n") { it.raw }
            else draft
        return Accepted(out.copy(course = course, draft = remaining), added, changed, merged)
    }
}

data class Accepted(val term: Term, val added: Int, val changed: Int, val merged: Int) {
    val summary
        get() = "新增 $added 项 · 合并 $merged 项 · 变更 $changed 项"
}

data class NoticeItem(
    val title: String,
    val kind: String,
    val date: String,
    val time: String,
    val place: String,
    val person: String,
    val minutes: String = "30",
    val repeat: String = "1",
    val raw: String = "",
    val reason: String = "",
    val update: String = "",
    val checked: Boolean = false,
    val link: Boolean = false,
) {
    fun valid() =
        Agenda.key(title).isNotEmpty() &&
            Agenda.validDay(date) &&
            Agenda.validClock(time) &&
            (minutes.toIntOrNull() ?: 0) in 1..1440 &&
            (repeat.toIntOrNull() ?: 0) in 1..20
}

object Agenda {
    val kinds = listOf("展示", "交付", "阅读", "上课", "考试", "其他")

    fun validDay(s: String) =
        s in "2000-01-01".."2100-12-31" && runCatching { LocalDate.parse(s) }.isSuccess

    fun validClock(s: String) =
        s == "" || s.length == 5 && runCatching { LocalTime.parse(s) }.isSuccess

    fun weekday(s: String) =
        if (validDay(s)) "周" + "一二三四五六日"[LocalDate.parse(s).dayOfWeek.value - 1] else ""

    fun key(s: String) = Handbook.nfkc(s).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private val rules =
        listOf(
                "展示|答辩|汇报|演示|路演|报告会|讲评",
                "提交|上交|交付|截止|交稿|交|发送|上传|作业|交到",
                "复习|阅读|预习|读|看书",
                "考试|测验|开考|小测",
                "课程|上课|调课|研讨|讲座|实验课|补课",
            )
            .map { Regex(it) }

    private fun kind(x: String) =
        kinds.getOrNull(rules.indexOfFirst { it.containsMatchIn(x) }) ?: "其他"

    private val absolute = Regex("""(?:(20\d{2}|2100)[年./-])?(\d{1,2})[月./-](\d{1,2})(?:日|号)?""")
    private val relative = Regex("""(今天|今日|明天|明日|后天|大后天|今晚|明晚|后晚)""")
    private val week = Regex("""(每|这|本|下下|下)?(?:周|星期|礼拜)([一二三四五六日天1-7])""")
    private val atTime =
        Regex("""(凌晨|早晨|上午|早上|中午|下午|傍晚|晚上|晚|夜间)?\s*(\d{1,2})(?::(\d{1,2})|[时点](半|[0-9]{1,2}分?)?)""")
    private val location = Regex("""(?:地点[:：]?|在|@)\s*([^\s，。、,;；]{1,35})""")
    private val who = Regex("""(?:负责人|分工|由)[:：]?\s*([^\s，。、,;；]{1,22})""")

    private fun item(raw: String, today: LocalDate, after: String): NoticeItem {
        val x = Handbook.nfkc(raw).trim()
        val abs = absolute.find(x)?.groupValues
        val day = relative.find(x)?.value
        val dow = week.find(x)?.groupValues
        val hour = atTime.find(x)?.groupValues
        val reasons = mutableListOf<String>()
        var date = ""
        var time = ""
        when {
            abs != null -> {
                val maybe =
                    abs[1].ifEmpty { today.year.toString() } +
                        "-" +
                        abs[2].padStart(2, '0') +
                        "-" +
                        abs[3].padStart(2, '0')
                if (validDay(maybe)) date = maybe
                if (abs[1] == "") reasons += "按当年推算"
            }
            day != null ->
                date =
                    today
                        .plusDays(
                            when (day.first()) {
                                '大' -> 3L
                                '后' -> 2L
                                '明' -> 1L
                                else -> 0L
                            },
                        )
                        .toString()
            dow != null -> {
                val num = dow[2].toIntOrNull() ?: " 一二三四五六日天".indexOf(dow[2])
                val diff = minOf(7, num) - today.dayOfWeek.value
                val extra =
                    when (dow[1]) {
                        "下下" -> 14
                        "下" -> 7
                        "这",
                        "本" -> 0
                        else -> if (diff < 0) 7 else 0
                    }
                var next = today.plusDays((diff + extra).toLong())
                if (
                    dow[1] == "" &&
                        after != "" &&
                        next.toString() < after &&
                        next.plusWeeks(1).toString() >= after
                ) {
                    next = next.plusWeeks(1)
                    reasons += "按上一步之后推算"
                }
                date = next.toString()
                reasons += "请核对周次"
            }
        }
        if (hour != null) {
            var h = hour[2].toInt()
            val part = hour[1].ifEmpty { if (Regex("今晚|明晚|后晚").containsMatchIn(x)) "晚" else "" }
            if (
                (part in listOf("下午", "傍晚", "晚上", "晚", "夜间") && h < 12) ||
                    (part == "中午" && h in 1..6)
            )
                h += 12
            if (part == "凌晨" && h == 12) h = 0
            val m =
                if (hour[4] == "半") 30 else (hour[3] + hour[4].removeSuffix("分")).toIntOrNull() ?: 0
            if (h < 24 && m < 60) time = "%02d:%02d".format(Locale.ROOT, h, m)
            if (part.isEmpty() && h in 1..11 && hour[3] == "" && !hour[2].startsWith('0'))
                reasons += "请核对上下午"
        }
        when {
            date == "" -> reasons += "补充或修正日期"
            date < today.toString() -> reasons += "已早于今天"
        }
        if (time == "") reasons += "暂按全天"
        if (Regex("UTC|GMT|[美英日]国时间|时区|北京时间", RegexOption.IGNORE_CASE).containsMatchIn(x))
            reasons += "按设备时区保存，需自行换算"
        val title =
            listOf(absolute, relative, week, atTime, location, who)
                .fold(x) { v, pattern -> pattern.replaceFirst(v, "") }
                .replace(Regex("每周|改至|延期至|提前至|提前到|更改为|延到|改到|推迟到|调整为|改为"), "")
                .replace(Regex("前交(?=.)"), "交")
                .trim { it.isWhitespace() || it == ',' || it == ':' }
                .ifBlank { kind(x).takeUnless { it == "其他" }.orEmpty() }
        return NoticeItem(
            title.take(140),
            kind(x),
            date,
            time,
            location.find(x)?.groupValues?.get(1).orEmpty(),
            who.find(x)?.groupValues?.get(1).orEmpty(),
            repeat = if ("每周" in x || dow?.get(1) == "每") "4" else "1",
            raw = raw,
            reason = reasons.joinToString(" · "),
        )
    }

    fun unchanged(raw: String) =
        Regex("(?:不变|照旧|维持原安排|按原计划|保持原定)(?:[！!。.]|$)").containsMatchIn(raw.trim()) &&
            !Regex("提前|延期|调至|改至|改到|改为|推迟").containsMatchIn(raw)

    fun proposals(body: String, today: String): List<NoticeItem> {
        require(validDay(today) && body.length <= 5000)
        val base = LocalDate.parse(today)
        val rows = mutableListOf<NoticeItem>()
        body
            .split(Regex("""[\n。；;、，,]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { part ->
                require(part.length <= 700)
                val prev = rows.lastOrNull()
                val next = item(part, base, prev?.date.orEmpty())
                if (
                    prev != null &&
                        next.date == "" &&
                        next.kind == "其他" &&
                        prev.raw.length + part.length < 700 &&
                        (Regex("^(地点|在|负责人|分工|由|@)").containsMatchIn(part) || next.time != "")
                ) {
                    rows[rows.lastIndex] = item(prev.raw + "，" + part, base, prev.date)
                } else rows += next
            }
        require(rows.size <= 24)
        return rows
    }

    private val stamp =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

    private fun utc(ms: Long) = stamp.format(Instant.ofEpochMilli(ms))

    private fun esc(s: String) =
        s.replace("\\", "\\\\")
            .replace(Regex("""\r\n|\n|\r"""), "\\n")
            .replace(";", "\\;")
            .replace(",", "\\,")

    private fun fold(line: String): String = buildString {
        var n = 0
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val s = String(Character.toChars(cp))
            val count = s.encodeToByteArray().size
            if (n + count > 75) {
                append("\r\n ")
                n = 1
            }
            append(s)
            i += s.length
            n += count
        }
    }

    fun calendar(t: Term, zone: ZoneId = ZoneId.systemDefault()): String {
        val list =
            mutableListOf(
                "BEGIN:VCALENDAR",
                "VERSION:2.0",
                "PRODID:-//Shiwen//Study calendar//ZH",
                "CALSCALE:GREGORIAN",
            )
        for (x in t.ordered()) {
            list +=
                listOf(
                    "BEGIN:VEVENT",
                    "UID:" + x.id + "@shiwen.local",
                    "DTSTAMP:" + utc(x.updated),
                    "SEQUENCE:" + x.history.size,
                    "SUMMARY:" + esc(x.course + " · " + x.title),
                    "LOCATION:" + esc(x.place),
                )
            if (x.time != "") {
                val start = x.due(zone)
                list += listOf("DTSTART:" + utc(start), "DTEND:" + utc(start + x.minutes * 60000))
            } else
                list +=
                    listOf(
                        "DTSTART;VALUE=DATE:" + x.date.replace("-", ""),
                        "DTEND;VALUE=DATE:" +
                            LocalDate.parse(x.date).plusDays(1).toString().replace("-", ""),
                    )
            list += "END:VEVENT"
        }
        list += "END:VCALENDAR"
        return list.joinToString("\r\n", postfix = "\r\n") { fold(it) }
    }
}
