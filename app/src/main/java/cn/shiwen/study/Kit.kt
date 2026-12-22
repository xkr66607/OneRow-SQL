package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*

val Pine = Color(0xFF105845)
val Night = Color(0xFF0E493D)
val Ink = Color(0xFF162F28)
val Sub = Color(0xFF52685F)
val Fine = Color(0xFF63776E)
val Mist = Color(0xFFDFE7DF)
val Milk = Color(0xFFFAFAF6)
val PaperWhite = Color(0xFFFFFFFF)
val Lime = Color(0xFFE3FB95)
val Celery = Color(0xFFEDF6D6)
val Bud = Color(0xFFE2F1E9)
val Sand = Color(0xFFFFEDD8)
val Ochre = Color(0xFF9B521E)
val Sky = Color(0xFFE4F1F7)
val Ocean = Color(0xFF236083)
val Purple = Color(0xFF65509A)
val Lilac = Color(0xFFF0EBFC)
val Red = Color(0xFFA0382C)
val SoftRed = Color(0xFFFFEDE8)
val Palette =
    lightColorScheme(
        primary = Pine,
        onPrimary = PaperWhite,
        secondary = Night,
        background = Milk,
        onBackground = Ink,
        surface = PaperWhite,
        onSurface = Ink,
        surfaceVariant = Bud,
        onSurfaceVariant = Sub,
        primaryContainer = Bud,
        onPrimaryContainer = Pine,
        outline = Mist,
        error = Red,
    )
val Display = FontFamily(Font(R.font.shiwen_display, FontWeight.Bold))
val Rounded = RoundedCornerShape(18.dp)
val Mini = RoundedCornerShape(12.dp)
val Sides = 20.dp

fun formatTime(at: Long, pattern: String = "M月d日 HH:mm"): String =
    Instant.ofEpochMilli(at)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA))

fun stamp(ms: Long): String {
    val sec = ms.coerceAtLeast(0) / 1000
    return if (sec >= 3600) "%d:%02d:%02d".format(Locale.ROOT, sec / 3600, sec / 60 % 60, sec % 60)
    else "%02d:%02d".format(Locale.ROOT, sec / 60, sec % 60)
}

fun dayName(d: Long, today: Long) =
    when (d - today) {
        0L -> "今天"
        1L -> "明天"
        -1L -> "昨天"
        else -> d.date().format(DateTimeFormatter.ofPattern("M月d日"))
    }

fun dayTitle(today: Long) =
    today.date().format(DateTimeFormatter.ofPattern("M 月 d 日    EEEE", Locale.CHINA))

fun Kind.icon() =
    when (this) {
        Kind.RATIO -> Icons.Outlined.QueryStats
        Kind.HISTORY -> Icons.Outlined.HistoryEdu
        Kind.NOTE -> Icons.AutoMirrored.Outlined.StickyNote2
        Kind.CLOZE -> Icons.Outlined.SpaceBar
        Kind.COVER -> Icons.Outlined.CropFree
        Kind.ANALOGY -> Icons.Outlined.Code
    }

fun Kind.tones() =
    when (this) {
        Kind.HISTORY -> Sand to Ochre
        Kind.RATIO -> Bud to Pine
        Kind.NOTE -> Sky to Ocean
        Kind.CLOZE,
        Kind.ANALOGY -> Lilac to Purple
        Kind.COVER -> Celery to Pine
    }

@Composable
fun Head(s: String, size: Int = 23, modifier: Modifier = Modifier, color: Color = Ink) {
    Text(
        s,
        modifier.semantics { heading() },
        fontFamily = Display,
        fontSize = size.sp,
        lineHeight = (size * 1.39).sp,
        fontWeight = FontWeight.Bold,
        color = color,
    )
}

@Composable
fun Label(
    s: String,
    size: Int = 16,
    color: Color = Ink,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
) {
    Text(
        s,
        modifier,
        fontSize = size.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        lineHeight = (size * 1.43).sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Body(
    s: String,
    size: Int = 15,
    color: Color = Ink,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
) {
    Text(
        s,
        modifier,
        fontSize = size.sp,
        lineHeight = (size * 1.56).sp,
        color = color,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Caption(s: String, modifier: Modifier = Modifier, color: Color = Sub) =
    Body(s, 13, color, modifier)

@Composable
fun Glyph(icon: ImageVector, bg: Color = Bud, fg: Color = Pine, size: Int = 44, sz: Int = 23) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3.2).dp)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(sz.dp), tint = fg)
    }
}

@Composable
fun IconTouch(
    icon: ImageVector,
    desc: String,
    bg: Color = Color.Transparent,
    fg: Color = Ink,
    onClick: () -> Unit,
) {
    IconButton(onClick, modifier = Modifier.size(48.dp)) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, desc, Modifier.size(23.dp), fg)
        }
    }
}

@Composable
fun Chip(text: String, bg: Color = Bud, fg: Color = Pine) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        color = fg,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
}

@Composable
fun Choose(label: String, selected: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    val bg = if (selected) Pine else PaperWhite
    Box(
        modifier
            .heightIn(min = 46.dp)
            .clip(Mini)
            .background(bg)
            .border(1.dp, if (selected) Pine else Mist, Mini)
            .semantics { this.selected = selected }
            .clickable(role = RoleButton, onClick = click)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(label, 14, if (selected) PaperWhite else Sub)
    }
}

private val RoleButton = androidx.compose.ui.semantics.Role.Button

@Composable
fun Action(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = Pine,
    fg: Color = PaperWhite,
    onClick: () -> Unit,
) {
    Button(
        withPressFeedback(onClick),
        modifier = modifier.heightIn(min = 50.dp),
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = tint,
                contentColor = fg,
                disabledContainerColor = Mist,
                disabledContentColor = Fine,
            ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun LightAction(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = Pine,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick,
        modifier = modifier.heightIn(min = 49.dp),
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, Mist),
        colors =
            ButtonDefaults.outlinedButtonColors(contentColor = tint, containerColor = PaperWhite),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(19.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun Link(s: String, modifier: Modifier = Modifier, color: Color = Pine, onClick: () -> Unit) {
    TextButton(
        onClick,
        modifier.heightIn(min = 43.dp),
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp),
    ) {
        Label(s, 14, color)
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    bg: Color = PaperWhite,
    pad: Int = 16,
    gap: Int = 10,
    onClick: (() -> Unit)? = null,
    border: Boolean = (bg == PaperWhite),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Rounded)
            .background(bg)
            .then(if (border) Modifier.border(1.dp, Mist, Rounded) else Modifier)
            .then(
                if (onClick == null) Modifier
                else Modifier.clickable(role = RoleButton, onClick = onClick),
            )
            .padding(pad.dp),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
        content = content,
    )
}

@Composable
fun Section(s: String, action: String = "", onClick: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 37.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Head(s, 19, Modifier.weight(1f))
        if (action.isNotEmpty()) Link(action, onClick = onClick)
    }
}

@Composable
fun Notice(
    message: String,
    title: String = "",
    tone: Color = Bud,
    icon: ImageVector = Icons.Outlined.Info,
) {
    val tint =
        when (tone) {
            Sand -> Ochre
            SoftRed -> Red
            Sky -> Ocean
            else -> Pine
        }
    Row(
        Modifier.fillMaxWidth().clip(Mini).background(tone).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(18.dp), tint)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (title.isNotEmpty()) Label(title, 14, tint)
            Body(message, 14, Ink)
        }
    }
}

/** Reveal both the single-line editor and its action when the IME reduces the scroll area. */
@Composable
internal fun EditorAndAction(content: @Composable ColumnScope.() -> Unit) {
    val reveal = remember { BringIntoViewRequester() }
    var editing by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(editing, keyboard, height) {
        if (editing && height > 0) {
            withFrameNanos {}
            reveal.bringIntoView()
        }
    }
    Column(
        Modifier.fillMaxWidth()
            .bringIntoViewRequester(reveal)
            .onSizeChanged { height = it.height }
            .onFocusChanged { editing = it.hasFocus }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Field(
    value: String,
    set: (String) -> Unit,
    label: String,
    placeholder: String = "",
    lines: Int = 1,
    max: Int = 1200,
    password: Boolean = false,
    single: Boolean = lines == 1,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value,
        { set(it.take(max)) },
        Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
            // A multiline field otherwise inserts a tab and traps keyboard-only users.
            if (event.key != Key.Tab || event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) {
                false
            } else {
                if (event.type == KeyEventType.KeyDown) {
                    focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                }
                true
            }
        },
        label = { Text(label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder =
            if (placeholder.isNotBlank()) {
                { Body(placeholder, 14, Fine) }
            } else null,
        singleLine = single,
        minLines = lines,
        maxLines = if (single) 1 else maxOf(lines, 9),
        textStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 24.sp, color = Ink),
        shape = RoundedCornerShape(14.dp),
        visualTransformation =
            if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            if (password) KeyboardOptions(keyboardType = KeyboardType.Password)
            else KeyboardOptions.Default,
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = PaperWhite,
                focusedContainerColor = PaperWhite,
                unfocusedBorderColor = Color(0xFFBCCBC2),
                unfocusedLabelColor = Sub,
            ),
    )
}

@Composable
fun Toggle(title: String, checked: Boolean, desc: String = "", change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = title }
            .toggleable(value = checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Label(title, 15)
            if (desc.isNotEmpty()) Caption(desc)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun LineItem(
    title: String,
    icon: ImageVector,
    detail: String = "",
    tone: Pair<Color, Color> = Bud to Pine,
    click: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(Mini)
            .clickable(role = RoleButton, onClick = click)
            .padding(vertical = 9.dp, horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, tone.first, tone.second, 40, 21)
        Column(Modifier.weight(1f)) {
            Label(title, 15)
            if (detail.isNotEmpty()) Body(detail, 13, Sub, lines = 2)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(21.dp), Fine)
    }
}

@Composable
fun Header(
    vm: StudyModel,
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTouch(Icons.AutoMirrored.Outlined.ArrowBack, "返回") { if (onBack != null) onBack() else vm.back() }
        Label(title, 18, modifier = Modifier.weight(1f), lines = 1)
        actions()
    }
}

@Composable
fun FlowPage(
    vm: StudyModel,
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    footer: @Composable () -> Unit = {},
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Header(vm, title, onBack, actions)
        Column(
            Modifier.weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Sides)
                .padding(top = 9.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            content = content,
        )
        footer()
    }
}

@Composable
fun Foot(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(PaperWhite)
            .padding(horizontal = Sides, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun FailurePane(title: String, desc: String, label: String, act: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(Icons.Outlined.AutoStories)
        Head(title)
        Body(desc, color = Sub)
        Action(label, onClick = act)
    }
}

// close() clears the dialog before action(). Capture the selected ID when composing the dialog.
@Composable
fun Confirm(
    title: String,
    text: String,
    yes: String,
    danger: Boolean = false,
    close: () -> Unit,
    action: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Head(title, 20) },
        text = { Body(text, 15, Sub) },
        containerColor = PaperWhite,
        confirmButton = {
            Link(yes, color = if (danger) Red else Pine) {
                close()
                action()
            }
        },
        dismissButton = { Link("取消", color = Sub, onClick = close) },
    )
}

@Composable fun Separation() = HorizontalDivider(color = Mist, thickness = 0.8.dp)

@Composable
fun Dock(vm: StudyModel, selected: Place, total: Int) {
    val tabs =
        listOf(
            Triple(Place.TODAY, "今日", Icons.Outlined.Home),
            Triple(Place.COURSES, "找课", Icons.Outlined.AutoStories),
            Triple(Place.LIBRARY, "资料", Icons.Outlined.Bookmarks),
            Triple(Place.REVIEW, "复习", Icons.Outlined.Layers),
            Triple(Place.ME, "我的", Icons.Outlined.PersonOutline),
        )
    Surface(color = PaperWhite, shadowElevation = 6.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (place, label, icon) ->
                val here = selected == place
                Column(
                    Modifier.weight(1f)
                        .heightIn(min = 58.dp)
                        .clip(Mini)
                        .semantics { this.selected = here }
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { vm.home(place) }
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Icon(icon, null, Modifier.size(25.dp), if (here) Pine else Fine)
                        if (place == Place.REVIEW && total > 0)
                            Box(
                                Modifier.align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .background(Color(0xFFF37D44), CircleShape),
                            )
                    }
                    Label(label, 12, if (here) Pine else Fine)
                }
            }
        }
    }
}
