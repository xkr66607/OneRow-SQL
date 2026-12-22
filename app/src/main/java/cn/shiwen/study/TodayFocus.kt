package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

internal data class PriorityCard(
    val path: String,
    val title: String,
    val tip: String,
    val at: Long,
    val priority: Int,
    val label: String = "",
    val action: (() -> Unit)? = null,
)

internal fun StudyModel.priorities(s: Shelf, video: VideoLecture?): List<PriorityCard> {
    val active = s.continuePersonal()
    val e = StepChecks.next(s.copy(profile=tutorProfile(s.profile)), today)
    val w = s.workbook
    val study = s.campus
    val date = today.date().toString()
    val pref = w.focus
    val picks = mutableListOf<PriorityCard>()
    fun add(
        path: String,
        title: String,
        tip: String,
        at: Long,
        priority: Int,
        label: String = "",
        action: (() -> Unit)? = null,
    ) {
        if (pref.skip == path && pref.until > date) return
        picks +=
            PriorityCard(
                path,
                title,
                tip,
                at,
                if (path == pref.pinned) 110 else priority,
                label,
                action,
            )
    }
    if (e != null) add("step/" + e.first.id, "先独立试一次", e.first.course, e.second.at, 96)
    val due = catalog.due(study, today)
    val pending = study.session
    when {
        pending != null -> add("solve", pending.title, "继续未交练习", pending.started, 93)
        due.isNotEmpty() -> add("review", "短课隔日复测", "先独立做一道新题", 0, 80)
        else -> {
            val j =
                study.journals.firstNotNullOfOrNull { catalog.topic(it.topic) }
                    ?: catalog.books.firstOrNull { it.id in study.joined }?.lessons?.firstOrNull()
            if (j != null)
                add(
                    "learn/" + j.id,
                    j.title,
                    "互动短课",
                    catalog.journal(study, j).updated,
                    if (study.tasksFirst) 20 else 36,
                )
        }
    }
    val reviews=s.personalDue(today).filter{it.id!=e?.first?.id}
    for(item in reviews)add("test/"+item.id,if(item.protected)"本机疑问" else item.question,
        if(item.draft!=null)"继续作答" else "今天到期 · 先独立试一次",item.touched,
        if(item.id==s.profile.pinned)100 else if(item.draft!=null)85 else 83,
        if(item.draft!=null)"继续作答" else "独立自测"){startTest(item)}
    if (active != null && e?.first?.id != active.id && reviews.none{it.id==active.id}) {
        val t = active.guidance.firstOrNull { it.current(active) }
        val guiding =
            t != null &&
                !t.done &&
                t.tried.isNotBlank() &&
                !active.waitingForCheck &&
                active.draft?.copy(help = Aid.NONE).let { it == null || it == Work() } &&
                active.draftVariant == 0
        val resume = active.draft != null && !active.waitingForCheck
        val route =
            when {
                guiding -> "guide/"
                resume -> "test/"
                else -> "item/"
            }
        add(
            route + active.id,
            if (active.protected) "继续你的保密记录" else active.question,
            if (active.protected) "仅本机" else active.course,
            active.touched,
            when {
                active.id == s.profile.pinned -> 100
                resume -> 85
                guiding -> 72
                else -> 30
            },
        )
    }
    for (d in w.drafts) add(
        "sitting/" + d.id,
        d.name,
        "未交卷 · 做到第 " + (d.index + 1) + " 题",
        d.at,
        92,
        "继续作答",
    ) {
        go(Place.SITTING, d.id)
    }
    for (f in w.follow().filter { !it.paused && it.due <= date }) {
        val c =
            semesters.find { it.id == f.sheet.course && it.version == f.sheet.version } ?: continue
        val l =
            c.chapters.asSequence().flatMap { it.lessons }.find { it.id == f.r.lesson } ?: continue
        add(
            "trial/" + c.id + "~" + l.id,
            l.title,
            c.title + " · " + f.reason,
            f.sheet.at,
            81,
            "独立试一次",
        ) {
            go(Place.TRIAL, c.id, l.id)
        }
    }
    val last = w.sheets.maxByOrNull { it.at }
    if (
        last?.form == "step" && semesters.any { it.id == last.course && it.version == last.version }
    )
        add("marked/" + last.id, last.name, "上一步作答已保存", last.at, 60, "继续推演") {
            go(Place.MARKED, last.id)
        }
    val sections = semesters.associate { c ->
        c.id to (c to c.chapters.flatMap { it.lessons }.associateBy { it.id })
    }
    for (v in w.visits) {
        val (c, lessons) = sections[v.course] ?: continue
        val l = lessons[v.lesson] ?: continue
        if (c.version == v.version)
            add(
                "semester/" + c.id + "~" + l.id,
                l.title,
                c.title + " · 第 " + l.id + " 节",
                v.at,
                if (study.tasksFirst) 28 else 36,
                "继续这节",
            ) {
                go(Place.SEMESTER, c.id, l.id)
            }
    }
    val p =
        s.projects.firstOrNull {
            !it.archived && it.origin?.lookup(s) != null && (it.retrieval?.dueIndex() ?: -1) >= 0
        } ?: s.projects.firstOrNull { !it.archived }
    if (p != null)
        add(
            "project/" + p.id,
            "学习项目",
            p.kind.label,
            p.updated,
            if ((p.retrieval?.dueIndex() ?: -1) >= 0) 82 else 31,
        )
    s.booklets
        .firstOrNull { !it.done }
        ?.let { b ->
            add("paper/" + b.id, b.name, "做到第 " + (b.index + 1) + " 题", b.updated, 75, "继续作答") {
                go(Place.BOOKLET, b.id)
            }
        }
    s.labs.forEachIndexed { index, lab ->
        val exp = lab.experiment
        val pos = exp?.pendingLab(today) ?: -1
        if (exp != null && pos >= 0 && exp.validSource(s)) {
            val label = if (exp.history[pos].check?.opened == null) "独立试一次" else "接着做"
            add("lab/" + lab.id, "只换一个条件", "实验换题 · 第 " + (pos + 1) + " 轮", lab.updated, 97, label) {
                go(Place.LAB, lab.id)
            }
        } else if (index == 0) {
            add("lab/" + lab.id, lab.name, "上一次实验", lab.updated, 20, "继续实验") { go(Place.LAB, lab.id) }
        }
    }
    s.notes.firstOrNull()?.let { n ->
        handbook.chapters[n.unit]?.let { u ->
            add("reading/" + u.id, u.topic, "讲义", n.at, 20, "继续阅读") { go(Place.READING, u.id) }
        }
    }
    if (video != null) {
        val mark = video.marks.lastOrNull()
        add(
            "video/" + video.id,
            "这节课标了 " + video.marks.size + " 处",
            video.title,
            video.created,
            if (day(video.created) == today) 62 else 23,
            "回看标记",
        ) {
            go(Route(Place.LIVE, video.id, "video-review", incoming = mark?.id.orEmpty()))
        }
    }
    return picks
        .distinctBy { it.path }
        .sortedWith(compareByDescending<PriorityCard> { it.priority }.thenByDescending { it.at })
}

@Composable
internal fun FocusHeading(vm: StudyModel, s: Shelf, cards: List<PriorityCard>) {
    val f = s.workbook.focus
    var dialog by rememberSaveable { mutableStateOf(false) }
    fun update(pref: BookFocus) {
        vm.job {
            workbook { it.copy(focus = pref) }
            dialog = false
        }
    }
    val card = cards.firstOrNull()
    val hidden = f.skip.isNotEmpty() && f.until > vm.today.date().toString()
    if (card == null) {
        if (hidden) Link("恢复今天收起的任务") { update(f.copy(skip = "", until = "")) }
        return
    }
    val pinned = f.pinned == card.path
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Caption(
            (if (pinned) "已置顶" else "接下来") + "  ·  " + if (s.campus.tasksFirst) "任务优先" else "课程优先",
            Modifier.weight(1f),
            Pine,
        )
        Link("更换或稍后") { dialog = true }
    }
    if (dialog)
        AlertDialog(
            onDismissRequest = { dialog = false },
            containerColor = PaperWhite,
            title = { Head("今天先做什么", 21) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Body("优先恢复你固定的内容、未交卷和到期复测。其他练习可以去复习页找。", 14)
                    LightAction(if (pinned) "取消置顶" else "置顶当前任务", Modifier.fillMaxWidth()) {
                        update(f.copy(pinned = if (pinned) "" else card.path))
                    }
                    Link("明天再说") {
                        update(
                            BookFocus(skip = card.path, until = (vm.today + 1).date().toString()),
                        )
                    }
                    if (hidden) Link("撤销稍后处理") { update(f.copy(skip = "", until = "")) }
                    cards.drop(1).take(7).forEach { option ->
                        Separation()
                        LineItem(option.title, Icons.Outlined.PushPin, option.tip + " · 置顶") {
                            update(f.copy(pinned = option.path))
                        }
                    }
                }
            },
            confirmButton = { Link("返回") { dialog = false } },
        )
    if (card.action != null && !card.path.startsWith("video/"))
        Panel(bg = Night, pad = 19) {
            Caption(card.tip, color = Bud)
            Label(card.title, 21, PaperWhite, lines = 3)
            Action(card.label, tint = Lime, fg = Night, onClick = card.action)
        }
}

@Composable
internal fun ReturnToVideo(vm: StudyModel, archive: VideoArchive, video: VideoLecture) {
    Panel(bg = Night, pad = 17) {
        Caption(video.title + "  ·  " + stamp(video.duration), color = Bud)
        Head("这节课标了 " + video.marks.size + " 处", 21, color = PaperWhite)
        video.marks.takeLast(2).asReversed().forEach { mark ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(Mini)
                    .clickable {
                        vm.go(Route(Place.LIVE, video.id, "video-review", incoming = mark.id))
                    }
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BookmarkImage(archive, mark)
                Column(Modifier.weight(1f)) {
                    Label(stamp(video.time(mark)) + "　" + mark.type, 14, Lime)
                    Body(
                        mark.note.ifBlank {
                            mark.board.ifBlank { mark.caption.ifBlank { "从标记前几秒回放" } }
                        },
                        14,
                        PaperWhite,
                        lines = 2,
                    )
                }
                Icon(Icons.Outlined.PlayCircleOutline, "回放这处", tint = PaperWhite)
            }
        }
        Link("回看本机录像", color = Lime) { vm.go(Place.LIVE, video.id, "video-review") }
    }
}

@Composable
internal fun InstantNote(vm: StudyModel, w: Workbook) {
    var open by rememberSaveable { mutableStateOf(false) }
    var body by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val course =
        w.visits.maxByOrNull { it.at }?.let { v -> vm.semesters.find { it.id == v.course }?.title }
    if (!open) {
        Row(
            Modifier.fillMaxWidth()
                .clip(Mini)
                .background(PaperWhite)
                .border(1.dp, Mist, Mini)
                .clickable { open = true }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(Icons.Outlined.EditNote, null, tint = Pine)
            Body(body.ifBlank { "哪一步没听懂？留一句疑问" }, 14, Sub, Modifier.weight(1f), lines = 1)
            Icon(Icons.Outlined.Add, "随手记", tint = Pine)
        }
    } else
        Panel {
            Field(
                body,
                { body = it },
                course?.let { "随手记 · " + it } ?: "随手记",
                lines = 2,
                max = 2000,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action("记下疑问", enabled = !saving && body.isNotBlank()) {
                    val e = Entry(question = body.trim(), course = course ?: "我的疑问")
                    saving = true
                    vm.job {
                        try {
                            insert(e)
                            body = ""
                            open = false
                            vm.notice("已存到我的资料")
                        } finally {
                            saving = false
                        }
                    }
                }
                Link("收起") { open = false }
            }
        }
}
