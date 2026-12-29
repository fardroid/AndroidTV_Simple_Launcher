package tld.my.simpletv.ui

// The home screen: the clock, weather and calendar cards on the frosted plates, and the row of apps. With the remote:
// ← → along the row, OK opens, OK held (or Menu) opens the app's menu, ↑ climbs to the widgets, ↓ or Back returns. On the weather
// ← → choose the day; on the calendar's head they change the day, ↑ the month, OK goes back to today. OK held on any widget picks it
// up, to be moved and sized (ui/ArrangeMode.kt). Back on the row goes to the first tile.

import tld.my.simpletv.R
import tld.my.simpletv.str
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import tld.my.simpletv.GlassKind
import tld.my.simpletv.Sun
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import tld.my.simpletv.Apps
import tld.my.simpletv.Cal
import tld.my.simpletv.FeedItem
import tld.my.simpletv.LauncherState
import tld.my.simpletv.Lang
import tld.my.simpletv.Plates
import tld.my.simpletv.Area
import tld.my.simpletv.Arrange
import tld.my.simpletv.CardSizes
import tld.my.simpletv.IconStyle
import tld.my.simpletv.LayoutConfig
import tld.my.simpletv.PlateMode
import tld.my.simpletv.Plates.CardId
import tld.my.simpletv.Rect
import kotlinx.coroutines.launch
import tld.my.simpletv.Screen
import tld.my.simpletv.Weather
import java.time.Instant
import java.time.ZoneId

@Composable
fun HomeScreen(state: LauncherState, keys: KeyTarget, active: Boolean) {
    val context = LocalContext.current
    val c = state.config
    /** the widget the remote is on; null: on the row */
    var zone by remember { mutableStateOf<CardId?>(null) }
    var selected by remember { mutableIntStateOf(0) }
    var fast by remember { mutableStateOf(false) }
    var weatherDay by remember { mutableIntStateOf(0) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var dayDir by remember { mutableIntStateOf(0) }
    var monthMode by remember { mutableStateOf(false) }
    var month by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf<List<String>?>(null) }
    var movingKey by remember { mutableStateOf<String?>(null) }
    /** the edit mode of the widgets */
    var arranging by remember { mutableStateOf<Arranging?>(null) }
    /** the calendar: the remote is on its head (the date and its arrows) rather than on the day's events */
    var calHead by remember { mutableStateOf(false) }
    var calScroll by remember { mutableIntStateOf(0) }
    var calMax by remember { mutableIntStateOf(0) }
    var newsPage by remember { mutableIntStateOf(0) }
    var newsSel by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<FeedItem?>(null) }

    val nowMs = state.nowMs
    val now = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val weatherData = if (c.weatherOn) state.weatherFor(nowMs) else null
    val calendarOn = c.calendarOn && c.calendars.isNotEmpty()
    val calendar = if (calendarOn) state.calendarFor(nowMs) else null
    val newsOn = c.newsOn && state.newsSources().isNotEmpty()
    val news = if (newsOn) state.newsFor() else null
    val quote = if (c.quoteOn) state.quoteFor() else null

    // where the cards stand, and the row's geometry (for the way up from the selected tile)
    val dock = Plates.dock(c)
    val cardsOn = Plates.Cards(weatherData != null, calendarOn, newsOn, c.quoteOn, Plates.clockShape(c), c.weatherDetail, c.cardSize)
    val shownCards = listOfNotNull(CardId.CLOCK, CardId.WEATHER.takeIf { cardsOn.weather }, CardId.CALENDAR.takeIf { calendarOn }, CardId.NEWS.takeIf { newsOn }, CardId.QUOTE.takeIf { c.quoteOn })
    val area = Arrange.area(Plates.focusTop(c))
    val sizes = CardSizes(Plates.clockShape(c), c.weatherDetail, c.cardSize)
    val ar = arranging
    // placed by hand: the edit mode's places, or the saved ones fitted to the area and the cards on now
    val placed = remember(c.layout, shownCards, area, sizes) { if (c.layout.custom) Arrange.layoutOf(Arrange.resolve(c.layout.cards, Area(c.layout.areaY, c.layout.areaH), shownCards, area, sizes), c.cardSize) else null }
    val byHand = ar?.let { Arrange.layoutOf(it.now, c.cardSize) } ?: placed
    // a new version: a line of its own over the row (as Simple LG launcher 2.2.5), and the row goes down to make room for it, as
    // far as the bottom margin lets it, then the cards go up (placed by hand, they stay)
    val laneOn = c.updateCheck && state.update != null && ar == null
    val (laneDown, laneUp) = if (laneOn) Plates.laneRoom(c, byHand ?: Plates.boardLayout(cardsOn, Plates.boardTop(c))) else 0 to 0
    val board = byHand ?: Plates.boardLayout(cardsOn, Plates.boardTop(c) - laneUp)
    val weatherRect = board.rect(CardId.WEATHER)
    val weatherLevel = if (board.custom) weatherRect?.let { Arrange.weatherDetailFor(it.h, c.cardSize) } ?: 2 else c.weatherDetail
    // on a narrow card the weather shows five days instead of seven, so that the names and temperatures keep their room
    val maxDays = if (if (board.custom) (weatherRect?.w ?: 880) < 700 else board.narrow) 5 else 7
    val weatherView = remember(weatherData, c.fahrenheit, c.city, weatherDay, Lang.current, maxDays) {
        weatherData?.let { Weather.view(it, c.fahrenheit, c.city?.name.orEmpty(), weatherDay).let { v -> if (v.days.size > maxDays) v.copy(days = v.days.take(maxDays)) else v } }
    }
    val laneDrop by androidx.compose.animation.core.animateFloatAsState(laneDown.toFloat(), tween(450, easing = Ease.inOut), label = "laneDrop")
    val laneShow by androidx.compose.animation.core.animateFloatAsState(if (laneOn) 1f else 0f, tween(if (laneOn) 450 else 250, easing = Ease.inOut), label = "laneShow")
    val newsRect = board.rect(CardId.NEWS)
    val newsK = c.cardSize / 100f
    val (newsPer, newsPageCount) = newsPages(news?.items?.size ?: 0, (newsRect?.h ?: Plates.BOARD_HEIGHT).toFloat(), newsK)

    // the home row: the apps in the user's order (the web pages and the box's settings among them), then the launcher's own tiles
    val appTiles = remember(state.apps, c.appOrder, c.hidden, c.names, c.plainIcons, Lang.current) {
        Apps.ordered(state.apps, c).map { tileOf(it, c) }
    }
    val update = if (c.updateCheck) state.update else null
    // while it downloads the tile's name says how far it has come
    val percent = state.updateProgress?.let { (it * 20).toInt() * 5 }
    val ownTiles = remember(Lang.current, update, percent) {
        listOfNotNull(
            update?.let { TileItem(Apps.UPDATE, if (percent != null) "${str(R.string.update_the_launcher)} · $percent%" else str(R.string.update_the_launcher), null, R.drawable.sys_update, Color(0xFF248A3D)) },
            TileItem(Apps.LAUNCHER_SETTINGS, str(R.string.launcher_settings), null, R.drawable.sys_launcher, Color(0xFF5245D0)),
        )
    }
    val ordered = moving?.let { keysInOrder -> keysInOrder.mapNotNull { k -> appTiles.firstOrNull { it.key == k } } } ?: appTiles
    val items = ordered + ownTiles
    // the highlight stays on the tile it was on when the list came again (a tile was added or removed)
    val before = remember { arrayOfNulls<Any>(2) }
    val itemKeys = items.map { it.key }
    if (before[0] != null && before[0] != itemKeys && moving == null && selected > 0) itemKeys.indexOf(before[1]).let { if (it >= 0) selected = it }
    if (selected > items.lastIndex) selected = maxOf(0, items.lastIndex)
    before[0] = itemKeys; before[1] = itemKeys.getOrNull(selected)

    // Home pressed while the launcher was already in front: back to the start. Coming back from an app: the cards reset,
    // the row stays where it was.
    var seenPresses by remember { mutableIntStateOf(state.homePresses) }
    LaunchedEffect(state.homePresses, state.homeReset) {
        if (state.homePresses == seenPresses) return@LaunchedEffect
        seenPresses = state.homePresses
        // what is in hand goes back; what was put down is saved already
        arranging = null; moving = null; movingKey = null
        zone = null; weatherDay = 0; dayOffset = 0; dayDir = 0; monthMode = false; month = 0
        calHead = false; calScroll = 0; newsPage = 0; newsSel = 0; detail = null
        if (state.homeReset) selected = 0
    }

    fun open(item: TileItem) {
        when (item.key) {
            Apps.LAUNCHER_SETTINGS -> state.screen = Screen.SETTINGS
            // the new version: asks first; a release without an APK shows over the screen, with the QR code of its page
            Apps.UPDATE -> state.updatePressed { u -> detail = FeedItem(str(R.string.version_of_the_launcher_is_out, u.version), u.url, 0L, "Simple TV launcher", u.notes, -1) }
            else -> item.app?.let { state.open(it) }
        }
    }

    fun menuFor(item: TileItem): List<DialogRow>? {
        val app = item.app ?: return null
        return listOfNotNull(
            DialogRow(str(R.string.move)) { moving = appTiles.map { it.key }; movingKey = item.key },
            DialogRow(str(R.string.hide_from_the_home_screen)) { state.hide(app.pkg) },
            if (app.component != null) DialogRow(str(R.string.app_info)) { Apps.openAppInfo(context, app.pkg) } else null,
            if (app.component != null) DialogRow(str(R.string.uninstall), danger = true) { Apps.uninstall(context, app.pkg) } else null,
            if (app.url != null) DialogRow(str(R.string.p_remove), danger = true) { state.removeLink(app.pkg) } else null,
        )
    }

    // ----- the edit mode of the widgets -----
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val nope = remember { androidx.compose.animation.core.Animatable(1f) }
    var nopeWay by remember { mutableStateOf(0 to 0) }
    /** the cards glide to their places (in the edit mode and on the way out of it) */
    var glide by remember { mutableStateOf(false) }
    fun startArrange(held: CardId?) {
        if (arranging != null || moving != null) return
        detail = null
        // the widgets where they stand now, placed by hand or by the launcher: both are on the grid already, nothing moves
        val p = Arrange.placementOf(board, area)
        val s = p[CardId.WEATHER]?.let { sizes.copy(weatherDetail = Arrange.weatherDetailFor(it.h, c.cardSize)) } ?: sizes
        zone = null; glide = true
        arranging = Arranging(area, p, s, held?.takeIf { it in p })
    }
    fun arrangeKey(a: Arranging, key: Nav) {
        when (a.key(key)) {
            Arranged.GOES_ON -> {}
            Arranged.REFUSED -> {
                nopeWay = (if (key == Nav.LEFT) -1 else if (key == Nav.RIGHT) 1 else 0) to (if (key == Nav.UP) -1 else if (key == Nav.DOWN) 1 else 0)
                scope.launch { nope.snapTo(0f); nope.animateTo(1f, tween(320, easing = androidx.compose.animation.core.LinearEasing)) }
            }
            // put down: saved; the places of the widgets turned off now stay as they were. The remote stays on the widget, to go on from there
            Arranged.PUT_DOWN -> {
                state.update { it.copy(layout = LayoutConfig(true, a.area.y, a.area.h, it.layout.cards + a.now), weatherDetail = if (CardId.WEATHER in a.now) a.sizes.weatherDetail else it.weatherDetail) }
                zone = a.id; arranging = null
            }
            Arranged.LEFT -> { zone = a.id; arranging = null }
        }
    }
    LaunchedEffect(ar == null) { if (ar == null) { kotlinx.coroutines.delay(300); glide = false } }
    // asked for in Settings → Widgets
    LaunchedEffect(state.arrangeAsked) { if (state.arrangeAsked) { state.arrangeAsked = false; startArrange(null) } }

    fun shiftDay(days: Int) {
        dayDir = if (days > 0) 1 else if (days < 0) -1 else 0
        dayOffset = (dayOffset + days).coerceIn(-Cal.BACK_DAYS, Cal.AHEAD_DAYS)
        calScroll = 0
    }

    fun shiftMonth(months: Int) {
        val lo = Cal.monthOffsetOfDay(nowMs, -Cal.BACK_DAYS); val hi = Cal.monthOffsetOfDay(nowMs, Cal.AHEAD_DAYS)
        month = (month + months).coerceIn(lo, hi)
    }

    fun leaveMonth() {
        if (Cal.monthOffsetOfDay(nowMs, dayOffset) != month) {
            val first = Cal.dayOffsetOfMonth(nowMs, month)
            dayDir = if (first > dayOffset) 1 else -1
            dayOffset = first.coerceIn(-Cal.BACK_DAYS, Cal.AHEAD_DAYS)
        }
        monthMode = false
    }

    // ----- stepping between the cards (the rules of the webOS version's Home screen) -----
    fun enter(card: CardId?): Boolean {
        if (card == CardId.CALENDAR) calHead = false
        if (card == CardId.NEWS) newsSel = newsPage * newsPer
        if (card != null) zone = card
        return card != null
    }
    /** The card above, or (with nothing above) the card the remote steps onto in the next column on the right. */
    fun enterAbove(from: CardId) {
        if (enter(Plates.nextInColumn(board, from, -1))) return
        val index = board.columns.indexOfFirst { col -> col.cards.any { it.first == from } }
        for (i in index + 1 until board.columns.size) if (enter(Plates.entryCard(board, i))) return
    }
    fun leaveDown(from: CardId) { if (!enter(Plates.nextInColumn(board, from, 1))) zone = null }
    fun leaveSide(from: CardId, step: Int) { enter(Plates.besideCard(board, from, step)) }
    fun selectedTileX() = rowLeft(items.size, selected, dock, c.sideMargin) + selected * (dock.tileW + TILE_GAP) + dock.tileW / 2f

    SideEffect {
        if (!active) return@SideEffect
        keys.mark = { listOf(zone, selected, weatherDay, dayOffset, month, monthMode, calHead, calScroll, newsSel, moving, arranging?.id, arranging?.now) }
        keys.handler = handler@{ key, repeat ->
            fast = repeat
            detail?.let {
                if (key == Nav.BACK || key == Nav.OK || key == Nav.HOLD) detail = null
                return@handler
            }
            arranging?.let { arrangeKey(it, key); return@handler }
            moving?.let { order ->
                val i = order.indexOf(movingKey)
                when (key) {
                    Nav.LEFT, Nav.RIGHT -> {
                        val j = i + if (key == Nav.LEFT) -1 else 1
                        if (i >= 0 && j in order.indices) {
                            moving = order.toMutableList().also { it[i] = order[j]; it[j] = order[i] }
                            selected = j
                        }
                    }
                    Nav.OK -> { state.setOrder(Apps.savedOrder(order, c.appOrder)); moving = null; movingKey = null }
                    // back where it was
                    Nav.BACK -> { selected = appTiles.indexOfFirst { it.key == movingKey }.coerceAtLeast(0); moving = null; movingKey = null }
                    else -> {}
                }
                return@handler
            }
            // OK held on a widget picks it up
            zone?.let { if (key == Nav.HOLD) { startArrange(it); return@handler } }
            when (val card = zone) {
                CardId.WEATHER -> if (!board.weatherFocus) plainCardKey(card, key, ::leaveSide, ::enterAbove, ::leaveDown) { zone = null } else {
                    val days = weatherView?.days?.size ?: 1
                    val day = weatherDay.coerceAtMost(maxOf(0, days - 1))
                    when (key) {
                        // ← → choose the day; past the first or the last day they go on to the card beside
                        Nav.LEFT -> if (day > 0) weatherDay = day - 1 else leaveSide(CardId.WEATHER, -1)
                        Nav.RIGHT -> if (day < days - 1) weatherDay = day + 1 else leaveSide(CardId.WEATHER, 1)
                        Nav.UP -> enterAbove(CardId.WEATHER)
                        Nav.DOWN -> leaveDown(CardId.WEATHER)
                        Nav.BACK -> zone = null
                        Nav.OK -> weatherDay = 0
                        else -> {}
                    }
                }
                // Two steps on the calendar: its body (the day's events, or the month's days), where ← → go on to the cards beside,
                // and above it the head (the date and its arrows), where ← → turn the days or the months.
                CardId.CALENDAR -> if (calHead) when (key) {
                    Nav.LEFT -> if (monthMode) shiftMonth(-1) else shiftDay(-1)
                    Nav.RIGHT -> if (monthMode) shiftMonth(1) else shiftDay(1)
                    Nav.DOWN -> calHead = false
                    Nav.UP -> if (!monthMode) { month = Cal.monthOffsetOfDay(nowMs, dayOffset); monthMode = true; calHead = false }
                    Nav.BACK -> if (monthMode) leaveMonth() else zone = null
                    Nav.OK -> if (monthMode) leaveMonth() else { dayDir = if (dayOffset > 0) -1 else 1; dayOffset = 0; calScroll = 0 }
                    else -> {}
                } else when (key) {
                    Nav.LEFT -> leaveSide(CardId.CALENDAR, -1)
                    Nav.RIGHT -> leaveSide(CardId.CALENDAR, 1)
                    Nav.OK -> if (monthMode) leaveMonth() else { dayDir = if (dayOffset > 0) -1 else 1; dayOffset = 0; calScroll = 0 }
                    Nav.UP -> if (monthMode) calHead = true else if (calScroll > 0) calScroll-- else calHead = true
                    Nav.DOWN -> if (monthMode) { leaveMonth(); calHead = true } else if (calScroll < calMax) calScroll++ else leaveDown(CardId.CALENDAR)
                    Nav.BACK -> if (monthMode) { leaveMonth(); calHead = true } else zone = null
                    else -> {}
                }
                CardId.NEWS -> {
                    val count = news?.items?.size ?: 0
                    val first = newsPage * newsPer
                    val last = minOf(count, first + newsPer) - 1
                    when (key) {
                        // ← → turn the pages; before the first or after the last they go on to the card beside
                        Nav.LEFT, Nav.RIGHT -> {
                            val step = if (key == Nav.LEFT) -1 else 1
                            val page = newsPage + step
                            if (page < 0 || page > newsPageCount - 1) leaveSide(CardId.NEWS, step) else { newsPage = page; newsSel = page * newsPer }
                        }
                        Nav.UP -> if (newsSel > first) newsSel-- else enterAbove(CardId.NEWS)
                        Nav.DOWN -> if (newsSel < last) newsSel++ else leaveDown(CardId.NEWS)
                        Nav.OK -> news?.items?.getOrNull(newsSel)?.let { detail = it }
                        Nav.BACK -> zone = null
                        else -> {}
                    }
                }
                // the clock and the quote: nothing to choose on them, only holding OK
                CardId.CLOCK, CardId.QUOTE -> plainCardKey(card, key, ::leaveSide, ::enterAbove, ::leaveDown) { zone = null }
                null -> when (key) {
                    Nav.LEFT -> selected = (selected - 1).coerceAtLeast(0)
                    Nav.RIGHT -> selected = (selected + 1).coerceAtMost(items.lastIndex)
                    // up from the row climbs to the column above the selected tile
                    Nav.UP -> enter(Plates.entryCard(board, Plates.columnAt(board, selectedTileX())))
                    Nav.OK -> items.getOrNull(selected)?.let(::open)
                    Nav.HOLD -> items.getOrNull(selected)?.let { t -> menuFor(t)?.let { state.dialogs.menu(t.label, it) } }
                    Nav.BACK -> selected = 0
                    Nav.DOWN -> {}
                }
            }
        }
    }

    // Dim the picture: the wallpaper and the glass that much darker, and the plates chosen for the picture as dimmed
    val dim = Sun.dim(c, nowMs)
    fun seen(map: FloatArray) = if (dim <= 0f) map else FloatArray(map.size) { map[it] * (1 - dim) }
    val shift = if (c.pixelShift) Plates.shiftAt(nowMs) else 0 to 0
    val rowTop = (Plates.SCREEN_H - c.bottomMargin - (dock.tileH + dock.labelBlock)).toFloat()
    // the plates: one look for all, the row's among them, from the brightest place behind any of them. With no plates on the cards the
    // row's own is Auto, by what is behind it alone; glass tiles on no plate have no colour then either, only the glass
    val rowRects = when {
        c.rowPlate -> listOf(rowPlateRect(items.size, rowLeft(items.size, selected, dock, c.sideMargin), rowTop, dock, c.iconScale).let { r -> val x = maxOf(0, r.x); Rect(x, r.y, minOf(Plates.SCREEN_W, r.x + r.w) - x, r.h) })
        c.iconStyle == IconStyle.GLASS -> listOf(Rect(0, rowTop.toInt(), Plates.SCREEN_W, dock.tileH))
        else -> emptyList()
    }
    val rowMode = if (c.iconStyle == IconStyle.GLASS && !c.rowPlate) PlateMode.NEUTRAL else PlateMode.AUTO
    val bare = c.plates == PlateMode.NONE
    fun cardsLook(map: FloatArray?) = Plates.looks(c.plates, map, Plates.lookRects(board) + rowRects, Themes.current.plate, Themes.current.mid)
    fun rowLook(map: FloatArray?) = if (bare) Plates.looks(rowMode, map, rowRects, Themes.current.plate, Themes.current.mid) else cardsLook(map)
    val mapNow = if (c.wallpaperOn) state.wall.current?.map?.let(::seen) else null
    val mapBefore = if (c.wallpaperOn) state.wall.previous?.map?.let(::seen) else null
    val look = cardsLook(mapNow)
    val lookBefore = mapBefore?.let(::cardsLook)
    val glass = if (c.glass && c.wallpaperOn) GlassStyle(c.glassKind, dim, state.lenses) else null
    SideEffect {
        if (glass?.kind == GlassKind.LIQUID) state.lenses.keep(listOf(state.wall.current, state.wall.previous))
        WidgetFont.halo = bare
    }

    // the news turn their pages by themselves every 20 s while the remote is elsewhere
    LaunchedEffect(newsOn, zone == CardId.NEWS, detail == null, newsPageCount, newsPage) {
        if (newsOn && zone != CardId.NEWS && detail == null && newsPageCount > 1) {
            kotlinx.coroutines.delay(20_000)
            newsPage = (newsPage + 1) % newsPageCount
            newsSel = newsPage * newsPer
        }
    }

    // a card that has gone (switched off in Settings) cannot keep the focus
    LaunchedEffect(newsOn, weatherView != null, calendarOn, c.quoteOn) {
        if (zone != null && board.rect(zone!!) == null) zone = null
        if (!newsOn) detail = null
    }

    Box(Modifier.fillMaxSize()) {
        // under the screen saver the wallpaper slowly zooms and drifts, and its shade goes
        Box(Modifier.fillMaxSize().graphicsLayer {
            val t = state.saver.frameMs
            if (t != 0L) {
                val (x, y, k) = state.saver.view(t)
                scaleX = k; scaleY = k
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(x / 1920f, y / 1080f)
            }
        }) { Background(state.wall, c.wallpaperOn, dim, shade = { val t = state.saver.frameMs; if (t == 0L) 1f else 1f - state.saver.progress(t) }) }
        // under Settings only the wallpaper shows (as in the webOS app), the rest only while Settings peeks aside to show a change; the rest stays put, ready for when Settings closes
        // pixel shift moves the cards and the row a few pixels once a minute (Plates.shiftAt); the wallpaper stays
        val arrangeFade by androidx.compose.animation.core.animateFloatAsState(if (ar != null) 1f else 0f, tween(220, easing = Ease.out), label = "arrange")
        val passage = state.passage
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = if (state.screen == Screen.SETTINGS) state.peek else 1f
            translationX = shift.first * density; translationY = shift.second * density
            // the way back from an app: the screen settles from a little larger
            val v = passage.view; scaleX = v; scaleY = v
        }) {
        // under the screen saver the cards fade a beat after the row
        Box(Modifier.fillMaxSize().graphicsLayer { val t = state.saver.frameMs; alpha = if (t == 0L) 1f else 1f - state.saver.cards(t) }) {
        // the widget in hand last, over the others
        val chosen = ar?.id
        board.cards.entries.sortedBy { it.key == chosen }.forEach { (id, rect) ->
            androidx.compose.runtime.key(id) {
                val on = zone == id && ar == null
                Plate(rect, state.wall, look, lookBefore, glass?.forFocusable(), c.shadows, on, shift, bare, glide,
                    lifted = chosen == id && ar?.mode == ArrangeMode.MOVE,
                    shake = { if (chosen != id) 0f to 0f else { val t = nope.value; val off = 14f * (kotlin.math.sin(t * 2 * Math.PI) * (1 - t)).toFloat(); nopeWay.first * off to nopeWay.second * off } },
                    // the others stay well in sight
                    fade = if (chosen != null && chosen != id || chosen == null && arrangeFade > 0f && zone != id) 1f - 0.3f * arrangeFade else 1f) {
                    when (id) {
                        CardId.CLOCK -> ClockCard(now, c, rect, board.narrow, board.custom)
                        CardId.WEATHER -> weatherView?.let { v -> WeatherCard(v, c.cardSize / 100f, now, on, weatherLevel) }
                        CardId.CALENDAR -> CalendarCard(
                            calendar, dayOffset, nowMs, c.clock24, on, monthMode, month, dayDir, c.cardSize / 100f, state.calendarLoading,
                            headFocus = calHead, scroll = calScroll, onMaxScroll = { calMax = it },
                        )
                        CardId.NEWS -> NewsCard(news?.items, state.newsLoading, newsPage, newsSel, on && active, rect.h.toFloat(), newsK, nowMs)
                        CardId.QUOTE -> QuoteCard(quote, state.quoteLoading, rect.h.toFloat(), newsK)
                    }
                }
            }
        }
        }
        // under the screen saver the row sinks 60 px and fades
        val saverRow = { val t = state.saver.frameMs; if (t == 0L) 0f else state.saver.row(t) }
        val tiles = TileLook(c.iconStyle, c.tileShape, Plates.tileRadius(c.iconScale), state.wall, rowLook(mapNow), mapBefore?.let(::rowLook), glass, c.shadows, c.rowPlate)
        val opening = passage.opening
        Dock(
            items, selected, active && zone == null && ar == null, fast, movingKey, opening, dock, c.iconScale, c.sideMargin, rowTop, tiles, c.labelsSelectedOnly, shift,
            { laneDrop }, arrangeFade,
            Modifier.graphicsLayer { val r = saverRow(); translationY = (SaverState.ROW_SINK * r + laneDrop) * density; alpha = 1f - r },
        )
        // the line over the row: a green round icon, the news and a dimmer note, over the wallpaper with a soft shadow
        if (laneShow > 0.01f) state.update?.let { u ->
            val focusTop = rowTop - dock.tileH * (Plates.FOCUS_SCALE - 1) + laneDrop
            UpdateLane(str(R.string.update_out, u.version), "· " + str(R.string.update_out_text), c.sideMargin.toFloat(), focusTop - Plates.LANE_BELOW - Plates.LANE_H,
                Modifier.graphicsLayer { alpha = laneShow * (1f - saverRow()) })
        }
        if (moving != null) {
            Hint("← →  " + str(R.string.move) + "   ·   OK  " + str(R.string.done) + "   ·   ↩  " + str(R.string.cancel), Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
        // an app is being opened: its tile grows a little and stays bright while the rest dims; and the way back, out of the dark
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = passage.veil }.background(Color.Black))
        if (opening != null) items.indexOfFirst { it.key == opening }.takeIf { it >= 0 }?.let { i ->
            val x = rowLeft(items.size, selected, dock, c.sideMargin) + i * (dock.tileW + TILE_GAP); val y = rowTop + laneDrop
            val at = Rect(x.toInt() + shift.first, y.toInt() + shift.second, dock.tileW, dock.tileH)
            Tile(items[i], true, false, dock, tiles, c.labelsSelectedOnly, { at }, at, Modifier.offset(x.dp, y.dp).graphicsLayer {
                val g = passage.press; scaleX = g; scaleY = g
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, dock.tileH / 2f / (dock.tileH + dock.labelBlock))
            })
        }
        ar?.let { ArrangeOverlay(it, board.rect(it.id), arrangeFade) }
        detail?.let { NewsDetail(it, nowMs) }
        }
    }
}

/** A tile of the row or of Settings' grid for an app, a web page or the box's settings. */
fun tileOf(a: tld.my.simpletv.AppEntry, c: tld.my.simpletv.Config) = when {
    a.system -> TileItem(a.pkg, Apps.label(a, c), a, if (a.icon == null) R.drawable.sys_gear else null, Color(0xFF636366), a.pkg in c.plainIcons)
    a.url != null -> TileItem(a.pkg, Apps.label(a, c), a, null, Color(0xFF3A3A3C), a.pkg in c.plainIcons)
    else -> TileItem(a.pkg, Apps.label(a, c), a, null, null, a.pkg in c.plainIcons)
}

/** The keys of a widget with nothing to choose on it. */
private fun plainCardKey(card: CardId, key: Nav, side: (CardId, Int) -> Unit, above: (CardId) -> Unit, down: (CardId) -> Unit, back: () -> Unit) {
    when (key) {
        Nav.LEFT -> side(card, -1)
        Nav.RIGHT -> side(card, 1)
        Nav.UP -> above(card)
        Nav.DOWN -> down(card)
        Nav.BACK -> back()
        else -> {}
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier) {
    BasicText(text, modifier.background(Color(0x99000000), RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 8.dp), style = text(20f, 400, Hue.textSecondary))
}

/** The line over the row (a new version): a round green icon with the download arrow, the words, and a dimmer note after them. */
@Composable
private fun UpdateLane(title: String, note: String, x: Float, y: Float, modifier: Modifier) {
    val shadow = androidx.compose.ui.graphics.Shadow(Color(0x8C000000), androidx.compose.ui.geometry.Offset(0f, 1f), 10f)
    Row(modifier.offset(x.dp, y.dp).height(Plates.LANE_H.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(NoticeKind.UPDATE.color, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            LineGlyph(Glyph.DOWNLOAD, Modifier.size(18.dp), Color.White, 2.4f)
        }
        Spacer(Modifier.width(12.dp))
        BasicText(title, style = text(22f, 500, Color.White.copy(alpha = 0.88f)).copy(shadow = shadow), maxLines = 1)
        BasicText(" $note", style = text(22f, 400, Color.White.copy(alpha = 0.55f)).copy(shadow = shadow), maxLines = 1)
    }
}
