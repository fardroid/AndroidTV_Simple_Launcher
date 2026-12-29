package tld.my.simpletv.ui

// The row of apps along the bottom. Centred when it fits; otherwise it slides to keep the selected tile in the middle (clamped
// at the ends). The selected tile grows a little, its name with it, in one movement about the icon's bottom edge. With
// "selected only" names the others keep their room (nothing moves) and fade out. Under the row lies a plate as the cards' (Settings →
// Appearance → Row background), as long as the row and scrolling with it; the icons are as they are, or their logos alone in one
// colour, on dark, light or glass tiles (Icon style).

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import tld.my.simpletv.AppEntry
import tld.my.simpletv.IconStyle
import tld.my.simpletv.Mono
import tld.my.simpletv.PlateLook
import tld.my.simpletv.Plates
import tld.my.simpletv.Rect
import tld.my.simpletv.TileShape
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A tile of the home row: an app, a web page, or one of the launcher's own tiles. `plain`: it keeps its own icon and colour in any
 *  icon style. */
data class TileItem(val key: String, val label: String, val app: AppEntry?, val art: Int? = null, val color: Color? = null, val plain: Boolean = false)

const val TILE_GAP = 16

/** What the tiles are drawn with. */
class TileLook(
    val style: IconStyle, val shape: TileShape, val radius: Float,
    /** for glass tiles and the row's plate: the picture and the plates' colours */
    val wall: WallState, val look: PlateLook, val before: PlateLook?, val glass: GlassStyle?, val shadows: Boolean, val rowPlate: Boolean,
)

/** Where the row stands: the left end of its first tile when `selected` is chosen (design px on the screen). */
fun rowLeft(count: Int, selected: Int, dock: Plates.Dock, sideMargin: Int): Float {
    val step = dock.tileW + TILE_GAP
    val total = count * step - TILE_GAP
    val viewport = (Plates.SCREEN_W - 2 * sideMargin).toFloat()
    return sideMargin + if (total <= viewport) (viewport - total) / 2f else -(selected * step + dock.tileW / 2f - viewport / 2f).coerceIn(0f, total - viewport)
}

/** The row's plate round the tiles when the row begins at `left`: past the screen's edges it only goes on as far as its rounded end
 *  stays out of sight. */
fun rowPlateRect(count: Int, left: Float, top: Float, dock: Plates.Dock, iconScale: Int): Rect {
    val pad = Plates.rowPlatePad(iconScale); val r = Plates.rowPlateRadius(iconScale)
    val x0 = max(left - pad, -2 * r); val x1 = min(left + count * (dock.tileW + TILE_GAP) - TILE_GAP + pad, Plates.SCREEN_W + 2 * r)
    return Rect(x0.roundToInt(), (top - pad).roundToInt(), (x1 - x0).roundToInt(), dock.tileH + dock.labelBlock + 2 * pad)
}

/** The whole screen's size, the row at `top`. */
@Composable
fun Dock(
    items: List<TileItem>,
    selected: Int,
    focused: Boolean,
    /** a held arrow key: each step glides with a short linear move */
    fast: Boolean,
    /** the tile being moved (re-order mode) */
    moving: String?,
    /** the tile drawn elsewhere now (the app being opened) */
    away: String?,
    dock: Plates.Dock,
    iconScale: Int,
    sideMargin: Int,
    top: Float,
    look: TileLook,
    /** only the selected app's name */
    labelsSelectedOnly: Boolean,
    /** the pixel shift the row is drawn with (its glass is lined up with the picture) */
    shift: Pair<Int, Int>,
    /** how far the row goes down for the line over it, and more under the screen saver (px) */
    drop: () -> Float,
    /** the edit mode of the widgets: the row steps back */
    faded: Float,
    modifier: Modifier,
) {
    val step = dock.tileW + TILE_GAP
    val target = rowLeft(items.size, selected, dock, sideMargin)
    val left by animateFloatAsState(target, if (fast) tween(150, easing = LinearEasing) else tween(260, easing = Ease.out), label = "track")
    // liquid glass's bevels are worked out for where the row stands, not for every place it passes
    var stands by remember { mutableFloatStateOf(target) }
    LaunchedEffect(target) { kotlinx.coroutines.delay(280); stands = target }
    val settled = stands == target
    Box(modifier.fillMaxSize()) {
        if (look.rowPlate && items.isNotEmpty()) {
            val rest = rowPlateRect(items.size, stands, top, dock, iconScale)
            val memo = remember { BevelMemo() }
            fun moved(r: Rect, d: Float) = Rect(r.x + shift.first, r.y + shift.second + d.roundToInt(), r.w, r.h)
            Box(Modifier
                .offset { val r = rowPlateRect(items.size, left, top, dock, iconScale); IntOffset((r.x * density).roundToInt(), (r.y * density).roundToInt()) }
                .graphicsLayer { alpha = 1f - 0.3f * faded; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                .plate({ moved(rowPlateRect(items.size, left, top, dock, iconScale), drop()) }, moved(rest, drop()).takeIf { settled }, look.wall, look.look, look.before, look.glass,
                    shadow = look.shadows, radius = Plates.rowPlateRadius(iconScale), memo = memo))
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.75f * faded }) {
            items.forEachIndexed { i, item ->
                if (item.key != away) key(item.key) {
                    Tile(item, focused && i == selected, item.key == moving, dock, look, labelsSelectedOnly,
                        onScreen = { Rect((left + i * step).roundToInt() + shift.first, top.roundToInt() + shift.second + drop().roundToInt(), dock.tileW, dock.tileH) },
                        rest = Rect((stands + i * step).roundToInt() + shift.first, top.roundToInt() + shift.second + drop().roundToInt(), dock.tileW, dock.tileH).takeIf { settled && it.x > -it.w && it.x < Plates.SCREEN_W },
                        Modifier.offset(y = top.dp).graphicsLayer { translationX = (left + i * step) * density })
                }
            }
        }
    }
}

@Composable
fun Tile(item: TileItem, focused: Boolean, moving: Boolean, dock: Plates.Dock, look: TileLook, labelsSelectedOnly: Boolean, onScreen: () -> Rect, rest: Rect?, modifier: Modifier) {
    val scale by animateFloatAsState(if (moving) 1.2f else if (focused) Plates.FOCUS_SCALE else 1f, tween(200, easing = Ease.dock), label = "tile")
    val labelColor by animateColorAsState(if (focused) Hue.textPrimary else Hue.textSecondary, tween(160), label = "label")
    val labelAlpha by animateFloatAsState(if (!labelsSelectedOnly || focused || moving) 1f else 0f, tween(160), label = "labelAlpha")
    val height = dock.tileH + dock.labelBlock
    val radius = RoundedCornerShape(look.radius.dp)
    val glassy = look.style == IconStyle.GLASS && !item.plain
    val memo = remember { BevelMemo() }
    Column(
        modifier.width(dock.tileW.dp).height(height.dp).graphicsLayer {
            scaleX = scale; scaleY = scale
            transformOrigin = TransformOrigin(0.5f, dock.tileH.toFloat() / height)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val lit = { ((scale - 1f) / (Plates.FOCUS_SCALE - 1f)).coerceIn(0f, 1f) }
        Box(
            Modifier.size(dock.tileW.dp, dock.tileH.dp)
                .softShadow(look.radius, 28f, 12f, Color(0x66000000))
                // a tile of the cards' glass: their colour, glass and shade; on the row's own plate with a little light over it, or it
                // would not stand out
                .then(if (glassy) Modifier.plate(onScreen, rest, look.wall, look.look, look.before, look.glass, shadow = look.shadows, radius = look.radius, memo = memo,
                    light = { val r = if (look.rowPlate) 0.1f else 0f; r + (0.22f - r) * lit() }, scaleNow = { scale }, pivotY = 1f, outerShadow = false) else Modifier)
                .clip(radius)
                .then(if (glassy) Modifier else Modifier.background(tileBox(item, look.style, focused)))
                .then(if (moving) Modifier.border(3.dp, Hue.textPrimary, radius) else Modifier),
            contentAlignment = Alignment.Center,
        ) { TileArt(item, look.style, look.shape, dock.tileW.toFloat(), dock.tileH.toFloat()) }
        if (dock.labelBlock > 0) {
            BasicText(
                item.label,
                Modifier.padding(top = 14.dp).requiredWidth((dock.tileW + TILE_GAP - 8).dp).wrapContentHeight(Alignment.Top, unbounded = true)
                    .graphicsLayer { alpha = labelAlpha },
                // two lines must fit the label block (2.4 lines high, see Plates.dock) whatever the rounding
                style = text(dock.label.toFloat(), 400, labelColor, lineHeight = 1.18f).copy(textAlign = TextAlign.Center),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Is this tile drawn in one colour? */
private fun oneColour(item: TileItem, style: IconStyle) = style != IconStyle.ORIGINAL && !item.plain

/** The colour of a tile's box, in the style; a glass tile's where there is no glass (on Settings' dark screens). */
fun tileBox(item: TileItem, style: IconStyle, focused: Boolean): Color = when {
    !oneColour(item, style) -> (if (item.app?.icon == null) item.color else null) ?: if (focused) Hue.tileBgFocus else Hue.tileBg
    // an icon with no logo in it stays as it is, a tile of its own
    item.app?.icon != null && item.app.logoKnown && item.app.logo == null -> if (focused) Hue.tileBgFocus else Hue.tileBg
    style == IconStyle.GLASS -> Color.White.copy(alpha = if (focused) 0.24f else 0.13f)
    style == IconStyle.LIGHT -> if (focused) Hue.textPrimary else lerp(Hue.textPrimary, Color(Themes.current.bg), 0.16f)
    else -> if (focused) Hue.tileBgFocus else Hue.tileBg
}

/** What is in a tile `w` x `h`: the app's picture, its logo in the style's colour, a symbol, or the first letter. */
@Composable
fun TileArt(item: TileItem, style: IconStyle, shape: TileShape, w: Float, h: Float) {
    val app = item.app
    val one = oneColour(item, style)
    val ink = when (style) { IconStyle.LIGHT -> Color(Themes.current.bg); IconStyle.ACCENT -> Hue.accent; else -> Hue.textPrimary }
    if (one && app?.icon != null) {
        val logo = app.logo
        if (!app.logoKnown) return                    // on its way
        if (logo != null) {
            val (lw, lh) = Mono.size(logo.width, logo.height, w, h)
            Image(logo, null, Modifier.size(lw.dp, lh.dp), contentScale = ContentScale.FillBounds, colorFilter = ColorFilter.tint(ink), filterQuality = FilterQuality.Medium)
            return
        }                                             // a picture with no logo in it: as it is
    }
    when {
        item.art != null -> Image(painterResource(item.art), null, Modifier.size((min(w, h) * 0.5f).dp), colorFilter = if (one) ColorFilter.tint(ink) else null)
        shape == TileShape.BANNER && app?.banner != null ->
            Image(app.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
        app?.icon != null -> Image(
            app.icon, null,
            if (shape == TileShape.BANNER && !app.iconFull) Modifier.fillMaxSize(0.8f) else if (shape == TileShape.BANNER) Modifier.fillMaxSize(0.62f).clip(RoundedCornerShape(18.dp)) else Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium,
        )
        else -> BasicText(letterOf(item.label), style = text(h * 0.43f, 600, if (one) ink else Hue.textPrimary))
    }
}

/** A name's first letter (whole, whatever script it is in). */
fun letterOf(label: String): String = if (label.isEmpty()) "" else label.substring(0, label.offsetByCodePoints(0, 1)).uppercase()
