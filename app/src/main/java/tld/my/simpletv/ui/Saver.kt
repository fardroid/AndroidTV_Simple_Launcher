package tld.my.simpletv.ui

// The screen saver (Settings → Wallpaper → Screen saver), as Simple LG launcher 2.2.6 has it: after a while without a key, on the
// home screen the app row sinks 60 px and fades, the cards fade a beat later (Settings fades whole), and the wallpaper stays alone,
// slowly zooming and drifting (Ken Burns), so that no point of it stands still; a slideshow changes its picture every 30 s
// meanwhile, in random order. Any key brings back what was there and does nothing else: the wallpaper goes back to its place, and as
// it gets there the widgets and the row fade in (their glass is of the wallpaper as it stands: over one still moving it did not match). It is the launcher's own: the
// box's own screen saver (Ambient mode) is left alone, and when it comes over the launcher this one ends at once, under it.

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.random.Random

class SaverState {
    /** the time of the frame being drawn while it shows (ms): reading it makes a drawing follow the saver */
    var frameMs by mutableLongStateOf(0L)
    /** it is on or coming on (a key now wakes it) */
    var on by mutableStateOf(false)
        private set

    private class View(val s: Float, val x: Float, val y: Float)
    /** One part's way there or back, from where it was. `lag`: the first part of it (0-1) in which nothing happens yet. */
    private class Seg(val from: Float = 0f, val to: Float = 0f, val t0: Long = 0, val dur: Long = 1, val coming: Boolean = true, val lag: Float = 0f) {
        fun at(now: Long): Float {
            val t = ((now - t0).toDouble() / dur).coerceIn(0.0, 1.0)
            val e = if (coming) (if (t < 0.5) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2) else 1 - (1 - t).pow(3)
            return (from + (to - from) * maxOf(0.0, (e - lag) / (1 - lag))).toFloat().coerceIn(0f, 1f)
        }
    }

    private var wallpaper = Seg()
    private var rows = Seg()
    private var widgets = Seg()
    private var from = View(1f, 960f, 540f)
    private var to = View(1f, 960f, 540f)
    private var driftAt = 0L
    private var zoomIn = true
    private val rng = Random(System.nanoTime())

    fun start(now: Long) {
        if (on) return
        val v = progress(now)
        if (v <= 0f) { from = View(1f, 960f, 540f); to = pick(); driftAt = now }
        val ms = maxOf(1L, (ENTER_MS * (1 - v)).toLong())
        rows = Seg(row(now), 1f, now, ms); widgets = Seg(cards(now), 1f, now, ms, lag = CARDS_DELAY)
        wallpaper = Seg(v, 1f, now, ms)
        on = true
        frameMs = now
    }

    /** A key: goes away from wherever it is. */
    fun wake(now: Long) {
        if (!on) return
        val v = progress(now)
        // woken while still coming on, it has less of a way back, and what is over the wallpaper less to wait
        val after = now + (BACK_AFTER_MS * v).toLong()
        rows = Seg(row(now), 0f, after, BACK_MS, false); widgets = Seg(cards(now), 0f, after, BACK_MS, false)
        wallpaper = Seg(v, 0f, now, maxOf(1L, (EXIT_MS * v).toLong()), false)
        on = false
        frameMs = now
    }

    /** Gone at once (the launcher went to the back). */
    fun stop() { on = false; wallpaper = Seg(); rows = Seg(); widgets = Seg(); frameMs = 0L }

    /** Any of it on the screen (on, coming on or going away). */
    fun showing(now: Long) = on || progress(now) > 0f || row(now) > 0f || cards(now) > 0f

    /** The wallpaper's way: 0 as on the home screen, 1 the saver's. */
    fun progress(now: Long): Float = wallpaper.at(now)

    /** How far the row has gone (down ROW_SINK px and faded), and the cards (a beat later). */
    fun row(now: Long) = rows.at(now)
    fun cards(now: Long) = widgets.at(now)

    // a view to drift to: zoomed in and out by turns (4-6 % and 9-12 %), round a point in the middle half of the screen; growing by
    // s round a point inside the screen keeps the screen covered, and moving that point pans the picture by (s - 1) times its way
    private fun pick(): View {
        val s = if (zoomIn) 1.09f + 0.03f * rng.nextFloat() else 1.04f + 0.02f * rng.nextFloat()
        zoomIn = !zoomIn
        return View(s, 1920f * (0.25f + 0.5f * rng.nextFloat()), 1080f * (0.25f + 0.5f * rng.nextFloat()))
    }

    /** The wallpaper's slow zoom at `now`: it grows by the third value round the point of the first two (design px). */
    fun view(now: Long): Triple<Float, Float, Float> {
        while (on && now - driftAt >= STEP_MS) { from = to; to = pick(); driftAt += STEP_MS }
        val t = (-(cos(PI * ((now - driftAt).toDouble() / STEP_MS).coerceIn(0.0, 1.0)) - 1) / 2).toFloat()
        val s = from.s + (to.s - from.s) * t
        val v = progress(now)
        return Triple(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t, 1 + (s - 1) * v)
    }

    companion object {
        const val ENTER_MS = 1000L
        const val EXIT_MS = 500L
        /** what is over the wallpaper, on a key: when and how long */
        const val BACK_AFTER_MS = 300L
        const val BACK_MS = 320L
        const val STEP_MS = 30_000L
        const val ROW_SINK = 60f
        private const val CARDS_DELAY = 0.2f
    }
}
