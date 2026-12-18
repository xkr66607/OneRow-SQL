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
        val raw = text.encodeToByteArray()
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

    fun put(item: Entry) = put(item.id, "item", item.touched, codec.encodeToString(item))

    fun put(item: Lecture) = put(item.id, "lecture", item.at, codec.encodeToString(item))

    fun put(p: Profile) = put("settings", "settings", 0L, codec.encodeToString(p))

    fun put(s: Campus) = put("campus", "campus", 0L, codec.encodeToString(s))

    fun put(r: AnswerRow) = put("answer/" + r.id, "answer", r.at, codec.encodeToString(r))

    fun put(p: Project) = saveProject(p, null)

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
        val k = dataKey
        readableDatabase
            .rawQuery("SELECT id,kind,payload FROM content ORDER BY sort DESC", null)
            .use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getString(0)
                    val type = rows.getString(1)
                    val s = open(k, "$type/$id", rows.getBlob(2)).decodeToString()
                    when (type) {
                        "item" -> items.add(codec.decodeFromString<Entry>(s))
                        "lecture" -> talks.add(codec.decodeFromString<Lecture>(s))
                        "settings" -> profile = codec.decodeFromString(s)
                        "campus" -> campus = codec.decodeFromString(s)
                        "answer" -> records.add(codec.decodeFromString<AnswerRow>(s))
                        "project" -> projects.add(codec.decodeFromString<Project>(s))
                        "project-index" -> indices.add(codec.decodeFromString<ProjectIndex>(s))
                        "project-page" -> pages[id] = s
                        "sends" -> receipts = codec.decodeFromString(s)
                    }
                }
            }
        indices.mapTo(projects) { it.restore(pages) }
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
        )
    }

    fun remove(id: String) {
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

class Store private constructor(ctx: Context) {
    val db = Vault(ctx)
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
            db.transaction { updated = block(before) }
            data.value = updated
        }
    }

    suspend fun init() =
        withContext(Dispatchers.IO) {
            changes.withLock {
                if (!ok.value) {
                    val snapshot = db.snapshot()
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

    suspend fun beginProject(p: Project) = write { before ->
        check(before.projects.none { it.id == p.id })
        p.origin?.let { check(it.lookup(before) != null) }
        db.put(p)
        before.copy(projects = listOf(p) + before.projects)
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

    suspend fun authorise(note: SendNote, consent: Profile, request: Request, expected: Entry) =
        write { before ->
            val e = checkNotNull(before.entry(note.entry))
            check(
                e == expected &&
                    e.version == note.version &&
                    !e.hidden &&
                    Dialogue.permitted(e, before.profile.enabled),
            )
            check(note.mode == request.mode && note.segments.distinct() == note.segments)
            check(
                before.profile.gateway == consent.gateway &&
                    before.profile.token == consent.token &&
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
        check(before.entry(e.id) == null)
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
            val update = change(old)
            val proposed =
                update.copy(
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
            if (old.protected && !item.protected)
                check(item.links.none { r -> before.entry(r.ownerId)?.protected == true })
            db.put(item)
            val profile =
                if (item.hidden && before.profile.pinned == id)
                    before.profile.copy(pinned = "").also(db::put)
                else before.profile
            val remaining =
                before.items
                    .filterNot { it.id == id }
                    .map { x ->
                        if (!old.protected && item.protected && x.links.any { it.ownerId == id }) {
                            x.copy(protected = true, memo = "", privacyEpoch = x.privacyEpoch + 1)
                                .also(db::put)
                        } else x
                    }
            before.copy(items = listOf(item) + remaining, profile = profile)
        }

    suspend fun restrict(id: String, paused: Boolean) = write { before ->
        val affected =
            Access.apply(before, id, paused)
                .map { it.copy(privacyEpoch = it.privacyEpoch + 1) }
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
                    anchor = Anchor(recording = a.recording, markMs = a.markMs),
                ),
        )
        check(before.profile.pinned != id && before.receipts.none { it.entry == id })
        check(before.items.none { x -> x.links.any { it.ownerId == id } })
        check(
            before.campus.focusPin?.id != id &&
                before.projects.none { x ->
                    x.origin?.id == id || x.draft.ref?.id == id || x.rounds.any { it.ref?.id == id }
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
        val receipts = before.receipts.filterNot { r -> deleting.any { x -> x.id == r.entry } }
        if (receipts != before.receipts) db.saveReceipts(receipts)
        before.copy(
            receipts = receipts,
            items = before.items - deleting.toSet(),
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
                            anchor = item.anchor.copy(recording = ""),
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

        fun get(ctx: Context): Store =
            instance
                ?: synchronized(this) {
                    instance ?: Store(ctx.applicationContext).also { instance = it }
                }
    }
}
