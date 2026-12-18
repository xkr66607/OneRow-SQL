package cn.shiwen.study

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cn.shiwen.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

class MainActivity : ComponentActivity() {
    private val model by viewModels<StudyModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent { StudyApp(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Route each share once. Keep the launch intent free of later students’ excerpts.
        receive(intent)
    }

    override fun onStop() {
        if (!isChangingConfigurations && !LectureService.state.value.background)
            LectureService.pause()
        super.onStop()
    }

    private fun receive(incoming: Intent) {
        if (incoming.action == Intent.ACTION_SEND)
            runCatching {
                if (incoming.type == "text/plain") {
                    val text =
                        incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(16000)?.toString()
                            ?: return
                    model.go(Route(Place.CAPTURE, incoming = text))
                } else {
                    val uri =
                        IntentCompat.getParcelableExtra(
                            incoming,
                            Intent.EXTRA_STREAM,
                            Uri::class.java,
                        ) ?: return
                    if (uri.scheme == "content" && uri.authority != packageName + ".camera")
                        model.go(Route(Place.CAPTURE, uri = uri))
                }
            }
                .onFailure { model.notice("无法读取分享内容，请从应用内重新选择文件。") }
        else if (incoming.getBooleanExtra("lecture", false) && LectureService.state.value.busy)
            model.go(Route(Place.LIVE))
    }
}

enum class Place {
    TODAY,
    LIBRARY,
    COURSES,
    BOOK,
    LESSON,
    PAPER,
    SOLVE,
    SCORE,
    ANSWERS,
    PROJECTS,
    PROJECT,
    TRUST,
    REVIEW,
    ME,
    CAPTURE,
    ITEM,
    TEST,
    RESULT,
    TALK,
    SAMPLES,
    ERRATA,
    LIVE,
    RECORDING,
    AI_SETTINGS,
    PRIVACY,
    MEMORIES,
    REVISE,
    SOURCE,
    SEARCH,
    CARD,
    COMPARE,
    CORRECT,
    TRANSFER,
    JOURNAL,
    LICENSES,
}

data class Route(
    val place: Place,
    val id: String = "",
    val opt: String = "",
    val n: Int = 0,
    val uri: Uri? = null,
    val incoming: String = "",
    val nonce: String = uid(),
)

class StudyModel(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    lateinit var catalog: Catalogue
        private set

    lateinit var packs: Map<String, RoomPack>
        private set

    var contentReady by mutableStateOf(false)
        private set

    internal var creatingProject = false
    val messages = Channel<String>(20)
    var stack by mutableStateOf(listOf(Route(Place.TODAY)))
        private set

    var startupError by mutableStateOf(false)
        private set

    val route
        get() = stack.last()

    var today by mutableLongStateOf(day())

    init {
        boot()
    }

    fun boot() = viewModelScope.launch {
        startupError = false
        try {
            withContext(Dispatchers.IO) {
                val assets = getApplication<Application>().assets
                fun asset(name: String) =
                    assets.open(name + ".json").bufferedReader().use { it.readText() }
                catalog =
                    Catalogue(
                        listOf("linear", "calculus", "physics", "policy", "systems").map {
                            codec.decodeFromString<Book>(asset(it))
                        },
                    )
                packs = codec.decodeFromString<Map<String, RoomPack>>(asset("paths"))
            }
            store.init()
            contentReady = true
        } catch (_: Exception) {
            startupError = true
        }
    }

    fun notice(s: String) {
        messages.trySend(s)
    }

    fun go(r: Route) {
        if (r.copy(nonce = route.nonce) == route) return
        stack = stack + r
    }

    fun go(place: Place, id: String = "", opt: String = "", n: Int = 0) =
        go(Route(place, id, opt, n))

    fun replace(place: Place, id: String = "", opt: String = "", n: Int = 0) {
        stack = stack.dropLast(1) + Route(place, id, opt, n)
    }

    fun home(place: Place = Place.TODAY) {
        stack = listOf(Route(place))
    }

    fun back() {
        if (stack.size > 1) stack = stack.dropLast(1) else home()
    }

    fun item(id: String) {
        val existing = stack.indexOfLast { it.place == Place.ITEM && it.id == id }
        if (existing >= 0) stack = stack.take(existing + 1) else go(Place.ITEM, id)
    }

    fun job(action: suspend Store.() -> Unit): Job = viewModelScope.launch {
        try {
            store.action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notice("操作没有完成。请检查可用空间、授权和材料状态后重试。")
        }
    }

    fun edit(e: Entry, change: (Entry) -> Entry) = job { edit(e.id, change = change) }

    fun openSample(kind: Kind, scene: String = Lessons.scenes.first()) {
        val existing =
            store.shelf.value.items.firstOrNull {
                it.kind == kind &&
                    it.sample &&
                    (kind != Kind.ANALOGY || it.lastContext == scene) &&
                    !it.hidden
            }
        if (existing != null) {
            item(existing.id)
            return
        }
        val e = Lessons.sample(kind, scene)
        job {
            insert(e)
            item(e.id)
        }
    }

    fun startTest(e: Entry, variant: Int = e.draft?.let { e.draftVariant } ?: e.nextVariant) =
        go(Place.TEST, e.id, n = variant)
}

@Composable
fun StudyApp(vm: StudyModel) {
    val shelf by vm.store.shelf.collectAsStateWithLifecycle()
    val unlocked by vm.store.ready.collectAsStateWithLifecycle()
    val ready = unlocked && vm.contentReady
    val current = vm.route
    val activity = androidx.activity.compose.LocalActivity.current
    val sensitive = shelf.items.any { it.protected }
    val masked =
        current.place in listOf(Place.AI_SETTINGS, Place.TRUST) ||
            shelf.entry(current.id)?.let { it.protected || !it.accessible } == true ||
            (sensitive &&
                current.place in
                    setOf(
                        Place.JOURNAL,
                        Place.COMPARE,
                        Place.CORRECT,
                        Place.RECORDING,
                        Place.LIVE,
                        Place.SEARCH,
                        Place.LIBRARY,
                    ))
    DisposableEffect(masked) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (masked) activity?.window?.addFlags(flag) else activity?.window?.clearFlags(flag)
        onDispose {}
    }
    val snacks = remember { SnackbarHostState() }
    val mic by LectureService.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) {
        for (m in vm.messages) {
            snacks.showSnackbar(m, duration = SnackbarDuration.Short)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            vm.today = day()
            delay(15000)
        }
    }
    if (ready) CourseTimer(vm, shelf.campus.session)
    BackHandler(enabled = vm.stack.size > 1 || current.place != Place.TODAY) { vm.back() }
    MaterialTheme(colorScheme = Palette) {
        Surface(color = Milk, modifier = Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(Modifier.fillMaxHeight().widthIn(max = 720.dp).fillMaxWidth()) {
                    if (mic.busy && current.place !in listOf(Place.LIVE, Place.TODAY))
                        NowRecording(vm, mic)
                    if (ready) BackToProject(vm, shelf, current)
                    Box(Modifier.weight(1f)) {
                        when {
                            vm.startupError ->
                                FailurePane("本机笔记未能解锁", "旧文件仍保留。请检查设备存储或密钥，不要清除应用数据。", "重试") {
                                    vm.boot()
                                }
                            !ready ->
                                CircularProgressIndicator(
                                    Modifier.align(Alignment.Center),
                                    color = Pine,
                                )
                            else ->
                                AnimatedContent(
                                    current,
                                    transitionSpec = {
                                        (fadeIn(tween(175)) +
                                                slideInVertically(tween(185)) { it / 45 })
                                            .togetherWith(fadeOut(tween(95)))
                                    },
                                    label = "页面切换",
                                ) { r ->
                                    PageContent(r, shelf, vm)
                                }
                        }
                    }
                    // Give transient feedback its own space so it never intercepts a review action.
                    SnackbarHost(snacks, Modifier.fillMaxWidth()) {
                        Snackbar(it, containerColor = Ink, contentColor = PaperWhite)
                    }
                    if (
                        ready &&
                            current.place in
                                listOf(
                                    Place.TODAY,
                                    Place.COURSES,
                                    Place.LIBRARY,
                                    Place.REVIEW,
                                    Place.ME,
                                )
                    )
                        Dock(
                            vm,
                            current.place,
                            shelf.personalDue(vm.today).size +
                                vm.catalog.due(shelf.campus, vm.today).size,
                        )
                }
            }
        }
    }
}

@Composable
private fun PageContent(r: Route, shelf: Shelf, vm: StudyModel) {
    val e = shelf.entry(r.id)
    when (r.place) {
        Place.TODAY -> {
            val activeLecture by LectureService.state.collectAsStateWithLifecycle()
            if (activeLecture.busy) Live(vm, shelf, r) else Today(vm, shelf)
        }
        Place.LIBRARY,
        Place.SEARCH -> Library(vm, shelf, r)
        Place.COURSES -> BooksPage(vm, shelf)
        Place.BOOK,
        Place.LESSON,
        Place.PAPER,
        Place.SOLVE,
        Place.SCORE,
        Place.ANSWERS -> CoursePage(vm, shelf, r)
        Place.PROJECTS,
        Place.PROJECT -> ProjectsPage(vm, shelf, r)
        Place.TRUST -> TrustPage(vm, shelf)
        Place.REVIEW -> Reviews(vm, shelf)
        Place.ME -> AccountPage(vm, shelf)
        Place.SAMPLES -> Samples(vm)
        Place.CAPTURE -> Capture(vm, r, shelf)
        Place.ERRATA -> Errata(vm, shelf)
        Place.LIVE -> Live(vm, shelf, r)
        Place.RECORDING -> RecordingPage(vm, shelf, r.id)
        Place.AI_SETTINGS -> Settings(vm, shelf.profile)
        Place.PRIVACY -> Privacy(vm, shelf)
        Place.JOURNAL -> Journal(vm, shelf)
        Place.LICENSES -> OpenSource(vm)
        Place.MEMORIES -> Memories(vm, shelf)
        Place.COMPARE -> ComparePage(vm, shelf)
        else ->
            if (e == null) FailurePane("记录已移除", "这条疑问已不在本机。", "回到今日") { vm.home() }
            else if (!e.accessible) PausedSource(vm, shelf, e)
            else
                when (r.place) {
                    Place.ITEM -> Detail(vm, shelf, e)
                    Place.TEST -> Exam(vm, e, r.n)
                    Place.RESULT -> Results(vm, e, r.opt)
                    Place.TALK -> Conversation(vm, shelf, e)
                    Place.REVISE -> Revise(vm, e)
                    Place.SOURCE -> SourcePage(vm, shelf, e)
                    Place.CARD -> MakeCard(vm, e, r, shelf.profile.enabled)
                    Place.CORRECT -> CorrectSource(vm, shelf, e)
                    Place.TRANSFER -> PairTransfer(vm, e, r, shelf.profile.enabled)
                    else -> Unit
                }
    }
}
