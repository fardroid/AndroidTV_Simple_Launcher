package tld.my.simpletv

// The user's choices, kept in the app's own preferences as one JSON text. The defaults are those of the webOS version
// (Simple LG launcher), so both start out looking the same.

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class PlateMode {
    /** NONE: no plate, the text right on the picture */
    NONE, AUTO, LIGHT, NEUTRAL, DARK;
    val label get() = when (this) { NONE -> str(R.string.off); AUTO -> str(R.string.auto); LIGHT -> str(R.string.plates_light); DARK -> str(R.string.dark); NEUTRAL -> str(R.string.plates_neutral) }
}

enum class GlassKind {
    FROST, LIQUID;
    val label get() = when (this) { FROST -> str(R.string.glass_frosted); LIQUID -> str(R.string.glass_liquid) }
}

/** Settings → Appearance → Icon style: the icons as they are, or their logos alone in one colour (Mono.kt) on tiles all the same. */
enum class IconStyle {
    ORIGINAL, DARK, LIGHT, ACCENT, GLASS;
    val label get() = when (this) {
        ORIGINAL -> str(R.string.icons_as_they_are); DARK -> str(R.string.icons_dark); LIGHT -> str(R.string.icons_light)
        ACCENT -> str(R.string.icons_accent); GLASS -> str(R.string.glass)
    }
}

/** A web page as a tile, added from the phone (Phone.kt): it opens in the box's browser. `id`: "link:" and a short code, its key. */
data class WebLink(val id: String, val url: String, val title: String)

enum class DimMode {
    OFF, NIGHT, ALWAYS;
    val label get() = when (this) { OFF -> str(R.string.off); NIGHT -> str(R.string.at_night); ALWAYS -> str(R.string.always) }
}

enum class TileShape {
    ICON, BANNER;
    val label get() = when (this) { ICON -> str(R.string.icons); BANNER -> str(R.string.banners) }
}

data class Config(
    /** the language of the screens: AUTO follows the box */
    val language: LangSetting = LangSetting.AUTO,
    /** packages in the user's order; apps not listed follow, A to Z */
    val appOrder: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val iconScale: Int = 110,
    val showLabels: Boolean = true,
    /** with names shown: only the selected app's name (the room for the names is kept, so nothing moves) */
    val labelsSelectedOnly: Boolean = false,
    val tileShape: TileShape = TileShape.ICON,
    val sideMargin: Int = 100,
    val bottomMargin: Int = 50,
    /** text size of the weather and calendar cards, % of the standard */
    val cardSize: Int = 100,
    val plates: PlateMode = PlateMode.AUTO,
    val glass: Boolean = true,
    /** the glass's kind while it is on: FROST blurs the picture, LIQUID also bends it at the cards' edges (Lens.kt) */
    val glassKind: GlassKind = GlassKind.FROST,
    /** how frosted the glass is: % of its full blur (Wallpapers.frost); 0: clear glass */
    val frost: Int = 100,
    val shadows: Boolean = true,
    /** a plate under the row of apps, as the cards' */
    val rowPlate: Boolean = true,
    val iconStyle: IconStyle = IconStyle.ORIGINAL,
    /** the tiles that keep their own icon in any style, by their keys */
    val plainIcons: Set<String> = emptySet(),
    /** a tile's own name and its own icon (a file of the launcher's own-icons folder), by its key; set from the phone */
    val names: Map<String, String> = emptyMap(),
    val icons: Map<String, String> = emptyMap(),
    val links: List<WebLink> = emptyList(),
    /** a soft click when the arrows move the selection (Sound.kt) */
    val navSound: Boolean = false,
    /** the widgets placed by hand (Arrange.kt) */
    val layout: LayoutConfig = LayoutConfig(),
    /** OLED care: the clock, the cards and the apps move a few pixels once a minute (Plates.shiftAt) */
    val pixelShift: Boolean = true,
    val clock24: Boolean = true,
    val clockSize: Int = 180,
    /** the font of all the widgets (ui/Fonts.kt), as in the webOS app */
    val clockFont: String = "inter",
    val clockWeight: Int = 400,
    /** the colour theme (ui/Themes.kt) */
    val theme: String = "dusk",
    val showDate: Boolean = true,
    val dateSize: Int = 100,
    val weatherOn: Boolean = true,
    val city: City? = Cities.first(),
    val fahrenheit: Boolean = false,
    /** what the weather card shows: 0 now, 1 and the days, 2 and the hours */
    val weatherDetail: Int = 2,
    val calendarOn: Boolean = true,
    /** iCal addresses; they stay on the box (never in the repository) */
    val calendars: List<String> = emptyList(),
    val newsOn: Boolean = false,
    /** Google News headlines of the chosen country */
    val newsGoogle: Boolean = true,
    /** a country code of Feeds.EDITIONS, "" until one is chosen (Feeds.countryOf) */
    val newsCountry: String = "",
    /** the user's own RSS or Atom feeds (at most Feeds.MAX_FEEDS) */
    val newsFeeds: List<String> = emptyList(),
    val quoteOn: Boolean = false,
    /** look on GitHub once a day for a newer version (it only says so; nothing is downloaded) */
    val updateCheck: Boolean = true,
    /** false: the plain dark gradient instead of pictures */
    val wallpaperOn: Boolean = true,
    val intervalSec: Int = 60,
    val shuffle: Boolean = false,
    /** the pictures ticked in Settings → Wallpaper → Pictures (Wallpapers' ids); none: all the built-in and the user's own */
    val wallpaperPicks: List<String> = emptyList(),
    /** the picture darkened: OFF, NIGHT (from sunset to sunrise in the weather's city, or 19:00 to 7:00) or ALWAYS */
    val dim: DimMode = DimMode.OFF,
    /** by how much, % (10 to 70) */
    val dimStrength: Int = 40,
    /** the launcher's screen saver after this many minutes without a key (0: never; one of SAVER_MINUTES) */
    val saverMinutes: Int = 5,
) {
    fun toJson(): String = JSONObject().apply {
        put("language", language.name)
        put("appOrder", JSONArray(appOrder)); put("hidden", JSONArray(hidden.toList()))
        put("iconScale", iconScale); put("showLabels", showLabels); put("labelsSelectedOnly", labelsSelectedOnly); put("tileShape", tileShape.name)
        put("sideMargin", sideMargin); put("bottomMargin", bottomMargin); put("cardSize", cardSize)
        put("plates", plates.name); put("glass", glass); put("glassKind", glassKind.name); put("frost", frost); put("shadows", shadows); put("pixelShift", pixelShift)
        put("rowPlate", rowPlate); put("iconStyle", iconStyle.name); put("plainIcons", JSONArray(plainIcons.toList())); put("names", JSONObject(names)); put("icons", JSONObject(icons))
        put("links", JSONArray(links.map { JSONObject().put("id", it.id).put("url", it.url).put("title", it.title) })); put("navSound", navSound)
        put("layout", JSONObject().put("custom", layout.custom).put("areaY", layout.areaY).put("areaH", layout.areaH)
            .put("cards", JSONObject().apply { layout.cards.forEach { (id, r) -> put(id.name.lowercase(), JSONArray(listOf(r.x, r.y, r.w, r.h))) } }))
        put("clock24", clock24); put("clockSize", clockSize); put("clockFont", clockFont); put("clockWeight", clockWeight); put("theme", theme)
        put("showDate", showDate); put("dateSize", dateSize)
        put("weatherOn", weatherOn); put("fahrenheit", fahrenheit); put("weatherDetail", weatherDetail)
        city?.let { put("city", JSONObject().put("name", it.name).put("lat", it.lat).put("lon", it.lon).put("detail", it.detail)) }
        put("calendarOn", calendarOn); put("calendars", JSONArray(calendars))
        put("newsOn", newsOn); put("newsGoogle", newsGoogle); put("newsCountry", newsCountry); put("newsFeeds", JSONArray(newsFeeds))
        put("quoteOn", quoteOn); put("updateCheck", updateCheck)
        put("wallpaperOn", wallpaperOn); put("intervalSec", intervalSec); put("shuffle", shuffle); put("wallpaperPicks", JSONArray(wallpaperPicks))
        put("dim", dim.name); put("dimStrength", dimStrength); put("saverMinutes", saverMinutes)
    }.toString()

    companion object {
        val INTERVALS = listOf(10, 30, 60, 300, 900, 1800, 3600)
        val SAVER_MINUTES = listOf(0, 2, 5, 10, 15, 30, 60)
        /** the ids of ui/Fonts.kt (kept here so the settings can be read without the UI) */
        val FONT_IDS = listOf("inter", "tv", "poppins", "oswald", "mono", "serif")

        const val MAX_CALENDARS = 8
        const val MAX_LINKS = 40

        /** The settings of a launcher whose settings were never changed: liquid glass, neutral cards and 20 % frost. Settings read from
         *  a text keep the old defaults for what they lack, so an update changes nothing for someone who changed anything. */
        fun fresh() = Config(glassKind = GlassKind.LIQUID, plates = PlateMode.NEUTRAL, frost = 20)

        private val LINK_ID = Regex("^link:[a-z0-9]{6,16}$")
        private val ICON_FILE = Regex("^[0-9a-f]{16}\\.png$")
        fun validIconFile(name: String) = ICON_FILE.matches(name)

        /** A name typed for a tile: no control characters, trimmed, 40 characters at most. */
        fun tidyName(raw: String): String {
            val s = raw.filter { it >= ' ' && it != '\u007f' }.trim()
            return s.substring(0, s.offsetByCodePoints(0, minOf(40, s.codePointCount(0, s.length)))).trim()
        }

        private fun texts(o: JSONObject?): Map<String, String> = o?.keys()?.asSequence()?.mapNotNull { k -> (o.opt(k) as? String)?.let { k to it } }?.filter { it.first.length in 1..200 }?.toMap() ?: emptyMap()

        private fun links(a: JSONArray?): List<WebLink> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val l = a.optJSONObject(i) ?: return@mapNotNull null
            WebLink(l.optString("id"), l.optString("url"), tidyName(l.optString("title"))).takeIf { LINK_ID.matches(it.id) && Feeds.validUrl(it.url) && it.title.isNotEmpty() }
        }.distinctBy { it.id }.take(MAX_LINKS)

        /** The widgets placed by hand: only whole, sane rectangles on the screen. */
        private fun layout(o: JSONObject?): LayoutConfig {
            val cards = o?.optJSONObject("cards") ?: return LayoutConfig()
            val placed = Plates.CardId.entries.mapNotNull { id ->
                val r = cards.optJSONArray(id.name.lowercase())?.takeIf { it.length() == 4 } ?: return@mapNotNull null
                val (x, y, w, h) = (0..3).map { r.optInt(it, -1) }
                if (w < 100 || h < 100 || x < 0 || y < 0 || x + w > Plates.SCREEN_W || y + h > Plates.SCREEN_H) null else id to Rect(x, y, w, h)
            }.toMap()
            return LayoutConfig(o.optBoolean("custom") && placed.isNotEmpty(), o.optInt("areaY", 48).coerceIn(0, 1080), o.optInt("areaH", 0).coerceIn(0, 1080), placed)
        }

        fun fromJson(s: String?): Config {
            val d = Config()
            if (s == null) return d
            return try {
                val o = JSONObject(s)
                fun strings(name: String) = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getString(it) } }
                Config(
                    language = runCatching { LangSetting.valueOf(o.getString("language")) }.getOrDefault(d.language),
                    appOrder = strings("appOrder") ?: d.appOrder,
                    hidden = strings("hidden")?.toSet() ?: d.hidden,
                    iconScale = o.optInt("iconScale", d.iconScale).coerceIn(50, 140),
                    showLabels = o.optBoolean("showLabels", d.showLabels),
                    labelsSelectedOnly = o.optBoolean("labelsSelectedOnly", d.labelsSelectedOnly),
                    tileShape = runCatching { TileShape.valueOf(o.getString("tileShape")) }.getOrDefault(d.tileShape),
                    sideMargin = o.optInt("sideMargin", d.sideMargin).coerceIn(0, 300),
                    bottomMargin = o.optInt("bottomMargin", d.bottomMargin).coerceIn(0, 200),
                    cardSize = o.optInt("cardSize", d.cardSize).coerceIn(60, 160),
                    plates = runCatching { PlateMode.valueOf(o.getString("plates")) }.getOrDefault(d.plates),
                    glass = o.optBoolean("glass", d.glass),
                    glassKind = runCatching { GlassKind.valueOf(o.getString("glassKind")) }.getOrDefault(d.glassKind),
                    frost = o.optInt("frost", d.frost).coerceIn(0, 100),
                    shadows = o.optBoolean("shadows", d.shadows),
                    pixelShift = o.optBoolean("pixelShift", d.pixelShift),
                    rowPlate = o.optBoolean("rowPlate", d.rowPlate),
                    iconStyle = runCatching { IconStyle.valueOf(o.getString("iconStyle")) }.getOrDefault(d.iconStyle),
                    plainIcons = strings("plainIcons")?.toSet() ?: d.plainIcons,
                    names = texts(o.optJSONObject("names")).mapValues { tidyName(it.value) }.filterValues { it.isNotEmpty() },
                    icons = texts(o.optJSONObject("icons")).filterValues { validIconFile(it) },
                    links = links(o.optJSONArray("links")),
                    navSound = o.optBoolean("navSound", d.navSound),
                    layout = layout(o.optJSONObject("layout")),
                    clock24 = o.optBoolean("clock24", d.clock24),
                    clockSize = o.optInt("clockSize", d.clockSize).coerceIn(80, 220),
                    clockFont = o.optString("clockFont", d.clockFont).let { f -> if (f in FONT_IDS) f else d.clockFont },
                    clockWeight = o.optInt("clockWeight", d.clockWeight).let { if (it in listOf(200, 300, 400, 500, 600)) it else d.clockWeight },
                    theme = o.optString("theme", d.theme).let { t -> if (tld.my.simpletv.ui.Themes.ALL.any { it.id == t }) t else d.theme },
                    showDate = o.optBoolean("showDate", d.showDate),
                    dateSize = o.optInt("dateSize", d.dateSize).coerceIn(60, 160),
                    weatherOn = o.optBoolean("weatherOn", d.weatherOn),
                    city = if (o.has("city")) o.getJSONObject("city").let { c -> City(c.getString("name"), c.getDouble("lat"), c.getDouble("lon"), c.optString("detail")) } else null,
                    fahrenheit = o.optBoolean("fahrenheit", d.fahrenheit),
                    weatherDetail = o.optInt("weatherDetail", d.weatherDetail).coerceIn(0, 2),
                    calendarOn = o.optBoolean("calendarOn", d.calendarOn),
                    calendars = strings("calendars")?.filter { Cal.validUrl(it) } ?: d.calendars,
                    newsGoogle = o.optBoolean("newsGoogle", d.newsGoogle),
                    newsCountry = o.optString("newsCountry", d.newsCountry).let { if (Feeds.EDITIONS.containsKey(it)) it else "" },
                    newsFeeds = (strings("newsFeeds")?.filter { Feeds.validUrl(it) } ?: d.newsFeeds).take(Feeds.MAX_FEEDS),
                    newsOn = o.optBoolean("newsOn", d.newsOn) && (o.optBoolean("newsGoogle", d.newsGoogle) || !strings("newsFeeds").isNullOrEmpty()),
                    quoteOn = o.optBoolean("quoteOn", d.quoteOn),
                    updateCheck = o.optBoolean("updateCheck", d.updateCheck),
                    wallpaperOn = o.optBoolean("wallpaperOn", d.wallpaperOn),
                    intervalSec = o.optInt("intervalSec", d.intervalSec).let { if (it in INTERVALS) it else d.intervalSec },
                    shuffle = o.optBoolean("shuffle", d.shuffle),
                    wallpaperPicks = strings("wallpaperPicks") ?: d.wallpaperPicks,
                    dim = runCatching { DimMode.valueOf(o.getString("dim")) }.getOrDefault(d.dim),
                    dimStrength = o.optInt("dimStrength", d.dimStrength).let { (it / 10 * 10).coerceIn(10, 70) },
                    saverMinutes = o.optInt("saverMinutes", d.saverMinutes).let { if (it in SAVER_MINUTES) it else d.saverMinutes },
                )
            } catch (_: Exception) { d }
        }
    }
}

/** The app's own small store: the settings and the last weather and calendar readings. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    /** never started before: nothing of it kept yet */
    val firstStart = prefs.all.isEmpty()

    fun loadConfig(): Config = prefs.getString("config", null)?.let { Config.fromJson(it) } ?: Config.fresh()
    fun saveConfig(c: Config) = prefs.edit().putString("config", c.toJson()).apply()

    fun loadWeather(): WeatherData? = Weather.fromJson(prefs.getString("weather", null))
    fun saveWeather(d: WeatherData) = prefs.edit().putString("weather", Weather.toJson(d)).apply()

    fun loadCalendar(): CalendarData? = Cal.fromJson(prefs.getString("calendar", null))
    fun saveCalendar(d: CalendarData) = prefs.edit().putString("calendar", Cal.toJson(d)).apply()

    fun loadNews(): NewsData? = Feeds.fromJson(prefs.getString("news", null))
    fun saveNews(d: NewsData) = prefs.edit().putString("news", Feeds.toJson(d)).apply()

    fun loadQuote(): Quote? = Quotes.fromJson(prefs.getString("quote", null))
    fun saveQuote(q: Quote) = prefs.edit().putString("quote", Quotes.toJson(q)).apply()

    /** the last look for a new version: when, and the newer release found (null: none) */
    var updateCheck: String?
        get() = prefs.getString("updateCheck", null)
        set(v) = prefs.edit().putString("updateCheck", v).apply()

    /** the new version the banner was shown for (once for each) */
    var bannerVersion: String?
        get() = prefs.getString("bannerVersion", null)
        set(v) = prefs.edit().putString("bannerVersion", v).apply()

    /** the list of Wikiquote authors, kept for a month (Quotes.authorsFromJson) */
    var authors: String?
        get() = prefs.getString("quoteAuthors", null)
        set(v) = prefs.edit().putString("quoteAuthors", v).apply()

    /** where the slideshow was, so it goes on from there after a restart */
    var wallpaperIndex: Int
        get() = prefs.getInt("wallpaperIndex", 0)
        set(v) = prefs.edit().putInt("wallpaperIndex", v).apply()
}

/** The look, the margins and the widgets back to how they were at first (apps, wallpaper, weather and calendars stay). */
fun resetLook(c: Config): Config {
    val d = Config.fresh()
    return c.copy(
        iconScale = d.iconScale, showLabels = d.showLabels, labelsSelectedOnly = d.labelsSelectedOnly, tileShape = d.tileShape, iconStyle = d.iconStyle, sideMargin = d.sideMargin, bottomMargin = d.bottomMargin,
        cardSize = d.cardSize, plates = d.plates, glass = d.glass, glassKind = d.glassKind, frost = d.frost, shadows = d.shadows, rowPlate = d.rowPlate,
        clock24 = d.clock24, clockSize = d.clockSize, clockFont = d.clockFont, clockWeight = d.clockWeight,
        showDate = d.showDate, dateSize = d.dateSize,
    )
}

/** "30 seconds", "5 minutes", "1 hour" */
fun intervalText(sec: Int) = when {
    sec < 60 -> plural(R.plurals.seconds, sec)
    sec < 3600 -> plural(R.plurals.minutes, sec / 60)
    else -> plural(R.plurals.hours, sec / 3600)
}
