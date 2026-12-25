package cn.shiwen.study

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties as Props
import cn.shiwen.core.*
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/**
 * Local-only database. Row IDs, sort order and lengths are metadata, never the note or key text.
 */
class Vault(private val ctx: Context, private val label: String = "study") :
    SQLiteOpenHelper(ctx, "$label.db", null, 1) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    // Account labels are derived from an authenticated service/user pair.
    // The original device space keeps its existing filenames and key alias.
    internal val fileScope get() = if(label.startsWith("account-")) "-" + label else ""

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE content (id TEXT PRIMARY KEY, kind TEXT NOT NULL, sort INTEGER NOT NULL, payload BLOB NOT NULL)",
        )
        db.execSQL("CREATE INDEX updated ON content(kind, sort DESC)")
        db.execSQL(
            "CREATE TABLE media (id TEXT NOT NULL, part INTEGER NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(id,part))",
        )
        db.execSQL("CREATE TABLE meta (id TEXT PRIMARY KEY, data BLOB NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        error("没有可用的数据库升级路径")
    }

    private val master by lazy {
        val alias = "cn.shiwen.vault.v1.$label"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)
            ?: KeyGenerator.getInstance(Props.KEY_ALGORITHM_AES, "AndroidKeyStore")
                .apply {
                    init(
                        KeyGenParameterSpec.Builder(
                                alias,
                                Props.PURPOSE_ENCRYPT or Props.PURPOSE_DECRYPT,
                            )
                            .setBlockModes(Props.BLOCK_MODE_GCM)
                            .setKeySize(256)
                            .setEncryptionPaddings(Props.ENCRYPTION_PADDING_NONE)
                            .build(),
                    )
                }
                .generateKey()
    }

    private fun seal(key: SecretKey, tag: String, value: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(tag.toByteArray())
        return cipher.iv + cipher.doFinal(value)
    }

    private fun open(key: SecretKey, tag: String, value: ByteArray): ByteArray {
        require(value.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, value, 0, 12))
        cipher.updateAAD(tag.toByteArray())
        return cipher.doFinal(value, 12, value.size - 12)
    }

    private val dataKey: SecretKey by lazy {
        val db = writableDatabase
        val wrapped =
            db.rawQuery("SELECT data FROM meta WHERE id='data_key'", null).use {
                if (it.moveToFirst()) it.getBlob(0) else null
            }
        val raw =
            if (wrapped == null) {
                val bytes = ByteArray(32).apply { SecureRandom().nextBytes(this) }
                db.execSQL(
                    "INSERT INTO meta VALUES('data_key',?)",
                    arrayOf(seal(master, label, bytes)),
                )
                bytes
            } else open(master, label, wrapped)
        SecretKeySpec(raw, "AES").also { raw.fill(0) }
    }

    fun transaction(action: () -> Unit) {
        dataKey // create the wrapped key outside the domain transaction, even on first use
        writableDatabase.beginTransaction()
        try {
            action()
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    private fun put(id: String, type: String, sort: Long, text: String) {
        val encoded = text.encodeToByteArray()
        // A large exam can exceed CursorWindow even though each individual answer is small.
        // The encrypted manifest and all pieces are written in the same SQLite transaction.
        val canSplit = type in setOf("wb-drafts", "wb-sheets", "item", "study-desk")
        val raw =
            if (encoded.size >= 1_200_000 && canSplit) {
                check(writableDatabase.inTransaction())
                require(encoded.size <= 16 * 1024 * 1024)
                eraseMedia("content/$id")
                store("content/$id", encoded)
                "#pieces/${encoded.size}/${replicaHash(text)}".encodeToByteArray()
            } else {
                if (canSplit) eraseMedia("content/$id")
                encoded
            }
        require(raw.size < 1_500_000) { "这条记录已接近单条容量限制，请拆分材料" }
        writableDatabase
            .insertWithOnConflict(
                "content",
                null,
                ContentValues().apply {
                    put("id", id)
                    put("kind", type)
                    put("sort", sort)
                    put("payload", seal(dataKey, "$type/$id", raw))
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            .also { check(it >= 0) }
    }

    private inline fun <reified T> collection(
        name: String,
        fresh: List<T>,
        old: List<T>,
        identify: (T) -> String,
        stamp: (T) -> Long,
    ) {
        if (fresh === old) return
        val prev = old.associateBy(identify)
        val keys = fresh.map(identify).toSet()
        require(keys.size == fresh.size)
        (prev.keys - keys).forEach { remove(name + "/" + it) }
        fresh.forEach { row ->
            val id = identify(row)
            if (prev[id] != row) put(name + "/" + id, name, stamp(row), codec.encodeToString(row))
        }
    }

    fun put(w: Workbook, prior: Workbook) {
        if (w.focus != prior.focus) put("wb-focus", "wb-focus", 0L, codec.encodeToString(w.focus))
        collection("wb-joins", w.joins, prior.joins, { it.id }) { it.at }
        collection("wb-visits", w.visits, prior.visits, { it.id }) { it.at }
        collection("wb-notes", w.notes, prior.notes, { it.id }) { it.at }
        collection("wb-drafts", w.drafts, prior.drafts, { it.id }) { it.at }
        collection("wb-sheets", w.sheets, prior.sheets, { it.id }) { it.at }
        collection("wb-ratings", w.ratings, prior.ratings, { it.id }) { it.at }
        collection("wb-dates", w.dates, prior.dates, { it.id }) { it.at }
        collection("wb-issues", w.issues, prior.issues, { it.id }) { it.at }
    }

    fun putDegree(fresh: List<DegreeProfile>, old: List<DegreeProfile>) {
        require(fresh.size <= 60)
        collection("degree", fresh, old, { it.id }) { it.updated }
    }

    fun put(g: Growth, prior: Growth) {
        require(
            g.routes.size <= 100 &&
                g.works.size <= 1200 &&
                g.previews.size <= 2400 &&
                g.removed.size <= 10000,
        )
        if (g.removed != prior.removed)
            put("withdrawn", "withdrawn", 0L, codec.encodeToString(g.removed))
        collection("route", g.routes, prior.routes, { it.id }) { it.updated }
        collection("artifact", g.works, prior.works, { it.id }) { it.report.updated }
        collection("warmup", g.previews, prior.previews, { it.key }) { it.updated }
    }

    fun put(t: Term, prior: Term) {
        require(t.tasks.size <= 2400 && t.sessions.size <= 1000 && t.blocked.size <= 20000)
        val head = t.copy(tasks = emptyList(), sessions = emptyList())
        if (head != prior.copy(tasks = emptyList(), sessions = emptyList()))
            put("term", "term", 0L, codec.encodeToString(head))
        if (t.tasks !== prior.tasks) {
            val old = prior.tasks.associateBy { it.id }
            val keys = t.tasks.map { it.id }.toSet()
            require(
                keys.size == t.tasks.size &&
                    t.tasks.all { it.prereq == "" || it.prereq in keys && it.prereq != it.id },
            )
            (old.keys - keys).forEach { remove("todo/" + it) }
            t.tasks
                .filter { it != old[it.id] }
                .forEach { put("todo/" + it.id, "todo", it.updated, codec.encodeToString(it)) }
        }
        if (t.sessions !== prior.sessions) {
            val old = prior.sessions.associateBy { it.id }
            (old.keys - t.sessions.map { it.id }.toSet()).forEach { remove("session/" + it) }
            t.sessions
                .filter { it != old[it.id] }
                .forEach { put("session/" + it.id, "session", it.at, codec.encodeToString(it)) }
        }
    }

    fun put(index: ReaderIndex) = put("reading", "reading", 0L, codec.encodeToString(index))

    fun put(note: PageNote) =
        put("margin/" + note.unit, "margin", note.at, codec.encodeToString(note))

    fun put(b: Booklet) = put("sheet/" + b.id, "sheet", b.updated, codec.encodeToString(b))

    fun put(l: LabNote) = put("lab/" + l.id, "lab", l.updated, codec.encodeToString(l))

    // Scratch rows use the same per-install encryption and transaction as study
    // items, but never enter snapshot(), exported packets or the sync projector.
    fun scratch(key: String): StepScratch {
        require(key.startsWith("step/"))
        readableDatabase.rawQuery(
            "SELECT payload FROM content WHERE kind='step-scratch' AND id=?", arrayOf(key),
        ).use {
            if (!it.moveToFirst()) return StepScratch()
            val bytes = open(dataKey, "step-scratch/$key", it.getBlob(0))
            return codec.decodeFromString<StepScratch>(bytes.decodeToString())
        }
    }
    fun saveScratch(key:String, value:StepScratch) {
        require(key.startsWith("step/") && value.stamp.isNotEmpty())
        put(key, "step-scratch", 0L, codec.encodeToString(value))
    }

    fun put(item: Entry) = put(item.id, "item", item.touched, codec.encodeToString(item))

    fun put(item: Lecture) = put(item.id, "lecture", item.at, codec.encodeToString(item))

    fun put(value: LearningDesk) = put("study-desk", "study-desk", 0L, codec.encodeToString(value))

    fun put(p: Profile) = put("settings", "settings", 0L, codec.encodeToString(p))

    fun put(s: Campus) = put("campus", "campus", 0L, codec.encodeToString(s))

    fun put(r: AnswerRow) = put("answer/" + r.id, "answer", r.at, codec.encodeToString(r))

    fun put(p: Project) = saveProject(p, null)

    // Keep position writes small and avoid the CursorWindow limit on long transcripts.
    private inline fun <reified T> storeSlices(
        prefix: String,
        items: List<T>,
        old: List<T>,
        per: Int,
    ): Int {
        val count = (items.size + per - 1) / per
        if (items === old) return count
        for (i in 0 until count) {
            val range = items.subList(i * per, minOf(items.size, (i + 1) * per))
            if (
                i * per >= old.size || range != old.subList(i * per, minOf(old.size, (i + 1) * per))
            )
                put(
                    prefix + i,
                    if (prefix.startsWith("volume/")) "volume-page" else "film-page",
                    0L,
                    codec.encodeToString(range),
                )
        }
        for (i in count until (old.size + per - 1) / per) remove(prefix + i)
        return count
    }

    fun putVolume(b: Volume, old: Volume?) {
        require(
            b.editions.size in 1..6 &&
                b.valid(b.current) &&
                b.marks.size <= 3000 &&
                b.receipts.size <= 2000,
        )
        val root = "volume/" + b.id
        val index =
            VolumeIndex(
                b.copy(
                    editions = b.editions.map { it.copy(lines = emptyList(), heads = emptyList()) },
                    marks = emptyList(),
                    receipts = emptyList(),
                ),
                b.editions.mapIndexed { i, e ->
                    val before = old?.editions?.getOrNull(i)
                    require(e.lines.size in 1..20000 && e.heads.size in 1..3000)
                    EditionChunks(
                        storeSlices(root + "/line-$i/", e.lines, before?.lines.orEmpty(), 240),
                        storeSlices(root + "/head-$i/", e.heads, before?.heads.orEmpty(), 250),
                    )
                },
                storeSlices(root + "/note/", b.marks, old?.marks.orEmpty(), 16),
                storeSlices(root + "/log/", b.receipts, old?.receipts.orEmpty(), 100),
            )
        put(root, "volume", b.updated, codec.encodeToString(index))
    }

    fun eraseVolume(id: String) {
        val root = "volume/" + id
        remove(root)
        writableDatabase.delete(
            "content",
            "kind='volume-page' AND substr(id,1,?)=?",
            arrayOf((root.length + 1).toString(), root + "/"),
        )
    }

    fun putMovie(f: Footage, previous: Footage?) {
        val root = "film/" + f.id
        val header =
            f.copy(
                cues = emptyList(),
                lists = emptyList(),
                notes = emptyList(),
                comparisons = emptyList(),
            )
        val index =
            MovieIndex(
                header,
                storeSlices(root + "/cue/", f.cues, previous?.cues.orEmpty(), 80),
                storeSlices(root + "/list/", f.lists, previous?.lists.orEmpty(), 1),
                storeSlices(root + "/note/", f.notes, previous?.notes.orEmpty(), 1),
                storeSlices(root + "/pair/", f.comparisons, previous?.comparisons.orEmpty(), 18),
            )
        put(root, "film", f.updated, codec.encodeToString(index))
    }

    fun eraseMovie(id: String) {
        val root = "film/" + id
        remove(root)
        writableDatabase.delete(
            "content",
            "kind='film-page' AND substr(id,1,?)=?",
            arrayOf((root.length + 1).toString(), root + "/"),
        )
    }

    fun saveProject(p: Project, previous: Project?) {
        val id = "project/" + p.id
        // A single-row preview from an earlier build can be split on its next edit.
        val split =
            previous != null &&
                readableDatabase
                    .rawQuery(
                        "SELECT 1 FROM content WHERE id=? AND kind='project-index'",
                        arrayOf(id),
                    )
                    .use { it.moveToFirst() }
        val index =
            ProjectIndex.split(
                p,
                previous?.takeIf { split },
                { key, text -> put(key, "project-page", 0, text) },
                ::remove,
            )
        put(id, "project-index", p.updated, codec.encodeToString(index))
    }

    fun eraseProject(id: String) {
        val base = "project/$id"
        remove(base)
        writableDatabase.delete(
            "content",
            "kind='project-page' AND substr(id,1,?)=?",
            arrayOf((base.length + 1).toString(), base + "/"),
        )
    }

    private val checkId = "library/base"

    fun claimLibrary(owner: String): LibraryCheck {
        require(owner.length == 43)
        val tag = "library.owner"
        val prior =
            readableDatabase.rawQuery("SELECT data FROM meta WHERE id=?", arrayOf(tag)).use {
                if (it.moveToFirst()) open(dataKey, tag, it.getBlob(0)).decodeToString() else null
            }
        if (prior == null)
            writableDatabase.execSQL(
                "INSERT INTO meta VALUES(?,?)",
                arrayOf(tag, seal(dataKey, tag, owner.toByteArray())),
            )
        else if (prior != owner) throw LibraryOwnerChanged()
        val has =
            readableDatabase
                .rawQuery("SELECT 1 FROM media WHERE id=? LIMIT 1", arrayOf(checkId))
                .use { it.moveToFirst() }
        return if (has)
            codec.decodeFromString<LibraryCheck>(
                read(checkId).decodeToString(throwOnInvalidSequence = true),
            )
        else LibraryCheck()
    }

    fun writeLibrary(
        owner: String,
        before: Shelf,
        next: Shelf,
        prior: LibraryCheck,
        check: LibraryCheck,
    ) {
        check(claimLibrary(owner) == prior && check.rev >= prior.rev)
        if (next !== before) {
            fun <T> save(
                old: List<T>,
                new: List<T>,
                id: (T) -> String,
                remove: (String) -> Unit,
                put: (T, T?) -> Unit,
            ) {
                if (old === new) return
                val prev = old.associateBy(id)
                val fresh = new.map(id).toSet()
                require(fresh.size == new.size)
                (prev.keys - fresh).forEach(remove)
                new.forEach { x ->
                    val previous = prev[id(x)]
                    if (previous != x) put(x, previous)
                }
            }
            save(before.items, next.items, { it.id }, ::remove) { x, _ -> put(x) }
            put(next.workbook, before.workbook)
            put(next.term, before.term)
            put(next.growth, before.growth)
            putDegree(next.degrees, before.degrees)
            if (before.campus != next.campus) put(next.campus)
            save(
                before.campus.records,
                next.campus.records,
                { it.id },
                { remove("answer/" + it) },
            ) { x, _ ->
                put(x)
            }
            save(before.booklets, next.booklets, { it.id }, { remove("sheet/" + it) }) { x, _ ->
                put(x)
            }
            save(before.labs, next.labs, { it.id }, { remove("lab/" + it) }) { x, _ -> put(x) }
            save(before.notes, next.notes, { it.unit }, { remove("margin/" + it) }) { x, _ ->
                put(x)
            }
            save(before.projects, next.projects, { it.id }, ::eraseProject, ::saveProject)
            save(before.volumes, next.volumes, { it.id }, ::eraseVolume, ::putVolume)
        }
        eraseMedia(checkId)
        store(checkId, codec.encodeToString(check).encodeToByteArray())
    }

    fun saveReceipts(list: List<SendNote>) = put("sends", "sends", 0L, codec.encodeToString(list))

    fun snapshot(): Shelf {
        val items = mutableListOf<Entry>()
        val talks = mutableListOf<Lecture>()
        var profile = Profile()
        var campus = Campus()
        val records = mutableListOf<AnswerRow>()
        val projects = mutableListOf<Project>()
        val indices = mutableListOf<ProjectIndex>()
        val pages = mutableMapOf<String, String>()
        var receipts = emptyList<SendNote>()
        var reader = ReaderIndex()
        val notes = mutableListOf<PageNote>()
        val booklets = mutableListOf<Booklet>()
        val labs = mutableListOf<LabNote>()
        val movies = mutableListOf<MovieIndex>()
        val books = mutableListOf<VolumeIndex>()
        var agenda = Term()
        val routes = mutableListOf<LearningRoute>()
        val artifacts = mutableListOf<Artifact>()
        val warmups = mutableListOf<Warmup>()
        val wbjoins = mutableListOf<CourseJoin>()
        val wbvisits = mutableListOf<CourseVisit>()
        val wbnotes = mutableListOf<LessonMemo>()
        val wbdrafts = mutableListOf<CourseDraft>()
        val wbsheets = mutableListOf<CourseSheet>()
        val wbratings = mutableListOf<CourseMark>()
        val wbdates = mutableListOf<CourseDate>()
        val wbissues = mutableListOf<CourseIssue>()
        var wbFocus = BookFocus()
        var desk = LearningDesk()
        val degrees = mutableListOf<DegreeProfile>()
        var withdrawn = emptyList<String>()
        val todos = mutableListOf<Todo>()
        val sessions = mutableListOf<SessionLog>()
        val k = dataKey
        readableDatabase
            .rawQuery("SELECT id,kind,payload FROM content WHERE kind <> 'step-scratch' ORDER BY sort DESC", null)
            .use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getString(0)
                    val type = rows.getString(1)
                    val data = open(k, "$type/$id", rows.getBlob(2)).decodeToString()
                    val s =
                        if (data.startsWith("#pieces/")) {
                            val joined = read("content/$id")
                            val text = joined.decodeToString(throwOnInvalidSequence = true)
                            check("#pieces/${joined.size}/${replicaHash(text)}" == data) {
                                "本机分片不完整"
                            }
                            text
                        } else data
                    when (type) {
                        "item" -> items.add(codec.decodeFromString<Entry>(s))
                        "lecture" -> talks.add(codec.decodeFromString<Lecture>(s))
                        "settings" -> profile = codec.decodeFromString(s)
                        "campus" -> campus = codec.decodeFromString(s)
                        "answer" -> records.add(codec.decodeFromString<AnswerRow>(s))
                        "project" -> projects.add(codec.decodeFromString<Project>(s))
                        "withdrawn" -> withdrawn = codec.decodeFromString(s)
                        "route" -> routes.add(codec.decodeFromString<LearningRoute>(s))
                        "artifact" -> artifacts.add(codec.decodeFromString<Artifact>(s))
                        "wb-joins" -> wbjoins.add(codec.decodeFromString<CourseJoin>(s))
                        "wb-visits" -> wbvisits.add(codec.decodeFromString<CourseVisit>(s))
                        "wb-notes" -> wbnotes.add(codec.decodeFromString<LessonMemo>(s))
                        "wb-drafts" -> wbdrafts.add(codec.decodeFromString<CourseDraft>(s))
                        "wb-sheets" -> wbsheets.add(codec.decodeFromString<CourseSheet>(s))
                        "wb-ratings" -> wbratings.add(codec.decodeFromString<CourseMark>(s))
                        "wb-dates" -> wbdates.add(codec.decodeFromString<CourseDate>(s))
                        "wb-issues" -> wbissues.add(codec.decodeFromString<CourseIssue>(s))
                        "wb-focus" -> wbFocus = codec.decodeFromString(s)
                        "study-desk" -> desk = codec.decodeFromString(s)
                        "degree" -> degrees.add(codec.decodeFromString<DegreeProfile>(s))
                        "warmup" -> warmups.add(codec.decodeFromString<Warmup>(s))
                        "term" -> agenda = codec.decodeFromString(s)
                        "todo" -> todos.add(codec.decodeFromString<Todo>(s))
                        "session" -> sessions.add(codec.decodeFromString<SessionLog>(s))
                        "volume" -> books.add(codec.decodeFromString<VolumeIndex>(s))
                        "volume-page" -> pages[id] = s
                        "film" -> movies.add(codec.decodeFromString<MovieIndex>(s))
                        "film-page" -> pages[id] = s
                        "project-index" -> indices.add(codec.decodeFromString<ProjectIndex>(s))
                        "project-page" -> pages[id] = s
                        "sends" -> receipts = codec.decodeFromString(s)
                        "reading" -> reader = codec.decodeFromString(s)
                        "margin" -> notes.add(codec.decodeFromString<PageNote>(s))
                        "sheet" -> booklets.add(codec.decodeFromString<Booklet>(s))
                        "lab" -> labs.add(codec.decodeFromString<LabNote>(s))
                    }
                }
            }
        indices.mapTo(projects) { it.restore(pages) }
        val volumes = books.map { it.restore(pages) }
        val films = movies.map { it.restore(pages) }
        check(pages.isEmpty()) { "检测到不完整的项目索引" }
        projects.sortByDescending { it.updated }
        return Shelf(
            items,
            talks,
            profile,
            campus.copy(
                records =
                    records.sortedWith(
                        compareByDescending<AnswerRow> { it.at }
                            .thenBy { it.batch }
                            .thenBy { it.number },
                    ),
            ),
            projects,
            receipts,
            booklets,
            notes,
            reader,
            labs,
            films,
            agenda.copy(tasks = todos, sessions = sessions),
            Growth(routes, artifacts, warmups, withdrawn),
            degrees,
            volumes,
            Workbook(
                wbjoins,
                wbvisits,
                wbnotes,
                wbdrafts,
                wbsheets,
                wbratings,
                wbdates,
                wbissues,
                wbFocus,
            ),
            desk.prune(items),
        )
    }

    fun remove(id: String) {
        eraseMedia("content/$id")
        writableDatabase.delete("content", "id=?", arrayOf(id))
    }

    fun eraseMedia(id: String) {
        if (id.isNotBlank()) writableDatabase.delete("media", "id=?", arrayOf(id))
    }

    fun part(id: String, idx: Int, bytes: ByteArray) {
        require(id.isNotBlank() && idx >= 0 && bytes.size <= 512 * 1024)
        writableDatabase.execSQL(
            "INSERT INTO media VALUES (?,?,?)",
            arrayOf(id, idx, seal(dataKey, "$id/$idx", bytes)),
        )
    }

    fun store(id: String, bytes: ByteArray) {
        require(bytes.isNotEmpty())
        val size = 256 * 1024
        for ((index, offset) in bytes.indices.step(size).withIndex()) {
            part(id, index, bytes.copyOfRange(offset, minOf(offset + size, bytes.size)))
        }
    }

    fun read(id: String, start: Int = 0, endExclusive: Int = Int.MAX_VALUE): ByteArray {
        require(id.isNotEmpty() && start >= 0)
        val buffer = ByteArrayOutputStream()
        readableDatabase
            .rawQuery(
                "SELECT part,payload FROM media WHERE id=? AND part>=? AND part<? ORDER BY part",
                arrayOf(id, start.toString(), endExclusive.toString()),
            )
            .use { c ->
                var expected = start
                while (c.moveToNext()) {
                    val i = c.getInt(0)
                    check(i == expected++)
                    buffer.write(open(dataKey, "$id/$i", c.getBlob(1)))
                }
            }
        check(buffer.size() > 0) { "未找到原始材料" }
        return buffer.toByteArray()
    }

    // Audio chunks are 1 s (32,000 bytes), except the final chunk.
    fun audio(id: String, clip: Clip): ByteArray {
        require(clip.length in 1..600_000)
        val bytes = read(id, (clip.start / 1000).toInt(), ((clip.end + 999) / 1000).toInt())
        val startOffset = (clip.start % 1000).toInt() * 32
        require(bytes.size >= startOffset + clip.length * 32)
        return bytes.copyOfRange(startOffset, startOffset + clip.length.toInt() * 32)
    }
}

class LibraryOwnerChanged : IllegalStateException()

class LibraryEdited : IllegalStateException()

class Store private constructor(ctx: Context, label: String = "study") {
    val db = Vault(ctx, label)
    private val changes = Mutex()
    private val data = MutableStateFlow(Shelf())
    val shelf = data.asStateFlow()
    private val ok = MutableStateFlow(false)
    val ready = ok.asStateFlow()

    private suspend fun write(block: (Shelf) -> Shelf) = changes.withLock {
        withContext(Dispatchers.IO) {
            check(ok.value)
            val before = data.value
            var updated = before
            db.transaction {
                updated = TeachingMemory.keep(before,block(before),db::put)
                val desk = updated.desk.prune(updated.items)
                if (desk != before.desk) db.put(desk)
                updated = updated.copy(desk = desk)
                StepScratch.retired(before.items, updated.items).forEach(db::remove)
            }
            data.value = updated
        }
    }

    suspend fun init() =
        withContext(Dispatchers.IO) {
            changes.withLock {
                if (!ok.value) {
                    val loaded = db.snapshot()
                    val snapshot = loaded.restrictOrphans()
                    if (loaded !== snapshot) db.transaction {
                        snapshot.items.forEachIndexed { i, e -> if (loaded.items[i] !== e) db.put(e) }
                    }
                    val fixed =
                        snapshot.lectures.map {
                            if (it.ended) it
                            else it.copy(ended = true, problem = "录音意外中断。已保存的片段仍可回听。").also(db::put)
                        }
                    data.value = snapshot.copy(lectures = fixed)
                    ok.value = true
                }
            }
        }

    suspend fun scratch(id: String, a: Turn, next: StepScratch? = null, prior: String = ""): StepScratch {
        var answer = StepScratch()
        write { shelf ->
            val key = requireNotNull(StepScratch.key(requireNotNull(shelf.entry(id)), a))
            val saved = db.scratch(key)
            answer = next ?: saved
            if (next != null) {
                check(saved.stamp == prior) { "草稿已在别处更改" }
                db.saveScratch(key, next)
            }
            shelf
        }
        return answer
    }

    suspend fun libraryCheckpoint(owner: String): LibraryCheck {
        var result = LibraryCheck()
        write { before ->
            result = db.claimLibrary(owner)
            before
        }
        return result
    }

    suspend fun commitLibrary(
        owner: String,
        expected: Shelf,
        next: Shelf,
        prior: LibraryCheck,
        check: LibraryCheck,
        guard: () -> Boolean,
    ) = write { before ->
        if (before !== expected || !guard()) throw LibraryEdited()
        db.writeLibrary(owner, before, next, prior, check)
        if (!guard()) throw LibraryEdited()
        next
    }

    // Store only account-local progress. Source and model permissions remain with the entry.
    suspend fun study(change: (StudyTasks) -> LearningDesk) = write { s ->
        s.copy(desk = change(StudyTasks(s)))
    }

    suspend fun startStudy(e: Entry, goal: String) = write { s ->
        require(s.entry(e.id) == null && !e.sample && e.kind == Kind.NOTE && e.question.isNotBlank())
        val next = s.copy(items = listOf(e) + s.items)
        val desk = StudyTasks(next).edit(e) { it.copy(goal = goal) }
        db.put(e)
        next.copy(desk = desk)
    }

    suspend fun workbook(change: (Workbook) -> Workbook) = write { before ->
        val next = change(before.workbook)
        if (next == before.workbook) return@write before
        db.put(next, before.workbook)
        before.copy(workbook = next)
    }

    suspend fun campus(change: (Campus) -> Campus) = write { before ->
        val original = before.campus
        val next = change(original)
        if (next === original || next == original) return@write before
        if (next.records !== original.records) {
            val old = original.records.associateBy { it.id }
            val new = next.records.associateBy { it.id }
            require(new.size == next.records.size)
            (old.keys - new.keys).forEach { db.remove("answer/" + it) }
            next.records.filterNot { it.id in old }.forEach(db::put)
        }
        db.put(next)
        before.copy(campus = next)
    }

    suspend fun shelve(b: Volume) = write { before ->
        check(before.volumes.size < 80 && before.volumes.none { it.id == b.id })
        db.putVolume(b, null)
        before.copy(volumes = listOf(b) + before.volumes)
    }

    suspend fun volume(id: String, edit: (Volume) -> Volume) = write { before ->
        val original = before.volumes.first { it.id == id }
        val v = edit(original)
        if (v === original) return@write before
        require(v.id == id && v.editions.size >= original.editions.size)
        val b = v.copy(updated = now())
        db.putVolume(b, original)
        before.copy(volumes = listOf(b) + before.volumes.filterNot { it.id == id })
    }

    suspend fun eraseBook(id: String) = write { before ->
        check(before.volumes.any { it.id == id })
        db.eraseVolume(id)
        before.copy(volumes = before.volumes.filterNot { it.id == id })
    }

    suspend fun degree(change: (List<DegreeProfile>) -> List<DegreeProfile>) = write { before ->
        val next = change(before.degrees)
        if (next == before.degrees) return@write before
        db.putDegree(next, before.degrees)
        before.copy(degrees = next)
    }

    suspend fun journal(change: (Growth) -> Growth) = write { before ->
        val next = change(before.growth)
        if (next == before.growth) return@write before
        db.put(next, before.growth)
        before.copy(growth = next)
    }

    suspend fun agenda(change: (Term) -> Term) = write { before ->
        val next = change(before.term)
        if (next == before.term) return@write before
        db.put(next, before.term)
        before.copy(term = next)
    }

    suspend fun index(change: (ReaderIndex) -> ReaderIndex) = write { before ->
        before.copy(reader = change(before.reader).also(db::put))
    }

    suspend fun removeNote(id: String) = write { before ->
        db.remove("margin/" + id)
        val reader =
            if (before.reader.last == id) before.reader.copy(last = "").also(db::put)
            else before.reader
        before.copy(notes = before.notes.filterNot { it.unit == id }, reader = reader)
    }

    suspend fun page(id: String, visit: Boolean = false, change: (PageNote) -> PageNote) =
        write { before ->
            val old = before.notes.find { it.unit == id } ?: PageNote(id)
            val note = change(old).copy(at = now())
            check(note.unit == id && note.text.length <= 4000 && note.where in 0..3)
            val books =
                if (!visit) before.booklets
                else
                    before.booklets.map {
                        val next = it.consult(id)
                        if (next !== it) db.put(next)
                        next
                    }
            db.put(note)
            before.copy(
                notes = listOf(note) + before.notes.filterNot { it.unit == id },
                booklets = books,
                reader = before.reader.copy(last = id).also(db::put),
            )
        }

    suspend fun startBooklet(b: Booklet): String {
        var target = b.id
        write { before ->
            val open =
                before.booklets.find {
                    !it.done &&
                        it.book == b.book &&
                        it.mode == b.mode &&
                        it.edition == b.edition &&
                        it.rows.map { r -> r.question.id } == b.rows.map { r -> r.question.id }
                }
            if (open != null) {
                target = open.id
                return@write before
            }
            check(before.booklets.none { it.id == b.id })
            db.put(b)
            before.copy(booklets = listOf(b) + before.booklets)
        }
        return target
    }

    suspend fun booklet(id: String, change: (Booklet) -> Booklet) = write { before ->
        val b = before.booklets.firstOrNull { it.id == id } ?: return@write before
        val next = change(b)
        if (b == next) return@write before
        check(next.id == id && (!b.done || b.finished == next.finished))
        val saved = next.copy(updated = maxOf(now(), b.updated + 1))
        db.put(saved)
        before.copy(booklets = listOf(saved) + before.booklets.filterNot { it.id == id })
    }

    // Both writes share the shelf transaction, including a fresh check of the source line.
    suspend fun bindVoice(id:String,index:Int,expected:CaptionLine,p:Project) = write {before->
        val current=before.films.single{it.id==id}
        val known=before.projects.firstOrNull{it.id==p.id}
        require(p.kind==ActivityKind.SKILL && !p.archived)
        require(known==null && expected.shadow?.project!=p.id || known==p && expected.shadow?.project==p.id)
        val saved=current.bindVoice(index,expected,p.id).copy(updated=maxOf(current.updated+1,now()))
        if(known==null)db.put(p)
        db.putMovie(saved,current)
        before.copy(films=listOf(saved)+before.films.filterNot{it.id==id},projects=if(known==null)listOf(p)+before.projects else before.projects)
    }

    suspend fun addMovie(item: Footage) = write { before ->
        check(
            before.films.size < 120 &&
                before.films.none { it.id == item.id || it.digest == item.digest },
        )
        db.putMovie(item, null)
        before.copy(films = listOf(item) + before.films)
    }

    suspend fun movie(id: String, change: (Footage) -> Footage) = write { before ->
        val current = before.films.firstOrNull { it.id == id } ?: return@write before
        val edited = change(current)
        if (edited == current) return@write before
        val saved = edited.copy(updated = maxOf(current.updated + 1, now()))
        require(
            saved.id == id && saved.digest == current.digest && saved.duration == current.duration,
        )
        require(
            saved.comparisons.all { p ->
                before.films.any { it.id == p.other && it.id != id && it.duration >= p.b.end }
            },
        )
        db.putMovie(saved, current)
        before.copy(films = listOf(saved) + before.films.filterNot { it.id == id })
    }

    suspend fun removeMovie(id: String) = write { before ->
        check(before.films.any { it.id == id })
        db.eraseMovie(id)
        before.copy(
            films =
                before.films
                    .filterNot { it.id == id }
                    .map { v ->
                        if (v.comparisons.none { it.other == id }) v
                        else
                            v.copy(comparisons = v.comparisons.filterNot { it.other == id }).also {
                                db.putMovie(it, v)
                            }
                    },
        )
    }

    suspend fun openLab(item: LabNote, attach: Guidance? = null) = write { before ->
        check(before.labs.none { it.id == item.id } && before.labs.size < 400)
        val ref = item.experiment?.parent
        val updated = if (attach != null) {
            val e = checkNotNull(StudyTasks(before).entry(checkNotNull(ref).id))
            check(e.guidance.none { it.id == attach.id })
            val next = attach.attach(e)
            db.put(next)
            before.copy(items = before.items.map { if (it.id == e.id) next else it })
        } else before
        ref?.let { check(it.valid(updated.entry(it.id))) }
        db.put(item)
        updated.copy(labs = listOf(item) + updated.labs)
    }

    suspend fun lab(id: String, change: (LabNote) -> LabNote) = write { before ->
        val l = before.labs.firstOrNull { it.id == id } ?: return@write before
        val next = change(l)
        if (next == l) return@write before
        check(next.id == id)
        val saved = next.copy(updated = maxOf(now(), l.updated + 1))
        db.put(saved)
        before.copy(labs = listOf(saved) + before.labs.filterNot { it.id == id })
    }

    suspend fun removeLab(id: String) = write { before ->
        db.remove("lab/" + id)
        before.copy(labs = before.labs.filterNot { it.id == id })
    }

    suspend fun removeBooklet(id: String) = write { before ->
        db.remove("sheet/" + id)
        before.copy(booklets = before.booklets.filterNot { it.id == id })
    }

    suspend fun beginProject(p: Project) = write { before ->
        check(before.projects.none { it.id == p.id })
        p.origin?.let { check(it.lookup(before) != null) }
        db.put(p)
        before.copy(projects = listOf(p) + before.projects)
    }

    suspend fun retainStudy(
        p: Project,
        e: Entry,
        note: String,
        created: Boolean,
        previous: Project? = null,
    ) = write { before ->
        val old = before.entry(e.id)
        check((created && old == null) || (!created && old == e))
        val changed =
            if (old != null && note != old.note)
                old.copy(note = note, touched = maxOf(now(), old.touched + 1))
            else e
        val next =
            if (changed == old) before
            else before.copy(items = listOf(changed) + before.items.filterNot { it.id == e.id })
        check(before.projects.find { it.id == p.id } == previous && !p.archived)
        p.origin?.let { check(it.lookup(next) != null) }
        p.preview.forEach { check(it.excerpt(next) != null) }
        val saved = p.copy(updated = maxOf(now(), (previous?.updated ?: 0L) + 1))
        if (changed != old) db.put(changed)
        db.saveProject(saved, previous)
        next.copy(projects = listOf(saved) + next.projects.filterNot { it.id == saved.id })
    }

    suspend fun attachTake(id: String, draftId: String, bytes: ByteArray) = write { before ->
        val p = checkNotNull(before.projects.find { it.id == id })
        check(
            !p.archived &&
                p.kind == ActivityKind.SKILL &&
                p.draft.ref == null &&
                p.draft.id == draftId,
        )
        require(bytes.size in 32..3840000)
        val title = "练习 · 第 " + (p.rounds.size + 1) + " 次"
        val recording = Lecture(title = title, duration = bytes.size / 32L, ended = true)
        val e =
            Entry(
                course = "实践训练",
                question = title,
                anchor = Anchor(recording = recording.id, fileLabel = title),
            )
        val next =
            p.copy(
                draft = p.draft.copy(ref = Pinpoint.from(e)),
                updated = maxOf(now(), p.updated + 1),
            )
        for (start in bytes.indices step 32000) db.part(
            recording.id,
            start / 32000,
            bytes.copyOfRange(start, minOf(start + 32000, bytes.size)),
        )
        db.put(recording)
        db.put(e)
        db.saveProject(next, p)
        before.copy(
            lectures = listOf(recording) + before.lectures,
            items = listOf(e) + before.items,
            projects = listOf(next) + before.projects.filterNot { it.id == id },
        )
    }

    suspend fun appendDocuments(id: String, items: List<Entry>, existing: List<Pinpoint>) =
        write { before ->
            val p = checkNotNull(before.projects.find { it.id == id })
            check(
                p.kind == ActivityKind.INQUIRY && !p.archived && items.size + existing.size in 1..2,
            )
            check(existing.all { it.lookup(before)?.source?.isNotBlank() == true })
            check(
                items.all {
                    it.source.isNotBlank() &&
                        it.source.length <= 50000 &&
                        before.entry(it.id) == null &&
                        before.real.none { a ->
                            !a.protected && !a.hidden && a.source.trim() == it.source.trim()
                        }
                },
            )
            check(items.distinctBy { it.source.trim() }.size == items.size)
            val pins = p.documents + existing + items.map { Pinpoint.from(it) }
            check(pins.size <= 12 && pins.distinct().size == pins.size)
            val suggested =
                PassageCompare.preview(
                    p,
                    pins.drop(p.documents.size),
                    before.copy(items = items + before.items),
                )
            val usedSelection = suggested.size == 2 && p.singleHighlight() == suggested.first()
            val next =
                p.copy(
                    documents = pins,
                    preview = suggested,
                    highlights = if (usedSelection) emptyList() else p.highlights,
                    updated = maxOf(now(), p.updated + 1),
                )
            items.forEach(db::put)
            db.saveProject(next, p)
            before.copy(
                items = items + before.items,
                projects = listOf(next) + before.projects.filterNot { it.id == id },
            )
        }

    suspend fun project(id: String, change: (Project) -> Project) = write { before ->
        val current = before.projects.firstOrNull { it.id == id } ?: return@write before
        val draft = change(current)
        check(draft.id == current.id)
        if (draft == current) return@write before
        if (draft.rounds != current.rounds) {
            draft.rounds
                .filterNot { it in current.rounds }
                .forEach { r -> r.ref?.let { check(it.lookup(before) != null) } }
        }
        val saved = draft.copy(updated = maxOf(now(), current.updated + 1))
        db.saveProject(saved, current)
        before.copy(projects = listOf(saved) + before.projects.filterNot { it.id == id })
    }

    suspend fun removeProject(id: String) = write { before ->
        check(before.projects.any { it.id == id })
        db.eraseProject(id)
        val campus =
            if (before.campus.returning == id)
                before.campus.copy(returning = "", focusPin = null).also(db::put)
            else before.campus
        before.copy(
            campus = campus,
            projects =
                before.projects
                    .filterNot { it.id == id }
                    .map {
                        if (it.parent == id) it.copy(parent = "", pair = emptyList()).also(db::put)
                        else it
                    },
        )
    }

    suspend fun authorise(
        note: SendNote,
        consent: Profile,
        request: Request,
        expected: Entry,
        activeProfile: (Profile) -> Profile = { it },
        reminder: Entry? = null,
    ) = write { before ->
        val active = activeProfile(before.profile)
        val e = checkNotNull(before.entry(note.entry))
        check(
            e == expected &&
                e.version == note.version &&
                !e.hidden &&
                Dialogue.permitted(e, active.enabled),
        )
        if(reminder!=null)check(TeachingMemory.current(before,e,reminder)&&request.question.endsWith(TeachingStyle.suggest(reminder.memo).cue)) { "讲法或权限已变，请重新核对。" }
        check(note.mode == request.mode && note.segments.distinct() == note.segments)
        check(
            active.gateway == consent.gateway &&
                active.token == consent.token &&
                active.modelTarget == consent.modelTarget &&
                note.target == Tutor.endpoint(consent.gateway),
        )
        check(
            request.sources.size in 1..4 &&
                request.sources.all { it in Tutor.lines(e) } &&
                request.sources.map { it.id } == note.segments,
        )
        val receipts = (listOf(note) + before.receipts).take(200)
        db.saveReceipts(receipts)
        before.copy(receipts = receipts)
    }

    suspend fun receipt(id: String, state: String) = write { before ->
        val receipts = before.receipts.map { if (it.id == id) it.copy(state = state) else it }
        if (before.receipts == receipts) return@write before
        db.saveReceipts(receipts)
        before.copy(receipts = receipts)
    }

    suspend fun clearReceipts() = write { before ->
        db.saveReceipts(emptyList())
        before.copy(receipts = emptyList())
    }

    suspend fun insert(
        e: Entry,
        image: ByteArray? = null,
        document: ByteArray? = null,
        verify: (Shelf) -> Unit = {},
    ) = write { before ->
        check(before.entry(e.id) == null && e.permit == null && e.privateRecall == null)
        verify(before)
        e.links.forEach { link ->
            val bound = checkNotNull(before.entry(link.ownerId))
            check(
                bound.accessible &&
                    bound.version == link.version &&
                    (!bound.protected || e.protected),
            )
            check(Passage(link.segment, link.quote) in Tutor.lines(bound))
        }
        if (image != null) db.store(e.anchor.image, image)
        if (document != null) db.store(e.anchor.document, document)
        if (e.anchor.recording.isNotEmpty()) check(before.recording(e.anchor.recording) != null)
        db.put(e)
        before.copy(items = listOf(e) + before.items)
    }

    suspend fun edit(id: String, art: Pair<String, ByteArray>? = null, change: (Entry) -> Entry) =
        write { before ->
            val old = before.entry(id) ?: error("记录已删除")
            val update = Recall.retire(old, change(old))
            val proposed =
                update.copy(
                    anchor = if (update.anchor.inkReturn != null && (!update.protected || update.hidden || update.source != old.source))
                        update.anchor.copy(inkReturn = null) else update.anchor,
                    touched = maxOf(now(), old.touched + 1),
                    privacyEpoch =
                        old.privacyEpoch +
                            (if (update.protected != old.protected || update.hidden != old.hidden)
                                1L
                            else 0L),
                )
            val sourceChanged = old.source != proposed.source && old.version == proposed.version
            val item =
                if (sourceChanged) {
                    check(
                        old.links.isEmpty() &&
                            before.items.none { x -> x.links.any { it.ownerId == id } },
                    )
                    check(old.draftVariant != 1 || old.draft == null)
                    proposed.copy(version = old.version + 1)
                } else proposed
            require(item.id == old.id && old.accessible && item.accessible)
            val added = item.artIds - old.artIds
            if (art != null) {
                require(added == setOf(art.first) && art.first.startsWith("drawing-"))
                db.store(art.first, art.second)
            } else check(added.isEmpty())
            (old.artIds - item.artIds).forEach(db::eraseMedia)
            if (old.protected && !item.protected && item.ownerIds().isNotEmpty()) {
                val proposedShelf = before.copy(items = before.items.map { if (it.id == id) item else it })
                check(id in proposedShelf.usableSources()) { "上游资料仍受限或待核对，请先处理原件。" }
            }
            val derived =
                if ((!old.protected && item.protected) || (!old.hidden && item.hidden))
                    before.descendantsOf(id)
                else emptySet()
            db.put(item)
            val profile =
                if (item.hidden && before.profile.pinned == id)
                    before.profile.copy(pinned = "").also(db::put)
                else before.profile
            val remaining =
                before.items
                    .filterNot { it.id == id }
                    .map { x ->
                        if (x.id in derived) {
                            x.copy(
                                    protected = true,
                                    memo = "",
                                    privateRecall = null,
                                    permit = null,
                                    privacyEpoch = x.privacyEpoch + 1,
                                )
                                .also(db::put)
                        } else x
                    }
            before.copy(items = listOf(item) + remaining, profile = profile)
        }

    suspend fun restrict(id: String, paused: Boolean) = write { before ->
        val affected =
            Access.apply(before, id, paused)
                .map { it.copy(permit = null, privacyEpoch = it.privacyEpoch + 1) }
                .associateBy { it.id }
        affected.values.forEach(db::put)
        val settings =
            if (paused && before.profile.pinned in affected)
                before.profile.copy(pinned = "").also(db::put)
            else before.profile
        before.copy(profile = settings, items = before.items.map { affected[it.id] ?: it })
    }

    suspend fun correct(edit: SourceEdit, seen: Impact) = write { s ->
        val current =
            SourceChanges.preview(
                s,
                edit.owner,
                edit.version,
                edit.segment,
                edit.old,
                edit.replacement,
                edit.reason,
                edit.on,
            )
        check(current == seen) { "预览后材料发生变化，需重新核对" }
        current.all.forEach { revised ->
            (checkNotNull(s.entry(revised.id)).artIds - revised.artIds).forEach(db::eraseMedia)
            db.put(revised)
        }
        val ids = current.all.map { it.id }.toSet()
        s.copy(items = current.all + s.items.filterNot { it.id in ids })
    }

    suspend fun settings(change: (Profile) -> Profile) = write { before ->
        val p = change(before.profile)
        db.put(p)
        before.copy(profile = p)
    }

    suspend fun saveReminder(e:Entry,memo:String)=write{before->
        val current=checkNotNull(before.entry(e.id))
        check(current==e && TeachingMemory.eligible(e) && before.profile.memoryAllowed && memo.length<=250) { "原文、记忆或权限已变，请重新检查。" }
        val fresh=current.copy(memo=memo.trim()).also(db::put)
        before.copy(items=before.items.map{if(it.id==e.id)fresh else it})
    }

    suspend fun forgetMemos() = write { before ->
        val items =
            before.items.map { if (it.memo.isEmpty()) it else it.copy(memo = "").also(db::put) }
        before.copy(
            items = items,
            profile = before.profile.copy(memoryAllowed = false).also(db::put),
        )
    }

    // Only the untouched marker from a live recording can be undone. Treat edited
    // material or an existing reference as new work, even if the UI is stale.
    suspend fun undoMarker(expected: Entry) = write { before ->
        val id = expected.id
        val a = expected.anchor
        check(before.entry(id) == expected && before.recording(a.recording)?.ended == false)
        check(
            expected ==
                Entry(
                    id = id,
                    question = expected.question,
                    course = expected.course,
                    created = expected.created,
                    protected = a.classroom?.type == "私人想法",
                    anchor =
                        Anchor(
                            recording = a.recording,
                            markMs = a.markMs,
                            classroom =
                                a.classroom?.let { ClassMarker(type = it.type, part = it.part) },
                        ),
                ),
        )
        check(before.profile.pinned != id && before.receipts.none { it.entry == id })
        check(before.items.none { x -> x.links.any { it.ownerId == id } })
        check(
            before.campus.focusPin?.id != id &&
                before.projects.none { x ->
                    x.includes(id)
                },
        )
        db.remove(id)
        before.copy(items = before.items.filterNot { it.id == id })
    }

    suspend fun delete(id: String, includeLinked: Boolean = false) = write { before ->
        val item = before.entry(id) ?: return@write before
        require(
            item.accessible ||
                includeLinked ||
                item.links.isNotEmpty() ||
                before.items.none { x -> x.links.any { it.ownerId == id } },
        )
        val deleting =
            if (includeLinked)
                before.items.filter { e -> e.id == id || e.links.any { it.ownerId == id } }
            else listOf(item)
        for (x in deleting) {
            db.remove(x.id)
            db.eraseMedia(x.anchor.image)
            db.eraseMedia(x.anchor.document)
            x.artIds.forEach(db::eraseMedia)
        }
        val remaining = before.items - deleting.toSet()
        val retained = before.copy(items = remaining).restrictOrphans().items
        retained.forEachIndexed { i, e -> if (remaining[i] !== e) db.put(e) }
        val receipts = before.receipts.filterNot { r -> deleting.any { x -> x.id == r.entry } }
        if (receipts != before.receipts) db.saveReceipts(receipts)
        before.copy(
            receipts = receipts,
            items = retained,
            profile =
                before.profile.let { p ->
                    if (deleting.any { it.id == p.pinned }) p.copy(pinned = "").also(db::put) else p
                },
        )
    }

    suspend fun lecture(l: Lecture) = write { before ->
        db.put(l)
        before.copy(
            lectures =
                (before.lectures.filterNot { it.id == l.id } + l).sortedByDescending { it.at },
        )
    }

    suspend fun transcripts(id: String, list: List<Extract>) = write { before ->
        val recording = checkNotNull(before.recording(id))
        require(recording.ended)
        val update = recording.copy(extracts = list)
        db.put(update)
        before.copy(lectures = before.lectures.map { if (it.id == id) update else it })
    }

    suspend fun deleteLecture(id: String) = write { before ->
        check(before.recording(id)?.ended == true)
        db.remove(id)
        db.eraseMedia(id)
        val items =
            before.items.map { item ->
                if (item.anchor.recording != id) item
                else {
                    item.draft?.artwork?.let(db::eraseMedia)
                    item
                        .copy(
                            anchor =
                                item.anchor.copy(
                                    recording = "",
                                    classroom = null,
                                    extendMs = 0,
                                    markMs = 0,
                                ),
                            guidance = emptyList(),
                            privateRecall = null,
                            permit = null,
                            privacyEpoch = item.privacyEpoch + 1,
                            source = "",
                            hint = "",
                            chat = emptyList(),
                            memo = "",
                            seenKeys = emptySet(),
                            draft = null,
                            transfer = null,
                        )
                        .also(db::put)
                }
            }
        before.copy(lectures = before.lectures.filterNot { it.id == id }, items = items)
    }

    companion object {
        @Volatile private var instance: Store? = null
        private val local = mutableMapOf<String, java.lang.ref.WeakReference<Store>>()

        suspend fun forAccount(ctx: Context, endpoint: String, user: String): Store {
            val label = "account-" + replicaHash(user + "\n" + endpoint)
            val chosen = synchronized(local) {
                local.entries.removeAll { it.value.get() == null }
                local[label]?.get() ?: Store(ctx.applicationContext, label).also {
                    local[label] = java.lang.ref.WeakReference(it)
                }
            }
            chosen.init()
            return chosen
        }

        fun get(ctx: Context): Store =
            instance
                ?: synchronized(this) {
                    instance ?: Store(ctx.applicationContext).also { instance = it }
                }
    }
}
