package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class DisciplineTest {
    private val people =
        listOf("清点", "测量", "上色", "拟合").mapIndexed { i, concept ->
            DisciplineOffer(
                uid(),
                uid(),
                uid(),
                "学科 $i",
                listOf(if (i == 2) "ＣＡＤ" else concept),
                concept,
                "记录 $i",
                "仅本周",
            )
        }
    private val pair = DisciplinePair(people[0].id, people[1].id, "同段")
    private val task = RoomTask(uid(), "跨科核对 · 第 2 轮 · cad", "", "", false)
    private val workshop =
        DisciplineWorkshop(
            uid(),
            "什么条件下能验证？",
            listOf("cad"),
            people,
            listOf(pair),
            listOf(
                DisciplinePath(
                    uid(),
                    people[3].user,
                    pair.left,
                    pair.right,
                    "check",
                    "分组复查",
                    "同样本不合并",
                ),
            ),
            listOf(DisciplineRole("cad", listOf(people[2].user), task.id)),
        )
    private val room =
        StudioRoom(
            uid(),
            "色彩与模型",
            "观察记录",
            "room",
            "owner",
            5,
            now() + 30000,
            listOf("当日情况"),
            people.map {
                RoomNote(
                    it.note,
                    it.user,
                    "同名",
                    1,
                    "support",
                    it.concept,
                    "",
                    false,
                    false,
                    false,
                    now(),
                )
            },
            listOf(task),
            people.mapIndexed { i, p -> RoomMember(p.user, "同名", if (i == 0) "owner" else "edit") },
            emptyList(),
            workshop = workshop,
        )

    @Test
    fun oldRoomAndSelfReportedWideLabels() {
        val old = room.copy(workshop = null)
        for (b in listOf(old, room)) {
            assertEquals(b, codec.decodeFromString<StudioRoom>(codec.encodeToString(b)))
        }
    }

    @Test
    fun revokedOrMissingSource() {
        assertThrows(IllegalArgumentException::class.java) { room.copy(access = "read") }
        assertThrows(IllegalArgumentException::class.java) { room.copy(mode = "card") }
        assertThrows(IllegalArgumentException::class.java) { room.copy(notes = room.notes.drop(1)) }
        assertThrows(IllegalArgumentException::class.java) {
            room.copy(members = room.members.take(3))
        }
        assertThrows(IllegalArgumentException::class.java) {
            room.copy(notes = room.notes.map { it.copy(alumni = true) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            room.copy(
                workshop =
                    workshop.copy(
                        paths = listOf(workshop.paths.single().copy(left = uid())),
                    ),
            )
        }
    }

    @Test
    fun wrongSkillOrUnrelatedTask() {
        val first = people.first()
        val changed =
            workshop.copy(
                people = listOf(first.copy(major = "cad")) + people.drop(1),
                roles = listOf(DisciplineRole("cad", listOf(first.user), task.id)),
            )
        assertThrows(IllegalArgumentException::class.java) { room.copy(workshop = changed) }
        assertThrows(IllegalArgumentException::class.java) {
            room.copy(tasks = listOf(task.copy(text = "交接记录")))
        }
    }
}
