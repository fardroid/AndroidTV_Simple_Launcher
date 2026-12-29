package tld.my.simpletv.ui

// What is under a dialog or a banner, made into glass: they come over any screen, Settings too, so their glass and colour are taken
// from what is really under them, not from the wallpaper (Simple LG launcher 2.3 and 2.4). The screen is drawn once more, small, into
// a picture; it is blurred in the background and measured for the plate's colour. A new one is taken when a dialog opens, and now and
// then while a banner is up.

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tld.my.simpletv.Blur
import tld.my.simpletv.Slide
import tld.my.simpletv.Wallpapers

class Under(scope: CoroutineScope) {
    /** the picture under them, as the plates take it */
    val wall = WallState()
    val lenses = LensCache(scope)
    internal var recording by mutableStateOf(false)
    internal var layer: GraphicsLayer? = null
    private val one = Mutex()
    private var count = 0

    /** Takes what is on the screen now. `frost`: how much it is blurred, % (0: not at all). */
    suspend fun capture(frost: Int) = one.withLock {
        val l = layer ?: return@withLock
        recording = true
        val shot = try { repeat(2) { withFrameNanos {} }; runCatching { l.toImageBitmap() }.getOrNull() } finally { recording = false }
        val slide = shot?.let { s -> withContext(Dispatchers.Default) {
            runCatching {
                val soft = s.asAndroidBitmap().let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
                val px = IntArray(W * H)
                soft.getPixels(px, 0, W, 0, 0, W, H)
                // (the sizes of Blur are for the wallpaper's glass, 960 wide)
                Blur.apply(px, W, H, Blur.sigma(frost) * W / Wallpapers.FROST_W)
                val glass = Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888)
                Slide("under:${count++}", glass.asImageBitmap(), glass.asImageBitmap(), Wallpapers.brightnessMap(glass))
            }.onFailure { android.util.Log.w("SimpleTVUnder", "no picture of the screen", it) }.getOrNull()
        } } ?: return@withLock
        wall.put(slide)
        lenses.keep(listOf(slide))
    }

    companion object {
        const val W = 480
        const val H = 270
    }
}

/** What is drawn inside can be taken by `under`. */
@Composable
fun Modifier.captured(under: Under): Modifier {
    val layer = rememberGraphicsLayer()
    under.layer = layer
    return drawWithContent {
        val full = size      // (inside the layer the size is the layer's)
        drawContent()
        if (under.recording) layer.record(size = IntSize(Under.W, Under.H)) {
            // on the canvas itself: what is inside draws on it through a scope of its own
            val canvas = this@drawWithContent.drawContext.canvas
            canvas.save()
            canvas.scale(Under.W / full.width, Under.H / full.height)
            this@drawWithContent.drawContent()
            canvas.restore()
        }
    }
}
