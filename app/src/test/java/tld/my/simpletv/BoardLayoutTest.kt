package tld.my.simpletv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tld.my.simpletv.Plates.CardId
import kotlin.math.abs
import kotlin.math.roundToInt

// The same cases as tests/tests.cpp of the webOS version (boardlayout, arrange), so both place the cards alike.
class BoardLayoutTest {
    private val clock = Plates.ClockShape(160, true, 100, false)
    private fun on(weather: Boolean = false, calendar: Boolean = false, news: Boolean = false, quote: Boolean = false, c: Plates.ClockShape = clock, detail: Int = 2) =
        Plates.Cards(weather, calendar, news, quote, c, detail)
    private fun Plates.Board.r(id: CardId) = cards[id]?.let { listOf(it.x, it.y, it.w, it.h) }
    private fun Plates.Board.ids() = columns.map { c -> c.cards.joinToString("+") { it.first.name.lowercase() } }

    @Test fun twoColumns() {
        val l = Plates.boardLayout(on(true, true), 40)
        assertEquals(listOf(listOf(200, 40, 880, 200), listOf(200, 280, 880, 440), listOf(1120, 40, 600, 680)), listOf(l.r(CardId.CLOCK), l.r(CardId.WEATHER), l.r(CardId.CALENDAR)))
        assertEquals(listOf(520, 40, 880, 200), Plates.boardLayout(on(), 40).r(CardId.CLOCK))
        val q = Plates.boardLayout(on(true, true, quote = true), 40)
        assertEquals(listOf(listOf(1120, 40, 600, 480), listOf(1120, 560, 600, 160)), listOf(q.r(CardId.CALENDAR), q.r(CardId.QUOTE)))
        assertEquals(listOf(1120, 40, 600, 680), Plates.boardLayout(on(quote = true), 40).r(CardId.QUOTE))
    }

    @Test fun threeColumns() {
        val l = Plates.boardLayout(on(true, true, true, true), 40)
        assertEquals(true, l.narrow); assertEquals(listOf("clock+weather", "calendar", "news+quote"), l.ids())
        assertEquals(listOf(80 to 560, 680 to 560, 1280 to 560), l.columns.map { it.x to it.w })
        assertEquals(240, l.r(CardId.CLOCK)!![3])
        assertEquals(720, l.r(CardId.WEATHER)!!.let { it[1] + it[3] })
        assertEquals(listOf(181, 157, 120), listOf(Plates.narrowClockSize(clock.copy(size = 220)), Plates.narrowClockSize(clock.copy(size = 220, period = true)), Plates.narrowClockSize(clock.copy(size = 120))))
        assertEquals(200, Plates.clockHeight(clock.copy(showDate = false), true))
    }

    @Test fun theWeathersDetail() {
        assertEquals(listOf(120, 280, null, 160), listOf(Plates.weatherHeight(0, 100), Plates.weatherHeight(1, 100), Plates.weatherHeight(2, 100), Plates.weatherHeight(0, 150)))
        val l = Plates.boardLayout(on(true, true, detail = 0), 40)
        assertEquals(listOf(200, 280, 880, 120), l.r(CardId.WEATHER)); assertEquals(false, l.weatherFocus)
        assertEquals(CardId.WEATHER, Plates.nextInColumn(l, CardId.CLOCK, 1))
    }

    @Test fun theRowsPlate() {
        assertEquals(36, Plates.rowPlatePad(100))
        val c = Config(iconScale = 100)
        assertEquals(18, Plates.focusTop(c.copy(rowPlate = false)) - Plates.focusTop(c))
        assertTrue(Plates.boardTop(c) < Plates.boardTop(c.copy(rowPlate = false)))
    }

    @Test fun theRemote() {
        val l = Plates.boardLayout(on(true, true, true, true), 40)
        assertEquals(listOf(0, 1, 2), listOf(Plates.columnAt(l, 100f), Plates.columnAt(l, 960f), Plates.columnAt(l, 1900f)))
        assertEquals(listOf(CardId.WEATHER, CardId.CALENDAR, CardId.QUOTE), (0..2).map { Plates.entryCard(l, it) })
        assertEquals(CardId.CALENDAR, Plates.besideCard(l, CardId.WEATHER, 1)); assertNull(Plates.besideCard(l, CardId.WEATHER, -1))
        assertEquals(CardId.CLOCK, Plates.nextInColumn(l, CardId.WEATHER, -1))      // every widget can be stepped onto
        assertEquals(CardId.NEWS, Plates.nextInColumn(l, CardId.QUOTE, -1)); assertNull(Plates.nextInColumn(l, CardId.QUOTE, 1))
    }

    // ----- the widgets placed by hand -----

    private val sz = CardSizes(clock)
    private val a = Arrange.area(780)
    /** every card's edges on the grid's lines, inside the area, a cell apart */
    private fun gridded(p: Placement, a: Area) = p.values.all { (it.x - a.x) % 40 == 0 && (it.y - a.y) % 40 == 0 && it.w % 40 == 0 && it.h % 40 == 0 } && Arrange.valid(p, a)

    @Test fun theEditModeOpensOnTheLaunchersOwnLayout() {
        assertEquals(Area(50, 680), a); assertEquals(Area(52, 760), Arrange.area(863)); assertEquals(80 to 1760, a.x to a.w)
        for (k in 0 until 16) for (row in 560..1000 step 7) for (size in 80..220 step 10) for (detail in 0..2) {
            val l = Plates.boardLayout(on(k and 1 > 0, k and 2 > 0, k and 4 > 0, k and 8 > 0, clock.copy(size = size), detail), maxOf(Plates.MIN_TOP, ((row - Plates.BOARD_HEIGHT) / 2.0).roundToInt()))
            val ar = Arrange.area(row); val q = Arrange.placementOf(l, ar)
            if (row < 712) assertTrue(q.values.all { Arrange.inside(it, ar) && (it.y - ar.y) % 40 == 0 })
            else { assertTrue(gridded(q, ar)); assertEquals(l.cards, q) }
        }
    }

    @Test fun movingWidgets() {
        val p = Arrange.placementOf(Plates.boardLayout(on(true, true), 50), a)
        // the calendar into the clock and the weather: they go behind it as one block, and back
        val left = Arrange.step(p, CardId.CALENDAR, -1, 0, a)!!
        assertTrue(left.getValue(CardId.CALENDAR).x < left.getValue(CardId.CLOCK).x && left.getValue(CardId.CLOCK).x == left.getValue(CardId.WEATHER).x && gridded(left, a))
        assertTrue(Arrange.step(left, CardId.CALENDAR, 1, 0, a)!!.let { it.getValue(CardId.CALENDAR).x > it.getValue(CardId.CLOCK).x })
        val solo = mapOf(CardId.CLOCK to Rect(80, 50, 640, 200))
        assertEquals(Rect(120, 50, 640, 200), Arrange.step(solo, CardId.CLOCK, 1, 0, a)!![CardId.CLOCK])
        assertNull(Arrange.step(solo, CardId.CLOCK, -1, 0, a)); assertNull(Arrange.step(solo, CardId.CLOCK, 0, -1, a))
        val wide = mapOf(CardId.CALENDAR to Rect(80, 50, 1000, 680), CardId.NEWS to Rect(1120, 50, 720, 320), CardId.QUOTE to Rect(1120, 410, 720, 320))
        assertEquals(listOf(80, 80, 840), Arrange.step(wide, CardId.CALENDAR, 1, 0, a)!!.let { listOf(it.getValue(CardId.NEWS).x, it.getValue(CardId.QUOTE).x, it.getValue(CardId.CALENDAR).x) })
        val stuck = mapOf(CardId.CLOCK to Rect(80, 50, 600, 200), CardId.WEATHER to Rect(720, 50, 600, 320), CardId.CALENDAR to Rect(80, 290, 1240, 440))
        assertNull(Arrange.step(stuck, CardId.CLOCK, 1, 0, a))
        assertEquals(CardId.WEATHER, Arrange.toward(p, CardId.CLOCK, 0, 1))
        assertEquals(listOf(2, 1), Arrange.layoutOf(p, 100).columns.map { it.cards.size })
    }

    @Test fun sizingWidgets() {
        assertEquals(listOf(120, 280, 440), (0..2).map { Arrange.weatherHeight(it, 100) })
        val wp = mapOf(CardId.WEATHER to Rect(80, 50, 880, 440))
        val (up, s1) = Arrange.resize(wp, CardId.WEATHER, 0, -1, a, sz)
        assertEquals(280 to 1, up!!.getValue(CardId.WEATHER).h to s1.weatherDetail)
        assertEquals(0, Arrange.resize(up, CardId.WEATHER, 0, -1, a, s1).second.weatherDetail)
        assertEquals(480, Arrange.resize(wp, CardId.WEATHER, 0, 1, a, sz).first!!.getValue(CardId.WEATHER).h)
        val cw = mapOf(CardId.CLOCK to Rect(200, 50, 880, 200), CardId.WEATHER to Rect(200, 290, 880, 280), CardId.CALENDAR to Rect(1120, 50, 600, 680))
        val taller = Arrange.resize(cw, CardId.CLOCK, 0, 1, a, sz).first!!
        assertEquals(240 to 330, taller.getValue(CardId.CLOCK).h to taller.getValue(CardId.WEATHER).y)
        val wider = Arrange.resize(cw, CardId.CLOCK, 1, 0, a, sz).first!!
        assertEquals(920 to 1160, wider.getValue(CardId.CLOCK).w to wider.getValue(CardId.CALENDAR).x)
        assertEquals(cw, Arrange.resize(Arrange.resize(cw, CardId.CLOCK, -1, 0, a, sz).first!!, CardId.CLOCK, 1, 0, a, sz).first)
        assertEquals(Rect(920, 50, 920, 200), Arrange.resize(mapOf(CardId.CLOCK to Rect(960, 50, 880, 200)), CardId.CLOCK, 1, 0, a, sz).first!![CardId.CLOCK])
    }

    /** Whatever is pressed, everything stays on the grid, and a card alone in its way goes exactly one cell. */
    @Test fun thousandsOfPresses() {
        val rnd = kotlin.random.Random(7)
        for (k in 1 until 16) for (row in listOf(712, 780, 863, 940)) {
            val ar = Arrange.area(row)
            var q = Arrange.placementOf(Plates.boardLayout(on(k and 1 > 0, k and 2 > 0, k and 4 > 0, k and 8 > 0), ((row - Plates.BOARD_HEIGHT) / 2.0).roundToInt()), ar)
            var s = sz
            repeat(1500) {
                val id = q.keys.random(rnd); val way = rnd.nextInt(4)
                val dx = if (way == 0) -1 else if (way == 1) 1 else 0; val dy = if (way == 2) -1 else if (way == 3) 1 else 0
                if (rnd.nextBoolean()) Arrange.step(q, id, dx, dy, ar)?.let { m ->
                    if (m.count { it.value != q[it.key] } == 1) assertEquals(40, abs(m.getValue(id).x - q.getValue(id).x) + abs(m.getValue(id).y - q.getValue(id).y))
                    q = m
                } else Arrange.resize(q, id, dx, dy, ar, s).let { (m, t) -> if (m != null) { q = m; s = t } }
                assertTrue(gridded(q, ar))
            }
        }
    }

    @Test fun whatWasSaved() {
        val p = Arrange.placementOf(Plates.boardLayout(on(true, true), 50), a)
        // a card whose place is taken gets a free one; the others stay
        val res = Arrange.resolve(p - CardId.CALENDAR + (CardId.NEWS to p.getValue(CardId.WEATHER)), a, listOf(CardId.CLOCK, CardId.WEATHER, CardId.NEWS), a, sz)
        assertTrue(res.size == 3 && gridded(res, a) && res[CardId.WEATHER] == p[CardId.WEATHER])
        // a smaller area: everything still fits, the weather shows less
        val small = Arrange.area(660)
        val scaled = Arrange.resolve(p, a, listOf(CardId.CLOCK, CardId.WEATHER, CardId.CALENDAR), small, sz)
        assertTrue(scaled.size == 3 && gridded(scaled, small) && Arrange.weatherDetailFor(scaled.getValue(CardId.WEATHER).h, 100) < 2)
    }
}
