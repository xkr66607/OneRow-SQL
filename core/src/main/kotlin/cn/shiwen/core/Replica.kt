package cn.shiwen.core

import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class LibraryHead(
    val rev: Int = 0,
    val op: String = "",
    val parts: Int = 0,
    val updated: Long = 0,
    val floor: Int = 0,
) {
    init {
        require(rev >= 0 && floor in 0..rev && parts in 0..192 && updated >= 0)
        require(
            if (rev == 0) op.isEmpty() && parts == 0
            else
                Regex("[a-f0-9-]{36}").matches(op) &&
                    (if (parts == 0) floor == rev else floor < rev),
        )
    }

    fun label(i: Int) = "library/$op/$parts/$i"
}

@Serializable
data class ParcelRows(val v: Int = 1, val rows: Map<String, String>) {
    init {
        require(v == 1 && rows.size <= 180000 && rows.keys.all(libraryKey::matches))
    }
}

private val libraryKey =
    Regex(
        "(?:n/[0-9a-f-]{36}|w/(?:joins|visits|notes|exam|ratings|dates|issues)/[a-f0-9-]{36}|t/(?:tasks|sessions)/[A-Za-z0-9_-]{1,80}|[ab]/[a-zA-Z]+(?:/[A-Za-z0-9_.-]{1,100})?)",
    )

@Serializable data class LibrarySignature(val local: String, val wire: String)

@Serializable
data class LibraryCheck(
    val rev: Int = 0,
    val op: String = "",
    val seen: Map<String, LibrarySignature> = emptyMap(),
)

data class LibraryClash(
    val id: String,
    val here: String,
    val there: String,
    val stamp: String,
    val duplicate: Boolean,
    val combine: Boolean = false,
)

enum class LibraryChoice {
    HERE,
    THERE,
    BOTH,
}

data class LibraryDecision(val stamp: String, val keep: LibraryChoice)

data class Reconciled(
    val next: Shelf,
    val merged: Map<String, String>,
    val seen: Map<String, LibrarySignature>,
    val conflicts: List<LibraryClash>,
    val pushed: Int,
    val pulled: Int,
    val paused: Int = 0,
)

fun replicaHash(value: String): String =
    if (value.isEmpty()) ""
    else
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                MessageDigest.getInstance("SHA-256").digest(value.toByteArray()),
            )

fun splitLibrary(text: String, limit: Int = 192): List<String> {
    val result = mutableListOf<String>()
    var i = 0
    while (i < text.length) {
        var end = minOf(i + 40000, text.length)
        if (end < text.length && text[end - 1].isHighSurrogate()) end--
        result.add(text.substring(i, end).padEnd(8, ' '))
        require(result.size <= limit) { "学习库超过同步容量，云端原版本未改动" }
        i = end
    }
    return result
}

// Ordinary text cards and unchanged cloze attempts have a shared projection.
// Other attempts stay in platform extensions. Never import the other device's grants.
@Serializable
private data class PersonalLine(
    val id: String,
    val kind: String,
    val course: String,
    val prompt: String,
    val text: String,
    val hint: String,
    val term: String,
    val note: String,
    val created: Long,
    val updated: Long,
    val version: Int,
    val sourceName: String,
    val archived: Boolean,
    val verify: Boolean,
    val manual: String,
    val star: String,
    val browser: String,
    val mobile: String,
    val courseLinks: List<String> = emptyList(),
    val review: SharedReview? = null,
) {
    init {
        require(
            id.matches(Regex("[a-f0-9-]{36}")) &&
                kind in listOf("note", "cloze", "excerpt") &&
                course.length <= 48,
        )
        require(
            listOf(prompt, term, hint, sourceName).all { it.length <= 2000 } &&
                text.length <= 50000 &&
                note.length <= 50000,
        )
        require(created >= 0 && updated >= 0 && version > 0)
    }

    fun read(): Entry {
        val old =
            if (mobile.isEmpty()) Entry(id = id, question = prompt, created = created)
            else codec.decodeFromString<Entry>(mobile)
        require(
            old.id == id &&
                old.canShareText() &&
                old.permit == null &&
                old.privateRecall == null &&
                old.memo.isEmpty() &&
                old.lastContext.isEmpty(),
        )
        val upstream = old.upstream.toMutableSet()
        if (browser.trimStart().startsWith("{")) {
            val fields = codec.parseToJsonElement(browser).jsonObject
            fields["restoredFrom"]?.jsonPrimitive?.contentOrNull?.let { upstream.add(it) }
            fields["upstream"]?.jsonArray?.forEach { upstream.add(it.jsonPrimitive.content) }
        }
        upstream.removeAll(old.links.map { it.ownerId }.toSet())
        val changed = old.version != version || old.source != text || old.answer != term
        val plans = old.plans.toMutableList()
        fun plan(o: Origin, date: String) {
            if (old.scheduled(o) == date) return
            plans.removeAll { it.origin == o }
            if (date.isNotEmpty()) plans.add(Plan(o, "同步日程", LocalDate.parse(date).toEpochDay()))
        }
        plan(Origin.PERSONAL, manual)
        plan(Origin.STAR, star)
        return old.copy(
                kind = if (kind == "cloze") Kind.CLOZE else Kind.NOTE,
                course = course,
                courseLinks = courseLinks,
                upstream = upstream.toList(),
                question = prompt,
                source = text,
                answer = term,
                hint = hint,
                note = note,
                created = created,
                touched = updated,
                version = version,
                anchor = old.anchor.copy(fileLabel = sourceName),
                hidden = archived,
                reviewSource = verify,
                plans = plans,
                draft = if (changed) null else old.draft,
                transfer = if (changed) null else old.transfer,
            )
            .restoreReview(review)
    }
}

private fun Entry.canShareText(allowAnswerPhoto: Boolean = false) =
    accessible &&
        !protected &&
        !sample &&
        !isDemo &&
        kind != Kind.COVER &&
        anchor.image.isBlank() &&
        anchor.recording.isBlank() &&
        anchor.document.isBlank() &&
        anchor.classroom == null &&
        ink == null &&
        movie == null &&
        (allowAnswerPhoto || artIds.isEmpty())

private fun Entry.scheduled(kind: Origin) =
    plans.firstOrNull { it.origin == kind && it.done == null }?.due?.date()?.toString().orEmpty()

private fun Entry.forSync() =
    copy(permit = null, privateRecall = null, memo = "", lastContext = "", privacyEpoch = 0)

// Unknown fields normally pass through untouched. A local exercise must never make the return trip.
private fun personalLine(body: String): PersonalLine {
    val data = codec.parseToJsonElement(body).jsonObject
    require("privateRecall" !in data)
    val row = codec.decodeFromJsonElement<PersonalLine>(data)
    if (row.browser.trimStart().startsWith("{")) {
        val browser = codec.parseToJsonElement(row.browser).jsonObject
        require("privateRecall" !in browser)
        require((browser["draft"] as? JsonObject)?.containsKey("artwork") != true)
        require(browser["attempts"]?.jsonArray?.any { "artwork" in it.jsonObject } != true)
    }
    return row
}

private fun wireLine(id: String, text: String, other: String): String {
    if (text.isBlank() || !id.startsWith("n/")) return text
    val e = codec.decodeFromString<Entry>(text)
    val p = if (other.isBlank()) null else personalLine(other)
    return codec.encodeToString(
        PersonalLine(
            e.id,
            if (e.kind == Kind.CLOZE) "cloze" else if (p?.kind == "excerpt") "excerpt" else "note",
            e.course,
            e.question,
            e.source,
            e.hint,
            e.answer,
            e.note,
            e.created,
            e.touched,
            e.version,
            e.anchor.fileLabel,
            e.hidden,
            e.reviewSource,
            e.scheduled(Origin.PERSONAL),
            e.scheduled(Origin.STAR),
            p?.browser.orEmpty(),
            codec.encodeToString(e.forSync()),
            e.courseLinks,
            e.exportReview(),
        ),
    )
}

private fun readLine(id: String, wire: String) =
    if (wire.isEmpty() || !id.startsWith("n/")) wire
    else codec.encodeToString(personalLine(wire).read())

data class PortableRows(
    val rows: Map<String, String>,
    val privateIds: Set<String>,
    val pausedAnswers: Set<String> = emptySet(),
)

fun portableRows(s: Shelf): PortableRows {
    val r = linkedMapOf<String, String>()
    val mask = mutableSetOf<String>()
    val paused = mutableSetOf<String>()
    val reusable = s.usableSources { it.canShareText(allowAnswerPhoto = true) && it.sourceOpen() }
    // A standalone card retains its own archive status. A derived copy needs every owner.
    for (e in s.items) {
        if (
            !e.canShareText(allowAnswerPhoto = true) ||
                (e.ownerIds().isNotEmpty() && e.id !in reusable)
        )
            mask.add("n/" + e.id)
        else if (e.artIds.isNotEmpty()) paused.add("n/" + e.id)
        else r["n/" + e.id] = codec.encodeToString(e.forSync())
    }
    with(s.workbook) {
        joins.forEach { r["w/joins/" + it.id] = codec.encodeToString(it) }
        visits.forEach { r["w/visits/" + it.id] = codec.encodeToString(it) }
        notes.forEach { r["w/notes/" + it.id] = codec.encodeToString(it) }
        drafts.forEach { r["w/exam/" + it.id] = codec.encodeToString(it) }
        sheets.forEach { r["w/exam/" + it.id] = codec.encodeToString(it) }
        ratings.forEach { r["w/ratings/" + it.id] = codec.encodeToString(it) }
        dates.forEach { r["w/dates/" + it.id] = codec.encodeToString(it) }
        issues.forEach { r["w/issues/" + it.id] = codec.encodeToString(it) }
    }
    s.term.tasks.forEach { r["t/tasks/" + it.id] = codec.encodeToString(it) }
    s.term.sessions.forEach { r["t/sessions/" + it.id] = codec.encodeToString(it) }
    s.term.blocked.forEach { mask.add("t/tasks/" + it) }
    s.booklets.forEach { r["a/booklets/" + it.id] = codec.encodeToString(it) }
    s.notes.forEach { r["a/notes/" + it.unit] = codec.encodeToString(it) }
    s.labs.forEach {
        val key = "a/labs/" + it.id
        if (it.experiment?.parent != null || it.loop?.python != null) mask.add(key)
        else r[key] = codec.encodeToString(it)
    }
    s.degrees.forEach { r["a/degrees/" + it.id] = codec.encodeToString(it) }
    s.projects.forEach { p ->
        val id = "a/projects/" + p.id
        val pins =
            p.documents +
                p.preview +
                p.highlights +
                listOfNotNull(p.origin, p.draft.ref) +
                p.rounds.mapNotNull { it.ref }
        if (p.rehearsal != null || pins.any { it.id !in reusable }) mask.add(id)
        else r[id] = codec.encodeToString(p)
    }
    s.volumes.forEach { v ->
        val id = "a/volumes/" + v.id
        if (v.lock) mask.add(id) else r[id] = codec.encodeToString(v.copy(receipts = emptyList()))
    }
    if (s.growth != Growth()) r["a/growth"] = codec.encodeToString(s.growth)
    if (s.campus.copy(records = emptyList()) != Campus())
        r["a/campus"] = codec.encodeToString(s.campus.copy(records = emptyList()))
    s.campus.records.forEach { r["a/answers/" + it.id] = codec.encodeToString(it) }
    return PortableRows(r, mask, paused)
}

private inline fun <reified T> Map<String, String>.patchList(
    prefix: String,
    rows: List<T>,
    key: (T) -> String,
): List<T> {
    val delta = filterKeys { it.startsWith("$prefix/") }
    if (delta.isEmpty()) return rows
    return delta.entries
        .filter { it.value.isNotEmpty() }
        .map { (id, text) ->
            codec.decodeFromString<T>(text).also { require("$prefix/" + key(it) == id) }
        } + rows.filter { "$prefix/" + key(it) !in delta }
}

private fun Map<String, String>.materialize(old: Shelf): Shelf {
    if (isEmpty()) return old
    val priorItems = old.items.associateBy { it.id }
    val items =
        patchList("n", old.items) { it.id }
            .map { e ->
                if ("n/" + e.id !in this) return@map e
                require(e.canShareText() && e.permit == null && e.privateRecall == null)
                val prior = priorItems[e.id] ?: return@map e
                val keep =
                    prior.source == e.source &&
                        prior.note == e.note &&
                        prior.question == e.question &&
                        prior.version == e.version
                e.copy(
                    permit = prior.permit.takeIf { keep },
                    lastContext = if (keep) prior.lastContext else "",
                    memo = if (keep) prior.memo else "",
                    privacyEpoch = prior.privacyEpoch + (if (keep) 0 else 1),
                )
            }
    val tasks = patchList("t/tasks", old.term.tasks) { it.id }
    val ids = tasks.mapTo(mutableSetOf()) { it.id }
    val term =
        old.term.copy(
            tasks =
                tasks.map {
                    if (it.prereq.isNotEmpty() && it.prereq !in ids) it.copy(prereq = "") else it
                },
            sessions = patchList("t/sessions", old.term.sessions) { it.id },
        )
    val workbook =
        with(old.workbook) {
            val exams = filterKeys { it.startsWith("w/exam/") }
            val draftRows = mutableMapOf<String, String>()
            val sheetRows = mutableMapOf<String, String>()
            for ((k, v) in exams) {
                val x =
                    if (v.isEmpty()) JsonObject(emptyMap())
                    else codec.parseToJsonElement(v).jsonObject
                require(v.isEmpty() || x.containsKey("items") != x.containsKey("results"))
                draftRows[k] = if ("items" in x) v else ""
                sheetRows[k] = if ("results" in x) v else ""
            }
            val nextDrafts = draftRows.patchList("w/exam", drafts) { it.id }
            nextDrafts.forEach {
                require(
                    it.items.size in 1..100 &&
                        it.index in it.items.indices &&
                        it.items.map { x -> x.key }.distinct().size == it.items.size,
                )
                require(it.items.all { x -> x.pick in -1..5 && x.answer.length <= 12000 })
            }
            val nextSheets = sheetRows.patchList("w/exam", sheets) { it.id }
            nextSheets.forEach {
                require(
                    it.results.size in 1..100 &&
                        it.index in it.results.indices &&
                        it.results.all { x ->
                            x.points in 1..1000 && x.status in listOf("yes", "no", "self", "skip")
                        },
                )
            }
            copy(
                joins = patchList("w/joins", joins) { it.id }.sortedByDescending { it.at },
                visits = patchList("w/visits", visits) { it.id }.sortedByDescending { it.at },
                notes = patchList("w/notes", notes) { it.id }.sortedByDescending { it.at },
                drafts = nextDrafts.sortedByDescending { it.at },
                sheets = nextSheets.sortedByDescending { it.at },
                dates = patchList("w/dates", dates) { it.id }.sortedByDescending { it.at },
                ratings = patchList("w/ratings", ratings) { it.id }.sortedByDescending { it.at },
                issues = patchList("w/issues", issues) { it.id }.sortedByDescending { it.at },
            )
        }
    val campus =
        if ("a/campus" !in this) old.campus
        else
            getValue("a/campus").let {
                if (it.isEmpty()) Campus() else codec.decodeFromString<Campus>(it)
            }
    val growth =
        if ("a/growth" !in this) old.growth
        else
            getValue("a/growth").let {
                if (it.isEmpty()) Growth() else codec.decodeFromString<Growth>(it)
            }
    val projects = patchList("a/projects", old.projects) { it.id }
    projects
        .filter { "a/projects/" + it.id in this }
        .forEach {
            require(
                it.rehearsal == null && it.cards.size == 3 && it.answer in 0..2 && it.point in 0..2,
            )
        }
    val volumes =
        patchList("a/volumes", old.volumes) { it.id }
            .map { v ->
                if ("a/volumes/" + v.id !in this) return@map v
                require(!v.lock && v.receipts.isEmpty() && v.validReading())
                v.copy(receipts = old.volumes.find { it.id == v.id }?.receipts.orEmpty())
            }
    return old.copy(
        items = items.sortedByDescending { it.touched },
        term = term,
        workbook = workbook,
        campus =
            campus.copy(
                records =
                    patchList("a/answers", old.campus.records) { it.id }
                        .sortedByDescending { it.at },
            ),
        notes = patchList("a/notes", old.notes) { it.unit },
        labs = patchList("a/labs", old.labs) { it.id },
        booklets = patchList("a/booklets", old.booklets) { it.id },
        degrees = patchList("a/degrees", old.degrees) { it.id },
        projects = projects,
        growth = growth,
        volumes = volumes,
    )
}

// One encrypted row represents either a draft or a submission, never both.
// A concurrent draft therefore cannot silently resurrect a submitted exam.
fun reconcileLibrary(
    s: Shelf,
    remote: Map<String, String>,
    base: LibraryCheck,
    answers: Map<String, LibraryDecision> = emptyMap(),
): Reconciled {
    val (rows, masked, paused) = portableRows(s)
    val merged = remote.toMutableMap()
    val changes = mutableMapOf<String, String>()
    val seen = mutableMapOf<String, LibrarySignature>()
    val conflicts = mutableListOf<LibraryClash>()
    var pushed = 0
    for (id in rows.keys + remote.keys + base.seen.keys) {
        if (id.startsWith("b/")) continue
        val a = rows[id].orEmpty()
        val b = remote[id].orEmpty()
        val last = base.seen[id]
        if (id in masked) {
            if (b.isNotEmpty() && !last?.wire.isNullOrEmpty()) {
                merged[id] = ""
                pushed++
            }
            continue
        }
        // Retain the last shared baseline for conflict detection after the photo is removed.
        // Revoking a source or making it private still takes precedence above.
        if (id in paused) {
            if (last != null) seen[id] = last
            continue
        }
        val localHash = replicaHash(a)
        val wireHash = replicaHash(b)
        val localEdit = localHash != last?.local.orEmpty()
        val remoteEdit = wireHash != last?.wire.orEmpty()
        val remoteValue = readLine(id, b)
        var replaceReview = false
        val same =
            remoteValue == a ||
                (remoteValue.isNotEmpty() &&
                    a.isNotEmpty() &&
                    codec.parseToJsonElement(remoteValue) == codec.parseToJsonElement(a))
        if (!same && localEdit && (remoteEdit || last == null && id in remote && b.isEmpty())) {
            val stamp = "$localHash|$wireHash"
            val answer = answers[id]
            val duplicate =
                a.isNotEmpty() &&
                    b.isNotEmpty() &&
                    listOf("n/", "w/notes/", "w/exam/").any(id::startsWith)
            val joined =
                if (
                    duplicate &&
                        id.startsWith("n/") &&
                        !last?.local.isNullOrEmpty() &&
                        !last?.wire.isNullOrEmpty()
                )
                    combineAnswers(
                        codec.decodeFromString<Entry>(a),
                        codec.decodeFromString<Entry>(remoteValue),
                    )
                else null
            if (
                answer == null ||
                    answer.stamp != stamp ||
                    answer.keep == LibraryChoice.BOTH && !duplicate
            ) {
                conflicts.add(LibraryClash(id, a, remoteValue, stamp, duplicate, joined != null))
                if (last != null) seen[id] = last
                continue
            }
            if (answer.keep == LibraryChoice.BOTH && joined != null) {
                val restored = codec.encodeToString(joined)
                val body = wireLine(id, restored, b)
                changes[id] = restored
                merged[id] = body
                seen[id] = LibrarySignature(replicaHash(restored), replicaHash(body))
                pushed++
                continue
            }
            if (answer.keep == LibraryChoice.BOTH) {
                val fresh = uid()
                val copyId = id.substringBeforeLast('/') + "/" + fresh
                val copy =
                    JsonObject(
                            codec.parseToJsonElement(a).jsonObject + ("id" to JsonPrimitive(fresh)),
                        )
                        .toString()
                changes[copyId] = copy
                val body = wireLine(copyId, copy, "")
                merged[copyId] = body
                seen[copyId] = LibrarySignature(replicaHash(copy), replicaHash(body))
                pushed++
            }
            if (answer.keep != LibraryChoice.HERE) {
                changes[id] = remoteValue
                seen[id] = LibrarySignature(replicaHash(remoteValue), wireHash)
                continue
            }
            // Exclude discarded answers from the other extension only after choosing HERE.
            replaceReview = duplicate && id.startsWith("n/") && personalLine(b).review != null
        }
        if (!same && localEdit) {
            val body = wireLine(id, a, if (replaceReview) "" else b)
            merged[id] = body
            seen[id] = LibrarySignature(localHash, replicaHash(body))
            pushed++
        } else if (!same && remoteEdit) {
            changes[id] = remoteValue
            seen[id] = LibrarySignature(replicaHash(remoteValue), wireHash)
        } else seen[id] = LibrarySignature(localHash, wireHash)
    }
    val next = changes.materialize(s).restrictOrphans()
    if (changes.isNotEmpty()) {
        val actual = portableRows(next).rows
        for (id in changes.keys) {
            val isolated =
                id.startsWith("n/") &&
                    next.entry(id.removePrefix("n/"))?.let {
                        it.protected && it.ownerIds().isNotEmpty()
                    } == true
            require(changes[id].isNullOrEmpty() || id in actual || isolated)
            seen[id] = seen.getValue(id).copy(local = replicaHash(actual[id].orEmpty()))
        }
    }
    return Reconciled(next, merged, seen, conflicts, pushed, changes.size, paused.size)
}
