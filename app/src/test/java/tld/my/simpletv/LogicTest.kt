package tld.my.simpletv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class LogicTest {
    private val zone = ZoneId.of("Europe/Rome")
    private fun ms(y: Int, mo: Int, d: Int, h: Int = 0, mi: Int = 0) = java.time.LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // the texts are checked in Russian, and once in English below
    @Before fun setZone() { TimeZone.setDefault(TimeZone.getTimeZone(zone)); Lang.apply(LangSetting.RU, source = XmlTexts) }

    private val ics = """
        BEGIN:VCALENDAR
        X-WR-CALNAME:Дом
        BEGIN:VEVENT
        UID:weekly
        DTSTART;TZID=Europe/Rome:20261005T090000
        DTEND;TZID=Europe/Rome:20261005T093000
        RRULE:FREQ=WEEKLY;BYDAY=MO,WE
        EXDATE;TZID=Europe/Rome:20261028T090000
        SUMMARY:Зарядка
        BEGIN:VALARM
        SUMMARY:alarm
        END:VALARM
        END:VEVENT
        BEGIN:VEVENT
        UID:allday
        DTSTART;VALUE=DATE:20261026
        DTEND;VALUE=DATE:20261028
        SUMMARY:Отпуск
        LOCATION:Комо\, Италия
        END:VEVENT
        BEGIN:VEVENT
        UID:utc
        DTSTART:20261026T170000Z
        DURATION:PT1H
        SUMMARY:Звонок
        END:VEVENT
        BEGIN:VEVENT
        UID:gone
        DTSTART:20261026T120000Z
        STATUS:CANCELLED
        SUMMARY:Отменено
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n")

    @Test fun expandsRepeatsExceptionsAndZones() {
        val list = Ics.expand(ics, ms(2026, 10, 26), ms(2026, 11, 2))
        val workouts = list.filter { it.title == "Зарядка" }.map { Cal.localTime(it.start).toLocalDate() }
        assertEquals(listOf(LocalDate.of(2026, 10, 26)), workouts)       // Wed 28 is an exception, Mon 2 Nov is outside
        assertEquals(ms(2026, 10, 26, 9), list.first { it.title == "Зарядка" }.start)
        val call = list.first { it.title == "Звонок" }
        assertEquals(ms(2026, 10, 26, 18), call.start)                        // 17:00 UTC is 18:00 in Rome after the clocks went back
        assertEquals(3_600_000L, call.end - call.start)
        val trip = list.first { it.title == "Отпуск" }
        assertTrue(trip.allDay)
        assertEquals("Комо, Италия", trip.place)
        assertTrue(list.none { it.title == "Отменено" || it.title == "alarm" })
        assertEquals("Дом", Ics.calendarName(ics))
    }

    @Test fun dayListMarksPastNowAndNext() {
        val now = ms(2026, 10, 26, 18, 20)
        val data = Cal.parse(ics, "x", 0, now)!!.let { Cal.join("k", listOf(it), now) }
        val day = Cal.eventsOfDay(data, Cal.startOfDay(now, 0), now, true)
        assertEquals(listOf("Весь день", "09:00", "18:00"), day.map { it.time })
        assertEquals(DayEvent.State.PAST, day[1].state)
        assertEquals(DayEvent.State.NOW, day[2].state)
        assertEquals("сейчас", day[2].note)
        assertEquals("Через 3 дня", Cal.relativeDay(3))
        assertEquals("5 дней назад", Cal.relativeDay(-5))
    }

    @Test fun monthGridStartsOnMonday() {
        val now = ms(2026, 10, 26, 12)
        val view = Cal.monthView(null, now, 0, Cal.startOfDay(now, 0))
        assertEquals("Октябрь", view.name)
        assertEquals(28, view.weeks[0][0].day)              // Mon 28 September
        assertTrue(view.weeks.flatten().single { it.today }.day == 26)
        assertEquals(1, Cal.monthOffsetOfDay(now, 10))
        assertEquals(6, Cal.dayOffsetOfMonth(now, 1))
    }

    @Test fun weatherReplyAndView() {
        val json = """{"current":{"temperature_2m":18.4,"apparent_temperature":-0.3,"weather_code":2,"is_day":1,"wind_speed_10m":3.6},
            "hourly":{"time":["2026-10-26T00:00","2026-10-26T01:00","2026-10-26T03:00","2026-10-27T00:00"],"temperature_2m":[10,11,12,9],"weather_code":[0,0,3,61],"is_day":[0,0,0,0]},
            "daily":{"time":["2026-10-26","2026-10-27"],"weather_code":[2,61],"temperature_2m_max":[19.6,15],"temperature_2m_min":[9.2,null]}}"""
        val d = Weather.parse(json, 45.46, 9.19, 1000L)
        assertNotNull(d)
        assertEquals(2, d!!.hourly.count { it.day == 0 })
        val v = Weather.view(d, false, "Милан")
        assertEquals("18°", v.temp)
        assertEquals("Ощущается как 0° · ветер 4 м/с", v.detail)
        assertEquals("Переменная облачность", v.text)
        assertEquals("–", v.days[1].low)
        assertEquals("Вт 27", v.days[1].label)
        assertNull(Weather.parse("{}", 0.0, 0.0, 0))
        assertEquals("64°", Weather.formatTemp(18.0, true))
    }

    @Test fun platesFollowBrightness() {
        val c = Config(iconScale = 80, bottomMargin = 50, showLabels = true)
        assertEquals(74, Plates.boardTop(c))                      // the same as the webOS app (scripts/test-boardlayout.mjs)
        val dark = FloatArray(16 * 9) { 0.1f }
        val light = FloatArray(16 * 9) { 0.9f }
        val board = Plates.boardLayout(Plates.Cards(true, true, false, false, Plates.ClockShape(160, true, 100, false)), 74)
        // light: the theme's middle colour half way to white, 16 %; dark: the theme's plate at 55 %, nothing in between
        assertEquals(Plates.light(), Plates.looks(PlateMode.AUTO, dark, board))
        assertEquals(0x29939ABDL, Plates.looks(PlateMode.AUTO, dark, board).bg)
        assertEquals(Plates.dark(), Plates.looks(PlateMode.AUTO, light, board))
        assertEquals(Plates.dark(), Plates.looks(PlateMode.AUTO, FloatArray(16 * 9) { 0.4f }, board))
        assertEquals(0L, Plates.looks(PlateMode.NEUTRAL, light, board).bg)      // neutral: no colour, only the glass
        // one bright spot behind any plate makes all of them dark, the same colour
        val half = FloatArray(Plates.MAP_W * Plates.MAP_H) { i -> if (i % Plates.MAP_W < Plates.MAP_W / 2) 1f else 0f }
        assertEquals(Plates.dark(), Plates.looks(PlateMode.AUTO, half, board))
    }

    @Test fun liquidGlassBendsOnlyTheBevel() {
        // inwards, most at the rim but no more than about 120 px there (the SVG demo's bend; the WebGL demo's went to 500), less
        // and less across the bevel, none on the flat top
        val rim = Lens.shift(0.0, 59.0)
        assertTrue(rim > 100.0 && rim < 125.0)
        assertTrue(Lens.shift(0.1, 59.0) > Lens.shift(0.3, 59.0))
        assertTrue(Lens.shift(0.3, 59.0) > 1.0)
        assertEquals(0.0, Lens.shift(1.0, 59.0), 1e-9)
        // the colours part over the bevel's outer half, most at the rim, and not at all past it where nothing is shifted
        assertTrue(Lens.part(0f, 0f, 60f) > Lens.part(0.25f, 0f, 60f))
        assertTrue(Lens.part(0.25f, 0f, 60f) > 0f)
        assertEquals(0f, Lens.part(0.6f, 0f, 60f), 1e-6f)
        // the rounded box: 0 on its outline, negative inside
        assertEquals(0f, Lens.box(100f, 0f, 100f, 50f, 36f), 1e-4f)
        assertTrue(Lens.box(0f, 0f, 100f, 50f, 36f) < 0f)
    }

    @Test fun dimmingFollowsTheSun() {
        val rome = City("Rome", 41.9, 12.5, "")
        val c = Config(dim = DimMode.NIGHT, dimStrength = 40, city = rome)
        // 2026-06-21 12:00 and 23:00 in Rome (UTC+2)
        assertEquals(0f, Sun.dim(c, 1781949600000L), 1e-6f)
        assertEquals(0.4f, Sun.dim(c, 1781989200000L), 1e-6f)
        assertEquals(0.4f, Sun.dim(c.copy(dim = DimMode.ALWAYS), 1781949600000L), 1e-6f)
        assertEquals(0f, Sun.dim(c.copy(wallpaperOn = false, dim = DimMode.ALWAYS), 0L), 1e-6f)
    }

    @Test fun frostStepsAllShow() {
        // 0.9 px on the screen at 10 % (0.45 on the half-size glass) up to 10 at 100 %, growing every step
        assertEquals(0f, Blur.sigma(0), 1e-6f)
        assertEquals(0.45f, Blur.sigma(10), 1e-3f)
        assertEquals(5f, Blur.sigma(100), 1e-4f)
        for (s in 10..90 step 10) assertTrue(Blur.sigma(s + 10) > Blur.sigma(s))
        // the box gives the blur wanted, small ones too (rounding to whole pixels left 10 % unblurred)
        for (sigma in listOf(0.45f, 0.9f, 2.5f, 5f)) assertEquals(sigma * sigma, Blur.spread(Blur.boxFor(sigma)), 1e-3f * sigma * sigma)
        // a bright dot spreads, and keeps its light
        val px = IntArray(9 * 9) { 0xFF000000.toInt() }
        px[4 * 9 + 4] = 0xFFFFFFFF.toInt()
        Blur.apply(px, 9, 9, 0.45f)
        assertTrue((px[4 * 9 + 4] and 255) in 1..254)
        assertTrue((px[4 * 9 + 5] and 255) > 0)
        assertEquals(0xFF, px[0] ushr 24)
    }

    @Test fun newSettingsSurviveTheirText() {
        val c = Config(glassKind = GlassKind.LIQUID, frost = 0, dim = DimMode.NIGHT, dimStrength = 30, saverMinutes = 15)
        assertEquals(c, Config.fromJson(c.toJson()))
        // an old frost under 30 and an unknown saver time
        assertEquals(5, Config.fromJson("""{"saverMinutes":7}""").saverMinutes)
        assertEquals(GlassKind.FROST, Config.fromJson("""{"glass":true}""").glassKind)
    }

    @Test fun settingsSurviveTheirText() {
        val c = Config(hidden = setOf("a.b"), clockSize = 150, calendars = listOf("https://example.com/x.ics"), tileShape = TileShape.BANNER)
        assertEquals(c, Config.fromJson(c.toJson()))
        assertEquals(Config(), Config.fromJson("not json"))
        assertEquals("https://p.example/c.ics", Cal.normalizeUrl(" webcal://p.example/ c.ics"))
    }

    @Test fun englishWords() {
        Lang.apply(LangSetting.EN, source = XmlTexts)
        val now = ms(2026, 10, 26, 18, 20)
        val data = Cal.parse(ics, "x", 0, now)!!.let { Cal.join("k", listOf(it), now) }
        assertEquals(listOf("All day", "09:00", "18:00"), Cal.eventsOfDay(data, Cal.startOfDay(now, 0), now, true).map { it.time })
        assertEquals("In 3 days", Cal.relativeDay(3))
        assertEquals("5 days ago", Cal.relativeDay(-5))
        assertEquals("October", Cal.monthView(null, now, 0, Cal.startOfDay(now, 0)).name)
        assertEquals("Monday" to "26 October 2026", Texts.dateLines(LocalDate.of(2026, 10, 26)))
        val json = """{"current":{"temperature_2m":18.4,"apparent_temperature":-0.3,"weather_code":2,"is_day":1,"wind_speed_10m":3.6},
            "daily":{"time":["2026-10-26","2026-10-27"],"weather_code":[2,61],"temperature_2m_max":[19.6,15],"temperature_2m_min":[9.2,8]}}"""
        val v = Weather.view(Weather.parse(json, 45.46, 9.19, 1000L)!!, false, "Milan")
        assertEquals("Feels like 0° · wind 13 km/h", v.detail)
        assertEquals(listOf("Today", "Tue 27"), v.days.map { it.label })
        assertEquals(LangSetting.EN, Config.fromJson(Config(language = LangSetting.EN).toJson()).language)
    }

    @Test fun otherLanguages() {
        Lang.apply(LangSetting.DE, source = XmlTexts)
        assertEquals("Heute", str(R.string.today))
        assertEquals("Gefühlt 3°", str(R.string.feels_like, "3°"))
        assertEquals("Montag", Texts.dayName(LocalDate.of(2026, 10, 26)))
        Lang.apply(LangSetting.PL, source = XmlTexts)
        assertEquals(listOf("1 dzień", "3 dni", "5 dni", "22 dni"), listOf(1, 3, 5, 22).map { plural(R.plurals.days, it) })
        assertEquals(listOf("21 dni", "12 dni"), listOf(21, 12).map { plural(R.plurals.days, it) })
        Lang.apply(LangSetting.JA, source = XmlTexts)
        assertEquals("3日", plural(R.plurals.days, 3))
        assertEquals(LangSetting.KO, Config.fromJson(Config(language = LangSetting.KO).toJson()).language)
    }

    /** Every string and plural of the English file is in every language (as the webOS app's npm test checks). */
    @Test fun everyTextIsTranslated() {
        val names = XmlTexts.names("values")
        assertTrue(names.size > 200)
        for (l in Language.entries.filter { it != Language.EN }) {
            val missing = names - XmlTexts.names("values-${l.code}")
            assertTrue("${l.name} lacks: $missing", missing.isEmpty())
        }
    }
}
