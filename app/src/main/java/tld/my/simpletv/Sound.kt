package tld.my.simpletv

// The navigation sound (Settings → Home screen → Navigation sound): a short soft tick when the arrows move the selection, a port of
// Simple LG launcher's src/sys/sound_tick.cpp. It is made here, no file. The box's sound output is kept open while the launcher is in
// front, so that the first tick after a pause is not late, and given back when it goes to the back or its screen saver comes.

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Tick {
    const val RATE = 44100
    // A small button, pressed and let go: each a click (a millisecond of noise through a band-pass) on the short low note of the
    // button's body; the second is softer and higher. The numbers were picked by ear.
    private const val CLICK = 0.72; private const val CLICK_HZ = 1250.0; private const val CLICK_MS = 1.0
    private const val BODY = 0.29; private const val BODY_HZ = 255.0; private const val BODY_DROP = 0.05; private const val BODY_MS = 3.0
    private const val UP = 0.28; private const val UP_AT_MS = 45.0; private const val UP_PITCH = 1.25
    private const val VOLUME = 0.1; private const val ATTACK_MS = 1.5; private const val CUT_HZ = 3750.0; private const val FADE_MS = 5.0
    private const val LENGTH_MS = UP_AT_MS + 6 * BODY_MS + ATTACK_MS + 5

    private fun hit(out: DoubleArray, start: Int, pitch: Double, level: Double) {
        val hz = CLICK_HZ * pitch; val w = 2 * PI * hz / RATE; val alpha = sin(w) / 2; val a0 = 1 + alpha
        val b0 = alpha / a0; val a1 = -2 * cos(w) / a0; val a2 = (1 - alpha) / a0
        val click = CLICK * 2.2 * sqrt(1500 / hz)                    // as loud at any pitch
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0; var phase = 0.0
        var seed = 0x2545f491                                        // the same noise every time
        for (i in start until out.size) {
            val ms = (i - start) * 1000.0 / RATE
            seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
            val x = (seed and 0xffff) / 32768.0 - 1; val y = b0 * x - b0 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            phase += 2 * PI * BODY_HZ * pitch * (1 + BODY_DROP * exp(-ms / 8)) / RATE
            var v = click * exp(-ms / CLICK_MS) * y + BODY * exp(-ms / BODY_MS) * sin(phase)
            if (ms < ATTACK_MS) v *= 0.5 - 0.5 * cos(PI * ms / ATTACK_MS)
            out[i] += level * v
        }
    }

    /** One tick, mono, 16 bit. */
    fun make(): ShortArray {
        val n = (RATE * LENGTH_MS / 1000).toInt(); val fade = (RATE * FADE_MS / 1000).toInt()
        val mix = DoubleArray(n)
        hit(mix, 0, 1.0, 1.0)
        hit(mix, (RATE * UP_AT_MS / 1000).toInt(), UP_PITCH, UP)
        var a = 0.0; var b = 0.0; val k = 1 - exp(-2 * PI * CUT_HZ / RATE)
        return ShortArray(n) { i ->
            a += (mix[i] - a) * k                                    // the highs taken off, twice
            b += (a - b) * k
            var v = b * VOLUME
            if (i > n - fade) v *= (n - i).toDouble() / fade         // to silence, so the end does not click
            (v.coerceIn(-1.0, 1.0) * 32767).roundToInt().toShort()
        }
    }

    /** How loud a tick is, `since` ms after the last move: held arrows tick softer (1 from 350 ms on, 0.45 at 90 ms or less). */
    fun loudness(since: Long): Float = 0.45f + 0.55f * ((since - 90) / 260f).coerceIn(0f, 1f)
}

/** Plays the ticks. All on the main thread. */
class NavSound {
    private var track: AudioTrack? = null
    private var last = 0L

    fun prepare() {
        if (track != null) return
        track = runCatching {
            val pcm = Tick.make()
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Tick.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().apply { write(pcm, 0, pcm.size) }
        }.onFailure { android.util.Log.w("SimpleTVSound", "no sound", it) }.getOrNull()
    }

    fun tick() {
        val now = android.os.SystemClock.uptimeMillis()
        val since = now - last
        last = now
        prepare()
        runCatching {
            track?.run {
                if (playState != AudioTrack.PLAYSTATE_STOPPED) stop()
                reloadStaticData()
                setVolume(Tick.loudness(since))
                play()
            }
        }
    }

    fun release() { runCatching { track?.release() }; track = null }
}
