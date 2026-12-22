package cn.shiwen.study

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun Cinema(vm: StudyModel, s: Shelf, r: Route) {
    val here = s.films.firstOrNull { it.id == r.id }
    if (r.place == Place.FILMS) MovieShelf(vm, s)
    else if (here == null)
        FailurePane("找不到这份作品", "原件可能已被移除。", "返回网课与作品") { vm.replace(Place.FILMS) }
    else key(here.id) { ScreenRoom(vm, s, here) }
}

@Composable
private fun MovieShelf(vm: StudyModel, s: Shelf) {
    val context = LocalContext.current
    var busy by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var remove by remember { mutableStateOf<Footage?>(null) }
    val scope = rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    busy = "检查媒体…"
                    err = ""
                    try {
                        val file = LocalVideo.open(context, uri)
                        val prev = s.films.firstOrNull { it.digest == file.digest }
                        val keep = LocalVideo.remember(context, uri)
                        try {
                            if (prev == null) vm.store.addMovie(file)
                            else {
                                vm.store.movie(prev.id) { it.copy(uri = file.uri) }
                                if (
                                    prev.uri != file.uri &&
                                        s.films.none { it.id != prev.id && it.uri == prev.uri }
                                )
                                    LocalVideo.release(context, prev.uri.toUri())
                            }
                        } catch (t: Exception) {
                            if (s.films.none { it.uri == file.uri })
                                LocalVideo.release(context, uri)
                            throw t
                        }
                        if (!keep) vm.notice("设备未授予长期读取权限。下次可能需要重选原件。")
                        else if (prev != null) vm.notice("是同一份文件，接着上次的记录打开。")
                        vm.go(Place.FILM, prev?.id ?: file.id)
                    } catch (t: CancellationException) {
                        throw t
                    } catch (_: Exception) {
                        err = "无法读取。请选择本机支持的音视频（0.3 秒到 24 小时，最多 4 GiB）。检查存储空间和读取授权。"
                    } finally {
                        busy = ""
                    }
                }
        }
    remove?.let { movie ->
        Confirm("移除这份记录？", "字幕、学习清单和涉及它的对照会删除。保留系统原件与独立疑问。", "移除记录", true, { remove = null }) {
            remove = null
            vm.job {
                removeMovie(movie.id)
                if (shelf.value.films.none { it.uri == movie.uri })
                    LocalVideo.release(context, movie.uri.toUri())
            }
        }
    }
    val list =
        remember(query, s.films) {
            s.films.filter { x ->
                query.isBlank() ||
                    x.title.contains(query.trim(), true) ||
                    x.findFilmHits(query, 1).isNotEmpty()
            }
        }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "网课与作品")
        LazyColumn(
            contentPadding = PaddingValues(start = Sides, end = Sides, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Panel(bg = Night) {
                    Caption("本机学习　·　不上传", color = Bud)
                    Head("把一节课变成能反复练的片段", 22, color = PaperWhite)
                    Body("导入已获准使用的本机视频或音频。不复制原件，保留时间和学习记录。", 15, PaperWhite)
                    Action(
                        busy.ifBlank { "选本地文件" },
                        tint = Lime,
                        fg = Ink,
                        enabled = busy.isEmpty(),
                    ) {
                        picker.launch(arrayOf("audio/*", "video/*"))
                    }
                }
            }
            if (err.isNotBlank()) item { Notice(err, tone = Sand) }
            item {
                Section("本机记录 · " + list.size)
                if (s.films.isNotEmpty()) Field(query, { query = it }, "检索视频和笔记", max = 100)
            }
            items(list, key = { it.id }) { movie ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f)
                            .clickable { vm.go(Place.FILM, movie.id) }
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Label(movie.title, 17)
                        Caption(
                            Footage.time(movie.position) +
                                " / " +
                                Footage.time(movie.duration) +
                                "　" +
                                movie.cues.size +
                                " 句字幕 · " +
                                movie.notes.size +
                                " 处标记",
                        )
                        LinearProgressIndicator(
                            progress = { movie.position.toFloat() / movie.duration },
                            modifier = Modifier.fillMaxWidth(),
                            color = Pine,
                            trackColor = Mist,
                        )
                    }
                    IconTouch(Icons.Outlined.Delete, "移除网课 " + movie.title) { remove = movie }
                }
                if (query.isNotBlank()) {
                    var limit by remember(movie.id, query) { mutableIntStateOf(4) }
                    val hits =
                        remember(movie, query, limit) { movie.findFilmHits(query, limit + 1) }
                    hits.take(limit).forEach { hit ->
                        Link(
                            Footage.time(hit.span.start, true) + " · " + hit.kind + "　" + hit.line,
                        ) {
                            val before = vm.route.nonce
                            vm.job {
                                this.movie(movie.id) { current ->
                                    require(
                                        current.digest == movie.digest &&
                                            current.updated == movie.updated,
                                    )
                                    current.jumpToHit(hit)
                                }
                                if (
                                    vm.route.nonce == before &&
                                        shelf.value.films.any { it.id == movie.id }
                                )
                                    vm.go(Place.FILM, movie.id)
                            }
                        }
                    }
                    if (hits.size > limit) Link("更多匹配时间点") { limit += 6 }
                }
            }
            item {
                if (list.isEmpty())
                    Notice(if (query.isEmpty()) "还没存过片段。导入文件后，在想回听的位置标记。" else "没有匹配的本机记录。")
            }
        }
    }
}

@Stable
class VideoDeck(private val ctx: Context, val f: Footage) {
    var uri by mutableStateOf<Uri?>(null)
    var loading by mutableStateOf(true)
    var ready by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var position by mutableLongStateOf(f.position)
    var error by mutableStateOf("")
    var laps by mutableIntStateOf(0)
    var ignored by mutableStateOf(false)
    var takingNotes by mutableStateOf(false)
    var interval by mutableStateOf(f.window)
    var speed by mutableFloatStateOf(f.speed)
    var loop by mutableStateOf(f.loop)
    var pauseAtEnd by mutableStateOf(f.stop)
    var linked by mutableStateOf(false)
    var upcoming by mutableStateOf<List<SectionTime>>(emptyList())
    private var screen: VideoView? = null
    private var engine: MediaPlayer? = null
    var muted by mutableStateOf(false)
    var waiting by mutableStateOf(false)
    val visited = mutableSetOf<String>()
    var item by mutableStateOf<String?>(null)
    var returnToNote by mutableStateOf<String?>(null)

    suspend fun check(candidate: Uri = f.uri.toUri()): Boolean {
        loading = true
        error = ""
        return try {
            val found = LocalVideo.open(ctx, candidate)
            if (found.digest != f.digest || found.bytes != f.bytes) {
                error = "内容与原片不符。时间与笔记没有变化。"
                false
            } else {
                uri = candidate
                true
            }
        } catch (t: CancellationException) {
            throw t
        } catch (_: Exception) {
            error = "无法读取原件。重新选择同一文件后继续，字幕和笔记保留。"
            false
        } finally {
            loading = false
        }
    }

    fun init(view: VideoView) {
        screen = view
        view.setOnErrorListener { _, _, _ ->
            error = "播放器不能读取这段文件。文字记录仍可使用。"
            ready = false
            playing = false
            true
        }
        view.setOnPreparedListener { mp ->
            engine = mp
            ready = true
            volume(muted)
            mp.setOnSeekCompleteListener { waiting = false }
            locate(position)
        }
        view.setOnCompletionListener {
            playing = false
            position = f.duration
            if (loop) {
                laps++
                play(interval, true)
            } else if (upcoming.isNotEmpty()) advance()
        }
        view.setVideoURI(uri)
    }

    fun volume(mute: Boolean) {
        muted = mute
        val vol = if (mute) 0f else 1f
        runCatching { engine?.setVolume(vol, vol) }
    }

    fun pause() {
        runCatching { screen?.pause() }
        playing = false
    }

    fun locate(p: Long) {
        position = p.coerceIn(0, f.duration)
        val player = engine ?: return
        runCatching {
            waiting = true
            player.seekTo(position, MediaPlayer.SEEK_CLOSEST)
        }
            .onFailure { waiting = false }
    }

    fun go() {
        if (!ready) return
        runCatching {
            if ((loop || pauseAtEnd) && !interval.matches(position)) locate(interval.start)
            screen?.start()
            engine?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }
            playing = true
        }
            .onFailure {
                pause()
                error = "无法使用当前速度播放，试试原速。"
            }
    }

    fun play(t: SectionTime, repeat: Boolean = false, run: Boolean = true, stop: Boolean = true) {
        pause()
        if (t != interval) laps = 0
        interval = t
        loop = repeat
        pauseAtEnd = stop
        upcoming = emptyList()
        locate(t.start)
        if (run) go()
    }

    fun playlist(list: List<SectionTime>) {
        if (list.isEmpty() || !ready) return
        play(list.first())
        upcoming = list.drop(1)
    }

    private fun advance() {
        if (upcoming.isNotEmpty()) playlist(upcoming)
        else {
            pause()
            locate(interval.end)
        }
    }

    fun beat(notes: List<Bookmark>) {
        if (!playing || waiting || !ready) return
        val before = position
        position =
            runCatching { screen?.currentPosition?.toLong()?.coerceIn(0, f.duration) }.getOrNull()
                ?: before
        val check =
            if (linked) null
            else
                notes.firstOrNull { n ->
                    n.draft.question.isNotBlank() &&
                        n.id !in visited &&
                        before <= n.span.end &&
                        position + 22 >= n.span.end &&
                        position - before < 1600
                }
        when {
            check != null -> {
                pause()
                visited += check.id
                item = check.id
            }
            linked -> Unit
            position + 22 >= interval.end && loop -> {
                laps++
                locate(interval.start)
            }
            position + 22 >= interval.end && pauseAtEnd -> advance()
        }
    }

    fun save(vm: StudyModel) {
        val a = position
        val t = interval
        val sp = speed
        val repeat = loop
        val stop = pauseAtEnd
        vm.job {
            movie(f.id) {
                it.copy(position = a, window = t, speed = sp, loop = repeat, stop = stop)
            }
        }
    }

    fun release() {
        pause()
        screen?.stopPlayback()
        screen = null
        engine = null
        ready = false
        waiting = false
    }
}

@Composable
fun DeckView(vm: StudyModel, deck: VideoDeck, relink: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    if (deck.check(uri)) {
                        val keep = LocalVideo.remember(ctx, uri)
                        vm.store.movie(deck.f.id) { it.copy(uri = uri.toString()) }
                        if (!keep) vm.notice("设备未授予长期读取权限，下次可能需要重选。")
                        if (vm.store.shelf.value.films.none { it.uri == deck.f.uri })
                            LocalVideo.release(ctx, deck.f.uri.toUri())
                    }
                }
        }
    LaunchedEffect(deck) { deck.check() }
    val life = LocalLifecycleOwner.current
    DisposableEffect(life, deck) {
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                deck.pause()
                if (relink) deck.save(vm)
            }
        }
        life.lifecycle.addObserver(watcher)
        onDispose {
            life.lifecycle.removeObserver(watcher)
            if (relink) deck.save(vm)
            deck.release()
        }
    }
    if (deck.loading) Caption("正在核对原件…")
    if (deck.uri != null && !deck.loading) {
        AndroidView(
            factory = { c -> VideoView(c).also { deck.init(it) } },
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .aspectRatio(16f / 9)
                    .background(Color.Black),
        )
    }
    if (deck.error.isNotBlank()) {
        Notice(deck.error, tone = Sand)
        LightAction("重新关联原片") { pick.launch(arrayOf("video/*", "audio/*")) }
    }
}

@Composable
fun SeekStrip(deck: VideoDeck, control: Boolean = true) {
    var marker by remember { mutableStateOf<Float?>(null) }
    Slider(
        value = marker ?: deck.position.toFloat(),
        onValueChange = { marker = it },
        onValueChangeFinished = {
            marker?.let { deck.locate(it.toLong()) }
            marker = null
        },
        valueRange = 0f..deck.f.duration.toFloat(),
        enabled = deck.ready && control,
        modifier = Modifier.semantics { contentDescription = "播放位置" },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Caption(
            Footage.time(marker?.toLong() ?: deck.position) + " / " + Footage.time(deck.f.duration),
            Modifier.weight(1f),
        )
        Link("退 5 秒") { if (control) deck.locate(deck.position - 5000) }
        Link("进 5 秒") { if (control) deck.locate(deck.position + 5000) }
    }
}

@Composable
fun CutPlayer(
    vm: StudyModel,
    f: Footage,
    d: VideoDeck,
    rows: List<Pair<Int, CaptionLine>>,
    other: VideoDeck?,
) {
    val current by
        remember(rows, d) {
            derivedStateOf { rows.lastOrNull { it.second.range.matches(d.position) }?.second }
        }
    Column(Modifier.fillMaxWidth().clip(Mini).background(Night)) {
        Row {
            Box(Modifier.weight(1f)) { DeckView(vm, d) }
            if (other != null)
                key(other) { Box(Modifier.weight(1f)) { DeckView(vm, other, false) } }
        }
        Body(
            current?.body ?: if (rows.isEmpty()) "可以导入字幕或标记时段" else "这里没有字幕",
            16,
            PaperWhite,
            Modifier.padding(12.dp),
        )
    }
    Link(if (d.muted) "恢复原声" else "网课静音") { d.volume(!d.muted) }
    SeekStrip(d, !d.linked)
    fun mark(a: Boolean) {
        val x = d.position
        val start =
            when {
                a -> x
                d.interval.start < x -> d.interval.start
                else -> maxOf(0, x - 10000)
            }
        val end =
            when {
                !a -> x
                d.interval.end > x -> d.interval.end
                else -> minOf(f.duration, x + 10000)
            }
        if (end - start < 200) {
            vm.notice("片段至少留 0.2 秒。")
            return
        }
        d.interval = SectionTime(start, end)
        d.loop = false
        d.pauseAtEnd = false
        d.upcoming = emptyList()
        d.save(vm)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Action(
            if (d.playing) "暂停" else "播放",
            Modifier.weight(1.2f),
            enabled = d.ready && !d.linked,
        ) {
            if (d.playing) {
                d.pause()
                d.save(vm)
            } else d.go()
        }
        LightAction("起点", Modifier.weight(1f), enabled = d.ready && !d.linked) { mark(true) }
        LightAction("终点", Modifier.weight(1f), enabled = d.ready && !d.linked) { mark(false) }
        LightAction(
            if (d.loop) "止循环" else "循环",
            Modifier.weight(1.2f),
            enabled = d.ready && !d.linked,
        ) {
            if (d.loop) {
                d.loop = false
                d.pauseAtEnd = false
            } else d.play(d.interval, true)
            d.save(vm)
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
            Choose("$speed×", d.speed == speed) {
                if (!d.linked) {
                    d.speed = speed
                    if (d.playing) d.go()
                    d.save(vm)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Link("精听 " + d.interval.range, Modifier.weight(1f)) {
            if (!d.linked) {
                d.play(d.interval)
                d.save(vm)
            }
        }
        Link("继续原课") {
            if (!d.linked) {
                d.loop = false
                d.pauseAtEnd = false
                d.upcoming = emptyList()
                d.go()
                d.save(vm)
            }
        }
    }
    if (d.upcoming.isNotEmpty()) Caption("清单后面还有 " + d.upcoming.size + " 段")
}

@Composable
private fun ScreenRoom(vm: StudyModel, s: Shelf, f: Footage) {
    val ctx = LocalContext.current
    val silent = LocalComfort.current.quiet
    val d = remember(f.id) { VideoDeck(ctx, f).apply { muted = silent } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var vtt by remember { mutableStateOf(false) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null)
                vm.job {
                    withContext(Dispatchers.IO) {
                        val data = if (vtt) f.vtt() else f.report()
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(data.encodeToByteArray())
                        }
                    }
                    vm.notice("已导出")
                }
        }
    val rows = remember(f.cues, f.shift) { f.timeline() }
    val notes by rememberUpdatedState(f.notes)
    LaunchedEffect(d, d.playing) {
        var saved = d.position
        while (d.playing) {
            delay(60)
            d.beat(notes)
            if (kotlin.math.abs(d.position - saved) > 4500) {
                saved = d.position
                d.save(vm)
            }
        }
        if (d.ready) d.save(vm)
    }
    var comparison by rememberSaveable { mutableStateOf(s.films.firstOrNull { it.id != f.id }?.id) }
    val other =
        if (tab != 3) null
        else
            s.films
                .find { it.id == comparison }
                ?.let { item -> remember(comparison) { VideoDeck(ctx, item) } }
    val n = f.notes.find { it.id == d.item }
    if (n != null) AnswerOverlay(vm, f, n, d)
    FlowPage(
        vm,
        "网课与作品",
        actions = {
            Link("导出笔记") {
                vtt = false
                save.launch("拾问-视频片段笔记.txt")
            }
        },
    ) {
        Label(f.title)
        CutPlayer(vm, f, d, rows, other)
        if (d.takingNotes && s.term.nag) {
            Caption("已说明在抄笔记，本次播放不再提议记录疑问。")
            Link("撤销说明") {
                d.ignored = false
                d.takingNotes = false
            }
            Link("关闭此类提醒") { vm.job { agenda { it.copy(nag = false) } } }
        }
        if (d.laps >= 3 && !d.ignored && s.term.nag) {
            Notice("这段已循环三次。想记个问题吗？回看不会降低掌握记录。")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Link("记下这段") {
                    d.ignored = true
                    d.pause()
                    tab = 2
                }
                Link("我在抄笔记") {
                    d.ignored = true
                    d.takingNotes = true
                    vm.notice("本次不再提醒，学习判断不变。")
                }
                Link("关闭此类提醒") { vm.job { agenda { it.copy(nag = false) } } }
            }
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            listOf("精听", "章节清单", "标疑与插题", "对照作品").forEachIndexed { i, x ->
                Choose(x, i == tab) { tab = i }
            }
        }
        when (tab) {
            0 ->
                SubtitleTools(vm, f, d, rows, { tab = 2 }) {
                    vtt = true
                    save.launch("拾问-校订字幕.vtt")
                }
            1 -> PlanSections(vm, f, d)
            2 -> ClipNotes(vm, f, d, rows)
            else -> ComparePractice(vm, f, d, s, other) { comparison = it }
        }
    }
}
