package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import java.text.Normalizer
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable
data class StudentTool(
    val route: String,
    val group: String,
    val title: String,
    val description: String,
    val words: String,
    val icon: String,
) {
    fun routeFor() =
        when (route) {
            "courses" -> Route(Place.COURSES)
            "resources" -> Route(Place.RESOURCES)
            "paths" -> Route(Place.PATHS)
            "preclass" -> Route(Place.PRECLASS)
            "capture" -> Route(Place.CAPTURE)
            "record" -> Route(Place.LIVE)
            "capture/ink" -> Route(Place.CAPTURE, opt = "ink")
            "library" -> Route(Place.LIBRARY)
            "recall" -> Route(Place.RECALL)
            "volumes" -> Route(Place.VOLUMES)
            "films" -> Route(Place.FILMS)
            "projects" -> Route(Place.PROJECTS)
            "studio" -> Route(Place.STUDIO)
            "labs" -> Route(Place.LABS)
            "papers" -> Route(Place.BOOKLETS)
            "exam/linear" -> Route(Place.PAPER, "linear")
            "review" -> Route(Place.REVIEW)
            "changes" -> Route(Place.CHANGES)
            "agenda" -> Route(Place.AGENDA)
            "agenda/notice" -> Route(Place.AGENDA, "notice")
            "agenda/focus" -> Route(Place.AGENDA, "focus")
            "degree" -> Route(Place.DEGREE)
            "portfolio" -> Route(Place.PORTFOLIO)
            "activity" -> Route(Place.JOURNAL)
            "locker" -> Route(Place.LOCKER)
            "settings" -> Route(Place.ME)
            "examples" -> Route(Place.SAMPLES)
            else -> error("没有对应入口")
        }

    fun image() =
        when (icon) {
            "BookOpenCheck" -> Icons.Outlined.AutoStories
            "LibraryBig" -> Icons.Outlined.LocalLibrary
            "Search" -> Icons.Outlined.Search
            "Route" -> Icons.Outlined.Route
            "Sunrise" -> Icons.Outlined.WbSunny
            "ScanLine" -> Icons.Outlined.PhotoCamera
            "Mic" -> Icons.Outlined.MicNone
            "PenTool" -> Icons.Outlined.Draw
            "FolderOpen" -> Icons.Outlined.FolderOpen
            "BookOpenText" -> Icons.Outlined.MenuBook
            "Clapperboard" -> Icons.Outlined.Movie
            "GitCompareArrows" -> Icons.Outlined.Schema
            "Users" -> Icons.Outlined.Group
            "FlaskConical" -> Icons.Outlined.Science
            "Files" -> Icons.Outlined.Inventory2
            "ClipboardCheck" -> Icons.Outlined.Quiz
            "CalendarCheck2" -> Icons.Outlined.EventAvailable
            "Diff" -> Icons.Outlined.Difference
            "CalendarDays" -> Icons.Outlined.CalendarMonth
            "ListChecks" -> Icons.Outlined.Checklist
            "Timer" -> Icons.Outlined.Timer
            "GraduationCap" -> Icons.Outlined.School
            "Award" -> Icons.Outlined.WorkspacePremium
            "ChartNoAxesCombined" -> Icons.Outlined.Timeline
            "LockKeyhole" -> Icons.Outlined.Lock
            "Settings2" -> Icons.Outlined.Settings
            else -> Icons.Outlined.Lightbulb
        }
}

fun StudyModel.toolsFor(query: String): List<StudentTool> {
    val text = Normalizer.normalize(query.trim(), Normalizer.Form.NFKC)
    val keys = text.split(Regex("\\s+"))
    return tools
        .filter { t ->
            val all = listOf(t.title, t.description, t.words, t.group).joinToString(" ")
            keys.all { all.contains(it, true) }
        }
        .sortedByDescending { it.title.contains(text, true) }
}

@Composable
fun PinnedTools(vm: StudyModel, p: Profile) {
    val rows = p.toolPins.mapNotNull { id -> vm.tools.find { it.route == id } }.take(3)
    if (rows.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            rows.forEach { t ->
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Bud)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                            vm.go(t.routeFor())
                        }
                        .padding(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(t.image(), null, tint = Pine, modifier = Modifier.size(20.dp))
                    Label(t.title, 14, Pine)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolPage(vm: StudyModel, s: Shelf) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    val groups = remember { vm.tools.map { it.group }.distinct() }
    val rows =
        remember(query, group) {
            vm.toolsFor(query).filter { group.isEmpty() || it.group == group }.groupBy { it.group }
        }
    val pins = s.profile.toolPins
    val state = rememberLazyListState()
    LaunchedEffect(group, query) { state.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "全部工具")
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 9.dp, bottom = 30.dp),
        ) {
            item {
                Caption("点图钉把常用的三项放到今日页")
                Spacer(Modifier.height(12.dp))
                Field(
                    query,
                    {
                        query = it
                        group = ""
                    },
                    "查找工具",
                    "如 转写、学分、论文",
                    max = 60,
                )
                Spacer(Modifier.height(9.dp))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    (listOf("") + groups).forEach { v ->
                        Choose(v.ifEmpty { "全部" }, v == group) {
                            group = v
                            query = ""
                        }
                    }
                }
            }
            if (rows.isEmpty())
                item {
                    Spacer(Modifier.height(14.dp))
                    Head("没有匹配的工具", 19)
                    Caption("试试“听课”“时间冲突”或“论文”。")
                    Link("查看全部") {
                        query = ""
                        group = ""
                    }
                }
            rows.forEach { (g, list) ->
                val i = groups.indexOf(g)
                val tone =
                    listOf(
                            Bud to Pine,
                            Sand to Ochre,
                            Sky to Ocean,
                            Lilac to Purple,
                            Celery to Pine,
                        )
                        .getOrNull(i) ?: Bud to Pine
                item(key = "g" + g) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Caption("0" + (i + 1) + "　", color = tone.second)
                        Head(g, 20)
                    }
                    HorizontalDivider(color = tone.second, thickness = 2.dp)
                }
                items(list, key = { it.route }) { tool ->
                    val pinned = tool.route in pins
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            LineItem(tool.title, tool.image(), tool.description, tone) {
                                vm.go(tool.routeFor())
                            }
                        }
                        IconTouch(
                            Icons.Outlined.PushPin,
                            (if (pinned) "取消固定" else "固定到今日") + tool.title,
                            if (pinned) tone.first else Color.Transparent,
                            if (pinned) tone.second else Sub,
                        ) {
                            if (!pinned && pins.size >= 3) vm.notice("最多固定三个工具。先取消一个即可更换。")
                            else
                                vm.job {
                                    settings { current ->
                                        val old = current.toolPins
                                        check(
                                            (tool.route in old) == pinned &&
                                                (pinned || old.size < 3),
                                        )
                                        current.copy(
                                            toolPins =
                                                if (pinned) old - tool.route else old + tool.route,
                                        )
                                    }
                                    vm.notice(if (pinned) "已从今日移除" else "已固定到今日")
                                }
                        }
                    }
                    Separation()
                }
            }
        }
    }
}
