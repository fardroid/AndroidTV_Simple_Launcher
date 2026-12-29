package tld.my.simpletv.ui

// The remote's edit mode of the widgets, right on the home screen (Arrange.kt has the moves). OK held on a widget picks that one up at
// once: the arrows move it, OK changes to its size (the arrows), OK puts it down and the mode ends; Back puts it back and ends. From
// Settings → Widgets → Arrange the widgets the arrows first choose which one. What is drawn over the screen meanwhile: round buttons
// with a chevron on the widget's edges (dimmed where it cannot go), short curves at its corners while it is sized, and what each key
// does.

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import tld.my.simpletv.Area
import tld.my.simpletv.Arrange
import tld.my.simpletv.CardSizes
import tld.my.simpletv.Placement
import tld.my.simpletv.Plates.CardId
import tld.my.simpletv.R
import tld.my.simpletv.Rect
import tld.my.simpletv.str

enum class ArrangeMode { CHOOSE, MOVE, SIZE }

/** What a key did: nothing more, a step it could not take that way, or the end (put down: saved; else everything as it was picked up). */
enum class Arranged { GOES_ON, REFUSED, PUT_DOWN, LEFT }

class Arranging(val area: Area, start: Placement, sizes: CardSizes, held: CardId?) {
    var now by mutableStateOf(start)
        private set
    var sizes by mutableStateOf(sizes)
        private set
    var id by mutableStateOf(held ?: start.keys.first())
        private set
    // held on a widget: that one is in hand already, nothing to choose
    var mode by mutableStateOf(if (held != null) ArrangeMode.MOVE else ArrangeMode.CHOOSE)
        private set
    private var picked = start
    private var pickedSizes = sizes

    /** which ways the widget in hand can step: left, right, up, down */
    val can get() = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).map { (dx, dy) -> Arrange.step(now, id, dx, dy, area) != null }

    fun key(key: Nav): Arranged {
        val dx = if (key == Nav.LEFT) -1 else if (key == Nav.RIGHT) 1 else 0
        val dy = if (key == Nav.UP) -1 else if (key == Nav.DOWN) 1 else 0
        val arrow = dx != 0 || dy != 0
        if (key == Nav.HOLD) return Arranged.GOES_ON
        if (key == Nav.BACK) { putBack(); return Arranged.LEFT }
        when (mode) {
            ArrangeMode.CHOOSE -> if (arrow) id = Arrange.toward(now, id, dx, dy) ?: return Arranged.REFUSED else { picked = now; pickedSizes = sizes; mode = ArrangeMode.MOVE }
            ArrangeMode.MOVE -> if (arrow) now = Arrange.step(now, id, dx, dy, area) ?: return Arranged.REFUSED else mode = ArrangeMode.SIZE
            ArrangeMode.SIZE -> if (arrow) {
                val (p, s) = Arrange.resize(now, id, dx, dy, area, sizes)
                now = p ?: return Arranged.REFUSED
                sizes = s
            } else return Arranged.PUT_DOWN
        }
        return Arranged.GOES_ON
    }

    /** What is in hand goes back where it was picked up. */
    fun putBack() { if (mode != ArrangeMode.CHOOSE) { now = picked; sizes = pickedSizes } }
}

@Composable
fun ArrangeOverlay(ar: Arranging, card: Rect?, fade: Float) {
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }) {
        if (card != null && ar.mode == ArrangeMode.MOVE) {
            // on the middle of each edge of the card, lifted by 2 % as it is drawn
            val g = grownRect(card); val can = ar.can; val b = 76
            Chevron(g.x - b / 2, g.y + g.h / 2 - b / 2, Glyph.CHEVRON_LEFT, can[0])
            Chevron(g.x + g.w - b / 2, g.y + g.h / 2 - b / 2, Glyph.CHEVRON_RIGHT, can[1])
            Chevron(g.x + g.w / 2 - b / 2, g.y - b / 2, Glyph.CHEVRON_UP, can[2])
            Chevron(g.x + g.w / 2 - b / 2, g.y + g.h - b / 2, Glyph.CHEVRON_DOWN, can[3])
        }
        if (card != null && ar.mode == ArrangeMode.SIZE) Canvas(Modifier.fillMaxSize()) {
            // at each corner a short thick curve 10 px out from the card, the middle 60° of a curve as round as the card's own (Android)
            val d = density; val out = 10f; val w = 8f; val r = PLATE_RADIUS + out - w / 2
            fun corner(cx: Float, cy: Float, from: Float) = drawArc(Color.White.copy(alpha = 0.92f), from + 15f, 60f, false, Offset((cx - r) * d, (cy - r) * d), Size(2 * r * d, 2 * r * d), style = Stroke(w * d, cap = StrokeCap.Round))
            val l = card.x + PLATE_RADIUS; val t = card.y + PLATE_RADIUS; val rr = card.x + card.w - PLATE_RADIUS; val bb = card.y + card.h - PLATE_RADIUS
            corner(rr, bb, 0f); corner(l, bb, 90f); corner(l, t, 180f); corner(rr, t, 270f)
        }
        val lines = when (ar.mode) {
            ArrangeMode.CHOOSE -> listOf(R.string.choose, R.string.pick_up, R.string.leave)
            ArrangeMode.MOVE -> listOf(R.string.move, R.string.size, R.string.cancel)
            ArrangeMode.SIZE -> listOf(R.string.size, R.string.done, R.string.cancel)
        }
        val shape = RoundedCornerShape(32.dp)
        Column(Modifier.align(Alignment.BottomEnd).padding(end = Arrange.AREA_SIDE.dp, bottom = 44.dp).width(IntrinsicSize.Max).softShadow(32f, 50f, 20f, Color(0x4D000000))
            .background(Color(0xA80E0C16), shape).border(1.5.dp, Color(0x1FFFFFFF), shape).padding(horizontal = 26.dp, vertical = 14.dp)) {
            lines.forEachIndexed { i, id ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1AFFFFFF)))
                Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(str(id), Modifier.weight(1f).padding(end = 40.dp), style = text(26f, 400, Color.White.copy(alpha = 0.86f)), maxLines = 1)
                    Box(Modifier.size(64.dp, 40.dp).background(Color(0x29FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                        if (i == 1) BasicText("OK", style = text(20f, 600, Color.White)) else LineGlyph(if (i == 0) Glyph.ARROWS else Glyph.BACK, Modifier.size(28.dp), Color.White, 2.2f)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chevron(x: Int, y: Int, glyph: Glyph, can: Boolean) {
    Box(Modifier.offset(x.dp, y.dp).size(76.dp).graphicsLayer { alpha = if (can) 1f else 0.3f }.background(Color(0x9E14121F), CircleShape).border(1.5.dp, Color(0x38FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
        LineGlyph(glyph, Modifier.size(40.dp), Color.White, 3f)
    }
}
