package tld.my.simpletv

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

// The page for a phone: what it may change, and who the server answers (the webOS version's tests/tests.cpp has the same).
class PhoneTest {
    @Before fun words() = Lang.apply(LangSetting.EN, source = XmlTexts)

    private fun change(c: Config, op: String, vararg more: Pair<String, Any>, on: List<String> = emptyList(), own: List<String> = emptyList()) =
        PhonePage.apply(JSONObject(mapOf("op" to op) + more), c, on, PHOTOS, own)

    @Test fun linksAndWidgets() {
        val (c, why) = change(Config(), "calendar.add", "url" to "webcal://p.example/secret/basic.ics")
        assertEquals("" to listOf("https://p.example/secret/basic.ics"), why to c.calendars)
        assertTrue(change(c, "calendar.add", "url" to "https://p.example/secret/basic.ics").second.isNotEmpty())
        assertTrue(change(c, "calendar.add", "url" to "file:///etc/hosts").second.isNotEmpty())
        assertEquals(emptyList<String>(), change(c, "calendar.remove", "id" to PhonePage.tag(c.calendars[0])).first.calendars)
        // the secret part of the address is not shown
        assertTrue("secret" !in PhonePage.shortUrl(c.calendars[0]))
        assertEquals("a.example …sic.ics?".take(9), PhonePage.shortUrl("https://user:pass@a.example/x").take(9))
        assertTrue(change(Config(newsGoogle = false), "news.on", "on" to true).second.isNotEmpty())
        val city = JSONObject().put("name", "Kaunas").put("lat", 54.9).put("lon", 23.9)
        assertEquals("Kaunas", change(Config(city = null), "weather.city", "city" to city).first.city!!.name)
        assertTrue(change(Config(), "weather.city", "city" to city.put("lat", 500)).second.isNotEmpty())
        assertTrue(change(Config(), "no.such").second.isNotEmpty())
    }

    @Test fun tilesAndSites() {
        val (c, why) = change(Config(), "link.add", "url" to "www.example.com/a", "name" to "")
        assertEquals("", why)
        assertEquals("https://www.example.com/a" to "example.com", c.links[0].let { it.url to it.title })
        assertEquals(c, Config.fromJson(c.toJson()))
        assertTrue(change(c, "link.add", "url" to "javascript:alert(1)").second.isNotEmpty())
        val key = c.links[0].id
        assertEquals("Mine", change(c, "app.name", "key" to key, "name" to " Mine ").first.links[0].title)
        assertEquals(mapOf("a.b" to "TV"), change(c, "app.name", "key" to "a.b", "name" to "TV", "original" to "App").first.names)
        assertEquals(emptyMap<String, String>(), change(c, "app.name", "key" to "a.b", "name" to "App", "original" to "App").first.names)
        assertEquals(emptyList<WebLink>(), change(c, "link.remove", "key" to key).first.links)
        assertEquals(IconStyle.GLASS, change(c, "icons.style", "id" to "glass").first.iconStyle)
    }

    @Test fun theWallpaper() {
        val on = listOf("asset:a.jpg")
        var c = change(Config(), "wall.group", "id" to "mountains", "on" to true, on = on).first
        assertEquals(listOf("asset:a.jpg", "collection:m1", "collection:m2"), c.wallpaperPicks)
        c = change(c, "wall.photo", "id" to "m1", "on" to false, on = c.wallpaperPicks).first
        assertEquals(listOf("asset:a.jpg", "collection:m2"), c.wallpaperPicks)
        c = change(c, "wall.other", on = c.wallpaperPicks).first
        assertEquals(listOf("collection:m2"), c.wallpaperPicks)
        // nothing left: the plain background; a name that is not one of the user's photos is refused
        assertEquals(false, change(c, "wall.photo", "id" to "m2", "on" to false, on = c.wallpaperPicks).first.wallpaperOn)
        assertTrue(change(c, "wall.delete", "name" to "../../x.jpg", own = listOf("/w/me.jpg")).second.isNotEmpty())
        assertEquals(listOf("/w/me.jpg"), change(c, "wall.own", "name" to "me.jpg", "on" to true, own = listOf("/w/me.jpg")).first.wallpaperPicks)
    }

    @Test fun theCopy() {
        val dir = java.nio.file.Files.createTempDirectory("icons").toFile()
        val png = ByteArray(80).also { it[0] = 0x89.toByte(); it[1] = 'P'.code.toByte() }
        java.io.File(dir, "0123456789abcdef.png").writeBytes(png)
        val c = Config(icons = mapOf("a.b" to "0123456789abcdef.png"), calendars = listOf("https://p.example/c.ics"))
        val (back, icons) = PhonePage.readBackup(PhonePage.backupJson(c, dir, "1.4.0"))!!
        assertEquals(c, back); assertTrue(icons.getValue("0123456789abcdef.png").contentEquals(png))
        assertNull(PhonePage.readBackup("{}")); assertNull(PhonePage.readBackup("""{"app":"simple-lg-launcher","config":{}}"""))
        dir.deleteRecursively()
    }

    @Test fun theServerAnswersTheHomeNetworkOnly() {
        val r = WebServer.parse("GET /api/cities?q=New%20York&x HTTP/1.1\r\nHost: 192.168.1.20:8788\r\nX-Launcher: 1")!!
        assertEquals(listOf("/api/cities", "New York", "1"), listOf(r.path, r.query["q"], r.headers["x-launcher"]))
        assertNull(WebServer.parse("PUT / HTTP/1.1")); assertNull(WebServer.parse("nonsense"))
        fun site(host: String, origin: String? = null) = WebServer.sameSite(WebRequest("GET", "/", emptyMap(), listOfNotNull("host" to host, origin?.let { "origin" to it }).toMap()))
        assertTrue(site("192.168.1.20:8788") && site("192.168.1.20:8788", "http://192.168.1.20:8788"))
        assertTrue(!site("evil.example:8788") && !site("192.168.1.20:8788", "http://evil.example"))
        fun ip(s: String) = WebServer.privateAddress(InetAddress.getByName(s))
        assertTrue(ip("192.168.1.5") && ip("10.0.0.2") && ip("127.0.0.1") && !ip("8.8.8.8"))
    }

    private companion object {
        fun photo(id: String, g: String) = CollectionPhoto(id, g, id, "https://x", 1, "", "https://x", 1, "")
        val PHOTOS = listOf(photo("m1", "mountains"), photo("m2", "mountains"), photo("s1", "space"))
    }
}
