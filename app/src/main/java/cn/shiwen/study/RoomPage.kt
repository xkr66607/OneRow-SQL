package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
private fun ThreePlaces(p: Project, update: ProjectWriter) {
    Column(Modifier.fillMaxWidth().clip(Rounded).background(Color(0xffe8d5b2))) {
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(2.75f).semantics {
                contentDescription = "从门口到书桌，再到窗边的记忆路线"
            },
        ) {
            withTransform({ scale(size.width / 320, size.height / 116, pivot = Offset.Zero) }) {
                fun tile(x: Float, y: Float, w: Float, h: Float, c: Color) =
                    drawRect(c, Offset(x, y), Size(w, h))
                val wood = Color(0xff946843)
                tile(0f, 0f, 320f, 93f, Color(0xffe5efe2))
                tile(23f, 12f, 48f, 86f, Night)
                tile(29f, 19f, 37f, 79f, Color(0xff50856a))
                drawCircle(Color(0xffffc36a), 3f, Offset(57f, 61f))
                tile(121f, 65f, 82f, 7f, wood)
                tile(127f, 72f, 6f, 27f, wood)
                tile(191f, 72f, 6f, 27f, wood)
                tile(129f, 48f, 30f, 17f, Pine)
                tile(168f, 62f, 28f, 3f, Ochre)
                tile(171f, 58f, 27f, 4f, Color(0xffe6b961))
                tile(236f, 13f, 68f, 70f, PaperWhite)
                tile(240f, 17f, 60f, 62f, Color(0xffaae0dc))
                drawCircle(Color(0xff7ca57d), 23f, Offset(264f, 55f))
                tile(268f, 15f, 4f, 65f, PaperWhite)
                tile(240f, 45f, 60f, 4f, PaperWhite)
                drawLine(
                    wood,
                    Offset(47f, 107f),
                    Offset(274f, 107f),
                    1.3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f),
                )
                listOf(47f, 160f, 274f).forEachIndexed { i, x ->
                    drawCircle(if (p.point == i) Pine else PaperWhite, 4f, Offset(x, 107f))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Project.places.forEachIndexed { i, text ->
                Box(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(if (p.point == i) Pine else PaperWhite)
                        .heightIn(min = 46.dp)
                        .semantics { selected = p.point == i }
                        .clickable(
                            enabled = p.phase == Phase.SETUP,
                            role = androidx.compose.ui.semantics.Role.Button,
                        ) {
                            update { it.copy(point = i) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Label(text, 14, if (p.point == i) PaperWhite else Ink)
                }
            }
        }
    }
}

@Composable
fun MemoryPage(p: Project, update: ProjectWriter) {
    val setup = p.phase == Phase.SETUP
    val apply = p.phase == Phase.APPLY
    val card = p.cards[p.point]
    val current = p.current
    val recall = current.filter { it.phase != Phase.APPLY }
    val uses = current.filter { it.phase == Phase.APPLY }
    var modify by rememberSaveable { mutableStateOf(!p.ready) }
    var history by rememberSaveable { mutableStateOf(false) }
    fun turn(phase: Phase, index: Int = 0) = update { it.turn(phase, index) }
    fun edit(fn: (ObjectCue) -> ObjectCue) {
        update { value -> value.changeCue(p.point, fn) }
    }
    Section(
        if (apply) "情境应用" else if (p.asCards) "卡片回忆" else "空间记忆",
        if (p.asCards) "换成房间" else "换成卡片",
    ) {
        update { it.copy(asCards = !it.asCards) }
    }
    if (setup) Body("把三个概念放进熟悉的位置，沿路回忆。可以跳过房间，直接用卡片。", 14, Sub)
    if (!apply) {
        if (!p.asCards) ThreePlaces(p, update)
        Panel(bg = Celery) {
            Caption(if (p.asCards) "卡片 ${p.point+1}" else Project.places[p.point])
            when {
                setup || p.locked -> {
                    Head(card.name.ifBlank { "未命名" }, 22)
                    Body(card.meaning)
                    Caption("联想物 · " + card.thing)
                }
                p.phase == Phase.CLUE -> Head(card.thing, 20)
                else -> Label("这个位置放过哪个概念？")
            }
        }
    }
    if (setup) {
        if (p.asCards)
            Choices(listOf("第 1 项", "第 2 项", "第 3 项"), p.point) { i ->
                update { it.copy(point = i) }
            }
        Link("改概念、联想物和应用题") { modify = !modify }
        if (modify)
            key(p.point) {
                Panel {
                    ProjectText(card.name, "概念名称", max = 38) { v -> edit { it.copy(name = v) } }
                    ProjectText(card.thing, "联想物", max = 80) { v -> edit { it.copy(thing = v) } }
                    ProjectText(card.meaning, "原文定义", lines = 2, max = 1000) { v ->
                        edit { it.copy(meaning = v) }
                    }
                    ProjectText(p.scenario, "应用题（可选）", lines = 2, max = 800) { v ->
                        update { it.revised().copy(scenario = v) }
                    }
                    Caption("参考概念")
                    Choices(
                        p.cards.mapIndexed { i, c ->
                            c.name.take(10).ifEmpty { Project.places[i] }
                        },
                        p.answer,
                    ) { i ->
                        update { it.revised().copy(answer = i) }
                    }
                    ProjectText(p.why, "判断依据", lines = 2, max = 800) { v ->
                        update { it.revised().copy(why = v) }
                    }
                    Caption("改题或概念会另记版本。只换视图保留当前表现。")
                }
            }
        if (p.needsCheck && p.scenario.isNotBlank()) {
            Notice("概念或定义已更改。请重新核对应用题、参考概念和依据。", tone = Sand)
            LightAction("已核对应用题和参考", enabled = p.ready) { update { it.copy(needsCheck = false) } }
        }
        Action("藏起名称", enabled = p.ready) { turn(Phase.CLUE) }
        LightAction("只凭位置回忆", enabled = p.ready) { turn(Phase.BLIND) }
        if (!p.needsCheck && p.scenario.isNotBlank())
            Link("直接做应用题") { if (p.ready) turn(Phase.APPLY) }
    } else {
        if (apply)
            Panel {
                Label(p.scenario)
                if (!p.locked)
                    ProjectText(p.reason, "先写出判断理由", lines = 2, max = 800) { v ->
                        update { it.copy(reason = v) }
                    }
                else Body(p.reason)
            }
        if (!p.locked) {
            p.order().forEachIndexed { i, pos ->
                LightAction(
                    "ABC"[i] + "　" + p.cards[pos].name,
                    enabled = !apply || p.reason.isNotBlank(),
                ) {
                    update { it.choose(pos) }
                }
            }
        } else {
            val last = p.log.first()
            Notice(
                if (apply) "参考概念　" + p.cards[p.answer].name + "。" + p.why + " 只核对选项，理由请自行检查。"
                else card.meaning,
                if (last.right) "选择正确" else "选了「" + p.cards[last.choice].name + "」，请再核对",
                if (last.right) Bud else Sand,
            )
            if (!apply && p.point < 2) Action("下一个位置") { turn(p.phase, p.point + 1) }
            if (p.phase == Phase.CLUE) LightAction("再藏起物体") { turn(Phase.BLIND) }
            if (!apply && !p.needsCheck && p.scenario.isNotBlank())
                LightAction("试试应用题") { turn(Phase.APPLY) }
            Link("重做这一步") { turn(p.phase, p.point) }
        }
        Link("回到概念与定义") { turn(Phase.SETUP, p.point) }
    }
    Panel {
        Label(
            "位置回忆 ${recall.count{it.right}}/${recall.size}　情境应用 ${uses.count{it.right}}/${uses.size}",
        )
        Caption("本版答对次数 / 作答次数。记住位置不代表能独立运用。")
        p.misses.forEach { i -> LightAction("只练" + Project.places[i]) { turn(Phase.BLIND, i) } }
        if (p.log.isNotEmpty()) Link("查看 ${p.log.size} 次记录") { history = !history }
        if (history)
            p.log.take(40).forEach { x ->
                Caption(
                    formatTime(x.at) +
                        " · 第 ${x.version} 版 · " +
                        (if (x.card) "卡片" else "房间") +
                        " · " +
                        x.phase.label +
                        " · " +
                        (if (x.right) "选对" else "选错") +
                        " " +
                        x.reason,
                )
            }
    }
}
