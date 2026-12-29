package tld.my.simpletv

// The apps on the home row: every app with a TV (leanback) or phone launcher entry, with its name, icon and TV banner drawn
// once into bitmaps of the size the tiles need; the web pages added from the phone, and the box's settings, which are tiles like any
// other (moved, hidden, named as the apps are).

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

data class AppEntry(
    val pkg: String,
    val label: String,
    /** null: a web page or the box's settings */
    val component: ComponentName?,
    /** the icon filling a square tile (adaptive icons edge to edge), or null */
    val icon: ImageBitmap?,
    /** true when the icon is a full-bleed square (an adaptive icon); otherwise it is drawn smaller on the tile's own colour */
    val iconFull: Boolean,
    /** the TV banner (16:9), or null when the app has none */
    val banner: ImageBitmap?,
    /** a web page's address */
    val url: String? = null,
    /** its icon is one of the user's own, sent from the phone */
    val ownIcon: Boolean = false,
    /** Icon style: the icon's logo alone, white with its shape in the alpha (Mono.kt); null when there is none in it */
    val logo: ImageBitmap? = null,
    /** the logo was looked for (until then a tile in one colour stands empty) */
    val logoKnown: Boolean = false,
) {
    /** the box's settings */
    val system get() = component == null && url == null
}

object Apps {
    /** Tiles that are not apps: they open the launcher's settings and the box's own settings. */
    const val LAUNCHER_SETTINGS = "launcher:settings"
    const val TV_SETTINGS = "launcher:tvsettings"
    const val UPDATE = "launcher:update"

    /** a tile's name: the user's own, else the app's */
    fun label(a: AppEntry, c: Config) = c.names[a.pkg] ?: originalLabel(a)
    fun originalLabel(a: AppEntry) = if (a.system) str(R.string.tv_settings) else a.label

    fun iconsDir(context: Context) = java.io.File(context.filesDir, "own-icons")

    /** Every launchable app except the launcher itself and stock home screens, the web pages and the box's settings.
     *  `iconPx`/`bannerW`x`bannerH`: bitmap sizes in pixels. */
    fun load(context: Context, iconPx: Int, bannerW: Int, bannerH: Int, config: Config): List<AppEntry> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, ActivityInfo>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (r in pm.queryIntentActivities(intent, 0)) {
                val a = r.activityInfo ?: continue
                if (a.packageName == context.packageName || a.packageName in STOCK_HOMES) continue
                found.putIfAbsent(a.packageName, a)
            }
        }
        fun own(key: String) = config.icons[key]?.let { java.io.File(iconsDir(context), it) }?.takeIf { it.isFile }
            ?.let { f -> runCatching { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() }
        val apps = found.values.map { a ->
            val label = a.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { a.packageName }
            val component = ComponentName(a.packageName, a.name)
            own(a.packageName)?.let { return@map AppEntry(a.packageName, label, component, it, true, null, ownIcon = true) }
            val (icon, full) = runCatching { iconBitmap(a.loadIcon(pm), iconPx) }.getOrDefault(null to false)
            val bannerDrawable = runCatching { a.loadBanner(pm) ?: a.applicationInfo.loadBanner(pm) }.getOrNull()
            val banner = bannerDrawable?.let { runCatching { draw(it, bannerW, bannerH) }.getOrNull() }
            AppEntry(a.packageName, label, component, icon, full, banner)
        }
        val pages = config.links.map { l -> own(l.id).let { AppEntry(l.id, l.title, null, it, true, null, url = l.url, ownIcon = it != null) } }
        return apps + pages + AppEntry(TV_SETTINGS, "", null, null, false, null)
    }

    // ----- the logos (Icon style) -----

    private const val LOGO_PX = 256
    private val logos = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<ImageBitmap>>()

    private fun logoKey(a: AppEntry, c: Config) = a.pkg + "|" + c.icons[a.pkg].orEmpty()

    /** The entry with its logo, when it was worked out before. */
    fun withKnownLogo(a: AppEntry, c: Config): AppEntry = logos[logoKey(a, c)]?.let { a.copy(logo = it.orElse(null), logoKnown = true) } ?: a

    /** The entry with its logo worked out (a few ms to tens of ms each: in the background). */
    fun withLogo(context: Context, a: AppEntry, c: Config): AppEntry {
        if (a.system) return a.copy(logoKnown = true)
        val shape = logos.getOrPut(logoKey(a, c)) { java.util.Optional.ofNullable(runCatching { logoOf(context, a) }.getOrNull()) }
        return a.copy(logo = shape.orElse(null), logoKnown = true)
    }

    /** Forgets an app's logo (it was updated: its icon may be another). */
    fun forgetLogos() = logos.clear()

    private fun logoOf(context: Context, a: AppEntry): ImageBitmap? {
        val bmp = Bitmap.createBitmap(LOGO_PX, LOGO_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val px = IntArray(LOGO_PX * LOGO_PX)
        val drawable = if (a.ownIcon || a.component == null) null else context.packageManager.getActivityIcon(a.component)
        // an icon that comes with a one-colour layer of its own (Android 13): that one
        if (android.os.Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) drawable.monochrome?.let { m ->
            val pad = LOGO_PX * 18 / 72
            m.setBounds(-pad, -pad, LOGO_PX + pad, LOGO_PX + pad)
            m.draw(canvas)
            bmp.getPixels(px, 0, LOGO_PX, 0, 0, LOGO_PX, LOGO_PX)
            Mono.cut(LOGO_PX, LOGO_PX) { (px[it] ushr 24) / 255f }?.let { return shapeBitmap(it) }
            bmp.eraseColor(0)
        }
        when (drawable) {
            null -> a.icon?.let { canvas.drawBitmap(it.asAndroidBitmap(), null, android.graphics.Rect(0, 0, LOGO_PX, LOGO_PX), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } ?: return null
            is AdaptiveIconDrawable -> drawLayers(drawable, canvas, LOGO_PX)
            else -> { drawable.setBounds(0, 0, LOGO_PX, LOGO_PX); drawable.draw(canvas) }
        }
        bmp.getPixels(px, 0, LOGO_PX, 0, 0, LOGO_PX, LOGO_PX)
        return Mono.logo(px, LOGO_PX, LOGO_PX)?.let(::shapeBitmap)
    }

    private fun shapeBitmap(s: Shape): ImageBitmap = Bitmap.createBitmap(s.argb(), s.w, s.h, Bitmap.Config.ARGB_8888).asImageBitmap()

    // ----- their order -----

    /** The user's order first, then the rest A to Z, the box's settings last (unless they were moved). */
    fun arranged(apps: List<AppEntry>, config: Config): List<AppEntry> {
        val byPkg = apps.associateBy { it.pkg }
        val first = config.appOrder.distinct().mapNotNull { byPkg[it] }
        val rest = apps.filter { it.pkg !in config.appOrder }.sortedWith(compareBy({ it.system }, { label(it, config).lowercase() }))
        return first + rest
    }

    /** The same without the hidden ones: the home row. */
    fun ordered(apps: List<AppEntry>, config: Config): List<AppEntry> = arranged(apps, config).filter { it.pkg !in config.hidden }

    /** The row's order to save: without the box's settings while they end it as at first, so that an app installed later still comes
     *  before them; the hidden ones keep their places after it. */
    fun savedOrder(keys: List<String>, old: List<String>): List<String> {
        val row = if (keys.lastOrNull() == TV_SETTINGS) keys.dropLast(1) else keys
        return row + old.filter { it !in keys }
    }

    /** false: there is no app for it (a web page on a box without a browser), or it did not start. */
    fun launch(context: Context, app: AppEntry): Boolean {
        val pm = context.packageManager
        val intent = when {
            app.url != null -> Intent(Intent.ACTION_VIEW, android.net.Uri.parse(app.url)).addCategory(Intent.CATEGORY_BROWSABLE)
            app.component == null -> Intent(android.provider.Settings.ACTION_SETTINGS)
            else -> pm.getLeanbackLaunchIntentForPackage(app.pkg) ?: pm.getLaunchIntentForPackage(app.pkg) ?: Intent(Intent.ACTION_MAIN).setComponent(app.component)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or if (app.component != null) Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED else 0)
        // without a browser, a box of Android TV has a stub that takes the address and only says that nothing can open it
        if (app.url != null && pm.resolveActivity(intent, 0)?.activityInfo?.packageName.let { it == null || it.endsWith("frameworkpackagestubs") }) return false
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openTvSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openAppInfo(context: Context, pkg: String) {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun uninstall(context: Context, pkg: String) {
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE, android.net.Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** The stock home screens of Android TV and Google TV (never shown as tiles). */
    val STOCK_HOMES = setOf(
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
        "com.mitv.tvhome.atv",
        "com.android.tv.settings",          // it has its own tile ("TV settings")
    )

    /** An adaptive icon edge to edge (its outer margin, which a launcher's mask always hides, cut off); any other icon centred at 72 %. */
    private fun iconBitmap(d: Drawable, size: Int): Pair<ImageBitmap, Boolean> {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (d is AdaptiveIconDrawable) {
            drawLayers(d, canvas, size)
            return bmp.asImageBitmap() to true
        }
        val inner = (size * 0.72f).roundToInt()
        val off = (size - inner) / 2
        d.setBounds(off, off, off + inner, off + inner)
        d.draw(canvas)
        return bmp.asImageBitmap() to false
    }

    private fun drawLayers(d: AdaptiveIconDrawable, canvas: Canvas, size: Int) {
        val pad = (size * 18f / 72f).roundToInt()
        for (layer in listOf(d.background, d.foreground)) {
            layer ?: continue
            layer.setBounds(-pad, -pad, size + pad, size + pad)
            layer.draw(canvas)
        }
    }

    private fun draw(d: Drawable, w: Int, h: Int): ImageBitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(bmp))
        return bmp.asImageBitmap()
    }
}
