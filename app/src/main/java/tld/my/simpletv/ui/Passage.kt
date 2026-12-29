package tld.my.simpletv.ui

// The way out of the launcher and back into it (Simple LG launcher 2.7.1). Opening an app: it is started with the press, nothing waits,
// and until it covers the launcher its tile grows a little and stays bright while the rest dims. Coming back, the home screen fades in
// and settles from a little larger.

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class Passage(private val scope: CoroutineScope) {
    /** the tile of the app being opened, drawn apart over the dimmed screen */
    var opening by mutableStateOf<String?>(null)
        private set
    private val pressA = Animatable(1f)
    private val veilA = Animatable(0f)
    private val viewA = Animatable(1f)
    /** how much the pressed tile has grown, how dark the home screen is (0-1), and how much larger it is drawn */
    val press get() = pressA.value
    val veil get() = veilA.value
    val view get() = viewA.value
    private var out = false
    private var job: Job? = null

    private fun run(block: suspend CoroutineScope.() -> Unit) { job?.cancel(); job = scope.launch(AndroidUiDispatcher.Main, block = block) }

    /** An app was asked for. No app came over the launcher after a while: the screen comes back by itself. */
    fun leave(key: String) {
        opening = key; out = true
        run {
            launch { pressA.animateTo(PRESS_GROW, tween(LAUNCH_MS, easing = Ease.out)) }
            veilA.animateTo(PRESS_DIM, tween(LAUNCH_MS, easing = Ease.out))
            delay(HOLD_MS)
            back()
        }
    }

    /** The launcher is out of sight: what is drawn now is the first frame of the way back. */
    fun hide() {
        out = true
        run { opening = null; pressA.snapTo(1f); veilA.snapTo(1f); viewA.snapTo(FADE_GROW) }
    }

    /** The launcher is on the screen again (or the app did not start): everything comes back from where it is. */
    fun back() {
        if (!out) return
        out = false
        scope.launch(AndroidUiDispatcher.Main) {
            job?.cancel()
            launch { pressA.animateTo(1f, tween(FADE_MS, easing = Ease.out)); opening = null }
            launch { viewA.animateTo(1f, tween(FADE_MS, easing = Ease.out)) }
            veilA.animateTo(0f, tween(FADE_MS, easing = Ease.out))
        }.also { job = null }
    }

    private companion object {
        const val LAUNCH_MS = 200
        const val FADE_MS = 260
        const val PRESS_GROW = 1.14f
        const val PRESS_DIM = 0.7f
        const val HOLD_MS = 2000L
        const val FADE_GROW = 1.03f
    }
}
