package tld.my.simpletv

// What the page on the phone can see and change (Settings → Home screen → Set up from a phone; assets/phone/phone.html is the page,
// WebServer.kt serves it), a port of Simple LG launcher's src/data/phone.cpp. The page works only while that screen is open on the
// TV: closed, the server is gone, and the page says how to open the screen again. The calendars' links are secret: the phone gets
// only their site and last characters, but for the copy of the settings it asks for.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PhonePage(private val context: Context, private val state: LauncherState) {
    /** the page's address while the screen is open; null: there is none (`why` says so) */
    var address by mutableStateOf<String?>(null)
        private set
    var open by mutableStateOf(false)
        private set
    /** the network is there but the page could not be opened */
    var noServer by mutableStateOf(false)
        private set
    /** when a phone last asked for anything (ms; 0: not since the screen opened) */
    @Volatile var seen = 0L
        private set
    private var openedAt = 0L
    private var server: WebServer? = null

    fun start() {
        if (open) return
        open = true; seen = 0; openedAt = System.currentTimeMillis()
        connect()
    }

    /** Opens the page, when there is a network (tried again while the screen waits for one). */
    fun connect() {
        if (!open) return
        val ip = WebServer.localAddress()
        if (ip == null) { address = null; noServer = false; return }
        if (server == null) {
            val s = WebServer { r -> runCatching { handle(r) }.onFailure { android.util.Log.w("SimpleTVPhone", "request ${r.path}", it) }.getOrDefault(failure(500, "")) }
            val p = s.start(PORT)
            if (p == 0) { noServer = true; address = null; return }
            server = s; port = p
        }
        noServer = false
        address = "http://$ip:$port"
    }
    private var port = 0

    fun stop() {
        if (!open) return
        open = false
        server?.stop(); server = null
        address = null
        // what is no longer chosen is deleted only now: a slip of the finger would have it all downloaded again
        state.collection.want(state.config.wallpaperPicks)
        val used = state.config.icons.values.toSet()
        Apps.iconsDir(context).listFiles()?.forEach { if (it.name !in used) it.delete() }
    }

    /** No phone for so long that the screen closes by itself. */
    fun idle(now: Long) = now - maxOf(seen, openedAt) > IDLE_MS
    fun connected(now: Long) = seen > 0 && now - seen < HERE_MS

    // ---------- the server's side: on its threads, the launcher's state only through onMain ----------

    /** Runs on the main thread, waited for; null when it did not come to it in time (then it does not run any more). */
    private fun <T> onMain(fn: () -> T): T? {
        val done = CountDownLatch(1); val taken = AtomicBoolean(false)
        var out: Result<T>? = null
        Handler(Looper.getMainLooper()).post { if (taken.compareAndSet(false, true)) { out = runCatching(fn); done.countDown() } }
        if (!done.await(12, TimeUnit.SECONDS)) { if (taken.compareAndSet(false, true)) return null; done.await() }
        return out!!.getOrThrow()
    }

    private fun failure(status: Int, why: String) = reply(status, JSONObject().put("error", why).toString())
    private val fine get() = reply(200, "{}")
    private fun result(why: String?) = if (why == null) failure(503, "") else if (why.isEmpty()) fine else failure(400, why)

    fun handle(r: WebRequest): WebResponse {
        if (r.method == "GET" && r.path == "/") return page()
        if (!open) return reply(403, "{\"closed\":true}")
        if (r.method == "GET" && (r.path.startsWith("/glyph/") || r.path == "/font")) return file(r)
        seen = System.currentTimeMillis()
        if (r.method == "GET" && !r.path.startsWith("/api/")) return file(r)
        // a header only the page itself can add: another site's form or picture cannot
        if ("x-launcher" !in r.headers) return failure(403, "")
        when (r.path) {
            "/api/state" -> return stateOf(r)
            "/api/backup" -> return onMain { backupJson(state.config, Apps.iconsDir(context), BuildConfigInfo.version(context)) }?.let { reply(200, it) } ?: failure(503, "")
            "/api/cities" -> {
                val found = runCatching { Net.searchCities(r.query["q"].orEmpty().take(100)) }.getOrNull() ?: return failure(502, "")
                return reply(200, JSONArray(found.map { JSONObject().put("name", it.name).put("detail", it.detail).put("lat", it.lat).put("lon", it.lon) }).toString())
            }
        }
        if (r.method != "POST") return failure(404, "")
        return when (r.path) {
            "/api/do" -> change(r)
            "/api/link" -> addLink(r)
            "/api/photo" -> addPhoto(r)
            "/api/icon" -> addIcon(r)
            "/api/restore" -> restore(r)
            else -> failure(404, "")
        }
    }

    private fun page(): WebResponse {
        val html = context.assets.open("phone/phone.html").use { it.readBytes() }.toString(Charsets.UTF_8)
        val (words, tag) = onMain { JSONObject(TEXTS.associate { (k, id) -> k to words(id) }).toString() to Lang.current.tag } ?: ("{}" to "en")
        // "</script>" in a text would end the page's script
        return WebResponse(200, "text/html; charset=utf-8", html.replaceFirst("/*TEXTS*/{}", words.replace("</", "<\\/")).replaceFirst("__LANG__", tag).toByteArray())
    }

    /** A text as the page fills it: its places as {0}. */
    private fun words(id: Int) = Lang.texts?.string(id).orEmpty().replace(Regex("%(\\d)\\\$s")) { "{${it.groupValues[1].toInt() - 1}}" }.replace("%%", "%")

    private fun stateOf(r: WebRequest): WebResponse {
        // the collection's list, the first time
        if (state.collection.photos.isEmpty() && !state.collection.listing) kotlin.concurrent.thread(isDaemon = true) { state.collection.list() }
        val body = onMain { stateJson() } ?: return failure(503, "")
        val v = tag(body.toString())
        return if (r.query["v"] == v) reply(204, "") else reply(200, body.put("v", v).toString())
    }

    // ----- what the page shows -----

    private fun hex(c: Long) = String.format("#%06x", c and 0xFFFFFF)

    private fun stateJson(): JSONObject {
        val c = state.config
        val th = tld.my.simpletv.ui.Themes.current
        val picture = state.wall.current?.id?.takeIf { c.wallpaperOn }
        val look = JSONObject().put("text1", hex(th.text1)).put("text2", hex(th.text2)).put("text3", hex(th.text3)).put("accent", hex(th.accent)).put("screen", hex(th.screen)).put("bg", hex(th.bg))
            .put("tile", hex(th.tile)).put("border", hex(th.tileFocus)).put("ring", hex(th.text1)).put("start", hex(th.start)).put("mid", hex(th.mid)).put("end", hex(th.end))
            .put("picture", picture?.let(::tag).orEmpty()).put("dim", Sun.dim(c, System.currentTimeMillis()).toDouble()).put("blur", if (c.glass && picture != null) 2 + c.frost / 5 else 0)
        val shown = Apps.ordered(state.apps, c); val hidden = Apps.arranged(state.apps, c).filter { it.pkg in c.hidden }
        val tiles = JSONArray((shown + hidden).map { a ->
            JSONObject().put("key", a.pkg).put("label", Apps.label(a, c)).put("original", Apps.originalLabel(a)).put("kind", if (a.url != null) "link" else if (a.system) "own" else "app")
                .put("shown", a.pkg !in c.hidden).put("color", if (a.system) "#636366" else if (a.url != null) "#3a3a3c" else "").put("ownIcon", a.ownIcon).put("plain", a.pkg in c.plainIcons).apply {
                    if (a.icon != null) put("image", "/icon?key=" + tag(a.pkg) + "&v=" + tag(a.pkg + c.icons[a.pkg].orEmpty())).put("small", false)
                    if (a.system) put("glyph", "sys-gear")
                    a.url?.let { put("url", it) }
                }
        })
        val icons = JSONObject().put("style", c.iconStyle.name.lowercase()).put("styles", JSONArray(IconStyle.entries.map { JSONObject().put("id", it.name.lowercase()).put("label", it.label) }))
        val notice = state.notices.last
        fun links(l: List<String>, name: (Int, String) -> String) = JSONArray(l.mapIndexed { i, u -> JSONObject().put("id", tag(u)).put("label", name(i, u)) })
        return JSONObject().put("lang", Lang.current.tag).put("home", homeJson(c)).put("question", state.dialogs.asked?.let { q ->
            JSONObject().put("title", q.title).put("text", q.text).put("yes", q.yes).put("danger", q.danger).put("points", JSONArray(q.points)).put("pointsTitle", q.pointsTitle)
        } ?: JSONObject.NULL)
            .put("notice", JSONObject().put("n", notice?.id?.plus(1) ?: 0).put("kind", when (notice?.kind) { null -> ""; tld.my.simpletv.ui.NoticeKind.ERROR -> "error"; tld.my.simpletv.ui.NoticeKind.DONE -> "done"; else -> "info" })
                .put("title", notice?.title.orEmpty()).put("text", notice?.text.orEmpty()))
            .put("look", look).put("tiles", tiles).put("icons", icons).put("wallpaper", wallpaperJson(c))
            .put("weather", JSONObject().put("on", c.weatherOn).put("city", c.city?.name.orEmpty()).put("detail", c.city?.detail.orEmpty()))
            .put("calendar", JSONObject().put("on", c.calendarOn && c.calendars.isNotEmpty()).put("list", links(c.calendars) { _, u -> state.calendar?.sources?.firstOrNull { it.src == Cal.normalizeUrl(u) }?.name?.takeIf { it.isNotEmpty() } ?: shortUrl(u) }))
            .put("news", JSONObject().put("on", c.newsOn).put("google", c.newsGoogle).put("list", links(c.newsFeeds) { _, u -> shortUrl(u) }))
    }

    private fun wallpaperJson(c: Config): JSONObject {
        val on = pictures(c); val store = state.collection
        val groups = JSONArray()
        for (g in Collection.GROUPS) {
            val photos = store.photos.filter { it.group == g }
            if (photos.isEmpty()) continue
            var chosen = 0; var pending = 0; var missing = 0L
            val list = photos.map { p ->
                val pick = Collection.PREFIX + p.id
                val ticked = pick in on; val here = Collection.onBox(context, pick) != null
                if (ticked) { chosen++; if (!here) pending++ }
                if (!here) missing += p.size
                val percent = if (store.active == pick) (store.fraction * 100).toInt() else -1
                JSONObject().put("id", p.id).put("title", p.title).put("thumb", p.thumb).put("on", ticked).put("here", here).put("percent", percent).put("detail",
                    if (percent >= 0) str(R.string.downloading_n, percent) else if (here || !ticked) "" else if (store.waiting(pick)) str(R.string.waiting_to_download) else if (store.didFail(pick)) str(R.string.download_later) else "")
            }
            val n = plural(R.plurals.photos_n, photos.size); val all = chosen == photos.size
            groups.put(JSONObject().put("id", g).put("label", Collection.groupName(g)).put("photos", JSONArray(list)).put("all", all)
                .put("detail", n + if (chosen > 0) " · " + str(R.string.p_chosen, chosen) else "")
                .put("allDetail", if (all) (if (pending > 0) str(R.string.downloading_left, pending) else str(R.string.all_chosen, n)) else if (missing > 0) str(R.string.to_download, n, maxOf(1, (missing + (1 shl 19)) shr 20)) else n))
        }
        val own = ownPhotos()
        val ownPaths = own.map { it.path }.toSet()
        val intervals = Config.INTERVALS.map { JSONObject().put("v", it).put("label", intervalText(it)) }
        return JSONObject().put("groups", groups).put("own", JSONArray(own.map { JSONObject().put("name", it.name).put("on", it.path in on) })).put("count", on.size)
            .put("other", on.count { !Collection.isPhoto(it) && it !in ownPaths }).put("interval", c.intervalSec).put("intervals", JSONArray(intervals)).put("shuffle", c.shuffle)
            .put("listed", store.photos.isNotEmpty()).put("listing", store.listing)
    }

    /** Settings → Home screen: the rows the TV has, but the ones that open its own screens. */
    private fun homeJson(c: Config): JSONObject {
        val rows = JSONArray()
        fun row(id: String, label: String, description: String = "", group: String = "", kind: String = "action", value: Int = -1, text: String = "", percent: Int = -1, notes: List<String> = emptyList()) =
            rows.put(JSONObject().put("id", id).put("label", label).put("description", description).put("group", group).put("kind", kind).put("opens", false).put("value", value).put("text", text)
                .put("icon", "").put("danger", false).put("disabled", "").put("percent", percent).put("notes", JSONArray(notes)).put("notesTitle", str(R.string.what_is_new)))
        row("language", str(R.string.language_name), text = Lang.name(c.language))
        row("navSound", str(R.string.nav_sound), str(R.string.nav_sound_description), kind = "toggle", value = if (c.navSound) 1 else 0)
        row("resetLook", str(R.string.reset_look_and_clock), str(R.string.sizes_margins_cards_and_the))
        val about = str(R.string.about)
        row("about", "Simple TV launcher", group = about, kind = "info", text = BuildConfigInfo.version(context))
        row("checkUpdates", str(R.string.check_for_new_versions), str(R.string.check_versions_description), about, "toggle", if (c.updateCheck) 1 else 0)
        row("update", str(R.string.check_for_a_new_version), group = about, text = state.updateText(), percent = state.updateProgress?.let { (it * 100).toInt() } ?: -1, notes = state.updateNotes())
        return JSONObject().put("rows", rows).put("ways", JSONArray()).put("languages", JSONArray(Cities.languages(state.boxTag()).map { JSONObject().put("id", it.name).put("label", Lang.name(it)).put("on", it == c.language) }))
    }

    // ----- its changes -----

    private fun change(r: WebRequest): WebResponse {
        val j = runCatching { JSONObject(r.text) }.getOrNull() ?: return failure(400, "")
        val op = j.optString("op"); val key = j.optString("key"); val id = j.optString("id"); val on = j.optBoolean("on")
        return result(onMain {
            when (op) {
                "app.order" -> {
                    // the row may have changed since the phone drew it: only the tiles it has now, each once, and those the phone left out last
                    val now = Apps.ordered(state.apps, state.config).map { it.pkg }
                    val asked = j.optJSONArray("keys")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it in now }.distinct()
                    state.setOrder(asked + now.filter { it !in asked }); ""
                }
                "app.show" -> { if (state.apps.any { it.pkg == key }) state.update { it.copy(hidden = if (on) it.hidden - key else it.hidden + key) }; "" }
                "home.press" -> {
                    when (id) {
                        "navSound" -> state.update { it.copy(navSound = on) }
                        "resetLook" -> state.update(::resetLook)
                        "checkUpdates" -> state.update { it.copy(updateCheck = on) }
                        "update" -> if (state.update != null) state.updatePressed {} else state.checkUpdateNow()
                    }
                    ""
                }
                "answer" -> { state.dialogs.asked?.takeIf { it.yes.isNotEmpty() && it.title == j.optString("title") }?.let { state.dialogs.answer(on) }; "" }
                else -> {
                    val before = state.config.links.size
                    val own = ownPhotos()
                    val (next, why) = apply(j, state.config, pictures(state.config), state.collection.photos, own.map { it.path })
                    if (why.isEmpty()) {
                        state.update { next }
                        if (op == "wall.delete") own.firstOrNull { it.name == j.optString("name") }?.delete()
                        if (next.links.size > before) fetchLinkIcon(next.links.last())
                    }
                    why
                }
            }
        })
    }

    /** A calendar's or a feed's link: opened first, so that a wrong one is said at once and not by an empty card later. For the news a
     *  site's own address will do: its page names its feed. */
    private fun addLink(r: WebRequest): WebResponse {
        val j = runCatching { JSONObject(r.text) }.getOrNull() ?: return failure(400, "")
        val feed = j.optString("op") == "feed.add"
        var url = j.optString("url").let { if (feed) Feeds.normalizeUrl(it) else Cal.normalizeUrl(it) }
        if (url.isNotEmpty() && "://" !in url) url = "https://$url"
        var bad = 0
        if (if (feed) Feeds.validUrl(url) else Cal.validUrl(url)) {
            fun read(u: String, max: Int) = runCatching { Net.fetchText(u, 20_000, max) }.getOrNull()
            val body = read(url, 8 shl 20)
            if (body == null) bad = R.string.link_unreachable
            else if (!feed) { if ("BEGIN:VCALENDAR" !in body) bad = R.string.no_calendar_there }
            else if (Feeds.parse(body, 0).isEmpty()) {
                val named = Feeds.feedOfPage(body, url)
                if (named != null && read(named, 2 shl 20)?.let { Feeds.parse(it, 0) }.orEmpty().isNotEmpty()) url = named else bad = R.string.no_feed_there
            }
        }
        return result(onMain {
            if (bad != 0) str(bad) else {
                val (next, why) = apply(JSONObject().put("op", if (feed) "feed.add" else "calendar.add").put("url", url), state.config, emptyList(), emptyList(), emptyList())
                if (why.isEmpty()) state.update { next }
                why
            }
        })
    }

    private fun jpeg(d: ByteArray) = d.size > 100 && d[0] == 0xFF.toByte() && d[1] == 0xD8.toByte() && d[2] == 0xFF.toByte()

    private fun addPhoto(r: WebRequest): WebResponse {
        // the box makes its own previews: the one the phone sends is not needed
        if ("thumb" in r.query) return fine
        if (!jpeg(r.body)) return failure(400, onMain { str(R.string.p_photo_failed) }.orEmpty())
        var name = ""
        val why = onMain {
            val dir = Wallpapers.folder(context)
            val on = pictures(state.config)
            if (ownPhotos().size >= MAX_PHOTOS || on.size >= MAX_PICKS) str(R.string.no_more_photos, MAX_PHOTOS)
            else if (dir == null || dir.usableSpace < r.body.size + (20L shl 20)) str(R.string.no_room)
            else {
                val at = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                val file = generateSequence(1) { it + 1 }.map { File(dir, "photo-$at-$it.jpg") }.first { !it.exists() }
                if (runCatching { dir.mkdirs(); file.writeBytes(r.body) }.isFailure) { file.delete(); str(R.string.no_room) } else {
                    name = file.name
                    state.showPicture(file.path) { it.copy(wallpaperOn = true, wallpaperPicks = on + file.path) }
                    ""
                }
            }
        }
        return if (why == "") reply(200, JSONObject().put("name", name).toString()) else result(why)
    }

    private fun png(d: ByteArray) = d.size > 60 && d[0] == 0x89.toByte() && d[1] == 'P'.code.toByte() && d[2] == 'N'.code.toByte() && d[3] == 'G'.code.toByte()

    private fun saveIcon(d: ByteArray): String? = runCatching {
        val name = sha(d).take(16) + ".png"
        Apps.iconsDir(context).mkdirs()
        File(Apps.iconsDir(context), name).writeBytes(d)
        name
    }.getOrNull()

    private fun addIcon(r: WebRequest): WebResponse {
        val key = r.query["key"].orEmpty()
        return result(onMain {
            if (state.apps.none { it.pkg == key } || !png(r.body) || r.body.size > MAX_ICON) str(R.string.p_photo_failed)
            else saveIcon(r.body)?.let { file ->
                // chosen by hand: shown as it was sent
                state.update { it.copy(icons = it.icons + (key to file), plainIcons = it.plainIcons + key) }
                ""
            } ?: str(R.string.no_room)
        })
    }

    /** The site's own icon for a page just added, where sites keep the one for a phone's home screen. None: the tile shows its letter. */
    private fun fetchLinkIcon(link: WebLink) = kotlin.concurrent.thread(isDaemon = true) {
        val site = Regex("^https?://[^/?#]+", RegexOption.IGNORE_CASE).find(link.url)?.value ?: return@thread
        for (file in listOf("/apple-touch-icon.png", "/apple-touch-icon-precomposed.png")) {
            val d = Net.fetchBytes(site + file, 10_000, MAX_ICON)?.takeIf(::png) ?: continue
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(d, 0, d.size, it) }
            if (b.outWidth < 100 || b.outWidth != b.outHeight) continue
            onMain { if (state.config.links.any { it.id == link.id } && link.id !in state.config.icons) saveIcon(d)?.let { f -> state.update { it.copy(icons = it.icons + (link.id to f)) } } }
            return@thread
        }
    }

    private fun restore(r: WebRequest): WebResponse {
        val read = readBackup(r.text)
        return result(onMain {
            if (read == null) str(R.string.p_not_copy) else {
                val (c, icons) = read
                val dir = Apps.iconsDir(context)
                if (runCatching { dir.mkdirs(); icons.forEach { (name, d) -> File(dir, name).writeBytes(d) } }.isFailure) str(R.string.no_room) else {
                    // pictures that are not on this box (they are not in the copy); those of the collection come again
                    state.update { c.copy(wallpaperPicks = c.wallpaperPicks.filter { Collection.isPhoto(it) || Wallpapers.exists(context, it) }) }
                    ""
                }
            }
        })
    }

    // ----- the files the page shows: its symbols and font, and only the pictures the launcher shows -----

    private fun bytes(b: ImageBitmap) = ByteArrayOutputStream().also { b.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun file(r: WebRequest): WebResponse {
        val none = failure(404, "")
        val data: ByteArray = when {
            r.path.startsWith("/glyph/") -> r.path.removePrefix("/glyph/").takeIf { Regex("[a-z-]+\\.png").matches(it) }?.let { n -> runCatching { context.assets.open("phone/glyphs/$n").use { it.readBytes() } }.getOrNull() }
            r.path == "/font" -> runCatching { File("/system/fonts/Roboto-Regular.ttf").readBytes() }.getOrNull()
            r.path == "/wallpaper" -> onMain { state.wall.current?.id }?.let { Wallpapers.bytes(context, it) }
            r.path == "/photo" -> ownPhotos().firstOrNull { it.name == r.query["name"] }?.let { f -> Gallery.thumb(context, f.path)?.let(::bytes) }
            r.path == "/icon" -> onMain { state.apps.firstOrNull { tag(it.pkg) == r.query["key"] }?.let { it to state.config } }?.let { (a, c) ->
                (if (r.query["logo"] == "1") Apps.withLogo(context, a, c).logo else a.icon)?.let(::bytes)
            }
            else -> null
        } ?: return none
        return WebResponse(200, if (png(data)) "image/png" else if (jpeg(data)) "image/jpeg" else if (r.path == "/font") "font/ttf" else "application/octet-stream", data, keep = true)
    }

    /** The user's own pictures on the box, the newest first. */
    private fun ownPhotos(): List<File> = Wallpapers.own(context).sortedByDescending { it.lastModified() }

    /** The pictures of the wallpaper: with nothing ticked, all the launcher's own and the user's. */
    private fun pictures(c: Config): List<String> = if (!c.wallpaperOn) emptyList() else c.wallpaperPicks.ifEmpty { Wallpapers.list(context) }

    companion object {
        const val PORT = 8788
        const val IDLE_MS = 15 * 60_000L
        const val HERE_MS = 9_000L
        private const val MAX_PHOTOS = 200
        private const val MAX_PICKS = 400
        private const val MAX_ICON = 1 shl 20

        /** The page's words, in the launcher's language. */
        private val TEXTS = listOf(
        "settings" to R.string.settings,
        "apps" to R.string.apps,
        "widgets" to R.string.widgets,
        "home" to R.string.home_screen,
        "wallpaper" to R.string.wallpaper,
        "weather" to R.string.weather,
        "calendar" to R.string.calendar,
        "calendars" to R.string.calendars,
        "news" to R.string.news,
        "backup" to R.string.p_backup,
        "cancel" to R.string.cancel,
        "done" to R.string.done,
        "save" to R.string.p_save,
        "add" to R.string.p_add,
        "remove" to R.string.p_remove,
        "delete" to R.string.p_delete,
        "loading" to R.string.loading,
        "checking" to R.string.p_checking,
        "closed" to R.string.p_closed,
        "closedHow" to R.string.p_closed_how,
        "failed" to R.string.command_did_not_work,
        "onHome" to R.string.p_on_home,
        "hidden" to R.string.app_out_of_row,
        "hide" to R.string.hide_from_the_home_screen,
        "tilesHint" to R.string.p_tiles_hint,
        "arrangeHint" to R.string.p_arrange_hint,
        "showHint" to R.string.p_show_hint,
        "name" to R.string.p_name,
        "changeIcon" to R.string.p_change_icon,
        "resetIcon" to R.string.p_reset_icon,
        "iconStyle" to R.string.icon_style,
        "plainIcon" to R.string.p_plain_icon,
        "addSite" to R.string.p_add_site,
        "siteUrl" to R.string.p_site_url,
        "siteHelp" to R.string.p_site_help,
        "showWeather" to R.string.show_the_weather,
        "city" to R.string.city,
        "noCity" to R.string.not_chosen,
        "searchCity" to R.string.p_search_city,
        "nothing" to R.string.nothing_found,
        "searching" to R.string.searching,
        "searchFailed" to R.string.search_did_not_work,
        "showCalendar" to R.string.show_the_calendar,
        "addLink" to R.string.p_add_link,
        "noCalendars" to R.string.p_no_calendars,
        "whereLink" to R.string.p_where_link,
        "calendarHelp" to R.string.p_calendar_help,
        "googleHelp" to R.string.p_google_help,
        "appleHelp" to R.string.p_apple_help,
        "outlookHelp" to R.string.p_outlook_help,
        "calendarSecret" to R.string.p_calendar_secret,
        "computerTip" to R.string.p_computer_tip,
        "showNews" to R.string.show_the_news,
        "google" to R.string.google_news,
        "feeds" to R.string.your_feeds,
        "addFeed" to R.string.p_add_feed,
        "noFeeds" to R.string.no_feeds_of_your_own_yet,
        "feedHelp" to R.string.p_feed_help,
        "back" to R.string.back,
        "collection" to R.string.collection,
        "slideshow" to R.string.slideshow,
        "every" to R.string.change_every,
        "shuffle" to R.string.shuffle,
        "yourPhotos" to R.string.p_your_photos,
        "addPhotos" to R.string.p_add_photos,
        "photosNote" to R.string.p_photos_note,
        "adding" to R.string.p_adding,
        "photoFailed" to R.string.p_photo_failed,
        "deletePhoto" to R.string.p_delete_photo,
        "other" to R.string.p_other,
        "all" to R.string.p_all,
        "none" to R.string.p_none,
        "chosen" to R.string.p_chosen,
        "noInternet" to R.string.p_no_internet,
        "yesReset" to R.string.p_yes_reset,
        "language" to R.string.language_name,
        "copy" to R.string.p_copy,
        "copyNote" to R.string.p_copy_note,
        "restore" to R.string.p_restore,
        "restoreAsk" to R.string.p_restore_ask,
        "notCopy" to R.string.p_not_copy,
        "restored" to R.string.p_restored,
        )

        private fun sha(d: ByteArray) = MessageDigest.getInstance("SHA-256").digest(d).joinToString("") { "%02x".format(it) }
        /** A short name for something the phone may name back, without the thing itself. */
        fun tag(s: String) = sha(s.toByteArray()).take(12)

        /** "calendar.google.com …asic.ics": enough to tell one from another. */
        fun shortUrl(url: String): String {
            val host = url.substringAfter("://").substringBefore('/').substringAfterLast('@')
            return if (url.length > url.indexOf("://") + 3 + host.length + 10) host + " …" + url.takeLast(8) else host
        }

        /** Applies one change the page asked for, on the settings alone. `on`: the wallpaper's pictures now; `own`: the user's own on the
         *  box. The settings after it, and why not in the launcher's language ("" when it is done). */
        fun apply(j: JSONObject, c: Config, on: List<String>, photos: List<CollectionPhoto>, own: List<String>): Pair<Config, String> {
            val op = j.optString("op"); val id = j.optString("id"); val key = j.optString("key"); val yes = j.optBoolean("on")
            fun no(why: String) = c to why
            fun ok(next: Config) = next to ""
            val failed = no(str(R.string.command_did_not_work))
            fun wall(l: List<String>) = ok(c.copy(wallpaperOn = l.isNotEmpty(), wallpaperPicks = l.take(MAX_PICKS)))
            if (op.startsWith("app.") && key.length !in 1..200) return failed
            return when (op) {
                "calendar.add" -> {
                    val url = Cal.normalizeUrl(j.optString("url"))
                    if (!Cal.validUrl(url)) no(str(R.string.that_does_not_look_like_a_link_it)) else if (url in c.calendars) no(str(R.string.this_calendar_is_already_on_the))
                    else if (c.calendars.size >= Config.MAX_CALENDARS) no(str(R.string.no_more_calendars, Config.MAX_CALENDARS)) else ok(c.copy(calendars = c.calendars + url, calendarOn = true))
                }
                "calendar.remove" -> ok(c.copy(calendars = c.calendars.filter { tag(it) != id }))
                "calendar.on" -> if (yes && c.calendars.isEmpty()) no(str(R.string.add_a_calendar_first)) else ok(c.copy(calendarOn = yes))
                "feed.add" -> {
                    val url = Feeds.normalizeUrl(j.optString("url"))
                    if (!Feeds.validUrl(url)) no(str(R.string.that_does_not_look_like_a_link_it)) else if (url in c.newsFeeds) no(str(R.string.this_feed_is_already_on_the_list))
                    else if (c.newsFeeds.size >= Feeds.MAX_FEEDS) no(str(R.string.no_more_than_n_feeds, Feeds.MAX_FEEDS)) else ok(c.copy(newsFeeds = c.newsFeeds + url, newsOn = true))
                }
                "feed.remove" -> c.newsFeeds.filter { tag(it) != id }.let { ok(c.copy(newsFeeds = it, newsOn = c.newsOn && (c.newsGoogle || it.isNotEmpty()))) }
                "news.on" -> if (yes && !c.newsGoogle && c.newsFeeds.isEmpty()) no(str(R.string.google_or_feed_first)) else ok(c.copy(newsOn = yes))
                "news.google" -> ok(c.copy(newsGoogle = yes, newsOn = c.newsOn && (yes || c.newsFeeds.isNotEmpty())))
                "weather.on" -> if (yes && c.city == null) no(str(R.string.choose_a_city_first)) else ok(c.copy(weatherOn = yes))
                "weather.city" -> {
                    val o = j.optJSONObject("city") ?: return failed
                    val city = City(Config.tidyName(o.optString("name")), o.optDouble("lat"), o.optDouble("lon"), o.optString("detail").take(120))
                    if (city.name.isEmpty() || city.lat.isNaN() || city.lon.isNaN() || !Weather.validCoords(city.lat, city.lon)) failed else ok(c.copy(city = city, weatherOn = true))
                }
                "home.language" -> LangSetting.entries.firstOrNull { it.name == id }?.let { ok(c.copy(language = it)) } ?: failed
                "wall.interval" -> j.optInt("v").let { if (it in Config.INTERVALS) ok(c.copy(intervalSec = it)) else failed }
                "wall.shuffle" -> ok(c.copy(shuffle = yes))
                "wall.group", "wall.photo" -> {
                    val picks = photos.filter { if (op == "wall.group") it.group == id else it.id == id }.map { Collection.PREFIX + it.id }
                    wall(if (yes) on + picks.filter { it !in on } else on - picks.toSet())
                }
                "wall.own", "wall.delete" -> {
                    val path = own.firstOrNull { File(it).name == j.optString("name") } ?: return failed
                    wall(if (op == "wall.own" && yes) (on + path).distinct() else on - path)
                }
                "wall.other" -> wall(on.filter { Collection.isPhoto(it) || it in own })
                "app.name" -> {
                    val name = Config.tidyName(j.optString("name"))
                    if (name.isNotEmpty() && c.links.any { it.id == key }) ok(c.copy(links = c.links.map { if (it.id == key) it.copy(title = name) else it }, names = c.names - key))
                    else ok(c.copy(names = if (name.isEmpty() || name == j.optString("original")) c.names - key else c.names + (key to name)))
                }
                "app.iconReset" -> ok(c.copy(icons = c.icons - key, plainIcons = c.plainIcons - key))
                "app.plain" -> ok(c.copy(plainIcons = if (yes) c.plainIcons + key else c.plainIcons - key))
                "icons.style" -> IconStyle.entries.firstOrNull { it.name.lowercase() == id }?.let { ok(c.copy(iconStyle = it)) } ?: failed
                "link.add" -> {
                    val url = Feeds.normalizeUrl(j.optString("url")).let { if ("://" in it || it.isEmpty()) it else "https://$it" }
                    if (!Feeds.validUrl(url) || '.' !in url) no(str(R.string.that_does_not_look_like_a_link_it)) else if (c.links.size >= Config.MAX_LINKS) failed else {
                        val name = Config.tidyName(j.optString("name")).ifEmpty { Config.tidyName(shortUrl(url).substringBefore(' ').removePrefix("www.")) }
                        ok(c.copy(links = c.links + WebLink("link:" + tag(url + System.nanoTime()).take(10), url, name)))
                    }
                }
                "link.remove" -> ok(c.copy(links = c.links.filter { it.id != key }, icons = c.icons - key, names = c.names - key, plainIcons = c.plainIcons - key))
                else -> failed
            }
        }

        /** The copy of the settings the phone keeps, the tiles' own icons in it. */
        fun backupJson(c: Config, icons: File, version: String): String = JSONObject().put("app", "simple-tv-launcher").put("format", 1).put("version", version).put("config", JSONObject(c.toJson()))
            .put("icons", JSONObject().apply { c.icons.values.toSet().forEach { f -> File(icons, f).takeIf { it.isFile && it.length() <= MAX_ICON }?.let { put(f, java.util.Base64.getEncoder().encodeToString(it.readBytes())) } } }).toString(1)

        /** The settings read back from one, and the icon files in it by name; null: not a copy. */
        fun readBackup(text: String): Pair<Config, Map<String, ByteArray>>? = runCatching {
            val o = JSONObject(text)
            if (o.optString("app") != "simple-tv-launcher") return null
            val icons = o.optJSONObject("icons")
            Config.fromJson(o.getJSONObject("config").toString()) to icons?.keys()?.asSequence().orEmpty().filter { Config.validIconFile(it) }.mapNotNull { k ->
                runCatching { java.util.Base64.getDecoder().decode(icons!!.getString(k)) }.getOrNull()?.takeIf { it.size in 60..MAX_ICON && it[1] == 'P'.code.toByte() }?.let { k to it }
            }.toMap()
        }.getOrNull()
    }
}
