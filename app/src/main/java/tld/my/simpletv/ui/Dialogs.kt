package tld.my.simpletv.ui

// The dialogs over the screens: an app's menu and the questions, on glass made of what is under them (ui/Under.kt), as Simple LG
// launcher 2.4 has them. They fade in and rise a little as they open, and go the way they came. While one is open it has the keys.

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tld.my.simpletv.Config
import tld.my.simpletv.PlateMode
import tld.my.simpletv.Plates
import tld.my.simpletv.R
import tld.my.simpletv.Rect
import tld.my.simpletv.str
import tld.my.simpletv.upper
import kotlin.math.roundToInt

class DialogRow(val label: String, val danger: Boolean = false, val run: () -> Unit)

/** `yes`: of a question, what its second button says (the phone's page shows the question too); `points`: what a new version brings,
 *  under a heading of their own. */
class Question(val title: String, val text: String, val rows: List<DialogRow>, val yes: String = "", val danger: Boolean = false, val points: List<String> = emptyList(), val pointsTitle: String = "")

class DialogState {
    var current by mutableStateOf<Question?>(null)
        private set
    var index by mutableIntStateOf(0)
        private set
    /** a question that waits for its answer */
    val asked get() = current?.takeIf { it.yes.isNotEmpty() }

    fun menu(title: String, rows: List<DialogRow>) { index = 0; current = Question(title, "", rows) }

    /** Cancel, or `yes` which runs `run`; it starts on Cancel. */
    fun ask(title: String, text: String, yes: String, danger: Boolean = false, points: List<String> = emptyList(), pointsTitle: String = "", run: () -> Unit) {
        index = 0
        current = Question(title, text, listOf(DialogRow(str(R.string.cancel)) {}, DialogRow(yes, danger, run)), yes, danger, points, pointsTitle)
    }

    fun close() { current = null }

    fun answer(yes: Boolean) { asked?.let { q -> close(); if (yes) q.rows.last().run() } }

    /** A key while one is open. */
    fun key(key: Nav) {
        val q = current ?: return
        when (key) {
            Nav.UP -> index = (index - 1).coerceAtLeast(0)
            Nav.DOWN -> index = (index + 1).coerceAtMost(q.rows.lastIndex)
            Nav.OK -> { close(); q.rows[index].run() }
            Nav.BACK -> close()
            else -> {}
        }
    }
}

/** The look of a banner's or a dialog's plate: the cards', by what is under it (they always have one: with the cards' Off, Auto). */
fun popupLook(c: Config, under: Under, rect: Rect, dim: Float = 0f) = Plates.looks(
    if (c.plates == PlateMode.NONE) PlateMode.AUTO else c.plates, under.wall.current?.map?.let { m -> FloatArray(m.size) { m[it] * (1 - dim) } }, listOf(rect), Themes.current.plate, Themes.current.mid)

private const val W = 900f
private const val DIM = 0.5f
private const val MAX_POINTS = 6

@Composable
fun Dialogs(state: DialogState, under: Under, c: Config) {
    // the one on the screen: kept while it goes
    var shown by remember { mutableStateOf<Question?>(null) }
    val open = remember { Animatable(0f) }
    LaunchedEffect(state.current) {
        val next = state.current
        if (next != null) {
            if (shown == null) under.capture(maxOf(c.frost, 80))      // at least as blurred as 80 %: under it lie words and lines, not a picture
            shown = next
            open.animateTo(1f, tween(220, easing = Ease.out))
        } else if (shown != null) {
            open.animateTo(0f, tween(180, easing = Ease.out))
            shown = null
        }
    }
    val q = shown ?: return
    val density = LocalDensity.current.density
    var h by remember { mutableStateOf(0f) }
    val x = (1920 - W) / 2; val y = (1080 - h) / 2
    val rest = Rect(x.roundToInt(), y.roundToInt(), W.roundToInt(), h.roundToInt())
    val look = popupLook(c, under, rest, DIM)
    val glass = if (c.glass) GlassStyle(c.glassKind, DIM, under.lenses) else null
    val memo = remember { BevelMemo() }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = open.value }.background(Color.Black.copy(alpha = DIM)))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = open.value; translationY = (1 - open.value) * 24f * density }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(W.dp).onSizeChanged { h = it.height / density }
                // opaque under the glass: the plate's colour alone does not hide what is under it
                .plate({ rest.copy(y = (y + (1 - open.value) * 24f).roundToInt()) }, rest.takeIf { h > 0 }, under.wall, look, null, glass, shadow = c.shadows, memo = memo, base = Color(Themes.current.bg))
                .padding(start = 44.dp, end = 44.dp, top = 40.dp, bottom = 44.dp),
        ) {
            BasicText(q.title, style = text(40f, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (q.text.isNotEmpty()) BasicText(q.text, Modifier.padding(top = 8.dp), style = text(20f, 400, Hue.textSecondary, 1.4f), maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (q.points.isNotEmpty()) Points(q.points, q.pointsTitle, 24f, Modifier.padding(top = 22.dp))
            Column(Modifier.padding(top = if (q.text.isEmpty() && q.points.isEmpty()) 8.dp else 16.dp)) {
                q.rows.forEachIndexed { i, row ->
                    val on = i == state.index
                    val bg by animateColorAsState(if (on) Color(0xFFF2F2F7) else if (row.danger) Color(0x1AFF6961) else Color(0x13FFFFFF), tween(160), label = "row")
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(84.dp).background(bg, RoundedCornerShape(22.dp)).padding(horizontal = 28.dp), contentAlignment = Alignment.CenterStart) {
                        BasicText(row.label, style = text(26f, 400, if (row.danger) (if (on) Color(0xFFD70015) else Color(0xFFFF6961)) else if (on) Color(0xFF111216) else Hue.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** What a new version brings: a heading, then each point after a dot, two lines at most. */
@Composable
fun Points(points: List<String>, title: String, size: Float, modifier: Modifier = Modifier, ink: Color = Hue.textPrimary, dot: Color = Color(0xFF30D158)) {
    Column(modifier) {
        BasicText(upper(title), Modifier.padding(bottom = 10.dp), style = text(size * 0.8f, 600, dot))
        points.take(MAX_POINTS).forEach { p ->
            Row(Modifier.padding(bottom = 6.dp)) {
                BasicText("•", Modifier.width(30.dp), style = text(size, 400, dot, 1.33f))
                BasicText(p, style = text(size, 400, ink, 1.33f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (points.size > MAX_POINTS) BasicText(str(R.string.and_more, points.size - MAX_POINTS), Modifier.padding(start = 30.dp), style = text(size, 400, Hue.textSecondary, 1.33f))
    }
}
