package tld.my.simpletv

// The wallpaper collection (as Simple LG launcher 2.2 has it): photos of mountains, nature, space and abstract pictures, listed
// in the webOS project's repo/wallpapers.json on GitHub with their size and SHA-256. The gallery shows them by group from their
// small previews; a photo ticked there is downloaded in the background into the launcher's own storage, checked, and joins the
// slideshow when it has come. Photos no longer ticked are deleted when the gallery closes.
//
// In the settings and the slideshow a photo of the collection is "collection:" + its id.

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.launch

data class CollectionPhoto(
    val id: String, val group: String, val title: String, val url: String, val size: Long, val sha256: String,
    val thumb: String, val thumbSize: Long, val thumbSha256: String,
)

object Collection {
    const val FEED = "https://raw.githubusercontent.com/fardroid/Simple-LG-launcher/main/repo/wallpapers.json"
    const val PREFIX = "collection:"
    val GROUPS = listOf("mountains", "nature", "space", "abstract")

    /** The wallpaper of a new installation: the collection's mountains; the first of them comes in the package. */
    val FIRST = listOf(
        "mfc774a30", "m246aac5f", "m2a8ce012", "mdb7ce702", "m8650a136", "mfc3b2b10", "m7b082403", "ma089c85f",
        "m75ac97fb", "m916f9bfd", "m4f0fe3ef", "m6d75c6c7", "medd01559", "m06b99a1d", "m06c9deb4", "m0aaf7f13",
        "m52baa9f9", "m7591f993", "mcdc7f412", "m527a9dca", "maec6cba2", "ma0a02cb2", "m99c9693d", "m926f1975",
        "me7f6c0d4", "m9e62c262", "m31e582a0", "me303016c", "mfa500ec3",
    ).map { PREFIX + it }

    /** Puts the packed photo where a downloaded one would be. */
    fun placeFirst(context: Context) = runCatching {
        val to = file(context, idOf(FIRST[0]))
        to.parentFile?.mkdirs()
        context.assets.open("first-wallpaper.jpg").use { i -> to.outputStream().use { i.copyTo(it) } }
    }.isSuccess

    /** How long to wait after so many failures in a row: 1, 2, 4, 8, then 10 minutes. */
    fun retryMs(failures: Int) = minOf(10L, 1L shl (failures - 1).coerceIn(0, 4)) * 60_000L

    private val ID = Regex("^[a-z0-9_-]{1,40}$")

    fun groupName(group: String) = when (group) {
        "mountains" -> str(R.string.collection_mountains)
        "nature" -> str(R.string.collection_nature)
        "space" -> str(R.string.collection_space)
        else -> str(R.string.collection_abstract)
    }

    /** The list out of its JSON: only photos with a plain id, a known group, https addresses and their checksums. */
    fun parse(json: String): List<CollectionPhoto> = runCatching {
        val a = JSONObject(json).getJSONArray("photos")
        val seen = HashSet<String>()
        (0 until a.length()).mapNotNull { i ->
            val p = a.optJSONObject(i) ?: return@mapNotNull null
            val c = CollectionPhoto(
                p.optString("id"), p.optString("group"), p.optString("title"), p.optString("url"), p.optLong("size"), p.optString("sha256").lowercase(),
                p.optString("thumb"), p.optLong("thumbSize"), p.optString("thumbSha256").lowercase(),
            )
            val ok = ID.matches(c.id) && c.group in GROUPS && c.url.startsWith("https://") && c.thumb.startsWith("https://") &&
                c.sha256.length == 64 && c.thumbSha256.length == 64 && seen.add(c.id)
            if (ok) c.copy(title = c.title.ifEmpty { c.id }) else null
        }
    }.getOrDefault(emptyList())

    fun dir(context: Context) = File(context.filesDir, "collection")
    fun file(context: Context, id: String) = File(dir(context), "$id.jpg")
    private fun thumbFile(context: Context, id: String) = File(File(context.cacheDir, "collection-thumbs"), "$id.jpg")

    fun idOf(pick: String) = pick.removePrefix(PREFIX)
    fun isPhoto(pick: String) = pick.startsWith(PREFIX)

    /** A photo's file once it is on the box (null: not yet). */
    fun onBox(context: Context, pick: String): File? = file(context, idOf(pick)).takeIf { it.isFile }

    /** Downloads `url` into `to`, checked against its size and SHA-256 (blocking). False when it could not, or came damaged. */
    fun fetch(url: String, size: Long, sha256: String, to: File, progress: (Float) -> Unit = {}): Boolean {
        to.parentFile?.mkdirs()
        val part = File(to.path + ".part")
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000; c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", Net.AGENT)
            if (c.responseCode !in 200..299) return false
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            c.inputStream.use { input -> part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    done += n
                    if (size > 0 && done > size) return false
                    digest.update(buffer, 0, n); out.write(buffer, 0, n)
                    if (size > 0) progress(done.toFloat() / size)
                }
            } }
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha256) return false
            part.renameTo(to)
        } catch (_: Exception) {
            false
        } finally {
            c.disconnect()
            part.delete()
        }
    }

    /** The preview of a photo for the gallery's tile: the photo itself once it is on the box, else its small copy (downloaded once). */
    fun preview(context: Context, p: CollectionPhoto): File? {
        file(context, p.id).takeIf { it.isFile }?.let { return it }
        val t = thumbFile(context, p.id)
        if (t.isFile || fetch(p.thumb, p.thumbSize, p.thumbSha256, t)) return t
        return null
    }
}

/** The collection on the box: its list (read from GitHub when the gallery opens) and the downloads of the ticked photos, one at
 *  a time in the background. */
class CollectionStore(private val context: Context, private val scope: kotlinx.coroutines.CoroutineScope) {
    @Volatile var photos: List<CollectionPhoto> = emptyList()
        private set
    /** the photos still to come (their picks), in order */
    private val queue = ArrayDeque<String>()
    private var running = false
    private var failures = 0
    private var again: kotlinx.coroutines.Job? = null
    /** the photo coming down now (its pick), and how far it has come (0-1); for the phone's page */
    @Volatile var active: String? = null
        private set
    @Volatile var fraction = 0f
        private set
    /** the ones that did not come at the last try */
    private val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun waiting(pick: String) = synchronized(queue) { pick in queue }
    fun didFail(pick: String) = pick in failed
    /** the list was asked for and has not come (yet) */
    @Volatile var listing = false
        private set
    /** a photo came (its pick): the slideshow takes it in */
    var onArrived: (String) -> Unit = {}

    /** Reads the list (blocking: Dispatchers.IO); kept for the launcher's life once read. */
    fun list(): List<CollectionPhoto> {
        if (photos.isEmpty()) {
            listing = true
            runCatching { photos = Collection.parse(Net.fetchText(Collection.FEED, 15_000, 1 shl 20)) }
            listing = false
        }
        return photos
    }

    fun photo(pick: String) = photos.firstOrNull { it.id == Collection.idOf(pick) }

    /** The ticked photos not yet on the box. */
    fun missing(picks: List<String>) = picks.count { Collection.isPhoto(it) && Collection.onBox(context, it) == null }

    private var wanted: List<String> = emptyList()

    /** The ticked photos are made to come (the ones not on the box yet), and the ones no longer ticked are deleted (`prune`). What
     *  could not be downloaded is tried again by itself. */
    fun want(picks: List<String>, prune: Boolean = true) {
        this.wanted = picks
        val wanted = picks.filter { Collection.isPhoto(it) }
        val keep = wanted.map { Collection.idOf(it) + ".jpg" }.toSet()
        if (prune) Collection.dir(context).listFiles()?.forEach { if (it.name !in keep) it.delete() }
        synchronized(queue) {
            queue.clear()
            queue.addAll(wanted.filter { Collection.onBox(context, it) == null && it != active })
        }
        pump()
    }

    private fun pump() {
        if (running) return
        again?.cancel()
        running = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (synchronized(queue) { queue.isNotEmpty() }) list()
            var missed = false
            while (true) {
                val pick = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                active = pick; fraction = 0f
                val p = photo(pick)
                val ok = p != null && Collection.fetch(p.url, p.size, p.sha256, Collection.file(context, p.id)) { fraction = it }
                active = null
                if (ok) { failed.remove(pick); failures = 0; kotlinx.coroutines.withContext(androidx.compose.ui.platform.AndroidUiDispatcher.Main) { onArrived(pick) } }
                // not in the list (any more): there is nothing to try again for
                else if (p != null || photos.isEmpty()) { failed.add(pick); missed = true }
            }
            running = false
            if (synchronized(queue) { queue.isNotEmpty() }) pump()
            else if (missed) {
                failures++
                again = scope.launch { kotlinx.coroutines.delay(Collection.retryMs(failures)); want(wanted, prune = false) }
            }
        }
    }
}
