package cn.shiwen.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val codec = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun uid() = UUID.randomUUID().toString()

fun now() = System.currentTimeMillis()

fun day(at: Long = now(), zone: ZoneId = ZoneId.systemDefault()) =
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()

fun Long.date(): LocalDate = LocalDate.ofEpochDay(this)

enum class Kind(val label: String) {
    RATIO("环比辨析"),
    HISTORY("史料研读"),
    NOTE("问答卡"),
    CLOZE("挖空卡"),
    COVER("遮挡卡"),
    ANALOGY("跨科练习"),
}

enum class Aid(val label: String) {
    NONE("无提示"),
    HINT("用过提示"),
    EXAMPLE("看过讲解");

    fun plus(other: Aid) = if (ordinal < other.ordinal) other else this
}

enum class Result(val label: String) {
    OK("结果正确"),
    BAD("结果有误"),
    OPEN("开放作答"),
    UNKNOWN("待核实"),
}

enum class Reason(val label: String) {
    CLEAR("依据清楚"),
    WRONG("比较对象有误"),
    MISSING("依据待确认"),
    NA("未评理由"),
}

enum class Reflection(val label: String) {
    GOOD("会了"),
    WEAK("有点模糊"),
    AGAIN("还不会"),
    VERIFY("待核实"),
}

enum class Origin(val label: String) {
    ERROR("错题复习"),
    RETEST("后续复测"),
    PERSONAL("手动安排"),
    STAR("我的收藏"),
}

enum class Probe(val label: String) {
    NONE("无需追问"),
    OFFER("可选追问"),
    SKIP("已跳过"),
    REPLIED("已回应"),
}

enum class SourceStatus {
    LOCAL,
    REVOKED,
}

enum class Role {
    STUDENT,
    COACH,
}

@Serializable
data class Box(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
) {
    fun valid() = x >= 0 && y >= 0 && w > 0 && h > 0 && x + w <= 1.001f && y + h <= 1.001f
}

@Serializable
data class Anchor(
    val image: String = "",
    val box: Box? = null,
    val page: Int = 1,
    val pageCount: Int = 1,
    val document: String = "",
    val recording: String = "",
    val markMs: Long = 0,
    val extendMs: Long = 0,
    val selected: String = "",
    val masks: List<Box> = emptyList(),
    val fileLabel: String = "",
    val classroom: ClassMarker? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val inkReturn: InkReturn? = null,
)

@Serializable
data class ClassMarker(
    val type: String = "疑问",
    val speaker: String = "",
    val chapter: String = "",
    val part: Int? = null,
    val selection: Clip? = null,
    val quotes: List<Extract> = emptyList(),
)

@Serializable
data class Turn(
    val text: String,
    val role: Role,
    val at: Long = now(),
    val attribution: String = "",
    val version: Int = 1,
    val quotes: List<Passage> = emptyList(),
    val next: String = "",
    val reference: String = "",
    val mode: String = "",
    val viaGateway: Boolean = false,
    val pendingReview: Boolean = false,
    val reviewNote: String = "",
    val probe: StepProbe? = null,
)

@Serializable
data class Transfer(
    val prompt: String,
    val reference: String,
    val focus: String,
    val version: Int,
    val origin: String = "本人编写",
    val saved: Long = now(),
)

@Serializable
data class Plan(val origin: Origin, val cause: String, val due: Long, val done: Long? = null)

@Serializable
data class Grade(
    val result: Result,
    val reason: Reason = Reason.NA,
    val detail: String = "",
    val probe: Probe = Probe.NONE,
)

@Serializable
data class Work(
    val response: String = "",
    val reasoning: String = "",
    val lines: List<String> = emptyList(),
    val link: String = "",
    val limit: String = "",
    val help: Aid = Aid.NONE,
    val artwork: String = "",
    val dictated: Boolean = false,
    val initialAnswer: InitialAnswer? = null,
    val detached: Boolean = false,
)

@Serializable
data class Attempt(
    val id: String = uid(),
    val at: Long = now(),
    val onDay: Long = day(at),
    val version: Int = 1,
    val variant: Int = 0,
    val prompt: String,
    val submitted: Work,
    val original: Grade,
    val follow: String = "",
    val amended: Grade? = null,
    val reflection: Reflection? = null,
    val objection: String = "",
    val alternate: Transfer? = null,
    val mistake: String = "",
    val takeaway: String = "",
) {
    val latest
        get() = amended ?: original
}

@Serializable
data class Revision(
    val previous: Int,
    val keyBefore: String,
    val keyAfter: String,
    val explanation: String,
    val at: Long = now(),
    val affected: Set<String> = emptySet(),
    val grades: Map<String, Grade> = emptyMap(),
    val invalidated: Boolean = false,
    val message: String = "",
    val withdrawn: List<Plan> = emptyList(),
    val preserved: List<Plan> = emptyList(),
)

@Serializable
data class Entry(
    val id: String = uid(),
    val kind: Kind = Kind.NOTE,
    val course: String = "我的学习",
    val question: String,
    val source: String = "",
    val answer: String = "",
    val hint: String = "",
    val anchor: Anchor = Anchor(),
    val created: Long = now(),
    val touched: Long = created,
    val version: Int = 1,
    val sample: Boolean = false,
    val hidden: Boolean = false,
    val protected: Boolean = false,
    val status: SourceStatus = SourceStatus.LOCAL,
    val blockedBy: Set<String> = emptySet(),
    val attempts: List<Attempt> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val revisions: List<Revision> = emptyList(),
    val chat: List<Turn> = emptyList(),
    val note: String = "",
    val draft: Work? = null,
    val draftVariant: Int = 0,
    val seenKeys: Set<Int> = emptySet(),
    val lastContext: String = "",
    val memo: String = "",
    val report: String = "",
    val links: List<Reference> = emptyList(),
    val edits: List<SourceEdit> = emptyList(),
    val compare: Boolean = false,
    val reviewSource: Boolean = false,
    val transfer: Transfer? = null,
    val privacyEpoch: Long = 0,
    val movie: MovieAnchor? = null,
    val ink: InkBook? = null,
    val permit: RecallPermit? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val privateRecall: PrivateRecall? = null,
    val guidance: List<Guidance> = emptyList(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val courseLinks: List<String> = emptyList(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val upstream: List<String> = emptyList(),
) {
    init {
        require(upstream.size <= 64 && upstream.all { it.isNotBlank() && it.length <= 64 })
        require(courseLinks.size <= 12 && courseLinks.all { it.isNotBlank() && it.length <= 48 })
    }

    val courseNames
        get() = listOf(course) + courseLinks

    val accessible
        get() = status == SourceStatus.LOCAL && blockedBy.isEmpty()

    val due
        get() =
            if (hidden || !accessible || reviewSource) null
            else plans.filter { it.done == null }.minOfOrNull { it.due }

    val waitingForCheck
        get() = reviewSource || attempts.lastOrNull()?.objection.orEmpty().isNotBlank()

    val starred
        get() = plans.any { it.origin == Origin.STAR }

    val isDemo
        get() = kind == Kind.RATIO || kind == Kind.HISTORY || kind == Kind.ANALOGY

    val isRule
        get() = kind == Kind.RATIO || kind == Kind.CLOZE || kind == Kind.ANALOGY

    fun grade(a: Attempt): Grade =
        revisions.asReversed().firstNotNullOfOrNull { it.grades[a.id] } ?: a.latest

    fun invalid(a: Attempt) = revisions.any { it.invalidated && a.id in it.affected }

    val alternate
        get() = transfer?.takeIf { it.version == version && accessible && !reviewSource }

    val canVary
        get() = isDemo || alternate != null

    val protectsAnswer
        get() =
            !reviewSource &&
                !hidden &&
                (isDemo || kind == Kind.COVER || kind == Kind.CLOZE || answer.isNotBlank())

    fun inspectReference() =
        copy(
            seenKeys = seenKeys + version,
            draft = draft?.withAid(Aid.EXAMPLE),
        )

    val artIds
        get() =
            (attempts.map { it.submitted.artwork } + draft?.artwork.orEmpty())
                .filter { it.isNotBlank() }
                .toSet()

    val nextVariant
        get() = if (canVary && attempts.isNotEmpty()) 1 else 0

    fun dueFrom(origin: Origin) = plans.firstOrNull { it.origin == origin }

    fun plan(origin: Origin, dueOn: Long, cause: String = "user"): Entry =
        copy(
            hidden = false,
            plans = plans.filterNot { it.origin == origin } + Plan(origin, cause, dueOn),
        )

    fun cancel(origin: Origin) = copy(plans = plans.filterNot { it.origin == origin })

    fun moveDue(target: Long): Entry =
        copy(plans = plans.map { if (it.done == null) it.copy(due = target) else it })

    fun archive() = copy(hidden = true, plans = emptyList(), draft = null, privateRecall = null)
}

@Serializable
data class Clip(val start: Long, val end: Long) {
    init {
        require(start >= 0 && end >= start)
    }

    val length
        get() = end - start
}

@Serializable data class Extract(val clip: Clip, val text: String)

@Serializable
data class Lecture(
    val id: String = uid(),
    val title: String,
    val at: Long = now(),
    val duration: Long = 0,
    val gaps: List<Long> = emptyList(),
    val ended: Boolean = false,
    val background: Boolean = false,
    val extracts: List<Extract> = emptyList(),
    val problem: String = "",
)

@Serializable
data class Profile(
    val pinned: String = "",
    val gateway: String = "",
    val token: String = "",
    val userName: String = "",
    val memoryAllowed: Boolean = false,
    val demo: Boolean = false,
    val demoReport: String = "",
    val enabled: Boolean = false,
    val recent: String = "",
    val toolPins: List<String> = emptyList(),
    val resourceIndex: ResourceIndex = ResourceIndex(),
    val modelTarget: String = "",
)

data class Shelf(
    val items: List<Entry> = emptyList(),
    val lectures: List<Lecture> = emptyList(),
    val profile: Profile = Profile(),
    val campus: Campus = Campus(),
    val projects: List<Project> = emptyList(),
    val receipts: List<SendNote> = emptyList(),
    val booklets: List<Booklet> = emptyList(),
    val notes: List<PageNote> = emptyList(),
    val reader: ReaderIndex = ReaderIndex(),
    val labs: List<LabNote> = emptyList(),
    val films: List<Footage> = emptyList(),
    val term: Term = Term(),
    val growth: Growth = Growth(),
    val degrees: List<DegreeProfile> = emptyList(),
    val volumes: List<Volume> = emptyList(),
    val workbook: Workbook = Workbook(),
    val desk: LearningDesk = LearningDesk(),
) {
    fun entry(id: String) = items.firstOrNull { it.id == id }

    fun recording(id: String) = lectures.firstOrNull { it.id == id }

    val active
        get() = items.filter { !it.hidden && it.accessible }

    val real
        get() = items.filter { !it.sample && it.accessible }

    fun review(today: Long) =
        active.filter { (it.due ?: Long.MAX_VALUE) <= today }.sortedBy { it.due }

    // A deadline changes the review list, never the location of the student's previous work.
    fun continuePersonal(): Entry? {
        val own = active.filterNot { it.sample }
        return own.firstOrNull { it.id == profile.pinned }
            ?: own.filter { it.draft != null }.maxByOrNull { it.touched }
            ?: own.maxByOrNull { it.touched }
    }

    fun personalDue(today: Long) = review(today).filterNot { it.sample || it.waitingForCheck }

    fun resume(today: Long): Entry? =
        active.firstOrNull { it.id == profile.pinned }
            ?: active.firstOrNull { it.draft != null }
            ?: review(today).firstOrNull()
            ?: active.firstOrNull { it.attempts.isEmpty() }
            ?: active.firstOrNull()
}
