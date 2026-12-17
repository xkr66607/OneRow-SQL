package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

/** The learner explicitly checks the premise and reference before a variation can be used. */
@Composable
fun PairTransfer(vm: StudyModel, e: Entry, r: Route, enabled: Boolean) {
    val suggestion =
        Dialogue.suggestion(e, enabled, r.opt)?.takeIf { it.mode == Teaching.TRANSFER.code }
    if (
        !e.accessible ||
            e.hidden ||
            e.reviewSource ||
            e.isDemo ||
            (r.opt.isNotBlank() && suggestion == null)
    ) {
        FailurePane("先核对当前材料", "引用、核实状态或权限已改变，请根据当前材料重新准备。", "回到疑问") { vm.item(e.id) }
        return
    }
    if (e.draft != null && e.draftVariant == 1) {
        FailurePane("换题还没答完", "当前答卷仍然保留。请先完成它，之后可以更换题目。", "继续作答") {
            vm.replace(Place.TEST, e.id, n = 1)
        }
        return
    }
    val initial = e.transfer
    val canAdd = e.attempts.isNotEmpty() && e.dueFrom(Origin.PERSONAL) == null
    var prompt by rememberSaveable { mutableStateOf(suggestion?.next ?: initial?.prompt.orEmpty()) }
    var focus by rememberSaveable { mutableStateOf(suggestion?.text ?: initial?.focus.orEmpty()) }
    var key by rememberSaveable {
        mutableStateOf(suggestion?.reference ?: initial?.reference.orEmpty())
    }
    var approved by rememberSaveable { mutableStateOf(false) }
    var schedule by rememberSaveable { mutableStateOf(canAdd && e.due == null) }
    var saving by remember { mutableStateOf(false) }
    val sameBases = remember(prompt, e.question) { Comparison.matchingBases(prompt, e.question) }
    val ok =
        prompt.isNotBlank() &&
            prompt.trim() != e.question.trim() &&
            key.isNotBlank() &&
            focus.isNotBlank() &&
            approved
    FlowPage(
        vm,
        "准备换题",
        footer = {
            Foot {
                Action(
                    if (saving) "保存中" else "关联到这条疑问",
                    Modifier.fillMaxWidth(),
                    enabled = ok && !saving,
                ) {
                    saving = true
                    val origin =
                        suggestion?.attribution?.let { "$it · 本人复核" }
                            ?: if (initial != null) "本人复核与修订" else "本人编写"
                    val paired =
                        Transfer(prompt.trim(), key.trim(), focus.trim(), e.version, origin)
                    vm.job {
                        try {
                            edit(e.id) { old ->
                                check(
                                    old.version == e.version &&
                                        old.source == e.source &&
                                        old.transfer == initial,
                                )
                                if (suggestion != null)
                                    check(
                                        Dialogue.suggestion(
                                            old,
                                            vm.store.shelf.value.profile.enabled,
                                            r.opt,
                                        ) == suggestion,
                                    )
                                Practice.prepare(
                                    old,
                                    paired,
                                    if (canAdd && schedule) vm.today + 1 else null,
                                )
                            }
                            vm.item(e.id)
                            vm.notice("换题已关联，既往答卷保留")
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        },
    ) {
        Panel(bg = Bud, pad = 14, gap = 7) {
            Caption("原问题   ·   v${e.version}")
            Label(e.question, 16, lines = 4)
            if (e.source.isNotBlank()) Body(e.source, 14, Sub, lines = 5)
            if (suggestion == null)
                Link("请学习伙伴换个情境") { vm.go(Place.TALK, e.id, Teaching.TRANSFER.code) }
        }
        if (suggestion != null)
            Notice("模型可能误读原文。检查条件、单位和参考，再决定保留哪些内容。", suggestion.attribution, Sand)
        else if (initial != null && e.alternate == null)
            Notice("原文已有更新。之前的换题已经暂停，确认新材料仍适用后才能再次使用。", tone = Sand)
        Field(
            prompt,
            {
                prompt = it
                approved = false
            },
            "新情境与问题",
            "改动一个关键条件，给出作答所需的全部信息。",
            3,
            max = 1000,
        )
        if (sameBases)
            Notice("上月和去年同月的数值相同，选错分母也可能算对。可以改一个基数并复算参考，或保留题目、要求解释比较依据。", "本机检查 · 两个基数相同", Sand)
        if (prompt.trim() == e.question.trim()) Caption("请换一个情境，避免只记住原答案。")
        Field(
            focus,
            {
                focus = it
                approved = false
            },
            "这道题能区分哪两种理解？",
            "例如 只看绝对变化，还是看相对变化？",
            2,
            max = 1600,
        )
        Field(
            key,
            {
                key = it
                approved = false
            },
            "新题的参考思路",
            "写清关键条件、推理或自评标准。",
            3,
            max = 2000,
        )
        Caption("复测时只显示新题。点提示才显示区分点，点讲解或交卷后才显示参考。")
        if (e.attempts.isEmpty()) Caption("完成一次原题后，下一次会进入换题。")
        else if (canAdd) Toggle("明天再试", schedule, "加入手动计划，已有提醒日期不变。") { schedule = it }
        else Caption("保留已有的手动复习日期。")
        Toggle("我已复核题面和参考", approved, "只记录自评，不自动认定掌握。") { approved = it }
    }
}
