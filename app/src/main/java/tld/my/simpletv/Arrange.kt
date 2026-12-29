package tld.my.simpletv

// The widgets placed by hand (Settings → Widgets → Arrange the widgets, or OK held on a widget): where each card stands on the
// widgets' area, and the moves of the remote's edit mode. Pure logic, a port of Simple LG launcher's src/ui/arrange.cpp. One grid
// for everything, cells of 40 px (Plates.CELL): the area, the launcher's own layout, the cards' places and sizes and the gaps between
// them are whole cells, and a step is always one cell, so cards always line up and nothing is ever cut short. Cards stay at least a
// cell apart. A step into other cards swaps them as a block (the ones in the way go behind the picked-up card, with whatever they
// would land on going along with it), else the one in the way trades places with it, else there is no step.

import tld.my.simpletv.Plates.CardId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

typealias Placement = Map<CardId, Rect>

/** The widgets' area on the 1920 x 1080 screen, in whole cells; its sides are those of the automatic layout in three columns. */
data class Area(val y: Int, val h: Int, val x: Int = Arrange.AREA_SIDE, val w: Int = Plates.SCREEN_W - 2 * Arrange.AREA_SIDE)

/** The widgets as they were placed (kept in the settings); off: the automatic layout. `areaY`, `areaH`: the area then. */
data class LayoutConfig(val custom: Boolean = false, val areaY: Int = 48, val areaH: Int = 0, val cards: Placement = emptyMap())

/** What the settings decide about the cards' sizes: the clock's usual size (where it gets a place of its own; placed by hand its
 *  digits fit the card), the weather's detail (its height). */
data class CardSizes(val clock: Plates.ClockShape, val weatherDetail: Int = 2, val cardSize: Int = 100)

object Arrange {
    const val GAP = Plates.BOARD_GAP
    const val STEP = Plates.CELL
    const val AREA_SIDE = 2 * Plates.CELL

    /** For a row whose top is `rowTop` (Plates.focusTop): the automatic layout's block and as many cells above and under it as leave
     *  a cell free at the screen's top and over the row, the same above as under. */
    fun area(rowTop: Int): Area {
        val top = ((rowTop - Plates.BOARD_HEIGHT) / 2.0).roundToInt()
        if (top < Plates.MIN_TOP) return Area(Plates.MIN_TOP, max(5, (rowTop - 2 * Plates.MIN_TOP) / STEP) * STEP)
        val more = max(0, top - STEP) / STEP
        return Area(top - more * STEP, Plates.BOARD_HEIGHT + 2 * more * STEP)
    }

    fun minWidth(id: CardId) = when (id) { CardId.WEATHER -> 520; CardId.CALENDAR -> 480; CardId.NEWS -> 440; else -> 400 }

    fun minHeight(id: CardId, s: CardSizes) = when (id) {
        CardId.WEATHER -> weatherHeight(0, s.cardSize)
        CardId.CALENDAR -> 320
        CardId.NEWS -> 280
        CardId.CLOCK -> 120
        CardId.QUOTE -> 160
    }

    /** The weather card's height for each detail when placed by hand, in whole cells (2: with the hours, as small as it can be; it
     *  may be taller). */
    fun weatherHeight(detail: Int, cardSize: Int): Int = Plates.weatherHeight(detail, cardSize) ?: run {
        // 26 above, the now line, 6, the hours' curve (150), 6, the days, 26 below
        val k = cardSize / 100.0
        ceil((26 + 68 * k + 6 + 150 + 6 + 92 * k + 13 + 28 + 26) / STEP - 1e-6).toInt() * STEP
    }

    /** The weather's detail its card's height has room for (the most that fits). */
    fun weatherDetailFor(height: Int, cardSize: Int): Int = (2 downTo 1).firstOrNull { height >= weatherHeight(it, cardSize) - 1 } ?: 0

    /** Inside the area (a pixel of rounding allowed). */
    fun inside(r: Rect, a: Area) = r.x >= a.x - 1 && r.y >= a.y - 1 && r.x + r.w <= a.x + a.w + 1 && r.y + r.h <= a.y + a.h + 1

    /** Closer than the gap. */
    fun near(a: Rect, b: Rect): Boolean {
        val g = GAP - 1
        return a.x - g < b.x + b.w && b.x < a.x + a.w + g && a.y - g < b.y + b.h && b.y < a.y + a.h + g
    }

    /** Every card inside the area, none closer than the gap to another. */
    fun valid(p: Placement, a: Area): Boolean {
        val all = p.values.toList()
        return all.indices.all { i -> inside(all[i], a) && (i + 1 until all.size).none { near(all[i], all[it]) } }
    }

    private fun clampInto(r: Rect, a: Area): Rect {
        val w = min(r.w, a.w); val h = min(r.h, a.h)
        return Rect(max(a.x, min(r.x, a.x + a.w - w)), max(a.y, min(r.y, a.y + a.h - h)), w, h)
    }

    /** The nearest place on the grid: each edge goes to its nearest line, so cards a gap apart stay a gap apart. */
    fun onGrid(r: Rect, a: Area): Rect {
        fun line(v: Int) = Math.round(v / STEP.toDouble()).toInt() * STEP
        val x0 = line(r.x - a.x); val y0 = line(r.y - a.y)
        val x1 = line(r.x + r.w + GAP - a.x); val y1 = line(r.y + r.h + GAP - a.y)
        return clampInto(Rect(a.x + x0, a.y + y0, max(STEP, x1 - x0 - GAP), max(STEP, y1 - y0 - GAP)), a)
    }

    /** The cards of the automatic layout as placed cards, where they stand: they are on the grid already. Only where the area is
     *  shorter than they are (big tiles), or the line over the row moved them up, they move as a whole, then are made shorter. */
    fun placementOf(b: Plates.Board, a: Area): Placement {
        val all = b.columns.flatMap { it.cards }
        if (all.isEmpty()) return emptyMap()
        val top = all.minOf { it.second.y }; val bottom = all.maxOf { it.second.y + it.second.h }
        val up = if (top < a.y) top - a.y else max(0, min(bottom - (a.y + a.h), top - a.y))
        return all.associate { (id, c) ->
            val y = c.y - up
            id to onGrid(Rect(c.x, y, c.w, if (y + c.h > a.y + a.h) max(1, a.y + a.h - y) else c.h), a)
        }
    }

    /** the size a card is put at when it gets a place of its own (the clock: as in the automatic layout) */
    private fun wanted(id: CardId, a: Area, s: CardSizes) = when (id) {
        CardId.CLOCK -> 880 to Plates.clockHeight(s.clock, false)
        CardId.WEATHER -> 880 to weatherHeight(s.weatherDetail, s.cardSize)
        CardId.CALENDAR -> 600 to a.h
        CardId.NEWS -> 560 to 400
        CardId.QUOTE -> 560 to 160
    }

    /** A free place for a card: its usual size first, then smaller, scanning the grid from the top left; none: under the others. */
    fun placeCard(others: Placement, id: CardId, a: Area, s: CardSizes): Rect {
        val (ww, wh) = wanted(id, a, s)
        val fixed = id == CardId.WEATHER       // its height is its detail (resolve tries the smaller ones)
        fun free(r: Rect) = inside(r, a) && others.none { it.key != id && near(r, it.value) }
        var h = min(wh, a.h)
        while (h >= minHeight(id, s)) {
            for (w in min(ww, a.w) downTo minWidth(id) step STEP)
                for (y in a.y..a.y + a.h - h step STEP)
                    for (x in a.x..a.x + a.w - w step STEP) Rect(x, y, w, if (fixed) wh else h).let { if (free(it)) return it }
            if (fixed) break
            h -= STEP
        }
        val bottom = others.values.maxOfOrNull { it.y + it.h } ?: (a.y - GAP)
        return clampInto(Rect(a.x, bottom + GAP, ww, wh), a)
    }

    /** What was saved, for the cards on now: on the grid of the area (a different area height scales it), the weather's height by its
     *  detail, and a card turned on with no place (or whose place is taken) put where there is room. `was`: the area then. */
    fun resolve(saved: Placement, was: Area, on: List<CardId>, a: Area, s: CardSizes): Placement {
        val out = LinkedHashMap<CardId, Rect>()
        val k = if (was.h > 0) (a.h + GAP) / (was.h + GAP).toDouble() else 1.0
        fun clash(r: Rect) = out.values.any { near(r, it) }
        // the heights a card may take: the weather's by its detail (with all of it, as tall as it was put, if taller), and less where
        // that does not fit
        fun heights(id: CardId, r: Rect): List<Int> = if (id != CardId.WEATHER) listOf(max(minHeight(id, s), r.h)) else
            (if (s.weatherDetail >= 2) listOf(max(weatherHeight(2, s.cardSize), r.h)) else emptyList()) + (s.weatherDetail downTo 0).map { weatherHeight(it, s.cardSize) }
        for (id in CardId.entries) {
            val o = if (id in on) saved[id] ?: continue else continue
            val top = Math.round((o.y - was.y) * k).toInt(); val under = Math.round((o.y + o.h + GAP - was.y) * k).toInt()
            var r = onGrid(Rect(o.x, a.y + top, o.w, max(1, under - top - GAP)), a)
            r = r.copy(w = max(r.w, minWidth(id)))
            for (h in heights(id, r)) {
                var q = clampInto(r.copy(h = h), a)
                if (!clash(q)) { out[id] = q; break }
                // just under the cards it would touch
                q = q.copy(y = max(q.y, out.values.filter { near(q, it) }.maxOf { it.y + it.h + GAP }))
                if (inside(q, a) && !clash(q)) { out[id] = q; break }
            }
        }
        // turned on with no place of their own, or none left for it
        for (id in CardId.entries) {
            if (id !in on || id in out) continue
            var r = placeCard(out, id, a, s)
            if (id == CardId.WEATHER) for (d in s.weatherDetail - 1 downTo 0) {
                if (!clash(r) && inside(r, a)) break
                r = placeCard(out, id, a, s.copy(weatherDetail = d))
            }
            out[id] = r
        }
        return out
    }

    /** The board of placed cards: they become columns (cards whose widths overlap share one, top to bottom), so that the remote steps
     *  between them as between the automatic layout's columns. */
    fun layoutOf(p: Placement, cardSize: Int): Plates.Board {
        val columns = ArrayList<Triple<Int, Int, MutableList<Pair<CardId, Rect>>>>()
        var right = -1
        for ((id, r) in p.entries.sortedBy { it.value.x }.map { it.key to it.value }) {
            if (columns.isEmpty() || r.x >= right) { columns.add(Triple(r.x, r.w, mutableListOf())); right = r.x + r.w }
            right = max(right, r.x + r.w)
            val c = columns.last()
            c.third.add(id to r)
            columns[columns.lastIndex] = Triple(c.first, right - c.first, c.third)
        }
        return Plates.Board(false, columns.map { (x, w, cards) -> Plates.Column(x, w, cards.sortedBy { it.second.y }) }, custom = true,
            weatherFocus = p[CardId.WEATHER]?.let { weatherDetailFor(it.h, cardSize) >= 2 } ?: true)
    }

    /** How far `r` can go that way: to the area's edge, or to the gap from the nearest card ahead of it in its band; `touching`: the
     *  cards it is already a gap from that way. */
    private fun roomToward(p: Placement, id: CardId, r: Rect, dx: Int, dy: Int, a: Area, touching: MutableList<CardId>): Int {
        var room = max(0, if (dx > 0) a.x + a.w - (r.x + r.w) else if (dx < 0) r.x - a.x else if (dy > 0) a.y + a.h - (r.y + r.h) else r.y - a.y)
        for ((o, b) in p) {
            if (o == id) continue
            val band = if (dx != 0) b.y < r.y + r.h + GAP && r.y < b.y + b.h + GAP else b.x < r.x + r.w + GAP && r.x < b.x + b.w + GAP
            if (!band) continue
            var d = if (dx > 0) b.x - (r.x + r.w) else if (dx < 0) r.x - (b.x + b.w) else if (dy > 0) b.y - (r.y + r.h) else r.y - (b.y + b.h)
            if (d < 0) continue          // behind it
            d -= GAP
            if (d <= 0) { touching.add(o); d = 0 }
            room = min(room, d)
        }
        return room
    }

    private fun bbox(p: Placement, ids: List<CardId>): Rect {
        val all = ids.map { p.getValue(it) }
        val x0 = all.minOf { it.x }; val y0 = all.minOf { it.y }
        return Rect(x0, y0, all.maxOf { it.x + it.w } - x0, all.maxOf { it.y + it.h } - y0)
    }

    /** The blocks trade sides: `mine` (the picked-up card and what goes with it) and `theirs` (what is in its way). */
    private fun swapBlocks(p: Placement, mine: List<CardId>, theirs: List<CardId>, dx: Int, dy: Int): Placement {
        val m = bbox(p, mine); val t = bbox(p, theirs)
        val (mo, to) = when {
            dx > 0 -> t.w + GAP to m.x - t.x
            dx < 0 -> -(t.w + GAP) to m.x + m.w - (t.x + t.w)
            dy > 0 -> t.h + GAP to m.y - t.y
            else -> -(t.h + GAP) to m.y + m.h - (t.y + t.h)
        }
        return p.mapValues { (id, r) ->
            val d = if (id in mine) mo else if (id in theirs) to else 0
            if (dx != 0) r.copy(x = r.x + d) else r.copy(y = r.y + d)
        }
    }

    /** One step of the picked-up card `id`: a cell that way; with a card right there, the swap. The new places of everything, or null
     *  (no step). */
    fun step(p: Placement, id: CardId, dx: Int, dy: Int, a: Area): Placement? {
        val cur = p[id] ?: return null
        if (dx == 0 && dy == 0) return null
        val inWay = ArrayList<CardId>()
        if (roomToward(p, id, cur, dx, dy, a, inWay) >= STEP) return p + (id to cur.copy(x = cur.x + dx * STEP, y = cur.y + dy * STEP))
        if (inWay.isEmpty()) return null      // at the area's edge
        // 1. the ones in the way go behind it as a block; a card they would land on goes along with the picked-up one (and one the
        //    picked-up block would land on, with them): what was done one way can be undone the other
        val mine = arrayListOf(id); val theirs = ArrayList(inWay)
        for (round in 0 until 4) {
            val m = swapBlocks(p, mine, theirs, dx, dy)
            if (valid(m, a)) return m
            val rest = m.keys.filter { it !in mine && it !in theirs }
            val toMine = rest.filter { o -> theirs.any { near(m.getValue(it), m.getValue(o)) } }
            val toTheirs = rest.filter { o -> o !in toMine && mine.any { near(m.getValue(it), m.getValue(o)) } }
            if (toMine.isEmpty() && toTheirs.isEmpty()) break
            mine.addAll(toMine); theirs.addAll(toTheirs)
        }
        // 2. the one in the way trades places with it, each keeping its size
        val o = inWay.singleOrNull() ?: return null
        val b = p.getValue(o)
        val tries = if (dx != 0) {
            val ax = if (dx > 0) b.x + b.w - cur.w else b.x; val bx = if (dx > 0) cur.x else cur.x + cur.w - b.w
            listOf(Rect(ax, b.y, cur.w, cur.h) to Rect(bx, cur.y, b.w, b.h), Rect(ax, cur.y, cur.w, cur.h) to Rect(bx, b.y, b.w, b.h))
        } else {
            val ay = if (dy > 0) b.y + b.h - cur.h else b.y; val by = if (dy > 0) cur.y else cur.y + cur.h - b.h
            listOf(Rect(b.x, ay, cur.w, cur.h) to Rect(cur.x, by, b.w, b.h), Rect(cur.x, ay, cur.w, cur.h) to Rect(b.x, by, b.w, b.h))
        }
        return tries.map { (x, y) -> p + (id to clampInto(x, a)) + (o to clampInto(y, a)) }.firstOrNull { valid(it, a) }
    }

    /** `id` at `c`: the cards in its way that way move on just far enough, and the ones they then reach too; null when that takes any
     *  of them out of the area. */
    private fun pushAside(p: Placement, id: CardId, c: Rect, dx: Int, dy: Int, a: Area): Placement? {
        val m = LinkedHashMap(p); m[id] = c
        val moved = arrayListOf(id)
        for (round in 0 until 8) {
            var any = false
            var i = 0
            while (i < moved.size) {
                val b = m.getValue(moved[i])
                for (o in m.keys.toList()) {
                    val r = m.getValue(o)
                    if (o == id || o == moved[i] || !near(b, r)) continue
                    val d = if (dx > 0) b.x + b.w + GAP - r.x else if (dx < 0) r.x + r.w + GAP - b.x else if (dy > 0) b.y + b.h + GAP - r.y else r.y + r.h + GAP - b.y
                    if (d <= 0) continue
                    m[o] = if (dx != 0) r.copy(x = r.x + dx * d) else r.copy(y = r.y + dy * d)
                    if (o !in moved) moved.add(o)
                    any = true
                }
                i++
            }
            if (!any) break
        }
        return m.takeIf { valid(it, a) }
    }

    /** A size step: → wider ← narrower ↓ taller ↑ shorter, by a cell, the clock as any card. The weather's detail is a step of its
     *  own: brief, usual, full; taller than full by cells. A card that grows into others pushes them on that way when they have room;
     *  at the area's edge it grows the other way. The placement after it (null: no step) and the sizes then. */
    fun resize(p: Placement, id: CardId, dx: Int, dy: Int, a: Area, s: CardSizes): Pair<Placement?, CardSizes> {
        val r = p[id] ?: return null to s
        var w = r.w; var h = r.h
        if (dx != 0) w = max(min(r.w, minWidth(id)), r.w + dx * STEP)
        if (dy != 0 && id == CardId.WEATHER) {
            val h0 = weatherHeight(0, s.cardSize); val h1 = weatherHeight(1, s.cardSize); val h2 = weatherHeight(2, s.cardSize)
            val d = weatherDetailFor(r.h, s.cardSize)
            h = when {
                dy > 0 -> if (d == 0) h1 else if (d == 1) h2 else r.h + STEP
                d == 2 && r.h > h2 -> max(h2, r.h - STEP)
                d == 2 -> h1
                d == 1 -> h0
                else -> return null to s
            }
        } else if (dy != 0) h = max(min(r.h, minHeight(id, s)), r.h + dy * STEP)
        val sizes = if (id == CardId.WEATHER) s.copy(weatherDetail = weatherDetailFor(h, s.cardSize)) else s
        if (w == r.w && h == r.h) return null to s
        val c = r.copy(w = w, h = h)
        // smaller: from the right or the bottom, nothing in the way
        if (w <= r.w && h <= r.h) return p + (id to c) to sizes
        // bigger: to the right or down, the cards there moving on; with no room for them, the other way
        val gx = if (w > r.w) 1 else 0; val gy = if (h > r.h) 1 else 0
        pushAside(p, id, c, gx, gy, a)?.let { return it to sizes }
        val other = if (gx > 0) c.copy(x = r.x + r.w - w) else c.copy(y = r.y + r.h - h)
        return pushAside(p, id, other, -gx, -gy, a) to sizes
    }

    /** The nearest card that way from `id` (by their centres), or null. */
    fun toward(p: Placement, id: CardId, dx: Int, dy: Int): CardId? {
        val a = p[id] ?: return null
        return p.entries.filter { it.key != id }.mapNotNull { (o, b) ->
            val bx = b.x + b.w / 2.0 - (a.x + a.w / 2.0); val by = b.y + b.h / 2.0 - (a.y + a.h / 2.0)
            val along = if (dx != 0) bx * dx else by * dy
            if (along <= 0) null else o to along + abs(if (dx != 0) by else bx) * 2
        }.minByOrNull { it.second }?.first
    }
}
