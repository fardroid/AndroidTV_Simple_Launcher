package tld.my.simpletv

// Everything the screens show, and the work that keeps it fresh: the app list, the slideshow, the weather and the calendars, and
// the minute clock. Work runs only while the launcher is on screen (resume/pause), so it never competes with an app.

import android.content.Context
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tld.my.simpletv.ui.WallState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Screen { HOME, SETTINGS }

enum class UpdateStatus { LOOKING, LATEST, FOUND, FAILED }

/** the slideshow's step under the screen saver */
const val SAVER_STEP_MS = 30_000L

class LauncherState(private val context: Context, private val scope: CoroutineScope) {
    // the texts first: the settings of a new launcher name a city
    private val store = Store(context).also { Lang.apply(LangSetting.AUTO, context) }

    var config by mutableStateOf(store.loadConfig().also { Lang.apply(it.language, context); tld.my.simpletv.ui.Themes.id = it.theme })
        private set
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var weather by mutableStateOf(store.loadWeather())
        private set
    var calendar by mutableStateOf(store.loadCalendar())
        private set
    var calendarLoading by mutableStateOf(false)
    var news by mutableStateOf(store.loadNews())
        private set
    var newsLoading by mutableStateOf(false)
        private set
    var quote by mutableStateOf(store.loadQuote())
        private set
    var quoteLoading by mutableStateOf(false)
        private set
    /** a release newer than the one running (null: none known) */
    var update by mutableStateOf<UpdateInfo?>(null)
        private set
    /** how the last look for a new version went: null while none was made this time */
    var updateStatus by mutableStateOf<UpdateStatus?>(null)
        private set
    /** counts the returns to the launcher: what the box says about it (is it the home app?) is read again then */
    var resumes by mutableStateOf(0)
        private set
    /** the time, to the minute (the screen redraws once a minute, not every second) */
    var nowMs by mutableLongStateOf(minute(System.currentTimeMillis()))
        private set
    var screen by mutableStateOf(Screen.HOME)
    /** 0..1: Settings steps aside to show a change on the home screen (its peek) */
    var peek by mutableFloatStateOf(0f)
    /** grows by one whenever the launcher is brought to the front with Home: the cards go back to today */
    var homePresses by mutableIntStateOf(0)
        private set
    /** the last Home press came while the launcher was already in front: the row goes back to its first tile too */
    var homeReset by mutableStateOf(false)
        private set
    val wall = WallState()
    /** the dialogs over the screens (ui/Dialogs.kt) */
    val dialogs = tld.my.simpletv.ui.DialogState()
    /** what is under the dialogs and the banners, as glass */
    val under = tld.my.simpletv.ui.Under(scope)
    /** opening an app and coming back */
    val passage = tld.my.simpletv.ui.Passage(scope)
    val sound = NavSound()
    /** the page a phone opens (Settings → Home screen → Set up from a phone) */
    val phone = PhonePage(context, this)
    /** Settings → Widgets → Arrange the widgets was pressed: the home screen opens its edit mode */
    var arrangeAsked by mutableStateOf(false)
    private val deck = Deck()
    /** the wallpaper collection: its list and the downloads of the ticked photos (Collection.kt) */
    val collection = CollectionStore(context, scope).also { store ->
        // a photo that came joins the slideshow (it starts again with it, when it had nothing of the ticks to show)
        store.onArrived = { pick -> if (pick in config.wallpaperPicks) restartSlideshow() }
    }

    /** the banners at the top of the screen (ui/Notices.kt) */
    val notices = tld.my.simpletv.ui.NoticeState()
    /** the screen saver (ui/Saver.kt), and the last key (it counts from there) */
    val saver = tld.my.simpletv.ui.SaverState()
    private var lastInputMs = System.currentTimeMillis()
    /** when the launcher came to the front last: a slideshow waits a little after it */
    private var resumedAt = 0L

    /** A key, or the Home button: while the screen saver shows it only wakes it (true: used up). */
    fun input(): Boolean {
        val now = System.currentTimeMillis()
        lastInputMs = now
        if (!saver.showing(now)) return false
        saver.wake(now)
        return true
    }

    /** The saver after the time set without a key, on any screen of the launcher; while it shows, a frame clock for its drift. */
    private suspend fun saverLoop() {
        while (true) {
            val now = System.currentTimeMillis()
            if (!saver.showing(now)) {
                val minutes = config.saverMinutes
                val due = lastInputMs + minutes * 60_000L
                if (minutes <= 0 || now < due) { delay(if (minutes <= 0) 5_000L else minOf(5_000L, due - now + 1)); continue }
                saver.start(now)
                sound.release()
            }
            androidx.compose.runtime.withFrameMillis { saver.frameMs = System.currentTimeMillis() }
        }
    }

    /** liquid glass's bevels for the pictures on the screen (Lens.kt) */
    val lenses = tld.my.simpletv.ui.LensCache(scope)
    /** grows when the user answers the question about the box's pictures (the gallery looks again) */
    var photosVersion by mutableIntStateOf(0)
        private set
    /** asks the system for the permission to read the box's pictures (set by the activity) */
    var requestPhotos: () -> Unit = {}
    fun photosAsked() { photosVersion++ }

    private var work: Job? = null
    private var slides: Job? = null

    /** The slideshow starts again with what it has now (a photo of the collection came), while the launcher is in front. */
    private fun restartSlideshow() {
        val w = work ?: return
        if (!w.isActive) return
        slides?.cancel()
        slides = scope.launch(AndroidUiDispatcher.Main) { slideshow() }
    }

    init {
        // just installed: the collection's mountains, one of them from the package at once and the others downloaded in the background.
        // Kept as settings now, as the next start is not the first. A launcher that was there before keeps its background
        if (store.firstStart) {
            Collection.placeFirst(context)
            config = config.copy(wallpaperPicks = Collection.FIRST, shuffle = true)
            store.saveConfig(config)
        }
        // photos of the collection ticked before and not on the box yet (the launcher was closed meanwhile) come now
        collection.want(config.wallpaperPicks)
        // the saved result of the last look, shown until the next one
        Updates.fromJson(store.updateCheck)?.second?.takeIf { Updates.newer(it.version, BuildConfigInfo.version(context)) }?.let { update = it }
    }
    private var appsFor = ""
    private var lastSlideAt = 0L

    fun update(change: (Config) -> Config) {
        val next = change(config)
        if (next == config) return
        val before = config
        config = next
        store.saveConfig(next)
        if (before.language != next.language) Lang.apply(next.language, context)
        if (before.theme != next.theme) tld.my.simpletv.ui.Themes.id = next.theme
        if (before.iconScale != next.iconScale || before.tileShape != next.tileShape || before.icons != next.icons || before.links != next.links || (before.iconStyle == IconStyle.ORIGINAL) != (next.iconStyle == IconStyle.ORIGINAL)) reloadApps(force = before.icons != next.icons || before.links != next.links)
        // switched on: heard at once
        if (before.navSound != next.navSound) { if (next.navSound) sound.tick() else sound.release() }
        if (before.city != next.city || before.weatherOn != next.weatherOn) scope.launch { refreshWeather(force = true) }
        if (before.calendars != next.calendars || before.calendarOn != next.calendarOn) scope.launch { refreshCalendar(force = true) }
        if (before.newsOn != next.newsOn || before.newsGoogle != next.newsGoogle || before.newsCountry != next.newsCountry || before.newsFeeds != next.newsFeeds || before.language != next.language) scope.launch { refreshNews(force = true) }
        if (!before.updateCheck && next.updateCheck) scope.launch { checkUpdate() }
        if (before.quoteOn != next.quoteOn || before.language != next.language) scope.launch { refreshQuote() }
        if (before.wallpaperOn != next.wallpaperOn || before.intervalSec != next.intervalSec || before.shuffle != next.shuffle || before.wallpaperPicks != next.wallpaperPicks) {
            // (on the phone's page what is no longer chosen is deleted only as it closes)
            collection.want(if (next.wallpaperOn) next.wallpaperPicks else emptyList(), prune = false)
            restartSlideshow()
        }
        if (before.frost != next.frost) refrost()
    }

    /** Makes the glass of the picture on screen again with the new frost (the next pictures are made with it anyway). */
    private fun refrost() {
        val id = wall.current?.id ?: return
        val (w, h) = screenSize()
        val frost = config.frost
        scope.launch(AndroidUiDispatcher.Main) {
            val slide = withContext(Dispatchers.Default) { Wallpapers.load(context, id, w, h, frost) } ?: return@launch
            if (config.frost == frost) wall.replace(slide)
        }
    }

    fun homePressed(whileShown: Boolean) {
        screen = Screen.HOME
        dialogs.close()
        homeReset = whileShown
        homePresses++
    }

    // ---------- on screen / off screen ----------

    fun resume() {
        resumes++
        nowMs = minute(System.currentTimeMillis())
        reloadApps()
        passage.back()
        if (config.navSound) sound.prepare()
        work?.cancel()
        // on Compose's main dispatcher: it carries the frame clock the wallpaper's cross-fade runs on
        lastInputMs = System.currentTimeMillis()
        resumedAt = lastInputMs
        work = scope.launch(AndroidUiDispatcher.Main) {
            launch { tickClock() }
            launch { saverLoop() }
            slides = launch { slideshow() }
            // every 5 minutes; while there is nothing to show yet (the box still joining the network), again after 20 s
            launch { while (isActive) { delay(if (refreshWeather()) 5 * 60_000L else 20_000L) } }
            launch { while (isActive) { delay(if (refreshCalendar()) 5 * 60_000L else 20_000L) } }
            launch { while (isActive) { delay(if (refreshNews()) 5 * 60_000L else 20_000L) } }
            launch { while (isActive) { delay(if (checkUpdate()) 60 * 60_000L else 10 * 60_000L) } }
            launch { while (isActive) { delay(if (refreshQuote()) 10 * 60_000L else 60_000L) } }
        }
    }

    fun pause() {
        // the launcher went to the back (an app, the box's own screen saver): the saver ends at once, under it
        saver.stop()
        sound.release()
        phone.stop()
        work?.cancel()
        work = null
    }

    // ---------- apps ----------

    /** Pixel sizes of the tile pictures: the design size times the screen's scale, with room for the selected tile's growth. */
    private fun pictureSizes(): Triple<Int, Int, Int> {
        val scale = context.resources.displayMetrics.widthPixels / 1920f
        val d = Plates.dock(config)
        val h = (d.tileH * scale * Plates.FOCUS_SCALE).roundToInt()
        return Triple(h, (h * 16f / 9f).roundToInt(), h)
    }

    /** An app's tile pressed: it opens at once, its tile coming forward meanwhile. */
    fun open(app: AppEntry) {
        if (Apps.launch(context, app)) passage.leave(app.pkg)
        else if (app.url != null) notices.show(tld.my.simpletv.ui.NoticeKind.ERROR, str(R.string.no_browser))
    }

    private var appsJob: Job? = null

    /** Reads the app list again when the tile size changed or `force` (an app was installed, updated or removed). */
    fun reloadApps(force: Boolean = false) {
        val sizes = pictureSizes()
        val c = config
        val logos = c.iconStyle != IconStyle.ORIGINAL
        val key = sizes.toString() + logos
        if (!force && key == appsFor && apps.isNotEmpty()) return
        appsFor = key
        appsJob?.cancel()
        appsJob = scope.launch {
            val list = withContext(Dispatchers.IO) { Apps.load(context, sizes.first, sizes.second, sizes.third, c) }
            apps = if (logos) list.map { Apps.withKnownLogo(it, c) } else list
            // the logos of the icons, worked out once each: the first time it takes a moment, and the tiles stand empty meanwhile
            if (logos && apps.any { !it.logoKnown }) apps = withContext(Dispatchers.Default) { list.map { isActive; Apps.withLogo(context, it, c) } }
        }
    }

    fun setOrder(packages: List<String>) = update { it.copy(appOrder = packages) }

    fun hide(pkg: String) = update { it.copy(hidden = it.hidden + pkg) }

    fun removeLink(key: String) = update { it.copy(links = it.links.filter { l -> l.id != key }, icons = it.icons - key, names = it.names - key, plainIcons = it.plainIcons - key) }

    // ---------- clock ----------

    private fun minute(ms: Long) = ms - ms % 60_000L

    private suspend fun tickClock() {
        while (true) {
            val now = System.currentTimeMillis()
            nowMs = minute(now)
            delay(60_000L - now % 60_000L + 50)
        }
    }

    // ---------- slideshow ----------

    private fun screenSize(): Pair<Int, Int> {
        val m = context.resources.displayMetrics
        val w = min(max(m.widthPixels, m.heightPixels), 1920)
        return w to (w * 9 / 16)
    }

    private suspend fun slideshow() {
        if (!config.wallpaperOn) { wall.show(null); return }
        val list = withContext(Dispatchers.IO) { Gallery.slideshow(context, config.wallpaperPicks) }
        if (list.isEmpty()) { wall.show(null); return }
        val (w, h) = screenSize()
        var index = store.wallpaperIndex.coerceIn(0, list.size - 1)
        if (wall.current == null || list.indexOf(wall.current?.id) == -1) {
            withContext(Dispatchers.Default) { Wallpapers.load(context, list[index], w, h, config.frost) }?.let { wall.show(it) }
            lastSlideAt = System.currentTimeMillis()
        } else index = list.indexOf(wall.current?.id)
        if (list.size < 2) return
        while (true) {
            // after coming back from an app the picture stays a little while: nothing changes the moment the screen returns; under
            // the screen saver a new picture every 30 s, whatever the slideshow's own time
            while (true) {
                val step = if (saver.on) SAVER_STEP_MS else config.intervalSec * 1000L
                if (System.currentTimeMillis() >= max(lastSlideAt + step, resumedAt + 12_000L)) break
                delay(500)
            }
            // the screen saver's are always in random order, whatever Shuffle says
            index = list.indexOf(deck.next(list, wall.current?.id ?: list[index], config.shuffle || saver.on)).coerceAtLeast(0)
            val slide = withContext(Dispatchers.Default) { Wallpapers.load(context, list[index], w, h, config.frost) } ?: continue
            store.wallpaperIndex = index
            lastSlideAt = System.currentTimeMillis()
            wall.show(slide)
        }
    }

    /** A picture just added from the phone: the settings with it, and it comes on the screen. */
    fun showPicture(id: String, change: (Config) -> Config) {
        update(change)
        val (w, h) = screenSize()
        scope.launch(AndroidUiDispatcher.Main) {
            withContext(Dispatchers.Default) { Wallpapers.load(context, id, w, h, config.frost) }?.let { lastSlideAt = System.currentTimeMillis(); wall.show(it) }
        }
    }

    // ---------- weather and calendar ----------

    /** false when the weather is on but could not be read (and none fresh is kept): the caller tries again soon */
    private suspend fun refreshWeather(force: Boolean = false): Boolean {
        val city = config.city ?: return true
        if (!config.weatherOn) return true
        val now = System.currentTimeMillis()
        if (!force && Weather.isFresh(weather, city, now)) return true
        val data = withContext(Dispatchers.IO) { runCatching { Net.weather(city) }.getOrNull() } ?: return false
        weather = data
        store.saveWeather(data)
        return true
    }

    fun refreshCalendarNow() { scope.launch { refreshCalendar(force = true) } }

    private fun calendarKey() = config.calendars.joinToString("\n")

    /** false when the calendars are on but could not be read: the caller tries again soon */
    private suspend fun refreshCalendar(force: Boolean = false): Boolean {
        if (!config.calendarOn || config.calendars.isEmpty()) return true
        val key = calendarKey()
        if (!force && Cal.isFresh(calendar, key, System.currentTimeMillis())) return true
        calendarLoading = true
        try {
            val data = withContext(Dispatchers.IO) { runCatching { Net.calendars(config.calendars, key) }.getOrNull() } ?: return false
            calendar = data
            store.saveCalendar(data)
            return true
        } finally {
            calendarLoading = false
        }
    }

    // ---------- a new version ----------

    /** Looks for a newer release: when it is on and a day has passed (or `force`: asked for in Settings). false when it could not be asked. */
    suspend fun checkUpdate(force: Boolean = false): Boolean {
        if (!force && !config.updateCheck) return true
        val now = System.currentTimeMillis()
        val saved = Updates.fromJson(store.updateCheck)
        if (!force && saved != null && now - saved.first < Updates.DAY_MS) return true
        if (force) updateStatus = UpdateStatus.LOOKING
        val release = withContext(Dispatchers.IO) { runCatching { Net.latestRelease() } }
        if (release.isFailure) { if (force) updateStatus = UpdateStatus.FAILED; return false }
        val newer = release.getOrNull()?.takeIf { Updates.newer(it.version, BuildConfigInfo.version(context)) }
        store.updateCheck = Updates.toJson(newer, now)
        update = newer
        // a banner once for each new version
        if (newer != null && store.bannerVersion != newer.version) {
            store.bannerVersion = newer.version
            notices.show(tld.my.simpletv.ui.NoticeKind.UPDATE, str(R.string.update_out, newer.version), str(R.string.update_out_text))
        }
        if (force) updateStatus = if (newer != null) UpdateStatus.FOUND else UpdateStatus.LATEST
        return true
    }

    fun checkUpdateNow() { scope.launch { checkUpdate(force = true) } }

    /** For trying the installer (a debuggable build): this release is offered as an update, newer or not. */
    fun offerRelease(tag: String) {
        scope.launch {
            val u = withContext(Dispatchers.IO) { runCatching { Updates.parse(Net.fetchText(Updates.LATEST.replace("/latest", "/tags/$tag"), 15_000, 400_000)) }
                .onFailure { android.util.Log.w("SimpleTVUpdate", "test release $tag", it) }.getOrNull() }
            android.util.Log.i("SimpleTVUpdate", "test release $tag: ${u?.version}")
            if (u != null) { update = u; notices.show(tld.my.simpletv.ui.NoticeKind.UPDATE, str(R.string.update_out, u.version), str(R.string.update_out_text)) }
        }
    }

    /** 0-1 while the update downloads, null otherwise (the tile shows it) */
    var updateProgress by mutableStateOf<Float?>(null)
        private set

    /** What the update's row in Settings says. */
    fun updateText(): String = when (updateStatus) {
        UpdateStatus.LOOKING -> str(R.string.looking_for_a_new_version)
        UpdateStatus.LATEST -> str(R.string.this_is_the_latest_version)
        UpdateStatus.FAILED -> str(R.string.could_not_reach_github)
        else -> update?.let { str(R.string.version_n_is_out, it.version) }.orEmpty()
    }

    /** What the new version brings, a line each. */
    fun updateNotes(): List<String> = update?.let { Updates.whatsNew(it.news, BuildConfigInfo.version(context), it.version, Lang.current.code) }.orEmpty()

    /** The Update tile: asks first, with what the new version brings; a release without an APK shows its page. */
    fun updatePressed(showPage: (UpdateInfo) -> Unit) {
        val u = update ?: return
        if (updateProgress != null) return
        if (u.apk.isEmpty()) { showPage(u); return }
        dialogs.ask(str(R.string.update_question, u.version), str(R.string.update_question_text), str(R.string.update), points = updateNotes(), pointsTitle = str(R.string.what_is_new)) { installUpdate(u) }
    }

    /** Downloads the new version, checks it and hands it to Android's installer (Updater.kt). Without the
     *  permission to install apps, the page where the user allows it opens first. */
    private fun installUpdate(u: UpdateInfo) {
        if (!Updater.canInstall(context)) {
            notices.show(tld.my.simpletv.ui.NoticeKind.INFO, str(R.string.update_allow), str(R.string.update_allow_text))
            Updater.openAllow(context)
            return
        }
        notices.show(tld.my.simpletv.ui.NoticeKind.DOWNLOAD, str(R.string.update_downloading, u.version))
        updateProgress = 0f
        scope.launch(AndroidUiDispatcher.Main) {
            val file = withContext(Dispatchers.IO) { runCatching { Updater.download(context, u) { f -> scope.launch(AndroidUiDispatcher.Main) { if (updateProgress != null) updateProgress = f } } } }
            updateProgress = null
            file.onFailure { e ->
                val why = if (e.message == "the file came damaged") str(R.string.the_file_came_damaged) else e.message.orEmpty()
                notices.showInstead(str(R.string.update_downloading, u.version), tld.my.simpletv.ui.NoticeKind.ERROR, str(R.string.update_download_failed, why))
            }
            file.onSuccess { apk ->
                notices.showInstead(str(R.string.update_downloading, u.version), tld.my.simpletv.ui.NoticeKind.INFO, str(R.string.update_installing))
                Updater.onFailed = { why -> scope.launch(AndroidUiDispatcher.Main) { notices.show(tld.my.simpletv.ui.NoticeKind.ERROR, str(R.string.update_install_failed, why)) } }
                withContext(Dispatchers.IO) { runCatching { Updater.install(context, apk) } }.onFailure { e ->
                    android.util.Log.w("SimpleTVUpdate", "could not install", e)
                    notices.show(tld.my.simpletv.ui.NoticeKind.ERROR, str(R.string.update_install_failed, e.message.orEmpty()))
                }
            }
        }
    }

    // ---------- news and the quote of the day ----------

    /** Google News (when on) first, then the user's own feeds. */
    fun newsSources(c: Config = config): List<String> {
        val google = if (c.newsGoogle) listOf(Feeds.googleNewsUrl(Feeds.countryOf(c.newsCountry, boxTag(), Lang.current), Lang.current)) else emptyList()
        return google + c.newsFeeds.map { Feeds.normalizeUrl(it) }
    }

    /** The country of the box ("de-DE"): the country of the news follows it until one is chosen. */
    fun boxTag(): String = runCatching { android.content.res.Resources.getSystem().configuration.locales[0].toLanguageTag() }.getOrDefault("")

    private fun newsKey() = newsSources().joinToString("\n")

    /** false when the news is on but could not be read: the caller tries again soon */
    private suspend fun refreshNews(force: Boolean = false): Boolean {
        val sources = newsSources()
        if (!config.newsOn || sources.isEmpty()) return true
        val key = sources.joinToString("\n")
        if (!force && Feeds.isFresh(news, key, System.currentTimeMillis())) return true
        newsLoading = true
        try {
            val data = withContext(Dispatchers.IO) { runCatching { Net.news(sources, key) }.getOrNull() } ?: return false
            news = data
            store.saveNews(data)
            return true
        } finally {
            newsLoading = false
        }
    }

    fun newsFor(): NewsData? = Feeds.usable(news, newsKey())

    /** false when the quote could not be fetched: the caller tries again soon. Today's saved quote is not fetched again. */
    private suspend fun refreshQuote(): Boolean {
        if (!config.quoteOn) return true
        val lang = Lang.current
        val now = System.currentTimeMillis()
        if (Quotes.todays(quote, lang.code, now) != null) return true
        quoteLoading = true
        try {
            val q = withContext(Dispatchers.IO) { runCatching { Net.quote(lang, store, now) }.getOrNull() } ?: return false
            quote = q
            store.saveQuote(q)
            return true
        } finally {
            quoteLoading = false
        }
    }

    /** today's quote, or the last one (of this language) until today's is in */
    fun quoteFor(): Quote? = Quotes.shown(quote, Lang.current.code)

    fun weatherFor(now: Long): WeatherData? = config.city?.let { Weather.usable(weather, it, now) }

    fun calendarFor(now: Long): CalendarData? = Cal.usable(calendar, calendarKey(), now)
}
