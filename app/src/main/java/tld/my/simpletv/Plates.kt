package tld.my.simpletv

// Where the clock, weather and calendar plates stand on the 1920 x 1080 screen, and the colour of each plate. In "auto" a plate
// takes its colour from the brightness of the wallpaper behind it: light where the picture is dark, dark where it is light.
// A port of src/lib/plates.ts and src/lib/boardlayout.ts.

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A rectangle on the design screen: left, top, width, height. */
data class Rect(val x: Int, val y: Int, val w: Int, val h: Int)

/** A plate's colour (ARGB), and the layer laid over it while the remote is on it. */
data class PlateLook(val bg: Long, val focus: Long)

object Plates {
    const val MAP_W = 16
    const val MAP_H = 9
    const val SCREEN_W = 1920
    const val SCREEN_H = 1080
    /** Everything on the board is whole cells of 40 px: the places, the widths, the heights and the gaps, so that the widgets moved
     *  by hand (Arrange.kt) stand on the same lines as the launcher's own layout (Simple LG launcher 2.6.1). */
    const val CELL = 40
    const val BOARD_HEIGHT = 17 * CELL
    /** the space above the cards (and under them) is never less */
    const val MIN_TOP = 16
    const val TILE = 150
    const val TILE_LABEL = 25
    const val FOCUS_SCALE = 1.12f

    const val BOARD_GAP = CELL
    private const val LEFT_WIDTH = 880
    private const val RIGHT_WIDTH = 600
    private const val THIRD_WIDTH = 560
    /** the quote of the day under the calendar or the news: the same height in two columns and in three, so its text (fitted to
     *  the card) comes out the same size whichever cards are on */
    const val QUOTE_HEIGHT = 4 * CELL
    private const val CLOCK_PAD = 12
    private const val CLOCK_SIDE = 40

    enum class CardId { CLOCK, WEATHER, CALENDAR, NEWS, QUOTE }

    /** What the clock shows, which sets its height. */
    data class ClockShape(val size: Int, val showDate: Boolean, val dateSize: Int, val period: Boolean)

    /** `weatherDetail`: Settings → Widgets → Weather → Detail (0 now only, 1 and the days, 2 and the hours); `cardSize`: the text
     *  size of the cards, %. */
    data class Cards(val weather: Boolean, val calendar: Boolean, val news: Boolean, val quote: Boolean, val clock: ClockShape, val weatherDetail: Int = 2, val cardSize: Int = 100)

    class Column(val x: Int, val w: Int, val cards: List<Pair<CardId, Rect>>)

    /** Where the cards stand: in columns, 40 px apart, all ending on the same line (src/lib/boardlayout.ts of the webOS app).
     *  Two columns (880 + 600): the clock and the weather; the calendar or the news, with the quote under it. Three columns of 560
     *  when the calendar and the news are both on: the clock and the weather, the calendar, the news (with the quote under it). */
    class Board(
        val narrow: Boolean, val columns: List<Column>,
        /** placed by hand (Arrange.layoutOf): the clock's card decides its digits' size, the weather's height its detail */
        val custom: Boolean = false,
        /** the weather has days to choose from (only with the hours); the remote steps onto it anyway */
        val weatherFocus: Boolean = true,
    ) {
        val cards: Map<CardId, Rect> = columns.flatMap { it.cards }.toMap()
        fun rect(id: CardId): Rect? = cards[id]
    }

    fun clockShape(c: Config) = ClockShape(c.clockSize, c.showDate, c.dateSize, !c.clock24)

    /** The size of the digits in a narrow column: as chosen, unless the time would not fit the width. */
    fun narrowClockSize(clock: ClockShape): Int = min(clock.size, floor((THIRD_WIDTH - 2 * CLOCK_SIDE) / (if (clock.period) 3.05 else 2.65)).toInt())

    /** The height of the date's line under the time in a narrow column. */
    fun narrowDateLine(clock: ClockShape): Int = (32.0 * clock.dateSize / 100 * 1.2).roundToInt()

    private fun cellsUp(px: Double) = ceil(px / CELL - 1e-6).toInt() * CELL

    /** The clock card's height, in whole cells. Wide: the digits beside the date, the nearest cell (the digits are drawn well inside
     *  their line). Narrow: the date under the digits, on one line, the next cell up. */
    fun clockHeight(clock: ClockShape, narrow: Boolean): Int =
        if (!narrow) ((clock.size + 2.0 * CLOCK_PAD) / CELL).roundToInt() * CELL
        else cellsUp((narrowClockSize(clock) + 2 * CLOCK_PAD + if (clock.showDate) narrowDateLine(clock) + 8 else 0).toDouble())

    /** The weather card's height for its detail in the launcher's own layout; null: what is left of the column (with the hours). */
    fun weatherHeight(detail: Int, cardSize: Int): Int? {
        if (detail >= 2) return null
        val k = cardSize / 100.0
        // 26 above and below, the "now" line 68; the days 6 under it: a column of 92 (and 13 between its lines), 14 above and below
        var h = 26 + 68 * k + 26
        if (detail == 1) h += 6 + 92 * k + 13 + 28
        return cellsUp(h)
    }

    /** The cards that share a column take its height: fixed ones first, the others share what is left. */
    private fun stack(ids: List<CardId>, x: Int, w: Int, top: Int, fixed: (CardId, Boolean) -> Int?): Column {
        val alone = ids.size == 1
        val heights = ids.map { fixed(it, alone) }
        val flexible = heights.count { it == null }
        val used = heights.sumOf { it ?: 0 } + BOARD_GAP * (ids.size - 1)
        val share = if (flexible > 0) max(0, (BOARD_HEIGHT - used) / flexible) else 0
        var y = top
        return Column(x, w, ids.mapIndexed { i, id ->
            val h = heights[i] ?: share
            val r = Rect(x, y, w, h)
            y += h + BOARD_GAP
            id to r
        })
    }

    /** Where every card stands on the 1920 x 1080 screen; `top` is the block's top (boardTop). */
    fun boardLayout(on: Cards, top: Int): Board {
        val three = on.news && on.calendar
        val lists = ArrayList<List<CardId>>()
        lists.add(if (on.weather) listOf(CardId.CLOCK, CardId.WEATHER) else listOf(CardId.CLOCK))
        if (three) {
            lists.add(listOf(CardId.CALENDAR))
            lists.add(if (on.quote) listOf(CardId.NEWS, CardId.QUOTE) else listOf(CardId.NEWS))
        } else {
            val right = listOfNotNull(CardId.CALENDAR.takeIf { on.calendar }, CardId.NEWS.takeIf { on.news }, CardId.QUOTE.takeIf { on.quote })
            if (right.isNotEmpty()) lists.add(right)
        }
        val widths = if (three) listOf(THIRD_WIDTH, THIRD_WIDTH, THIRD_WIDTH) else listOf(LEFT_WIDTH, RIGHT_WIDTH)
        val total = lists.indices.sumOf { widths[it] } + BOARD_GAP * (lists.size - 1)
        var x = ((SCREEN_W - total) / 2f).roundToInt()
        val fixed = { id: CardId, alone: Boolean ->
            when (id) {
                CardId.CLOCK -> clockHeight(on.clock, three)
                CardId.WEATHER -> weatherHeight(on.weatherDetail, on.cardSize)
                CardId.QUOTE -> if (alone) BOARD_HEIGHT else QUOTE_HEIGHT
                else -> null
            }
        }
        val columns = lists.mapIndexed { i, ids ->
            stack(ids, x, widths[i], top, fixed).also { x += widths[i] + BOARD_GAP }
        }
        return Board(three, columns, weatherFocus = on.weatherDetail >= 2)
    }

    // Every card can be stepped onto, also one with nothing to choose on it (the clock, the quote, the weather without its hours):
    // holding OK on it opens the edit mode of the widgets, on it (Arrange.kt).

    /** The card the remote steps onto from the app row in column `index`: the lowest one. */
    fun entryCard(board: Board, index: Int): CardId? = board.columns.getOrNull(index)?.cards?.lastOrNull()?.first

    /** The column closest to `x` (-1: none). */
    fun columnAt(board: Board, x: Float): Int {
        var best = -1; var distance = Float.MAX_VALUE
        board.columns.forEachIndexed { i, c ->
            if (c.cards.isEmpty()) return@forEachIndexed
            val d = if (x < c.x) c.x - x else if (x > c.x + c.w) x - c.x - c.w else 0f
            if (d < distance) { distance = d; best = i }
        }
        return best
    }

    /** The card the remote steps onto from `id` going left (-1) or right (+1), in the nearest column that way (null: none). */
    fun besideCard(board: Board, id: CardId, step: Int): CardId? {
        val index = board.columns.indexOfFirst { c -> c.cards.any { it.first == id } }
        if (index == -1) return null
        var i = index + step
        while (i in board.columns.indices) {
            entryCard(board, i)?.let { return it }
            i += step
        }
        return null
    }

    /** The card above (-1) or below (+1) `id` in its column (null: none). */
    fun nextInColumn(board: Board, id: CardId, step: Int): CardId? {
        for (column in board.columns) {
            val i = column.cards.indexOfFirst { it.first == id }
            if (i == -1) continue
            return column.cards.getOrNull(i + step)?.first
        }
        return null
    }

    /** Size of the tiles on the home row, and of the names under them. */
    data class Dock(val tileW: Int, val tileH: Int, val label: Int, val labelBlock: Int)

    fun dock(c: Config): Dock {
        val scale = c.iconScale / 100f
        val h = (TILE * scale).roundToInt()
        val w = if (c.tileShape == TileShape.BANNER) (h * 16f / 9f).roundToInt() else h
        val label = min(30, max(16, (TILE_LABEL * scale).roundToInt()))
        return Dock(w, h, label, if (c.showLabels) (label * 2.4f + 14).roundToInt() else 0)
    }

    /** How far the row's plate reaches past the tiles on each side: above them the focused tile's growth (it grows up from its bottom
     *  edge) and as much again; 36 px at 100 %, so that it is as round as a card. */
    fun rowPlatePad(iconScale: Int): Int { val tile = TILE * iconScale / 100.0; return (tile * (FOCUS_SCALE - 1) + tile * 0.12).roundToInt() }

    /** The corners of the tiles, and of the row's plate round them. */
    fun tileRadius(iconScale: Int) = 24f * iconScale / 100f
    fun rowPlateRadius(iconScale: Int) = tileRadius(iconScale) + rowPlatePad(iconScale)

    /** The top of the focused (grown) tile, or of the row's plate when it has one: the widgets end over it. */
    fun focusTop(c: Config): Int {
        val d = dock(c)
        val rowsTop = SCREEN_H - c.bottomMargin - (d.tileH + d.labelBlock)
        return if (c.rowPlate) rowsTop - rowPlatePad(c.iconScale) else (rowsTop - d.tileH * (FOCUS_SCALE - 1.0)).roundToInt()
    }

    /** The line over the row (a new version): its height, the gap under it down to the top of the selected (grown) tile, and the
     *  room it needs between the lowest card and that tile (as Simple LG launcher's home.cpp). */
    const val LANE_H = 38f
    const val LANE_BELOW = 23f
    private const val LANE_ROOM = 84

    /** How far the row goes down (as far as the bottom margin lets it) and the cards up, to make room for the line over the row. */
    fun laneRoom(c: Config, board: Board): Pair<Int, Int> {
        val d = dock(c)
        val bottom = board.cards.values.filter { it.h > 0 }.maxOfOrNull { it.y + it.h } ?: return 0 to 0
        val focusTop = SCREEN_H - c.bottomMargin - (d.tileH + d.labelBlock) - d.tileH * (FOCUS_SCALE - 1)
        val need = max(0, LANE_ROOM - floor(focusTop - bottom).toInt())
        val down = min(need, c.bottomMargin)
        val up = min(need - down, max(0, boardTop(c) - 16))
        return down to up
    }

    /** The board keeps its size; it stands so that the space above it and the space down to the row are the same. */
    fun boardTop(c: Config): Int = max(MIN_TOP, ((focusTop(c) - BOARD_HEIGHT) / 2.0).roundToInt())

    /** Pixel shift (OLED care): the loop of eight places the home screen goes round, one step a minute. A port of the webOS
     *  launcher's pixelshift.ts. */
    private val SHIFTS = listOf(0 to 0, 4 to 2, 8 to 0, 4 to -2, 0 to -4, -4 to -2, -8 to 0, -4 to 2)

    /** The offset in design pixels for the minute of `ms`. */
    fun shiftAt(ms: Long): Pair<Int, Int> = SHIFTS[Math.floorMod(Math.floorDiv(ms, 60_000L), SHIFTS.size.toLong()).toInt()]

    /** Average brightness (0 to 1) of the map under a rectangle of the screen. */
    fun regionBrightness(map: FloatArray, r: Rect): Float {
        val x0 = max(0, floor(r.x.toFloat() / SCREEN_W * MAP_W).toInt())
        val x1 = min(MAP_W, max(x0 + 1, ceil((r.x + r.w).toFloat() / SCREEN_W * MAP_W).toInt()))
        val y0 = max(0, floor(r.y.toFloat() / SCREEN_H * MAP_H).toInt())
        val y1 = min(MAP_H, max(y0 + 1, ceil((r.y + r.h).toFloat() / SCREEN_H * MAP_H).toInt()))
        var sum = 0f; var n = 0
        for (y in y0 until y1) for (x in x0 until x1) { sum += map[y * MAP_W + x]; n++ }
        return if (n > 0) sum / n else 0f
    }

    private fun argb(a: Float, r: Int, g: Int, b: Int): Long = ((a * 255).roundToInt().toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()

    private fun rgb(color: Long, k: Int) = ((color shr k) and 0xFF).toInt()
    const val DEFAULT_PLATE = 0xFF0E1228L
    /** the middle of the default theme's background (Evening sky) */
    const val DEFAULT_MID = 0xFF26357AL

    /** The light plate: the theme's own hue (the middle of its background) half way to white, so that the colour theme shows on
     *  the cards in both looks (as Simple LG launcher 2.2.5). */
    fun light(mid: Long = DEFAULT_MID): PlateLook {
        fun half(v: Int) = ((v + 255) / 2f).roundToInt()
        return PlateLook(argb(0.16f, half(rgb(mid, 16)), half(rgb(mid, 8)), half(rgb(mid, 0))), argb(0.06f, 255, 255, 255))
    }

    /** The dark plate: the theme's plate colour. The card in focus lights up, as on a light plate (a darker tint over it made the
     *  chosen card the darkest of all). */
    fun dark(plate: Long = DEFAULT_PLATE) = PlateLook(argb(0.55f, rgb(plate, 16), rgb(plate, 8), rgb(plate, 0)), argb(0.10f, 255, 255, 255))

    /** One of the two looks, the same as Light and Dark: in between ones read as a third colour (Simple LG launcher 2.2.2). */
    fun lookFor(brightness: Float, plate: Long = DEFAULT_PLATE, mid: Long = DEFAULT_MID): PlateLook =
        if (brightness <= 0.34f) light(mid) else dark(plate)

    /** `map` is the wallpaper's brightness grid (null: the plain dark background). In AUTO all the plates get one look,
     *  chosen for the brightest place any of them covers (white text has to read on every one); a light plate next to a
     *  dark one looks like a mistake. */
    fun looks(mode: PlateMode, map: FloatArray?, board: Board, plate: Long = DEFAULT_PLATE, mid: Long = DEFAULT_MID): PlateLook =
        looks(mode, map, lookRects(board), plate, mid)

    /** As above, for these places on the screen. */
    fun looks(mode: PlateMode, map: FloatArray?, rects: List<Rect>, plate: Long = DEFAULT_PLATE, mid: Long = DEFAULT_MID): PlateLook = when (mode) {
        PlateMode.LIGHT -> light(mid)
        PlateMode.DARK -> dark(plate)
        // no colour, only the glass (the card in focus lights up as on the others)
        PlateMode.NEUTRAL -> PlateLook(0L, argb(0.10f, 255, 255, 255))
        // no plate at all: the text on the picture, with a shadow
        PlateMode.NONE -> PlateLook(0L, 0L)
        PlateMode.AUTO -> if (map == null) light(mid) else lookFor(rects.maxOfOrNull { regionBrightness(map, it) } ?: 0f, plate, mid)
    }

    /** The places whose brightness chooses the look: the cards (or, with none, nothing). */
    fun lookRects(board: Board) = board.cards.values.filter { it.h > 0 }
}
